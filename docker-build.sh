#!/usr/bin/env bash
set -euo pipefail

# job-config-chain: zero-host-tooling Docker build.
#
# Runs the Maven build inside a container, so a machine with NO host-installed Java or Maven can
# still produce target/job-config-chain.hpi. This is a plain dev build: the version stays
# pom.xml's `${changelist}` default (999999-SNAPSHOT). A release version (<commit count>.v<hash>)
# is only computed when `-Dset.changelist` is passed (git-changelist-maven-extension), which the
# release workflow does on a clean tag checkout. This is an ADDITIONAL option
# alongside mvnw/mvnw.cmd, not a replacement for them.
#
# Runs through docker compose (project config-template-sync-test, file
# docker/build/docker-compose.build.yml, service `verify`), never a plain `docker run`
# (rule containers-only-via-compose-named-by-space).
#
# Images used (pinned, not `:latest`, for reproducible builds):
#   - maven:*-eclipse-temurin-21 — official Maven image, JDK 21. Real build-time requirement
#     discovered 2026-09-16 while bumping the org.jenkins-ci.plugins:plugin parent POM to
#     6.2236.v12dd4c483242: that parent's managed maven-hpi-plugin version fails its own
#     `validate` goal with "Java 21 or later is necessary to build this plugin" on JDK 17 —
#     confirmed by an actual failing build, not assumed. This is independent of pom.xml's
#     <maven.compiler.release>17</maven.compiler.release> (the *target* bytecode/API level,
#     kept at 17 for broad Jenkins-core compatibility per the parent's own baseline) — JDK 21
#     can still compile `--release 17` output; JDK 21 is only required to *run* Maven/the
#     hpi-plugin's tooling itself.
#
# Usage:
#   ./docker-build.sh
#
# Result: target/job-config-chain.hpi lands on the HOST filesystem (bind-mounted, not
# copied out of a container), at the same path other tooling (e.g. Docker-Jenkins e2e
# testing of this plugin) already expects.

cd "$(dirname "${BASH_SOURCE[0]}")"

COMPOSE=(docker compose -p config-template-sync-test -f docker/build/docker-compose.build.yml --profile build)

# The project's network and maven_repo volume are external in the compose files: create them if missing,
# never recreate or remove them (a running sibling service may be attached to the network).
bash docker/build/ensure-test-resources.sh

echo "==> Building with Maven in compose service verify (project config-template-sync-test)"
# `-Dmaven.clean.failOnError=false`: on repeated builds against this Windows-backed bind
# mount, maven-clean-plugin's `clean:clean` goal can hit a well-known Windows file-lock
# issue deleting a native helper lib (e.g. plexus-utils' own JNA-extracted temp .dll under
# target/tmp) that the JVM briefly still holds open — a documented Windows-only quirk of
# `mvn clean`, unrelated to this project's own code (see maven-clean-plugin's official
# `failOnError` parameter: https://maven.apache.org/plugins/maven-clean-plugin/clean-mojo.html#failOnError).
# `false` makes a leftover-file clean warning non-fatal instead of aborting an otherwise
# healthy build; it does not skip cleaning, it only stops one locked leftover from failing
# the whole run.
# The project's named volume maven_repo keeps the local Maven repo across separate
# invocations (a one-off run has no state of its own between runs).
"${COMPOSE[@]}" run --rm verify mvn -B -Dmaven.clean.failOnError=false clean verify

echo "==> Done. Artifact: target/job-config-chain.hpi (dev version 999999-SNAPSHOT)"
