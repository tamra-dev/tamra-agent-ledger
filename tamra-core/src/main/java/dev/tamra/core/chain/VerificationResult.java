package dev.tamra.core.chain;

/**
 * The outcome of verifying a chain: either {@code VALID}, or the sequence number of the
 * first event that failed a check, with a human-readable reason.
 *
 * @param valid           true if the whole chain verified
 * @param brokenSequence  the sequence number of the first broken event, or {@code -1} when valid
 * @param detail          a short explanation ({@code "OK"} when valid)
 */
public record VerificationResult(boolean valid, long brokenSequence, String detail) {

    public static VerificationResult ok() {
        return new VerificationResult(true, -1L, "OK");
    }

    public static VerificationResult brokenAt(long sequenceNumber, String detail) {
        return new VerificationResult(false, sequenceNumber, detail);
    }
}
