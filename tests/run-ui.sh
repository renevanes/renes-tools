#!/usr/bin/env bash
# Draait alle interfacetests (Playwright, telefoonformaat 390x844, licht en donker).
# De interface draait met een nagebootste Android-brug (window.Android ontbreekt in de browser).
# Vereist: node + playwright (npm i playwright) met Chromium.
#
# Sneller en minder wankel:
#  - tests draaien naast elkaar (UI_JOBS, standaard 3 per processorkern, hooguit 12): ze wachten vooral,
#    de processor doet weinig;
#  - de langste tests beginnen eerst (tests/ui/duur.txt; bijwerken met UI_DUUR_BIJWERKEN=1), zodat er aan het eind
#    niet nog één lange test in zijn eentje loopt; nieuwe tests tellen als 30 s;
#  - mislukt een test, dan nog één keer, met alle vaste wachttijden twee keer zo lang (UI_WACHT). Slaagt hij dan,
#    dan staat er "↻" bij: dat is een wankele test (te krappe wachttijd), niet iets wat stuk is, maar wel iets om
#    te verbeteren. Mislukt hij twee keer, dan is het echt mis.
#  - UI_WACHT=1.5 ./tests/run-ui.sh maakt alle wachttijden langer (bijv. op een trage machine).
#  - UI_DEEL=2/4 draait alleen deel 2 van 4 (in CI elk deel op een eigen machine, tegelijk). De verdeling is vast en
#    eerlijk naar duur (tests/ui/duur.txt; langste eerst naar het deel met de minste tijd); de controles vooraf
#    (brug, manifest, adressen, logboek) draait alleen deel 1. Samen zijn alle delen precies alle tests.
#  - UI_ALLEEN=vangnet draait alleen een paar starttests (Publiceren); UI_ALLEEN=versie draait alleen de tests die versienummer en wijzigingslog gebruiken (zie hieronder; publish.sh).
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
DEEL=${UI_DEEL:-1/1}
[[ $DEEL =~ ^([1-9][0-9]?)/([1-9][0-9]?)$ ]] && [ "${BASH_REMATCH[1]}" -le "${BASH_REMATCH[2]}" ] || { echo "UI_DEEL moet k/n zijn (bijv. 2/4), niet '$DEEL'"; exit 1; }
DEEL_K=${BASH_REMATCH[1]}; DEEL_N=${BASH_REMATCH[2]}
if [ "$DEEL_K" = 1 ]; then
  python3 tools/check-bridge.py || exit 1
  # Manifest: elke toestemming en elk geëxporteerd onderdeel met een reden (tests/manifest/lijst.json)
  python3 tests/manifest/controle.py --zelftest && python3 tests/manifest/controle.py || exit 1
  # Vaste adressen in de code van de app via https (uitzonderingen met een reden in tests/adressen/lijst.json)
  python3 tests/adressen/controle.py --zelftest && python3 tests/adressen/controle.py || exit 1
  # De kern (kern/) kent de app niet en heeft een eigen versie (kern/LEESMIJ.md)
  python3 tests/kern/controle.py --zelftest && python3 tests/kern/controle.py || exit 1
  # Modulebladen (modules/*.json): elk onderdeel, elke klasse en elke tool hoort bij precies één module
  python3 tests/modules/controle.py --zelftest && python3 tests/modules/controle.py || exit 1
  # Alles wat build.sh in de APK zet, telt mee voor NATIVE_LEVEL (APK_PATHS in publish.sh)
  python3 tests/apk/controle.py --zelftest && python3 tests/apk/controle.py || exit 1
  # De handleiding voor agents (AGENTS.md, docs/agents/) blijft klein, compleet en vindbaar
  python3 tests/handleiding/controle.py --zelftest && python3 tests/handleiding/controle.py || exit 1
  # Interfacetests wachten tot de pagina klaar is, niet op een korte vaste tijd
  python3 tests/wachten/controle.py --zelftest && python3 tests/wachten/controle.py || exit 1
  # Analyse van het foutlogboek (tools/logboek/analyse.py, AGENTS.md "Foutlogboek nalopen")
  python3 -m unittest discover -s tests/logboek -q || exit 1
