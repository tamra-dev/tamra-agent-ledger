package dev.tamra.store.postgres;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.chain.VerificationResult;
import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.LedgerStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Milestone 1 exit criterion: verification of 100,000 entries completes in seconds, not
 * minutes. Seeds a 100k-event ledger, then times reading it back and recomputing the chain.
 */
@Testcontainers
class LedgerVerificationBenchmarkTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Test
    void verifies100kEntriesInSeconds() {
        DataSource dataSource = dataSource();
        LedgerMigrations.clean(dataSource);
        LedgerMigrations.migrate(dataSource);
        LedgerStore store = new PostgresLedgerStore(dataSource);

        int total = 100_000;
        List<EvidenceEvent> drafts = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            drafts.add(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("payload-" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i))));
        }
        store.appendBatch(drafts);

        long startNanos = System.nanoTime();
        List<SealedEvent> all = store.readRange(0, total - 1);
        VerificationResult result = HashChain.verifyChain(all);
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;

        System.out.println("Verified " + total + " entries in " + elapsedMillis + " ms");
        assertEquals(total, all.size());
        assertTrue(result.valid());
        assertTrue(elapsedMillis < 30_000,
                "100k verification must be seconds not minutes, but took " + elapsedMillis + " ms");
    }

    private static DataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(POSTGRES.getJdbcUrl());
        ds.setUser(POSTGRES.getUsername());
        ds.setPassword(POSTGRES.getPassword());
        return ds;
    }
}
