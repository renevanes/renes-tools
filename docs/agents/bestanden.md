# Bestanden (bestandsbrowser)
<!-- modules: bestanden | paden:  -->

Wens van Rene (18-12-2026: "Voeg een bestand browser toe"; keuzes met kaarten: bladeren, openen én beheren, en verwijderen
eerst naar een prullenbak, standaard 30 dagen, instelbaar). Schermen `s-bestanden`, `s-bestandenprul`, `s-bestandenruimte`, `s-bestandenset`
(`58-bestanden.html`, `90-bestanden.js`, prefix `bs`/`bsp`/`bss`, `bestanden.css`); Java `Bestanden` (zuiver,
`BestandenTest`) en `BestandenBridge`. Niet in de Play-versie (`PlayPolicy` `bestanden`); vraagt Toegang tot alle bestanden
(`MANAGE_EXTERNAL_STORAGE`, die de app al had; `bestandenToegang`).
- **Plekken** (`BestandenBridge.plekken`): "0" = de interne opslag, daarna een SD-kaart of USB-stick (uit
  `getExternalFilesDirs`, naam van Android). Elk pad uit de interface is relatief aan de plek en gaat door `Bestanden.binnen`
  (canoniek, ook na symbolische links: binnen de plek en nooit in de prullenbak); namen door `Bestanden.naam` (geen `/`, `..`,
  stuurtekens of de naam van de prullenbak). Een lijst geeft hooguit `MAX_LIJST` items; de interface toont ze in pagina's (`uiPagDeel`, sleutels `bs` en `bsp`).
  Een map lezen en Eigenschappen (een map tellen) gaan op een eigen draad (`bestandenLijstLos`/`bestandenInfoLos` →
  `onBestandenLijst`/`onBestandenInfo`, met `nr`; een achterhaalde vraag leest niets meer, `nieuwste`, per venster): een map met duizenden
  foto's liet de interface anders seconden stilstaan (prestaties, 24-12-2026). Laden… pas na `BS_LADEN_MS`; een app zonder die
  functies: meteen (`bestandenLijst`/`bestandenInfo`).
- **Openen** (`bestandenOpen`, `Bestanden.openMet`): PDF en foto's in `PdfViewActivity`, documenten in de Documentlezer
  (`DocLezerBridge.opGekozen`; de interface gaat met `jumpTo('doclezer')`, terug = dezelfde map), audio en video in
  `MediaKijkActivity`, de rest met een andere app. Het bestand gaat via `Bron.bestand` (bron "bestand", 30 minuten) en een
  `PdfProvider` b/-adres: geen kopie. In een losse app gaat een document naar een andere app (`BS_LEZER`).
- **Beheren**: nieuwe map, hernoemen (meteen), kopiëren, verplaatsen en verwijderen (`bestandenWerk`, eigen draad met
  `Doorwerken`, `Voortgang` soort `bestanden`, één tegelijk: `BEZIG`; antwoord `onBestanden`). Kopiëren schrijft eerst
  `.<naam>.part`; een bestaande naam wordt "naam (2)". Meer tegelijk: lang drukken kiest (hooguit `MAX_KEUZE`), dan de balk
  onderin; kopiëren/verplaatsen = klaarzetten (`bs.plak`) en in de doelmap Hier plakken. Delen en Naar de documentenkluis
  (`bestandenNaarKluis`, `Kluis.addStream`, map Documenten, herkomst `bestanden`; alleen met de kluis open: `klMetKluis`).
- **Prullenbak** per plek in de verborgen map `.Tools-prullenbak` (met `.nomedia` en `index.json`, format 1: id, naam, pad,
  tijd), dus verwijderen is hernoemen op dezelfde opslag. Niet in de lijst (`lijst`) en niet bereikbaar via een pad.
  Terugzetten zet het op zijn oude plek (de map erboven komt terug; bezet = "naam (2)"). `Care.daily` →
  `BestandenBridge.opruimen` haalt weg wat langer dan `dagen` ligt (een klok die terugging niets); leegmaken ruimt ook wat
  zonder regel in de map staat. Uit (instelling `prullenbak`) = na de vraag meteen voorgoed weg.
- **Instellingen**: `prullenbak` en `dagen` (alleen `Bestanden.DAGEN`) in het instellingenbestand `bestanden` (gaat mee in
  backups); sorteren, mappen bovenaan en verborgen bestanden in store `bestanden`. De prullenbak zelf staat op de opslag van
  de telefoon en gaat niet mee in een backup.
