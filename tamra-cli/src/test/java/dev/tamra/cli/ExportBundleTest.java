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

import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.LedgerMigrations;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class ExportBundleTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private static Run run(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int code = TamraCli.execute(new PrintWriter(out), new PrintWriter(err), args);
        return new Run(code, out.toString(), err.toString());
    }

    private record Run(int code, String out, String err) {}

    private static DataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(POSTGRES.getJdbcUrl());
        ds.setUser(POSTGRES.getUsername());
        ds.setPassword(POSTGRES.getPassword());
        return ds;
    }

    @Test
    void exportsASignedBundleThatVerifiesOfflineAndReportsControls(@TempDir Path dir) throws Exception {
        DataSource ds = dataSource();
        LedgerMigrations.clean(ds);
        LedgerMigrations.migrate(ds);
        LedgerStore store = new PostgresLedgerStore(ds);
        for (int i = 0; i < 30; i++) {
            EventType type = switch (i % 3) {
                case 0 -> EventType.LLM_CALL;
                case 1 -> EventType.TOOL_CALL;
                default -> EventType.HUMAN_APPROVAL;
            };
            store.append(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    type, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("p" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i))));
        }

        Path keystore = Files.createDirectories(dir.resolve("keystore"));
        Files.writeString(keystore.resolve("ed25519-private.pem"), Ed25519Signer.generate().privateKeyPem());
        Path bundle = dir.resolve("q3.tamrapatra");

        Run export = run("export",
                "--from", "2026-07-06", "--to", "2026-07-06",
                "--edict", "eu-ai-act",
                "--out", bundle.toString(),
                "--keystore", keystore.toString(),
                "--url", POSTGRES.getJdbcUrl(), "--user", POSTGRES.getUsername(), "--password", POSTGRES.getPassword());
        assertEquals(0, export.code(), () -> export.out() + export.err());
        assertTrue(Files.exists(bundle));

        // The bundle verifies fully offline (no DB, no network).
        Run verify = run("verify", "--bundle", bundle.toString());
        assertEquals(0, verify.code(), () -> verify.out() + verify.err());
        assertTrue(verify.out().contains("VALID"));

        // REPORT.html reflects the edict's controls and event counts.
        String report = entry(bundle, "REPORT.html");
        assertTrue(report.contains("Art. 12(1)"), "report should list Article 12");
        assertTrue(report.contains("Art. 14"), "report should list Article 14");
        assertTrue(report.contains("Coverage by control"));
        assertTrue(report.contains("Agent Tamrapatra"));
    }

    private static String entry(Path bundle, String name) throws Exception {
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(bundle))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                if (e.getName().equals(name)) {
                    return new String(zip.readAllBytes(), UTF_8);
                }
            }
        }
        throw new AssertionError("bundle missing entry " + name);
    }
}
