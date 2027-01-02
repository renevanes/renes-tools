# Backups: elke tool doet mee (eisen voor alle tools, nu en later)
<!-- modules:  | paden: app/src/nl/rene/tools/*Backup*.java app/src/nl/rene/tools/AppData.java app/src/nl/rene/tools/ToolData.java app/src/nl/rene/tools/Blok*.java app/src/nl/rene/tools/Secure.java app/src/nl/rene/tools/DoelMap.java app/src/nl/rene/tools/MapBron.java app/src/nl/rene/tools/Herstel.java web/src/script/16*.js web/src/script/57-herstel.js web/src/script/17-*.js app/src/nl/rene/tools/Vault.java web/ontsleutelen.html -->

Alles wat Rene in een tool invoert of opbouwt, moet na een nieuwe telefoon of herinstallatie terug te zetten zijn. Daarom
gaat alles **standaard** mee; een uitzondering is een bewuste keuze met een reden. Dit regelt `AppData` (Java), samen met
`AppBackup` ("Alle appgegevens", versleuteld, alles) en `ToolData` ("Toolgegevens", leesbaar, zonder geheimen); de
interface gaat mee via `store.set` (`webstore`, in Alle appgegevens en in het onderdeel Instellingen). Een tool voldoet als:
1. **Gegevens staan op een plek die meegaat:** in een eigen map of eigen bestand in `getFilesDir()` (bijv.
   `getFilesDir()/<tool>/…`), in eigen SharedPreferences met een naam van kleine letters, cijfers en `_` (bijv.
   `"<tool>"`), of in de interface met `store.set('<tool>…', …)` (localStorage-sleutels `rt.…`; uitzonderingen in
   `kernWsSkip(…)` in `02-kern.js`). Die gaan vanzelf mee in Alle appgegevens en worden vanzelf teruggezet, ook als je niets
   bijwerkt. **Niet** voor gegevens van Rene: `getCacheDir()`, `getNoBackupFilesDir()`, `getExternalFilesDir()`, `getDir()`,
   `databases/` (SQLite via `SQLiteOpenHelper`) of localStorage zonder `store`: die vallen buiten de backup. Een SQLite-
   database in `getFilesDir()` gaat niet goed los mee (`-wal`/`-shm` gaan niet mee): zet die map in `FILE_SKIP` en neem de
   inhoud zelf mee. Zelf meenemen (zoals de meldingsgeschiedenis of de handtekening) = in `AppBackup` maken én terugzetten, met een test.
2. **Een bewuste keuze per naam** (de test eist dat): zet de naam van de map in `AppData.FILE_KNOWN` en van het
   instellingenbestand in `AppData.PREFS_KNOWN` als hij gewoon mee mag (na nakijken dat er geen geheimen leesbaar in
   staan), of bij de uitzonderingen hieronder. Voor de leesbare "Toolgegevens" daarnaast: privé of al een eigen onderdeel →
   `ToolData.FILES_OWN` (map) of `ToolData.PREFS_NEVER` (instellingenbestand). Een map die (nog) niet in `FILE_KNOWN`
   staat, gaat in Toolgegevens alleen mee als tekstbestand zonder namen die naar een geheim klinken (`ToolData.readableOk`;
   een grove controle, geen garantie: zet de map na nakijken in `FILE_KNOWN`).
3. **Uitzonderingen alleen met een reden** in `AppData`: `PREFS_SKIP` (heel instellingenbestand), `KEY_SKIP`/`KEY_SKIP_PREFIX`
   (losse sleutels), `FILE_SKIP` (map of bestand in `getFilesDir()`) of `PATH_SKIP` (één bestand in een map die wel meegaat).
   Toegestaan: geheimen die aan deze installatie vastzitten en die je opnieuw instelt, wat opnieuw te downloaden of af te
   leiden is (modellen, caches, zoekindex, de interface in `web/`), toestand van dit moment (lopende opname, wachttijden,
   downloads) en wat Rene uitdrukkelijk op de telefoon wil houden (Bankzaken, stamgegevens). Gegevens die Rene zelf invoert
   uitsluiten = eerst Rene vragen. Wat in `FILE_SKIP` staat, wordt ook nooit uit een backup teruggezet (zo blijft bijv.
   `web/` veilig): een map met code of iets wat de app vertrouwt, hoort daar.
4. **Geheimen gaan versleuteld mee:** wachtwoorden, tokens en sleutels die op de telefoon met `Secure.deviceKey()` of een
   andere sleutel uit de sleutelopslag versleuteld zijn, zijn op een nieuwe telefoon onleesbaar. Neem ze dan ontsleuteld
   op in `geheim/` van "Alle appgegevens" en versleutel ze bij terugzetten opnieuw (zoals VPN, Spotify en de kluis), of
   zet ze bewust in `KEY_SKIP` met "opnieuw invullen" als reden. Een geheim in de instellingen (één sleutel in een
   SharedPreferences-bestand) is één regel in `AppData.VERZEGELD` plus dezelfde naam in `KEY_SKIP`: lezen en schrijven
   alleen met `Secure.geheimLees`/`geheimZet`, dan doen backup, terugzetten en de omzetting bij de start (`Secure.verzegelOud`)
   de rest (keuze 28-12-2026; `AppDataTest` weigert rechtstreeks lezen, `BackupHeenEnWeerTest.geheimenAltijdVersleuteld`). In "Toolgegevens" (leesbaar) gaan instellingen met een
   naam met token, key, sleutel, wachtwoord, code e.d. niet mee (`ToolData.secretKey`), net als bestanden met zo'n naam in
   het pad (`ToolData.keepFile`); de inhoud van een bestand in een bekende map wordt niet nagekeken. Kies zulke namen voor
   geheimen en zet geheimen nooit leesbaar in een bestand in een map uit `FILE_KNOWN`.
5. **Toestand van dit moment apart houden:** tijdelijke bestanden eindigen op `.tmp`, `.part`, `.writing` of een andere
   `AppData.TEMP_SUFFIX`; tellers, "laatst gedaan" en lopende acties in `KEY_SKIP` (sleutels die op `Asked` eindigen, slaat
   "Toolgegevens" al vanzelf over).
6. **Terugzetten moet kunnen:** bestanden met een `format`/`version`-veld, tegen ontbrekende of oudere velden bestand;
   wat de tool bij het starten opnieuw moet plannen (wekkers, taken), plant hij na terugzetten opnieuw (`Herstel`).
7. **Privé met eigen vinkje** (assistent, Slaappraat, Check-in): als eigen onderdeel van Alles back-uppen alleen als Rene
   het aanvinkt, en dan versleuteld; in Alle appgegevens (altijd versleuteld) wel, in Toolgegevens nooit (`FILES_OWN`,
   `PREFS_NEVER`). Een nieuwe privé-categorie volgt dat model (`AllBackup.PRIVATE`) en Rene beslist.
8. **Grote bestanden gaan apart** (`Blokken`, `BlokOpslag`): alles wat via `Secure.Zip.stream()`/`stored()` in het
   archief gaat, minstens `Blokken.MIN` groot is en niet in `Blokken.IN_ARCHIEF` staat (manifest, instellingen,
   geheimen, kluisindex: wat terugzetten altijd nodig heeft), komt één keer in `Versleuteld/Grote bestanden/`. Lees een
   archief daarom altijd met `Blokken.Lezer` (`Secure.lezer(c)`), nooit met een kale `ZipInputStream`: anders mis je die
   bestanden. Lukt apart opslaan niet, dan gaat het bestand in het archief zelf (`zip.blokFout`, de uitkomst meldt het);
   het archief blijft compleet. Een groot bestand dat bij lezen zeker ontbreekt of zeker beschadigd is, geeft
   `Blokken.LeesFout` (geen verbinding of een map die niet te lezen is niet: dan stopt terugzetten): terugzetten en
   uitpakken slaan alleen dat bestand over, houden wat er op de telefoon staat en melden het; vang die fout dus apart,
   niet als elke `IOException`.
   Opruimen (`BlokOpslag.opruimen`) haalt alleen weg wat geen enkel archief gebruikt, met het merkteken `sinds-…` en een
   wachttijd; verander dat alleen met een test erbij in `BlokkenTest`.
9. **Getest:** `AppDataTest` zoekt in de code elke `getSharedPreferences("…")`, elke `PREFS`-constante en elke map in
   `getFilesDir()` (ook via een constante uit hetzelfde bestand, zoals `getFilesDir(), DIR`) en faalt als die niet in `PREFS_KNOWN`/`FILE_KNOWN` of bij de
   uitzonderingen staat, of als de naam niet mee kan (een instellingenbestand met hoofdletters of een punt). Een naam die je anders opbouwt, ziet de test
   niet: houd het bij een vaste naam. Bij een tool met een eigen bestandsformaat: ook een test die maakt, terugzet en vergelijkt.
   De test bewaakt ook aanroepen van `getNoBackupFilesDir()`: voeg geen nieuwe toe zonder reden of eigen geteste export en herstel.
10. **Heen en weer getest** (`tests/android/`, `./tests/run-android.sh`): `BackupHeenEnWeerTest` vult een telefoon, maakt een
   backup, zet hem op een lege telefoon terug en vergelijkt alles; `HerstelOmvallenTest` laat de app op elk punt van het terugzetten
   stoppen; `ArchiefTest` en `StamgegevensTest` doen de archieven en de stamgegevens. Een wijziging aan maken of terugzetten
   krijgt daar een test. Valkuil die dit vond (28-12-2026): elke backup noemt de map `kluis` als overgeslagen omdat hij apart
   meegaat; terugzetten las dat als "kluis onleesbaar" en liet de kluis weg. Kijk bij `skipped` dus ook naar de reden
   (`AppBackup.kluisOnleesbaar`).
   Terugzetten van de kluis: vervangen; alleen houden als er in de backup geen (leesbare) documenten zitten; samenvoegen als een
   deel ontbrak (`mergeKluis`: per document de nieuwste inhoud, met de oudere versies van beide
   kanten; de nieuwste inhoud van de kant die verliest wordt geen versie, zie issue #102). Een bestand kan in de
   backup naar dezelfde inhoud in de kluis verwijzen; `copyAs` zet het dan leesbaar neer en het kluisdocument versleuteld.
11. **De mappen-app kan midden in een backup stoppen** (`MapBron`, 2-1-2027). De telefoon ruimt Google Drive op de achtergrond
   op, en Android stopt dan elke app die er gewoon mee verbonden is (een open bestand of lijst) mee: in het logboek AFSLUITING
   "onderdeel waarvan de app afhing stopte, bezig: backup". De backup-map gaat daarom via een losse ("unstable") verbinding:
   `new DoelMap.Dest(…)`/`Dest.echt(…)` en dan altijd `dest.cr` of `dest.vraag(…)`, nooit `c.getContentResolver()`. Regels:
   - Is de mappen-app één keer gestopt, dan vertrouwt die verbinding niets meer (wat net geschreven was, kan weg zijn): elke
     vraag daarna geeft `MapBron.Gestopt`. De hele versleutelde backup telt als mislukt, het halve archief gaat weg (of blijft
     als `.part`), en de nachtelijke taak probeert het opnieuw met een nieuwe verbinding.
   - **Een lijst of open bestand merkt het niet zelf**: de lijst lijkt dan gewoon afgelopen (Android geeft geen fout). Lees rijen
     altijd met `while (dest.volgende(cursor))`, en vraag `dest.nogDaar()` vóór iets als compleet, gekopieerd of weggehaald
     telt (ook vóór het wissen van een vinkje dat dat onthoudt).
   - **Bestanden terugzetten gaat met de gewone verbinding** (`Dest.lezen(…)` of `c.getContentResolver()`): een half gelezen
     bestand mag nooit compleet lijken. Alleen zoeken wat er staat mag los. Terugzetten kan dus nog steeds met de mappen-app mee stoppen.
   - Klaar met een `Dest` in lang werk: `dest.sluit()` (bij een archief `Secure.los(zip)`).
   Test: `MappenAppGestoptTest`. De nagebootste telefoon kan niet laten zien dat Android Tools echt laat leven; dat blijkt uit
   het logboek (geen AFSLUITING met "afhing" en "bezig: backup" meer, wel soms "backup afgebroken: mappen-app gestopt").
