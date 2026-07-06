# Tamra — Claude Code Kickstart Prompts

Session-by-session prompts for building Tamra per docs/TAMRA-MVP-PLAN.md.
Run each in order inside the repo with CLAUDE.md present. One session ≈ one evening.
Review and commit between sessions; don't chain them blindly.

---

## Before session 1 (human tasks, ~30 min, no Claude needed)

1. Reserve: GitHub org (`tamra-dev` or `tamra-io`), domain (`tamra.dev` →
   `tamra.io` → `usetamra.dev`), Sonatype namespace `dev.tamra` (needs domain first),
   PyPI + npm name `tamra`.
2. Create empty repo `tamra-agent-ledger`, description: "Tamra — the tamper-evident
   evidence ledger for AI agents. Self-hosted audit trail & compliance evidence
   (EU AI Act Article 12) for Spring Boot / Spring AI. Your database, your keys."
3. Drop CLAUDE.md at repo root, and TAMRA-CONCEPT.md, TAMRA-MVP-PLAN.md, and this
   prompts file into docs/.
4. Run `tamra keygen` reminder for later: keys are per-deployment and never enter
   git — add the keystore path to .gitignore in session 0.1.

---

## MILESTONE 0 — Format and foundation

### Session 0.1 — Scaffold

> Read CLAUDE.md and docs/TAMRA-MVP-PLAN.md. Create the Maven multi-module scaffold:
> parent pom (groupId dev.tamra, Java 21), modules tamra-core,
> tamra-spring-boot-starter, tamra-cli, and an examples/ directory (not a module
> yet). Add Apache 2.0 LICENSE, .gitignore, a minimal README containing only the
> tagline "Tamra — the tamper-evident evidence ledger for AI agents" and a
> "work in progress" note. Add GitHub Actions CI: build + test on JDK 21.
> tamra-core may depend only on Jackson and BouncyCastle. Verify `mvn verify`
> passes clean. Do not write any domain code yet.

### Session 0.2 — Canonical event schema + SPEC.md

> Read CLAUDE.md, docs/TAMRA-MVP-PLAN.md Milestone 0, and the invariants section.
> In tamra-core, implement the canonical event model as Java records:
> EvidenceEvent with eventType (enum: LLM_CALL, TOOL_CALL, RETRIEVAL,
> HUMAN_APPROVAL, SESSION_START, SESSION_END), timestamp (UTC ISO-8601), actor,
> sessionId, traceId, payloadHash (SHA-256 hex), attributes (string map),
> sequenceNumber, previousHash, plus a schemaVersion field in the envelope.
> Implement RFC 8785 (JCS) canonicalization for hashing — either via a
> well-maintained library or a minimal correct implementation — and validate it
> against the JCS test vectors from the RFC, committed as test resources.
> Then write docs/SPEC.md v0.1 documenting: the event model, the canonicalization
> rules, the hash-chain construction, the signature envelope, and a section
> "Receipt-format interoperability" that records our decision on the existing IETF
> agent-evidence receipt draft (default decision: Tamra's native format + an export
> transform to the draft format; state rationale and leave a TODO to revisit at M3).
> Every canonical field must have a test proving serialization stability.

### Session 0.3 — Hash-chain engine + Signer

> Read CLAUDE.md and docs/SPEC.md. In tamra-core implement: (1) HashChain — append
> an EvidenceEvent, computing payloadHash and previousHash linkage per SPEC.md;
> verifyChain(List<SealedEvent>) returning either VALID or the first broken
> sequence number; (2) the Signer interface (sign(byte[]) / verify) with an
> Ed25519Signer implementation using BouncyCastle, plus key generation and PEM
> import/export so keys are openssl-compatible; (3) Checkpoint — a signed statement
> of (chain head sequence, chain head hash, timestamp).
> Tests required: the canonical test — build a 1,000-entry chain, mutate entry
> #500's payload, assert verifyChain reports break at 500; signature round-trip;
> and a test that exports a checkpoint signature + public key and documents (in
> docs/verify-with-openssl.md) the exact openssl commands that verify it — run
> those commands in a test via ProcessBuilder if openssl is available, skip
> otherwise. Milestone 0 exit criteria from the plan must all pass.

