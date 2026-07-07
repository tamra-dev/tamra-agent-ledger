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

import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.model.EvidenceEvent;
import java.util.List;

/**
 * The append-only evidence ledger (CLAUDE.md invariant 1). Implementations assign each
 * appended event its authoritative sequence number and {@code previousHash} linkage,
 * seal it, and persist it durably; no operation ever updates or deletes a sealed event.
 */
public interface LedgerStore {

    /**
     * Seals and appends a single event, returning the sealed result with its assigned
     * sequence number, linkage, and content hash.
     */
    SealedEvent append(EvidenceEvent event);

    /**
     * Seals and appends a batch of events as one atomic, correctly-chained unit. Either the
     * whole batch is persisted or none of it is.
     */
    List<SealedEvent> appendBatch(List<EvidenceEvent> events);

    /**
     * Reads sealed events with sequence numbers in {@code [fromInclusive, toInclusive]},
     * ordered by sequence number.
     */
    List<SealedEvent> readRange(long fromInclusive, long toInclusive);

    /**
     * Reads sealed events whose timestamp is in {@code [fromInclusive, toInclusive]}, compared
     * as real timestamps (the stored ISO-8601 strings are cast to {@code timestamptz}), ordered
     * by sequence number. The bounds are ISO-8601 strings.
     */
    List<SealedEvent> readByTimeRange(String fromInclusive, String toInclusive);

    /** The current chain head. */
    ChainHead head();
}
