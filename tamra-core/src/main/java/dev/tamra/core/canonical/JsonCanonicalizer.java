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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * RFC 8785 (JSON Canonicalization Scheme, JCS) canonicalization.
 *
 * <p>Produces the single canonical UTF-8 byte serialization of a JSON value so that any
 * two conforming implementations hash identical inputs to identical digests. This is the
 * frozen serialization underlying Tamra's hash chain (CLAUDE.md invariant 2): it must
 * never diverge from the RFC, or offline verification breaks. Validated against the
 * official JCS reference test vectors.
 *
 * <p>Implemented directly on top of Jackson because {@code tamra-core} may only depend on
 * Jackson and BouncyCastle; the reference JCS library cannot be added.
 *
 * <p>Rules implemented, per RFC 8785 sections 3.2.1&ndash;3.2.3:
 * <ul>
 *   <li>object members sorted by the UTF-16 code units of their names;</li>
 *   <li>no insignificant whitespace;</li>
 *   <li>strings escaped minimally (only {@code "}, {@code \}, and control characters
 *       U+0000&ndash;U+001F), non-ASCII emitted as raw UTF-8;</li>
 *   <li>numbers serialized per the ECMAScript {@code Number.prototype.toString} rules.</li>
 * </ul>
 */
public final class JsonCanonicalizer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonCanonicalizer() {}

    /** Parses UTF-8 JSON and returns its canonical UTF-8 serialization. */
    public static byte[] canonicalize(byte[] utf8Json) {
        final JsonNode root;
        try {
            root = MAPPER.readTree(utf8Json);
        } catch (IOException e) {
            throw new UncheckedIOException("input is not valid JSON", e);
        }
        if (root == null || root.isMissingNode()) {
            throw new IllegalArgumentException("input is not valid JSON");
        }
        return canonicalize(root).getBytes(StandardCharsets.UTF_8);
    }

    /** Returns the canonical string serialization of an already-parsed JSON tree. */
    public static String canonicalize(JsonNode node) {
        StringBuilder out = new StringBuilder();
        write(node, out);
        return out.toString();
    }

    private static void write(JsonNode node, StringBuilder out) {
        switch (node.getNodeType()) {
            case OBJECT -> writeObject(node, out);
            case ARRAY -> writeArray(node, out);
            case STRING -> writeString(node.textValue(), out);
            case NUMBER -> out.append(formatNumber(node));
            case BOOLEAN -> out.append(node.booleanValue() ? "true" : "false");
            case NULL -> out.append("null");
            default -> throw new IllegalArgumentException(
                    "unsupported JSON node type for canonicalization: " + node.getNodeType());
        }
    }

    private static void writeObject(JsonNode node, StringBuilder out) {
        // Collect and sort member names by UTF-16 code units (String.compareTo semantics).
        List<String> names = new ArrayList<>(node.size());
        for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
            names.add(it.next());
        }
        names.sort(JsonCanonicalizer::compareUtf16);

        out.append('{');
        boolean first = true;
        for (String name : names) {
            if (!first) {
                out.append(',');
            }
            first = false;
            writeString(name, out);
            out.append(':');
            write(node.get(name), out);
        }
        out.append('}');
    }

    private static void writeArray(JsonNode node, StringBuilder out) {
        out.append('[');
        boolean first = true;
        for (JsonNode element : node) {
            if (!first) {
                out.append(',');
            }
            first = false;
            write(element, out);
        }
        out.append(']');
    }

    /**
     * Compares two strings by UTF-16 code units. Equivalent to {@link String#compareTo};
     * spelled out to document the RFC 8785 sort key and pin the behavior against JDK drift.
     */
    private static int compareUtf16(String a, String b) {
        int min = Math.min(a.length(), b.length());
        for (int i = 0; i < min; i++) {
            char ca = a.charAt(i);
            char cb = b.charAt(i);
            if (ca != cb) {
                return ca - cb;
            }
        }
        return a.length() - b.length();
    }

    // --- String escaping (RFC 8785 section 3.2.2.2) ---

    private static void writeString(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\t' -> out.append("\\t");
                case '\n' -> out.append("\\n");
                case '\f' -> out.append("\\f");
                case '\r' -> out.append("\\r");
                default -> {
                    if (c < 0x20) {
                        out.append("\\u").append(hex4(c));
                    } else {
                        // All other characters, including non-ASCII, are emitted literally
                        // (the StringBuilder is later UTF-8 encoded).
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    private static String hex4(int c) {
        String h = Integer.toHexString(c);
        return "0000".substring(h.length()) + h;
    }

    // --- Number serialization (RFC 8785 section 3.2.2.3, ECMAScript Number::toString) ---

    private static String formatNumber(JsonNode node) {
        if (node.isIntegralNumber()) {
            return node.bigIntegerValue().toString();
        }
        double value = node.doubleValue();
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException("NaN and Infinity are not valid JSON numbers");
        }
        return ecmaNumberToString(value);
    }

    /**
     * Serializes a finite double per ECMAScript's {@code Number.prototype.toString()} (and thus
     * RFC 8785): the shortest round-tripping decimal, with ES6 placement of the decimal point /
     * exponent. Relies on {@link Double#toString(double)} (JDK 19+) for the digits, reformatting
     * the layout to ES6.
     *
     * <p>Caveat: for a handful of subnormal doubles (e.g. {@code Double.MIN_VALUE}) Java's
     * {@code Double.toString} is round-tripping but not the ES6-shortest form, so the output can
     * differ from a strict JCS implementation. This does not affect Tamra's chain: the canonical
     * event and checkpoint models contain only strings and a {@code long} — no double ever
     * enters a sealed hash. The full number path exists for correctness/interop of the general
     * canonicalizer only.
     */
    static String ecmaNumberToString(double value) {
        if (value == 0.0) {
            return "0"; // also normalizes -0.0
        }
        String sign = value < 0 ? "-" : "";
        BigDecimal bd = new BigDecimal(Double.toString(Math.abs(value))).stripTrailingZeros();

        String digits = bd.unscaledValue().abs().toString(); // the significand s
        int k = digits.length();
        int n = k - bd.scale(); // exponent such that value = s * 10^(n - k)

        String magnitude;
        if (k <= n && n <= 21) {
            // integer with trailing zeros, e.g. 100
            magnitude = digits + "0".repeat(n - k);
        } else if (0 < n && n <= 21) {
            // decimal point inside the digits, e.g. 1.5
            magnitude = digits.substring(0, n) + "." + digits.substring(n);
        } else if (-6 < n && n <= 0) {
            // leading "0." then zeros, e.g. 0.001
            magnitude = "0." + "0".repeat(-n) + digits;
        } else if (k == 1) {
            // single-digit significand in exponential form, e.g. 1e+30
            magnitude = digits + "e" + exponent(n - 1);
        } else {
            // multi-digit significand in exponential form, e.g. 1.5e+30
            magnitude = digits.charAt(0) + "." + digits.substring(1) + "e" + exponent(n - 1);
        }
        return sign + magnitude;
    }

    private static String exponent(int e) {
        return (e >= 0 ? "+" : "-") + Math.abs(e);
    }
}