fi
# Met de test-brug (de app zelf wordt zonder gebouwd)
./tests/ui-pagina.sh || exit 1
CPUS=$(nproc 2>/dev/null || echo 2)
JOBS=${UI_JOBS:-$((CPUS * 3))}
[[ $JOBS =~ ^[0-9]+$ ]] || JOBS=6
[ "$JOBS" -gt 12 ] && JOBS=12
[ "$JOBS" -lt 1 ] && JOBS=1
UI_BASE_WACHT=${UI_WACHT:-1}
[[ $UI_BASE_WACHT =~ ^[0-9]+(\.[0-9]+)?$ ]] || UI_BASE_WACHT=1
export UI_BASE_WACHT
RES=$(mktemp -d) || exit 1
trap 'rm -rf "$RES"' EXIT
export RES PRELOAD="$PWD/tests/ui/_traag.js"

een() {
  local t=$1 n out code total empty poging w start eerst=""
  n=$(basename "$t")
  start=$(date +%s)
  for poging in 1 2; do
    w=$(awk -v a="$UI_BASE_WACHT" -v b="$poging" 'BEGIN{print a*b}')
    out=$(UI_WACHT=$w timeout -k 15 $((300 * poging)) node -r "$PRELOAD" "$t" 2>&1); code=$?
    # Geslaagd = exitcode 0, minstens één "errors []" en geen enkele niet-lege foutenlijst
    # (een lange fout drukt node af als "errors [" + nieuwe regel, dus elke "errors [" moet direct "]" hebben)
    total=$(grep -o "errors \[" <<<"$out" | wc -l); empty=$(grep -o "errors \[\]" <<<"$out" | wc -l)
    if [ $code -eq 0 ] && [ "$empty" -gt 0 ] && [ "$total" -eq "$empty" ]; then
      echo $(( $(date +%s) - start )) > "$RES/$n.duur"
      grep -c '^↪ rust' <<<"$out" > "$RES/$n.rust"
      if [ "$poging" -eq 1 ]; then echo "✓ $n" > "$RES/$n"
      else { echo "↻ $n (slaagde pas bij de tweede poging, met langere wachttijden)"; [ -z "$eerst" ] || echo "$eerst"; } > "$RES/$n"; fi
      echo "· $(head -c 3 "$RES/$n") $n" >&2  # voortgang (met "·" ervoor: telt niet mee in de uitslag)
      return 0
    fi
    # wat er bij de eerste poging misging, ingesprongen onder de ↻-regel: zo is een wankele test na te gaan
    eerst=$({ [ $code -ne 0 ] && echo "exitcode $code"; grep -v "errors \[\]" <<<"$out" | grep -E "errors \[|mislukt|✗|Error|Timeout|^ +'" | head -6; } | cut -c1-200 | sed 's/^/    eerste poging: /')
  done
  { echo "✗ $n"; echo "$out" | tail -25; } > "$RES/$n"
  echo "· ✗ $n" >&2
}
export -f een

