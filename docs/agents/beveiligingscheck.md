# Beveiligingscheck (scan op stalkerware, meekijkers en zwakke plekken)
<!-- modules: beveiliging | paden: web/beveiliging-stalkerware.yaml -->

Wens van Rene (30-11-2026). Schermen `s-veilig`, `s-veiligitem`, `s-veiligapps`, `s-veilignet`, `s-veiligzelf`, `s-veiligset`
(`web/src/script/83-beveiliging.js`, prefix `bv`; `Beveiliging*.java`). **De scan en appgegevens blijven op de telefoon.**
Een apart samenvattend scanrapport met aantallen en categorieën kan op verzoek naar de privé-repository. De tool verandert niets aan de telefoon en haalt niets weg: hij opent alleen het juiste scherm
van Android (`bvOpen`, een vaste lijst). Niet in de Play-versie (`QUERY_ALL_PACKAGES`).
- **Verzamelen** (`BeveiligingScan.stand`): alle apps (`getInstalledPackages`, ook zonder pictogram) met herkomst
  (installer), certificaten (SHA-1), gevoelige toestemmingen die ze kregen, en bijzondere toegang (toegankelijkheid,
  meldingen lezen, apparaatbeheer, eigenaar, toetsenbord); en het toestel: beveiligingsupdate, schermvergrendeling,
  foutopsporing, actieve wifi-beveiliging (vanaf API 31, alleen het beveiligingstype), sporen van root, eigen certificaten (`AndroidCAStore`, `user:`), proxy, eigen DNS, een VPN van een andere
  app, versleuteling, bootloader, Play Protect. Wat Android niet laat lezen, ontbreekt en geeft geen bevinding.
- **Bevindingen** (`Beveiliging.bevindingen`, zuiver, `BeveiligingTest`): per bevinding `id` (`soort:pakket`), `soort`,
  `ernst` (hoog/midden/laag = Ernstig/Let op/Ter info). Tools zelf en apps van het systeem tellen niet mee (behalve voor de
  lijst met bekende stalkerware); de uitleg en het scherm Apps zeggen dat. Rene kan een bevinding **in orde** markeren (`keuzes.json`): die telt
  dan niet meer mee en wordt niet meer gemeld (per certificaat, proxy- of DNS-adres een eigen id, zodat "in orde" niet voor
  een volgend geldt). Voor apps blijft de keuze geldig zolang installatie, ondertekening, verleende toegang en ernst matchen.
  Er is ook een tijdelijke keuze van 24 uur en een bevestigde reset voor onleesbare keuzes. Elke bevinding heeft `sinds`
  (overgenomen van de vorige scan): weg en later terug is een nieuwe, die opnieuw gemeld wordt. De titel maakt Java (`Beveiliging.titel`), de uitleg en het advies staan in
  de interface (`BV_SOORT`). Nieuwe soort = `bevindingen`, `titel`, `BV_SOORT` (met het scherm van Android), de testbrug,
  `en.json` en beide tests. **Eerlijk blijven:** een bevinding is een aanwijzing, geen bewijs, en een scan op de telefoon zelf
  kan niet aantonen dat die schoon is; die zin blijft zichtbaar op het scherm (niet in de ingeklapte uitleg).
- **Bekende stalkerware**: de lijst van Echap (`ioc.yaml`, CC BY 4.0; bronvermelding op het instellingenscherm).
  `Beveiliging.leesLijst` leest alleen pakketnamen en certificaten (regel voor regel, geen YAML-bibliotheek). Een kopie
  komt mee met de app (`web/beveiliging-stalkerware.yaml`, in de APK); de telefoon haalt eens per week via wifi de
  nieuwste op (`BeveiligingScan.lijstVanzelf` in `Care.daily`, uit te zetten; of Nu bijwerken) van één vast adres, in zijn
  geheel, naar de cache. Een download die niet op de lijst lijkt (`bruikbaar`), vervangt de vorige niet.
- **Bewaking** = de bron `beveiliging` van Signalen (`SignalenIntern.beveiliging`; `bvBewaking` maakt hem en zet hem aan
  of uit): Signalen scant op zijn eigen ritme (standaard elke 6 uur, zonder internet) en meldt wat open staat en Ernstig of
  Let op is. Wat er de eerste keer al staat, komt zonder melding in de inbox. **De melding zelf noemt nooit wat er
  gevonden is** (`SignalenScan.meld`, tool `veilig`): hij staat op het vergrendelscherm en is te lezen door apps met
  meldingstoegang, en wie meekijkt hoort niet te merken dat hij ontdekt is. Alleen een scan die Rene zelf start
  (`scan(c, true)`, ook de eerste keer openen) verzet het ijkpunt van "Sinds je vorige eigen scan" (`bekend`). De twee
  schakelaars staan bewust niet in het register van de assistent (`SET_EXCLUDE`).
