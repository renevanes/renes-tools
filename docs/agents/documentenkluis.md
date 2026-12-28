# Documentenkluis
<!-- modules: documenten kluis pdf | paden:  -->

## Documentenkluis: centrale opslag, versies en vergelijken
De Documentenkluis (`Kluis`, scherm `s-kluis`) is de centrale opslag van de PDF-tools (wens van Rene). Alles blijft op de
telefoon en versleuteld; de sleutel zit in de Android Keystore.
- **Vanzelf in de kluis** (`web/src/script/49b-kluis-centraal.js`, Java `kluisStore`): wat de PDF-tools maken (plaatjes naar PDF,
  splitsen, tekst naar PDF, bewerken, Formulieren, ID-kopie) gaat na het maken versleuteld de kluis in; het leesbare bestand in
  `pdf-out` (Gemaakt) gaat daarna weg. Op slot: eerst ontgrendelen (`kluisUnlock`); geweigerd of mislukt = het bestand blijft
  onder Gemaakt met "Naar de documentenkluis". Uit te zetten op PDF → Gemaakt (`store` `pdfKluisVanzelf`). Een nieuw
  PDF-resultaat = `kcNaMaken([{name, title, category, source, link}])` aanroepen; daarna bekijken, delen en opslaan via
  `kcOpen`/`kcShare`/`kcSave` (die weten of het bestand al in de kluis staat). De Play-versie heeft geen kluis.
- **Verkenner** (`49-documenten-ordenen.js`, test `documents.test.js`): een map is de `category` van een document in de
  versleutelde index (geen eigen opslag); een map in een map is een schuine streep in die naam (`Wonen/Hypotheek`, `klPad`).
  Het scherm toont het pad (`#kl-pad`) en de mappen van die plek als rijen (`#kl-mappen`: op het bovenste niveau ook
  Favorieten, Verloopt binnenkort en Facturen), daaronder de documenten die precies daar staan; zoeken kijkt ook in de
  mappen eronder. Waar je bent (`klMap`) staat alleen in het geheugen en is weg zodra de kluis op slot gaat; terug gaat
  eerst een map omhoog (`klKaartTerug`). De ster, "Verplaatsen naar map…" en "Map hernoemen" (neemt alles eronder mee)
  gaan via `kluisOrganize`. Toevoegen vanuit een map zet het nieuwe document in die map (`klNieuwInMap`).
  Namen van mappen en documenten zijn gegevens: `esc()`/`textContent` en `translate="no"`.
