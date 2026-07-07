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
package dev.tamra.core.chain;

/**
 * The outcome of verifying a chain: either {@code VALID}, or the sequence number of the
 * first event that failed a check, with a human-readable reason.
 *
 * @param valid           true if the whole chain verified
 * @param brokenSequence  the sequence number of the first broken event, or {@code -1} when valid
 * @param detail          a short explanation ({@code "OK"} when valid)
 */
public record VerificationResult(boolean valid, long brokenSequence, String detail) {

    public static VerificationResult ok() {
        return new VerificationResult(true, -1L, "OK");
    }

    public static VerificationResult brokenAt(long sequenceNumber, String detail) {
        return new VerificationResult(false, sequenceNumber, detail);
    }
}
