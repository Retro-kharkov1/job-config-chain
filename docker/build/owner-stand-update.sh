#!/usr/bin/env bash
# In-place update of the OWNER stand (compose project config-template-sync, http://localhost:28080) to the
# merge sha set in MERGE_SHA (MVP 3: main 7d5fd56, dev tip a6f8402). Run with the repository root as the working directory (fleet job, heavy_docker).
#
# Never: down, volume removal, --remove-orphans, prune. The jenkins_home volume is kept.
# 1. Tree check (read-only): HEAD's tree must equal the merge sha's tree except for this script (committing the
#    sha edit moves HEAD past the dev tip), and no tracked change.
# 2. Build: docker compose -p config-template-sync -f docker-compose.yml -f docker/build/compose.owner-stand.yml build jenkins
#    Full Dockerfile default (mvn -B clean verify, no MAVEN_ARGS); its output is kept in BUILD_LOG. If the build
#    exceeds BUILD_CEILING_S, that output is searched for failed unit tests first: any failure stops RED (running
#    stand untouched, failing tests named in the summary). Only when no failed test is seen is it repeated once with
#    MAVEN_ARGS=-DskipTests, and the summary says the image was built without unit tests and why.
# 3. Revision label of the built image must equal the merge sha.
# 4. Recreate only jenkins: up -d --no-deps --no-build --pull never --wait.
# 5. Plugin sync: the official image copies a baked plugin into a populated jenkins_home only when absent, so the
#    script compares the baked hpi with the one in the volume; if they differ it copies the baked one over it
#    (as the jenkins user, inside the stand container, data untouched) and restarts the one service.
# 6. Acceptance table.
set -uo pipefail

MERGE_SHA="7d5fd56fc4c5b258fedb42054c8704e34dd770da"
PROJECT="config-template-sync"
FILES=(-f docker-compose.yml -f docker/build/compose.owner-stand.yml)
BUILD_CEILING_S=1000
WAIT_TIMEOUT_S=900
BASE_URL="http://localhost:28080"
SUMMARY_DIR="artifacts/owner-stand-update"
SUMMARY="$SUMMARY_DIR/summary.txt"
BUILD_LOG="$SUMMARY_DIR/build.log"

log() { echo "[owner-stand-update] $*" >&2; }
red() { log "RED: $*"; exit 1; }
dc() { docker compose -p "$PROJECT" "${FILES[@]}" "$@"; }
failed_tests() { # surefire failure lines of the kept build output; empty when none
  [ -f "$BUILD_LOG" ] || return 0
  grep -E 'Tests run:.*(Failures|Errors): *[1-9]|<<< (FAILURE|ERROR)!' "$BUILD_LOG" | head -n 40
}

[ -f docker-compose.yml ] || red "run from the repository root: docker-compose.yml not found"
mkdir -p "$SUMMARY_DIR" || red "cannot create $SUMMARY_DIR"

# 1. Tree check (read-only git).
HEAD_SHA="$(git rev-parse HEAD)" || red "git rev-parse HEAD failed"
HEAD_TREE="$(git rev-parse 'HEAD^{tree}')" || red "git rev-parse HEAD tree failed"
MERGE_TREE="$(git rev-parse "${MERGE_SHA}^{tree}")" || red "merge sha ${MERGE_SHA} not found"
log "HEAD $HEAD_SHA tree $HEAD_TREE; merge $MERGE_SHA tree $MERGE_TREE"
git diff --quiet "$MERGE_SHA" HEAD -- . ':(exclude)docker/build/owner-stand-update.sh' || red "HEAD tree $HEAD_TREE differs from merge tree $MERGE_TREE outside this script: stop"
git diff --quiet HEAD -- . ':(exclude)docker/build/owner-stand-update.sh' || red "tracked files differ from HEAD; the build needs the committed tree"

export OWNER_STAND_SHA="$MERGE_SHA"
export OWNER_STAND_IMAGE="config-template-sync-jenkins:${MERGE_SHA}"
export OWNER_MAVEN_ARGS="${MAVEN_ARGS:-}"
MAVEN_NOTE="MAVEN_ARGS='${OWNER_MAVEN_ARGS}' (empty = full Dockerfile default, mvn -B clean verify)"
case "$OWNER_MAVEN_ARGS" in
  *skipTests*|*maven.test.skip*) MAVEN_NOTE="MAVEN_ARGS='${OWNER_MAVEN_ARGS}': UNIT TESTS SKIPPED in this image. Reason: MAVEN_ARGS was set by the caller in the environment" ;;
