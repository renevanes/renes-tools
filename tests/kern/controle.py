#!/usr/bin/env python3
"""Bewaker van de kern: de kern mag niets van de app zelf kennen.

- Java in kern/java gebruikt geen klassen uit nl.rene.tools (en geen R. van de app).
- JavaScript in kern/web/script gebruikt geen namen die alleen een script van de app (web/src/script) maakt;
  wat de kern van de app nodig heeft, gaat via kernApp, kernHaak/kernMeld of de brug Android.
- kern/VERSION is een semver-versie en Kern.VERSIE is gelijk.
"""
import os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
fout = []

def lees(p):
    with open(p, encoding='utf-8') as f:
        return f.read()

def zonder_commentaar(s):
    s = re.sub(r'/\*.*?\*/', ' ', s, flags=re.S)
    s = re.sub(r'(^|[^:\\])//[^\n]*', r'\1', s)
    return s

def zonder_tekst(s):
    return re.sub(r"'(?:\\.|[^'\\\n])*'|\"(?:\\.|[^\"\\\n])*\"|`(?:\\.|[^`\\])*`", "''", s)

# Java
kj = os.path.join(ROOT, 'kern', 'java', 'nl', 'rene', 'kern')
for n in sorted(os.listdir(kj)):
    if not n.endswith('.java'):
        continue
    s = zonder_commentaar(lees(os.path.join(kj, n)))
    if not re.search(r'^package nl\.rene\.kern;', s, re.M):
        fout.append(f'kern/java/{n}: package is niet nl.rene.kern')
    if 'nl.rene.tools' in s:
        fout.append(f'kern/java/{n}: gebruikt nl.rene.tools')
    if re.search(r'\bR\.(string|drawable|id|layout|xml|raw|style|color|mipmap)\.', s):
        fout.append(f'kern/java/{n}: gebruikt R. van de app')

# Versie
versie = lees(os.path.join(ROOT, 'kern', 'VERSION')).strip()
if not re.fullmatch(r'\d+\.\d+\.\d+', versie):
    fout.append(f'kern/VERSION is geen semver: {versie!r}')
kern_java = os.path.join(kj, 'Kern.java')
if os.path.exists(kern_java):
    m = re.search(r'VERSIE\s*=\s*"([^"]+)"', lees(kern_java))
    if not m or m.group(1) != versie:
        fout.append(f'Kern.VERSIE ({m.group(1) if m else "?"}) is niet gelijk aan kern/VERSION ({versie})')
else:
    fout.append('kern/java/nl/rene/kern/Kern.java ontbreekt')

# JavaScript: namen die de app op het hoogste niveau maakt
def namen(s):
    """Namen die een script op het hoogste niveau maakt (function x, const/let/var x = …, y = …; geen kale toewijzingen)."""
    uit = set(re.findall(r'^(?:async\s+)?function\s*\*?\s*([A-Za-z_$][\w$]*)', s, re.M))
    for m in re.finditer(r'^(?:const|let|var)\s+([A-Za-z_$][\w$]*)([^\n]*)', s, re.M):
        uit.add(m.group(1))
        uit |= set(re.findall(r',\s*([A-Za-z_$][\w$]*)\s*(?:=(?!=)|[,;]|$)', m.group(2)))
    return uit

kw = os.path.join(ROOT, 'kern', 'web', 'script')
kern_namen = set()
kern_bron = {}
for n in sorted(os.listdir(kw)):
    if n.endswith('.js'):
        s = zonder_tekst(zonder_commentaar(lees(os.path.join(kw, n))))
        kern_bron[n] = s
        kern_namen |= namen(s)

app_namen = set()
aw = os.path.join(ROOT, 'web', 'src', 'script')
for n in sorted(os.listdir(aw)):
    if n.endswith('.js') and n != '01-testbrug.js':
        app_namen |= namen(zonder_tekst(zonder_commentaar(lees(os.path.join(aw, n)))))
app_namen -= kern_namen

IDENT = r'[A-Za-z_$][\w$]*'

def lokaal(s):
    uit = set()
    for m in re.finditer(r'\b(?:const|let|var)\s+([^=;]+?)\s*(?:=|;|\bof\b|\bin\b)', s):
        uit |= set(re.findall(IDENT, m.group(1)))
    for m in re.finditer(r'\b(?:const|let|var)\s[^;\n]*', s):
        uit |= set(re.findall(r',\s*(' + IDENT + r')\s*=(?!=)', m.group(0)))
    for m in re.finditer(r'\bfunction\s*\*?\s*(?:' + IDENT + r')?\s*\(([^)]*)\)', s):
        uit |= set(re.findall(IDENT, m.group(1)))
    for m in re.finditer(r'\(([^()]*)\)\s*=>', s):
        uit |= set(re.findall(IDENT, m.group(1)))
    uit |= set(re.findall(r'(' + IDENT + r')\s*=>', s))
    uit |= set(re.findall(r'\bcatch\s*\(\s*(' + IDENT + r')', s))
    return uit

def app_gebruik(s, app):
    s = re.sub(r'(?<![\w$?])(' + IDENT + r')\s*:(?!:)', ' ', s)  # sleutels in objecten
    s = re.sub(r'typeof\s+' + IDENT, ' ', s)  # bewust optioneel
    return sorted((set(re.findall(r'(?<![\w$.])(' + IDENT + r')\b', s)) - lokaal(s)) & app)

if '--zelftest' in sys.argv:
    app = namen('function renderDash(){}\nconst homeCfg = 1, BACK = {};\nlet current;')
    assert app == {'renderDash', 'homeCfg', 'BACK', 'current'}, app
    assert app_gebruik('function f(){ renderDash(); }', app) == ['renderDash']
    assert app_gebruik('const x = BACK[naam];', app) == ['BACK']
    assert app_gebruik('const a = 1, current = 2; f({ homeCfg: 1 }); o.renderDash();', app) == []
    assert app_gebruik('(current) => current; typeof homeCfg', app) == []
    print('✓ zelftest kern-bewaker')
    sys.exit(0)

for n, s in kern_bron.items():
    for naam in app_gebruik(s, app_namen):
        # typeof x === 'function' is een bewuste, optionele vraag: ook dat liever via kernHaak
        fout.append(f'kern/web/script/{n}: gebruikt {naam} uit de app (gebruik kernApp of kernHaak)')

if fout:
    print('✗ kern kent de app:')
    for f in fout:
        print('  ' + f)
    sys.exit(1)
print(f'✓ kern {versie}: los van de app ({len(kern_bron)} scripts, Java nl.rene.kern)')
