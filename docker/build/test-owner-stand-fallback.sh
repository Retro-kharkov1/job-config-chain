#!/usr/bin/env bash
# Stub test of the timeout branch of docker/build/owner-stand-update.sh. No real Docker, no stand: docker, timeout,
# git and curl are stubs on PATH. The build output comes from docker/build/test-fixtures/, the timeout stub returns
# the code the case sets, and the docker stub records every call so a retry build is visible.
#
# Cases (each runs the script in a fresh temp work dir):
#   A  timeout (124), fixture WITH failed tests : expect exit non-zero, summary names PublicApiNamesTest, no retry build
#   B  timeout (124), fixture WITHOUT failures  : expect retry build (-DskipTests), summary says UNIT TESTS NOT RUN
#   C  no timeout, MAVEN_ARGS=-DskipTests       : expect summary says UNIT TESTS SKIPPED
#
# Red then green: the cases run against the pre-fix script (OLD_SCRIPT, git show d13e6ef, written by
# run-owner-stand-fallback-test.sh) and case A must FAIL there; then against the current script, all must PASS.
# Exit 0 only when both halves hold.
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
NEW_SCRIPT="${NEW_SCRIPT:-$HERE/owner-stand-update.sh}"
OLD_SCRIPT="${OLD_SCRIPT:-$HERE/../../artifacts/owner-stand-update/pre-fix-d13e6ef.sh}"
FIX_FAIL="$HERE/test-fixtures/build-timeout-with-failures.log"
FIX_CLEAN="$HERE/test-fixtures/build-timeout-no-failures.log"

ROOT="$(mktemp -d)"
trap 'rm -rf "$ROOT"' EXIT

make_stubs() { # bin dir
  local b="$1"
  mkdir -p "$b"
  cat > "$b/git" <<'EOF'
#!/usr/bin/env bash
case "$1" in
  rev-parse) echo "0123456789abcdef0123456789abcdef01234567"; exit 0 ;;
  diff) exit 0 ;;
esac
exit 0
EOF
  cat > "$b/timeout" <<'EOF'
#!/usr/bin/env bash
echo "timeout $*" >> "$STUB_STATE/timeout.calls"
cat "$STUB_FIXTURE"
[ "${STUB_TIMEOUT_RC:-0}" -eq 0 ] && touch "$STUB_STATE/built"
exit "${STUB_TIMEOUT_RC:-0}"
EOF
  cat > "$b/docker" <<'EOF'
#!/usr/bin/env bash
echo "docker $*" >> "$STUB_STATE/docker.calls"
ARGS=" $* "
case "$1" in
  compose)
    case "$ARGS" in
      *" config "*) echo "name: config-template-sync"; echo "services: {}"; exit 0 ;;
      *" build "*) touch "$STUB_STATE/built"; exit 0 ;;
      *" ps --format "*) echo '{"State":"running","Health":"healthy"}'; exit 0 ;;
      *" ps -q "*) echo "stubcontainer1"; exit 0 ;;
      *" exec "*) echo "abc123  /stub/job-config-chain.hpi"; exit 0 ;;
    esac
    exit 0 ;;
  image)
    [ -f "$STUB_STATE/built" ] || exit 1
    case "$ARGS" in
      *Labels*) echo "$STUB_MERGE_SHA" ;;
      *".Id"*) echo "sha256:stubimage" ;;
    esac
    exit 0 ;;
  inspect)
    case "$ARGS" in
      *50000/tcp*) echo "127.0.0.1:58000" ;;
      *8080/tcp*) echo "127.0.0.1:28080" ;;
      *".Image"*) echo "sha256:stubimage" ;;
    esac
    exit 0 ;;
esac
exit 0
EOF
  cat > "$b/curl" <<'EOF'
#!/usr/bin/env bash
case "$*" in
  *pluginManager*) echo '{"shortName":"job-config-chain","active":true,"enabled":true,"version":"999999-SNAPSHOT"}' ;;
  *http_code*) echo 200 ;;
esac
exit 0
EOF
  chmod +x "$b/git" "$b/timeout" "$b/docker" "$b/curl"
}

