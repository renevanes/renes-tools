#!/usr/bin/env bash
# Bouwt Renes-Tools-vX.Y.apk en zet de updatebestanden klaar in update/.
# Vereist: ./setup-tools.sh (bouwgereedschap) en de ondertekeningssleutel in keys/.
set -euo pipefail
cd "$(dirname "$0")"
T=${TOOLS:-/home/claude/toolchain}
# Build-tools: BT_VERSION (zet ./publish.sh op de vastgezette versie), anders wat ./setup-tools.sh in bt/VERSION
# schreef, anders de nieuwste die er staat
# Dezelfde gecontroleerde lokale spraakmotor in de gewone app en Play.
python3 tools/voorlezen/deps.py "$T/voorlezen"
VOICE_JARS=("$T/voorlezen/sherpa.jar" "$T/voorlezen/ant-codecs.jar")
VOICE_CP="$T/voorlezen/sherpa.jar:$T/voorlezen/ant-codecs.jar"
python3 tools/keepass/deps.py "$T/keepass"
source tools/keepass/classpath.sh
BTV=${BT_VERSION:-$(cat $T/bt/VERSION 2>/dev/null || true)}
[ -n "$BTV" ] && [ -d "$T/bt/build-tools/$BTV" ] || BTV=$(ls $T/bt/build-tools 2>/dev/null | sort -V | tail -1)
[ -n "${BT_VERSION:-}" ] && [ "$BTV" != "$BT_VERSION" ] && { echo "Build-tools $BT_VERSION ontbreken in $T (./setup-tools.sh)"; exit 1; }
[ -n "$BTV" ] || { echo "Build-tools ontbreken: ./setup-tools.sh"; exit 1; }
BT=$T/bt/build-tools/$BTV
AAPT2=$T/aapt2
ANDROID_JAR=$T/ap/android-36/android.jar
source VERSION
B=build
python3 tools/ocr-verify.py
rm -rf $B && mkdir -p $B/assets $B/gen $B/classes $B/dex
node tools/tool-register.js "$B/gen/ToolRegister.java"

[ -f keys/release.p12 ] || { echo "Sleutel ontbreekt: ./keys/unlock.sh"; exit 1; }

# 0. Interface samenvoegen uit de onderdelen in web/src/
python3 tools/web-samenvoegen.py --zonder-testbrug

# 1. Interface met versienummer en wijzigingslog
python3 - "$VERSION_NAME" "$VERSION_CODE" <<'PY'
import sys, json
name, code = sys.argv[1], sys.argv[2]
log = json.dumps(json.load(open('changelog.json')), ensure_ascii=False)
s = open('web/index.html', encoding='utf-8').read()
s = s.replace('__VERSION_NAME__', name).replace('__VERSION_CODE__', code).replace('__CHANGELOG__', log)
open('build/assets/index.html', 'w', encoding='utf-8').write(s)
PY