esac

# Self-check of names.
RENDERED="$(dc config)" || red "compose config failed"
printf '%s\n' "$RENDERED" | grep -q "^name: ${PROJECT}$" || red "rendered project name is not ${PROJECT}"
if printf '%s\n' "$RENDERED" | grep -q "container_name:"; then red "rendered compose sets container_name"; fi

# 2. Build.
if docker image inspect "$OWNER_STAND_IMAGE" >/dev/null 2>&1; then
  log "image $OWNER_STAND_IMAGE already exists: build skipped"
  MAVEN_NOTE="build skipped, sha-tagged image already present"
  RC=0
else
  log "building $OWNER_STAND_IMAGE ($MAVEN_NOTE), ceiling ${BUILD_CEILING_S}s; output kept in $BUILD_LOG"
  timeout "$BUILD_CEILING_S" docker compose -p "$PROJECT" "${FILES[@]}" build jenkins 2>&1 | tee "$BUILD_LOG" >&2
  RC=${PIPESTATUS[0]}
fi
if [ "$RC" -eq 124 ]; then
  FAILED_TESTS="$(failed_tests)"
  if [ -n "$FAILED_TESTS" ]; then
    {
      echo "owner stand update to $MERGE_SHA"
      echo "result: RED, running stand untouched (nothing recreated)"
      echo "unit tests failed in the full build, which exceeded ${BUILD_CEILING_S}s (build output: $BUILD_LOG):"
      printf '%s\n' "$FAILED_TESTS"
    } > "$SUMMARY"
    cat "$SUMMARY" >&2
    red "unit tests failed in the full build (named in $SUMMARY); not repeated with -DskipTests, running stand untouched"
  fi
  log "full build exceeded ${BUILD_CEILING_S}s with no failed test in its output; repeating once with MAVEN_ARGS=-DskipTests"
  export OWNER_MAVEN_ARGS="-DskipTests"
  MAVEN_NOTE="MAVEN_ARGS=-DskipTests: UNIT TESTS NOT RUN in this image. Reason: the full build exceeded the ${BUILD_CEILING_S}s ceiling; its output showed no failed test (grep of $BUILD_LOG), the rest of the suite never ran"
  dc build jenkins >&2 || red "stand build failed (skipTests retry), running stand untouched"
elif [ "$RC" -ne 0 ]; then
  red "stand build failed (exit $RC), running stand untouched"
fi

# 3. Revision label.
REV="$(docker image inspect "$OWNER_STAND_IMAGE" --format '{{index .Config.Labels "org.opencontainers.image.revision"}}' 2>/dev/null)" || red "built image $OWNER_STAND_IMAGE not found"
[ "$REV" = "$MERGE_SHA" ] || [ "$REV" = "$HEAD_SHA" ] || red "revision label is '${REV}', expected $MERGE_SHA or $HEAD_SHA"
IMAGE_ID="$(docker image inspect "$OWNER_STAND_IMAGE" --format '{{.Id}}')"
log "image $IMAGE_ID revision $REV"

# 4. Recreate only jenkins, no build, no pull, keep volumes.
OLD_ID="$(dc ps -q jenkins 2>/dev/null || true)"
log "old container id: ${OLD_ID:-none}"
dc up -d --no-deps --no-build --pull never --wait --wait-timeout "$WAIT_TIMEOUT_S" jenkins >&2 || {
  dc logs --tail 80 jenkins >&2
  red "jenkins did not reach healthy after recreate"
}
NEW_ID="$(dc ps -q jenkins)"
log "new container id: $NEW_ID"

