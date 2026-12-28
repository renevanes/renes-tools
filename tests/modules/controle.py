#!/usr/bin/env python3
"""Bewaker van de modulebladen (modules/*.json, plan "Tools modulair", fase 0).

Elke toepassing is een module met een moduleblad. Deze controle eist dat de bladen samen precies de app beschrijven:
- elk onderdeel uit web/src/volgorde.txt (behalve kern:) hoort bij precies één module;
- elke Java-klasse in app/src/nl/rene/tools hoort bij precies één module;
- elke tool uit TOOLS (00-tools.js) hoort bij precies één module;
- elk patroon in een blad wijst iets aan (geen verouderde regels);
- wat een module nodig heeft bestaat, zonder kringen; een module in de Play-versie heeft alleen Play-modules nodig;
- de tools en onderdelen van het Play-profiel (play/basis.json) horen bij een module met "play": true;
- elke Java-verwijzing naar een klasse van een andere module (niet basis; ook vanuit basis) staat bij nodig, of in
  modules/bekend.json: de lijst van verwijzingen die nog ontvlochten moeten worden. Die lijst mag alleen krimpen:
  een nieuwe verwijzing faalt, en een verwijzing die weg is moet ook uit de lijst.
Nieuw script, scherm, klasse of tool = een regel in het moduleblad van die toepassing (of een nieuw blad).
"""
import fnmatch, importlib.util, json, os, re, subprocess, sys
from collections import defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
_spec = importlib.util.spec_from_file_location('modules_brug', os.path.join(ROOT, 'tools', 'modules-brug.py'))
modules_brug = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(modules_brug)
SOORTEN = {'basis', 'bibliotheek', 'toepassing'}
VELDEN = {'format', 'id', 'naam', 'soort', 'uitleg', 'tools', 'nodig', 'web', 'java', 'play', 'haak', 'brug'}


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
                    if m['id'] in bij:
                        fout.append(f'modules/{m["id"]}.json: {wat} {n} staat er via twee patronen in')
                    else:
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


def controleer(mods, web, java, tools, play_tools, play_onderdelen=()):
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
        if 'haak' in m and not (isinstance(m['haak'], str) and re.fullmatch(r'[A-Z][A-Za-z0-9]*', m['haak'])):
            fout.append(f'modules/{i}.json: haak moet de naam van een Java-klasse zijn')
        if not (isinstance(m.get('brug', []), list) and all(isinstance(k, str) and modules_brug.NAAM.fullmatch(k) for k in m.get('brug', []))):
            fout.append(f'modules/{i}.json: brug moet een lijst namen van Java-klassen zijn')
    if fout:
        return fout
    if [m['id'] for m in mods if m['soort'] == 'basis'] != ['basis']:
        fout.append('er moet precies één module "basis" zijn, van soort basis')
    fout += eigenaren(web, mods, 'web', 'onderdeel')
    fout += eigenaren(java, mods, 'java', 'Java-klasse')
    # tools: exacte namen
    van = {}
    for m in mods:
        for v in ('tools', 'nodig', 'web', 'java'):
            if len(set(m[v])) != len(m[v]):
                fout.append(f'modules/{m["id"]}.json: dubbele regel in {v}')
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
        if not ms:
            fout.append(f'tool {t} uit play/basis.json staat niet in TOOLS')
        elif not ids[ms[0]]['play']:
            fout.append(f'tool {t} zit in de Play-versie, maar module {ms[0]} heeft "play": false')
    for k in play_onderdelen:
        ms = [m for m in mods if any(fnmatch.fnmatchcase(k, p) for p in m['java'])]
        if not ms:
            fout.append(f'onderdeel .{k} uit play/basis.json hoort bij geen module')
        elif not ms[0]['play']:
            fout.append(f'onderdeel .{k} zit in de Play-versie, maar module {ms[0]["id"]} heeft "play": false')
    return fout


