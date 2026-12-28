#!/usr/bin/env python3
"""Bewaker van de handleiding voor agents (vanuit tests/run-ui.sh; --zelftest controleert de bewaker zelf).

AGENTS.md wordt bij elke opdracht helemaal gelezen en was in december 2026 gegroeid tot 353 kB. Daarom:
- AGENTS.md blijft klein (MAX_KERN) en noemt elke uitleg in docs/agents/ precies één keer in de tabellen;
- elke uitleg heeft een titel, zegt bij welke modules en paden hij hoort, blijft leesbaar (MAX_UITLEG) en verwijst naar iets
  dat bestaat.
"""
import os, re, sys

WORTEL = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.join(WORTEL, 'docs', 'agents'))
sys.dont_write_bytecode = True
import welke  # noqa: E402

MAX_KERN = 24_000    # bytes; stond op 18.000 na het splitsen (28-12-2026)
MAX_UITLEG = 32_000  # groter: deel hem op per onderwerp
LINK = re.compile(r'\]\(([^)#\s]+)(?:#[^)]*)?\)')


def controleer(kern, docs, modules, bestaat, paden):
    """docs: naam -> (tekst, titel, modules, paden)."""
    fout = []
    n = len(kern.encode())
    if n > MAX_KERN:
        fout.append(f'AGENTS.md is {n} bytes (hooguit {MAX_KERN}): zet wat niet voor elke wijziging geldt in docs/agents/')
    rijen = re.findall(r'^\| \[([a-z0-9-]+)\]\(docs/agents/([a-z0-9-]+)\.md\) \| .+ \|$', kern, re.M)
    for a, b in rijen:
        if a != b:
            fout.append(f'AGENTS.md: rij {a} verwijst naar {b}.md')
    namen = [b for _, b in rijen]
    for d in docs:
        if namen.count(d) != 1:
            fout.append(f'docs/agents/{d}.md staat {namen.count(d)} keer in de tabellen van AGENTS.md (moet één keer)')
    for d in set(namen) - set(docs):
        fout.append(f'AGENTS.md noemt docs/agents/{d}.md, maar dat bestand is er niet')
    for d, (tekst, titel, ms, ps) in docs.items():
        n = len(tekst.encode())
        if n > MAX_UITLEG:
            fout.append(f'docs/agents/{d}.md is {n} bytes (hooguit {MAX_UITLEG}): deel hem op per onderwerp')
        if not tekst.startswith('# ') or not titel:
            fout.append(f'docs/agents/{d}.md begint niet met een titel (# …)')
        if ms is None:
            fout.append(f'docs/agents/{d}.md: de tweede regel moet "<!-- modules: … | paden: … -->" zijn')
            continue
        for m in ms:
            if m not in modules:
                fout.append(f'docs/agents/{d}.md: module {m} bestaat niet')
        for p in ps:
            if not any(welke.raakt(x, p) for x in paden):
                fout.append(f'docs/agents/{d}.md: pad {p} wijst niets aan')
        for l in LINK.findall(tekst):
            if '://' not in l and not bestaat(os.path.normpath(os.path.join('docs/agents', l))):
                fout.append(f'docs/agents/{d}.md: verwijzing naar {l} bestaat niet')
    for l in LINK.findall(kern):
        if '://' not in l and not bestaat(l):
            fout.append(f'AGENTS.md: verwijzing naar {l} bestaat niet')
    return fout


def zelftest():
    kern = '| [a](docs/agents/a.md) | iets |\n'
    goed = {'a': ('# A\n<!-- modules: m | paden: app/* -->\n[b](b.md)', 'A', ['m'], ['app/*'])}
    ok = lambda p: True

    def moet(kern, docs, woord, bestaat=ok):
        f = controleer(kern, docs, {'m'}, bestaat, ['app/x'])
        if not any(woord in x for x in f):
            sys.exit(f'zelftest: "{woord}" niet gemeld ({f})')
    f = controleer(kern, goed, {'m'}, ok, ['app/x'])
    if f:
        sys.exit(f'zelftest: ten onrechte gemeld {f}')
    moet(kern + 'x' * MAX_KERN, goed, 'AGENTS.md is')
    moet('', goed, '0 keer')
    moet(kern + kern, goed, '2 keer')
    moet(kern, {}, 'is er niet')
    moet(kern, {'a': ('# A' + 'x' * MAX_UITLEG, 'A', [], [])}, 'deel hem op')
    moet(kern, {'a': ('A', 'A', [], [])}, 'titel')
    moet(kern, {'a': ('# A', 'A', None, None)}, 'tweede regel')
    moet(kern, {'a': ('# A', 'A', ['weg'], [])}, 'module weg')
    moet(kern, {'a': ('# A', 'A', [], ['kern/*'])}, 'wijst niets aan')
    moet(kern, goed, 'verwijzing naar b.md', lambda p: p != 'docs/agents/b.md')
    mods = [{'id': 'm', 'web': ['script/38-*.js'], 'java': ['Podcast*']}]
    docs = {'p': ('P', ['m'], []), 'q': ('Q', [], ['kern/web/*'])}
    for pad, wil in (('web/src/script/38-podcasts.js', {'p'}), ('app/src/nl/rene/tools/PodcastX.java', {'p'}),
                     ('kern/web/script/regio.js', {'q'}), ('kern/web', {'q'}), ('README.md', set())):
        if set(welke.zoek([pad], docs, mods)) != wil:
            sys.exit(f'zelftest: verkeerde uitleg bij {pad}')
    print('Handleiding: zelftest in orde')


def main():
    if '--zelftest' in sys.argv:
        return zelftest()
    docs = {n: (welke.lees(os.path.join(welke.HIER, n + '.md')), t, m, p) for n, (t, m, p) in welke.uitleg().items()}
    paden = []
    for wortel, mappen, namen in os.walk(WORTEL):
        mappen[:] = [m for m in mappen if m not in ('.git', 'node_modules', 'build', 'build-play')]
        paden += [os.path.relpath(os.path.join(wortel, n), WORTEL) for n in namen]
    fout = controleer(welke.lees(os.path.join(WORTEL, 'AGENTS.md')), docs, {m['id'] for m in welke.bladen()},
                      lambda p: os.path.exists(os.path.join(WORTEL, p)), paden)
    if fout:
        print('Handleiding voor agents (AGENTS.md en docs/agents/):')
        print('\n'.join('- ' + f for f in fout))
        sys.exit(1)
    print(f'Handleiding: AGENTS.md en {len(docs)} keer uitleg in orde')


if __name__ == '__main__':
    main()
