# Security Policy

Tamra is a security tool — a tamper-evident evidence ledger — so we take vulnerabilities
seriously and appreciate responsible disclosure.

## Reporting a vulnerability

**Please do not open a public GitHub issue for security vulnerabilities.**

Report privately by either:

- Opening a [GitHub private security advisory](https://github.com/tamra-dev/tamra-agent-ledger/security/advisories/new)
  (preferred — "Report a vulnerability" on the repository's Security tab), or
- Emailing **security@tamra.dev**.

Please include: affected version/commit, a description, and a proof-of-concept or reproduction
steps if you have them. We aim to acknowledge within a few business days and will keep you
updated as we investigate.

## Scope — what we especially want to hear about

- Any way to make `tamra verify` or `tamra verify --bundle` report **VALID for a tampered or
  forged ledger/bundle** (false negative).
- Bypassing the append-only guarantees (beyond the acknowledged privileged-superuser threat
  model, which the hash chain is designed to *detect*, not prevent).
- Weaknesses in the canonical serialization, the hash-chain construction, the Ed25519
  signing/verification, or the openssl-verifiability path.
- Key-handling problems (private keys leaking into logs, bundles, or version control).

## Out of scope

- Denial of service from resource exhaustion in self-hosted deployments you control.
- The documented threat model where a database superuser disables triggers and rewrites
  history — the hash chain and external anchoring are designed to make this *detectable*, and
  reports that strengthen that detection are welcome.

## Supported versions

Tamra is pre-1.0; security fixes target the latest release and `main`.
