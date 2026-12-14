#!/bin/bash
# Mixed case: seed N v4 nodes with the tool, then add N more alf_node rows by single-session SQL
# using v4 (gen_random_uuid) or v7 (uuidv7). Each run uses a fresh copy of the seeded database.
# Usage: ./mixed.sh <nodes> <reps>
set -e
cd "$(dirname "$0")"
N=${1:-200000}; REPS=${2:-3}
sed "s/__N__/$N/; s/__W__/16/; s|<DBPASS>|${POSTGRES_PASSWORD:-alfresco}|" config.template.json > config.json
docker compose down -v >/dev/null 2>&1
docker compose up -d --wait postgres >/dev/null 2>&1
ALF_UUID_VERSION=4 docker compose --profile populate run --rm populate >/dev/null 2>&1
P="docker compose exec -T postgres psql -U alfresco -v ON_ERROR_STOP=1 -At -F ,"
$P postgres -c "CHECKPOINT" >/dev/null
echo "label,rep,insert_s,wal_mb,index_bytes,leaf_density,leaf_frag"
for rep in $(seq 1 $REPS); do
  for v in v4 v7; do
    $P postgres -c "DROP DATABASE IF EXISTS mixed" -c "CREATE DATABASE mixed TEMPLATE alfresco" >/dev/null
    if [ $v = v7 ]; then EXPR='uuidv7()::text'; else EXPR='gen_random_uuid()::text'; fi
    $P mixed >/tmp/mixed.out <<SQL
CREATE EXTENSION IF NOT EXISTS pgstattuple;
SELECT string_agg(quote_ident(column_name), ',' ORDER BY ordinal_position) AS cols FROM information_schema.columns WHERE table_name='alf_node' AND table_schema='public' \gset
SELECT string_agg(CASE column_name WHEN 'id' THEN 'nextval(''alf_node_seq'')' WHEN 'uuid' THEN '$EXPR' ELSE quote_ident(column_name) END, ',' ORDER BY ordinal_position) AS sel FROM information_schema.columns WHERE table_name='alf_node' AND table_schema='public' \gset
CHECKPOINT;
SELECT pg_current_wal_lsn() AS l0 \gset
SELECT clock_timestamp() AS t0 \gset
INSERT INTO alf_node (:cols) SELECT :sel FROM (SELECT * FROM alf_node WHERE store_id=6 ORDER BY id LIMIT $N) s;
SELECT clock_timestamp() AS t1 \gset
SELECT pg_current_wal_lsn() AS l1 \gset
VACUUM ANALYZE alf_node;
CHECKPOINT;
SELECT 'RES', '$v', $rep, round(extract(epoch FROM :'t1'::timestamptz - :'t0'::timestamptz)::numeric,2), round(pg_wal_lsn_diff(:'l1',:'l0')/1048576), pg_relation_size('store_id'), d.avg_leaf_density, d.leaf_fragmentation FROM pgstatindex('store_id') d;
SQL
    grep '^RES' /tmp/mixed.out | sed 's/^RES,//'
  done
done
