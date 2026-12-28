# Podcasts
<!-- modules: podcasts | paden:  -->

## Podcasts: reclame, begin en einde overslaan
`PodcastOverslaan` (zuiver deel getest in `PodcastOverslaanTest`), de speler in `PodcastService`, interface
`46c-podcast-overslaan.js` (scherm `s-podskip` = Instellingen van deze podcast, de schuifjes op een podcast; daar ook vanzelf downloaden, over deze podcast, op startscherm, delen en (ont)volgen; kaart `#ps-ov` op Instellingen van Podcasts → Reclame overslaan).
- **Reclame** = hoofdstukken uit de feed (`podcast:chapters`, alleen https en JSON; `ch` per aflevering) met een titel als
  reclame, advertentie, sponsor of "ad" (alleen als hele titel), plus Rene's eigen woorden. Ophalen via `WebHaal.haal`
  (openbare https-adressen, begrensd), bewaard in `cache/podcast-hoofdstukken` (af te leiden, niet in backups); bij
  downloaden meteen mee. Het geluid zelf wordt niet beluisterd.
- **Begin en einde** per podcast in seconden (hooguit `MAX_SEC`), alleen als de aflevering meer dan twee keer zo lang is.
  Het einde overslaan = de aflevering is af (`onEnded`, zoals na elke aflevering).
- **Instellingen** in `podcasts/overslaan.json` (`schoon`: alleen bekende velden; mee in Alle appgegevens en in het
  onderdeel Instellingen via `Podcasts.backupJson`, teruggezet als er nog niets ingesteld is).
- Herkennen (`isReclame`): een reclamewoord alleen in een korte titel, als laatste woord of vooraan met een scheidingsteken;
  `toc: false` (stil hoofdstuk) is geen grens. Nieuwe woorden of voorbeelden = ook in `PodcastOverslaanTest`.
- De speler zet `overgeslagen` in de toestand (`skip`); de interface toont het (`pkMeld`) met Terug (`podOverslaanTerug`):
  dat stuk speelt dan deze keer (alleen bij dezelfde aflevering). Elk stuk hooguit één keer per beurt. Zelf terugspoelen of naar een plek slepen in een stuk = dat stuk speelt ook (`staToe`).
  Vooruit springen in een stuk slaat het wel over. Op een Chromecast wordt niets overgeslagen.
- **Waar het werkt** (`pkStatus`: aan/uit/geen/onbekend): `Podcasts.updateSub` telt per gevolgde podcast hoeveel van de
  nieuwste 10 afleveringen hoofdstukken meegeven (`hs`/`hsVan`). Alleen waar het werkt een klein schaartje op de tegel
  (`.pcrc`, geen teken = werkt niet of nog onbekend); op de podcast zelf een regel onder de kop (`#pd-rc`, alle drie de
  standen; "deel" als niet alle nieuwste hoofdstukken hebben) en op Instellingen van Podcasts → Reclame overslaan het aantal (`#ps-ov-n`, onbekend
  telt niet mee). Het zegt alleen dat het kán: of er een hoofdstuk reclame heet, blijkt pas bij het luisteren.
- Logsoort `PODCAST` alleen met vaste woorden (`overgeslagen: reclame`), nooit titels of adressen.
- **Vanzelf downloaden over een periode** (`PodcastDownloads.periodeQueue`, instellingen in `podcast_dl`: `periode` standaard
  aan, `periodeWelke` alle/gekozen, `periodeDagen` 14, `bewaarDagen` 14, `maxMb` 2000; brug `podDlPeriode`, kaart op
  `s-podsetdl`): van elke podcast die meedoet (`doetMee`: bij "alle" tenzij `dlUit`, anders `dl`) wat nog niet beluisterd is
  van de periode, nieuwste eerst, binnen de ruimte (`kiesPeriode`, grootte uit de feed of geschat met `schat`), hooguit
  `MAX_PER_KEER` per ronde; de hoofdstukken komen mee. `opruimen` haalt vanzelf gedownloade afleveringen na `bewaarDagen`
  weer weg, gerekend vanaf klaar met downloaden (`tk`) of de laatste keer luisteren als hij half beluisterd is
  (`magWeg`; niet wat speelt, niet wat Rene zelf downloadde), en zet ze bij "weggehaald" (`goneErbij`: met tijd, opgeruimd na
  `GONE_DAGEN`) zodat ze niet terugkomen. Een grootte uit de feed onder 1 MB telt als onbekend; er blijft `VRIJ_HOUDEN` vrij. Uit =
  het oude gedrag per podcast (de nieuwste 3). Tests: `PodcastPeriodeTest`, `tests/ui/podcast-periode.test.js`.