- **Dekking en veranderingen**: per controle staat of hij lukte of niet uit te lezen was. De laatste handmatige scan is het
  ijkpunt voor installatie, app-update, ondertekening en verleende toegang. Bewaking toont wanneer de laatste achtergrondscan lukte.
  Bij ingeschakelde bewaking controleert Tools ook meldingsblokkades en de Android-achtergrondbeperking. In inboxmodus is
  de meldingscontrole niet van toepassing. Lange schermtime-out, ontwikkelaarsopties en een handmatige klok zijn ter info.
- **Dataverbruik per app** (`BeveiligingScan.verbruik`, `NetworkStatsManager`, met Toegang tot gebruik): hoeveel elke app
  verstuurde en ontving, uitgesplitst naar wifi en mobiel. Bij een gedeelde Android-UID blijft ook het verbruik gedeeld. Het laat zien hoeveel, niet waarheen; per app zien met welke servers hij praat kan alleen via de
  eigen VPN en is nog niet gebouwd (issue #65, "Beveiligingscheck: vervolg").
- **Zelf nakijken**: elke stap is een ingeklapte kaart (`details.bvz-stap`, kop met Nog te doen/Nagekeken; aanvinken klapt hem in). Handmatige checklist voor accounts, locatie delen en trackers, updates, toestel, app-toegang, sim
  en verdachte verzoeken. De interface bewaart alleen de vinkjes (`bvZelf`, store: mee in de backups van Tools, keuze van Rene 07-12-2026). Ze tellen niet mee bij scanbevindingen
  of in scanrapporten. De gebruiker opent zelf Android, officiële Google-pagina's of Apparaten.
- **Scanrapport** (`BeveiligingRapport`): JSON in `beveiligingscheck/` van dezelfde zelf ingestelde privé-repository als
  Statistieken, via `Statistiek.zet`. Na bevestiging met de hand, of maximaal elke 24 uur de nieuwste scan na apart aanzetten.
  Automatisch delen volgt de netwerkinstelling en stopt bij een andere bestemming of sleutel. Alleen tijd, versie, dekking,
  aantallen, vaste categorieën en de revisie van de openbare lijst. Nooit appnamen, pakketten, ondertekening van apps of
  netwerkadressen. Signalen bewaart een algemene verwijzing. Zet geen scanrapporten in de openbare repository.
- **Opslag**: `beveiliging/keuzes.json` (wat in orde is) gaat mee in "Alle appgegevens"; `scan.json` (de laatste uitkomst
  met de lijst van apps) nergens (`PATH_SKIP`: op een andere telefoon opnieuw scannen). Niets ervan in de Android-backup
  of in de leesbare Toolgegevens. De opgehaalde lijst staat in de
  cache (wat de app vertrouwt, komt nooit uit een backup). Logsoort `VEILIG` alleen met aantallen en vaste woorden, nooit
  namen van apps. Namen van apps en certificaten zijn tekst van buiten: `esc`/`textContent`, `translate="no"`.
- **Spywarelijsten** (`Spionlijst`, zuiver, `SpionlijstTest`): naast de lijst van Echap (pakketten, certificaten, en nu ook
  `domains`/`websites`) haalt `BeveiligingScan.spionBijwerken` samen met de wekelijkse lijst de index van het MVT-project op en
  daaruit de STIX2-bestanden (alleen `domain-name:value` en `app:id`; begrensd per bestand, samen en in tijd), in zijn geheel,
  naar `cache/beveiliging/spyware.json`. Lukt het niet, dan blijft de vorige. Een pakket op die lijst = bevinding `spyware`
  (Ernstig). Grote, gewone domeinen (`Spionlijst.WIJD`) tellen nooit als treffer, ook niet als ze op een lijst staan.
- **Servercontrole** (wens van Rene, 07-12-2026; `DnsWacht` zuiver, `DnsWachtTunnel`, `DnsWachtTest`; scherm `s-veiligdns`,
  `s-veiligdnsapp`, `83b-beveiliging-servers.js`, prefix `bvd`): een VPN die alleen op de telefoon bestaat (Android 10+,
  `VpnSvc` met id `dnswacht`, als backend van de bestaande VPN-dienst). Alleen het DNS-adres `DNS_ADRES` gaat door de tunnel;
  Android zegt per vraag de app (`getConnectionOwnerUid`), Tools noteert de naam (per app hooguit `MAX_PER_APP`, `BEWAAR_MS`)
  en stuurt de vraag ongewijzigd door met `DnsResolver.rawQuery` op het onderliggende netwerk. Geen server, niets naar buiten.
  **Standaard uit, uitzetten moet altijd makkelijk** (wens van Rene): de schakelaar (zonder vraag), Uitzetten in de melding,
  de VPN-tegel, de VPN-instellingen van Android (`onRevoke`: ook als er een tunnel van Tools draaide), en het vangnet: een
  proefvraag bij het aanzetten (`PROEF_MS`), `MAX_FOUTEN` mislukte vragen achter elkaar plus `VANGNET_MS` niets gelukt op
  een gevalideerd netwerk (`VpnSvc.onderMetInternet`: niet in vliegtuigmodus), of de lezer die stopt = uit, met een melding.
  Tijdslimieten (`VRAAG_MS`), proef, logboek, microfoon/camera en het verwerken van een antwoord (`uitvoer`) lopen op een eigen draad, niet op de hoofddraad (alleen het wachten op het antwoord gaat daar via `DnsResolver`); het
  doorsturen wacht nooit op een slot (wachtrij naar het logboek). Nooit `setMetered(true)` (dan is elke wifi "betaald";
  `DnsWachtTest` bewaakt dat). TCP naar het DNS-adres krijgt meteen een RST (`tcpWeiger`). Een tunnel van de VPN-tool gaat
  voor (en mag vanzelf aan: `Vpn.onNetwork` telt de Servercontrole niet als draaiend); daarna komt de Servercontrole vanzelf
  terug (`VpnSvc.stopTunnel`, statische Handler). Na een herstart of update start hij weer als hij aan stond
  (`DnsWacht.naHerstart`: alleen als `draait` nog stond, dus als hij draaide toen het stopte), maar nooit als er een VPN van
  een andere app draait (`andereVpn`: Android zou die stil uitzetten). Bij een scan worden de servers per app vergeleken met de lijsten (`stand.servers`, bevinding
  `server`: Ernstig, of Let op bij de website van een maker). Niet zichtbaar voor de controle: de DNS-cache van Android, Privé-DNS
  op een vaste aanbieder (waarschuwing `bvd-prive`), apps die zelf versleuteld opzoeken, een andere VPN; dat staat op het scherm.
- **Microfoon en camera** (`s-veiliggebruik`): zolang de Servercontrole draait, houdt `DnsWachtTunnel` met
  `AudioRecordingCallback` en `CameraManager.AvailabilityCallback` bij wanneer ze in gebruik zijn, met scherm aan/uit, of er
  gebeld werd en de app die in beeld was (Toegang tot gebruik). Alleen een overzicht, geen melding (keuze van Rene).
  Een opname van Tools zelf (Slaappraat, gesprekken opnemen) krijgt `tools` en valt niet op.
  `beveiliging/dns.json` en `gebruik.json` gaan nergens mee (`PATH_SKIP`), de instelling `dnswacht` ook niet (`PREFS_SKIP`,
  en uitgesloten in de Android-backup): na terugzetten staat hij uit, er gaat nooit vanzelf een VPN aan.
- **Doorschakelen en SIM** (`TelefoonStand`): bevinding `doorschakel` als de provider meldt dat alle oproepen worden
  doorgeschakeld (de knop zet `*#21#` klaar, bellen doet Rene); bevinding `sim` als er een SIM, eSIM of provider bij kwam
  die bij geen eerdere eigen scan in de telefoon zat (`TelefoonStand.nieuweSim`; een SIM die eruit gaat of uit staat telt
  niet). Het ijkpunt (afgeleide codes, nooit een nummer) staat in `telefoonstand` (`PREFS_SKIP`, niet in de Android-backup).
  De eerste scan met een SIM (of na een leeg ijkpunt) ijkt zonder melding.
- Tests (uitbreiding): `tests/ui/beveiliging-servercontrole.test.js`; Java: `SpionlijstTest`, `DnsWachtTest`, `BeveiligingTest`.
- Tests: `tests/ui/beveiliging.test.js`; Java: `BeveiligingTest`.
