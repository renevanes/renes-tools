#!/usr/bin/env bash
# Draait de tests op een nagebootste telefoon (tests/android/**/*Test.java): de echte Android-code op de computer met
# Robolectric, zonder emulator. Eerst ./build.sh (of in een cloudsessie ./tests/cloudsessie/java-bouwen.sh).
#   ./tests/run-android.sh                 alles
#   ./tests/run-android.sh ArchiefTest …   alleen deze
# Uitleg, wat er is nagebootst en hoe je bijwerkt: tests/android/LEESMIJ.md.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
T=${TOOLS:-/home/claude/toolchain}
R="$T/robolectric"
[ -d build/classes/nl ] || { echo "Eerst ./build.sh (of in een cloudsessie ./tests/cloudsessie/java-bouwen.sh)"; exit 1; }
python3 tests/android/deps.py "$R" || exit 1
ANT="$T/voorlezen/ant-codecs.jar"
[ -f "$ANT" ] || ANT=build/cloudsessie/ant-stub.jar
source tools/keepass/classpath.sh
LIB=$(find "$R" -name '*.jar' ! -name 'android-all-*' | sort | tr '\n' ':')
UIT=build/android-test
# android.jar als laatste: Robolectric zet er de echte klassen voor in de plaats
CP="$UIT/classes:build/classes:$LIB$T/voorlezen/sherpa.jar:$ANT:$KEEPASS_CP:$T/ap/android-36/android.jar"
rm -rf "$UIT" && mkdir -p "$UIT/classes"
if ! find tests/android -name '*.java' -print0 | xargs -0 javac -nowarn -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$CP" -d "$UIT/classes" > "$UIT/javac.log" 2>&1; then
  grep -A2 "error:" "$UIT/javac.log" | head -40; echo "✗ tests compileren mislukt (alles: $UIT/javac.log)"; exit 1
fi
if [ $# -gt 0 ]; then tests=("$@")
else mapfile -t tests < <(find tests/android -name '*Test.java' -printf '%f\n' | sed 's/\.java$//' | sort); fi
[ "${#tests[@]}" -gt 0 ] || { echo "✗ geen tests gevonden"; exit 1; }
export CP UIT R
een_android() {
  timeout 300 java --add-opens=java.base/java.io=ALL-UNNAMED --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.base/java.util=ALL-UNNAMED \
    -Drobolectric.offline=true -Drobolectric.dependency.dir="$R" -cp "$CP" org.junit.runner.JUnitCore "nl.rene.tools.$1" > "$UIT/$1.log" 2>&1
  echo $? > "$UIT/$1.code"
}
export -f een_android
printf '%s\0' "${tests[@]}" | xargs -0 -P "$(nproc 2>/dev/null || echo 2)" -n1 bash -c 'een_android "$1"' _
fout=0
for t in "${tests[@]}"; do
  # Geslaagd = exitcode 0 én minstens één test echt gedraaid
  if [ "$(cat "$UIT/$t.code" 2>/dev/null)" = 0 ] && ok=$(grep -oE '^OK \([1-9][0-9]* tests?\)' "$UIT/$t.log"); then echo "✓ $t ${ok#OK }"
  else echo "✗ $t"; grep -vE '^(Picked up|\s+at (org\.junit|org\.robolectric|java\.base|jdk\.))' "$UIT/$t.log" | cut -c1-1500 | head -40; fout=1; fi
done
exit $fout
