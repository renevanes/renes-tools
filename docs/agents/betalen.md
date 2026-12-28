# Betalen (een rekening wordt een betaling die Rene zelf ondertekent)
<!-- modules: betalen bankvenster | paden: web/betaal-robot.js -->

Betalen (schermen `s-betalen`, `s-betaling`, `s-betalenset`; `web/src/script/80-betalen.js`, `Betal*.java`, `BetaalLink*.java`) maakt
van een foto, PDF of afbeelding van een rekening een betaling. **Tools betaalt nooit zelf**: het zet een voorstel klaar dat
Rene controleert en bij zijn bank zelf verstuurt en ondertekent. Houd dat bij elke wijziging vast.
- **Lezen** (`BetalenBridge.lees`/`leesTekst`): de tekst uit de PDF, of bij een scan of foto de tekstherkenning op de telefoon
  (hooguit `BLZ` pagina's, met een tijdslimiet); het bestand staat alleen tijdens het lezen in `cache/betalen-werk`. Daarna
  gaat het (instelling `stuk`, standaard aan) versleuteld de documentenkluis in, map Betalen, met `source: "betalen"` en
  `link: {kind: "betaling", ref: <id>}` (`bewaarStuk` houdt het even in het geheugen en de werkmap, `betalenStukNaarKluis` na
  het slotscherm via `klMetKluis`; afgebroken = weg bij het volgende lezen, na een kwartier of bij opstarten). De betaling krijgt `doc` (het id in
  de kluis); "Rekening bekijken" opent het in de viewer van de app. Kwam de rekening al uit de kluis (Bron), dan alleen `doc`. Bij tekstherkenning komen de woorden met hun plek (`RijbewijsOcr.pageWoorden`) en zet `OcrIndeling` (zuiver) ze terug
  in hun eigen kolom: op een brief met vakken (zoals een boete van het CJIB) plakt de tekstherkenning de kolommen anders per
  regel aan elkaar en staat een waarde niet meer onder zijn naam. De camera zit in de interface (`#bt-cam`, zoals de
  QR-scanner van VPN; `betalenCamera`/`betalenCameraDone`) en maakt een echte foto op volle resolutie (`ImageCapture`,
  `btCamBeeld`; anders het videobeeld): het videobeeld alleen is te grof voor kleine letters en een kleine QR-code.
  Een bestand komt via `bronKies` (kiezer `betalen`): ook uit de kluis, Gemaakt of het facturendossier.
- **Herkennen** (`BetalenHerken`, zuiver, `BetalenTest`): IBAN (alleen met een kloppend controlegetal, nooit Rene's eigen
  rekeningnummers uit de instellingen), bedrag en uiterste datum (`FacturenDossier.herken`), betalingskenmerk (16 cijfers met
  controlecijfer, of RF), de naam achter "t.n.v." of op de regel onder "naam ontvanger". Eigen patronen gaan voor: het bedrag
  achter "te betalen" (`teBetalen`, ook een regel lager) en "betaal vóór <datum>" (`betaalVoor`: de dag ervoor). Alles is een
  voorstel; een naam wordt nooit verzonnen. Nieuwe soort brief die niet goed gaat = een voorbeeld met verzonnen gegevens in
  `BetalenTest` (woorden met hun plek via `regel(…)`), nooit een echte brief in de repository.
- **QR-code** (jsQR in de interface; duiden in Java: `BetalenHerken.qr`): `btQrAlle` zoekt alle codes op het beeld (op een
  brief staat vaak ook een adrescode) en `btQrUitCanvas` kiest de code waarmee je kunt betalen. Een SEPA-QR (EPC) vult de velden
  en gaat voor de gelezen tekst; een betaallink mag alleen https met een gewone domeinnaam zijn (`BetalenHerken.link`). De
  domeinen van bekende betaaldiensten staan in `web/bank-banken.json` (`betaallinks`); een ander domein krijgt een zichtbare
  waarschuwing. De link opent alleen via `betalenOpenLink` (de bewaarde, gecontroleerde link), na een vraag met het adres.
- **Klaarzetten bij de bank** (`BetaalLinkActivity`, op `BankVenster` van module `bankvenster`, + `web/betaal-robot.js` + het blok `betalen` per bank in
  `web/bank-banken.json`; eerste bank: Rabobank): alleen https en alleen de domeinen van de bank, FLAG_SECURE, geen brug
  naar de app. De robot logt nooit in, klikt alleen op navigatie (nooit op een knop in een formulier of een verstuurknop),
  vult naam, IBAN, bedrag en kenmerk of omschrijving in en stopt dan; zodra het formulier in beeld is geweest klikt hij
  nergens meer op (`geenNavigatie`). Na afloop gaan cookies en websitegegevens van de bank weg. Nieuwe bank = een blok
  `betalen` met de zoekpatronen (`BetaalLink.kan`), getest met `tests/ui/betaal-robot.test.js`. Kan het bij een bank niet,
  dan kopieert Rene de velden (`betalenKopieer`). Geen PSD2-tussendiensten of andere partijen zonder Rene.
- **Controle vóór de bank**: een IBAN waar vanuit Tools nog niet naar betaald is krijgt de waarschuwing Nieuwe ontvanger en
  een vraag met IBAN en naam (`Betalen.nieuweOntvanger`). De kaart "Klopt de ontvanger?" (`BetalenControle`, zuiver, op de
  telefoon) toont de bank achter het IBAN (`bankcodes`), of het een officieel rekeningnummer is van een organisatie die vaak
  nagemaakt wordt (`ontvangers` in `web/bank-banken.json`: alleen nummers van de eigen website van die organisatie, met
  `bron` en `gecontroleerd`; `BetalenTest` controleert elk controlegetal), een waarschuwing als de rekening zo'n organisatie
  noemt (`genoemd`) maar een ander IBAN geeft, en eerdere betalingen. De naam van de lijst of van de laatste eigen betaling
  gaat voor de gelezen naam (tekstherkenning vergist zich). Zoeken op internet doet Rene zelf (DuckDuckGo in de browser,
  na een vraag; alleen het IBAN). Nieuwe organisatie = nummers van haar eigen website, bron en datum erbij.
- **Opslag**: `betalen/betalingen.json` (betalingen en instellingen: bank, eigen rekeningnummers, wat er na het klaarzetten
  gebeurt) gaat mee in "Alle appgegevens", niet in de Android-backup en niet in de leesbare Toolgegevens. Logsoort
  `BETALEN` alleen met vaste woorden, nooit namen, rekeningnummers of bedragen. Betalen doet mee met Extra ontgrendelen
  (per tool aan te zetten; het scherm wijst erop als het uit staat) en zit niet in de Play-versie.
- Tests: `tests/ui/betalen.test.js`, `tests/ui/betaal-robot.test.js`; Java: `BetalenTest`.
