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
package dev.tamra.core.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;

class EvidenceEventTest {

    private static EvidenceEvent baseline() {
        // Attributes deliberately supplied out of canonical order to prove sorting.
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("tool", "search");
        attrs.put("model", "gpt");
        return new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION,
                1L,
                EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.TOOL_CALL,
                "2026-07-06T12:00:00Z",
                "agent://demo",
                "sess-1",
                "trace-1",
                "abc123",
                attrs);
    }

    @Test
    void canonicalJsonMatchesFrozenGoldenVector() {
        String expected = "{"
                + "\"actor\":\"agent://demo\","
                + "\"attributes\":{\"model\":\"gpt\",\"tool\":\"search\"},"
                + "\"eventType\":\"TOOL_CALL\","
                + "\"payloadHash\":\"abc123\","
                + "\"previousHash\":\"0000000000000000000000000000000000000000000000000000000000000000\","
                + "\"schemaVersion\":\"tamra.evidence/v0.1\","
                + "\"sequenceNumber\":1,"
                + "\"sessionId\":\"sess-1\","
                + "\"timestamp\":\"2026-07-06T12:00:00Z\","
                + "\"traceId\":\"trace-1\""
                + "}";
        assertEquals(expected, baseline().canonicalJson());
    }

    @Test
    void canonicalJsonIsDeterministicAndIndependentOfAttributeOrder() {
        Map<String, String> reordered = new TreeMap<>();
        reordered.put("model", "gpt");
        reordered.put("tool", "search");
        EvidenceEvent other = new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 1L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo",
                "sess-1", "trace-1", "abc123", reordered);

        assertEquals(baseline().canonicalJson(), baseline().canonicalJson());
        assertEquals(baseline().canonicalJson(), other.canonicalJson());
    }

    @Test
    void attributesAreDefensivelyCopied() {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("tool", "search");
        attrs.put("model", "gpt");
        EvidenceEvent event = new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 1L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo",
                "sess-1", "trace-1", "abc123", attrs);
        String before = event.canonicalJson();

        attrs.put("mutated", "after-construction");

        assertEquals(before, event.canonicalJson());
    }

    /**
     * Serialization-stability guarantee: every canonical field must participate in the
     * canonical form, so mutating any one of them must change the output. If a field were
     * silently dropped from the hashed payload, its mutator here would produce an identical
     * canonical string and fail the assertion.
     */
    @TestFactory
    Stream<DynamicTest> everyCanonicalFieldAltersTheOutput() {
        EvidenceEvent base = baseline();
        String baseJson = base.canonicalJson();

        record Mutation(String field, UnaryOperator<EvidenceEvent> mutate) {}
        Mutation[] mutations = {
                new Mutation("schemaVersion", e -> withSchemaVersion(e, "tamra.evidence/v9.9")),
                new Mutation("sequenceNumber", e -> withSequence(e, 2L)),
                new Mutation("previousHash", e -> withPreviousHash(e, "1".repeat(64))),
                new Mutation("eventType", e -> withEventType(e, EventType.LLM_CALL)),
                new Mutation("timestamp", e -> withTimestamp(e, "2026-07-06T12:00:01Z")),
                new Mutation("actor", e -> withActor(e, "agent://other")),
                new Mutation("sessionId", e -> withSessionId(e, "sess-2")),
                new Mutation("traceId", e -> withTraceId(e, "trace-2")),
                new Mutation("payloadHash", e -> withPayloadHash(e, "def456")),
                new Mutation("attributes(value)", e -> withAttributes(e, Map.of("tool", "search", "model", "claude"))),
                new Mutation("attributes(added)", e -> withAttributes(e, Map.of("tool", "search", "model", "gpt", "extra", "x"))),
                new Mutation("attributes(key)", e -> withAttributes(e, Map.of("tool", "search", "engine", "gpt"))),
        };

        return Stream.of(mutations).map(m -> DynamicTest.dynamicTest(
                "changing " + m.field() + " changes canonical JSON",
                () -> assertNotEquals(baseJson, m.mutate().apply(base).canonicalJson())));
    }

    @Test
    void rejectsNonUtcTimestamp() {
        assertThrows(IllegalArgumentException.class, () -> new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 1L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.TOOL_CALL, "2026-07-06T12:00:00+05:30", "agent://demo",
                "sess-1", "trace-1", "abc123", Map.of()));
    }

    @Test
    void rejectsNullRequiredFields() {
        assertThrows(NullPointerException.class, () -> new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 1L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                null, "2026-07-06T12:00:00Z", "agent://demo",
                "sess-1", "trace-1", "abc123", Map.of()));
    }

    @Test
    void eventTypeHasExactlyTheSixMvpValues() {
        assertEquals(6, EventType.values().length);
        for (String name : new String[] {
                "LLM_CALL", "TOOL_CALL", "RETRIEVAL", "HUMAN_APPROVAL", "SESSION_START", "SESSION_END"}) {
            assertTrue(Stream.of(EventType.values()).anyMatch(t -> t.name().equals(name)), name);
        }
    }

    // --- tiny copy helpers keeping the mutation table readable ---

    private static EvidenceEvent withSchemaVersion(EvidenceEvent e, String v) {
        return new EvidenceEvent(v, e.sequenceNumber(), e.previousHash(), e.eventType(),
                e.timestamp(), e.actor(), e.sessionId(), e.traceId(), e.payloadHash(), e.attributes());
    }

    private static EvidenceEvent withSequence(EvidenceEvent e, long v) {
        return new EvidenceEvent(e.schemaVersion(), v, e.previousHash(), e.eventType(),
                e.timestamp(), e.actor(), e.sessionId(), e.traceId(), e.payloadHash(), e.attributes());
    }

    private static EvidenceEvent withPreviousHash(EvidenceEvent e, String v) {
        return new EvidenceEvent(e.schemaVersion(), e.sequenceNumber(), v, e.eventType(),
                e.timestamp(), e.actor(), e.sessionId(), e.traceId(), e.payloadHash(), e.attributes());
    }

    private static EvidenceEvent withEventType(EvidenceEvent e, EventType v) {
        return new EvidenceEvent(e.schemaVersion(), e.sequenceNumber(), e.previousHash(), v,
                e.timestamp(), e.actor(), e.sessionId(), e.traceId(), e.payloadHash(), e.attributes());
    }

    private static EvidenceEvent withTimestamp(EvidenceEvent e, String v) {
        return new EvidenceEvent(e.schemaVersion(), e.sequenceNumber(), e.previousHash(), e.eventType(),
                v, e.actor(), e.sessionId(), e.traceId(), e.payloadHash(), e.attributes());
    }

    private static EvidenceEvent withActor(EvidenceEvent e, String v) {
        return new EvidenceEvent(e.schemaVersion(), e.sequenceNumber(), e.previousHash(), e.eventType(),
                e.timestamp(), v, e.sessionId(), e.traceId(), e.payloadHash(), e.attributes());
    }

    private static EvidenceEvent withSessionId(EvidenceEvent e, String v) {
        return new EvidenceEvent(e.schemaVersion(), e.sequenceNumber(), e.previousHash(), e.eventType(),
                e.timestamp(), e.actor(), v, e.traceId(), e.payloadHash(), e.attributes());
    }

    private static EvidenceEvent withTraceId(EvidenceEvent e, String v) {
        return new EvidenceEvent(e.schemaVersion(), e.sequenceNumber(), e.previousHash(), e.eventType(),
                e.timestamp(), e.actor(), e.sessionId(), v, e.payloadHash(), e.attributes());
    }

    private static EvidenceEvent withPayloadHash(EvidenceEvent e, String v) {
        return new EvidenceEvent(e.schemaVersion(), e.sequenceNumber(), e.previousHash(), e.eventType(),
                e.timestamp(), e.actor(), e.sessionId(), e.traceId(), v, e.attributes());
    }

    private static EvidenceEvent withAttributes(EvidenceEvent e, Map<String, String> v) {
        return new EvidenceEvent(e.schemaVersion(), e.sequenceNumber(), e.previousHash(), e.eventType(),
                e.timestamp(), e.actor(), e.sessionId(), e.traceId(), e.payloadHash(), v);
    }
}
