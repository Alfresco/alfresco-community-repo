#!/bin/bash
# ACL table at the size of the change set in MNT-26068: 20M ACLs, 20% versioned, three variants. Flag: matrix20m.done. Log: matrix20m.log.
cd "$(dirname "$0")"; rm -f matrix20m.done
for v in uuid7 uuid4 varchar; do echo "--- $v 20000000 $(date +%T)"; ./acl.sh $v 20000000 20 || echo "FAILED $v"; done
touch matrix20m.done; echo "all done $(date +%T)"
