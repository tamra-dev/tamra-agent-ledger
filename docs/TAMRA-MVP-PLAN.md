# Tamra — MVP Milestone Plan

**Tamra — the tamper-evident evidence ledger for AI agents.**
Repository: `tamra-agent-ledger` · Artifacts: `dev.tamra:*` · License: Apache 2.0

**Timeline: 9 weeks · 4 milestones · one demo that ends with "no API key."**

---

## Guiding principles

**The demo is the spec.** Everything in the MVP exists to make one 3-minute demo
possible:

> Add a dependency to a Spring AI agent → run it → tamper with the database by hand →
> run `tamra verify` → watch it catch the tampering → run `tamra export` → open a
> signed Agent Tamrapatra → *"Notice what didn't happen: no signup, no API key, no
> data left this machine. Run it air-gapped."*

That demo IS the product. Anything that doesn't appear in it gets cut from MVP.

**Verify before capture.** The verification CLI is the credibility of the whole
project — every claim ("mathematically undeniable") rests on it. Build and harden it
early.

**One framework, one database, one regulation.** Spring AI, PostgreSQL, EU AI Act
Articles 12/14/19. Everything else is post-MVP. Breadth is the #1 killer of solo
open-source projects.

**Positioning is explicit, not implied.** Tamra is *the fully open, self-hosted
evidence ledger* — the Langfuse to the hosted-SaaS incumbents' LangSmith. Every
artifact (README, demo, launch post) makes the contrast visible: your database, your
keys, no API key, no per-signature metering, no cloud in the loop.

**Interoperate with the emerging standard.** An IETF Internet-Draft for agent-evidence
receipt formats already exists (originating from the closest competitor). Fighting a
draft standard as a solo project loses; *implementing it* as the first independent,
fully open implementation wins — it strengthens the draft's claim to be a standard
while making Tamra the reference open implementation.

---

## Milestone 0 — Format and foundation (Weeks 1–1.5)

The unglamorous part everything depends on.

**Deliverables**

- **Namespace reservation (day one, one sitting):** GitHub org (`tamra-dev` /
  `tamra-io`), domain (`tamra.dev` first; fallbacks `tamra.io`, `usetamra.dev`), Maven
  groupId `dev.tamra` (Sonatype requires domain-ownership proof — domain first, then
  the namespace claim), plus PyPI and npm names `tamra` for future adapters.
- **Repo scaffold:** multi-module Maven/Gradle — `tamra-core`,
  `tamra-spring-boot-starter`, `tamra-cli` — Apache 2.0, GitHub Actions CI.
- **Canonical event schema** (`SPEC.md` v0.1): one agent event = event type,
  timestamp, actor, session/trace ID, payload hash, previous-entry hash, signature
  slot. Canonicalization via **RFC 8785 (JCS)** from day one — if two implementations
  serialize differently, hashes never match and verification breaks forever. This
  schema is the future "format flag": document it as a spec, not just code.
- **Receipt-format interop decision:** study the IETF draft; document in `SPEC.md`
  whether Tamra emits draft-compatible receipts natively or via an export transform,
  with rationale. (This document is itself launch content later.)
- **Hash-chain engine** in `tamra-core`: pure Java, zero Spring dependencies, fully
  unit-tested — append entry, compute chain, detect breaks.
- **`Signer` interface** with **Ed25519** as the only MVP implementation (universally
  verifiable with plain openssl — which *is* the auditor story). Post-quantum ML-DSA
  becomes a post-MVP drop-in via BouncyCastle; say so in the README to neutralize the
  comparison.

**Exit criteria**

- A JUnit test builds a 1,000-entry chain, mutates entry #500, and detects the break.
- `SPEC.md` v0.1 committed, including the interop decision.

---

## Milestone 1 — Self-hosted ledger + verify CLI (Weeks 2–3)

**Deliverables**

- **Postgres append-only store:** `evidence_events` table with database triggers
  rejecting UPDATE and DELETE (defense in depth — the hash chain *detects* tampering;
  the trigger *discourages* it), plus a chain-head table.
- **Standalone verify CLI** (single runnable JAR; picocli or Spring Shell):
  - `tamra verify` — walk the chain against the database, recompute hashes, report the
    first broken link with its sequence number.
  - `tamra verify --bundle <file>` — verify an exported Agent Tamrapatra fully
    offline, no database needed.
- **Ed25519 signing of chain checkpoints**, private key in a local keystore for MVP.
- **The openssl-verifiable path as a hard requirement:** a documented recipe where an
  auditor verifies a checkpoint signature with nothing but `openssl pkeyutl`. This is
  a capability server-side-signing SaaS competitors cannot match as directly — it must
  be provably real.
- **`docker-compose up` quickstart** (promoted into MVP because self-hosting *is* the
  product): Postgres + a seeded sample ledger; time-to-first-verified-chain under ten
  minutes on any laptop.

**Exit criteria**

- The tamper demo works end-to-end against a manually populated database.
- Verification of 100,000 entries completes in seconds, not minutes.
- The compose quickstart works on a clean machine.

---

## Milestone 2 — Capture: the Spring Boot starter (Weeks 4–5.5)

Rajesh's experience. Deliberately narrowed to one capture path.

**Deliverables**

- **`tamra-spring-boot-starter`:** auto-configuration that, once on the classpath,
  intercepts agent activity with zero code changes, via a **Spring AI Advisor** (the
  official interception point for chat and tool calls). *(The generic `@Audited` AOP
  path is post-MVP.)*
- **Captured events:** LLM request/response, tool calls, and an explicit
  **`HumanApproval` event API** developers call at approval points — this is the
  Article 14 story.
