#!/usr/bin/env bash
# Telefoontest, onderdeel bellen: speelt de podcastspeler door als er gebeld wordt (DoorBellen)? Start een aflevering, laat de
# emulator overgaan, neemt op en hangt op, en kijkt elke halve seconde of de speler speelt en of Android hem op stil zet.
# Rondes: alles aan (mag nooit onderbreken), alles uit (pauzeert en gaat daarna verder), starten midden in een gesprek, en een
# pauze van buiten, zoals een oortje of de telefoon zelf die stuurt: tijdens bellen telt die niet, vlak voor een oproep gaat hij
# vanzelf verder en zonder oproep blijft hij gepauzeerd.
# Alleen vastleggen (regels in het metingenbestand): dit laat de telefoontest nooit falen. Heeft root nodig.
#
#   tests/telefoon/bellen.sh <pakket> <uitmap> <metingenbestand>
set -uo pipefail
PKG=$1; UIT=$2; METINGEN=$3
POORT=${POORT:-8766}
NR=5550123 # een verzonnen nummer
meet() { echo "$*" | tee -a "$METINGEN"; }
sh_() { timeout 20 adb shell "$@" 2>/dev/null | tr -d '\r'; }

timeout 20 adb root >/dev/null 2>&1 || true
timeout 30 adb wait-for-device >/dev/null 2>&1 || true
if [ "$(sh_ id -u)" != 0 ]; then meet "bellen: overgeslagen (geen root in deze emulator)"; exit 0; fi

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
KLAAR=0
opruimen() { # ook als de tijdslimiet ingrijpt: ophangen en de keuzes terug naar standaard
  timeout 10 adb emu gsm cancel $NR >/dev/null 2>&1
  [ "$KLAAR" = 1 ] || keuzes '{}'
  kill "$SERVER" 2>/dev/null; rm -rf "$WERK"
}
trap opruimen EXIT
trap 'exit 0' TERM INT
sleep 1
SDK=$(sh_ getprop ro.build.version.sdk)
START=start-foreground-service; [ "${SDK:-0}" -lt 26 ] && START=startservice

# De keuzes van Doorspelen bij bellen in de instellingen van de speler (de app staat stil)
keuzes() {
  local f=/data/data/$PKG/shared_prefs/player.xml
  sh_ am force-stop "$PKG"
  timeout 20 adb shell "cat $f 2>/dev/null" > "$WERK/player.xml"
  python3 - "$WERK/player.xml" "$1" <<'PY'
import re, sys
from xml.sax.saxutils import escape
p, json = sys.argv[1:]
t = open(p, encoding='utf-8').read().replace('\r', '')
if '<map' not in t: t = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
t = re.sub(r'\s*<string name="bellen">.*?</string>', '', t, flags=re.S).replace('<map />', '<map>\n</map>')
t = t.replace('</map>', '    <string name="bellen">' + escape(json, {'"': '&quot;'}) + '</string>\n</map>')
open(p, 'w', encoding='utf-8').write(t)
PY
  timeout 20 adb push "$WERK/player.xml" /data/local/tmp/player.xml >/dev/null 2>&1
  sh_ "d=/data/data/$PKG/shared_prefs; o=\$(stat -c %u:%g /data/data/$PKG); mkdir -p \$d; cp /data/local/tmp/player.xml $f; chown \$o \$d $f; chmod 771 \$d; chmod 660 $f; restorecon -R \$d; rm /data/local/tmp/player.xml"
}
start_() { # start een aflevering
  timeout 20 adb shell "am $START -n $PKG/.PodcastService -a play --es x '{\"ep\":{\"key\":\"$1\",\"title\":\"Proef\",\"url\":\"http://10.0.2.2:$POORT/proef.wav\",\"dur\":600},\"pod\":{}}'" >/dev/null 2>&1 || true
}
# Eén keer kijken: stand van het geluid, toestand van de sessie (3 = speelt) en of een speler van de app op stil staat
kijk() {
  timeout 20 adb shell "dumpsys audio; echo ==SESSIE; dumpsys media_session; echo ==UID; dumpsys package $PKG | grep -m1 -E 'userId=|appId='" 2>/dev/null | tr -d '\r' > "$UIT/bellen-kijk.txt"
  python3 - "$UIT/bellen-kijk.txt" <<'PY'
import re, sys
t = open(sys.argv[1], encoding='utf-8', errors='replace').read()
audio, _, rest = t.partition('==SESSIE'); sessie, _, uid = rest.partition('==UID')
m = re.search(r'(?:mMode|[Mm]ode)[^\n]{0,60}?(MODE_[A-Z_]+)', audio)
i = sessie.find('RenesPodcast'); blok = sessie[i:i + 2500] if i >= 0 else ''
s = re.search(r'state=(?:PlaybackState \{)?state=[A-Z_]*\(?(\d+)', blok)
u = re.search(r'(?:userId|appId)=(\d+)', uid); u = u.group(1) if u else '?'
spelers = [r for r in audio.split('\n') if 'AudioPlaybackConfiguration' in r and re.search(r'u/pid:' + u + '/', r) and 'state:started' in r]
piid = [re.search(r'piid:(\d+)', r).group(1) for r in spelers]
stil = re.search(r'muted player piids[^\n]*:([^\n]*)', audio)
stil = re.findall(r'\d+', stil.group(1)) if stil else []
def reden(r):  # Android 13+: mutedState per speler (none = niet op stil); de woorden zeggen waarom
    x = re.search(r'mutedState:\s*([A-Za-z ]+)', r)
    w = [y for y in (x.group(1).split() if x else []) if y not in ('none', 'u', 'FormatInfo')]
    return '+'.join(w)
gebruik = re.search(r'usage=(USAGE_\w+)', spelers[0]).group(1) if spelers and re.search(r'usage=(USAGE_\w+)', spelers[0]) else '-'
waarom = (['oproep'] if set(piid) & set(stil) else []) + [x for x in map(reden, spelers) if x]
print(m.group(1) if m else '-', s.group(1) if s else '-', len(spelers) if 'AudioPlaybackConfiguration' in audio else '?', ','.join(waarom) or 'klinkt', gebruik, ','.join(piid) or '-')
PY
}
# volg <wat> <keren>: kijkt een paar keer en vat samen
volg() {
  local r uit=""
  for _ in $(seq 1 "$2"); do r=$(kijk); uit+="$r"$'\n'; sleep 0.4; done
  cp "$UIT/bellen-kijk.txt" "$UIT/bellen-$RONDE-${1// /-}.txt"
  if [ "$RONDE $1" = "alles-aan in gesprek" ]; then # voor in het log: de regels van Android zelf
    grep -E 'AudioPlaybackConfiguration|muted player|faded' "$UIT/bellen-kijk.txt" | grep -v 'state:released' | sort -u | tail -12
    grep -A12 -m1 -- '- STREAM_MUSIC' "$UIT/bellen-kijk.txt"
  fi
  meet "bellen ($RONDE) $1: $(printf '%s' "$uit" | python3 -c '
import sys
r=[x.split() for x in sys.stdin.read().strip().split("\n") if x.strip()]
print("%d van %d keer spelend, %d keer op stil%s; stand %s; gebruik %s; speler %s" % (sum(x[1]=="3" and x[2]!="0" for x in r), len(r), sum(x[3]!="klinkt" for x in r), "".join(" ("+w+")" for w in dict.fromkeys(x[3] for x in r) if w!="klinkt"), " ".join(dict.fromkeys(x[0] for x in r)), " ".join(dict.fromkeys(x[4] for x in r)), " ".join(dict.fromkeys(x[5] for x in r))))')"
}
wacht() { for _ in $(seq 1 30); do [ "$(kijk | cut -d' ' -f2)" = 3 ] && return 0; sleep 0.5; done; meet "bellen ($RONDE): de aflevering ging niet spelen"; return 1; }
gsm() { timeout 10 adb emu gsm "$1" $NR 2>&1 | tr -d '\r' | grep -v '^OK' | head -2; }

