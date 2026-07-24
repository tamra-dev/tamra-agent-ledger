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

import dev.tamra.cli.anchor.Anchor;
import dev.tamra.cli.anchor.AnchorLog;
import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.ChainHead;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.LedgerMigrations;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class AnchorCommandTest {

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

    private static void git(Path dir, String... args) throws Exception {
        String[] cmd = new String[args.length + 1];
        cmd[0] = "git";
        System.arraycopy(args, 0, cmd, 1, args.length);
        Process p = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        assertEquals(0, p.waitFor(), "git " + String.join(" ", args));
    }

    @Test
    void anchorsTheHeadToGitAndVerifyReportsItAnchored(@TempDir Path tmp) throws Exception {
        DataSource ds = dataSource();
        LedgerMigrations.clean(ds);
        LedgerMigrations.migrate(ds);
        LedgerStore store = new PostgresLedgerStore(ds);
        for (int i = 0; i < 10; i++) {
            store.append(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("p" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i))));
        }
        ChainHead head = store.head();

        Path repo = Files.createDirectories(tmp.resolve("anchors-repo"));
        git(repo, "init", "-q");
        git(repo, "config", "user.email", "anchor@test");
        git(repo, "config", "user.name", "anchor-test");

        Run anchor = run("anchor", "--git", repo.toString(),
                "--url", POSTGRES.getJdbcUrl(), "--user", POSTGRES.getUsername(), "--password", POSTGRES.getPassword());
        assertEquals(0, anchor.code(), () -> anchor.out() + anchor.err());

        List<Anchor> anchors = AnchorLog.read(repo.resolve(AnchorLog.FILE_NAME));
        assertEquals(1, anchors.size());
        assertEquals(head.sequence(), anchors.get(0).sequence());
        assertEquals(head.hash(), anchors.get(0).hash());
        // The anchor is committed to git history.
        git(repo, "log", "--oneline");

        Run verify = run("verify",
                "--url", POSTGRES.getJdbcUrl(), "--user", POSTGRES.getUsername(), "--password", POSTGRES.getPassword(),
                "--anchors", repo.toString());
        assertEquals(0, verify.code(), () -> verify.out() + verify.err());
        assertTrue(verify.out().contains("externally anchored"), verify.out());
    }

    @Test
    void verifyFailsWhenAnAnchorIsBeyondTheHead(@TempDir Path tmp) throws Exception {
        DataSource ds = dataSource();
        LedgerMigrations.clean(ds);
        LedgerMigrations.migrate(ds);
        LedgerStore store = new PostgresLedgerStore(ds);
        for (int i = 0; i < 10; i++) {
            store.append(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("p" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i))));
        }
        // Head is now sequence 9. Simulate a rollback: an anchor was published earlier at a HIGHER
        // sequence (the ledger used to be longer). The remaining chain is internally VALID, but the
        // anchor proves truncation — verify must fail (exit 1), not just print.
        Path repo = Files.createDirectories(tmp.resolve("anchors-repo"));
        AnchorLog.append(repo.resolve(AnchorLog.FILE_NAME),
                new Anchor(20, Sha256.hex("phantom-head".getBytes(UTF_8)), "2026-07-06T12:00:00Z", null));

        Run verify = run("verify",
                "--url", POSTGRES.getJdbcUrl(), "--user", POSTGRES.getUsername(), "--password", POSTGRES.getPassword(),
                "--anchors", repo.toString());
        assertEquals(1, verify.code(), () -> verify.out() + verify.err());
        assertTrue(verify.out().contains("CONTRADICTED"), verify.out());
    }
}
