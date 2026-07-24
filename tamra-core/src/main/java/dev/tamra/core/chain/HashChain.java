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

import dev.tamra.core.model.EvidenceEvent;
import java.util.List;
import java.util.Objects;

/**
 * The append-only hash-chain engine (SPEC.md §3). Pure Java, no Spring, no I/O — the
 * store persists what this produces; this class only computes linkage.
 *
 * <p>A {@code HashChain} instance is a stateful sealer that assigns each appended event a
 * gap-free sequence number (starting at 0) and links it to the running chain head. Ordering
 * is by sequence number, never by timestamp (Tamra design standards). {@code append} is
 * not thread-safe; concurrency is the store's responsibility.
 *
 * <p>{@link #verifyChain(List)} is a stateless walk usable anywhere (CLI, bundle verify).
 */
public final class HashChain {

    private long nextSequence = 0L;
    private String headHash = EvidenceEvent.GENESIS_PREVIOUS_HASH;

    /**
     * Seals {@code event} onto the chain: assigns the next sequence number and the current
     * head as its {@code previousHash}, computes its content hash, advances the head, and
     * returns the sealed event. Any {@code sequenceNumber} / {@code previousHash} already on
     * {@code event} are ignored — the chain owns linkage.
     */
    public SealedEvent append(EvidenceEvent event) {
        SealedEvent sealed = seal(event, nextSequence, headHash);
        nextSequence++;
        headHash = sealed.contentHash();
        return sealed;
    }

    /**
     * Seals a single event at an explicit position: stamps {@code sequenceNumber} and
     * {@code previousHash} onto a copy of {@code draft} and computes its content hash. Shared
     * by the in-memory {@link #append} and the persistent store, so both link events
     * identically (SPEC.md §3). Any linkage already on {@code draft} is ignored.
     */
    public static SealedEvent seal(EvidenceEvent draft, long sequenceNumber, String previousHash) {
        Objects.requireNonNull(draft, "draft");
        Objects.requireNonNull(previousHash, "previousHash");
        EvidenceEvent linked = new EvidenceEvent(
                draft.schemaVersion(),
                sequenceNumber,
                previousHash,
                draft.eventType(),
                draft.timestamp(),
                draft.actor(),
                draft.sessionId(),
                draft.traceId(),
                draft.payloadHash(),
                draft.attributes());
        return SealedEvent.seal(linked);
    }

    /** The sequence number of the most recently appended event, or {@code -1} if empty. */
    public long headSequence() {
        return nextSequence - 1L;
    }

    /** The content hash of the chain head, or {@link EvidenceEvent#GENESIS_PREVIOUS_HASH} if empty. */
    public String headHash() {
        return headHash;
    }

    /**
     * Verifies a chain in sequence order. For each event it checks, in order:
     * (1) the sequence number equals its position; (2) {@code previousHash} links to the
     * prior event's stored content hash (or genesis at the start); (3) the recomputed content
     * hash matches the stored one. The first event failing any check is reported by its
     * expected sequence number; otherwise the chain is {@code VALID}.
     */
    public static VerificationResult verifyChain(List<SealedEvent> events) {
        String expectedPrevious = EvidenceEvent.GENESIS_PREVIOUS_HASH;
        for (int position = 0; position < events.size(); position++) {
            SealedEvent sealed = events.get(position);
            EvidenceEvent event = sealed.event();

            if (event.sequenceNumber() != position) {
                return VerificationResult.brokenAt(position,
                        "expected sequence number " + position + " but event carries " + event.sequenceNumber());
            }
            if (!event.previousHash().equals(expectedPrevious)) {
                return VerificationResult.brokenAt(position, position == 0
                        ? "genesis event does not carry the genesis previousHash"
                        : "does not link to the prior event (sequence " + (position - 1)
                                + ") — that event was modified, or events were reordered or removed");
            }
            if (!event.contentHash().equals(sealed.contentHash())) {
                return VerificationResult.brokenAt(position,
                        "content hash mismatch: the event has been modified since it was sealed");
            }
            expectedPrevious = sealed.contentHash();
        }
        return VerificationResult.ok();
    }

    /**
     * Verifies a contiguous slice of a chain that need not start at genesis — as an exported
     * date range does (SPEC.md §3). For each event it recomputes the content hash and checks
     * that consecutive events link (each {@code previousHash} equals the prior event's content
     * hash and each sequence number is one greater). If the slice does start at sequence 0, the
     * genesis link is also checked. Results are reported by the event's own sequence number.
     */
    public static VerificationResult verifySegment(List<SealedEvent> events) {
        for (int index = 0; index < events.size(); index++) {
            SealedEvent sealed = events.get(index);
            EvidenceEvent event = sealed.event();
            long sequence = event.sequenceNumber();

            if (!event.contentHash().equals(sealed.contentHash())) {
                return VerificationResult.brokenAt(sequence,
                        "content hash mismatch: the event has been modified since it was sealed");
            }
            if (index == 0) {
                if (sequence == 0 && !event.previousHash().equals(EvidenceEvent.GENESIS_PREVIOUS_HASH)) {
                    return VerificationResult.brokenAt(sequence, "genesis event does not carry the genesis previousHash");
                }
            } else {
                SealedEvent previous = events.get(index - 1);
                if (sequence != previous.event().sequenceNumber() + 1) {
                    return VerificationResult.brokenAt(sequence,
                            "sequence is not contiguous with the previous event (" + previous.event().sequenceNumber() + ")");
                }
                if (!event.previousHash().equals(previous.contentHash())) {
                    return VerificationResult.brokenAt(sequence,
                            "does not link to the prior event (sequence " + previous.event().sequenceNumber()
                                    + ") — that event was modified, or events were reordered or removed");
                }
            }
        }
        return VerificationResult.ok();
    }
}
