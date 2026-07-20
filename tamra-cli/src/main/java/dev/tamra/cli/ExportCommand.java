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

import dev.tamra.cli.bundle.BundleContents;
import dev.tamra.cli.bundle.BundleWriter;
import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.chain.VerificationResult;
import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.edict.Edict;
import dev.tamra.core.edict.EdictLoader;
import dev.tamra.core.model.Checkpoint;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * {@code tamra export} — produce a signed, portable Agent Tamrapatra for a date range.
 *
 * <p>Reads the events whose timestamp falls in {@code [--from, --to]}, exports the contiguous
 * chain segment they belong to, signs a checkpoint over the segment head with the keystore
 * key, and writes a {@code .tamrapatra} bundle (events, checkpoints, public key, the edict, a
 * manifest, native receipts, and a REPORT.html). The result verifies fully offline with
 * {@code tamra verify --bundle}.
 */
@Command(name = "export", mixinStandardHelpOptions = true,
        description = "Export a signed Agent Tamrapatra bundle for a date range.")
final class ExportCommand implements Callable<Integer> {

    @Option(names = "--from", required = true, paramLabel = "<date>",
            description = "Start of the window, inclusive (YYYY-MM-DD or ISO-8601 UTC).")
    String from;

    @Option(names = "--to", required = true, paramLabel = "<date>",
            description = "End of the window, inclusive (YYYY-MM-DD or ISO-8601 UTC).")
    String to;

    @Option(names = "--edict", defaultValue = "eu-ai-act",
            description = "Edict id to build the report with (default: eu-ai-act).")
    String edictId;

    @Option(names = "--out", required = true, paramLabel = "<file>",
            description = "Output bundle path, e.g. q2.tamrapatra.")
    Path out;

    @Option(names = {"-k", "--keystore"}, defaultValue = "${env:TAMRA_KEYSTORE:-.tamra/keystore}",
            description = "Keystore directory holding the signing key.")
    Path keystore;

    @Option(names = "--url", defaultValue = "${env:TAMRA_DB_URL}", description = "JDBC URL (or env TAMRA_DB_URL).")
    String url;

    @Option(names = "--user", defaultValue = "${env:TAMRA_DB_USER}", description = "Database user.")
    String user;

    @Option(names = "--password", defaultValue = "${env:TAMRA_DB_PASSWORD}", description = "Database password.")
    String password;

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() throws Exception {
        PrintWriter out2 = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();

        if (url == null || url.isBlank()) {
            err.println("no database URL: pass --url or set TAMRA_DB_URL.");
            err.flush();
            return 2;
        }
        String fromIso = normalizeStart(from);
        String toIso = normalizeEnd(to);

        LedgerStore store = new PostgresLedgerStore(DataSources.postgres(url, user, password));
        List<SealedEvent> inWindow = store.readByTimeRange(fromIso, toIso);
        if (inWindow.isEmpty()) {
            err.println("no events found in [" + fromIso + ", " + toIso + "].");
            err.flush();
            return 2;
        }
        // Export the contiguous sequence span the in-window events belong to.
        long firstSeq = inWindow.get(0).event().sequenceNumber();
        long lastSeq = inWindow.get(inWindow.size() - 1).event().sequenceNumber();
        List<SealedEvent> segment = store.readRange(firstSeq, lastSeq);

        VerificationResult check = HashChain.verifySegment(segment);
        if (!check.valid()) {
            err.println("refusing to export: the source chain is broken at sequence " + check.brokenSequence()
                    + " (" + check.detail() + ")");
            err.flush();
            return 1;
        }

        String edictYaml = readEdictYaml(edictId);
        Edict edict = EdictLoader.load(new ByteArrayInputStream(edictYaml.getBytes(StandardCharsets.UTF_8)));

        Ed25519Signer signer = loadSigner();
        SealedEvent head = segment.get(segment.size() - 1);
        Checkpoint checkpoint = Checkpoint.of(head.event().sequenceNumber(), head.contentHash(), Instant.now());
        SignedCheckpoint signed = SignedCheckpoint.sign(checkpoint, signer);

        BundleContents contents = new BundleContents(
                segment,
                List.of(signed),
                signer.publicKeyPem(),
                edict,
                edictYaml,
                fromIso,
                toIso,
                EvidenceEvent.formatTimestamp(Instant.now()));
        BundleWriter.write(out, contents, signer);

        out2.println("✓ Wrote " + out);
        out2.printf("  events:   %d (sequence %d to %d)%n", segment.size(), firstSeq, lastSeq);
        out2.printf("  edict:    %s v%s%n", edict.id(), edict.version());
        out2.printf("  head:     %s%n", head.contentHash());
        out2.println("  signed:   checkpoint over the segment head (" + signer.algorithm() + ")");
        out2.flush();
        return 0;
    }

    private Ed25519Signer loadSigner() throws Exception {
        Path privateKey = keystore.resolve("ed25519-private.pem");
        if (!Files.isRegularFile(privateKey)) {
            throw new IllegalStateException("no signing key at " + privateKey
                    + "; generate one with: tamra keygen --keystore " + keystore);
        }
        return Ed25519Signer.fromPrivateKeyPem(Files.readString(privateKey));
    }

    private static String readEdictYaml(String id) throws Exception {
        String resource = "/edicts/" + id + ".edict.yaml";
        try (InputStream in = ExportCommand.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalArgumentException("no built-in edict named '" + id + "'");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String normalizeStart(String value) {
        return value.contains("T") ? value : value + "T00:00:00Z";
    }

    private static String normalizeEnd(String value) {
        return value.contains("T") ? value : value + "T23:59:59.999Z";
    }
}
