# Interface-patronen
<!-- modules:  | paden: web/src/schermen/* web/src/*.css web/src/script/02-*.js kern/web/* -->

- **Interface**: gebruik de kleurrollen uit `stijl.css` (nooit vaste kleuren als `#fff` op `--primary`: in donker is
  `--primary` licht). Elk scherm heeft `<div class="hdr">` met terugknop en `<h1>`; detailschermen `class="hdr sm"`.
  Bouw met de gedeelde onderdelen hieronder.

## De gedeelde onderdelen
Gedeelde onderdelen (werking in `kern/web/werking.css` met kleuren uit `kern/web/rollen.css`, de look van Tools in `web/src/ontwerp.css`; hulpjes in `kern/web/script/patronen.js`), bewaakt door
`tests/ui/ui-patronen.test.js`. Gebruik ze in plaats van iets nieuws, zodat de app overal hetzelfde werkt.
- **Terugknop**: altijd de SVG-chevron
  `<button class="back" onclick="goBack()" aria-label="Terug"><svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M15 18l-6-6 6-6"/></svg></button>`
  (geen `ui-icon`-pijl of "‹"). Een scherm dat je vanuit een ander scherm opent (een item, een instellingenscherm) heeft
  `class="hdr sm"`; zet het ook in de lijst `DETAIL` van de test. Nieuw scherm = ook in `BACK` (02-kern.js).
  Zit je dieper dan één stap, dan staat naast de pijl ook Start (raster, zoals het tabblad Start). Die gaat meteen naar
  het startscherm van Tools. In een losse app heet de knop Hoofdscherm en gaat die naar het eerste scherm van die app.
  `navPlaats` zet hem in elke kop; een nieuw scherm krijgt hem vanzelf zodra het in `BACK` staat. Hij ontbreekt als één
  stap terug al het begin is (het startscherm, een tabblad, of het eerste scherm van een losse app). De Telefoon-skin
  gebruikt dezelfde pijl; Apps kiezen vanuit Look aanpassen heeft daar ook Hoofdscherm.
- **Hoe werkt dit?**: uitleg van meer dan twee regels gaat ingeklapt:
  `<details class="help"><summary data-icon="info">Hoe werkt dit?</summary><div class="help-body"><p>…</p></div></details>`
  (in een kaart `class="help in"`; een eigen kop mag, bijv. "Waarvoor is dit?"). Vanuit JavaScript: `uiHelp(t('…'), html, inKaart)`.
  Eén regel uitleg blijft zichtbaar als `<p class="hint">`. **Niet verbergen** wat nodig is voor een veilige keuze
  (privacy, toestemmingen, wat er de telefoon verlaat, wat niet ongedaan kan): kort en zichtbaar houden, de details mogen in de help.
  De summary krijgt vanzelf `aria-expanded`; met `uiHtml(el, html)` blijven uitgeklapte blokken met een sleutel
  (`uiHelp(…, …, …, 'sleutel')`, `data-k`) open als een lijst opnieuw getekend wordt.
- **Overzicht met rijen** (hub): statuskaart, één hoofdknop en rijen naar eigen schermen, met `.card.stlist` en
  `<button class="strow"><span class="stic">icoon</span><span class="sttxt"><b>Titel</b><small id="…">stand</small></span><span class="ui-icon stchev" data-icon="chevron-right"></span></button>`
  zoals Instellingen, Lokale AI en Gebruik → Ontgrendelen. De `<small>` laat kort de stand zien (bij iets wat met
  beveiliging of privacy te maken heeft altijd, en niet afgekapt).
- **Overzicht met tegels**: een tool met een paar gelijkwaardige taken (zoals PDF: afschermen, invullen, openen, tekst
  als PDF) toont die als `.tiles` met `<button class="tile">` (pictogram in `.ic`, `<b>` taak, `<small>` één regel uitleg),
  zonder één gevulde hoofdknop; elke tegel opent een eigen taakscherm (hdr sm, in `DETAIL` van de test).
- **Instellingen van een tool**: schuifjes rechts in de kop, naar een eigen scherm `<tool>set` (hdr sm, `BACK` terug naar de tool):
  `<button class="icon-btn hset" id="…" data-to="carset" aria-label="Instellingen van Mijn auto"></button>`
  (pictogram en klik vult `uiPatterns()` in; geen eigen onclick of inhoud). Zo bij Gebruik, Apparaten en Mijn auto. Ontbreekt er iets waardoor de tool niet
  werkt (een toestemming), laat dan op de tool zelf een korte balk zien die naar de instellingen gaat.
- **Licht en donker in een tool** (media en lezen: Nieuws, Podcasts, Radio): `<button class="icon-btn hthema" id="…" aria-label="Licht en donker"></button>`
  in de kop (pictogram, naam en klik vult `thKnoppen()` in `kern/web/script/thema.js`; geen eigen onclick). Het menu (`thMenu`): bij een
  automatisch thema tijdelijk donker of licht tot de volgende wissel (`themeTmp`, ook naar Java via `thNative` → `Thema.dark`),
  weer automatisch, en Instellingen voor weergave. Op een vast donker scherm (de grote speler) als keuze in het menu ⋯.
- **Voortgang bij bestanden toevoegen**: leest of verwerkt de app een gekozen bestand (boek, document, factuur,
  afschriften, foto's), gebruik dan `Voortgang` (kern) in Java: `try (Voortgang v = Voortgang.van(a, "soort", aantal)) { … v.open(c, uri) … v.stap("verwerken", 0, 0) … }`.
  De interface toont dan vanzelf de balk onderin (`uiVoortgang` in `kern/web/script/patronen.js`; nieuwe soort = een kop in `UI_VG_WAT` in `02-patronen-tools.js`).
  Alleen stappen en aantallen, nooit namen. Test: `tests/ui/voortgang.test.js`, `VoortgangTest`.
  Duurt een stap hooguit een bekende tijd (herkennen met een tijdslimiet): `v.tijd("herkennen", ms)`, de balk loopt dan met de klok mee.
- **Bestand kiezen**: vraagt een tool om een bestand (PDF, foto, boek, document), laat Rene dan eerst kiezen waar het
  vandaan komt: `bronKies({ titel, soort, bestand: () => Android.…Pick() })` (`02-bron.js`): de documentenkluis, Gemaakt,
  het facturendossier of "Bestand op de telefoon" (geen andere plek = meteen de kiezer van Android). Een bestand uit de app
  zet Java klaar voor één kiezer van dat venster (`bronVolgende(json, kiezer)`, `Bron.java`) en precies die kiezer krijgt dan
  een content-uri (`PdfProvider` b/, onraadbaar token, 2 minuten; een kluisdocument wordt pas bij het openen helemaal ontsleuteld
  en het pad meteen gewist, nooit leesbaar op schijf) in plaats van de kiezer van Android (`MainActivity.startActivityForResult`), dus de
  tool verwerkt het als elk gekozen bestand. Nieuwe kiezer = een naam in `kiezer` van het brugdeel (`BrugDeel.kiezer`) en `kiezer` in `bronKies`
  (ook bij Stamgegevens: kaartfoto's en ID-bewijs uit een document, `cmBron`; en de handtekening. Niet bij Bankzaken of back-ups). Iets eigens voor de kluis
  (een nieuwe versie bewerken, bekijken in de viewer van de kluis): `eigen: { kluis: doc => … }`. Test: `tests/ui/bron.test.js`, `BronTest`.
- **Wachten: altijd zichtbaar waarom.** Moet Rene langer dan een tel wachten, dan ziet hij wat er gebeurt, niet alleen een
  melding of een stilstaande tekst. Kies (in `kern/web/script/patronen.js`, test `tests/ui/wachten.test.js`):
  een statusregel die al zegt waarop je wacht → `uiWachtTekst(el, t('Zoeken…'))` (lopende balk eronder, gaat vanzelf weg zodra
  de tekst iets anders wordt) of de klasse `wacht` op een plaatshouder die bij het antwoord vervangen wordt
  (`'<p class="note wacht">Laden…</p>'`); geen eigen plek → `uiBezig(t('Bezig met openen…'), 'onArchive')` (de balk onderin,
  weg zodra die terugroepfunctie komt); een brugfunctie die de interface vasthoudt (exporteren) →
  `uiBezigNu(t('…'), () => Android.…()).then(r => …)`; een venster met eigen voortgang → `uiWacht(el, tekst, deel)` (zoals
  de handtekening uit een foto). Lang rekenen in JavaScript in stukjes doen (`await`), anders staat alles stil.
  **Vanzelf** (wens van Rene, 17-12-2026: "overal waar je moet wachten een laadanimatie"; `uiWachtAuto`, gestart in
  `29-start.js`): een element waarvan de hele tekst een wachtregel is (`UI_WACHT_WOORD`: "Laden…", "Bezig met …", "Zoeken…",
  ook Engels; eindigt op "…") krijgt vanzelf de klasse `wacht` (`data-wachtauto`) en verliest hem als de tekst verandert;
  een uitgeschakelde `button` met een tekst uit de strengere lijst `UI_WACHT_KNOP` (geen "Opslaan…"/"Exporteren…": die
  openen iets) krijgt een draaiend rondje (`button.wacht::before`). Nooit gegevens (`translate="no"`), invoervelden of
  andere klikbare elementen. Een nieuwe wachtregel hoeft dus niets te doen; past de tekst niet in de lijst, gebruik dan
  `uiWachtTekst`. **Opstarten**: `MainActivity.laadRondjeStraks` toont na `LAAD_RONDJE_MS` een ProgressBar boven de WebView
  (een losse app onder zijn pictogram) tot `showUi`. Test: `tests/ui/wachten.test.js`.
- **Handtekening**: er is één handtekening voor de hele app (Stamgegevens, PDF, Formulieren). Gebruik altijd
 `web/src/script/02-handtekening.js`: `sigTeken({plaatsen, bewaard})` (het gedeelde tekenvenster), `sigLoad`/`sigHuidig`,
 `sigSave`, `sigVraagWeg`, `sigPaint`/`sigPreview`/`sigCanvas` en `sigWatch`; uit een foto of bestand: `sigFoto` (Java
 `pdfSignaturePick` → `PdfSignatureImage`, alleen in het geheugen; `sigLijnen` maakt er lijnen van); nooit een eigen tekenvlak of rechtstreeks
 `Android.pdfSignature*` (dat laatste bewaakt `tests/ui/handtekening.test.js`). Opslag: `PdfSignature` (versleuteld, gaat
 mee in Alle appgegevens).
- **Bekijken: één viewer voor de hele app.** PDF's en afbeeldingen (JPEG, PNG, WebP, GIF, HEIC; herkend aan de inhoud,
  `PdfDoc.soort`) openen in de eigen viewer (`PdfViewActivity`, met `PdfDoc`; via `PdfProvider`, geen kopie buiten de app).
  Een kluisdocument via `kluisOpen` (Java kiest aan de inhoud), een bestand onder Gemaakt via `pdfOpen`. Alleen wat de viewer niet
  kan tonen (bijv. Word) gaat naar een andere app. Nieuwe plek die een document toont = deze viewer, geen eigen weergave.
- **Documentpagina's: dezelfde vaste set** (wens van Rene, 17-12-2026: "zoomen, zoeken en andere functies in de hele app"):
  een pagina die in de interface staat (de PDF-bewerker `#pdf-edit-paper`, het voorbeeld van Formulieren `#pff-papier`,
  Vergelijken `#cmp-img`, Bonnetjes) krijgt `docZoom(el, {id, …})` (`kern/web/script/beeldzoom.js`): een kader (`<id>-kader`) met de balk
  − / 1× / + eronder, knijpen, vergroot schuiven, dubbeltikken (2,5× of terug; `dubbel` om dat even niet te doen), tot 4×; staat el op `hidden`, dan zijn kader
  en balk weg. Een nieuwe pagina: `bz.herzien()` (na `load` van het beeld). Een gastheer die één vinger zelf gebruikt (de
  bewerker sleept toevoegingen) zet `eenVinger: false` en roept `bz.schuif(e)` aan als de vinger niets raakt. Alleen bekijken
  = de viewer van de app (`PdfViewActivity`): knijpen, dubbeltikken, naar pagina en zoeken. Zoeken werkt daar ook in een scan,
  een foto en op Android ouder dan 15: een pagina zonder eigen tekst (`PdfDoc.heeftTekst`) leest de tekstherkenning op de
  telefoon (`PdfDoc.woorden`, één keer per pagina, alleen in het geheugen) en `PdfZoek` (zuiver, `PdfZoekTest`) zoekt erin
  zonder hoofdletters, accenten en leestekens; Tekst kopiëren doet hetzelfde. Test: `tests/ui/document-zoom.test.js`.
- **Foto's: één vaste set om te vergroten en te bewerken** (wens van Rene, 27-11-2026): `beeldZoom(kijk, {…})` in
  `kern/web/script/beeldzoom.js` (opmaak `.bz-kijk`/`.bz-balk` in `kern/web/werking.css`): de balk − / 1× / + (met eigen knoppen
  erbij, zoals Bewerken), knijpen met twee vingers en, vergroot, schuiven. De gastheer houdt één vinger zelf
  (`eenVinger: false` en `bz.schuif(e)`) als hij ermee tekent of sleept; `gebaar` breekt dat af zodra een tweede vinger
  knijpt. Nu bij Foto bewerken (de bewerker, voor en na, en de tool) en het voorbeeld van ID-kopie afschermen. Een nieuwe
  plek die een foto toont gebruikt dit onderdeel, geen eigen zoomknoppen of schuif. Test: `tests/ui/foto-bewerken.test.js`,
  `tests/ui/id-kopie.test.js`.
- **Tabbladen** (wens van Rene, 08-12-2026: geen lange lijsten): een scherm met een paar losse onderwerpen deelt die op in
  tabbladen: `<div class="pctabs" role="tablist" data-uitab>` met `<button role="tab" data-tab="x" aria-controls="paneel">` en
  panelen `role="tabpanel"` (alleen het eerste zonder `hidden`; `two` = twee kolommen). `uiTab(lijst, tab, doorRene)` en
  `uiTabNu(lijst)` in `kern/web/script/patronen.js`; tikken en de pijltjestoetsen gaan vanzelf, `uiOpenTo` kiest het tabblad van een
  instelling. Van buiten het scherm begint het op het eerste tabblad (in de `show`-haak van `02-kern.js`); naar een bepaald
  tabblad met een eigen hulpje (`bkSetNaar`). Zo bij Versie en updates (`#i-tabs`), Automatisch en versleutelen (`#bk-tabs`),
  Instellingen van Nieuws (`#nws-tabs`) en een ontvanger van Aanleveren (`#fo-tabs`); andere tabbladen (Facturen, Radio, Podcasts,
  Bankzaken, …) hebben (nog) een eigen versie. Een lijst stappen om na te lopen (Zelf nakijken) zijn ingeklapte `details.card.setup` met de stand in de kop.
- **Geen lange pagina's** (wens van Rene, 18-12-2026, nadrukkelijk voor alles, ook nieuwe tools: "geen lange pagina's of
  lange lijsten die scrollen vereisen"; ook 100 rijen met Meer tonen was te lang). Elk scherm past op ongeveer één
  schermhoogte; controleer dat bij elke nieuwe functie vóór publiceren. `tests/ui/geen-lange-schermen.test.js` loopt elk
  scherm met de testbrug langs en faalt boven anderhalve schermhoogte (390×844) en op "Meer tonen" in de interface; een
  uitzondering staat daar in `UIT` met de hoogte en de reden en mag niet groeien. Wat te doen:
  - **Lijst met gegevens die kan groeien** (bestanden, documenten, notities, berichten, afspraken, runs …): pagina's met
    `uiPagDeel(k, lijst, teken)` (geeft `{rijen, van, html}`; `van` = de plek van de eerste rij in de hele lijst) of, als Java
    pagineert, `uiPagTot(k, totaal, teken)`; de balk ‹ 1 2 … 9 › met "16–30 van 340" via `uiPagZet(el, html)` onder de lijst.
    `teken` tekent de lijst opnieuw; de balk zet de focus en schuift naar boven. Een ander filter of andere zoekvraag:
    `uiPagNul(k)`; van buiten het scherm opnieuw op pagina 1: de sleutel in `UI_PAG_SCHERM` (terug uit Melden, of uit een
    scherm in `UI_PAG_HOUD` zoals een item dat niet via `BACK` onder de lijst hangt, houdt de pagina). Zet de balk in een
    eigen element (`uiPagZet('#x-pag', …)`) als de knoppen van de lijst rijen zijn (`.clist`). Rijen per pagina kiest Rene
    (Instellingen → Weergave, store `lijstPagina`: 10/15/20/25, standaard 15; `uiPagGrootte()`). Nooit Meer tonen.
    In een venster van Java (de wachtwoordmanager, de lijst van KeePass en Bitwarden) hetzelfde met `LijstPagina`
    (`grootte` leest dezelfde keuze uit `webstore`, `deel`, `balk`; bij een `ListView` de balk als footer). De test
    faalt ook op "Meer tonen"/"Show more" in Java.
  - **Lijst van tools of keuzes** (vast, tientallen rijen): ingeklapte groepen met een telling in de kop (`details.tg-groep`;
    `uiToolGroepen(box, tools, rij, aan)`: één groep tegelijk open via `name`), of tabbladen. Zoeken of filteren toont
    alles plat (met pagina's). Zo Tijdzone (`RG_TZ_DELEN`), Extra ontgrendelen, Losse apps en Opdracht geven (`aizRender`).
  - **Blok dat dicht kan** (een groep bij Startscherm aanpassen): `data-inklap` met `hidden` en een knop met
    `aria-controls`/`aria-expanded`; `uiOpenTo` en de tests (`_traag.js`) klappen het vanzelf open.
  - **Lang scherm**: tabbladen (`data-kaarttabs`, hieronder), stappen of eigen schermen. Het startscherm toont de groepen
    als tabbladen (`#home-gtabs`, `homeTab`, store `homeTab`; slepen gaat binnen de groep die open is).
  Test ook: `tests/ui/lange-lijsten.test.js`.
- **Lange schermen in tabbladen** (`uiKaartTabs` in `kern/web/script/patronen.js`): een instellingenscherm met veel kaarten krijgt
  `<main data-kaarttabs>` (of een ander blok met dat attribuut); een kind met `data-tab="Naam"` begint een tabblad, wat erna
  komt hoort erbij tot het volgende; wat ervóór staat (een stand, een voorbeeld) blijft boven de tabbladen, `data-tabvast`
  (Bewaren, Hoe werkt dit?) onder alle tabbladen. 2 tot 4 tabbladen met korte namen (in `en.json`). De tabbladen komen er pas
  bij het eerste openen (`uiKaartTabsBegin` in `show`); de id's van de kaarten blijven, de code die ze vult merkt niets. Is
  alles in een tabblad verborgen (`hidden` of `.play-weg`: een kaart die deze telefoon of de Play-versie niet kan; een kop die het tabblad begint telt niet mee), dan verdwijnt het tabblad; blijft er één over, dan ook de balk. Eén blok per scherm (de id's
  zijn `s-<scherm>-kt-…`). Opent code het scherm en wil hij een kaart op een ander tabblad laten zien, roep dan `uiOpenTo` aan
  (zoals `slpLijstOpen`). Van
  buiten begint het op het eerste tabblad, terug uit een scherm eronder (`BACK`) houdt het tabblad; `uiOpenTo` kiest het
  tabblad van een instelling. Zo bij Instellingen van Podcasts (Afspelen, Weergave, Downloaden, Avond en slapen), Instellingen
  van deze podcast, Agenda → Synchroniseren, Toiletten → bron, Signalen → bron, Slaappraat, Regio en taal, Spraak, Modellen (per
  soort, `#md-cat-<soort>`), Apparaten, E-reader, Pakketten, Beveiligingscheck, Alles back-uppen → Onderdelen en Gebruik →
  Ontgrendelen. In de interfacetests kiest een handeling (click, fill, waitForSelector …) op iets in een verborgen tabblad
  eerst dat tabblad (`tests/ui/_traag.js`); nakijken of iets op het scherm staat kan met `pg.opScherm(sel)`, `isVisible` blijft eerlijk; `UI_TABLOG=1` toont waar dat
  gebeurde. Lange lijsten tonen bij binnenkomen van buiten weer de eerste 100 (in `show`).
- **Pas bij het eerste openen** (grens van `prestaties.test.js`): een scherm dat je zelden opent en waarvan geen code de
  elementen leest vóór het scherm open is, mag zijn inhoud in `<main><template class="ui-later">…</template></main>` zetten.
  `show()` en het zoekregister (`gsBuildIndex`) zetten die er dan in (`uiLater`). Vult code de velden vóór `show()` (een
  formulier), dan begint die functie met `uiLaterScherm('<scherm>')`. Geen code op het hoogste niveau van een script (bij het
  laden) die elementen van zo'n scherm zoekt. Nu bij Zelf nakijken (`s-veiligzelf`), het Dossier (`s-facdos`), een leverancier
  (`s-faclev`, `flOpen`), een factuur (`s-facstuk`, `fsToon`) en een ontvanger (`s-facontv`, `foForm`) van Facturen, een bron
  van Toiletten (`s-wcbron`, `wcBronOpen`/`wcBronNieuw`) en een vraag van Check-in (`s-checkined`), Slaappraat-instellingen (`s-sleepset`) en
  Agenda → Synchroniseren (`s-agsync`; ook met `data-kaarttabs`: de template is dan het enige kind van die `<main>`),
  Podcasts → Weergave (`s-podsetweergave`), Automatisering bewerken (`s-autoed`: de knoppen werken via één luisteraar op het scherm, dat er altijd is), Vergelijken (`s-pdfcmp`: `cmpLater` vult het scherm en maakt de zoom pas bij het eerste gebruik) en Klembord delen
  (`s-klembord`, `s-klembordset`; `kbRender`/`kbsRender` beginnen met `uiLaterScherm`). Code die
  zo'n scherm bijwerkt zonder dat het open is (de assistent zet een instelling), kijkt eerst of het element er is (`slsRender`, `agsRender`).
- **Lege lijst**: `uiEmpty('mic', t('Nog geen opnames.'), t('Knoptekst'), 'actie()')`: pictogram, één regel en hooguit één (tonale) knop.
- **Eenmalig instellen**: een kaart `class="card setup"` die weg gaat als het klaar is (`<div … hidden>`), of inklapt als er
  ook later nog iets in staat (`<details class="card setup"><summary><span class="setup-h" role="heading" aria-level="2">Eenmalig instellen</span><small id="…">stand</small></summary>…</details>`;
  geen `<h2>` in een summary).
  Bijwerken met `uiSetup(el, klaar)`; een `<details>` klapt alleen vanzelf als de stand verandert. Zo bij Locatie kiezen,
  Spotify en Gesprekken opnemen.
- **Knoppen**: per scherm hooguit één gevulde hoofdknop (`.big`, of `.mini.on.fill` in een lijst); de rest `.big.tonal`
  (belangrijk, bijv. toestemming geven) of `.big.ghost` (omlijnd). Bij een lijst met keuzes krijgt alleen de aanbevolen keuze
  de gevulde knop (Modellen, de assistent). Uitzonderingen staan met de reden in `MEER_PRIMAIR` in de test.
- **Keuzelijsten**: `<select class="sel">` (of `class="search"` als zoekveld-breed); nooit een kale `<select>`.
- **Menu ⋯ in de kop** voor acties die je zelden doet (exporteren, wissen): `openSheet(…)`, zoals Meldingsgeschiedenis.
  Een keuze kan een pictogram (`[label, fn, 'icoon']`) en een korte stand rechts krijgen (`[label, fn, 'icoon', { stand }]`,
  als `data-stand`, niet in de tekst van de knop); schakelaars die je vaak gebruikt als rij tegels bovenaan
  (`{ tegels: [[label, fn, 'icoon', { aan, stand }], …] }`, `aria-pressed`). Zo het menu van de speler (wens van Rene,
  14-12-2026: aantrekkelijker, met pictogrammen): tegels Avondmodus, Doorspelen bij bellen en Zwevende speler; na een tik
  gaat het menu weer open met de nieuwe stand (`plMenuOpnieuw`). Test: `tests/ui/avondmodus.test.js`.
  **Elk actiemenu zo** (wens van Rene, 14-12-2026: "meer menu's dezelfde behandeling"): elke keuze een pictogram, een
  aan/uit-stand (favoriet, beluisterd, gedownload, meldingen, verbonden, zakelijk, …) als tegel met
  `sheetSchakel(label, aan, fn, icoon, stand)` (stand `false` = alleen gevuld, zonder Aan/Uit) en `{ tegels, opnieuw: () => menu(…) }`
  zodat het menu na een tik weer opengaat (niet als er intussen een venster of ander menu openging; zoek het item op sleutel,
  niet op plek in een lijst die kan veranderen). Geen "X aanzetten"/"X uitzetten" als tekst meer. Keuzelijsten (een groep,
  een tijd, een document kiezen) blijven gewone rijen. Een losse app filtert ook de tegels (`45-losse-apps.js`). De skin
  (`web/start.html`) heeft een eigen menu.
  **Volgorde rechts in de kop, in elke tool:** licht en donker (`hthema`), eigen acties (verversen, nieuw), instellingen
  (`hset`) en als laatste het menu ⋯. **Nooit schuifjes én ⋯ in dezelfde kop** (wens van Rene, 04-12-2026: "twee type
  instellingenmenu's"): heeft een tool een instellingenscherm, dan staan de zeldzame acties daar (zoals Podcasts →
  Instellingen → Abonnementen, Instellingen van Nieuws → Bronnen overzetten) of op een vaste plek in het scherm (Alles als
  gelezen markeren boven de lijst van Nieuws, Plek toevoegen onder de lijst van Toiletten). `ui-patronen.test.js` bewaakt
  beide, `een-instellingenknop.test.js` de plekken. Een lang menu ⋯ (zoals dat van de speler) deel je in met kopjes:
  `{ kop: t('Naam') }` in de lijst van `openSheet` (een groep met `role="group"`; een kopje zonder keuzes erna valt weg).
  Let op losse apps: `soloSrcOk` leest de broncode van elke menukeuze en haalt keuzes weg die naar een andere tool gaan
  (ook `Android.waPickFolder`). Zet zo'n aanroep dus in een eigen hulpfunctie, niet in de actie zelf.
- **Schakelaar**: `<button class="tg" role="switch" aria-checked>`; moet het een `<input>` blijven: `<input type="checkbox" class="switch" role="switch">`.
- Tikvlakken minstens 44×44 px (ook dagknoppen, zoomknoppen van de kaart en rijen op de Telefoon-skin).
