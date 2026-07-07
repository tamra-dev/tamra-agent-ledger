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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.tamra.core.model.Checkpoint;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves the offline auditor story is real (CLAUDE.md invariant 3): a signature Tamra
 * produces with BouncyCastle Ed25519 verifies with nothing but stock {@code openssl},
 * using the exact recipe documented in {@code docs/verify-with-openssl.md}. Skipped when
 * no OpenSSL (Ed25519-capable) binary is available; runs in CI where one is present.
 */
class OpensslVerificationTest {

    @Test
    void opensslVerifiesATamraCheckpointSignature(@TempDir Path dir) throws IOException, InterruptedException {
        Optional<String> openssl = findOpenssl();
        assumeTrue(openssl.isPresent(), "no Ed25519-capable openssl on this machine");

        // 1. Tamra signs the canonical bytes of a checkpoint.
        Ed25519Signer signer = Ed25519Signer.generate();
        Checkpoint checkpoint = Checkpoint.of(500L, "a".repeat(64), Instant.parse("2026-07-06T12:00:00Z"));
        byte[] message = checkpoint.canonicalBytes();
        byte[] signature = signer.sign(message);

        // 2. Export public key + message + signature as an auditor would receive them.
        Path pub = dir.resolve("checkpoint.pub.pem");
        Path msg = dir.resolve("checkpoint.canonical.json");
        Path sig = dir.resolve("checkpoint.sig");
        Files.writeString(pub, signer.publicKeyPem(), StandardCharsets.UTF_8);
        Files.write(msg, message);
        Files.write(sig, signature);

        // 3. The documented openssl recipe verifies it.
        int exit = run(dir, openssl.get(),
                "pkeyutl", "-verify", "-pubin", "-inkey", pub.toString(),
                "-rawin", "-in", msg.toString(), "-sigfile", sig.toString());
        assertEquals(0, exit, "openssl should verify a genuine Tamra signature");

        // 4. Tampering with the message must make openssl reject it.
        Files.write(msg, "tampered".getBytes(StandardCharsets.UTF_8));
        int tamperedExit = run(dir, openssl.get(),
                "pkeyutl", "-verify", "-pubin", "-inkey", pub.toString(),
                "-rawin", "-in", msg.toString(), "-sigfile", sig.toString());
        assertEquals(1, tamperedExit, "openssl must reject a tampered message");
    }

    private static int run(Path cwd, String... command) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(command).directory(cwd.toFile()).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes(); // drain to avoid blocking
        return p.waitFor();
    }

    /** Returns a real OpenSSL binary (LibreSSL lacks {@code pkeyutl -rawin} for Ed25519). */
    private static Optional<String> findOpenssl() {
        List<String> candidates = List.of(
                "openssl",
                "/opt/homebrew/opt/openssl@3/bin/openssl",
                "/usr/local/opt/openssl@3/bin/openssl",
                "/usr/bin/openssl");
        for (String candidate : candidates) {
            try {
                Process p = new ProcessBuilder(candidate, "version").redirectErrorStream(true).start();
                String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                p.waitFor();
                if (p.exitValue() == 0 && out.contains("OpenSSL")) {
                    return Optional.of(candidate);
                }
            } catch (IOException | InterruptedException ignored) {
                // try the next candidate
            }
        }
        return Optional.empty();
    }
}
