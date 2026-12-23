# shellcheck shell=bash
# Gedeeld door de toesteltests (source, geen eigen script): een APK installeren met een eindtijd en herkansingen.
# adb install kan in de emulator blijven hangen zonder fout (Play-controle API 24, 21-12 en 23-12-2026: de taak liep
# 68 minuten tot de tijdslimiet). Een hangende adb-server komt met reconnect niet altijd los: bij een herkansing
# daarom een nieuwe server en zonder streamen (eerst kopiëren, dan installeren).
# Gebruik: adb_installeer <apk> [extra opties voor adb install, zoals -g]
adb_installeer() {
  local apk=$1 poging
  shift
  for poging in 1 2 3; do
    if [ "$poging" = 1 ]; then
      if timeout -k 15 "${ADB_INSTALL_S:-180}" adb install -r "$@" "$apk"; then return 0; fi
    else
      if timeout -k 15 "${ADB_INSTALL_S:-180}" adb install -r --no-streaming "$@" "$apk"; then return 0; fi
    fi
    if [ "$poging" = 3 ]; then echo "Installeren lukt niet (adb hing of faalde): $apk"; return 1; fi
    echo "adb install hing of faalde (poging $poging); opnieuw met een nieuwe adb-server"
    timeout 20 adb kill-server || true
    timeout 20 adb start-server || true
    timeout 120 adb wait-for-device || true
  done
}