def zonder_commentaar_en_tekst(s):
    """Java zonder commentaar, teksten ("…", \"\"\"…\"\"\") en tekens ('…'), in één doorloop van links naar rechts."""
    uit, i, n = [], 0, len(s)
    while i < n:
        if s.startswith('//', i):
            j = s.find('\n', i)
            i = n if j < 0 else j
        elif s.startswith('/*', i):
            j = s.find('*/', i + 2)
            i, _ = (n if j < 0 else j + 2), uit.append(' ')
        elif s.startswith('\"\"\"', i):
            j = s.find('\"\"\"', i + 3)
            i, _ = (n if j < 0 else j + 3), uit.append('""')
        elif s[i] in '"\'':
            q, j = s[i], i + 1
            while j < n and s[j] != q and s[j] != '\n':
                j += 2 if s[j] == '\\' else 1
            i, _ = j + 1, uit.append(q + q)
        else:
            uit.append(s[i])
            i += 1
    return ''.join(uit)


def verwijzingen(mods, bronnen):
    """(module, andere module) → klassen in de andere module die de module noemt; basis telt niet als doel."""
    eigen = {}
    for m in mods:
        for k in bronnen:
            if any(fnmatch.fnmatchcase(k, p) for p in m['java']):
                eigen[k] = m['id']
    uit = defaultdict(set)
    for k, bron in bronnen.items():
        van = eigen.get(k)
        for naam in set(re.findall(r'\b([A-Z][A-Za-z0-9_]*)\b', zonder_commentaar_en_tekst(bron))):
            naar = eigen.get(naam)
            if van and naar and naar != van and naar != 'basis':
                uit[(van, naar)].add(naam)
    return uit


def echte(mods, bronnen):
    """Verwijzingen 'a → b: Klasse' in de Java-code die niet (via via) bij nodig van a staan."""
    nodig = {m['id']: set(m['nodig']) for m in mods}
    def bereik(i, gezien=None):
        gezien = gezien if gezien is not None else set()
        for n in nodig.get(i, ()):
            if n not in gezien:
                gezien.add(n)
                bereik(n, gezien)
        return gezien
    return {f'{a} → {b}: {k}' for (a, b), ks in verwijzingen(mods, bronnen).items() if b not in bereik(a) for k in ks}


def afhankelijkheden(mods, bronnen, bekend):
    """Verwijzingen die niet bij nodig staan, moeten precies in bekend (modules/bekend.json) staan."""
    fout, echt = [], echte(mods, bronnen)
    if len(set(bekend)) != len(bekend):
        fout.append('modules/bekend.json: een verwijzing staat er twee keer in')
    for r in sorted(echt - set(bekend)):
        fout.append(f'nieuwe verwijzing {r}: zet {r.split(" → ")[1].split(":")[0]} bij nodig of maak het los (niet aan modules/bekend.json toevoegen)')
    for r in sorted(set(bekend) - echt):
        fout.append(f'verwijzing {r} is weg: haal hem uit modules/bekend.json')
    return fout


def haken(mods, bronnen):
    """Elke haak (veld "haak") is een klasse van die module (niet basis) die ModuleHaak uitbreidt; elke uitbreiding staat in een blad."""
    fout, genoemd = [], {}
    for m in mods:
        h = m.get('haak')
        if h is None:
            continue
        if m['soort'] == 'basis':
            fout.append(f'modules/{m["id"]}.json: de basis heeft geen haak')
        if h in genoemd:
            fout.append(f'haak {h} staat in twee bladen: {genoemd[h]} en {m["id"]}')
        genoemd[h] = m['id']
        if h not in bronnen:
            fout.append(f'modules/{m["id"]}.json: haak {h} bestaat niet in app/src/nl/rene/tools')
            continue
        if not any(fnmatch.fnmatchcase(h, p) for p in m['java']):
            fout.append(f'modules/{m["id"]}.json: haak {h} hoort niet bij deze module (zet hem bij java)')
        if not re.search(r'\bclass\s+' + h + r'\s+extends\s+ModuleHaak\b', zonder_commentaar_en_tekst(bronnen[h])):
            fout.append(f'modules/{m["id"]}.json: haak {h} breidt ModuleHaak niet uit')
    for n, b in sorted(bronnen.items()):
        if n not in genoemd and re.search(r'\bextends\s+ModuleHaak\b', zonder_commentaar_en_tekst(b)):
            fout.append(f'{n} breidt ModuleHaak uit maar staat in geen moduleblad bij haak (dan roept niemand hem aan)')
    return fout