# 1b. Kaartbibliotheek (Leaflet) meekopieren naar de assets
mkdir -p $B/assets/vendor
cp web/vendor/leaflet.js web/vendor/leaflet.css web/vendor/jsQR.js web/vendor/qrcode.js $B/assets/vendor/
cp web/ontsleutelen.html $B/assets/
cp web/start.html $B/assets/
cp web/facturen-robot.js web/facturen-leveranciers.json web/bank-robot.js web/betaal-robot.js web/bank-banken.json web/toiletten-bronnen.json web/nieuws-video.js web/beveiliging-stalkerware.yaml web/veilig-openen.json $B/assets/
cp web/neutraal.html $B/assets/
mkdir -p $B/assets/formulieren
cp app/formulieren/*.pdf $B/assets/formulieren/
# Woordenboek voor de Engelse taal (ook in de interface zelf; Java leest het hier: Taal.java)
mkdir -p $B/assets/taal
cp web/src/taal/en.json $B/assets/taal/
# Licenties: van de app zelf (GPL-3.0) en van de meegeleverde onderdelen van anderen
mkdir -p $B/assets/licenties
cp LICENSE $B/assets/licenties/GPL-3.0.txt
mkdir -p $B/assets/licenties/voorlezen
cp app/voorlezen/*.txt $B/assets/licenties/voorlezen/
mkdir -p $B/assets/licenties/keepass
cp app/keepass/*.txt $B/assets/licenties/keepass/
cp web/vendor/LEAFLET-LICENSE $B/assets/licenties/leaflet.txt
cp web/vendor/JSQR-LICENSE $B/assets/licenties/jsqr.txt
cp web/vendor/QRCODE-LICENSE $B/assets/licenties/qrcode-generator.txt
cp app/lib/arm64-v8a/LICENSE-whisper.cpp.txt $B/assets/licenties/whisper.cpp.txt
cp app/lib/arm64-v8a/LICENSE-llama.cpp.txt $B/assets/licenties/llama.cpp.txt
cp app/lib/arm64-v8a/LICENSE-musl.txt $B/assets/licenties/musl.txt
mkdir -p $B/assets/ocr $B/assets/licenties/ocr
cp app/ocr/eng.traineddata $B/assets/ocr/
cp app/ocr/licenses/*.txt $B/assets/licenties/ocr/

# 2. Versie-informatie voor de Java-code
cat > $B/gen/Version.java <<JAVA
package nl.rene.tools;
final class Version {
    static final String NAME = "$VERSION_NAME";
    static final int CODE = $VERSION_CODE;
    static final int NATIVE_LEVEL = $NATIVE_LEVEL;
    static final String UPDATE_BASE = "https://raw.githubusercontent.com/renevanes/renes-tools/main/update/";
}
JAVA

# 3. Resources en manifest
python3 play/config.py $B/gen/PlayFeatures.java
$AAPT2 compile --dir app/res -o $B/res.zip
$AAPT2 link -I $ANDROID_JAR --manifest app/AndroidManifest.xml -A $B/assets \
  --version-code $VERSION_CODE --version-name $VERSION_NAME \
  --min-sdk-version 24 --target-sdk-version 36 \
  --java $B/gen -o $B/base.apk $B/res.zip

# 4. Java -> dex
# Fouten stoppen de bouw meteen (de uitvoer wordt alleen gefilterd op de JAVA_TOOL_OPTIONS-melding)
run() { local log=$B/step.log; "$@" > $log 2>&1; local c=$?; grep -v JAVA_TOOL_OPTIONS $log || true; return $c; }
run javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath $ANDROID_JAR:$BT/core-lambda-stubs.jar \
  -classpath "$VOICE_CP:$KEEPASS_CP:app/ocr/tesseract4android.jar" -d $B/classes $(find app/src kern/java $B/gen -name '*.java') || { echo "javac mislukt"; exit 1; }
run java -cp $BT/lib/d8.jar com.android.tools.r8.D8 --release --min-api 24 --lib $ANDROID_JAR \
  --output $B/dex app/ocr/tesseract4android.jar "${VOICE_JARS[@]}" "${KEEPASS_JARS[@]}" $(find $B/classes -name '*.class') || { echo "d8 mislukt"; exit 1; }
(cd $B/dex && zip -q -j ../base.apk classes*.dex)
# 4b. Uitschrijfprogramma (whisper.cpp) als native lib; Android pakt het uit in nativeLibraryDir
(cd app && zip -q ../$B/base.apk lib/*/*.so)
APK_TARGET="$PWD/$B/base.apk"
# Lokale stem: telefoons zijn arm64 (±10 MB). x86_64 (±11 MB extra) alleen voor de emulatortests: VOORLEZEN_ABIS
# in play-controle.yml. De Play-bundel (build-play.sh) heeft beide; Play levert per toestel alleen het eigen ABI.
VOICE_LIBS=()
for abi in ${VOORLEZEN_ABIS:-arm64-v8a}; do
  case $abi in arm64-v8a|x86_64) ;; *) echo "VOORLEZEN_ABIS: onbekend ABI $abi"; exit 1;; esac
  VOICE_LIBS+=("lib/$abi/libonnxruntime.so" "lib/$abi/libsherpa-onnx-jni.so")
done
(cd "$T/voorlezen" && zip -q "$APK_TARGET" "${VOICE_LIBS[@]}")

# 5. Uitlijnen en ondertekenen
$BT/zipalign -f -p 4 $B/base.apk $B/aligned.apk
OUT=Renes-Tools-v$VERSION_NAME.apk
run java -jar $BT/lib/apksigner.jar sign --ks keys/release.p12 --ks-type PKCS12 \
  --ks-pass file:keys/keystore.pass --ks-key-alias release --v4-signing-enabled false \
  --out $OUT $B/aligned.apk || { echo "ondertekenen mislukt"; exit 1; }
