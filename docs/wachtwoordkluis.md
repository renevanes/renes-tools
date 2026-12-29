# Wachtwoordkluis: Bitwarden en KeePass

Alles alleen lezen; Tools verandert niets in Bitwarden of in je KeePass-bestand.

## Bitwarden: eenmalig importeren, daarna bijhouden
Alles gaat één kant op, van Bitwarden naar Tools. In **Start → Wachtwoordkluis → ⋯ → Importeren** staat het als drie stappen:

1. **Export importeren** (eenmalig). Maak in Bitwarden een export: **Instellingen (of Gereedschap) → Kluis exporteren**,
   bestandsformaat **.json**, of **.json (versleuteld)** met een eigen wachtwoord. Kies het bestand met **Export van
   Bitwarden kiezen**; bij een versleutelde export vraagt Tools het wachtwoord van de export (of, bij "versleuteld met je
   account", je hoofdwachtwoord van Bitwarden; dat kan pas na stap 2). Logins en notities gaan mee, met mappen (ook
   submappen), 2FA-sleutels, websites en favorieten; kaarten, identiteiten, SSH-sleutels, eigen velden en bijlagen niet.
   Importeren vult alleen aan: er verdwijnt niets, en nog eens importeren werkt bij wat er al staat. Een CSV-export weigert
   Tools: die heeft geen vaste nummers, dus de items zijn later niet aan Bitwarden Cloud te koppelen. Gooi het exportbestand
   daarna weg (er staan je wachtwoorden leesbaar in).
2. **Bitwarden Cloud koppelen**: kies de regio (EU of VS) en vul je persoonlijke API-sleutel in (webkluis: **Instellingen →
   Beveiliging → Sleutels → API-sleutel bekijken**; `client_id` begint met `user.`). Tools haalt je logins, notities en
   mappen op, versleuteld zoals Bitwarden ze bewaart (`/sync`).
3. **Vanzelf bijwerken**: vul één keer je hoofdwachtwoord in met "Daarna vanzelf bijwerken" aan. Tools onthoudt de sleutel
   van je Bitwarden-kluis (versleuteld met de sleutel van deze telefoon) en voegt na elke keer ophalen samen. De items uit
   je export zijn dezelfde als in de cloud (Bitwarden gebruikt dezelfde nummers): er komt niets dubbel. Wat je in
   Bitwarden weghaalt, gaat in Tools naar de prullenbak; wat je in Tools zelf aanpast blijft staan.

**Instellingen** (⋯ → Instellingen → Bitwarden Cloud): hoe vaak Tools de kluis ophaalt (uit, elke 15 of 30 minuten, elk
uur (standaard), elke 3, 6 of 12 uur, elke dag; Android kiest het precieze moment) en of dat alleen via wifi mag. In het
venster Bitwarden Cloud (stap 2) kun je ook met de hand synchroniseren of ontkoppelen.

**Back-up**: de koppeling, deze instellingen en de bewaarde sleutel gaan mee in de versleutelde back-up Alle appgegevens
(ook de nachtelijke Alles back-uppen), net als je wachtwoorden zelf. Na terugzetten haalt Tools meteen op en werkt het
vanzelf verder bij; een oudere back-up (van vóór deze functie) vraagt nog één keer je hoofdwachtwoord. De opgehaalde kopie zelf gaat
niet mee (die haalt Tools opnieuw op).

**Kluis openen** in het venster Bitwarden Cloud met je hoofdwachtwoord: Tools leidt de sleutel af (PBKDF2-SHA256 of
Argon2id) en toont de lijst alleen in het geheugen, hooguit 5 minuten en zolang het in beeld is.

Niet ondersteund: accounts zonder hoofdwachtwoord (SSO, key connector), bijlagen en andere soorten items dan logins en
notities. Een item in een onbekend formaat wordt overgeslagen en geteld; de rest gaat door.

## KeePass
Een kopie van een KeePass-bestand (KeePass 2: `.kdbx` 3.1, 4 of 4.1; KeePass 1: `.kdb`, AES of Twofish; tot 8 MB) blijft versleuteld op de telefoon. Openen met het
hoofdwachtwoord, een sleutelbestand of allebei geeft dezelfde lijst: zoeken, bekijken en kopiëren. Van het sleutelbestand
onthoudt Tools alleen de plek (met leesrecht van Android), niet de inhoud; na terugzetten kies je het opnieuw. De
sleutelafleiding mag zwaar zijn (tot 100 miljoen AES-rondes, Argon2 tot 1 GiB en een deel van het geheugen); openen kan
dan tot een minuut duren. Met het oogje naast het wachtwoordveld zie je wat je typt. Het logboek (soort `KEEPASS`)
noemt per poging alleen gelukt of de vaste reden, het formaat en de sleutelafleiding.

