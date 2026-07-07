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
package dev.tamra.cli;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.LedgerMigrations;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class VerifyDatabaseTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private DataSource dataSource;

    @BeforeEach
    void seedLedger() {
        dataSource = dataSource();
        LedgerMigrations.clean(dataSource);
        LedgerMigrations.migrate(dataSource);
        LedgerStore store = new PostgresLedgerStore(dataSource);
        for (int i = 0; i < 50; i++) {
            store.append(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("payload-" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i))));
        }
    }

    private static DataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(POSTGRES.getJdbcUrl());
        ds.setUser(POSTGRES.getUsername());
        ds.setPassword(POSTGRES.getPassword());
        return ds;
    }

    private static Run run(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int code = TamraCli.execute(new PrintWriter(out), new PrintWriter(err), args);
        return new Run(code, out.toString(), err.toString());
    }

    private record Run(int code, String out, String err) {}

    @Test
    void reportsValidForAnUntamperedLedger() {
        Run run = run("verify",
                "--url", POSTGRES.getJdbcUrl(),
                "--user", POSTGRES.getUsername(),
                "--password", POSTGRES.getPassword());

        assertEquals(0, run.code(), () -> run.out() + run.err());
        assertTrue(run.out().contains("VALID"));
    }

    @Test
    void reportsBrokenAfterAPrivilegedTamper() throws Exception {
        // The trigger stops casual edits; a superuser can disable it. The hash chain then
        // catches the privileged edit — the honest threat model behind the demo.
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute("ALTER TABLE evidence_events DISABLE TRIGGER USER");
            st.executeUpdate("UPDATE evidence_events SET actor = 'attacker' WHERE sequence_number = 5");
            st.execute("ALTER TABLE evidence_events ENABLE TRIGGER USER");
        }

        Run run = run("verify",
                "--url", POSTGRES.getJdbcUrl(),
                "--user", POSTGRES.getUsername(),
                "--password", POSTGRES.getPassword());

        assertEquals(1, run.code());
        String output = run.out() + run.err();
        assertTrue(output.contains("BROKEN"), output);
        assertTrue(output.contains("5"), "should name the broken sequence: " + output);
    }
}
