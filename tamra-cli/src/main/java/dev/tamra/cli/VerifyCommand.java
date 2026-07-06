package dev.tamra.cli;

import dev.tamra.cli.bundle.Bundle;
import dev.tamra.cli.bundle.BundleReader;
import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.chain.VerificationResult;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.store.ChainHead;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import javax.sql.DataSource;
import org.postgresql.ds.PGSimpleDataSource;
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
        LedgerStore store = new PostgresLedgerStore(dataSource());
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
        return Report.valid(out, events.size(), head.sequence(), head.hash());
    }

    private Integer verifyBundle(PrintWriter out) throws Exception {
        Bundle b = BundleReader.read(bundle);
        List<SealedEvent> sealed = b.events().stream().map(SealedEvent::seal).toList();

        VerificationResult result = HashChain.verifyChain(sealed);
        if (!result.valid()) {
            return Report.broken(out, result.brokenSequence(), result.detail());
        }

        SignedCheckpoint checkpoint = b.checkpoint();
        if (!checkpoint.verify()) {
            out.println("✗ Chain BROKEN: checkpoint signature is INVALID");
            out.flush();
            return 1;
        }
        if (!sealed.isEmpty()) {
            SealedEvent last = sealed.get(sealed.size() - 1);
            if (last.event().sequenceNumber() != checkpoint.checkpoint().chainHeadSequence()
                    || !last.contentHash().equals(checkpoint.checkpoint().chainHeadHash())) {
                return Report.broken(out, last.event().sequenceNumber(),
                        "signed checkpoint does not attest this bundle's chain head");
            }
        }
        out.println("✓ Checkpoint signature verified (" + checkpoint.signatureAlgorithm() + ")");
        return Report.valid(out, sealed.size(),
                checkpoint.checkpoint().chainHeadSequence(), checkpoint.checkpoint().chainHeadHash());
    }

    private DataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(url);
        if (user != null && !user.isBlank()) {
            ds.setUser(user);
        }
        if (password != null) {
            ds.setPassword(password);
        }
        return ds;
    }
}
