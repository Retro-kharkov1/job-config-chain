#!/usr/bin/env bash
# Stand-evidence job of the MVP declaration (rule product-compose-current-and-run,
# workflows/delivery-phases.md; method docker-patterns.md -> Start check before a declaration).
#
# 1. Dev tip: the commit HEAD (git rev-parse HEAD, read-only), exported with git archive into a
#    snapshot folder under artifacts/stand-evidence (rule build-gate-from-committed-tree).
# 2. Build: every image of the owner stand's compose (docker-compose.yml, base file only) under
#    compose project config-template-sync-test, with the overlay docker/build/compose.stand-evidence.yml,
#    which passes MAVEN_ARGS=-DskipTests (a build gate, not a test run; the suite ran in the close window).
#    The builder-cache prune is not run (no label filter).
# 3. Start: each service in a throwaway container of that same project, unique name, no published port,
#    a run-unique volume.
# 4. Health: the Jenkins login page answers HTTP 200 or 403 from inside the container, and the container is
#    running with restart count 0.
# 5. Teardown: only the containers and the volume this run created, removed by exact name.
#
# Never touches compose project config-template-sync (the owner stand). Docker Desktop only, no WSL.
# Prints exactly two evidence lines to stdout on green; diagnostics go to stderr.
set -uo pipefail

REPO="C:/Repos/Retro-kharkov1/config-template-sync"
PROJECT="config-template-sync-test"
SERVICES=(jenkins)
READY_TIMEOUT_S=900
POLL_S=10

RUN_ID="$(date +%Y%m%d%H%M%S)-$$"
EVID_DIR="${REPO}/artifacts/stand-evidence"
SUMMARY="${EVID_DIR}/summary.txt"
CONTAINERS=()
VOLUME=""
SNAP=""

log() { echo "[stand-evidence] $*" >&2; }
# Builder-cache prune is skipped: no label filter is documented for `docker builder prune`, and an unfiltered prune
# would reach other spaces' cache (rule containers-only-via-compose-named-by-space; container ownership).
log "builder prune: not run (no label filter)"
red() { log "RED: $*"; exit 1; }

cleanup() {
  local c
  for c in ${CONTAINERS[@]+"${CONTAINERS[@]}"}; do
    if docker rm -f "$c" >/dev/null 2>&1; then log "removed throwaway $c"; else log "throwaway $c not present"; fi
  done
  if [ -n "$VOLUME" ]; then
    if docker volume rm "$VOLUME" >/dev/null 2>&1; then log "removed volume $VOLUME"; else log "volume $VOLUME not present"; fi
  fi
  if [ -n "$SNAP" ] && [ -d "$SNAP" ]; then rm -rf "${SNAP:?}"; log "removed snapshot $SNAP"; fi
}
trap cleanup EXIT

wait_ready() {
  local name="$1" waited=0 state restarts code=""
  while [ "$waited" -lt "$READY_TIMEOUT_S" ]; do
    read -r state restarts <<< "$(docker inspect -f '{{.State.Status}} {{.RestartCount}}' "$name" 2>/dev/null)"
    if [ "${state:-}" != "running" ] || [ "${restarts:-x}" != "0" ]; then
      log "$name state=${state:-none} restarts=${restarts:-none}"
      docker logs --tail 80 "$name" >&2 2>&1
      return 1
    fi
    code="$(docker exec "$name" sh -c 'curl -s -o /dev/null -w "%{http_code}" http://localhost:8080/login' 2>/dev/null || true)"
    if [ "$code" = "200" ] || [ "$code" = "403" ]; then
      log "$name login page HTTP $code"
      return 0
    fi
    sleep "$POLL_S"
    waited=$((waited + POLL_S))
  done
  log "$name not ready after ${READY_TIMEOUT_S}s, last HTTP ${code:-none}"
  docker logs --tail 80 "$name" >&2 2>&1
  return 1
}

cd "$REPO" || red "repo folder missing: $REPO"
SHA="$(git rev-parse HEAD)" || red "git rev-parse HEAD failed"
[ -n "$SHA" ] || red "empty dev tip sha"
log "dev tip $SHA"

mkdir -p "$EVID_DIR" || red "cannot create $EVID_DIR"
SNAP="${EVID_DIR}/src-${RUN_ID}"
mkdir -p "$SNAP" || red "cannot create snapshot $SNAP"
git archive "$SHA" | tar -x -C "$SNAP" || red "git archive of $SHA failed"

# Preflight (2): the sources the build needs exist at the dev tip.
for f in docker-compose.yml docker/test-jenkins/Dockerfile docker/test-jenkins/plugins.txt pom.xml src docker/build/compose.stand-evidence.yml; do
  [ -e "$SNAP/$f" ] || red "missing at dev tip $SHA: $f"
done

VOLUME="${PROJECT}_stand-evidence-${RUN_ID}"
export STAND_EVIDENCE_SHA="$SHA"
export STAND_EVIDENCE_IMAGE="${PROJECT}-stand-evidence:${SHA}"
export STAND_EVIDENCE_VOLUME="$VOLUME"
COMPOSE=(docker compose -p "$PROJECT" -f "$SNAP/docker-compose.yml" -f "$SNAP/docker/build/compose.stand-evidence.yml")

bash "$REPO/docker/build/ensure-test-resources.sh" >&2 || red "ensure-test-resources.sh failed"

# Self-check: rendered project name and container names (rule containers-only-via-compose-named-by-space).
RENDERED="$("${COMPOSE[@]}" config)" || red "compose config failed"
printf '%s\n' "$RENDERED" | grep -q "^name: ${PROJECT}$" || red "rendered project name is not ${PROJECT}"
if printf '%s\n' "$RENDERED" | grep -qE "container_name:|^name: config-template-sync$"; then
  red "rendered compose names a container or the owner stand project"
fi

# Build (the build gate; the image build of the Dockerfile runs its own Maven build).
log "building stand images from $SHA"
"${COMPOSE[@]}" build "${SERVICES[@]}" >&2 || red "stand build failed, see the log above"

# Preflight (1): the revision label of the built image equals the dev tip.
REV="$(docker image inspect "$STAND_EVIDENCE_IMAGE" --format '{{index .Config.Labels "org.opencontainers.image.revision"}}' 2>/dev/null)" || red "built image $STAND_EVIDENCE_IMAGE not found"
[ "$REV" = "$SHA" ] || red "revision label is '${REV}', expected $SHA"

# Start: each service in its own throwaway container, no published port, its own volume.
for svc in "${SERVICES[@]}"; do
  name="${PROJECT}-stand-check-${svc}-${RUN_ID}"
  CONTAINERS+=("$name")
  "${COMPOSE[@]}" run -d --no-deps --name "$name" "$svc" >&2 || red "start of $svc failed"
  MOUNTS="$(docker inspect -f '{{range .Mounts}}{{.Name}} {{end}}' "$name" 2>/dev/null)"
  case " $MOUNTS " in
    *" $VOLUME "*) ;;
    *) red "$name does not mount its throwaway volume $VOLUME" ;;
  esac
  wait_ready "$name" || red "$svc did not reach green"
done

BUILD_LINE="stand build: ok ${SHA} ${STAND_EVIDENCE_IMAGE}"
START_LINE="stand start: green ${SHA} ${SERVICES[*]}"
mkdir -p "$EVID_DIR"
printf '%s\n%s\n' "$BUILD_LINE" "$START_LINE" > "$SUMMARY"
echo "$BUILD_LINE"
echo "$START_LINE"
exit 0
