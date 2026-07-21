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

## Verifying a release

The `tamra` CLI jar on each GitHub Release, and the artifacts published to Maven Central, are
GPG-signed. A signature only proves a file was signed by *some* key — comparing the fingerprint
below is what proves it's **ours** (the same out-of-band pinning `tamra verify --bundle --pubkey`
relies on). Treat this fingerprint, published here, as the authoritative reference.

**Maintainer release-signing key** (GPG):

```
Siva Jonnalagadda <satyasivaprasad.j@gmail.com>
rsa4096  15ED C808 E67E D3F0 3741  12D0 2031 7677 B4AD 7D12
```

Fetch the key over HTTPS (use `hkps://`; plain keyserver hostnames use HKP port 11371, which is
firewalled on many networks) and verify a downloaded CLI jar:

```sh
gpg --keyserver hkps://keyserver.ubuntu.com --recv-keys 20317677B4AD7D12 \
  || curl -fsSL "https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x20317677B4AD7D12" | gpg --import
gpg --verify tamra.jar.asc tamra.jar
```

Confirm the fingerprint `gpg` reports matches the one above. On a fresh keyring `gpg` will note
the key is not certified by you (`[unknown]` trust) — that is expected; the **fingerprint match**
is the trust anchor, not personal certification. To verify an exported evidence bundle offline,
see [docs/verify-with-openssl.md](docs/verify-with-openssl.md).

## Supported versions

Tamra is pre-1.0; security fixes target the latest release and `main`.
