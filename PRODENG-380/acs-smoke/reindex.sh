#!/bin/bash
# Needs the seeded database from mixed.sh. For v4 and v7: add N rows (A), REINDEX (B), add N more rows (C).
# Usage: ./reindex.sh <nodes> <reps>
set -e
cd "$(dirname "$0")"
N=${1:-200000}; REPS=${2:-3}
P="docker compose exec -T postgres psql -U alfresco -v ON_ERROR_STOP=1 -At -F ,"
echo "variant,rep,step,index_bytes,leaf_density,leaf_frag"
for rep in $(seq 1 $REPS); do
  for v in v4 v7; do
    $P postgres -c "DROP DATABASE IF EXISTS mixed" -c "CREATE DATABASE mixed TEMPLATE alfresco" >/dev/null 2>&1
    if [ $v = v7 ]; then EXPR='uuidv7()::text'; else EXPR='gen_random_uuid()::text'; fi
    $P mixed >/tmp/reindex.out <<SQL
CREATE EXTENSION IF NOT EXISTS pgstattuple;
SELECT string_agg(quote_ident(column_name), ',' ORDER BY ordinal_position) AS cols FROM information_schema.columns WHERE table_name='alf_node' AND table_schema='public' \gset
SELECT string_agg(CASE column_name WHEN 'id' THEN 'nextval(''alf_node_seq'')' WHEN 'uuid' THEN '$EXPR' ELSE quote_ident(column_name) END, ',' ORDER BY ordinal_position) AS sel FROM information_schema.columns WHERE table_name='alf_node' AND table_schema='public' \gset
INSERT INTO alf_node (:cols) SELECT :sel FROM (SELECT * FROM alf_node WHERE store_id=6 ORDER BY id LIMIT $N) s;
VACUUM alf_node;
SELECT 'RES', '$v', $rep, 'A_after_first_insert', pg_relation_size('store_id'), d.avg_leaf_density, d.leaf_fragmentation FROM pgstatindex('store_id') d;
REINDEX INDEX store_id;
SELECT 'RES', '$v', $rep, 'B_after_reindex', pg_relation_size('store_id'), d.avg_leaf_density, d.leaf_fragmentation FROM pgstatindex('store_id') d;
INSERT INTO alf_node (:cols) SELECT :sel FROM (SELECT * FROM alf_node WHERE store_id=6 ORDER BY id LIMIT $N) s;
VACUUM alf_node;
SELECT 'RES', '$v', $rep, 'C_after_second_insert', pg_relation_size('store_id'), d.avg_leaf_density, d.leaf_fragmentation FROM pgstatindex('store_id') d;
SQL
    grep '^RES' /tmp/reindex.out | sed 's/^RES,//'
  done
done
