#!/bin/bash
# Verification of the update explanation through ACS: update types one at a time, with WAL and B-tree split counts.
# Labels: vfull (all updates), vnone, vaspect (aspect only), vver (aspect + versions), vprops (property updates only).
cd ~/repositories/alfresco-community-repo/PRODENG-380/acs-ladder
CP="-Duuidmix.checkpointsecs=60"
run() { echo "=== $1 $(date +%T)"; PREFIX=$1 SHAPE_ARGS="$CP $2" VARIANTS="$3" REPS=$4 NODES=10000 ./shape.sh; }
run vfull  ""                                           "s0 s1 s3low" 3
run vnone  "-Duuidmix.noupdates=true"                   "s0 s1 s3low" 3
run vaspect "-Duuidmix.versions=false -Duuidmix.props=false" "s1 s3low" 2
run vver   "-Duuidmix.props=false"                      "s1 s3low" 2
run vprops "-Duuidmix.aspect=false -Duuidmix.versions=false" "s1 s3low" 2
echo "all done"
