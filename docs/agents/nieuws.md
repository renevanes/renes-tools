# Nieuws (feeds lezen)
<!-- modules: nieuws | paden: web/src/script/78-opml.js app/src/nl/rene/tools/Opml*.java web/nieuws-video.js -->

Nieuws (schermen `s-nieuws`, `s-nieuwsart`, `s-nieuwsset`, `s-nieuwsbron`; `web/src/script/75-nieuws.js`, `Nieuws*.java`) toont koppen en
artikelen uit RSS-, Atom- en RDF-feeds.
- **Ophalen alleen in Java** (de WebView heeft `connect-src 'none'`): `Nieuws.haal` (via `WebHaal` in de basis) volgt doorverwijzingen zelf en alleen
  naar https op openbare adressen (`NetAdres.httpsOpenbaar`, en na het opzoeken van de naam `NetAdres.intern`: niet het
  toestel of het thuisnetwerk), met een vaste eindtijd per feed (een wachter verbreekt de verbinding) en een groottegrens;
  geen tussendienst en geen leesmodus die de webpagina van een artikel ophaalt (cookiemuren). De tekst komt uit de feed;
  "Lees op de website" opent de link in de browser, of bij een bron met inloggen (en Lezen in Tools) in `NieuwsInlogActivity`.
- **Feed vinden**: een adres mag een feed of een webpagina zijn. Noemt de pagina geen feed (`<link rel="alternate">`), dan
  probeert `Nieuws.lees` de gangbare adressen op dezelfde site (`FEED_PADEN`: /feed, /rss, …). Het echte feedadres staat
  daarna in de cache (`feed`) en wordt de volgende keer eerst geprobeerd. **Geen feed** (zoals AI Report: beehiiv zet RSS
  alleen aan als de uitgever het kiest): dan de sitemap (`SITEMAP_PADEN`, of een sitemap als adres; `NieuwsFeed.sitemap`, zelfde
  veilige SAX; een sitemapindex: hooguit 3 delen van dezelfde site, nieuwsachtig eerst). `Nieuws.uitKaart` maakt er artikelen
  van (nieuwste eerst, zonder voorpagina); `Nieuws.aanvullen` haalt titel, begin, afbeelding, auteur en datum uit de kop van
  de pagina (`paginaKop`, og:/twitter:/article:, met de cookies van de inlog), hooguit `MAX_PAGINAS` nieuwe per ronde; wat al
  bekend is komt uit de cache. Van een artikelpagina leest Tools alleen de kop (tot `</head>`, hooguit `MAX_PAGINA`). Lukt een
  pagina niet, dan staat het artikel er met een titel uit het adres (`uitAdres`, vlag `titelUitAdres`; een titel uit de sitemap
  gaat voor) en probeert Tools de pagina later opnieuw (hooguit `ADRES_POGINGEN` keer, eens per `ADRES_WACHT`); 404/410 = weg.
  Het logboek noemt per bron hoeveel pagina's lukten en waarom niet (`paginaLog`, vaste woorden). Zet bij zo'n bron `alleen` op de artikelen (AI Report: `aireport.nl/artikel/`, niet de podcast; tot de nieuwe site van november 2026 was het `/p/`).
- **Lezen** (`NieuwsFeed`, zuiver, getest in `NieuwsFeedTest`): SAX zonder externe entiteiten; een DOCTYPE met eigen
  declaraties weigert `XmlVeilig.EntityGuard` al vóór de parser (de parser van Android geeft declaraties niet door).
  Opschoonpatronen moeten lineair blijven (Android kan een zoekopdracht niet afbreken; `NieuwsFeedTest` meet het). HTML uit
  de feed wordt alinea's en tussenkoppen (platte tekst), de interface zet het altijd met `textContent`/`esc` neer, nooit als HTML.
  Afbeeldingen alleen via https, zonder referrer, uit te zetten (Instellingen van Nieuws).
