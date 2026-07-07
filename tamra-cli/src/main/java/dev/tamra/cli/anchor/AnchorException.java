package dev.tamra.cli.anchor;

/** Thrown when anchoring (git or TSA) fails. */
public class AnchorException extends RuntimeException {

    public AnchorException(String message) {
        super(message);
    }

    public AnchorException(String message, Throwable cause) {
        super(message, cause);
    }
}
