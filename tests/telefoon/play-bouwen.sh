#!/usr/bin/env bash
# Play-controle: beide apps bouwen met een tijdelijke testsleutel (de sleutel maakt de workflow vooraf), en van de
# Play-bundel een universele test-APK en het manifest maken. Draait op de achtergrond terwijl de emulator opstart.
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${TOOLS:?TOOLS ontbreekt}"
./build.sh
PLAY_KS=keys/release.p12 PLAY_KS_PASS_FILE=keys/keystore.pass PLAY_KS_ALIAS=release ./build-play.sh
# shellcheck disable=SC1091
source VERSION
BUNDLETOOL="$TOOLS/bundletool-1.18.3.jar"
java -jar "$BUNDLETOOL" build-apks --bundle="build-play/Renes-Tools-play-v$VERSION_NAME.aab" --output=build-play/test.apks --mode=universal --ks=keys/release.p12 --ks-key-alias=release --ks-pass=file:keys/keystore.pass --key-pass=file:keys/keystore.pass
unzip -p build-play/test.apks universal.apk > build-play/play-test.apk
java -jar "$BUNDLETOOL" dump manifest --bundle="build-play/Renes-Tools-play-v$VERSION_NAME.aab" --module=base > build-play/test-manifest.xml
