# Ontwikkelen en updates

[Terug naar het overzicht](../README.md)

## Onderhoud
- **Sinds gisteravond** (bovenaan het startscherm van de app): gemiste oproepen, de nachtelijke backup, automatiseringen die liepen, en problemen (batterijbeperking, mislukte backup-controle). *Gezien* verbergt het tot er iets nieuws is.
- **Backup-controle** (`Care.java`, dagelijkse taak): elke maand, en met *Nu controleren* bij Alles back-uppen. Controleert de backup-map, de leeftijd van de laatste backup en doet een proef-terugzetten: notities.json inlezen en de nieuwste contacten-vCard tellen, of het nieuwste versleutelde archief helemaal ontsleutelen met de bewaarde sleutel (`Secure.verify`, los van een archief dat je zelf open hebt). Er wordt niets teruggezet. Uitkomst als melding.
- **Batterijcontrole** (elke week): beperkt Android (ColorOS) Tools op de achtergrond, dan een melding met de weg naar de oplossing (zelftest).

## Versies en updates
- `VERSION` bevat het versienummer, de versiecode en `NATIVE_LEVEL`. Elke versie is in git een commit met de naam "Versie X.Y" (met de tags `versie-X.Y` en `versiecode-N`). Ging main tijdens het testen verder, dan zijn het er twee met die naam: de versiecommit op de geteste bron en een samenvoegcommit op main (met de tags), die alleen `VERSION`, `changelog.json`, `update/` en de verwerkte wijzigingsregels verandert.
- `changelog.json` bevat het wijzigingslog. De app toont dit onder *Versie en updates*.
- De app leest `update/update.json` van GitHub wanneer je hem opent, hooguit eens per 30 minuten. Via de GitHub-API zoekt hij eerst de nieuwste commit op, zodat een nieuwe versie direct zichtbaar is:
  - **Ondertekend**: `build.sh` ondertekent versie en controlegetallen met dezelfde sleutel als de APK (`webSig2`, SHA256withRSA). De app controleert die handtekening met zijn eigen certificaat en weigert een interface-update zonder geldige handtekening (`Updater.signatureOk`, test: `WebSigTest`).
  - **Alleen de interface is veranderd** (`web/src/`, `NATIVE_LEVEL` blijft gelijk): de nieuwe versie wordt stil gedownload en gecontroleerd met SHA-256. Complete versies staan elk in een eigen map; één atomaire verwijzing kiest de actieve versie. De huidige pagina wordt pas herladen zodra bewerkingen bewaard zijn. Anders blijft de update klaarstaan voor de volgende start.
  - **`NATIVE_LEVEL` is hoger** (de Java-code of het manifest is veranderd): de app toont *Nieuwe versie beschikbaar* met een knop **Installeren**. Die downloadt de APK, controleert hem en biedt hem aan via de pakketinstaller van Android.
  - **Waar de APK staat**: als bijlage in de GitHub-release `app` (`apkUrl` in de updatelijst: `Renes-Tools-<versiecode>-<begin van het controlegetal>.apk`), zodat de repository niet bij elke versie zo'n 5 MB groeit. `publish.sh` zet hem daar met `tools/publicatie-apk.sh` vóór de push naar main en controleert dat hij te downloaden is; na de push vervangt het de vaste kopie `Renes-Tools.apk` (voor de downloadlink) en houdt het alleen de laatste 5 versies (test: `tests/publicatie-apk.sh`). De app volgt alleen een adres van die vaste vorm en controleert altijd `apkSha256` uit de ondertekende lijst (`Updater.apkAdressen`, test: `UpdaterAdresTest`); `apkUrl` zelf zit niet in de handtekening. De APK staat niet meer in git (R1 in issue #38, sinds 07-12-2026; `update/Renes-Tools.apk` staat in `.gitignore`, `build.sh` maakt hem alleen lokaal): er is geen reserve, dus een app ouder dan 1.314 (zonder `apkUrl`) kan zichzelf niet meer bijwerken en installeer je één keer met de hand vanaf de release.
  - **Startbewaking** (`WebStart`, test: `WebStartTest`): een gedownloade interface meldt zich bij het starten (`Android.uiReady`). Blijft dat binnen 15 seconden uit terwijl de app in beeld is, dan laadt de app hem één keer opnieuw; lukt het weer niet, dan is die versie afgekeurd. De app gebruikt dan de laatste versie die wel startte (of de meegeleverde) en haalt de afgekeurde versie niet opnieuw op. De lijst met afgekeurde versies groeit alleen, tot de app zelf (de APK) nieuwer is. Uit beeld telt niet mee. Een nieuwere versie gaat gewoon weer mee.
  - **Updatelijst**: `update.json` bevat de laatste 20 versies van het wijzigingslog; de volledige lijst zit in de interface (`infoLog` voegt ze samen).
  - **Verdergaan na een onderbreking** (kern `Download`, `Updater.haalApk`; tests: `DownloadTest`, `UpdaterHervatTest`): valt de verbinding weg, dan wacht de download even en gaat hij met Range verder; lukt dat niet, of stopt de app, dan blijft het halve bestand staan voor de volgende keer. De naam bevat het controlegetal uit de ondertekende lijst en de bron, zodat een half bestand van een andere versie of een ander adres nooit wordt aangevuld. Klopt het hele bestand daarna niet, dan begint hij één keer opnieuw. Vanzelf downloaden stopt als het goede netwerk (Alleen via wifi) onderweg wegvalt en gaat verder bij de volgende controle (Tools openen of de dagelijkse taak), op zijn vroegst na 20 minuten.
  - **Voortgang**: bij het downloaden van een nieuwe app toont de balk op Home en bij *Versie en updates* procenten en MB (`Download` in de kern, met `Progress`, hooguit 5 keer per seconde via `Updater.Throttle`, test: `UpdateProgressTest`), daarna *Controleren*, *Klaarzetten* en *Bevestig de installatie in het venster van Android*. Een tweede tik start geen tweede download (`APK_BUSY`). Een interface-update laat ook kort zien hoe ver hij is (zonder knop, en op de knop *Controleren op updates*). Een schermlezer hoort alleen de fasen, niet elk procent (`update-voortgang.test.js`).

