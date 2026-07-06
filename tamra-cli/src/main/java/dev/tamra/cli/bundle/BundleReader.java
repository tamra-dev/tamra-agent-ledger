package dev.tamra.cli.bundle;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.EvidenceEvent;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads a provisional Agent Tamrapatra bundle written by {@link BundleWriter}. Pure local
 * file I/O — no network, no database (CLAUDE.md invariant 4).
 */
public final class BundleReader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private BundleReader() {}

    public static Bundle read(Path bundle) throws IOException {
        Map<String, byte[]> entries = new HashMap<>();
        try (InputStream fileIn = Files.newInputStream(bundle);
             ZipInputStream zip = new ZipInputStream(fileIn)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.put(entry.getName(), zip.readAllBytes());
            }
        }

        BundleManifest manifest = parse(entries, BundleWriter.MANIFEST, BundleManifest.class);
        SignedCheckpoint checkpoint = parse(entries, BundleWriter.CHECKPOINT, SignedCheckpoint.class);

        byte[] eventsBytes = require(entries, BundleWriter.EVENTS);
        List<EvidenceEvent> events = new ArrayList<>();
        String text = new String(eventsBytes, StandardCharsets.UTF_8);
        for (String line : text.split("\n")) {
            if (!line.isBlank()) {
                events.add(MAPPER.readValue(line, EvidenceEvent.class));
            }
        }

        return new Bundle(manifest, events, checkpoint);
    }

    private static <T> T parse(Map<String, byte[]> entries, String name, Class<T> type) throws IOException {
        return MAPPER.readValue(require(entries, name), type);
    }

    private static byte[] require(Map<String, byte[]> entries, String name) throws IOException {
        byte[] content = entries.get(name);
        if (content == null) {
            throw new IOException("bundle is missing required entry: " + name);
        }
        return content;
    }
}
