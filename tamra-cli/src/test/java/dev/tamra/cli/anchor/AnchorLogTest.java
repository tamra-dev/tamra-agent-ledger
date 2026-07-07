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
