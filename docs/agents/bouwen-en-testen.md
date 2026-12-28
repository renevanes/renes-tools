# Bouwen en testen
<!-- modules:  | paden: build.sh setup-tools.sh tests/run-*.sh tests/android/* tests/telefoon/* tests/cloudsessie/* .github/workflows/* tools/*.sh -->

Eenmalig: `./setup-tools.sh` (Android-gereedschap in `$TOOLS`, standaard `/home/claude/toolchain`; zet `TOOLS` als je
het ergens anders wilt), Java 17+ (javac; CI gebruikt 25), Python 3, Node 22+ (CI gebruikt 26) met `npm ci && npx playwright install chromium`.

- `./build.sh` — bouwen (heeft een sleutel in `keys/` nodig, zie [publiceren](publiceren.md)). Zonder de echte sleutel: maak een tijdelijke
  testsleutel zoals in `.github/workflows/bouwen-en-testen.yml`. `./publish.sh` weigert die (vingerafdruk-controle).
  `./build.sh` schrijft ook in `update/`: zet dat na het testen terug met `git checkout -- update` en commit het nooit.
- **In een cloudsessie** (een proxy die Maven Central of de download van Chromium weigert):
  `./tests/cloudsessie/voorbereiden.sh` zet alles klaar en zegt wat er ontbreekt; stopt `./build.sh` daardoor vóór javac,
  dan compileert `./tests/cloudsessie/java-bouwen.sh` alleen de Java-code (geen APK). Zie `tests/cloudsessie/LEESMIJ.md`.
- `./tests/run-jvm.sh` — Java-logicatests (na `./build.sh` of `java-bouwen.sh`). Zonder `ant-codecs.jar` (cloudsessie) slaat
  hij `VoiceArchiveTest` en `WebSigTest` over en zegt dat; in CI draaien ze altijd. `WebSigTest` heeft een volledige
  `./build.sh` nodig (die ondertekent `update/update.json` met je testsleutel). De tests draaien naast elkaar (`JVM_JOBS`,
  standaard het aantal kernen; elke test een eigen JVM): een nieuwe test schrijft dus alleen eigen bestanden (eigen naam
  in `build/`) en houdt tijdgrenzen ruim (seconden).
- `./tests/run-android.sh` — tests op een nagebootste telefoon (Robolectric, ±25 s): backup, terugzetten, stamgegevens en
  andere code met een `Context`. Eén test: `./tests/run-android.sh ArchiefTest`. Eerste keer ±400 MB downloaden (vastgezet in
  `tests/android/deps.py`). Uitleg en grenzen: `tests/android/LEESMIJ.md`. Op GitHub een eigen taak in Bouwen en testen.
- `./tests/run-ui.sh` — alle interfacetests (Playwright, licht en donker), veel tegelijk (`UI_JOBS`, standaard 3 per
  processorkern, max 12: de tests wachten vooral; ±4 min op 4 kernen), de langste eerst (`tests/ui/duur.txt`; na een
  flinke verandering bijwerken met `tools/ui-duur-uit-ci.sh <run-id>`: de tijden van een volledige run op GitHub, die elk deel
  ingeklapt in het log zet (`ui-duur:`); een lokale meting met `UI_DUUR_BIJWERKEN=1 ./tests/run-ui.sh` verdeelt minder eerlijk). Een mislukte test krijgt één herkansing met twee keer zo lange wachttijden
  (`UI_WACHT`, via `tests/ui/_traag.js`); slaagt hij dan wel, dan staat er `↻ naam` in de uitvoer, met daaronder wat
  er bij de eerste poging misging (wankel: graag repareren, de publicatie gaat wel door). `✗ naam` = echt mislukt.
  `UI_DEEL=2/4` draait alleen deel 2 van 4 (vaste verdeling naar `duur.txt`; de controles vooraf alleen in deel 1). Op
  GitHub draaien de interfacetests zo over vier machines tegelijk (Bouwen en testen, ook in Volledige controle): één taak bouwt en draait de Java-tests en geeft de
  werkmap door (`.github/scripts/ui-werkmap.sh`, ook de archieven uit `/tmp` die `herstel` en `sec` nodig hebben).
- `./tests/ui-een.sh calls spotify2` — één of enkele interfacetests (naam zonder `.test.js`).
- `python3 tools/check-bridge.py` — brug en testbrug kloppen met elkaar.
- **Telefoontest** (`.github/workflows/telefoontest.yml`, alleen op GitHub: hier is geen emulator): installeert de APK in
  een Android-emulator (API 33, 35 en 36), start de app, het Home-scherm en de PDF-schermen en controleert dat er niets
  crasht (script: `tests/telefoon/rooktest.sh`; logcat en schermafdrukken in het artifact). Rood = niet laten liggen,
  maar oplossen: meestal een startcrash door build-tools, targetSdk of Java-code. Na elk toolscherm wacht hij 3 s
  (`WACHT_SCHERM`; `am start -W` wacht al op het eerste beeld): een latere crash valt op in de volgende stap. De
  Play-controle loopt alleen een korte lijst toolschermen langs (`ROOK_SCHERMEN`); alle schermen doet de Telefoontest.
  De Telefoontest verdeelt de toolschermen per API-niveau over twee taken (`ROOK_DEEL=1/2` en `2/2`, aaneengesloten
  blokken; keuze van Rene, 18-12-2026): beide installeren en starten de app, deel 1 doet ook Home, PDF en Delen, deel 2
  de speler; metingen gelden dus per deel. `rooktest.sh --delen` controleert dat de delen samen precies alle schermen zijn. Nieuw scherm = in `ALLE_SCHERMEN`. Een APK installeren in een telefoonscript gaat altijd via `installeer_apk` (`tests/telefoon/installeer.sh`: wacht op
  de pakketbeheerder, eindtijd per poging, herkansing met een nieuwe adb-server en zonder streamen); een kale `adb install` bleef in de
  emulator soms hangen tot de taak na 70 minuten afbrak (20, 21 en 23-12-2026).
  De Play-controle heeft per API-niveau twee taken tegelijk: de Play-versie naast de volledige app (`playtest.sh`) en
  de toesteltests van beide apps (ID-kopie, Stamgegevens, lokale stem: `volledig-toestel.sh`; 18-12-2026 uit de Play-taak gehaald, zodat beide ±5 min duren).
  Beide bouwen de app op de achtergrond terwijl de emulator downloadt en opstart (`tests/telefoon/achtergrond.sh`,
  Play: `play-bouwen.sh`); het testscript wacht erop, en mislukt bouwen dan is er geen herkansing.
  **Bouwen en testen** draait op elke branch behalve main, en bij een pull request alleen de snelle controles (het
  bouwen en testen gebeurt al bij de push van de branch; een fork wel helemaal).
  **Volledige controle** (`volledige-controle.yml`, 3x per dag op main, gepland om 02:23, 11:23 en 19:23 Amsterdam (GitHub start
  geplande runs vaak uren later; keuze van Rene, 22-12-2026), of met de hand; keuze van Rene, 19-12-2026: "nog in een ontwikkelfase en ik ben de enige gebruiker", wijzigingen sneller live): Bouwen en
  testen (alle Java- en interfacetests), Telefoontest, Play-controle en Beveiligingsscan op de nieuwste main, alleen als main sinds de laatste geslaagde
  controle veranderde (wens van Rene; met de hand altijd). Publiceren
  draait die niet meer bij elke push (zie "Tegelijk werken met andere agents"). Faalt er iets, dan komt het in het issue
  "Volledige controle: mislukt" (label `openstaand`) en meldt Signalen het; weer groen = het issue gaat dicht. Zo'n issue
  is werk voor de eerstvolgende agent: oorzaak zoeken, oplossen, publiceren (een hangende emulator: opnieuw starten).
  Een nieuwe APK: zeg Rene dat hij die het best installeert als de volgende Volledige controle groen is.
Nieuwe functie = ook een test in `tests/ui/` (en bij logica in `tests/jvm/`). Een UI-test slaagt als hij `errors []` afdrukt.
**Wachten in een interfacetest**: `await pg.rust()` (uit `tests/ui/_traag.js`) wacht tot de pagina klaar is: geen timers tot 700 ms, verzoeken,
`new Image()` of animaties meer. Hij wacht **niet** op `setInterval`, langere timers, vloeiend scrollen, het inlezen van een antwoord (`r.text()`)
of een iframe: moet daar iets door gebeuren, gebruik dan `waitForFunction`; mag er juist niets gebeuren, dan een vaste tijd. Een korte vaste
tijd (`waitForTimeout` tot 700 ms) mag alleen met de reden erachter: `// vast: …`, bijvoorbeeld een tussenstand of lang indrukken.
`tests/wachten/controle.py` bewaakt dat. Een test die alleen afdrukt, bewijst niets: gebruik een `ok(…)` of zet de fout in `errors`.

**Prestaties: grenzen** (taak Prestaties en stabiliteit; logboek in het issue "Prestaties en stabiliteit: logboek").
`tests/ui/prestaties.test.js` bewaakt wat vast te tellen is, met ruimte voor groei (stand 19-11-2026 tussen haakjes):
`web/index.html` zonder testbrug in twee delen: zonder het Engelse woordenboek hooguit 4,5 MB (tot 24-12-2026 4,0 MB, opgehoogd op keuze van Rene; 10-12-2026: 3,48 MB; 23-12-2026: 4,01 MB,
daarna 3,94 MB doordat `web-samenvoegen.py` regels die alleen `//`-commentaar zijn leeg meegeeft) (24-12-2026: 3,97 MB) en het
woordenboek (`taal/en.json`, gegevens die alleen in het Engels gelezen worden) hooguit 1,3 MB (1,0 MB); na het starten hooguit
11.000 elementen (tot 24-12-2026 10.000, opgehoogd op keuze van Rene; 7.783; 10-12-2026: 9.939, daarna met `ui-later` bij vijf formulieren 9.330; 17-12-2026: 9.961, met `ui-later` bij nog twee schermen 9.676; 22-12-2026: 10.021 met Speler indelen, daarna met `ui-later` bij Podcasts → Weergave ruim eronder; 24-12-2026: 9.990, met `ui-later` bij Automatisering bewerken 9.855) en 100 brugaanroepen (51). Lange lijsten tekenen niet alles tegelijk: Notities, Contacten,
Meldingsgeschiedenis, Nieuws, SMS-backup en E-reader één pagina (`uiPagDeel`, gemeten met 5000 items in de testbrug). Een nieuwe lijst die duizenden items kan
krijgen doet hetzelfde en komt in die test. Tijden alleen met een zeer ruime grens (start tot `uiReady` 5 s, Notities
openen met 5000 notities 3 s; zo'n 10× de gemeten waarde, want de test draait naast veel andere) en nooit in de
telefoontest. Raakt een telgrens op: kijk eerst wat er groeide en of het lichter kan; verhoog hem alleen bewust, met de
reden in het logboek. De telefoontest (`rooktest.sh`) legt per API-niveau vast: starttijd per scherm (`TotalTime`),
overgeslagen beelden (Choreographer), geheugen (`dumpsys meminfo`, PSS) en haperingen (`dumpsys gfxinfo`) na het starten
en na alle schermen, en de tijd per stap van `MainActivity.onCreate` en tot `uiReady` (regel `opstart:`; de app zet die
met `Opstart` in logcat onder `ToolsStart`, alleen vaste stapnamen en milliseconden); in de uitvoer onder "Metingen" en in de samenvatting van de run. Dat is alleen vastleggen: een
meetwaarde laat de telefoontest nooit falen. De emulator tekent in software: vergelijk alleen hetzelfde API-niveau.
