# Radiogids (eerder, nu en hierna per zender; uitzendingen; terug in de opname)
<!-- modules: radio | paden:  -->

Wens van Rene (19-12-2026: bij Radio de programmering zien, per favoriet wat er nu is, hierna komt en eerder was, en daarheen
kunnen wisselen). Zelf een weekschema invullen wilde hij niet. Op Radio het tabblad **Gids** (`#rd-p-gids`, `gdLijst`: je
favorieten met "Nu: … · daarna …", in pagina's); een tik opent de zenderpagina `s-radiogids` (`14b-radiogids.html`,
`08b-radiogids.js`, prefix `gd`, `radiogids.css`; `ui-later`, `uiLaterScherm` in `gdEnter`). Ook via ⋯ bij een favoriet,
het menu van Radio en het menu ⋯ van de speler (`gdOpen(zender)`). Java `RadioGids` (zuiver, `RadioGidsTest`) en
`radioGids*` in `PlayerBridge`. Niet in de Play-versie (`gdKan`; dan ook geen tabblad Gids).
- **Zenderpagina**: een kaart met de zender, wat er nu is en hierna komt, en Live luisteren of Terug naar live
  (`gdLiveKaart`); tabbladen Programma's (als er een gids is), Uitzendingen (bij een soort met Omny) en Opname.
- **Programma's** (`radioGidsDag(naam, url, vraag)` → `onRadioGidsDag`, `gdDagRender`, in pagina's vanaf het programma van
  nu): eerder, nu (gemarkeerd) en straks (niet aan te tikken). Een eerder programma: vanaf het begin in de opname (als dat
  erin past), de hele uitzending (NPO) of de uitzendingen van Omny met dezelfde naam (`gdOmnyBij`); één mogelijkheid = meteen,
  meer = een menu (`gdProg`). De bron staat eronder.
- **Bronnen**: NPO Radio 1 (`SOORTEN`, kolom site): `npoGids` leest `__NEXT_DATA__` van nporadio1.nl/gids (alleen vandaag,
  10 minuten in de cache) en `npoUitzending` de mp3 van een uitzending (`radioGidsUitzending` → `onRadioGidsUitzending`, speelt
  in de speler van Podcasts). Alle andere zenders: **Oorboekje** (oorboekje.nl, door vrijwilligers bijgehouden; keuze van Rene,
  19-12-2026, met een mail aan de maker om toestemming; zegt de maker nee, dan gaat het eruit): `oorZenders` (de startpagina,
  een dag in de cache), `oorKies` (dezelfde naam zonder wat tussen haakjes staat, hooguit met formaat of bitrate erachter, `NAAM_ACHTER`: een themakanaal is een andere zender; anders de naam van de soort, BNR = BNR Nieuwsradio) en `oorDag` (de pagina van
  de zender, `data-begin`/`data-eind` in seconden; hooguit eens per dag, of eerder als de gids op raakt, maar niet vaker dan eens per uur). Ophalen gaat per site één tegelijk (`OOR_SLOT`, `NPO_SLOT`), een zender die al vraagt wacht niet nog eens (`GIDS_WACHT`), een site die niet antwoordt wordt `GIDS_PAUZE_MS` overgeslagen, en de cache gaat via een .tmp-bestand. Zender niet gevonden =
  `geen`. Nooit bnr.nl lezen (Cloudflare, en de voorwaarden van BNR verbieden het; robots.txt sluit ook Claude uit).
- **Eerdere dagen** (wens van Rene, 22-12-2026: gisteren en tot een week terug): boven de programma's een keuzelijst
  (`#gd-d-dag`, `gdDagOpties`/`gdDagKies`; Vandaag, Gisteren, dan de dag) tot `GD_DAGEN` = `RadioGids.DAGEN_TERUG` (7).
  `radioGidsDatum(naam, url, terug, vraag)` (`radioGidsDag` = terug 0): `RadioGids.gidsDag` (een dag van Oorboekje loopt
  van 06:00 tot 06:00, die van de NPO vanaf 00:00), Oorboekje `/<zender>/dd-mm-jjjj` (`oorDagPad`, één keer ophalen,
  `oor-<slug>-<jjjjmmdd>.json`), NPO `/gids/jjjj/mm/dd` (`npoDagPad`, 6 uur in de cache); na een week weg (`gidsOpruimen`).
  De dagen (en dus de namen in de keuzelijst) geeft Java (`radioGidsDagen`, `gdDagen`, per minuut bewaard): klopt de `datum` van
  een bewaarde dag niet meer, dan vraagt de interface hem opnieuw. Een app zonder `radioGidsDatum`/`radioGidsDagen` toont
  alleen vandaag. In de interface heeft elke dag een eigen sleutel (`gdDk`).
- **Uitzending afspelen** (Omny): `gdOmnyZoek` vraagt de uitzendingen van het programma met dezelfde naam (`gdOmnyBij`,
  programma's per soort in `gd.oPer`, ook buiten de zenderpagina via `gdOmnyPer`) en `gdOmnyKies` neemt wat gezet is na het
  begin van de eerste keer dat het die dag uitgezonden werd tot zes uur na het einde van die dag, hooguit een etmaal na die
  eerste keer (een herhaling 's avonds hoort bij de uitzending van overdag); één = meteen spelen, meer = kiezen, geen =
  melding (nog niet online of niet gevonden) met Uitzendingen van …. `gdOmnyPer` wacht hooguit een minuut op antwoord.
- **In de speler** (wens van Rene, 22-12-2026): bij de radio een ingeklapte kaart Gids (`#pl-gids`, pas gemaakt door `gdSpelerKaart` als de zender een gids heeft: telgrens,
  `gdSpeler(m)` vanuit `plRender`, alleen als de grote speler open is (`plIsOpen`) en niet bij casten; standaard dicht,
  open/dicht in store `plGids`; in de kop "Nu: …", open pas de lijst en de programma's van Omny) met dezelfde dagkeuze (`#pl-gids-dag`, `gdSpelerDag`) en
  lijst (`gdDagLijst`, pagina's `plg`); een programma tikken = `gdProg(p, zender, gids)`, zoals op de zenderpagina.
- **Opname**: speelt de zender met de buffer (`rdState.shift`), dan snelle keuzes `GD_TERUG` (5 min tot 3 uur, alleen wat in
  de opname past, `gdTerugMax`) via `radioShiftTo(seconden)`. Hoe groot de buffer is kiest Rene daar (`bufferMin` in `radio`,
  `BUFFER_MIN` 30–180, standaard 60; `RadioGids.bufferBytes`, 16–400 MB, onbekende bitrate = 192 kbps, hooguit de helft van de
  vrije ruimte via `bufferPast`, in `RadioService.bufferGrootte`).
- **Omny** (BNR): `radioGidsOmny` haalt via `WebHaal.haal` de programma's van het netwerk "Live opgenomen" of de uitzendingen
  van één programma (`omnyProgrammas`, `omnyClips`, 20 minuten in `cache/radiogids/`).
- Alles van buiten (namen, teksten) is tekst van buiten (`esc`, `translate="no"`). Logsoort `RADIO` alleen de soort fout.
  Nieuwe soort zender met een eigen bron = een regel in `SOORTEN`.
- Tests: `tests/ui/radiogids.test.js`; Java: `RadioGidsTest`.