---

## MILESTONE 1 — Self-hosted ledger + verify CLI

### Session 1.1 — Postgres append-only store

> Read CLAUDE.md invariants 1 and 4. In tamra-core (JDBC only, no Spring), add the
> ledger store: Flyway migrations creating evidence_events and chain_heads, with
> database triggers that raise on any UPDATE or DELETE to evidence_events. Implement
> append (single and batch, transactional, sequence-safe under concurrent writers)
> and readRange. Testcontainers tests must prove: appends persist and chain
> correctly; UPDATE and DELETE attempts fail at the database level; two concurrent
> writers never produce a fork or a gap.

### Session 1.2 — Verify CLI + compose quickstart

> Read CLAUDE.md and docs/TAMRA-MVP-PLAN.md Milestone 1. In tamra-cli (picocli,
> single runnable JAR): `tamra verify` (connect to Postgres via flags/env, walk the
> chain, recompute hashes, print VALID or first broken sequence with a clear
> message) and `tamra verify --bundle <file>` (offline verification of a bundle
> file — define a provisional bundle layout now, refined at M3; no network, no DB).
> Also implement `tamra keygen` per CLAUDE.md invariant 7: generates an Ed25519
> keypair into the configured keystore path, prints the public key and the
> matching openssl verification one-liner, and refuses to overwrite existing keys
> without --force.
> Add docker-compose.yml at repo root: Postgres + a seeder that writes a sample
> 500-event ledger, so `docker compose up` then `tamra verify` gives a first
> verified chain in under ten minutes on a clean machine. Add a benchmark test
> proving 100k-entry verification completes in seconds. Update README with the
> quickstart.
> Then write scripts/demo-tamper.sh — note the subtlety: our own trigger blocks
> casual UPDATEs, so the script must tamper as a Postgres superuser (disable the
> trigger, edit one event, re-enable). This is the honest threat model and part
> of the demo's narration: "the trigger stops casual edits; the hash chain
> catches privileged ones." Run it, then fix anything that makes `tamra verify`'s
> output less than crisp — the error message when tampering is detected is a
> marketing asset; make it excellent.

---

## MILESTONE 2 — Capture: the Spring Boot starter

### Session 2.1 — Auto-configuration + Spring AI Advisor

> Read CLAUDE.md (especially invariants 5 and 6) and docs/TAMRA-MVP-PLAN.md
> Milestone 2. Implement tamra-spring-boot-starter: auto-configuration activating
> on classpath presence; properties under tamra.* (datasource reuse or dedicated,
> capture.full-payload=false default, async queue size); an async ledger writer
> that is backpressure-safe per CLAUDE.md (never drop events); and a Spring AI
> Advisor that captures LLM_CALL and TOOL_CALL events (payload hashes + model,
> token counts, tool name as attributes). Also expose the HumanApprovalRecorder
> bean: record(sessionId, approver, decision, subject) → HUMAN_APPROVAL event.
> Critically, include a **scheduled checkpointer**: signs and stores a Checkpoint
> on a configurable interval (tamra.checkpoint.interval, default hourly) and on
> graceful shutdown — without it, a running app produces an unsigned chain
> between manual CLI operations, and the signature story collapses. Key handling
> per CLAUDE.md invariant 7: tamra.keystore.path property; fail fast at startup
> if the key is missing, with a message pointing to `tamra keygen`.
> Integration tests with a mocked ChatModel proving events land sealed in
> Postgres, and that checkpoints appear on schedule and on shutdown.

### Session 2.2 — Example app + overhead numbers

