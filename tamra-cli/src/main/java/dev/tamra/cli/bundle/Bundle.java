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

import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.EvidenceEvent;
import java.util.List;

/**
 * The parsed contents of an Agent Tamrapatra bundle: the manifest, the events (in sequence
 * order), the signed checkpoint(s) attesting the segment head, the signing public key (PEM),
 * and the raw edict YAML the report was built with. Everything needed to verify offline.
 */
public record Bundle(
        BundleManifest manifest,
        byte[] rawManifest,
        String manifestSignatureB64,
        List<EvidenceEvent> events,
        List<SignedCheckpoint> checkpoints,
        String publicKeyPem,
        String edictYaml) {}
