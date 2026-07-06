package dev.tamra.cli.bundle;

import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.EvidenceEvent;
import java.util.List;

/**
 * The parsed contents of an Agent Tamrapatra bundle: its manifest, the events (in sequence
 * order), and the signed checkpoint attesting the chain head. Provisional layout for
 * Milestone 1; the full export format is finalized at Milestone 3.
 */
public record Bundle(BundleManifest manifest, List<EvidenceEvent> events, SignedCheckpoint checkpoint) {}