# 5. Plugin sync (baked hpi vs the one in the jenkins_home volume).
BAKED_SUM="$(dc exec -T jenkins sha256sum /usr/share/jenkins/ref/plugins/job-config-chain.hpi 2>/dev/null | cut -d' ' -f1)"
LIVE_SUM="$(dc exec -T jenkins sh -c 'f=/var/jenkins_home/plugins/job-config-chain.jpi; [ -f "$f" ] || f=/var/jenkins_home/plugins/job-config-chain.hpi; sha256sum "$f"' 2>/dev/null | cut -d' ' -f1)"
log "baked hpi sha256 $BAKED_SUM; volume plugin sha256 ${LIVE_SUM:-none}"
PLUGIN_SYNC="in sync, no copy needed"
if [ -n "$BAKED_SUM" ] && [ "$BAKED_SUM" != "$LIVE_SUM" ]; then
  log "volume plugin differs from the baked one: copying the baked hpi into the volume, restarting jenkins only"
  dc exec -T -u root jenkins sh -c 'set -e; P=/var/jenkins_home/plugins; rm -rf "$P/job-config-chain"; rm -f "$P"/job-config-chain.jpi "$P"/job-config-chain.hpi "$P"/job-config-chain.*.disabled "$P"/job-config-chain.*.pinned "$P"/job-config-chain*.disabled "$P"/job-config-chain*.pinned; cp /usr/share/jenkins/ref/plugins/job-config-chain.hpi "$P/job-config-chain.jpi"; chown jenkins:jenkins "$P/job-config-chain.jpi"' >&2 || red "plugin copy into the volume failed"
  dc restart jenkins >&2 || red "jenkins restart failed"
  dc up -d --no-deps --no-build --pull never --wait --wait-timeout "$WAIT_TIMEOUT_S" jenkins >&2 || {
    dc logs --tail 80 jenkins >&2
    red "jenkins did not reach healthy after plugin sync"
  }
  LIVE_SUM="$(dc exec -T jenkins sh -c 'f=/var/jenkins_home/plugins/job-config-chain.jpi; [ -f "$f" ] || f=/var/jenkins_home/plugins/job-config-chain.hpi; sha256sum "$f"' 2>/dev/null | cut -d' ' -f1)"
  PLUGIN_SYNC="volume plugin replaced by the baked build and jenkins restarted"
fi

# 5b. Readiness gate (runs after every restart, and also when none happened): docker health can go healthy
# before Jenkins has finished loading plugins.
log "readiness gate: /login 200/403 and plugin job-config-chain listed, deadline ${WAIT_TIMEOUT_S}s"
plugin_entry() { # max-time; prints the flat JSON object of plugin job-config-chain, empty when not listed
  curl -s --max-time "$1" -G --data-urlencode 'tree=plugins[shortName,active,enabled,version]' "$BASE_URL/pluginManager/api/json" 2>/dev/null \
    | grep -o '{[^{}]*"shortName" *: *"job-config-chain"[^{}]*}' | head -n 1
}
GATE_DEADLINE=$((SECONDS + WAIT_TIMEOUT_S))
GATE_OK=0
while [ "$SECONDS" -lt "$GATE_DEADLINE" ]; do
  G_LOGIN="$(curl -s -o /dev/null -w '%{http_code}' --max-time 10 "$BASE_URL/login" 2>/dev/null)"
  case "$G_LOGIN" in
    200|403)
      if [ -n "$(plugin_entry 20)" ]; then
        GATE_OK=1
        break
      fi
      ;;
  esac
  sleep 2
done
if [ "$GATE_OK" -ne 1 ]; then
  dc logs --tail 80 jenkins >&2
  red "readiness gate timed out after ${WAIT_TIMEOUT_S}s (login ${G_LOGIN:-none}, plugin job-config-chain not listed)"
fi
log "readiness gate passed after ${SECONDS}s of script time"

# 6. Acceptance table.
FAILS=0
row() { # name, status, detail
  printf 'ACCEPT | %-44s | %-4s | %s\n' "$1" "$2" "$3"
  [ "$2" = "PASS" ] || FAILS=$((FAILS + 1))
}

PS_JSON="$(dc ps --format json jenkins 2>/dev/null)"
if printf '%s\n' "$PS_JSON" | grep -q '"State":"running"' && printf '%s\n' "$PS_JSON" | grep -q '"Health":"healthy"'; then
  row "service jenkins running+healthy" PASS "container $NEW_ID"
else
  row "service jenkins running+healthy" FAIL "$PS_JSON"
fi

LOGIN_CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 30 "$BASE_URL/login")"
case "$LOGIN_CODE" in
  200|403) row "GET $BASE_URL/login from host" PASS "HTTP $LOGIN_CODE" ;;
  *) row "GET $BASE_URL/login from host" FAIL "HTTP $LOGIN_CODE" ;;
esac

