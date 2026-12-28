# Startscherm, zoeken en het scherm Versie en updates
<!-- modules:  | paden: web/src/script/18-overal-zoeken.js web/src/script/31*.js web/src/script/43b-onderbalk.js web/src/script/28*.js kern/java/nl/rene/kern/Updater*.java kern/java/nl/rene/kern/Download.java app/src/nl/rene/tools/GithubStatus.java app/src/nl/rene/tools/Search.java -->

## Overal zoeken (tabbladen per categorie)
Wens van Rene (12-12-2026: niet één lange lijst). Scherm `s-search`, `18-overal-zoeken.js`, test `tests/ui/zoeken-tabbladen.test.js`.
Tools en Instellingen zijn twee soorten (wens van Rene, 19-12-2026; `gsSplits`): Tools = de tegels van het startscherm
(`TILE_TOOL`, ook verborgen; een tik doet wat de tegel doet, ⋯ opent `toolMenu` met o.a. Als losse app) en andere schermen van
een tool; Instellingen = kaarten en schermen onder Instellingen of met `set` in de id (`gsIsInst`). Tabbladen (`#gs-tabs`, eigen rij die zijwaarts schuift, `gsTabNaar`): Alles (per soort de `GS_SAMEN` beste, de soorten op
relevantie zodra het zoeken klaar is; tijdens het zoeken de vaste volgorde van `GS`), een tabblad per soort met alle treffers
(`GS_PAGINA` per pagina, paginator `gsPager`/`gsPagina`, Openen in de tool = `gsMore`) en Op betekenis. Relevantie: `gsScore`
(naam/titel gaat voor inhoud, dan de nieuwste) met per soort `GS_VELD`; bij Tools en Instellingen beslist `gsScore`, bij gelijke score de volgorde van `gsApp`.
Java (`Search.PER`) geeft tot 200 treffers per soort. Meer woorden = alle woorden, in elke volgorde (`ZoekWoorden`, ook in de
tools zelf). Nieuwe soort = `GS`, `GS_VELD`, `gsItem` en een bron in `Search` (of in de interface: `GS_LOS`), en de Play-filter in `66-play-versie.js`. De uitleg onder een tegel komt uit `TEGEL_UITLEG` (de vaste tekst bij het laden), nooit uit de stand die de app erin zet.

## Startscherm aanpassen (tabbladen Tools, Overzicht, Weergave)
Scherm `s-homeedit`, `31-startscherm-groepen-volgorde-verbergen.js` (Tools: favorieten en groepen) en
`31b-startscherm-aanpassen.js` (Overzicht en Weergave); test `tests/ui/startscherm-aanpassen.test.js`. Alles staat in
`rt.home` (`homeCfg`): `dash`, `ov` (`homeOv`: `volg`, `uit`, `bk` altijd/probleem, `bkDagen`, `nacht`, `nachtUit`), `blok`
(`homeBlok`: volgorde van `ov`/`recent`/`notes`/`tools` op het startscherm, `homeBlokPas`), `notes`, `tip`, `sub` (uitleg onder
de tegels) en `recentN`. Nieuwe regel in het overzicht = een rij in `HE_OV()` en een `per.<id>` in `renderDash`
(24-overzicht-op-het-startscherm.js); nieuwe regel bij Sinds gisteravond = `HE_NACHT()` en een `aan('<id>')` in `renderNight`;
nieuw onderdeel = `HE_BLOK()` en het element in `homeBlokPas`. De lijsten zijn functies (geen `const`): `renderHome` gebruikt ze
al tijdens het laden. Een schakelaar op een ander tabblad maakt `uiOpenTo` zichtbaar (kiest het tabblad via `aria-controls`).

**Onderbalk** (wens van Rene, 27-11-2026; `43b-onderbalk.js`, test `tests/ui/onderbalk.test.js`): de tabbalk `#tabs` wordt
getekend uit store `onderbalk` (`{v, items}`; `obItems` schoont op): Start altijd links, daarnaast hooguit `OB_MAX` (4) tools
(`TOOLS`, niet de skin of wat `playWeg` weglaat) of `OB_SCHERM` (Zoeken, Instellingen). `TABS` (43-uiterlijk.js) volgt mee: die
schermen tonen de balk; alleen `TAB_BEGIN` (de vaste tabbladen) is een begin zonder terugpijl, een andere tool houdt zijn pijl
(eigen stappen terug, zoals Kluis). Slepen gaat met pointer-events (`obPak` bij pointerdown, na `OB_HOUD` stil houden of bij het contextmenu van de WebView
opgepakt; niet-passieve `touchmove` alleen op wat je oppakt (`obGeenScroll`), nooit op het hele document; loslaten zonder schuiven = het menu: `toolMenu` of `obMenu`); een tegel doet mee via `toolPress`. Zonder slepen: het
menu van een tegel (`obMenuItems`) en Startscherm aanpassen → Weergave → Onderbalk (`obEditRender`, `obKies`).
**Tegels verslepen** (wens van Rene, 07-12-2026; test `tests/ui/startscherm-slepen.test.js`): hetzelfde oppakken (`obPak`,
ook de skin: `obTegelMag`) en dan tussen de tegels loslaten = vóór of na de tegel die het dichtst bij is (`obTegelDoel`,
streep `ob-voor`/`ob-na`), bewaard in `rt.home` via `homeTegelZet`/`homeTegelZetIn` (bij de favorieten = favoriet op die
plek, in een groep = in die groep en geen favoriet meer), met Ongedaan maken. Even stil vlak boven de balk of bovenin
(`OB_RAND_MS`) schuift het startscherm mee (`obRol`). Staat Instellingen
niet in de balk, dan toont het startscherm `#home-inst`. Korte namen voor de balk in `OB_KORT` (ook in `en.json`).

