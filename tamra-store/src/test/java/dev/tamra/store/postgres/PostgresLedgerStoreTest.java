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
package dev.tamra.store.postgres;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.ChainHead;
import dev.tamra.store.LedgerStore;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class PostgresLedgerStoreTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private DataSource dataSource;
    private LedgerStore store;

    @BeforeEach
    void setUp() {
        dataSource = dataSource();
        LedgerMigrations.clean(dataSource);   // fresh schema each test (DROP, bypassing append-only)
        LedgerMigrations.migrate(dataSource);
        store = new PostgresLedgerStore(dataSource);
    }

    private static DataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(POSTGRES.getJdbcUrl());
        ds.setUser(POSTGRES.getUsername());
        ds.setPassword(POSTGRES.getPassword());
        return ds;
    }

    private static EvidenceEvent draft(int i) {
        return new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                Sha256.hex(("payload-" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i)));
    }

    private static EvidenceEvent eventAt(String timestamp) {
        return new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.TOOL_CALL, timestamp, "agent://demo", "sess-1", "trace-1",
                Sha256.hex(timestamp.getBytes(UTF_8)), Map.of());
    }

    @Test
    void readByTimeRangeComparesChronologicallyNotLexicographically() {
        store.append(eventAt("2026-07-06T12:00:00Z"));      // 12:00:00.000
        store.append(eventAt("2026-07-06T12:00:00.500Z"));  // 12:00:00.500

        // Window [.000, .400] includes the whole-second event but not the .500 one. A
        // lexicographic text compare would wrongly exclude the whole-second event too.
        List<SealedEvent> inWindow = store.readByTimeRange(
                "2026-07-06T12:00:00.000Z", "2026-07-06T12:00:00.400Z");

        assertEquals(1, inWindow.size(), () -> "got " + inWindow.size() + " events");
        assertEquals("2026-07-06T12:00:00Z", inWindow.get(0).event().timestamp());
    }

    @Test
    void appendsPersistAndChainCorrectly() {
        for (int i = 0; i < 100; i++) {
            store.append(draft(i));
        }

        List<SealedEvent> all = store.readRange(0, 99);
        assertEquals(100, all.size());
        assertEquals(EvidenceEvent.GENESIS_PREVIOUS_HASH, all.get(0).event().previousHash());
        assertTrue(HashChain.verifyChain(all).valid(), "persisted chain must verify");
        assertEquals(99L, store.head().sequence());
        assertEquals(all.get(99).contentHash(), store.head().hash());
    }

    @Test
    void batchAppendIsAtomicAndChains() {
        List<EvidenceEvent> batch = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            batch.add(draft(i));
        }
        List<SealedEvent> sealed = store.appendBatch(batch);

        assertEquals(50, sealed.size());
        assertEquals(49L, store.head().sequence());
        assertTrue(HashChain.verifyChain(store.readRange(0, 49)).valid());
    }

    @Test
    void updateIsRejectedAtDatabaseLevel() throws SQLException {
        store.append(draft(0));
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class,
                    () -> st.executeUpdate("UPDATE evidence_events SET actor = 'attacker' WHERE sequence_number = 0"));
        }
    }

    @Test
    void deleteIsRejectedAtDatabaseLevel() throws SQLException {
        store.append(draft(0));
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class,
                    () -> st.executeUpdate("DELETE FROM evidence_events WHERE sequence_number = 0"));
        }
    }

    @Test
    void concurrentWritersNeverForkOrGap() throws Exception {
        int writers = 8;
        int perWriter = 125;
        int total = writers * perWriter;

        ExecutorService pool = Executors.newFixedThreadPool(writers);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int w = 0; w < writers; w++) {
                final int writer = w;
                futures.add(pool.submit(() -> {
                    for (int i = 0; i < perWriter; i++) {
                        store.append(draft(writer * 1000 + i));
                    }
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        List<SealedEvent> all = store.readRange(0, total - 1);
        assertEquals(total, all.size(), "no gaps and no lost writes");
        for (int i = 0; i < total; i++) {
            assertEquals((long) i, all.get(i).event().sequenceNumber(), "sequence must be contiguous");
        }
        assertTrue(HashChain.verifyChain(all).valid(), "single unforked chain");
        assertEquals(total - 1L, store.head().sequence());
    }
}
