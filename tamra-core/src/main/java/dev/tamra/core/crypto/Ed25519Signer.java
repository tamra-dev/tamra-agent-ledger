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

import dev.tamra.core.util.Sha256;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.util.Base64;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator;
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.util.PrivateKeyFactory;
import org.bouncycastle.crypto.util.PrivateKeyInfoFactory;
import org.bouncycastle.crypto.util.PublicKeyFactory;
import org.bouncycastle.crypto.util.SubjectPublicKeyInfoFactory;

/**
 * Ed25519 {@link Signer} backed by BouncyCastle's low-level crypto (no JCA provider
 * registration needed).
 *
 * <p>Keys import/export as standard PEM — PKCS#8 {@code PRIVATE KEY} and
 * SubjectPublicKeyInfo {@code PUBLIC KEY} — so the same key material is readable by stock
 * {@code openssl}, which is the auditor story (CLAUDE.md invariant 3, see
 * {@code docs/verify-with-openssl.md}). Signatures are PureEdDSA over the raw message,
 * matching {@code openssl pkeyutl -rawin}.
 *
 * <p>A signer may be sign-and-verify (from a private key) or verify-only (from a public
 * key); {@link #sign(byte[])} on a verify-only signer fails fast.
 */
public final class Ed25519Signer implements Signer {

    public static final String ALGORITHM = "Ed25519";

    private final Ed25519PrivateKeyParameters privateKey; // null for verify-only
    private final Ed25519PublicKeyParameters publicKey;

    private Ed25519Signer(Ed25519PrivateKeyParameters privateKey, Ed25519PublicKeyParameters publicKey) {
        this.privateKey = privateKey;
        this.publicKey = publicKey;
    }

    /** Generates a fresh Ed25519 keypair. */
    public static Ed25519Signer generate() {
        Ed25519KeyPairGenerator generator = new Ed25519KeyPairGenerator();
        generator.init(new Ed25519KeyGenerationParameters(new SecureRandom()));
        AsymmetricCipherKeyPair pair = generator.generateKeyPair();
        Ed25519PrivateKeyParameters priv = (Ed25519PrivateKeyParameters) pair.getPrivate();
        return new Ed25519Signer(priv, priv.generatePublicKey());
    }

    /** Loads a sign-and-verify signer from a PKCS#8 {@code PRIVATE KEY} PEM. */
    public static Ed25519Signer fromPrivateKeyPem(String pem) {
        try {
            PrivateKeyInfo info = PrivateKeyInfo.getInstance(decodePem(pem, "PRIVATE KEY"));
            Ed25519PrivateKeyParameters priv = (Ed25519PrivateKeyParameters) PrivateKeyFactory.createKey(info);
            return new Ed25519Signer(priv, priv.generatePublicKey());
        } catch (IOException e) {
            throw new UncheckedIOException("invalid Ed25519 private key PEM", e);
        }
    }

    /** Loads a verify-only signer from a SubjectPublicKeyInfo {@code PUBLIC KEY} PEM. */
    public static Ed25519Signer fromPublicKeyPem(String pem) {
        try {
            SubjectPublicKeyInfo info = SubjectPublicKeyInfo.getInstance(decodePem(pem, "PUBLIC KEY"));
            return new Ed25519Signer(null, (Ed25519PublicKeyParameters) PublicKeyFactory.createKey(info));
        } catch (IOException e) {
            throw new UncheckedIOException("invalid Ed25519 public key PEM", e);
        }
    }

    @Override
    public byte[] sign(byte[] message) {
        if (privateKey == null) {
            throw new IllegalStateException("this signer is verify-only (no private key)");
        }
        org.bouncycastle.crypto.signers.Ed25519Signer signer = new org.bouncycastle.crypto.signers.Ed25519Signer();
        signer.init(true, privateKey);
        signer.update(message, 0, message.length);
        return signer.generateSignature();
    }

    @Override
    public boolean verify(byte[] message, byte[] signature) {
        org.bouncycastle.crypto.signers.Ed25519Signer verifier = new org.bouncycastle.crypto.signers.Ed25519Signer();
        verifier.init(false, publicKey);
        verifier.update(message, 0, message.length);
        return verifier.verifySignature(signature);
    }

    @Override
    public String algorithm() {
        return ALGORITHM;
    }

    /** The public key as a SubjectPublicKeyInfo {@code PUBLIC KEY} PEM (safe to publish). */
    public String publicKeyPem() {
        try {
            return encodePem("PUBLIC KEY", SubjectPublicKeyInfoFactory.createSubjectPublicKeyInfo(publicKey).getEncoded());
        } catch (IOException e) {
            throw new UncheckedIOException("failed to encode public key", e);
        }
    }

    /**
     * A stable fingerprint of the public key: the lowercase hex SHA-256 of its
     * SubjectPublicKeyInfo DER. An auditor compares this against the operator's known key,
     * out of band, to confirm a bundle was signed by the real ledger key and not a forger's.
     */
    public String publicKeyFingerprint() {
        try {
            return Sha256.hex(SubjectPublicKeyInfoFactory.createSubjectPublicKeyInfo(publicKey).getEncoded());
        } catch (IOException e) {
            throw new UncheckedIOException("failed to encode public key", e);
        }
    }

    /** The fingerprint (see {@link #publicKeyFingerprint()}) of a public key given as PEM. */
    public static String fingerprintOf(String publicKeyPem) {
        return fromPublicKeyPem(publicKeyPem).publicKeyFingerprint();
    }

    /**
     * The private key as a PKCS#8 {@code PRIVATE KEY} PEM. Handle as a secret: never commit,
     * log, print, or include it in a bundle (CLAUDE.md invariant 7).
     */
    public String privateKeyPem() {
        if (privateKey == null) {
            throw new IllegalStateException("this signer is verify-only (no private key)");
        }
        try {
            return encodePem("PRIVATE KEY", PrivateKeyInfoFactory.createPrivateKeyInfo(privateKey).getEncoded());
        } catch (IOException e) {
            throw new UncheckedIOException("failed to encode private key", e);
        }
    }

    private static String encodePem(String type, byte[] der) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der);
        return "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
    }

    private static byte[] decodePem(String pem, String type) {
        String base64 = pem
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(base64);
    }
}
