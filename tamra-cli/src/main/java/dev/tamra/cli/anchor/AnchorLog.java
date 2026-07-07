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
