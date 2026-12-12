#!/usr/bin/env bash
# Bouw een zelfstandig APK. Ondertekenen gebeurt met een expliciet gekozen sleutel.
set -euo pipefail

hier=$(cd "$(dirname "$0")" && pwd)
repo=$(dirname "$hier")
: "${ANDROID_JAR:?Pad naar de Android 36 platform-jar}"
: "${BUILD_TOOLS:?Pad naar de Android build-tools}"
: "${KLUIS_KEYSTORE:?Pad naar de aparte kluissleutel (nooit in git)}"
: "${KLUIS_KEYSTORE_PASS:?Wachtwoord voor de kluissleutel}"
: "${KLUIS_KEY_ALIAS:=release}"
export KLUIS_KEYSTORE_PASS
uit=${KLUIS_APK:-"$hier/build/Rene-Kluis-0.1-test.apk"}
mkdir -p "$(dirname "$uit")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/bron" "$tmp/classes" "$tmp/dex"
# Bewaar één protocolimplementatie en test die ook voor de zelfstandige app.
sed -e 's/^package nl\.rene\.tools;/package nl.rene.kluis;/' -e 's/Rene%20Tools/Rene%20Kluis/' \
  "$repo/app/src/nl/rene/tools/BitwardenReplica.java" > "$tmp/bron/BitwardenReplica.java"
if [[ -n ${KLUIS_JSON_JAR:-} ]]; then
    sed 's/^package nl\.rene\.tools;/package nl.rene.kluis;/' \
      "$repo/tests/jvm/nl/rene/tools/BitwardenReplicaTest.java" > "$tmp/bron/BitwardenReplicaTest.java"
    javac --release 8 -cp "$KLUIS_JSON_JAR" -d "$tmp/tests" "$tmp/bron/"*.java
    java -cp "$tmp/tests:$KLUIS_JSON_JAR" nl.rene.kluis.BitwardenReplicaTest
fi
javac --release 8 -cp "$ANDROID_JAR" -d "$tmp/classes" "$hier/src/nl/rene/kluis/"*.java "$tmp/bron/BitwardenReplica.java"
find "$tmp/classes" -name '*.class' > "$tmp/classes.txt"
"$BUILD_TOOLS/d8" --release --min-api 24 --lib "$ANDROID_JAR" --output "$tmp/dex" @"$tmp/classes.txt"
"$BUILD_TOOLS/aapt2" compile --dir "$hier/res" -o "$tmp/res.zip"
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest "$hier/AndroidManifest.xml" "$tmp/res.zip" -o "$tmp/unsigned.apk"
python3 - "$tmp" <<'PY'
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import sys
tmp=Path(sys.argv[1])
with ZipFile(tmp/'unsigned.apk', 'a', ZIP_DEFLATED) as apk:
    for dex in sorted((tmp/'dex').glob('classes*.dex')):
        apk.write(dex, dex.name)
PY
"$BUILD_TOOLS/zipalign" -f -P 16 4 "$tmp/unsigned.apk" "$tmp/aligned.apk"
"$BUILD_TOOLS/apksigner" sign --ks "$KLUIS_KEYSTORE" --ks-key-alias "$KLUIS_KEY_ALIAS" --ks-pass env:KLUIS_KEYSTORE_PASS \
  --v4-signing-enabled false --out "$uit" "$tmp/aligned.apk"
"$BUILD_TOOLS/apksigner" verify --verbose "$uit"
