# shellcheck shell=bash
# Gedeeld door de telefoonscripts (`source tests/telefoon/installeer.sh`): een APK installeren met een eindtijd en
# herkansingen. `adb install` bleef in de emulator soms hangen zonder fout, vooral op API 24 vlak na het opstarten
# (20, 21 en 23-12-2026: de Play-taak hing 68 minuten in de eerste of tweede `adb install` tot de limiet van 70
# minuten). Een hangende adb-server komt met reconnect niet altijd los: de tweede herkansing start daarom een nieuwe
# server en installeert zonder streamen (eerst kopiëren, dan installeren).
#
# Gebruik: installeer_apk [adb-install-opties …] <apk>. Geeft 0 als het lukte, anders 1 (de uitvoer staat in stdout).
# INSTALLEER_MS (seconden per poging, standaard 180) en INSTALLEER_POGINGEN (standaard 3) zijn aan te passen.

# Wacht tot de pakketbeheerder van Android antwoordt: sys.boot_completed staat soms al op 1 terwijl `pm` nog niet klaar is.
pakketbeheer_klaar() {
  local _
  for _ in $(seq 1 30); do
    if timeout -k 5 20 adb shell pm path android 2>/dev/null | grep -q '^package:'; then return 0; fi
    sleep 2
  done
  echo 'pakketbeheer van Android antwoordt nog niet; toch proberen'
  return 0
}

installeer_apk() {
  local poging pogingen=${INSTALLEER_POGINGEN:-3} eind=${INSTALLEER_MS:-180} uit
  local opties=("${@:1:$#-1}") apk=${!#}
  pakketbeheer_klaar
  for poging in $(seq 1 "$pogingen"); do
    local extra=()
    [ "$poging" -ge 3 ] && extra=(--no-streaming)
    local code=0
    uit=$(timeout -k 15 "$eind" adb install "${opties[@]}" "${extra[@]}" "$apk" 2>&1) || code=$?
    echo "$uit"
    if grep -q '^Success' <<<"$uit"; then return 0; fi
    # Een echte weigering van Android (bijv. een optie die een oude versie niet kent) komt bij nog eens niet anders uit.
    if [ "$code" != 124 ] && grep -q 'Failure \[' <<<"$uit"; then return 1; fi
    [ "$poging" -ge "$pogingen" ] && break
    echo "adb install hing of faalde (poging $poging van $pogingen): opnieuw"
    if [ "$poging" -ge 2 ]; then
      timeout -k 5 20 adb kill-server || true
      timeout -k 5 20 adb start-server || true
    else
      timeout -k 5 20 adb reconnect || true
    fi
    timeout -k 5 120 adb wait-for-device || true
    pakketbeheer_klaar
  done
  echo "Installeren lukt niet (adb hing of faalde): $apk"
  return 1
}
