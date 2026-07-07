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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;

/**
 * A signed-over statement about a chain head (SPEC.md §4.1): the sequence number and
 * content hash of the most recently sealed event at a point in time. Checkpoints — not
 * individual events — are what {@code Signer} signs, which keeps capture cheap while making
 * the sealed history non-repudiable.
 *
 * <p>Canonicalized with the same RFC 8785 rules as events, so it hashes and verifies
 * identically across implementations.
 *
 * @param schemaVersion     envelope version tag; see {@link #SCHEMA_VERSION}
 * @param chainHeadSequence sequence number of the attested head
 * @param chainHeadHash     64-hex content hash of the attested head
 * @param timestamp         ISO-8601 UTC time the checkpoint was produced (ends with {@code Z})
 */
public record Checkpoint(
        String schemaVersion,
        long chainHeadSequence,
        String chainHeadHash,
        String timestamp) {

    /** Current canonical checkpoint schema version tag. */
    public static final String SCHEMA_VERSION = "tamra.checkpoint/v0.1";

    public Checkpoint {
        Objects.requireNonNull(schemaVersion, "schemaVersion");
        Objects.requireNonNull(chainHeadHash, "chainHeadHash");
        Objects.requireNonNull(timestamp, "timestamp");
    }

    /** Creates a v0.1 checkpoint for the given head at {@code producedAt}. */
    public static Checkpoint of(long chainHeadSequence, String chainHeadHash, Instant producedAt) {
        return new Checkpoint(SCHEMA_VERSION, chainHeadSequence, chainHeadHash,
                EvidenceEvent.formatTimestamp(producedAt));
    }

    /** The RFC 8785 canonical JSON of this checkpoint — the exact string that gets signed. */
    public String canonicalJson() {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.put("schemaVersion", schemaVersion);
        node.put("chainHeadSequence", chainHeadSequence);
        node.put("chainHeadHash", chainHeadHash);
        node.put("timestamp", timestamp);
        return JsonCanonicalizer.canonicalize(node);
    }

    /** The canonical JSON as UTF-8 bytes — the message passed to the {@code Signer}. */
    public byte[] canonicalBytes() {
        return canonicalJson().getBytes(StandardCharsets.UTF_8);
    }
}
