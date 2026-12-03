#!/usr/bin/env bash
# Runs the delete-config Playwright spec in the `e2e` service of compose project config-template-sync-test,
# against the Jenkins started by stack-up.sh. Uses the same snapshot and overlay files.
set -euo pipefail

LIVE="C:/Repos/Retro-kharkov1/config-template-sync"
# Same snapshot as stack-up.sh, under artifacts/ (git-ignored).
SNAP="${LIVE}/artifacts/e2e-snapshot"
PROJECT="config-template-sync-test"
# E2E_EVIDENCE_DIR and E2E_SPEC are read by compose.e2e.yml; unset values keep the delete-config defaults.
EVIDENCE="${E2E_EVIDENCE_DIR:-C:/Repos/.space-knowledge/spaces/config-template-sync/docs/development/evidence/delete-config-2026-12-02}"

mkdir -p "${EVIDENCE}"

COMPOSE=(docker compose -p "${PROJECT}" -f "${SNAP}/docker-compose.yml" -f "${SNAP}/docker-compose.override.yml" -f "${LIVE}/e2e/delete-config/compose.e2e.yml")

echo "$(date -u +%H:%M:%SZ) ==> e2e: playwright start (E2E_SPEC='${E2E_SPEC:-}', evidence ${EVIDENCE})"
set +e
"${COMPOSE[@]}" --profile e2e run --rm e2e
rc=$?
set -e

echo "==> e2e exit code ${rc}"
echo "==> project containers after run"
docker ps -a --filter "label=com.docker.compose.project=${PROJECT}" --format "{{.Names}} {{.Status}}"
exit "${rc}"
