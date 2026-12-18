#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
: "${KH_KEYS:?Specify key directory}"
set -- src/main/resources/upgrade.sql src/main/resources/accounts.sql \
 src/main/resources/pm.sql src/main/resources/plans.sql src/main/resources/charter.sql src/main/resources/governance.sql \
 deploy/upgrade-grants.sql deploy/accounts-grants.sql deploy/pm-grants.sql deploy/plans-grants.sql deploy/charter-grants.sql deploy/governance-grants.sql
for file in "$@"; do test -s "$file"; done
tmp=$(mktemp)
trap 'unlink "$tmp"' EXIT
cat "$@" > "$tmp"
case "${KH_HYBRID:-0}" in
  1) set -- -f deploy/compose.yaml -f deploy/hybrid.yaml ;;
  0) set -- -f deploy/compose.yaml ;;
  *) echo "KH_HYBRID must be 0 or 1" >&2; exit 1 ;;
esac
if [ "${KH_HYBRID:-0}" = 0 ]; then
  case "${COMPOSE_FILE:-}" in *hybrid.yaml*) echo "Set KH_HYBRID=1" >&2; exit 1 ;; esac
fi
docker compose "$@" exec -T -u postgres db psql -X -v ON_ERROR_STOP=1 -1 -f - -d kehoach < "$tmp"
