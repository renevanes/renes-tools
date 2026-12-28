#!/usr/bin/env python3
"""Maakt ModuleBrug.java: het ene object dat de interface als `Android` ziet, uit de brugdelen van de modules.

Gebruik: python3 tools/modules-brug.py <uitvoer.java>   (build.sh, build-play.sh en tests/cloudsessie/java-bouwen.sh)
Elk moduleblad (modules/*.json) noemt bij "brug" de klassen (BrugDeel) met de functies van die module. Voor elke functie
met @JavascriptInterface komt hier een functie met dezelfde naam die alleen doorgeeft aan het deel. Twee delen met dezelfde
functienaam, of een soort die niet over de brug kan, laten het bouwen stoppen. tools/check-bridge.py gebruikt dezelfde lijst.
"""
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BRON = os.path.join(ROOT, 'app', 'src', 'nl', 'rene', 'tools')
NAAM = re.compile(r'^[A-Z][A-Za-z0-9]*(\.[A-Z][A-Za-z0-9]*)?$')
SOORTEN = {'String', 'boolean', 'int', 'long', 'float', 'double'}
FUNCTIE = re.compile(r'@JavascriptInterface\s+public\s+(?:synchronized\s+)?([\w<>\[\].]+)\s+(\w+)\s*\(([^)]*)\)\s*(throws\b)?')


class Fout(Exception):
    pass


def delen(mdir):
    """[(module, klasse)] in de volgorde van de bladen."""
    uit = []
    for n in sorted(os.listdir(mdir)):
        if not n.endswith('.json') or n == 'bekend.json':
            continue
        with open(os.path.join(mdir, n), encoding='utf-8') as f:
            m = json.load(f)
        b = m.get('brug', [])
        if not isinstance(b, list) or not all(isinstance(k, str) and NAAM.match(k) for k in b):
            raise Fout(f'modules/{n}: "brug" moet een lijst klassenamen zijn')
        uit += [(m['id'], k) for k in b]
    return uit


def zonder_commentaar(s):
    """Commentaar weg; een // in tekst (zoals "https://") blijft staan."""
    return re.sub(r'"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])*\'|//[^\n]*|/\*.*?\*/',
                  lambda m: m.group(0) if m.group(0)[0] in '"\'' else ' ', s, flags=re.S)


def functies(bron, waar=''):
    """[(terug, naam, [(soort, naam)])] van een brugdeel."""
    s = zonder_commentaar(bron)
    uit = []
    for m in FUNCTIE.finditer(s):
        terug, naam, par, gooit = m.groups()
        lijst = []
        for p in filter(None, (x.strip() for x in par.split(','))):
            w = [x for x in p.split() if x != 'final']
            if len(w) != 2 or w[0] not in SOORTEN:
                raise Fout(f'{waar}.{naam}: "{p}" kan niet over de brug')
            lijst.append((w[0], w[1]))
        if terug != 'void' and terug not in SOORTEN:
            raise Fout(f'{waar}.{naam}: geeft {terug} terug, dat kan niet over de brug')
        if gooit:
            raise Fout(f'{waar}.{naam}: een brugfunctie vangt zijn fouten zelf (geen throws)')
        uit.append((terug, naam, lijst))
    if len(uit) != len(re.findall(r'@JavascriptInterface\b', s)):
        raise Fout(f'{waar}: niet elke @JavascriptInterface is als brugfunctie te lezen (public, gewone soorten)')
    return uit


def alles(mdir=os.path.join(ROOT, 'modules'), lees=None):
    """[(module, klasse, functies)]; stopt bij een dubbele naam of een deel dat niet bestaat."""
    lees = lees or (lambda k: open(os.path.join(BRON, k + '.java'), encoding='utf-8').read())
    uit, van, klassen = [], {}, set()
    for mod, k in delen(mdir):
        if k in klassen:
            raise Fout(f'brugdeel {k} staat in twee bladen')
        klassen.add(k)
        try:
            f = functies(lees(k.split('.')[0]), k)
        except FileNotFoundError:
            raise Fout(f'modules/{mod}.json: brugdeel {k} bestaat niet') from None
        for _, naam, _ in f:
            if naam in van:
                raise Fout(f'brugfunctie {naam} staat in {van[naam]} en in {k}')
            van[naam] = k
        uit.append((mod, k, f))
    return uit


def java(lijst):
    velden, maak, doe, namen = [], [], [], []
    for mod, k, fs in lijst:
        v = 'd' + k.replace('.', '')
        namen.append(v)
        velden.append(f'    private final {k} {v};')
        maak.append(f'        {v} = new {k}(a);')
        doe.append(f'\n    // {mod}: {k}')
        for terug, naam, par in fs:
            p = ', '.join(f'{s} {n}' for s, n in par)
            geef = '' if terug == 'void' else 'return '
            doe.append(f'    @JavascriptInterface public {terug} {naam}({p}) {{ {geef}{v}.{naam}({", ".join(n for _, n in par)}); }}')
    return '\n'.join([
        'package nl.rene.tools;', '', 'import android.webkit.JavascriptInterface;', '',
        '/** Gemaakt door tools/modules-brug.py uit de modulebladen (veld "brug"); niet met de hand bewerken. */',
        'public final class ModuleBrug {', *velden, '', '    ModuleBrug(MainActivity a) {', *maak, '    }', '',
        '    /** Alle delen, voor de uitkomst van een kiezer of toestemming (BrugDeel.resultaat); niet voor de interface. */',
        f'    BrugDeel[] delen() {{ return new BrugDeel[]{{{", ".join(namen)}}}; }}', *doe, '}', ''])


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit('gebruik: modules-brug.py <uitvoer.java>')
    try:
        tekst = java(alles())
    except Fout as e:
        raise SystemExit(f'✗ {e}')
    with open(sys.argv[1], 'w', encoding='utf-8') as f:
        f.write(tekst)
