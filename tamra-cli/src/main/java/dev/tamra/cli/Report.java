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

/**
 * Crisp, consistent verification output for both the database and bundle paths. The message
 * a verifier sees when tampering is caught is a marketing asset — keep it excellent.
 */
final class Report {

    private Report() {}

    static int valid(PrintWriter out, int eventCount, long headSequence, String headHash) {
        out.println("✓ Chain VALID");
        out.printf("  events:        %d%n", eventCount);
        out.printf("  head sequence: %d%n", headSequence);
        out.printf("  head hash:     %s%n", headHash);
        out.flush();
        return 0;
    }

    static int broken(PrintWriter out, long brokenSequence, String detail) {
        out.println("✗ Chain BROKEN at sequence " + brokenSequence);
        out.println("  reason: " + detail);
        out.flush();
        return 1;
    }
}
