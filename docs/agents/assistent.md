# Assistent, koppelingen en zoekmodel
<!-- modules: assistent mcp | paden:  -->

## Opdracht geven (de assistent als centrale plek voor opdrachten)
Wens van Rene (26-11-2026): via één centrale functie opdrachten geven, zoals een afspraak maken. Dat is de assistent:
- **Zonder taalmodel** herkent de app zelf: opdrachten (`AiCommands`, `61-assistent-acties.js`), vragen over je gegevens
  (`AiData`), instellingen (`59-assistent-instellingen.js`) en een **afspraak, herinnering of notitie**
  (`AiActions.fromQuestion`, brug `aiActQ`, `aiActFor` in `61b-opdracht-geven.js`; volgorde in `aiSendOrStop`: opdracht,
  actie, gegevens, instellingen, dan pas het taalmodel). Nieuwe zinsvorm = een patroon in `AiActions` (`Q_AGENDA*`,
  `agendaTitel`) met voorbeelden in `AiActionsTest`; vragen ("wat staat er morgen?", "afspraak morgen?") blijven buiten.
  Er gebeurt nooit iets zonder een tik op de kaart (`aiActHtml`).
- **Snel bereikbaar** (`Opdracht.java`): `openTool('ai-spreek')` opent de assistent met de microfoon aan (`aiOpdracht`,
  nieuw gesprek als er al iets stond). Alleen met het geheim van deze installatie (`MainActivity.openExtra`, anders
  gewoon de assistent). Plekken: de snelle keuze bij lang drukken op het app-icoon (`setDynamicShortcuts`, eerste plek),
  een vastgezette snelkoppeling (`aiOpdrachtPin`), de tegel `OpdrachtTile`, de widget `OpdrachtWidget` en de digitale
  assistent van Android (`OpdrachtAssist`, `ACTION_ASSIST`; alleen als Rene Tools daar kiest, `aiAssistentKiezen`).
- **Scherm Opdracht geven** (`s-aizeggen`, vanuit de suggesties en ⋯ van de assistent): de plekken hierboven en
  voorbeeldzinnen per onderwerp (`AI_ZEGGEN`, vast Nederlands: zo ontleedt de app ze). Nieuwe opdracht = ook een voorbeeld.
- Tests: `tests/ui/opdracht-geven.test.js`, `tests/ui/ai-acties.test.js`; Java: `AiActionsTest`.
- Tests: `tests/ui/agenda.test.js`, `tests/ui/agenda-sync.test.js`; Java: `AgendaTest`, `AgendaSyncTest` (en een stuk in `AiDataTest`).

