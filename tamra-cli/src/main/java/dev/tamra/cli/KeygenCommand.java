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

import dev.tamra.core.crypto.Ed25519Signer;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * {@code tamra keygen} — the only sanctioned way to create Tamra signing keys
 * (CLAUDE.md invariant 7). Generates an Ed25519 keypair into the keystore directory, prints
 * the public key and the offline openssl verification recipe, and refuses to overwrite an
 * existing key without {@code --force}. Private keys are written locally, restricted to the
 * owner, and never printed.
 */
@Command(name = "keygen", mixinStandardHelpOptions = true,
        description = "Generate an Ed25519 signing keypair into the keystore directory.")
final class KeygenCommand implements Callable<Integer> {

    static final String PRIVATE_KEY_FILE = "ed25519-private.pem";
    static final String PUBLIC_KEY_FILE = "ed25519-public.pem";

    @Option(names = {"-k", "--keystore"}, paramLabel = "<dir>",
            defaultValue = "${env:TAMRA_KEYSTORE:-.tamra/keystore}",
            description = "Keystore directory (or env TAMRA_KEYSTORE; default: .tamra/keystore).")
    Path keystore;

    @Option(names = "--force", description = "Overwrite an existing key.")
    boolean force;

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() throws IOException {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();

        Path privateKey = keystore.resolve(PRIVATE_KEY_FILE);
        Path publicKey = keystore.resolve(PUBLIC_KEY_FILE);

        if (Files.exists(privateKey) && !force) {
            err.println("refusing to overwrite existing key at " + privateKey);
            err.println("pass --force to replace it (this invalidates signatures made with the old key).");
            err.flush();
            return 2;
        }

        Ed25519Signer signer = Ed25519Signer.generate();
        Files.createDirectories(keystore);
        writePrivateKey(privateKey, signer.privateKeyPem());
        Files.writeString(publicKey, signer.publicKeyPem());

        out.println("Generated Ed25519 keypair in " + keystore.toAbsolutePath());
        out.println("  private key: " + privateKey + "  (secret — never commit, log, or share)");
        out.println("  public key:  " + publicKey);
        out.println();
        out.println(signer.publicKeyPem().stripTrailing());
        out.println();
        out.println("Verify a raw signature made by this key offline with:");
        out.println("  openssl pkeyutl -verify -pubin -inkey " + publicKey
                + " -rawin -in <message> -sigfile <signature>");
        out.println("To verify an exported .tamrapatra bundle, see docs/verify-with-openssl.md");
        out.flush();
        return 0;
    }

    private static void writePrivateKey(Path path, String pem) throws IOException {
        // Create the file owner-only (rw-------) at creation time, so the private key is never
        // even briefly group/world-readable — no write-then-chmod TOCTOU window. Recreate the
        // file fresh (relevant under --force) so the restrictive mode is applied from birth.
        Files.deleteIfExists(path);
        try {
            Files.createFile(path, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rw-------")));
        } catch (UnsupportedOperationException nonPosixFilesystem) {
            // Best effort: on non-POSIX filesystems the key stays at default permissions.
            Files.createFile(path);
        }
        Files.writeString(path, pem);
    }
}
