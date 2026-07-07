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
