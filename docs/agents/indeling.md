# Indeling van de repository en vaste regels per nieuwe tool
<!-- modules:  | paden: kern/* modules/* web/src/volgorde.txt web/src/script/00-tools.js app/src/nl/rene/tools/Solo*.java app/src/nl/rene/tools/ToolSlot.java app/src/nl/rene/tools/Module*.java app/src/nl/rene/tools/Thema*.java web/src/script/26b-extra-ontgrendelen.js web/src/script/45-losse-apps.js web/src/script/92-toepassingen.js tools/modules-haken.py -->

- `kern/` — het gedeelde basisframework (keuze van Rene, 19-12-2026: een map in Tools, later eventueel een eigen
  repository, zodat Spelletjes en Eigen Cloud het kunnen hergebruiken). Eigen versie in `kern/VERSION` (semver, gelijk aan
  `Kern.VERSIE`; bij elke wijziging in `kern/` omhoog en een regel in `kern/WIJZIGINGEN.md`). Java in
  `kern/java/nl/rene/kern/` (de app gebruikt het met `import nl.rene.kern.…`), tests in `kern/tests/jvm/`, interface in
  `kern/web/` (in `volgorde.txt` als `kern:script/…`). **De kern kent de app niet**: geen `nl.rene.tools` en geen namen uit
  `web/src/script`; wat de kern van de app nodig heeft, gaat via `kernApp`, `kernHaak`/`kernMeld`, `kernWsSkip` en
  `dialogFocus.lagen` (contract in `kern/LEESMIJ.md`). `tests/kern/controle.py` bewaakt dat (vanuit `run-ui.sh`).
  Java-bron van de app in een test zoeken: `BronCode.java()` / `BronCode.van(klasse)` (beide mappen).
  Andere apps (Spelletjes, Eigen Cloud, Schakel) krijgen een kopie met controle (`kern/hulp/kopie.py`, keuze van Rene,
  20-12-2026). Wens van Rene: eerst de kern compleet en stabiel in Tools (`kern/ROUTEKAART.md`, kern 2.0.0), pas daarna
  overstappen (`kern/OVERSTAPPEN.md`); wijzigen aan de kern, ook vanuit een andere app: `kern/BIJDRAGEN.md`. Werk in een
  andere repository alleen als Rene dat vraagt, en zeg het vooraf expliciet.
  **Weergave** (keuze van Rene, 21-12-2026: de techniek delen, elke app haar eigen look): de kern levert de werking
  (`kern/web/werking.css`, alleen kleuren uit de rollen in `kern/web/rollen.css`, en `kern/web/vooraf.html` voor het
  thema vóór de eerste weergave) en in Java de WebView-techniek (`Weergave.eigenPagina`, `Weergave.gestopt`,
  `WeergaveBewaking`, `BeeldControle`, kern 2.5.0); de look van Tools staat in `web/src/stijl.css` (de waarden van de rollen) en
  `web/src/ontwerp.css`. Opmaak voor een scherm van Tools hoort nooit in de kern (`tests/kern/controle.py`).
- `web/src/` — interface, samengevoegd in de volgorde van `web/src/volgorde.txt`:
  `kop.html`, `stijl.css` (Material 3-kleurrollen: `--bg --card --hi --ink --muted --line --outline --primary --on-primary --tonal --chip --on-chip …`),
  `schermen/NN-*.html` (één `<section class="screen" id="s-naam">` per scherm), `script/NN-*.js`, `vensters.html` (dialogen, tabbalk).
- `web/src/script/01-testbrug.js` — de nagebootste Android-brug voor de tests (in de app zelf weggelaten).
- `app/src/nl/rene/tools/` — Java. De JS-brug: `MainActivity.Bridge extends BeveiligingBridge extends CpapBridge extends ReadAloudBridge extends NieuwsBridge extends EreaderBridge extends ToilettenBridge extends MasterBridge extends BankBridge extends FacturenBridge extends GebruikBridge extends LocBridge extends VpnBridge extends SpotifyBridge extends PlayerBridge extends PodcastBridge extends AiBridge extends SleepBridge extends CheckinBridge extends ApparatenBridge extends AgendaBridge extends SignalenBridge extends BetalenBridge extends FotoBridge extends DocLezerBridge extends VeiligOpenenBridge extends PakketBridge extends McpBridge extends ReisBridge extends BestandenBridge extends KlembordBridge extends FeatureBridge` (nieuwe brugklasse = ook in `tools/check-bridge.py`).
- `web/start.html` — de Telefoon-skin (eigen startscherm); `tests/` — Java- en interfacetests; `tools/` — hulpscripts.
- `modules/` — een moduleblad per toepassing (wens van Rene, 20-12-2026: toepassingen kiezen in een catalogus; plan in fases,
  nu fase 0). Elk script, scherm, CSS-bestand, elke Java-klasse en tool hoort bij precies één module; gedeelde onderdelen
  zijn een bibliotheekmodule (`speler`, `documenten`, `stem`). Nieuw onderdeel = een regel in het blad van die toepassing,
  nieuwe toepassing = een nieuw blad. Een Java-verwijzing naar een andere module hoort bij `nodig`; wat nog niet
  ontvlochten is staat in `modules/bekend.json` en die lijst mag alleen krimpen. Bewaakt door `tests/modules/controle.py`
  (vanuit `run-ui.sh`); zie `modules/LEESMIJ.md`.
  **Toepassingen aan of uit** (Instellingen → Toepassingen, `92-toepassingen.js`, `Modules`; wens van Rene, 20-12-2026):
  een toepassing die uit staat, verdwijnt via `playWeg` uit de interface en doet niets op de achtergrond. Een nieuwe
  taak (`JobService`) van een toepassing begint `onStartJob` met `if (Modules.taakUit(this, params, "<id>")) return false;`,
  een nieuwe wekker, ontvanger of luisteraar kijkt met `Modules.aan(c, "<id>")` (`ModulesTest`). Wat blijft lopen zonder
  taak (een dienst, een VPN) zet de haak van die toepassing zelf uit (`naWissel`, via `Herstel.opnieuwPlannen`):
  Beveiligingscheck uit = de Servercontrole uit (reden `toepassing`), VPN uit = een lopende tunnel van Tools stopt.
  Opent Rene de losse app van een toepassing die uit staat en annuleert hij de vraag, dan zegt dat venster dat hij uit staat,
  met Aanzetten (`tpLosUit`): nooit een leeg scherm of het startscherm.
  **Haken** (`ModuleHaak`, veld `haak` in het moduleblad): wekkers, opstarten na een herstart, een andere tijdzone,
  terugzetten en aan/uit gaan in de basis (`AlarmReceiver`, `Herstel`) via de haak van elke toepassing, niet meer met
  een rechtstreekse aanroep. Zo ook het opruimen na de bank (`websiteBezig`, `sessiesWissen`). Nieuwe wekker of taak die daar opnieuw gezet moet worden = in de haak van die toepassing
  (de lijst `ModuleHaken` maakt `tools/modules-haken.py` bij het bouwen); zie `modules/LEESMIJ.md`.
- **Iedere nieuwe schermtool ondersteunt standaard losse apps.** Registreer hem in `web/src/script/00-tools.js`: het
  openen, het overzicht Losse apps en het native register volgen daaruit. Subschermen krijgen een `BACK`-verwijzing
  naar hun eigen tool. `solo-alle-tools.test.js` en `SoloTest` bewaken dit; behoud de privacy van Kluis, Bankzaken en Stamgegevens.
 Zo doet hij ook vanzelf mee met **Extra ontgrendelen** (per tool aan of uit, `26b-extra-ontgrendelen.js`, `ToolSlot`):
 elk scherm hoort via `BACK` bij zijn tool. Er is één slotscherm (`#toolslot`, `tsVraag`): geen tool heeft een eigen
 ontgrendelscherm of ontgrendelknop. Kluis, Bankzaken en Stamgegevens (`ts.eigen`, `ToolSlot.EIGEN`) staan daar standaard
 aan (uit = `tsEigenUit`). Staat het aan, dan vraagt dat slotscherm het; staat het uit, dan openen ze meteen. Bankzaken en
 Stamgegevens alleen zolang hun sleutel zeker nog werkt, anders alsnog dat slotscherm. Java opent ze alleen meteen na dat
 slotscherm (één keer, `toolSlotNeem`) of als het uit staat. Toont een ander scherm (zoeken, het startscherm) gegevens uit een tool, verberg
 ze dan met `tsVerborgen(tool)` zolang die tool op slot is. Opent code na `show(tool)` meteen iets in die tool (een vraag
 uit een melding, een zoekactie), zet dat in `tsDaarna(tool, () => …)`: dan wacht het tot na ontgrendelen. Een nieuw
 venster dat over een tool kan liggen, hoort in `TS_LAGEN` (terug op het slotscherm sluit het); inert onder een venster
 zet je met `dialogFocus.base(el, aan)`. Een losse app slaat het app-slot over: een tool waarin je iets instelt wat
 het app-slot beschermt (nu Alles back-uppen en Automatiseringen) hoort in `ToolSlot.LOS_SLOT`; die vraagt als losse app
 met het app-slot aan altijd eerst de schermvergrendeling.
  Alleen de telefoon-skin gebruikt zijn bestaande `HomeActivity`. Zie `docs/startscherm-en-automatiseringen.md`.
  **Opstarten** (wens van Rene, 30-11-2026): het opstartscherm van Android (vóór er code draait) volgt het thema
  van de app via de nachtstand van de app (`ThemaNacht` → `Nachtstand` in de kern, de keuze in `ThemaKeuze`: `UiModeManager.setApplicationNightMode`, Systeem = de telefoon
  volgen, anders donker of licht zoals `Thema.dark`; bij een automatische wissel zet een wekker zonder wekken via
  `AlarmReceiver` hem om, met de grenzen als wandklok in de app-zone via `Regio.nextAt`; `start_bg` in `values`/`values-night`,
  `values/styles.xml`). Een losse app (`SoloTheme`) toont
  daar geen pictogram van Tools; meteen daarna staat het pictogram van de tool (`Solo.taskIcon`) op de afdeklaag
  (`coverKleur`, `soloIcoon`) tot de tool getekend is. Dat opstartscherm gaat bij een losse app zonder uitfaden weg
  (`setOnExitAnimationListener` → `remove()`), anders ligt het nog over het pictogram heen. De afdeklaag van een losse app gaat bij
  het starten pas weg in `showUi` (niet al in `onStart`), en pas als de WebView de tool echt getekend heeft (`coverOff(…, isSolo())`);
  het pictogram blijft tot dat moment staan (`afdekWeg`). **Nooit het startscherm in een losse app** (Rene, 26-12-2026: hij zag even
  het overzicht van alle tools): `los-vooraf.html` zet `html.los` vóór de schermen, zodat `#s-home` en de tabbalk ook tijdens het
  laden verborgen zijn. Meldt de pagina zich niet, dan gaat de afdeklaag pas na `START_VANGNET_MS` (15 s) weg (`startVangnet`, ook
  met het app-slot), met een regel WEERGAVE in het logboek. Alleen het hoofdscherm en de losse app (`StartTheme`/`SoloTheme`)
  hebben `start_bg`; de andere schermen houden `AppTheme`. Elk scherm vangt `uiMode` zelf op (configChanges, bewaakt door
  `tests/manifest/controle.py`): anders start het opnieuw als de nachtstand wisselt. De wekker is precies als dat mag
  (`setExact`), anders binnen tien minuten. Test: `NachtstandTest`, `ThemaKeuzeTest` (kern).
- **Iedere tool doet standaard mee in de backup** (nu en later): zie [backups](backups.md).
