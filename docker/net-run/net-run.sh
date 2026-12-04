#!/usr/bin/env bash
# One run of the full suite in the compose-managed maven container.
# Usage: net-run.sh
# Exit code is non-zero if the run fails (or the container could not start).
set -uo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"
export MSYS_NO_PATHCONV=1
mode=after
echo "######## RUN $mode ########"
docker compose -p config-template-sync-test -f docker-compose.net.yml run --rm net "$mode" 2>&1 | tee "net-run-$mode.log"
rc=${PIPESTATUS[0]}
echo "######## $mode exit $rc ########"
exit "$rc"