## Bouwen (zonder Android Studio of Gradle)

Gebruik Java 17 of nieuwer, Python 3, Node 22 of nieuwer en het Android-gereedschap van het project. De volledige installatie met een tijdelijke testsleutel staat in [CONTRIBUTING.md](../CONTRIBUTING.md).

```sh
./setup-tools.sh
npm ci
npx playwright install chromium
./build.sh
./tests/run-jvm.sh
./tests/run-ui.sh
# build.sh schrijft ook testuitvoer in update/: die hoort niet in je commit.
git restore -- update
./bump.sh "Wat er voor de gebruiker veranderd is"
```

In een cloudsessie van een agent (een proxy die Maven Central of de download van Chromium weigert):
`./tests/cloudsessie/voorbereiden.sh` en, als `./build.sh` daardoor vóór javac stopt, `./tests/cloudsessie/java-bouwen.sh`
(alleen de Java-code, geen APK). Zie [tests/cloudsessie/LEESMIJ.md](../tests/cloudsessie/LEESMIJ.md). Het hele
stappenplan van branch tot publicatie staat in [AGENTS.md](../AGENTS.md), "Van begin tot gepubliceerd".

`bump.sh` schrijft een wijzigingsbestand; het versienummer wordt alleen door `publish.sh` bepaald. Commit en push je werk volgens [AGENTS.md](../AGENTS.md). Op main bouwt Publiceren precies die broncommit, draait alle Java-tests en een vangnet van interfacetests, en publiceert (keuze van Rene, 19-12-2026: sneller live). De emulators (API 24, 35 en 36), de Play-controle, alle interfacetests en CodeQL draaien 3x per dag op main in Volledige controle (`volledige-controle.yml`); faalt daar iets, dan komt er een issue. De publicatiestap controleert onder het publicatieslot of de bron nog gelijk is aan de commit van de run.

Elke push naar main start een run Publiceren (behalve als alleen `VERSION`, `changelog.json`, `update/` of `wijzigingen/` veranderden); alleen de stap publiceren gaat één tegelijk, in de wachtrij van GitHub Actions (`concurrency: publiceren` met `queue: max`: tot 100 wachtenden, geen wachtende wordt afgebroken). Zo kunnen meerdere agents na elkaar naar main pushen zonder elkaar in de weg te zitten. Het publicatieslot laat één uitgever tegelijk toe. Een onleesbaar of verloren slot, of een mislukte vernieuwing, stopt de publicatie. Direct vóór het vastleggen wordt het slot opnieuw vernieuwd. Een uitgever die na een verlopen slot verder werkt, kan daardoor niet alsnog publiceren.

