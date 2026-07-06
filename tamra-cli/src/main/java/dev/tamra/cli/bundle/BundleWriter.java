package dev.tamra.cli.bundle;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.EvidenceEvent;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a provisional Agent Tamrapatra bundle: a zip of {@code manifest.json},
 * {@code events.jsonl} (one canonical event per line, in sequence order), and
 * {@code checkpoint.json} (the signed chain-head checkpoint). This is enough for
 * {@code tamra verify --bundle} to verify a ledger fully offline; the export command
 * (Milestone 3) reuses and extends this layout.
 */
public final class BundleWriter {

    static final String MANIFEST = "manifest.json";
    static final String EVENTS = "events.jsonl";
    static final String CHECKPOINT = "checkpoint.json";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private BundleWriter() {}

    public static void write(Path bundle, List<SealedEvent> events, SignedCheckpoint checkpoint) throws IOException {
        BundleManifest manifest = new BundleManifest(
                BundleManifest.VERSION,
                events.size(),
                DateTimeFormatter.ISO_INSTANT.format(Instant.now()));

        try (OutputStream fileOut = Files.newOutputStream(bundle);
             ZipOutputStream zip = new ZipOutputStream(fileOut)) {

            writeEntry(zip, MANIFEST, MAPPER.writeValueAsBytes(manifest));

            StringBuilder jsonl = new StringBuilder();
            for (SealedEvent sealed : events) {
                EvidenceEvent event = sealed.event();
                jsonl.append(event.canonicalJson()).append('\n');
            }
            writeEntry(zip, EVENTS, jsonl.toString().getBytes(StandardCharsets.UTF_8));

            writeEntry(zip, CHECKPOINT, MAPPER.writeValueAsBytes(checkpoint));
        }
    }

    private static void writeEntry(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }
}
