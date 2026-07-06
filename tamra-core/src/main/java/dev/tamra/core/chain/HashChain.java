package dev.tamra.core.chain;

import dev.tamra.core.model.EvidenceEvent;
import java.util.List;
import java.util.Objects;

/**
 * The append-only hash-chain engine (SPEC.md §3). Pure Java, no Spring, no I/O — the
 * store (Milestone 1) persists what this produces; this class only computes linkage.
 *
 * <p>A {@code HashChain} instance is a stateful sealer that assigns each appended event a
 * gap-free sequence number (starting at 0) and links it to the running chain head. Ordering
 * is by sequence number, never by timestamp (CLAUDE.md tech standards). {@code append} is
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
        Objects.requireNonNull(event, "event");
        EvidenceEvent linked = new EvidenceEvent(
                event.schemaVersion(),
                nextSequence,
                headHash,
                event.eventType(),
                event.timestamp(),
                event.actor(),
                event.sessionId(),
                event.traceId(),
                event.payloadHash(),
                event.attributes());
        SealedEvent sealed = SealedEvent.seal(linked);
        nextSequence++;
        headHash = sealed.contentHash();
        return sealed;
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
                return VerificationResult.brokenAt(position,
                        "previousHash does not link to the prior event's content hash");
            }
            if (!event.contentHash().equals(sealed.contentHash())) {
                return VerificationResult.brokenAt(position,
                        "content hash mismatch: the event has been modified since it was sealed");
            }
            expectedPrevious = sealed.contentHash();
        }
        return VerificationResult.ok();
    }
}
