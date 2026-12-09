#!/usr/bin/env bash
# Rehearses the migration on a COPY of a backup, in a NEW database named notes_rehearsal_<timestamp>.
# Your real database is never touched. Needs PGHOST/PGPORT/PGUSER (and PGPASSWORD if required) for
# the server where the copy should be created. Usage: scripts/rehearse-migration.sh backups/notes_app-XXXX.dump
set -euo pipefail
DUMP="${1:?usage: scripts/rehearse-migration.sh <backup.dump>}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
COPY="notes_rehearsal_$(date +%Y%m%d%H%M%S)"
HOST="${PGHOST:-localhost}"; PORT="${PGPORT:-5432}"; USER_="${PGUSER:-$USER}"

createdb "$COPY"
pg_restore --no-owner --dbname="$COPY" "$DUMP"
BEFORE="$(psql -At -c 'select count(*) from notes' "$COPY")"
echo "Copy '$COPY' restored with $BEFORE notes."

psql -v ON_ERROR_STOP=1 -f "$ROOT/scripts/verify-notes-schema.sql" "$COPY"

export FLYWAY_URL="jdbc:postgresql://$HOST:$PORT/$COPY" FLYWAY_USER="$USER_"
[ -n "${PGPASSWORD:-}" ] && export FLYWAY_PASSWORD="$PGPASSWORD"
cd "$ROOT"
./mvnw -q -B flyway:baseline -Dflyway.baselineVersion=0
./mvnw -q -B flyway:migrate
./mvnw -q -B flyway:validate
AFTER="$(psql -At -c 'select count(*) from notes' "$COPY")"
echo "Notes before: $BEFORE, after: $AFTER"
[ "$BEFORE" = "$AFTER" ] && echo "REHEARSAL OK" || { echo "REHEARSAL FAILED: note count changed"; exit 1; }
echo "Remove the copy when done:  dropdb $COPY"