- **Pictogrammen per soort** (wens van Rene, 18-12-2026: "meer onderscheidend"): `BS_SOORT` (soort, pictogram, kleur,
  extensies) → `bsSoort`/`bsIcVul`: een gekleurd vlak (`data-c`: de kleurrollen van Check-in plus `--bs-amber/teal/pink` in
  `bestanden.css`, met een tint voor donker) en bij documenten de extensie eronder (`.bs-label`). Nieuwe soort = een regel in `BS_SOORT`.
- **Zoeken** (wens van Rene, 18-12-2026: "over alle mappen heen"): onder het zoekveld kies je Deze map (meteen filteren),
  Met mappen eronder (standaard, instelbaar: store `bestanden.bereik`, `#bss-bereik`) of Overal; op het begin zoekt
  `#bs-zoekalles` overal. Breder dan de map zoekt Java (`bestandenZoek` → `Bestanden.zoek`, zuiver: alle woorden via
  `ZoekWoorden`, niet in de prullenbak, niet door links, hooguit `MAX_ZOEK` treffers, `MAX_ZOEK_MAPPEN`, `ZOEK_MS`) op een eigen
  draad; antwoord `onBestandenZoek` met `nr` (een oudere telt niet; een nieuwe vraag of `bestandenZoekStop` stopt de vorige).
  Treffers gaan door dezelfde lijstweergave (`bsToonRijen`) als een map, met de map erbij (`bsZoekRij`, menu met Naar de map).
- **Foto's met vorige en volgende** (wens van Rene, 18-12-2026): een foto in een map opent via `bestandenOpenReeks` met de
  foto's van die map in de volgorde van de lijst. `BeeldReeks` (zuiver, in het geheugen, onraadbaar token, hooguit `MAX`
  reeksen en `GELDIG_MS`) houdt de bestanden (elk via `Bestanden.binnen`, alleen in die map); de viewer krijgt
  `EXTRA_REEKS` (alleen met een b/-adres van de app zelf) en toont pijlen links en rechts en vegen op een niet vergrote
  foto (`PdfView.setVeeg`, `Host.onSwipe`); elke stap een nieuw `Bron.bestand` (`BestandenBridge.reeksUri`). Een weggehaalde
  foto slaat hij over.
- **Ruimte vrijmaken** (keuze van Rene, 23-12-2026; scherm `s-bestandenruimte`, `90b-bestanden-ruimte.js`, prefix `bsr`; Java
  `BestandenRuimte`, zuiver, `BestandenRuimteTest`; brug `bestandenRuimte*`): één ronde langs alle opslag (met Stoppen, begrensd in
  tijd en aantal) geeft de tabbladen Groot (`MAX_GROOT`), Dubbel (zelfde grootte, dan begin en eind, dan de hele SHA-256), Oud
  (Downloads en de media van berichtenapps, `oudeMap`, leeftijd `MAANDEN`) en Tools (wat Tools zelf gebruikt, `onderdeel`, met een
  weg naar de tool, `bsrDelen`). Niet in `Android/data` en `Android/obb`, de prullenbak, de backup-map en `Versleuteld/Grote
  bestanden` (`mag`), niet door links. De ronde staat alleen in het geheugen van Java; de interface noemt een bestand met zijn
  nummer (`nr` van de ronde + `i`). Vóór het weghalen kijkt `bestand` of het nog precies zo staat (grootte en datum), en van
  dubbele bestanden blijft er altijd één (`dubbelWeg`; welke: `bsrHoud`, instelling `ruimteHoud`). Altijd eerst een vraag met
  aantal en grootte; naar de prullenbak als die aan staat (vanaf `SAMEN_VANAF` bestanden één regel, veld `samen`, die ook in één
  keer terug kan: `samenNaarPrul`/`samenTerug`), en het scherm zegt dat de ruimte pas na leegmaken vrijkomt. Instellingen
  `ruimteHoud`, `ruimteMin` en `ruimteMaanden` in store `bestanden`. Test: `tests/ui/bestanden-ruimte.test.js`.
- Namen van bestanden en mappen zijn gegevens: DOM met `textContent` en `translate="no"`. Logsoort `BESTANDEN` alleen
  aantallen en vaste woorden, nooit namen of paden.
- Tests: `tests/ui/bestanden.test.js`, `tests/ui/bestanden-zoeken.test.js`; Java: `BestandenTest`.
