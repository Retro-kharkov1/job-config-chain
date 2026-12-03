#!/usr/bin/env bash
# Fleet job entry for the delete-config check: brings up the Jenkins of compose project
# config-template-sync-test (stack-up.sh), then runs the Playwright spec in its e2e service (run-e2e.sh).
# The job wrapper removes the containers this job started at exit; nothing here touches other containers.
set -euo pipefail

bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/stack-up.sh"
bash "C:/Repos/Retro-kharkov1/config-template-sync/e2e/delete-config/run-e2e.sh"
