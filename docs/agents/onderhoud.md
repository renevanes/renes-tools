# Onderhoud en opruimen
<!-- modules:  | paden: .github/scripts/* .github/dependabot.yml web/vendor/* tools/*/deps.* kern/ai-modellen.json app/ocr/* app/lib/* -->

## Onderhoud: updates en beveiliging
Dit gaat grotendeels vanzelf; een agent doet wekelijks (maandagochtend) het deel dat niet vanzelf kan.

**Vanzelf (GitHub):**
- **Dependabot** (`.github/dependabot.yml`) opent elke maandag één pull request met updates van de GitHub Actions.
  Die worden niet vanzelf samengevoegd: dezelfde Actions draaien in `publiceren.yml` naast de ondertekeningssleutel.
- **Beveiligingsscan** (`beveiligingsscan.yml`): CodeQL op Java, JavaScript en C++ (`tools/llm/llm.cpp`) 3x per dag op main (in
  Volledige controle), bij pull requests die `app/`, `web/` of `tools/llm/` veranderen, en wekelijks. Bouwen en testen draait ook shellcheck op alle scripts. Meldingen staan onder Security → Code scanning. (GitHub's
  "default setup" van CodeQL moet uit staan, anders botst die met deze workflow.)
- **Onderhoud** (`onderhoud.yml`, maandag): `.github/scripts/onderhoud-controle.py` vergelijkt de meegeleverde
  bibliotheken (Leaflet, jsQR, whisper.cpp, llama.cpp), de AI-modellen (Hugging Face: nieuwere modellen van dezelfde maker in
  ongeveer dezelfde grootte) en het gereedschap (build-tools, android.jar/targetSdk, aapt2, zig, Playwright, Node, Java)
  met de nieuwste versies
  en met de OSV-kwetsbaarhedendatabase, en zet alles wat te doen is in het issue "Onderhoud: updates en beveiliging".
  Daarna draait `.github/scripts/opruim-scan.py` (dode code en versimpelen) en zet het rapport in het issue
  "Opruimen: dode code en versimpelen" (label `opruimen`, blijft altijd open); zie "Opruimen en versimpelen" hieronder.

**Alle onderdelen van buitenaf** (houd deze lijst bij als er iets bijkomt; `onderhoud-controle.py --bestanden` moet
alles kunnen lezen, dat controleert Bouwen en testen):

| Onderdeel | Waar vastgelegd | Gecontroleerd door | Bijwerken |
|---|---|---|---|
| GitHub Actions | `.github/workflows/*.yml`, vastgezet op commit-SHA met de versie als opmerking (`@<sha> # v1.2.3`; Bouwen en testen controleert dat) | Dependabot (wekelijks PR; werkt SHA en opmerking bij) | agent voegt samen na review |
| Leaflet, jsQR, qrcode-generator (in de app; jsQR en qrcode-generator ook in `docs/klembord/`) | `web/vendor/` (kopregel) | Onderhoud: npm + OSV | agent, bij elke nieuwe versie |
| whisper.cpp (transcriberen) | `app/lib/arm64-v8a/README.txt` + `Transcribe.ENGINE` (EngineVersionTest) | Onderhoud: GitHub-release + OSV | agent: `tools/whisper-build.sh`, bij elke nieuwe release |
| llama.cpp (lokale AI) | `tools/llm-build.sh` (TAG/COMMIT) + README + `LocalAi.ENGINE` (EngineVersionTest) | Onderhoud: GitHub-release + OSV | agent: bij kwetsbaarheid of >1500 commits achter (dagelijkse releases) |
| Tesseract4Android en C-onderdelen (Tesseract, Leptonica, libpng, libjpeg) | `app/ocr/metadata.json`, binaries in `app/ocr/` en `app/lib/*/` | Onderhoud: GitHub-release + OSV; iedere bouw: `tools/ocr-verify.py` | agent: `app/ocr/README.md`; alle vier ABI's, hashes, licenties en Android-OCR-test |
| OCR-model tessdata_fast (Latin/LSTM) | `app/ocr/metadata.json` (repositorycommit en SHA-256), `RijbewijsOcr.MODEL_HASH` | Onderhoud: wijzigingscommit van modelbestand op GitHub | agent: model en beide hashes samen; geen telefoondownload |
| zig (bouwt whisper/llama) | `ZIG_VERSION` in beide bouwscripts | Onderhoud: PyPI | agent, samen met een nieuwe whisper/llama-bouw |
| Android build-tools (d8, apksigner, zipalign) | `setup-tools.sh` (`BUILD_TOOLS`, URL, SHA-1 en grootte van Google, dl.google.com) | Onderhoud: Google (repository2-3.xml) | agent; wisselen van d8 vraagt een test op een telefoon. Is Google niet bereikbaar (afgeschermde cloudsessie), dan valt `setup-tools.sh` lokaal terug op androidide-tools 34.0.4, alleen om te testen; in CI (`CI` gezet) moet de download lukken en `./publish.sh` bouwt alleen met de vastgezette versie |
| android.jar en targetSdk | `setup-tools.sh`, `build.sh` | Onderhoud: Google | agent; gedragswijzigingen van de nieuwe Android-versie nalopen en op een telefoon testen |
| aapt2 | `setup-tools.sh` (aaptjs3) | Onderhoud: npm | agent |
| Playwright (alleen tests) | `package.json` en `package-lock.json`; in CI geïnstalleerd met `.github/scripts/playwright-installeren.sh` (systeempakketten via apt, elke poging hooguit 4 minuten; zijn de servers van ubuntu.com onbereikbaar, dan via spiegelservers buiten ubuntu.com (`SPIEGELS`: kernel.org, NLUUG), en anders door met de lettertypen van het image als Chromium start) | Onderhoud: npm | agent |
| Node en Java (alleen CI-gereedschap) | `node-version`/`java-version` in de workflows | Onderhoud: Node-schema, Adoptium | agent, naar de nieuwste LTS |
| AI-modellen (Qwen3/Qwen3.5 GGUF; ook die van Eigen Cloud) | `kern/ai-modellen.json` (vaste commit + SHA-256; `LocalAi.java` verwijst met de sleutel) | Onderhoud: Hugging Face (zelfde maker, zelfde grootte; `kern/hulp/ai_modellen.py`) | agent voegt een nieuw model toe aan de lijst en een `Model` in `LocalAi.java` na overleg met Rene (1–3 GB); Rene kiest zelf of hij downloadt |
| Lokale voorleesbibliotheken (sherpa-onnx/Piper, ONNX Runtime, Apache Ant-codecs) | `tools/voorlezen/deps.json` (URL's, SHA-256, ONNX Runtime-versie; `deps.py` controleert die; `spiegels` = tweede adressen voor hetzelfde bestand, omdat Maven Central de bouwmachines soms weigert: bij een nieuwe versie ook die adressen bijwerken), licenties in `app/voorlezen/` | Onderhoud: nieuwste sherpa-onnx 1.x (GitHub) + OSV (sherpa-onnx, onnxruntime, ant); sherpa 2 heeft de eSpeak-fonemizer niet meer | agent: vastgezette archieven, SHA-256 en `VoiceEngine.ENGINE` bijwerken; Play-controle (echte Android-synthesetest op API 24/36) moet slagen |
| espeak-ng en piper-phonemize (in sherpa-onnx, fonemizer voor Piper) | `tools/voorlezen/deps.json` (`csukuangfj/espeak-ng@ed530aa…`, `csukuangfj/piper-phonemize@f3ff95a…`; vorken, espeak-ng 1.52-dev) | Onderhoud: commit gelijk aan `cmake/*.cmake` van de vastgezette sherpa-onnx + OSV (espeak-ng) | komt mee met een nieuwe sherpa-onnx; dan de commits in `deps.json` bijwerken |
| Voorleesstemmen (Piper: int8 = compact, of volledige precisie; een NC-licentie krijgt `.nonCommercial()` en zit niet in de Play-versie) | `VoiceModels.java` (grootte + SHA-256), modelkaarten in `app/voorlezen/` | Onderhoud: bestaat het releasebestand nog met dezelfde grootte | alleen op verzoek van Rene; een ander bestand krijgt een eigen id (de app weigert een gewijzigd bestand). De bron is het upstream releaselabel `tts-models` (kan veranderen): Rene kan later een eigen kopie toevoegen met `.withMirror("https://…")` (zelfde bestand en SHA-256, geprobeerd als de bron faalt); agents maken zelf geen releases of uploads |
| Spraakmodellen (whisper ggml: Snel, Nauwkeurig, Turbo; Parakeet v3 int8 voor sherpa-onnx) | `Transcribe.MODELS` (per bestand adres, grootte en SHA-256; Parakeet op een vaste commit van Hugging Face; `ParakeetTest`) | niet automatisch: het formaat verandert zelden | alleen op verzoek van Rene (Turbo en Parakeet: 22-12-2026). Bij een nieuwe sherpa-onnx ook Parakeet nakijken (`Parakeet.java`: draait in de app zelf, een fout in die motor stopt de app) |
| Wachtwoordkluis: kotpass, okio-jvm, kotlin-stdlib (KeePass lezen; Argon2id voor Bitwarden) | `tools/keepass/deps.py` (Maven-pad en SHA-256; `build.sh` haalt ze op; `BRONNEN` = Maven Central en twee spiegels met hetzelfde bestand, omdat Maven Central de bouwmachines soms weigert), licenties in `app/keepass/` | Onderhoud: Maven Central + OSV | agent: pad en SHA-256 samen bijwerken; bij kotpass ook de ingebouwde bibliotheken en de testwaarden (`BitwardenKluisTest`, `KeePassInvoerTest`) nalopen |
| Stalkerware-lijst (Echap stalkerware-indicators, CC BY 4.0) | `web/beveiliging-stalkerware.yaml` (kopregels: commit en datum; verder ongewijzigd) | Onderhoud: datum in de kopregel (ouder dan 90 dagen = melding) | agent: het nieuwe `ioc.yaml` overnemen met dezelfde kopregels (commit, datum); `BeveiligingTest` leest het bestand. Telefoons halen zelf wekelijks de nieuwste op |
| Spywarelijsten (MVT-project: mvt-indicators, onderzoek van o.a. Amnesty International) | niet in de repository: de telefoon haalt de index (`Spionlijst.INDEX_URL`) en de STIX2-bestanden daaruit zelf op (alleen GitHub-eigenaren in `Spionlijst.EIGENAREN`) | niet nodig: altijd de nieuwste | agent: alleen als het formaat van de index of STIX2 verandert (`SpionlijstTest`) |
| Toiletten-momentopname (OpenStreetMap, ODbL) | release `toiletten-gegevens` (workflow `toiletten-gegevens.yml`, `tools/toiletten/`; Geofabrik-extract met osmium) | Onderhoud: datum in `meta.json` (ouder dan 10 dagen = melding) | vanzelf elke week; agent: als de workflow faalt (oorzaak oplossen, met de hand starten) |

Nieuwe APK nodig (Rene installeert die zelf): bij alles in `app/` (whisper, llama, Java), dus niet bij Actions,
Playwright, Node of Java van de CI.

**Wekelijks door een agent** (het issue hierboven is de takenlijst):
1. Werk in een eigen branch/worktree `onderhoud/JJJJ-MM-DD`. Draai lokaal ook `python3 .github/scripts/onderhoud-controle.py`
   (lukt dat niet door netwerkbeperkingen, gebruik dan het rapport in het issue).
2. **Kwetsbaarheden eerst.** Elke CodeQL-melding (in het issue; Claude-sessies kunnen de Security-API's niet zelf
   lezen, de workflow Onderhoud wel): oplossen. Is het echt een vals-positief, zet dat dan met de reden in het issue;
   afwijzen in Security → Code scanning doet Rene (of een agent die die API wel mag gebruiken).
   Loop daarnaast zelf de code na die sinds het vorige onderhoud veranderde (`git log --since="8 days ago"`) op de
   privacyregels ([logboek-en-diagnose](logboek-en-diagnose.md)), brugfuncties die te veel toestaan, onveilige WebView-instellingen, verbindingen naar buiten
   en de updatecontrole.
3. **Bibliotheken bijwerken:** Leaflet/jsQR uit het npm-pakket (`dist/`, met de bestaande kopregel en licentie);
   Playwright-versie in `package.json` en `package-lock.json`; whisper.cpp met `tools/whisper-build.sh` (beide varianten, README.txt bijwerken,
   testen onder qemu-aarch64); llama.cpp met `tools/llm-build.sh` (TAG en COMMIT erin, daarna `./tools/llm/test.sh`);
   de rest en het tempo volgens de tabel hierboven.
   **AI-modellen:** één lijst voor alle apps (`kern/ai-modellen.json`, keuze van Rene, 24-12-2026; Eigen Cloud neemt hem over met
   een kopie van de kern, dus een model dat alleen Eigen Cloud gebruikt hoort er ook bij). Een beter model overnemen = een nieuwe
   regel met een eigen sleutel, vaste commit, grootte en SHA-256 (uit de LFS-gegevens van Hugging Face) en `vervangt`, de kern
   een versie omhoog, en een nieuw `Model` met een eigen id en die sleutel in `LocalAi.java` met `.replaces("oud-id", Taal.T("waarom beter"))` (naam, uitleg en
   "waarom beter" in `Taal.T(…)` en in `en.json`). Nooit het bestand
   van een bestaand id wijzigen. De app meldt het nieuwe model dan bij de assistent en bij Taalmodel; Rene kiest zelf
   of hij het downloadt, en het oude kan daarna weg (oude bestanden ruimt Taalmodel → Opruimen op). Alleen bij een
   duidelijke verbetering (beter Nederlands, sneller, kleiner), en vraag Rene eerst: een model is 1–3 GB.
   **Dependabot-pull requests** (uitzondering op regel 6 in [publiceren](publiceren.md), want die zijn van GitHub zelf, niet van iemand anders):
   alleen samenvoegen als ze uitsluitend `.github/workflows/` raken, "Bouwen en testen" groen is en je de release
   notes hebt nagelezen, en extra kritisch zijn bij alles wat in `publiceren.yml` draait (de sleutel is daar actief).
   Bij grote versies: pas de workflows aan waar nodig.
4. Bouwen, alle tests (`run-jvm.sh`, `run-ui.sh`), onafhankelijke review door een tweede agent, bevindingen oplossen.
5. Wijzigingsregel(s) in `wijzigingen/onderhoud-JJJJ-MM-DD.txt` (alleen als de app verandert), push naar main zoals
   in het stappenplan van `AGENTS.md`; controleer dat Publiceren slaagt. (Publiceren start bij elke push naar main, behalve als alleen `VERSION`,
   `changelog.json`, `update/` of `wijzigingen/` veranderden; een nieuwe versie komt er alleen als `app/`, `web/`,
   `tools/` of `build.sh` veranderde, anders eindigt de run met "Niets nieuws om te publiceren".) Is er niets veilig te doen, laat het dan staan en zet in het issue waarom.
6. Meld Rene kort: wat bijgewerkt is, wat opgelost is, en wat bewust is blijven liggen.
7. **Elke keer:** doe daarna ook de opruimronde hieronder, met het rapport van die week (eigen branch `opruimen/JJJJ-MM-DD`).
8. **Statistieken en foutlogboek:** staat de privé repository met de weekrapporten (Instellingen → Foutrapport en statistieken, map
   `statistiek/`) open voor de sessie, lees dan de rapporten sinds vorige week. Vastlopers (soort + plek) en logsoorten die
   opeens vaak voorkomen: oplossen, of met de reden in het issue zetten. Lees ook `logboek/` (het opgeschoonde foutlogboek
   per installatie) en zoek na wat daar misgaat, zoals "Foutlogboek nalopen" beschrijft (met `tools/logboek/analyse.py`
   en het issue "Logboek-analyse: logboek"). Voor facturen ook `tools/logboek/herkenning.py` (hoe goed de factuurherkenning is). Niet bereikbaar: zeg dat in de reactie.
9. **Branches opruimen** gaat vanzelf (wens van Rene, 19-12-2026; cloudsessies mogen zelf geen branches weghalen):
   de workflow `Branches opruimen` (`branches-opruimen.yml`, `.github/scripts/branches-opruimen.sh`) haalt elke nacht
   branches weg die helemaal in main zitten en `dagen` (3) dagen niet veranderden; nooit `main`, `publiceren-slot`,
   `publiceren-bezig` of een branch met een open pull request. Een afgeronde of achterhaalde branch die niet in main zit:
   start hem met de hand met `archief` (namen met spaties ertussen; `proef` = alleen tonen) via
   `gh api -X POST repos/renevanes/renes-tools/actions/workflows/branches-opruimen.yml/dispatches -f ref=main -f
   'inputs[archief]=<branch> …'`; die gaat eerst als tag `archief/<naam>` en dan weg (terug: een branch vanaf die tag).
   Alleen werk dat echt klaar of achterhaald is, nooit een branch van een agent die er nog mee bezig is. Zet het aantal
   (uit de samenvatting van de run) in het issue.
10. **Grootte bewaken:** zet de grootte van de repository (`gh api repos/renevanes/renes-tools --jq .size`, in kB) en
   van de APK (`apkBytes` in `update/update.json`) in het issue. De APK staat niet meer in git (alleen in de release `app`, R1 in issue #38); groeit de
   repository boven 2 GB, meld het Rene. Kijk ook of de release `app` alleen de laatste 5 versies en de vaste kopie `Renes-Tools.apk` heeft.
Gaat er iets mis met updates, de sleutel of GitHub zelf: `docs/noodplan.md`.
Nooit in het kader van onderhoud: de updatecontrole, de sleutel of `publiceren.yml`-beveiliging verzwakken, of
pull requests van anderen (mensen of andere bots dan Dependabot) samenvoegen.

## Opruimen en versimpelen (bij elke scan, dus wekelijks)
De scan (`python3 .github/scripts/opruim-scan.py`, ook lokaal te draaien) zoekt op naam naar dode code (JS-functies,
Java-classes en -methoden, brugfuncties, CSS-klassen) en naar plekken om te versimpelen (grootste bestanden, langste
functies, herhaalde blokken Java). Het zijn **kandidaten**: hij ziet geen namen die in een tekenreeks worden opgebouwd.
1. **Eerst nagaan, dan weghalen.** Per kandidaat grep op de naam, ook in tekenreeksen (`onclick`, `'ci-' + x`,
   `evaluateJavascript`, `on…`-terugroepnamen), `web/start.html`, het manifest, `app/res/` en reflectie. Bewust laten
   staan? Zet de naam met de reden in `.github/opruim-uitzonderingen.txt`, dan meldt de scan hem niet meer.
2. **Alleen gedrag-neutraal.** Opruimen verandert niets aan wat Rene ziet of wat de app doet. Weg = ook de nabootsing
   in `01-testbrug.js` en tests die alleen het weggehaalde controleerden. Versimpelen (opsplitsen, een gedeelde hulpfunctie)
   alleen met tests die het gedrag vóór en na vastleggen; ontbreekt zo'n test, schrijf die eerst.
3. **Klein houden:** per ronde de duidelijkste kandidaten, liefst onder de ±500 gewijzigde regels; per onderwerp een commit.
4. **Alles gaat elke ronde live, ook Java** (keuze van Rene). Alles in `app/` laat `NATIVE_LEVEL` stijgen, dus Rene moet
   dan een nieuwe APK installeren: zeg dat in het bericht aan hem. Houd het Java-deel daarom wel klein en goed getest.
5. **Niet in een opruimronde:** de updatecontrole (`Updater`, `WebUpdateStore`), versleuteling en sleutels (`Secure`,
   `Kluis`, `Lock`, `*Crypto*`, `WaCrypt`), backup terugzetten (`AppBackup`/`AppData`) en de publicatiescripts herschrijven.
   Dode code daar weghalen mag, met extra zorg in de review.
6. Bouwen, `run-jvm.sh`, `run-ui.sh`, `check-bridge.py`, de controle op anonieme classes, onafhankelijke review, push naar
   main zoals bij onderhoud. Verandert `app/`, `web/` of `tools/`, schrijf dan `wijzigingen/opruimen-JJJJ-MM-DD.txt` met één
   korte regel ("Opgeruimd: oude, ongebruikte code weggehaald; je merkt er niets van"); zonder bestand neemt Publiceren
   de commitregels over. Zet in het issue Opruimen wat weg is, wat bewust bleef en wat de volgende ronde aan de beurt is.
