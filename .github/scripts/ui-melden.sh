#!/usr/bin/env bash
# Zet wankele (↻) en mislukte (✗) interfacetests en Java-tests uit een logboek als melding bij de run, met de eerste
# foutregels in de samenvatting (de logboeken van een run zijn niet altijd te lezen, ook niet voor agents).
#   ui-melden.sh <logboek> [<logboek> …]
python3 - "$@" <<'PY'
import os, pathlib, re, sys
uit = []
for name in sys.argv[1:]:
    path = pathlib.Path(name)
    if not path.is_file():
        continue
    regels = path.read_text(errors='replace').splitlines()
    for i, line in enumerate(regels):
        if m := re.match(r'↻ ([A-Za-z0-9_.-]{1,128}) ', line):
            print('::warning title=Wankele test::' + m[1])
        elif m := re.fullmatch(r'✗ ([A-Za-z0-9_.-]{1,128})', line):
            blok = [r.strip() for r in regels[i + 1:i + 40] if r.strip() and not r.strip().startswith('at ')]
            plek = [r for r in regels[i + 1:i + 40] if '.test.js:' in r][:1]  # regel in de test
            fout = blok[:6] + [p.strip() for p in plek]
            tekst = ' | '.join(x.strip()[:200] for x in fout).replace('%', '%25').replace('\r', '').replace('\n', ' ')
            print(f'::error title=Mislukte test::{m[1]}: {tekst}')
            uit.append(f'### {m[1]}\n```\n' + '\n'.join(regels[i + 1:i + 26]) + '\n```')
if uit and os.environ.get('GITHUB_STEP_SUMMARY'):
    with open(os.environ['GITHUB_STEP_SUMMARY'], 'a') as f:
        f.write('## Mislukte tests\n\n' + '\n\n'.join(uit) + '\n')
PY
