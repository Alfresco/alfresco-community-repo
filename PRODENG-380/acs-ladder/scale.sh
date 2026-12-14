#!/bin/bash
# Scale-up of the shape test: 100k (s0 s1 s3low, 1 rep), then 1M (s1 s3low, 1 rep).
# Flags: scale100k.done, scale1m.done. Log: scale.log.
cd ~/repositories/alfresco-community-repo/PRODENG-380/acs-ladder
rm -f scale100k.done scale1m.done
VARIANTS="s0 s1 s3low" REPS=1 NODES=100000 PREFIX=scale100k ./shape.sh && touch scale100k.done
VARIANTS="s1 s3low" REPS=1 NODES=1000000 PREFIX=scale1m ./shape.sh && touch scale1m.done
echo "all done $(date +%T)"
