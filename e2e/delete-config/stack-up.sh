#!/usr/bin/env bash
# Builds the plugin from a snapshot of the working tree and starts Jenkins in compose project
# config-template-sync-test (never the owner stand project config-template-sync).
set -euo pipefail

LIVE="C:/Repos/Retro-kharkov1/config-template-sync"
# Under artifacts/ (git-ignored): a temp folder can be cleared by a reboot or cleanup, which would break the run.
SNAP="${LIVE}/artifacts/e2e-snapshot"
PROJECT="config-template-sync-test"

# Snapshot copy once at job start; the live tree (edited by another agent) is only read.
# robocopy exit codes 0-7 are success. The snapshot sits inside the live tree, so its own folder is excluded
# from the copy source; otherwise each run would copy the previous snapshot into itself.
set +e
robocopy.exe "${LIVE}" "${SNAP}" /MIR /XD .git target .m2 "${LIVE}/artifacts" /NFL /NDL /NJH /NJS /NP > /dev/null
rc=$?
set -e
if [ "${rc}" -ge 8 ]; then
  echo "snapshot copy failed, robocopy exit ${rc}"
  exit 1
fi

COMPOSE=(docker compose -p "${PROJECT}" -f "${SNAP}/docker-compose.yml" -f "${SNAP}/docker-compose.override.yml" -f "${LIVE}/e2e/delete-config/compose.e2e.yml")

# Network and maven_repo volume are external in the compose files: create them only when missing. This
# never recreates or removes them, so this run cannot pull the network out from under a running service
# of the same project (the verify job of the same project, for example).
bash "C:/Repos/Retro-kharkov1/config-template-sync/docker/build/ensure-test-resources.sh"

echo "==> self-check: rendered project name and container names"
"${COMPOSE[@]}" config | grep -nE "^name:|container_name:" || true

echo "==> build plugin (mvn package -DskipTests, compose builder service)"
"${COMPOSE[@]}" --profile build run --rm --no-deps builder
ls -l "${SNAP}/target/job-config-chain.hpi"

echo "==> build and start jenkins (no dependencies, no network or volume recreate)"
"${COMPOSE[@]}" build jenkins
"${COMPOSE[@]}" up -d --no-deps jenkins

echo "==> project containers"
docker ps --filter "label=com.docker.compose.project=${PROJECT}" --format "{{.Names}} {{.Status}} {{.Ports}}"
echo "STACK_UP_DONE"