- Herkennen aan het geluid (uitgeschreven tekst, terugkerende jingles) is een mogelijke volgende stap; vraag Rene eerst.
- **Indeling van Podcasts** (wens van Rene, 29-11-2026): vier tabbladen (`.pctabs.pc4`): Luisteren, Ontdekken, Downloads en
  Gemist? (de id's heten nog `slaap`). **Luisteren** (wens van Rene, 05-12-2026: de nieuwe afleveringen prominent, geen
  lange lijst) bestaat uit drie blokken in `#pc-blokken` (`data-blok`): standaard eerst **Nieuwe afleveringen** als lijst
  (`nieuwN` tegelijk, daarna Alles tonen: `pcNewMeer` opent de lijst `pcxOpen('nieuw')` met pagina's, `pcNewToon`; weer kort na het verlaten van Podcasts, in `show()`), dan
  **Verder luisteren** als één regel "Verder luisteren · N" (`#pc-cont-rij` → `pcxOpen('cont')`, het scherm `podlijst`) en
  onderaan **Mijn podcasts** als rij tegels (of als raster). Nieuwe afleveringen en Verder luisteren hebben dezelfde keuzes
  (wens van Rene, 05-12-2026; `pwToon`, `pwToonWaarde`, `PW_N`): één regel die de hele lijst opent (`#pc-new-rij` →
  `pcxOpen('nieuw')`) of een lijst met 3 tot 30 tegelijk en Alles tonen (`pcContMeer`, `pcContToon`). ↻ (alle podcasts
  bijwerken) staat bij Nieuwe afleveringen (als regel in die regel, `#pc-new-rfla`), of bij Mijn podcasts als Nieuwe
  afleveringen uit staat of Mijn podcasts erboven staat (`pwPas`).
  **Weergave** (`s-podsetweergave`, `46f-podcast-weergave.js`, prefix `pw`, rij `#ps-r-weergave` op Instellingen van
  Podcasts): volgorde en aan/uit per blok (`PW_BLOK()`, `pwMove`, `pwAan`; alles uit = `#pc-listen-uit`), voor Nieuwe
  afleveringen en Verder luisteren één keuzelijst Op Luisteren tonen (`#pw-nieuw`, `#pw-verder`: regel, of 3/5/10/20/30
  tegelijk), Mijn podcasts als rij of raster en de volgorde (`pcSubsVolg`:
  met nieuwe afleveringen eerst, nieuwste aflevering, naam, of zoals je ze ging volgen) en op welk tabblad Podcasts opent
  (`enterPodcasts`; wie niets volgt, begint toch bij Ontdekken). Alles in store `podWeergave` (`pwCfg` schoont op; onbekende
  waarden = de standaard; Standaardweergave zet alles terug), in het register `podcast.weergave.*`. Nieuw blok = `PW_BLOK()`,
  het element in `#pc-blokken`, `pwPas` en een kaart op Weergave. Wat je misschien gemist hebt staat op het eigen tabblad **Gemist?** (`#pc-p-slaap`: de kaart
  `#pc-slaap`, of een lege melding), met een teller op het tabblad; op Luisteren staat alleen een korte regel die ernaar
  wijst (`#pc-slaap-meld`, `slpStand`). Tests: `tests/ui/podcast-indeling.test.js`, `tests/ui/podcast-weergave.test.js`, `tests/ui/podcast-slaap.test.js`.
- **De speler blijft staan** (wens van Rene, 05-12-2026: na afsluiten gewoon op Afspelen drukken en verder): stoppen van
  buiten de app (de melding wegvegen, Stoppen in de melding, de mediasessie, de widget of het zwevende venster) is
  `PodcastService.LOS`: de speler stopt zoals bij STOP, maar de laatste aflevering (`last` in de prefs van Podcasts) blijft,
  en `podState` geeft hem terug als `idle` (gepauzeerd), dus de balk blijft staan en ▶ gaat verder waar je was. Alleen ✕ en
  Stoppen in de app (`podStop`) zijn STOP en vergeten hem. Een afgelopen aflevering gaat na `PL_AF_MS` uit de balk
  (`plAfWeg`, niet zolang de grote speler open is). Testbrug: `Android._pcLos()`. Tests: `PodcastLosTest`, `tests/ui/podcast-blijft.test.js`.
- **Instellingen van Podcasts** (wens van Rene, 04-12-2026: niet één lange lijst): `s-podset` is een overzicht (`.stlist`,
  per rij kort de stand: `psHubRender`) met een scherm per onderwerp: Weergave (`s-podsetweergave`, zie hierboven), Afspelen (`s-podsetspelen`: tikken, na een aflevering,
  spoelknoppen, verder na een pauze, als beluisterd markeren), Reclame overslaan (`s-podsetreclame`), Geluid (`s-podsetvolume`: gelijk houden,
  volumeknoppen), Avond en slapen (`s-podsetavond`: zacht beginnen, scherm 's avonds zacht `#ps-hh` (dezelfde instelling als bij
  Weergave, `hhRender` vult beide), slaaptimer, misschien gemist), Downloaden en bijwerken (`s-podsetdl`) en Abonnementen (`s-podsetabo`: Uit Spotify
  overnemen, OPML importeren en exporteren; `psAboRender`). `psRender` werkt alle velden bij, op elk
  van die schermen (`PS_SCHERMEN`); een rij gaat weg als de kaarten van zijn scherm verborgen zijn (oudere app, Play-versie).
  Van buitenaf (Downloads, de speler: `plPodsetAct`) met `jumpTo`, zodat terug naar waar je was gaat. Nieuw onderwerp =
  een scherm in `PS_SCHERMEN`, `BACK`, `children` in `66-play-versie.js`, `DETAIL` van `ui-patronen.test.js`, een rij en
  `psHubRender`; een nieuwe instelling krijgt in het register het `scr` van zijn scherm. Test: `tests/ui/podcast-instellingen.test.js`.
