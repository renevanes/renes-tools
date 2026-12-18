#!/usr/bin/env bash
# Twee pakketten naast elkaar; oude gevoelige voorkeuren mogen in Play niet herleven.
set -euo pipefail
cd "$(dirname "$0")/../.."
source VERSION
adb install -r "Renes-Tools-v$VERSION_NAME.apk"
adb install -r build-play/play-test.apk
adb shell am force-stop nl.rene.tools.play

# Google APIs-emulators zijn userdebug: herstel oude voorkeuren vóór het starten,
# zoals na toesteloverdracht. Geen toegang tot een gebruikersapparaat of echte gegevens.
# adb root start adbd opnieuw; dat meldt soms "unable to connect for root: closed" terwijl het wel lukte. Kijk dus
# zelf of de shell root is, en probeer het anders nog eens.
# Elke adb-aanroep hier heeft een tijdslimiet: na het herstarten van adbd bleef `adb root` of `adb shell` op API 24 soms
# eeuwig hangen (14-12 en 15-12: de taak liep tegen de limiet van 70 minuten). Lukt het niet, dan de verbinding opnieuw
# opbouwen (adb reconnect, en bij de laatste pogingen de adb-server zelf).
root_ok() { [ "$(timeout 20 adb shell id -u 2>/dev/null | tr -d '\r')" = 0 ]; }
for poging in 1 2 3 4; do
  timeout 30 adb root || echo "adb root meldde een fout of hing (poging $poging); nakijken"
  timeout 60 adb wait-for-device || true
  sleep 2
  root_ok && break
  echo "Nog geen root-shell (poging $poging); verbinding opnieuw opbouwen"
  if [ "$poging" -ge 2 ]; then timeout 20 adb kill-server || true; timeout 20 adb start-server || true
  else timeout 20 adb reconnect || true; fi
  timeout 60 adb wait-for-device || true
done
root_ok || { echo 'adb root lukte niet'; exit 1; }
PLAY_PREFS=/data/user/0/nl.rene.tools.play/shared_prefs
PLAY_UID=$(timeout 30 adb shell stat -c %u /data/user/0/nl.rene.tools.play | tr -d '\r')
[[ $PLAY_UID =~ ^[0-9]+$ ]] || { echo 'Play-appgebruiker niet gevonden'; exit 1; }
PLAY_SEED=$(mktemp -d)
trap 'rm -rf "$PLAY_SEED"' EXIT
cat > "$PLAY_SEED/call_recordings.xml" <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name="auto" value="true" /></map>
XML
cat > "$PLAY_SEED/gebruik.xml" <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name="punlock">aan</string><boolean name="photoFail" value="true" /></map>
XML
cat > "$PLAY_SEED/auto.xml" <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name="rules">beschadigde oude regels</string></map>
XML
adb shell "mkdir -p '$PLAY_PREFS'"
for pref in call_recordings gebruik auto; do
  adb push "$PLAY_SEED/$pref.xml" /data/local/tmp/play-pref.xml
  adb shell "cp /data/local/tmp/play-pref.xml '$PLAY_PREFS/$pref.xml'; chown '$PLAY_UID:$PLAY_UID' '$PLAY_PREFS/$pref.xml'; chmod 600 '$PLAY_PREFS/$pref.xml'"
done
adb shell "chown '$PLAY_UID:$PLAY_UID' '$PLAY_PREFS'; chmod 700 '$PLAY_PREFS'; restorecon -R '$PLAY_PREFS'"
# Alle toolschermen loopt de Telefoontest al langs (zelfde code); hier de start, de schermen van buitenaf en een korte
# lijst toolschermen die in de Play-versie zitten.
ROOK_SCHERMEN="settings notes podcasts radio agenda pdf ereader backup" \
  MANIFEST=build-play/test-manifest.xml bash tests/telefoon/rooktest.sh build-play/play-test.apk build-play/telefoon
timeout 30 adb shell cat "$PLAY_PREFS/auto.xml" | grep -F 'name="rules">[]</string>'
for pref in call_recordings gebruik; do
  # grep -q niet achter een pijp: met pipefail telt een SIGPIPE van adb dan soms als fout (SC2337)
  if grep -q 'name=' <<<"$(timeout 30 adb shell cat "$PLAY_PREFS/$pref.xml")"; then
    echo "Uitgesloten voorkeur na herstel nog actief: $pref"; exit 1
  fi
done
grep -q package: <<<"$(timeout 30 adb shell pm path nl.rene.tools)"
grep -q package: <<<"$(timeout 30 adb shell pm path nl.rene.tools.play)"
echo 'Play-herstelcontrole: geslaagd'

# Dezelfde toesteltests voor de volledige app (nl.rene.tools) draaien tegelijk in een eigen taak van de Play-controle
# (tests/telefoon/volledig-toestel.sh), op dezelfde API-niveaus: zo wacht de ene niet op de andere.
bash tests/telefoon/idcopy-test.sh nl.rene.tools.play
bash tests/telefoon/masterdata-test.sh nl.rene.tools.play
bash tests/telefoon/voorlezen-test.sh nl.rene.tools.play
