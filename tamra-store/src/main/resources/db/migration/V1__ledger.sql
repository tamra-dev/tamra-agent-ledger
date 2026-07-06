-- Tamra ledger schema v1 (SPEC.md §1, §3; CLAUDE.md invariant 1).
--
-- evidence_events is APPEND-ONLY: the triggers below reject every UPDATE, DELETE, and
-- TRUNCATE. This is defense in depth — the hash chain *detects* tampering; the triggers
-- *discourage* it. A privileged superuser can still disable a trigger (the honest threat
-- model behind the demo tamper script), which is exactly what the chain then catches.

CREATE TABLE evidence_events (
    sequence_number BIGINT   PRIMARY KEY,          -- authoritative, gap-free ordering
    schema_version  TEXT     NOT NULL,
    previous_hash   CHAR(64) NOT NULL,             -- links to prior event's content_hash
    content_hash    CHAR(64) NOT NULL UNIQUE,      -- SHA-256 of the canonical event bytes
    event_type      TEXT     NOT NULL,
    event_timestamp TEXT     NOT NULL,             -- ISO-8601 UTC string, stored verbatim (it is hashed)
    actor           TEXT     NOT NULL,
    session_id      TEXT     NOT NULL,
    trace_id        TEXT     NOT NULL,
    payload_hash    TEXT     NOT NULL,
    attributes      JSONB    NOT NULL DEFAULT '{}'::jsonb
);

-- Single-row pointer to the current chain head. Mutable by design (not append-only);
-- verification recomputes the chain from evidence_events rather than trusting this row.
CREATE TABLE chain_heads (
    id            SMALLINT    PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    head_sequence BIGINT      NOT NULL,
    head_hash     CHAR(64)    NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Genesis head: no events yet (sequence -1, previousHash of the first event = 64 zeros).
INSERT INTO chain_heads (id, head_sequence, head_hash)
VALUES (1, -1, '0000000000000000000000000000000000000000000000000000000000000000');

CREATE OR REPLACE FUNCTION tamra_reject_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'evidence_events is append-only: % is not permitted', TG_OP
        USING ERRCODE = 'insufficient_privilege';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER evidence_events_no_update
    BEFORE UPDATE ON evidence_events
    FOR EACH ROW EXECUTE FUNCTION tamra_reject_mutation();

CREATE TRIGGER evidence_events_no_delete
    BEFORE DELETE ON evidence_events
    FOR EACH ROW EXECUTE FUNCTION tamra_reject_mutation();

CREATE TRIGGER evidence_events_no_truncate
    BEFORE TRUNCATE ON evidence_events
    FOR EACH STATEMENT EXECUTE FUNCTION tamra_reject_mutation();
