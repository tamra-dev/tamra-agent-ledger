/*
 * Copyright 2026 The Tamra Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.tamra.spring;

import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.store.LedgerStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Async, backpressure-safe writer that seals captured events onto the ledger off the caller's
 * thread. A single consumer thread drains the queue and appends in batches, which both keeps
 * capture off the hot path and preserves a single-writer sequence.
 *
 * <p>By design, events are <b>never silently dropped</b>. The queue is bounded, so when it is
 * full {@link #submit} blocks the producer (backpressure) rather than discarding. Store failures
 * are retried with backoff; if the store stays unavailable past the retry budget (or a specific
 * event is un-persistable), the batch is written to a durable <b>dead-letter</b> file instead of
 * retrying forever — which prevents one poison event or a DB outage from wedging the whole
 * application, while still preserving the evidence for later reprocessing.
 */
public final class AsyncLedgerWriter implements AutoCloseable {

    private static final int DRAIN_BATCH = 256;
    private static final long SHUTDOWN_RETRY_MILLIS = 250;

    private final LedgerStore store;
    private final BlockingQueue<EvidenceEvent> queue;
    private final Thread consumer;
    private final AtomicLong submitted = new AtomicLong();
    private final AtomicLong settled = new AtomicLong(); // persisted OR dead-lettered
    private final Path deadLetterFile;
    private final long maxRetryMillis;
    private volatile boolean running = true;

    /** Convenience for tests / simple use: no dead-letter file, 60s retry budget. */
    public AsyncLedgerWriter(LedgerStore store, int queueSize) {
        this(store, queueSize, null, TimeUnit.SECONDS.toMillis(60));
    }

    public AsyncLedgerWriter(LedgerStore store, int queueSize, Path deadLetterFile, long maxRetryMillis) {
        this.store = store;
        this.deadLetterFile = deadLetterFile;
        this.maxRetryMillis = maxRetryMillis;
        this.queue = new LinkedBlockingQueue<>(queueSize);
        this.consumer = new Thread(this::consume, "tamra-ledger-writer");
        this.consumer.setDaemon(true);
        this.consumer.start();
    }

    /** Enqueues an event for sealing. Blocks if the queue is full (backpressure); never drops. */
    public void submit(EvidenceEvent event) {
        submitted.incrementAndGet();
        try {
            queue.put(event);
        } catch (InterruptedException e) {
            submitted.decrementAndGet();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while enqueuing an evidence event", e);
        }
    }

    /** Blocks until every event submitted before this call has been settled (persisted or spilled). */
    public void flush() {
        long target = submitted.get();
        while (settled.get() < target) {
            if (!consumer.isAlive()) {
                // The writer thread is gone (should never happen — the consume loop has a
                // catch-all); bail instead of busy-waiting forever.
                System.err.println("tamra: ledger writer thread is not alive; flush cannot complete ("
                        + (target - settled.get()) + " event(s) unsettled)");
                return;
            }
            sleepBriefly();
        }
    }

    /** Number of events awaiting persistence. */
    public int pending() {
        return queue.size();
    }

    private void consume() {
        List<EvidenceEvent> batch = new ArrayList<>(DRAIN_BATCH);
        while (running || !queue.isEmpty()) {
            EvidenceEvent first;
            try {
                first = queue.poll(100, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                continue; // re-check the loop condition; on shutdown (running=false) we drain then exit
            }
            if (first == null) {
                continue;
            }
            batch.clear();
            batch.add(first);
            queue.drainTo(batch, DRAIN_BATCH - 1);
            int count = batch.size(); // these events have left the queue; always account for them
            try {
                try {
                    appendWithRetry(batch);
                } catch (RuntimeException giveUp) {
                    // The store is persistently failing (outage or a poison event). Preserve the
                    // events durably instead of retrying forever and wedging the pipeline.
                    deadLetter(batch, giveUp);
                }
            } catch (Throwable unexpected) {
                // The single consumer thread must NEVER die — that would wedge flush() and block
                // every producer on a full queue. Guard even the recovery path (a throwing
                // deadLetter, or an unexpected Error), so nothing above can escape and kill it.
                System.err.println("tamra: unexpected error handling a ledger batch (" + count
                        + " event(s)); continuing: " + unexpected);
            } finally {
                settled.addAndGet(count);
            }
        }
    }

    private void appendWithRetry(List<EvidenceEvent> batch) {
        long start = System.nanoTime();
        int attempt = 0;
        while (true) {
            try {
                store.appendBatch(batch);
                return;
            } catch (RuntimeException e) {
                attempt++;
                long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;
                long budget = running ? maxRetryMillis : SHUTDOWN_RETRY_MILLIS;
                if (elapsedMillis >= budget) {
                    throw e; // give up -> caller dead-letters the batch
                }
                if (attempt == 1 || attempt % 20 == 0) {
                    System.err.println("tamra: ledger append failing (attempt " + attempt + ", "
                            + elapsedMillis + "ms elapsed), retrying: " + e.getMessage());
                }
                sleepBriefly();
            }
        }
    }

    private void deadLetter(List<EvidenceEvent> batch, RuntimeException cause) {
        if (deadLetterFile != null) {
            try {
                Path parent = deadLetterFile.toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                StringBuilder lines = new StringBuilder();
                for (EvidenceEvent event : batch) {
                    lines.append(event.canonicalJson()).append('\n');
                }
                Files.writeString(deadLetterFile, lines.toString(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                System.err.println("tamra: could not persist " + batch.size() + " event(s) after retries ("
                        + cause.getMessage() + "); spilled to dead-letter file " + deadLetterFile);
                return;
            } catch (IOException io) {
                System.err.println("tamra: FAILED to spill " + batch.size() + " event(s) to "
                        + deadLetterFile + ": " + io.getMessage());
            }
        }
        // Last resort: emit the evidence to stderr so it is at least in the logs, never nowhere.
        System.err.println("tamra: no dead-letter file; dumping " + batch.size()
                + " unpersisted event(s) to stderr (" + cause.getMessage() + ")");
        for (EvidenceEvent event : batch) {
            System.err.println("tamra dead-letter: " + event.canonicalJson());
        }
    }

    private static void sleepBriefly() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Stops accepting new work and lets the consumer drain the queue, then joins it. The
     * consumer is deliberately NOT interrupted: interrupting it would make {@code queue.poll}
     * throw before returning queued events, so the loop could never drain them (a silent
     * never-drop violation). With {@code running=false} the loop keeps draining until the
     * queue is empty and then exits on its own.
     */
    @Override
    public void close() {
        running = false;
        try {
            consumer.join(TimeUnit.SECONDS.toMillis(30));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (consumer.isAlive()) {
            System.err.println("tamra: ledger writer did not finish draining within 30s; "
                    + queue.size() + " event(s) may be unpersisted");
        }
    }
}
