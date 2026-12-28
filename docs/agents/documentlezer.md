# Documentlezer (alle gangbare bestanden openen)
<!-- modules: doclezer | paden:  -->

Wens van Rene (01-12-2026). Scherm `s-doclezer` (`84-documentlezer.js`, prefix `dl`; `DocLezerBridge`), Openen met via
`DocOpenActivity` (geëxporteerd, VIEW op `content://` met leesrecht van de afzender: Office, OpenDocument, RTF, tekst, CSV,
JSON, XML, HTML, e-mail, zip, epub, octet-stream; audio en video gaan zonder kopie naar `MediaKijkActivity`, niet
geëxporteerd). Niet in de Play-versie.
- **Lezen** (zuiver, `DocLezerTest`): `DocLezer.soort` herkent aan de inhoud (daarna de extensie) en `lees` geeft een
  `DocModel` (blokken: kop, p, li, tabel, beeld, pre, hr, sectie, meta, bestand, media; grenzen `MAX_*`, `afgekapt`).
  `DocOoxml` (docx/xlsx/pptx), `DocOdf`, `DocRtf`, `DocTekst` (tekst, Markdown, CSV, JSON, HTML), `DocMail` (eml, msg),
  `DocOud` met `DocCfb` (doc, xls, ppt). XML alleen via `DocXml.lees` (SAX zonder externe entiteiten, `EntityGuard`); zip via
  `DocXml.zip`/`item` met grenzen per stuk, samen en aantal (zipbommen). Macro's en formules worden niet uitgevoerd.
- **Word met opmaak** (wens van Rene, 14-12-2026: "ik zie niks van de opmaak"): `DocOoxml.docx` lost de stijlen op
  (`Stijlen`: docDefaults, standaardalinea, `basedOn` (hooguit 20 stappen), alinea- en tekenstijl, eigen opmaak; `Rp`/`Pp`)
  en het model krijgt `pagina` met `basis` (gewone tekstgrootte, pt), `breedte` (tekstbreedte van de pagina) en `letter`.
  Per stukje tekst alleen wat afwijkt (`DocModel.Letter`: grootte, kleur, markering, hoog/laag, serif/mono), per alinea
  `DocModel.Vorm` (uitlijning, inspringen, ruimte ervoor/erna, achtergrond), lege alinea's als `wit` (hooguit twee), plaatjes
  met hun breedte (`w`) en tabelcellen met hun kleur (`bg`). Van `mc:AlternateContent` alleen de eerste keuze (anders staan
  tekstvakken dubbel). Kleuren zijn altijd 6 hexcijfers (`DocModel.hex`) en de interface controleert alles nog eens
  (`dlKleur`, `dlGetal`); groottes in em ten opzichte van `basis`. De interface toont het als witte pagina (`.dl-pagina`, ook
  in donker). De knop Openen (`#dl-elders`) is er alleen voor pdf, beeld, epub en media (Java weigert de rest).
