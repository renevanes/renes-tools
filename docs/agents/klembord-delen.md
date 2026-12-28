# Klembord delen (tekst en wachtwoorden met een browser)
<!-- modules: klembord | paden:  -->

Wens van Rene (18-12-2026: "tijdelijk een klembord uitwisselen tussen de app en een browser, zonder centrale infrastructuur",
ook wachtwoorden en sleutels; keuzes met kaarten: via ntfy.sh, en ook rechtstreeks). Scherm `s-klembord`, `s-klembordset`
(`59-klembord.html`, `91-klembord.js`, prefix `kb`/`kbs`, `klembord.css`; camera `#kb-cam` in `TS_LAGEN`); Java `Klembord`
(zuiver, `KlembordTest`) en `KlembordBridge`. De pagina staat in `docs/klembord/` (GitHub Pages vanaf main `/docs`,
`docs/.nojekyll`; `Klembord.PAGINA`); `qrcode.js` en `jsQR.js` daar zijn kopieën van `web/vendor` (de test vergelijkt ze).
Niet in de Play-versie (`PlayPolicy` `klembord`).
- **Koppelen**: de pagina maakt een sleutel (32 bytes) en toont `<pagina>#1n~<sleutel>[~<server>]` (via internet; zonder server ntfy.sh) of
  `#1d~<sleutel>~<ufrag>~<pwd>~<vingerafdruk>~<kandidaat>…` (rechtstreeks, het WebRTC-aanbod in een korte vorm: `kbCompact`/
  `kbSdp`, zelfde code op de pagina). Tools scant met jsQR (`kbKoppel` → `klembordStart`, `Klembord.lees` controleert alles).
  Rechtstreeks maakt de interface het antwoord (`1a~…`) en toont het als QR-code (`kbQrToon`, vendor `qrcode.js`); de pagina
  leest het met de webcam (`kbPagina.antwoord`). Een gescande link opent de pagina met dezelfde sleutel (`#1n~`, met de server, neemt hij over
  en haalt hij uit het adres; eerst vraagt de pagina of je die code zelf scande, standaard Nieuwe code maken: een link
  van iemand anders zou diens sleutel zijn. In een frame van een andere site doet de pagina niets). Tools neemt alleen een code aan die precies met `Klembord.PAGINA#` begint (anders
  `andere-pagina`): geen andere site. Beide kanten tonen een controlecode van 4 cijfers (`Klembord.controle`,
  SHA-256 van "rt-klembord-controle:"+sleutel): een gewone controle dat het dezelfde sessie is, geen sterke beveiliging.
- **Gewone camera** (wens van Rene, 19-12-2026): `KlembordLinkActivity` (geëxporteerd, VIEW https op
  `renevanes.github.io/renes-tools/klembord`, zonder verificatie: Android 12+ opent hem pas als Rene de link aanzet bij
  Standaard openen, `klembordLinkInstellen`/`klembordLinkStand`, kaart `#kbs-link-kaart`, tip `#kb-camtip`; ouder vraagt
  Android welke app). `Klembord.linkCode` neemt alleen het adres van de pagina; de code wacht hooguit `GELDIG_MS` in het
  geheugen (`klembordLinkWacht`, één keer, met de controlecode). Standaard openen beschermt niets (elke app kan het venster
  starten, met een eigen sleutel): de bescherming is `kbLink` (openTool `klembord-link`), die vooraf vraagt of de pagina die
  controlecode toont en nooit een lopende sessie laat vervangen. Volledig vanzelf (App Links) kan pas met een
  `assetlinks.json` op de hoofdsite `renevanes.github.io`.
