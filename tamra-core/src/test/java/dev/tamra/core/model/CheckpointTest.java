package dev.tamra.core.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.crypto.SignedCheckpoint;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CheckpointTest {

    private static Checkpoint sample() {
        return Checkpoint.of(500L, "a".repeat(64), Instant.parse("2026-07-06T12:00:00Z"));
    }

    @Test
    void canonicalJsonMatchesFrozenGoldenVector() {
        String expected = "{"
                + "\"chainHeadHash\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\","
                + "\"chainHeadSequence\":500,"
                + "\"schemaVersion\":\"tamra.checkpoint/v0.1\","
                + "\"timestamp\":\"2026-07-06T12:00:00Z\""
                + "}";
        assertEquals(expected, sample().canonicalJson());
    }

    @Test
    void signedCheckpointVerifies() {
        Ed25519Signer signer = Ed25519Signer.generate();
        SignedCheckpoint signed = SignedCheckpoint.sign(sample(), signer);

        assertEquals("Ed25519", signed.signatureAlgorithm());
        assertTrue(signed.verify());
    }

    @Test
    void tamperedCheckpointFailsVerification() {
        Ed25519Signer signer = Ed25519Signer.generate();
        SignedCheckpoint signed = SignedCheckpoint.sign(sample(), signer);

        // Same signature and key, but a different chain head — must not verify.
        Checkpoint forged = Checkpoint.of(999L, "a".repeat(64), Instant.parse("2026-07-06T12:00:00Z"));
        SignedCheckpoint tampered = new SignedCheckpoint(
                forged, signed.signatureAlgorithm(), signed.signatureBase64(), signed.publicKeyPem());

        assertFalse(tampered.verify());
    }

    @Test
    void malformedSignatureVerifiesFalseRatherThanThrowing() {
        SignedCheckpoint malformed = new SignedCheckpoint(
                sample(), "Ed25519", "not-valid-base64!!!", Ed25519Signer.generate().publicKeyPem());
        assertFalse(malformed.verify());
    }
}
