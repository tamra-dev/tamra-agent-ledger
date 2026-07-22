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

import dev.tamra.cli.bundle.BundleContents;
import dev.tamra.cli.bundle.BundleWriter;
import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.edict.Edict;
import dev.tamra.core.edict.EdictLoader;
import dev.tamra.core.model.Checkpoint;
import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VerifyBundleTest {

    private record Run(int code, String out, String err) {}

    private static Run run(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int code = TamraCli.execute(new PrintWriter(out), new PrintWriter(err), args);
        return new Run(code, out.toString(), err.toString());
    }

    private static final String TS = "2026-07-06T12:00:00Z";

    private static List<SealedEvent> buildTwentyEvents() {
        HashChain chain = new HashChain();
        List<SealedEvent> events = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            EventType type = (i % 4 == 0) ? EventType.HUMAN_APPROVAL : EventType.TOOL_CALL;
            events.add(chain.append(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    type, TS, "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("payload-" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i)))));
        }
        return events;
    }

    private static String edictYaml() throws Exception {
        return new String(
                VerifyBundleTest.class.getResourceAsStream("/edicts/eu-ai-act.edict.yaml").readAllBytes(), UTF_8);
    }

    /**
     * Writes a bundle whose manifest is signed by {@code manifestSigner} (and whose
     * {@code public-key.pem} is that key), with the given events and checkpoints — letting a
     * test control the manifest key, the checkpoint key, and which event a checkpoint attests
     * independently.
     */
    private static Path writeBundle(Path dir, String name, Ed25519Signer manifestSigner,
            List<SealedEvent> events, List<SignedCheckpoint> checkpoints) throws Exception {
        Path bundle = dir.resolve(name);
        BundleWriter.write(bundle, new BundleContents(events, checkpoints, manifestSigner.publicKeyPem(),
                EdictLoader.builtIn("eu-ai-act"), edictYaml(),
                "2026-04-01T00:00:00Z", "2026-06-30T23:59:59.999Z", TS), manifestSigner);
        return bundle;
    }

    private static Path writeBundleSignedBy(Path dir, Ed25519Signer signer, String name) throws Exception {
        List<SealedEvent> events = buildTwentyEvents();
        SealedEvent head = events.get(events.size() - 1);
        SignedCheckpoint signed = SignedCheckpoint.sign(
                Checkpoint.of(head.event().sequenceNumber(), head.contentHash(), Instant.parse(TS)), signer);
        return writeBundle(dir, name, signer, events, List.of(signed));
    }

    @Test
    void verifiesAValidBundleOffline(@TempDir Path dir) throws Exception {
        Path bundle = writeBundleSignedBy(dir, Ed25519Signer.generate(), "q2.tamrapatra");
        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(0, run.code(), () -> run.out() + run.err());
        assertTrue(run.out().contains("VALID"));
        assertTrue(run.out().contains("eu-ai-act"));
        assertTrue(run.out().contains("NOT pinned"), "should honestly say the key is unpinned");
    }

    @Test
    void acceptsABundleWhosePinnedKeyMatches(@TempDir Path dir) throws Exception {
        Ed25519Signer signer = Ed25519Signer.generate();
        Path bundle = writeBundleSignedBy(dir, signer, "q2.tamrapatra");
        Path pub = dir.resolve("trusted.pub.pem");
        Files.writeString(pub, signer.publicKeyPem());

        Run run = run("verify", "--bundle", bundle.toString(), "--pubkey", pub.toString());
        assertEquals(0, run.code(), () -> run.out() + run.err());
        assertTrue(run.out().contains("pinned — matches"));
    }

    @Test
    void rejectsAReSignedForgeryWhenTheKeyIsPinned(@TempDir Path dir) throws Exception {
        // Attacker builds a perfectly self-consistent bundle, signed with THEIR own key.
        Path forged = writeBundleSignedBy(dir, Ed25519Signer.generate(), "forged.tamrapatra");
        // The auditor pins the operator's real (different) key.
        Path operatorPub = dir.resolve("operator.pub.pem");
        Files.writeString(operatorPub, Ed25519Signer.generate().publicKeyPem());

        Run run = run("verify", "--bundle", forged.toString(), "--pubkey", operatorPub.toString());
        assertEquals(1, run.code());
        assertTrue(run.out().contains("UNTRUSTED"), run.out());
    }

    @Test
    void detectsTamperingInAnEventLine(@TempDir Path dir) throws Exception {
        Path bundle = writeBundleSignedBy(dir, Ed25519Signer.generate(), "q2.tamrapatra");
        tamperEntry(bundle, "events.jsonl", s -> s.replaceFirst("agent://demo", "agent://hackr"));
        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("BROKEN"));
    }

    @Test
    void detectsASwappedEdict(@TempDir Path dir) throws Exception {
        Path bundle = writeBundleSignedBy(dir, Ed25519Signer.generate(), "q2.tamrapatra");
        // Swap the edict for a modified one — the signed manifest's edict hash no longer matches.
        tamperEntry(bundle, "edict.yaml", s -> s.replace("EU AI Act", "Weakened Act"));
        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("edict.yaml does not match"), run.out());
    }

    @Test
    void detectsASwappedPublicKey(@TempDir Path dir) throws Exception {
        Path bundle = writeBundleSignedBy(dir, Ed25519Signer.generate(), "q2.tamrapatra");
        // Swap in a different public key but keep the original manifest signature: the signature
        // no longer verifies under the presented key.
        String otherKey = Ed25519Signer.generate().publicKeyPem();
        tamperEntry(bundle, "public-key.pem", s -> otherKey);
        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("manifest signature is INVALID"), run.out());
    }

    @Test
    void detectsATamperedManifest(@TempDir Path dir) throws Exception {
        Path bundle = writeBundleSignedBy(dir, Ed25519Signer.generate(), "q2.tamrapatra");
        // Alter the signed window inside the manifest; the bytes no longer match the signature.
        tamperEntry(bundle, "manifest.json", s -> s.replace("2026-04-01T00:00:00Z", "2025-01-01T00:00:00Z"));
        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("manifest signature is INVALID"), run.out());
    }

    @Test
    void detectsACheckpointSignedByADifferentKeyThanTheManifest(@TempDir Path dir) throws Exception {
        Ed25519Signer manifestSigner = Ed25519Signer.generate();
        Ed25519Signer strayKey = Ed25519Signer.generate();
        List<SealedEvent> events = buildTwentyEvents();
        SealedEvent head = events.get(events.size() - 1);
        // The checkpoint correctly attests the head, but is signed by a key other than the manifest's.
        SignedCheckpoint stray = SignedCheckpoint.sign(
                Checkpoint.of(head.event().sequenceNumber(), head.contentHash(), Instant.parse(TS)), strayKey);
        Path bundle = writeBundle(dir, "mismatch.tamrapatra", manifestSigner, events, List.of(stray));

        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("different key than the manifest"), run.out());
    }

    @Test
    void detectsAHeadNotAttestedByAnyCheckpoint(@TempDir Path dir) throws Exception {
        Ed25519Signer signer = Ed25519Signer.generate();
        List<SealedEvent> events = buildTwentyEvents();
        SealedEvent notHead = events.get(10);
        // A checkpoint signed by the right key, but attesting a mid-chain event instead of the head.
        SignedCheckpoint wrong = SignedCheckpoint.sign(
                Checkpoint.of(notHead.event().sequenceNumber(), notHead.contentHash(), Instant.parse(TS)), signer);
        Path bundle = writeBundle(dir, "unattested.tamrapatra", signer, events, List.of(wrong));

        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("no signed checkpoint attests the bundle's head"), run.out());
    }

    @Test
    void detectsFrontTruncationAgainstTheSignedWindow(@TempDir Path dir) throws Exception {
        Path bundle = writeBundleSignedBy(dir, Ed25519Signer.generate(), "q2.tamrapatra");
        // Drop the FIRST event line. The remaining events are still a contiguous chain and the
        // head still matches the manifest — but the manifest's firstSequence/eventCount don't.
        tamperEntry(bundle, "events.jsonl", s -> s.substring(s.indexOf('\n') + 1));
        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("manifest window"), run.out());
    }

    private static void tamperEntry(Path bundle, String name, UnaryOperator<String> transform) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(bundle))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                entries.put(e.getName(), zin.readAllBytes());
            }
        }
        entries.put(name, transform.apply(new String(entries.get(name), UTF_8)).getBytes(UTF_8));
        try (ZipOutputStream zout = new ZipOutputStream(Files.newOutputStream(bundle))) {
            for (var entry : entries.entrySet()) {
                zout.putNextEntry(new ZipEntry(entry.getKey()));
                zout.write(entry.getValue());
                zout.closeEntry();
            }
        }
    }
}
