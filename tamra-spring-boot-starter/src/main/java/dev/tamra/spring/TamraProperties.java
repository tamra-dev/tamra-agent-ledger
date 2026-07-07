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

        /**
         * How long the writer retries a failing store before giving up on a batch and spilling
         * it to the dead-letter file (prevents an outage or poison event from wedging the app).
         */
        private Duration maxRetry = Duration.ofSeconds(60);

        /** File that un-persistable events are spilled to (one canonical event JSON per line). */
        private String deadLetterPath = ".tamra/dead-letter.jsonl";

        public int getQueueSize() {
            return queueSize;
        }

        public void setQueueSize(int queueSize) {
            this.queueSize = queueSize;
        }

        public Duration getMaxRetry() {
            return maxRetry;
        }

        public void setMaxRetry(Duration maxRetry) {
            this.maxRetry = maxRetry;
        }

        public String getDeadLetterPath() {
            return deadLetterPath;
        }

        public void setDeadLetterPath(String deadLetterPath) {
            this.deadLetterPath = deadLetterPath;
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