> Build examples/spring-ai-agent: a small Spring AI agent (one chat endpoint, two
> tools, one human-approval step) wired to Tamra by dependency only — the example's
> code must contain zero Tamra imports except the HumanApprovalRecorder call.
> Extend docker-compose to run it. Add a load test measuring capture overhead
> (with/without starter) and write the number into README. Run the full 3-minute
> demo end to end against this app; polish anything rough. Milestone 2 exit
> criteria must pass.

---

## MILESTONE 3 — Prove: export + the EU AI Act edict

### Session 3.1 — Edict format + eu-ai-act.edict.yaml

> Read docs/TAMRA-MVP-PLAN.md Milestone 3. Define the edict YAML format (id,
> version, regulation metadata, and rules mapping eventType/attributes →
> control IDs with human-readable control descriptions) and a loader in tamra-core.
> Ship edicts/eu-ai-act.edict.yaml covering: LLM_CALL/TOOL_CALL/RETRIEVAL →
> Art. 12(1) automatic recording; HUMAN_APPROVAL → Art. 14 oversight; retention
> metadata → Art. 19. Keep it one excellent file — no rule engine. Document the
> format in docs/edicts.md with a contribution guide for future edicts.

### Session 3.2 — Agent Tamrapatra export + anchoring

> Implement `tamra export --from --to --edict eu-ai-act --out q2.tamrapatra`:
> a zip containing events.jsonl, checkpoints + signatures, public key, the edict
> used, a manifest, a minimal REPORT.html (event counts per control, coverage
> summary, verification instructions — no styling beyond readable), and receipts
> per the SPEC.md interop decision. `tamra verify --bundle` must fully verify this
> real format offline. Implement `tamra anchor`: publish the chain head to a git
> remote and/or an RFC 3161 TSA (configurable), and make verify check anchors when
> present.
> Also write docs/retention.md: we claim Article 19 (six-month minimum retention),
> so the posture must be stated explicitly — retention is satisfied by the
> Postgres ledger plus archived .tamrapatra bundles under the operator's normal
> backup policy; automated archival/expiry tooling is post-MVP roadmap. One page,
> honest, no feature-building.
> Record the 3-minute demo end to end; the final frame is the line:
> "No signup. No API key. No data left this machine."

---

## MILESTONE 4 — Launch

### Session 4.1 — Docs + Maven Central

> Finalize README (tagline first line, demo GIF placeholder, quickstart,
> "Agent Tamrapatra — a copper plate for your agent" section, roadmap listing the
> out-of-MVP items as contribution invitations). Write docs/comparison.md — an
> honest, factual comparison: Tamra vs hosted evidence SaaS vs observability
> platforms, on the axes: where the ledger lives, who holds the keys, offline
> verification, compliance mapping, cost per event, license.
> Add the OSS hygiene set that evaluators (and Sophie's procurement checklist)
> look for: CONTRIBUTING.md (pointing at the roadmap items as starter issues),
> SECURITY.md with a private vulnerability-reporting contact (a security tool
> without a disclosure policy is disqualifying), GitHub issue/PR templates, a
> NOTICE file, Apache license headers enforced via Maven plugin, and the Spring
> Boot / Spring AI compatibility matrix in the README. Prepare Maven Central
> publishing (GPG signing, sonatype config, release profile) and cut 0.1.0.

### Session 4.2 — Launch content (drafting, human posts it)

> Draft: (1) the LangChain RFC #35691 comment — respectful, concrete: working JVM
> implementation of this pattern, fully self-hosted, spec open, Python adapter
> contributions welcome, link; (2) the launch blog post leading with "your logs are
> worthless the moment someone challenges them," walking the demo, ending on the
> self-hosted contrast; (3) a LinkedIn post version; (4) a 200-word HN "Show HN"
> text. Tone: engineer-to-engineer, zero marketing fluff, the copper-plate story
> told once and briefly.

---

## Standing reminders for every session

- If a change touches hashed fields or canonicalization: STOP and ask (CLAUDE.md
  invariant 2).
- Every session ends with `mvn verify` green and a conventional commit.
- When in doubt, serve the 3-minute demo.
