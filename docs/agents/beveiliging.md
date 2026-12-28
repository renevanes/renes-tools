# Beveiliging
<!-- modules:  | paden: app/src/nl/rene/tools/SiteVenster.java app/src/nl/rene/tools/BankVenster.java app/AndroidManifest.xml tests/manifest/* tests/adressen/* app/res/xml/* docs/klembord/* .github/workflows/* -->

De app kan bellen en heeft toegang tot sms'jes, oproepen, contacten, agenda, locatie, microfoon, camera, alle bestanden,
meldingen en VPN-sleutels; hij kan apps installeren, boven andere apps tekenen en heeft toegankelijkheidsdiensten en
apparaatbeheer. Alles op main staat binnen ±15 minuten op Rene's telefoon. Daarom loopt elke wijziging langs de
beveiligingslijst, en neemt de taak Beveiliging elke week een gebied hieronder grondig door. Taakverdeling: CodeQL-meldingen,
versies en bekende kwetsbaarheden van bibliotheken en de code van de afgelopen 8 dagen zijn voor Onderhoud; Beveiliging
kijkt per gebied naar de hele app, ook naar code die al lang bestaat.

**Beveiligingslijst voor elke review** (de reviewer zegt per punt dat de wijziging raakt: in orde, of wat er mis is):
- **Tekst van buiten in de interface** (app en skin): sms, oproepen, contacten, meldingen, agenda, nieuws, podcasts,
  radio-metadata, boeken, PDF-tekst, OCR- en whisper-uitvoer, QR-codes, mail, facturen, bank, websites, AI-antwoorden,
  bestandsnamen, app-namen, namen van Bluetooth-, wifi- en Cast-apparaten, gedeelde tekst en bestanden, het klembord.
  In tekst altijd `esc()` of `textContent`; in een `on…`-handler alleen `jsq()` (liever `data-`-attribuut met
  `addEventListener`); adressen in `href`/`src` alleen `https:`, `data:image/…`, `blob:` of een eigen vast adres, nooit
  `javascript:`. Het CSP
  in `kop.html` en `start.html` staat inline scripts en plaatjes van elk https-adres toe en vangt dit dus niet op.
- **Nieuwe of veranderde brugfuncties** (`@JavascriptInterface`, in de app én de skin): doen niet meer dan nodig; paden en
  bestandsnamen uit de interface alleen binnen de eigen map of een map die Rene koos (geen `..`); bellen, sms'en of
  gegevens wegsturen alleen na een handeling of instelling van Rene, en alleen naar bestemmingen die hij zelf koos.
- **Nieuwe toestemmingen, geëxporteerde onderdelen** (`exported="true"`, intent-filters, providers, `PendingIntent`-vlaggen)
  **en verbindingen naar buiten**: bewust, met de reden erbij, en bijgewerkt in `docs/privacybeleid*.md` en
  `docs/play-data-safety.md`. De reden staat in `tests/manifest/lijst.json`: `tests/manifest/controle.py` (vanuit
  `run-ui.sh`) faalt op elke toestemming, elk geëxporteerd onderdeel (met acties en data), `android:permission`,
  `grantUriPermissions`, `<queries>`-item of instelling op `<application>` die niet (zo) op die lijst staat.
  Vaste adressen in de code van de app (`app/`, `web/`) zijn https: `tests/adressen/controle.py` (vanuit `run-ui.sh`)
  faalt op elk vast onversleuteld adres (`http://`, `ws://`, `ftp://`, `rtsp://` e.d.) met een naam die niet met een reden in `tests/adressen/lijst.json`
  staat (XML-namespaces; 127.0.0.1 per plek, zodat een nieuwe lokale server opvalt). Adressen die Rene zelf kiest, vallen er niet onder.
- **WebView-instellingen**: elk venster met een website van buiten gebruikt `SiteVenster` (basis): `streng` voor de instellingen,
  `Chrome` voor wat een website vraagt (standaard alles nee), `Vensters` voor nieuwe vensters (alleen het adres opvangen). Wat een
  venster meer mag, staat zichtbaar in dat venster met de reden; `SiteVensterTest` (`tests/android`) bewaakt dit. Geen `file://`- of `content://`-toegang, geen mixed content; `setWebContentsDebuggingEnabled`
  alleen zoals bij Meekijken in Nieuws (na een waarschuwing, zichtbaar, en vanzelf weer uit). Vensters met websites van buiten (Bank, Facturen, Nieuws-inloggen) krijgen nooit de brug
  `Android`, hooguit een eigen kleine brug (`BrBrug`, `FrBrug`) die alleen doet wat dat venster nodig heeft, en laden
  alleen toegestane adressen.
- **Sleutels, wachtwoorden en persoonlijke gegevens**: versleuteld (zie [logboek-en-diagnose](logboek-en-diagnose.md)), niet in
  logs, niet in Android-backups, niet in de repository. Een backup terugzetten mag nooit `web/` of code vervangen.
- **Updates en publiceren**: de updatecontrole (`Updater`, `WebStart`, `WebUpdateStore` in de kern, en `App.updateGegevens`), `publish.sh`, `tools/publicatie-*.sh`,
  `tools/check-publish-source.sh`, `keys/` en de workflows worden niet zwakker. Ook de pagina `docs/klembord/` (via GitHub
  Pages vanaf main; zij maakt en gebruikt de sleutels van Klembord delen): geen scripts van buiten (`script-src 'self'`),
  `connect-src` alleen `https:` en `wss:` (de ntfy-server is te kiezen; het CSP staat dus geen http of andere schema's toe), de sleutel alleen in het fragment van het adres (weg met `replaceState`), de kopieën van
  `web/vendor` gelijk.

**Gebieden voor de wekelijkse ronde.** Om de week een deel van gebied 1 of 2 (om en om; het logboek zegt waar het gebleven
is), de andere weken het gebied van 3 tot en met 10 dat het langst niet bekeken is:
1. Tekst van buiten in de interface: `web/src/script` in delen van ongeveer tien scriptbestanden, en `web/start.html`.
2. Brugfuncties, per bestand: `MainActivity` en de `*Bridge.java`-klassen, de brug `Android` van de skin (`HomeActivity`),
   `BrBrug` en `FrBrug`.
3. Vensters met websites van buiten: `SiteVenster`, `BankVenster` met `BankLinkActivity`, `BetaalLinkActivity`, `FacturenRun`, `FacturenActivity`,
   `NieuwsInlogActivity` (met het videoscript `NieuwsVideo`), `NieuwsCookiesActivity`, `VeiligOpenenActivity`; en de
   WebView-instellingen van alle vensters.
4. Onderdelen die andere apps kunnen aanroepen: geëxporteerde activities, ontvangers, diensten en providers, intent-filters
   (ook gedeelde tekst en `content://` die binnenkomt), `PendingIntent`-vlaggen, de meldingenlezer, de
   toegankelijkheidsdiensten (`AutoA11y`, `CallRecordingAccess`), apparaatbeheer (`GebruikAdmin`), de VPN-dienst;
   ook `EmbedAanbieder` (kern), `DocOpenActivity`, `VeiligDeelActivity`, `PakketDeelActivity` en `KlembordLinkActivity`.
5. Koppelingen, lokale servers en VPN-code: OAuth-terugkeer (`Spotify`, `FacturenDrive`, `McpAuth`: state en PKCE), servers op
   127.0.0.1 (`Timeshift` en andere; elke app op de telefoon kan die bereiken), `WgDevice`/`WgCrypto`/`WgConfig` en
   `OvpnDevice`/`OvpnCrypto`/`OvpnConfig`. Een server op 127.0.0.1 geeft alleen iets met een onraadbaar token in het
   adres (`Timeshift`) of de state (de terugkeer na inloggen), en leest elke vraag met één eindtijd voor de hele vraag
   (`InlogTerug.Termijn`; `InlogTerug.wacht` ook met één eindtijd voor het geheel; gedeeld door Spotify, Google en MCP). Tests: `TimeshiftTest`, `InlogTerugTest`.
   Ook de Servercontrole-VPN (`DnsWacht`, `DnsWachtTunnel`) en Klembord delen (`Klembord`, `KlembordBridge`,
   `KlembordLinkActivity`).
6. Netwerk: certificaten, wat de app naar buiten stuurt (klopt met het privacybeleid), downloads met vaste SHA-256, vaste
   adressen via https. `usesCleartextTraffic` staat bewust aan: radiozenders, podcasts en apparaten in het thuisnetwerk
   gebruiken http naar adressen die Rene kiest.
7. Opslag, sleutels en backups: `Secure.deviceKey`, de kluis, VPN-sleutels, wachtwoorden (de Wachtwoordkluis:
   `WachtwoordKluis`, `BitwardenLocal`, `BitwardenReplica`, `BitwardenKluis`), de Android-backupregels
   (`app/res/xml/*backup*`, `*data_rules*`), logs, cache en exports; backups terugzetten (`.rtb`, Toolgegevens: zip slip,
   `FILE_SKIP`).
8. Slot, assistent en automatiseringen: `Lock` (kern), `ToolSlot`, de neutrale versie (`NeutralActivity`), `FLAG_SECURE`,
   het slot van de wachtwoordmanager (`WachtwoordenActivity`, `WachtwoordVrijgave`); tekst
   van buiten (sms, meldingen, nieuws, websites) die het taalmodel als opdracht kan lezen (`AiActions`, `AiMemory`), en de
   triggers en acties van `Auto`.
9. Updates en publiceren: `Updater` en `WebUpdateStore` (kern; handtekeningen), `App.updateGegevens`, `publish.sh`, `tools/publicatie-*.sh`,
   `tools/check-publish-source.sh`, alle workflows (rechten, `pull_request_target`, omgeving `publiceren`, vastgezette
   Actions), en de pagina `docs/klembord/` van Klembord delen (zie de beveiligingslijst).
10. Bestanden van buiten en native code: PDF, EPUB, zip (zip slip), XML (XXE), plaatjes, audio, GGUF-modellen, KeePass-
    en Bitwarden-bestanden (`KeePassInvoer`, `KeePassKdb`, `BitwardenExport`), Office en e-mail in de Documentlezer, paden
    in Bestanden (`Bestanden.binnen`, `BeeldReeks`); hoe de app
    bestanden aan `tools/llm/llm.cpp`, whisper en de OCR (Tesseract, Leptonica, libpng, libjpeg) doorgeeft.

**Kwetsbaarheden en de openbare repository.** Ook een branch, een diff, de logs van Actions en testnamen zijn openbaar.
- Bouw de test en de oplossing samen en zet ze in één commit. Push pas als alles klaar is en slaagt wat lokaal kan
  draaien (zie regel 3 van de werkwijze in [werklijst-en-geplande-taken](werklijst-en-geplande-taken.md); de regel "push na elke commit" geldt hier niet), en zet het naar main zodra
  Bouwen en testen op de branch groen is.
- Een aantoonbare kwetsbaarheid zonder oplossing wordt nooit gepusht, ook niet als test.
- Branchnaam, testnamen, codecommentaar, commitberichten en wijzigingsregels blijven neutraal ("Beveiliging van X
  verbeterd"); geen uitleg hoe het te misbruiken was.
- In het logboek staat per vondst alleen gebied, ernst en de versie met de oplossing; zit de oplossing in `app/`, dan
  werkt hij pas na de nieuwe APK. Wat open blijft: alleen "gebied + ernst, details bij Rene". De details staan in het
  bericht aan het eind van de sessie; zet de link naar die sessie (`CLAUDE_SESSION_URL`) in het logboek.
- Uitzondering: de workflow Onderhoud zet de open CodeQL-meldingen met plek in het issue "Onderhoud: updates en
  beveiliging". Dat mag: iedereen kan CodeQL op deze openbare code draaien, en agents kunnen de meldingen anders niet lezen.
