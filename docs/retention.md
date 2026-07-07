# Retention posture (EU AI Act Article 19)

The `eu-ai-act` edict maps Tamra evidence to Article 19, which requires providers of high-risk
AI systems to keep the automatically generated logs for **at least six months**. Because Tamra
makes that claim, this page states honestly how retention is — and is not — satisfied.

## How retention is met

Retention is an **operational posture**, not a feature Tamra enforces:

1. **The append-only Postgres ledger** holds every sealed event. It is append-only by database
   trigger and tamper-evident by hash chain, so as long as the operator retains the database,
   the evidence is intact and verifiable.
2. **Archived `.tamrapatra` bundles.** `tamra export` produces signed, portable bundles that
   verify offline. Storing these under the operator's normal backup/retention policy gives a
   second, self-contained copy of the evidence for a chosen window.
3. **Anchors.** `tamra anchor` publishes the chain head to a git repository and/or an RFC 3161
   timestamp authority, providing dated, external proof that a given head existed — useful
   evidence that retained logs have not been silently rewritten.

Meeting the six-month minimum therefore means: keep the database (or its backups) and/or the
exported bundles for at least six months, under your existing backup policy. Tamra provides the
tamper-evidence; the operator provides the storage duration.

## What Tamra does NOT do (yet)

- **No automated archival.** Tamra does not, on a schedule, move old events into bundles or
  cold storage. Export is invoked explicitly (or by the operator's own scheduling).
- **No automated expiry / deletion.** Tamra never deletes events (the ledger is append-only),
  and it does not implement retention-period expiry tooling. Deleting aged evidence, if desired,
  is the operator's responsibility and is outside Tamra's tamper-evident guarantees.
- **No legal advice.** This page describes a technical posture; whether it satisfies a specific
  obligation is a determination for the operator and their counsel.

Automated archival and retention-window tooling are on the roadmap (contribution-friendly), not
in the MVP. The MVP's job is to make the retained evidence **undeniable**, not to manage its
lifecycle.