- **Bronnen**: vaste lijst in `Nieuws.STANDAARD` (id, naam, feed of site, standaard aan, sites en eventueel hoe de link van een
  artikel moet beginnen: `Nieuws.filter`, zoals Tweakers alleen `tweakers.net/nieuws/` uit de gemengde feed; de andere
  feeds van Tweakers weigert de firewall van DPG vanaf servers, dus ook als een agent een feed controleert); een eigen bron (id `e…`) is een
  https-feed of een pagina met een feed. Een bekende site (bijv. nos.nl) zet de bekende bron aan.
  Nieuwe vaste bron = een regel in `STANDAARD` én in de testbrug (`_nwInit`); controleer dat de feed echt leest.
- **Instellingen per bron, voor elke bron hetzelfde** (wens van Rene: alles configureerbaar, eenduidig, ook inloggen):
  scherm `s-nieuwsbron` (tik op een bron). `Nieuws.bronnen` geeft elke bron met dezelfde velden: `naam`, `url`, `alleen`,
  `pagina` (afbeeldingen van de artikelpagina), `cookiekeuze`, `inlog`, `inlogStart`, `inlogSites`, `lezen` (app/browser) en
  `aangepast`. De vaste waarden (`STANDAARD`, `BEELD_VAN_PAGINA`, `INLOG_STANDAARD`) zijn alleen het begin; wat Rene verandert
  staat in `bronnen.json` → `instellingen` (alleen afwijkingen; v2; naam en adres van een eigen bron bij `eigen`).
  `Nieuws.instellen` controleert alles (een ander adres leest de brug eerst; `"standaard": true` zet terug). Nieuwe instelling
  = een veld in `Nieuws.instellingen`/`instellen`, op `s-nieuwsbron`, in de testbrug (`_nwStd`, `nieuwsInstellen`) en in de tests.
