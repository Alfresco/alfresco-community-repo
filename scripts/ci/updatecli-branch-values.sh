#!/usr/bin/env bash
# Writes the updatecli values for one release branch.
# Each component stays on the minor version the branch uses today and never goes back.
# If the branch is on a GA version, only newer GA patches are allowed.
# If it is on an -A.N version, newer -A.N versions and the GA are allowed too,
# the same way we bump these branches by hand.
# Usage: updatecli-branch-values.sh <branch-checkout-dir> <output-file>
set -euo pipefail

SRC="$1"
OUT="$2"

pom_property() {
  sed -n "s|.*<$1>\([^<]*\)</$1>.*|\1|p" "$SRC/pom.xml" | head -n 1
}

env_value() {
  sed -n "s|^$1=||p" "$SRC/packaging/tests/environment/.env" | head -n 1
}

# 5.4.3     gives ">=5.4.3 <5.5.0-0" (GA only)
# 5.5.0-A.3 gives ">=5.5.0-A.3 <5.6.0-0" (GA or -A.N)
# The regex needs a capture group because updatecli's regex/semver filter reads group 1.
version_policy() {
  local id="$1" current="$2" image="${3:-}" regex
  if [[ "$current" =~ ^([0-9]+)\.([0-9]+)\.[0-9]+(-A\.[0-9]+)?$ ]]; then
    regex='^(\d+\.\d+\.\d+)$'
    if [ -n "${BASH_REMATCH[3]}" ]; then
      regex='^(\d+\.\d+\.\d+(-A\.\d+)?)$'
    fi
    printf '%s:\n  version: ">=%s <%s.%s.0-0"\n  regex: '\''%s'\''\n' \
      "$id" "$current" "${BASH_REMATCH[1]}" "$((BASH_REMATCH[2] + 1))" "$regex"
  else
    echo "Unsupported version '$current' for $id" >&2
    exit 1
  fi
  if [ -n "$image" ]; then
    printf '  image: %s\n' "$image"
  fi
}

{
  version_policy transform-core "$(pom_property dependency.alfresco-transform-core.version)"
  version_policy transform-service "$(pom_property dependency.alfresco-transform-service.version)"
  version_policy search "$(env_value SOLR6_TAG)" docker.io/alfresco/alfresco-search-services
} > "$OUT"
