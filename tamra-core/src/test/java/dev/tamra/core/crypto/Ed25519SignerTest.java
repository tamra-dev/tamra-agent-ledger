package dev.tamra.core.crypto;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class Ed25519SignerTest {

    private static final byte[] MESSAGE = "the copper plate".getBytes(UTF_8);

    @Test
    void algorithmIsEd25519() {
        assertEquals("Ed25519", Ed25519Signer.generate().algorithm());
    }

    @Test
    void signAndVerifyRoundTrip() {
        Ed25519Signer signer = Ed25519Signer.generate();
        byte[] signature = signer.sign(MESSAGE);

        assertTrue(signer.verify(MESSAGE, signature));
        assertFalse(signer.verify("different".getBytes(UTF_8), signature));
    }

    @Test
    void tamperedSignatureFailsVerification() {
        Ed25519Signer signer = Ed25519Signer.generate();
        byte[] signature = signer.sign(MESSAGE);
        signature[0] ^= 0x01;
        assertFalse(signer.verify(MESSAGE, signature));
    }

    @Test
    void privateKeyPemRoundTripsAndCanStillSign() {
        Ed25519Signer original = Ed25519Signer.generate();
        String pem = original.privateKeyPem();

        Ed25519Signer reloaded = Ed25519Signer.fromPrivateKeyPem(pem);
        byte[] signature = reloaded.sign(MESSAGE);

        assertTrue(reloaded.verify(MESSAGE, signature));
        // A signature made by the reloaded key verifies under the original's public key.
        assertTrue(original.verify(MESSAGE, signature));
        assertEquals(original.publicKeyPem(), reloaded.publicKeyPem());
    }

    @Test
    void publicKeyPemGivesAVerifyOnlySignerThatCannotSign() {
        Ed25519Signer original = Ed25519Signer.generate();
        byte[] signature = original.sign(MESSAGE);

        Ed25519Signer verifier = Ed25519Signer.fromPublicKeyPem(original.publicKeyPem());
        assertTrue(verifier.verify(MESSAGE, signature));
        assertThrows(IllegalStateException.class, () -> verifier.sign(MESSAGE));
    }

    @Test
    void exportedPemsHaveStandardPkcs8AndSpkiHeaders() {
        Ed25519Signer signer = Ed25519Signer.generate();
        assertTrue(signer.privateKeyPem().startsWith("-----BEGIN PRIVATE KEY-----"));
        assertTrue(signer.publicKeyPem().startsWith("-----BEGIN PUBLIC KEY-----"));
    }
}
