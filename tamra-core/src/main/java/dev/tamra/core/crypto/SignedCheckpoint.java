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

import dev.tamra.core.model.Checkpoint;
import java.util.Base64;
import java.util.Objects;

/**
 * The signature envelope around a {@link Checkpoint} (SPEC.md §4.2): the checkpoint plus the
 * algorithm, the detached signature (base64), and the signing public key (PEM). Carries
 * public key material only — never a private key (CLAUDE.md invariant 7) — so it is safe to
 * embed in an exported Agent Tamrapatra.
 *
 * <p>{@link #verify()} re-derives the verifier from {@code publicKeyPem} and checks the
 * signature over the checkpoint's canonical bytes, so a bundle verifies with nothing but its
 * own contents — offline (CLAUDE.md invariant 4).
 *
 * @param checkpoint         the attested chain head
 * @param signatureAlgorithm e.g. {@code "Ed25519"}
 * @param signatureBase64    base64 of the detached signature over {@code checkpoint.canonicalBytes()}
 * @param publicKeyPem       the signing public key as a {@code PUBLIC KEY} PEM
 */
public record SignedCheckpoint(
        Checkpoint checkpoint,
        String signatureAlgorithm,
        String signatureBase64,
        String publicKeyPem) {

    public SignedCheckpoint {
        Objects.requireNonNull(checkpoint, "checkpoint");
        Objects.requireNonNull(signatureAlgorithm, "signatureAlgorithm");
        Objects.requireNonNull(signatureBase64, "signatureBase64");
        Objects.requireNonNull(publicKeyPem, "publicKeyPem");
    }

    /** Signs {@code checkpoint} with {@code signer} and captures its public key in the envelope. */
    public static SignedCheckpoint sign(Checkpoint checkpoint, Ed25519Signer signer) {
        byte[] signature = signer.sign(checkpoint.canonicalBytes());
        return new SignedCheckpoint(
                checkpoint,
                signer.algorithm(),
                Base64.getEncoder().encodeToString(signature),
                signer.publicKeyPem());
    }

    /**
     * Verifies the signature against the checkpoint's canonical bytes using the embedded public
     * key. Returns {@code false} (never throws) for a malformed key or signature — an
     * unparseable envelope is simply not verified.
     */
    public boolean verify() {
        try {
            Ed25519Signer verifier = Ed25519Signer.fromPublicKeyPem(publicKeyPem);
            byte[] signature = Base64.getDecoder().decode(signatureBase64);
            return verifier.verify(checkpoint.canonicalBytes(), signature);
        } catch (RuntimeException malformed) {
            return false;
        }
    }
}
