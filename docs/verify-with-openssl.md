# Verifying an Agent Tamrapatra signature with `openssl`

An Agent Tamrapatra (`.tamrapatra`) bundle is signed at its **manifest**: `manifest.sig` is an
Ed25519 signature over the exact bytes of `manifest.json`, and the manifest embeds the chain
**head hash**, the exported **window**, and the **SHA-256 of the edict** — so one signature
binds the events (through the head), the time range, and the compliance mapping to the signer's
key (SPEC.md §4; `BundleWriter.write`).

Because Tamra uses standard PEM key encoding and PureEdDSA over the raw manifest bytes, **any**
auditor can verify that signature with nothing but `openssl` — no Tamra install, no database, no
network. This is the offline-verifiability guarantee (CLAUDE.md invariants 3 and 4). The same
Ed25519/OpenSSL compatibility is exercised on every build by `OpensslVerificationTest`.

## What you need

Everything is inside the `.tamrapatra` (it is just a zip). Extract the three files the check
needs:

```sh
unzip q2.tamrapatra manifest.json manifest.sig public-key.pem
```

| File | What it is |
|---|---|
| `public-key.pem` | the signing **public** key, a `-----BEGIN PUBLIC KEY-----` (SubjectPublicKeyInfo) PEM |
| `manifest.json` | the **exact bytes** that were signed — the head hash, window, edict hash, counts |
| `manifest.sig` | the Ed25519 signature, stored **base64** |

## The verification command

`manifest.sig` is base64; decode it to raw signature bytes, then verify:

```sh
openssl base64 -d -A -in manifest.sig -out manifest.sig.raw    # -A is required (see note below)

openssl pkeyutl -verify -pubin -inkey public-key.pem \
  -rawin -in manifest.json -sigfile manifest.sig.raw
```

> **The `-A` flag is not optional.** `manifest.sig` is a single line of base64. Without `-A`,
> `openssl base64 -d` silently writes a **0-byte** file, and the verify then fails with
> `Signature Verification Failure` — which looks like tampering but is really just an empty
> signature. If you prefer, `base64 --decode manifest.sig > manifest.sig.raw` works without any
> flag.

Expected output on a genuine bundle:

```
Signature Verified Successfully
```

The command exits `0` on success and non-zero on failure. Alter a single byte of `manifest.json`
(say, the `chainHeadHash`) and verification fails with `Signature Verification Failure` — which
is exactly why tampering with the events (which changes the head hash) breaks the signature.

## What this proves — and what it doesn't

- ✅ The manifest — and therefore the head hash, window, and edict hash it commits to — is
  **authentic and unmodified**, signed by the key in `public-key.pem`.
- ⚠️ It proves the bundle was signed by *some* key. To prove it was signed by **you**, pin that
  public key out of band: compare `public-key.pem` (or its fingerprint) against the operator's
  known key. `tamra verify --bundle q2.tamrapatra --pubkey operator.pub.pem` does this pinning
  for you.
- The signature does **not**, by itself, walk the hash chain. To confirm the `events.jsonl`
  actually reproduce the signed head and that every checkpoint agrees, run
  `tamra verify --bundle` — it recomputes the chain and cross-checks the checkpoints offline
  (SPEC.md §3). The `openssl` check above is the self-contained proof that the *signed summary*
  is genuine; `tamra verify` is the full walk.

## Requirements and caveats

- **OpenSSL 1.1.1 or newer (3.x recommended).** The `-rawin` flag — required because Ed25519 is
  PureEdDSA and signs the message directly, not a pre-hash — is not available in older releases.
  Note macOS ships **LibreSSL** at `/usr/bin/openssl`, which does not support this; install
  OpenSSL (e.g. `brew install openssl@3`) and use that binary.
- **Byte-exactness matters.** The signed message is the exact `manifest.json` as written into the
  bundle. Do not pretty-print, reformat, or round-trip it through `jq` — that changes the bytes
  and verification will fail. Extract it from the zip; don't regenerate it.
- **Public key only.** Verification never needs the private key; Tamra never puts private keys in
  a bundle (CLAUDE.md invariant 7).
