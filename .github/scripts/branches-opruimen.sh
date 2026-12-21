#!/usr/bin/env bash
# Branches opruimen (wens van Rene, 19-12-2026): cloudsessies van agents mogen geen branches van anderen weghalen,
# dus doet GitHub het zelf met de rechten van deze workflow.
#  1. Elke branch die helemaal in main zit (compare: niets vooruit) en minstens DAGEN dagen niet veranderde, gaat weg.
#  2. ARCHIEF (alleen bij een run met de hand): branches die niet in main zitten maar af zijn. Die worden eerst bewaard
#     als tag archief/<naam> (terughalen: een branch maken vanaf die tag) en dan weggehaald.
# Nooit: main, publiceren-slot, publiceren-bezig en branches met een open pull request.
# PROEF=1 = alleen tonen wat er zou gebeuren.
# Nodig: GH_TOKEN, REPO (eigenaar/naam); optioneel DAGEN (standaard 3), ARCHIEF (namen, gescheiden door spaties of
# regels), PROEF, GITHUB_STEP_SUMMARY.
set -euo pipefail

: "${REPO:?REPO ontbreekt}"
DAGEN="${DAGEN:-3}"
ARCHIEF="${ARCHIEF:-}"
PROEF="${PROEF:-0}"
SAMENVATTING="${GITHUB_STEP_SUMMARY:-/dev/stdout}"
[[ "$DAGEN" =~ ^[0-9]{1,3}$ ]] || { echo "DAGEN moet een getal zijn" >&2; exit 1; }

VAST='^(main|publiceren-slot|publiceren-bezig)$'
GELDIG='^[A-Za-z0-9._/-]{1,200}$'

enc() { local s="$1"; printf '%s' "${s//\//%2F}"; }

# Branches met een open pull request (ook uit deze repository) blijven staan, en ook de branch waar een open pull
# request op voortbouwt (de basis: weghalen zou die pull request sluiten).
# Lukt die vraag niet, dan stopt alles (liever niets weghalen dan een branch met een pull request).
prlijst=$(mktemp)
gh api --paginate "repos/$REPO/pulls?state=open&per_page=100" --jq '.[]|(select(.head.repo.full_name=="'"$REPO"'")|.head.ref), .base.ref' > "$prlijst"
mapfile -t open_pr < "$prlijst"
heeft_pr() { local b; for b in "${open_pr[@]}"; do [ "$b" = "$1" ] && return 0; done; return 1; }

grens=$(( $(date -u +%s) - DAGEN * 86400 ))
weg=(); bleef=(); fout=(); gearchiveerd=()

# Weghalen alleen als de branch nog op dezelfde commit staat als bij de controle (er kwam intussen niets bij).
haal_weg() {
  local b="$1" sha="$2" nu
  if [ "$PROEF" = "1" ]; then return 0; fi
  nu=$(gh api "repos/$REPO/git/ref/heads/$b" --jq .object.sha) || return 1
  [ "$nu" = "$sha" ] || return 1
  gh api -X DELETE "repos/$REPO/git/refs/heads/$b" >/dev/null
}

# 1. Samengevoegde branches
branches=()
pagina=1
while :; do
  mapfile -t deel < <(gh api "repos/$REPO/branches?per_page=100&page=$pagina" --jq '.[].name')
  [ "${#deel[@]}" -eq 0 ] && break
  branches+=("${deel[@]}")
  pagina=$((pagina + 1))
  [ "$pagina" -gt 50 ] && break
done
echo "Branches: ${#branches[@]}"

