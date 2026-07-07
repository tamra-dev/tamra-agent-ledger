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

    private static byte[] require(Map<String, byte[]> entries, String name) throws IOException {
        byte[] content = entries.get(name);
        if (content == null) {
            throw new IOException("bundle is missing required entry: " + name);
        }
        return content;
    }
}
