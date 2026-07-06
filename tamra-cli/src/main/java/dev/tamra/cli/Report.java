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
