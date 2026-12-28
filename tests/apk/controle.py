#!/usr/bin/env python3
"""Vangnet: alles wat build.sh in de APK zet, telt mee voor NATIVE_LEVEL (APK_PATHS in publish.sh).

Verandert er iets wat alleen in de APK zit en niet in update/, dan moet NATIVE_LEVEL omhoog; anders installeert de telefoon
de nieuwe APK nooit en mist hij bijvoorbeeld een nieuwe brugfunctie of een oplossing in een meegeleverde pagina. Deze controle
leest build.sh:
- elk bestand dat met `cp` naar `$B/assets` gaat, moet onder een pad uit APK_PATHS vallen of met een reden in NIET staan;
- elk script dat build.sh draait (`python3`, `node`, `source`) moet in INVOER staan (wat het leest en wat in de APK komt, moet onder APK_PATHS vallen) of met een
  reden in NIET_SCRIPT (een controle, of iets wat alleen in update/ komt);
- publish.sh roept tools/publicatie-modules.py aan (de velden "haak" en "brug" van de modulebladen worden Java).

Aanroepen: python3 tests/apk/controle.py (ook vanuit tests/run-ui.sh). --zelftest controleert dat de controle een nieuw
bestand in de APK opmerkt.
"""
import glob
import re
import shlex
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

# Gaat mee in de APK, maar hoeft NATIVE_LEVEL niet te verhogen (met de reden)
NIET = {
    'web/start.html': 'de skin komt ook via update/ (start.html)',
    'web/src/taal/en.json': 'de interface krijgt hem via update/; Java leest hem voor zijn eigen teksten, en die veranderen met app/',
    'LICENSE': 'de licentie van de app zelf (GPL-3.0)',
}
# python3-scripts in build.sh die iets in de APK maken: wat ze lezen
INVOER = {
    'tools/voorlezen/deps.py': ['tools/voorlezen/deps.py', 'tools/voorlezen/deps.json'],
    'tools/keepass/deps.py': ['tools/keepass/deps.py'],
    'play/config.py': ['play/config.py', 'play/basis.json'],
    'tools/modules-haken.py': ['tools/modules-haken.py'],  # en modules/*.json "haak": tools/publicatie-modules.py
    'tools/modules-brug.py': ['tools/modules-brug.py'],  # en modules/*.json "brug": tools/publicatie-modules.py
    'tools/ai-lijst.py': ['tools/ai-lijst.py', 'kern/ai-modellen.json', 'kern/hulp/ai_modellen.py'],
    'tools/tool-register.js': ['tools/tool-register.js', 'web/src/script/00-tools.js'],  # node
    'tools/keepass/classpath.sh': ['tools/keepass/classpath.sh'],  # source: welke jars D8 in de APK zet
}
NIET_SCRIPT = {
    'tools/ocr-verify.py': 'controleert alleen de OCR-bestanden (die staan in app/)',
    'tools/web-samenvoegen.py': 'maakt web/index.html, die via update/ komt',
    'kern/hulp/updatelijst.py': 'ondertekent update/update.json',
    '-': 'zet het versienummer in index.html (update/)',
    'VERSION': 'het versienummer zelf (NATIVE_LEVEL staat erin)',
}


def apk_paden(publish):
    m = re.search(r'^APK_PATHS=\(([^)]*)\)', publish, re.M)
    if not m:
        raise SystemExit('✗ publish.sh: APK_PATHS niet gevonden')
    return m.group(1).split()


def gedekt(pad, paden):
    return any(pad == p or pad.startswith(p.rstrip('/') + '/') for p in paden)


def fouten(build, publish, root=ROOT):
    paden = apk_paden(publish)
    uit = []
    for p in paden:
        if not (root / p).exists():
            uit.append(f'publish.sh: APK_PATHS noemt {p}, maar dat bestaat niet')
    for regel in build.splitlines():
        r = regel.strip()
        if r.startswith('#'):
            continue
        try:
            w = shlex.split(r, comments=True)
        except ValueError:
            continue
        if len(w) >= 3 and w[0] == 'cp' and w[-1].startswith('$B/assets'):
            for bron in w[1:-1]:
                if bron.startswith('-') or bron.startswith('$'):
                    continue
                gevonden = [str(Path(x).relative_to(root)) for x in glob.glob(str(root / bron))] or [bron]
                for pad in gevonden:
                    if pad not in NIET and not gedekt(pad, paden):
                        uit.append(f'build.sh zet {pad} in de APK, maar publish.sh (APK_PATHS) telt het niet mee')
        if len(w) >= 2 and w[0] in ('python3', 'node', 'source', '.'):
            s = w[1]
            if s in NIET_SCRIPT:
                continue
            if s not in INVOER:
                uit.append(f'build.sh draait {s}: zet het in INVOER (wat het leest) of NIET_SCRIPT (met de reden) van tests/apk/controle.py')
                continue
            for pad in INVOER[s]:
                if not gedekt(pad, paden):
                    uit.append(f'{s} leest {pad} voor de APK, maar publish.sh (APK_PATHS) telt het niet mee')
    if 'tools/publicatie-modules.py "$LASTREL" HEAD' not in publish:
        uit.append('publish.sh kijkt niet meer met tools/publicatie-modules.py naar "haak" en "brug" van de modulebladen')
    return uit


def main():
    build = (ROOT / 'build.sh').read_text(encoding='utf-8')
    publish = (ROOT / 'publish.sh').read_text(encoding='utf-8')
    if '--zelftest' in sys.argv:
        f = fouten(build + '\ncp web/neutraal.html web/nieuw-in-de-apk.html $B/assets/\npython3 tools/nieuw.py $B/gen/X.java\nnode tools/nieuw.js x\n', publish)
        ok = any('web/nieuw-in-de-apk.html' in x for x in f) and any('tools/nieuw.py' in x for x in f) and any('tools/nieuw.js' in x for x in f)
        f2 = fouten(build, publish.replace('tools/publicatie-modules.py', 'tools/iets-anders.py'))
        ok = ok and any('publicatie-modules' in x for x in f2)
        print('✓ zelftest apk-paden' if ok else '✗ zelftest apk-paden: de controle merkt een nieuw bestand niet op')
        return 0 if ok else 1
    f = fouten(build, publish)
    for x in f:
        print('✗', x)
    if not f:
        print('✓ alles wat in de APK komt, telt mee voor NATIVE_LEVEL')
    return 1 if f else 0


if __name__ == '__main__':
    sys.exit(main())