# run_case <script> <fixture> <timeout rc> <MAVEN_ARGS>; sets CASE_RC, CASE_DIR
run_case() {
  local script="$1" fixture="$2" trc="$3" mvn="$4"
  CASE_DIR="$(mktemp -d "$ROOT/case.XXXXXX")"
  mkdir -p "$CASE_DIR/bin" "$CASE_DIR/state" "$CASE_DIR/work"
  make_stubs "$CASE_DIR/bin"
  : > "$CASE_DIR/work/docker-compose.yml"
  # The working-tree copy of the current script can carry CRLF (Windows checkout); the pre-fix one comes from a git
  # blob with LF. bash rejects `set -uo pipefail\r` (exit 2), so both are normalised to LF, as the blob is.
  tr -d '\r' < "$script" > "$CASE_DIR/script.sh"
  local sha
  sha="$(sed -n 's/^MERGE_SHA="\(.*\)"$/\1/p' "$CASE_DIR/script.sh" | head -n 1)"
  (
    cd "$CASE_DIR/work" || exit 99
    PATH="$CASE_DIR/bin:$PATH" STUB_STATE="$CASE_DIR/state" STUB_FIXTURE="$fixture" \
      STUB_TIMEOUT_RC="$trc" STUB_MERGE_SHA="$sha" MAVEN_ARGS="$mvn" \
      bash "$CASE_DIR/script.sh" > "$CASE_DIR/out.txt" 2>&1
  )
  CASE_RC=$?
}

SUMMARY_REL="work/artifacts/owner-stand-update/summary.txt"
retry_seen() { grep -Eq 'compose .* build( |$)' "$CASE_DIR/state/docker.calls" 2>/dev/null; }

# Each case sets RES (PASS or FAIL) and WHY (failed assertions).
case_A() {
  run_case "$1" "$FIX_FAIL" 124 ""
  RES=PASS; WHY=""
  [ "$CASE_RC" -ne 0 ] || { RES=FAIL; WHY="$WHY exit=0(want non-zero);"; }
  grep -q 'PublicApiNamesTest' "$CASE_DIR/$SUMMARY_REL" 2>/dev/null || { RES=FAIL; WHY="$WHY summary does not name PublicApiNamesTest;"; }
  ! retry_seen || { RES=FAIL; WHY="$WHY retry build call seen;"; }
}
case_B() {
  run_case "$1" "$FIX_CLEAN" 124 ""
  RES=PASS; WHY=""
  retry_seen || { RES=FAIL; WHY="$WHY no retry build call;"; }
  grep -q 'UNIT TESTS NOT RUN' "$CASE_DIR/$SUMMARY_REL" 2>/dev/null || { RES=FAIL; WHY="$WHY summary lacks UNIT TESTS NOT RUN;"; }
}
case_C() {
  run_case "$1" "$FIX_CLEAN" 0 "-DskipTests"
  RES=PASS; WHY=""
  grep -q 'UNIT TESTS SKIPPED' "$CASE_DIR/$SUMMARY_REL" 2>/dev/null || { RES=FAIL; WHY="$WHY summary lacks UNIT TESTS SKIPPED;"; }
}

declare -A R
run_suite() { # label script
  local c
  for c in A B C; do
    "case_$c" "$2"
    R["$1$c"]="$RES"
    echo "[$1] case $c: $RES (script exit $CASE_RC)${WHY:+ -- $WHY}"
  done
}

[ -f "$FIX_FAIL" ] && [ -f "$FIX_CLEAN" ] || { echo "ERROR: fixtures missing"; exit 2; }
[ -f "$OLD_SCRIPT" ] || { echo "ERROR: pre-fix script not found: $OLD_SCRIPT"; exit 2; }
[ -f "$NEW_SCRIPT" ] || { echo "ERROR: current script not found: $NEW_SCRIPT"; exit 2; }
for f in "$FIX_FAIL" "$FIX_CLEAN" "$OLD_SCRIPT" "$NEW_SCRIPT"; do echo "input: $f"; done

echo "== RED half: pre-fix script (case A must FAIL) =="
run_suite pre "$OLD_SCRIPT"
echo "== GREEN half: current script (all must PASS) =="
run_suite cur "$NEW_SCRIPT"

OK=0
if [ "${R[preA]}" = "FAIL" ]; then echo "RED half: ok (case A fails on the pre-fix script)"; else echo "RED half: BROKEN (case A passed on the pre-fix script)"; OK=1; fi
if [ "${R[curA]}" = "PASS" ] && [ "${R[curB]}" = "PASS" ] && [ "${R[curC]}" = "PASS" ]; then echo "GREEN half: ok (A, B, C pass on the current script)"; else echo "GREEN half: FAILED"; OK=1; fi
[ "$OK" -eq 0 ] && echo "RESULT: PASS" || echo "RESULT: FAIL"
exit "$OK"
