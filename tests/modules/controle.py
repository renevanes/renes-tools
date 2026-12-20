#!/usr/bin/env python3
"""Bewaker van de modulebladen (modules/*.json, plan "Tools modulair", fase 0).

Elke toepassing is een module met een moduleblad. Deze controle eist dat de bladen samen precies de app beschrijven:
- elk onderdeel uit web/src/volgorde.txt (behalve kern:) hoort bij precies één module;
- elke Java-klasse in app/src/nl/rene/tools hoort bij precies één module;
- elke tool uit TOOLS (00-tools.js) hoort bij precies één module;
- elk patroon in een blad wijst iets aan (geen verouderde regels);
- wat een module nodig heeft bestaat, zonder kringen; een module in de Play-versie heeft alleen Play-modules nodig;
- de tools van het Play-profiel (play/basis.json) horen bij een module met "play": true.
Nieuw script, scherm, klasse of tool = een regel in het moduleblad van die toepassing (of een nieuw blad).
"""
import fnmatch, json, os, re, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOORTEN = {'basis', 'bibliotheek', 'toepassing'}
VELDEN = {'format', 'id', 'naam', 'soort', 'uitleg', 'tools', 'nodig', 'web', 'java', 'play'}


def lees(p):
    with open(p, encoding='utf-8') as f:
        return f.read()


def eigenaren(namen, mods, veld, wat):
    """Per naam de modules waarvan een patroon in `veld` hem aanwijst; plus patronen die niets aanwijzen."""
    fout, gebruikt = [], set()
    for n in namen:
        bij = []
        for m in mods:
            for p in m.get(veld, []):
                if fnmatch.fnmatchcase(n, p):
                    bij.append(m['id'])
                    gebruikt.add((m['id'], p))
        if not bij:
            fout.append(f'{wat} {n} hoort bij geen module')
        elif len(bij) > 1:
            fout.append(f'{wat} {n} hoort bij meer modules: {", ".join(bij)}')
    for m in mods:
        for p in m.get(veld, []):
            if (m['id'], p) not in gebruikt:
                fout.append(f'modules/{m["id"]}.json: {veld} "{p}" wijst niets aan')
    return fout


def controleer(mods, web, java, tools, play_tools):
    fout = []
    ids = {}
    for m in mods:
        i = m.get('id', '?')
        if m.get('format') != 1:
            fout.append(f'modules/{i}.json: format moet 1 zijn')
        if not re.fullmatch(r'[a-z][a-z0-9]*', str(i)):
            fout.append(f'modules/{i}.json: ongeldige id')
        if i in ids:
            fout.append(f'module {i} staat er twee keer')
        ids[i] = m
        if set(m) - VELDEN:
            fout.append(f'modules/{i}.json: onbekende velden {sorted(set(m) - VELDEN)}')
        if m.get('soort') not in SOORTEN:
            fout.append(f'modules/{i}.json: soort moet een van {sorted(SOORTEN)} zijn')
        if not isinstance(m.get('naam'), str) or not m['naam'].strip():
            fout.append(f'modules/{i}.json: naam ontbreekt')
        for v in ('tools', 'nodig', 'web', 'java'):
            if not isinstance(m.get(v), list) or any(not isinstance(x, str) or not x for x in m.get(v) or []):
                fout.append(f'modules/{i}.json: {v} moet een lijst met namen zijn')
        if not isinstance(m.get('play'), bool):
            fout.append(f'modules/{i}.json: play moet true of false zijn')
    if fout:
        return fout
    if [m['id'] for m in mods if m['soort'] == 'basis'] != ['basis']:
        fout.append('er moet precies één module "basis" zijn, van soort basis')
    fout += eigenaren(web, mods, 'web', 'onderdeel')
    fout += eigenaren(java, mods, 'java', 'Java-klasse')
    # tools: exacte namen
    van = {}
    for m in mods:
        for t in m['tools']:
            if t not in tools:
                fout.append(f'modules/{m["id"]}.json: tool {t} staat niet in TOOLS')
            van.setdefault(t, []).append(m['id'])
    for t in tools:
        if len(van.get(t, [])) != 1:
            fout.append(f'tool {t} hoort bij {len(van.get(t, []))} modules (moet 1 zijn)')
    # afhankelijkheden
    for m in mods:
        for n in m['nodig']:
            if n not in ids:
                fout.append(f'modules/{m["id"]}.json: nodig {n} bestaat niet')
            elif n == 'basis':
                fout.append(f'modules/{m["id"]}.json: basis is er altijd, niet noemen bij nodig')
            elif m['play'] and not ids[n]['play']:
                fout.append(f'modules/{m["id"]}.json: zit in de Play-versie maar heeft {n} nodig, die er niet in zit')
    def kring(i, pad):
        if i in pad:
            return pad[pad.index(i):] + [i]
        for n in ids.get(i, {}).get('nodig', []):
            k = kring(n, pad + [i])
            if k:
                return k
        return None
    for i in ids:
        k = kring(i, [])
        if k:
            fout.append('kring in nodig: ' + ' → '.join(k))
            break
    for t in play_tools:
        ms = van.get(t, [])
        if ms and not ids[ms[0]]['play']:
            fout.append(f'tool {t} zit in de Play-versie, maar module {ms[0]} heeft "play": false')
    return fout


