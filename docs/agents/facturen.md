# Facturen en bonnetjes
<!-- modules: facturen | paden: web/facturen-* -->

## Facturen ophalen (algemeen raamwerk, leveranciers toevoegen)
Facturen (scherm `s-facturen`, `Facturen*.java`) logt in bij websites van leveranciers en downloadt PDF-facturen, op de
achtergrond (`FacturenJob`, onzichtbare WebView) of terwijl Rene meekijkt (`FacturenActivity`). Eerste leverancier: KPN Zakelijk.
- **Een leverancier is alleen een instelling.** Sjablonen staan in `web/facturen-leveranciers.json` (in de app te kiezen bij
  "Leverancier toevoegen"); alles is in de app aan te passen. Nieuwe leverancier = een blok erbij met `sjabloon`, `naam`,
  `startUrl` (https), eventueel `facturenUrl`, `menu`/`knoppen` (zoekpatronen), `code` (`bron` geen/sms/eigencloud,
  `afzender`) en een `tip`. `FacturenTest` controleert elk sjabloon met `Facturen.normaal`.
- **De robot** (`web/facturen-robot.js`) draait in de website: velden vinden en invullen, versturen, menu en downloadknoppen
  zoeken, PDF's die de pagina zelf maakt (blob:) doorgeven. `FacturenRun` beslist (inloggen → facturen → knoppen → afleveren).
  Robot en sjablonen zitten in de APK (assets): een wijziging daarin komt pas met een nieuwe APK. Test de robot met
  `tests/ui/facturen-robot.test.js` (nagebootste leverancier) en de beslislogica/regels met `FacturenTest`.
- **Facturen uit de mail** (soort `mail`): `FacturenMail` is het raamwerk, een mailbron is een `FacturenMail.Bron` (eerste:
  `FacturenGmail`, Gmail-API met alleen-lezen-rechten via de Google-koppeling in `FacturenDrive`). Instellingen van de mailbron
  in `mail` (zoekwoorden, afzenders, overslaan, extra zoekopdracht, terugkijken) plus planning en opslag. **Nieuwe bron**
  (bijv. Outlook via Microsoft Graph): een klasse die `Bron` doet, toevoegen in `FacturenMail.BRONNEN` en `bron()`, een
  eigen koppeling (OAuth zoals `FacturenDrive`, eigen geheimen in `facturen_geheim`), een optie in `#fl-m-bron`, een rij op
  het scherm Koppelingen, en tests (zoekopdracht en bijlagen) in `FacturenTest`.
