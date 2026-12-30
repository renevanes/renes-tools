# Signalen (bronnen volgen, één inbox, melden per bron)
<!-- modules: signalen | paden:  -->

Signalen (schermen `s-signalen`, `s-snitem`, `s-snset`, `s-snbron`; `web/src/script/79-signalen.js`, `Signalen*.java`) loopt
bronnen na op iets nieuws en zet dat in één inbox. Soorten (`Signalen.SOORTEN`): een webpagina met trefwoorden (`web`,
sjabloon: A Seal) en bronnen uit Tools zelf (`agenda`, `nieuws`, `facturen`, `notities`, `taken`, `github`, `beveiliging`, `pakketten`, `verjaardagen`, `whatsapp`; van elk hooguit één).
Wens van Rene: een centrale plek voor gebeurtenissen; taken uit de mail volgen nog (issue "Signalen: vervolg").
- **Ophalen alleen in Java**, via `WebHaal.haal` (basis) (alleen https naar openbare sites, begrensd in tijd en grootte, ook bij
  doorverwijzingen); geen dienst ertussen. `SignalenScan` haalt de pagina van de bron, `Signalen.links` haalt er de links
  naar dezelfde site uit (één doorloop zonder zoekpatronen, begrensd; niet uit script, style of commentaar) en
  `Signalen.nieuw` kiest wat nog niet gezien is en bij de trefwoorden past (linktekst of het laatste stuk van het adres;
  zonder trefwoorden alles). Hooguit `MAX_PER_SCAN` nieuwe per ronde; van elk haalt hij de pagina zelf op voor titel, tekst
  (`Nieuws.paginaKop` en een stuk rond het trefwoord) en de datum (`Signalen.datum`: Nederlandse datums en tijden, zuiver).
- **De eerste scan meldt niets**: wat er al staat komt wel in de inbox (`eerste`). Een ander adres of andere trefwoorden
  = opnieuw beginnen (`Signalen.opnieuw`). Hetzelfde adres via twee bronnen is één item (`itemId`).
- **Melden** (`SignalenScan.meld`, beslissing in `Signalen.wijze`, zuiver): per bron `direct`, `overzicht` (één melding per
  dag op het gekozen moment) of `inbox` (geen melding); stille uren houden meldingen vast tot erna, behalve van een bron
  met `belangrijk`. "Later herinneren" geeft altijd een eigen melding op dat moment. Na `FOUT_MELDEN` mislukte scans achter
  elkaar één melding dat de bron niet meer werkt. Kanaal `signalen` (ook in `NotifCenter.KINDS`); een tik opent
  `signalen:<item>` of `signalen-bron:<bron>` (`openTool`).
- **Plannen** (`SignalenJob`, job-id's 4801–4804): per bron elk uur tot elke week (`Signalen.ELKE`, standaard 6 uur, alleen
  via wifi), na een fout eerder opnieuw; een eigen taak zonder internet voor het moment van melden.
- **Tekst van een website is gegevens**: in de interface altijd `esc`/`textContent`, een adres alleen via
  `Android.openUrl`; de samenvatting (`signalenAi`) is een losse vraag via `LocalAi.privateChat` (geen geheugen, acties of
  opgeslagen gesprek) en het antwoord staat er als tekst. In het logboek (soort `SIGNAAL`) alleen aantallen en vaste
  woorden, nooit adressen, titels of trefwoorden (`SignalenTest` bewaakt dat).
- **Acties** vanuit een bericht blijven binnen de eigen tool (ook als losse app): in de agenda zetten gaat via
  `Android.agendaBewaar` (de standaardagenda), een notitie via `notesGet`/`notesSaveNow`, voorlezen via `spText`.
  "Open in …" bij een bericht uit Tools gaat via `openTool` in een eigen hulpfunctie (`snNaarTool`).
- **Opslag**: `signalen/` (`bronnen.json` met de instellingen, `items.json`, `toestand.json`) gaat mee in "Alle
  appgegevens", niet in de Android-backup. `items.json` gaat niet mee in de leesbare Toolgegevens (`ToolData.keepFile`):
  er kunnen afspraken en lijstpunten uit andere tools in staan. De instellingen staan (nog) niet in het register voor de assistent (`SET_EXCLUDE`).