- **Payload-hash-only by default**, full-payload storage opt-in. Storing full prompts
  raises data-privacy questions the MVP should not solve; hashing also becomes a
  talking point against SaaS alternatives — with Tamra, *even hashes* never leave your
  network.
- **Async writes**; measure and publish overhead. Target: low single-digit % latency
  impact. (Published observability-tool benchmarks show 12–15% instrumentation
  overhead — a bar to beat and a marketing number to own.)
- **Dogfooding starts here and simply continues:** wire Tamra into one real internal
  agent workload and leave it running. Real traffic finds the design flaws;
  dogfooding runs *concurrent* with Milestone 3 rather than gating it.

**Exit criteria**

- A sample Spring AI agent app in `examples/` produces a growing, verifiable ledger by
  adding one dependency.
- Overhead measured and documented.

---

## Milestone 3 — Prove: evidence export + EU AI Act edict (Weeks 6–7)

Meera's one command.

**Deliverables**

- **`tamra export --from 2026-06-01 --to 2026-06-30 --edict eu-ai-act`** produces one
  portable **Agent Tamrapatra** (`.tamrapatra`): events as JSONL, chain checkpoints,
  signatures, a *minimal* human-readable `REPORT.html`, and — per the Milestone 0
  decision — receipts in or convertible to the draft-standard format.
- **The `eu-ai-act` edict file:** one excellent YAML mapping event types to controls —
  tool-call event → Art. 12(1) automatic recording; `HumanApproval` → Art. 14
  oversight; retention metadata → Art. 19. Do not build a mapping *engine* — build one
  excellent mapping *file*, structured so ISO 42001 and DPDP later are just additional
  edicts, not new code.
- **External anchoring v1:** publish the chain-head hash on a schedule to a Git repo
  and/or an RFC 3161 timestamp authority (free TSAs exist). Simple, free by design,
  and it closes the "a root user recomputed the entire chain" hole.

**Exit criteria**

- The full 3-minute demo runs flawlessly, recorded as a video — including the
  "nothing left this machine" closer.

---

## Milestone 4 — Launch (Weeks 8–9)

Ship when the demo is undeniable, not when the backlog is empty.

**The launch package**

- README with the demo GIF and the positioning line above the fold: *"The fully open,
  self-hosted evidence ledger for AI agents — your database, your keys, no API key."*
  First line carries the tagline; the GitHub repo description carries the high-intent
  phrases the slug can't ("tamper-evident audit trail, EU AI Act Article 12,
  compliance evidence, Spring Boot").
- `SPEC.md`, the ten-minute compose quickstart, the sample app.
- **Maven Central publication.**
- An honest **comparison page** in the docs — Tamra vs. hosted evidence SaaS vs. plain
  observability — factual and respectful. It's the page every evaluator searches for
  anyway; whoever writes it frames the category.

**Distribution, in order**

1. Comment on the open **LangChain compliance RFC** (issue #35691): *"working JVM
   implementation of this exact pattern, fully self-hosted, spec open — Python adapter
   contributions welcome."* A ready-made audience that literally asked for this — and
   an invitation for the community to build the LangChain adapter.
2. **Launch blog post** leading with Pain #1 ("your logs are worthless the moment
   someone challenges them") — slots directly into the multi-agent blog series.
3. **LinkedIn** post; **Hacker News** and relevant subreddits, timed Tuesday/Wednesday
   morning US time.
4. **Meetup/conference talk proposal** (Hyderabad/Bangalore JUG and AWS communities) —
   a live on-stage tamper-detection demo is memorable.

**Exit criteria**

- First GitHub issue filed by a stranger. That's the real graduation.

---

## Explicitly out of MVP (README roadmap = contribution invitation)

Generic `@Audited` AOP capture · LangChain4j and Python adapters · ClickHouse backend
· dashboard UI · ISO 42001 / SOC 2 / DPDP edicts · ML-DSA signer · MCP gateway
interception · hosted anchoring service · multi-tenancy.

Listing these as roadmap turns scope cuts into community invitation — the first thing
contributors pick up is usually an adapter.

---

## Risk register

| Risk | Assessment | Mitigation |
|---|---|---|
| **Pace** (top risk) | The closest competitor ships releases weekly; others are landing-paging the category. The window is quarters, not years. | 9 weeks not 12; one framework / one database / one regulation; Claude Code carries the mechanical load on M0/M1 (ideally shaped for it). |
| Competitor ships a Java SDK first | Watch their repo. | Their architecture (server-side signing, cloud ledger) means even their Java SDK isn't self-hosted — Tamra's position survives it. |
| Schema regret | Changing the canonical format after launch breaks every existing chain. | Real design time in M0; RFC 8785 from day one; align with the IETF draft rather than inventing a rival format. |
| Losing momentum in M2 | Real-world capture is where solo projects stall. | Dogfood on a real internal workload from week 4; run it concurrent with M3. |

---

## Effort and cost summary

- **Time:** ~80–100 hours across 9 weeks at side-project pace (8–10 focused
  hours/week), substantially compressed by Claude Code on M0/M1.
- **Cash:** ≈ ₹30,000–60,000 total (dominated by the Claude Max subscription if not
  already carried; domain ₹1–5k/yr; everything else — Dockerized Postgres, GitHub
  Actions, Maven Central, GitHub Pages, free RFC 3161 TSAs — is ₹0 by design: the
  self-hosted architecture is the cost structure).
- **Post-launch burn:** ₹5,000–15,000/year baseline. Optional: trademark filing for
  "Tamra" in India (₹15–25k, recommended near launch), conference travel only after
  traction justifies it. Deliberately ₹0: paid ads, hosted infrastructure.

---

*Companion document: **TAMRA-CONCEPT.md** — idea, personas, pain, and future.*
