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

import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.LedgerMigrations;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import javax.sql.DataSource;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * {@code tamra seed} — a demo/quickstart helper (hidden from the main help). Migrates the
 * schema and appends a sample, correctly hash-chained ledger so {@code docker compose up}
 * yields a first verifiable chain. Not part of the product surface; real events are captured
 * by the Spring Boot starter.
 */
@Command(name = "seed", hidden = true, mixinStandardHelpOptions = true,
        description = "Demo helper: migrate the schema and append N sample events.")
final class SeedCommand implements Callable<Integer> {

    private static final int CHUNK = 1_000;

    @Option(names = "--url", defaultValue = "${env:TAMRA_DB_URL}",
            description = "JDBC URL of the ledger database (or env TAMRA_DB_URL).")
    String url;

    @Option(names = "--user", defaultValue = "${env:TAMRA_DB_USER}", description = "Database user.")
    String user;

    @Option(names = "--password", defaultValue = "${env:TAMRA_DB_PASSWORD}", description = "Database password.")
    String password;

    @Option(names = "--count", defaultValue = "500", description = "Number of sample events to append (default 500).")
    int count;

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        if (url == null || url.isBlank()) {
            err.println("no database URL: pass --url or set TAMRA_DB_URL.");
            err.flush();
            return 2;
        }

        DataSource dataSource = DataSources.postgres(url, user, password);
        LedgerMigrations.migrate(dataSource);
        LedgerStore store = new PostgresLedgerStore(dataSource);

        for (int start = 0; start < count; start += CHUNK) {
            int end = Math.min(start + CHUNK, count);
            List<EvidenceEvent> chunk = new ArrayList<>(end - start);
            for (int i = start; i < end; i++) {
                chunk.add(sampleEvent(i));
            }
            store.appendBatch(chunk);
        }

        out.printf("Seeded %d events. Head sequence %d.%n", count, store.head().sequence());
        out.flush();
        return 0;
    }

    private static EvidenceEvent sampleEvent(int i) {
        EventType type = (i % 5 == 0) ? EventType.HUMAN_APPROVAL : EventType.TOOL_CALL;
        return new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                type, "2026-07-06T12:00:00Z", "agent://demo", "sess-" + (i / 50), "trace-" + i,
                Sha256.hex(("sample-payload-" + i).getBytes(StandardCharsets.UTF_8)),
                Map.of("index", String.valueOf(i), "tool", "search"));
    }
}
