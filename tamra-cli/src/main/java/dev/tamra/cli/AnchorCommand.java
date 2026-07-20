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

import dev.tamra.cli.anchor.Anchor;
import dev.tamra.cli.anchor.AnchorLog;
import dev.tamra.cli.anchor.GitAnchor;
import dev.tamra.cli.anchor.TsaClient;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.store.ChainHead;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.concurrent.Callable;
import org.bouncycastle.tsp.TimeStampRequest;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * {@code tamra anchor} — publish the current chain head to a git repository and/or an RFC 3161
 * timestamp authority, so the head is recorded somewhere the operator does not control. This
 * closes the "a root user recomputed the entire chain" hole. Anchoring is the only component
 * allowed to reach the network, and only when explicitly invoked (CLAUDE.md invariant 4).
 */
@Command(name = "anchor", mixinStandardHelpOptions = true,
        description = "Publish the chain head to a git repo and/or an RFC 3161 timestamp authority.")
final class AnchorCommand implements Callable<Integer> {

    @Option(names = "--git", paramLabel = "<dir>",
            description = "Git repository directory; appends and commits anchors.jsonl.")
    Path git;

    @Option(names = "--tsa", paramLabel = "<url>",
            description = "RFC 3161 Time-Stamp Authority URL to timestamp the head hash.")
    String tsa;

    @Option(names = "--push", description = "git push after committing (requires a configured remote).")
    boolean push;

    @Option(names = "--url", defaultValue = "${env:TAMRA_DB_URL}", description = "JDBC URL (or env TAMRA_DB_URL).")
    String url;

    @Option(names = "--user", defaultValue = "${env:TAMRA_DB_USER}", description = "Database user.")
    String user;

    @Option(names = "--password", defaultValue = "${env:TAMRA_DB_PASSWORD}", description = "Database password.")
    String password;

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();

        if (git == null && tsa == null) {
            err.println("nothing to do: specify --git <dir> and/or --tsa <url>.");
            err.flush();
            return 2;
        }
        if (url == null || url.isBlank()) {
            err.println("no database URL: pass --url or set TAMRA_DB_URL.");
            err.flush();
            return 2;
        }

        LedgerStore store = new PostgresLedgerStore(DataSources.postgres(url, user, password));
        ChainHead head = store.head();
        if (head.sequence() < 0) {
            err.println("ledger is empty — nothing to anchor.");
            err.flush();
            return 2;
        }

        String anchoredAt = EvidenceEvent.formatTimestamp(Instant.now());
        String tsaTokenB64 = null;
        if (tsa != null) {
            TimeStampRequest request = TsaClient.request(HexFormat.of().parseHex(head.hash()));
            byte[] token = TsaClient.timestamp(request, tsa);
            tsaTokenB64 = Base64.getEncoder().encodeToString(token);
            out.println("  timestamped by TSA " + tsa);
        }

        Anchor anchor = new Anchor(head.sequence(), head.hash(), anchoredAt, tsaTokenB64);
        if (git != null) {
            AnchorLog.append(git.resolve(AnchorLog.FILE_NAME), anchor);
            GitAnchor.commit(git, head.sequence(), push);
            out.println("  committed anchor to git repo " + git + (push ? " (pushed to remote)" : ""));
        }

        out.println("✓ Anchored chain head at sequence " + head.sequence());
        out.println("  hash: " + head.hash());
        out.flush();
        return 0;
    }
}
