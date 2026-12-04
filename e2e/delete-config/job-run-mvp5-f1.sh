#!/usr/bin/env bash
# Fleet job entry for the MVP 5 phase 3 exit run (F1 live verification, UI-47 to UI-52).
# Runs part a (snapshot, plugin build, Jenkins start, delete-config spec) and then part f1
# (the F1 specs tagged @current) only when part a exits 0. Each part is run by job-run-mvp2.sh,
# which owns the stack and the compose project config-template-sync-test.
# Usage: job-run-mvp5-f1.sh
set -uo pipefail

log() { echo "$(date -u +%H:%M:%SZ) ==> $*"; }

log "mvp5 phase 3 exit run: part a first"
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/job-run-mvp2.sh" a
rc_a=$?
log "part a finished, exit ${rc_a}"
if [ "${rc_a}" -ne 0 ]; then
  log "part a red: part f1 not started"
  exit "${rc_a}"
fi

log "part a green: part f1"
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/job-run-mvp2.sh" f1
rc_f1=$?
log "part f1 finished, exit ${rc_f1}"
exit "${rc_f1}"
