#!/usr/bin/env bash
# De APK als bijlage in de release "app" van deze repository (zie AGENTS.md, "Publiceren").
#
#   tools/publicatie-apk.sh voor <apk> <update.json>   vóór de push naar main: uploaden (of al aanwezig) en controleren
#                                                      dat hij via apkUrl te downloaden is met hetzelfde controlegetal
#   tools/publicatie-apk.sh na <apk> <update.json>     ná de push: de vaste kopie Renes-Tools.apk vervangen (voor de
#                                                      downloadlink in README en het noodplan) en oude bijlagen opruimen
#
# De telefoon volgt alleen apkUrl van de vorm .../releases/download/app/Renes-Tools-<code>-<12 hex>.apk en controleert
# apkSha256 uit de ondertekende updatelijst; deze bijlage is dus alleen een downloadplek, geen vertrouwensbron.
# PUBLICATIE_GH (standaard gh) en PUBLICATIE_HAAL (standaard curl) zijn te vervangen in tests (tests/publicatie-apk.sh).
set -euo pipefail
GH=${PUBLICATIE_GH:-gh}
HAAL=${PUBLICATIE_HAAL:-curl}
REPO=${PUBLICATIE_REPO:-renevanes/renes-tools}
TAG=app
BEWAAR=${PUBLICATIE_BEWAAR:-20}
WACHT=${PUBLICATIE_WACHT:-5}
VAST=Renes-Tools.apk

[ "$#" -eq 3 ] || { echo "Gebruik: publicatie-apk.sh voor|na <apk> <update.json>" >&2; exit 1; }
stap=$1; apk=$2; lijst=$3
[ -f "$apk" ] && [ -f "$lijst" ] || { echo "APK of updatelijst ontbreekt" >&2; exit 1; }

