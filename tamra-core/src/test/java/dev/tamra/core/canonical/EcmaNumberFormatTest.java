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
