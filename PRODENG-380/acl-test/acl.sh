#!/bin/bash
# ACL table smoke test on bare PostgreSQL 18, own container. Usage: ./acl.sh <varchar|uuid4|uuid7> <rows> [pct_versioned=20] [chunk=10000]
# Prints two ACLTEST lines (after insert, after versioning), appends them to results.txt.
set -e
V=${1:?variant}; ROWS=${2:?rows}; PCT=${3:-20}; CHUNK=${4:-10000}
HERE="$(cd "$(dirname "$0")" && pwd)"
EXPECTED=sha256:c699303802144847d238196173655dbbecf7a96aeca1565f2b02eb671a1f0b6b
[ "$(docker image inspect postgres:18 --format '{{.Id}}')" = "$EXPECTED" ] || { echo "postgres:18 image differs from the benchmark image"; exit 1; }
case $V in
  varchar) COLTYPE="varchar(36)"; GEN="gen_random_uuid()::text" ;;
  uuid4)   COLTYPE="uuid";        GEN="gen_random_uuid()" ;;
  uuid7)   COLTYPE="uuid";        GEN="uuidv7()" ;;
  *) echo "variant must be varchar, uuid4 or uuid7"; exit 1 ;;
esac
N=acl-pg
docker rm -fv $N >/dev/null 2>&1 || true
docker run -d --name $N -e POSTGRES_PASSWORD=x -e POSTGRES_USER=acl --memory 4g postgres:18 \
  -c shared_buffers=512MB -c max_wal_size=8GB -c autovacuum=off -c checkpoint_timeout=1d >/dev/null
until docker exec $N pg_isready -U acl -q 2>/dev/null; do sleep 1; done
sleep 2
P() { docker exec -i $N psql -U acl -qAt -v ON_ERROR_STOP=1 "$@"; }
P -c "CREATE EXTENSION pgstattuple"
now() { python3 -c 'import time;print(time.time())'; }
measure() { # stage seconds lsn_start
  P -c "VACUUM alf_access_control_list" -c "CHECKPOINT" >/dev/null
  P -c "SELECT 'ACLTEST variant=$V rows=$ROWS pct=$PCT stage=$1 secs=$2'
    || ' rows_total=' || (SELECT count(*) FROM alf_access_control_list)
    || ' table_mb=' || round(pg_relation_size('alf_access_control_list') / 1048576.0, 1)
    || ' acl_id_idx_mb=' || round(pg_relation_size('acl_id') / 1048576.0, 1)
    || ' acl_id_density=' || round((SELECT avg_leaf_density FROM pgstatindex('acl_id'))::numeric, 1)
    || ' all_idx_mb=' || round(pg_indexes_size('alf_access_control_list') / 1048576.0, 1)
    || ' wal_mb=' || round(pg_wal_lsn_diff(pg_current_wal_lsn(), '$3'::pg_lsn) / 1048576.0)" | tee -a "$HERE/results.txt"
}
L0=$(P -c "SELECT pg_current_wal_lsn()")
T0=$(now)
P -v coltype="$COLTYPE" -v genexpr="$GEN" -v rows=$ROWS -v chunk=$CHUNK -f - < "$HERE/acl.sql" >/dev/null
T1=$(now)
measure after_insert "$(python3 -c "print(round($T1-$T0,1))")" "$L0"
L1=$(P -c "SELECT pg_current_wal_lsn()")
T2=$(now)
P -v rows=$ROWS -v chunk=5000 -v pct=$PCT -f - < "$HERE/acl2.sql" >/dev/null
T3=$(now)
measure after_versioning "$(python3 -c "print(round($T3-$T2,1))")" "$L1"
docker rm -fv $N >/dev/null
