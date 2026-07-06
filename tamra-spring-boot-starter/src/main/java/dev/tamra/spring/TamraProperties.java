package dev.tamra.spring;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for Tamra capture, under the {@code tamra.*} prefix.
 */
@ConfigurationProperties(prefix = "tamra")
public class TamraProperties {

    private final Capture capture = new Capture();
    private final Async async = new Async();
    private final Checkpoint checkpoint = new Checkpoint();
    private final Keystore keystore = new Keystore();

    public Capture getCapture() {
        return capture;
    }

    public Async getAsync() {
        return async;
    }

    public Checkpoint getCheckpoint() {
        return checkpoint;
    }

    public Keystore getKeystore() {
        return keystore;
    }

    /** Payload capture policy. */
    public static class Capture {
        /**
         * When false (default, CLAUDE.md invariant 5), only SHA-256 payload hashes are stored;
         * raw prompts/responses never touch the ledger. Flipping this stores full payloads.
         */
        private boolean fullPayload = false;

        public boolean isFullPayload() {
            return fullPayload;
        }

        public void setFullPayload(boolean fullPayload) {
            this.fullPayload = fullPayload;
        }
    }

    /** Async ledger-writer settings. */
    public static class Async {
        /**
         * Bounded queue size for the async writer. When full, producers block (backpressure);
         * events are never dropped (CLAUDE.md).
         */
        private int queueSize = 10_000;

        public int getQueueSize() {
            return queueSize;
        }

        public void setQueueSize(int queueSize) {
            this.queueSize = queueSize;
        }
    }

    /** Scheduled checkpoint settings. */
    public static class Checkpoint {
        /** How often to sign and store a chain-head checkpoint. Default hourly. */
        private Duration interval = Duration.ofHours(1);

        public Duration getInterval() {
            return interval;
        }

        public void setInterval(Duration interval) {
            this.interval = interval;
        }
    }

    /** Signing-key location. */
    public static class Keystore {
        /**
         * Directory holding the Ed25519 signing key (created by {@code tamra keygen}). Startup
         * fails fast if the key is missing (CLAUDE.md invariant 7); keys are never auto-generated.
         */
        private String path = ".tamra/keystore";

        public String getPath() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }
    }
}
