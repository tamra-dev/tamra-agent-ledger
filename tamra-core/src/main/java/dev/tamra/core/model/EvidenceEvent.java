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

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.tamra.core.canonical.JsonCanonicalizer;
import dev.tamra.core.util.Sha256;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * One sealed unit of agent evidence — the canonical, hash-affecting event model
 * (SPEC.md v0.1). Every field of this record is part of the RFC 8785 canonical
 * serialization that the hash chain signs over; nothing here may be added, removed, or
 * reinterpreted without a {@code schemaVersion} bump (CLAUDE.md invariant 2).
 *
 * <p>The record is a pure value carrier: it holds the exact bytes that get hashed and
 * performs no capture, storage, or chaining (those live in the store and the hash-chain
 * engine). Instances are immutable; {@code attributes} is defensively copied.
 *
 * @param schemaVersion  envelope version tag; see {@link #SCHEMA_VERSION}
 * @param sequenceNumber authoritative 0-based-or-greater ordering position (never a clock)
 * @param previousHash   64-hex content hash of the prior event; {@link #GENESIS_PREVIOUS_HASH} for the first
 * @param eventType      the category of activity
 * @param timestamp      capture time as ISO-8601 UTC (must end with {@code Z}); informational, never authoritative for ordering
 * @param actor          who/what produced the event (e.g. an agent URI)
 * @param sessionId      session / conversation identifier
 * @param traceId        distributed-trace identifier
 * @param payloadHash    SHA-256 hex of the captured payload (hash-only by default, CLAUDE.md invariant 5)
 * @param attributes     additional string-to-string metadata (e.g. model, tool name, token counts)
 */
public record EvidenceEvent(
        String schemaVersion,
        long sequenceNumber,
        String previousHash,
        EventType eventType,
        String timestamp,
        String actor,
        String sessionId,
        String traceId,
        String payloadHash,
        Map<String, String> attributes) {

    /** Current canonical schema version tag carried in the envelope. */
    public static final String SCHEMA_VERSION = "tamra.evidence/v0.1";

    /** The {@code previousHash} value of the first (genesis) event: 64 hex zeros. */
    public static final String GENESIS_PREVIOUS_HASH = "0".repeat(64);

    private static final DateTimeFormatter ISO_UTC = DateTimeFormatter.ISO_INSTANT;

    public EvidenceEvent {
        Objects.requireNonNull(schemaVersion, "schemaVersion");
        Objects.requireNonNull(previousHash, "previousHash");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(timestamp, "timestamp");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(traceId, "traceId");
        Objects.requireNonNull(payloadHash, "payloadHash");
        Objects.requireNonNull(attributes, "attributes");
        requireUtcInstant(timestamp);
        // Defensive, immutable, deterministically-ordered copy. Canonicalization re-sorts
        // by UTF-16 anyway; TreeMap just makes the stored order stable and predictable.
        attributes = Map.copyOf(new TreeMap<>(attributes));
    }

    /**
     * Renders {@code capturedAt} as an ISO-8601 UTC timestamp string suitable for the
     * {@link #timestamp} field. Sequence numbers, not this value, are authoritative for
     * ordering (CLAUDE.md tech standards).
     */
    public static String formatTimestamp(Instant capturedAt) {
        return ISO_UTC.format(Objects.requireNonNull(capturedAt, "capturedAt"));
    }

    /**
     * The RFC 8785 canonical JSON serialization of this event — the exact string whose
     * UTF-8 bytes are hashed into the chain. Deterministic and independent of field or
     * attribute insertion order.
     */
    public String canonicalJson() {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.put("schemaVersion", schemaVersion);
        node.put("sequenceNumber", sequenceNumber);
        node.put("previousHash", previousHash);
        node.put("eventType", eventType.name());
        node.put("timestamp", timestamp);
        node.put("actor", actor);
        node.put("sessionId", sessionId);
        node.put("traceId", traceId);
        node.put("payloadHash", payloadHash);
        ObjectNode attrs = node.putObject("attributes");
        attributes.forEach(attrs::put);
        return JsonCanonicalizer.canonicalize(node);
    }

    /**
     * The event's content hash: {@code SHA-256(UTF-8(canonicalJson()))} as 64-char
     * lowercase hex (SPEC.md §3). This is the value the next event links to via its
     * {@code previousHash}, and the value verification recomputes to detect tampering.
     */
    public String contentHash() {
        return Sha256.hex(canonicalJson().getBytes(StandardCharsets.UTF_8));
    }

    private static void requireUtcInstant(String timestamp) {
        if (!timestamp.endsWith("Z")) {
            throw new IllegalArgumentException(
                    "timestamp must be ISO-8601 UTC ending in 'Z', got: " + timestamp);
        }
        try {
            Instant.parse(timestamp);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("timestamp is not a valid ISO-8601 instant: " + timestamp, e);
        }
    }
}
