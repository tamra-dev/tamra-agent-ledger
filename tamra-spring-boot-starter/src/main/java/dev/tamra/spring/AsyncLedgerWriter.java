package dev.tamra.spring;

import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.store.LedgerStore;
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
 * <p>Per CLAUDE.md, events are <b>never silently dropped</b>: the queue is bounded, and when it
 * is full {@link #submit} blocks the producer (backpressure) rather than discarding. A gap in
 * the chain is worse than latency.
 */
public final class AsyncLedgerWriter implements AutoCloseable {

    private static final int DRAIN_BATCH = 256;

    private final LedgerStore store;
    private final BlockingQueue<EvidenceEvent> queue;
    private final Thread consumer;
    private final AtomicLong submitted = new AtomicLong();
    private final AtomicLong persisted = new AtomicLong();
    private volatile boolean running = true;

    public AsyncLedgerWriter(LedgerStore store, int queueSize) {
        this.store = store;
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

    /** Blocks until every event submitted before this call has been persisted. */
    public void flush() {
        long target = submitted.get();
        while (persisted.get() < target) {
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
            try {
                EvidenceEvent first = queue.poll(100, TimeUnit.MILLISECONDS);
                if (first == null) {
                    continue;
                }
                batch.clear();
                batch.add(first);
                queue.drainTo(batch, DRAIN_BATCH - 1);
                try {
                    appendWithRetry(batch);
                    persisted.addAndGet(batch.size());
                } catch (RuntimeException e) {
                    // Only reachable while shutting down with a persistently failing store; count
                    // the batch as settled so flush() cannot block, and surface it loudly.
                    persisted.addAndGet(batch.size());
                    System.err.println("tamra: abandoned " + batch.size() + " event(s) during shutdown: " + e.getMessage());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                // Keep draining what is already queued so nothing is lost, then the loop exits.
            }
        }
    }

    private void appendWithRetry(List<EvidenceEvent> batch) {
        // Never drop: retry transient store failures with backoff instead of discarding events.
        int attempt = 0;
        while (true) {
            try {
                store.appendBatch(batch);
                return;
            } catch (RuntimeException e) {
                attempt++;
                if (!running && attempt > 50) {
                    // Shutting down and the store is persistently failing; surface loudly.
                    throw e;
                }
                System.err.println("tamra: ledger append failed (attempt " + attempt + "), retrying: " + e.getMessage());
                sleepBriefly();
            }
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
