#!/usr/bin/env bash
# Fleet job entry for the MVP 2 close-window browser batch (BUG-31, BUG-32, BUG-33, UI-41), run in three jobs so each
# stays well under 20 minutes. Usage: job-run-mvp2.sh <part>
#   a  snapshot, plugin build, jenkins image and start (stack-up.sh), then delete-config.spec.ts
#   b  reuse the stack of part a, then ui-close-window.spec.ts, describe "common Config Set page"
#   c  reuse the stack of part a, then ui-close-window.spec.ts, describes "env page", "job page", "root list and Jenkins shell"
#   f1 reuse the stack of part a, then the MVP 5 F1 specs (UI-47 to UI-52): f1-activation, f1-compare, f1-diff-mode,
#      f1-layout, f1-validation, f1-monaco-theme, tests tagged @current. The reused snapshot must be built from the sha under test.
#   readme reuse the stack of part a, then delete-config.spec.ts with GUIDE_SHOTS=1: rewrites the tracked docs/user-guide
#      images that this spec produces (MVP 5 phase 4, UI-53)
# Run output goes to artifacts/e2e-run-mvp2/<part> (git-ignored). Every stage prints a timestamped line.
# The job wrapper removes the containers its job started at exit; parts b and c start jenkins again from the image
# that part a built when it is not running (STACK_REUSE=1), so they work either way.
set -euo pipefail

PART="${1:?usage: job-run-mvp2.sh a|b|c|b33|f1}"
LIVE="C:/Repos/Retro-kharkov1/config-template-sync"
DIR="${LIVE}/e2e/delete-config"
log() { echo "$(date -u +%H:%M:%SZ) ==> $*"; }

case "${PART}" in
  a) export E2E_SPEC="delete-config.spec.ts" ;;
  b) export E2E_SPEC="ui-close-window.spec.ts -g 'common Config Set page'"; export STACK_REUSE=1 ;;
  b33) export E2E_SPEC="ui-close-window.spec.ts -g 'BUG-02 @current'"; export STACK_REUSE=1 ;;
  c) export E2E_SPEC="ui-close-window.spec.ts -g 'env page|job page|root list and Jenkins shell'"; export STACK_REUSE=1 ;;
  f1) export E2E_SPEC="f1-activation.spec.ts f1-compare.spec.ts f1-diff-mode.spec.ts f1-layout.spec.ts f1-validation.spec.ts f1-monaco-theme.spec.ts --grep @current"; export STACK_REUSE=1 ;;
  readme) export E2E_SPEC="delete-config.spec.ts"; export STACK_REUSE=1; export GUIDE_SHOTS=1 ;;
  *) echo "unknown part ${PART}"; exit 2 ;;
esac
export E2E_EVIDENCE_DIR="${LIVE}/artifacts/e2e-run-mvp2/${PART}"

log "part ${PART}: start"
if [ "${PART}" = "a" ]; then
  log "BUG-31 check: .gitignore lines naming artifacts"
  grep -nE "^/?artifacts/?" "${LIVE}/.gitignore"
  log "BUG-31 check: run output folder (inside the git-ignored artifacts/): ${LIVE}/artifacts/e2e-run-mvp2"
  log "BUG-32 check: snapshot path used by stack-up.sh and run-e2e.sh"
  grep -n "^SNAP=" "${DIR}/stack-up.sh" "${DIR}/run-e2e.sh"
fi

log "part ${PART}: stack-up"
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/stack-up.sh"
log "part ${PART}: stack-up finished, running playwright"
set +e
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/run-e2e.sh"
rc=$?
set -e
log "part ${PART}: playwright finished, exit ${rc}"

log "BUG-31 check: files the run wrote under artifacts/e2e-run-mvp2/${PART}"
ls -l "${E2E_EVIDENCE_DIR}"
if [ "${PART}" = "a" ]; then
  log "BUG-32 check: snapshot built from"
  ls -ld "${LIVE}/artifacts/e2e-snapshot"
fi
exit "${rc}"