- **Eigen keuzes van de speler** (wens van Rene, 06-12-2026; `PodcastEigen`, `46g-podcast-eigen.js`, `PodcastEigenTest`,
  `tests/ui/podcast-eigen.test.js`): spoelknoppen (`spoelTerug`/`spoelVooruit`), terug na een pauze (`pauzeTerug` na
  `pauzeNa`), een melding bij een nieuwe aflevering (`melding`, `PodcastMelding`, kanaal `podcast-nieuw`) en per podcast
  ook een eigen snelheid, in `podcasts/overslaan.json` (`PodcastOverslaan.schoon`); bijwerken op de achtergrond
  (`bijwerkenUur` in `podcast_dl`); bijwerken bij openen, de volgorde van de lijst (ook per podcast) en de standaardtijd
  van de slaaptimer alleen in de interface (store `podBijwerken`, `podLijst`, `sleepStd`). Een oudere app laat de velden
  weg (`schoon`), dan blijven de kaarten weg (`psEigenKan`: `'spoelTerug' in pkInst()`).
- **Na een aflevering: welke komt er vanzelf** (wens van Rene, 06-12-2026: één keuzelijst; `PodcastVolgende` zuiver,
  `PodcastVolgendeTest`, `Podcasts.nextFor`, `tests/ui/podcast-volgende.test.js`): `na` in de prefs van Podcasts houdt zijn
  oude betekenis (stop/hierna/podcast/nieuw, zodat een oudere app blijft werken). Een app die `naBinnen` kent toont er
  "Hierna, daarna meteen de nieuwste van een andere podcast" bij (`psNaKeuze`: bewaard als `nieuw` met `naBinnen: "niet"`;
  de andere keuzes zetten `nieuwer`, `psNaKies`). In `podcasts/overslaan.json`: `naBinnen` (voor alle podcasts alleen
  nieuwer of niet, `binnenAlle`), `naOudDagen` (niet vanzelf als hij ouder is, 1 week tot 1 jaar) en per podcast `binnen`
  (een eigen volgorde in die podcast: nieuwer/nieuwste/ouder/oudste/niet; geldt bij `podcast` en `nieuw`). Daarna bij
  `nieuw` de nieuwste die je nog niet hoorde van alle podcasts die je volgt (`Podcasts.nieuwste`, uit `latest(100)`), bij
  "niet" nooit uit de podcast die net speelde. Terugvallen in de andere richting alleen bij `podcast` (bij `nieuw` geeft
  "nieuwste" dan alleen een nieuwere: anders komt de hele achterstand eerst). Hierna gaat altijd voor en wordt nooit
  gefilterd. ⏭ (`zelf`) en een slaaptimer die hem laat doorgaan (`PodcastService.doorTimer`, niet bij `nieuw`) maken van
  "niet" de volgende nieuwere; ⏭ volgt wel de eigen volgorde van de podcast en kent geen leeftijdsgrens (`oudDagen(inst, vanzelf)`). Nieuwe keuze = `PodcastVolgende`, `schoon`, `psNaRender`/`psNaUitleg`, de testbrug
  (`_pcVolgende`), het register (`podcast.na`, `podcast.naoud`) en beide tests.
