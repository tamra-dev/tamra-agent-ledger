# How teams use Tamra

Tamra is **passive infrastructure you add to an agent you already run**. You don't build against
a Tamra API — you add one dependency and a signing key, and your agent's actions start getting
sealed into a tamper-evident ledger in your own database. The only Tamra symbol most apps ever
call is `HumanApprovalRecorder`.

This page is the day-to-day integration and operations guide. For copy-pasteable **integration
recipes** (tool-using agent + human approval, capturing your own event types, using Tamra without
Spring AI) and **worked scenarios** (a dispute, an audit, an incident), see
[examples.md](examples.md). For the frozen evidence format see [SPEC.md](SPEC.md); for the
quickstart demo see the [README](../README.md).

---

## 1. Integrate (developers, once)

A typical adopter already has a Spring AI agent — a real `ChatModel` (OpenAI, Anthropic, Ollama,
Bedrock, …) with *that provider's* API key, real endpoints, and a Postgres:

```java
@Service
class SupportAgent {
    private final ChatClient chat;
    SupportAgent(ChatClient.Builder builder) { this.chat = builder.build(); }

    String handle(String question) {
        return chat.prompt().user(question).call().content();
    }
}
```

To adopt Tamra:

**a) Add one dependency.**
```xml
<dependency>
  <groupId>dev.tamra</groupId>
  <artifactId>tamra-spring-boot-starter</artifactId>
  <version>0.1.0</version>
</dependency>
```

**b) Add a little config.** Tamra writes to your existing datasource and needs a signing key:
```properties
# application.properties
tamra.keystore.path=/etc/tamra/keystore     # a mounted secret in production
# spring.datasource.* is your existing Postgres — Tamra creates its tables (evidence_events,
# checkpoints, chain_heads) via Flyway on first boot; no manual SQL.
```

**c) Provision a signing key once**, out of band — at deploy/provision time, never in code:
```sh
tamra keygen --keystore /etc/tamra/keystore   # Ed25519 keypair; the private key never leaves the box
```

That's the whole integration. **Your agent code does not change.** `LLM_CALL` and `TOOL_CALL`
events are captured automatically by the auto-configured advisor.

> **Tamra needs no API key** — your *model* does. Tamra adds zero external calls and nothing
> leaves the machine; it only hashes and seals what already flows through your agent.

## 2. What's captured automatically vs what you call

| Event | How it's captured |
|---|---|
| `LLM_CALL` | Automatically, per chat call (model, token counts, payload hash). |
| `TOOL_CALL` | Automatically, per tool the model invokes. |
| `HUMAN_APPROVAL` | **You call it** where a human signs off (EU AI Act Article 14). |

The one explicit call — inject `HumanApprovalRecorder` (provided by the starter) and record the
decision:
```java
@Service
class RefundFlow {
    private final HumanApprovalRecorder approvals;
    RefundFlow(HumanApprovalRecorder approvals) { this.approvals = approvals; }

    void onApproved(String sessionId, String approver, String refundId) {
        approvals.record(sessionId, approver, "APPROVED", "refund " + refundId);
    }
}
```
`record(sessionId, approver, decision, subject)` — the `subject` is hashed into the event;
its plaintext is stored only if you opt into full-payload capture.

## 3. Configuration essentials

Everything is under the `tamra.*` prefix; the defaults are production-safe. The two you'll
usually set are `tamra.keystore.path` and your datasource. The full table is in the
[README Configuration section](../README.md#configuration). The ones that matter operationally:

- `tamra.capture.full-payload` (default **`false`**) — hash-only. Keep it off unless you have a
  reason to store raw prompts/responses; with it on, sensitive content lives in the ledger (and
  can reach the dead-letter file/stderr on a store outage).
- `tamra.async.*` — the writer is backpressure-safe (blocks when full, never silently drops;
  spills to a dead-letter file on prolonged store failure rather than losing events).
- `tamra.checkpoint.interval` (default `1h`) — how often a signed chain-head checkpoint is written.

## 4. Operate the ledger (ops / compliance)

The `tamra` CLI is a standalone tool used **outside** the app — by ops, compliance, or an
auditor — not embedded in your service. Get it from the
[GitHub Release](https://github.com/tamra-dev/tamra-agent-ledger/releases/latest) (`tamra.jar`).

| Who | Command | When |
|---|---|---|
| Ops / CI | `tamra verify --url … --user … --password …` | Scheduled integrity check; incident response |
| Compliance | `tamra export --from … --to … --edict eu-ai-act --out audit.tamrapatra --url …` | An auditor or regulator asks for the record |
| Ops | `tamra anchor --git <repo> --tsa <url> --url …` | Periodically publish the chain head for independent, dated proof |

A good baseline: run `tamra verify` on a schedule (cron/CI) so tampering is detected quickly, and
`tamra anchor` periodically so you have external, timestamped proof of the head that predates any
dispute.

## 5. The payoff — an auditor verifies offline

`tamra export` produces an **Agent Tamrapatra** (`.tamrapatra`): a signed, portable bundle
(events, checkpoints, the signing public key, the edict, native receipts, a `REPORT.html`). The
auditor verifies it with **no database and no network**, and doesn't have to trust you:

```sh
tamra verify --bundle audit.tamrapatra                        # ✓ VALID, fully offline
tamra verify --bundle audit.tamrapatra --pubkey operator.pub  # also PIN your key as the expected signer
```

They can even verify the signature by hand with nothing but `openssl` — see
[verify-with-openssl.md](verify-with-openssl.md). To prove the bundle is *yours* (not a forgery
re-signed by someone else), the auditor pins your public key with `--pubkey` or compares the
printed signer fingerprint out of band.

## 6. Production notes

- **Key management.** The private key is your root of trust. Generate it with `tamra keygen`,
  mount it as a secret (never commit/log/bake into an image), back it up, and rotate deliberately
  — rotating invalidates signatures made with the old key. Bundles only ever carry the public key.
- **Database.** By default the ledger shares your app's primary datasource. For blast-radius
  isolation you can point it at a dedicated database/schema. Never grant the app's runtime role
  the ability to disable triggers — the append-only guarantee depends on that (a superuser can,
  which is exactly the threat model `tamra verify` covers: the hash chain catches even a
  privileged edit).
- **Retention.** See [retention.md](retention.md) for the Article 19 posture.

## Known limitations (0.1.0)

- **Internal tool execution.** `TOOL_CALL` capture works when the model response carries the tool
  calls. Providers that execute tools *internally* and return only final text aren't fully
  captured yet — robust per-round capture needs a tool-callback hook (roadmap). `LLM_CALL` and
  `HUMAN_APPROVAL` capture are solid.
- **Streaming.** `ChatClient.stream()` calls aren't captured yet (only `call()`); a streaming
  advisor is future work.

See the [README roadmap](../README.md#roadmap) for what's next and how to contribute.
