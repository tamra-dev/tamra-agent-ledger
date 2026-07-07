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
