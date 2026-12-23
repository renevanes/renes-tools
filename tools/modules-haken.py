#!/usr/bin/env python3
"""Maakt ModuleHaken.java uit de modulebladen (modules/*.json, veld "haak"): de lijst die ModuleHaak.alle() teruggeeft.

Gebruik: python3 tools/modules-haken.py <uitvoer.java>   (build.sh, build-play.sh en tests/cloudsessie/java-bouwen.sh)
Zo noemt de basis geen enkele toepassing bij naam: het moduleblad zegt welke klasse de haken van die toepassing heeft.
De controle of die klasse bestaat en bij de module hoort, staat in tests/modules/controle.py.
"""
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
NAAM = re.compile(r'^[A-Z][A-Za-z0-9]*$')
ID = re.compile(r'^[a-z][a-z0-9]*$')


def haken(mdir):
    uit = []
    for n in sorted(os.listdir(mdir)):
        if not n.endswith('.json') or n == 'bekend.json':
            continue
        with open(os.path.join(mdir, n), encoding='utf-8') as f:
            m = json.load(f)
        h = m.get('haak')
        if h is None:
            continue
        if not isinstance(h, str) or not NAAM.match(h) or not ID.match(str(m.get('id', ''))):
            raise SystemExit(f'✗ modules/{n}: "haak" moet een klassenaam zijn')
        uit.append((m['id'], h))
    return uit


def java(lijst):
    regels = ',\n'.join(f'                zet(new {k}(), "{i}")' for i, k in lijst)
    return f'''package nl.rene.tools;

/** Gemaakt door tools/modules-haken.py uit de modulebladen (veld "haak"); niet met de hand bewerken. */
final class ModuleHaken {{
    private ModuleHaken() {{ }}

    private static volatile ModuleHaak[] lijst;

    static ModuleHaak[] alle() {{
        ModuleHaak[] a = lijst;
        if (a == null) {{
            a = new ModuleHaak[]{{
{regels}
            }};
            lijst = a;
        }}
        return a.clone();
    }}

    private static ModuleHaak zet(ModuleHaak h, String id) {{
        h.id = id;
        return h;
    }}
}}
'''


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit('gebruik: modules-haken.py <uitvoer.java>')
    with open(sys.argv[1], 'w', encoding='utf-8') as f:
        f.write(java(haken(os.path.join(ROOT, 'modules'))))
