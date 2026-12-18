#!/usr/bin/env bash
# Play-controle, taak "volledige app": de toesteltests (ID-kopie, Stamgegevens, lokale stem) voor de volledige app
# (nl.rene.tools), tegelijk met de Play-taak op hetzelfde API-niveau. Dezelfde tests deden eerst achter de Play-tests
# in één emulator; niets minder getest. De app is gebouwd met de tijdelijke testsleutel van de workflow.
set -euo pipefail
cd "$(dirname "$0")/../.."
# shellcheck disable=SC1091
source VERSION
for poging in 1 2 3; do
  if timeout 180 adb install -r "Renes-Tools-v$VERSION_NAME.apk"; then break; fi
  [ "$poging" = 3 ] && { echo 'Volledige app installeren lukt niet (adb hing of faalde)'; exit 1; }
  echo 'adb install hing of faalde; opnieuw'
  timeout 20 adb reconnect || true
  timeout 60 adb wait-for-device || true
done
bash tests/telefoon/idcopy-test.sh nl.rene.tools
bash tests/telefoon/masterdata-test.sh nl.rene.tools
bash tests/telefoon/voorlezen-test.sh nl.rene.tools
echo 'Volledige app op het toestel: geslaagd'
