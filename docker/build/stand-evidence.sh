#!/usr/bin/env bash
# Stand-evidence job of the MVP declaration (rule product-compose-current-and-run,
# workflows/delivery-phases.md; method docker-patterns.md -> Start check before a declaration).
# Run with the repository root as the working directory.
#
# 1. Dev tip: the commit HEAD (git rev-parse HEAD, read-only); the working tree must equal it
#    (no tracked change), so the build reads the committed tree (rule build-gate-from-committed-tree).
# 2. Build: every image of the owner stand's compose (docker-compose.yml, base file only) under
#    compose project config-template-sync-test, with the overlay docker/build/compose.stand-evidence.yml,
#    which passes MAVEN_ARGS=-DskipTests (a build gate, not a test run; the suite ran in the close window).
#    The builder-cache prune is not run (no label filter).
# 3. Start: the service in the test project through `docker compose up -d --wait` (compose healthcheck),
#    no published port, the test project's own jenkins_home volume.
# 4. Health: `docker compose ps --format json` reports the service running and healthy.
# 5. Teardown: `docker compose rm -sf <service>` with the literal service name, then the volume by literal name.
#
# Never touches compose project config-template-sync (the owner stand). Docker Desktop only, no WSL.
# Prints exactly two evidence lines to stdout on green; diagnostics go to stderr.
set -uo pipefail

SERVICES_LINE="jenkins"
WAIT_TIMEOUT_S=900

EVID_DIR="artifacts/stand-evidence"
SUMMARY="artifacts/stand-evidence/summary.txt"

log() { echo "[stand-evidence] $*" >&2; }
# Builder-cache prune is skipped: no label filter is documented for `docker builder prune`, and an unfiltered prune
# would reach other spaces' cache (rule containers-only-via-compose-named-by-space; container ownership).
log "builder prune: not run (no label filter)"
PHASE="build"
red() { log "RED: $*"; echo "stand ${PHASE}: FAILED ${SHORT:-unknown} $*"; exit 1; }

cleanup() {
  if docker compose -p config-template-sync-test -f docker-compose.yml -f docker/build/compose.stand-evidence.yml rm -sf jenkins >&2; then
    log "removed throwaway service jenkins"
  else
    log "throwaway service jenkins not removed"
  fi
  if docker volume rm config-template-sync-test_jenkins_home >/dev/null 2>&1; then
    log "removed volume config-template-sync-test_jenkins_home"
  else
    log "volume config-template-sync-test_jenkins_home not present"
  fi
}

[ -f docker-compose.yml ] || red "run from the repository root: docker-compose.yml not found"

SHA="$(git rev-parse HEAD)" || red "git rev-parse HEAD failed"
[ -n "$SHA" ] || red "empty dev tip sha"
SHORT="${SHA:0:7}"
EXPECT="${1:-}"
if [ -n "$EXPECT" ] && [ "$SHORT" != "$EXPECT" ]; then
  red "HEAD is $SHORT, the brief names dev tip $EXPECT"
fi
log "dev tip $SHA ($SHORT)"
git diff --quiet HEAD -- || red "tracked files differ from the dev tip $SHA; the build gate needs the committed tree"

# Preflight (2): the sources the build needs exist at the dev tip.
for f in docker-compose.yml docker/test-jenkins/Dockerfile docker/test-jenkins/plugins.txt pom.xml src docker/build/compose.stand-evidence.yml; do
  [ -e "$f" ] || red "missing at dev tip $SHA: $f"
done

mkdir -p "$EVID_DIR" || red "cannot create $EVID_DIR"

export STAND_EVIDENCE_SHA="$SHA"
export STAND_EVIDENCE_IMAGE="config-template-sync-test-stand-evidence:${SHA}"

./docker/build/ensure-test-resources.sh >&2 || red "ensure-test-resources.sh failed"

# Self-check: rendered project name and container names (rule containers-only-via-compose-named-by-space).
RENDERED="$(docker compose -p config-template-sync-test -f docker-compose.yml -f docker/build/compose.stand-evidence.yml config)" || red "compose config failed"
printf '%s\n' "$RENDERED" | grep -q "^name: config-template-sync-test$" || red "rendered project name is not config-template-sync-test"
if printf '%s\n' "$RENDERED" | grep -qE "container_name:|^name: config-template-sync$"; then
  red "rendered compose names a container or the owner stand project"
fi
if printf '%s\n' "$RENDERED" | grep -q "published:"; then
  red "rendered compose publishes a port"
fi

trap cleanup EXIT

# A leftover volume of an earlier run would carry stale state; remove it (the name is the test project's own).
docker volume rm config-template-sync-test_jenkins_home >/dev/null 2>&1 || true

# Build (the build gate; the image build of the Dockerfile runs its own Maven build).
log "building stand images from $SHA"
docker compose -p config-template-sync-test -f docker-compose.yml -f docker/build/compose.stand-evidence.yml build jenkins >&2 || red "stand build failed, see the log above"

# Preflight (1): the revision label of the built image equals the dev tip.
REV="$(docker image inspect "$STAND_EVIDENCE_IMAGE" --format '{{index .Config.Labels "org.opencontainers.image.revision"}}' 2>/dev/null)" || red "built image $STAND_EVIDENCE_IMAGE not found"
[ "$REV" = "$SHA" ] || red "revision label is '${REV}', expected $SHA"

# Start: the service waits for its compose healthcheck.
PHASE="start"
docker compose -p config-template-sync-test -f docker-compose.yml -f docker/build/compose.stand-evidence.yml up -d --no-deps --no-build --wait --wait-timeout "$WAIT_TIMEOUT_S" jenkins >&2 || {
  docker compose -p config-template-sync-test -f docker-compose.yml -f docker/build/compose.stand-evidence.yml logs --tail 80 jenkins >&2
  red "jenkins did not reach green"
}

PS_JSON="$(docker compose -p config-template-sync-test -f docker-compose.yml -f docker/build/compose.stand-evidence.yml ps --format json jenkins)" || red "compose ps failed"
printf '%s\n' "$PS_JSON" | grep -q '"State":"running"' || red "jenkins is not running: $PS_JSON"
printf '%s\n' "$PS_JSON" | grep -q '"Health":"healthy"' || red "jenkins is not healthy: $PS_JSON"
log "jenkins running and healthy"

BUILD_LINE="stand build: ok ${SHORT} ${STAND_EVIDENCE_IMAGE}"
START_LINE="stand start: green ${SHORT} ${SERVICES_LINE}"
printf '%s\n%s\n' "$BUILD_LINE" "$START_LINE" > "$SUMMARY"
echo "$BUILD_LINE"
echo "$START_LINE"
exit 0