- **Als beluisterd markeren** (wens van Rene, 03-12-2026: 20 seconden reclame aan het eind luistert hij nooit meer;
  `PodcastAf`, zuiver deel in `PodcastAfTest`): pauzeert of stopt Rene zelf, of kiest hij iets anders (ook de radio),
  terwijl er nog minder dan `afSec` seconden over is (standaard 60) of nadat hij `afPct` procent hoorde (standaard 98;
  100 = uit), dan is de aflevering beluisterd (`saveNow(true, wis)`, `Cast.saveProgress(…, true, wis)`). Ook als wat er
  nog over is alleen overgeslagen reclame of het einde is (`staartVanaf`; zonder wat hij zelf liet spelen: `zonder`).
  Niet bij de slaaptimer, een losgekoppelde koptelefoon, een gesprek of de Chromecast die hem overneemt (daar kan hij
  ingeslapen zijn of luistert hij verder), en nooit vóór de helft (`MIN_DEEL`). De speler speelt zelf gewoon door tot het
  eind (alleen markeren, keuze van Rene). `Podcasts.saveAf` bewaart de plek in `af` (verder luisteren, ook op de Chromecast, begint daar:
  `startVan`); tussendoor bewaren overschrijft het niet (`afKey`) tot hij weer speelt of Rene spoelt. De download gaat pas
  weg als Rene de aflevering loslaat (stoppen, iets anders, na `PAUSE_KEEP_MS` pauze), niet bij de pauze zelf.
  Instellingen in `podcasts/overslaan.json` (`afSec`/`afPct`, per podcast in `per`; kaart `#ps-af` op Instellingen van
  Podcasts → Afspelen, per podcast op `s-podskip`; register `podcast.afsec`/`podcast.afpct`). Eén keer na de update (`eenmalig`,
  `afDrempelVersie` in de prefs) telt wat al binnen de drempel open stond als beluisterd. Test: `tests/ui/podcast-drempel.test.js`.
- **Afgespeeld met de slaaptimer** (wens van Rene, 25-11-2026: met de slaaptimer val je in slaap, dus wat afliep is
  misschien niet gehoord; `PodcastSlaap`, zuiver deel in `PodcastSlaapTest`, interface `46d-podcast-slaap.js`): loopt een
  aflevering af terwijl de slaaptimer loopt (`onEnded`), dan komt hij in `podcasts/slaap.json` met `van` = de laatste plek
  waar Rene zeker wakker was (`PodcastService.wakker`: begin van de beurt, timer gezet of verlengd, doorgespoeld, Afspelen)
  en de sessie (`slaapSessie`, het begin van de timer). Hij telt eerst gewoon als beluisterd (de speler kiest de volgende);
  de download blijft staan zolang hij open staat (`PodcastDownloads.played`). Instelling (prefs van Podcasts) `slaapTerug`:
  `vragen` (standaard: kaart `#pc-slaap` op het tabblad Gemist?, aangevinkt = weer niet beluisterd, de rest gehoord), `vanzelf` (als de
  timer de speler stopt: `sessieKlaar` zet alleen die sessie terug; de kaart zegt het, met Toch gehoord) of `uit`; `slaapPlek`
  `wakker`/`begin` (`terugPlek`, nooit vlak bij het einde). Terugzetten verandert alleen een aflevering die nog als beluisterd
  staat; wakker uitgeluisterd (zonder timer, of in de laatste minuut nog wakker: `telt`) = gehoord (`wakkerAf`). Een
  download gaat alleen weg als de aflevering dan nog als beluisterd staat. De lijst (hooguit `MAX`, `BEWAAR_MS`; wat open bleef telt dan als gehoord) en de keuze staan op Instellingen van
  Podcasts → Avond en slapen (`#ps-slp`); de keuze `slaapTerug` staat ook in het venster Slaaptimer (`#sl-slp`, `sleepSlpToon`, alleen bij
  podcasts; tijdens casten weg, want op een Chromecast wordt niets bijgehouden). Kiest Rene `uit` terwijl er nog regels open
  staan, dan vraagt `slpZet` eerst (die tellen dan als gehoord). Test: `tests/ui/podcast-slaap.test.js`.
