# Tamra Evidence Format — SPEC v0.1

**Status:** v0.1. This document is the frozen specification of Tamra's
on-the-wire evidence format: the canonical event model, its RFC 8785 serialization, the
hash-chain construction, and the signature envelope.

> **Frozen-format warning (CLAUDE.md invariant 2).** Everything under
> [Event model](#1-event-model) and [Canonicalization](#2-canonicalization) is
> hash-affecting. Once v0.1 ships, changing any canonical field, its name, its type, or
> the serialization rules produces different hashes and breaks verification of every
> existing chain. Such a change is a breaking format change and requires an explicit
> `schemaVersion` bump — never a drive-by edit.

Reference implementation: `tamra-core`
(`dev.tamra.core.model.EvidenceEvent`, `dev.tamra.core.canonical.JsonCanonicalizer`).

---

## 1. Event model

One agent event is an `EvidenceEvent`. All fields below are **canonical** — i.e. hashed.
Field names in the canonical JSON are exactly the identifiers listed here.

| Field | JSON type | Description |
|---|---|---|
| `schemaVersion` | string | Envelope version tag. v0.1 value: `tamra.evidence/v0.1`. Binds each event to the schema it was sealed under. |
| `sequenceNumber` | number (integer) | Authoritative ordering position within a ledger. Monotonic, gap-free. **Never** a timestamp — clock skew must never affect chain validity. |
| `previousHash` | string | 64-char lowercase hex. The content hash (§3) of the immediately preceding event. The genesis event uses `GENESIS_PREVIOUS_HASH` = 64 hex zeros. |
| `eventType` | string | One of the frozen enum names: `LLM_CALL`, `TOOL_CALL`, `RETRIEVAL`, `HUMAN_APPROVAL`, `SESSION_START`, `SESSION_END`. |
| `timestamp` | string | Capture time as ISO-8601 UTC, always ending in `Z` (e.g. `2026-07-06T12:00:00Z`). Informational only; ordering is by `sequenceNumber`. |
| `actor` | string | Who/what produced the event (e.g. an agent URI). |
| `sessionId` | string | Session / conversation identifier. |
| `traceId` | string | Distributed-trace identifier. |
| `payloadHash` | string | SHA-256 hex of the captured payload (prompt/response/etc.). Hash-only by default (CLAUDE.md invariant 5); the raw payload is **not** part of this model. |
| `attributes` | object (string→string) | Additional metadata: model name, tool name, token counts, approval decision, etc. Keys and values are strings. |

**Timestamps and ordering.** All timestamps are UTC ISO-8601. `sequenceNumber`, not the
timestamp, is the authoritative order. A verifier must never rely on timestamps for chain
validity.

**Payload privacy.** Only `payloadHash` is stored by default. Full-payload capture is an
explicit opt-in (`tamra.capture.full-payload=true`, handled by the starter) and is never
part of the hashed canonical event.

---

## 2. Canonicalization

Events are serialized for hashing with **RFC 8785, the JSON Canonicalization Scheme
(JCS)**. JCS is chosen so that any conforming implementation — in any language — produces
byte-identical output and therefore identical hashes. Divergence here would break offline
verification permanently.

Rules (as implemented in `JsonCanonicalizer` and validated against the official JCS test
vectors committed under `tamra-core/src/test/resources/jcs`):

1. **Object member ordering** — members are sorted by the UTF-16 code units of their
   names (equivalent to Java `String.compareTo`). Sorting is applied recursively,
   including to the `attributes` object.
2. **Whitespace** — none. No spaces, no newlines.
3. **Strings** — only `"`, `\`, and the control characters U+0000–U+001F are escaped.
   `\b \t \n \f \r` use their two-character short forms; other control characters use
   lowercase `\u00xx`. All other characters, **including non-ASCII**, are emitted as raw
   UTF-8. The solidus `/` is **not** escaped.
4. **Numbers** — serialized per ECMAScript `Number.prototype.toString()` (RFC 8785
   §3.2.2.3): the shortest decimal that round-trips, with ES6 placement of the decimal
   point / exponent (e.g. `56.0`→`56`, `1E30`→`1e+30`, `0.000…1`→`1e-27`). In practice
   Tamra's canonical event fields contain only integers (`sequenceNumber`) and strings;
   full number handling exists for correctness and interop.
5. **Literals** — `true`, `false`, `null` verbatim.
6. **Output encoding** — UTF-8.

### Canonical example (frozen golden vector)

The event `{schemaVersion=tamra.evidence/v0.1, sequenceNumber=0,
previousHash=<64 zeros>, eventType=TOOL_CALL, timestamp=2026-07-06T12:00:00Z,
actor=agent://demo, sessionId=sess-1, traceId=trace-1, payloadHash=abc123,
attributes={tool→search, model→gpt}}` canonicalizes to:

```json
{"actor":"agent://demo","attributes":{"model":"gpt","tool":"search"},"eventType":"TOOL_CALL","payloadHash":"abc123","previousHash":"0000000000000000000000000000000000000000000000000000000000000000","schemaVersion":"tamra.evidence/v0.1","sequenceNumber":0,"sessionId":"sess-1","timestamp":"2026-07-06T12:00:00Z","traceId":"trace-1"}
```

This exact string is asserted by `EvidenceEventTest.canonicalJsonMatchesFrozenGoldenVector`.

---

## 3. Hash-chain construction

Each event is **sealed** by computing its content hash over the canonical bytes:

```
contentHash(E) = SHA-256( UTF-8( canonicalJson(E) ) )      // 64-char lowercase hex
```

Because `canonicalJson(E)` includes `E.sequenceNumber` and `E.previousHash`, each event's
content hash commits to the entire history before it. The chain is linked by:

```
event[0].previousHash    = GENESIS_PREVIOUS_HASH           // 64 hex zeros
event[0].sequenceNumber  = 0                               // genesis is zero-based
event[n].previousHash    = contentHash(event[n-1])         // for n >= 1
event[n].sequenceNumber  = event[n-1].sequenceNumber + 1   // == n
```

The **genesis event** — the first event in a ledger, whose `previousHash` is
`GENESIS_PREVIOUS_HASH` — has `sequenceNumber = 0`. Sequence numbers are **zero-based and
gap-free**: `event[n].sequenceNumber == n`.

A **sealed event** is the pair `(EvidenceEvent, contentHash)`. The **chain head** is the
`(sequenceNumber, contentHash)` of the most recently sealed event.

**Verification** (`HashChain.verifyChain`) walks the sealed events in sequence order and,
for each, (a) checks the sequence number equals its position, (b) checks that `previousHash`
links to the prior event's stored `contentHash` (or `GENESIS_PREVIOUS_HASH` at sequence
start), and (c) recomputes `contentHash` from the canonical bytes and compares it to the
stored value. The first event that fails any check is reported by its sequence number as the
break point.

> Implemented in `tamra-core` (`dev.tamra.core.chain.HashChain` / `SealedEvent` /
> `VerificationResult`). The append-only Postgres store that persists these lands in
> The canonical "build 1,000 events, mutate #500, detect the break at 500"
> test guards this construction.

---

## 4. Signature envelope

Individual events are not signed; **checkpoints** are. A checkpoint is a signed statement
about a chain head, produced on a schedule and at shutdown, and embedded in exported
bundles. Signing checkpoints (rather than every event) keeps capture cheap while still
making the sealed history non-repudiable.

### 4.1 Checkpoint (canonical, hashed like events)

| Field | JSON type | Description |
|---|---|---|
| `schemaVersion` | string | `tamra.checkpoint/v0.1`. |
| `chainHeadSequence` | number (integer) | `sequenceNumber` of the head being attested. |
| `chainHeadHash` | string | 64-hex `contentHash` of the head event. |
| `timestamp` | string | ISO-8601 UTC time the checkpoint was produced. |

The checkpoint is canonicalized with the same RFC 8785 rules (§2).

### 4.2 Signature

- **Algorithm:** Ed25519 (via BouncyCastle), behind the `Signer` interface. Ed25519 is the
  only MVP signer; ML-DSA is a post-MVP drop-in and is **not** implemented.
- **Signed bytes:** the UTF-8 canonical bytes of the checkpoint (§4.1). Signing is over the
  message directly (Ed25519 / PureEdDSA), not over a pre-hash.
- **Envelope fields** — the `SignedCheckpoint` record, serialized to JSON, uses these keys:
  - `signatureAlgorithm`: `Ed25519`
  - `signatureBase64`: base64 of the 64-byte raw Ed25519 signature
  - `publicKeyPem`: the Ed25519 public key as a `PUBLIC KEY` PEM. Bundles carry **public keys
    only** (CLAUDE.md invariant 7); private keys never appear in any envelope, log, or bundle.

### 4.3 Offline / openssl verifiability, and what a signature proves

Every signature must be verifiable air-gapped with plain `openssl` (CLAUDE.md invariant 3):
given the canonical checkpoint bytes, the raw signature, and a PEM public key, an auditor
runs `openssl pkeyutl -verify`. The exact recipe is in
[`docs/verify-with-openssl.md`](verify-with-openssl.md), and `OpensslVerificationTest`
runs it against a real Tamra signature on every build. No design choice may break this recipe.

> **Offline-verifiable is not the same as authentic.** A `.tamrapatra` bundle is
> self-contained: it carries the public key it was signed with, so verification can prove the
> bundle is *internally consistent and signed by some key* offline. It cannot, by itself,
> prove the signer is the real operator — an attacker who obtains a bundle can rewrite the
> events, re-chain them, and re-sign with their own key. Authenticity therefore requires the
> verifier to **pin the expected key**: `tamra verify --bundle --pubkey <operator.pem>` fails
> if the bundle's signer fingerprint differs, and without `--pubkey` the CLI prints the
> signer fingerprint and states the key is *not pinned* so the auditor can compare it against
> the operator's known key out of band (or against an anchor, §see external anchoring).
>
> To bind the compliance interpretation, the exported bundle also carries a **signed
> manifest** (`manifest.json` + `manifest.sig`): the manifest embeds the chain-head hash and
> the SHA-256 of the embedded `edict.yaml`, and is signed by the same key, so a swapped edict
> or altered window is detected.

> Implemented in `tamra-core`: `dev.tamra.core.crypto.Signer` / `Ed25519Signer` /
> `SignedCheckpoint` and `dev.tamra.core.model.Checkpoint`. Keys import/export as standard
> PKCS#8 / SubjectPublicKeyInfo PEM so the openssl recipe works.

---

## 5. Receipt-format interoperability

An IETF Internet-Draft for agent-evidence receipt formats already exists (originating from
the closest competitor, and adjacent to the IETF SCITT work on signed statements /
transparency). Fighting a draft standard as a solo project loses; implementing it as the
first independent, fully open implementation wins.

**Decision (v0.1, default).** Tamra emits its **own native format** (this document) as the
primary sealed representation, and provides an **export transform** to the draft receipt
format at bundle-export time (`tamra export`). Tamra is not draft-native on
the wire.

**Rationale.**

- **Freeze now, don't chase a moving target.** The canonical hashed format must be frozen
  at v0.1 (schema regret breaks every chain). The IETF draft is still evolving;
  binding our hash format to it would couple our stability to its churn.
- **Interop where it's cheap.** Interoperability matters most at the *hand-off* boundary —
  the exported Agent Tamrapatra an auditor or another tool consumes. An export transform
  delivers draft compatibility there without entangling the core hash chain.
- **Strengthen the standard, keep independence.** Shipping a conforming export makes Tamra
  the reference open implementation and lends the draft an independent adopter, while our
  native format keeps us free of any single vendor's roadmap.

**Receipt status.** `tamra export` now emits **native Tamra receipts** (`receipts.jsonl`,
`tamra.receipt/v0.1`): one self-describing line per event binding it to its content hash,
previous hash, and the signed chain head. The transform to the IETF draft receipt format is
**still outstanding** and deliberately deferred — the draft is a moving target, and a faithful
transform must be validated against the draft's own test vectors, which is out of scope for
the MVP export. Tracked as follow-up: pin the exact draft version/revision, decide whether any
receipt fields should be promoted into the native envelope, and add the transform + round-trip
tests.

---

## Change log

- **v0.1** — Initial frozen event model, RFC 8785 canonicalization, hash-chain
  construction, and checkpoint signature envelope. Receipt interop decision recorded
  (native + export transform).
