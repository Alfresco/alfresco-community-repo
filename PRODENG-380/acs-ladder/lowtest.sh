#!/bin/bash
# Cheap test: native uuid v7 / varchar v7 with all bootstrap ids moved below the v7 range.
#   s3low = step1 patch with low-prefix ids + node-ids-only v7, uuid column
#   s2low = node-ids-only v7, varchar column, bootstrap ids remapped by SQL
# Env: REPS (default 3), SEED_ROWS (1000000), NODES (200000), CP_SECS (100). Leaves the step 3 state.
set -e
cd ~/repositories/alfresco-community-repo
L=PRODENG-380/acs-ladder; P=$L/patches
REPS=${REPS:-3}; SEED=${SEED_ROWS:-1000000}; NODES=${NODES:-200000}; CP=${CP_SECS:-100}
reset() { git diff --name-only | xargs git checkout --; }
for rep in $(seq 1 $REPS); do
  for v in s3low s2low; do
    reset
    if [ $v = s3low ]; then git apply $P/step1-low-prefix.patch; suffix="?stringtype=unspecified"; else suffix=""; fi
    git apply $P/step2-v7-node-ids-only.patch
    echo "--- rep $rep variant $v $(date +%T)"
    EXTRA_MVN_ARGS="-Duuidload.seedrows=$SEED -Duuidload.seeduuid=v7 -Duuidload.checkpointsecs=$CP -Duuidload.lowids=true" DB_URL_SUFFIX="$suffix" \
      $L/run-step.sh "low-$v-rep$rep" $NODES 1 | tee -a $L/results-low.txt
  done
done
reset; git apply $P/step3-combined.patch
echo "tree left in step 3 state"