- **Misschien gemist: lang doorspelen 's nachts** (wens van Rene, 03-12-2026: ook zonder slaaptimer val je in slaap terwijl
  de ene aflevering na de andere speelt; `PodcastWakker`, zuiver deel `gemist` in `PodcastSlaapTest`). Een beurt begint na
  `PodcastZacht.PAUZE_MS` stilte (`langBeurt`); tekens van wakker zijn (`langWakker`): zelf iets kiezen of afspelen (niet de
  volgende vanzelf: `doorVanzelf`), hervatten, zelf pauzeren (niet een losgekoppelde koptelefoon: `vanzelf`), spoelen,
  terug/vooruit, slaaptimer, de volumeknoppen (`FijnVolume.tel`, dus alleen met Fijner volume), de telefoon ontgrendelen (`ACTION_USER_PRESENT`, alleen
  zolang de speler loopt) en Tools openen (`MainActivity.onResume`). Loopt zonder slaaptimer een aflevering af en duurt de
  beurt al `langDrempel` minuten (standaard 120; 60–240; geteld vanaf het begin van de avond), binnen de avond (`PodcastZacht.avond`, zie
  "De avond" in [speler-en-volume](speler-en-volume.md)) en is het laatste teken langer dan `WAKKER_MS` (een half uur) geleden, dan komt hij in
  dezelfde lijst met `soort: "lang"` en sessie = het begin van de beurt (een kort moment wakker 's nachts keurt dus niet de
  rest van de nacht goed). In de auto (`UI_MODE_TYPE_CAR`) telt het altijd als gehoord. Bij `vanzelf` zet zelf pauzeren,
  stoppen, het einde van de rij, de Chromecast of een andere app die het geluid overneemt die beurt terug (`langKlaar`). Instellingen in de prefs van Podcasts (`lang`, `langDrempel`;
  brug `podSlaap().lang`/`podLangZet`), kaart `#ps-lang` op Instellingen van Podcasts → Avond en slapen (`psLangRender`), alleen als
  `slaapTerug` niet uit staat. De lijst noemt de reden (`slpWaarom`). Niets over ontgrendelen of tijden komt in het logboek.

## Podcasts: een aflevering lezen, lange titels
Wens van Rene (29-11-2026: lange titels en de inhoud slecht leesbaar; de Hierna-uitleg weg). `46e-podcast-lezen.js`,
scherm `s-podep`, test `tests/ui/podcast-lezen.test.js`.
- **Leesscherm** (`pcEpOpen(ep, pod, onPlay)` → scherm `s-podep` via `jumpTo`; `BACK` `podep:'podcasts'`): titel (heel, niet
  afgekapt), podcast + datum + duur, een Afspelen-knop (als `onPlay`) en de beschrijving. Bereikbaar vanuit elk
  afleveringsmenu ⋯ → Beschrijving (`pcEpOpen` i.p.v. het oude venster). De beschrijving
  (shownotes) komt uit de feed (`ep.desc`, anders `Android.podEpDesc`) en wordt met klikbare links getoond: `pcEpDesc`
  zet de tekst met `textContent` en maakt van elk https(s)-adres een `<a>` die via `Android.openUrl` opent (nooit als HTML;
  `translate="no"`, want gegevens van buiten).
- **Grote speler**: de hele titel (`#pl-title`, geen line-clamp meer), "Over deze aflevering" toont de beschrijving met
  links (`pcEpDesc`) en een knop **Groter lezen** (`plReadEp`: sluit de speler, dan het leesscherm).
