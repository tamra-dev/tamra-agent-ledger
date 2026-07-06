# Verifying a Tamra checkpoint signature with `openssl`

Tamra signs chain-head **checkpoints** with Ed25519 (SPEC.md §4). Because Tamra uses
standard PEM key encodings and PureEdDSA over the canonical bytes, **any** auditor can
verify a checkpoint with nothing but `openssl` — no Tamra install, no database, no network.
This is the offline-verifiability guarantee (CLAUDE.md invariants 3 and 4), and it is
exercised on every build by `OpensslVerificationTest`.

## What you need

Three artifacts, all present in an exported Agent Tamrapatra (or a checkpoint envelope):

| Artifact | What it is |
|---|---|
| `checkpoint.pub.pem` | the signing **public** key, a `-----BEGIN PUBLIC KEY-----` (SubjectPublicKeyInfo) PEM |
| `checkpoint.canonical.json` | the **exact canonical bytes** of the checkpoint that were signed (SPEC.md §2 / §4.1) — no trailing newline |
| `checkpoint.sig` | the raw Ed25519 signature bytes |

In the envelope the signature is stored base64 (`signatureBase64`). Decode it to raw bytes
first:

```sh
base64 -d checkpoint.sig.b64 > checkpoint.sig
# or: openssl base64 -d -in checkpoint.sig.b64 -out checkpoint.sig
```

## The verification command

```sh
openssl pkeyutl -verify -pubin -inkey checkpoint.pub.pem \
  -rawin -in checkpoint.canonical.json -sigfile checkpoint.sig
```

Expected output on a genuine checkpoint:

```
Signature Verified Successfully
```

The command exits `0` on success and non-zero on failure. If you alter a single byte of
`checkpoint.canonical.json`, verification fails with `Signature Verification Failure`.

## Requirements and caveats

- **OpenSSL 1.1.1 or newer (3.x recommended).** The `-rawin` flag — required because
  Ed25519 is PureEdDSA and signs the message directly, not a pre-hash — is not available in
  older releases. Note macOS ships **LibreSSL** at `/usr/bin/openssl`, which does not support
  this; install OpenSSL (e.g. `brew install openssl@3`) and use that binary.
- **Byte-exactness matters.** The signed message is the checkpoint's RFC 8785 canonical form
  with no trailing newline. Editors that add one will cause verification to fail — extract
  the file, don't retype it.
- **Public key only.** Verification never needs the private key; Tamra never puts private
  keys in a bundle (CLAUDE.md invariant 7).

## Verifying the whole chain

The signature proves a checkpoint is authentic; to prove the *events* match that checkpoint,
recompute the chain and confirm its head equals `chainHeadHash` (SPEC.md §3). That end-to-end
walk is what `tamra verify` / `tamra verify --bundle` automate (Milestone 1).
