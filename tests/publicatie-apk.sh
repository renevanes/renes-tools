#!/usr/bin/env bash
# Bewijst tools/publicatie-apk.sh (de APK als bijlage in de release "app") met een nagebootste GitHub:
# uploaden vóór de push, overslaan bij opnieuw proberen, weigeren als de bijlage niet klopt of de lijst niet past,
# en na de push de vaste kopie vervangen en alleen de nieuwste versies bewaren.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
fout(){ echo "✗ $1"; exit 1; }
st=$tmp/github; mkdir -p "$st/a"; echo 100 > "$st/volgende"

# Nagebootste gh: alleen de aanroepen die het script doet
cat > "$tmp/gh" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
st=$GH_STAAT; echo "$*" >> "$st/aanroepen"
nieuw_id(){ local n; n=$(cat "$st/volgende"); echo $((n+1)) > "$st/volgende"; echo "$n"; }
shift # api
methode=GET; [ "${1:-}" = -X ] && { methode=$2; shift 2; }
pad=$1; shift
case "$methode $pad" in
  "GET repos/renevanes/renes-tools/releases/tags/app") [ -f "$st/release" ] && cat "$st/release" || { echo '{"message":"Not Found"}' >&2; exit 1; } ;;
  "POST repos/renevanes/renes-tools/releases") echo 7 > "$st/release"; echo 7 ;;
  "GET repos/renevanes/renes-tools/releases/7/assets?per_page=100&page=1")
    [ -f "$st/leesfout" ] && { echo '{"message":"Server Error"}' >&2; exit 1; }
    for d in "$st"/a/*/; do [ -d "$d" ] || continue
      toestand=uploaded; [ -f "$d/half" ] && toestand=starter
      printf '%s\t%s\t%s\t%s\n' "$(basename "$d")" "$(cat "$d/naam")" "$(stat -c %s "$d/data")" "$toestand"; done ;;
  "GET repos/renevanes/renes-tools/releases/7/assets?per_page=100&page="*) ;;
  "POST https://uploads.github.com/repos/renevanes/renes-tools/releases/7/assets?name="*)
    naam=${pad##*name=}; bestand=""
    while [ $# -gt 0 ]; do [ "$1" = --input ] && bestand=$2; shift; done
    for d in "$st"/a/*/; do [ -d "$d" ] && [ "$(cat "$d/naam")" = "$naam" ] && { echo '{"message":"already_exists"}' >&2; exit 1; }; done
    id=$(nieuw_id); mkdir "$st/a/$id"; echo "$naam" > "$st/a/$id/naam"; cp "$bestand" "$st/a/$id/data"; echo "$id" ;;
  "DELETE repos/renevanes/renes-tools/releases/assets/"*) rm -rf "${st:?}/a/${pad##*/}" ;;
  "PATCH repos/renevanes/renes-tools/releases/assets/"*) echo "${2#name=}" > "$st/a/${pad##*/}/naam" ;;
  *) echo "onverwacht: $methode $pad" >&2; exit 2 ;;