def los_getal(s):
    """Een kiezer of toestemming met een los getal als code (het laatste argument), in plaats van een naam."""
    for m in re.finditer(r'\b(?:startActivityForResult|requestPermissions)\(', s):
        i, diep = m.end(), 1
        while i < len(s) and diep:
            diep += {'(': 1, ')': -1}.get(s[i], 0)
            i += 1
        if re.search(r',\s*\d+\s*$', s[m.end():i - 1]):
            return True
    return False


def bruggen(mods, bronnen):
    """Elk brugdeel (veld "brug") is een klasse van die module die BrugDeel uitbreidt, elke uitbreiding staat in een blad, en een
    functienaam komt maar één keer voor (tools/modules-brug.py maakt er samen ModuleBrug van)."""
    fout, genoemd = [], {}
    for m in mods:
        for k in m.get('brug', []):
            hoofd, los = k.split('.')[0], k.split('.')[-1]
            if k in genoemd:
                fout.append(f'brugdeel {k} staat in twee bladen: {genoemd[k]} en {m["id"]}')
            genoemd[k] = m['id']
            if not any(fnmatch.fnmatchcase(hoofd, p) for p in m['java']):
                fout.append(f'modules/{m["id"]}.json: brugdeel {k} hoort niet bij deze module (zet hem bij java)')
            if not re.search(r'\bclass\s+' + los + r'\s+extends\s+BrugDeel\b', zonder_commentaar_en_tekst(bronnen.get(hoofd, ''))):
                fout.append(f'modules/{m["id"]}.json: brugdeel {k} bestaat niet of breidt BrugDeel niet uit')
    for n, b in sorted(bronnen.items()):
        for los in re.findall(r'\bclass\s+(\w+)\s+extends\s+BrugDeel\b', zonder_commentaar_en_tekst(b)):
            if (n if los == n else f'{n}.{los}') not in genoemd:
                fout.append(f'{n}: {los} breidt BrugDeel uit maar staat in geen moduleblad bij brug (dan ziet de interface hem niet)')
    # één antwoord hoort bij één deel: de codes van kiezers en toestemmingen (startActivityForResult, requestPermissions) zijn uniek
    codes = {'90': 'kern Lock.REQ_CONFIRM'}  # MainActivity handelt die zelf af, vóór de delen
    for n in sorted({k.split('.')[0] for k in genoemd} | {'MainActivity', 'Rechten', 'MasterPhotos', 'MasterContacts'}):
        for regel in re.findall(r'\bstatic\s+final\s+int\s+([^;]+);', zonder_commentaar_en_tekst(bronnen.get(n, ''))):
            for naam, code in re.findall(r'\b(REQ_\w+|REQUEST|PERMISSION)\s*=\s*(\d+)', regel):
                if code in codes:
                    fout.append(f'code {code} staat bij {codes[code]} en bij {n}.{naam}: dan krijgt het verkeerde deel het antwoord')
                codes[code] = f'{n}.{naam}'
        if n in bronnen and los_getal(zonder_commentaar_en_tekst(bronnen[n])):
            fout.append(f'{n}: geef de code van een kiezer of toestemming een naam (REQ_…), dan is na te kijken of hij uniek is')
    if not fout:
        try:
            namen = {}
            for k in genoemd:
                for _, f, _ in modules_brug.functies(bronnen[k.split('.')[0]], k):
                    if f in namen:
                        fout.append(f'brugfunctie {f} staat in {namen[f]} en in {k}')
                    namen[f] = k
        except modules_brug.Fout as e:
            fout.append(str(e))
    return fout


