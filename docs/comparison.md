# How Tamra compares

An honest, factual comparison of three categories that overlap around "knowing what your AI
agent did." They solve different problems; this page is about where Tamra fits, not about
disparaging anyone. If any statement about another category is out of date, please open an
issue — we would rather be correct than flattering.

| | **Tamra** | **Hosted agent-evidence SaaS** | **LLM observability platforms** |
|---|---|---|---|
| **Primary job** | Tamper-evident *evidence* for audit/compliance | Tamper-evident evidence, as a managed service | Debugging, tracing, evals, cost/latency analytics |
| **Where the ledger lives** | Your PostgreSQL, self-hosted | The vendor's cloud | The vendor's cloud (some offer self-hosting) |
| **Who holds the signing keys** | You (local keystore; `tamra keygen`) | Typically the vendor (server-side signing) | N/A — usually not cryptographically signed |
| **Offline verification** | Yes — `tamra verify --bundle`, or plain `openssl` on the checkpoint signature; air-gapped | Usually requires the vendor's service/API to verify | Not a goal; logs are queryable, not independently verifiable |
| **Tamper-evidence** | Hash chain + signed checkpoints + append-only DB triggers + external anchoring | Yes (design varies; trust rooted in the vendor) | Not the design goal — observability logs can be edited/rewritten |
| **Compliance mapping** | Built in via *edicts* (EU AI Act Art. 12/14/19; more are YAML files) | Often included | Rarely; focused on quality, not regulatory evidence |
| **Cost per event** | Zero marginal cost (your DB) | Per-event / per-seat metering typical | Per-event / per-seat metering typical |
| **Data residency** | Never leaves your network; hashes-only by default | Data (or hashes) sent to the vendor | Traces sent to the vendor |
| **License** | Apache 2.0, fully open | Usually proprietary | Mixed (some open core, some proprietary) |
| **Integration** | One dependency (Spring Boot / Spring AI); JVM-native | SDKs / API | SDKs / API |

## When Tamra is the right tool

- You need **evidence you can defend** — "the log the moment someone challenges it" — not just
  searchable traces.
- You have (or want) a **regulatory story**: EU AI Act record-keeping, an internal audit, a
  procurement checklist that asks *where does the data live and who holds the keys*.
- **Self-hosting is a requirement**, not a preference: regulated data, air-gapped review, or a
  policy that agent data must not leave your network.
- You are on the **JVM / Spring** and want capture by adding a dependency.

## When something else fits better

- You primarily need to **debug and improve** prompts, measure latency/cost, or run evals —
  that is what LLM observability platforms are built for, and Tamra does not replace them. Many
  teams will run both: an observability tool for iteration, Tamra for the durable evidence.
- You want a **fully managed** evidence service and are comfortable with the vendor holding the
  ledger and keys — a hosted SaaS removes the self-hosting work Tamra asks of you.

## The one-line contrast

Tamra is the *Langfuse-style, self-hosted* answer for **evidence**: your database, your keys,
no API key, no per-event metering, and an auditor can verify a bundle offline with `openssl` —
no vendor in the loop.