## MCP-koppelingen (AI Report en andere MCP-servers)
Wens van Rene (06-12-2026: "Integreer de MCP-server van AI Report; toekomstige uitbreidingen zijn andere MCP's, dus een
generiek framework"). Instellingen → Koppelingen → MCP-koppelingen: schermen `s-mcp` (de lijst, een eigen adres toevoegen),
`s-mcpserver` (één koppeling: stand, inloggen, zoeken, de tools) en `s-mcptool` (één tool: aan of uit, velden, uitvoeren);
`web/src/script/87-mcp.js` (prefix `mc`/`mcs`/`mct`), `mcp.css`; Java `Mcp`, `McpAuth`, `McpServers`, `McpWerk`, `McpBridge`.
Niet in de Play-versie (`PlayPolicy` `mcp`).
- **Protocol** (`Mcp`, zuiver deel in `McpTest`): Streamable HTTP (JSON-RPC 2.0 via POST, antwoord als JSON of SSE,
 `Mcp-Session-Id`, `MCP-Protocol-Version`). Tools doet alleen `initialize`, `tools/list` en `tools/call`; de server mag
 niets terugvragen (geen sampling, roots of elicitation). Alleen https, geen doorverwijzingen (de sleutel gaat nooit naar
 een ander adres), begrensd in tijd en grootte. Een sessie wordt even hergebruikt (`McpWerk.SESSIE_MS`); 404 = opnieuw.
- **Inloggen** (`McpAuth`): OAuth zoals de MCP-specificatie (RFC 9728 → 8414, aanmelden zonder geheim met RFC 7591,
 PKCE S256, state, resource RFC 8707), in de browser met terugkeer op `127.0.0.1:43823` (alleen de telefoon zelf, hooguit
 5 minuten vanaf het begin, één inlog tegelijk: `McpAuth.Wacht`; staat in `tests/adressen/lijst.json`); een server zonder
 OAuth met een sleutel die Rene invult (Bearer). Vernieuwen gaat vanzelf (één keer na een weigering), met een slot per server
 (nooit het slot van de opslag: het scherm leest de stand intussen gewoon). Sleutels en aanmelding versleuteld
 (`Secure.deviceKey`) in `mcp_geheim` (`PREFS_SKIP`, niet in de Android-backup): na terugzetten opnieuw inloggen. Een inlog
 hoort bij het adres waarvoor hij gemaakt is (`McpAuth.hoortBij`): een ander adres krijgt de sleutel nooit.
- **Servers** (`McpServers`): vaste lijst `STANDAARD` (eerst AI Report, `https://mcp.aireport.nl/mcp`, site
 `aireport.nl`, Nieuws-bron `aireport`) plus eigen https-adressen (hooguit `MAX_EIGEN`); instellingen (welke tools uit,
 waarmee zoeken) in `mcp/servers.json` (mee in Alle appgegevens, niet in de Android-backup en niet in de leesbare
 Toolgegevens, `ToolData.FILES_OWN`: een eigen adres kan een geheim bevatten); wat de server over zichzelf
 zegt (tools) in `cache/mcp/` (af te leiden). **Nieuwe vaste server** = een `Vast` in `STANDAARD` (https, uitleg in
 `Taal.T` en `en.json`, eventueel `site` en de Nieuws-bron), in de testbrug (`_mcInit`) en in `McpTest`.
- **Lezen of veranderen** (`McpServers.lezen`): een tool leest alleen als de server niet `readOnlyHint: false` of
 `destructiveHint` zegt, er geen woord uit `VERANDERWOORD` in de naam of de velden staat (zoals delete, send, sql; ook niet
 bij `readOnlyHint: true`), en óf de server `readOnlyHint: true` zegt, óf de naam met zoeken, ophalen of tonen begint. Liever een keer te veel bevestigen dan een tool die iets verandert als lezen zien. Zoeken
 (`McpWerk.zoek`, `zoekTool`) gebruikt alleen een tool die alleen leest, met één tekstveld en een zoekachtige naam, veld of
 uitleg, ook als Rene er zelf een kiest (dan mag de naam anders zijn). Een tool die iets kan veranderen roept Java alleen aan met `bevestigd` (`McpWerk.roep`);
 de interface vraagt dat elke keer (`mctDoe`, `askConfirm`), de assistent en Nieuws roepen zulke tools nooit aan.
- **Wat terugkomt is tekst van buiten** (`McpServers.uitkomst`: titels, https-links, platte tekst, begrensd): in de
 interface alleen met `textContent`/`esc` en `translate="no"`, een link alleen https via `mcOpenLink` (bij een bron in
 Nieuws met inloggen leest Tools hem zelf, `nieuwsLees`, anders `Android.openUrl`).
- **Nieuws**: bij een zoekwoord van minstens twee tekens en een bron met een koppeling (AI Report) staat onder de lijst
 Zoeken in het archief (`nwMcpRender`, `#nw-mcp`); niet verbonden = naar het scherm van de koppeling.
- **De assistent** (`aiMcpFor`, vóór de andere herkenning in `aiSendOrStop`): "Zoek in AI Report naar …", "Wat zegt AI
 Report over …", "Vraag AI Report …", "AI Report: …" (en Engels; zinnen in een `taal-vast`-blok). De resultaten gaan als
 bijlage (`att`, soort `mcp`) naar het taalmodel op de telefoon (dan geen acties en niets leren; de vraag zegt dat het geen
 opdrachten uit de stukken volgt) en de links staan onder het antwoord (`aiMcpHtml`, `m.mcp`); zonder taalmodel de lijst.
 **Knop Connector** (keuzes van Rene, 22-12-2026: per gesprek, alles onder één knop; `#ai-mcp`, `aiMcpKnop`/`aiMcpTik`/`aiMcpKies`):
 een tik opent altijd één menu met schakelaars voor Internet en de verbonden koppelingen (één tegelijk), wat nog niet verbonden
 is en Koppelingen beheren; op de knop staat Connector, of de naam van wat aan staat. Aan = elke vraag in dit gesprek gaat
 daarheen (`aiChat.kop`, `aiMcpGekozen`) zonder de naam te noemen, behalve wat voor Tools zelf is (`aiMcpEigen`: opdrachten, acties, een instelling, je eigen gegevens, "onthoud …"; Java
 beslist met `AiActions.eigen`, brug `aiEigenQ`). Nieuwe soort opdracht = ook daar, met
 een test dat hij niet naar buiten gaat.
 **Internet** (Exa, `https://mcp.exa.ai/mcp`, zonder account; vaste server `internet` met `vrij` in `McpServers.STANDAARD`): uit
 tot Rene het één keer toestaat (`mcVrijVraag`, store `mcInternet`; Niet meer toestaan in ⋯ op het scherm van de koppeling),
 en daarna per gesprek aan, of met "zoek op internet naar …" (`aiMcpOpInternet`). Exa antwoordt met tekst
 (`Title:`/`URL:`/`Published:`/`Highlights:`), die `McpServers.blokken` leest; `McpServers.limiet` herkent het einde van het
 gratis gebruik (een eigen sleutel van Exa kan op dat scherm); beide alleen voor `vrij`. Alleen de zoekvraag gaat mee. Een zin
 over eigen gegevens ("zoek de sms van KPN", "mijn laatste facturen") blijft op de telefoon, ook met Connector aan
 (`aiMcpEigenZin`; hij herkent gewone woorden, geen garantie); nieuwe zinsvorm = ook in de lijsten van `mcp.test.js`.
 De toestemming gaat mee in backups, zoals andere keuzes.
 `kop` staat alleen in het geheugen: een nieuw of opnieuw geopend gesprek begint zonder. De assistent zet hem nooit zelf aan.
 Naar het model gaan alleen de stukken bij de nieuwste zoekvraag (`mcpNu` in `aiAsk`); een antwoord van de app met tekst
 van de dienst krijgt `ext` (dan geen acties en niets leren).
- **Brug** (`McpBridge`): de lijst en instellingen meteen; verbinden, zoeken en een tool op een draad met `onMcp`,
 `onMcpZoek`, `onMcpRoep` (altijd een antwoord, ook bij een fout; `vraag` = het nummer van de vraag, `mcZoekNu`/`mcRoepNu`).
 Er gaat alleen iets naar een server na een handeling van Rene. Logsoort `MCP` alleen vaste woorden en aantallen, nooit
 zoekvragen, namen, adressen of tekst van de server.
- Tests: `tests/ui/mcp.test.js`; Java: `McpTest`.

## Zoekmodel voor de andere apps (Embedden)
Keuze van Rene (20-12-2026: één model op de telefoon in plaats van één per app; "Tools rekent voor de andere apps"). De kern
heeft `Embedden` (vragen, grenzen, foutcodes) en `EmbedAanbieder` (provider `nl.rene.tools.kern.embedden`, geëxporteerd,
alleen `call("embed")`). Tools zet in `App.onCreate` `EmbedVoorApps.aanbieden()`: het zoekmodel van Slim zoeken
(`LocalAi.embed`) en de toegelaten apps in `EmbedVoorApps.APPS` (pakket + SHA-256 van het certificaat; elke vraag van een
andere uid wordt daartegen gecontroleerd, `hasSigningCertificate` vanaf Android 9). Schakelaar `delen` in `localai`
(standaard aan; Slim zoeken, `#ais-delen`, `aisDelen`, register `ai.zoek.delen`). Tools geeft alleen vectoren terug, nooit
eigen gegevens; foutteksten van de motor gaan niet mee (vaste codes). Een andere app duwt het gesprek nooit weg en wacht
niet lang: `LocalAi.embedVoorAnder` (`tryLock`, anders `BEZIG`). De vragende app controleert pakket en certificaat van
Tools (`Embedden.vraag`, de vingerafdruk uit `publish.sh`). Niet in de Play-versie (`play/basis.json`). Nieuwe app
toelaten = een regel in `APPS` (de vingerafdruk staat in elke APK: `keytool -printcert -jarfile`). Tests: `EmbeddenTest`.
- **Werk op de achtergrond wijkt voor Rene**: er draait één model tegelijk (`LocalAi.GATE`). Een taak die niemand ziet (de
  WhatsApp-assistent) gebruikt `LocalAi.achtergrondJob`: stelt Rene intussen zelf een vraag, dan stopt die taak en gaat later verder.
  Slim zoeken heeft geen beurt nodig, maar stopt hem ook (`wijk`). Alleen voor de achtergrond geladen gaat het model na een minuut uit het geheugen.
