#!/usr/bin/env bash
# Fleet job entry for the MVP 2 close-window browser batch (BUG-31, BUG-32, BUG-33, UI-41): brings up the Jenkins of
# compose project config-template-sync-test (stack-up.sh), then runs every spec of e2e/delete-config in the e2e service
# of that project (run-e2e.sh). Run output goes to artifacts/e2e-run-mvp2 (git-ignored).
# The job wrapper removes the containers this job started at exit; nothing here touches other containers.
set -euo pipefail

echo "==> BUG-31 check: .gitignore lines naming artifacts"
grep -nE "^/?artifacts/?" "C:/Repos/Retro-kharkov1/config-template-sync/.gitignore"
echo "==> BUG-31 check: run output folder (inside the git-ignored artifacts/): C:/Repos/Retro-kharkov1/config-template-sync/artifacts/e2e-run-mvp2"

echo "==> BUG-32 check: snapshot path used by stack-up.sh and run-e2e.sh"
grep -n "^SNAP=" "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/stack-up.sh" "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/run-e2e.sh"

# All specs of the folder (delete-config.spec.ts and ui-close-window.spec.ts, which holds BUG-02/BUG-33): E2E_SPEC empty.
export E2E_SPEC=""
export E2E_EVIDENCE_DIR="C:/Repos/Retro-kharkov1/config-template-sync/artifacts/e2e-run-mvp2"

bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/stack-up.sh"
set +e
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/run-e2e.sh"
rc=$?
set -e

echo "==> BUG-31 check: files the run wrote under artifacts/e2e-run-mvp2"
ls -l "C:/Repos/Retro-kharkov1/config-template-sync/artifacts/e2e-run-mvp2"
echo "==> BUG-32 check: snapshot built from"
ls -ld "C:/Repos/Retro-kharkov1/config-template-sync/artifacts/e2e-snapshot"
exit "${rc}"
