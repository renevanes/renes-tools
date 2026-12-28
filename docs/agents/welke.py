#!/usr/bin/env python3
"""Welke uitleg uit docs/agents/ hoort bij deze bestanden?

  python3 docs/agents/welke.py web/src/script/38-podcasts.js app/src/nl/rene/tools/Nieuws.java
  python3 docs/agents/welke.py            # wat er op deze branch veranderde (ten opzichte van origin/main)

Elke uitleg noemt op de tweede regel bij welke modules (modules/*.json) en paden hij hoort:
  <!-- modules: podcasts speler | paden: kern/web/* -->
"""
import fnmatch, glob, json, os, re, subprocess, sys

HIER = os.path.dirname(os.path.abspath(__file__))
WORTEL = os.path.dirname(os.path.dirname(HIER))
KOP = re.compile(r'<!-- modules: ?(.*?) ?\| paden: ?(.*?) ?-->')


def lees(p):
    with open(p, encoding='utf-8') as f:
        return f.read()


def uitleg():
    """Per uitleg de titel, de modules en de paden (None als de tweede regel niet klopt)."""
    uit = {}
    for p in sorted(glob.glob(os.path.join(HIER, '*.md'))):
        regels = lees(p).split('\n', 2)
        m = KOP.fullmatch(regels[1].strip()) if len(regels) > 1 else None
        uit[os.path.basename(p)[:-3]] = (regels[0].lstrip('# '), m.group(1).split() if m else None, m.group(2).split() if m else None)
    return uit


def bladen():
    return [json.loads(lees(p)) for p in sorted(glob.glob(os.path.join(WORTEL, 'modules', '*.json'))) if not p.endswith('bekend.json')]


def modules_van(pad, mods):
    """De modules waar een bestand bij hoort (een map: alles wat erin staat)."""
    uit = set()
    for m in mods:
        if any(raakt(pad, 'web/src/' + p) for p in m.get('web', [])) \
                or any(raakt(pad, 'app/src/nl/rene/tools/' + p + '.java') for p in m.get('java', [])):
            uit.add(m['id'])
    return uit


def raakt(pad, patroon):
    """Past het bestand bij het patroon, of ligt een van beide in de andere map?"""
    return fnmatch.fnmatchcase(pad, patroon) or patroon.startswith(pad + '/') or fnmatch.fnmatchcase(pad + '/', patroon)


def zoek(paden, docs, mods):
    """Uitleg -> de bestanden waarom hij erbij hoort."""
    uit = {}
    for pad in paden:
        eigen = modules_van(pad, mods)
        for naam, (_, ms, ps) in docs.items():
            if eigen & set(ms or ()) or any(raakt(pad, p) for p in ps or ()) or pad == f'docs/agents/{naam}.md':
                uit.setdefault(naam, []).append(pad)
    return uit


def veranderd():
    def git(*a):
        r = subprocess.run(['git', '-C', WORTEL, *a], capture_output=True, text=True)
        return r.stdout.splitlines() if r.returncode == 0 else []
    basis = git('merge-base', 'origin/main', 'HEAD')
    if not basis:
        sys.exit('Geen gezamenlijk punt met origin/main (ondiepe kloon?): doe git fetch --depth=50 origin main, of noem de bestanden zelf.')
    return sorted(set(git('diff', '--name-only', basis[0]) + git('ls-files', '--others', '--exclude-standard')))


def main():
    paden = [os.path.relpath(os.path.abspath(p), WORTEL) for p in sys.argv[1:]] or veranderd()
    docs = uitleg()
    gevonden = zoek(paden, docs, bladen())
    if not paden:
        print('Niets veranderd op deze branch.')
    for naam in sorted(gevonden):
        b = gevonden[naam]
        print(f'docs/agents/{naam}.md  {docs[naam][0]}  ({", ".join(os.path.basename(x) for x in b[:3])}{" …" if len(b) > 3 else ""})')

    los = [p for p in paden if not any(p in b for b in gevonden.values())]
    if los:
        print(f'Zonder eigen uitleg (kijk in de tabellen van AGENTS.md of er een onderwerp past): {", ".join(los[:10])}{" …" if len(los) > 10 else ""}')


if __name__ == '__main__':
    main()
