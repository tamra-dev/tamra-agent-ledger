package dev.tamra.store;

import dev.tamra.core.model.EvidenceEvent;

/**
 * A snapshot of the ledger's most recent sealed event.
 *
 * @param sequence the head sequence number, or {@code -1} if the ledger is empty
 * @param hash     the head event's content hash, or {@link EvidenceEvent#GENESIS_PREVIOUS_HASH} if empty
 */
public record ChainHead(long sequence, String hash) {

    /** The head of an empty ledger: sequence {@code -1}, genesis hash. */
    public static ChainHead empty() {
        return new ChainHead(-1L, EvidenceEvent.GENESIS_PREVIOUS_HASH);
    }
}
