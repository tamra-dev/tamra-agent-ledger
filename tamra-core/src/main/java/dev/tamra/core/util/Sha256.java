package dev.tamra.core.util;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SHA-256 helper. SHA-256 is Tamra's only content-hash algorithm (CLAUDE.md tech
 * standards); digests are rendered as lowercase hex to keep the openssl verification
 * recipe simple.
 */
public final class Sha256 {

    private static final HexFormat HEX = HexFormat.of(); // lowercase, no separators

    private Sha256() {}

    /** Returns the lowercase hex SHA-256 digest of the given bytes. */
    public static String hex(byte[] input) {
        return HEX.formatHex(digest(input));
    }

    /** Returns the raw 32-byte SHA-256 digest of the given bytes. */
    public static byte[] digest(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is mandated on every conforming JVM; its absence is unrecoverable.
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
