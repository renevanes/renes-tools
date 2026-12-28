# Speler, volume, avond en bellen
<!-- modules: speler podcasts radio | paden: web/src/script/25c-helderheid.js app/src/nl/rene/tools/Helderheid*.java -->

## Podcasts: volume gelijk houden
Wens van Rene (04-12-2026): binnen één aflevering niet telkens het volume aanpassen (een reclameblok harder, een stem die
wegvalt). `PodcastGelijk` (zuiver, `PodcastGelijkTest`) en `PodcastGelijkEffect` (Android 9+ en alleen als de fabrikant het effect heeft, een eigen klasse zodat
`PodcastService` op Android 7/8 niets laadt wat daar niet bestaat): `DynamicsProcessing` aan de audiosessie van de speler,
één compressorband over alle tonen (drempel, verhouding, knie, aanslag, loslaten, versterking erna, stiltegrens met een
expander zodat ruis niet opgeblazen wordt) en een begrenzer (piekgrens). Geen meting vooraf, niets opgeslagen of verstuurd.
- **Instellingen** in `podcasts/overslaan.json` (`PodcastOverslaan.schoon`): `gelijk` = `{sterkte, eigen{…}}` (sterkte
  uit/licht/gemiddeld/sterk/eigen, standaard gemiddeld; `eigen` = alle acht waarden, binnen `GRENZEN`) en per podcast
  `per[id].gelijk`. Kaart `#ps-gelijk` op Instellingen van Podcasts → Geluid (keuzelijst, en Alle instellingen = scherm
  `s-podgelijk` met een schuifje per waarde; verschuiven = eigen, `psGelijkVeld`), per podcast `#pk-gelijk` op `s-podskip`, en in ⋯ van de grote speler
  de stand met snel kiezen voor deze podcast (`pgSpelerAct`). Voorinstellingen en grenzen geeft Java (`podGelijkInfo`); de
  uitleg op het scherm rekent met `pgUit` (zoals `PodcastGelijk.uit`). Register `podcast.gelijk`.
- **Het eigen volume ná de gelijkmaker** (wens van Rene, 21-12-2026: de volumeknoppen reageerden niet altijd): staat het
  effect aan, dan gaat het fijne volume (en de slaaptimer) niet via `MediaPlayer.setVolume` maar als extra versterking
  in de compressorband (`PodcastGelijk.naDb`, `PodcastGelijkEffect.zet(…, naDb)`, `setVolume` in `PodcastService`); de
  speler zelf staat dan op vol (`naSpeler`). Anders trok de gelijkmaker een fijn stapje (±1 dB) weer bijna helemaal gelijk.
- **Spoor van de volumeknoppen** (logsoort `VOLUME`, `FijnVolume.spoor`/`verslag`, bij pauze en stoppen van podcast en
  radio): hoeveel drukken en per druk bron (k buiten Tools, t in Tools, s spelerknop, p speler open zonder spelen),
  richting en een letter (`SPOOR_UITLEG`: S andere stap van Android, F alleen fijn, G grens, R rand, W geweigerd, N niet
  uitgevoerd), plus de stand (stappen, instellingen, gelijkmaker). Alleen vaste letters en kleine getallen.
- **De speler** (`gelijkToepassen`): bij een nieuwe speler (vóór het laden), een andere aflevering of andere instellingen
  (`instellingenGewijzigd`); weg met de speler (`gelijkWeg` in `release`). Lukt het niet (een effect van de fabrikant botst),
  dan speelt hij gewoon zonder; de stand (`gelijk` in de toestand: aan/uit/oud/fout) staat in de speler en één regel met
  de soort fout in het logboek (soort PODCAST). Op een Chromecast niet (daar speelt de Chromecast zelf).
- **Bekende grenzen:** het effect kan niet "offloaded" worden, dus het decoderen loopt op de processor (wat meer accu);
  de compressor werkt per kanaal (niet gekoppeld): bij hard links/rechts geplaatste stemmen kan het stereobeeld iets
  schuiven; een effect van een andere app met hogere prioriteit = "lukt niet" (`hasControl`).
- Test: `tests/ui/podcast-gelijk.test.js`. Nieuwe waarde = `VELDEN`/`GRENZEN`/`voorinstelling`, `PodcastGelijkEffect.zet`,
  `PG_VELD`, de testbrug (`_GL_*`) en beide tests.

