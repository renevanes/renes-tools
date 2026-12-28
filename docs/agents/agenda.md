# Agenda
<!-- modules: agenda | paden:  -->

Agenda (schermen `s-agenda`, `s-agafspraak`, `s-agaset`; `web/src/script/76-agenda.js`, `Agenda*.java`) is een eigen agenda
op de telefoon: dag, week, maand en lijst, met ISO-weeknummers. De week begint op de dag uit Regio en taal (`weekStart`).
Zoeken kijkt in alle afspraken, ook van jaren geleden.
- **Eigen afspraken** staan in `agenda/agenda.json` (mee in Alle appgegevens, niet in de Android-backup). De weergave, de
  standaardagenda en uitgezette agenda's staan in het instellingenbestand `agenda`.
- **Google** gaat alleen via de agenda van de telefoon (`CalendarContract`, lezen en schrijven). Tools praat niet met Google.
  Zet Rene een afspraak in een Google-agenda, dan stuurt de agenda-app van de telefoon hem naar Google. Dat staat zichtbaar
  op het scherm. Een afspraak zonder agenda blijft alleen in Tools. Haalt Bijwerken een gekoppelde afspraak niet meer op,
  dan blijft de kopie in Tools staan, zonder koppeling.
- **Synchroniseren met Google** (wens van Rene 27-11-2026: één of twee kanten op, alles instelbaar en in te zien; scherm
  `s-agsync` via Agenda → Instellingen, `76b-agenda-sync.js`; Java `AgendaSync` (ronde, conflicten), `AgendaSyncRegels`
  (zuiver: instellingen, wie wint, bereik, herkennen; `AgendaSyncTest`), `AgendaSyncJob` (job 4901, periodiek of uit; plannen via `App.plannen`, de ronde met de hand via `Doorwerken`)). Ook
  dit gaat alleen via `CalendarContract`, naar één gekozen agenda (`kal`, met `kalAccHash`/`kalNaam` om hem na een nieuwe
  telefoon terug te vinden; het account (vaak een e-mailadres) alleen als controlegetal, `AgendaSyncRegels.accountHash`; eerst op `kalGid`, het `_SYNC_ID` van de agenda). Instellingen in `agenda` → sleutel `sync` (gaat mee in backups): `richting` uit/naar/van/beide,
  `elke` (minuten, 0 = met de hand), `open`, `laden`, `googleNu` (`ContentResolver.requestSync`, geen extra toestemming),
  `terug`/`vooruit` (dagen, -1 = alles), `wissen` naar/van/beide/nooit, `conflict` vragen/tools/google, `rem`
  (veiligheidsrem: meer verwijderingen in Tools dan dit wacht op Rene: Toch verwijderen of In Tools houden), `meld`.
  Toestand van deze telefoon in `agenda_sync` (`PREFS_SKIP`): `laatst`, `log` (hooguit 20 rondes, alleen aantallen en
  foutcodes), `conflicten`, `kalKey` (id|controlegetal van het account), `zone`. In `agenda` → `syncWeg`: afspraken die in Tools weg of
  losgemaakt zijn en in Google bleven (`{e, g}`, niet opnieuw ophalen; gaat mee in backups).
  Een gekoppelde afspraak heeft `kalender` = de gekozen agenda, `ext` en `sync: {t, g, gid}` (vingerafdruk van Tools en
  van Google na de vorige ronde in de vorm van Tools, `AgendaSyncRegels.vorm`/`vinger`, en het `_SYNC_ID` van Google);
  zo ziet een ronde welke kant veranderde (`besluit`; niets veranderd sinds de vorige ronde = niets schrijven). `sync:
  {vers: true}` = net gekoppeld met een conflict dat open staat. `lokaal: true` = Rene koos Alleen in Tools: doet niet mee.
  Herhalingen die Tools niet precies kan tonen (`complex(rrule, dag)`, of met een uitzondering of EXDATE: `ingewikkeld`)
  raakt een ronde niet aan en `agendaBewaar` weigert ze te overschrijven. De eerste ronde op een telefoon (andere
  `kalKey`) houdt een koppeling alleen als het `_SYNC_ID` (of titel, dag en tijd) klopt, koppelt anders opnieuw in plaats
  van dubbel te zetten, wacht bij een lege agenda (`leeg`) en telt in die ronde niets als verdwenen. Verdwenen afspraken
  (ook op `_SYNC_ID` gezocht, `AgendaCal.opGid`) gaan altijd langs de veiligheidsrem; een afgekapte lezing telt niets
  als verdwenen. `AgendaCal.schrijf`/`wis` raken alleen een afspraak in de eigen agenda aan. `agendaBewaar` werkt `sync` bij als hij zelf naar de gekozen
  agenda schrijft (anders ziet de volgende ronde een conflict); `agendaWis` volgt `wissen`. Hele ronde onder het slot van
  `AgendaStore`. Logsoort `AGENDA` alleen met aantallen en vaste woorden. Tests: `tests/ui/agenda-sync.test.js`.
- **Verjaardagen** (issue #72; `Birthdays`, zuiver deel `inAgenda`/`opDag`/`dubbel`/`vind`): een eigen agenda Verjaardagen
  uit Contacten (READ_CONTACTS, die Tools al heeft), alleen weergave: niet in `agenda.json` en niet naar Google. `agendaToon`
  en `agendaZoek` voegen ze als afspraken van een hele dag toe (id `v<hash>_<JJJJMMDD>`, kalender `verjaardagen`; bij een
  lang bereik per persoon alleen de eerstvolgende), 29 februari in een gewoon jaar op 28 februari, niet vóór het
  geboortejaar. Staat dezelfde verjaardag al in een agenda op de telefoon (hele dag, die dag, naam in de titel, zoals de
  verjaardagsagenda van Google), dan niet twee keer. Aan/uit: `agenda` → `verjaardagen` (standaard aan, `#ag-jarig`,
  `agendaZet({verjaardagen})`, `agendaStaat().jarig`). Een tik opent geen bewerkscherm maar een menu met Open in Contacten
  (`agJarig`, `agNaarContact`). Test: `tests/ui/verjaardagen.test.js`, `AgendaTest`.
- **Assistent**: bron `agenda` staat standaard uit (`srcDefault`). Aan zetten kan bij Agenda → Instellingen of bij
  Assistent → Gegevens; de assistent zet hem niet zelf aan. Een afspraak van de assistent ("zet … in mijn agenda",
  "maak een afspraak …") gaat na Rene's tik rechtstreeks in de Agenda van Tools via `agendaBewaar` (`aiAgBewaar` in
  `61b-opdracht-geven.js`), in de agenda die hij op de kaart kiest (standaard de standaardagenda); alleen een app zonder
  `agendaBewaar` opent nog de agenda-app (`aiCalendarAdd`). `Agenda.gaatOver` is onwaar bij een opdracht om iets te zetten.