- **Geheugen**: het bestand staat alleen in een stapel in het geheugen (`STAPEL`, hooguit `MAX_STAPEL`): een bestand uit een
  zip of een bijlage komt erbovenop, Terug (`dlTerug`, ook de terugknop) haalt het eraf; weg bij Sluiten of als de app stopt.
  Alleen de bovenste twee niveaus houden hun JSON (`erop`; de grens `MAX_SAMEN` telt bestanden én JSON); uit beeld of bij
  geheugennood (`onTrimMemory`) gaat de JSON weg (`minderGeheugen`, `docLezer()` maakt hem opnieuw), bij `TRIM_MEMORY_COMPLETE`
  (tot Android 13) de hele stapel.
  **Weg na afsluiten** (wens van Rene, 14-12-2026): verlaat Rene de Documentlezer (`dlEnter`; niet naar Melden, en niet
  naar de e-reader als de lezer er zelf een e-boek heen stuurde: `dl.blijf`, `DL_ER`), dan `docLezerSluit`; start de app
  opnieuw (`onCreate` zonder bewaarde toestand, niet voor Openen met) of gaat het venster echt dicht (`onDestroy` met
  `isFinishing`), dan `DocLezerBridge.naAfsluiten` (niet voor een losse app van een andere tool). Tenzij Open houden (tegel in
  ⋯, `docLezerHouden`, `houden` in de JSON; alleen in het geheugen, uit bij een nieuw bestand of Sluiten).
  **Volledig scherm** (`dlVol`, `body.dl-vol`): alleen het document met een knop ✕ (`#dl-volweg`), de balken van Android weg
  via `ereaderWindow` (`{"full":true}`, terug met `{}`); terug (`dlVolTerug` in `goBack`), verlaten of een leeg document gaat
  eruit. Knop `#dl-volknop` in de kop; tegel Meteen volledig scherm (store `dlVolMeteen`) opent elk nieuw document zo.
  **Leestools** (wens van Rene, 15-12-2026: ook op volledig scherm zoomen en zoeken): zoomen = CSS `zoom` op `#dl-doc`
  (`dlZoomZet`, `dlZoomStap`, stappen `DL_ZOOM`, 50–300%, store `dlZoom`, geldt ook voor het volgende document), met de knoppen,
  Tekst groter/kleiner in ⋯ of twee vingers (alleen op het document). Op volledig scherm de balk `#dl-volbalk` onderin (kleiner,
  percentage = terug naar 100%, groter, zoeken, voorlezen, naar boven), het lijntje `#dl-voortgang` (`dlVoortgang`) en de
  zoekbalk vast bovenin; terug sluit eerst de zoekbalk; een tik op het document (`dl-rust`) verbergt of toont de knoppen.
  **Openen lukt niet** (wens van Rene, 15-12-2026: geen korte pop-up): `dlFout` toont een melding om weg te klikken; bij
  een nieuw bestand (Openen met, zelf kiezen) gaat de lezer daarna dicht (`dlSluit` en `goBack`), bij een item uit een zip of
  bijlage (`dl.item`) blijft de zip open. Lukt openen via Openen met niet (`DocOpenActivity`, `DocLezerBridge.foutUit`), dan opent Tools niet: de melding staat
  (om weg te klikken) boven de app waar Rene was, en daarna is hij weer in die app (wens van Rene, 15-12-2026).
  **Openen met = alleen de lezer** (wens van Rene, 19-12-2026: niet eerst de rest van de app of Wat is er nieuw):
  `DocOpenActivity` start de Documentlezer als losse app (`Solo.lezer`, extra `extern`; `MainActivity.soloExtern`), ook als
  Rene die losse app niet aanzette (SoloActivity is niet geëxporteerd, dus alleen Tools zelf kan dit). De stapel bevat dan
  alleen het document van de andere app; een volgend document in hetzelfde venster (`onNewIntent` → `openTool('doclezer')`).
  Een e-boek gaat vanuit een losse app via `docLezerNaarEreader` naar Tools zelf (`openTool('ereader:<id>')`). Test:
  `tests/ui/documentlezer-openen-met.test.js`.
  Alleen audio/video uit een zip of bijlage staat kort in `cache/doclezer`; PDF's en foto's gaan via `pdf-view/` naar de eigen
  viewer, e-boeken met `Ereader.add(…, bytes, …)` naar de e-reader.
- **Tonen**: `DocModel.json` (eigen escaping) → de interface bouwt alles met de DOM: tekst met `textContent`, plaatjes alleen
  als `data:image/…` (Java verkleint tot 1600 px; niets van internet), links alleen http(s) via `Android.openUrl`. Zoeken
  markeert in de tekst (`dlZoek`, hooguit `DL_MAX_HITS`).
- **Acties**: Voorlezen (`spText` met de platte tekst), Opslaan (de knop; het bestand zelf in de kluis, `Kluis.addStream`, herkomst `lezer`),
  Omzetten naar PDF (`DocPdf`, A4 met opmaak, onder Gemaakt en dan vanzelf de kluis in via `kcNaMaken`). Alleen op Renes tik.
- **Nieuw formaat** = herkenning in `DocLezer.soort`, een lezer die een `DocModel` vult, een naam in `DL_SOORT`, het MIME-type
  in het manifest en `tests/manifest/lijst.json`, en een voorbeeld in `DocLezerTest`. Logsoort `LEZER` alleen met het soort
  bestand, nooit namen of inhoud. Tests: `DocLezerTest`, `tests/ui/documentlezer.test.js`.
