# syntax=docker/dockerfile:1
#
# Disposable, fully-seeded Jenkins for e2e-testing the job-config-chain plugin.
# Build context MUST be the repo root (see docker-compose.yml: `context: ..`, `dockerfile:
# docker/test-jenkins/Dockerfile`) so stage 1 can see pom.xml/src.
#
# NOT a hardened deployment image — setup wizard is disabled and Jenkins boots with no
# security realm configured, on purpose, so a fresh `docker compose up` needs zero manual
# clicks. Never reuse this image/recipe for anything internet-facing.

########################################################################
# Stage 1: build the plugin's .hpi from source, so `docker compose up --build` never
# depends on a pre-existing host build (target/job-config-chain.hpi).
#
# Plain `mvn` (no mvnw wrapper). Only pom.xml and src are copied (not .mvn/ nor .git), so the
# git-changelist extension is not active and the version stays pom.xml's default
# `${changelist}` = 999999-SNAPSHOT -- irrelevant here. The Jenkins plugin parent POM
# (org.jenkins-ci.plugins:plugin) pins <finalName> to the bare artifactId, so the output path is
# always target/job-config-chain.hpi regardless of version -- matching what stage 2 expects.
#
# JDK/Maven image pinned to eclipse-temurin-21 — a real build-time requirement (not just a
# target-bytecode choice): the org.jenkins-ci.plugins:plugin parent POM bump to
# 6.2236.v12dd4c483242 (2026-09-16) pulls in a maven-hpi-plugin version whose own `validate`
# goal fails with "Java 21 or later is necessary to build this plugin" on JDK 17, confirmed by
# an actual failing build. pom.xml's <maven.compiler.release>17</maven.compiler.release> (the
# *target* bytecode/API level, kept at 17 for Jenkins-core compatibility) is unaffected — JDK
# 21 still compiles `--release 17` output; it's only required to *run* Maven/hpi-plugin here.
# Now matches the Jenkins controller image in stage 2 (jdk21) exactly, by coincidence.
########################################################################
FROM maven:3.9-eclipse-temurin-21 AS plugin-builder
# Extra Maven arguments. Empty by default, so the owner stand build runs `mvn -B clean verify` exactly as before.
# The declaration build gate (docker/build/compose.stand-evidence.yml) passes -DskipTests: a build gate, not a test run.
ARG MAVEN_ARGS=""
WORKDIR /build
COPY pom.xml ./
COPY src ./src
# BuildKit cache mount for the local Maven repo: without it, every `docker compose up --build`
# re-downloads the entire dependency tree from scratch inside the ephemeral build container,
# since normal COPY/RUN layers don't persist across builds the way a named volume would on a
# long-lived host. This mount persists across builds (keyed by the target path) even though the
# container itself is thrown away — dependencies are fetched once, not on every rebuild.
RUN --mount=type=cache,target=/root/.m2 mvn -B clean verify ${MAVEN_ARGS}

########################################################################
# Stage 2: Jenkins controller with base plugins + this plugin's .hpi baked in at
# image-build time (no runtime plugin install, no restart-after-copy dance), plus the
# init.groovy.d seed script and its fixtures.
########################################################################
FROM jenkins/jenkins:lts-jdk21

# Skip the setup wizard entirely — disposable local test instance, not a login-gated
# deployment. No admin user is created; Jenkins boots with legacy full-anonymous-access
# semantics, which is intentional here and must never be copied into a real environment.
ENV JAVA_OPTS="-Djenkins.install.runSetupWizard=false"

COPY --chown=jenkins:jenkins docker/test-jenkins/plugins.txt /usr/share/jenkins/ref/plugins.txt
RUN jenkins-plugin-cli --plugin-file /usr/share/jenkins/ref/plugins.txt

COPY --from=plugin-builder --chown=jenkins:jenkins /build/target/job-config-chain.hpi /usr/share/jenkins/ref/plugins/job-config-chain.hpi

# Copied into $JENKINS_HOME on first boot only (the official image's ref-copy mechanism
# never overwrites a file that's already present in the JENKINS_HOME volume) — see
# https://github.com/jenkinsci/docker/blob/master/README.md. The seed script itself must
# still be idempotent because it re-runs on every subsequent container start once it has
# landed in the volume.
COPY --chown=jenkins:jenkins docker/test-jenkins/init.groovy.d/ /usr/share/jenkins/ref/init.groovy.d/

# Kept OUTSIDE $JENKINS_HOME/ref-copy semantics on purpose (this is not one of the
# directories the ref-copy mechanism is documented for) — the seed script reads its
# fixture Jenkinsfile straight off the image filesystem at startup instead.
COPY --chown=jenkins:jenkins docker/test-jenkins/fixtures/ /opt/job-config-chain-e2e/
