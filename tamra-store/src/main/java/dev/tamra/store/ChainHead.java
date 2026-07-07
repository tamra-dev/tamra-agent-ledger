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
