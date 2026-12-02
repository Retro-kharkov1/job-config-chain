#!/usr/bin/env bash
# Ensures the project-level resources of compose project config-template-sync-test exist before any
# compose command of that project runs. The compose files declare the default network and the
# maven_repo volume as external: true, so compose never creates, recreates or removes them. This script
# is their only creator, through docker/build/compose.test-resources.yml: it creates a resource only when
# inspect finds it missing, labelled with the space, and never removes, recreates or prunes anything
# (no down, no prune; the one service container it makes is removed by compose rm, never the resource).
set -euo pipefail

PROJECT="config-template-sync-test"
RESOURCES="C:/Repos/Retro-kharkov1/config-template-sync/docker/build/compose.test-resources.yml"
VOLUME="${PROJECT}_maven_repo"
NETWORK="${PROJECT}_default"

if docker volume inspect "${VOLUME}" > /dev/null 2>&1; then
  echo "volume ${VOLUME} present, left as is"
else
  docker compose -p "${PROJECT}" -f "${RESOURCES}" --profile vol up --no-start test-vol
  docker compose -p "${PROJECT}" -f "${RESOURCES}" --profile vol rm -f test-vol
  echo "volume ${VOLUME} created"
fi

if docker network inspect "${NETWORK}" > /dev/null 2>&1; then
  echo "network ${NETWORK} present, left as is"
else
  docker compose -p "${PROJECT}" -f "${RESOURCES}" --profile net up --no-start test-net
  docker compose -p "${PROJECT}" -f "${RESOURCES}" --profile net rm -f test-net
  echo "network ${NETWORK} created"
fi