def lees_app():
    mdir = os.path.join(ROOT, 'modules')
    mods = []
    for n in sorted(os.listdir(mdir)):
        if not n.endswith('.json') or n == 'bekend.json':
            continue
        try:
            m = json.loads(lees(os.path.join(mdir, n)))
        except json.JSONDecodeError as e:
            raise SystemExit(f'✗ modules/{n} is geen geldige JSON (regel {e.lineno})')
        if not isinstance(m, dict) or m.get('id') != n[:-5]:
            raise SystemExit(f'✗ modules/{n}: id is niet gelijk aan de bestandsnaam')
        mods.append(m)
    web = [r.strip() for r in lees(os.path.join(ROOT, 'web/src/volgorde.txt')).splitlines()
           if r.strip() and not r.strip().startswith('#') and not r.strip().startswith('kern:')]
    jd = os.path.join(ROOT, 'app/src/nl/rene/tools')
    bronnen = {n[:-5]: lees(os.path.join(jd, n)) for n in sorted(os.listdir(jd)) if n.endswith('.java')}
    try:
        tools = json.loads(subprocess.run(['node', '-e', "process.stdout.write(JSON.stringify(Object.keys(require('./tools/tool-register.js').readTools())))"],
                                          cwd=ROOT, capture_output=True, text=True, check=True).stdout)
    except (OSError, subprocess.CalledProcessError, json.JSONDecodeError):
        raise SystemExit('✗ de tools uit web/src/script/00-tools.js zijn niet te lezen (node en tools/tool-register.js)')
    play = json.loads(lees(os.path.join(ROOT, 'play/basis.json')))
    onderdelen = [o.lstrip('.') for o in play.get('onderdelen', [])]
    try:
        bekend = json.loads(lees(os.path.join(mdir, 'bekend.json')))['verwijzingen']
    except (OSError, json.JSONDecodeError, KeyError, TypeError):
        raise SystemExit('✗ modules/bekend.json ontbreekt of is niet te lezen')
    return mods, web, bronnen, tools, play['tools'], onderdelen, bekend


