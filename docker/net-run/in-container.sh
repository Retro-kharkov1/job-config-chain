#!/usr/bin/env bash
# Runs inside the maven container. Usage: in-container.sh after
# Copies the source into the container's own filesystem (fast), then runs the full suite.
set -uo pipefail
MODE="${1:?mode after}"
rm -rf /work && mkdir -p /work
tar -C /src --exclude=./target --exclude=./.git -cf - . | tar -C /work -xf -
cd /work
sed -i 's/\r$//' mvnw 2>/dev/null || true

echo "==> mvn -B clean verify ($MODE) started $(date -u +%FT%TZ)"
mvn -B -Dmaven.clean.failOnError=false clean verify
RC=$?
echo "==> mvn exit code: $RC ($MODE) finished $(date -u +%FT%TZ)"
echo "==> surefire totals ($MODE)"
grep -h "Tests run:.*Fail" target/surefire-reports/*.txt 2>/dev/null | awk -F'[:,]' '{r+=$2;f+=$4;e+=$6;s+=$8} END{print "tests="r" failures="f" errors="e" skipped="s}'
ls target/*.hpi 2>/dev/null
exit $RC
