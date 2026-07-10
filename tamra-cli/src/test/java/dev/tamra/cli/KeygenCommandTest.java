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
package dev.tamra.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.tamra.core.crypto.Ed25519Signer;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class KeygenCommandTest {

    private record Run(int code, String out, String err) {}

    private static Run run(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int code = TamraCli.execute(new PrintWriter(out), new PrintWriter(err), args);
        return new Run(code, out.toString(), err.toString());
    }

    @Test
    void generatesKeypairAndPrintsPublicKeyAndOpensslRecipe(@TempDir Path keystore) throws Exception {
        Run run = run("keygen", "--keystore", keystore.toString());

        assertEquals(0, run.code());
        Path priv = keystore.resolve("ed25519-private.pem");
        Path pub = keystore.resolve("ed25519-public.pem");
        assertTrue(Files.exists(priv), "private key written");
        assertTrue(Files.exists(pub), "public key written");

        assertTrue(run.out().contains("BEGIN PUBLIC KEY"), "prints the public key");
        assertTrue(run.out().contains("openssl pkeyutl -verify"), "prints the openssl recipe");
        assertFalse(run.out().contains("PRIVATE KEY"), "must never print the private key");

        // The written public key is a usable Ed25519 key.
        Ed25519Signer.fromPublicKeyPem(Files.readString(pub));
    }

    @Test
    void refusesToOverwriteExistingKeyWithoutForce(@TempDir Path keystore) throws Exception {
        run("keygen", "--keystore", keystore.toString());
        String before = Files.readString(keystore.resolve("ed25519-private.pem"));

        Run second = run("keygen", "--keystore", keystore.toString());

        assertNotEquals(0, second.code());
        assertTrue(second.err().contains("--force"), "error should point to --force");
        assertEquals(before, Files.readString(keystore.resolve("ed25519-private.pem")), "key must be unchanged");
    }

    @Test
    void forceOverwritesExistingKey(@TempDir Path keystore) throws Exception {
        run("keygen", "--keystore", keystore.toString());
        String before = Files.readString(keystore.resolve("ed25519-private.pem"));

        Run forced = run("keygen", "--keystore", keystore.toString(), "--force");

        assertEquals(0, forced.code());
        assertNotEquals(before, Files.readString(keystore.resolve("ed25519-private.pem")), "key must be replaced");
    }

    @Test
    void privateKeyIsOwnerOnly(@TempDir Path keystore) throws Exception {
        Path priv = keystore.resolve("ed25519-private.pem");
        assertEquals(0, run("keygen", "--keystore", keystore.toString()).code());

        assumeTrue(Files.getFileStore(priv).supportsFileAttributeView(PosixFileAttributeView.class),
                "filesystem does not support POSIX permissions");
        assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(priv),
                "private key must be readable/writable by the owner only");
    }
}
