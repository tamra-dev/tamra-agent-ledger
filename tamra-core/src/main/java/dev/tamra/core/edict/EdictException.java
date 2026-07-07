package dev.tamra.core.edict;

/** Thrown when an edict cannot be found, read, or parsed. */
public class EdictException extends RuntimeException {

    public EdictException(String message) {
        super(message);
    }

    public EdictException(String message, Throwable cause) {
        super(message, cause);
    }
}
