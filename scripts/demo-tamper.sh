#!/usr/bin/env bash
#
# demo-tamper.sh — the 3-minute demo's turning point.
#
# Tamra's DB trigger blocks casual UPDATE/DELETE on evidence_events. This script shows the
# honest threat model: a *privileged* actor (a Postgres superuser) can disable the trigger
# and edit a sealed event — and `tamra verify` catches it anyway, because the hash chain is
# what makes tampering undeniable.
#
#   the trigger stops casual edits; the hash chain catches privileged ones.
#
# Usage:
#   scripts/demo-tamper.sh [SEQUENCE]     # default: tamper with event #250
#
# Assumes `docker compose up` is running (Postgres seeded) and tamra-cli/target/tamra.jar
# is built. Override connection with TAMRA_DB_* env vars.

set -euo pipefail

SEQ="${1:-250}"
if ! [[ "$SEQ" =~ ^[0-9]+$ ]]; then
  echo "usage: $0 [SEQUENCE]   (SEQUENCE must be a non-negative integer)" >&2
  exit 2
fi
DB_URL="${TAMRA_DB_URL:-jdbc:postgresql://localhost:5432/tamra}"
DB_USER="${TAMRA_DB_USER:-tamra}"
DB_PASSWORD="${TAMRA_DB_PASSWORD:-tamra}"
COMPOSE_DB_SERVICE="${TAMRA_DB_SERVICE:-postgres}"
JAR="${TAMRA_JAR:-tamra-cli/target/tamra.jar}"

psql_exec() {
  # Run SQL as the superuser inside the compose Postgres container.
  docker compose exec -T "$COMPOSE_DB_SERVICE" \
    psql -v ON_ERROR_STOP=1 -U "$DB_USER" -d tamra -c "$1"
}

echo "==> Step 1: verify the ledger is intact"
java -jar "$JAR" verify --url "$DB_URL" --user "$DB_USER" --password "$DB_PASSWORD"

echo
echo "==> Step 2: tamper with event #$SEQ as a Postgres superuser"
echo "    (disable the append-only trigger, edit one sealed event, re-enable it)"
psql_exec "ALTER TABLE evidence_events DISABLE TRIGGER USER;"
psql_exec "UPDATE evidence_events SET actor = 'agent://attacker' WHERE sequence_number = $SEQ;"
psql_exec "ALTER TABLE evidence_events ENABLE TRIGGER USER;"
echo "    done — the row is edited and the trigger is back on."

echo
echo "==> Step 3: verify again — the hash chain catches it"
set +e
java -jar "$JAR" verify --url "$DB_URL" --user "$DB_USER" --password "$DB_PASSWORD"
STATUS=$?
set -e

echo
if [ "$STATUS" -eq 1 ]; then
  echo "✓ Tampering detected, exactly as expected (exit $STATUS)."
  echo "  The trigger stopped casual edits; the hash chain caught the privileged one."
else
  echo "✗ Unexpected: verify exited $STATUS (expected 1 = tampering detected)." >&2
  exit 1
fi