## Je wachtwoorden (de wachtwoordmanager)
**Start → Wachtwoordkluis** (ook de losse app Wachtwoordkluis): na je vingerafdruk of schermslot zie je meteen je eigen
kluis in Tools, zonder tussenscherm. Je kunt zoeken, een item bekijken, gebruikersnaam, wachtwoord of 2FA-code
kopiëren (het klembord wordt na 45 seconden leeggemaakt), een website openen, en items toevoegen, bewerken en
verwijderen. Bij een nieuw wachtwoord maakt Sterk wachtwoord maken er een voor je (8 tot 64 tekens). Een 2FA-sleutel
plak je als otpauth-adres of als geheime sleutel; Tools toont dan de code van nu en hoe lang die nog geldt. Na 5 minuten
niets doen, of als je de app verlaat, gaat de kluis weer op slot (beide in te stellen bij Beveiliging).

De lijst werkt zoals in andere wachtwoordmanagers: elk item heeft een letter in een gekleurd rondje, met het kopieerknopje
rechts kopieer je meteen het wachtwoord, en lang drukken geeft gebruikersnaam, wachtwoord, 2FA-code, website, favoriet en
bewerken. Bovenaan zoek je, en met de filters kies je Alles, Favorieten, Logins, Notities, 2FA, Let op, Verschil of een
map; sorteren kan op naam of op laatst gewijzigd. Favorieten staan bovenaan. Een item toont zijn velden in kaarten met
knoppen om te kopiëren, te tonen en een website te openen, plus een sterktemeter bij het wachtwoord. Bij bewerken kies je
een map en favoriet, en de generator maakt een wachtwoord van 8 tot 64 tekens, met of zonder cijfers en leestekens.
**Gezondheid** (het schildje bovenaan) wijst zwakke wachtwoorden aan, hetzelfde wachtwoord bij meer items en wachtwoorden
die al meer dan een jaar hetzelfde zijn. Dat kijkt Tools alleen op de telefoon na; er gaat niets naar buiten. Niet:
invullen in andere apps en kaarten of identiteiten (keuze van Rene).

**Mappen** werken zoals in KeePass: de groepen uit je KeePass-bestand komen mee als mappen, ook mappen in mappen. Je
kiest zelf hoe je ze ziet (⋯ → Instellingen → Lijst → Weergave van mappen): als **verkenner** (standaard; bovenaan de mappen als rijen, een tik
opent de map, met het pad erboven en terug een map omhoog) of als **boom** (één lijst, mappen in- en uitklappen met een
tik, de inhoud ingesprongen; ⋯ heeft dan ook Alle mappen open- of dichtklappen). Zoek je of kies je een filter, dan zie je
alles in de open map en eronder, met de map in de rij. **Zelf mappen maken**: "+ Nieuwe map" boven de lijst of ⋯ → Nieuwe
map (in de map die open is). Lang drukken op een map: openen, een nieuwe map erin, hernoemen, verplaatsen of verwijderen
(de items erin gaan dan een map omhoog, er gaat niets weg). Een item verplaatsen: lang drukken → Verplaatsen naar map, of
meerdere tegelijk bij Meerdere items kiezen → Verplaatsen; bij bewerken kies je de map uit de lijst. Een map die leeg raakt
blijft staan tot je hem verwijdert. Verplaats je een item zelf, dan blijft het daar, ook als het in KeePass later
verhuist; anders volgt het KeePass. Hernoem of verplaats je een map uit KeePass, dan onthoudt Tools dat: wat KeePass later
in die map zet, komt in jouw map. In de verkenner staan bovenaan alleen de items zonder map; al je favorieten bij elkaar
zie je met het filter Favorieten. Mappen uit Bitwarden komen ook mee (en volgen Bitwarden zoals bij KeePass). Importeerde je KeePass vóór versie 1.367,
dan staat bovenaan de lijst een regel: werk één keer bij uit KeePass, dan krijgen ook die items hun map (behalve items die
je zelf in een map zette).

