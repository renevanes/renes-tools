# Java: threads, doorwerken, plannen en de brug
<!-- modules:  | paden: app/src/nl/rene/tools/*.java kern/java/* web/src/script/01-testbrug.js tools/check-bridge.py -->

- **Java 8-bron, minSdk 33, targetSdk 36.** API's die nieuwer zijn dan 33 altijd achter `Build.VERSION.SDK_INT >= …`.
- **Geen anonieme inner classes** en **geneste classes altijd `static`** (ook enums en `LruCache`-subclasses): D8 crasht er
  anders op. Lambda's mogen wel. Controle na het bouwen:
  `for f in build/classes/nl/rene/{tools,kern}/*.class; do javap -v "$f" | grep -q "<no name>" && echo ANON $f; done`
  (een geneste klasse die een generieke interface doet, zoals `DnsWachtTunnel$Antwoord` met `DnsResolver.Callback<byte[]>`,
  geeft hier ook een treffer door de parameters van de overbrugmethode: die is niet anoniem)
- **Achtergrondthreads vangen `Throwable`**: een ongevangen fout op een thread laat de hele app stoppen. Gebruik
  `new Thread(App.veilig(() -> …), "naam")` (de fout komt als soort DRAAD in het foutlogboek), of vang `Throwable` in de
  lambda of de aangeroepen methode; heeft de interface een terugroep nodig, geef die mee: `App.veilig(werk, naFout)`.
  `DraadVeiligTest` bewaakt elke `new Thread(…, "naam")` (executors zonder eigen ThreadFactory en `HandlerThread` niet);
  alleen de lussen van VPN en Timeshift staan bewust apart.
- **Wat Rene start, maakt het af** (ook als het scherm uitgaat of de app uit beeld gaat): werk dat langer dan een paar
  tellen kan duren (een bestand verwerken of herkennen, exporteren, een backup maken of terugzetten, een PDF maken,
  vergelijken, een update downloaden) loopt met `Doorwerken` (kern): `new Thread(Doorwerken.door("naam", () -> …), "naam")`
  (vangt ook `Throwable`) of `try (Doorwerken.Klaar k = Doorwerken.begin("soort")) { … }`. `Voortgang.van` doet dat al
  vanzelf. Zolang het loopt: een gedeeltelijke wakelock en na 1,5 s de voorgronddienst `DoorwerkDienst` (dataSync, stille
  melding zonder inhoud, kanaal `doorwerken`; een tik opent het scherm Bezig op de achtergrond, `s-bezig`/`88-bezig.js`:
  wat loopt en wat het afgelopen half uur klaar is, uit `Doorwerken.json` via `Android.doorwerken`, alleen vaste soorten en
  tijden; een nieuwe soort krijgt zijn tool en omschrijving via `BZ_TOOL`/`bzWat`, test `tests/ui/bezig.test.js`); zonder dat legt Android de app kort na scherm uit stil. Niet voor taken van
  `JobScheduler` (die hebben hun eigen tijd) of iets wat alleen met de app open hoort (inspreken, de camera).
  Een tool met een eigen slot (Stamgegevens, Bankzaken) breekt lopend werk niet af als hij vanzelf op slot gaat: het werk
  gaat door, laat niets zien en bewaart pas na het ontgrendelen (Stamgegevens: `MasterPhotos.uitkomst`/`opslaan`, de
  uitkomst alleen in het geheugen, hooguit `BEWAAR_MS`; Bankzaken: `Bank.inlezenBegin`, alleen voor de draad die inleest;
  Betalen: tonen pas na ontgrendelen via `tsDaarna`). Vergrendelen met de hand (de slotknop: `cmLock`, `bankLockHand`,
  Extra ontgrendelen aanzetten) of annuleren breekt het wel af; de tool verlaten niet. Play-versie:
  `DoorwerkDienst` staat (nog) niet in `play/basis.json` (daar alleen de wakelock; een dataSync-verklaring beslist Rene). Kluisdocumenten bij Vergelijken gaan weg zodra een lopende vergelijking klaar is
  (`PdfCompare.dropKluis(naLater)`). Test: `DoorwerkenTest`, `tests/ui/stamgegevens-document-fout.test.js`.
- **Van welke draad is een veld** (spelers: `PodcastService`, `RadioService`, `FijnVolume`, `DoorBellen`, `FloatPlayer`): de
  spelers zijn van de hoofdthread. De brug, de widget en werk op de achtergrond lezen alleen `static volatile` velden (of via
  `inst` een `volatile` veld), sturen een opdracht met `send` en zetten een uitkomst terug met `h.post`, met een volgnummer
  (`beginSeq`, `stukSeq`, `metaBeurt`) zodat een laat antwoord van de vorige zender of aflevering niet meer telt. Opdrachten
  voor de Chromecast gaan op volgorde via `Cast.opdracht`, niet met een thread per druk (alleen `Player.step` laadt zelf, onder zijn eigen slot:
  een volgende druk rekent vanaf wat er dan speelt). `SpelerDradenTest` bewaakt de
  statische velden; `RadioTitelTest` (`run-android.sh`) de late titel.
- **Taken plannen** (`…Job.schedule`, wekkers die bestanden lezen) vanuit een brugfunctie of na een taak: met
  `App.plannen(() -> …)` (één eigen draad, op volgorde), niet met `a.h.post` op de hoofdthread: plannen leest en
  ontleedt bestanden (Signalen, Pakketten, Facturen, Toiletten) en liet de interface anders haperen. Zo ook `AlarmReceiver`:
  wekkers opnieuw zetten (herstart, update, tijdzone), het thema en de helderheid gaan via `goAsync` op een eigen draad (`opDraad`). `PlannenTest` bewaakt dat.
- **Nieuwe brugfunctie** (`@JavascriptInterface`) = ook een nabootsing in `01-testbrug.js`; `python3 tools/check-bridge.py` controleert dat. De interface
  draait nooit op een oudere APK (een web-update met een hoger `NATIVE_LEVEL` wacht op de nieuwe app): controleer in
  `web/src` dus niet met `typeof Android.x` of een brugfunctie bestaat. In `kern/web` wel: andere apps hebben niet alles.
