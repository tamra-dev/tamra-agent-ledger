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

class HashChainTest {

    /** A caller-supplied event; the chain re-stamps sequenceNumber and previousHash on append. */
    private static EvidenceEvent draft(int i) {
        return new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.TOOL_CALL, "2026-07-06T12:00:00Z", "agent://demo", "sess-1", "trace-1",
                Sha256.hex(("payload-" + i).getBytes(UTF_8)), Map.of("i", String.valueOf(i)));
    }

    private static List<SealedEvent> buildChain(int n) {
        HashChain chain = new HashChain();
        List<SealedEvent> sealed = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            sealed.add(chain.append(draft(i)));
        }
        return sealed;
    }

    @Test
    void appendAssignsSequenceAndGenesisLinkage() {
        HashChain chain = new HashChain();
        SealedEvent first = chain.append(draft(0));
        assertEquals(0L, first.event().sequenceNumber());
        assertEquals(EvidenceEvent.GENESIS_PREVIOUS_HASH, first.event().previousHash());

        SealedEvent second = chain.append(draft(1));
        assertEquals(1L, second.event().sequenceNumber());
        assertEquals(first.contentHash(), second.event().previousHash());
        assertEquals(1L, chain.headSequence());
        assertEquals(second.contentHash(), chain.headHash());
    }

    @Test
    void aThousandEntryChainVerifiesValid() {
        VerificationResult result = HashChain.verifyChain(buildChain(1000));
        assertTrue(result.valid(), () -> "expected VALID but got: " + result.detail());
    }

    /** The canonical Milestone 0 exit-criteria test. */
    @Test
    void mutatingEntry500IsDetectedAt500() {
        List<SealedEvent> sealed = buildChain(1000);

        // Tamper with event #500's payload but keep its original (now stale) content hash,
        // exactly as an attacker editing a stored row would.
        SealedEvent original = sealed.get(500);
        EvidenceEvent mutated = new EvidenceEvent(
                original.event().schemaVersion(), original.event().sequenceNumber(),
                original.event().previousHash(), original.event().eventType(),
                original.event().timestamp(), original.event().actor(),
                original.event().sessionId(), original.event().traceId(),
                Sha256.hex("tampered".getBytes(UTF_8)), original.event().attributes());
        sealed.set(500, new SealedEvent(mutated, original.contentHash()));

        VerificationResult result = HashChain.verifyChain(sealed);
        assertFalse(result.valid());
        assertEquals(500L, result.brokenSequence());
    }

    @Test
    void brokenPreviousHashLinkageIsDetected() {
        List<SealedEvent> sealed = buildChain(10);
        // Re-point event #4's previousHash to a bogus value, and re-seal so its own content
        // hash stays self-consistent — only the linkage is wrong.
        EvidenceEvent e = sealed.get(4).event();
        EvidenceEvent relinked = new EvidenceEvent(
                e.schemaVersion(), e.sequenceNumber(), "f".repeat(64), e.eventType(),
                e.timestamp(), e.actor(), e.sessionId(), e.traceId(), e.payloadHash(), e.attributes());
        sealed.set(4, SealedEvent.seal(relinked));

        VerificationResult result = HashChain.verifyChain(sealed);
        assertFalse(result.valid());
        assertEquals(4L, result.brokenSequence());
    }

    @Test
    void sequenceGapIsDetected() {
        List<SealedEvent> sealed = buildChain(5);
        sealed.remove(2); // position 2 now holds the event carrying sequenceNumber 3
        VerificationResult result = HashChain.verifyChain(sealed);
        assertFalse(result.valid());
        // The break is reported at the expected sequence (2) that is missing from that slot.
        assertEquals(2L, result.brokenSequence());
    }
}
