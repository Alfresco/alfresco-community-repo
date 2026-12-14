#!/bin/bash
# Parallel writers: 100k nodes, 8 writer threads, 2 reader threads, variants s0 s1 s3low, 1 rep.
# Flag: parallel.done. Log: parallel.log. Result labels: par8-<variant>-rep1.
cd ~/repositories/alfresco-community-repo/PRODENG-380/acs-ladder
rm -f parallel.done
VARIANTS="s0 s1 s3low" REPS=1 NODES=100000 PREFIX=par8 SHAPE_ARGS="-Duuidmix.threads=8 -Duuidmix.readers=2" ./shape.sh && touch parallel.done
echo "all done $(date +%T)"
