#!/usr/bin/env bash
# Full verify run (mvn -B verify) of job-config-chain in compose project config-template-sync-test.
# Starts only the one-shot `verify` service and writes a surefire summary to docker/build/verify-last-run.txt.
# Usage: run-verify-summary.sh [extra maven args]
#   e.g. run-verify-summary.sh -Dtest=<fqcn,fqcn,...> -Dsurefire.failIfNoSpecifiedTests=false   (a partial run)
# Surefire runs two test-class forks in parallel (-DforkCount=2 -DreuseForks=false) to fit the slot hold limit.
# Never runs down or --remove-orphans: the project is shared with other runs (rule no-project-wide-removal-in-shared-compose-project).
set -u

REPO_ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
COMPOSE_FILE="docker/build/docker-compose.build.yml"
SUMMARY="$REPO_ROOT/docker/build/verify-last-run.txt"
SUREFIRE_DIR="$REPO_ROOT/target/surefire-reports"
MVN_ARGS=(mvn -B verify -DforkCount=2 -DreuseForks=false "$@")

cd "$REPO_ROOT" || exit 2

# The compose file declares the default network and the maven volume as external: create them when missing
# (never removes or recreates anything).
"$REPO_ROOT/docker/build/ensure-test-resources.sh" || { echo "ensure-test-resources.sh failed: no tests ran" >&2; exit 3; }

# Surefire reports of an earlier run must never be read as this run's result: delete them, and
# additionally accept only report files newer than the start marker (covers a delete that failed).
rm -f "$SUREFIRE_DIR"/TEST-*.xml "$SUREFIRE_DIR"/*.txt 2>/dev/null
START_MARKER="$(mktemp)"

docker compose -p config-template-sync-test -f "$COMPOSE_FILE" --profile build run --rm verify "${MVN_ARGS[@]}"
RC=$?

FRESH_REPORTS=()
if [ -d "$SUREFIRE_DIR" ]; then
  while IFS= read -r f; do FRESH_REPORTS+=("$f"); done < <(find "$SUREFIRE_DIR" -maxdepth 1 -name 'TEST-*.xml' -newer "$START_MARKER" | sort)
fi
rm -f "$START_MARKER"

RUN_AT="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
COMMAND="docker compose -p config-template-sync-test -f $COMPOSE_FILE --profile build run --rm verify ${MVN_ARGS[*]}"

if [ "${#FRESH_REPORTS[@]}" -gt 0 ]; then
  REPORT_COUNT="${#FRESH_REPORTS[@]}"
  TOTALS="$(for f in "${FRESH_REPORTS[@]}"; do grep -m1 -o '<testsuite [^>]*' "$f"; done | awk '
    function attr(s, n,   m, v) {
      if (!match(s, " " n "=\"[0-9]+\"")) return 0
      v = substr(s, RSTART + length(n) + 3, RLENGTH - length(n) - 4)
      return v + 0
    }
    { t += attr($0, "tests"); e += attr($0, "errors"); f += attr($0, "failures"); s += attr($0, "skipped") }
    END { printf "tests=%d failures=%d errors=%d skipped=%d", t, f, e, s }')"
  FAILING="$(for f in "${FRESH_REPORTS[@]}"; do awk '
    /<testcase / {
      cls = ""; nm = ""
      if (match($0, / classname="[^"]*"/)) cls = substr($0, RSTART + 12, RLENGTH - 13)
      if (match($0, / name="[^"]*"/)) nm = substr($0, RSTART + 7, RLENGTH - 8)
    }
    /<failure[ >]|<error[ >]/ { print cls "#" nm }
  ' "$f"; done)"
else
  REPORT_COUNT=0
  TOTALS="NO TESTS RAN (no surefire report written by this run under target/surefire-reports)"
  FAILING=""
fi

{
  echo "Run: $COMMAND"
  echo "Finished (UTC): $RUN_AT"
  echo "Compose exit code: $RC"
  echo "Surefire report files: $REPORT_COUNT"
  echo "Surefire totals: $TOTALS"
  echo "Failing test classes and methods (class#method):"
  if [ -n "$FAILING" ]; then
    echo "$FAILING" | sed 's/^/  /'
  else
    echo "  none"
  fi
} > "$SUMMARY"

cat "$SUMMARY"
exit "$RC"
