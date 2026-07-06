package dev.tamra.core.canonical;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Locks the ECMAScript / RFC 8785 number serialization contract with explicit cases,
 * complementing {@link JcsTestVectorTest}. These exact renderings are frozen: a change
 * here is a change to the hashed format.
 */
class EcmaNumberFormatTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "0.0,        0",
            "-0.0,       0",
            "1.0,        1",
            "-1.5,       -1.5",
            "4.5,        4.5",
            "100.0,      100",
            "0.002,      0.002",
            "0.000001,   0.000001",
            "0.0000001,  1e-7",
            "1e21,       1e+21",
            "1e30,       1e+30",
            "1e-27,      1e-27",
    })
    void serializesLikeEcmaScript(double value, String expected) {
        assertEquals(expected, JsonCanonicalizer.ecmaNumberToString(value));
    }
}