def zelftest():
    def moet(ok, wat):
        if not ok:
            raise SystemExit('✗ zelftest modulebladen: ' + wat)
    def blad(i, **k):
        return {'format': 1, 'id': i, 'naam': i, 'soort': k.get('soort', 'toepassing'), 'tools': k.get('tools', []),
                'nodig': k.get('nodig', []), 'web': k.get('web', []), 'java': k.get('java', []), 'play': k.get('play', False)}
    goed = [blad('basis', soort='basis', web=['kop.html'], java=['App'], play=True),
            blad('radio', tools=['radio'], web=['script/08-radio.js'], java=['Radio*'], nodig=['speler'], play=True),
            blad('speler', soort='bibliotheek', web=['speler.html'], java=['Player'], play=True)]
    web, java = ['kop.html', 'speler.html', 'script/08-radio.js'], ['App', 'Player', 'Radio', 'RadioService']
    moet(controleer(goed, web, java, ['radio'], ['radio'], ['Radio']) == [], 'een goede indeling faalt')
    def fout(mods, w=web, j=java, t=('radio',), p=('radio',), o=()):
        return ' | '.join(controleer(mods, list(w), list(j), list(t), list(p), list(o)))
    moet('hoort bij geen module' in fout(goed, j=java + ['Nieuw']), 'een klasse zonder module valt niet op')
    moet('meer modules' in fout([*goed[:2], {**goed[2], 'java': ['Player', 'Radio']}]), 'een klasse in twee modules valt niet op')
    moet('twee patronen' in fout([goed[0], {**goed[1], 'java': ['Radio*', 'Radio']}, goed[2]]), 'twee patronen in één blad vallen niet op')
    moet('wijst niets aan' in fout([{**goed[0], 'web': ['kop.html', 'weg.js']}, *goed[1:]]), 'een verouderd patroon valt niet op')
    moet('tool x hoort bij 0' in fout(goed, t=('radio', 'x')), 'een tool zonder module valt niet op')
    moet('dubbele regel in tools' in fout([goed[0], {**goed[1], 'tools': ['radio', 'radio']}, goed[2]]), 'een dubbele tool valt niet op')
    moet('bestaat niet' in fout([goed[0], {**goed[1], 'nodig': ['weg']}, goed[2]]), 'een onbekende afhankelijkheid valt niet op')
    moet('die er niet in zit' in fout([goed[0], goed[1], {**goed[2], 'play': False}]), 'Play-module met niet-Play-afhankelijkheid valt niet op')
    moet('kring' in fout([goed[0], goed[1], {**goed[2], 'nodig': ['radio']}]), 'een kring valt niet op')
    moet('play": false' in fout([goed[0], {**goed[1], 'play': False, 'nodig': []}, goed[2]]), 'Play-tool in niet-Play-module valt niet op')
    moet('niet in TOOLS' in fout(goed, p=('radio', 'weg')), 'Play-tool die niet bestaat valt niet op')
    moet('onderdeel .RadioService' in fout([goed[0], {**goed[1], 'play': False, 'nodig': []}, goed[2]], p=(), o=('RadioService',)),
         'Play-onderdeel in niet-Play-module valt niet op')
    moet('format' in fout([{**goed[0], 'format': 2}, *goed[1:]]), 'een verkeerd format valt niet op')
    # afhankelijkheden in de Java-code
    bron = {'App': 'class App { }', 'Player': 'class Player { /* Radio */ String s = "Radio"; }',
            'Radio': 'class Radio { Player p; }', 'RadioService': 'class RadioService { App a; }'}
    moet(afhankelijkheden(goed, bron, []) == [], 'toegestane verwijzingen (nodig, naar basis, vanuit basis, commentaar, tekst) falen')
    los = [goed[0], {**goed[1], 'nodig': []}, {**goed[2], 'play': True}]
    moet(zonder_commentaar_en_tekst('a("*/*"); X /* b */ c(\'"\'); Y // Z\n"\\"" W') == 'a(""); X   c(\'\'); Y \n"" W',
         'commentaar en tekst worden niet goed weggehaald')
    moet(afhankelijkheden(goed, {**bron, 'Player': 'class Player { String s = "image/*"; Radio r; /* x */ }'}, []) != [],
         'een verwijzing na "image/*" valt weg')
    moet(any('nieuwe verwijzing radio → speler' in f for f in afhankelijkheden(los, bron, [])), 'een verwijzing buiten nodig valt niet op')
    moet(afhankelijkheden(los, bron, ['radio → speler: Player']) == [], 'een bekende verwijzing faalt')
    los2 = [los[0], los[1], {**los[2], 'java': ['Player*']}]
    moet(any('nieuwe verwijzing radio → speler: PlayerX' in f for f in afhankelijkheden(
        los2, {**bron, 'PlayerX': 'class PlayerX { }', 'Radio': 'class Radio { Player p; PlayerX x; }'}, ['radio → speler: Player'])),
         'een nieuwe klasse binnen een bekend paar valt niet op')
    moet(any('twee keer' in f for f in afhankelijkheden(los, bron, ['radio → speler: Player'] * 2)), 'een dubbele regel valt niet op')
    moet('hoort bij geen module' in fout(goed, p=(), o=('Weg',)), 'een Play-onderdeel zonder module valt niet op')
    moet(any('basis → radio' in f for f in afhankelijkheden(goed, {**bron, 'App': 'class App { Radio r; }'}, [])),
         'een verwijzing vanuit basis valt niet op')
    moet(any('is weg' in f for f in afhankelijkheden(goed, bron, ['radio → speler: Player'])), 'een verwijzing die weg is blijft in de lijst staan')
    # haken
    hk = [goed[0], {**goed[1], 'haak': 'RadioHaak'}, goed[2]]
    hb = {**bron, 'RadioHaak': 'final class RadioHaak extends ModuleHaak { }'}
    moet(haken(hk, hb) == [], 'een goede haak faalt')
    moet(any('bestaat niet' in f for f in haken(hk, bron)), 'een haak zonder klasse valt niet op')
    moet(any('breidt ModuleHaak niet uit' in f for f in haken(hk, {**bron, 'RadioHaak': 'class RadioHaak { } // extends ModuleHaak'})),
         'een haak die ModuleHaak niet uitbreidt valt niet op')
    moet(any('hoort niet bij deze module' in f for f in haken([goed[0], {**goed[1], 'haak': 'Player'}, goed[2]],
                                                               {**bron, 'Player': 'class Player extends ModuleHaak { }'})),
         'een haak van een andere module valt niet op')
    moet(any('geen moduleblad' in f for f in haken(goed, hb)), 'een haak die in geen blad staat valt niet op')
    moet(any('naam van een Java-klasse' in f for f in [fout([goed[0], {**goed[1], 'haak': 'x.y'}, goed[2]])]),
         'een ongeldige haaknaam valt niet op')
    # brugdelen
    deel = 'public class RadioBridge extends BrugDeel { @JavascriptInterface public String radioState(final String a, int b) { return ""; } }'
    bk = [goed[0], {**goed[1], 'java': ['Radio*'], 'brug': ['RadioBridge']}, {**goed[2], 'java': ['Player*']}]
    bb = {**bron, 'RadioBridge': deel}
    moet(bruggen(bk, bb) == [], 'een goed brugdeel faalt')
    moet(modules_brug.functies(deel) == [('String', 'radioState', [('String', 'a'), ('int', 'b')])], 'een brugfunctie wordt niet goed gelezen')
    moet(any('in geen moduleblad' in f for f in bruggen(goed, bb)), 'een brugdeel dat in geen blad staat valt niet op')
    moet(any('breidt BrugDeel niet uit' in f for f in bruggen(bk, {**bron, 'RadioBridge': 'class RadioBridge { }'})), 'een brugdeel zonder BrugDeel valt niet op')
    moet(any('hoort niet bij deze module' in f for f in bruggen([bk[0], {**bk[1], 'java': ['Radio']}, bk[2]], bb)), 'een brugdeel van een andere module valt niet op')
    moet(any('brugfunctie radioState staat in' in f for f in bruggen([bk[0], bk[1], {**bk[2], 'brug': ['PlayerBridge']}],
                                                                     {**bb, 'PlayerBridge': deel.replace('RadioBridge', 'PlayerBridge')})),
         'een dubbele brugfunctie valt niet op')
    moet(any('kan niet over de brug' in f for f in bruggen(bk, {**bron, 'RadioBridge': deel.replace('int b', 'Object b')})), 'een soort die niet over de brug kan valt niet op')
    moet(any('niet elke' in f for f in bruggen(bk, {**bron, 'RadioBridge': deel.replace('public String radioState', 'String radioState')})),
         'een brugfunctie die niet public is valt niet op')
    dub = [bk[0], bk[1], {**bk[2], 'brug': ['PlayerBridge']}]
    pb = 'public class PlayerBridge extends BrugDeel { private static final int MAX = 3, REQ_B = %d; @JavascriptInterface public void speel() { } }'
    rb = deel.replace('{ @', '{ static final int REQ_A = 7; @', 1)
    moet(any('code 7 staat bij' in f for f in bruggen(dub, {**bb, 'RadioBridge': rb, 'PlayerBridge': pb % 7})), 'twee delen met dezelfde code vallen niet op')
    moet(bruggen(dub, {**bb, 'RadioBridge': rb, 'PlayerBridge': pb % 8}) == [], 'verschillende codes falen')
    moet(los_getal('a.h.post(() -> a.requestPermissions(new String[]{X}, 16));'), 'een los getal als code valt niet op')
    moet(not los_getal('a.h.postDelayed(() -> a.requestPermissions(p, REQ_X), 500);'), 'een code met een naam faalt')
    print('✓ zelftest modulebladen')


