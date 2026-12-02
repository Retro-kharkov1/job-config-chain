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

docker compose -p config-template-sync-test -f "$COMPOSE_FILE" --profile build run --rm verify "${MVN_ARGS[@]}"
RC=$?

RUN_AT="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
COMMAND="docker compose -p config-template-sync-test -f $COMPOSE_FILE --profile build run --rm verify ${MVN_ARGS[*]}"

if ls "$SUREFIRE_DIR"/TEST-*.xml >/dev/null 2>&1; then
  REPORT_COUNT="$(ls "$SUREFIRE_DIR"/TEST-*.xml | wc -l | tr -d ' ')"
  TOTALS="$(for f in "$SUREFIRE_DIR"/TEST-*.xml; do grep -m1 -o '<testsuite [^>]*' "$f"; done | awk '
    function attr(s, n,   m, v) {
      if (!match(s, " " n "=\"[0-9]+\"")) return 0
      v = substr(s, RSTART + length(n) + 3, RLENGTH - length(n) - 4)
      return v + 0
    }
    { t += attr($0, "tests"); e += attr($0, "errors"); f += attr($0, "failures"); s += attr($0, "skipped") }
    END { printf "tests=%d failures=%d errors=%d skipped=%d", t, f, e, s }')"
  FAILING="$(for f in "$SUREFIRE_DIR"/TEST-*.xml; do awk '
    /<testcase / {
      cls = ""; nm = ""
      if (match($0, / classname="[^"]*"/)) cls = substr($0, RSTART + 12, RLENGTH - 13)
      if (match($0, / name="[^"]*"/)) nm = substr($0, RSTART + 7, RLENGTH - 8)
    }
    /<failure[ >]|<error[ >]/ { print cls "#" nm }
  ' "$f"; done)"
else
  REPORT_COUNT=0
  TOTALS="no surefire reports under target/surefire-reports (the run did not reach the tests)"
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
