#!/usr/bin/env bash
# De Authenticator en de Wachtwoordkluis in de emulator, als losse instrumentatie-APK (geen test-ingang in de echte app).
# Zet zolang een pincode en een gewone schermgrootte; de schermen komen als afbeelding in build-play/authenticator-test/.
set -euo pipefail
cd "$(dirname "$0")/../.."
DOEL=nl.rene.tools
T=${TOOLS:-/home/claude/toolchain}
B=build-play/authenticator-test
BT="$T/bt/build-tools/$(cat "$T/bt/VERSION")"
if [ "${AUTH_BUILD_ONLY:-0}" != 1 ] && [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 26 ]; then
  echo 'Authenticator: vereist Android 8; op dit API-niveau overgeslagen'; exit 0
fi
mkdir -p "$B/classes" "$B/dex" "$B/schermen"
cat > "$B/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$DOEL.authtest"><uses-sdk android:minSdkVersion="24" android:targetSdkVersion="36"/><application android:label="Authenticator CI"/><instrumentation android:name="nl.rene.tools.AuthDeviceTest" android:targetPackage="$DOEL" android:functionalTest="true"/></manifest>
XML
"$T/aapt2" link -I "$T/ap/android-36/android.jar" --manifest "$B/AndroidManifest.xml" -o "$B/unsigned.apk"
javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath "$T/ap/android-36/android.jar:$BT/core-lambda-stubs.jar" \
  -classpath "${AUTH_CLASSES:-build/classes}" -d "$B/classes" tests/telefoon/authenticator/AuthDeviceTest.java
mapfile -t KLASSEN < <(find "$B/classes" -name '*.class')
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib "$T/ap/android-36/android.jar" --classpath "${AUTH_CLASSES:-build/classes}" --output "$B/dex" "${KLASSEN[@]}"
(cd "$B/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$B/unsigned.apk" "$B/aligned.apk"
"$BT/apksigner" sign --ks keys/release.p12 --ks-key-alias release --ks-pass file:keys/keystore.pass --out "$B/test.apk" "$B/aligned.apk"
if [ "${AUTH_BUILD_ONLY:-0}" = 1 ]; then exit 0; fi
terug() {
  adb shell locksettings clear --old 1234 >/dev/null 2>&1 || true
  adb shell wm size reset || true
  adb shell wm density reset || true
}
trap terug EXIT
# shellcheck source=tests/telefoon/installeer.sh
source tests/telefoon/installeer.sh
installeer_apk -r "$B/test.apk"
adb shell wm size 1080x2340
adb shell wm density 420
# Eerst het scherm aan en van het slot, dan pas de pincode: gaat het scherm na de vorige test uit, dan ligt met een pincode
# het vergrendelscherm over de app en komt de getypte code daar terecht. De stand ervoor staat in het log.
# Het scherm blijft daarna aan, ook voor de tests hierna.
adb shell dumpsys power | grep -m1 mWakefulness= || true
adb shell svc power stayon true || true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard || true
sleep 2
adb shell locksettings set-pin 1234
adb shell pm grant "$DOEL" android.permission.CAMERA || true
adb logcat -c || true
timeout 420 adb shell am instrument -w "$DOEL.authtest/nl.rene.tools.AuthDeviceTest" | tee "$B/result.txt" || true
timeout 60 adb pull "/sdcard/Android/data/$DOEL/files/authenticator/." "$B/schermen/" >/dev/null 2>&1 || echo 'Schermen ophalen lukte niet'
# Klein ook in het log: een cloudsessie kan het artifact niet altijd ophalen (bekijken: elke regel is naam en base64).
echo '::group::Schermen (verkleind, base64)'
for f in "$B"/schermen/*.klein.jpg; do [ -f "$f" ] && echo "SCHERM $(basename "$f") $(base64 -w0 "$f")"; done
echo '::endgroup::'
rm -f "$B"/schermen/*.klein.jpg
adb logcat -d -t 2000 'AndroidRuntime:E' 'chromium:W' '*:S' > "$B/logcat.txt" 2>/dev/null || true
grep -q 'authenticator=ok' "$B/result.txt"
echo 'Authenticator: ontgrendelen, schermen, importeren, herstelcodes, herstelbestand en scanner gecontroleerd'
