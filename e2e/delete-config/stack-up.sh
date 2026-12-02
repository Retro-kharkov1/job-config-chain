#!/usr/bin/env bash
# Builds the plugin from a snapshot of the working tree and starts Jenkins in compose project
# config-template-sync-test (never the owner stand project config-template-sync).
set -euo pipefail

SNAP="C:/Users/retro/AppData/Local/Temp/claude/c746909b08787762/130f66e8-c5ad-438a-938e-2bef00aab66d/scratchpad/cts-snapshot"
LIVE="C:/Repos/Retro-kharkov1/config-template-sync"
PROJECT="config-template-sync-test"

# Snapshot copy once at job start; the live tree (edited by another agent) is only read.
# robocopy exit codes 0-7 are success.
set +e
robocopy.exe "${LIVE}" "${SNAP}" /MIR /XD .git target .m2 /NFL /NDL /NJH /NJS /NP > /dev/null
rc=$?
set -e
if [ "${rc}" -ge 8 ]; then
  echo "snapshot copy failed, robocopy exit ${rc}"
  exit 1
fi

COMPOSE=(docker compose -p "${PROJECT}" -f "${SNAP}/docker-compose.yml" -f "${SNAP}/docker-compose.override.yml" -f "${LIVE}/e2e/delete-config/compose.e2e.yml")

echo "==> self-check: rendered project name and container names"
"${COMPOSE[@]}" config | grep -nE "^name:|container_name:" || true

echo "==> build plugin (mvn package -DskipTests, compose builder service)"
"${COMPOSE[@]}" --profile build run --rm builder
ls -l "${SNAP}/target/job-config-chain.hpi"

echo "==> build and start jenkins"
"${COMPOSE[@]}" build jenkins
"${COMPOSE[@]}" up -d jenkins

echo "==> project containers"
docker ps --filter "label=com.docker.compose.project=${PROJECT}" --format "{{.Names}} {{.Status}} {{.Ports}}"
echo "STACK_UP_DONE"