## Podcasts: zacht beginnen, terug naar wat er speelde, starttijd
Wensen van Rene (28-11-2026). Tests: `PodcastZachtTest`, `PodcastTerugTest`, `tests/ui/podcast-terug-zacht.test.js`.
- **De avond** (wens van Rene, 15-12-2026: één avond in plaats van losse tijden): Zacht beginnen, Scherm 's avonds zacht
  (`Helderheid`) en Misschien gemist (`PodcastWakker`) gebruiken dezelfde tijden: `PodcastZacht.avond` (`zachtVan`/`zachtTot`
  in de prefs van Podcasts, standaard 20:00–07:00, wandklok in de app-zone). Andere tijden = `PodcastZacht.zetAvond` (ook vanuit
  `helderheidZet` met van/tot), die Helderheid meteen opnieuw laat kijken. Kaart `#ps-avond` bovenaan Avond en slapen
  (`psAvondRender`/`psAvond`), en de tijden op de kaart `#st-hh` bij Weergave; register `podcast.zachtvan`/`podcast.zachttot`.
- **Zacht beginnen** (`PodcastZacht`, kaart `#ps-zk` op Instellingen van Podcasts → Avond en slapen, `46b-fijn-volume.js`; brug `podZacht`/`podZachtZet`):
  begint een luisterbeurt (Afspelen of een aflevering kiezen terwijl er `PAUZE_MS` of langer niets speelde; `speeldeTot`) in
  de avond (zie "De avond"; of altijd, of uit), dan gaat het mediavolume eerst naar een zacht niveau
  (`zachtPct`, standaard 7% = de onderste stap van Android). Alleen omlaag, of van stil naar dat niveau; daarna is het
  volume van Rene, ook als de speler vanzelf doorgaat. Niet in de auto (`UI_MODE_TYPE_CAR`), niet bij een vast volume en,
  als Rene dat kiest, alleen op de luidspreker van de telefoon. Het gaat via `FijnVolume.schuifNaar`. De interface meldt
  het één keer (`melding` in de toestand → `pcMeldKort`). **Opnieuw zacht** (wens van Rene, 12-12-2026): `zachtOpnieuw` = `beurt` (standaard: elke
  nieuwe beurt), `eigen` (niet als het volume op dezelfde avond en uitgang harder staat dan Tools het liet: `zachtAvond`,
  `zachtGezet` met `zachtSchaal` (fijn of Android, `omrekenen`), `zachtLs` in `KEY_SKIP`) of `avond` (één keer per avond; de nacht hoort bij de avond ervoor, `avondMoment`);
  `zachtPauze` = na hoeveel minuten niets een nieuwe beurt begint (`PAUZES`, 0 = direct; vanzelf de volgende aflevering
  telt nooit als nieuwe beurt). PodcastWakker houdt `PAUZE_MS`. Elke beurt in de avond geeft een regel in het logboek (`zacht beginnen: …`, vaste woorden: gezet, al zacht genoeg, of waarom niet). **Al bij klaarzetten** (wens van Rene, 15-12-2026: het volume stond nog hard tot ▶): `plVoorbeeld` roept `podZachtVooraf` aan (niet bij casten) → `PodcastZacht.vooraf` (niet als er iets speelt, ook een andere app: `isMusicActive`) doet het begin van de beurt al, met `zachtVooraf` (tijd); Afspelen binnen `VOORAF_MS` zet dan niet nog eens zacht (`alVooraf`), wat Rene intussen zelf koos blijft. **Ook als de grote speler opengaat of weer in beeld komt met een gepauzeerde aflevering** (Rene, 27-12-2026: 's nachts stond het volume daar vóór ▶ nog op zijn hoogst; `plZachtVooraf`). Wat Rene na het klaarzetten in Tools zelf kiest (`zelfGezet` → `zachtEigen`/`zachtEigenSchaal`) blijft; werd het buiten Tools harder (een andere app, een ander apparaat: `harder`), dan bij Afspelen of opnieuw openen toch weer zacht (`nogVooraf`, `magNu`, bij elke keuze van `zachtOpnieuw`). Niet tijdens een oproep of als hij vanzelf verder gaat (`wachtOpGeluid`); alleen openen telt niet als de ene keer per avond. Antwoord `onPodZachtVooraf` werkt de schuif bij en meldt het. Test: `tests/ui/podcast-zacht-klaarzetten.test.js`. **Volumeniveau en stapjes in de speler** (wens van Rene, 18-12-2026: volumeniveau zichtbaar, alles configureerbaar en geen vertraging op de knoppen): naast de volumeschuif in de grote speler staat het huidige niveau (`#pl-vval`, standaard procenten, via Instellingen van Podcasts → Geluid kaart `#ps-plvol` instelbaar op procenten, stappen, beide of uit, store `plVolToon`), de volumepictogrammen links en rechts zijn klikbare stapknoppen (`#pl-vdown`/`#pl-vup`, `plVolStap` → `telefoonVolumeStap`, aan/uit via `plVolKnop`) en een tik op het niveau opent een snel volumemenu (`plVolMenu`: dempen/herstellen, stap per druk, weergave, alle volume-instellingen). In `FijnVolume` (prefs van de speler, ook in `SettingsBackup`, brug `fijnVolumeOpties`, register `podcast.volumetoon`/`volumeknoppen`/`volumestappct`/`volumesnelpct`/`volumesnelna`/`volumemax`): `volStapPct` (0 = hoorbaar: elke druk zo'n `HOORBAAR_DB` (1 dB), wens van Rene 23-12-2026, want op zijn telefoon met 160 stappen was een fijn stapje ±0,1 dB; `hoorbaarDoel` (zuiver) kiest uit de dB-curve van Android (`Curve`: alleen de stappen die nodig zijn, `db` gecachet; zonder speler per druk opgevraagd) fijne stapjes of hele stappen van Android, hooguit `groteStap`; 1–25% per druk; de spelerknoppen met Eén fijn stapje = `ECHT_FIJN`), `volSnelPct` (0 = zelfde als één druk, 1–25% bij vasthouden of snel drukken), `volSnelNa` (0 = alleen vasthouden, 1–3 = vanaf 2e–4e druk), `volSpelerPct` (stap van de spelerknoppen: 0 = zelfde als volumeknop, −1 = fijn stapje, 1–25%) en `volMaxPct` (bovengrens 20–100%). **Geen vertraging**: bij procentstappen die nauwkeurig op hele Android-stappen vallen (`FijnVolume.heleAndroidStap`, op telefoons met 160 stappen elk heel percentage) zet `FijnVolume` rechtstreeks de stap van Android zonder `MediaPlayer.setVolume`-buffervertraging of compressor-tegenwerking; `mag()` wordt 5 s gecachet, `volg()` en de veilig-volume-controle (`getStreamVolume` alleen bij harder boven halverwege) besparen Binder-aanroepen per druk; `Knoppen`, `Kijker` en `MainActivity` (ook gepauzeerd/klaargezet via `spelerOpenZet` en `stapLos`) sturen de nieuwe stand direct via `onFijnVolume` naar de speler. **Hoe fijn** blijft de schuif (`#ps-fvstap`/`#sv-fvstap`) over `FijnVolume.KEUZES` 1,25 tot 4. **Hoogste volume 's avonds en volume per podcast** (wens van Rene, 17-12-2026; `PodcastVolume`, zuiver deel `PodcastVolumeTest`; brug `podVolume`/`podVolumeZet`; kaarten `#ps-avmax` op Avond en slapen en `#ps-pvk` op Geluid, `psVolRender`; register `podcast.avondmax`, `podcast.volperpod`): `avondMax` (0 of 5–100 in stappen van 5, prefs van Podcasts) geldt in De avond of met de avondmodus (`PodcastVolume.avond`/`grens`) bovenop het maximumvolume: `FijnVolume.grensNu`/`laagste` (knoppen, spelerknoppen, de schuif; `bovengrens` heeft daarom geen ondergrens). Volume per podcast (`podVolAan`, standaard uit; `podVol` = per podcast-id promille overdag `d` en 's avonds `a`, hooguit `MAX`): `PodcastService` bewaart het bij pauze, stop, einde en een andere podcast, en zet het bij PLAY als podcast of dagdeel anders is dan bij het laatst bewaarde of gezette volume (`podVolVan`, `zelfde`, `KEY_SKIP`; binnen de grens, en kan dan ook harder; na zacht beginnen, ook al bij klaarzetten (`alVooraf`), of met de avondmodus alleen zachter: `doel(…, alleenOmlaag)`), niet bij hervatten of een andere aflevering van dezelfde podcast (wat Rene tijdens de pauze of bij klaarzetten koos blijft) en niet tijdens casten; melding `podvol`; test ook `tests/ui/podcast-volume-extra.test.js`. Tests: `FijnVolumeTest`, `tests/ui/fijn-volume.test.js`, `tests/ui/speler-volume.test.js`.
