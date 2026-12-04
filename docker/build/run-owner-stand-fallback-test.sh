#!/usr/bin/env bash
# Job launcher (host side, fleet job, heavy_docker). Run with the repository root as the working directory.
# 1. Writes the pre-fix script (commit d13e6ef) to artifacts/ with read-only `git show`.
# 2. Runs the stub test in a Linux container of compose project config-template-sync-test (service
#    owner-stand-test in docker/build/docker-compose.build.yml). The stand project config-template-sync is never touched.
set -euo pipefail

OLD_DIR="artifacts/owner-stand-update"
OLD_FILE="$OLD_DIR/pre-fix-d13e6ef.sh"
mkdir -p "$OLD_DIR"
git show "d13e6ef:docker/build/owner-stand-update.sh" > "$OLD_FILE"

bash docker/build/ensure-test-resources.sh

docker compose -p config-template-sync-test -f docker/build/docker-compose.build.yml --profile build \
  run --rm owner-stand-test
