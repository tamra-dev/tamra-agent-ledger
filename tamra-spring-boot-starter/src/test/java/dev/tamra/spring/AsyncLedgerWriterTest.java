package dev.tamra.spring;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.ChainHead;
import dev.tamra.store.LedgerStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class AsyncLedgerWriterTest {

    /** A store that records everything appended and is slightly slow, so a backlog builds up. */
    private static final class RecordingStore implements LedgerStore {
        final List<EvidenceEvent> appended = Collections.synchronizedList(new ArrayList<>());

        @Override
        public SealedEvent append(EvidenceEvent event) {
            appended.add(event);
            return null;
        }

        @Override
        public List<SealedEvent> appendBatch(List<EvidenceEvent> events) {
            try {
                Thread.sleep(1); // make draining take real time so events remain queued at close()
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            appended.addAll(events);
            return List.of();
        }

        @Override
        public List<SealedEvent> readRange(long fromInclusive, long toInclusive) {
            return List.of();
        }

        @Override
        public List<SealedEvent> readByTimeRange(String fromInclusive, String toInclusive) {
            return List.of();
        }

        @Override
        public ChainHead head() {
            return ChainHead.empty();
        }
    }

    private static EvidenceEvent draft(int i) {
        return new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                Sha256.hex(("p" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i)));
    }

    @Test
    @Timeout(60)
    void closeDrainsEveryQueuedEvent() {
        RecordingStore store = new RecordingStore();
        AsyncLedgerWriter writer = new AsyncLedgerWriter(store, 100_000);

        int n = 5_000;
        for (int i = 0; i < n; i++) {
            writer.submit(draft(i));
        }
        writer.close(); // must drain the backlog, not drop it

        assertEquals(n, store.appended.size(), "close() must persist every queued event, none dropped");
    }

    @Test
    @Timeout(60)
    void flushWaitsUntilEverySubmittedEventIsPersisted() {
        RecordingStore store = new RecordingStore();
        AsyncLedgerWriter writer = new AsyncLedgerWriter(store, 100_000);
        try {
            int n = 2_000;
            for (int i = 0; i < n; i++) {
                writer.submit(draft(i));
            }
            writer.flush();
            assertEquals(n, store.appended.size(), "flush() must block until all submitted events are persisted");
        } finally {
            writer.close();
        }
    }
}