**Waar komt het vandaan?** Bij elk item staat de bron: KeePass, Bitwarden of Zelf gemaakt (in de lijst als je meer dan
één bron hebt, met een filter per bron; in het item uitgebreider, met de datum van importeren). Een item dat je aanpaste en
daarna uit de bron verdween, houdt zijn herkomst ("staat daar niet meer"). Alleen items die al vóór deze versie los van hun
bron raakten, staan als Zelf gemaakt: dat valt niet meer na te gaan.

**Opschonen** (⋯ → Opschonen, of lang drukken op een item → Meer items kiezen): kies items in de lijst (zoeken en filters
werken gewoon, Alles hier kiezen kiest wat je ziet) en verwijder ze in één keer (naar de prullenbak); uit KeePass of
Bitwarden komen ze daarna niet terug. **Alles uit KeePass (of Bitwarden) weghalen** begint opnieuw met die bron: alles uit die bron gaat weg, ook wat
je aanpaste, en bij de volgende keer bijwerken komt alles terug zoals het nu in de bron staat, met de mappen. **Hele kluis
leegmaken** (typ LEEG om te bevestigen) zet alles in de prullenbak; KeePass en Bitwarden blijven gekoppeld.

**Prullenbak** (⋯ → Prullenbak): wat je verwijdert gaat eerst hierheen, ook wat uit KeePass of Bitwarden verdween, en blijft
er minstens het ingestelde aantal dagen staan (standaard 30); daarna gaat het vanzelf definitief weg. Tik op een item om
het te bekijken, terug te zetten of meteen definitief te verwijderen; ook Alles terugzetten en Prullenbak legen. Een item
uit een bron dat je zelf verwijderde en dat de bron nog heeft, volgt de bron weer na terugzetten; anders staat het los.

**Eerdere versies**: bij elke wijziging (door jou, of door KeePass of Bitwarden bij bijwerken) bewaart Tools wat er stond.
In het item staat dan "N eerdere versies": per versie zie je wanneer, wie hem verving en wat er anders was, en je kunt hem
bekijken of terugzetten (wat er nu staat wordt dan zelf een eerdere versie). Standaard 10 per item.

**Instellingen** (⋯ → Instellingen) is een overzicht met eigen schermen. Zonder iets te kiezen werkt alles zoals eerst. Ze
gaan mee in Alle appgegevens, niet in de gewone Android-back-up.
- **Lijst**: mappen als verkenner of boom, sorteren (naam A–Z of Z–A, laatst gewijzigd, nieuwste, oudste wachtwoord), favorieten
  bovenaan (niet bij zoeken of een filter), waarmee de kluis opent (alles, favorieten, logins, notities, 2FA), filterknoppen, rijen per pagina, en
  Standaardweergave (zet alleen Lijst, Rijen en Geopend item terug).
- **Rijen**: hoogte, tekstgrootte, pictogram, wat er onder de naam staat, wat de knop rechts kopieert, wat een tik doet en of
  je ziet waar een item vandaan komt. Bovenaan staat een voorbeeld.
- **Geopend item**: wachtwoord meteen tonen, cijfers en leestekens in kleur, sterkte, notitie pas na een tik, datums en de
  grote kopieerknoppen onderin.
- **Beveiliging**: op slot na 1 tot 60 minuten niets doen, klembord leegmaken na 10 seconden tot 5 minuten, hoe lang een
  wachtwoord te zien is, en **Even naar een andere app**: standaard gaat de kluis meteen op slot als je weggaat. Kies je
  30 seconden tot 5 minuten, dan kun je vanuit de lijst of een item binnen die tijd terugkomen zonder opnieuw te
  ontgrendelen (ga terug via Recente apps, niet via het pictogram van Tools); wie dan je ontgrendelde telefoon heeft, kan er ook in. Gaat het scherm uit terwijl de kluis in beeld is, dan gaat hij
  altijd op slot.
- **Nieuw item en wachtwoord maken**: begint een nieuw item als login of notitie, en waarmee het maken van een wachtwoord
  begint (lengte, cijfers, alle of eenvoudige leestekens, tekens die op elkaar lijken).
- **Gezondheid**: wanneer een wachtwoord zwak of oud heet, of dubbele meetellen, en of Let op in de lijst staat.
- **Prullenbak en versies**: 7 tot 365 dagen, en geen tot 50 eerdere versies per item.
- **Bitwarden Cloud** en **Back-up**.

