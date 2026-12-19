#!/usr/bin/env bash
# Draait alle Java-logicatests (tests/jvm/**/*Test.java en die van de kern, kern/tests/jvm) tegen de laatst gebouwde classes (eerst ./build.sh).
# Nieuwe tests worden vanzelf meegenomen. Stopt met foutcode 1 als er één mislukt.
# JVM_ALLEEN="WebSigTest …": alleen deze tests draaien (publish.sh, als dezelfde bron net al alle Java-tests haalde).
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
T=${TOOLS:-/home/claude/toolchain}
ANT="$T/voorlezen/ant-codecs.jar"
OVERSLAAN=""
if [ ! -f "$ANT" ]; then
  # Cloudsessie zonder Maven Central (zie tests/cloudsessie/LEESMIJ.md): de stand-ins van java-bouwen.sh, zonder de test
  # die de echte ant nodig heeft. In CI moet ant er zijn.
  [ -n "${CI:-}" ] && { echo "✗ $ANT ontbreekt (./setup-tools.sh)"; exit 1; }
  ANT=build/cloudsessie/ant-stub.jar
  # VoiceArchiveTest heeft de echte ant nodig; WebSigTest de update/update.json die alleen een volledige ./build.sh ondertekent
  OVERSLAAN="VoiceArchiveTest WebSigTest"
  echo "· ant-codecs.jar ontbreekt (cloudsessie): VoiceArchiveTest en WebSigTest overgeslagen (die draaien in CI)"
fi
NIET=()
for t in $OVERSLAAN; do NIET+=(! -name "$t.java"); done
source tools/keepass/classpath.sh
CP="build/test:build/classes:$T/ap/android-36/android.jar:$T/voorlezen/sherpa.jar:$ANT:$KEEPASS_CP"
[ -d build/classes/nl ] || { echo "Eerst ./build.sh (of in een cloudsessie ./tests/cloudsessie/java-bouwen.sh)"; exit 1; }
rm -rf build/test && mkdir -p build/test
compile_log=$(mktemp) || exit 1
trap 'rm -f "$compile_log"' EXIT
if ! javac -nowarn -encoding UTF-8 -source 8 -target 8 -cp "$CP" -d build/test $(find tests/jvm kern/tests/jvm -name '*.java' "${NIET[@]}") > "$compile_log" 2>&1; then
  cat "$compile_log"; echo "✗ tests compileren mislukt"; exit 1
fi
[ -n "$(find build/test -name '*Test.class' | head -1)" ] || { echo "✗ tests compileren mislukt"; exit 1; }
# Naast elkaar (JVM_JOBS, standaard het aantal kernen): elke test is een eigen JVM en schrijft alleen eigen bestanden;
# de uitslag komt daarna op naam, zoals eerst. Tijdgrenzen in de tests zijn ruim (seconden, tegen exponentiële gevallen).
JOBS=${JVM_JOBS:-$(nproc 2>/dev/null || echo 2)}
[[ $JOBS =~ ^[0-9]+$ ]] && [ "$JOBS" -ge 1 ] || JOBS=1
[ "$JOBS" -gt 8 ] && JOBS=8
UIT=$(mktemp -d) || exit 1
trap 'rm -f "$compile_log"; rm -rf "$UIT"' EXIT
export CP UIT
klassen=()
for f in $( (cd tests/jvm && find . -name '*Test.java' "${NIET[@]}"; cd ../../kern/tests/jvm && find . -name '*Test.java' "${NIET[@]}") | sort); do
  cls=$(echo "${f#./}" | sed 's|\.java$||; s|/|.|g')
  if [ -n "${JVM_ALLEEN:-}" ] && [[ " $JVM_ALLEEN " != *" ${cls##*.} "* ]]; then continue; fi
  klassen+=("$cls")
done
gedraaid=${#klassen[@]}
een_jvm() {
  local out code
  out=$(timeout 180 java -cp "$CP" "$1" 2>&1); code=$?
  { echo "$code"; echo "$out" | grep -v "^Picked up"; } > "$UIT/$1"
  echo "· $([ "$code" = 0 ] && echo ✓ || echo ✗) ${1##*.}" >&2  # voortgang (stderr): zo staat er ook iets bij een tijdslimiet
}
export -f een_jvm
[ "$gedraaid" -gt 0 ] && printf '%s\0' "${klassen[@]}" | xargs -0 -P "$JOBS" -n1 bash -c 'een_jvm "$1"' _
fail=0
for cls in "${klassen[@]}"; do
  if [ ! -f "$UIT/$cls" ]; then echo "✗ ${cls##*.} (geen uitslag)"; fail=1; continue; fi
  if [ "$(head -n1 "$UIT/$cls")" = 0 ]; then echo "✓ ${cls##*.}"; else echo "✗ ${cls##*.}"; tail -n +2 "$UIT/$cls" | tail -15; fail=1; fi
done
# Een naam in JVM_ALLEEN die niet bestaat, mag niet stil niets testen
if [ -n "${JVM_ALLEEN:-}" ]; then
  n=$(echo "$JVM_ALLEEN" | wc -w)
  [ "$gedraaid" = "$n" ] || { echo "✗ JVM_ALLEEN ($JVM_ALLEEN): $gedraaid van $n tests gevonden"; fail=1; }
fi
exit $fail
