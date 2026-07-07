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

import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.Checkpoint;
import dev.tamra.store.ChainHead;
import dev.tamra.store.CheckpointStore;
import dev.tamra.store.LedgerStore;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Signs and stores a chain-head {@link Checkpoint} on a fixed interval and once more on
 * graceful shutdown. Without this, a long-running app would leave the chain unsigned between
 * manual CLI runs and the non-repudiation story collapses (Session 2.1 rationale).
 *
 * <p>Each checkpoint first flushes the async writer so it attests every event captured so far.
 */
public final class LedgerCheckpointer implements AutoCloseable {

    private final LedgerStore ledgerStore;
    private final CheckpointStore checkpointStore;
    private final Ed25519Signer signer;
    private final AsyncLedgerWriter writer;
    private final ScheduledExecutorService scheduler;

    public LedgerCheckpointer(LedgerStore ledgerStore, CheckpointStore checkpointStore,
            Ed25519Signer signer, AsyncLedgerWriter writer, Duration interval) {
        this.ledgerStore = ledgerStore;
        this.checkpointStore = checkpointStore;
        this.signer = signer;
        this.writer = writer;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(daemonThreadFactory());

        long millis = Math.max(1, interval.toMillis());
        this.scheduler.scheduleAtFixedRate(this::checkpointQuietly, millis, millis, TimeUnit.MILLISECONDS);
    }

    /**
     * Flushes pending events, then signs and stores a checkpoint over the current chain head.
     * Returns the stored checkpoint, or {@code null} if the ledger is still empty.
     */
    public synchronized SignedCheckpoint checkpoint() {
        writer.flush();
        ChainHead head = ledgerStore.head();
        if (head.sequence() < 0) {
            return null;
        }
        Checkpoint checkpoint = Checkpoint.of(head.sequence(), head.hash(), Instant.now());
        SignedCheckpoint signed = SignedCheckpoint.sign(checkpoint, signer);
        checkpointStore.save(signed);
        return signed;
    }

    private void checkpointQuietly() {
        try {
            checkpoint();
        } catch (RuntimeException e) {
            System.err.println("tamra: scheduled checkpoint failed: " + e.getMessage());
        }
    }

    /**
     * Stops the scheduler and writes a final checkpoint so shutdown leaves the chain signed.
     * The final checkpoint is time-boxed so an unreachable database can never hang application
     * shutdown.
     */
    @Override
    public void close() {
        scheduler.shutdown();
        try {
            scheduler.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        Thread finalCheckpoint = new Thread(this::checkpointQuietly, "tamra-shutdown-checkpoint");
        finalCheckpoint.setDaemon(true);
        finalCheckpoint.start();
        try {
            finalCheckpoint.join(TimeUnit.SECONDS.toMillis(3));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (finalCheckpoint.isAlive()) {
            System.err.println("tamra: shutdown checkpoint timed out; the chain will be signed on next startup or CLI run");
        }
    }

    private static ThreadFactory daemonThreadFactory() {
        return runnable -> {
            Thread thread = new Thread(runnable, "tamra-checkpointer");
            thread.setDaemon(true);
            return thread;
        };
    }
}
