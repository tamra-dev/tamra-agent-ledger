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

import java.io.PrintWriter;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/**
 * The {@code tamra} command-line entry point. Verification (`verify`, `verify --bundle`) is
 * the credibility of the whole project, so it lives in a standalone runnable JAR with no
 * Spring and no network beyond the database it is pointed at.
 */
@Command(
        name = "tamra",
        mixinStandardHelpOptions = true,
        versionProvider = VersionProvider.class,
        description = "Tamra — the tamper-evident evidence ledger for AI agents.",
        subcommands = {VerifyCommand.class, KeygenCommand.class, ExportCommand.class,
                AnchorCommand.class, SeedCommand.class})
public final class TamraCli implements Runnable {

    static {
        // Belt-and-suspenders: a no-op SLF4J binding already routes Flyway's migration logging
        // to nothing, but if it ever falls back to java.util.logging, keep it below WARNING so a
        // CLI user never sees the verbose JDBC URL / driver-default dump on `seed`, `verify`, etc.
        java.util.logging.Logger.getLogger("org.flywaydb").setLevel(java.util.logging.Level.WARNING);
    }

    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    /** Runs the CLI with explicit writers; returns the process exit code. Used by tests. */
    public static int execute(PrintWriter out, PrintWriter err, String... args) {
        return new CommandLine(new TamraCli()).setOut(out).setErr(err).execute(args);
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new TamraCli()).execute(args));
    }
}
