#!/usr/bin/env python3
"""Voegt de onderdelen in web/src/ (volgorde in web/src/volgorde.txt) samen tot web/index.html.

De interface is één pagina voor de WebView, maar wordt bewerkt in losse onderdelen:
  web/src/stijl.css            alle opmaak
  web/src/schermen/NN-*.html   één bestand per scherm
  web/src/vensters.html        meldingen, keuzemenu, dialogen, vergrendelscherm
  web/src/script/NN-*.js       de code, per tool (00-begin en 29-start horen bij elkaar)
  web/src/taal/en.json         Engelse vertalingen (Nederlands → Engels), als <script type="application/json" id="taal-en">
  kern:…                       een onderdeel van de kern (kern/web/…, het gedeelde basisframework; zie kern/LEESMIJ.md)
Gebruik: tools/web-samenvoegen.py [--zonder-testbrug] [uitvoerbestand]   (standaard web/index.html)
  --zonder-testbrug   zonder script/01-testbrug.js (de nagebootste Android-brug is alleen voor tests in de browser)
"""
import os, re, sys
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
src = os.path.join(root, 'web', 'src')
kern = os.path.join(root, 'kern', 'web')
KERN = 'kern:'
COMMENTAAR = re.compile(r'^[ \t]*//[^\n]*', re.M)
def pad(p):
    """Het bestand van een onderdeel uit volgorde.txt: kern:… staat in kern/web/, de rest in web/src/."""
    return os.path.join(kern, p[len(KERN):]) if p.startswith(KERN) else os.path.join(src, p)
args = sys.argv[1:]
no_mock = '--zonder-testbrug' in args
args = [a for a in args if a != '--zonder-testbrug']
bad = [a for a in args if a.startswith('-')]
if bad: sys.exit('Onbekende optie: ' + ' '.join(bad) + ' (zie de uitleg bovenaan dit script)')
if len(args) > 1: sys.exit('Hooguit één uitvoerbestand')
out = args[0] if args else os.path.join(root, 'web', 'index.html')
parts = [l.strip() for l in open(os.path.join(src, 'volgorde.txt'), encoding='utf-8') if l.strip() and not l.startswith('#')]
on_disk = set()
for d, _, files in os.walk(src):
    for f in files:
        rel = os.path.relpath(os.path.join(d, f), src).replace(os.sep, '/')
        if rel != 'volgorde.txt': on_disk.add(rel)
for d, _, files in os.walk(kern):
    for f in files:
        if f.endswith(('.js', '.css', '.html')): on_disk.add(KERN + os.path.relpath(os.path.join(d, f), kern).replace(os.sep, '/'))
missing = [p for p in parts if p not in on_disk]
extra = sorted(on_disk - set(parts))
if missing: sys.exit('Ontbreekt in web/src of kern/web: ' + ', '.join(missing))
if extra: sys.exit('Staat niet in web/src/volgorde.txt: ' + ', '.join(extra))
use = [p for p in parts if not (no_mock and p == 'script/01-testbrug.js')]
def part(p):
    t = open(pad(p), encoding='utf-8', newline='').read()
    if p.startswith(KERN):
        # Het versienummer van de kern (kern/VERSION) staat in de pagina als KERN_VERSIE
        t = t.replace('__KERN_VERSIE__', open(os.path.join(root, 'kern', 'VERSION'), encoding='utf-8').read().strip())
    if p == 'script/01-testbrug.js':
        # De testbrug gebruikt dezelfde sjablonen als de APK; geen tweede, verouderende lijst.
        import json as _j
        with open(os.path.join(root, 'web', 'toiletten-bronnen.json'), encoding='utf-8') as f:
            sjablonen = _j.load(f)['sjablonen']
        t = t.replace('/* TOILETTEN_SJABLONEN */ []', _j.dumps(sjablonen, ensure_ascii=False).replace('<', '\\u003c'))
    if p == 'script/92-toepassingen.js':
        # De modulebladen (modules/*.json) met per module de schermen uit zijn HTML-bestanden: Toepassingen kiest daarmee.
        t = t.replace('/* MODULES */ []', modules_js())
    if p.endswith('.json'):
        # Woordenboek (taal/en.json): als gegevens in de pagina, pas gelezen als die taal gekozen is (kern/web/script/taal.js).
        # Een "<" (bijv. "</script>" of "<!--") mag het script-blok niet afsluiten: in JSON-tekst is "\u003c" hetzelfde.
        import json as _j
        _j.loads(t)  # kapotte JSON = bouwfout, niet pas op de telefoon
        tid = 'taal-' + os.path.splitext(os.path.basename(p))[0]
        return '<script type="application/json" id="%s">' % tid + t.replace('<', '\\u003c') + '</script>\n'
    if p.endswith('.js'):
        # Regels die alleen commentaar zijn, gaan leeg mee: scheelt bijna 90 kB op de telefoon, en de regelnummers in een
        # foutmelding blijven kloppen. Geen // aan het begin van een regel binnen een tekst met backticks of een /* */-blok:
        # tests/ui/prestaties.test.js bewaakt dat.
        t = COMMENTAAR.sub('', t)
    return t
def modules_js():
    import json as _j, glob
    lijst = []
    for f in sorted(glob.glob(os.path.join(root, 'modules', '*.json'))):
        m = _j.load(open(f, encoding='utf-8'))
        if not isinstance(m, dict) or 'id' not in m: continue  # bekend.json
        schermen = []
        for w in m.get('web', []):
            if not (w.startswith('schermen/') and w.endswith('.html')): continue
            schermen += re.findall(r'<section[^>]*\bid="s-([a-zA-Z0-9]+)"', open(pad(w), encoding='utf-8').read())
        lijst.append({k: m.get(k) for k in ('id', 'naam', 'soort', 'uitleg', 'tools', 'nodig', 'play')} | {'schermen': schermen})
    return _j.dumps(lijst, ensure_ascii=False).replace('<', '\\u003c')
html = ''.join(part(p) for p in use)
tmp = out + '.tmp'
open(tmp, 'w', encoding='utf-8', newline='').write(html)
os.replace(tmp, out)
print('%s: %d onderdelen, %d regels%s' % (os.path.relpath(out, root), len(use), html.count('\n'), ' (zonder testbrug)' if no_mock else ''))
