#!/bin/bash
# ACS-free check of the update mechanism on PostgreSQL 18. Table shaped like alf_node: index (store_id, uuid) plus an index on txn,
# so updating txn is never a HOT update. Usage: ./bare.sh <v4|v7> <none|same[:pct]|later[:pct]> [rows=200000] [batch=500] [index_fillfactor=90]
#   none  = inserts only; same = each batch is updated in the transaction that inserted it; later = each batch is updated by the next transaction
# Prints one BARE_RESULT line with the index size, leaf density and the B-tree split records for that index, counted from the WAL.
set -e
KEY=${1:?v4|v7}; MODE_ARG=${2:?none|same|later}; MODE=${MODE_ARG%%:*}; PCT=${MODE_ARG#*:}; [ "$PCT" = "$MODE_ARG" ] && PCT=100; ROWS=${3:-200000}; BATCH=${4:-500}; FF=${5:-90}
C=$(docker ps -q --filter ancestor=postgres:18 | head -1)
P="docker exec -i $C psql -U alfresco -d postgres -qAt -v ON_ERROR_STOP=1"
GEN=$([ $KEY = v7 ] && echo "uuidv7()" || echo "gen_random_uuid()")
$P <<SQL >/dev/null
DROP DATABASE IF EXISTS uuidtest;
CREATE DATABASE uuidtest;
SQL
P="docker exec -i $C psql -U alfresco -d uuidtest -qAt -v ON_ERROR_STOP=1"
$P <<SQL >/dev/null
CREATE EXTENSION pgstattuple; CREATE EXTENSION pg_walinspect;
CREATE TABLE t (id bigserial PRIMARY KEY, store_id int NOT NULL, uuid uuid NOT NULL, txn bigint NOT NULL, payload text);
CREATE UNIQUE INDEX store_uuid ON t (store_id, uuid) WITH (fillfactor = $FF);
CREATE INDEX t_txn ON t (txn);
CHECKPOINT;
SQL
START=$($P -c "SELECT pg_current_wal_lsn()")
# one statement string per batch = one transaction
$P <<SQL >/dev/null
SELECT 'INSERT INTO t(store_id, uuid, txn, payload) SELECT 1, $GEN, ' || k || ', repeat(''x'', 60) FROM generate_series(1, $BATCH);'
  || CASE '$MODE'
       WHEN 'same'  THEN ' UPDATE t SET txn = txn + 1000000 WHERE id > ' || (k * $BATCH) || ' AND id <= ' || ((k + 1) * $BATCH) || ' AND id % 100 < $PCT;'
       WHEN 'later' THEN CASE WHEN k > 0 THEN ' UPDATE t SET txn = txn + 1000000 WHERE id > ' || ((k - 1) * $BATCH) || ' AND id <= ' || (k * $BATCH) || ' AND id % 100 < $PCT;' ELSE '' END
       ELSE '' END
FROM generate_series(0, $ROWS / $BATCH - 1) k
\gexec
SQL
END=$($P -c "SELECT pg_current_wal_lsn()")
$P <<SQL | sed "s/^/BARE_RESULT key=$KEY mode=$MODE_ARG rows=$ROWS ff=$FF /"
VACUUM t;
WITH fn AS (SELECT pg_relation_filenode('store_uuid')::text AS f),
sp AS (SELECT record_type, count(*) c FROM pg_get_wal_records_info('$START', '$END'), fn
       WHERE resource_manager = 'Btree' AND block_ref LIKE '%/' || fn.f || ' fork%' GROUP BY 1)
SELECT 'idx_kib=' || pg_relation_size('store_uuid') / 1024 || ' density=' || (SELECT avg_leaf_density FROM pgstatindex('store_uuid'))
  || ' frag=' || (SELECT leaf_fragmentation FROM pgstatindex('store_uuid'))
  || ' split_l=' || coalesce((SELECT c FROM sp WHERE record_type = 'SPLIT_L'), 0)
  || ' split_r=' || coalesce((SELECT c FROM sp WHERE record_type = 'SPLIT_R'), 0)
  || ' tup_upd=' || (SELECT n_tup_upd FROM pg_stat_user_tables WHERE relname = 't')
  || ' hot=' || (SELECT n_tup_hot_upd FROM pg_stat_user_tables WHERE relname = 't');
SQL
