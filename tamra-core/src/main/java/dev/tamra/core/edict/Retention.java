package dev.tamra.core.edict;

/**
 * A retention obligation (e.g. EU AI Act Article 19's six-month minimum).
 *
 * @param control        the control this retention policy corresponds to, e.g. {@code "Art. 19"}
 * @param minimumMonths  minimum retention period in months
 * @param description    human-readable statement of the obligation and how it is satisfied
 */
public record Retention(String control, int minimumMonths, String description) {
}