# Langste eerst; voortgang gaat naar stderr, de uitslag hieronder (op naam) naar stdout. Bij UI_DEEL: elke test (langste
# eerst) naar het deel met tot nu toe de minste tijd; alle delen rekenen dezelfde verdeling uit.
DUUR=tests/ui/duur.txt
mapfile -t TESTS < <(printf '%s\n' tests/ui/*.test.js \
  | awk 'FILENAME != "-" { if ($1 ~ /^[0-9]+$/) d[$2] = $1; next } { n = $0; sub(/.*\//, "", n); print (n in d ? d[n] : 30), $0 }' "$([ -f "$DUUR" ] && echo "$DUUR" || echo /dev/null)" - \
  | sort -k1,1nr -k2,2 \
  | awk -v k="$DEEL_K" -v n="$DEEL_N" '{ b = 1; for (i = 2; i <= n; i++) if (s[i] < s[b]) b = i; s[b] += $1; if (b == k) print $2 }')
if [ "$DEEL_N" -gt 1 ]; then echo "Deel $DEEL_K van $DEEL_N: ${#TESTS[@]} interfacetests"; fi
# UI_ALLEEN=vangnet: alleen een paar starttests (zie hieronder; Publiceren). UI_ALLEEN=versie: alleen de tests die het versienummer of het wijzigingslog gebruiken (Wat is er nieuw, Versie en
# updates, de taal- en patroontests) plus prestaties (grootte van de pagina). publish.sh doet dat alleen als de bron
# precies gelijk is aan wat de interfacetests apart al helemaal testten (UI_GETEST_BRON). Te weinig gevonden = gewoon alles.
case ${UI_ALLEEN:-} in
  '') ;;
  versie)
    mapfile -t VT < <(for t in "${TESTS[@]}"; do
      { [ "$(basename "$t")" = prestaties.test.js ] || grep -qE 'CHANGELOG|VERSION_(NAME|CODE)|seenVersion|whatsnew|Wat is er nieuw|infoLog|changelog|show\(.info.\)' "$t"; } && echo "$t"; done)
    if [ "${#VT[@]}" -ge 4 ]; then TESTS=("${VT[@]}"); echo "Alleen de versietests: ${#TESTS[@]} interfacetests"
    else echo "Te weinig versietests gevonden (${#VT[@]}): alle interfacetests"; fi ;;
  vangnet)
    # Het vangnet bij elke publicatie (keuze van Rene, 19-12-2026; de rest 3x per dag in Volledige controle): de app
    # start (prestaties), de skin start, en versie en updates werken (zodat een fout vanzelf weer weg te publiceren is).
    VN=(prestaties st start updatelijst update-voortgang update-vanzelf licentie)
    TESTS=(); for n in "${VN[@]}"; do [ -f "tests/ui/$n.test.js" ] || { echo "Vangnettest $n ontbreekt"; exit 1; }; TESTS+=("tests/ui/$n.test.js"); done
    echo "Alleen het vangnet: ${#TESTS[@]} interfacetests (de rest in Volledige controle)" ;;
  *) echo "UI_ALLEEN kent alleen 'versie' en 'vangnet', niet '$UI_ALLEEN'"; exit 1 ;;
esac
printf '%s\0' "${TESTS[@]}" | xargs -0 -P "$JOBS" -n1 bash -c 'een "$1"' _ >/dev/null

fail=0; flaky=0; ok=0; nfail=0
for t in "${TESTS[@]}"; do
  n=$(basename "$t")
  if [ ! -f "$RES/$n" ]; then echo "✗ $n (geen uitslag)"; fail=1; nfail=$((nfail+1)); continue; fi
  cat "$RES/$n"
  case "$(head -c 3 "$RES/$n")" in "✓"*) ok=$((ok+1));; "↻"*) flaky=$((flaky+1));; *) fail=1; nfail=$((nfail+1));; esac
done
echo "Interfacetests: $ok geslaagd, $flaky pas bij de tweede poging, $nfail mislukt ($JOBS tegelijk)"
traag=$(for f in "$RES"/*.duur; do [ -f "$f" ] && echo "$(cat "$f") $(basename "$f" .duur)"; done | sort -k1,1nr -k2,2)
[ -n "$traag" ] && echo "Traagste: $(head -5 <<<"$traag" | awk '{ printf "%s%s (%s s)", (NR == 1 ? "" : ", "), $2, $1 }')"
# page.rust() (tests/ui/_traag.js) gaf het na 8 s op: de test slaagde, maar wacht op iets wat nooit klaar is
opgegeven=$(for f in "$RES"/*.rust; do [ -f "$f" ] && [ "$(cat "$f")" != 0 ] && echo "$(basename "$f" .rust) ($(cat "$f")×)"; done | paste -sd, | sed 's/,/, /g')
[ -n "$opgegeven" ] && echo "page.rust() wachtte tot de grens van 8 s in: $opgegeven"
# Op GitHub (in delen) alle tijden in het log (ingeklapt): tools/ui-duur-uit-ci.sh maakt daar duur.txt van, met de tijden zoals ze
# op de machines van GitHub zijn (die wijken af van een lokale meting, en de verdeling over de delen hangt ervan af).
if [ -n "${GITHUB_ACTIONS:-}" ] && [ "$DEEL_N" -gt 1 ] && [ -z "${UI_ALLEEN:-}" ] && [ -n "$traag" ]; then
  echo "::group::Duur per interfacetest (deel $DEEL_K van $DEEL_N)"
  sed 's/^/ui-duur: /' <<<"$traag"
  echo "::endgroup::"
fi
if [ "${UI_DUUR_BIJWERKEN:-}" = 1 ] && [ $fail = 0 ] && [ "$DEEL_N" = 1 ] && [ -z "${UI_ALLEEN:-}" ]; then
  { echo "# Duur per interfacetest in seconden ($JOBS tegelijk op $CPUS kernen). run-ui.sh start de langste eerst; bijwerken: UI_DUUR_BIJWERKEN=1 ./tests/run-ui.sh"
    echo "$traag"; } > "$DUUR"
  echo "Bijgewerkt: $DUUR"
fi
exit $fail