java -jar $BT/lib/apksigner.jar verify -v $OUT 2>&1 | grep -E "^Verifie|^Verified using v[23]"
rm -f $OUT.idsig

# 6. Updatebestanden
mkdir -p update
cp $OUT update/Renes-Tools.apk
cp $B/assets/index.html update/index.html
cp $B/assets/start.html update/start.html
python3 - "$VERSION_NAME" "$VERSION_CODE" "$NATIVE_LEVEL" <<'PY'
import sys, json, hashlib, os
name, code, native = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
sha = lambda p: hashlib.sha256(open(p, 'rb').read()).hexdigest()
m = {
  "app": "Tools", "versionName": name, "versionCode": code, "nativeLevel": native,
  "web": "index.html", "webSha256": sha('update/index.html'),
  "start": "start.html", "startSha256": sha('update/start.html'),
  "apkSha256": sha('update/Renes-Tools.apk'),
  "apkBytes": os.path.getsize('update/Renes-Tools.apk'),
  # Alleen de laatste versies: de app haalt deze lijst bij elke controle op; de volledige lijst zit in de interface zelf.
  "changelog": json.load(open('changelog.json'))[:20]
}
# De APK staat alleen als bijlage in de release "app" (niet in git) (publish.sh zet hem daar vóór de push naar main); het controlegetal
# in de naam maakt elke bijlage uniek. Niet ondertekend: de app volgt alleen deze vaste vorm en controleert apkSha256.
m["apkUrl"] = "https://github.com/renevanes/renes-tools/releases/download/app/Renes-Tools-%d-%s.apk" % (code, m["apkSha256"][:12])
# Handtekening over versie + controlegetallen, met dezelfde sleutel als de APK.
# De app controleert die met zijn eigen certificaat: een vervalste interface wordt nooit gebruikt.
import subprocess, base64
import os
# v2 bindt ook nativeLevel en de APK aan de handtekening (zie Updater.sigMessage2)
msg2 = "renes-tools-web2\n%d\n%d\n%s\n%s\n%s\n" % (code, native, m["webSha256"], m["startSha256"], m["apkSha256"])
key = subprocess.run(["openssl", "pkcs12", "-in", "keys/release.p12", "-passin", "file:keys/keystore.pass", "-nocerts", "-nodes"],
                     capture_output=True, check=True).stdout
def sign(text):
    # Sleutel via een pijp, nooit als bestand op schijf
    r, w = os.pipe()
    os.write(w, key); os.close(w)
    try:
        return subprocess.run(["openssl", "dgst", "-sha256", "-sign", "/dev/fd/%d" % r], input=text.encode(), capture_output=True, check=True, pass_fds=(r,)).stdout
    finally:
        os.close(r)
# (de oude v1-handtekening "webSig" wordt niet meer meegestuurd: apps zonder v2-controle krijgen eerst de nieuwe APK)
sig2 = sign(msg2)
m["webSig2"] = base64.b64encode(sig2).decode()
# Zelfcontrole met het certificaat (zoals de app doet)
cert = subprocess.run(["openssl", "pkcs12", "-in", "keys/release.p12", "-passin", "file:keys/keystore.pass", "-nokeys", "-clcerts"], capture_output=True, check=True).stdout
pub = subprocess.run(["openssl", "x509", "-pubkey", "-noout"], input=cert, capture_output=True, check=True).stdout
open('build/web-sign.pub', 'wb').write(pub); open('build/web-sign.sig', 'wb').write(sig2)
subprocess.run(["openssl", "dgst", "-sha256", "-verify", "build/web-sign.pub", "-signature", "build/web-sign.sig"], input=msg2.encode(), check=True, capture_output=True)
json.dump(m, open('update/update.json', 'w'), ensure_ascii=False, indent=2)
PY
echo "OK: $OUT ($(stat -c %s $OUT) bytes), versie $VERSION_NAME ($VERSION_CODE), native $NATIVE_LEVEL"
# Alleen de laatste drie gebouwde APK's in de projectmap houden (alle versies staan ook in de git-geschiedenis)
ls -1 Renes-Tools-v*.apk 2>/dev/null | sort -V | head -n -3 | xargs -r rm -f
