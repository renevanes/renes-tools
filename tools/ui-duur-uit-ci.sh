#!/usr/bin/env bash
# Maakt tests/ui/duur.txt uit de tijden van een run op GitHub (Bouwen en testen, Interfacetests of Publiceren), zodat
# UI_DEEL de interfacetests eerlijk over de vier machines verdeelt. Gebruik: tools/ui-duur-uit-ci.sh <run-id>
# Alleen als elke interfacetest een tijd heeft (een run met UI_ALLEEN of een mislukt deel telt niet).
set -euo pipefail
cd "$(dirname "$0")/.."
RUN=${1:-}
[[ $RUN =~ ^[0-9]+$ ]] || { echo "Gebruik: $0 <run-id>"; exit 2; }
REPO=${GITHUB_REPOSITORY:-renevanes/renes-tools}
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
gh api "repos/$REPO/actions/runs/$RUN/jobs?per_page=100" \
  --jq '.jobs[] | select(.name | test("Interfacetests")) | select(.conclusion == "success") | .id' > "$TMP/taken"
[ -s "$TMP/taken" ] || { echo "Geen geslaagde interfacetests in run $RUN"; exit 1; }
while read -r taak; do
  gh api "repos/$REPO/actions/jobs/$taak/logs" | sed -nE 's/^[^ ]+ ui-duur: ([0-9]+) ([A-Za-z0-9._-]+\.test\.js)\r?$/\1 \2/p'
done < "$TMP/taken" | sort -k2,2 -u | sort -k1,1nr -k2,2 > "$TMP/duur"
verwacht=$(find tests/ui -maxdepth 1 -name '*.test.js' | wc -l)
gevonden=$(wc -l < "$TMP/duur")
[ "$gevonden" = "$verwacht" ] || { echo "Run $RUN heeft $gevonden van de $verwacht tijden (UI_ALLEEN of een deel mislukt?); niets veranderd"; exit 1; }
{ echo "# Duur per interfacetest in seconden, gemeten op GitHub (run $RUN, 12 tegelijk op 4 kernen per deel). run-ui.sh start de langste eerst; bijwerken: tools/ui-duur-uit-ci.sh <run-id> (of lokaal UI_DUUR_BIJWERKEN=1 ./tests/run-ui.sh)"
  cat "$TMP/duur"; } > tests/ui/duur.txt
echo "Bijgewerkt: tests/ui/duur.txt ($gevonden tests uit run $RUN)"
