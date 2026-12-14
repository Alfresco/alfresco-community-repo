#!/bin/bash
# Item 3: interleaved repetitions of five variants at phase 3 scale, with a fixed checkpoint schedule.
#   s0 stock (varchar, v4)   s0u stock plus ?stringtype=unspecified   s1 uuid v4
#   s2n varchar v7, node ids only   s3n uuid v7, node ids only
# Env: REPS (default 5), SEED_ROWS (1000000), NODES (200000), CP_SECS (100). Variant order rotates each repetition.
# Leaves the tree in the step 3 state when it ends.
set -e
cd ~/repositories/alfresco-community-repo
L=PRODENG-380/acs-ladder; P=$L/patches
REPS=${REPS:-5}; SEED=${SEED_ROWS:-1000000}; NODES=${NODES:-200000}; CP=${CP_SECS:-100}
EXPECTED=sha256:c699303802144847d238196173655dbbecf7a96aeca1565f2b02eb671a1f0b6b
ACTUAL=$(docker image inspect postgres:18 --format '{{.Id}}')
[ "$ACTUAL" = "$EXPECTED" ] || { echo "postgres:18 is $ACTUAL, expected $EXPECTED"; exit 1; }
echo "postgres image: $ACTUAL  seed=$SEED nodes=$NODES checkpoint_every=${CP}s reps=$REPS"
reset() { git diff --name-only | xargs git checkout --; }
setup() {
  reset
  case $1 in
    s0|s0u) ;;
    s1) git apply $P/step1-native-uuid.patch ;;
    s2n) git apply $P/step2-v7-node-ids-only.patch ;;
    s3n) git apply $P/step1-native-uuid.patch; git apply $P/step2-v7-node-ids-only.patch ;;
  esac
}
VARIANTS=(s0 s0u s1 s2n s3n)
for rep in $(seq 1 $REPS); do
  for i in 0 1 2 3 4; do
    v=${VARIANTS[$(( (i + rep - 1) % 5 ))]}
    setup $v
    case $v in
      s0) seedu=v4; suffix="" ;;
      s0u) seedu=v4; suffix="?stringtype=unspecified" ;;
      s1) seedu=v4; suffix="?stringtype=unspecified" ;;
      s2n) seedu=v7; suffix="" ;;
      s3n) seedu=v7; suffix="?stringtype=unspecified" ;;
    esac
    echo "--- rep $rep variant $v $(date +%T)"
    EXTRA_MVN_ARGS="-Duuidload.seedrows=$SEED -Duuidload.seeduuid=$seedu -Duuidload.checkpointsecs=$CP" DB_URL_SUFFIX="$suffix" \
      $L/run-step.sh "cred-$v-rep$rep" $NODES 1 | tee -a $L/results-cred.txt
  done
done
reset; git apply $P/step3-combined.patch
echo "tree left in step 3 state"
