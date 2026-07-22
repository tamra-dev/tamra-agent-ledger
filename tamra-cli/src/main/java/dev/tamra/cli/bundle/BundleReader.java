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
package dev.tamra.cli.bundle;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.EvidenceEvent;
import java.io.ByteArrayOutputStream;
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

/** Reads an Agent Tamrapatra bundle written by {@link BundleWriter}. Pure local file I/O. */
public final class BundleReader {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<SignedCheckpoint>> CHECKPOINT_LIST = new TypeReference<>() {};

    // A bundle is often verified from an UNTRUSTED counterparty, so bound how much a malicious
    // .tamrapatra (a zip bomb or an oversized entry) can inflate in memory. Generous for real
    // bundles; a hard stop for hostile ones.
    private static final int MAX_ENTRIES = 64;
    private static final long MAX_ENTRY_BYTES = 256L * 1024 * 1024;   // 256 MiB per entry
    private static final long MAX_TOTAL_BYTES = 512L * 1024 * 1024;   // 512 MiB inflated total

    private BundleReader() {}

    public static Bundle read(Path bundle) throws IOException {
        return read(bundle, MAX_ENTRY_BYTES, MAX_TOTAL_BYTES, MAX_ENTRIES);
    }

    /** Package-private overload with explicit limits, so the caps are unit-testable. */
    static Bundle read(Path bundle, long maxEntryBytes, long maxTotalBytes, int maxEntries) throws IOException {
        Map<String, byte[]> entries = new HashMap<>();
        long total = 0;
        try (InputStream fileIn = Files.newInputStream(bundle);
             ZipInputStream zip = new ZipInputStream(fileIn)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entries.size() >= maxEntries) {
                    throw new IOException("bundle has too many entries (limit " + maxEntries + ")");
                }
                byte[] content = readCapped(zip, maxEntryBytes, entry.getName());
                total += content.length;
                if (total > maxTotalBytes) {
                    throw new IOException("bundle exceeds the maximum uncompressed size ("
                            + maxTotalBytes + " bytes)");
                }
                entries.put(entry.getName(), content);
            }
        }

        byte[] rawManifest = require(entries, BundleWriter.MANIFEST);
        BundleManifest manifest = JSON.readValue(rawManifest, BundleManifest.class);
        String manifestSignatureB64 =
                new String(require(entries, BundleWriter.MANIFEST_SIG), StandardCharsets.UTF_8).trim();
        List<SignedCheckpoint> checkpoints = JSON.readValue(require(entries, BundleWriter.CHECKPOINTS), CHECKPOINT_LIST);
        String publicKeyPem = new String(require(entries, BundleWriter.PUBLIC_KEY), StandardCharsets.UTF_8);
        String edictYaml = new String(require(entries, BundleWriter.EDICT), StandardCharsets.UTF_8);

        List<EvidenceEvent> events = new ArrayList<>();
        String jsonl = new String(require(entries, BundleWriter.EVENTS), StandardCharsets.UTF_8);
        for (String line : jsonl.split("\n")) {
            if (!line.isBlank()) {
                events.add(JSON.readValue(line, EvidenceEvent.class));
            }
        }

        return new Bundle(manifest, rawManifest, manifestSignatureB64, events, checkpoints, publicKeyPem, edictYaml);
    }

    /** Reads a single zip entry, refusing to buffer more than {@code limit} bytes (zip-bomb guard). */
    private static byte[] readCapped(InputStream in, long limit, String name) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long read = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            read += n;
            if (read > limit) {
                throw new IOException("bundle entry '" + name + "' exceeds the maximum size ("
                        + limit + " bytes)");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static byte[] require(Map<String, byte[]> entries, String name) throws IOException {
        byte[] content = entries.get(name);
        if (content == null) {
            throw new IOException("bundle is missing required entry: " + name);
        }
        return content;
    }
}
