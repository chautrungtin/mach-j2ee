#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
: "${KH_KEYS:?Specify key directory}"
set -- src/main/resources/upgrade.sql src/main/resources/accounts.sql \
 src/main/resources/pm.sql src/main/resources/plans.sql src/main/resources/charter.sql \
 deploy/upgrade-grants.sql deploy/accounts-grants.sql deploy/pm-grants.sql deploy/plans-grants.sql deploy/charter-grants.sql
for file in "$@"; do test -s "$file"; done
tmp=$(mktemp)
trap 'unlink "$tmp"' EXIT
cat "$@" > "$tmp"
docker compose -f deploy/compose.yaml exec -T -u postgres db psql -X -v ON_ERROR_STOP=1 -1 -f - -d kehoach < "$tmp"
