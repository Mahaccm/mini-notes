#!/usr/bin/env bash
# Makes a backup of your local notes database (read-only: pg_dump never changes the database).
# Usage:  scripts/backup-local-db.sh            (defaults: host localhost, port 5432, db notes_app)
#         PGHOST=... PGPORT=... PGUSER=... scripts/backup-local-db.sh other_db_name
set -euo pipefail
DB="${1:-notes_app}"
DIR="$(cd "$(dirname "$0")/.." && pwd)/backups"
mkdir -p "$DIR"
FILE="$DIR/${DB}-$(date +%Y%m%d-%H%M%S).dump"
pg_dump --format=custom --no-owner --file="$FILE" "$DB"
pg_restore --list "$FILE" > /dev/null   # proves the file is readable
echo "Backup written: $FILE ($(du -h "$FILE" | cut -f1))"
echo "Rows in notes at backup time: $(psql -At -c 'select count(*) from notes' "$DB")"
