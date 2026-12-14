#!/bin/bash
# Long mixed run. Needs the database seeded by mixed.sh (200k tool-made v4 nodes).
# Four arms: v4 or v7 rows added in rounds, with or without REINDEX every K rounds.
# Usage: ./long.sh <rows_per_round> <rounds> <reindex_every>   Output: CSV on stdout.
set -e
cd "$(dirname "$0")"
N=${1:-200000}; ROUNDS=${2:-20}; K=${3:-5}
P="docker compose exec -T postgres psql -U alfresco -v ON_ERROR_STOP=1 -At -F ,"
echo "arm,round,step,insert_s,reindex_s,index_bytes,leaf_density,leaf_frag,table_bytes"
for arm in v4 v7 v4_reindex v7_reindex; do
  v=${arm%%_*}
  if [ $v = v7 ]; then EXPR='uuidv7()::text'; else EXPR='gen_random_uuid()::text'; fi
  $P postgres -c "DROP DATABASE IF EXISTS longrun" -c "CREATE DATABASE longrun TEMPLATE alfresco" >/dev/null 2>&1
  for r in $(seq 1 $ROUNDS); do
    DO_RE=0; case $arm in *_reindex) [ $((r % K)) -eq 0 ] && DO_RE=1;; esac
    $P longrun >/tmp/long.out <<SQL
CREATE EXTENSION IF NOT EXISTS pgstattuple;
SELECT string_agg(quote_ident(column_name), ',' ORDER BY ordinal_position) AS cols FROM information_schema.columns WHERE table_name='alf_node' AND table_schema='public' \gset
SELECT string_agg(CASE column_name WHEN 'id' THEN 'nextval(''alf_node_seq'')' WHEN 'uuid' THEN '$EXPR' ELSE quote_ident(column_name) END, ',' ORDER BY ordinal_position) AS sel FROM information_schema.columns WHERE table_name='alf_node' AND table_schema='public' \gset
SELECT clock_timestamp() AS t0 \gset
INSERT INTO alf_node (:cols) SELECT :sel FROM (SELECT * FROM alf_node WHERE store_id=6 ORDER BY id LIMIT $N) s;
SELECT round(extract(epoch FROM clock_timestamp() - :'t0'::timestamptz)::numeric,2) AS ins \gset
SELECT 'RES', '$arm', $r, 'insert', :ins, 0, pg_relation_size('store_id'), d.avg_leaf_density, d.leaf_fragmentation, pg_relation_size('alf_node') FROM pgstatindex('store_id') d;
\if $DO_RE
SELECT clock_timestamp() AS t2 \gset
REINDEX INDEX store_id;
SELECT round(extract(epoch FROM clock_timestamp() - :'t2'::timestamptz)::numeric,2) AS re \gset
SELECT 'RES', '$arm', $r, 'reindex', 0, :re, pg_relation_size('store_id'), d.avg_leaf_density, d.leaf_fragmentation, pg_relation_size('alf_node') FROM pgstatindex('store_id') d;
\endif
SQL
    grep '^RES' /tmp/long.out | sed 's/^RES,//'
  done
done
