#!/usr/bin/env bash
# Bouwen terwijl de emulator downloadt en opstart (Telefoontest en Play-controle).
#   achtergrond.sh start <commando…>  start het commando los op de achtergrond en keert meteen terug
#   achtergrond.sh wacht               wacht tot het klaar is, toont de uitvoer en geeft de afloop door
#   achtergrond.sh mislukt             slaagt alleen als het commando klaar is en mislukte (voor de herkansing)
# Processen die een stap op de achtergrond start, blijven op GitHub tot het einde van de taak doorlopen.
# Er wordt niets minder getest: alleen het wachten op de emulator en het bouwen lopen tegelijk.
set -euo pipefail
ZELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
cd "$(dirname "$0")/../.."
# Buiten build/: ./build.sh begint met een lege build-map.
MAP=${ACHTERGROND_MAP:-/tmp/rt-achtergrond}   # vast: niet elke stap krijgt dezelfde omgeving
LOG=$MAP/uitvoer.log
KLAAR=$MAP/afloop
MAX_WACHT=${ACHTERGROND_MAX_WACHT:-1800}

case "${1:-}" in
  start)
    shift
    [ $# -gt 0 ] || { echo 'achtergrond.sh start: geen commando'; exit 2; }
    mkdir -p "$MAP"
    rm -f "$LOG" "$KLAAR"
    # setsid: los van de stap, zodat het einde van de stap het niet afbreekt.
    setsid bash "$ZELF" _draai "$@" < /dev/null > /dev/null 2>&1 &
    echo "Op de achtergrond gestart: $*"
    ;;
  _draai)
    shift
    code=0
    "$@" > "$LOG" 2>&1 || code=$?
    echo "$code" > "$KLAAR.tmp" && mv "$KLAAR.tmp" "$KLAAR"   # de afloop pas als het commando klaar is
    ;;
  wacht)
    [ -d "$MAP" ] || { echo 'achtergrond.sh wacht: er is niets gestart'; exit 2; }
    t=0
    while [ ! -f "$KLAAR" ]; do
      if [ "$t" -ge "$MAX_WACHT" ]; then echo "Bouwen op de achtergrond is na $MAX_WACHT s nog niet klaar"; tail -n 50 "$LOG" || true; exit 1; fi
      sleep 2; t=$((t + 2))
    done
    echo "== Uitvoer van het bouwen op de achtergrond (na $t s wachten)"
    cat "$LOG"
    code=$(cat "$KLAAR")
    [ "$code" = 0 ] || { echo "Bouwen op de achtergrond mislukt (code $code)"; exit 1; }
    ;;
  mislukt)
    [ -f "$KLAAR" ] && [ "$(cat "$KLAAR")" != 0 ] || exit 1
    echo "== Bouwen op de achtergrond mislukt (code $(cat "$KLAAR")); laatste uitvoer:"
    tail -n 80 "$LOG" || true
    ;;
  *)
    echo 'Gebruik: achtergrond.sh start <commando…> | wacht | mislukt'; exit 2
    ;;
esac
