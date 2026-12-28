# Privacy, foutlogboek, statistieken en diagnose
<!-- modules:  | paden: kern/java/nl/rene/kern/Logboek.java kern/java/nl/rene/kern/Statistiek.java kern/java/nl/rene/kern/Diagnose.java app/src/nl/rene/tools/Afsluiting.java kern/java/nl/rene/kern/Weergave*.java kern/java/nl/rene/kern/BeeldControle.java tools/logboek/* -->

- **Privacy**: backups en exports bevatten alleen Rene's eigen gegevens en gaan naar plekken die hij zelf kiest.
  Geen meelezen van andermans berichten of meldingen voor toezicht, geen OSINT op contacten.
  Ook **Statistieken voor verbeteringen** (`Statistiek.java` in de kern, met `Logboek`, `Diagnose` en `Melding`; wat ze van Tools nodig hebben staat in `KernOmgeving`, Instellingen → Foutrapport en statistieken) volgt dat: het
  gaat alleen naar de privé GitHub-repository die Rene zelf instelt. Het staat standaard aan, maar zonder ingestelde repository en sleutel gaat er niets weg. Erin mogen alleen
  tellingen en versies: per vaste logsoort (`App.log`-naam zoals BACKUP) een aantal, en bij een vastloper het soort fout en
  de plek in de eigen code. Nooit foutteksten, namen, nummers, berichten, bestandsnamen, adressen of locaties
  (`StatistiekTest` controleert dat). Iets toevoegen aan het rapport = eerst Rene vragen en de test uitbreiden.
  **Scherm Foutrapport en statistieken** (`s-setcrash`, wens van Rene 26-11-2026): een overzicht ("Wat er vanzelf gaat",
  `fcRender`, met Alleen via wifi) en rijen naar eigen schermen: Bestemming (`setcrashdoel`, met Verbinding testen:
  `Statistiek.test`, een klein bestand in `verbinding/`), Foutlogboek (`setcrashlog`), Statistieken (`setcrashstat`),
  Diagnose (`setcrashdiag`), Foutrapport op deze telefoon (`setcrashrap`) en Wat de telefoon verliet (`setcrashweg`).
  Rene's keuzes staan in `FoutInstellingen` (instellingenbestand `foutrapport`, gaat mee in de backup; `FoutInstellingenTest`,
  `tests/ui/foutrapport-overzicht.test.js`): statistieken elke dag/week/maand, het tempo van het foutlogboek (snel/uur/dag),
  alleen via wifi (`netOk`, taak `NETWORK_TYPE_UNMETERED`), diagnose vastleggen aan/uit en hoe lang bewaren. De toestand
  en de sleutel blijven in `statistiek` (gaat bewust niet mee). Nieuwe keuze = `FoutInstellingen.normaal`/`standaard`, het
  scherm, `fcRender`, de testbrug (`_fout`) en het register (`58-instellingen-register.js`).
  **Foutlogboek** (`Logboek.java`, scherm Foutrapport en statistieken → Foutlogboek; `LogboekTest`, `tests/ui/logboek.test.js`): wens
  van Rene, zodat Claude kan meezoeken. Wat nieuw is in het logboek (`App.log`, crash.log) gaat een paar minuten later,
  hooguit eens per uur (na een melding over iets wat misging, `Logboek.probleem`, hooguit eens per kwartier; CRASH altijd
  na een paar minuten; job 4312 via `Care`), opgeschoond (`Logboek.schoon`: e-mail, telefoon-,
  rekening- en lange nummers, sleutels, adressen, paden, bestandsnamen, IP, postcodes, de inhoud achter een
  JSONException, regels langer dan `MAX_REGEL`; lineair, getest op snelheid) naar de map `logboek/` van dezelfde privé
  repository; standaard aan zodra repository en sleutel er zijn, niet in de Play-versie. Een fout in een logregel noteer
  je met `AppData.safeMsg(e, …)` of de klassenaam, niet met `+ e` (Android zet de gelezen tekst in een JSONException). `schoon` is een vangnet, geen vrijbrief: een `App.log`-regel bevat nog steeds geen namen, nummers,
  berichten of bestandsnamen. Lukt bewaren of plannen niet en gaat de app gewoon door, gebruik dan `App.misLog(c, soort, "vaste
  woorden", e)` in plaats van een lege `catch`: één regel per soort tot de app opnieuw start, met alleen de soort fout. Nieuw soort gegevens dat erdoorheen kan glippen = een patroon in `schoon` en in de test.
  Zet in een melding over iets wat misging ook de reden, in vaste woorden uit de code (zoals `FacturenRun.reden`): anders
  kan wie het logboek naloopt (zie "Foutlogboek nalopen") er niets mee. Woorden die "misging" betekenen staan in `Logboek.MIS` en precies zo in
  `tools/logboek/analyse.py` (`tests/logboek` vergelijkt ze).
  **Waarom de app stopte** (wens van Rene, 03-12-2026: een vastloper 's nachts stond niet in het logboek; `Afsluiting.java`,
  `AfsluitingTest`): het logboek ziet zelf alleen fouten in de eigen Java-code. Bij elke start (hoofdproces, na ontgrendelen)
  zet `Afsluiting.meld` wat Android sinds de vorige keer bijhield (ApplicationExitInfo, Android 11+) in het logboek: niet
  meer reageren met de plek op de hoofddraad (`hoofddraad`: alleen klassen, methoden en regelnummers), vastgelopen buiten
  Java, weinig geheugen, door Android of de gebruiker gestopt; in beeld als CRASH, de rest als AFSLUITING, opruimen op de
  achtergrond geteld in één regel, hooguit eens per `SAMEN_MS` (6 uur; op sommige dagen gebeurt het tientallen keren). Tussen haken staat wat Android zelf noemt (`toelichting`: alleen losse woorden van letters, en de
  vaste vorm "o-kill 40": de telefoon (OPPO, ColorOS) ruimde de app zelf op). Of Tools toen stil stond, zegt de stand die Tools steeds aan Android meegeeft
  (`Stand`, `setProcessStateSummary`: in beeld of niet en sinds wanneer, en wat er liep: `Afsluiting.LOOPT`); het
  belang van Android zegt dat niet, want door de meldingenlezer telt Tools altijd als voorgronddienst. Liep er
  iets (behalve een VPN, die telt apart), of was Tools in beeld, dan een eigen regel. Nieuwe voorgronddienst = een regel in `LOOPT`, starten met `Fg.start` en
  `Afsluiting.loopt(this, false)` in `onDestroy` (`AfsluitingTest` bewaakt dat); ook een lange taak meldt zich zo (`AllBackupJob`, `WaBackupJob`, `FacturenJob`). De eerste keer kijkt hij `EERSTE_KEER_MS` terug; het ijkpunt en de telling staan in `statistiek`.
  **Weergave** (soort WEERGAVE): reageert de WebView niet meer (`WeergaveBewaking` in de kern, Android 10+; een eigen klasse zodat
  MainActivity op oudere Android niets laadt wat daar niet bestaat), dan een regel (met het scherm, `Android.schermNu`, en of de
  brug bezig was, met de plek in de code), en blijft dat zo terwijl het venster de
  focus heeft, dan start hij na `HERSTART_MS` (30 s: een lange brugaanroep houdt de pagina ook even vast) opnieuw. Elk
  venster met een WebView vangt `onRenderProcessGone` (het weergaveproces is gedeeld). Na terugkomen (`onWindowFocusChanged`,
  `beeldKijk`) kijkt de app of er binnen `BEELD_WACHT_MS` een beeld komt; zo niet en reageert de pagina wel (dus niet
  gewoon druk), dan tekent hij opnieuw (de WebView even onzichtbaar, `onWeergaveTerug` in de interface) en zet hij in het
  logboek wat er gebeurde. Een afdeklaag die dan nog ligt, gaat via `coverOff` weg (met het slotscherm als dat moet).
  **Leeg scherm** (wens van Rene, 04-12-2026: de losse app Podcasts bleef na opnieuw openen soms helemaal zwart, zonder
  regel in het logboek; `leegKijk`, `BeeldControle`, Android 8+): `LEEG_WACHT_MS` na opstarten, terugkomen en de focus
  terugkrijgen kijkt de app wat er echt op het scherm staat (PixelCopy van het deel met de WebView, verkleind, alleen in
  het geheugen). Is dat overal één kleur (`BeeldControle.egaal`) terwijl de pagina wel tekst toont (`LEEG_TEKST_JS`: het
  open scherm of de grote speler, geen zichtbare video), dan: een afdeklaag die nog ligt weg, anders opnieuw tekenen, en
  helpt dat niet, het venster opnieuw opbouwen (`recreate`, hooguit eens per `LEEG_HERBOUW_PAUZE_MS` per losse app en voor
  de app zelf; niet zolang er werk loopt: `leegWerkLoopt`). Niet met FLAG_SECURE (Bankzaken e.d.), zonder focus of met het
  scherm uit. Elke stap staat in het logboek (soort WEERGAVE, vaste woorden), met wat er te zien was: geen beeld, of effen
  zwart/wit/achtergrondkleur (`BeeldControle.kleurSoort`). PixelCopy ziet wat de app aan zijn venster gaf: blijft het
  scherm zwart zonder zo'n regel, dan zit het waarschijnlijk buiten de app (het systeem toonde het venster niet).
  De regel noemt ook het scherm en de stand van de pagina (`LEEG_STAND_JS`/`leegStand`: dekking, of er na de schermwissel geen beeld kwam: "infaden hing", zichtbaar):
  dekking 100% en "infaden klaar" = de pagina is in orde, dus het zit erbuiten (de WebView toont het niet). **Infaden** (24-12-2026): een
  schermwissel begint nooit vanaf dekking 0 (`scrin` in `stijl.css`): tekent de WebView na het eerste beeld niets meer, dan
  bleef het hele scherm leeg terwijl de tekst er stond. `schermKlaar` (`02-kern.js`) breekt het infaden na `SCHERM_KLAAR_MS`
  af, en ook bij `onWeergaveTerug`. Een nieuwe animatie van een heel scherm houdt zich daaraan.
  Tests: `BeeldControleTest`, `WeergaveTest`, `tests/ui/leeg-scherm.test.js`.
  **Diagnose** (`Diagnose.java`, scherm Foutrapport en statistieken → Diagnose; `DiagnoseTest`, `tests/ui/diagnose.test.js`) is
  de centrale plek voor wat wél inhoud bevat en nodig is om een probleem na te zoeken (bijv. de gelezen tekst van een
  rekening): een tool roept `Diagnose.leg(ctx, "tool", "Wat", tekst)` aan (interface: `Android.diagnoseLeg`). Alleen in
  het geheugen (hooguit `MAX` stukken, weg als de app stopt; nooit in een bestand, het logboek, de statistieken of een
  backup). De telefoon verlaat het alleen als Rene een stuk kopieert of na een vraag verstuurt, of als hij Vanzelf sturen
  aanzette (standaard uit, aanzetten vraagt eerst); versturen gaat via `Statistiek.zet` naar de map `diagnose/` van
  dezelfde privé repository, en het scherm toont wat er wegging (tijd, tool, omvang). Een stuk van een tool op slot is
  pas na dat slotscherm te bekijken: Java geeft per stuk `dicht` (`Diagnose.dicht`) en weigert dan tekst, kopiëren en
  versturen; na het slotscherm geeft `diagnoseVrij` (met `toolSlotNeem`) alleen dat ene stuk vrij, tot de app uit beeld gaat (`diagVrij`). Geen geheimen vastleggen (wachtwoorden, sleutels, een betaallink).
  Een agent leest de mappen `diagnose/` en `logboek/` alleen als die repository aan de sessie gekoppeld is, en neemt er niets uit over
  in de openbare repository (geen echte brieven in tests, issues of commits).
  VPN-sleutels en wachtwoorden blijven versleuteld (`Secure.deviceKey`, AES-GCM) en buiten Android-backups.
  Alleen "Alle appgegevens" (`AppBackup`/`AppData`, terugzetten na herinstallatie) neemt ze mee, en alleen binnen het
  versleutelde archief (.rtb, wachtwoord van de backup); bij terugzetten worden ze opnieuw versleuteld met de sleutel van
  de nieuwe installatie. Alle gegevens van elke tool gaan **standaard mee** in de backup; zie "Backups: elke tool doet mee".

## Foutlogboek nalopen (Logboek-analyse)
Wens van Rene (24-11-2026: "Laat logs automatisch pushen en analyseren"). De telefoon zet het opgeschoonde foutlogboek
vanzelf in `logboek/` van de privé repository (zie "Foutlogboek" bij Privacy). Wie het naloopt (het wekelijkse onderhoud,
stap 8, of een agent op verzoek van Rene; een eigen dagelijkse taak wilde Rene nu niet) koppelt die repository **alleen
met leesrechten** en draait `python3 tools/logboek/analyse.py <map> --sinds <laatst geanalyseerd>`.
- **Waar het verder gaat:** het issue "Logboek-analyse: logboek" (label `logboek`) noemt per ronde het laatst
  geanalyseerde bestand (alleen de tijd uit de naam, bijv. `2026-11-24T142715Z`).
- **Wat eerst:** vastlopers (CRASH, DRAAD), dan nieuwe problemen, dan wat aanhoudt in de nieuwste versie. Wat al door een
  andere agent wordt opgelost (een recente commit, branch of open pull request over hetzelfde onderdeel) niet dubbel doen.
  Is een melding te vaag om op te lossen, maak de logregel dan eerst beter (de reden in vaste woorden) en publiceer dat.
- **Openbaar alleen** soort, kenmerk en plek in de code (`--openbaar`), aantallen en versies. Nooit de tekst van
  een melding, namen (ook niet van leveranciers of bronnen), installatie-id's of iets uit `diagnose/` in een issue,
  commit, test of wijzigingsregel.
