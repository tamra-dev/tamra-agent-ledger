package dev.tamra.cli.bundle;

/**
 * Metadata entry of an Agent Tamrapatra bundle (provisional layout, refined at Milestone 3).
 *
 * @param bundleVersion bundle format tag, e.g. {@code tamra.bundle/v0.1}
 * @param eventCount    number of events in {@code events.jsonl}
 * @param createdAt     ISO-8601 UTC time the bundle was written
 */
public record BundleManifest(String bundleVersion, int eventCount, String createdAt) {

    public static final String VERSION = "tamra.bundle/v0.1";
}
