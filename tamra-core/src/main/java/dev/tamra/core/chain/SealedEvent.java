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