PLUGIN_ENTRY="$(plugin_entry 60)"
PLUGIN_VER="$(printf '%s' "$PLUGIN_ENTRY" | sed -n 's/.*"version" *: *"\([^"]*\)".*/\1/p')"
PLUGIN_ACTIVE="$(printf '%s' "$PLUGIN_ENTRY" | sed -n 's/.*"active" *: *\(true\|false\).*/\1/p')"
PLUGIN_ENABLED="$(printf '%s' "$PLUGIN_ENTRY" | sed -n 's/.*"enabled" *: *\(true\|false\).*/\1/p')"
if [ -z "$PLUGIN_ENTRY" ]; then
  row "plugin job-config-chain loaded, version" FAIL "not listed by /pluginManager/api/json?tree=plugins[shortName,active,enabled,version]"
elif [ "$PLUGIN_ACTIVE" = "true" ] && [ "$PLUGIN_ENABLED" = "true" ] && case "$PLUGIN_VER" in 999999-SNAPSHOT*) true ;; *) false ;; esac; then
  row "plugin job-config-chain loaded, version" PASS "version $PLUGIN_VER active=$PLUGIN_ACTIVE enabled=$PLUGIN_ENABLED (expected 999999-SNAPSHOT*, pom default)"
else
  row "plugin job-config-chain loaded, version" FAIL "version '$PLUGIN_VER' active=$PLUGIN_ACTIVE enabled=$PLUGIN_ENABLED entry=$PLUGIN_ENTRY (expected active+enabled, 999999-SNAPSHOT*)"
fi

if [ -n "$BAKED_SUM" ] && [ "$BAKED_SUM" = "$LIVE_SUM" ]; then
  row "plugin in volume equals the image's built hpi" PASS "sha256 $BAKED_SUM; $PLUGIN_SYNC"
else
  row "plugin in volume equals the image's built hpi" FAIL "baked ${BAKED_SUM:-none} volume ${LIVE_SUM:-none}"
fi

CC_CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 30 "$BASE_URL/manage/configChains/")"
case "$CC_CODE" in
  200|403) row "GET $BASE_URL/manage/configChains/" PASS "HTTP $CC_CODE" ;;
  *) row "GET $BASE_URL/manage/configChains/" FAIL "HTTP $CC_CODE" ;;
esac

PORT_28080="$(docker inspect "$NEW_ID" --format '{{with index .NetworkSettings.Ports "8080/tcp"}}{{(index . 0).HostIp}}:{{(index . 0).HostPort}}{{end}}' 2>/dev/null)"
PORT_58000="$(docker inspect "$NEW_ID" --format '{{with index .NetworkSettings.Ports "50000/tcp"}}{{(index . 0).HostIp}}:{{(index . 0).HostPort}}{{end}}' 2>/dev/null)"
if [ "$PORT_28080" = "127.0.0.1:28080" ] && [ "$PORT_58000" = "127.0.0.1:58000" ]; then
  row "published ports bound to 127.0.0.1 only" PASS "8080->$PORT_28080; 50000->$PORT_58000"
else
  row "published ports bound to 127.0.0.1 only" FAIL "8080->'${PORT_28080}' 50000->'${PORT_58000}' (expected 127.0.0.1:28080 and 127.0.0.1:58000 only)"
fi

RUN_IMAGE_ID="$(docker inspect "$NEW_ID" --format '{{.Image}}' 2>/dev/null)"
RUN_REV="$(docker image inspect "$RUN_IMAGE_ID" --format '{{index .Config.Labels "org.opencontainers.image.revision"}}' 2>/dev/null)"
if { [ "$RUN_REV" = "$MERGE_SHA" ] || [ "$RUN_REV" = "$HEAD_SHA" ]; } && [ "$RUN_IMAGE_ID" = "$IMAGE_ID" ]; then
  row "stand image revision label = merge/tree sha" PASS "label $RUN_REV; merge $MERGE_SHA; tree-equal dev $HEAD_SHA; image $RUN_IMAGE_ID"
else
  row "stand image revision label = merge/tree sha" FAIL "label '${RUN_REV}' image $RUN_IMAGE_ID expected $MERGE_SHA or $HEAD_SHA / $IMAGE_ID"
fi

{
  echo "owner stand update to $MERGE_SHA"
  echo "maven: $MAVEN_NOTE"
  echo "container: ${OLD_ID:-none} -> $NEW_ID"
  echo "failed acceptance rows: $FAILS"
} > "$SUMMARY"
cat "$SUMMARY"

if [ "$FAILS" -eq 0 ]; then
  echo "stand check: green jenkins $MERGE_SHA image $IMAGE_ID"
  exit 0
fi
echo "stand check: RED ($FAILS failed rows)"
exit 1
