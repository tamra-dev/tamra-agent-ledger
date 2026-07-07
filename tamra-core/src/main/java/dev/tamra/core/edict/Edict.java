package dev.tamra.core.edict;

import dev.tamra.core.model.EvidenceEvent;
import java.util.List;
import java.util.Objects;

/**
 * A versioned compliance rule pack mapping evidence event types to the controls of a
 * regulation (CLAUDE.md vocabulary). The MVP ships exactly one edict —
 * {@code eu-ai-act.edict.yaml} — and there is deliberately no rule <em>engine</em>: an edict
 * is one excellent data file plus the small, pure matching in this record.
 *
 * @param id         stable identifier, e.g. {@code eu-ai-act}
 * @param version    edict version
 * @param regulation the regulation this edict maps to
 * @param rules      the mapping rules (at least one)
 * @param retention  retention policy, if the regulation specifies one (nullable)
 */
public record Edict(
        String id,
        String version,
        Regulation regulation,
        List<EdictRule> rules,
        Retention retention) {

    public Edict {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(regulation, "regulation");
        Objects.requireNonNull(rules, "rules");
        if (rules.isEmpty()) {
            throw new IllegalArgumentException("edict '" + id + "' has no rules");
        }
        rules = List.copyOf(rules);
    }

    /** The rules whose criteria the event satisfies. */
    public List<EdictRule> rulesFor(EvidenceEvent event) {
        return rules.stream().filter(rule -> rule.matches(event)).toList();
    }

    /** The distinct control identifiers the event maps to (e.g. {@code ["Art. 12(1)", "Art. 19"]}). */
    public List<String> controlsFor(EvidenceEvent event) {
        return rulesFor(event).stream().map(EdictRule::control).distinct().toList();
    }
}