for b in "${branches[@]}"; do
  [[ "$b" =~ $VAST ]] && continue
  [[ "$b" =~ $GELDIG ]] || { bleef+=("$b (vreemde naam)"); continue; }
  if heeft_pr "$b"; then bleef+=("$b (open pull request)"); continue; fi
  if ! info=$(gh api "repos/$REPO/branches/$(enc "$b")" --jq '[.commit.sha, .commit.commit.committer.date]|@tsv' 2>/dev/null); then
    fout+=("$b (lezen lukte niet)"); continue
  fi
  sha="${info%%$'\t'*}"; datum="${info#*$'\t'}"
  if ! vooruit=$(gh api "repos/$REPO/compare/main...$sha" --jq .ahead_by 2>/dev/null); then
    fout+=("$b (vergelijken lukte niet)"); continue
  fi
  [ "$vooruit" = "0" ] || continue          # niet (helemaal) in main: blijft, tenzij met de hand gearchiveerd
  t=$(date -u -d "$datum" +%s 2>/dev/null || date -u +%s)
  if [ "$t" -gt "$grens" ]; then bleef+=("$b (recent)"); continue; fi
  if haal_weg "$b" "$sha"; then weg+=("$b"); else fout+=("$b (weghalen lukte niet of er kwam iets bij)"); fi
done

# 2. Met de hand: archiveren en weghalen
set -f                                       # geen * of ? uitvouwen in de namen
for b in $ARCHIEF; do
  [[ "$b" =~ $GELDIG ]] && ! [[ "$b" =~ $VAST ]] && [[ "$b" != *..* ]] || { fout+=("$b (niet toegestaan)"); continue; }
  if heeft_pr "$b"; then fout+=("$b (open pull request)"); continue; fi
  if ! sha=$(gh api "repos/$REPO/branches/$(enc "$b")" --jq .commit.sha 2>/dev/null); then
    fout+=("$b (bestaat niet)"); continue
  fi
  if [ "$PROEF" != "1" ]; then
    # Let op: bij een fout (404 = nog geen tag) zet gh de foutmelding op stdout, dus alleen een gelukte vraag telt.
    bestaand=$(gh api "repos/$REPO/git/ref/tags/archief/$b" --jq .object.sha 2>/dev/null) || bestaand=""
    if [ -z "$bestaand" ]; then
      gh api -X POST "repos/$REPO/git/refs" -f ref="refs/tags/archief/$b" -f sha="$sha" >/dev/null \
        || { fout+=("$b (tag maken lukte niet)"); continue; }
    elif [ "$bestaand" != "$sha" ]; then
      fout+=("$b (tag archief/$b bestaat al met een andere commit)"); continue
    fi
  fi
  if haal_weg "$b" "$sha"; then gearchiveerd+=("$b → archief/$b (${sha:0:8})"); else fout+=("$b (weghalen lukte niet)"); fi
done

{
  [ "$PROEF" = "1" ] && echo "## Branches opruimen (proef: er is niets weggehaald)" || echo "## Branches opruimen"
  echo
  echo "Weggehaald (helemaal in main, ouder dan $DAGEN dagen): ${#weg[@]}"
  for b in "${weg[@]}"; do echo "- \`$b\`"; done
  if [ "${#gearchiveerd[@]}" -gt 0 ]; then
    echo; echo "Gearchiveerd en weggehaald: ${#gearchiveerd[@]}"
    for b in "${gearchiveerd[@]}"; do echo "- \`$b\`"; done
  fi
  if [ "${#bleef[@]}" -gt 0 ]; then
    echo; echo "Bleef staan (samengevoegd maar recent, of met een open pull request): ${#bleef[@]}"
    for b in "${bleef[@]}"; do echo "- \`$b\`"; done
  fi
  if [ "${#fout[@]}" -gt 0 ]; then
    echo; echo "Niet gelukt: ${#fout[@]}"
    for b in "${fout[@]}"; do echo "- \`$b\`"; done
  fi
} > "$prlijst.uit"
cat "$prlijst.uit"                            # ook in het log, zodat een agent het kan lezen
[ "$SAMENVATTING" = /dev/stdout ] || cat "$prlijst.uit" >> "$SAMENVATTING"

[ "${#fout[@]}" -eq 0 ]
