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
package dev.tamra.cli.anchor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Publishes anchors by committing the {@link AnchorLog} file to a git repository (and optionally
 * pushing it to a remote). Uses the {@code git} CLI so no git library is pulled in. Committing
 * the append-only anchor log to a repo whose history the operator does not control is what makes
 * the publication tamper-evident.
 */
public final class GitAnchor {

    private GitAnchor() {}

    /** Stages and commits {@code anchors.jsonl} in {@code repoDir}; pushes if {@code push} is set. */
    public static void commit(Path repoDir, long sequence, boolean push) {
        run(repoDir, "git", "add", AnchorLog.FILE_NAME);
        run(repoDir, "git", "commit", "-m", "tamra anchor: chain head at sequence " + sequence);
        if (push) {
            run(repoDir, "git", "push");
        }
    }

    private static void run(Path dir, String... command) {
        try {
            Process process = new ProcessBuilder(command)
                    .directory(dir.toFile())
                    .redirectErrorStream(true)
                    .start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int code = process.waitFor();
            if (code != 0) {
                throw new AnchorException("git command failed (" + String.join(" ", command) + "):\n" + output);
            }
        } catch (IOException e) {
            throw new AnchorException("failed to run git in " + dir, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AnchorException("interrupted running git in " + dir, e);
        }
    }
}
