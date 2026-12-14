#!/bin/bash
# Usage: ./run2.sh <nodes> <phase>...   phase = 4 | 7 | 7top  (7top = v7 shifted above all existing keys)
# Phases run in order on one fresh PG18; metrics are printed after each phase.
set -e
cd "$(dirname "$0")"
N=$1; shift
sed "s/__N__/$N/; s/__W__/${WORKERS:-16}/; s|<DBPASS>|${POSTGRES_PASSWORD:-alfresco}|" config.template.json > config.json
docker compose down -v >/dev/null 2>&1
docker compose up -d --wait postgres >/dev/null 2>&1
for ph in "$@"; do
  case $ph in
    4) export ALF_UUID_VERSION=4 ALF_UUID_V7_OFFSET_MS=0 ;;
    7) export ALF_UUID_VERSION=7 ALF_UUID_V7_OFFSET_MS=0 ;;
    7top) export ALF_UUID_VERSION=7 ALF_UUID_V7_OFFSET_MS=$(( 0xFFFF00000000 - $(date +%s)*1000 )) ;;
  esac
  docker compose --profile populate run --rm populate > /dev/null 2>&1
  docker compose exec -T postgres psql -U alfresco alfresco -At -F' ' >/tmp/m.out <<SQL
CREATE EXTENSION IF NOT EXISTS pgstattuple;
CHECKPOINT;
SELECT 'RES', '$ph', (SELECT count(*) FROM alf_node), pg_relation_size('store_id'), d.avg_leaf_density, d.leaf_fragmentation, pg_total_relation_size('alf_node') FROM pgstatindex('store_id') d;
SQL
  grep '^RES' /tmp/m.out
done
