#!/usr/bin/env bash
# Werkmap voor de interfacetests, verdeeld over meer machines (interfacetests.yml, bouwen-en-testen.yml).
#   ui-werkmap.sh inpakken <bestand.tgz>   na bouwen en Java-tests: de werkmap zonder .git, sleutels, node_modules en
#                                         bouwresten, plus wat de Java-tests in /tmp zetten voor herstel en sec
#   ui-werkmap.sh terugzetten             na uitpakken: die archieven terug naar /tmp
# Wat een interfacetest van de Java-tests nodig heeft (os.tmpdir() en build/test-data), staat hier; mist er iets, dan
# faalt die test in CI vanzelf (process.env.CI), dus een vergeten bestand valt op.
set -euo pipefail
cd "$(dirname "$0")/../.."
TMP_NODIG=(rt-test.rtb rt-app-test.rtb rt-app-test64.rtb rt-groot-test)
case "${1:-}" in
  inpakken)
    uit=${2:?bestand}
    case "$(readlink -f "$(dirname "$uit")")/" in "$PWD"/*) echo "Zet het bestand buiten de werkmap (bijv. \$RUNNER_TEMP)"; exit 1;; esac
    rm -rf build/ui-tmp && mkdir -p build/ui-tmp
    for f in "${TMP_NODIG[@]}"; do
      [ -e "/tmp/$f" ] && cp -r "/tmp/$f" build/ui-tmp/
    done
    tar -cf "${uit%.tgz}.tar" --exclude=./.git --exclude=./node_modules --exclude=./keys/release.p12 \
      --exclude=./keys/keystore.pass --exclude='./*.apk' --exclude=./build --exclude=./build-play \
      --exclude=./tests/ui/ui --exclude=./tests/ui/shots .
    for d in build/test-data build/ui-tmp; do [ -e "$d" ] && tar -rf "${uit%.tgz}.tar" "$d"; done
    gzip -1 -c "${uit%.tgz}.tar" > "$uit" && rm -f "${uit%.tgz}.tar"
    ls -l "$uit"
    ;;
  terugzetten)
    [ -d build/ui-tmp ] || exit 0
    cp -r build/ui-tmp/. /tmp/
    ;;
  *) echo "gebruik: $0 inpakken <bestand.tgz> | terugzetten"; exit 1 ;;
esac
