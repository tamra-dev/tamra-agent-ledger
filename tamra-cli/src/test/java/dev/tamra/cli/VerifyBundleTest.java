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
import java.util.List;
import java.util.Map;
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

    private static Path writeBundle(Path dir) throws Exception {
        HashChain chain = new HashChain();
        List<SealedEvent> events = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            EventType type = (i % 4 == 0) ? EventType.HUMAN_APPROVAL : EventType.TOOL_CALL;
            events.add(chain.append(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    type, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("payload-" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i)))));
        }
        Ed25519Signer signer = Ed25519Signer.generate();
        SealedEvent head = events.get(events.size() - 1);
        SignedCheckpoint signed = SignedCheckpoint.sign(
                Checkpoint.of(head.event().sequenceNumber(), head.contentHash(), Instant.parse("2026-07-06T12:00:00Z")),
                signer);

        String edictYaml = new String(
                VerifyBundleTest.class.getResourceAsStream("/edicts/eu-ai-act.edict.yaml").readAllBytes(), UTF_8);
        Edict edict = EdictLoader.builtIn("eu-ai-act");

        Path bundle = dir.resolve("q2.tamrapatra");
        BundleWriter.write(bundle, new BundleContents(events, List.of(signed), signer.publicKeyPem(),
                edict, edictYaml, "2026-04-01T00:00:00Z", "2026-06-30T23:59:59.999Z", "2026-07-06T12:00:00Z"));
        return bundle;
    }

    @Test
    void verifiesAValidBundleOffline(@TempDir Path dir) throws Exception {
        Run run = run("verify", "--bundle", writeBundle(dir).toString());
        assertEquals(0, run.code(), () -> run.out() + run.err());
        assertTrue(run.out().contains("VALID"));
        assertTrue(run.out().contains("eu-ai-act"), "should name the edict");
    }

    @Test
    void detectsTamperingInAnEventLine(@TempDir Path dir) throws Exception {
        Path bundle = writeBundle(dir);
        tamperFirstEventLine(bundle);
        Run run = run("verify", "--bundle", bundle.toString());
        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("BROKEN"));
    }

    private static void tamperFirstEventLine(Path bundle) throws Exception {
        var entries = new java.util.LinkedHashMap<String, byte[]>();
        try (var zin = new java.util.zip.ZipInputStream(Files.newInputStream(bundle))) {
            java.util.zip.ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                entries.put(e.getName(), zin.readAllBytes());
            }
        }
        String events = new String(entries.get("events.jsonl"), UTF_8).replaceFirst("agent://demo", "agent://hackr");
        entries.put("events.jsonl", events.getBytes(UTF_8));
        try (var zout = new java.util.zip.ZipOutputStream(Files.newOutputStream(bundle))) {
            for (var entry : entries.entrySet()) {
                zout.putNextEntry(new java.util.zip.ZipEntry(entry.getKey()));
                zout.write(entry.getValue());
                zout.closeEntry();
            }
        }
    }
}
