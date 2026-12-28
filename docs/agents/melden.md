# Melden of voorstellen (Melding) en een melding nalopen
<!-- modules:  | paden: kern/java/nl/rene/kern/Melding*.java app/src/nl/rene/tools/*Melding.java web/src/script/89-melden.js -->

Wens van Rene (11-12-2026: "een probleem melden zodat Claude het kan analyseren, zonder screenshots of privégegevens";
dezelfde dag breder: "ook een idee of een suggestie … een verbetering of een uitbreiding").
Scherm `s-melden` (`57-melden.html`, `89-melden.js`, prefix `pm`; Java `Melding`, `FacturenMelding`; brug `melding*`).
- **Openen**: de vaste knop helemaal rechts in de kop van elk scherm (`.nav-meld`, `pmKnoppen`, wens van Rene 11-12-2026;
  telt niet mee in de volgorde van de kopknoppen), lang drukken op de titel (`.hdr h1`) (ook in een losse app: `soloOk`), de rij bovenaan
  Foutrapport en statistieken, of de knop op een factuur (`#fs-melden`) en een leverancier (`#fl-melden`). Het scherm dat
  open was is gekozen; een recent scherm kiezen kan (`pm.spoor`, alleen namen). `PM_ITEM[scherm]` geeft wat daar open is
  (`{soort, id}`); de tool volgt uit de vaste `BACK` (`PM_BACK`: `faNaar` past `BACK` onderweg aan).
- **Soort** (`#pm-soort`, `PM_SOORT`, Java `Melding.SOORTEN`): probleem (standaard), idee, verbetering of uitbreiding. De
  melding zegt `Soort:` en een regel `Voor Claude:` (`Melding.opdracht`): bij een probleem de oorzaak zoeken en oplossen,
  bij de rest eerst een voorstel uitwerken en Rene laten kiezen (zoals de werkwijze: keuzes als beslissingskaart). Het
  foutlogboek gaat standaard alleen bij een probleem mee. Een oudere app zonder `soort` maakt er een probleem van.
- **Inhoud** (`Melding.tekst`): code `M-XXXXX`, versie, toestel, wat Rene schreef (door `Logboek.schoon`), tool, scherm,
  de weg ernaartoe, gekozen tabbladen (alleen namen, `Melding.id`), het foutlogboek van de laatste `LOG_UREN` (opgeschoond)
  en, als Rene het aan laat, de gegevens van de tool **als kenmerken**: een letter + 6 hex van SHA-256 met het zout van
  `facturen/leren.json` (`FacturenMelding.k`; leveranciers = `FacturenLeren.levHash`, dus gelijk aan `lev=` in het logboek
  FACTUURHERKEN). Nooit namen, adressen, domeinen, nummers, bedragen of tekst; `MeldingTest` controleert dat. Een tool op
  slot (`tsVerborgen`) geeft geen gegevens mee.
- **Eerst bekijken**: `meldingMaak` maakt de tekst (eigen draad) en houdt hem in het geheugen (`KLAAR`); de interface toont
  precies die tekst (`#pm-uit`, `textContent`) en Versturen (`meldingStuur`) stuurt precies die naar `melding/<tijd>-<installatie>-<code>.txt`
  van de privé repository (`Statistiek.zet`). Kopiëren kan altijd. Verstuurd = in "Wat de telefoon verliet" en in het
  lijstje Eerdere meldingen (`statistiek` → `meldingen`, gaat niet mee in backups). Logsoort `MELDING` alleen met de code.
- **Facturen** (`FacturenMelding.bouw`, zuiver): kop "Opvallend" met leveranciers die facturen van meer afzenders hebben,
  facturen waarvan de afzender de leverancier tegenspreekt (`FacturenHerken.spreektTegen`), facturen waarvoor de herkenning
  nu iets anders kiest (`FacturenHerken.kies`), en mails met facturen bij twee leveranciers (elke regel één keer); dan "Mogelijk dubbel" (`FacturenMelding.dubbel`: aparte regels in het Dossier van één leverancier met hetzelfde nummer R of bedrag G in dezelfde maand); daarna alle leveranciers
  (soort, vlaggen, aantal, soort naam, herkenning als kenmerken) en de facturen van de leverancier waar het over gaat (of de
  nieuwste). In Facturen → Leveranciers vindt zoeken op een kenmerk (`L` + 6 hex) die leverancier (`faKenmerk`).
- **Issue** (keuze van Rene, 11-12-2026; `MeldingIssue`, `Statistiek.issues`): na Versturen maakt Tools er een issue van in
  dezelfde privé repository (nooit in de openbare repository), met label `melding` en `soort:<soort>`, de kop van de
  melding en wat Rene schreef (zonder de gegevens van de tool en het logboek; die staan in het bestand waar het issue naar
  verwijst). Lukt het issue niet (de sleutel heeft geen recht Issues: lezen en schrijven), dan is de melding wel verstuurd
  en zegt het scherm dat. Eerdere meldingen toont per melding de stand uit de labels (`MeldingIssue.stand`, brug
  `meldingStand` → `onMeldingStand`, één vraag voor de nieuwste 50 issues): Wacht op Claude, `bezig`, `vraag`, `klaar` met
  `versie-X.Y`, of gesloten. Later een eigen server ertussen (meer gebruikers) = een andere bestemming met dezelfde twee
  stappen (`maak`, `lees`).
- **Oppakken** (keuze van Rene: alleen op afroep, als hij het in de chat vraagt; geen geplande taak of GitHub Action):
  koppel `renes-tools-statistiek` (lezen, en voor de stand ook issues schrijven), zoek de open issues met label `melding`
  (of de genoemde code), zet `bezig`, lees het bestand uit de verwijzing. Probleem: oorzaak zoeken, oplossen met een test en
  publiceren. Idee, verbetering of uitbreiding: eerst een voorstel met keuzekaarten in de chat (label `vraag` zolang Rene
  moet kiezen), dan bouwen en publiceren. Klaar: een korte reactie in het issue, labels `klaar` en `versie-X.Y`, en het
  issue sluiten. Niets uit de melding of het issue in de openbare repository.
- **Nalopen** (een agent, als Rene een code noemt): koppel de privé repository `renes-tools-statistiek`,
  lees `melding/*-<code>.txt`, en zo nodig `logboek/` rond die tijd (zelfde kenmerken). Leg de oorzaak in de
  code vast met een test met verzonnen gegevens; noem in de openbare repository (commit, issue, test, wijzigingsregel)
  niets uit de melding, ook geen kenmerken. In het antwoord aan Rene mag een kenmerk wel: hij zoekt het op in de app.
- **Een scherm dat zelf iets meegeeft** (ID-kopie, keuze van Rene 17-12-2026: "velden worden niet goed herkend, kijk zelf"):
  `PM_SCHERM_GEG` in `89-melden.js` legt het vast bij het openen van Melden (`pm.schermGeg`; ID-kopie vergeet alles zodra
  je het verlaat) en stuurt het als `schermGegevens`; `Melding.gegevens` geeft het voor scherm `idcopy` via
  `KernOmgeving.meldingScherm` aan `IdKopieMelding` (zuiver), die alles opnieuw opbouwt uit getallen (afgerond, begrensd) en vaste woorden: per pagina de
  stand, de vlakken en velden (`idCopyMeldGegevens`), wat de app zelf vond (`p.meld`) en de tellingen van de
  tekstherkenning (`IdVelden.tel`, `tel` in het antwoord van `IdCopy.herken`). Nooit de foto of gelezen tekst. Na Versturen is het vastgelegde weg: een volgende melding
  over ID-kopie begint weer vanaf dat scherm.
- **Nieuwe tool die gegevens meegeeft**: een eigen klasse die alleen kenmerken, soorten en aantallen geeft (zoals
  `FacturenMelding`), een regel in `KernOmgeving.meldingTool`, de naam in `PM_TOOLS`, eventueel `PM_ITEM` voor zijn detailscherm, en
  een test die nakijkt dat er niets leesbaars in staat. Tests: `MeldingTest`, `tests/ui/melden.test.js`.