- **Elke leverancier uit de mail apart:** de mailbron is alleen de bron; elke afzender die Tools herkent wordt een eigen rij
  van soort `uitmail` (`FacturenHerken.SOORT`: vanzelf aangemaakt met `nieuw` en het label Nieuw, `bronnen` = de mailbron(nen),
  `herken` = waaraan hij herkend wordt, `voorstel` = een website-leverancier met hetzelfde domein; eigen map
  `Facturen/<leverancier>/`, opslag overgenomen van de mailbron; geen ophalen of planning van zichzelf). `FacturenHerken`
  (zuiver, getest in `FacturenHerkenTest`) herkent in deze volgorde: eigen regels (`herken` van een rij), btw-/KvK-nummer uit
  de PDF, IBAN, domein (subdomeinen tellen bij het hoofddomein), naam of oorspronkelijke afzender bij platforms, gratis mail en
  doorgestuurde mail (lijsten `mailPlatforms` en `freemail` in `web/facturen-leveranciers.json`), anders een nieuwe leverancier.
  Rene's eigen nummers en adressen (`facturen/herkennen.json`, Zoeken-tab van de mailbron) en nummers die bij 3 of meer
  afzenders staan tellen niet. Het dossier noteert `via` (de mailbron) en `kenmerken` per factuur; in `toestand.json` staat per
  mail `l` (bij welke leverancier). `FacturenIndeling` doet de acties: Klopt, Overslaan (terugzetten bij de mailbron: die
  zoekt de overgeslagen facturen dan opnieuw), een factuur verplaatsen in het dossier (met "Onthoud dit" = regel: het adres,
  bij een platform de naam of het domein van het antwoordadres, nooit het adres van het platform zelf; plus de nummers), Samenvoegen (ook "Hoort bij …"; neemt
  herkenning, facturen en aanleverontvangers mee) en het eenmalig herindelen van oude mailfacturen (`indeling` in de prefs,
  `VERSIE`). Deze acties lopen nooit tegelijk met ophalen, aanleveren of het dossier leegmaken (`FacturenIndeling.BEZIG`
  naast `FacturenRun.LOPEND`, `FacturenAanlever.BEZIG` en `FacturenDossier.WEGHALEN`: eerst de eigen vlag zetten, dan de
  andere controleren). Bestanden buiten de app (backup-map, Drive, mail) blijven waar ze zijn. Aanleveren: de mailbron aanvinken = alles
  wat via die bron binnenkwam, ook leveranciers die er later bij komen. Herkennen gebeurt alleen op de telefoon: geen
  opzoekdiensten, en geen namen, nummers of adressen in het logboek of in Statistieken. Interfacetest:
  `tests/ui/facturen-mail-leveranciers.test.js`.
  **Naam van een nieuwe leverancier** (wens van Rene, 10-12-2026: een IBAN stond als naam; `FacturenHerken.titel`): de naam van de
  afzender, anders de naam uit de PDF (`pdfNaam`: achter "t.n.v." bij zijn rekeningnummer, of met een rechtsvorm als B.V. vlak
  bij zijn KvK-, btw- of rekeningnummer, nooit bij Rene's eigen nummers; bij een domein alleen als hij erbij past, `pastBij`),
  het domein, het adres bij gratis mail, het domein uit de PDF (`pdfDomein`); pas daarna "Onbekend (KvK …)". Nooit een nummer
  als naam (`lijktNummer`: een nummer, of "IBAN/KvK/btw" met een nummer erachter; ook in `schoneNaam`; niet uit het adresblok van de klant: `KLANTBLOK`). `kenmerken` bewaart `pdfNaam`/`pdfDomein`. Eenmalig (`namen` in de prefs,
  `FacturenIndeling.NAMEN_VERSIE`, `namenHerstel`, vanuit `FacturenJob` en `facturenState`): leveranciers uit de mail met een
  nummer als naam krijgen een naam uit hun nieuwste facturen, en het dossier en de kluismap volgen de namen van alle
  leveranciers. Een andere naam bewaren (`facturenBewaar`) werkt via `FacturenDossier.levNaam` door in het dossier (alleen facturen met de oude naam, zonder naam of met een nummer: een naam die Rene bij één factuur gaf blijft)
  (`leverancierNaam`) en de map `Facturen/<leverancier>` in de kluis; bonnetjes houden hun winkel. Test: `FacturenHerkenTest`.
- **Factuurherkenning en leren** (wens van Rene, 10-12-2026: velden zoals het factuurnummer beter, mails die geen factuur
  zijn niet als factuur, en dat verbeteren met het logboek; `FacturenSoort`, `FacturenLeren`, test `FacturenSoortTest` en
  `tests/ui/facturen-geen-factuur.test.js`). **Velden**: `FacturenDossier.herken(tekst, geleerd, hoe)` zet in `hoe` per veld
  met welke regel het gevonden is (vaste woorden: tabel, blok, label, factuur, sterk, datum, naam, te-betalen, totaal, bedrag,
  btw, geleerd); `blokken` leest namen onder elkaar met de waarden in een blok eronder (twee kolommen). Betere herkenning =
  `HERKEN_VERSIE` omhoog: `FacturenJob` leest dan alles nog eens (`moetLezen`, `LEZEN`). **Opnieuw controleren** (wens van
  Rene, 11-12-2026: de ophaaldatum stond als factuurdatum; versie 5): bij opnieuw lezen is de PDF de bron
  (`aanvullen(oud, nieuw, gelezen)`: een oude waarde die niet meer gevonden wordt gaat weg; zonder tekst blijft alles), een
  scan gaat door de tekstherkenning (`tekstOfScan`, ook bij een nieuwe factuur), en wat Rene zelf invulde geldt per veld
  (`meta.zelf`, `zelfVeld`/`zelfNa`; een oude `bron: zelf` zonder lijst = elk ingevuld veld). Bewaren maakt alleen de
  veranderde velden zelf. Dossier → Meer → Alles opnieuw controleren (`facturenDossierControleer`, `herkenAlle(c, false, true)`)
  doet het met de hand. Een onbekende factuurdatum toont het dossier als "onbekend *" (ordenen op maildatum, anders de dag van
  ophalen: `fdDatum`). Test: `FacturenAanleverTest`, `tests/ui/facturen-opnieuw-controleren.test.js`. **Geen factuur** (keuze van Rene:
  meteen overslaan): `Facturen.geenFactuur` beoordeelt elke bijlage uit de mail vóór het toewijzen (`FacturenSoort.beoordeel`:
  punten voor factuurwoorden en gevonden velden, aftrek voor soorten als voorwaarden, offerte, orderbevestiging,
  nieuwsbrief in de naam, de kop van de PDF of het onderwerp; zonder tekst alleen bij een duidelijk teken). Niet bewaard;
  `verwerkt` krijgt `geenFactuur`, de lijst staat in `facturen/overgeslagen.json` (hooguit 100; niet in de leesbare
  Toolgegevens) en op het scherm `s-facgeen` (Toch een factuur = leren en de mailbron vanaf die mail opnieuw laten zoeken;
  Klopt = uit de lijst; nieuwe staan bij Let op). **Leren** (`facturen/leren.json`, per leverancier-id, of `@domein` als er
  nog geen leverancier is): past Rene een veld aan (`facturenDossierMeta`), dan zoekt `naCorrectie` de juiste waarde in de
  PDF en onthoudt het woord ervoor (`labelVan`, hooguit 4 per veld) en leest daarna de andere facturen van die leverancier
  opnieuw; "Geen factuur: alleen dit soort document" in het dossier en Toch een factuur onthouden de vorm van bijlage en
  onderwerp (`FacturenSoort.patroon`, cijfers als #). **Logboek** (soort `FACTUURHERKEN`, `FacturenLeren.logDocument`):
  per document de bron, het oordeel met score en redenen (vaste codes), per veld de regel of `-`, en de leverancier gehasht
  met het zout uit `leren.json` (`levHash`); per correctie het veld, de regel die het fout had en of er iets geleerd is.
  Nooit bedragen, nummers, namen, labels of tekst uit de mail of PDF. Nalopen: `python3 tools/logboek/herkenning.py <map
  logboek/> [--sinds …]` (welke regel het vaakst verbeterd wordt, welke redenen bij een verkeerd oordeel horen;
  `tests/logboek/test_herkenning.py`). Nieuwe regel of reden = een vaste code, in de test en in de uitleg van het script.
- **Leveranciers beheren** (wens van Rene, 09-12-2026; `63c-leveranciers.js`, `FacturenIndeling.blokKeuzes`/`verwijderEnBlokkeer`/`negeer`,
  test `tests/ui/facturen-leveranciers-beheer.test.js` en `FacturenHerkenTest`): een nieuw gevonden leverancier (`nieuw`) staat
  op het tabblad Leveranciers in de subtab **Te beoordelen** (Klopt en verwijderen in de rij); zijn facturen staan in het dossier, maar gaan pas
  na Klopt (of Bewaren in de instellingen) vanzelf naar de boekhouder (`FacturenAanlever.openStukken`: `nieuw` telt als
  overgeslagen, tenzij Rene hem bij de ontvanger zelf aanvinkte). **Verwijderen** = verwijderen en blokkeren (keuze van Rene):
  de rij wordt een regel (`overslaan` + `negeer`, herkenning alleen de gekozen waarde: `afzenders` = adres of domein, dat
  gaat voor alles in `kies`; bij een platform `namen`) en zijn facturen gaan uit het dossier; de keuzes komen uit de
  herkenning en de kenmerken van zijn facturen, het domein voorgesteld (nooit dat van een gratis mailadres of platform).
  `regelElders` haalt die waarde bij andere leveranciers weg. **Genegeerde afzenders** (`s-facneg`, Instellingen van
  Facturen): alle regels en overgeslagen leveranciers, met Terugzetten (een `negeer`-regel gaat dan weg, de overgeslagen
  mails komen bij de volgende keer zoeken weer binnen als Te beoordelen) en zelf een adres of domein toevoegen. **Geen
  factuur** (verwijderen bij een factuur uit de mail): die factuur weg en de gekozen afzender een regel. **Zelf toevoegen**
  (Leverancier toevoegen): Leverancier uit je mail (eigen herkenning) of Alleen handmatig; beide `uitmail` met `zelf`,
  op het tabblad Leveranciers, gewoon te verwijderen (zonder blokkeren). Niet herkend kan alleen overslaan.
- **Dossier** (`FacturenDossier`, `facturen/dossier.bin` (versleuteld), scherm `s-facdos`/`s-facstuk`): per factuur (sleutel = SHA-256)
  de bron (website of mail: afzender, onderwerp, datum), herkende factuurgegevens (nummer, datum, bedrag, btw; Rene kan ze
  aanpassen), alle plekken waar hij staat (`Facturen.aflever` noteert ze met `FacturenDossier.plek`) en aan wie hij is
  aangeleverd. Eén regel per factuur (`FacturenDossier.groepen` = `fdGroepen`): zelfde leverancier, afzenderdomein (`afzenderDomein`) en nummer; een bijlage zonder nummer bij de factuur uit dezelfde mail; daarna zelfde leverancier, datum en bedrag, ook uit een andere mail, tenzij de nummers verschillen (twee zonder nummer gaan altijd samen; niet bij bonnetjes en Niet herkend) (wens van Rene, 11-12-2026: dubbele facturen). Export als CSV (puntkomma, geen formules) naar een map die Rene kiest. Nieuwe opslagplek = ook `plek(…)` aanroepen.
- **Aanleveren** aan de accountant of boekhouder (`FacturenAanlever`, `facturen/aanleveren.json`, scherm `s-facaanl`/`s-facontv`):
  een ontvanger is een instelling met een **kanaal** (`FacturenAanlever.Kanaal`, register `KANALEN`; eerste: `email` =
  `FacturenEmail`). Wat open staat volgt uit het dossier (`verzonden` per ontvanger), dus niets gaat dubbel en een mislukte
  zending komt vanzelf terug. Moment: direct na het ophalen, dag/week/maand (zelfde planning als leveranciers) of met de hand;
  `FacturenJob` doet het als er niets op te halen is. E-mail gaat via Rene's eigen account: Eigen Cloud (`/api/mail/send`, via `CloudKoppeling`, die Veilig delen in de wachtwoordkluis ook gebruikt),
  zijn eigen mailserver (`FacturenSmtp`: alleen SSL/STARTTLS met certificaat- en naamcontrole; zonder versleuteling alleen
  localhost) of Gmail (recht `gmailsend` = scope `gmail.send`, apart aan te vinken). **Nieuw kanaal** (bijv. uploaden naar een
  boekhoudpakket): een klasse die `Kanaal` doet, in `KANALEN`, velden in een `.fo-k`-kaart op `s-facontv` (`data-kanaal`), testbrug en
  tests in `FacturenAanleverTest`. **Nieuwe manier van mailen** (bijv. Outlook): een `FacturenEmail.Verzender` in `VERZENDERS`.
  Alleen naar adressen/bestemmingen die Rene zelf invult; de proef gaat alleen naar zijn eigen adres.
- **Schermen:** Facturen heeft twee tabbladen (wens van Rene, 08-12-2026: niet één lange lijst; 09-12-2026: "Uit je mail is
  gewoon een bron", alle leveranciers onder één tabblad; `faTab`, `faTabsRender`): Overzicht (Let op: wat mislukt en nieuwe
  leveranciers uit de mail, deze maand, Bonnetje toevoegen, en rijen naar Dossier, Aanleveren en Overzicht per maand) en
  Leveranciers (`faLevRender` in `63c-leveranciers.js`; teller = mislukt + te beoordelen) met subtabs (`#fa-lt`, `uiTab`;
  wens van Rene, 09-12-2026; naar een subtab met `faNaarLev`): Alle (zoeken en een filter op bron, `#fa-lev-bron`: websites,
  per mailbron, zelf toegevoegd, `faBronVan`; alle leveranciers ongeacht de bron, met de bron in de rij: `faBronTekst`; lang =
  ingeklapte groepen naar de nieuwste factuurmaand, `faUitGroep`; Leverancier toevoegen), Te beoordelen (eerst 5, teller op de
  subtab), Genegeerd (dezelfde lijst als het scherm Genegeerde afzenders, `faNegLijst`) en Bronnen (mailbronnen,
  `#fa-bronnen`). Van buiten Facturen begint hij op
  Overzicht (en Leveranciers op Alle), terug uit een subscherm houdt het tabblad. Het Dossier (`s-facdos`, hele inhoud pas bij openen) heeft de tabbladen Facturen (zoeken, filters,
  de lijst), Weergave (groeperen, kolommen) en Meer (CSV, opnieuw beginnen); standaard per maand (`faDosWeergave` v2). De schuifjes in de kop openen Instellingen van Facturen
  (`s-facset`, rijen pas bij openen: `faSetRender`, het startscherm zit dicht op de grens van `prestaties.test.js`) met
  Opslaan (plekken) en Koppelingen (Google, Eigen Cloud, eigen mailserver); een leverancier heeft tabbladen (website: Inloggen, Planning, Opslaan, Meer; mail: Zoeken, Planning, Opslaan).
  Google en Eigen Cloud zijn via Opslaan én Koppelingen te bereiken: navigeer met `faNaar()` zodat terug klopt.
- **Grenzen:** alleen https; alleen echte PDF's (`%PDF`) tellen; wachtwoorden versleuteld (`facturen_geheim`, niet in backups);
  de inlogcode alleen uit sms van de ingestelde afzender of uit Rene's eigen Eigen Cloud; afleveren alleen naar plekken
  die hij zelf kiest: zijn backup-map, een zelf gekozen map op de telefoon, zijn eigen Google Drive (`FacturenDrive`, eigen
  Google-project (koppelen met het Google-account op de telefoon via `FacturenGoogleToestel`/AccountManager en een Android-client met pakketnaam en SHA-1, of via de browser met een desktop-client), alleen de rechten `drive.file`; Gmail `gmail.readonly` en, als Rene het aanvinkt, `gmail.send`) en zijn eigen Eigen Cloud (`/api/mail/send` naar zichzelf).
  Aanleveren gaat alleen naar de ontvangers die Rene zelf instelt (zijn accountant of boekhouder). Geen andere
  bestemmingen toevoegen zonder Rene. Nieuwe bestemming = ook in `Facturen.aflever` (met opnieuw proberen bij een fout).

## Bonnetjes (losse kassabonnen in het facturendossier)
Wens van Rene (08-12-2026: diners en losse aankopen fotograferen, in het dossier, en naar de boekhouder). Knop Bonnetje
toevoegen op Facturen, scherm `s-facbon` (`63b-bonnetjes.js`, prefix `bon`; camera `#bon-cam` in `TS_LAGEN`); Java
`Bonnetjes` (zuiver: herkennen, velden, mailregel; `BonnetjesTest`) en `facturenBon*` in `FacturenBridge`.
- **Een bonnetje is een factuur van de leverancier `bonnetjes`** (`Bonnetjes.BON`, soort `bon`, `leverancierNaam` = de winkel):
  `FacturenDossier.voegBonToe` maakt er een PDF van en bewaart hem zoals elke factuur, versleuteld in de kluis, map
  `Facturen/Bonnetjes` (`FacturenKluis.mapVan`). Meta: datum, bedrag (totaal), `btw21`/`btw9`/`btw0` (btw = de som),
  `betaalwijze` (`Bonnetjes.BETAALWIJZE`), categorie, notitie; de CSV heeft er kolommen voor. Geen nummers of namen in het logboek
  (soort `BONNETJES`, vaste woorden).
- **Foto**: camera in de interface (`camFoto`), het bonnetje zoeken en rechtzetten met `fbVoorstel`/`fbRender` (bijsnijden met
  `fotoBewerk`), scanfilter `ksFilter` (scan/kleur/foto, store `bonModus`), als JPEG naar het geheugen van Java
  (`facturenBonPagina`, hooguit `MAX_PAGINAS`; een lang bonnetje = meer foto's). **Import**: meer foto's en PDF's tegelijk
  (`facturenBonImport` → kopie in `cache/bonnetjes-werk/<token>`, weg na bewaren, overslaan, annuleren of bij opstarten:
  `Bonnetjes.ruimOp`); een rij die Rene één voor één controleert. Een PDF wordt bewaard zoals hij is.
- **Lezen** alleen op de telefoon (`facturenBonLees`: tekst uit de PDF of `RijbewijsOcr`), voorstel uit `Bonnetjes.herken`
  (winkel, datum, totaal, btw per tarief, betaalwijze, categorie via `KETENS`). Alles is een voorstel; wat Rene zelf typte
  blijft staan (`dataset.auto`). Zelfde winkel, dag en bedrag = eerst een vraag.
- **Aanleveren**: per ontvanger `bonnen` (`FacturenAanlever.BONNEN`): `direct` (standaard; na Bewaren meteen, `bonnenNu`, en
  anders via `FacturenJob` met id `bon:<ontvanger>`), `schema` (mee met de facturen) of `nee`. Een bonnetje volgt alleen die
  keuze, niet de leverancierslijst of de vanaf-datum van de ontvanger. Nieuw veld = `Bonnetjes.velden`/`meta`,
  `FacturenDossier.meta`, het formulier, `fsToon`/`fsBewaar`, de testbrug (`_bon`) en beide tests.
- Tests: `tests/ui/bonnetjes.test.js`; Java: `BonnetjesTest`.