def lees_app():
    mdir = os.path.join(ROOT, 'modules')
    mods = []
    for n in sorted(os.listdir(mdir)):
        if not n.endswith('.json'):
            continue
        m = json.loads(lees(os.path.join(mdir, n)))
        if m.get('id') != n[:-5]:
            raise SystemExit(f'✗ modules/{n}: id is niet gelijk aan de bestandsnaam')
        mods.append(m)
    web = [r.strip() for r in lees(os.path.join(ROOT, 'web/src/volgorde.txt')).splitlines()
           if r.strip() and not r.startswith('#') and not r.startswith('kern:')]
    jd = os.path.join(ROOT, 'app/src/nl/rene/tools')
    java = sorted(n[:-5] for n in os.listdir(jd) if n.endswith('.java'))
    tools = json.loads(subprocess.run(['node', '-e', "process.stdout.write(JSON.stringify(Object.keys(require('./tools/tool-register.js').readTools())))"],
                                      cwd=ROOT, capture_output=True, text=True, check=True).stdout)
    play = json.loads(lees(os.path.join(ROOT, 'play/basis.json')))['tools']
    return mods, web, java, tools, play


def zelftest():
    def blad(i, **k):
        return {'format': 1, 'id': i, 'naam': i, 'soort': k.get('soort', 'toepassing'), 'tools': k.get('tools', []),
                'nodig': k.get('nodig', []), 'web': k.get('web', []), 'java': k.get('java', []), 'play': k.get('play', False)}
    goed = [blad('basis', soort='basis', web=['kop.html'], java=['App'], play=True),
            blad('radio', tools=['radio'], web=['script/08-radio.js'], java=['Radio*'], nodig=['speler'], play=True),
            blad('speler', soort='bibliotheek', web=['speler.html'], java=['Player'], play=True)]
    web, java = ['kop.html', 'speler.html', 'script/08-radio.js'], ['App', 'Player', 'Radio', 'RadioService']
    assert controleer(goed, web, java, ['radio'], ['radio']) == [], controleer(goed, web, java, ['radio'], ['radio'])
    def fout(mods, w=web, j=java, t=('radio',), p=('radio',)):
        return controleer(mods, list(w), list(j), list(t), list(p))
    assert any('hoort bij geen module' in f for f in fout(goed, j=java + ['Nieuw']))
    assert any('meer modules' in f for f in fout([*goed[:2], {**goed[2], 'java': ['Player', 'Radio']}]))
    assert any('wijst niets aan' in f for f in fout([{**goed[0], 'web': ['kop.html', 'weg.js']}, *goed[1:]]))
    assert any('tool radio hoort bij 0' in f for f in fout(goed, t=('radio', 'x')) + fout([goed[0], {**goed[1], 'tools': []}, goed[2]]))
    assert any('bestaat niet' in f for f in fout([goed[0], {**goed[1], 'nodig': ['weg']}, goed[2]]))
    assert any('die er niet in zit' in f for f in fout([goed[0], goed[1], {**goed[2], 'play': False}]))
    assert any('kring' in f for f in fout([goed[0], goed[1], {**goed[2], 'nodig': ['radio']}]))
    assert any('play": false' in f for f in fout([goed[0], {**goed[1], 'play': False, 'nodig': []}, goed[2]]))
    assert any('format' in f for f in fout([{**goed[0], 'format': 2}, *goed[1:]]))
    print('✓ zelftest modulebladen')


if __name__ == '__main__':
    if '--zelftest' in sys.argv:
        zelftest()
        sys.exit(0)
    f = controleer(*lees_app())
    for r in f:
        print('✗', r)
    if f:
        sys.exit(1)
    print('✓ modulebladen: elk onderdeel, elke klasse en elke tool hoort bij precies één module')
