-- Signed chain-head checkpoints (SPEC.md §4). Append-only like the events they attest:
-- a new checkpoint is a new row, and tampering with a stored one is caught by its signature.

CREATE TABLE checkpoints (
    id                   BIGSERIAL   PRIMARY KEY,
    schema_version       TEXT        NOT NULL,
    chain_head_sequence  BIGINT      NOT NULL,
    chain_head_hash      CHAR(64)    NOT NULL,
    checkpoint_timestamp TEXT        NOT NULL,     -- ISO-8601 UTC, stored verbatim (it is signed)
    signature_algorithm  TEXT        NOT NULL,
    signature_base64     TEXT        NOT NULL,
    public_key_pem       TEXT        NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX checkpoints_head_sequence_idx ON checkpoints (chain_head_sequence);

CREATE TRIGGER checkpoints_no_update
    BEFORE UPDATE ON checkpoints
    FOR EACH ROW EXECUTE FUNCTION tamra_reject_mutation();

CREATE TRIGGER checkpoints_no_delete
    BEFORE DELETE ON checkpoints
    FOR EACH ROW EXECUTE FUNCTION tamra_reject_mutation();

-- A row-level DELETE trigger does not fire on TRUNCATE, so guard it explicitly (mirrors
-- evidence_events); otherwise TRUNCATE would wipe every signed checkpoint undetected.
CREATE TRIGGER checkpoints_no_truncate
    BEFORE TRUNCATE ON checkpoints
    FOR EACH STATEMENT EXECUTE FUNCTION tamra_reject_mutation();
