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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.Checkpoint;
import dev.tamra.store.CheckpointStore;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class PostgresCheckpointStoreTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private DataSource dataSource;
    private CheckpointStore store;
    private final Ed25519Signer signer = Ed25519Signer.generate();

    @BeforeEach
    void setUp() {
        dataSource = dataSource();
        LedgerMigrations.clean(dataSource);
        LedgerMigrations.migrate(dataSource);
        store = new PostgresCheckpointStore(dataSource);
    }

    private SignedCheckpoint signed(long seq, String hash) {
        return SignedCheckpoint.sign(Checkpoint.of(seq, hash, Instant.parse("2026-07-06T12:00:00Z")), signer);
    }

    @Test
    void savesAndReturnsTheLatestByChainHead() {
        assertTrue(store.latest().isEmpty());
        assertEquals(0L, store.count());

        store.save(signed(9L, "a".repeat(64)));
        store.save(signed(19L, "b".repeat(64)));

        assertEquals(2L, store.count());
        Optional<SignedCheckpoint> latest = store.latest();
        assertTrue(latest.isPresent());
        assertEquals(19L, latest.get().checkpoint().chainHeadSequence());
        assertTrue(latest.get().verify(), "restored checkpoint must still verify");
    }

    @Test
    void checkpointsAreAppendOnly() throws SQLException {
        store.save(signed(9L, "a".repeat(64)));
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class, () -> st.executeUpdate("UPDATE checkpoints SET signature_base64 = 'x'"));
            assertThrows(SQLException.class, () -> st.executeUpdate("DELETE FROM checkpoints"));
            assertThrows(SQLException.class, () -> st.execute("TRUNCATE checkpoints"));
        }
    }

    private static DataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(POSTGRES.getJdbcUrl());
        ds.setUser(POSTGRES.getUsername());
        ds.setPassword(POSTGRES.getPassword());
        return ds;
    }
}