veld(){ python3 -c 'import json,sys; v=json.load(open(sys.argv[1])).get(sys.argv[2], ""); print(v)' "$lijst" "$1"; }
sha=$(sha256sum "$apk" | cut -c1-64)
[ "$sha" = "$(veld apkSha256)" ] || { echo "De APK hoort niet bij de updatelijst (controlegetal)" >&2; exit 1; }
url=$(veld apkUrl)
prefix="https://github.com/$REPO/releases/download/$TAG/"
naam=${url#"$prefix"}
[[ $url == "$prefix"* && $naam =~ ^Renes-Tools-[0-9]{1,9}-[0-9a-f]{12}\.apk$ ]] || { echo "apkUrl in de updatelijst heeft niet de vaste vorm" >&2; exit 1; }
[ "$naam" = "Renes-Tools-$(veld versionCode)-${sha:0:12}.apk" ] || { echo "apkUrl past niet bij versiecode en controlegetal" >&2; exit 1; }

# De release (wordt de eerste keer gemaakt, op main; niet als "latest", zodat andere releases hun plek houden)
release_id(){
  local id
  if id=$("$GH" api "repos/$REPO/releases/tags/$TAG" --jq .id 2>/dev/null) && [[ $id =~ ^[0-9]+$ ]]; then echo "$id"; return; fi
  "$GH" api -X POST "repos/$REPO/releases" -f tag_name="$TAG" -f target_commitish=main -f name="App (APK)" \
    -f body="Downloadplek van de app. Telefoons controleren elke download met het controlegetal uit de ondertekende update/update.json." \
    -f make_latest=false --jq .id
}
# Alle bijlagen als regels "id<TAB>naam<TAB>grootte<TAB>toestand"; een fout bij het lezen = fout (geen lege lijst)
bijlagen(){
  local p=1 regels
  while :; do
    regels=$("$GH" api "repos/$REPO/releases/$1/assets?per_page=100&page=$p" --jq '.[] | [.id, .name, .size, .state] | @tsv') || return 1
    [ -n "$regels" ] || break
    printf '%s\n' "$regels"
    [ "$(printf '%s\n' "$regels" | wc -l)" -lt 100 ] && break
    p=$((p+1))
  done
}
upload(){ # release-id, bestand, naam
  "$GH" api -X POST "https://uploads.github.com/repos/$REPO/releases/$1/assets?name=$3" \
    -H "Content-Type: application/vnd.android.package-archive" --input "$2" --jq .id
}

RID=$(release_id)
[[ $RID =~ ^[0-9]+$ ]] || { echo "Release $TAG niet gevonden en niet te maken" >&2; exit 1; }

weg_id(){ "$GH" api -X DELETE "repos/$REPO/releases/assets/$1" > /dev/null; }
if [ "$stap" = voor ]; then
  grootte=$(stat -c %s "$apk")
  tmp=$(mktemp); trap 'rm -f "$tmp"' EXIT
  # Wat een telefoon krijgt: via het openbare adres (GitHub stuurt door), hetzelfde controlegetal. Even wachten mag.
  te_downloaden(){
    local poging
    for poging in 1 2 3 4 5 6; do
      if "$HAAL" -fsSL --retry 2 -o "$tmp" "$url" 2>/dev/null && [ "$(sha256sum "$tmp" | cut -c1-64)" = "$sha" ]; then return 0; fi
      [ "$poging" -lt 6 ] && sleep "$WACHT"
    done
    return 1
  }
  for ronde in 1 2; do
    alles=$(bijlagen "$RID") || { echo "Bijlagen van de release niet te lezen" >&2; exit 1; }
    bestaand=$(printf '%s\n' "$alles" | awk -F'\t' -v n="$naam" '$2 == n')
    if [ -n "$bestaand" ] && [ "$(printf '%s\n' "$bestaand" | cut -f3,4)" != "$grootte"$'\t'uploaded ]; then
      # Een afgebroken of andere upload met dezelfde naam: weg, en opnieuw
      echo "Bijlage $naam staat er half of anders; opnieuw uploaden"
      printf '%s\n' "$bestaand" | cut -f1 | while read -r id; do weg_id "$id"; done
      bestaand=""
    fi
    if [ -n "$bestaand" ]; then
      echo "Bijlage $naam staat er al (opnieuw geprobeerd); controleren"
    else
      upload "$RID" "$apk" "$naam" > /dev/null
      echo "Bijlage $naam geüpload"
    fi
    if te_downloaden; then echo "Bijlage te downloaden en controlegetal klopt"; exit 0; fi
    [ "$ronde" = 1 ] || break
    # Niet goed te downloaden: één keer weghalen en opnieuw (anders blijft elke volgende poging hierop hangen)
    echo "Bijlage $naam niet goed te downloaden; weghalen en opnieuw"
    alles=$(bijlagen "$RID") || { echo "Bijlagen van de release niet te lezen" >&2; exit 1; }
    printf '%s\n' "$alles" | awk -F'\t' -v n="$naam" '$2 == n {print $1}' | while read -r id; do weg_id "$id"; done
  done
  echo "De bijlage $naam is niet (goed) te downloaden; niet gepubliceerd" >&2; exit 1
fi

[ "$stap" = na ] || { echo "Onbekende stap: $stap" >&2; exit 1; }
alles=$(bijlagen "$RID") || { echo "Bijlagen van de release niet te lezen" >&2; exit 1; }
# Vaste kopie: eerst de nieuwe onder een tijdelijke naam, dan de oude weg en de nieuwe hernoemen (korte onderbreking).
# Tijdelijke kopieën van eerder (een run die halverwege stopte) gaan ook weg.
tijdelijk="Renes-Tools-nieuw-${sha:0:12}.apk"
printf '%s\n' "$alles" | awk -F'\t' '$2 ~ /^Renes-Tools-nieuw-[0-9a-f]+\.apk$/ {print $1}' | while read -r id; do weg_id "$id"; done
nieuw=$(upload "$RID" "$apk" "$tijdelijk")
[[ $nieuw =~ ^[0-9]+$ ]] || { echo "Vaste kopie uploaden mislukt" >&2; exit 1; }
printf '%s\n' "$alles" | awk -F'\t' -v n="$VAST" '$2 == n {print $1}' | while read -r id; do weg_id "$id"; done
"$GH" api -X PATCH "repos/$REPO/releases/assets/$nieuw" -f name="$VAST" > /dev/null
echo "Vaste kopie $VAST bijgewerkt"
# Opruimen: alleen de nieuwste $BEWAAR versies (op versiecode); de bijlage van deze versie blijft altijd
weg=$(printf '%s\n' "$alles" | awk -F'\t' '$2 ~ /^Renes-Tools-[0-9]+-[0-9a-f]+\.apk$/ { split($2, d, "-"); print d[3] "\t" $1 "\t" $2 }' \
  | sort -t$'\t' -k1,1nr | tail -n +$((BEWAAR+1)) | awk -F'\t' -v n="$naam" '$3 != n {print $2}')
aantal=0
for id in $weg; do weg_id "$id"; aantal=$((aantal+1)); done
echo "Oude bijlagen opgeruimd: $aantal"
