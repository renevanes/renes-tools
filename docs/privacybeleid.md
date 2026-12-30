# Privacybeleid van Rene's Tools

*Laatst bijgewerkt: 29 december 2026*

Rene's Tools (in de app: "Tools") is een Android-app van Rene van Es (Rotterdam) met hulpmiddelen zoals notities,
PDF's, radio, podcasts, routes, backups, VPN, facturen, bankzaken en een lokale assistent. De app is vrije software:
de volledige broncode staat openbaar op [GitHub](https://github.com/renevanes/renes-tools), zodat iedereen kan nagaan
wat hieronder staat.

Er zijn twee uitvoeringen: de **GitHub-versie** (te downloaden van GitHub, werkt zichzelf bij) en een eventuele
**Play-versie** (via Google Play). Dit beleid geldt voor allebei; wat alleen in de GitHub-versie zit, staat apart
aangegeven.

## Het uitgangspunt

- De app heeft **geen eigen server** en geen account. Er is geen database bij de maker waarin jouw gegevens terechtkomen.
- De maker **verzamelt, verkoopt en deelt geen persoonsgegevens** en verwerkt dus ook geen persoonsgegevens van jou.
  Er zitten geen advertenties in de app en geen advertentie- of analysediensten van derden.
- Wat de app leest of wat je in de app maakt, wordt **op je telefoon** verwerkt en bewaard. Het gaat alleen naar
  buiten als je daar zelf voor kiest (een tool die een dienst gebruikt, een backupplek, je eigen cloud) of in de
  gevallen die hieronder staan.
- Wachtwoorden, VPN-sleutels, koppelingen (zoals Spotify en Google) en je bankgegevens worden op de telefoon
  **versleuteld** bewaard. Bankzaken verlaten de telefoon nooit.
- De lokale assistent, slim zoeken en het uitschrijven van gesprekken werken **op de telefoon zelf**. Er gaat niets naar
  een AI-dienst op internet; alleen het model wordt eenmalig gedownload. Noem je in de assistent zelf een MCP-koppeling
  (zoals "Zoek in AI Report naar …") of zet je er een aan met de knop Connector boven het invoerveld (een koppeling, of
  Internet via de zoekdienst Exa; alleen voor dat gesprek: elke vraag gaat er dan naartoe tot je hem uitzet), dan gaat alleen je vraag naar die dienst; het antwoord maakt het taalmodel op de telefoon.
- **Avondmodus** (alleen de GitHub-versie; een tegel in het menu ⋯ van de speler, Instellingen van Podcasts of een tegel in de snelle instellingen): zet het volume en, als je
  Tools toestemming gaf om systeeminstellingen te wijzigen, de helderheid van het scherm zacht, en bij het uitzetten terug.
  Alles gebeurt op de telefoon; er gaat niets naar buiten.
- **Opdracht geven** (snelkoppeling, tegel in de snelle instellingen, widget, en als je Tools zelf als digitale
  assistent van Android kiest): opent de assistent met de microfoon aan. Wat je zegt wordt op de telefoon uitgeschreven;
  een afspraak, herinnering of notitie wordt pas gemaakt na je tik, en een afspraak gaat alleen naar de agenda die je
  kiest (een Google-agenda via de agenda van de telefoon).
- **Schermafbeeldingen** (Instellingen → Schermafbeeldingen): ID-kopie afschermen, Stamgegevens en Bankzaken laten
  standaard geen schermafbeelding of schermopname toe. Je kunt dat per onderdeel toestaan. Dan kan ook een
  app die je scherm opneemt of deelt vastleggen wat daar staat, en komt een schermafbeelding in je galerij en eventueel in
  een backup van je foto's. Het voorbeeld in Recente apps blijft altijd afgeschermd. Die keuze gaat niet mee in de
  Google-backup van Android (wel in de versleutelde backup van alle appgegevens).
- **Toepassingen** (Instellingen → Toepassingen): een toepassing die je uitzet, verdwijnt uit de app en doet ook op de
  achtergrond niets meer (geen taken, wekkers of verbindingen); wat je erin bewaarde blijft staan.

## Welke gegevens de app gebruikt

De app vraagt een toestemming in de regel pas als je een tool gebruikt die hem nodig heeft. Je kunt elke toestemming
weigeren of later intrekken in de Android-instellingen; de tool die hem nodig heeft, werkt dan niet of maar gedeeltelijk.
Alles in deze tabel blijft op de telefoon, behalve wat onder "Wanneer er iets de telefoon verlaat" staat.

| Gegevens (toestemming) | Waarvoor |
|---|---|
| Contacten | Contactenbackup en -beheer met wijzigingsgeschiedenis, namen bij gesprekken en berichten, en in Stamgegevens alleen het contact dat je zelf kiest (telefoon en e-mail daarna actueel uit dat contact) |
| Locatie, ook op de achtergrond | Mijn routes, Mijn auto (parkeerplek en ritten), het weer op het startscherm, automatiseringen op een plek, Apparaten, Locatie kiezen. Op de achtergrond alleen als je een automatisering op een plek of Apparaten aanzet |
| Microfoon | Muziekherkenning, spraaknotities, de assistent, Slaappraat |
| Camera | QR-codes scannen (bijvoorbeeld voor de VPN), een foto van een rekening maken in Betalen, een brief scannen in de Documentenkluis, een bonnetje fotograferen in Facturen (Bonnetje toevoegen) en de QR-code van een website scannen in de Authenticator; het beeld wordt alleen op de telefoon gelezen en (bij Betalen als je dat aan laat) versleuteld in je documentenkluis bewaard, nooit in je galerij |
| Agenda (lezen en schrijven) | Check-in, de agenda-widget en de tool Agenda: afspraken uit de agenda's van de telefoon tonen en, als je dat kiest, een afspraak in zo'n agenda zetten. Zet je een afspraak in een Google-agenda, dan stuurt de agenda-app van de telefoon hem naar Google; Tools praat zelf niet met Google. Zet je Synchroniseren aan (Agenda → Instellingen), dan zet Tools ook je eigen afspraken in de agenda die je kiest en/of haalt het de afspraken uit die agenda op, zo vaak als je kiest; ook dat gaat alleen via de agenda van de telefoon |
| Telefoon (status, bellen) | Bellen vanuit de app en herkennen of er een gesprek is (ook voor Doorspelen als er gebeld wordt: alleen of het overgaat of is opgenomen, geen nummer of naam; pauzeert de speler, dan zegt het foutlogboek waardoor en of er toen gebeld werd). In de GitHub-versie leest de Beveiligingscheck ook of je provider meldt dat oproepen worden doorgeschakeld, en een afgeleide code van je SIM en provider (geen nummer) om te zien of die sinds je vorige eigen scan veranderde; die code blijft op de telefoon en gaat in geen backup mee |
| Apparaten in de buurt (Bluetooth, wifi) | Het overzicht van apparaten in de buurt |
| Meldingen lezen (meldingstoegang) | Meldingsgeschiedenis: een overzicht van meldingen op je telefoon, dus ook berichten van anderen. Alleen voor jezelf, op de telefoon. In de GitHub-versie ook de WhatsApp-assistent (standaard uit): leest nieuwe WhatsApp-berichten uit de meldingen, vult aan uit je leesbaar gemaakte WhatsApp-backup en laat het taalmodel op de telefoon ze samenvatten. De berichten blijven zo lang als je kiest (standaard een week) op de telefoon en gaan alleen mee in de versleutelde backup (gevonden afspraken en taken tot een maand); zet je een afspraak zelf in je agenda en is dat een Google-agenda, dan gaat die met de naam van de chat naar Google; een antwoord gaat pas via WhatsApp weg nadat jij op Versturen tikt |
| Alle bestanden (bestandstoegang) | WhatsApp-backup (met de inhoud van je chats, ook berichten van anderen, die je met je eigen sleutel leesbaar kunt maken) en gesprekken uitschrijven; Bestanden (alleen de GitHub-versie): bladeren, openen en beheren op je telefoon, en ruimte vrijmaken (grote, dubbele en oude bestanden, ook in Downloads en de mappen van je berichtenapps); alles blijft op de telefoon, niets gaat naar buiten |
| Gebruikstoegang | Schermtijd en gebruik bij de tool Gebruik; in de GitHub-versie ook het dataverbruik per app in de Beveiligingscheck |
| Boven andere apps | De zwevende speler |
| Toegankelijkheid | Automatiseringen die in andere apps tikken, en herkennen hoe je ontgrendelt (Gebruik) |
| VPN | Je eigen VPN-verbindingen. In de GitHub-versie ook de Servercontrole van de Beveiligingscheck (standaard uit): een VPN die alleen op de telefoon bestaat. Alleen de DNS-vragen (welke server een app opzoekt) lopen erdoor; Tools noteert per app de naam van de server en stuurt de vraag ongewijzigd door naar de DNS van je eigen netwerk. Je overige internetverkeer gaat er buitenom en er is geen server van Tools of van iemand anders bij. Zolang hij aan staat houdt Tools ook bij wanneer microfoon en camera in gebruik zijn (alleen het tijdstip, of het scherm aan was en of er gebeld werd, en de app die toen in beeld was). Dat alles blijft 30 dagen op de telefoon en gaat in geen backup mee. Uitzetten kan in de app, met de melding, met de VPN-tegel en bij VPN in de instellingen van Android; lukt het opzoeken een tijd niet, dan zet Tools hem zelf uit |
| Meldingen tonen | Voortgang, herinneringen en de bediening van de speler |
| Nachtmetingen van je CPAP (geen toestemming nodig) | CPAP-analyse: metingen uit een myAir-export die je zelf kiest. Versleuteld op de telefoon; niet in de Google-backup, wel in de versleutelde backup van alle appgegevens. Er gaat niets naar ResMed of een andere dienst |

### Alleen in de GitHub-versie

| Gegevens (toestemming) | Waarvoor |
|---|---|
| Sms (lezen) | Sms-backup, zoeken in je sms'jes, een inlogcode van een leverancier uit een sms halen |
| Belgeschiedenis | Oproepen, backup van de belgeschiedenis, Auto redial |
| Gesprekken opnemen (via toegankelijkheid) | Je eigen telefoongesprekken opnemen en op de telefoon uitschrijven |
| Apparaatbeheer en camera | Gebruik: mislukte ontgrendelpogingen bijhouden en, als je dat aanzet, een stille foto met de voorcamera bij (mislukt) ontgrendelen. Die foto kan iemand anders laten zien die je telefoon probeert te ontgrendelen; hij staat versleuteld in de app, nooit in je galerij |
| Apps installeren | De app werkt zichzelf bij vanaf GitHub |
| Systeeminstellingen wijzigen | Scherm 's avonds zacht (Instellingen → Weergave) en de Avondmodus: de helderheid van de telefoon laag zetten en daarna terug. Alleen de helderheid; je geeft deze toegang zelf in Android |
| Alle geïnstalleerde apps kunnen zien | Beveiligingscheck: de apps op je telefoon nalopen (ook apps zonder pictogram) op bekende stalkerware, toegang om mee te kijken en herkomst, en instellingen zoals eigen certificaten, een proxy en foutopsporing. De appinventaris en de volledige scanuitkomst blijven op de telefoon en gaan in geen enkele backup mee; alleen wat je als in orde markeerde staat in de versleutelde backup van alle appgegevens. Een melding over een bevinding noemt niet wat er gevonden is. Er gaan geen gegevens over afzonderlijke apps naar een dienst |

## Wanneer er iets de telefoon verlaat

Elke dienst die de app benadert, ziet daarbij het IP-adres van je telefoon en een technische naam van de app; dat is
bij elke internetverbinding zo. Daarnaast:

**Vanzelf, zonder dat je een tool opent:**

| Dienst | Wanneer | Wat er naartoe gaat |
|---|---|---|
| GitHub (alleen de GitHub-versie) | Bij het openen van de app, hooguit eens per half uur, en eens per dag op de achtergrond; is er een nieuwe versie, dan wordt die vanzelf gedownload (standaard aan, alleen via wifi; uit te zetten bij Versie en updates). Installeren doe je zelf | Een vraag om de nieuwste versie en de download van de app (de app zelf komt uit een release op GitHub, via `release-assets.githubusercontent.com`); niets persoonlijks |
| Open-Meteo | Weer op het startscherm en de weerwidget, als je die gebruikt | De laatst bekende locatie van de telefoon (op ongeveer 10 meter) of een plaatsnaam |
| Hugging Face | Een onderbroken download van een AI-model gaat vanzelf verder | Niets persoonlijks |
| GitHub, voor de Beveiligingscheck (alleen de GitHub-versie) | Eens per week, alleen via wifi (uit te zetten bij de instellingen van de Beveiligingscheck), en als je daar op Nu bijwerken tikt | Een vraag om de openbare lijst met bekende stalkerware van het project stalkerware-indicators (Echap) en de openbare lijsten met spyware van het MVT-project (onder meer van Amnesty International; raw.githubusercontent.com). De bestanden worden in hun geheel gedownload en op de telefoon vergeleken; er gaat niets over je apps of de servers die ze opzoeken mee |
| Je eigen privé GitHub-repository, map `beveiligingscheck/` (alleen de GitHub-versie) | Als je Rapport versturen bevestigt, of na apart aanzetten hooguit eenmaal per 24 uur de nieuwste scan, volgens je netwerkinstelling | Scanmoment, Tools-versie, Android-API, welke controles lukten, aantallen per categorie en ernst, aantallen gewijzigde apps en de revisie van de openbare lijst. Een willekeurige installatiecode in de bestandsnaam houdt rapporten per toestel uit elkaar. Appnamen, pakketnamen, appcertificaten en netwerkadressen blijven op de telefoon. |

**Taken op de achtergrond:** podcasts ophalen en vanzelf downloaden (staat standaard aan voor de podcasts die je volgt, alleen via wifi tenzij je dat uitzet; uit te zetten bij Instellingen van Podcasts), en wat je zelf hebt aangezet: de Spotify-backup, facturen ophalen en
aanleveren, de gegevens van Toiletten en douches bijwerken, de bronnen die je volgt in Signalen (zo vaak als je per bron kiest; de bron Beveiligingscheck scant alleen op de telefoon en gebruikt geen internet), Pakketten nakijken bij de vervoerder tot ze bezorgd zijn en, als je Vanzelf uit Gmail aanzet, je mail doorzoeken op volgcodes, het scanrapport van de Beveiligingscheck (als je dat apart aanzet), Agenda synchroniseren met de agenda van de telefoon (zonder eigen internet; de agenda-app van de telefoon stuurt het naar Google), de WhatsApp-assistent (als je die aanzet: nieuwe berichten laten samenvatten door het taalmodel op de telefoon, zonder internet), de wekelijkse statistieken, het opgeschoonde foutlogboek en, als je Vanzelf sturen aanzet, Diagnose (zie hieronder). Ze gebruiken de diensten uit de volgende tabel.

**Als je een tool gebruikt of iets instelt:**

| Dienst | Wanneer | Wat er naartoe gaat |
|---|---|---|
| AudD (muziekherkenning) | Als je een nummer laat herkennen, met je eigen AudD-sleutel | Een kort geluidsfragment |
| Spotify | Als je Spotify koppelt voor een backup of afspeellijsten | Inloggen via Spotify; je gegevens komen naar de telefoon, afspeellijsten kunnen op jouw verzoek worden aangepast |
| Google (Gmail, Google Drive) | Als je Google koppelt voor facturen | Inloggen via Google. De app leest in Gmail alleen mails die op facturen lijken en, als je Vanzelf uit Gmail bij Pakketten aanzet, mails van de laatste twee weken op volgcodes (alleen-lezen), slaat facturen op in je eigen Drive (alleen bestanden die de app zelf maakt) en mailt ze, als je dat aanzet, naar ontvangers die je zelf instelt. Bij Reisverzoek ondertekenen zoekt de app (alleen lezen, als je op Zoeken tikt) in je mail van de laatste dagen naar een toestemmingsformulier als PDF en zet, als je het recht Concepten aanzet, een conceptantwoord met de bijlagen in je eigen Gmail (Google noemt dat recht ook versturen, maar Tools maakt alleen een concept); versturen doe je zelf. Het gekozen formulier en wat je invulde staan als concept versleuteld op de telefoon (hooguit 30 dagen zonder wijziging, instelbaar) en gaan in geen backup mee |
| Je eigen mailserver of eigen cloud | Als je die instelt | Wat je daarheen laat sturen |
| Je accountant of boekhouder (via Google, je eigen mailserver of eigen cloud) | Als je een ontvanger instelt bij Facturen → Aanleveren | Facturen en, als die ontvanger bonnetjes krijgt, bonnetjes: standaard meteen na Bewaren (de PDF met winkel, datum, bedrag, btw, betaalwijze, categorie en je notitie); per ontvanger in te stellen op mee met de facturen of nooit |
| Websites van je leveranciers of bank (bijv. KPN, Ziggo, Rabobank) | Als je facturen of transacties laat ophalen | Je logt in op je eigen account (de app bewaart je inlognaam en, versleuteld, je wachtwoord voor leveranciers); wat wordt opgehaald blijft op de telefoon |
| Website van je bank (bijv. Rabobank), vanuit Betalen | Als je een betaling klaarzet bij je bank | Je logt zelf in met de app van je bank; Tools vult in het formulier voor een overboeking de naam, het IBAN, het bedrag en het kenmerk of de omschrijving in. Versturen en ondertekenen doe je zelf; Tools bewaart geen inloggegevens |
| Een betaallink uit de QR-code op een rekening (bijv. iDEAL) | Alleen als je in Betalen op "Betalen via de link" tikt en het getoonde adres bevestigt | Je browser of de app van je bank opent het adres uit de QR-code; Tools stuurt zelf niets mee |
| DuckDuckGo (zoeken op internet), vanuit Betalen | Alleen als je bij een betaling op "Zoek het rekeningnummer op internet" tikt en dat bevestigt | Je browser zoekt naar het rekeningnummer van de ontvanger; verder gaat er niets van de rekening mee. Of een rekeningnummer van een bekende organisatie is (zoals het CJIB of de Belastingdienst), kijkt Tools zelf op de telefoon na met een lijst in de app |
| OpenStreetMap | Bij het tonen van een kaart | Welke kaarttegels nodig zijn (het getoonde gebied) |
| OpenStreetMap-notities (Toiletten en douches) | Alleen als je bij een plek zelf kiest om iets door te geven | Een anonieme, openbare notitie met precies de tekst die je op het scherm ziet, op die plek; OpenStreetMap ziet je IP-adres. Zolang zo'n notitie open staat, kijkt de app hooguit eens per dag bij het bijwerken of hij al is afgehandeld |
| GitHub, vanuit Publiceren en tests (alleen de GitHub-versie) | Als je bij Versie en updates het scherm Publiceren en tests opent of ververst, en elk uur (standaard alleen via wifi) als je in Signalen de bron Publiceren en tests aanzet | Een vraag om de stand van de openbare repository (runs en open punten; bij het openen van het scherm ruim 1 MB); niets persoonlijks, GitHub ziet je IP-adres |
| GitHub en de gegevensbronnen die aan staan (Toiletten en douches; de standaardbronnen staan vanzelf aan, je kunt ze uitzetten) | Bij het ophalen van de gegevens | Niets persoonlijks: de bestanden worden in hun geheel gedownload en het zoeken gebeurt op de telefoon, dus je plek gaat niet mee |
| Nieuwssites en feeds die je kiest | Bij het ophalen van nieuws | Een vraag om de feed, de sitemap of de kop van een artikelpagina (bij artikelpagina's met de talen van de telefoon, zoals een browser dat doet); afbeeldingen bij artikelen komen rechtstreeks van de site, tenzij je ze uitzet. Je plek, je gelezen artikelen en je bronnenlijst blijven op de telefoon |
| Nieuwssites waar je inlogt | Als je bij een bron zelf inlogt of een cookiekeuze maakt | Je logt op de echte site zelf in (Tools bewaart geen wachtwoord); de cookies van die inlog gaan alleen mee naar de sites van die bron. Stuurt de site vernieuwde inlogcookies terug, dan bewaart Tools die, zoals een browser; na ophalen bij je bank (Bankzaken) of een betaling klaarzetten (Betalen) wist Tools de sessiecookies en zet alleen deze inlogcookies terug. Ben je uitgelogd, dan krijg je één melding; daarbij gaat niets naar buiten |
| Videodiensten in artikelen (nu mave, video-dns.com) | Als je een artikel in Tools leest met een video van zo'n dienst | Tools haalt de pagina van de videospeler zelf op (dezelfde vraag die de site anders zou doen, met de cookies van die dienst alleen als cookies van derden bij de bron aan staan) en zet er een klein script in dat onthoudt waar je was. Die tijd (per video het adres en de plek, hooguit 90 dagen) blijft in de opslag van de speler in de app; staat de Google-backup van Android aan, dan kan Android hem daarin meenemen. Er gaat niets extra naar buiten |
| Websites die je volgt in Signalen | Als Signalen een bron nakijkt (zo vaak als je per bron kiest) of bij Proef | Een vraag om de pagina die je invulde en om de pagina's van nieuwe berichten die bij je trefwoorden passen (alleen https, alleen op die site). Volg je in Signalen het nieuws op trefwoorden, dan haalt Tools de nieuwsbronnen uit Nieuws ook op de achtergrond op (bij een bron waar je bent ingelogd met de cookies van die inlog, alleen naar de sites van die bron). Bronnen uit Tools zelf (Agenda, Facturen, Notities, taken, Pakketten, de WhatsApp-assistent en de Beveiligingscheck) leest Signalen alleen op de telefoon. Je trefwoorden, de gevonden berichten en wat je ermee doet blijven op de telefoon |
| DHL, PostNL, DPD en GLS (Pakketten, alleen de GitHub-versie) | Als je een pakket volgt: bij toevoegen, bij Nu nakijken en vanzelf tot het bezorgd is (vaker als het vandaag komt) | Een vraag naar de stand bij de openbare volgpagina van die vervoerder, met alleen de volgcode en de postcode als die nodig is (PostNL, GLS) of in de link stond. Bekijk bij de vervoerder opent die pagina in je browser. |
| De website achter een link (Veilig openen, alleen de GitHub-versie) | Alleen als je bij een link op Eindbestemming opzoeken of Veilig openen tikt | Eindbestemming opzoeken: Tools vraagt de link zelf op, zonder cookies, en volgt de doorverwijzingen (hooguit tien, alleen naar openbare adressen, niet naar je telefoon of thuisnetwerk). Veilig openen: de site laadt in een afgeschermd venster zonder cookies of opslag van eerder. Elke site onderweg ziet je IP-adres en weet dat de link geopend is; bij een link die alleen voor jou gemaakt is, weet de afzender dat dus ook. Het nakijken van de link zelf gebeurt op de telefoon, zonder internet |
| MCP-koppelingen: AI Report (mcp.aireport.nl) en MCP-servers die je zelf toevoegt (alleen de GitHub-versie) | Als je bij Instellingen → Koppelingen → MCP-koppelingen inlogt of verbindt, en daarna alleen als je zelf iets vraagt: zoeken op het scherm van de koppeling, in Nieuws (Zoeken in het archief) of in de assistent (zoals "Zoek in AI Report naar …", of elke vraag in een gesprek waarin je de koppeling met de knop aanzette), of een tool gebruikt | Inloggen gaat in je browser bij die dienst zelf (Tools ziet je wachtwoord niet); daarbij meldt Tools zich aan met de naam Tools en een terugkeeradres op de telefoon zelf (127.0.0.1). Daarna gaan alleen je zoekvraag of wat je in een tool invult naar die server, met de sleutel van je inlog. Een tool die iets kan veranderen gebruikt Tools alleen na je bevestiging, elke keer. Wat terugkomt blijft op de telefoon; een kort antwoord van de assistent maakt het taalmodel op de telefoon zelf. |
| Exa (mcp.exa.ai, een zoekdienst in Amerika; alleen de GitHub-versie) | Alleen als je zoeken op internet één keer toestond, en daarna alleen als je er zelf om vraagt: in een gesprek waarin je Internet aanzet met de knop Connector, met "zoek op internet naar …", of op het scherm van de koppeling | Je zoekvraag, zonder account en zonder gegevens over jou (of met je eigen sleutel van Exa als je die invult). Exa ziet ook je IP-adres. Wat terugkomt leest het taalmodel op de telefoon; de gevonden pagina's opent Tools alleen als je op een link tikt. |
| ntfy.sh (of een andere ntfy-server die je op de pagina kiest), en bij Rechtstreeks met STUN aan de STUN-server van Google (Klembord delen, alleen de GitHub-versie) | Alleen terwijl een sessie van Klembord delen loopt die je zelf startte door de QR-code van de pagina te scannen (hooguit een uur, stopt als je het scherm verlaat) | Via internet: versleutelde stukken (AES-256-GCM, met een sleutel die alleen in de QR-code staat) naar een onderwerp bij ntfy.sh of de ntfy-server die je op de pagina koos (die staat dan in de QR-code) dat uit die sleutel volgt, zonder opslag bij de dienst; die server ziet je IP-adres en wanneer er iets gaat, niet wat je deelt. Rechtstreeks: geen dienst ertussen; zolang Ook via een ander netwerk aan staat (standaard aan, uit te zetten bij de instellingen en op de pagina), vraagt de telefoon de STUN-server van Google naar zijn adres op internet (Google ziet je IP-adres). De pagina zelf staat op GitHub Pages (renevanes.github.io); die laad je in je eigen browser. |
| Apple (podcasts zoeken en de top 40) | Als je podcasts zoekt of bekijkt | Je zoekterm |
| radio-browser.info | Als je radiozenders zoekt of afspeelt | Je zoekterm en een telling bij afspelen |
| Omny (api.omny.fm, traffic.omny.fm; alleen de GitHub-versie) | Als je de Radiogids van BNR opent of een uitzending kiest | Alleen de vraag naar de lijst programma's of uitzendingen van BNR, en het geluidsbestand dat je afspeelt |
| Oorboekje (www.oorboekje.nl) en NPO Radio 1 (www.nporadio1.nl, entry.cdn.npoaudio.nl); alleen de GitHub-versie | Als je bij Radio het tabblad Gids of de gids van een zender opent, of een uitzending van NPO Radio 1 kiest | Alleen de vraag naar de programmering van de zender (hooguit eens per dag per zender bij Oorboekje), en het geluidsbestand dat je afspeelt |
| Radiostreams, podcastfeeds, hoofdstukken van afleveringen, hoesjes en zenderlogo's | Als je luistert of afleveringen ophaalt (hoofdstukken: om reclame over te slaan, alleen via https) | Alleen wat nodig is om de stream of het bestand op te halen, bij de server van de zender of podcast (of een dienst die de uitgever in de feed noemt) |
| Chromecast of ander afspeelapparaat in je eigen netwerk | Als je naar zo'n apparaat cast | Het adres van de stream, de titel en de hoes |
| Hugging Face | Als je een AI- of spraakmodel downloadt | Niets persoonlijks |
| Je eigen VPN-server of VPN-aanbieder | Als je een VPN-verbinding gebruikt | Je internetverkeer, zoals bij elke VPN |
| Zelftest | Als je de zelftest start | Een proefverbinding met radio-browser.info, een radiostream en AudD |
| Andere apps (kaarten, zoeken, YouTube Music) | Als je op zo'n link tikt | De app opent de andere app; daarvoor geldt die app |

Bij elke dienst geldt het privacybeleid van die dienst zelf.

### Statistieken voor verbeteringen

Staat standaard aan, maar er gaat niets weg tot je zelf een eigen (privé) GitHub-repository en sleutel instelt. Dan
stuurt de app eens per week (of elke dag of maand, wat je kiest) een rapport naar **jouw eigen** repository, met alleen: per soort logregel een aantal, bij
een vastloper het soort fout en de plek in de code van de app, de versie van de app, het merk en model van de
telefoon, de Android-versie, de periode, of de app op de achtergrond beperkt wordt, en een willekeurige code van 8
tekens voor deze installatie. Nooit namen, berichten, telefoonnummers, bestandsnamen, adressen of locaties. Je zet het
uit bij Instellingen → Foutrapport en statistieken → Statistieken. Met "Alleen via wifi" (op het overzicht van dat
scherm) gaat er vanzelf niets via mobiele data. "Verbinding testen" (bij Bestemming) zet een klein bestand met alleen de
tijd en de versie van de app in de map `verbinding` van die repository.

### Foutlogboek

Het foutlogboek van de app (technische meldingen: welke actie, wat er misging, in welk scherm en waar in de code) gaat, zodra je die
repository en sleutel hebt ingesteld, een paar minuten na een nieuwe melding naar dezelfde eigen (privé) repository, in
de map `logboek`, zodat je samen met Claude een probleem kunt nazoeken. Alleen wat nieuw is sinds de vorige keer, hooguit
eens per uur (als er iets misging hooguit eens per kwartier, na een vastloper na een paar minuten; je kunt ook kiezen
voor hooguit eens per uur of eens per dag). Claude leest de map
alleen met leesrechten (bij het wekelijkse onderhoud of als je erom vraagt) en lost op wat er misgaat; in de openbare
repository komen daaruit alleen soorten meldingen en aantallen, nooit de tekst. Vooraf zo goed mogelijk opgeschoond: e-mailadressen, telefoon- en
rekeningnummers, lange nummers, sleutels, webadressen, paden, bestandsnamen, IP-adressen, postcodes en gelezen inhoud
(zoals de tekst van een beschadigd bestand) gaan eruit; logregels van de app horen zulke gegevens bovendien niet te bevatten.
Tools verstuurt alleen als GitHub die repository als privé meldt. Staat standaard aan; uit te zetten bij Instellingen →
Foutrapport en statistieken → Foutlogboek (Vanzelf naar je repository). Daar zie je ook vooraf wat er de volgende keer meegaat en, bij
Diagnose, wanneer er iets verstuurd is. De Play-versie verstuurt het foutlogboek niet.

### Diagnose

Om een probleem na te zoeken legt een tool vast wat er bij een actie gebeurde, bijvoorbeeld de tekst die Betalen uit
een rekening las en wat daaruit herkend is. Dat bevat inhoud (namen, adressen, nummers). Het staat alleen in het
geheugen van de app, hooguit een uur (of een kwartier of vier uur, wat je kiest), en is weg zodra de app stopt; vastleggen kun je ook helemaal uitzetten; het komt niet in een bestand of backup. Het verlaat de telefoon
alleen als je bij Instellingen → Foutrapport en statistieken → Diagnose zelf een stuk kopieert of verstuurt (na een
vraag), of als je daar "Vanzelf sturen" aanzet (staat uit; aanzetten vraagt eerst). Versturen gaat naar dezelfde eigen
(privé) GitHub-repository als de statistieken, in de map `diagnose`; Tools verstuurt alleen als GitHub die repository als privé meldt. Webadressen in de gelezen tekst van een rekening (zoals een betaallink) laat Betalen zo veel mogelijk weg. Bij "Wat de telefoon verliet" staat wat er verstuurd is
(tijd, tool en omvang). De Play-versie verstuurt geen diagnose.

### Melden of voorstellen

Bij Melden of voorstellen (de knop rechtsboven op elk scherm, of Instellingen → Foutrapport en statistieken) beschrijf je
zelf een probleem, idee, verbetering of uitbreiding. Tools voegt toe welk scherm en welke tabbladen open waren, de versie, het opgeschoonde foutlogboek
van de laatste 48 uur en, bij Facturen, hoe de leveranciers en facturen in elkaar zitten. Namen, adressen, domeinen,
nummers en bedragen gaan daar niet mee: elke waarde wordt een kort kenmerk dat op de telefoon gemaakt wordt en niet terug
te rekenen is. Wat je zelf typt, wordt opgeschoond zoals het foutlogboek (e-mailadressen, nummers en adressen eruit); een naam die je zelf typt, gaat wel mee. Je ziet eerst de hele tekst; pas na Versturen
gaat precies die tekst naar dezelfde eigen (privé) GitHub-repository, in de map `melding` (Tools verstuurt alleen als
GitHub die repository als privé meldt), en maakt Tools er in die repository een issue van met de kop en je eigen
omschrijving. De stand van dat issue leest Tools terug als je het scherm opent. Kopiëren kan ook. De Play-versie verstuurt geen meldingen.

## Backups

- Backups die je in de app maakt (contacten, sms, notities, alle appgegevens enzovoort) gaan naar een map of plek die
  **jij** kiest. De backup van alle appgegevens is versleuteld met een wachtwoord dat alleen jij kent.
- Staat de Google-backup van Android aan, dan neemt Android ook een deel van de appgegevens mee naar **je eigen**
  Google-account: onder andere je notities, waar je was in video's bij nieuwsartikelen, je muziekgeschiedenis, je parkeerplek en ritten, opgeslagen plekken
  (automatiseringen, Locatie kiezen, weer), inlognamen bij leveranciers en je instellingen. Wachtwoorden, sleutels,
  koppelingen, de kluis, je bankgegevens, je eigen afspraken in Agenda, je nieuwsbronnen en inlogcookies, je bronnen en berichten in Signalen, je betalingen in Betalen, je pakketten, je keuzes in de Beveiligingscheck en je MCP-koppelingen gaan daar
  bewust niet mee (de kluis, Agenda, Nieuws, Signalen, Betalen, Pakketten, de Beveiligingscheck en de MCP-instellingen wel in de versleutelde backup van alle appgegevens, de sleutel van een MCP-inlog nergens; de betalingen in Betalen staan, net als het facturendossier, in de afgeschermde opslag van de app en niet apart versleuteld). Je zet de Google-backup uit in de instellingen
  van Android.

## Bewaren en verwijderen

Gegevens blijven op de telefoon tot je ze in de app verwijdert of de app verwijdert. Bij het verwijderen van de app
wist Android alles wat de app op de telefoon bewaarde. Backups en bestanden die je zelf ergens anders hebt neergezet
(een map, je Google Drive, je eigen cloud, je Google-backup) blijven daar staan; die beheer je zelf.

Verwijder je in Bestanden (alleen de GitHub-versie) iets, dan gaat het eerst naar een verborgen prullenbak op dezelfde
opslag en is het pas na 30 dagen echt weg (in te stellen van 1 tot 90 dagen, of de prullenbak uit). Die prullenbak gaat in
geen backup mee. In de wachtwoordmanager blijven verwijderde items standaard 30 dagen in de prullenbak en van elk item
standaard 10 eerdere versies; beide stel je in bij de instellingen van de wachtwoordmanager.

## Kinderen

De app is niet bedoeld voor kinderen jonger dan 16 jaar.

## Wijzigingen

Verandert er iets aan dit beleid, dan staat de nieuwe versie op deze plek, met de datum bovenaan. De geschiedenis van
alle wijzigingen is te zien op GitHub.

## Contact

Vragen over privacy: mail naar [contact@esape.nl](mailto:contact@esape.nl) of open een
[issue op GitHub](https://github.com/renevanes/renes-tools/issues). Een
beveiligingsprobleem meld je privé via [Report a vulnerability](https://github.com/renevanes/renes-tools/security/advisories/new).
Heb je een klacht over hoe met persoonsgegevens wordt omgegaan, dan kun je ook terecht bij de
[Autoriteit Persoonsgegevens](https://autoriteitpersoonsgegevens.nl).

---

## English summary

Rene's Tools has no server and no account. The developer does not collect, sell or share personal data, and the app
contains no ads or third-party analytics. The app processes data on the phone (contacts, location including background
location for place-based automations, microphone, calendar (read and write, for the Agenda tool; appointments you
put in a Google calendar, also through the optional Agenda sync, are synced by the phone's own calendar app), notifications history (in the GitHub version also the optional WhatsApp assistant, off by default: it reads new WhatsApp messages from notifications, has them summarised by the language model on the phone, and sends a reply only after you tap Send), files of other apps for WhatsApp
backup and call transcription, usage stats, camera for QR codes, photographing a bill in Betalen and scanning letters into the document vault (handled on the phone only, never in your gallery), and, in the GitHub version only, SMS, call log, call recording and an
optional silent front-camera photo on (failed) unlock, and the list of installed apps, the call forwarding indicator and a derived SIM/provider code for the Security check, which stay on the phone; its optional Server check (off by default) is a VPN that exists only on the phone: only DNS lookups pass through it, are noted per app and forwarded unchanged to your own network's DNS, while it is on it also notes when the microphone and camera are in use, and all of this stays on the phone for 30 days and is never backed up; and changing system settings, only the screen brightness for Dim screen in the evening). Data leaves the phone only for services you use: AudD (short
audio clip), Spotify, Google (read-only Gmail search for invoices and, if you turn it on, parcel tracking codes; Drive; sending invoices; if you turn it on, a draft reply to a travel consent request that you send yourself), your own mail server or
cloud, supplier and bank websites, news sites and feeds you choose (optionally with your own login on the real
site), OpenStreetMap (map tiles and, only when you choose to share a toilet location, a public anonymous note), Apple's podcast search, radio-browser.info, Omny (the BNR broadcasts in the Radio guide, only when you open it), Oorboekje and NPO Radio 1 (the programme schedule in the Radio guide, only when you open it), radio streams and podcast
feeds, Chromecast in your network, Hugging Face (model downloads), your VPN, websites you follow in Signalen, your bank's website when you pre-fill a payment in Betalen (you sign it yourself), payment links from a bill's QR code and a DuckDuckGo search, both only after you confirm, video player services in news articles, podcast chapter files, the parcel carriers DHL, PostNL, DPD and GLS (tracking code and, where needed, postcode), the website behind a link only when you tap Find final destination or Open safely, MCP servers you connect (AI Report or your own; only your search or tool input, after you log in in your browser), the search service Exa (mcp.exa.ai, only your search, only after you allowed internet search and ask for it), and ntfy.sh during a Share clipboard session you start yourself (only encrypted pieces; ntfy.sh sees your IP address, not the content; the Direct mode uses no service, or Google's STUN server only if you allow other networks). Automatically: weather (approximate
location to Open-Meteo), resuming model downloads and, in the GitHub version, a weekly download of public lists of known stalkerware and spyware from GitHub (Wi-Fi only, can be turned off; nothing about your apps is sent), update checks and downloading a new app version in advance (on by default, Wi-Fi only; installing is up to you) (and, when you open Publishing and tests or turn on that Signals source, the public status of the repository on GitHub). Optional weekly
statistics (counts, crash type and location in the code, app version, device make/model, Android version, random
install id) and the error log (technical messages, at most hourly, cleaned up as well as possible first: email addresses, phone and account numbers, long numbers, keys, web addresses, paths, file names, IP addresses, postcodes and read content are removed; on by default once you set up the repository, can be turned off) go only to your own private GitHub repository; Diagnose (content such as text read from a bill) only when you copy or send it yourself or turn on automatic sending, and only to that repository when GitHub reports it as private. A report or suggestion (Report or suggest: a problem, idea, improvement or extension) goes there only when you send it, after you have seen the whole text, together with an issue in that same private repository; it contains your own description (cleaned up), the screen, the cleaned-up error log and, for Invoices, the structure of suppliers and invoices as short one-way markers, never names, addresses, numbers or amounts. A Security check report (counts and categories only, no app names) goes to the same private repository only when you send it or turn on daily reports. CPAP measurements you import stay encrypted on the phone. The assistant and transcription run on the device (only if you name an MCP connection, such as "Search AI Report for …", is your search sent to that service); Give a command (shortcut, tile, widget, Android assistant) only opens the assistant with the microphone on; an appointment, reminder or note is only made after your tap. Android's
Google backup may include notes, positions in videos in news articles, music history, parking/trips, saved places and settings, but never passwords, keys or
bank data, your own Agenda appointments, news sources, parcels, Security check choices or MCP connections. You can allow screenshots per section (ID copy, Master data, Banking); they then end up in your gallery. Uninstalling removes the app's data from the phone. Questions: contact@esape.nl or an issue on
[GitHub](https://github.com/renevanes/renes-tools/issues).

## ID-kopie afschermen / Redacting ID copies

De functie bij PDF verwerkt zelf gekozen foto's en PDF's uitsluitend op het toestel. Tijdelijke bronnen staan in privé-cache buiten back-ups en worden bij export of verlaten gewist; fouten worden gemeld en opnieuw geprobeerd. Een nieuwe kopie bevat alleen opnieuw getekende afbeeldingen met de gekozen zwarte vlakken en het watermerk, zonder oorspronkelijke PDF-tekstlaag of EXIF. Alleen zelf gekozen zichtbare gegevens blijven behouden; opslaan en delen vraagt een eigen actie. Er gaat geen ID-inhoud naar statistieken of een server. [Uitleg](id-kopie.md).

The PDF tool processes selected ID photos and PDFs on your device. Temporary sources are kept in private cache outside backups and removed after export or leaving the screen; failures are reported and retried. New copies contain only newly rendered images with your redactions and watermark, without original PDF text layers or EXIF. Information you leave visible remains readable. Saving or sharing requires your action. No ID content is sent to statistics or a server.

## Centrale stamgegevens / Central master data

De optionele lokale kluis bewaart personen, organisaties, adressen, reizen, relaties, een eigen profiel en identiteitsdocumentgegevens met voor- en achterkant versleuteld met een toestelontgrendeling vereisende sleutel. Kaartfoto’s worden lokaal verkleind en zonder fotometadata opgeslagen; de oorspronkelijke afbeelding bij de gekozen bron blijft bestaan. Het versleutelde activiteitenlog bevat tijdstip, onderdeel, weergavenaam en veldnamen, zonder kopieën van veldwaarden. Alleen expliciet geselecteerde velden gaan naar een ander onderdeel; identiteitsvelden vragen extra bevestiging. Bewerk je een kaartfoto, dan bewaart de kluis de vorige versie versleuteld (hooguit vijf per kant), zodat je kunt terugzetten; eerdere versies gaan weg met de foto of het document. De kluis en het log staan buiten back-ups, zoekindex en statistieken en zijn niet herstelbaar bij sleutelverlies. Met **Assistent kent jou en je mensen** aan (Stamgegevens → Wat weet de assistent?) deel je bewust, voor gebruik door de hele app en de lokale assistent op de telefoon en ook terwijl de kluis vergrendeld is: namen en relaties van jou en de personen die je per persoon aanzet, een korte toelichting per persoon, en per vinkje de status van relaties, geboortedatum en leeftijd, soort en geldigheid van documenten, woonplaats en welk contact bij wie hoort. Deze beperkte momentopname is apart versleuteld en staat buiten back-ups; BSN, documentnummers, kaartfoto’s, adressen en telefoonnummers gaan nooit mee. Je ziet de gedeelde inhoud en kunt elk onderdeel of delen helemaal uitzetten. Een persoon kun je koppelen aan een contact dat je zelf kiest in de contactkiezer; Tools leest alleen dat contact, op de telefoon, en zoekt niets op over anderen. Bellen of een bericht opent de telefoon- of berichten-app; bellen en versturen doe je daar zelf. Bestaande gesprekken en zelf opgeslagen AI-herinneringen blijven bestaan; profielcontext wordt niet automatisch tot een AI-herinnering verwerkt. Open overgenomen concepten worden bij vergrendelen gewist; zelf gemaakte of gedeelde documenten beheer je apart. Zie [Stamgegevens](stamgegevens.md).

The optional local vault encrypts people, organisations, addresses and identity document details with a device-authentication-bound key. Its encrypted local activity log records time, tool, display name and field names, without copies of field values. Only explicitly selected fields are copied to other tools; identity fields require additional consent. The vault and log are excluded from backups, search and statistics. Lost keys cannot be recovered. If you turn on sharing with the assistant, a limited separately encrypted snapshot (names and relationships of the people you choose, a short note per person and, per switch, relationship status, birth date and age, document type and validity, place of residence and which contact belongs to whom) is available to the app and the on-device assistant, also while the vault is locked; national ID numbers, document numbers, card photos, addresses and phone numbers are never included. A person can be linked to a contact you pick yourself; Tools reads only that contact, on the device. Imported drafts are cleared when locked; exported or shared files remain under your control outside the vault. Temporary export files are cleaned up, including on the next unlocked app start after interruption. See the documentation for exact security boundaries.

## Lokaal voorlezen

Boeken, notities en antwoorden van de assistent kunnen op het toestel worden voorgelezen met een lokaal stemmodel. Tekst en geproduceerde spraak blijven in het geheugen en worden niet naar een server gestuurd of als audiobestand bewaard. Alleen na je keuze downloadt Tools een stem via GitHub; de download bevat geen persoonlijke gegevens. Stemmodellen gaan niet mee in backups, de gekozen stem en snelheid wel. Boeken kunnen met het scherm uit verdergaan als je die instelling aanzet, met pauze- en stopbediening in de mediamelding. De melding bevat geen boektitel of boektekst.

## Documentlezer / Document reader

De Documentlezer (alleen in de GitHub-versie) opent een bestand dat je zelf kiest of in een andere app met **Openen met → Tools** doorgeeft (Word, Excel, PowerPoint, OpenDocument, RTF, tekst, e-mail, zip, e-boeken, audio en video). Tools leest het alleen met het leesrecht dat die app meegaf, op de telefoon en alleen in het geheugen; het verdwijnt bij Sluiten of als de app stopt. Plaatjes en links van internet worden niet geladen; een link opent pas na een tik, in je browser. Macro's en formules worden niet uitgevoerd. Een audio- of videobestand uit een zip of bijlage staat tijdelijk in de privé-cache. Bewaren in de documentenkluis en omzetten naar PDF gebeuren alleen op jouw tik. Er gaat niets naar een server; het foutlogboek noemt alleen het soort bestand.

The document reader (GitHub version only) opens a file you choose, or pass with **Open with → Tools** from another app. It is read on the device with the read permission that app granted, and kept only in memory until you close it. Pictures and links from the internet are not loaded; a link opens in your browser only when you tap it. Macros and formulas are not run. Nothing is sent to a server; the error log only names the kind of file.

## Pakketten / Parcels

Pakketten (alleen in de GitHub-versie) volgt zendingen van DHL, PostNL, DPD en GLS. Tools vraagt de stand zelf op bij de vervoerder, zonder dienst ertussen; daarbij gaan alleen de volgcode mee en de postcode (de postcode uit de instellingen alleen naar PostNL en GLS; bij een andere vervoerder alleen als die in de link stond of je hem bij het pakket invulde), met een vaste technische naam van de app zonder het merk of model van je telefoon. Een gedeelde tekst (Delen → Pakket volgen) wordt alleen op de telefoon doorzocht. Zet je Vanzelf uit Gmail aan, dan leest Tools met de Google-koppeling van Facturen (alleen lezen) je mail van de afgelopen twee weken op volgcodes; van een mail bewaart het alleen het onderwerp, de afzender en de datum (en het nummer van de mail in Gmail, zodat het hem niet nog eens leest). Staat Postcode uit Stamgegevens aan (standaard), dan neemt Pakketten bij het openen van Stamgegevens alleen de postcode van jezelf over, om naar PostNL en GLS mee te sturen; die kopie blijft op de telefoon en gaat in geen enkele backup mee (net als Stamgegevens zelf). De pakketten staan op de telefoon en gaan alleen mee in de versleutelde backup "Alle appgegevens". Het foutlogboek noemt nooit codes of postcodes.

Parcels (GitHub version only) tracks shipments from DHL, PostNL, DPD and GLS. Tools asks the carrier for the status itself, with no service in between; only the tracking code is sent, plus the postcode where the carrier needs it (PostNL, GLS) or it was in the link; Tools uses a fixed app name without your phone's make or model. Shared text is only searched on the device. If you turn on Automatically from Gmail, Tools reads your mail of the last two weeks (read-only, through the Google connection of Invoices) for tracking codes and keeps only the subject, sender and date of such an email. If Postcode from Master data is on (default), Parcels takes over only your own postcode when you open Master data, to send to PostNL and GLS; that copy stays on the phone and is not in any backup. Parcels stay on the phone and are only included in the encrypted full backup.

## Veilig openen / Open safely

Veilig openen (alleen in de GitHub-versie) kijkt een link na die je plakt of met **Delen → Link nakijken** doorgeeft. Het nakijken (lijkt de naam op die van een bank of betaaldienst, letters uit een ander alfabet, verkorte links, IP-adressen en andere trucs) gebeurt op de telefoon, zonder internet. Pas als je op **Eindbestemming opzoeken** tikt, vraagt Tools de link zelf op, zonder cookies, en volgt het de doorverwijzingen; als je op **Veilig openen** tikt, laadt de site in een afgeschermd venster: een eigen proces met een eigen, lege opslag, zonder toegang tot de rest van de app, je camera, microfoon of locatie, zonder downloads of andere apps, en zonder inloggen of betalen: formulieren die gegevens posten houdt Tools tegen (vul er toch nooit gegevens in). Bij sluiten wist Tools alles van dat venster. Net als elke WebView op Android gebruikt dat venster de bescherming tegen gevaarlijke sites van Google (Safe Browsing): de WebView vergelijkt adressen met een lijst op de telefoon en vraagt Google alleen bij een mogelijke treffer, met een verkort controlegetal van het adres. In beide gevallen ziet de website je IP-adres en weet hij dat de link geopend is. Tools bewaart niets: de tekst, de links en wat Tools vond zijn weg zodra je het scherm verlaat. Het foutlogboek noemt nooit adressen of links.

Open safely (GitHub version only) checks a link you paste or share with **Share → Link nakijken**. The check runs on the device without internet. Only when you tap **Find final destination** does Tools request the link itself, without cookies, following the redirects; **Open safely** loads the site in a shielded window: a separate process with its own empty storage, without access to the rest of the app, your camera, microphone or location, without downloads or other apps, and without logging in or paying: Tools blocks forms that post data (still, never enter any details there). Closing it erases everything from that window. Like every WebView on Android, that window uses Google's protection against dangerous sites (Safe Browsing): the WebView compares addresses with a list on the device and only asks Google on a possible match, using a shortened hash of the address. In both cases the website sees your IP address and knows the link was opened. Nothing is saved; the error log never names addresses or links.

## MCP-koppelingen / MCP connections

MCP-koppelingen (alleen in de GitHub-versie; Instellingen → Koppelingen → MCP-koppelingen) verbinden Tools met een dienst die het Model Context Protocol spreekt. Vast in de lijst staat AI Report (`https://mcp.aireport.nl/mcp`, Premium nodig); je kunt ook zelf een https-adres toevoegen. Inloggen gaat in je browser bij die dienst (OAuth met PKCE; Tools ziet je wachtwoord niet), of met een sleutel die je zelf invult. Bij het eerste inloggen meldt Tools zich bij de inlogserver van die dienst aan als app met de naam Tools (zonder gegevens over jou), en luistert het hooguit 5 minuten op `127.0.0.1:43823` (alleen bereikbaar op de telefoon zelf) tot de browser terugkomt. De sleutel van je inlog staat versleuteld op de telefoon, gaat niet mee in de Android-backup of een andere backup en is weg als je uitlogt. Tools vraagt de server alleen iets als je dat zelf doet: zoeken (op het scherm van de koppeling, in Nieuws of in de assistent) of een tool gebruiken. Dan gaan alleen je zoekvraag of wat je invult naar die server; nooit je notities, berichten, je plek of andere gegevens uit Tools. Internet staat ook in de lijst: zoeken op internet via Exa (`https://mcp.exa.ai/mcp`), zonder account. Dat staat uit tot je het één keer toestaat; daarna zoekt Tools op internet in een gesprek waarin je Internet aanzet, en in elk gesprek als je zegt "zoek op internet naar …". Exa ziet dan je zoekvraag en je IP-adres. Zet je in de assistent een koppeling of Internet aan met de knop Connector boven het invoerveld, dan gaat elke vraag in dat gesprek naar die dienst tot je hem uitzet; een nieuw of opnieuw geopend gesprek begint zonder, en wat Tools herkent als bedoeld voor de app zelf (een timer, een afspraak, "onthoud …", een instelling, een vraag over je eigen gegevens) blijft op je telefoon. Een tool die iets kan veranderen, gebruikt Tools alleen na je bevestiging, elke keer. Wat terugkomt is tekst van buiten: Tools toont het als tekst, opent alleen https-links en geeft het aan het taalmodel op de telefoon zonder dat het opdrachten kan geven of iets kan onthouden. Het foutlogboek noemt nooit zoekvragen, namen of adressen.

MCP connections (GitHub version only; Settings → Connections → MCP connections) link Tools to a service that speaks the Model Context Protocol. AI Report (`https://mcp.aireport.nl/mcp`, Premium required) is built in; you can also add an https address yourself. You log in in your browser at that service (OAuth with PKCE; Tools never sees your password), or with a key you enter. On the first login Tools registers itself with that service's login server as an app named Tools (without any data about you), and listens on `127.0.0.1:43823` (reachable only on the phone itself) for at most 5 minutes until the browser returns. The login key is stored encrypted on the phone, is excluded from the Android backup and other backups, and is deleted when you log out. Tools only contacts the server when you ask: a search (on the connection screen, in News or in the assistant) or using a tool. Only your search or what you fill in is sent; never your notes, messages, location or other data from Tools. Internet is in the list as well: web search through Exa (`https://mcp.exa.ai/mcp`), without an account. It is off until you allow it once; after that Tools searches the internet in a conversation where you switch Internet on, and in any conversation when you say "search the internet for …". Exa then sees your search and your IP address. If you switch a connection or Internet on in the assistant with the Connector button above the input field, every question in that conversation goes to that service until you switch it off; a new or reopened conversation starts without it, and what Tools recognises as meant for the app itself (a timer, an appointment, "remember …", a setting, a question about your own data) stays on your phone. A tool that can change something is only used after you confirm, every time. Results are treated as outside text: shown as text, only https links open, and the on-device language model reads them without being able to act on them or remember them.

## Klembord delen / Share clipboard

Klembord delen (alleen in de GitHub-versie; Start → Klembord delen) wisselt tekst uit tussen Tools en een browser op een ander apparaat, ook wachtwoorden en sleutels. De pagina (`https://renevanes.github.io/renes-tools/klembord/`, de code staat openbaar in `docs/klembord`) maakt in je browser een willekeurige sleutel van 32 bytes en toont die als QR-code; Tools scant hem. Alles wat de twee uitwisselen, is daarmee versleuteld (AES-256-GCM). De sleutel staat alleen in het geheugen van de telefoon en van de pagina en is weg als je stopt, de tijd om is (standaard 10 minuten, hooguit een uur) of je het scherm of de pagina verlaat; er wordt niets bewaard, ook niet in een backup. **Via internet** gaan de versleutelde stukken langs ntfy.sh, een gratis doorgeefdienst (of een andere ntfy-server die je op de pagina kiest; Tools neemt die over uit de QR-code), op een onderwerp dat uit de sleutel volgt en zonder opslag bij de dienst (`cache=no`): die server ziet je IP-adres en wanneer er iets gaat, niet wat je deelt. **Rechtstreeks** maken de apparaten een directe WebRTC-verbinding zonder dienst ertussen; zolang Ook via een ander netwerk aan staat (standaard aan; uit te zetten bij de instellingen en op de pagina), vragen beide de STUN-server van Google naar hun adres op internet (Google ziet het IP-adres, niet wat je deelt). De camera gebruikt Tools alleen om de QR-code te scannen. Laat je Tools de link van de pagina openen (eenmalig aan te zetten in Android, Standaard openen), dan kun je de QR-code ook met de gewone camera scannen: Tools krijgt dan alleen dat adres, houdt de code hooguit twee minuten in het geheugen en verbindt pas als je dat bevestigt. Een tekst die je als gevoelig verstuurt, staat aan de andere kant verborgen; op de telefoon komt hij op het klembord zonder voorbeeld en wordt het klembord na de ingestelde tijd leeggemaakt. Een ontvangen tekst komt alleen in Notities als je op Naar Notities tikt; dan geldt wat voor notities geldt (ook de leesbare backup Toolgegevens en, als die aan staat, de Google-backup van Android). Bij een tekst die als gevoelig binnenkwam, vraagt Tools dat eerst. Opent de pagina met een link waarin al een sleutel staat, dan vraagt hij eerst of je die code zelf scande, en maakt hij anders een nieuwe. Het foutlogboek noemt alleen vaste woorden, nooit wat je deelt.

Share clipboard (GitHub version only) exchanges text, including passwords and keys, between Tools and a browser on another device. The page creates a random key in your browser and shows it as a QR code; Tools scans it and everything is encrypted with it (AES-256-GCM). The key lives only in memory and is gone when you stop, the time runs out or you leave the screen or page; nothing is stored. Via internet, encrypted pieces pass through ntfy.sh (or another ntfy server you choose on the page; Tools takes it from the QR code) without being stored there (that server sees your IP address, not the content). Direct uses a WebRTC connection without a service; by default (you can turn it off) the devices ask Google's STUN server for their public address. A received text is only saved in Notes if you tap To Notes. The camera is only used to scan the QR code. If you let Tools open the page's link (turn it on once in Android, Open by default), you can also scan the QR code with the regular camera: Tools then only receives that address, keeps the code in memory for at most two minutes and only connects after you confirm.

## Wachtwoordkluis / Password vault

De Wachtwoordkluis (alleen in de GitHub-versie; Start → Wachtwoordkluis) is een wachtwoordmanager op de telefoon: je
eigen wachtwoorden, notities en 2FA-codes, versleuteld op de telefoon en pas te openen na de schermvergrendeling. Je kunt
wachtwoorden overnemen uit Bitwarden of een KeePass-bestand; er gaat nooit iets terug naar Bitwarden of het KeePass-bestand. Koppel je **Bitwarden Cloud**, dan stuurt Tools je persoonlijke API-sleutel van
Bitwarden (client_id en client_secret), een willekeurige apparaatcode en de apparaatnaam "Rene Tools" naar Bitwarden
(identity.bitwarden.eu of .com, en api.bitwarden.eu of .com, afhankelijk van wat je kiest). Terug komt je kluis, nog
versleuteld zoals Bitwarden hem bewaart. Dat gebeurt bij het koppelen, als je Nu synchroniseren kiest en, zolang
achtergrondsync aan staat, op de achtergrond zo vaak als je kiest (standaard elk uur, van een kwartier tot een dag; ook via
mobiele data, tenzij je Alleen via wifi kiest). Zet je Daarna vanzelf bijwerken aan, dan bewaart Tools de ontsleutelde
sleutel van je Bitwarden-kluis (niet je hoofdwachtwoord) versleuteld met een sleutel van de telefoon, zodat nieuwe items
vanzelf in je eigen kluis komen; hij is weg als je ontkoppelt. Je hoofdwachtwoord verlaat de
telefoon nooit: ontsleutelen gebeurt alleen op de telefoon, in het geheugen, na de schermvergrendeling. Er gaat nooit iets
terug naar Bitwarden. Een **KeePass-bestand** dat je importeert, blijft versleuteld met je eigen KeePass-wachtwoord op de
telefoon. Je eigen wachtwoordkluis, de koppeling met Bitwarden (met die sleutel) en het KeePass-bestand gaan alleen mee in
de versleutelde backup van alle appgegevens, niet in de Google-backup van Android; de opgehaalde Bitwarden-kopie gaat
nergens mee. **Authenticator** (Start → Authenticator) toont de 2FA-codes uit dezelfde kluis; een QR-code scannen gebeurt
alleen op de telefoon, het camerabeeld wordt niet bewaard. Maak je **herstelcodes**, dan zet Tools een versleuteld
herstelbestand in de backup-map die je zelf koos (bijvoorbeeld in je eigen Google Drive) en werkt het na elke wijziging bij.
Daarin staan je 2FA-sleutels, de herstelcodes van websites die je bewaarde en de namen erbij, geen wachtwoorden. Het is alleen
te openen met een van je herstelcodes; die bewaart Tools zelf niet. De aanbieder van die map ziet dus wel dat het bestand er
is, niet wat erin staat. Uitzetten haalt het bestand weer uit de map. Met **Naar de browser sturen** gaat één veld dat je
kiest (gebruikersnaam, wachtwoord of 2FA-code) via Klembord delen versleuteld naar de browser die je zelf koppelde, pas
nadat je de controlecode bevestigt; het gaat niet via het klembord van de telefoon en staat hooguit vijf minuten klaar.
Met **Veilig delen** maak je een link waarmee iemand anders één geheim kan openen (velden die je aanvinkt, of een tekst die je
invult). De telefoon versleutelt het eerst (AES-256-GCM); alleen die onleesbare tekst gaat naar je eigen cloud, op de server die
je zelf instelt en waar Tools met jouw naam en wachtwoord inlogt, met de vaste naam "Uit Tools", hoe lang en hoe vaak de link werkt en of de ontvanger mag zien van wie hij komt. De sleutel staat alleen in de link zelf, in een deel dat een browser niet
naar de server stuurt; zet je er een code op, dan is die ook nodig. De naam die je de link geeft blijft op je telefoon. Je server ziet wanneer en vanaf welk IP-adres de link geopend
wordt, niet wat erin staat. Kort na de laatste keer openen, bij intrekken en als de tijd om is, gaat de tekst daar weg (hij kan nog
onleesbaar in een back-up van je server zitten). De link en de code staan tot die tijd in je kluis, zodat je hem kunt intrekken.

The Password vault (GitHub version only) is a password manager on the phone: your own passwords, notes and 2FA codes,
encrypted and only opened after the screen lock. You can import passwords from Bitwarden or a KeePass file; nothing is
ever sent back to them. With your Bitwarden API key, Tools fetches your vault, still encrypted, from Bitwarden (EU or US)
when you link it, when you sync and, while background sync is on, as often as you choose (hourly by default; also on
mobile data unless you pick Wi-Fi only). With "keep updating" on, Tools keeps your decrypted Bitwarden vault key (not
your master password) encrypted with a key of the phone. Your master password never leaves the phone. Your own vault, the
Bitwarden link and the KeePass file are only included in the encrypted backup of all app data, never in Android's Google
backup. The Authenticator shows the 2FA codes from the same vault; QR codes are scanned on the phone only and the camera image is
not kept. If you create recovery codes, Tools writes an encrypted recovery file to the backup folder you chose (for example
your own Google Drive) and updates it after every change. It holds your 2FA keys, the website recovery codes you saved and
their names, no passwords, and only opens with one of your recovery codes, which Tools does not store. With **Send to the
browser**, one field you pick (user name, password or 2FA code) goes encrypted via Clipboard sharing to the browser you linked
yourself, only after you confirm the check code; it does not use the phone's clipboard and is ready for at most five minutes.
With **Share securely** you create a link that lets someone else open one secret (the fields you tick, or a text you enter). The
phone encrypts it first (AES-256-GCM); only that unreadable text goes to your own cloud, on the server you set up yourself and where Tools signs in with your user name and password, with the fixed name "From Tools", how long
and how often the link works and whether the recipient may see who it is from. The key is only in the link itself, in a part a browser does not send to the server; if you add
a code, that is needed too. The name you give the link stays on your phone. Your server sees when and from which IP address the link is opened, not what it contains. The text is
removed there shortly after the last opening, when you revoke the link and when it expires (an unreadable copy may remain in a backup of
your server). Until then the link and the code are kept in your vault, so you can revoke it.

## Zoekmodel voor je andere apps / Search model for your other apps
Het zoekmodel van Slim zoeken (alleen de GitHub-versie) kunnen ook je eigen andere apps gebruiken, zodat het maar één keer op je telefoon staat. Zo'n app geeft Tools een paar teksten en krijgt alleen getallen terug (vectoren om op betekenis te zoeken); Tools geeft daarbij nooit eigen gegevens mee (geen notities, berichten of de zoekindex) en bewaart de teksten niet. Alles gebeurt op de telefoon; er gaat niets naar internet. Alleen apps die Tools bij naam én aan hun ondertekeningssleutel herkent mogen het; elke andere app wordt geweigerd. Uit te zetten bij Assistent → Instellingen → Slim zoeken.

Your own other apps can use the search model of Smart search (GitHub version only), so it is stored on your phone once. Such an app gives Tools some texts and only gets numbers back; Tools never adds its own data and does not keep the texts. Everything stays on the phone. Only apps Tools recognises by name and signing key may use it; it can be turned off under Assistant → Settings → Smart search.
