# Modulebladen

Wens van Rene (20-12-2026): elke toepassing in Tools wordt een module die je in een catalogus kiest. Keuzes:
eerst aan/uit plus losse interfacepakketjes (zware code later), pakketjes meegeleverd in de APK en ondertekend
bij te werken via een GitHub-release, bij verwijderen elke keer vragen (gegevens houden staat voorgekozen), en
hergebruik door andere apps eerst als broncode met controle (zoals de kern).

Dit is fase 0: elk blad beschrijft wat bij een module hoort. Er verandert nog niets aan de app.

## Een blad (`<id>.json`)

| Veld | Betekenis |
| --- | --- |
| `format` | altijd `1` |
| `id` | gelijk aan de bestandsnaam, kleine letters en cijfers |
| `naam`, `uitleg` | zoals de catalogus het straks toont (`uitleg` is tot fase 1 nog niet overal ingevuld) |
| `soort` | `basis` (altijd aanwezig, precies één), `bibliotheek` (gedeeld onderdeel, zoals de speler) of `toepassing` |
| `tools` | de namen uit `TOOLS` (`web/src/script/00-tools.js`) die bij deze module horen |
| `nodig` | andere modules die deze module gebruikt (nooit `basis`: die is er altijd) |
| `web` | onderdelen uit `web/src/volgorde.txt` (scripts, schermen, CSS), patronen met `*` mogen |
| `java` | klassen in `app/src/nl/rene/tools` (naam zonder `.java`), patronen met `*` mogen |
| `play` | `true` als de module in de Play-versie zit |
| `brug` | (niet verplicht) de klassen (`BrugDeel`) met de brugfuncties van deze module, samen `Android` in de interface |
| `haak` | (niet verplicht) de klasse waarmee de module meedoet met wat de basis op vaste momenten doet (`ModuleHaak`) |

## Regels

- Een nieuw script, scherm, CSS-bestand, Java-klasse of tool hoort in precies één blad. Een nieuwe toepassing krijgt een
  eigen blad. Een patroon met `*` neemt een nieuwe klasse met die naam vanzelf mee: kijk na of dat klopt.
- `nodig` is wat een module mag gebruiken. Een verwijzing in de Java-code naar een klasse van een andere module (behalve
  basis) die daar niet staat, staat per klasse in `bekend.json` (`a → b: Klasse`): werk dat nog ontvlochten moet worden.
  Die lijst mag alleen krimpen. Een nieuwe verwijzing laat de controle falen; los hem op met `nodig`, een gedeelde hulp
  in basis of een bibliotheekmodule, of een haak. Is er een weg, haal hem dan ook uit de lijst (`--bekend` toont de
  stand van nu). Staat `origin/main` in de kloon, dan faalt ook een regel die op main nog niet in de lijst stond.
- De code van de documentenkluis (`Kluis*`, `49b-kluis-centraal.js`) zit in de bibliotheek `documenten`, omdat PDF,
  Facturen en ID-kopie erin bewaren; de module `kluis` is het scherm met mappen en scannen.
- `tests/modules/controle.py` (vanuit `run-ui.sh`) bewaakt dit; `--zelftest` controleert de bewaker zelf.

## Stand en wat er nog komt

- Fase 0: de bladen en de controle (`modules/bekend.json`: Java-verwijzingen buiten `nodig`, vooral basis naar elke
  toepassing: opstarten, wekkers, backup, brug). De interface (brugaanroepen tussen modules) en bestanden buiten
  `volgorde.txt` (`web/start.html`, `web/*.json`, de robots, `app/res`) worden nog niet gecontroleerd.
- Fase 1 (nu), gedeelde hulpjes naar de basis: `TekstBestand` (was `Contacts.readText`/`writeText`), `DoelMap` (de
  backup-map, was in `WaBackup`), `DocumentWrite`, `Tekst.kap` (was `PodcastFeed.cut`/`NieuwsFeed.cut`) en
  `NetAdres.intern` (was `Nieuws.intern`), `WebHaal` (ophalen van internet, was `Nieuws.haal`; Nieuws geeft cookies,
  doorverwijzingen binnen een site en alleen de kop van een pagina mee via `WebHaal.Opties`), `Begrensd` (was
  `PodcastFeed.Limited`), `NetAdres.openbaar`/`httpsOpenbaar` (was in `NieuwsFeed`), `HtmlTekens` en `HtmlNamen` (was
  `NieuwsFeed.ontsnap` en `EreaderEntities`) en `XmlVeilig` (was `PodcastFeed.EntityGuard`/`charset`). Daarna (deel 3):
  `NetAdres.host`, `Begrensd.lees`, `AppData.sha256`, `Tekst.in`/`veiligId`, `WebHaal.naamUitDisposition`/`kort` en
  `Planning` (een vast moment per dag, week of maand; was allemaal in `Facturen`) en `InlogTerug` (de terugkeer na
  inloggen in de browser, was `Spotify.awaitCode` en `McpAuth.Termijn`/`terug`). Deel 4: de haken (hieronder).
