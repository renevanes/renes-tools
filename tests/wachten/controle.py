#!/usr/bin/env python3
"""Interfacetests wachten niet op een vaste korte tijd maar tot de pagina klaar is (page.rust() uit tests/ui/_traag.js).

Een vaste tijd is op een trage machine te kort (een wankele test) en op een snelle verspild. Een korte waitForTimeout (tot en met
700 ms, of een tijd uit een variabele) mag alleen met de reden erachter op dezelfde regel: // vast: <waarom>. Langere wachttijden gaan meestal echt over tijd
(een melding die weggaat, lang indrukken) en blijven vrij. Draait vanuit run-ui.sh; --zelftest controleert de controle.
"""
import glob
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
VAST = re.compile(r'\.waitForTimeout\(\s*(\d+)(?:\s*\*\s*W)?\s*\)')
GRENS = 700
VARIABEL = re.compile(r'\.waitForTimeout\(\s*[^\d\s]')


def fouten(naam, tekst):
    uit = []
    for nr, regel in enumerate(tekst.split('\n'), 1):
        kort = [int(x) for x in VAST.findall(regel) if int(x) <= GRENS]
        if (kort or VARIABEL.search(regel)) and not re.search(r'// .*\bvast: \S', regel):
            uit.append(f'{naam}:{nr}: waitForTimeout({kort[0] if kort else "…"}): gebruik page.rust(), of zet de reden erachter (// vast: …)')
    return uit


def zelftest():
    def moet(ok, wat):
        if not ok:
            raise SystemExit('✗ zelftest wachttijden: ' + wat)
    moet(fouten('a', 'x();\nawait pg.waitForTimeout(150);') == ['a:2: waitForTimeout(150): gebruik page.rust(), of zet de reden erachter (// vast: …)'], 'een korte wachttijd valt niet op')
    moet(fouten('a', 'await pg.waitForTimeout(80 * W);'), 'een korte wachttijd keer W valt niet op')
    moet(not fouten('a', 'await pg.waitForTimeout(40); // vast: de tussenstand zien'), 'een reden wordt niet gezien')
    moet(fouten('a', 'await pg.waitForTimeout(40); // vast:'), 'een lege reden telt')
    moet(fouten('a', 'const wacht = ms => pg.waitForTimeout(ms * W);'), 'een tijd uit een variabele valt niet op')
    moet(not fouten('a', 'await pg.waitForTimeout(3200); await pg.rust();'), 'een lange wachttijd faalt')
    print('✓ zelftest wachttijden')


if __name__ == '__main__':
    if '--zelftest' in sys.argv:
        zelftest()
        sys.exit(0)
    alle = [f for p in sorted(glob.glob(os.path.join(ROOT, 'tests/ui/*.js'))) if not os.path.basename(p).startswith('_')
            for f in fouten(os.path.relpath(p, ROOT), open(p, encoding='utf-8').read())]
    if alle:
        print('\n'.join('✗ ' + f for f in alle[:40]))
        sys.exit(1)
    print('✓ interfacetests: geen korte vaste wachttijden zonder reden')
