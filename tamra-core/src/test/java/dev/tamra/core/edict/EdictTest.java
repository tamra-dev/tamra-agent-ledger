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
package dev.tamra.core.edict;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EdictTest {

    private static final Edict EU_AI_ACT = EdictLoader.builtIn("eu-ai-act");

    private static EvidenceEvent event(EventType type) {
        return new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                type, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                Sha256.hex("payload".getBytes(UTF_8)), Map.of());
    }

    @Test
    void loadsTheBuiltInEuAiActEdict() {
        assertEquals("eu-ai-act", EU_AI_ACT.id());
        assertTrue(EU_AI_ACT.regulation().name().contains("EU AI Act"));
        assertEquals(6, EU_AI_ACT.retention().minimumMonths());
    }

    @Test
    void mapsLlmAndToolCallsToArticle12AndRetentionToArticle19() {
        List<String> llm = EU_AI_ACT.controlsFor(event(EventType.LLM_CALL));
        assertTrue(llm.contains("Art. 12(1)"), () -> "LLM_CALL -> " + llm);
        assertTrue(llm.contains("Art. 19"), () -> "LLM_CALL -> " + llm);

        List<String> tool = EU_AI_ACT.controlsFor(event(EventType.TOOL_CALL));
        assertTrue(tool.contains("Art. 12(1)"));
    }

    @Test
    void mapsHumanApprovalToArticle14Oversight() {
        List<String> controls = EU_AI_ACT.controlsFor(event(EventType.HUMAN_APPROVAL));
        assertTrue(controls.contains("Art. 14"), () -> "HUMAN_APPROVAL -> " + controls);
        assertTrue(controls.contains("Art. 19"));
    }

    @Test
    void everyEventTypeIsCoveredByAtLeastOneControl() {
        for (EventType type : EventType.values()) {
            assertTrue(!EU_AI_ACT.controlsFor(event(type)).isEmpty(), () -> type + " has no mapped control");
        }
    }

    @Test
    void rejectsAnEdictWithNoRules() {
        String yaml = """
                id: broken
                version: "0.1"
                regulation:
                  name: X
                  reference: Y
                  description: Z
                rules: []
                """;
        assertThrows(RuntimeException.class,
                () -> EdictLoader.load(new ByteArrayInputStream(yaml.getBytes(UTF_8))));
    }

    @Test
    void unknownBuiltInEdictFailsClearly() {
        assertThrows(RuntimeException.class, () -> EdictLoader.builtIn("does-not-exist"));
    }
}
