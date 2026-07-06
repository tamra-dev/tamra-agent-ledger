package dev.tamra.core.chain;

import dev.tamra.core.model.EvidenceEvent;
import java.util.Objects;

/**
 * An {@link EvidenceEvent} together with its computed content hash — the unit stored in
 * the ledger and walked by verification.
 *
 * <p>The canonical constructor stores {@code contentHash} verbatim rather than recomputing
 * it, so that a persisted (or deliberately tampered) pair round-trips exactly; verification
 * is what recomputes and compares. Use {@link #seal(EvidenceEvent)} to create a
 * self-consistent sealed event.
 *
 * @param event       the sealed event
 * @param contentHash 64-char lowercase hex, the stored {@code SHA-256} of the event's canonical bytes
 */
public record SealedEvent(EvidenceEvent event, String contentHash) {

    public SealedEvent {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(contentHash, "contentHash");
    }

    /** Seals an event by computing its content hash (SPEC.md §3). */
    public static SealedEvent seal(EvidenceEvent event) {
        return new SealedEvent(event, event.contentHash());
    }
}
