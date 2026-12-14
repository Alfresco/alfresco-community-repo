#!/bin/bash
# Phase 3: seed alf_node by SQL, then load nodes through ACS on top. Sets up each code state from the saved patches.
# Env: SEED_ROWS (default 1000000), NODES (default 200000), STATES (default "s0 s1 s2 s3 cA cB").
#   s0 stock (varchar, v4)   s1 uuid v4   s2 varchar v7   s3 uuid v7
#   cA varchar v7 shifted above fixed keys (bootstrap ids replaced)   cB uuid v7 shifted
# Leaves the tree in the step 3 state when it ends.
set -e
cd ~/repositories/alfresco-community-repo
L=PRODENG-380/acs-ladder; P=$L/patches
OFF=$(tr -d '\n' < $L/v7-offset.txt)
SEED=${SEED_ROWS:-1000000}; NODES=${NODES:-200000}; STATES=${STATES:-s0 s1 s2 s3 cA cB}
GUIDF=core/src/main/java/org/alfresco/util/GUID.java
echo "postgres image: $(docker image inspect postgres:18 --format '{{.Id}}')  offset_ms=$OFF  seed=$SEED nodes=$NODES"

reset() { git diff --name-only | xargs git checkout --; }
setup() {
  reset
  case $1 in
    s0) ;;
    s1) git apply $P/step1-native-uuid.patch ;;
    s2) git apply $P/step2-v7-java.patch ;;
    s3) git apply $P/step3-combined.patch ;;
    cA) git apply --exclude='*dbscripts*' $P/step3-combined.patch; patch $GUIDF < $P/control-v7-time-offset.diff >/dev/null ;;
    cB) git apply $P/step3-combined.patch; patch $GUIDF < $P/control-v7-time-offset.diff >/dev/null ;;
  esac
}
for st in $STATES; do
  setup $st
  case $st in
    s0) seedu=v4; extra=""; suffix="" ;;
    s1) seedu=v4; extra=""; suffix="?stringtype=unspecified" ;;
    s2) seedu=v7; extra=""; suffix="" ;;
    s3) seedu=v7; extra=""; suffix="?stringtype=unspecified" ;;
    cA) seedu=v7; extra="-Dalf.uuid.v7.offset.ms=$OFF -Duuidload.seedshiftms=$OFF"; suffix="" ;;
    cB) seedu=v7; extra="-Dalf.uuid.v7.offset.ms=$OFF -Duuidload.seedshiftms=$OFF"; suffix="?stringtype=unspecified" ;;
  esac
  EXTRA_MVN_ARGS="-Duuidload.seedrows=$SEED -Duuidload.seeduuid=$seedu $extra" DB_URL_SUFFIX="$suffix" \
    $L/run-step.sh "p3-seed${SEED}-$st" $NODES 1
done
setup s3
echo "tree left in step 3 state"
