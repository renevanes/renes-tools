#!/usr/bin/env python3
"""Veranderde een moduleblad iets wat in de APK komt? (publish.sh, voor NATIVE_LEVEL)

build.sh maakt Java uit de velden "haak" en "brug" van de modulebladen (tools/modules-haken.py, tools/modules-brug.py).
De rest van een moduleblad (scripts, schermen, tools) gaat alleen over de interface. Daarom staat modules/ niet in
APK_PATHS, maar kijkt publish.sh met dit script of "id", "haak" of "brug" van een veranderd blad anders werd.

Aanroepen: python3 tools/publicatie-modules.py <oude commit> <nieuwe commit>
Uitgang 0 = niets voor de APK, 1 = wel (NATIVE_LEVEL omhoog). Elke andere fout ook niet 0: liever een APK te veel.
"""
import json
import subprocess
import sys

VELDEN = ('id', 'haak', 'brug')


def blad(rev, pad):
    """De velden die in de APK komen, None als het blad er bij die commit niet is."""
    r = subprocess.run(['git', 'show', f'{rev}:{pad}'], capture_output=True)
    if r.returncode != 0:
        return None
    try:
        m = json.loads(r.stdout.decode('utf-8'))
    except ValueError:
        return 'ongeldig'
    if not isinstance(m, dict):
        return 'ongeldig'
    return {k: m.get(k) for k in VELDEN}


def leeg(b):
    return b is None or (isinstance(b, dict) and not b.get('haak') and not b.get('brug'))


def veranderd(oud, nieuw):
    namen = subprocess.run(['git', 'diff', '--no-renames', '--name-only', oud, nieuw, '--', 'modules'],
                           capture_output=True, text=True, check=True).stdout.split()
    uit = []
    for pad in namen:
        if not pad.endswith('.json') or pad.endswith('/bekend.json'):
            continue
        a, b = blad(oud, pad), blad(nieuw, pad)
        if a != b and not (leeg(a) and leeg(b)):
            uit.append(pad)
    return uit


def main():
    if len(sys.argv) != 3:
        print(__doc__.strip().splitlines()[0], file=sys.stderr)
        return 2
    uit = veranderd(sys.argv[1], sys.argv[2])
    for pad in uit:
        print(f'{pad}: "haak" of "brug" veranderd (komt in de APK)')
    return 1 if uit else 0


if __name__ == '__main__':
    sys.exit(main())
