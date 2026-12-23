#!/usr/bin/env python3
"""Controleert dat de interface alleen Android-functies aanroept die echt bestaan.

- web/src en kern/web (de app): elke Android.xxx moet een @JavascriptInterface in MainActivity.java of een van de *Bridge.java zijn
  en ook in de test-brug (script/01-testbrug.js) staan, anders werken de tests met iets wat de app niet heeft.
- web/start.html (telefoon-skin): elke Android.xxx moet in HomeActivity.java staan.
Uitzonderingen: aanroepen die achter `typeof Android.xxx === 'function'` staan (bewust optioneel).
Stopt met foutcode 1 bij een probleem.
"""
import os, re, sys, glob
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
def read(p): return open(os.path.join(root, p), encoding='utf-8').read()
def bridge(java):
    return set(re.findall(r'@JavascriptInterface\s+public\s+[\w<>\[\]]+\s+(\w+)\s*\(', read(java)))
def calls(text):
    return set(re.findall(r'\bAndroid\.(\w+)\s*\(', text)) | set(re.findall(r"\bcmRequest\('([A-Za-z]+)'", text))
def optional(text):
    return set(re.findall(r"typeof\s+Android\.(\w+)\s*[!=]==?\s*'function'", text))
main = bridge('app/src/nl/rene/tools/BeveiligingBridge.java') | bridge('app/src/nl/rene/tools/CpapBridge.java') | bridge('app/src/nl/rene/tools/ReadAloudBridge.java') | bridge('app/src/nl/rene/tools/BetalenBridge.java') | bridge('app/src/nl/rene/tools/FotoBridge.java') | bridge('app/src/nl/rene/tools/DocLezerBridge.java') | bridge('app/src/nl/rene/tools/PakketBridge.java') | bridge('app/src/nl/rene/tools/McpBridge.java') | bridge('app/src/nl/rene/tools/ReisBridge.java') | bridge('app/src/nl/rene/tools/BestandenBridge.java') | bridge('app/src/nl/rene/tools/KlembordBridge.java') | bridge('app/src/nl/rene/tools/VeiligOpenenBridge.java') | bridge('app/src/nl/rene/tools/NieuwsBridge.java') | bridge('app/src/nl/rene/tools/EreaderBridge.java') | bridge('app/src/nl/rene/tools/ToilettenBridge.java') | bridge('app/src/nl/rene/tools/MasterBridge.java') | bridge('app/src/nl/rene/tools/MainActivity.java') | bridge('app/src/nl/rene/tools/FeatureBridge.java') | bridge('app/src/nl/rene/tools/PodcastBridge.java') | bridge('app/src/nl/rene/tools/PlayerBridge.java') | bridge('app/src/nl/rene/tools/SpotifyBridge.java') | bridge('app/src/nl/rene/tools/VpnBridge.java') | bridge('app/src/nl/rene/tools/LocBridge.java') | bridge('app/src/nl/rene/tools/AiBridge.java') | bridge('app/src/nl/rene/tools/SleepBridge.java') | bridge('app/src/nl/rene/tools/CheckinBridge.java') | bridge('app/src/nl/rene/tools/ApparatenBridge.java') | bridge('app/src/nl/rene/tools/AgendaBridge.java') | bridge('app/src/nl/rene/tools/SignalenBridge.java') | bridge('app/src/nl/rene/tools/GebruikBridge.java') | bridge('app/src/nl/rene/tools/FacturenBridge.java') | bridge('app/src/nl/rene/tools/BankBridge.java')
home = bridge('app/src/nl/rene/tools/HomeActivity.java')
web = ''.join(read(os.path.relpath(p, root)) for p in sorted(glob.glob(os.path.join(root, 'web/src/script/*.js')) + glob.glob(os.path.join(root, 'kern/web/script/*.js'))) if not p.endswith('01-testbrug.js'))  # ook de kern
web += ''.join(read(os.path.relpath(p, root)) for p in sorted(glob.glob(os.path.join(root, 'web/src/schermen/*.html'))))
web += read('web/src/vensters.html') + read('web/src/speler.html') + read('web/src/body-begin.html') + read('kern/web/vooraf.html')
mock_src = read('web/src/script/01-testbrug.js')
mock = set(re.findall(r'(?m)(?:^|[\s,{])(\w+)\s*\([^)]*\)\s*\{', mock_src)) | set(re.findall(r'(?m)(?:^|[\s,{])(\w+)\s*:\s*(?:function|\()', mock_src))
problems = []
for f in sorted(calls(web) - main - optional(web)):
    problems.append('Interface roept Android.%s aan, maar MainActivity heeft die niet' % f)
for f in sorted((calls(web) & main) - mock):
    problems.append('Android.%s ontbreekt in de test-brug (01-testbrug.js)' % f)
start = read('web/start.html')
for f in sorted(calls(start) - home - optional(start)):
    problems.append('Telefoon-skin roept Android.%s aan, maar HomeActivity heeft die niet' % f)
unused = sorted(main - calls(web) - {'toast'})
if unused: print('Niet gebruikt door de interface (ter info): ' + ', '.join(unused))
if problems:
    print('\n'.join('✗ ' + p for p in problems)); sys.exit(1)
print('✓ brug klopt: %d functies in de app, %d in de skin' % (len(main), len(home)))
