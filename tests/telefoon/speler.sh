#!/usr/bin/env bash
# Telefoontest, onderdeel speler: start in de emulator een aflevering in de podcastspeler en legt vast
#  - hoe lang het starten duurt (de regel "start: …" uit het logboek van de app);
#  - of de volumeknoppen het volume veranderen buiten Tools, met het scherm uit en op het vergrendelscherm.
# Alleen vastleggen (regels in het metingenbestand): dit laat de telefoontest nooit falen. Heeft root nodig
# (adb root: de dienst is niet van buitenaf te starten); zonder root slaat het zichzelf over.
#
#   tests/telefoon/speler.sh <pakket> <uitmap> <metingenbestand>
set -uo pipefail
PKG=$1; UIT=$2; METINGEN=$3
POORT=${POORT:-8765}
meet() { echo "$*" | tee -a "$METINGEN"; }
sh_() { timeout 20 adb shell "$@" 2>/dev/null | tr -d '\r'; }

timeout 20 adb root >/dev/null 2>&1 || true
timeout 30 adb wait-for-device >/dev/null 2>&1 || true
if [ "$(sh_ id -u)" != 0 ]; then meet "speler: overgeslagen (geen root in deze emulator)"; exit 0; fi

# Een geluidsbestand van tien minuten (stille toon) op de bouwmachine; de emulator bereikt die op 10.0.2.2
WERK=$(mktemp -d)
python3 - "$WERK/proef.wav" <<'PY'
import math, struct, sys, wave
w = wave.open(sys.argv[1], 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(8000)
sec = bytes().join(struct.pack('<h', int(600 * math.sin(2 * math.pi * 220 * i / 8000))) for i in range(8000))
for _ in range(600): w.writeframes(sec)
w.close()
PY
( cd "$WERK" && exec python3 -m http.server "$POORT" --bind 127.0.0.1 >/dev/null 2>&1 ) &
SERVER=$!
trap 'kill $SERVER 2>/dev/null; rm -rf "$WERK"' EXIT
sleep 1

SDK=$(sh_ getprop ro.build.version.sdk)
START=start-foreground-service; [ "${SDK:-0}" -lt 26 ] && START=startservice
# De sessie van de speler in dumpsys media_session: toestand (3 = speelt), soort volume en het niveau
sessie() {
  sh_ dumpsys media_session > "$UIT/speler-sessie.txt"
  python3 - "$UIT/speler-sessie.txt" <<'PY'
import re, sys
t = open(sys.argv[1], encoding='utf-8', errors='replace').read()
i = t.find('RenesPodcast')
blok = t[i:i + 2500] if i >= 0 else ''
def een(p):
    m = re.search(p, blok); return m.group(1) if m else '-'
def getal(v):  # "PLAYING(3)" of "3"
    m = re.search(r'(\d+)', v); return m.group(1) if m else '-'
print(getal(een(r'state=(?:PlaybackState \{)?state=([A-Z_]*\(?\d+\)?)')), een(r'volumeType=(\w+)'), een(r'max=(\d+)'), een(r'current=(-?\d+)'))
PY
}
muziek() { sh_ media volume --stream 3 --get | sed -n 's/.*volume is \([0-9]*\).*/\1/p' | head -1; }
stand() { set -- $(sessie); echo "${4:--}/$(muziek)"; }   # fijn niveau van de sessie / stap van Android

speel() {  # speel <sleutel>: start de aflevering en wacht tot hij speelt; drukt de wachttijd in ms af (of -)
  local x t0 t
  x='{"ep":{"key":"'"$1"'","title":"Proef","url":"http://10.0.2.2:'"$POORT"'/proef.wav","dur":600},"pod":{}}'
  t0=$(date +%s%3N)
  timeout 20 adb shell "am $START -n $PKG/.PodcastService -a play --es x '$x'" > "$UIT/speler-am.txt" 2>&1 || true
  for _ in $(seq 1 60); do
    set -- $(sessie)
    if [ "${1:-}" = 3 ]; then t=$(( $(date +%s%3N) - t0 )); echo "$t"; return 0; fi
    sleep 0.5
  done
  echo -; return 1
}
# Een druk op een echte volumeknop (via de emulator: "input keyevent" telt met het scherm uit niet als een echte knop,
# Android geeft zo'n nagebootste toets dan niet aan de mediasessie). Lukt dat niet: toch input keyevent, en dat zeggen.
ECHT=ja
knop() {
  local naam=KEY_VOLUMEUP; [ "$1" = 25 ] && naam=KEY_VOLUMEDOWN
  if [ "$ECHT" = ja ] && timeout 10 adb emu event send "EV_KEY:$naam:1" "EV_KEY:$naam:0" 2>&1 | grep -q OK; then return 0; fi
  ECHT=nee; timeout 10 adb shell input keyevent "$1" >/dev/null 2>&1
}
druk() {  # druk <wat> <toetscode> <aantal>: voor en na
  local voor na
  voor=$(stand)
  for _ in $(seq 1 "$3"); do knop "$2"; sleep 0.7; done
  na=$(stand)
  [ "$voor" != "$na" ] && uit=werkt || uit="GEEN VERANDERING"
  meet "speler volumeknoppen $1: $voor -> $na ($uit)"
}

sh_ input keyevent 3 >/dev/null   # naar het startscherm: Tools is niet in beeld
t=$(speel e00000000000000a1) || {
  meet "speler: de aflevering ging niet spelen"
  # Waarom niet: in de uitvoer van de run (alleen deze emulator, verzonnen aflevering)
  echo "-- am:"; head -c 600 "$UIT/speler-am.txt"; echo
  echo "-- sessies:"; grep -n -i -A12 'RenesPodcast' "$UIT/speler-sessie.txt" | head -40
  echo "-- sessie-uitkomst: $(sessie)"
  echo "-- logcat:"; timeout 20 adb logcat -d 2>/dev/null | grep -i -E 'PodcastService|MediaPlayer|NuPlayer|GenericSource|ActivityManager.*(tools|Podcast)|AndroidRuntime' | tail -25 | cut -c1-300
  exit 0
}
set -- $(sessie)
meet "speler start (koud, stream): ${t} ms tot spelen; volume van de sessie: soort ${2:--} (2 of REMOTE = eigen knoppen), hoogste ${3:--}"
sleep 2
druk "buiten Tools, omhoog" 24 3
druk "buiten Tools, omlaag" 25 2
# Scherm uit
sh_ input keyevent 223 >/dev/null; sleep 2
meet "speler scherm: $(sh_ dumpsys power | sed -n 's/.*mWakefulness=\([A-Za-z]*\).*/\1/p' | head -1)"
druk "scherm uit, omhoog" 24 3
druk "scherm uit, omlaag" 25 2
# Vergrendelscherm (scherm aan, niet ontgrendeld); met een pincode waar dat kan
if [ "${SDK:-0}" -ge 26 ]; then sh_ locksettings set-pin 1234 >/dev/null; fi
sh_ input keyevent 223 >/dev/null; sleep 1; sh_ input keyevent 224 >/dev/null; sleep 2
meet "speler vergrendelscherm: $(sh_ dumpsys window | grep -o -i -E '(isKeyguardShowing|mShowingLockscreen|KeyguardShowing|mKeyguardShowing)=(true|false)' | head -2 | tr '\n' ' ')"
druk "vergrendelscherm, omhoog" 24 3
druk "vergrendelscherm, omlaag" 25 2
set -- $(sessie); meet "speler na de knoppen: toestand ${1:--} (3 = speelt nog)"
meet "speler knoppen: $([ "$ECHT" = ja ] && echo 'als echte knop (emulator)' || echo 'nagebootst met input keyevent: met het scherm uit zegt dat niets')"
# Tweede start (de dienst draait al): een andere aflevering
t=$(speel e00000000000000a2) && meet "speler start (warm, stream): ${t} ms tot spelen"
# Wat de app zelf mat
sh_ "grep -rh 'start: ' /data/data/$PKG/files/ 2>/dev/null | tail -3" | sed 's/^/speler logboek: /' | tee -a "$METINGEN"
[ "${SDK:-0}" -ge 26 ] && sh_ locksettings clear --old 1234 >/dev/null
exit 0
