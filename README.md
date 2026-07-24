# Tamra — the tamper-evident evidence ledger for AI agents

[![Maven Central](https://img.shields.io/maven-central/v/dev.tamra/tamra-spring-boot-starter?label=Maven%20Central)](https://central.sonatype.com/artifact/dev.tamra/tamra-spring-boot-starter)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue)](LICENSE)
[![Java](https://img.shields.io/badge/Java-21-orange)](#compatibility)

### Prove what your AI agent actually did.

**The fully open, self-hosted evidence ledger for AI agents — hash-chained, signed, and verifiable
offline by anyone. Your database, your keys, no API key.**

![Tamra demo: tamper a sealed event by hand as a Postgres superuser, and `tamra verify` catches it at the exact sequence](docs/demo.gif)
> _Demo: add one dependency → run your agent → tamper with the database by hand →
> `tamra verify` catches it → `tamra export` produces a signed Agent Tamrapatra.
> "No signup, no API key, no data left this machine."_

Tamra seals agent events (LLM calls, tool calls, human approvals) into a SHA-256 hash chain
in **your** PostgreSQL, signs checkpoints with **your** Ed25519 keys, maps them to regulatory
controls (EU AI Act Articles 12/14/19), and exports signed, portable evidence bundles that an
auditor can verify offline with nothing but `openssl`. No API key, no cloud in the loop, zero
marginal cost per event.

## Why Tamra? (30 seconds)

Your agent's logs live in the same database your app writes to, under your team's credentials —
mutable by definition. The moment someone **challenges** what your agent did, ordinary logs prove
almost nothing. Tamra makes the record **tamper-evident and independently verifiable**, so it
holds up exactly when it matters:

- **A customer disputes an action** → export a signed evidence bundle their counsel verifies
  offline, without trusting you.
- **A regulator asks for your AI Act records** → the bundle maps each event to EU AI Act
  Articles 12/14/19 and proves the log wasn't edited after the fact.
- **After an incident — "was the audit log altered?"** → `tamra verify` answers in one command,
  and names the exact record if it was.

Observability tells *you* whether your agent works; Tamra proves to *someone who doesn't trust
you* what it did. See [worked scenarios and integration recipes](docs/examples.md).

## Add Tamra to a Spring AI agent

One dependency turns an ordinary Spring Boot / Spring AI agent into an evidence-producing
one — `LLM_CALL` and `TOOL_CALL` capture require no code changes:

```xml
<dependency>
  <groupId>dev.tamra</groupId>
  <artifactId>tamra-spring-boot-starter</artifactId>
  <version>0.1.2</version>
</dependency>
```

Point it at your Postgres and give it a signing key, and every agent action is sealed into
the hash chain:

```properties
# application.properties
spring.datasource.url=jdbc:postgresql://localhost:5432/tamra
tamra.keystore.path=./.tamra/keystore     # generate the key with `tamra keygen` (see Keys, below)
```

All three libraries are on Maven Central (`dev.tamra:tamra-core`, `:tamra-store`,
`:tamra-spring-boot-starter`, version `0.1.2`). The `tamra` CLI ships as a signed uber-jar on
the [latest GitHub Release](https://github.com/tamra-dev/tamra-agent-ledger/releases/latest) —
download `tamra.jar` if you only want to verify bundles and don't want to build from source.

**New to Tamra?** Follow the [**zero-to-working tutorial**](docs/getting-started.md) — an empty
folder to a running evidence-producing agent in ~15 minutes. For the full picture — real-agent
integration, key provisioning, and the ops/audit workflow — see [docs/usage.md](docs/usage.md);
[Configuration](#configuration) has the `tamra.*` reference.

## Quickstart — a verified chain, then catch a tamper

**Prerequisites:** JDK 21, Maven, and Docker.

```sh
# 1. Build the runnable CLI (produces tamra-cli/target/tamra.jar)
mvn -q -pl tamra-cli -am package -DskipTests

# 2. Start a self-hosted Postgres ledger and seed a sample 500-event chain
docker compose up -d          # postgres + one-shot seeder

# 3. Verify the chain
java -jar tamra-cli/target/tamra.jar verify \
  --url jdbc:postgresql://localhost:5432/tamra --user tamra --password tamra
# ✓ Chain VALID  (500 events)
```

> **Already running Postgres on `5432`?** A local Postgres will shadow the container. Start the
> stack on a free port and point `verify` at it: `TAMRA_HOST_PORT=55432 docker compose up -d`,
> then use `--url jdbc:postgresql://localhost:55432/tamra`.

Now tamper with the database by hand and watch verification catch it:

```sh
scripts/demo-tamper.sh 250
# Disables the append-only trigger as a superuser, edits event #250, re-enables it,
# then re-runs verify:
# ✗ Chain BROKEN at sequence 250
```

The database trigger stops casual `UPDATE`/`DELETE`; the **hash chain** catches even a
privileged edit. That is the whole point.

Tear it down (removes the data volume) with:

```sh
docker compose down -v
```

## Export a portable evidence bundle

`tamra export` produces an **Agent Tamrapatra** (`.tamrapatra`) — a signed, self-contained zip
(events, checkpoints, the signing public key, the compliance edict, native receipts, and a
`REPORT.html`) that verifies fully offline, no database and no network:

```sh
J="java -jar tamra-cli/target/tamra.jar"
$J export --from 2026-06-01 --to 2026-06-30 --edict eu-ai-act --out q2.tamrapatra \
  --url jdbc:postgresql://localhost:5432/tamra --user tamra --password tamra

$J verify --bundle q2.tamrapatra          # verify offline — no database, no network
```
```
✓ Signatures verified (Ed25519)
  edict:      eu-ai-act v0.1 (EU AI Act)
  signer key: … (NOT pinned — compare against the operator's key out of band)
✓ Chain VALID
  events:        …
  head sequence: …
  head hash:     …
```

Two distinct verdicts: the **signature** (the Ed25519 checkpoint over the head) and the **chain**
(the events reproduce that signed head). To prove it was signed by **you**, not just *someone*,
pin your public key:

```sh
$J verify --bundle q2.tamrapatra --pubkey operator.pub.pem    # signer key: … (pinned — matches)
```

A bundle proves it is internally consistent and signed by *some* key on its own; to prove it
was signed by **you**, the auditor pins your public key with `--pubkey` (or compares the
printed signer fingerprint out of band). Publish the chain head to a git repo or an RFC 3161
timestamp authority with `tamra anchor` for independent, dated proof.

## Agent Tamrapatra — a copper plate for your agent

_Tamra_ is Sanskrit for copper; a _tamrapatra_ is a copper-plate grant. Ancient Indian kingdoms
engraved land deeds into copper for one reason: **you cannot quietly change it** — copper doesn't
rot, and re-engraving leaves scars anyone can see. The plates outlived the kingdoms that issued
them — still legible, and still carrying the evidence of whether anyone tampered with them, a
thousand years on.

An **Agent Tamrapatra** is the digital version: Tamra's exported evidence bundle — a portable,
cryptographically sealed record of what your agent did that an auditor can verify later, offline,
with tools they already trust. The kingdom's authority expired; the record's didn't.

## Keys

```sh
java -jar tamra-cli/target/tamra.jar keygen --keystore .tamra/keystore
```

Generates an Ed25519 keypair (`tamra keygen` is the only sanctioned key path). The private
key is written owner-only and never printed; the public key and an
[`openssl` verification recipe](docs/verify-with-openssl.md) are printed so signatures stay
verifiable offline.

## Configuration

All starter settings live under the `tamra.*` prefix (Spring Boot properties/YAML). The
defaults are production-safe — you need only point at your database and set the keystore path.

| Property | Default | What it does |
|---|---|---|
| `tamra.capture.full-payload` | `false` | **Hash-only by default** (invariant 5): only SHA-256 payload hashes are stored. Set `true` to store raw prompts / responses / tool arguments in the ledger. |
| `tamra.keystore.path` | `.tamra/keystore` | Directory holding the Ed25519 signing key (from `tamra keygen`). Startup **fails fast** if the key is missing; keys are never auto-generated. |
| `tamra.checkpoint.interval` | `1h` | How often a chain-head checkpoint is signed and stored. |
| `tamra.async.queue-size` | `10000` | Bounded queue for the async writer. When full, producers **block** (backpressure) — events are never dropped. |
| `tamra.async.max-retry` | `60s` | How long the writer retries a failing store before spilling a batch to the dead-letter file. |
| `tamra.async.dead-letter-path` | `.tamra/dead-letter.jsonl` | Where un-persistable events are spilled (one canonical event per line) rather than lost. |

> **Privacy note.** With `tamra.capture.full-payload=true`, raw prompts and responses live in
> the event payload — and on a store outage they can be written to the dead-letter file and to
> stderr. Keep the default (`false`) unless you have a specific reason and have secured those
> sinks.

## Modules

| Module | What it is |
|---|---|
| `tamra-core` | Canonical event model, RFC 8785 canonicalization, hash-chain engine, Ed25519 `Signer`. Pure Java 21 — no Spring, no I/O. |
| `tamra-store` | Postgres append-only ledger: plain JDBC + Flyway. |
| `tamra-cli` | Runnable JAR: `verify`, `verify --bundle`, `keygen`, `export`, `anchor`. |
| `tamra-spring-boot-starter` | Spring Boot / Spring AI capture: auto-config advisor, async writer, `HumanApproval` API. |

See [`docs/SPEC.md`](docs/SPEC.md) for the frozen evidence format.

## Example agent & capture overhead

[`examples/spring-ai-agent`](examples/spring-ai-agent) is a small Spring AI web agent (a
chat endpoint, two tools, one human-approval step) that becomes evidence-producing purely by
adding the `tamra-spring-boot-starter` dependency. The only Tamra symbol anywhere in the app
is `HumanApprovalRecorder`; `LLM_CALL` and `TOOL_CALL` capture require no code.

Because capture is asynchronous (hash + enqueue on the calling thread; the ledger write
happens on a background thread), the added latency per LLM call is **~20 microseconds**
(measured by `AgentIntegrationTest` against the offline demo model). Against a real
multi-hundred-millisecond model call, that is **well under 1%**.

Run the agent with the compose stack (it captures into the same ledger):

```sh
mvn -q package -DskipTests
java -jar tamra-cli/target/tamra.jar keygen --keystore ./.tamra/keystore   # once; the agent needs a key
docker compose --profile agent up -d                                       # postgres, seeder, agent (:8080)

curl -X POST "http://localhost:8080/chat?message=what-time-is-it"          # -> LLM_CALL + TOOL_CALL events
curl -X POST "http://localhost:8080/approve?subject=refund-42&decision=APPROVED"  # -> HUMAN_APPROVAL

java -jar tamra-cli/target/tamra.jar verify \
  --url jdbc:postgresql://localhost:5432/tamra --user tamra --password tamra   # -> ✓ Chain VALID
```

## Compatibility

| Tamra | Java | Spring Boot | Spring AI | PostgreSQL |
|---|---|---|---|---|
| 0.1.x | 21 | 3.4.x (pinned 3.4.1) | 1.0.x (pinned 1.0.9) | 15+ |

Spring AI is an **optional** dependency of the starter: apps without it still get the
ledger, async writer, `HumanApprovalRecorder`, and checkpointer; the LLM/tool-call capture
advisor auto-configures only when Spring AI is on the classpath. Spring AI's Advisor API is
still evolving, so its version is pinned deliberately — upgrades (e.g. to the 1.1 or 2.0
lines, which track newer Spring Boot) are reviewed changes with their own commit.

## Roadmap

The MVP is deliberately narrow — one framework, one database, one regulation. The items below
are explicit next steps and good first contributions, not hidden scope:

- **Adapters** beyond Spring AI: LangChain4j, a Python adapter, MCP gateway interception.
- **More edicts**: ISO 42001, SOC 2, DPDP — each is a YAML file, not new code (see
  [`docs/edicts.md`](docs/edicts.md)).
- **Backends & UI**: ClickHouse storage; a dashboard.
- **Crypto**: ML-DSA (post-quantum) behind the existing `Signer` interface.
- **Capture**: streaming (`ChatClient.stream()`) and tool-execution-loop tool-call capture.
- **Interop**: the IETF agent-evidence draft receipt transform (SPEC §5).
- **Anchoring**: scheduled anchoring; a hosted anchoring service.

See [CONTRIBUTING.md](CONTRIBUTING.md) to get started.

## Docs

- [`docs/getting-started.md`](docs/getting-started.md) — **start here**: zero to a running evidence-producing agent
- [`docs/usage.md`](docs/usage.md) — how teams integrate and operate Tamra day to day
- [`docs/examples.md`](docs/examples.md) — integration recipes and what the evidence buys you
- [`docs/SPEC.md`](docs/SPEC.md) — the frozen evidence format
- [`docs/comparison.md`](docs/comparison.md) — Tamra vs hosted evidence SaaS vs observability
- [`docs/edicts.md`](docs/edicts.md) — mapping events to regulations
- [`docs/retention.md`](docs/retention.md) — EU AI Act Article 19 posture
- [`docs/verify-with-openssl.md`](docs/verify-with-openssl.md) — offline signature verification
- [SECURITY.md](SECURITY.md) · [CONTRIBUTING.md](CONTRIBUTING.md)

## License

[Apache 2.0](LICENSE). See [NOTICE](NOTICE).