oproep() { # een hele oproep: overgaan, opnemen, ophangen
  volg "voor de oproep" 2
  gsm call; volg "het belt" 6
  gsm accept; volg "in gesprek" 6
  gsm cancel; sleep 2; volg "opgehangen" 3
}
sh_ input keyevent 3 >/dev/null
RONDE=alles-aan
keuzes '{"over":true,"gesprek":true,"start":true,"meld":true,"apps":true,"gelijk":true}'; start_ e00000000000000b1; wacht && oproep
RONDE=alles-uit
keuzes '{}'; start_ e00000000000000b2; wacht && oproep
RONDE=starten-in-gesprek
keuzes '{"start":true}'; gsm call; sleep 1; gsm accept; sleep 1; start_ e00000000000000b3; wacht && volg "in gesprek" 4
gsm cancel; sleep 2; volg "opgehangen" 2
RONDE=pauze-van-buiten
# Rechtstreeks naar de sessie van de speler: een gewone mediatoets gaat tijdens een oproep naar de telefoon zelf
druk() { { echo pause; sleep 1; echo q; } | timeout 15 adb shell "if cmd media_session 2>&1 | grep -q monitor; then cmd media_session monitor RenesPodcast; else media monitor RenesPodcast; fi" >/dev/null 2>&1 || true; }
regels() { timeout 10 adb shell "cat /data/data/$PKG/files/crash.log 2>/dev/null" | tr -d '\r' | grep -E "^(pauze|stop|vanzelf|speler stilgezet)" || true; }
aantal() { regels | grep -c 'van buiten' || true; }
pauzeer() { local voor; voor=$(aantal); druk; [ "$(aantal)" -gt "$voor" ] || meet "bellen ($RONDE): de pauze kwam niet aan bij de speler"; }
BEGIN=$(regels | wc -l)
keuzes '{"over":true,"gesprek":true}'; start_ e00000000000000b4
if wacht; then
  gsm call; sleep 2; pauzeer; sleep 1; volg "pauze terwijl het belt" 3
  gsm accept; sleep 2; pauzeer; sleep 1; volg "pauze in gesprek" 3
  gsm cancel; sleep 1; pauzeer; sleep 2; volg "pauze vlak na ophangen" 2
  sleep 8; start_ e00000000000000b4; wacht || true # een pauze kort na een oproep telt niet (NA_MS)
  druk & sleep 0.8; gsm call; wait $!; sleep 3; volg "pauze vlak voor de oproep" 3
  gsm accept; sleep 10; pauzeer; sleep 1; volg "pauze midden in het gesprek (hoort 0 te zijn)" 2
  gsm cancel; sleep 10; start_ e00000000000000b4; wacht || true
  pauzeer; sleep 4; volg "pauze zonder oproep (hoort 0 te zijn)" 2
  regels | tail -n +$((BEGIN + 1)) | sort | uniq -c | while read -r r; do meet "bellen, logboek: $r"; done
fi
keuzes '{}'; KLAAR=1
exit 0
