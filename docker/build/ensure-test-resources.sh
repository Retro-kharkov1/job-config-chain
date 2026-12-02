#!/usr/bin/env bash
# Ensures the project-level resources of compose project config-template-sync-test exist before any
# compose command of that project runs. The compose files declare the default network and the
# maven_repo volume as external: true, so compose never creates, recreates or removes them. This script
# is their only creator: it creates a resource only when it is missing, labelled with the space, and
# never removes, recreates or prunes anything (no down, no rm, no prune).
set -euo pipefail

PROJECT="config-template-sync-test"
SPACE="config-template-sync"
VOLUME="${PROJECT}_maven_repo"
NETWORK="${PROJECT}_default"

if docker volume inspect "${VOLUME}" > /dev/null 2>&1; then
  echo "volume ${VOLUME} present, left as is"
else
  docker volume create --label "space=${SPACE}" "${VOLUME}" > /dev/null
  echo "volume ${VOLUME} created"
fi

if docker network inspect "${NETWORK}" > /dev/null 2>&1; then
  echo "network ${NETWORK} present, left as is"
else
  docker network create --label "space=${SPACE}" "${NETWORK}" > /dev/null
  echo "network ${NETWORK} created"
fi
