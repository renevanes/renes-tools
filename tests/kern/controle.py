#!/usr/bin/env python3
"""Bewaker van de kern: de kern mag niets van de app zelf kennen.

- Java in kern/java gebruikt geen klassen uit nl.rene.tools (en geen R. van de app).
- JavaScript in kern/web/script gebruikt geen namen die alleen een script van de app (web/src/script) maakt;
  wat de kern van de app nodig heeft, gaat via kernApp, kernHaak/kernMeld of de brug Android.
- kern/VERSION is een semver-versie en Kern.VERSIE is gelijk.
"""
import json, os, re, sys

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
# vooraf.html: het thema vóór de eerste weergave (één <script>), ook een script van de kern
_v = re.fullmatch(r'\s*<script>\n?(.*?)</script>\s*', lees(os.path.join(ROOT, 'kern', 'web', 'vooraf.html')), re.S)
if not _v:
    fout.append('kern/web/vooraf.html: verwacht precies één <script>')
else:
    kern_bron['../vooraf.html'] = zonder_tekst(zonder_commentaar(_v.group(1)))
    kern_namen |= namen(kern_bron['../vooraf.html'])

app_namen = set()
# Ook scripts in de HTML-stukken van de app (zoals kop.html): een kernscript mag daar niets uit gebruiken
for n in sorted(os.listdir(os.path.join(ROOT, 'web', 'src'))):
    if n.endswith('.html'):
        for blok in re.findall(r'<script>(.*?)</script>', lees(os.path.join(ROOT, 'web', 'src', n)), re.S):
            app_namen |= namen(zonder_tekst(zonder_commentaar(blok)))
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

# Opmaak van de kern: alleen de werking, met kleuren uit de rollen (kern/LEESMIJ.md, "Weergave"). De look van een app
# (eigen schermen, eigen kleuren) staat in de opmaak van die app.
kcss = {n: lees(os.path.join(ROOT, 'kern', 'web', n)) for n in sorted(os.listdir(os.path.join(ROOT, 'kern', 'web'))) if n.endswith('.css')}
rollen = set(re.findall(r'(--[\w-]+)\s*:', ''.join(kcss.values())))
venster_ids = set(re.findall(r'id="([\w-]+)"', lees(os.path.join(ROOT, 'kern', 'hulp', 'vensters.html'))))
for n, css in kcss.items():
    c = re.sub(r'/\*.*?\*/', ' ', css, flags=re.S)
    c = re.sub(r'url\("[^"]*"\)', 'url()', c)
    for v in sorted(set(re.findall(r'var\((--[\w-]+)\)', c)) - rollen):
        fout.append(f'kern/web/{n}: var({v}) is geen rol van de kern (zet hem in rollen.css, of geef een standaard: var({v},…))')
    if n == 'rollen.css':
        continue
    for sel in re.findall(r'([^{}]+)\{', c):
        if sel.strip().startswith('@'):
            continue
        for i in re.findall(r'#([A-Za-z][\w-]*)', sel):
            if i not in venster_ids:
                fout.append(f'kern/web/{n}: #{i} hoort bij een scherm van de app, niet bij de kern')
    for decl in re.findall(r'\{([^{}]*)\}', c):
        for d in decl.split(';'):
            if re.search(r'#[0-9A-Fa-f]{3,8}\b|rgba?\(\s*(?!0\s*,\s*0\s*,\s*0\s*[,)])', d) and not re.match(r'\s*(box-shadow|text-shadow)\s*:', d) and 'var(--' not in d.split(':')[0]:
                if not re.search(r'var\(--[\w-]+,', d):
                    fout.append(f'kern/web/{n}: vaste kleur ({d.strip()[:60]}): gebruik een rol')

# Merk van Tools in de code van de kern: hoort in Updater.AppGegevens (merk), niet vast in de kern
for wortel, _, files in [x for m in ('kern/java', 'kern/web') for x in os.walk(m)]:
    for f in files:
        pad = os.path.join(wortel, f)
        for nr, regel in enumerate(open(pad, encoding='utf-8'), 1):
            if regel.strip().startswith(('*', '/*', '//')):
                continue
            if re.search(r'RENES-TOOLS|renes-tools-web|app\.renes-tools\.local', regel):
                fout.append(f'{pad}:{nr}: vast merk van Tools (gebruik Updater.app().merk)')