Elke publicatie legt `main`, `versie-<nummer>`, `versiecode-<code>` en een nieuwe slotcommit met één atomaire Git-push vast. De leasecontrole op het slot weigert ook een uitgever die pas ná de laatste slotcontrole zijn slot verliest. De twee tags wijzen naar dezelfde versiecommit en worden nooit overschreven of verwijderd. Bij een gelijktijdige publicatie kan er precies één winnen; een botsing wijzigt geen van de vier verwijzingen. De volgende poging haalt main en de registraties opnieuw op en bepaalt een nieuw nummer. De nummering houdt ook rekening met de bestaande versiegeschiedenis en het wijzigingslog, zodat een teruggezet `VERSION` geen oud nummer opnieuw uitgeeft. Het voorbereiden van tests neemt geen slot en maakt geen registratie; twee testvoorbereidingen mogen hetzelfde toekomstige nummer tonen.

`tests/publicatie-gelijktijdig.sh` controleert dit met twee echte concurrerende Git-processen, afzonderlijke botsingen op naam en code, verloren sloten en teruggezette versiebestanden. Deze controle draait ook in Publiceren voordat de ondertekeningssleutel wordt uitgepakt.

Alle workflows gebruiken `npm ci` en dezelfde `package-lock.json`. Een afhankelijkheid bijwerken betekent `package.json` én het lockbestand aanpassen en de tests opnieuw draaien. Lokaal publiceren met de echte sleutel volgt dezelfde repositoryafspraken; `TESTED_SOURCE_SHA` legt vast welke bron de run test en publiceert. De GitHub-publicatie vereist deze waarde.

Opslag en updates zijn opgesplitst in kleine onderdelen: zie [Brug en opslag](brug-en-opslag.md).

### Interface in onderdelen
De interface is één pagina (`web/index.html`) voor de WebView, maar wordt bewerkt in losse onderdelen in `web/src/`:
`stijl.css`, `schermen/NN-*.html` (één per scherm), `vensters.html` (meldingen, dialogen) en `script/NN-*.js` (per tool; `01-testbrug.js` is de nagebootste Android-brug voor tests in de browser).
`tools/web-samenvoegen.py` voegt ze in de volgorde van `web/src/volgorde.txt` samen; `build.sh` en `tests/run-ui.sh` doen dat zelf. `web/index.html` wordt dus gemaakt en staat niet in git.

### Testen
```sh
./tests/run-jvm.sh           # alle Java-logicatests (tests/jvm/**/*Test.java; nieuwe tests doen vanzelf mee)
./tests/run-ui.sh            # controle van de brug (tools/check-bridge.py) en de interfacetests: Playwright, 390x844,
                             # licht en donker, met nagebootste Android-brug. Een test mislukt bij een fout in de pagina of een mislukte assert.
```
De app zelf wordt zonder nagebootste brug gebouwd (`web-samenvoegen.py --zonder-testbrug`).
Bij elke push bouwt GitHub Actions (`.github/workflows/bouwen-en-testen.yml`) de app en draait alle tests. Die APK is ondertekend met een tijdelijke testsleutel en dient alleen als controle; echte updates publiceert de workflow `Publiceren` (`.github/workflows/publiceren.yml`) vanzelf bij elke wijziging aan de app op main, met de echte sleutel uit het geheim `SIGNING_PASSPHRASE` in de GitHub-omgeving `publiceren`. Lokaal kan ook `./publish.sh`.

De ondertekeningssleutel staat alleen versleuteld in de repository (`keys/signing-key.enc`, AES-256). Rene heeft de wachtwoordzin. Elke update moet met dezelfde sleutel ondertekend zijn, anders kan de telefoon hem niet installeren.

Let op bij Java-code: gebruik geen anonieme of niet-statische binnenklassen. javac 21 geeft hun constructor een parameter zonder naam, en d8 8.2 loopt daarop vast. Gebruik statische geneste klassen of lambda's.
