package dev.tamra.core.canonical;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Validates {@link JsonCanonicalizer} against the official RFC 8785 (JCS) test vectors
 * from the reference implementation (cyberphone/json-canonicalization), committed under
 * {@code src/test/resources/jcs}. If Tamra's canonicalization ever diverges from these,
 * hashes computed by an independent JCS implementation would never match ours and
 * offline verification would break forever (CLAUDE.md invariant 2).
 */
class JcsTestVectorTest {

    @ParameterizedTest(name = "JCS vector: {0}")
    @ValueSource(strings = {"arrays", "french", "structures", "unicode", "values", "weird"})
    @DisplayName("canonical output byte-for-byte matches the RFC 8785 reference vectors")
    void matchesReferenceVector(String name) throws IOException {
        byte[] input = readResource("/jcs/input/" + name + ".json");
        String expected = new String(readResource("/jcs/output/" + name + ".json"), StandardCharsets.UTF_8);

        String actual = new String(JsonCanonicalizer.canonicalize(input), StandardCharsets.UTF_8);

        assertEquals(expected, actual);
    }

    private static byte[] readResource(String path) throws IOException {
        try (InputStream in = JcsTestVectorTest.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing test resource: " + path);
            }
            return in.readAllBytes();
        }
    }
}
