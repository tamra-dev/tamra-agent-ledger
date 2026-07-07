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
package dev.tamra.cli.anchor;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * An append-only log of {@link Anchor}s, stored as JSON lines in a file (conventionally
 * {@code anchors.jsonl} inside a git repository). New anchors are appended; existing lines are
 * never rewritten.
 */
public final class AnchorLog {

    public static final String FILE_NAME = "anchors.jsonl";

    private static final ObjectMapper JSON = new ObjectMapper();

    private AnchorLog() {}

    /** Appends an anchor as a new JSON line, creating the file if needed. */
    public static void append(Path file, Anchor anchor) {
        try {
            String line = JSON.writeValueAsString(anchor) + "\n";
            Files.writeString(file, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("failed to append anchor to " + file, e);
        }
    }

    /** Reads all anchors from the log, or an empty list if the file does not exist. */
    public static List<Anchor> read(Path file) {
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        try {
            List<Anchor> anchors = new ArrayList<>();
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (!line.isBlank()) {
                    anchors.add(JSON.readValue(line, Anchor.class));
                }
            }
            return anchors;
        } catch (IOException e) {
            throw new UncheckedIOException("failed to read anchors from " + file, e);
        }
    }
}
