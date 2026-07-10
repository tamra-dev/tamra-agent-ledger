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
package dev.tamra.cli.bundle;

/**
 * The manifest of an Agent Tamrapatra bundle (SPEC.md; format {@link #VERSION}). Describes what
 * the bundle contains and the chain segment it attests.
 *
 * @param bundleVersion       bundle format tag
 * @param edictId             id of the edict the report was built with
 * @param edictVersion        version of that edict
 * @param edictSha256         SHA-256 hex of the embedded edict.yaml (binds the edict to the signed manifest)
 * @param fromTimestamp       start of the exported window (ISO-8601 UTC)
 * @param toTimestamp         end of the exported window (ISO-8601 UTC)
 * @param eventCount          number of events in {@code events.jsonl}
 * @param firstSequence       sequence number of the first event in the segment
 * @param chainHeadSequence   sequence number of the last event in the segment (attested by a checkpoint)
 * @param chainHeadHash       content hash of that last event
 * @param createdAt           when the bundle was written (ISO-8601 UTC)
 */
public record BundleManifest(
        String bundleVersion,
        String edictId,
        String edictVersion,
        String edictSha256,
        String fromTimestamp,
        String toTimestamp,
        int eventCount,
        long firstSequence,
        long chainHeadSequence,
        String chainHeadHash,
        String createdAt) {

    public static final String VERSION = "tamra.bundle/v0.3";
}