**Importeren** (menu ⋯ bovenaan de lijst) kiest je KeePass-bestand, koppelt Bitwarden Cloud en vult je kluis aan uit
KeePass (met je hoofdwachtwoord) en Bitwarden. Die vensters openen vanuit de kluis zonder opnieuw te ontgrendelen. Na het
kiezen van een bestand vraagt KeePass wel nog één keer je vingerafdruk of schermslot (je was even in de bestandskiezer). Ga
je tussendoor naar een andere app, dan gaat de kluis op slot. Bij Bitwarden kun je kiezen voor
"Daarna vanzelf bijwerken": Tools onthoudt dan de sleutel van je Bitwarden-kluis op deze telefoon en voegt na elke sync
vanzelf samen. Wat je in Tools zelf aanpast blijft staan; verandert hetzelfde item ook in KeePass of Bitwarden, dan zie
je dat bij het item en kies je welke versie je houdt. Wat je verwijdert komt niet terug. Er gaat nooit iets terug naar
KeePass of Bitwarden. 2FA-sleutels uit KeePass (KeePassXC en KeePass 2.47+) en Bitwarden komen mee.

De kluis staat versleuteld op de telefoon en gaat mee in de versleutelde back-up van **Alle appgegevens** (ook in Alles
back-uppen, onderdeel Alle appgegevens), met de prullenbak en de eerdere versies; niet in de gewone Android-back-up.

## Authenticator en herstelcodes
**Start → Authenticator** toont al je eenmalige inlogcodes (2FA) bij elkaar. Het zijn dezelfde items als in de Wachtwoordkluis:
een code die je hier toevoegt staat ook bij die login, en andersom. Je voert dus niets dubbel in.

- **Toevoegen** (+): scan de QR-code van de website, kies een foto of schermafbeelding met de QR-code, of typ de geheime
  sleutel. Tools stelt voor bij welke login de code hoort; je kunt een andere kiezen of een nieuw item maken. Vul daarna de
  code op de website in om het af te maken.
- **Overzetten uit Google Authenticator** (⋯ → Overzetten): kies daar Accounts overzetten → Accounts exporteren en scan de
  QR-code (of een foto ervan, als die app op dezelfde telefoon staat). Laat de oude app staan tot de codes van Tools werken.
- **Bij een login in de Wachtwoordkluis**: de code van nu, 2FA toevoegen met de QR-code, en de **herstelcodes van de
  website** (de eenmalige codes die een website zelf geeft). Vink een code aan als je hem gebruikt hebt.

**Telefoon kwijt?** (⋯ → Herstelcodes en herstelbestand)
1. Kies Herstelcodes maken en schrijf de codes op papier. Eén code is genoeg; je ziet ze alleen dan.
2. Tools zet een versleuteld bestand `Authenticator/herstelbestand.html` in je backup-map en werkt het na elke wijziging
   vanzelf bij. Staat die map op de telefoon zelf, kies dan een map in de cloud of bewaar ook ergens anders een kopie.
3. Ben je je telefoon kwijt, download het bestand dan op een computer en open het in de browser (het werkt zonder internet) en typ een
   herstelcode. Je ziet je codes en kunt ze als QR-code in een andere authenticator zetten. In Tools op een nieuwe telefoon
   kies je Herstelbestand openen.

In het bestand staan je 2FA-sleutels, de herstelcodes van websites en de namen erbij, geen wachtwoorden. Zorg dat je zonder
je telefoon bij je backup-map kunt: bewaar ook de herstelcodes van dat account op papier. Maak je nieuwe herstelcodes, dan
gelden de oude niet meer voor het nieuwe bestand; oude kopieën blijven ermee te openen. Gooi de oude pas weg als Tools zegt dat het bestand is
bijgewerkt. Staat er in de backup-map een herstelbestand met accounts die Tools niet kent (van een andere telefoon, of omdat je
een oudere back-up terugzette), dan overschrijft Tools het niet maar zet het opzij en zegt dat bij Herstelcodes en herstelbestand. Codes die met een teller werken
(HOTP) kan Tools niet.

## Privacy
- Het herstelbestand van de Authenticator gaat alleen naar je eigen backup-map (of waar je het zelf bewaart) en is alleen met
  een van je herstelcodes te openen. De herstelcodes zelf bewaart Tools niet.
