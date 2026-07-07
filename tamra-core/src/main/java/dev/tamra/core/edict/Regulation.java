package dev.tamra.core.edict;

import java.util.Objects;

/**
 * Metadata about the regulation an {@link Edict} maps to.
 *
 * @param name        human name, e.g. {@code "EU AI Act"}
 * @param reference   formal reference, e.g. {@code "Regulation (EU) 2024/1689"}
 * @param description a short description of scope
 */
public record Regulation(String name, String reference, String description) {

    public Regulation {
        Objects.requireNonNull(name, "name");
    }
}
