# Wachtwoordkluis (Bitwarden en KeePass, alleen lezen)
<!-- modules: wachtwoordkluis | paden: web/herstelbestand.html web/authenticator-scan.html -->

Wens van Rene (14-12-2026: "Verbeter de Bitwarden-synchronisatie en de KeePass-import"; keuze: hele kluis lezen en zoeken,
niets terug naar Bitwarden). De tegel opent meteen de wachtwoordmanager (`WachtwoordenActivity`, zie hieronder; wens van
Rene, 14-12-2026: geen tussenscherm). Daarin opent Importeren twee native vensters (FLAG_SECURE): `BitwardenTestActivity`
en `KeePassActivity`. Niets ervan in de WebView. Het scherm `s-wachtwoordkluis` (`25b-wachtwoordkluis.html`) is alleen nog
terugval als het venster niet opent (`wachtwoordenOpen` geeft geen `true`, `wkManager` in `02-kern.js`). **De losse apps Wachtwoordkluis en
Authenticator** (wens van Rene, 27-12-2026: nooit eerst een ander scherm) laden de interface niet: `SoloActivity` opent meteen de
manager (`ModuleHaak.losVenster` → `WachtwoordHaak` → `WachtwoordenActivity.openLos`) en sluit zichzelf, dus er ligt niets onder.
De manager vraagt altijd zelf de schermvergrendeling (het slotscherm van Extra ontgrendelen is daar niet nodig), toont tot die tijd
het pictogram van de tool, en zegt pas na `LAAD_TEKST_MS` dat hij bezig is met openen. Staat hij nog verborgen (even weg, half
bewerkt, een kiezer open), dan komt dat venster terug (`komtTerug`). Staat de toepassing uit, dan de gewone losse app met de vraag.
- **Bitwarden** (`BitwardenReplica`, `BitwardenLocal`, `BitwardenSyncJob` job 7317): persoonlijke API-sleutel
  (client_credentials), `GET /sync`, alle logins en notities (type 1 en 2, niet verwijderd of gearchiveerd; ook van
  organisaties, `org`) met alleen naam, notitie, itemsleutel, gebruikersnaam, wachtwoord, 2FA en websites, nog versleuteld
  (EncString type 2), de map (`folder`, id) en `fav`; de mappen (`folders`: id → versleutelde naam, gebruikerssleutel) en
  `unlock` (KDF, zout, versleutelde gebruikerssleutel uit `userDecryption.masterPasswordUnlock`), `privateKey` en `orgs`.
  Het veld `data` dat de server bij elk item meestuurt (ook TOTP) gaat bewust niet mee. Een item in een onbekend formaat
  wordt overgeslagen en geteld (`skipped`); een ander account of dubbele id's weigeren de hele kopie. De kopie staat
  versleuteld met de Keystore-sleutel in `getNoBackupFilesDir()`; de vorige blijft staan als ophalen mislukt. Hoe vaak
  (`bwMin`, 15 min tot een dag, standaard een uur; uit = `auto` in de koppeling) en alleen via wifi (`bwWifi`) staan in
  `WachtwoordInstellingen` (⋯ → Instellingen van de manager, `bwPlannen`); `BitwardenSyncJob.schedule` plant opnieuw als
  die veranderen. Een kopie zonder `folders` (van vóór de notities) voegt alleen aan en laat de mappen (`nieuweKopie`,
  `mapBekend`): anders zouden geïmporteerde notities weggaan tot de volgende sync.
