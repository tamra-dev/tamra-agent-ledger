package dev.tamra.cli;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.cli.bundle.BundleWriter;
import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.crypto.SignedCheckpoint;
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
        List<SealedEvent> sealed = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            sealed.add(chain.append(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("payload-" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i)))));
        }
        Ed25519Signer signer = Ed25519Signer.generate();
        Checkpoint checkpoint = Checkpoint.of(chain.headSequence(), chain.headHash(), Instant.parse("2026-07-06T12:00:00Z"));
        SignedCheckpoint signed = SignedCheckpoint.sign(checkpoint, signer);

        Path bundle = dir.resolve("ledger.tamrapatra");
        BundleWriter.write(bundle, sealed, signed);
        return bundle;
    }

    @Test
    void verifiesAValidBundleOffline(@TempDir Path dir) throws Exception {
        Path bundle = writeBundle(dir);

        Run run = run("verify", "--bundle", bundle.toString());

        assertEquals(0, run.code(), () -> run.out() + run.err());
        assertTrue(run.out().contains("VALID"), "should report VALID");
    }

    @Test
    void detectsTamperingInAnEventLine(@TempDir Path dir) throws Exception {
        Path bundle = writeBundle(dir);
        tamperFirstEventLine(bundle);

        Run run = run("verify", "--bundle", bundle.toString());

        assertEquals(1, run.code());
        assertTrue((run.out() + run.err()).contains("BROKEN"), "should report BROKEN");
    }

    /** Rewrites the zip, editing one event's actor in events.jsonl to simulate post-export tampering. */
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
