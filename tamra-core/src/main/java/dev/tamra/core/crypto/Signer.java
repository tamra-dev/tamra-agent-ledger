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
