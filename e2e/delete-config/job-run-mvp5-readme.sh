#!/usr/bin/env bash
# Fleet job entry for MVP 5 phase 4 (UI-53): regenerate the tracked guide screenshots with Config Chain names.
# Runs part a (snapshot, plugin build, Jenkins start, delete-config spec; guide shots stay in the git-ignored
# evidence folder) and then part readme (same spec with GUIDE_SHOTS=1, which overwrites the tracked images in
# docs/user-guide) only when part a exits 0. Each part is run by job-run-mvp2.sh, which owns the stack and the
# compose project config-template-sync-test.
# Usage: job-run-mvp5-readme.sh
set -uo pipefail

log() { echo "$(date -u +%H:%M:%SZ) ==> $*"; }

log "mvp5 phase 4 readme shots: part a first"
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/job-run-mvp2.sh" a
rc_a=$?
log "part a finished, exit ${rc_a}"
if [ "${rc_a}" -ne 0 ]; then
  log "part a red: part readme not started"
  exit "${rc_a}"
fi

log "part a green: part readme"
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/job-run-mvp2.sh" readme
rc_r=$?
log "part readme finished, exit ${rc_r}"
exit "${rc_r}"
