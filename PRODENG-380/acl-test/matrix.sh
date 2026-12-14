#!/bin/bash
# Smoke matrix: three variants at 200k and 1M ACLs, 20% versioned. Flag: matrix.done. Log: matrix.log.
cd "$(dirname "$0")"; rm -f matrix.done
for rows in 200000 1000000; do for v in varchar uuid4 uuid7; do echo "--- $v $rows $(date +%T)"; ./acl.sh $v $rows 20 || echo "FAILED $v $rows"; done; done
touch matrix.done; echo "all done $(date +%T)"