- **Bronnen uit Tools zelf** (`SignalenIntern`, zuiver per soort, `kandidaten` haalt de gegevens erbij): Agenda (afspraken
  die binnen `vooraf` uur beginnen, uit `AgendaStore` en de agenda's van de telefoon die in Agenda aan staan; kijkt altijd
  elk uur en het venster is één ronde ruimer, zodat niets tussen twee rondes door valt; een afspraak die al begonnen is
  wordt niet meer gemeld: `verloopt`), Nieuws
  (artikelen uit `Nieuws.lijst` waarvan titel of begin bij de trefwoorden past; de scan roept eerst `Nieuws.ververs` aan,
  dus het nieuws wordt dan ook op de achtergrond opgehaald), Facturen (wat de afgelopen 30 dagen in het dossier kwam),
  Notities (lijsten met open punten die `dagen` dagen niet zijn aangeraakt) en taken (de backup, facturen ophalen en
  Toiletten bijwerken die de afgelopen 3 dagen mislukten). Signalen leest alleen; het verandert in die tools niets.
  Alleen `web` en `nieuws` hebben internet nodig (`Signalen.lokaal`): de andere lopen mee in de taak zonder internet.
  De eerste keer melden Agenda en taken wel, de rest niet (`Signalen.eersteStil`). `gezien` bevat bij deze soorten de
  id's van de berichten.
- **Verjaardagen** (soort `verjaardagen`, `SignalenIntern.verjaardagen`, uit `Birthdays.alle`): op de dag zelf "Vandaag
  jarig" en met `dagenVooraf` (0, 1, 3 of 7, standaard 1) een bericht van tevoren; pas vanaf `JARIG_UUR` (7 uur, app-zone),
  elk uur, zonder internet, ook de eerste keer gemeld. `open` = `contact:<lookup>` (`snDoel`/`snNaarTool` openen dan het
  contact). De interface biedt de soort alleen aan als de app hem kent (`signalenStaat().soorten`).
- **Publiceren en tests** (soort `github`): runs op main die de afgelopen 3 dagen mislukten (`SignalenIntern.github`, uit
  `GithubStatus.overzicht`), met een link naar de run; internet nodig, standaard elk uur, ook via mobiele data als Rene dat kiest.
- **Een tool op slot** (Extra ontgrendelen): een bericht heeft `tool` (`Signalen.tool`). Staat die tool of Signalen zelf
  op slot, dan staat er geen inhoud in de melding (`ToolSlot.aan`), geeft Proef alleen het aantal en toont de inbox het
  bericht zonder inhoud (`snDicht`, `tsVerborgen`). Een tik vraagt het slotscherm van die tool (`tsVraag`) en toont daarna
  alleen dat ene bericht, tot je het verlaat (`sn.vrij`); je blijft in Signalen. Een nieuw scherm dat berichten toont,
  houdt zich daaraan. "Open in …" opent alleen de bestemmingen die Signalen zelf zet (`snDoel`): `items.json` kan uit
  een backup komen.
- **Nieuwe soort bron** (bijv. mail): een naam in `Signalen.SOORTEN` met zijn regels in `normaal`, `lokaal`, `eersteStil`
  en `tool`, een functie in `SignalenIntern` die berichten aanlevert, de velden op `s-snbron` (`snbRender`), `SN_SOORTEN`,
  de testbrug en tests; gezien, melden, later en de inbox werken dan vanzelf.
- **Op het startscherm** (wens van Rene, 09-12-2026): een regel Signalen in het overzicht (`HE_OV`, `per.signalen` in
  `renderDash`) met alleen aantallen nieuw en open (`signalenKort`, licht: geen berichten zelf), uit te zetten in Startscherm
  aanpassen → Overzicht, weg als Signalen op slot staat (`homeDicht`); een tik opent Signalen. Test: `startscherm-aanpassen.test.js`.
- Tests: `tests/ui/signalen.test.js`; Java: `SignalenTest`.
