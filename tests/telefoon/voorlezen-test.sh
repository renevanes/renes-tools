#!/usr/bin/env bash
# Echte synthese met vast model op API 24/36, plus ownershipcontrole op AudioTrack.
set -euo pipefail
cd "$(dirname "$0")/../.."
TARGET_PACKAGE=${1:-nl.rene.tools.play}
[[ $TARGET_PACKAGE =~ ^[a-z][a-z0-9_.]+$ ]] || exit 2
T=${TOOLS:-/home/claude/toolchain}
B=build-play/voorlezen-test/$TARGET_PACKAGE
BT="$T/bt/build-tools/$(cat "$T/bt/VERSION")"
VOICE_TEST_FILE="$T/voorlezen/voice-ci.tar.bz2"
VOICE_SHA=eb16022c9c8ee48b75dc833e8a8b04e08730929ea68cde9b67e2dc712f988978
if ! [ -f "$VOICE_TEST_FILE" ] || ! echo "$VOICE_SHA  $VOICE_TEST_FILE" | sha256sum -c --quiet; then
 curl -fsSL --proto =https --proto-redir =https --retry 5 --retry-delay 20 --max-time 180 'https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-nl_NL-ronnie-medium-int8.tar.bz2' -o "$VOICE_TEST_FILE.part"
 echo "$VOICE_SHA  $VOICE_TEST_FILE.part" | sha256sum -c --quiet
 mv "$VOICE_TEST_FILE.part" "$VOICE_TEST_FILE"
fi
mkdir -p "$B/classes" "$B/dex" "$B/assets"
cp "$VOICE_TEST_FILE" "$B/assets/voice.tar.bz2"
cat > "$B/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$TARGET_PACKAGE.voicetest"><uses-sdk android:minSdkVersion="24" android:targetSdkVersion="36"/><application android:label="Voice CI"/><instrumentation android:name="nl.rene.tools.test.VoiceDeviceTest" android:targetPackage="$TARGET_PACKAGE" android:functionalTest="true"/></manifest>
XML
"$T/aapt2" link -I "$T/ap/android-36/android.jar" --manifest "$B/AndroidManifest.xml" -A "$B/assets" -o "$B/unsigned.apk"
javac -nowarn -Xlint:-options -source 8 -target 8 -bootclasspath "$T/ap/android-36/android.jar:$BT/core-lambda-stubs.jar" -d "$B/classes" tests/telefoon/voorlezen/VoiceDeviceTest.java
mapfile -t VOICE_CLASSES < <(find "$B/classes" -name '*.class')
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib "$T/ap/android-36/android.jar" --output "$B/dex" "${VOICE_CLASSES[@]}"
(cd "$B/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$B/unsigned.apk" "$B/aligned.apk"
"$BT/apksigner" sign --ks keys/release.p12 --ks-key-alias release --ks-pass file:keys/keystore.pass --out "$B/test.apk" "$B/aligned.apk"
if [ "${VOICE_BUILD_ONLY:-0}" = 1 ]; then exit 0; fi
# adb kan in de emulator blijven hangen zonder fout: met een eindtijd en herkansingen, niet tot de taak afloopt.
# Een hangende adb-server komt met reconnect niet altijd los (beide pogingen hingen elk 180 s): bij een herkansing
# daarom een nieuwe server en zonder streamen (eerst kopiëren, dan installeren).
for poging in 1 2 3; do
 if [ "$poging" = 1 ]; then installeer=(adb install -r); else installeer=(adb install -r --no-streaming); fi
 if timeout 180 "${installeer[@]}" "$B/test.apk"; then break; fi
 [ "$poging" = 3 ] && { echo 'Voorleestest installeren lukt niet (adb hing of faalde)'; exit 1; }
 echo 'adb install hing of faalde; opnieuw met een nieuwe adb-server'
 adb kill-server || true
 adb start-server || true
 timeout 120 adb wait-for-device || true
done
adb logcat -c || true
{ timeout 900 adb shell am instrument -w "$TARGET_PACKAGE.voicetest/nl.rene.tools.test.VoiceDeviceTest" || true; } | tee "$B/result.txt"
adb logcat -d -v threadtime > "$B/logcat.txt" 2>&1 || true
if ! grep -q 'voorlezen=ok' "$B/result.txt"; then
 # Soort fout en plek (ReadAloud.where), native crashes en audiomeldingen; nooit voorgelezen tekst.
 grep -E ' (Voorlezen|AndroidRuntime|DEBUG|libc|AudioTrack|AudioFlinger|AudioPolicyManager|sherpa-onnx)\b' "$B/logcat.txt" | tail -n 120 || true
 exit 1
fi
echo 'Lokale stem: modelinstallatie, echte audio en stale bediening op Android gecontroleerd'