- **Facturen in de kluis** (issue #32; `FacturenKluis`, `FacturenKluisTest`): elke factuur die de app zelf bewaart, staat
  versleuteld in de kluis, map `Facturen/<leverancier>` (`FacturenKluis.map`), met herkomst `factuur`, `link: {kind:"factuur",
  ref:<sha>, leverancier, datum}` en props (soort, partij, datum, bedrag; geen nummers). Het dossier (`facturen/dossier.bin`, versleuteld)
  blijft de bron voor de factuurgegevens; zijn plek `plekken.app` is `{kluis:<id>, t}` (oud: `{pad, t}`, een leesbaar bestand in
  `facturen/pdf/`). Opslaan en omzetten kan op de achtergrond zonder dat de kluis open is (`Kluis.addFactuur`/`setFactuur`,
  alleen voor facturen); bekijken en delen gaat altijd via het slotscherm van de kluis (`faOpenKluis`, `bronVanKluis`). Java
  leest een factuur alleen via `FacturenKluis.open` (een tijdelijke kopie in `cache/facturen-werk/`, weg na gebruik met
  try-with-resources, de rest bij opstarten en in `FacturenJob`), altijd de versie zoals hij binnenkwam (`origineel`: bewerkte Rene
  hem in de kluis, dan de oudste); slotvolgorde altijd `Facturen.LOCK` en dan de kluis. Oude bestanden zet
  `FacturenKluis.omzetten` vanzelf om (na de controle van het controlegetal pas het oude bestand weg; vanuit `facturenState` en
  `FacturenJob`). Lukt de kluis niet of is er geen kluis (Play-versie), dan blijft het een oud bestand. Een factuur weghalen in
  de kluis haalt hem in het dossier uit de app (`kluisWeg`); een leverancier verwijderen of het dossier leegmaken haalt alleen
  weg wat nog in de map Facturen staat (`inFacturen`). De verkenner toont alleen oude bestanden nog als aparte map
  ("Facturen, nog niet in de kluis"); de rest staat in de gewone map Facturen. Niet als Facturen op slot staat
  (`tsVerborgen('facturen')`). Het dossier zelf staat ook versleuteld (`facturen/dossier.bin`, `FacturenDossier.PAD`, met
  `Kluis.writeEncrypted`; een oud `dossier.json` zet het eerste lezen eenmalig om; een kopie in het geheugen zolang het bestand
  niet verandert). In "Alle appgegevens" gaat het ontsleuteld in het archief (`AppData.FACTUREN_DOSSIER`, soort `fdossier`) en
  bij terugzetten opnieuw versleuteld; niet in de leesbare Toolgegevens. Test: `FacturenDossierOpslagTest`.
- **Documentkaart en eigenschappen**: tik op een document opent de kaart (`#kl-edit`, in plaats van de lijst; `klKaart`, terug gaat
  eerst naar de lijst) met Bekijken, Delen, Meer (`klDocSheet`) en de eigenschappen. Die staan als `props` in de versleutelde
  index: `{soort, partij, datum, verloopt, bedrag, labels}` (`KluisIndex.props`: alleen deze velden, datums JJJJ-MM-DD, bedrag met
  een punt; `KluisIndexTest`), bewaard via `kluisOrganize` en mee in backups (`KluisIndex.clean`). "Verloopt binnenkort" =
  binnen `KL_BINNENKORT` dagen of verlopen. Nieuwe eigenschap = `KluisIndex.props`, de kaart, `klRij`/`klZoekTekst`, de testbrug en de tests.
- **Weg van het kluisscherm = op slot** (bestaand gedrag). Een actie vanuit het kluismenu naar een ander scherm (bewerken,
  vergelijken) start dus éérst de opdracht in Java (die controleert de kluis meteen) en gaat daarna pas naar het andere scherm.
- **Bekijken in de eigen viewer**: `kluisOpen(id, versie)` ontsleutelt naar `cache/kluis-open` (leeg bij op slot gaan) en opent
  `PdfViewActivity` met `PdfProvider`-pad `k/<naam>` (alleen zolang de kluis open is; geen kopie in `pdf-view`).
  `EXTRA_KLUIS` telt alleen als de app de viewer zelf opende (`TOKEN`); "Tekst of handtekening toevoegen" geeft het id door,
  zodat bewaren een nieuwe versie wordt. Andere bestanden (foto's) openen met een andere app via `KluisProvider`.
- **Versies** (`Kluis.addVersion`, `restoreVersion`, `blobFile`): een indexregel heeft `versions` (oudste eerst; elk een eigen
  versleuteld bestand `<blob>.bin`, hooguit `MAX_VERSIONS`), `vnote` (wat de huidige versie is), `source` en `link`. Zuiver deel
  in `KluisIndex` (`meta`, `clean`, `blobs`; `KluisIndexTest`). "Alle appgegevens" neemt elke versie mee als gewoon kluisbestand
  (`AppBackup.exportKluis`/`exportKluisBlob`) en `cleanKluisIndex`/`mergeKluis` houden versies alleen als hun bestand er is.
  "Alles back-uppen" (map Kluis/) bevat alleen de huidige versie. Verwijderen wist ook de versies.
- **Koppeling met Stamgegevens**: een ID-kopie gemaakt vanaf het documentkaartje van een identiteitsdocument krijgt
  `link: {kind:"id", ref:<record-id>, soort, ontvanger, doel, datum}` (nooit nummers; `KluisIndex.meta` laat alleen deze velden
  toe). Het kaartje toont de kopieën via `kluisLinked`. De kaartfoto's gaan van `masterIdCopySource` (Stamgegevens, met
  Activiteiten-regel "Kaartfoto bekeken" door ID-kopie) alleen via het geheugen van `MainActivity` (`idMasterTake`, een
  minuut) naar `IdCopy.addImages` (`idCopyTakeMaster`); nooit door de interface. Voorgestelde vlakken: `ID_VOORSTEL` in
  `67-id-kopie.js` (ruim genomen; de pagina blijft "niet gecontroleerd" tot Rene het aanvinkt).

- **Brief scannen** (`web/src/script/49c-brief-scannen.js`, `KluisScan`; kaart `#kl-scan` in plaats van de lijst, camera
  `#kl-cam` in `TS_LAGEN`): foto's met de camera in de interface (`kluisScanCamera`, zoals Betalen; `camFoto` is gedeeld),
  hoeken zoeken (`ksHoekenUit`: Otsu, grootste lichte vlak, omhullende, vier hoeken; met de hand bij te stellen, ook met
  de pijltjes), rechttrekken (`ksRecht`, projectie) en scanfilter (`ksFilter`: achtergrond wit, 'scan' grijs of 'kleur').
  De pagina's (JPEG) gaan één voor één naar het geheugen van Java (`kluisScanPagina`) en worden één PDF
  (`KluisScan.pdf`: bijna-A4 op A4 zonder marge, anders 150 dpi) die met `Kluis.addStream` versleuteld de kluis in gaat
  (herkomst `scan`, de map waar Rene stond); nooit een bestand op schijf, in de galerij of onder Gemaakt. Op slot (ook
  vanzelf), weg van het kluisscherm of annuleren = alles weg (`ksWis`, en `Kluis.close` wist `KluisScan`); dat geldt ook
  tijdens het bewaren (weg van de kluis = op slot, zoals overal in de kluis). Java neemt de pagina's bij `kluisScanBewaar` meteen over
  (hooguit `MAX_PAGINAS` en `MAX_TOTAAL` bytes samen); zolang het bewaart, negeert de interface annuleren en schuiven. De knop verschijnt pas met een app die
  `kluisScanCamera` kent. Tests: `KluisScanTest`, `tests/ui/brief-scannen.test.js`.
- **Map hernoemen** gaat in één keer (`kluisMapHernoem` → `KluisIndex.mapHernoem`, één keer de index schrijven); een
  oudere app zonder die brugfunctie doet het nog per document.
- **Zoeken in de tekst** (`KluisTekst`, `kluisZoek`/`kluisTekstBijwerken`): per document staat de tekst (uit de PDF, anders de lokale
  tekstherkenning; hooguit `MAX_BLZ` pagina's) in `kluis/<id>.tekst`, versleuteld met de kluissleutel. Lezen en zoeken alleen met de
  kluis open; het werkbestand staat kort in `cache/kluis-tekst` en gaat direct weg. De tekst is af te leiden: niet in backups, na
  terugzetten of een nieuwe versie vanzelf opnieuw. Vangnet: `kluis/tekst.bezig` noemt het document dat gelezen wordt; stopte de app
  daar, dan telt dat als een mislukte poging (na `MAX_POGINGEN` blijvend zonder tekst). Stukjes tekst altijd met `esc`/`textContent`; niets ervan in het logboek.
  Tests: `KluisTekstTest`, `tests/ui/kluis-zoeken.test.js`.
- **Vergelijken** (scherm `s-pdfcmp`, `77-vergelijken.js`, `PdfCompare`): A en B uit een bestand, de kluis (ook een oudere
  versie) of Gemaakt, in `cache/pdf-compare/<uuid>` en weg bij het verlaten van het scherm (`cmpClear`) of bij opstarten
  (`cleanStale`). Tekst: uit de PDF (Android 15+) of anders de lokale tekstherkenning (`RijbewijsOcr.pageText`), dan per regel
  en per woord een Myers-diff (begrensd in tijd en geheugen). Beeld: per pagina pixels vergelijken met één pixel speling
  (rood alleen in A, groen alleen in B). Tekst uit een document altijd als tekst tonen (`textContent`), nooit als HTML.
  Tests: `PdfCompareTest`, `tests/ui/vergelijken.test.js`, `kluis-centraal.test.js`, `id-kopie-stamgegevens.test.js`.