- **Versleutelen** alleen in Java en op de pagina: AES-256-GCM, nonce 12 bytes, extra gegevens `rt-klembord-1`; stukken
  `rk1.<id>.<i>.<n>.<data>` (hooguit `STUK` tekens, `MAX_STUKKEN`, `MAX_TEKST` 20.000; `Samensteller`); de inhoud
  `{v:1, van, soort: hallo|tekst|ontvangen|weg, id, tekst, gevoelig, ref, antwoord, t, pid}`; eigen berichten (echo bij ntfy)
  tellen niet (`van`). Het `id` in de inhoud moet gelijk zijn aan dat van de stukken (`Klembord.stukId`): een oud bericht
  onder een nieuw id telt niet. Elke pagina stuurt een eigen `pid` mee (zonder telt een bericht niet); een tweede `pid`
  geeft het event `tweede` en de waarschuwing `#kb-tweede` (hooguit 8 pagina's per sessie). Onderwerp bij ntfy = de eerste 18 bytes van SHA-256("rt-klembord:"+sleutel). Een vast testvoorbeeld uit
  WebCrypto staat in `KlembordTest`: verander je iets aan het formaat, dan aan beide kanten en in de test.
- **Via internet** (standaard `ntfy.sh`; keuze van Rene 19-12-2026: ntfy.sh blokkeerde versturen vanaf zijn computer, dus de
  server is op de pagina te kiezen, `#dienst-keuze`/`#dienst-eigen`, onthouden in localStorage `rt-klembord-dienst`, en staat
  dan in de QR-code; alleen een naam met eventueel een poort, geen IP-adres, altijd https: `Klembord.DIENST_RE` = `DIENST_RE`
  op de pagina): Java leest `https://<server>/<onderwerp>/json`
  en post met `cache=no&firebase=no`; de pagina luistert met een WebSocket. **Rechtstreeks**: de WebRTC-verbinding loopt in
  de WebView, die alleen versleutelde stukken doorgeeft (`klembordIn`, `onKlembordUit`); STUN (Google) alleen als Rene het
  niet uitzet (`kbCfg().stun`, standaard aan, keuze van Rene 19-12-2026: zonder werkte het niet tussen twee netwerken; op de pagina een vinkje, standaard aan).
- **Verlopen en oude berichten**: de sessie heeft een einde in `elapsedRealtime` (`Sessie.eind`; loopt door als de
  telefoon diep slaapt, anders dan de wekker van de handler): ontvangen, versturen, de stand en de lezer kijken zelf
  (`verloop`, ook bij kopiëren). Een tekst met `t` van vóór het begin van de sessie (min `Klembord.SPELING_MS`, ruim) telt niet
  (`Klembord.teOud`; dezelfde QR-code opnieuw gescand). Stoppen gaat altijd op een bepaalde sessie (`stop(s, …)`), zodat de
  lezer van een oude sessie een nieuwe nooit stopt.
- **Niets bewaren**: de sessie (sleutel, ontvangen, verstuurd: hooguit 20) staat alleen in het geheugen van Java; weg bij
  Stoppen, na de ingestelde tijd (`MINUTEN`), als de pagina stopt (`weg`) of als je het scherm verlaat (`kbEnter`; naar de
  instellingen of Melden niet; ook als een slotscherm het openen van een ander scherm onderschept: `kbWeg`). Bij Stoppen
  rechtstreeks blijft het kanaal even (`kb.afscheid`) voor het afscheid (`weg`) dat Java daarna geeft. Verstuurd toont alleen soort en lengte. Gevoelig: verborgen tot Tonen (15 s), kopiëren met
  `IS_SENSITIVE` en het klembord leeg na `wis` seconden. Instellingen in store `klembord` (`min`, `wis`, `vanzelf`, `stun`).
- **Naar Notities** (wens van Rene, 19-12-2026: de sessie onthoudt niets): een ontvangen tekst wordt met `kbNaarNotitie` een
  gewone notitie (`notesGet`/`notesSaveNow`, eenmaal per item: `kb.bewaard`); een gevoelige alleen na een vraag die de
  wachtwoordmanager aanraadt, met een vaste titel (nooit het geheim in de titel).
- **De pagina eenvoudig** (wens van Rene, 19-12-2026): standaard alleen de QR-code via internet; tabbladen, de server, STUN en
  de sessieduur staan ingeklapt onder Meer opties (`#meer`).
- **Uit de wachtwoordmanager** (wens van Rene, #94, 22-12-2026): Naar de browser sturen op een item en in het snelmenu
  (`WachtwoordenActivity.naarBrowser`; kiezen tussen gebruikersnaam, wachtwoord en 2FA-code) zet het veld klaar in
  `GevoeligDoorgeven` (basis: alleen in het geheugen, één doel, één keer, hooguit `GELDIG_MS`, 5 minuten, met een wekker die het daarna
  sowieso wist; een 2FA-code wordt pas bij versturen gemaakt; `GevoeligDoorgevenTest`) en opent Tools met `klembord-ww`; nooit via het klembord van Android of door de
  WebView. Op Klembord delen toont de kaart `#kb-klaar` alleen soort en titel (`klembordKlaar`); Versturen
  (`klembordKlaarStuur`, als gevoelig) kan pas met een verbonden pagina en na een vraag met de controlecode. Niet versturen
  of het scherm verlaten = weg (`klembordKlaarWis`). Test: `tests/ui/klembord-wachtwoord.test.js`.
- Ontvangen tekst is tekst van buiten: `textContent`, `translate="no"`. Logsoort `KLEMBORD` alleen vaste woorden.
- Tests: `tests/ui/klembord.test.js` (het scherm, de pagina en beide samen: ntfy nagebootst met `routeWebSocket`/`route`,
  rechtstreeks echt over WebRTC, QR-codes echt gelezen); Java: `KlembordTest`.