# Kopie met controle (keuze van Rene, 20-12-2026): een kopie maken en controleren moet kloppen, een wijziging moet opvallen
import subprocess, tempfile
with tempfile.TemporaryDirectory() as tmp:
    k = lambda *a: subprocess.run([sys.executable, 'kern/hulp/kopie.py', *a], capture_output=True, text=True)
    if k('maak', tmp).returncode or k('controleer', os.path.join(tmp, 'kern'), '--bron', 'kern').returncode:
        fout.append('kern/hulp/kopie.py: een verse kopie klopt niet')
    else:
        with open(os.path.join(tmp, 'kern', 'VERSION'), 'a') as v:
            v.write('x')
        if k('controleer', os.path.join(tmp, 'kern')).returncode == 0:
            fout.append('kern/hulp/kopie.py: een veranderde kopie valt niet op')
        open(os.path.join(tmp, 'kern', 'extra.md'), 'w').close()
        if 'erbij in de app: extra.md' not in k('controleer', os.path.join(tmp, 'kern')).stdout:
            fout.append('kern/hulp/kopie.py: een extra bestand valt niet op')

# kern/web/volgorde.txt (voor andere apps) = de kern-regels van web/src/volgorde.txt, in dezelfde volgorde
eigen = [r.strip() for r in open('kern/web/volgorde.txt', encoding='utf-8') if r.strip() and not r.startswith('#')]
tools = []
for r in open('web/src/volgorde.txt', encoding='utf-8'):
    r = r.strip()
    if r.startswith('kern:'):
        tools.append(r[5:])
    elif r == 'script/02-kern.js':
        tools.append('contract')
if eigen != tools:
    fout.append('kern/web/volgorde.txt wijkt af van de kern-regels in web/src/volgorde.txt')
with tempfile.TemporaryDirectory() as tmp:
    c = os.path.join(tmp, 'contract.js')
    open(c, 'w').write('/* CONTRACT-PROEF */')
    r = subprocess.run([sys.executable, 'kern/hulp/web.py', '--contract', c], capture_output=True, text=True)
    if r.returncode or 'CONTRACT-PROEF' not in r.stdout or '__KERN_VERSIE__' in r.stdout or versie not in r.stdout:
        fout.append('kern/hulp/web.py: het blok klopt niet')

# Vaste vensters voor andere apps (kern/hulp/vensters.html) = dezelfde stukken als in web/src/vensters.html van Tools
tv = open('web/src/vensters.html', encoding='utf-8').read()
kv = open('kern/hulp/vensters.html', encoding='utf-8').read()
stukken = [s.strip('\n') for s in re.split(r'<!-- kern-venster: [a-z]+ -->\n', kv) if s.strip()]
if len(stukken) != 3 or '__APP__' not in kv:
    fout.append('kern/hulp/vensters.html: verwacht drie stukken en __APP__')
for st in stukken:
    if st.replace('__APP__', 'Tools') not in tv:
        fout.append('kern/hulp/vensters.html wijkt af van web/src/vensters.html: ' + st[:60])

# AI-modellen: de gedeelde lijst klopt, een fout valt op, en een nieuwer model wordt gevonden (zonder netwerk)
sys.dont_write_bytecode = True
sys.path.insert(0, 'kern/hulp')
import ai_modellen
try:
    aim = ai_modellen.laad()
except Exception as e:
    aim = []
    fout.append(f'kern/ai-modellen.json: {e}')
if aim:
    kapot = [dict(aim[0], commit='main'), dict(aim[0], sleutel='x'), dict(aim[0], sha256='0' * 64), {k: v for k, v in aim[0].items() if k != 'grootte'}]
    if any(not ai_modellen.fouten(aim + [k]) for k in kapot) or not ai_modellen.fouten([dict(aim[0], vervangt='bestaat-niet')]):
        fout.append('kern/hulp/ai_modellen.py: een fout in de lijst valt niet op')
    twee = {'sleutel': 'm2', 'versie': 'Proef3 2B', 'soort': 'taal', 'repo': 'maker/Proef3-2B-GGUF', 'commit': 'a' * 40, 'bestand': 'Proef3-2B-Q4_K_M.gguf', 'grootte': 5, 'sha256': 'b' * 64}
    hub = {'?author=maker': [{'id': 'maker/' + n} for n in ('Proef4-2B-GGUF', 'Proef4-9B-GGUF', 'Proef4-Embedding-2B-GGUF', 'Ander5-2B-GGUF', 'Proef2-2B-GGUF')],
           '?author=': [], '/tree/': [{'path': 'Proef4-2B-Q4_K_M.gguf', 'lfs': {'size': 7, 'oid': 'c' * 64}}], '/': {'sha': 'd' * 40}}
    haal = lambda url: list(v) if isinstance(v := next(w for k, w in hub.items() if k in url[len(ai_modellen.HF):]), list) else v
    r = ai_modellen.nieuwere([twee], haal)[0]
    if r[3] != 'maker/Proef4-2B-GGUF' or 'c' * 64 not in r[4] or 'Proef4-9B' in r[4] or 'Embedding' in r[4]:
        fout.append(f'kern/hulp/ai_modellen.py: vindt het nieuwere model niet goed ({r})')
    if ai_modellen.nieuwere([twee, dict(twee, sleutel='m3', bestand='Proef4-2B-Q4_K_M.gguf', vervangt='m2')], haal)[0][3] is not None:
        fout.append('kern/hulp/ai_modellen.py: een model met een opvolger in de lijst telt nog als verouderd')
    def weg(url):
        raise OSError('proef')
    if 'niet bereikbaar' not in ai_modellen.nieuwere([twee], weg)[0][4]:
        fout.append('kern/hulp/ai_modellen.py: zonder verbinding lijkt alles bij')

