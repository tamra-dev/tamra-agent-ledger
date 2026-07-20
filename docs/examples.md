# Examples: integrating Tamra, and what it buys you

Two parts: **integration recipes** (copy-pasteable), then **scenarios** showing where the
evidence actually pays off. For the conceptual overview see [usage.md](usage.md).

Assumes the dependency is added and a key exists (`tamra keygen`), per
[usage.md §1](usage.md#1-integrate-developers-once).

---

## Part A — Integration recipes

### 1. Minimal — one dependency, automatic capture

Your agent, unchanged. Adding the starter is the entire integration; every `call()` is captured.

```java
@Service
class Assistant {
    private final ChatClient chat;
    Assistant(ChatClient.Builder builder) { this.chat = builder.build(); }

    String ask(String q) {
        return chat.prompt().user(q).call().content();  // -> LLM_CALL (+ TOOL_CALL per tool) sealed
    }
}
```
```properties
tamra.keystore.path=/etc/tamra/keystore
# your existing spring.datasource.* — Tamra creates its tables on first boot
```
Nothing else. No Tamra imports in this class.

### 2. A tool-using agent with human approval

A realistic flow: the agent proposes a refund; a human approves; both the tool call and the
approval are sealed. `HumanApprovalRecorder` is the one Tamra API you call.

```java
@Service
class RefundAgent {
    private final ChatClient chat;
    private final HumanApprovalRecorder approvals;   // injected by the starter

    RefundAgent(ChatClient.Builder builder, HumanApprovalRecorder approvals) {
        this.chat = builder.defaultTools(new RefundTools()).build();
        this.approvals = approvals;
    }

    String propose(String sessionId, String request) {
        // LLM_CALL + any TOOL_CALL the model makes are captured automatically:
        return chat.prompt().user(request).call().content();
    }

    void humanDecision(String sessionId, String approver, boolean ok, String refundId) {
        // The Article 14 "human oversight" event — the one explicit call:
        approvals.record(sessionId, approver, ok ? "APPROVED" : "REJECTED", "refund " + refundId);
    }
}
```
Now the ledger holds, in order and hash-chained: the LLM call, the `issueRefund` tool call, and
who approved it — provable later, offline.

### 3. Capture your own event types (e.g. RAG retrieval)

Built-in capture covers LLM and tool calls. To seal *other* steps — a vector-store lookup, a
policy check, session boundaries — submit an `EvidenceEvent` through the `AsyncLedgerWriter` bean
(the same mechanism the built-in recorders use). Store the **hash** of the content, not the
content:

```java
@Service
class Retriever {
    private final AsyncLedgerWriter ledger;   // injected by the starter
    private final VectorStore store;

    Retriever(AsyncLedgerWriter ledger, VectorStore store) { this.ledger = ledger; this.store = store; }

    List<Document> retrieve(String sessionId, String query) {
        List<Document> hits = store.similaritySearch(query);
        ledger.submit(new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION, 0L, EvidenceEvent.GENESIS_PREVIOUS_HASH, // sealed on append
                EventType.RETRIEVAL,
                EvidenceEvent.formatTimestamp(Instant.now()),
                "retriever:pgvector",                                   // actor
                sessionId, sessionId,                                   // sessionId, traceId
                Sha256.hex(query.getBytes(StandardCharsets.UTF_8)),     // payloadHash
                Map.of("hits", String.valueOf(hits.size()), "index", "kb-policies")));
        return hits;
    }
}
```
The `sequenceNumber`/`previousHash` you pass are placeholders — the store assigns the real ones
and seals the event into the chain on append.

### 4. Use Tamra without Spring AI

Spring AI is optional. An app that just wants an append-only, signed record of decisions (no LLM
capture) omits `spring-ai-client-chat` and uses `HumanApprovalRecorder` and/or
`AsyncLedgerWriter` directly — you still get the hash chain, signed checkpoints, `tamra verify`,
and `tamra export`. Useful for approval workflows, batch jobs, or non-Spring-AI agents that can
call the writer.

---

## Part B — What lands in the ledger

After the refund flow above, the ledger (hash-only by default) looks like:

```
 seq | event_type     | actor                  | payload_hash | attributes
-----+----------------+------------------------+--------------+---------------------------------
   0 | LLM_CALL       | model:gpt-4o           | 9f2b1c…      | {"model":"gpt-4o","totalTokens":"420"}
   1 | TOOL_CALL      | tool:issueRefund       | 4a7e08…      | {"tool":"issueRefund"}
   2 | HUMAN_APPROVAL | alice@corp.com         | c1d9f3…      | {"decision":"APPROVED"}
```
Each row's hash chains to the previous one; a signed checkpoint attests the head. Edit any cell —
even as a DB superuser past the append-only trigger — and `tamra verify` names the exact `seq`
where the chain breaks. No raw prompt or refund detail is stored unless you set
`tamra.capture.full-payload=true`.

---

## Part C — What it buys you (scenarios)

### 1. A customer dispute
A customer claims your agent promised a refund it didn't, or acted without approval. You export
the exact window and hand over a self-contained, signed bundle:
```sh
tamra export --from 2026-03-01 --to 2026-03-31 --edict eu-ai-act \
  --out case-4821.tamrapatra --url "$DB" --user "$U" --password "$P"
```
Their counsel verifies it **offline**, without trusting you, and pins your key:
```sh
tamra verify --bundle case-4821.tamrapatra --pubkey your-org.pub    # ✓ VALID, signed by you
```
The `REPORT.html` inside shows the sealed sequence: the LLM call, the tool call, who approved.

### 2. An EU AI Act audit
An auditor wants the Article 12 (record-keeping) / 14 (human oversight) / 19 (logs) evidence for
a period. Same export — the bundled `eu-ai-act` edict maps each event type to the article it
satisfies, and the report renders that mapping. The auditor verifies the bundle themselves; you
prove record integrity, not just "here are some logs."

### 3. A security incident — "was the audit log tampered with?"
After a breach, the first question about any log is whether it was altered. Casual logs can't
answer it. Tamra can, in one command:
```sh
tamra verify --url "$DB" --user "$U" --password "$P"
# ✓ Chain VALID (48,201 events)        -> the record is intact
#   …or…
# ✗ Chain BROKEN at sequence 31,904    -> and it tells you exactly where
```
Pair it with `tamra anchor` (below) and you can prove the head existed *before* the incident.

### 4. Continuous assurance (CI / cron)
Run verification on a schedule so tampering surfaces in minutes, not at audit time:
```sh
# hourly cron / CI step — non-zero exit = tampered or unreachable
tamra verify --url "$DB" --user "$U" --password "$P" || notify-oncall "Tamra chain verification FAILED"
```

### 5. Independent, dated proof (anchoring)
Publish the chain head to a Git repo and/or an RFC 3161 timestamp authority, so there's external,
timestamped evidence of the head that predates any future dispute:
```sh
tamra anchor --git ./tamra-anchors --tsa https://freetsa.org/tsr \
  --url "$DB" --user "$U" --password "$P"
```
Later, `tamra verify --anchors ./tamra-anchors` cross-checks that the current head matches a
published, TSA-dated anchor.

---

See [usage.md](usage.md) for configuration and production notes, [SPEC.md](SPEC.md) for the
evidence format, and [verify-with-openssl.md](verify-with-openssl.md) to verify a bundle with
nothing but `openssl`.
