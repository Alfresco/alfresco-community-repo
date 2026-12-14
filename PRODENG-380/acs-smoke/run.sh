#!/bin/bash
# Usage: ./run.sh <4|7> <nodes>   Seeds a fresh PG18 with the ACS schema, then prints size metrics.
set -e
cd "$(dirname "$0")"
V=${1:?4 or 7}; N=${2:-10000}
sed "s/__N__/$N/; s|<DBPASS>|${POSTGRES_PASSWORD:-alfresco}|" config.template.json > config.json
docker compose down -v >/dev/null 2>&1
docker compose up -d --wait postgres
export ALF_UUID_VERSION=$V
S=$(date +%s)
docker compose --profile populate run --rm populate 2>&1 | tail -15
echo "populate wall secs: $(( $(date +%s) - S ))"
docker compose exec -T postgres psql -U alfresco alfresco -v ON_ERROR_STOP=1 <<SQL
CREATE EXTENSION IF NOT EXISTS pgstattuple;
CHECKPOINT;
SELECT count(*) nodes, min(uuid), max(uuid), count(*) FILTER (WHERE substr(uuid,15,1)='$V') ver_ok FROM alf_node;
SELECT indexrelname, pg_size_pretty(pg_relation_size(indexrelid)) size FROM pg_stat_user_indexes WHERE relname='alf_node' ORDER BY pg_relation_size(indexrelid) DESC;
SELECT avg_leaf_density, leaf_fragmentation FROM pgstatindex('store_id');
SELECT pg_size_pretty(pg_total_relation_size('alf_node')) alf_node_total, version();
SQL
