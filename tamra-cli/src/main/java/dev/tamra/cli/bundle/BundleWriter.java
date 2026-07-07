package dev.tamra.cli.bundle;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.model.EvidenceEvent;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes an Agent Tamrapatra bundle (a {@code .tamrapatra} zip, format v0.2): the manifest,
 * the events (canonical JSON, one per line), the signed checkpoints, the signing public key,
 * the edict used, native receipts, and a minimal human-readable {@code REPORT.html}. The whole
 * bundle is verifiable offline by {@code tamra verify --bundle}.
 */
public final class BundleWriter {

    static final String MANIFEST = "manifest.json";
    static final String EVENTS = "events.jsonl";
    static final String CHECKPOINTS = "checkpoints.json";
    static final String PUBLIC_KEY = "public-key.pem";
    static final String EDICT = "edict.yaml";
    static final String RECEIPTS = "receipts.jsonl";
    static final String REPORT = "REPORT.html";

    private static final ObjectMapper JSON = new ObjectMapper();

    private BundleWriter() {}

    public static void write(Path bundle, BundleContents contents) throws IOException {
        List<SealedEvent> events = contents.events();
        if (events.isEmpty()) {
            throw new IllegalArgumentException("cannot write an empty bundle");
        }
        SealedEvent last = events.get(events.size() - 1);
        BundleManifest manifest = new BundleManifest(
                BundleManifest.VERSION,
                contents.edict().id(),
                contents.edict().version(),
                contents.fromTimestamp(),
                contents.toTimestamp(),
                events.size(),
                events.get(0).event().sequenceNumber(),
                last.event().sequenceNumber(),
                last.contentHash(),
                contents.createdAt());

        try (OutputStream fileOut = Files.newOutputStream(bundle);
             ZipOutputStream zip = new ZipOutputStream(fileOut)) {
            writeEntry(zip, MANIFEST, JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(manifest));
            writeEntry(zip, EVENTS, eventsJsonl(events));
            writeEntry(zip, CHECKPOINTS, JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(contents.checkpoints()));
            writeEntry(zip, PUBLIC_KEY, contents.publicKeyPem().getBytes(StandardCharsets.UTF_8));
            writeEntry(zip, EDICT, contents.edictYaml().getBytes(StandardCharsets.UTF_8));
            writeEntry(zip, RECEIPTS, receiptsJsonl(events, manifest.chainHeadHash()));
            writeEntry(zip, REPORT, ReportHtml.render(events, contents.edict(), manifest).getBytes(StandardCharsets.UTF_8));
        }
    }

    private static byte[] eventsJsonl(List<SealedEvent> events) {
        StringBuilder sb = new StringBuilder();
        for (SealedEvent sealed : events) {
            sb.append(sealed.event().canonicalJson()).append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Native receipts: one self-describing line per event binding it to its place in the signed
     * chain. Convertible to the IETF agent-evidence draft format (SPEC.md §5); that transform is
     * tracked as follow-up.
     */
    private static byte[] receiptsJsonl(List<SealedEvent> events, String chainHeadHash) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (SealedEvent sealed : events) {
            EvidenceEvent event = sealed.event();
            var receipt = new java.util.LinkedHashMap<String, Object>();
            receipt.put("schemaVersion", "tamra.receipt/v0.1");
            receipt.put("sequenceNumber", event.sequenceNumber());
            receipt.put("contentHash", sealed.contentHash());
            receipt.put("previousHash", event.previousHash());
            receipt.put("chainHeadHash", chainHeadHash);
            sb.append(JSON.writeValueAsString(receipt)).append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void writeEntry(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }
}
