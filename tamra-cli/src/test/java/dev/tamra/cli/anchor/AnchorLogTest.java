package dev.tamra.cli.anchor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AnchorLogTest {

    @Test
    void appendsAndReadsBackAnchors(@TempDir Path dir) {
        Path log = dir.resolve(AnchorLog.FILE_NAME);
        AnchorLog.append(log, new Anchor(9L, "a".repeat(64), "2026-07-06T12:00:00Z", null));
        AnchorLog.append(log, new Anchor(19L, "b".repeat(64), "2026-07-06T13:00:00Z", "dG9rZW4="));

        List<Anchor> anchors = AnchorLog.read(log);
        assertEquals(2, anchors.size());
        assertEquals(9L, anchors.get(0).sequence());
        assertEquals(19L, anchors.get(1).sequence());
        assertEquals("dG9rZW4=", anchors.get(1).tsaTokenB64());
    }

    @Test
    void readingAMissingLogReturnsEmpty(@TempDir Path dir) {
        assertTrue(AnchorLog.read(dir.resolve("nope.jsonl")).isEmpty());
    }
}