- De API-sleutel en de kopie staan versleuteld met een eigen sleutel uit de Android Keystore, buiten de Android-back-up.
  De koppeling (met API-sleutel) gaat alleen mee in de versleutelde **Alle appgegevens**; de kopie van de kluis niet
  (opnieuw op te halen). Na terugzetten staat achtergrondsync uit tot je hem aanzet.
- Het hoofdwachtwoord en wat ontsleuteld is worden nooit bewaard, gelogd of aan de WebView gegeven.
- Het logboek (soort `BITWARDEN`) bevat alleen vaste woorden en aantallen.

## Gebruik op de telefoon

Terug vanuit een item onthoudt binnen de ontgrendelde sessie de zoekterm, filter, map en scrollpositie. Items
met dezelfde naam tonen hun account en hun map (of dat ze bovenaan staan). Geeft zoeken binnen een filter
of map geen resultaat, dan zoekt **Zoek in alle bronnen** met dezelfde zoekterm opnieuw in de hele kluis.
De kopieerknoppen voor wachtwoord en 2FA blijven onderaan het detailscherm bereikbaar. Terug bij gewijzigde
invoer laat kiezen tussen opslaan, verder bewerken of verwerpen; de kluisvergrendeling gaat altijd voor.

Bij handmatig bijwerken uit KeePass of Bitwarden verschijnt eerst **Bekijk wijzigingen**. Je ziet aantallen voor nieuwe, gewijzigde en verdwenen items en conflicten. Bij gewijzigde items of conflicten noemt Tools de betrokken velden, niet hun inhoud. Pas bij **Toepassen** verandert de lokale kluis; **Annuleren** laat die intact. Automatisch bijwerken op de achtergrond blijft werken zoals ingesteld.

## Naar de browser sturen

Op een item (en bij lang drukken op een rij) staat **Naar de browser sturen**. Kies de gebruikersnaam, het wachtwoord of
de 2FA-code; Tools opent dan Klembord delen. Koppel daar met de pagina op je computer (QR-code scannen) en tik op
**Versturen**: na de vraag of de pagina dezelfde controlecode toont, gaat het veld versleuteld en als gevoelige tekst naar
die browser. Het gaat niet via het klembord van de telefoon. Een 2FA-code wordt pas bij versturen gemaakt, zodat hij nog
geldig is. Wat klaarstaat blijft hooguit vijf minuten in het geheugen en is weg zodra je Klembord delen verlaat of op
**Niet versturen** tikt.

## Veilig delen

Een wachtwoord aan iemand anders geven, zonder dat het in een chat of mail blijft staan. Op een item (en bij lang drukken op
een rij) staat **Veilig delen**; iets wat niet in je kluis staat deel je met ⋯ → **Veilig delen** → **Iets anders delen**.

1. Vink aan wat je deelt. Kies hoe lang de link werkt (1 uur tot 90 dagen, als je Eigen Cloud dat toestaat) en hoe vaak hij te openen is (1 keer is de
   standaard). De naam is alleen voor jezelf. De 2FA-sleutel kun je niet delen: daarmee zou de ander voor altijd codes kunnen maken.
2. **Link maken**, en dan **Link delen** naar de ontvanger. Die heeft alleen een browser nodig.
3. Staat **Met een code** aan (standaard), geef de code dan langs een andere weg door, bijvoorbeeld per telefoon. Wie alleen het
   bericht met de link ziet, heeft er dan niets aan. Een verkeerde code telt niet als openen.

Bij ⋯ → **Veilig delen** staan je links die nog niet verlopen zijn: hoe vaak ze geopend zijn, de link en de code, en
**Intrekken**. Heeft iemand de link al geopend, dan kan die de inhoud bewaard hebben; verander dan ook het wachtwoord.

Het geheim staat zolang op je eigen Eigen Cloud, versleuteld op je telefoon: de cloud kan het niet lezen. Je koppelt hem één keer
(dezelfde koppeling als bij Facturen; een account met een tweede inlogcode werkt niet). In Eigen Cloud moeten het onderdeel **Geheim versturen** en delen met een link aan staan; daar
staan je links in de lijst als "Uit Tools". De standaardkeuzes voor een nieuwe link staan bij ⋯ → Instellingen → **Veilig delen**, ook
of de ontvanger je naam ziet en of de tekst eerst verborgen is.