- **Terug naar wat er speelde** (`PodcastTerug`, zuiver; `Player.stap`): ⏮ gaat meteen naar wat hiervoor speelde (niet
  eerst naar het begin: de plek in de aflevering van nu blijft bewaard) en elke keer een stap verder terug; ⏭ gaat
  dezelfde weg weer vooruit, en loopt een aflevering af waar Rene naar terugging, dan gaat de speler eerst die weg
  vooruit (`onEnded`). De rij staat in de instelling `terugRij` (niet in backups) en begint opnieuw zodra er iets speelt
  wat niet via terug of vooruit kwam (`nav` in de opdracht PLAY). **Terugspoelen aan het begin** (hooguit `BEGIN_MS` ver,
  niet bij snel achter elkaar drukken: `RUST_MS`) gaat door in het einde van de vorige (`Player.naarEindeVorige`, PLAY met
  `at`; die beurt wordt er niets overgeslagen: `nietsOverslaan`); ook met de knop op een koptelefoon of de melding. In de
  speler staat onder Hierna de lijst **Eerder afgespeeld** (`podEerder`, ook wat al beluisterd is; `plEerderTik`).
- **Starttijd**: bij elke start één logregel `start: bestand|stream, adres … ms, laden … ms, samen … ms` (soort PODCAST,
  alleen tijden), zodat in het foutlogboek te zien is waar starten op wacht. Het opgezochte adres van een aflevering
  blijft een week bruikbaar en staat in `cache/podcast-adres.json` (`PodcastUrl.KEEP_OK_MS`, `bewaarIn`; alleen gelukte
  adressen zonder vervaltijd; niet in backups; bij een fout `forget`), zodat verder luisteren ook na het herstarten van de
  app zonder de doorverwijzingen start. De telefoontest meet het starten en de volumeknoppen (`tests/telefoon/speler.sh`:
  buiten Tools, scherm uit, vergrendelscherm; echte toetsen via `sendevent`: in de emulator kwam `input keyevent` met het
  scherm uit niet bij de mediasessie aan; alleen vastleggen). Bij pauze zet de speler in het logboek hoe vaak de knoppen
  buiten Tools bij de speler aankwamen, ook met het scherm uit, en hoe vaak Android het volume zelf veranderde
  (`FijnVolume.telling`, alleen aantallen). Na Afspelen kijkt de interface een paar
  keer snel of het al speelt (`pcSnelKijken`) in plaats van te wachten op de volgende seconde.