## Nieuwe app vanzelf downloaden
Wens van Rene (26-11-2026). Instellingen → Versie en updates (`#i-vz`, `28-versie-updates.js`: `updVzRender`/`updVz`;
brug `updVanzelf`/`updVanzelfZet`; register `update.vanzelf`, `update.wifi`). Standaard aan en alleen via wifi; bewaard in
het instellingenbestand `update_keuze` (gaat mee in backups; `update` zelf is toestand van deze installatie). Is er een
nieuwe app die nog niet klaarstaat, dan downloadt `Updater.downloadVanzelf` hem met precies dezelfde controles als
Installeren (ondertekende updatelijst, controlegetal) en zet hem klaar; **installeren doet Rene altijd zelf** (de balk:
"Versie X is gedownload; tik op Installeren"). Na een controle met de app open (`Bijwerken.vanzelf` in de kern, voortgang in
de balk) en eens per dag in `Care.daily`. Niet zonder netwerk, niet op mobiele data als Alleen via wifi aan staat
(`Updater.magVanzelf`, zuiver; alleen een wifi- of kabelnetwerk zonder datalimiet telt, een VPN niet: `betaaldNet`), niet
in de Play-versie. Mislukt het, dan blijft hij gewoon beschikbaar en wacht vanzelf downloaden `PAUZE_NA_FOUT_MS`
(`vzMis` in de toestand `update`); logsoort `UPDATE` alleen met een vaste reden (`vanzelfReden`). Loopt er al een
download (`busy`), dan meldt het niets (`vanzelfHier`). **Verdergaan na een onderbreking** (keuze van Rene, 23-12-2026: één downloader
in de kern voor updates en AI-modellen; podcasts niet): `Download` (kern) haalt grote bestanden met Range en een paar nieuwe
pogingen; nieuw groot bestand = `Download.haal`, geen eigen lus. Bij de nieuwe app (`Updater.haalApk`) blijft het halve bestand
staan in `update-apk/`, met het controlegetal uit de ondertekende lijst en de bron in de naam (`deel`), zodat een half
bestand van een andere versie of een ander adres nooit wordt aangevuld (`delenWeg` ruimt het op); het controlegetal van
het hele bestand beslist, en na een mislukte aanvulling begint hij één keer opnieuw. Vanzelf downloaden stopt als het
netwerk onderweg niet meer mag (`VanzelfStop`); viel alleen de verbinding weg, dan is de pauze `PAUZE_NA_VERBINDING_MS`.
De balk toont de stap `wacht`. Tests: `DownloadTest`, `UpdaterHervatTest` (kern), `UpdaterVanzelfTest`,
`tests/ui/update-vanzelf.test.js`, `tests/ui/update-voortgang.test.js`.

## Publiceren en tests (stand op GitHub in de app)
Scherm `s-github` (Instellingen → Versie en updates; `28c-publiceren-en-tests.js`, `GithubStatus.java`): per taak de stand
(de laatste run op main, met wat er op een andere tak loopt), recente runs en open punten van de openbare repository; een
tik opent het op GitHub. Alleen lezen, zonder sleutel, alleen als het scherm opent of ververst (een minuut bewaard: GitHub staat
zonder sleutel 60 vragen per uur toe; de nieuwste 100 runs, plus hooguit `MAX_LOS` losse vragen voor taken die daar niet bij
zitten, alleen als ze in die 100 geen run op main hebben; workflows zonder run op main een half uur niet opnieuw, Dependabot
(`dynamic/`) nooit) en via de Signalen-bron `github` (`GithubStatus.mislukt`: de nieuwste afgeronde runs op main). "Op main" =
een push, geplande of met de hand gestarte run uit deze repository (`GithubStatus.eigen`), nooit een pull request (ook niet uit
een fork met een tak die main heet). Fouten zijn Nederlandse zinnen (`Fout`), de brug vertaalt ze met `Taal.tx`. Alleen adressen van deze repository
(`GithubStatus.url`); titels, takken en labels zijn tekst van buiten (`esc`, `translate="no"`). Niet in de Play-versie en
niet met een app die `githubStatus` nog niet kent. Tests: `GithubStatusTest`, `tests/ui/github.test.js`.
