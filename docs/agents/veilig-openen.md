# Veilig openen (een link nakijken en afgeschermd bekijken)
<!-- modules: veiligopenen | paden: web/veilig-openen.json -->

Wens van Rene (04-12-2026). Scherm `s-veiligopenen` (`86-veilig-openen.js`, prefix `vo`; `VeiligOpenenBridge`), ook als
losse app, met een rij "Een link nakijken" in Beveiligingscheck (`#bv-r-link`, `jumpTo`). Niet in de Play-versie.
**Er wordt niets bewaard**: de geplakte tekst, de links en de uitkomsten staan alleen in de interface en zijn weg zodra je het
scherm verlaat (`voWis`); een late uitkomst van een vorige ronde telt niet (`vo.nr`). Logsoort `LINK` alleen met aantallen en
vaste woorden, nooit adressen.
- **Invoer**: plakken (een link of een hele sms of mail) of Delen → Link nakijken (`VeiligDeelActivity`, alleen tekst,
 `veiligDeelWacht`, één keer). `LinkControle.alles` haalt er hooguit `MAX_LINKS` links uit (http(s), www. en kale namen;
 is de hele tekst één woord, dan dat: zo komt een `tel:` als "geen gewone weblink" terug).
- **Nakijken op de telefoon** (`LinkControle`, zuiver, `LinkControleTest`; geen internet): onzichtbare tekens, @-truc,
 %-codes, verstopte en interne IP-adressen, http, poort, letters uit een ander alfabet (punycode), lijkt op of noemt een
 bekend merk, verkorters, platforms, lange namen, extensies die op een bestand lijken of vaak misbruikt worden, lokwoorden,
 downloads (app, programma, archief) en een ander adres in de link. Per bevinding `soort` en `ernst` (hoog/midden/laag =
 Ernstig/Let op/Ter info; titel en uitleg in `VO_SOORT`), samen een `oordeel`; `officieel` = een echt adres van een merk.
 De lijsten (merken met hun echte domeinen, verkorters, platforms, misbruikte extensies, lokwoorden) staan in
 `web/veilig-openen.json` (in de APK). Nieuw merk = alleen domeinen van de eigen site van die organisatie, met een test
 die vals alarm uitsluit (zoals `live.nl`). Nooit "veilig" zeggen: geen aanwijzingen is geen garantie, en dat staat er.
- **Eindbestemming opzoeken** (`LinkVolgen`, `LinkVolgenTest`; alleen op Renes tik): Tools vraagt de link zelf op, zonder
 cookies, met een gewone browsernaam, en volgt doorverwijzingen van de server, `<meta refresh>` en eenvoudige
 `location=`-scripts (hooguit `MAX_STAPPEN`, `MAX_MS`, `MAX_LEZEN`), alleen naar http(s) op openbare adressen
 (`NetAdres.intern`). Het antwoord (`onVeiligVolg`) noemt elke stap, waarom het stopte, de titel en het soort bestand; de
 eindbestemming gaat opnieuw door `LinkControle`. Het scherm zegt zichtbaar dat de site dan je IP-adres ziet.
- **Het afgeschermde venster** (`VeiligOpenenActivity`, Android 9+): een eigen proces (`:veilig`, `App` doet daar niets
 anders dan `procesStart`) met een eigen WebView-opslag (`setDataDirectorySuffix`), gewist (eerst hernoemd, `wis`) bij
 sluiten, bij het volgende openen en door de app (`ruimOp`, alleen met het slot `slotBestand`: dat houdt het proces vast); na `WEG_MS` uit beeld gaat het
 dicht. Opnieuw opbouwen (draaien, ander formaat) houdt de sessie: alleen echt dicht (`isFinishing`) wist en stopt het
 proces. Het proces draait onder dezelfde Linux-gebruiker als Tools: het scheidt opslag en brug, het is geen zandbak. Geen brug, geen
 bestanden of content, geen camera, microfoon, locatie of bestand kiezen, geen downloads, geen andere apps of schema's,
 geen nieuwe vensters, geen meldingen of vragen van de website, geen cookies van derden, geen beeld in Recente apps (API
 33+). Alleen GET/HEAD (dus niet inloggen of betalen) en alleen openbare adressen (`filter`/`waar`: de naam opgezocht, een
 onbekende naam telt niet, openbaar geldt maar `OPENBAAR_MS`); ook voor service workers (`Werker`; lukt dat niet, dan
 blijft JavaScript uit). Een doorverwijzing van de pagina zelf laadt opnieuw (`isRedirect` → `loadUrl`, hooguit
 `MAX_OMLEIDINGEN`), zodat ook die langs het filter gaat. Wat de WebView niet laat zien, valt erbuiten: doorverwijzingen
 van plaatjes en andere onderdelen, WebSocket, WebRTC en DNS rebinding (de WebView zoekt de naam zelf nog eens op). Typen in een wachtwoord-, pincode-,
 nummer- of telefoonveld kan niet (`Kijker`: geen toetsenbord, toetsen of plakken). JavaScript staat uit; de knop in de balk
 zet het voor die keer aan. Bovenaan staat steeds de echte naam van de site (punycode erbij). Een ernstige link vraagt eerst
 (`voOpen`); Openen in je browser (Meer) vraagt altijd, met het adres. Elke WebView-wijziging hier = de beveiligingslijst na.
- Tests: `tests/ui/veilig-openen.test.js`; Java: `LinkControleTest`, `LinkVolgenTest`.