- **Hierna**: geen uitleg bij een lege Hierna. Komt er vanzelf een aflevering (Instellingen van Podcasts → Afspelen, `psNa().next`),
  dan staat die als gewone rij in Hierna (`.pl-autorij`: plaatje, titel, podcast, "komt vanzelf"; `plAuto`), anders hooguit
  "Na deze aflevering stopt de speler". Is Hierna leeg én komt er niets vanzelf, dan verdwijnt het kopje Hierna; is er ook
  niets "Eerder afgespeeld", de hele kaart.
- **Tikken op een aflevering** (wens van Rene, 29/30-11-2026; instelling `podTik` in store: `lezen` standaard, of `spelen`;
  Instellingen van Podcasts → Afspelen `#ps-tik`, register `podcast.tik`): standaard opent een tik op de rij de grote speler met die
  aflevering **klaargezet** (`pcTik` → `plVoorbeeld`; `plVb`, alleen in de interface): titel, datum en duur (`#pl-epmeta`, ook als hij speelt), details en de hele
  beschrijving (`#pl-about` open), maar er speelt nog niets en wat er speelde speelt door. ▶ (`plVbSpeel`) speelt hem af
  waar Rene was (lukt het niet, dan blijft hij klaarstaan). De schuif werkt al (wens van Rene, 10-12-2026): een plek kiezen zet `plVb.pos`/`gekozen`, en ▶ geeft die als `plek` (ms) mee aan `podPlay` (`pcPlayEp(…, plek)`; Java begint daar, gewoon met overslaan en zonder melding, anders dan `at`; ook op een Chromecast; test `tests/ui/podcast-plek-kiezen.test.js`). Ook de slaaptimer kan al (wens van Rene, 11-12-2026): draait de speler nog niet (`PodcastService.inst == null`, ook na losgelaten), dan onthoudt `podSleep`/`podSleepAdd` de keuze in `PodcastService.sleepWacht` (hooguit `WACHT_MS` = 2 uur, alleen in het geheugen; weg bij ✕ en als de radio begint), `podState` geeft hem als `sleepWacht` en het maantje toont de gekozen tijd met "begint als je afspeelt"; `begin()` zet hem om in een lopende timer (test `tests/ui/podcast-slaaptimer-wacht.test.js`); de spoelknoppen, ⏮/⏭, Stop en Hierna zijn er pas als hij speelt; ⋯ is
  `plVbMenu`; dicht = weg. Slaaptimer, casten, volume en snelheid komen van wat er echt speelt (`plEcht`, `plVbModel`).
  Is het de aflevering die al speelt, dan gewoon de speler. Op slot (Extra ontgrendelen) eerst het slotscherm, daarna klaarzetten. In de lijsten dan alleen plaatje en titel, zonder ▶ (`pcPlayIc`). Geldt voor
  Verder luisteren, Nieuwe afleveringen, de afleveringen van een podcast, Downloads, Hierna en Eerder afgespeeld
  (`plRijTik`); de kaart Verder luisteren bij een podcast (`pdResumePlay`) speelt altijd. Bij `spelen` speelt een tik
  meteen (met het rondje ▶ in de rij). Een nieuwe lijst met afleveringen doet mee via `pcTik`.
- **De hele beschrijving**: `PodcastFeed` neemt de langste van description, content:encoded en itunes:summary (vaak staat
  in description alleen een samenvatting). De lijst bewaart het begin (`KORT`, 1500 tekens, in de feedcache die meegaat);
  de hele tekst (hooguit `LANG`) van de nieuwste `Podcasts.LANG_MAX` afleveringen staat apart in
  `cache/podcast-beschrijving/<id>.json` (af te leiden, niet in backups) en komt via `podEpDesc` (`pcEpHeel`) op het
  leesscherm en in de speler. Test: `PodcastFeedTest`, `tests/ui/podcast-tik.test.js`.

