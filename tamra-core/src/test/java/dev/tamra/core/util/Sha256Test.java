package dev.tamra.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class Sha256Test {

    @Test
    void matchesTheNistAbcVector() {
        // FIPS 180-2 published vector for SHA-256("abc").
        String expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        assertEquals(expected, Sha256.hex("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void producesLowercase64HexCharacters() {
        String hex = Sha256.hex(new byte[0]);
        assertEquals(64, hex.length());
        assertEquals(hex.toLowerCase(), hex);
    }
}
