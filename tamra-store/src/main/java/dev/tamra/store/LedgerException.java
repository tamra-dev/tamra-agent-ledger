package dev.tamra.store;

/** Unchecked wrapper for failures in the ledger store (SQL, serialization, etc.). */
public class LedgerException extends RuntimeException {

    public LedgerException(String message, Throwable cause) {
        super(message, cause);
    }
}
