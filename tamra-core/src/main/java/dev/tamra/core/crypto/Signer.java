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
package dev.tamra.core.crypto;

/**
 * Detached-signature abstraction over a checkpoint's canonical bytes. Ed25519 is the only
 * MVP implementation ({@link Ed25519Signer}); ML-DSA is a post-MVP drop-in behind this same
 * interface (CLAUDE.md tech standards) and is intentionally not implemented.
 */
public interface Signer {

    /** Signs {@code message} and returns the detached signature bytes. */
    byte[] sign(byte[] message);

    /** Verifies {@code signature} over {@code message}. */
    boolean verify(byte[] message, byte[] signature);

    /** The signature algorithm name, e.g. {@code "Ed25519"}. */
    String algorithm();
}
