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
import dev.tamra.cli.anchor.TsaClient;
import dev.tamra.cli.bundle.Bundle;
import dev.tamra.cli.bundle.BundleReader;
import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.chain.VerificationResult;
import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.edict.Edict;
import dev.tamra.core.edict.EdictLoader;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.ChainHead;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.ByteArrayInputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * {@code tamra verify} — walk a ledger's hash chain and report {@code VALID} or the first
 * broken sequence number. Against a live database ({@code --url}) or, with {@code --bundle},
 * an exported Agent Tamrapatra fully offline (no database, no network — invariant 4).
 *
 * <p>Exit codes: {@code 0} valid, {@code 1} broken/invalid, {@code 2} usage error,
 * {@code 3} operational failure.
 */
@Command(name = "verify", mixinStandardHelpOptions = true,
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

    @Option(names = "--pubkey", paramLabel = "<file>",
            description = "With --bundle: pin the expected signer public key (PEM); fail if the bundle's key differs.")
    Path pubkey;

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
        if (anchors != null && reportAnchorStatus(out, head.sequence(), head.hash())) {
            // The chain is internally valid, but a published anchor proves it was truncated or
            // rewritten — fail so a scheduled `verify --anchors` catches it (exit 1), not just log.
            return 1;
        }
        return code;
    }

    /**
     * Cross-checks the head against published anchors. Returns {@code true} if an anchor
     * CONTRADICTS the head — an anchor beyond the current head (the ledger was truncated / rolled
     * back) or a different hash at the head's own sequence (the head was rewritten) — which is
     * proof of tampering, so the caller fails (exit 1) rather than only printing. Returns
     * {@code false} otherwise, including when the head is simply not yet anchored (the head
     * legitimately runs ahead of periodic anchoring — not a contradiction).
     */
    private boolean reportAnchorStatus(PrintWriter out, long sequence, String hash) {
        List<Anchor> log = AnchorLog.read(anchors.resolve(AnchorLog.FILE_NAME));
        if (log.isEmpty()) {
            out.println("  anchors:       none found in " + anchors);
            out.flush();
            return false;
        }
        long latestAnchored = log.stream().mapToLong(Anchor::sequence).max().orElse(-1);
        if (latestAnchored > sequence) {
            out.println("  anchors:       ✗ CONTRADICTED — sequence " + latestAnchored
                    + " was externally anchored, but the current head is only " + sequence
                    + " (the ledger was truncated or rolled back)");
            out.flush();
            return true;
        }
        if (log.stream().anyMatch(a -> a.sequence() == sequence && !a.hash().equals(hash))) {
            out.println("  anchors:       ✗ CONTRADICTED — the head at sequence " + sequence
                    + " does not match its externally anchored hash (the head was rewritten)");
            out.flush();
            return true;
        }
        Anchor match = log.stream()
                .filter(a -> a.sequence() == sequence && a.hash().equals(hash))
                .reduce((first, second) -> second) // the most recent match
                .orElse(null);
        if (match == null) {
            out.println("  anchors:       head not yet anchored (latest anchor: sequence " + latestAnchored + ")");
            out.flush();
            return false;
        }
        out.println("  anchors:       head is externally anchored");
        if (match.tsaTokenB64() != null && !match.tsaTokenB64().isBlank()) {
            try {
                Instant timestamp = TsaClient.verifyToken(
                        Base64.getDecoder().decode(match.tsaTokenB64()), HexFormat.of().parseHex(hash));
                out.println("  tsa:           RFC 3161 timestamp valid — TSA-dated " + timestamp);
            } catch (RuntimeException invalid) {
                out.println("  tsa:           timestamp token INVALID: " + invalid.getMessage());
            }
        }
        out.flush();
        return false;
    }

    private Integer verifyBundle(PrintWriter out) throws Exception {
        Bundle b = BundleReader.read(bundle);
        List<SealedEvent> sealed = b.events().stream().map(SealedEvent::seal).toList();
        if (sealed.isEmpty()) {
            return Report.broken(out, -1, "bundle contains no events");
        }
        SealedEvent head = sealed.get(sealed.size() - 1);

        // ── Signatures & trust ─────────────────────────────────────────────────────────────
        // Verified FIRST and reported before the chain walk: the manifest signature covers the
        // manifest (head, window, edict), not events.jsonl — so it stays valid even if events
        // were tampered. Printing the verdict here means a broken bundle still shows, honestly,
        // that its signature is genuine and who signed it.
        String signerFingerprint = Ed25519Signer.fingerprintOf(b.publicKeyPem());
        Ed25519Signer verifier = Ed25519Signer.fromPublicKeyPem(b.publicKeyPem());

        if (!verifier.verify(b.rawManifest(), Base64.getDecoder().decode(b.manifestSignatureB64()))) {
            return Report.broken(out, head.event().sequenceNumber(), "manifest signature is INVALID");
        }
        String edictHash = Sha256.hex(b.edictYaml().getBytes(StandardCharsets.UTF_8));
        if (!edictHash.equals(b.manifest().edictSha256())) {
            return Report.broken(out, head.event().sequenceNumber(), "edict.yaml does not match the signed manifest");
        }
        for (SignedCheckpoint checkpoint : b.checkpoints()) {
            if (!checkpoint.verify()) {
                out.println("✗ Chain BROKEN: a checkpoint signature is INVALID");
                out.flush();
                return 1;
            }
            if (!Ed25519Signer.fingerprintOf(checkpoint.publicKeyPem()).equals(signerFingerprint)) {
                return Report.broken(out, head.event().sequenceNumber(),
                        "a checkpoint is signed by a different key than the manifest");
            }
        }
        // Key pinning: the checks above prove the bundle is signed by SOME key; authenticity
        // requires that key to be the operator's — pin it if given.
        boolean pinned = false;
        if (pubkey != null) {
            String pinnedFingerprint = Ed25519Signer.fingerprintOf(Files.readString(pubkey));
            if (!pinnedFingerprint.equals(signerFingerprint)) {
                out.println("✗ Chain BROKEN: bundle is signed by an UNTRUSTED key");
                out.println("  expected (pinned): " + pinnedFingerprint);
                out.println("  bundle signer:     " + signerFingerprint);
                out.flush();
                return 1;
            }
            pinned = true;
        }

        Edict edict = EdictLoader.load(new ByteArrayInputStream(b.edictYaml().getBytes(StandardCharsets.UTF_8)));
        out.println("✓ Signatures verified (" + b.checkpoints().get(0).signatureAlgorithm() + ")");
        out.println("  edict:      " + edict.id() + " v" + edict.version() + " (" + edict.regulation().name() + ")");
        out.println("  signer key: " + signerFingerprint
                + (pinned ? " (pinned — matches)" : " (NOT pinned — compare against the operator's key out of band)"));

        // ── Chain integrity, and its binding to the signed manifest ────────────────────────
        VerificationResult result = HashChain.verifySegment(sealed);
        if (!result.valid()) {
            return Report.broken(out, result.brokenSequence(), result.detail());
        }
        if (head.event().sequenceNumber() != b.manifest().chainHeadSequence()
                || !head.contentHash().equals(b.manifest().chainHeadHash())) {
            return Report.broken(out, head.event().sequenceNumber(), "events do not match the signed manifest head");
        }
        // The manifest also signs the window's start and size — check them, so events cannot be
        // dropped from the FRONT of a bundle (the head still matches, the remaining chain is still
        // contiguous) and pass as VALID.
        if (sealed.size() != b.manifest().eventCount()
                || sealed.get(0).event().sequenceNumber() != b.manifest().firstSequence()) {
            return Report.broken(out, head.event().sequenceNumber(),
                    "events do not match the signed manifest window (expected " + b.manifest().eventCount()
                            + " events from sequence " + b.manifest().firstSequence() + ")");
        }
        boolean attested = b.checkpoints().stream().anyMatch(cp ->
                cp.checkpoint().chainHeadSequence() == head.event().sequenceNumber()
                        && cp.checkpoint().chainHeadHash().equals(head.contentHash()));
        if (!attested) {
            return Report.broken(out, head.event().sequenceNumber(),
                    "no signed checkpoint attests the bundle's head event");
        }

        if (anchors != null && reportAnchorStatus(out, head.event().sequenceNumber(), head.contentHash())) {
            return 1; // a published anchor proves the bundle's chain was truncated or rewritten
        }
        return Report.valid(out, sealed.size(), head.event().sequenceNumber(), head.contentHash());
    }
}
