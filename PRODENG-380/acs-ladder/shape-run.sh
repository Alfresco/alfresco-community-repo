#!/bin/bash
# One run of UuidMixedShapeLoadTest on a fresh PG18. Usage: ./shape-run.sh <label> [nodes=20000]
# Env: DB_URL_SUFFIX, EXTRA_MVN_ARGS. Appends UUIDMIX_ lines to results-shape.txt.
set -e
LABEL=${1:?label}; NODES=${2:-20000}
REPO=~/repositories/alfresco-community-repo
export JAVA_HOME=${JAVA_HOME:-$HOME/Library/Java/JavaVirtualMachines/corretto-21.0.9/Contents/Home}
export PATH=$JAVA_HOME/bin:$PATH
HERE="$(cd "$(dirname "$0")" && pwd)"
cd "$REPO"
POSTGRES_VERSION=18 docker compose -f scripts/ci/docker-compose/docker-compose-db.yaml --profile postgres down -v >/dev/null 2>&1 || true
POSTGRES_VERSION=18 docker compose -f scripts/ci/docker-compose/docker-compose-db.yaml --profile postgres up -d --wait postgres >/dev/null 2>&1
mvn -B test -pl repository -am -Dtest=UuidMixedShapeLoadTest -Dsurefire.failIfNoSpecifiedTests=false \
  -Duuidmix.nodes="$NODES" -Duuidmix.label="$LABEL" ${EXTRA_MVN_ARGS:-} \
  -Ddb.driver=org.postgresql.Driver -Ddb.name=alfresco -Ddb.url="jdbc:postgresql://localhost:5433/alfresco${DB_URL_SUFFIX:-}" \
  -Ddb.username=alfresco -Ddb.password=alfresco > "$HERE/last-shape.log" 2>&1 || { echo "run failed, see $HERE/last-shape.log"; exit 1; }
grep -h "UUIDMIX_" repository/target/surefire-reports/*UuidMixedShapeLoadTest-output.txt | tee -a "$HERE/results-shape.txt"
