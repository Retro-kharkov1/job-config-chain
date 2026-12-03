#!/usr/bin/env bash
# Builds the plugin from a snapshot of the working tree and starts Jenkins in compose project
# config-template-sync-test (never the owner stand project config-template-sync).
# STACK_REUSE=1: the snapshot, the plugin and the jenkins image of an earlier job are reused; only a missing
# jenkins container is started again (no copy, no build).
set -euo pipefail

LIVE="C:/Repos/Retro-kharkov1/config-template-sync"
# Under artifacts/ (git-ignored): a temp folder can be cleared by a reboot or cleanup, which would break the run.
SNAP="${LIVE}/artifacts/e2e-snapshot"
PROJECT="config-template-sync-test"
RUN_LOG_DIR="${LIVE}/artifacts/e2e-run-mvp2"

log() { echo "$(date -u +%H:%M:%SZ) ==> $*"; }

COMPOSE=(docker compose -p "${PROJECT}" -f "${SNAP}/docker-compose.yml" -f "${SNAP}/docker-compose.override.yml" -f "${LIVE}/e2e/delete-config/compose.e2e.yml")

if [ "${STACK_REUSE:-0}" = "1" ]; then
  log "stack-up: reuse mode, checking snapshot plugin and jenkins container"
  ls -l "${SNAP}/target/job-config-chain.hpi"
  if docker ps --filter "label=com.docker.compose.project=${PROJECT}" --filter "name=jenkins" --format "{{.Names}}" | grep -q .; then
    log "stack-up: jenkins already running, nothing to start"
  else
    log "stack-up: starting jenkins from the existing image (no build)"
    "${COMPOSE[@]}" up -d --no-deps jenkins
  fi
  echo "STACK_UP_DONE"
  exit 0
fi

mkdir -p "${RUN_LOG_DIR}"

# Snapshot copy once at job start; the live tree (edited by another agent) is only read.
# robocopy exit codes 0-7 are success. The snapshot sits inside the live tree, so the folder named artifacts is
# excluded BY NAME: robocopy does not match a forward-slash full path in /XD, which made the earlier copy recurse
# into its own destination (artifacts/e2e-snapshot/artifacts/e2e-snapshot/...) until the job hit its hold limit.
log "snapshot: robocopy ${LIVE} -> ${SNAP} (excluding .git target .m2 node_modules artifacts)"
set +e
MSYS2_ARG_CONV_EXCL="*" robocopy.exe "${LIVE}" "${SNAP}" /MIR /MT:8 /XD .git target .m2 node_modules artifacts /NFL /NDL /NJH /NP /LOG:"${RUN_LOG_DIR}/robocopy.log" > /dev/null
rc=$?
set -e
tail -n 12 "${RUN_LOG_DIR}/robocopy.log" || true
if [ "${rc}" -ge 8 ]; then
  echo "snapshot copy failed, robocopy exit ${rc}"
  exit 1
fi
if [ -e "${SNAP}/artifacts" ]; then
  echo "snapshot guard: ${SNAP}/artifacts exists, the copy recursed into itself"
  exit 1
fi
log "snapshot: done ($(du -sh "${SNAP}" | cut -f1))"

# Network and maven_repo volume are external in the compose files: create them only when missing. This
# never recreates or removes them, so this run cannot pull the network out from under a running service
# of the same project (the verify job of the same project, for example).
log "ensure external network and maven_repo volume"
bash "C:/Repos/Retro-kharkov1/config-template-sync/docker/build/ensure-test-resources.sh"

log "self-check: rendered project name and container names"
"${COMPOSE[@]}" config | grep -nE "^name:|container_name:" || true

log "build plugin (mvn package -DskipTests, compose builder service)"
"${COMPOSE[@]}" --profile build run --rm --no-deps builder
ls -l "${SNAP}/target/job-config-chain.hpi"

log "build jenkins image (plain progress)"
"${COMPOSE[@]}" build --progress=plain jenkins
log "start jenkins (no dependencies, no network or volume recreate)"
"${COMPOSE[@]}" up -d --no-deps jenkins

log "project containers"
docker ps --filter "label=com.docker.compose.project=${PROJECT}" --format "{{.Names}} {{.Status}} {{.Ports}}"
echo "STACK_UP_DONE"