esac
SH
# Nagebootste download: het openbare adres geeft de bijlage met die naam (of de "beschadigde" versie)
cat > "$tmp/curl" <<'SH'
#!/usr/bin/env bash
st=$GH_STAAT; uit=""; url=""
while [ $# -gt 0 ]; do case $1 in -o) uit=$2; shift ;; https://*) url=$1 ;; esac; shift; done
naam=${url##*/}
for d in "$st"/a/*/; do
  [ -d "$d" ] && [ "$(cat "$d/naam")" = "$naam" ] || continue
  cp "$d/data" "$uit"; { [ -f "$st/beschadigd" ] || [ -f "$d/kapot" ]; } && echo x >> "$uit"; exit 0
done
exit 22
SH
chmod +x "$tmp/gh" "$tmp/curl"
export GH_STAAT=$st PUBLICATIE_GH=$tmp/gh PUBLICATIE_HAAL=$tmp/curl PUBLICATIE_WACHT=0 PUBLICATIE_BEWAAR=3
apk_script=$root/tools/publicatie-apk.sh

maak(){ # versiecode -> apk en lijst in $tmp/v<code>
  local d=$tmp/v$1; mkdir -p "$d"; echo "app $1" > "$d/app.apk"
  local sha; sha=$(sha256sum "$d/app.apk" | cut -c1-64)
  printf '{"versionCode": %s, "apkSha256": "%s", "apkUrl": "https://github.com/renevanes/renes-tools/releases/download/app/Renes-Tools-%s-%s.apk"}\n' "$1" "$sha" "$1" "${sha:0:12}" > "$d/update.json"
}
namen(){ for d in "$st"/a/*/; do [ -d "$d" ] && cat "$d/naam"; done | sort; }

maak 10
"$apk_script" voor "$tmp/v10/app.apk" "$tmp/v10/update.json" > /dev/null || fout "eerste upload"
[ -f "$st/release" ] || fout "release niet gemaakt"
[ "$(namen | grep -c '^Renes-Tools-10-')" = 1 ] || fout "bijlage van versie 10 ontbreekt"
uit=$("$apk_script" voor "$tmp/v10/app.apk" "$tmp/v10/update.json") || fout "opnieuw proberen mislukt"
[[ $uit == *"staat er al"* ]] || fout "opnieuw proberen hoort niet opnieuw te uploaden"
[ "$(grep -c '^api -X POST https://uploads' "$st/aanroepen")" = 1 ] || fout "dubbel geüpload"
"$apk_script" na "$tmp/v10/app.apk" "$tmp/v10/update.json" > /dev/null || fout "na versie 10"
namen | grep -qx 'Renes-Tools.apk' || fout "vaste kopie ontbreekt"
cmp -s "$tmp/v10/app.apk" "$(grep -lx 'Renes-Tools.apk' "$st"/a/*/naam | xargs dirname)/data" || fout "vaste kopie is niet versie 10"

for v in 11 12 13 14; do
  maak $v
  "$apk_script" voor "$tmp/v$v/app.apk" "$tmp/v$v/update.json" > /dev/null || fout "upload $v"
  "$apk_script" na "$tmp/v$v/app.apk" "$tmp/v$v/update.json" > /dev/null || fout "na $v"
done
[ "$(namen | grep -c '^Renes-Tools-[0-9]')" = 3 ] || { namen; fout "niet precies de nieuwste 3 bewaard"; }
if ! namen | grep -q '^Renes-Tools-14-' || ! namen | grep -q '^Renes-Tools-12-' || namen | grep -q '^Renes-Tools-11-'; then fout "verkeerde versies bewaard"; fi
[ "$(namen | grep -cx 'Renes-Tools.apk')" = 1 ] || fout "precies één vaste kopie"
cmp -s "$tmp/v14/app.apk" "$(grep -lx 'Renes-Tools.apk' "$st"/a/*/naam | xargs dirname)/data" || fout "vaste kopie is niet de nieuwste"

# Een bijlage die niet goed te downloaden is: geen publicatie
maak 15; touch "$st/beschadigd"
if "$apk_script" voor "$tmp/v15/app.apk" "$tmp/v15/update.json" > /dev/null 2>&1; then fout "beschadigde download toegelaten"; fi
rm -f "$st/beschadigd"
# Een half geüploade of kapotte bijlage met dezelfde naam (afgebroken eerdere poging): weg en opnieuw, niet vastlopen
maak 20
"$apk_script" voor "$tmp/v20/app.apk" "$tmp/v20/update.json" > /dev/null || fout "upload 20"
d20=$(grep -l '^Renes-Tools-20-' "$st"/a/*/naam | xargs dirname); touch "$d20/half"
"$apk_script" voor "$tmp/v20/app.apk" "$tmp/v20/update.json" > /dev/null || fout "halve bijlage niet vervangen"
[ -d "$d20" ] && fout "halve bijlage bleef staan"
d20=$(grep -l '^Renes-Tools-20-' "$st"/a/*/naam | xargs dirname); touch "$d20/kapot"
"$apk_script" voor "$tmp/v20/app.apk" "$tmp/v20/update.json" > /dev/null || fout "kapotte bijlage niet vervangen"
[ "$(grep -l '^Renes-Tools-20-' "$st"/a/*/naam | wc -l)" = 1 ] || fout "na vervangen niet precies één bijlage van 20"
# Bijlagen niet te lezen: duidelijk stoppen, niets uploaden
touch "$st/leesfout"; voor_uploads=$(grep -c '^api -X POST https://uploads' "$st/aanroepen")
if "$apk_script" voor "$tmp/v20/app.apk" "$tmp/v20/update.json" > /dev/null 2>&1; then fout "leesfout genegeerd (voor)"; fi
if "$apk_script" na "$tmp/v20/app.apk" "$tmp/v20/update.json" > /dev/null 2>&1; then fout "leesfout genegeerd (na)"; fi
[ "$(grep -c '^api -X POST https://uploads' "$st/aanroepen")" = "$voor_uploads" ] || fout "bij een leesfout toch geüpload"
rm -f "$st/leesfout"
# Een tijdelijke kopie van een run die halverwege stopte, ruimt de volgende run op
mkdir "$st/a/999"; echo Renes-Tools-nieuw-abcdef012345.apk > "$st/a/999/naam"; echo oud > "$st/a/999/data"
"$apk_script" na "$tmp/v20/app.apk" "$tmp/v20/update.json" > /dev/null || fout "na 20"
if namen | grep -q '^Renes-Tools-nieuw-'; then fout "tijdelijke kopie bleef staan"; fi

# Een lijst die niet bij de APK past, of een ander adres: weigeren vóór er iets gebeurt
maak 16; echo anders > "$tmp/v16/app.apk"
if "$apk_script" voor "$tmp/v16/app.apk" "$tmp/v16/update.json" > /dev/null 2>&1; then fout "APK die niet bij de lijst past toegelaten"; fi
maak 17; sed -i 's#renevanes/renes-tools/releases/download/app#iemand/anders/releases/download/app#' "$tmp/v17/update.json"
if "$apk_script" voor "$tmp/v17/app.apk" "$tmp/v17/update.json" > /dev/null 2>&1; then fout "ander adres toegelaten"; fi
maak 18; sed -i 's#Renes-Tools-18-#Renes-Tools-19-#' "$tmp/v18/update.json"
if "$apk_script" voor "$tmp/v18/app.apk" "$tmp/v18/update.json" > /dev/null 2>&1; then fout "naam die niet bij de versie past toegelaten"; fi
if namen | grep -q '^Renes-Tools-1[678]-'; then fout "geweigerde lijst toch geüpload"; fi

# publish.sh: de bijlage komt vóór de push naar main, de vaste kopie erna
awk '/publicatie-apk.sh voor/{v=NR} /publicatie-push.sh "\$BASE"/{p=NR} /publicatie-apk.sh na/{n=NR} END{exit !(v && p && n && v < p && p < n)}' "$root/publish.sh" \
  || fout "publish.sh: volgorde upload, push, vaste kopie klopt niet"
# De APK staat alleen in de release, niet in git: build.sh noemt hem niet als "apk" en git negeert hem
if grep -q '"apk":' "$root/build.sh"; then fout "build.sh zet nog \"apk\" in de updatelijst"; fi
(cd "$root" && git check-ignore -q update/Renes-Tools.apk) || fout "update/Renes-Tools.apk wordt niet genegeerd door git"
grep -q 'git rm -q -f --cached --ignore-unmatch -- update/Renes-Tools.apk' "$root/tools/publicatie-samenvoegen.sh" || fout "samenvoegen kan de APK terugzetten in git"
grep -B3 'git add -A -- VERSION changelog.json update' "$root/publish.sh" | grep -q 'git rm -q --cached --ignore-unmatch -- update/Renes-Tools.apk' || fout "publish.sh kan de APK terugzetten in git"
grep -q 'PUBLICATIE_BEWAAR:-5}' "$apk_script" || fout "standaard niet de laatste 5 versies bewaard"
echo "Publicatie van de APK in de release geslaagd: uploaden vóór de push, controle, vaste kopie en opruimen"