- Haken (`ModuleHaak`, veld `haak`): de basis roept bij wekkers, opstarten na een herstart, een andere tijdzone,
  terugzetten, het aan- of uitzetten van een toepassing en het dagelijkse onderhoud geen toepassing meer zelf aan, maar
  loopt `ModuleHaak.alle()` langs (`AlarmReceiver`, `Herstel`, `Care`). Een module die daar iets moet doen, heeft één klasse `<Naam>Haak extends ModuleHaak`
  (alleen de methoden die ze nodig heeft: `voorOntgrendelen`, `wekker`, `naHerstart`, `wekkers`, `tijdzone`, `plannen`,
  `naWissel`, `bezig`, `teruggezet`; deel 5: `dagelijks` (Care), `sindsGezien` (Sinds gisteravond), en na terugzetten `toestemmingen`
  en de modellen `modellen`/`modellenHervatten`/`modellenNamen`/`modellenWacht`; na een bezoek aan de bank
  (`BankVenster`) `websiteBezig` en `sessiesWissen`) en noemt die bij `haak` in haar blad. `tools/modules-haken.py` maakt daaruit bij het bouwen
  `ModuleHaken.java` (`build.sh`, `build-play.sh`, `tests/cloudsessie/java-bouwen.sh`); de basis noemt de haken dus niet.
  Een fout in één haak houdt de andere niet tegen (per haak `Throwable` gevangen, in het logboek alleen module en soort
  fout). Wat alleen in de volledige versie hoort, kijkt in de haak zelf met `play(c)`; of de toepassing aan staat met
  `Modules.aan(c, id)`. `tests/modules/controle.py` kijkt of de haak bestaat, bij die module hoort en `ModuleHaak`
  uitbreidt (en of elke uitbreiding in een blad staat); `ModulesTest` of de gemaakte lijst klopt. Nog te doen: de andere
  plekken in de basis (`MainActivity`, de brug, `NotifCenter`, het terugzetten zelf in `Herstel`, backups).
- Patronen met `*` (`Ai*`, `Pdf*`, `Master*`, `Sleep*`, `Facturen*`, `Podcast*`) nemen nieuwe klassen
  stil mee; voor fase 1 eventueel vervangen door vaste namen.
- Fase 1, scherm Toepassingen (Instellingen → Toepassingen, `92-toepassingen.js`, Java `Modules`): elke module met
  soort `toepassing` kan uit. `tools/web-samenvoegen.py` zet de bladen (met de schermen uit hun HTML-bestanden) in de
  pagina (`TP_MODULES`). Uit = `playWeg` geeft true (geen tegel, zoeken, onderbalk, rijen ernaartoe), openen vraagt
  eerst om hem aan te zetten, en Java: elke taak van een toepassing begint met `Modules.taakUit(this, params, "<id>")`
  (zegt de taak af), wekkers, ontvangers en luisteraars kijken met `Modules.aan(c, "<id>")`. Nieuwe taak, wekker of
  ontvanger in een toepassing = zo'n regel met het eigen id (`ModulesTest` bewaakt de taken en de id's). Wat een
  toepassing `nodig` heeft gaat mee aan, wie hem nodig heeft mee uit. Gegevens blijven altijd staan (weghalen bij
  uitzetten komt later). Niet in de Play-versie.
- Fase 2 (nu): de brug als register. Elk brugdeel is een eigen klasse (`BrugDeel`) in plaats van een keten van 31 klassen die
  elkaar uitbreidden; `tools/modules-brug.py` maakt er `ModuleBrug` van. `MainActivity` heeft geen eigen brug meer: elke functie staat
  bij haar module (basis: `HoofdBridge`, `SlotBridge`, `MeldenBridge`). Toestemmingen en instellingen van Android die meer delen nodig
  hebben staan in `Rechten`. Kiest Rene een bestand of map,
  of antwoordt hij op een toestemming, dan krijgt het brugdeel dat het vroeg de uitkomst (`BrugDeel.resultaat`, `toestemming`,
  `kiezer`); `MainActivity` geeft hem alleen door. Elke code (`REQ_…`) is uniek; `controle.py` kijkt dat na.
- Fase 3: de interface per module als ondertekend pakketje, meegeleverd en bij te werken via een release.
- Fase 4: een proef met losse code (taalmodel). Fase 5: het modulesysteem naar de kern.