## Avondmodus op afroep
Wens van Rene (14-12-2026). `Avondmodus.java` (prefs `avondmodus`: `aan`/`sinds`/het volume van dit moment in `KEY_SKIP`, de
herhaalkeuze `herhaal`/`herhaalN` gaat mee in backups), brug `avondmodus`/`avondmodusZet`/`avondHerhaalZet`. Aan = meteen avond,
ook overdag: het volume naar de lage stand van Zacht beginnen (`zachtPct`, alleen omlaag), het scherm via `Helderheid.pas` (die
telt de avondmodus als avond, ook als Scherm 's avonds zacht uit staat; toestemming `WRITE_SETTINGS` nodig), elke nieuwe
luisterbeurt zacht (`PodcastZacht.begin`), en een aflevering die Rene zelf kiest (PLAY zonder `doorVanzelf`) of die speelt bij
het aanzetten krijgt de herhaalkeuze van de avond (`herhaalBijStart`, als er nog niets voor staat). Uit, of vanzelf na
`DUUR_MS` (12 uur; `verlopen` vanuit `Helderheid.pas`, die er een wekker voor zet): volume en scherm terug als ze nog staan
zoals Tools ze zette (`volumeTerugNaar`; het scherm met `terugNu`, ook als 's Ochtends terugzetten uit staat). Plekken: de tegel
Avondmodus in het menu ⋯ van de speler (`plAvondAct`/`avondZet`; wens van Rene: niet op de voorkant), de kaart `#ps-avm` op Instellingen van Podcasts → Avond en slapen
(`psAvmRender`) en de tegel `AvondTile` in de snelle instellingen. Niet in de Play-versie. Logsoort `AVOND` alleen vaste woorden.
Tests: `PodcastHerhaalTest`, `tests/ui/avondmodus.test.js`.

## Doorspelen als er gebeld wordt (podcasts en radio)
Wens van Rene (30-11-2026; 23-12-2026: "continu op hetzelfde volume, zonder onderbrekingen", alles los aan en uit, en de optie
is er altijd, of er nu gebeld wordt, iets speelt of niet). `DoorBellen` (zuiver: `stand`, `Keuze`, `Volg`; `DoorBellenTest`),
interface `39c-bellen.js` (prefix `bel`), brug `bellenStaat`/`bellenZet`/`bellenToch`.
- **Keuzes** (`DoorBellen.Keuze`, JSON onder `bellen` in de prefs `player`, mee in backups; voor podcasts en radio samen): `over` (als het belt),
  `gesprek`, `start` (afspelen mag beginnen tijdens bellen), `gelijk` (zelfde volume, standaard aan; uit = `pctOver`/`pctGesprek`
  uit `PROCENT`), `meld` (korte geluiden en "even zachter" van andere apps negeren) en `apps` (doorspelen als een andere app het
  geluid overneemt). De rest staat standaard uit. Ze blijven staan na pauze en stoppen, en een wijziging werkt meteen, ook midden
  in een oproep (`gewijzigd`).
- **Nooit een hapering**: Android 12+ zet spelers met USAGE_MEDIA en USAGE_GAME bij een oproep op stil, en een nieuw volume heft
  dat niet op. De spelers hebben daarom altijd `DoorBellen.GEBRUIK` (USAGE_UNKNOWN: zelfde volume en uitgang als media), ook als
  alles uit staat, zodat een schakelaar midden in een oproep werkt zonder de speler opnieuw te starten. Zet dat nooit terug naar
  USAGE_MEDIA. Wat overblijft: bij het opnemen zet Android zelf alle media een tel of twee op stil (gemeten in de Telefoontest,
  API 35 en 36: `streamVolume`/`portVolume`); dat kan een app niet voorkomen, en het staat in de uitleg. De aanvraag van het geluid zelf (`AudioFocusRequest`) houdt USAGE_MEDIA; de radiowekker houdt USAGE_ALARM en volgt
  de keuzes niet.
- **Volumeknoppen**: tijdens een oproep horen ze bij het gesprek; het fijne niveau blijft staan (`FijnVolume.bevroren`, `kijk`,
  ontdooit vanzelf een seconde na het gesprek). Een stand die Android liet hangen (het geluid werd gewoon gegeven) telt niet als
  oproep (`negeer`), en na een gesprek pakt de speler het geluid niet af van een andere app die intussen speelt.
- **Volgen**: na het verlies van het geluid kijkt `Volg.stap` naar de stand van Android (`AudioManager.getMode`, en
  `TelecomManager.isInCall`). Mag het niet, dan pauzeren en daarna verder: even kwijt = Android geeft het geluid terug, helemaal
  kwijt = zelf opnieuw vragen (`POGINGEN`). Zonder teken van een oproep binnen `WACHT_MS` is het een andere app. Voor eigen geluid
  van Tools (voorlezen, een opname) pauzeert hij (`eigen`), behalve tijdens een oproep.
- **Starten tijdens bellen**: weigert Android het geluid en staat `start` uit, dan zet Java `belVraag` (tijd) in de toestand en vraagt
  de interface één keer (`belVraagKijk`): Nu toch afspelen (`bellenToch`, alleen dit gesprek), Voortaan altijd of instellen.
- **Plekken** (`belBlad`: een blad met de losse schakelaars en Altijd doorspelen/Alles uit in één keer): de tegel in ⋯ van de speler
  (podcast, radio, klaargezet, gepauzeerd, casten), het menu van Radio, de knop Bij bellen van Speler indelen, en de kaarten
  `#ps-bel`/`#ps-belander` op Instellingen van Podcasts → Afspelen → Bellen; register `speler.bel…`. Een oudere app zonder
  `bellenStaat`: alles weg. Tijdens een gesprek kiest Android de uitgang, dus het kan anders klinken; dat staat in de uitleg.
- **Pauze van buiten** (Rene, 23-12-2026: met alles aan ging hij bij een oproep toch op pauze, en Afspelen werkte daarna wel):
  een oortje, de auto of de telefoon zelf stuurt bij een oproep soms een pauze naar de mediasessie, los van het geluid dat
  Android afneemt. `vanBuiten` in beide spelers (pauze, stoppen, oordopjes die wegvallen) vraagt `PauzeBron` wie het was
  (`getCurrentControllerInfo`, vaste woorden) en `DoorBellen.buiten` wat er moet (`Volg.vanBuiten`, zuiver). Zolang het
  overgaat (hooguit `OVER_MS`), tot `WISSEL_MS` na het opnemen en tot `NA_MS` na het ophangen telt de pauze niet als hij mag doorspelen. Midden in
  een gesprek (de knop op het oortje) of zonder oproep pauzeert hij meteen, en gaat hij alleen verder als de stand binnen
  `WACHT_MS` verandert (`Volg.kijk`: er komt een oproep, of er wordt opgehangen). "Het geluid gaat naar de luidspreker" (BECOMING_NOISY) stopt hem altijd meteen: Android stuurt dat een
  tel vóór het oortje verdwijnt, dus pas na `OOR_MS` is te zien of er nog iets op de oren zit; zo niet, dan blijft hij stil.
  Pauzeren in Tools, de melding, de assistent of (podcasts) met de knop van een bedraad oortje telt altijd (`PauzeBron.zelf`).
  `houdSpelend` start een speler die de telefoon stil zette zonder het te zeggen weer, hooguit `HERSTARTS` keer per oproep.
- Over de oproep wordt niets bewaard, geen nummer of naam. In het logboek staat alleen waardoor de speler pauzeerde (soort
  PODCAST of RADIO: "pauze van buiten: bluetooth, tijdens bellen, telt niet", "pauze: geluid kwijt (even)"); met de tijd erbij is daaruit wel af
  te leiden dát er toen gebeld werd (alleen in Renes eigen privé repository). Tests: `DoorBellenTest`, `tests/ui/speler-bellen.test.js`; in de Telefoontest belt
  `tests/telefoon/bellen.sh` de emulator en legt vast of de speler doorspeelt en of Android hem op stil zet (alleen vastleggen).

## Scherm 's avonds zacht (helderheid van de hele telefoon)
Wens van Rene (01-12-2026), zoals Zacht beginnen bij het volume. Instellingen → Weergave, kaart `#st-hh`
(`25c-helderheid.js`, prefix `hh`; brug `helderheid`/`helderheidZet`/`helderheidToestemming`/`helderheidProef`; register
`weergave.helderheid`); Java `Helderheid` (zuiver deel `avond`/`stap`/`waarde`/`minuut`, `HelderheidTest`). Wordt het avond
(de tijden van "De avond" bij Podcasts, `PodcastZacht.avond`; niet meer met het thema mee), dan zet Tools de helderheid van de telefoon één keer laag (`pct`, 1–60% van `max()`: meestal 255, bij sommige
merken meer); Android kan de automatische helderheid niet begrenzen, dus die gaat dan uit. Alleen omlaag; daarna is de
helderheid van Rene (`toegepast` tot de ochtend). 's Ochtends (keuze `terug`, standaard aan, `ochtend`) komt de oude stand
terug als die er nog staat zoals Tools hem zette, en de automatische helderheid die Tools uitzette altijd (tenzij Rene die
zelf al weer aanzette). **Opnieuw zacht na een pauze** (wens van Rene, 09-12-2026: om bedtijd stond het scherm weer hoger): zolang het avond is en al zacht gezet, kijkt een wekker zonder wekken elke `NACHT_KIJK_MS`; stond het scherm `UIT_MS` (een half uur) uit (`uitSinds`, elke keer kijken uit gezien en geen keer gemist: `vorigeKijk`; of de wekker de processor sliep zo lang sinds de vorige keer kijken: `slaapBij`, elapsedRealtime min uptimeMillis, alleen bij de eigen wekker: `pas(c, true)`), dan nog een keer zacht (`nacht`, zuiver; `zetOpnieuw`, alleen omlaag, één keer per pauze, nooit midden in gebruik; in een gesprek telt het scherm als aan; een wekker die er al staat blijft staan als de app start, `plan(c, aan, vanWekker)`). Wat terug moet staat vóór het schrijven in de prefs (`commit`), ook bij Even laten zien (`proef`:
stopt de app tijdens de proef, dan zet `pas` het terug); zonder toestemming blijft het bewaard tot het weer mag. Plannen met
een wekker zonder wekken via `AlarmReceiver` (`Helderheid.ACTION`, op het begin en einde van de avond, ook bij andere avondtijden, het starten
van de app en na een herstart). Vraagt de toestemming
"Systeeminstellingen wijzigen" (`WRITE_SETTINGS`, `Settings.System.canWrite`; Rene geeft die zelf), niet in de Play-versie.
Instellingen in `helderheid` (gaan mee in backups), de toestand van deze avond in `KEY_SKIP`. Logsoort `HELDERHEID` alleen
vaste woorden. Test: `tests/ui/helderheid.test.js`.