- **Export van Bitwarden** (wens van Rene, 16-12-2026: eenmalig importeren, daarna eenrichtingsreplicatie; `BitwardenExport`,
  zuiver, `BitwardenExportTest`): JSON gewoon, met een eigen wachtwoord (`passwordProtected`: KDF zoals het account, het
  zout zoals het er staat, `BitwardenKluis.afleiden`, dan `oprekken`; `encKeyValidation_DO_NOT_EDIT` controleert, `data` is
  de gewone export) of met het account versleuteld (de gebruikerssleutel: bewaard, of uit het hoofdwachtwoord en de
  cloudkopie; items van een organisatie overgeslagen). CSV weigert hij (geen id's). Logins en notities met map, 2FA,
  websites en favoriet (alleen voor een nieuw item); `bronId` = de id van Bitwarden, dus de cloudsync vindt dezelfde items.
  Importeren gaat via Bekijk wijzigingen (`bekijkImport(…, alleenAanvullen)`) en voegt alleen aan; de Bitwarden-sync daar met
  `bitwardenAanwezig` en `nieuweKopie`. Bestand kiezen met `ACTION_OPEN_DOCUMENT` vanuit de
  manager (`EXPORT`; zolang verborgen zoals bij een bronvenster; langer dan `EXPORT_KORT_MS` in de kiezer = eerst opnieuw de
  schermvergrendeling, ook met een gekozen bestand: `exportWacht`); een cloudkopie ouder dan een geïmporteerd item
  (`updated` < `gemaakt`) haalt dat item niet weg; gearchiveerde items slaat de export over zoals de cloudkopie; de bytes alleen in het geheugen, de versleutelde export (`exportRoot`) weg bij sluiten.
  Importeren toont het als stappen: 1 export, 2 koppelen, 3 vanzelf bijwerken. Logsoort `WACHTWOORDEN` alleen aantallen
  en vaste redenen.
- **Stand op het scherm** (Prestaties, 17-12-2026): `BitwardenLocal.status` draait op de hoofddraad en leest daarom niet de
  hele kopie (bij duizenden items megabytes, ontsleuteld via de Keystore) maar een kleine samenvatting `kopie-info`
  (`samenvatting`: aantallen, tijd, vingerafdruk), geschreven samen met de kopie; past hij niet meer bij het bestand
  (`infoPast`: lengte en tijd), dan maakt `status` hem opnieuw. De kopie zelf (`kopie`) alleen op een draad. Test: `BitwardenStandTest`.
- **Ontgrendelen** (`BitwardenKluis`, zuiver, `BitwardenKluisTest` met vaste waarden uit de Bitwarden-SDK): hoofdsleutel
  (PBKDF2-SHA256 eigen implementatie, of Argon2id uit Kotpass; zout = e-mail trim+kleine letters, bij Argon2 SHA-256 ervan),
  HKDF-uitbreiding enc/mac, gebruikerssleutel, itemsleutel, organisaties via RSA-OAEP. Grenzen in `MAX_*` en een
  geheugencontrole. Alleen in het geheugen van het venster, hooguit 5 minuten, weg bij `onStop`.
- **Weergave** (`WachtwoordLijst`, gedeeld door Bitwarden en KeePass): zoeken (titel, gebruikersnaam, websites; `past`),
  bekijken (wachtwoord 15 s), kopiëren als gevoelig met leegmaken na `KLEMBORD_MS`, een website openen (alleen http(s),
  `webadres`).
- **Fouten** hebben een vaste reden (`BitwardenReplica.Fout`/`reden`, `BitwardenKluis.Fout`): op het scherm en in het
  logboek (soort `BITWARDEN`, alleen vaste woorden en aantallen); de laatste staat in `bitwarden_stand` (`PREFS_SKIP`).
- **Back-up** (keuze van Rene, 16-12-2026: alles meteen weer aan): de koppeling met `auto` en de bewaarde
  gebruikerssleutel (`sleutel`, versie 3) in de versleutelde Alle appgegevens (`BitwardenBackup`), de kopie niet (opnieuw
  op te halen). Terugzetten zet de sleutel met de nieuwe installatie-id terug (`stageRestore`, `moveRestore` met
  `SLEUTEL`) en `Herstel.afterRestart` → `BitwardenSyncJob.naHerstart` plant opnieuw en haalt meteen op. Een back-up van
  versie 1/2: zonder sleutel en met ophalen uit. KeePass: alleen `keepass/kluis.kdbx`.
- **KeePass** (`KeePassInvoer`, Kotpass; Rene, 14-12-2026: zijn bestand ging niet): KDBX 3.1, 4 en 4.1 (`header`/`header3`;
  KDBX 3 is in één stuk versleuteld, `checkV3` controleert na ontsleutelen de startbytes en de gzip-grens), met wachtwoord,
  sleutelbestand of allebei (`sleutel`, `sleutelData`: 64 bytes die geen hex zijn = SHA-256, zoals KeePass; Kotpass doet
  dat niet). Van het sleutelbestand bewaart `KeePassActivity` alleen de uri met leesrecht (`keepass_sleutel`,
  `PREFS_SKIP`). Grenzen van de sleutelafleiding in `MAX_AES`/`MAX_ARGON_*` (ruim voor KeePassXC "1 seconde"). Elke
  poging geeft een regel (soort `KEEPASS`: gelukt of de vaste reden; een verkeerd wachtwoord of sleutelbestand = "niet geopend", geen probleem voor `Logboek.MIS`; `Kop.tekst()` met formaat en sleutelafleiding,
  seconden). **KeePass 1** (`.kdb`, Rene's kluis bleek dat; `KeePassKdb`, eigen lezer naar het voorbeeld van KeePassXC):
  kop van 124 bytes, AES-KDF, AES-256-CBC of Twofish-CBC (Kotpass `TwofishCipher`), controle met de SHA-256 in de kop; het
  wachtwoord als Windows-1252, daarna Latin-1 en UTF-8 (oude KeePassX); sleutelbestand 32 bytes, 64 hex of SHA-256 (geen
  XML); meta-items en de groep Backup bovenin (de prullenbak van KeePass 1, met oude versies) tellen niet. De kopie heet ook dan `keepass/kluis.kdbx` (`herstelbaar` kent beide).
  `open` geeft voor beide formaten `WachtwoordLijst.Item`s. Testkluizen: `tests/keepass/LEESMIJ.md`.
- **De wachtwoordmanager** (wens van Rene, 14-12-2026: "een normale wachtwoordmanager" onder de tegel; keuzes: openen met
  de schermvergrendeling, Tools is de eigen kluis, ook 2FA-codes): `WachtwoordenActivity` (brug `wachtwoordenOpen`, geeft
  `true` als het venster opengaat; `show('wachtwoordkluis')` opent het dan in plaats van het scherm). Importeren
  (`bronnen`) opent KeePass en Bitwarden met `naarBron` (startActivityForResult `BRON`, extra `pas`): een vrijgave alleen in
  het geheugen (`WachtwoordVrijgave`, één keer, 15 s; `WachtwoordVrijgaveTest`), zodat dat venster niet nog eens de
  schermvergrendeling vraagt (na de bestandskiezer van KeePass wel). Het bronvenster geeft `RESULT_OK` als Rene gewoon
  terugging (`terugOk`); weggegaan, verlopen of ontgrendelen mislukt = CANCELED en `WachtwoordVrijgave.verlaten` sluit de
  manager meteen. Zolang staat de manager verborgen (`inBron`, hooguit `BRON_MS`). Na de schermvergrendeling de eigen
  kluis `WachtwoordKluis` (`wachtwoorden/kluis.bin`, versleuteld met `Kluis.writeEncrypted`; formaat 1: items met soort
  login/notitie, titel, gebruiker, wachtwoord, websites, notitie, `totp`, `bron {s, id, v}`, `eigen`, `conflict`; plus `weg`).
  Lijst met zoeken, detail (kopiëren, 15 s tonen, 2FA-code met `Totp`, websites), bewerken met generator
  (`WachtwoordKluis.genereer`, zonder tekens die op elkaar lijken) en verwijderen; op slot na 5 minuten niets doen
  (`onUserInteraction`) of uit beeld (beide in te stellen, zie Meer instellingen). Uit beeld tijdens bewerken (een 2FA-sleutel kopiëren): verborgen en `BEWERK_PAUZE_MS`
  bewaard, terug = eerst opnieuw de schermvergrendeling (`OPNIEUW`); een import die klaar is vervangt dan het formulier niet. Bewaren op een eigen draad met `WachtwoordKluis.volgende()`: een oudere momentopname
  overschrijft nooit een nieuwere. Op de hoofddraad alleen de momentopname (`kopieVoorImport`, deelt de versies); `json()`
  op die draad (test `WachtwoordKluisTest.momentopname`). De gezondheidscheck toont één soort tegelijk (zwak, dubbel, oud als filterknoppen; `gzSoort`) in pagina's (`gzPag`, `LijstPagina`). **Bronnen** (`samenvoegen`, zuiver): een item volgt zijn bron tot Rene het aanpast
  (`eigen`); verandert de bron daarna, dan `conflict` met Versie van de bron nemen / Mijn versie houden; weggehaald =
  `weg` (komt niet terug); uit de bron verdwenen = weg, behalve aangepast (dan los); een lege bron haalt niets weg; Bitwarden-
  items die niet te lezen waren gaan niet weg (`bitwardenIds`). KeePass: hoofdwachtwoord in Bronnen (id = UUID; KDB1 veld 1;
  2FA uit `otp`, `TimeOtp-*` of `TOTP Seed`, `Totp.uitKeePass`). Bitwarden: hoofdwachtwoord, en met "Daarna vanzelf
  bijwerken" bewaart `BitwardenLocal.bewaarSleutel` de gebruikerssleutel (eigen Keystore-sleutel, bij de koppeling; weg bij
  ontkoppelen of terugzetten); dan voegt elke geslaagde sync (`naarEigenKluis`) en het openen van het venster samen. Niet als
  het venster open is (`geopend`/`isOpen`: dat voegt zelf samen bij openen). `login.totp` gaat nu (versleuteld) mee in de
  Bitwarden-kopie. Back-up: ontsleuteld in Alle appgegevens (`AppData.WACHTWOORDEN`, soort `wachtwoorden`), bij terugzetten
  opnieuw versleuteld; niet in de backup = de kluis van de telefoon houden. Buiten de Android-backup en het overzetten
  (`data_rules.xml`: de sleutel blijft op de telefoon). Een bewaarde Bitwarden-sleutel wordt alleen
  vergeten als hij de eigen items echt niet meer opent (`BitwardenKluis.sleutelPast`). Logsoort `WACHTWOORDEN` alleen aantallen en
  vaste woorden.
- **Vormgeving zoals andere wachtwoordmanagers** (wens van Rene, 14-12-2026: "heel simpel en niet gebruiksvriendelijk";
  keuzes: geen invullen in andere apps, alleen logins en notities, gezondheid alleen op de telefoon): lijst met letter
  (`letter`, `avatar`), kopieerknop per rij, lang drukken = `snelMenu`, filters (`filter`: alles/fav/login/notitie/2fa/letop/
  verschil/map:…), sorteren (`SORTEER`, onthouden), knop + (nieuw); detail in kaarten (`kaart`, `veld`) met sterktemeter (`meter`,
  `WachtwoordSterkte`); generator met schuif (`MIN_LENGTE`–`MAX_LENGTE`); gezondheid (`gezondheid()`,
  `WachtwoordGezondheid`: zwak, dubbel, oud via `wwSinds`). Items hebben `favoriet`, `map` en `wwSinds` (tellen niet als
  aanpassing van een item uit een bron). Test: `WachtwoordGezondheidTest`.
- **Mappen** (wens van Rene, 14-12-2026: "folderstructuur, KeePass heeft dit"): `map` is een pad met `/` (`schoneMap`:
  hooguit `MAX_DIEPTE` diep, `MAX_NAAM` per map, `MAX_MAP` samen). KeePass geeft zijn groepen mee (`WachtwoordLijst.Item.map`;
  KDBX zonder de bovenste groep, KeePass 1 via het niveau, `KeePassInvoer.pad`; een `/` in een groepsnaam wordt `-`). De map volgt
  de bron zolang `map` gelijk is aan `bronMap` (in `bron.m`); zet Rene het item zelf in een andere map, dan blijft die. Een andere
  map is geen wijziging van het item (geen verschil, niet `eigen`). Bitwarden-mappen ook (uit de export of de cloudkopie).
  **Weergave** (wens van Rene, 15-12-2026: "echt een hiërarchische structuur", boom en verkenner via configuratie): instelling
  `weergave` (`verkenner`/`boom`) in het instellingenbestand `wachtwoorden` (`WachtwoordenActivity.PREFS`, gaat mee in Alle appgegevens),
  te kiezen bij ⋯ → Instellingen → Lijst → Weergave van mappen (`weergaveKiezen`). Verkenner: de open map `hier` (pad erboven, terug = omhoog), rijen =
  `submappen` (`mapRij`) en dan de items precies daar. Boom: `boomVul` met `boomOpen` (alleen in het geheugen), inspringen per
  niveau (`inspring`, begrensd). Met zoeken of een filter een platte lijst van de open map en eronder. **Mappen beheren**:
  `eigenMappen` (veld `mappen` in de kluis; ook lege mappen, hooguit `MAX_EIGEN_MAPPEN`), `maakMap`, `verplaats` (geen
  aanpassing van het item), `hernoemMap` (hernoemen en verplaatsen met alles erin; weigert in zichzelf, een bestaande naam,
  te diep of lang), `verwijderMap` (inhoud een map omhoog, geen items weg), `aantalIn`; een map die leeg raakt door Rene blijft
  (`houdMap`; ook na `leegBron`, tot Rene ze weghaalt). Hernoemt, verplaatst of verwijdert Rene een map, dan onthoudt `hernoemd`
  (oud pad → nieuw, veld `hernoemd`) dat: `samenvoegen` zet wat een bron in de oude map heeft via `naarEigen` in de nieuwe, en
  items blijven hun bron volgen. Kiezen in de interface met `mapKiezer` (ook bij bewerken: geen tekstveld meer). Test: `WachtwoordKluisTest.mappenBeheren`.
- **Opschonen** (wens van Rene, 15-12-2026: massaal verwijderen, en de mappen ook voor zijn oude KeePass-import): menu ⋯ in
  de kop (`meerMenu`: Nieuwe map, in de boom Alle mappen open-/dichtklappen, Meerdere items kiezen, Importeren, Opschonen,
  Prullenbak, Instellingen; Importeren is geen eigen knop meer). Kiezen (`kies`, alleen
  in het geheugen, weg bij `dicht`): vinkjes in de lijst, Alles hier kiezen/Niets, Verwijderen = `verwijderAlle` (zoals
  `verwijder`: uit een bron in `weg`). Scherm `opschonen`: `leegBron` (alles uit die bron weg, ook `eigen`, en zijn `weg`
  vergeten: bijwerken brengt alles terug) en `leeg` (alles, typ LEEG; bronnen blijven gekoppeld). `kpMappen` in de kluis:
  gezet bij een KeePass-samenvoeging met items; zonder (`kpZonderMappen`) toont de lijst een regel naar Importeren.
  Logsoort `WACHTWOORDEN` alleen aantallen. Test: `WachtwoordKluisTest.opschonen`.
- **Prullenbak, versies en instellingen** (wens van Rene, 15-12-2026: "versies van de wijzigingen", "verwijderen naar een
  prullenbak", "minstens een configureerbaar aantal dagen", "zoveel mogelijk configuraties in de app"): alles wat weggaat
  (`verwijder`, `verwijderAlle`, `leegBron`, `leeg`, en wat uit een bron verdween in `samenvoegen`) gaat via `naarPrullenbak`
  naar `prullenbak` (veld `prullenbak` in de kluis, met `verwijderd` en `reden` zelf/bron/bronleeg/leeg; hooguit `MAX_ITEMS`).
  `opruimen` haalt pas weg als `nu - verwijderd >= dagen`; een klok die terugging haalt niets weg. `laad(c)` zet `dagen` en
  `maxVersies` uit `WachtwoordInstellingen` en ruimt op (`opgeruimd`, `opruimenBewaren`: het venster en `bijwerken` bewaren
  dan). `terugzetten`: volgt de bron weer (uit `weg`), behalve bij reden bron (`samenvoegen` zet die ook op een item in de
  prullenbak dat later uit de bron verdween) of als er al een item is dat die bron volgt: dan los (herkomst blijft); een id
  dat intussen bezet is krijgt een nieuw. Zonder tijd of meer dan een jaar in de toekomst telt `verwijderd` vanaf nu (`tijdGezet`); bij `MAX_ITEMS` gaat
  de oudste eerder weg. Is de kluis te groot (`MAX_BYTES`), dan wijst de melding naar de prullenbak en minder versies. `allesTerug`, `definitief`,
  `leegPrullenbak`. **Versies** (`Item.versies`, nieuwste eerst, veld `versies`: inhoud, `van`, `tot`, `door` zelf/terug/
  keepass/bitwarden): `versieVan` vóór elke inhoudswijziging in `bewaar`, bij bijwerken uit een bron en bij `neemOver` (niet
  bij map of favoriet); `herstelVersie` gaat via `bewaar` (door terug, item telt als aangepast). Hooguit `maxVersies`, lezen
  hooguit `MAX_VERSIES`; versies gaan mee de prullenbak in. **Instellingen** (`WachtwoordInstellingen`, prefs `wachtwoorden`,
  gaan mee in Alle appgegevens, niet in de Android-backup; alleen vaste keuzes, `kies`): `prullenbakDagen`, `versies`, `slotMin` (op slot), `klembordSec`
  (`WachtwoordLijst.kopieer`, ook in KeePass en Bitwarden), `toonSec`; scherm ⋯ → Instellingen (`instellingen`, `keuze`).
  Schermen `prullenbak`/`pbItem` (in pagina's, `pbPag`) en `versies`/`versie` (`inhoud`, `verschilTekst`). Logsoort
  `WACHTWOORDEN` alleen aantallen. Test: `WachtwoordKluisTest.prullenbak`/`versies`/`instellingen`.
- **Meer instellingen, ook voor de weergave** (wens van Rene, 22-12-2026): ⋯ → Instellingen is een overzicht (`instellingen`,
  `naarRij`) met eigen schermen: Lijst (`instLijst`), Rijen (`instRijen`, met een voorbeeldrij), Geopend item (`instItem`),
  Beveiliging (`instVeilig`), Nieuw item en wachtwoord maken (`instNieuw`), Gezondheid (`instGezond`), Prullenbak en versies
  (`instBewaren`), Bitwarden Cloud en Back-up. Elke nieuwe instelling is een `WachtwoordInstellingen.Keuze` (sleutel, keuzes,
  standaard = zoals het zonder instelling werkte), gelezen met `lees`/`aan` en getoond met `keuze` of `schakel`. Nieuwe
  instelling = een `Keuze` in `WEERGAVE` (gaat mee met Standaardweergave) of `GEDRAG`, een rij op het juiste scherm en
  `docs/wachtwoordkluis.md`. De weergave van rijen staat in velden (`weergaveLees`, bij elk nieuw scherm). Volgorde:
  `WachtwoordInstellingen.sorteer` (zuiver). **Even naar een andere app** (`EVEN_WEG`, standaard uit = meteen op slot): alleen
  vanuit de lijst of een (half bewerkt) item (`evenMag`), niet als er een import loopt of het scherm uitging (`evenWegMs`);
  het venster staat dan verborgen en `onRestart` toont het alleen binnen de tijd (`opTijdTerug`, elapsedRealtime) en met
  een ontgrendelde telefoon. Een scherm met een wachtwoordvraag krijgt nooit `evenMag`. Het
  instellingenbestand `wachtwoorden` gaat daarom niet in de Android-backup (`SlotBackupRegelsTest`). Test: `WachtwoordKluisTest.weergave`/`instellingen`.
- **Herkomst** (wens van Rene, 15-12-2026: terug te herleiden waar een item vandaan kwam): `Item.herkomst` (keepass/bitwarden,
  "" = zelf gemaakt) blijft staan als het item los van de bron raakt; `vandaan()` = de bron van nu, anders de herkomst (een
  oudere kluis zonder het veld leest de bron). Lijst: de herkomst in de rij en een filter `bron:<herkomst>` als er meer dan
  één is (`soortenHerkomst`); detail: `herkomstLang` en "Geïmporteerd uit". Test: `WachtwoordKluisTest.herkomst`.
- **Wachtwoord tonen** (wens van Rene, 14-12-2026): elk wachtwoordveld (KeePass, Bitwarden hoofdwachtwoord en API-sleutel)
  heeft een oogje erachter (`WachtwoordLijst.metOogje`, `wissel`/`zichtbaar`; `ic_oog`, `ic_oog_dicht`).
- **Authenticator en herstelcodes** (wens van Rene, 23-12-2026: een authenticator-app met herstelcodes voor als je je telefoon
  kwijt bent, en de codes ook bij de items in de Wachtwoordkluis): één kluis, twee ingangen. De tegel Authenticator (brug
  `authenticatorOpen`, `wkManager(true)`; scherm `s-authenticator` alleen als terugval; vraagt altijd zelf de schermvergrendeling en staat dus niet bij Extra ontgrendelen, `TS_ALTIJD`) opent `WachtwoordenActivity` met extra
  `auth` en toont dan `WachtwoordAuth`: alle items met een `totp`, met de code en een ring. Bij elk login-item (`bijItem`) staan de
  code, 2FA toevoegen (QR-code, `toevoegenBij`) en de herstelcodes van de website (`Item.codes`, één per regel, `✓` vooraan =
  gebruikt; `zetCodes`). Instellingen: `AUTH_*` in `WachtwoordInstellingen`.
  **Lezen** (`WachtwoordOtp`, zuiver, `WachtwoordOtpTest`): `otpauth://totp` en de export van Google Authenticator
  (`otpauth-migration://`); `voorstel` zoekt bij welke login een account hoort, Rene ziet dat eerst (`controle`). HOTP telt als
  overgeslagen. **Scannen**: `WachtwoordScanActivity` (niet geëxporteerd, FLAG_SECURE) met een eigen WebView die alleen
  `web/authenticator-scan.html` en jsQR uit de app laadt; de code gaat daarna naar de manager, nooit naar de gewone interface.
  **Eigen herstelcodes** (`WachtwoordHerstel`, zuiver, `WachtwoordHerstelTest`): codes van 24 tekens (115 bits en een controleteken); elke code pakt
  dezelfde bestandssleutel uit (PBKDF2 + AES-256-GCM), de codes zelf worden nergens bewaard en gelden pas na Klaar. Het
  herstelbestand is een gewone webpagina (`web/herstelbestand.html`, werkt zonder internet, `default-src 'none'`) met de
  versleutelde gegevens erin: alleen 2FA-sleutels, herstelcodes van websites en de namen erbij, geen wachtwoorden. Ander
  formaat = Java, de pagina en `tests/herstel/voorbeeld.json` samen, en oude bestanden blijven te openen. `WachtwoordHerstelMap`
  zet het na elke wijziging in `Authenticator/herstelbestand.html` van de backup-map (keuze van Rene: vanzelf bijgewerkt), maar leest
  eerst wat er staat: alleen het bestand dat deze installatie zelf schreef (`EIGEN`) of een bestand zonder iets wat de kluis niet heeft
  (`WachtwoordHerstel.magWeg`) wordt vervangen, anders gaat het opzij (`opzij`, `oudeNaam`) en zegt het scherm dat. Houdt een andere telefoon hetzelfde
  bestand bij, dan krijgt deze installatie een eigen naam (`eigenNaam`, `BESTAND`). Na een wijziging van de kluis (`straks`): eerst 1,5 s
  wachten en pas dan `Doorwerken` (anders start elke bewerking de voorgronddienst), en zonder herstelcodes in de kluis (en `UIT`
  leeg) helemaal niets. Na het terugzetten
  van een backup telt het bestand niet meer als eigen (`naTerugzetten`). Het gaat alleen weg als Rene het uitzet (`UIT`). Lukt het `MELD_NA` niet, dan een melding. De stand (`herstel…`)
  is toestand van deze installatie. Logsoort `WACHTWOORDEN`, alleen aantallen en vaste woorden.
  Tests ook: `tests/ui/authenticator.test.js`, `authenticator-scan.test.js`, `herstelbestand.test.js` (het bestand in een echte
  browser) en `tests/telefoon/authenticator-test.sh` (de schermen in de emulator, met afbeeldingen in het artifact van de Play-controle).
- **Veilig delen** (Rene, 29-12-2026: "een veilige manier van delen van secrets"; op het voorstel om Bitwarden Send te gebruiken: "Ik wil
  een soort eigen bitwarden send hebben"; over de opslag: "Dit wordt nu al gebouwd in eigen cloud. (…) kijk dat je daar later op aan kan
  sluiten. En dat implementaties gedeeld kunnen worden"): `WachtwoordDelen` (schermen), `WachtwoordLink` (de link in de kluis, lijst
  `gedeeld`), `CloudKoppeling` (basis; ook voor Facturen, één koppeling) en `Geheimlink` (kern: het formaat `eigen-geheim-1`). De
  serverkant en de pagina van de ontvanger zijn het onderdeel **Geheim versturen** van Eigen Cloud (`/api/kluis/geheimlinks`); Tools heeft
  geen eigen serverkant. **Het formaat is van beide:** `kern/tests/geheimlink.json` heeft vaste voorbeelden, gemaakt met de code van
  Eigen Cloud (`web/shared/geheimlink.js`). Verandert het formaat daar, dan hier een nieuwe naam en nieuwe voorbeelden.
  De sleutel staat achter `#` en gaat nooit naar de server. De code zit in de sleutel én in het bewijs: een verkeerde code verbruikt
  geen keer. Bewust: de naam uit de kluis blijft op de telefoon (Eigen Cloud ziet alleen "Uit Tools", want de naam in zijn lijst kan hij
  lezen); de 2FA-sleutel is niet te delen; de code gaat nooit mee in het deelvenster met de link; de gedeelde inhoud staat niet nog eens in
  `gedeeld`; mislukt maken laat hooguit een waardeloze tekst achter (niemand kent de sleutel). Een uitkomst van een draad komt pas op het
  scherm als het venster ontgrendeld is (`alsOpen`). Bestanden delen kan (nog) niet vanuit Tools, wel in Eigen Cloud zelf. Wat dit niet
  oplost: wie de server beheert kan de pagina aanpassen, zoals bij elke webpagina die ontsleutelt; daarom staat hij op Rene's eigen server.
- Niet: HOTP en Steam-codes, bijlagen, kaarten en identiteiten, terugschrijven naar KeePass of Bitwarden, accounts zonder hoofdwachtwoord, een KeePass-kluis met een bewust leeg
  wachtwoord plus sleutelbestand (leeg = alleen het sleutelbestand, zoals KeePassXC).
- Tests: `BitwardenReplicaTest`, `BitwardenKluisTest`, `BitwardenBackupTest`, `KeePassInvoerTest`, `WachtwoordKluisTest`, `WachtwoordLinkTest`, `GeheimlinkTest` (kern), `WachtwoordDelenTest` (nagebootste telefoon en cloud), `TotpTest`, `tests/ui/wachtwoordkluis.test.js`.
  Uitleg voor Rene: `docs/wachtwoordkluis.md`.