# Updatelijst: hetzelfde bericht als Updater.sigMessage2 (zelfde voorbeeld als UpdaterAdresTest), en echt ondertekend
sys.dont_write_bytecode = True
sys.path.insert(0, 'kern/hulp')
import updatelijst
if updatelijst.bericht('renes-spelletjes', 5, 2, 'AA', '', 'bb') != 'renes-spelletjes-web2\n5\n2\naa\n\nbb\n':
    fout.append('kern/hulp/updatelijst.py: bericht wijkt af van Updater.sigMessage2')
import shutil
if not shutil.which('openssl') and os.environ.get('CI'):
    fout.append('openssl ontbreekt: de proef van kern/hulp/updatelijst.py kan niet draaien')
if shutil.which('openssl'):
    with tempfile.TemporaryDirectory() as tmp:
        j = lambda *x: os.path.join(tmp, *x)
        os.makedirs(j('u'))
        stil = dict(capture_output=True, check=True)
        try:
            subprocess.run(['openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-keyout', j('k.pem'), '-out', j('c.pem'), '-days', '2', '-subj', '/CN=proef'], **stil)
            open(j('pw'), 'w').write('proef\n')
            subprocess.run(['openssl', 'pkcs12', '-export', '-inkey', j('k.pem'), '-in', j('c.pem'), '-out', j('k.p12'), '-passout', 'file:' + j('pw')], **stil)
            for n in ('i.html', 'a.apk'):
                open(j('u', n), 'wb').write(os.urandom(64))
            subprocess.run([sys.executable, 'kern/hulp/updatelijst.py', '--merk', 'proef-app', '--app', 'Proef', '--naam', '1.2', '--code', '3', '--niveau', '4', '--map', j('u'), '--web', 'i.html', '--apk', 'a.apk', '--apk-url', 'https://example.org/a-{code}-{sha12}.apk', '--p12', j('k.p12'), '--pass', j('pw'), '--werk', tmp], **stil)
            m = json.load(open(j('u', 'update.json')))
            import base64
            open(j('s'), 'wb').write(base64.b64decode(m['webSig2']))
            subprocess.run(['openssl', 'x509', '-pubkey', '-noout', '-in', j('c.pem'), '-out', j('p.pem')], **stil)
            goed = updatelijst.bericht('proef-app', 3, 4, m['webSha256'], '', m['apkSha256']).encode()
            subprocess.run(['openssl', 'dgst', '-sha256', '-verify', j('p.pem'), '-signature', j('s')], input=goed, **stil)
            ander = updatelijst.bericht('renes-tools', 3, 4, m['webSha256'], '', m['apkSha256']).encode()
            if subprocess.run(['openssl', 'dgst', '-sha256', '-verify', j('p.pem'), '-signature', j('s')], input=ander, capture_output=True).returncode == 0:
                fout.append('kern/hulp/updatelijst.py: handtekening geldt ook voor een ander merk')
            if m['apkUrl'] != 'https://example.org/a-3-%s.apk' % m['apkSha256'][:12] or 'start' in m:
                fout.append('kern/hulp/updatelijst.py: apkUrl of start klopt niet')
        except subprocess.CalledProcessError as e:
            fout.append('kern/hulp/updatelijst.py: proef mislukt (%s)' % (e.stderr or b'')[:200])

if fout:
    print('✗ kern kent de app:')
    for f in fout:
        print('  ' + f)
    sys.exit(1)
print(f'✓ kern {versie}: los van de app ({len(kern_bron)} scripts, Java nl.rene.kern)')
