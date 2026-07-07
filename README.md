# Tamra — the tamper-evident evidence ledger for AI agents

> 🚧 **Work in progress.** Being built milestone by milestone per
> [`docs/TAMRA-MVP-PLAN.md`](docs/TAMRA-MVP-PLAN.md). Not yet released.

The fully open, self-hosted evidence ledger for AI agents: it seals agent events into a
SHA-256 hash chain in **your** PostgreSQL, signs checkpoints with **your** Ed25519 keys, and
lets an auditor verify everything offline with nothing but `openssl`. Your database, your
keys, no API key, no cloud in the loop.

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

## Keys

```sh
java -jar tamra-cli/target/tamra.jar keygen --keystore .tamra/keystore
```

Generates an Ed25519 keypair (`tamra keygen` is the only sanctioned key path). The private
key is written owner-only and never printed; the public key and an
[`openssl` verification recipe](docs/verify-with-openssl.md) are printed so signatures stay
verifiable offline.

## Modules

| Module | What it is |
|---|---|
| `tamra-core` | Canonical event model, RFC 8785 canonicalization, hash-chain engine, Ed25519 `Signer`. Pure Java 21 — no Spring, no I/O. |
| `tamra-store` | Postgres append-only ledger: plain JDBC + Flyway. |
| `tamra-cli` | Runnable JAR: `verify`, `verify --bundle`, `keygen`, `export`, `anchor`. |
| `tamra-spring-boot-starter` | Spring Boot / Spring AI capture (Milestone 2). |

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
docker compose up -d                                                       # postgres, seeder, agent (:8080)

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

## License

[Apache 2.0](LICENSE).
