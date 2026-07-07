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

import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.edict.Edict;
import java.util.List;

/**
 * The assembled inputs for writing a bundle. The {@link BundleWriter} derives the manifest,
 * receipts, and REPORT.html from these.
 *
 * @param events        the exported chain segment, in sequence order (non-empty)
 * @param checkpoints   signed checkpoints attesting the segment head
 * @param publicKeyPem  the signing public key
 * @param edict         the edict used to build the report
 * @param edictYaml     the raw edict YAML (embedded verbatim in the bundle)
 * @param fromTimestamp start of the exported window (ISO-8601 UTC)
 * @param toTimestamp   end of the exported window (ISO-8601 UTC)
 * @param createdAt     bundle creation time (ISO-8601 UTC)
 */
public record BundleContents(
        List<SealedEvent> events,
        List<SignedCheckpoint> checkpoints,
        String publicKeyPem,
        Edict edict,
        String edictYaml,
        String fromTimestamp,
        String toTimestamp,
        String createdAt) {}
