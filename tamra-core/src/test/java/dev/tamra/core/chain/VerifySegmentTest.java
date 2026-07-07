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
package dev.tamra.core.chain;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * verifySegment checks internal consistency of a contiguous slice of a chain that need not
 * start at genesis (as an exported date range does): each event's content hash recomputes,
 * and each links to the previous one.
 */
class VerifySegmentTest {

    private static List<SealedEvent> chain(int n) {
        HashChain chain = new HashChain();
        List<SealedEvent> all = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            all.add(chain.append(new EvidenceEvent(
                    EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                    EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                    Sha256.hex(("p" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i)))));
        }
        return all;
    }

    @Test
    void acceptsAContiguousSliceNotStartingAtGenesis() {
        List<SealedEvent> segment = chain(100).subList(40, 60);
        VerificationResult result = HashChain.verifySegment(segment);
        assertTrue(result.valid(), () -> "expected VALID, got: " + result.detail());
    }

    @Test
    void acceptsAFullChainFromGenesis() {
        assertTrue(HashChain.verifySegment(chain(50)).valid());
    }

    @Test
    void detectsAMutatedEventWithinASegment() {
        List<SealedEvent> all = chain(100);
        List<SealedEvent> segment = new ArrayList<>(all.subList(40, 60));
        // Tamper the event at sequence 50 (index 10 within the segment), keep its stale hash.
        SealedEvent original = segment.get(10);
        EvidenceEvent mutated = new EvidenceEvent(
                original.event().schemaVersion(), original.event().sequenceNumber(),
                original.event().previousHash(), original.event().eventType(),
                original.event().timestamp(), "agent://attacker", original.event().sessionId(),
                original.event().traceId(), original.event().payloadHash(), original.event().attributes());
        segment.set(10, new SealedEvent(mutated, original.contentHash()));

        VerificationResult result = HashChain.verifySegment(segment);
        assertFalse(result.valid());
        assertEquals(50L, result.brokenSequence());
    }

    @Test
    void detectsABrokenLinkBetweenSegmentEvents() {
        List<SealedEvent> all = chain(20);
        List<SealedEvent> segment = new ArrayList<>(all.subList(5, 15));
        segment.remove(3); // drop one event -> the following event no longer links
        VerificationResult result = HashChain.verifySegment(segment);
        assertFalse(result.valid());
    }
}
