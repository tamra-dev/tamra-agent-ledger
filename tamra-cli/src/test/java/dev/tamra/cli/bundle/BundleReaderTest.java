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
package dev.tamra.cli.bundle;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A .tamrapatra is often verified from an untrusted party, so reading it must be bounded. */
class BundleReaderTest {

    private static Path zipWith(Path dir, String name, int entries, int bytesEach) throws IOException {
        Path z = dir.resolve(name);
        try (ZipOutputStream zout = new ZipOutputStream(Files.newOutputStream(z))) {
            for (int i = 0; i < entries; i++) {
                zout.putNextEntry(new ZipEntry("entry-" + i));
                zout.write(new byte[bytesEach]);
                zout.closeEntry();
            }
        }
        return z;
    }

    @Test
    void rejectsAnOversizedEntry(@TempDir Path dir) throws Exception {
        Path z = zipWith(dir, "big.tamrapatra", 1, 4096);
        IOException ex = assertThrows(IOException.class,
                () -> BundleReader.read(z, 1024, 1_000_000, 64));   // 1 KiB per-entry cap
        assertTrue(ex.getMessage().contains("maximum size"), ex.getMessage());
    }

    @Test
    void rejectsTooManyEntries(@TempDir Path dir) throws Exception {
        Path z = zipWith(dir, "many.tamrapatra", 5, 10);
        IOException ex = assertThrows(IOException.class,
                () -> BundleReader.read(z, 1_000_000, 1_000_000, 3));   // cap 3 entries
        assertTrue(ex.getMessage().contains("too many entries"), ex.getMessage());
    }

    @Test
    void rejectsExceedingTheTotalSize(@TempDir Path dir) throws Exception {
        Path z = zipWith(dir, "total.tamrapatra", 4, 500);            // 2 KiB total
        IOException ex = assertThrows(IOException.class,
                () -> BundleReader.read(z, 1_000_000, 1000, 64));      // 1 KB total cap
        assertTrue(ex.getMessage().contains("maximum uncompressed size"), ex.getMessage());
    }
}
