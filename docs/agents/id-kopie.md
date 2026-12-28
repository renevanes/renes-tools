# ID-kopie en schermafbeeldingen
<!-- modules: pdf stamgegevens | paden: web/src/script/26c-schermafbeeldingen.js app/src/nl/rene/tools/Schermafdruk*.java tools/mrz/* -->

- **ID-kopie: velden herkennen** (wens van Rene, 27-11-2026: duidelijk welke velden weg moeten of kunnen, en ze vanzelf
  goed afschermen): per pagina `p.velden` (`{veld, rect, bron: herkend|geschat, aan}`; `ID_VELD`: burgerservicenummer, strook
  en QR-code "moet weg", pasfoto, handtekening en documentnummer "kan weg", naar het advies van de Rijksoverheid) naast
  de eigen vlakken `p.rects`; samen `idCopyVlakken(p)`. Na het laden van een pagina (en na draaien of bijsnijden) zoekt
  `idCopyHerken` (Java `IdCopy.herken` → `IdVelden`, zuiver, `IdVeldenTest`): de strook, het burgerservicenummer (elfproef,
  of het nummer achter het opschrift) en het documentnummer uit de lokale tekstherkenning (`RijbewijsOcr.pageWoorden`), de
  pasfoto met de gezichtsherkenning van Android (`android.media.FaceDetector`); de QR-code zoekt de interface (jsQR).
  Alleen plekken en het soort document komen terug, nooit de gelezen tekst; niets in het logboek. Wat op dat soort document
  staat en niet herkend is, krijgt een geschat vlak (`ID_VOORSTEL`, `idCopyGeschat`; soort uit Stamgegevens, de gelezen
  tekst of Soort document kiezen). De lijst (`#id-velden`, `idCopyVeldenToon`) noemt elk veld met herkend of geschat en een
  schakelaar, en zegt het als burgerservicenummer of strook niet gevonden is. Alles blijft een voorstel: elke pagina moet
  nog steeds aangevinkt worden. **Rechtop en welke pagina** (wens van Rene, 27-11-2026: een paspoort op zijn kant of
  opengeklapt ging mis): vindt de gezichtsherkenning rechtop geen gezicht en na een kwartslag wel, dan geeft `IdCopy.herken`
  alleen `draai` terug en zet de interface de pagina één keer vanzelf rechtop (`p.rechtop`; niet na zelf draaien of met eigen
  vlakken) en zoekt opnieuw. `IdVelden.pagina` leidt uit de strook af waar de pagina met de gegevens ligt (breedte van de
  strook, vorm van het document: twee regels = paspoort, drie = kaart); `idCopyGeschat` zet de vaste indeling op die pagina
  in plaats van op de hele foto, en bij een opengeklapt paspoort (pagina begint onder `ID_OPEN`) komt de bovenste pagina
  erbij als veld `anderepagina` (kan weg, staat aan). Nieuw veld = `ID_VELD`, `IdVelden` (met een voorbeeld met verzonnen gegevens in de test),
  de testbrug (`idCopyHerken`) en `tests/ui/id-kopie.test.js`.
- **ID-kopie: herkennen in stappen** (wens van Rene, 17-12-2026: gedraaid, opengeklapt, en meekijken zonder vertrouwelijke
  gegevens; `IdStappen`, zuiver, `IdStappenTest`): `IdCopy.herken` zoekt eerst houvast: de strook met `MrzOcr` (alle vier de
  richtingen, controlecijfers; `Mrz.Result.kwart`/`vlak`, `anker()` = bruikbaar of minstens twee controlecijfers; `MrzOcr.terug`
  zet het vlak terug naar het beeld zoals het binnenkwam) en het gezicht. Stand: de strook gaat voor het gezicht (`draai`).
  Lukt de strook op de hele foto niet, dan op de helften (`IdStappen.delen`, plek terug met `uitDeel`; een opengeklapt paspoort is druk); geen strook = een regel `herkennen strook:` met `MrzOcr.Spoor` en de tellingen van de tekst. Daarna soort (strook gaat voor de tekst), pagina uit de plek van de strook (`IdStappen.pagina` → `IdVelden.pagina(x0, x1, y1, …)`),
  vorm (kaart, pagina, opengeklapt), zijde (`zijde` in het antwoord → `p.zijdeApp`; wat Rene of Stamgegevens zegt gaat voor) en
  de velden (het strookveld uit de strooklezer vervangt dat uit de tekst: `zetStrook`). Elke ronde geeft een `verslag`
  (alleen vaste woorden en begrensde getallen) dat `IdStappen.regel` opnieuw opbouwt: een regel in het foutlogboek (soort
  `IDKOPIE`, `herkennen draaien|klaar: …`) en in Melden (`stappen:`, via `p.meld.verslag`). Nooit tekens uit de strook,
  gelezen tekst of de foto. Nieuwe stap = een veld in `verslag`, een lijst in `IdStappen` en de test.
- **ID-kopie: de bewerker** (wens van Rene, 16-12-2026: op de telefoon goed te doen; 17-12-2026: "veel gebruiksvriendelijker"):
  drie stappen als tabbladen in de volgorde waarin je werkt (`#id-stappen`, `ID_STAP`, panelen `kt-paneel`): Afschermen (de
  velden, Soort document kiezen en ingeklapt onder Meer een vlak invoeren en de schermafbeeldingen, `#id-meer-body`), Watermerk en Controleren (het voorbeeld,
  per pagina afvinken met Naar pagina N: `idCopyOpenPagina`, en Maken); `idCopyStap`, terug = een stap terug
  (`idCopyStapTerug` in `goBack`). Boven de foto één rij (`.id-balken`; wens van Rene, 18-12-2026: "layout kan beter", alleen de knoppen en meer ruimte):
  links de pagina's (`.id-pagbalk`: `1/2` met een aria-label; bij één pagina weg, klasse `een`, en bij Watermerk en Controleren dan
  de hele rij), rechts het potlood `#id-modus-teken` (`aria-pressed`), ongedaan maken en ⋯ (`#id-pagmeer`, `idCopyPagMenu`:
  `openSheet` gebouwd uit de verborgen knoppen in `#id-pagacties`: Naar links/rechts draaien, Bijsnijden en rechtzetten, Opnieuw doen,
  Pagina toevoegen, Pagina weghalen; wat verborgen, uitgeschakeld of in een losse app weg is, valt vanzelf weg). Potlood, ongedaan
  maken en ⋯ alleen bij Afschermen. De zoombalk staat onder de foto naast het aantal vlakken (`.id-onder`). Korte teksten in de lijst (`idCopyVeldTekst`: moet/kan
  weg en herkend/geschat), de uitleg ingeklapt in Wat moet weg?. Schakelaars altijd met `idTg` (klasse `on` én `aria-checked`). Eén vinger op de foto is standaard verschuiven (`idc.modus`): tik = een vlak kiezen
  (`idCopyRaak`, `idc.sel`, balk `#id-keuze` met Niet afschermen/Verwijderen), een gekozen vlak slepen of met het hoekje
  rechtsonder groter maken (`idc.sleep`; een verschoven veld krijgt `zelf` en blijft bij opnieuw schatten); anders schuift de
  vergrote foto (`bz.schuif`). Vlak tekenen alleen met het potlood aan. De foto (`#id-foto`) staat boven alle drie de stappen (wens van Rene, 17-12-2026: per stap het voorbeeld zien; kleiner bij Watermerk via `idCopyFit`, `data-stap` op `#id-work` via het `uitab`-event); bij Watermerk en Controleren alleen kijken en schuiven. Aanwijzen bij een veld (`idCopyWijs`) kiest het vlak op de foto. Bij Afschermen en Watermerk blijft de foto bovenaan staan (sticky, alleen bij een venster vanaf 640 px hoog, dus niet met het toetsenbord open; wens van Rene, 17-12-2026: velden uitzetten zonder terug te scrollen). Draaien kan naar links en rechts (`idCopyTurn(stap)`, `#id-turn-l`/`#id-turn`): eigen vlakken en verschoven velden draaien mee (`idCopyDraaiVlak`), een bewerking (`p.ops`) draait mee met `fbDraaiOps`. Pagina's uit Stamgegevens krijgen `rechtop: 'stam'` en `auto: false`: niet vanzelf draaien of bijsnijden. Een gevonden pasfoto die het geschatte vlak raakt, groeit tot één vlak (`rect0` = wat gevonden is); Kleine pasfoto alleen bij idkaart en paspoort. Ongedaan maken en opnieuw per pagina (`idCopyOnthoud` vóór
  elke wijziging, `p.terug`/`p.weer`, hooguit `ID_STAPPEN_MAX`; leeg na draaien en herkennen). Op 1× past de hele pagina
  (`idCopyFit`, `--id-fit`), vergroten tot 8×. Zonder strook liggen de geschatte vlakken op de rand van het document
  (`idCopyDoc` met `fbDocHoeken`; een staand paspoort = opengeklapt, de onderste helft). Test: `tests/ui/id-kopie.test.js`.
- **ID-kopie: indeling, vergelijken en watermerk** (wens van Rene, 17-12-2026): na het kiezen van een document
  (`idCopyKop`, klasse `id-bezig`) blijven bovenaan alleen de statusregel en `#id-bron`; Pagina toevoegen is `#id-meer` in
  de paginabalk en de schakelaar voor schermafbeeldingen (`#id-sa-rij`) staat dan onder Afschermen → Meer. **Vergelijken**
  (wens van Rene, 17-12-2026: het origineel, alleen het watermerk, alleen de vlakken): bij elke stap boven de foto `#id-toon`
  (Kopie, Origineel, Watermerk, Vlakken; `ID_TOON`, `idCopyToonKies`, `idc.toon`, null = kopie; zonder watermerk alleen Kopie en
  Origineel) verbergt alleen in het voorbeeld de zwarte vlakken en/of het watermerk (`idCopyToontNu`), de kopie verandert niet;
  verborgen vlakken zijn niet te kiezen (`idCopyRaak`), tekenen en Aanwijzen zetten de vlakken weer aan; zolang iets verborgen is kan de pagina niet afgevinkt worden (`idCopyVerborgen`),
  en een ander watermerk trekt de bevestigingen in. Elk veld een eigen naam (`idCopyVeldNaam`: twee pasfoto's = Pasfoto en Kleine
  pasfoto, de grootste eerst; verder een nummer). **Watermerk** (`IdMerk`, zuiver, `IdMerkTest`; interface `ID_MERK`,
  `idCopyMerk`, store `idMerk`): aan of uit (`idc.merkUit`, alleen voor dit document; uit = geen ontvanger, doel en datum nodig, `watermark` leeg,
  met een zichtbare waarschuwing, ook bij Controleren), kleur, dekking, grootte, dikte, plek (midden/boven/onder/herhaald, hooguit `MAX_HERHAALD`) en richting,
  als `merk` in het plan van `idCopySave`; Java weigert elke andere waarde. `IdCopy.stamp` en `idCopyMerkTeken` rekenen
  hetzelfde (`basis`, `pas`, `plekken`). Dekking (10–100%), grootte (50–300%) en dikte (1–10; tot 3 licht/gewoon, 4–5 vet, daarboven vet met een rand: `gewicht`, `rand`) zijn
  getallen met een schuif (`ID_MERK_GETAL`, grenzen in `IdMerk`); Java leest ook de oude woorden. Een app zonder `idCopyMerkVrij`
  krijgt de dichtstbijzijnde oude waarde (`idCopyMerkPlan`). Een app zonder `idCopyMerkKan` krijgt geen keuzes en het standaard watermerk.
  **Eén pagina** (wens van Rene, 17-12-2026: vaak alleen de voorkant): `IdCopy.weg` (brug `idCopyWeg`, nieuwe revision, hooguit tot
  één pagina; het bestand weg tenzij een andere pagina het deelt) via de prullenbak `#id-weg` (`idCopyWegVraag`); komen uit Stamgegevens
  twee kanten, dan eerst de vraag welke kant meegaat (`idCopyKantKiezen`). Test: `tests/ui/id-kopie-pagina.test.js`.
  Test: `tests/ui/id-kopie-watermerk.test.js`.
- **Schermafbeeldingen toestaan** (wens van Rene, 17-12-2026: "sta screenshot maken toe, configureerbaar"; `Schermafdruk`,
  `26c-schermafbeeldingen.js`, prefix `sa`, scherm `s-setscherm`, schakelaar `#id-sa` op ID-kopie zelf want weggaan wist het werk):
  per onderdeel (idkopie, stamgegevens, bank; instellingenbestand `schermafdruk`, gaat mee in Alle appgegevens, niet in de
  Android-backup en niet bij overzetten: `SlotBackupRegelsTest`, zoals `lock` en `toolslot`) laat `MainActivity.applySecure`
  via `Schermafdruk.blokkeer` FLAG_SECURE weg. Alleen vanaf Android 13 (`kan`): daarvoor zou recente apps ook leesbaar worden;
  recente apps blijft altijd afgeschermd. Toestaan vraagt eerst (`askConfirm`). `leegMagKijken` blijft op die schermen weg.
  Het voorbeeld (`idCopyFit`) rekent met `idc.meta`, de grootste vensterhoogte (`hoogMax`: het toetsenbord maakt het niet
  kleiner), minstens 60% van de breedte, en opnieuw via een ResizeObserver. Tests: `SchermafdrukTest`, `tests/ui/schermafbeeldingen.test.js`.
