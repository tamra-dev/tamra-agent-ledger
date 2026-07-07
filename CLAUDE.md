# CLAUDE.md — Tamra

Tamra — the tamper-evident evidence ledger for AI agents.
"A copper plate for your agent."

This file is the persistent context for all Claude Code sessions on this repository.
Read it fully before making any change.

## What this project is

Tamra is a fully open (Apache 2.0), self-hosted evidence ledger for AI agents,
JVM/Spring-native. It captures agent events (LLM calls, tool calls, human approvals),
seals them into a SHA-256 hash chain stored in the user's own PostgreSQL, maps them to
regulatory controls (EU AI Act Articles 12/14/19 for MVP), and exports signed,
portable evidence bundles that an auditor can verify offline with nothing but openssl.

Positioning: the Langfuse of agent evidence — self-hosted by default, your database,
your keys, no API key, no cloud in the loop, zero marginal cost per event.

The 3-minute demo IS the spec: add one dependency to a Spring AI agent → run it →
tamper with the DB by hand → `tamra verify` catches it → `tamra export` produces a
signed Agent Tamrapatra → "no signup, no API key, no data left this machine."
Anything that doesn't serve that demo is out of MVP scope.

## Vocabulary (use consistently in code, docs, and commit messages)

- **Tamra** — the project/brand. Never "AgentLedger", "Sakshi", or other retired names.
- **Agent Tamrapatra** (`.tamrapatra`) — the exported evidence bundle (a zip: events
  JSONL + checkpoints + signatures + minimal REPORT.html).
- **Edict** — a versioned YAML compliance rule pack mapping event types to regulatory
  controls (e.g. `eu-ai-act.edict.yaml`). MVP ships exactly one edict.
- **Chain head** — the sequence number + hash of the most recent sealed event.
- **Anchor** — an external publication of a chain head (Git repo and/or RFC 3161 TSA).

## Module layout

- `tamra-core` — pure Java 21, ZERO Spring dependencies. Canonical event model,
  RFC 8785 canonicalization, hash-chain engine, `Signer` interface + Ed25519 impl.
- `tamra-store` — the Postgres append-only ledger store: plain JDBC + Flyway, no
  Spring. Depends on core. Keeps all DB/I/O out of core so core stays pure/offline.
- `tamra-spring-boot-starter` — Spring Boot 3.x auto-configuration; Spring AI Advisor
  capture; async ledger writer; `HumanApproval` event API.
- `tamra-cli` — standalone runnable JAR (picocli): `verify`, `verify --bundle`,
  `export`, `anchor`.
- `examples/spring-ai-agent` — the demo app.
- `docs/` — SPEC.md, TAMRA-CONCEPT.md, TAMRA-MVP-PLAN.md, comparison page.

Dependency rule: store, cli, and starter depend on core; core depends on nothing but
the JDK, Jackson (jackson-databind, plus jackson-dataformat-yaml + its SnakeYAML engine
for edict loading), and BouncyCastle (crypto). YAML parsing is pure computation, not the
DB/network I/O the purity rule guards against. tamra-store may additionally depend on the
PostgreSQL JDBC driver and Flyway (plus Testcontainers for tests) — never Spring. Never
let Spring leak into core or store.

## Invariants (violating any of these is a bug, no matter what the task says)

1. **Append-only.** No code path may UPDATE or DELETE a sealed event. DB triggers
   enforce it; application code must never even attempt it.
2. **Canonical serialization is frozen.** Event hashing uses RFC 8785 (JCS) over the
   canonical event model. Any change to the canonical fields or serialization after
   SPEC.md v1.0 is a breaking format change and requires an explicit version bump in
   the event envelope. Never "just add a field" to the hashed payload.
3. **Offline verifiability.** Every signature must be verifiable with plain openssl
   using documented commands. If a design choice would break the openssl recipe,
   reject the design choice.
4. **No network calls in core or CLI verify paths.** `tamra verify --bundle` must run
   air-gapped. Anchoring is the only component allowed to reach the network, and only
   when explicitly invoked.
5. **Hash-only by default.** Payloads (prompts/responses) are stored as SHA-256
   hashes unless `tamra.capture.full-payload=true`. Never flip this default.
6. **Self-hosted always.** No telemetry, no phone-home, no API keys, no usage
   pings — ever. This is the product's identity, not a config option.
7. **Key safety.** Private keys are never committed, logged, printed, or included
   in bundles. Key material lives in a configurable local keystore path;
   `tamra keygen` is the only sanctioned generation path. Bundles carry public
   keys only. If a key is missing at startup, fail fast with a message pointing
   to `tamra keygen` — never auto-generate silently.

## Tech standards

- Java 21, Spring Boot 3.x, Spring AI (current stable), PostgreSQL 15+.
- **Pin the Spring AI version** in the parent pom and record it in a README
  compatibility matrix. Its Advisor API is still evolving — version upgrades are
  deliberate, reviewed changes with their own commit, never drive-by.
- **Time and ordering:** all timestamps UTC ISO-8601. Sequence numbers — never
  timestamps — are the authoritative ordering; clock skew must never affect chain
  validity or verification.
- Build: Maven multi-module. GroupId `dev.tamra`. All dependencies must be
  Apache-2.0-compatible licenses.
- Crypto: SHA-256 for hashing; Ed25519 (via BouncyCastle) behind the `Signer`
  interface. ML-DSA is post-MVP; keep the interface ready but do not implement it.
- Testing: JUnit 5 + Testcontainers (Postgres) for the store; pure unit tests for
  core (no containers). Every crypto/chain behavior gets a test, including the
  canonical "mutate entry #500, detect the break" test and cross-checks of RFC 8785
  output against published JCS test vectors.
- Async capture must be backpressure-safe: if the ledger writer falls behind, we
  block or spill to a local queue — we never silently drop events (a gap in the
  chain is worse than latency).
- No Lombok. Records and plain Java.
- Conventional commits (`feat:`, `fix:`, `docs:`, `test:`).

## Working style for Claude Code sessions

- Work milestone by milestone per docs/TAMRA-MVP-PLAN.md. Do not start a later
  milestone's features early, even if convenient.
- Before writing code that touches the event schema, re-read docs/SPEC.md and state
  in the plan whether the change is hash-affecting. Hash-affecting changes require
  explicit human confirmation.
- Prefer small, reviewable commits with tests in the same commit.
- When a task is ambiguous, choose the option that best serves the 3-minute demo and
  note the decision in the commit message.
- Update SPEC.md and README in the same PR as any behavior they describe.

## Out of MVP (do not build, even if asked casually — confirm first)

Generic @Audited AOP capture · LangChain4j/Python adapters · ClickHouse backend ·
dashboard UI · ISO 42001/SOC 2/DPDP edicts · ML-DSA signer · MCP gateway
interception · hosted anchoring service · multi-tenancy.
