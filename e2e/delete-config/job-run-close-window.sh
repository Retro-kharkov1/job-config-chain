#!/usr/bin/env bash
# Fleet job entry for the MVP 1 close-window browser checks: brings up the Jenkins of compose project
# config-template-sync-test (stack-up.sh), then runs ui-close-window.spec.ts and delete-config.spec.ts in the
# e2e service of that project (run-e2e.sh). Evidence goes to the close-window evidence folder.
# The job wrapper removes the containers this job started at exit; nothing here touches other containers.
set -euo pipefail

export E2E_SPEC="delete-config.spec.ts ui-close-window.spec.ts"
export E2E_EVIDENCE_DIR="C:/Repos/.space-knowledge/spaces/config-template-sync/docs/development/evidence/close-window-2026-12-03"

bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/stack-up.sh"
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/run-e2e.sh"