## Podcasts: speler indelen
Wens van Rene (22-12-2026: de indeling van de podcastspeler visueel zelf kiezen; gekozen op een kaart: slepen in de speler
zelf). `39b-speler-indeling.js` (prefix `pi`), `speler-indeling.css`; openen via ⋯ in de grote speler (`piMenuAct`) of
Instellingen van Podcasts → Speler indelen (`#ps-r-indeling`, register `podcast.speler`). Alleen de interface.
- **Indeling** in store `spelerIndeling` (null = standaard; `piSchoon` maakt van alles een geldige): `rijen` (`ctl`, `opts`,
  `extra`, hooguit `PI_MAX` knoppen; ▶ altijd erin), `blok` (volgorde van hoes, titel, tijdbalk, rijen, volume), `onder` (over
  deze aflevering, Hierna), `weg` (verborgen onderdelen; een rij verberg je door hem leeg te maken) en `kies` (`PI_KEUS`).
- **Toepassen**: `piPas(m)` (elke `plRender`, doet alleen iets als de indeling verandert) verplaatst de bestaande knoppen in de
  DOM; wat niet in een rij staat, staat in `#pl-reserve`. De radio houdt altijd `PI_STD` (met `golive`).
- **Bewerken** (`piAan`): de speler zelf met een balk en een paneel (Knoppen, Onderdelen, Voorbeelden); slepen met
  pointer-events (een onderdeel met de vinger na `PI_HOUD` vasthouden: vegen is scrollen; de losse knoppen onderin schuiven
  opzij), of aantikken en de knoppen in het paneel (liggend staat dat ernaast). De speler doet dan niets (`piKlik` vangt elke klik); speelt er
  niets, dan een voorbeeld (`piModel`). Elke wijziging geldt meteen, met Ongedaan maken.
- Nieuwe knop = `PI_EL`, `piNaam`, `piKan` (kan een oudere app of de Play-versie hem niet, dan niet aanbieden), een regel in `PI_NIEUW` (`piEl` maakt het element pas als het nodig is), de stand in `piKnoppen` en de test. Een knop
  van de speler zoek je op zijn id, nooit op zijn plek in een rij. Test: `tests/ui/speler-indelen.test.js`.

## Podcasts: herhalen
Wens van Rene (14-12-2026, keuzes met kaarten; dezelfde dag uitgebreid). **Herhalen** (`#pl-herhaal` in de rij onder de knoppen
van de grote speler, altijd te zien bij een podcast, ook klaargezet en losgelaten; `plHerhaal`/`plHerBij`/`plHerZet` in
`39-speler.js`; brug `podHerhaalZet` (`podHerhaal(aan)` = steeds/uit voor een oudere interface), toestand `herhaal` (geldt voor
deze aflevering) en `herhaalKeuze`): een keuzemenu (`PL_HER`): deze aflevering steeds, nog 1 tot 3 keer, of de laatste 2 of 3
beluisterde afleveringen in een lus (`PodcastHerhaal`, zuiver deel in `PodcastHerhaalTest`; de lus uit `Podcasts.recent`, oudste
eerst, de gekozen als laatste). Is de aflevering af, dan `PodcastHerhaal.naAfloop` → PLAY met `plek: 0` en `doorVanzelf`, vóór
Hierna; keer telt af en is daarna weg. De keuze hoort bij een aflevering (`key`) of de afleveringen van de lus: kies je een
andere (PLAY met een key die er niet bij hoort, terwijl de vorige er wel bij hoorde), Stop, LOS, of nemen de radio of Chromecast
het over, dan uit. Klaargezet geeft de interface `ep`/`pod` mee: dan geldt hij pas als die aflevering speelt. Een app van
1.354 (zonder `podHerhaalZet`): de knop zet alleen aan of uit, en niet klaargezet of losgelaten.
**Slaaptimer** (`#sl-her` in het venster Slaaptimer, `sleepHerhaalToon`/`sleepHerhaalKies` in `38-podcasts.js`; brug
`podSleepHerhaal`, toestand `sleepHerhaal`): is de aflevering af terwijl een timer op tijd loopt (en Herhalen geldt niet), dan
begint hij opnieuw tot de timer afloopt; niet bij "einde van deze aflevering" (gaat ook voor Herhalen), uit als de timer afloopt
of uitgaat, en sluit Rene het venster zonder timer, dan ook uit. Niet op een Chromecast en niet bij de radio. Hierna zegt het
(`.pl-auto`). Alleen in het geheugen. Test: `tests/ui/podcast-herhalen.test.js`.
