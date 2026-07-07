# Edicts — mapping evidence to regulations

An **edict** is a versioned YAML rule pack that maps Tamra event types to the controls of a
regulation. It is deliberately *just data*: there is no rule engine. Loading and matching live
in `dev.tamra.core.edict` (`Edict`, `EdictRule`, `EdictLoader`), and each edict is one
well-crafted file. The MVP ships exactly one — the EU AI Act — and new regulations (ISO 42001,
DPDP, …) are added as additional files, not new code.

Built-in edicts live on the classpath at `tamra-core/src/main/resources/edicts/<id>.edict.yaml`
and are loaded with `EdictLoader.builtIn("<id>")`. User-supplied edicts can be loaded from any
file with `EdictLoader.load(path)`.

## Format

```yaml
id: eu-ai-act                     # stable identifier; also the file name <id>.edict.yaml
version: "0.1"                    # edict version

regulation:
  name: "EU AI Act"               # required
  reference: "Regulation (EU) 2024/1689"
  description: "…"

rules:                            # at least one
  - control: "Art. 12(1)"         # the control identifier (required)
    title: "Automatic recording of events (logging)"
    description: "…"              # human-readable obligation
    eventTypes: [LLM_CALL, TOOL_CALL, RETRIEVAL]   # required, at least one
    # attributes:                 # optional: all key/values must match the event's attributes
    #   tool: search

retention:                        # optional retention obligation
  control: "Art. 19"
  minimumMonths: 6
  description: "…"
```

### Matching

An event matches a rule when its `eventType` is in the rule's `eventTypes` **and** every entry
in the rule's optional `attributes` map equals the event's corresponding attribute. `Edict`
exposes:

- `rulesFor(event)` — the rules an event satisfies.
- `controlsFor(event)` — the distinct control ids an event maps to (e.g. `["Art. 12(1)", "Art. 19"]`).

`eventTypes` values are the frozen `EventType` names: `LLM_CALL`, `TOOL_CALL`, `RETRIEVAL`,
`HUMAN_APPROVAL`, `SESSION_START`, `SESSION_END`.

## Contributing a new edict

1. Create `tamra-core/src/main/resources/edicts/<id>.edict.yaml` following the format above.
2. Map each relevant control to the event types (and, if needed, attributes) that evidence it.
   Prefer a small number of clear, well-described rules over exhaustive ones.
3. Add a loader test asserting the file loads and that representative events map to the
   expected controls (see `EdictTest`).
4. Keep it one excellent file — resist building a rule engine. If a mapping cannot be expressed
   as `eventType` + `attributes`, raise an issue before extending the model.

The EU AI Act edict ([`eu-ai-act.edict.yaml`](../tamra-core/src/main/resources/edicts/eu-ai-act.edict.yaml))
is the reference example.
