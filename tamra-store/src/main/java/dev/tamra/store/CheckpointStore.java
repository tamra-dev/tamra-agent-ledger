package dev.tamra.store;

import dev.tamra.core.crypto.SignedCheckpoint;
import java.util.Optional;

/**
 * Append-only store of signed chain-head checkpoints (SPEC.md §4). Checkpoints are written
 * as a running app seals events and are read by export and verification. Like events, they
 * are never updated or deleted.
 */
public interface CheckpointStore {

    /** Persists a signed checkpoint. */
    void save(SignedCheckpoint checkpoint);

    /** The most recent checkpoint by attested chain-head sequence, if any. */
    Optional<SignedCheckpoint> latest();

    /** Total number of stored checkpoints. */
    long count();
}