if __name__ == '__main__':
    if '--zelftest' in sys.argv:
        zelftest()
        sys.exit(0)
    mods, web, bronnen, tools, play, onderdelen, bekend = lees_app()
    f = controleer(mods, web, sorted(bronnen), tools, play, onderdelen)
    if not f:
        f = haken(mods, bronnen) + bruggen(mods, bronnen) + afhankelijkheden(mods, bronnen, bekend)
    # alleen krimpen: vergeleken met main, als die er is (lokaal of in CI na een fetch van main)
    r = subprocess.run(['git', 'show', 'origin/main:modules/bekend.json'], cwd=ROOT, capture_output=True, text=True)
    if r.returncode == 0:
        try:
            erbij = sorted(set(bekend) - set(json.loads(r.stdout)['verwijzingen']))
        except (json.JSONDecodeError, KeyError, TypeError):
            erbij = []
        f += [f'modules/bekend.json: {x} staat niet in de lijst op main; de lijst mag alleen krimpen' for x in erbij]
    if '--bekend' in sys.argv:  # toont de verwijzingen van nu (om de lijst bij te werken als er een weg is)
        print(json.dumps(sorted(echte(mods, bronnen)), ensure_ascii=False, indent=1))
        sys.exit(0)
    for r in f:
        print('✗', r)
    if f:
        sys.exit(1)
    print(f'✓ modulebladen: {len(mods)} modules; elk onderdeel, elke klasse en elke tool hoort bij precies één module; '
          f'{len(bekend)} verwijzingen nog te ontvlechten (modules/bekend.json)')
