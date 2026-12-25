#!/usr/bin/env bash
# Play-controle, taak "toesteltests": de toesteltests (ID-kopie, Stamgegevens, lokale stem; de Authenticator alleen in de volledige app) voor de volledige app
# (nl.rene.tools) en de Play-versie (nl.rene.tools.play), tegelijk met de taak "Play naast volledige app" (rooktest en
# herstelcontrole) op hetzelfde API-niveau. Dezelfde tests liepen eerst achter elkaar in die taak; niets minder getest.
# Beide apps zijn gebouwd met de tijdelijke testsleutel van de workflow (tests/telefoon/play-bouwen.sh).
set -euo pipefail
cd "$(dirname "$0")/../.."
# shellcheck disable=SC1091
source VERSION
# shellcheck source=tests/telefoon/installeer.sh
source tests/telefoon/installeer.sh
installeer() { installeer_apk -r "$1" || exit 1; }
installeer "Renes-Tools-v$VERSION_NAME.apk"
bash tests/telefoon/idcopy-test.sh nl.rene.tools
bash tests/telefoon/masterdata-test.sh nl.rene.tools
bash tests/telefoon/voorlezen-test.sh nl.rene.tools
bash tests/telefoon/authenticator-test.sh
echo 'Volledige app op het toestel: geslaagd'
installeer build-play/play-test.apk
bash tests/telefoon/idcopy-test.sh nl.rene.tools.play
bash tests/telefoon/masterdata-test.sh nl.rene.tools.play
bash tests/telefoon/voorlezen-test.sh nl.rene.tools.play
echo 'Play-versie op het toestel: geslaagd'
