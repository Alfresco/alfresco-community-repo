#!/bin/bash
# One ladder run: fresh PG18, then UuidNodeCreationLoadTest through the real ACS node code.
# Usage: ./run-step.sh <label> [nodes=200000] [reps=1]   Appends result lines to results.txt.
# Optional: DB_URL_SUFFIX, for example "?stringtype=unspecified" (needed when the uuid column is native uuid).
# Optional: EXTRA_MVN_ARGS, extra maven arguments such as -Dalf.uuid.v7.offset.ms=123.
# Needs JDK 21 (set below) and the community repo checkout with the code variant you want to measure.
set -e
LABEL=${1:?label, for example step0-v4-varchar}
NODES=${2:-200000}
REPS=${3:-1}
REPO=~/repositories/alfresco-community-repo
export JAVA_HOME=${JAVA_HOME:-$HOME/Library/Java/JavaVirtualMachines/corretto-21.0.9/Contents/Home}
export PATH=$JAVA_HOME/bin:$PATH
HERE="$(cd "$(dirname "$0")" && pwd)"
for rep in $(seq 1 "$REPS"); do
  cd "$REPO"
  POSTGRES_VERSION=18 docker compose -f scripts/ci/docker-compose/docker-compose-db.yaml --profile postgres down -v >/dev/null 2>&1 || true
  POSTGRES_VERSION=18 docker compose -f scripts/ci/docker-compose/docker-compose-db.yaml --profile postgres up -d --wait postgres >/dev/null 2>&1
  mvn -B test -pl repository -am -Dtest=UuidNodeCreationLoadTest -Dsurefire.failIfNoSpecifiedTests=false \
    -Duuidload.nodes="$NODES" -Duuidload.label="$LABEL-rep$rep" ${EXTRA_MVN_ARGS:-} \
    -Ddb.driver=org.postgresql.Driver -Ddb.name=alfresco -Ddb.url="jdbc:postgresql://localhost:5433/alfresco${DB_URL_SUFFIX:-}" \
    -Ddb.username=alfresco -Ddb.password=alfresco > "$HERE/last-run.log" 2>&1 || { echo "run failed, see $HERE/last-run.log"; exit 1; }
  grep -h UUIDLOAD_RESULT repository/target/surefire-reports/*UuidNodeCreationLoadTest-output.txt | tee -a "$HERE/results.txt"
done
