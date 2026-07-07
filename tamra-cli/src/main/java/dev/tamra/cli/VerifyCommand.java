package dev.tamra.cli;

import dev.tamra.cli.anchor.Anchor;
import dev.tamra.cli.anchor.AnchorLog;
import dev.tamra.cli.bundle.Bundle;
import dev.tamra.cli.bundle.BundleReader;
import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.chain.VerificationResult;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.edict.Edict;
import dev.tamra.core.edict.EdictLoader;
import dev.tamra.store.ChainHead;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.ByteArrayInputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * {@code tamra verify} — walk a ledger's hash chain and report {@code VALID} or the first
 * broken sequence number. Against a live database ({@code --url}) or, with {@code --bundle},
 * an exported Agent Tamrapatra fully offline (no database, no network — CLAUDE.md invariant 4).
 *
 * <p>Exit codes: {@code 0} valid, {@code 1} broken/invalid, {@code 2} usage error,
 * {@code 3} operational failure.
 */
@Command(name = "verify",
        description = "Verify a ledger hash chain against the database, or an exported bundle offline.")
final class VerifyCommand implements Callable<Integer> {

    @Option(names = "--bundle", paramLabel = "<file>",
            description = "Verify an exported .tamrapatra bundle offline (no database).")
    Path bundle;

    @Option(names = "--url", defaultValue = "${env:TAMRA_DB_URL}",
            description = "JDBC URL of the ledger database (or env TAMRA_DB_URL).")
    String url;

    @Option(names = "--user", defaultValue = "${env:TAMRA_DB_USER}",
            description = "Database user (or env TAMRA_DB_USER).")
    String user;

    @Option(names = "--password", defaultValue = "${env:TAMRA_DB_PASSWORD}",
            description = "Database password (or env TAMRA_DB_PASSWORD).")
    String password;

    @Option(names = "--anchors", paramLabel = "<dir>",
            description = "Git repo directory with an anchors.jsonl to cross-check the head against.")
    Path anchors;

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        try {
            return bundle != null ? verifyBundle(out) : verifyDatabase(out, err);
        } catch (Exception e) {
            err.println("verify failed: " + e.getMessage());
            err.flush();
            return 3;
        }
    }

    private Integer verifyDatabase(PrintWriter out, PrintWriter err) {
        if (url == null || url.isBlank()) {
            err.println("no database URL: pass --url or set TAMRA_DB_URL (or use --bundle for offline verification).");
            err.flush();
            return 2;
        }
        LedgerStore store = new PostgresLedgerStore(DataSources.postgres(url, user, password));
        ChainHead head = store.head();
        if (head.sequence() < 0) {
            out.println("Ledger is empty — nothing to verify.");
            out.flush();
            return 0;
        }
        List<SealedEvent> events = store.readRange(0, head.sequence());
        VerificationResult result = HashChain.verifyChain(events);
        if (!result.valid()) {
            return Report.broken(out, result.brokenSequence(), result.detail());
        }
        SealedEvent last = events.get(events.size() - 1);
        if (last.event().sequenceNumber() != head.sequence() || !last.contentHash().equals(head.hash())) {
            return Report.broken(out, head.sequence(),
                    "chain head pointer does not match the sealed events (possible truncation)");
        }
        int code = Report.valid(out, events.size(), head.sequence(), head.hash());
        if (anchors != null) {
            reportAnchorStatus(out, head);
        }
        return code;
    }

    private void reportAnchorStatus(PrintWriter out, ChainHead head) {
        List<Anchor> log = AnchorLog.read(anchors.resolve(AnchorLog.FILE_NAME));
        if (log.isEmpty()) {
            out.println("  anchors:       none found in " + anchors);
        } else if (log.stream().anyMatch(a -> a.sequence() == head.sequence() && a.hash().equals(head.hash()))) {
            out.println("  anchors:       current head is externally anchored");
        } else {
            out.println("  anchors:       current head NOT yet anchored (latest anchor: sequence "
                    + log.get(log.size() - 1).sequence() + ")");
        }
        out.flush();
    }

    private Integer verifyBundle(PrintWriter out) throws Exception {
        Bundle b = BundleReader.read(bundle);
        List<SealedEvent> sealed = b.events().stream().map(SealedEvent::seal).toList();
        if (sealed.isEmpty()) {
            return Report.broken(out, -1, "bundle contains no events");
        }

        // 1. The exported segment must be internally consistent.
        VerificationResult result = HashChain.verifySegment(sealed);
        if (!result.valid()) {
            return Report.broken(out, result.brokenSequence(), result.detail());
        }

        // 2. Every checkpoint signature must verify (offline, using the bundle's own public key).
        for (SignedCheckpoint checkpoint : b.checkpoints()) {
            if (!checkpoint.verify()) {
                out.println("✗ Chain BROKEN: a checkpoint signature is INVALID");
                out.flush();
                return 1;
            }
        }

        // 3. A signed checkpoint must attest the segment's head event.
        SealedEvent head = sealed.get(sealed.size() - 1);
        boolean attested = b.checkpoints().stream().anyMatch(cp ->
                cp.checkpoint().chainHeadSequence() == head.event().sequenceNumber()
                        && cp.checkpoint().chainHeadHash().equals(head.contentHash()));
        if (!attested) {
            return Report.broken(out, head.event().sequenceNumber(),
                    "no signed checkpoint attests the bundle's head event");
        }

        Edict edict = EdictLoader.load(new ByteArrayInputStream(b.edictYaml().getBytes(StandardCharsets.UTF_8)));
        out.println("✓ Checkpoint signature verified (" + b.checkpoints().get(0).signatureAlgorithm() + ")");
        out.println("  edict:  " + edict.id() + " v" + edict.version() + " (" + edict.regulation().name() + ")");
        return Report.valid(out, sealed.size(), head.event().sequenceNumber(), head.contentHash());
    }
}
