#!/bin/bash
# Item 4: versions, copies, updates and deletes through ACS, with the leaf density of the store_id index per store.
#   s0 stock (varchar, v4)   s1 uuid v4   s3n uuid v7 (node ids only, fixed ids as they are)
#   s3low uuid v7 with all bootstrap ids moved to a low prefix
# Env: PREFIX (label prefix, default shape), SHAPE_ARGS (extra maven args, e.g. -Duuidmix.noupdates=true), REPS (3), NODES (20000), VARIANTS (default "s0 s1 s3n s3low"). Order rotates each repetition. Leaves the step 3 state.
set -e
cd ~/repositories/alfresco-community-repo
L=PRODENG-380/acs-ladder; P=$L/patches
REPS=${REPS:-3}; NODES=${NODES:-20000}
read -ra VARIANTS <<< "${VARIANTS:-s0 s1 s3n s3low}"
N=${#VARIANTS[@]}
reset() { git diff --name-only | xargs git checkout --; }
for rep in $(seq 1 $REPS); do
  for i in $(seq 0 $((N-1))); do
    v=${VARIANTS[$(( (i + rep - 1) % N ))]}
    reset
    suffix=""; low=false
    case $v in
      s0) ;;
      s1) git apply $P/step1-native-uuid.patch; suffix="?stringtype=unspecified" ;;
      s3n) git apply $P/step1-native-uuid.patch; git apply $P/step2-v7-node-ids-only.patch; suffix="?stringtype=unspecified" ;;
      s3low) git apply $P/step1-low-prefix.patch; git apply $P/step2-v7-node-ids-only.patch; suffix="?stringtype=unspecified"; low=true ;;
    esac
    echo "--- rep $rep variant $v $(date +%T)"
    EXTRA_MVN_ARGS="-Duuidmix.lowids=$low ${SHAPE_ARGS:-}" DB_URL_SUFFIX="$suffix" $L/shape-run.sh "${PREFIX:-shape}-$v-rep$rep" $NODES
  done
done
reset; git apply $P/step3-combined.patch
echo "tree left in step 3 state"