- **Inloggen** (`NieuwsInlogActivity`, ook "Lees op de website" met de inlog): Rene logt zelf in op de echte site (geen
  wachtwoord in Tools; een inloglink uit de mail via "Link uit e-mail", van het klembord). Het venster opent pagina's alleen op
  `inlogSites` (`Nieuws.siteMag`: "site.nl" = site.nl en www., "*.site.nl" = subdomeinen; `sitesNetjes` weigert "*.com" en
  IP-adressen); wat een pagina laadt mag van elke https-site (en blob:, data:, about:, wss:, `Nieuws.ladenMag`; wat Tools
  tegenhoudt meldt het venster; een pagina via http op een van de `inlogSites` laadt het venster via https (`Nieuws.httpsVersie`:
  beehiiv stuurt na het inloggen terug naar http://www.aireport.nl/); de User-Agent blijft die van de WebView: Cloudflare Turnstile wil hem gelijk houden);
  cookies van derden alleen als `derden` bij de bron aan staat
  (standaard alleen bij AI Report: beehiiv logt in via eigen diensten en een robotcontrole, die zonder blijven hangen). De cookies van de inlog gaan alleen naar
  `inlogSites` mee (`Nieuws.inlogKoekjes`, per adres ook na doorverwijzingen), voor de feed en de artikelpagina's; die van de
  cookiekeuze (Tweakers) alleen naar de artikelpagina's. Uitloggen (`NieuwsInlogActivity.wis`) laat de cookies van die sites
  verlopen. **Ingelogd blijven** (wens van Rene, 28-11-2026): stuurt Tools cookies van de inlog mee (`InlogKoekjes.terug`: alleen
  naar `inlogSites`, met de User-Agent van de WebView, niet bij een antwoord 4xx/5xx), dan zet `Nieuws.koekjesTerug` wat de
  site terugstuurt (Set-Cookie: een vernieuwde inlog) in de cookies van de WebView, zoals een browser. Bank en Betalen wissen
  na afloop alle sessiecookies (`BankVenster`, via de haak `NieuwsHaak`); `Nieuws.wisSessiesBehalveInlog` zet daarna alleen de weggehaalde cookies van de sites van een
  bron met inloggen terug (nooit op een site van de bank, `bankSite`; `terugZetten`: HttpOnly behalve tegen-CSRF-cookies, en
  stond hij op site.nl én www.site.nl, één keer met Domain). **Uitgelogd melden** (`inlogStand`, drie standen): na een ronde
  geen cookies meer (`heeftKoekjes`) of geen artikelpagina gelezen en zeker de helft stuurde door of weigerde
  (`paginasUitgelogd`) = uitgelogd; een gelezen pagina = ingelogd (`ingelogdGezien`); verder (geen nieuwe pagina's, tijd op,
  net gewist door de bank: `wissen()`) blijft de stand. Pas uitgelogd als Tools hem eerder ingelogd zag: een balk op Nieuws
  (`#nw-inlogbalk`, tik = inloggen), de stand bij de bronnen en één melding (kanaal `nieuws`, `meldUitgelogd`). Inloggen
  openen haalt de balk weg, zelf uitloggen vergeet alles (`inlogVergeet`). Logregel alleen `uitgelogd: <bron> (vaste woorden)`. **Openen in de browser** (knop met `ic_extern` in de balk van het leesvenster, `inBrowser`; en `nwExtern` op het artikel en in ⋯): dezelfde pagina in de browser van de telefoon, buiten Tools en zonder de inlog van Tools; alleen http(s). **Video op volledig scherm** (`Chrome.onShowCustomView`/`onHideCustomView` → `toonVolscherm`/`verlaatVolscherm`): over het hele venster, balken van Android weg, draait met de telefoon mee (`SCREEN_ORIENTATION_SENSOR`, daarna weer zoals het was), terug (`terug()`, ook bij voorspellend terug) sluit eerst het volle scherm; niet onder de camera-uitsparing; een melding zegt hoe je terugkomt (en dat meekijken nog aan staat); bij een vastgelopen website gaat het mee weg. **Onthouden waar je was in een video** (`NieuwsVideo`, `web/nieuws-video.js`, in de APK): bij lezen haalt het venster de pagina van een bekende videospeler (`NieuwsVideo.SPELERS`, nu mave/video-dns.com; alleen GET, https, een document in een iframe) zelf op en zet het script vooraan (na `<head>`, per byte zodat de tekenset blijft; met een nonce in de CSP-kop als die inline scripts tegenhoudt; anders ongewijzigd). In het artikel zelf draait hetzelfde script na het laden. Het script bewaart per video (vast adres, anders de plek op de pagina; springt alleen als de lengte klopt) alleen een tijd in de opslag van die pagina (localStorage van de WebView: niet in "Alle appgegevens", wel in de Android-backup zoals de rest van `app_webview/`; na 90 dagen weg; geen brug, er gaat niets naar Tools of naar buiten), springt bij het afspelen terug naar die plek en toont "Verder vanaf …" met "Vanaf het begin". Ophalen: alleen naar openbare adressen (`NetAdres.intern`), samen hooguit ±15 s (verbinden en lezen; de naam opzoeken komt erbij) en 2 MB (anders ongewijzigd door; lukt het script niet, dan laadt de WebView de pagina zelf), geen doorverwijzingen; cookies van de dienst alleen als `derden` aan staat; CSP per beleid (ook alleen-melden, `script-src-elem` gaat voor); kan het script er niet bij, dan ongewijzigd. Waarom het wel of niet lukte staat in Wat gebeurt er? (`video`). Nieuwe speler = een domein in `SPELERS` en het nakijken op een echte telefoon. Tests: `NieuwsVideoTest`, `tests/ui/nieuws-video.test.js`. **Wat gebeurt er?** (knop ? in de balk): `NieuwsDiagnose` houdt in het geheugen bij wat de pagina opvraagt,
  HTTP- en laadfouten, JS-fouten en -waarschuwingen en weggeklikte vensters (adressen zonder ?…/#…, geen e-mailadressen,
  sleutels of cookiewaarden; `NieuwsDiagnoseTest`); kopiëren gaat alleen op Renes tik. Meekijken (chrome://inspect over USB) zet
  `setWebContentsDebuggingEnabled` aan, en dat geldt voor de hele app: alleen na een waarschuwing, met een vaste regel in
  de balk, en uit na 15 minuten, bij `onStop` en bij sluiten (alleen door het venster dat het aanzette). Cookies van de WebView gaan nergens mee in backups: na terugzetten opnieuw inloggen. Eerste bron met inloggen: AI Report (aireport.nl, beehiiv).
- **Opslag**: `nieuws/` (bronnen met instellingen, gelezen, bewaard) gaat mee in "Alle appgegevens", niet in de Android-backup; de opgehaalde
  artikelen staan in de cache. **Oudere berichten** (wens van Rene, 28-11-2026): wat uit een feed verdwijnt of niet meer in de
  cache past (`MAX_PER_BRON`), gaat per bron in een archief (`oudBestand`: `cache/nieuws/<id>.oud.json`, nieuwste eerst,
  hooguit `MAX_OUD`, bij een sitemap `MAX_OUD_SITEMAP`; alleen schrijven als er iets veranderde; staat het weer in de feed, dan eruit; weg samen met de cache: `wisCache`, `ruimOp`). Onderaan de lijst
  (als alles getoond is, niet bij Bewaard of zoeken) staat Oudere berichten laden (`nwOuder`): `nieuwsOuder(bron, al, n)`
  geeft de nieuwste uit het archief die de interface nog niet heeft (`al` = id's; zo valt niets weg bij gelijke datums of
  een bron met een oude feed) (zonder de hele tekst; openen via `zoekCache`, die ook in het archief kijkt). Is
  dat op en heeft een bron een sitemap (`sitemap` in de cache, zoals AI Report), dan haalt `nieuwsOuderHalen` →
  `ouderHalen` de volgende `MAX_PAGINAS` onbekende artikelen uit de sitemap (`volgende`, met de inlog, net als bijwerken)
  het archief in (antwoord `onNieuwsOuder`; zonder datum net vóór het oudste; één tegelijk: `OUDER_BEZIG`); niets meer (of niets wat nog past) = `sitemapOp` tot de volgende ronde. Een ander filter (`alleen`) wist cache en archief. Een andere bron of filter kiezen
  begint opnieuw (`nwOuderWeg`). Tests: `NieuwsTest.ouderTests`, `tests/ui/nieuws-ouder.test.js`. Logsoort `NIEUWS` alleen met aantallen en vaste woorden.
- **OPML** (ook voor Podcasts): Instellingen van Podcasts → Abonnementen (`s-podsetabo`) en Instellingen van Nieuws → Bronnen overzetten. `Opml` (zuiver, `OpmlTest`) leest en schrijft, `OpmlWerk` voegt toe via
  `Nieuws.toevoegen` / `Podcasts.subscribe` (dezelfde controles als met de hand), brug `opmlImport`/`opmlExport(soort)` → `onOpml` met alleen aantallen. Bij Podcasts eerst het aantal: Java leest het bestand en telt (`OpmlWerk.telPodcasts`) → `onOpmlVoorbeeld` (de feeds alleen in het geheugen, `NieuwsBridge.opmlRegels`); pas na een ja `opmlToevoegen(soort, true)` → `onOpml`; niets nieuws = meteen `onOpml`.
  Logsoort `OPML` alleen met aantallen. Test: `tests/ui/opml.test.js`.
- Tests: `tests/ui/nieuws.test.js`, `tests/ui/nieuws-bron.test.js`; Java: `NieuwsFeedTest`, `NieuwsTest`.
