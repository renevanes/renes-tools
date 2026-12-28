# Bankzaken (afschriften analyseren, alles op de telefoon)
<!-- modules: bank bankvenster | paden: web/bank-* -->

Bankzaken (scherm `s-bank`, `web/src/script/64-bankzaken.js` en `65-bankzaken-ai.js`, `Bank*.java`) maakt rapportages over
Rene's inkomsten en uitgaven. **Niets mag de telefoon verlaten** (wens van Rene): houd dat bij elke wijziging vast.
- **Opslag:** `Bank` + `BankCrypt` (AES-256-GCM, gzip, blokken met volgnummer); sleutel `renes_bankzaken` in de Android
  Keystore, waar mogelijk gekoppeld aan de ontgrendeling (15 minuten). Map `bank/` gaat bewust nergens mee (Android-backup,
  Alles back-uppen, "Alle appgegevens"), niet in zoeken, de assistent of Statistieken. Logregels (`App.log` soort BANK)
  bevatten nooit bedragen, namen of rekeningnummers. Op slot na 5 minuten niets doen en zodra de app uit beeld gaat;
  de interface vergeet dan alles. Op het scherm FLAG_SECURE (`bankSecure`). Ook als losse app alleen na het slotscherm
  van Extra ontgrendelen; de vrijgave hoort bij dat venster en mag niet van een andere banksessie worden overgenomen.
  Rene kan Extra ontgrendelen voor Bankzaken uitzetten (`ToolSlot.eigenUit`, net als bij Kluis en Stamgegevens):
  dan opent Bankzaken zonder vraag, maar alleen zolang de sleutel zeker nog werkt (`Ontgrendeld`, `Bank.vanzelf`). Is het
  langer geleden, dan vraagt het centrale slotscherm het toch. De sleutel blijft gekoppeld aan het ontgrendelen van de
  telefoon. Nooit omzetten naar een sleutel zonder ontgrendeling.
- **Inlezen:** `BankImport` (zuiver, getest in `BankTest`): CSV met kopregel (ING, Rabobank, Knab, bunq, algemeen), zonder
  kopregel (ABN AMRO TXT, ASN/SNS/RegioBank, Triodos), MT940 en CAMT.053/052/054 (XML zonder DOCTYPE: XXE). Dubbele
  boekingen: id = rekening|datum|bedrag|volgnummer op die dag. Nieuwe bank = herkenning erbij + een test met een voorbeeld.
- **Automatisch ophalen:** `BankLinkActivity` (het deel dat Bankzaken en Betalen delen, zoals de domeinen, de app van de bank en het
  opruimen, zit in `BankVenster`, module `bankvenster`) + `web/bank-robot.js` + `web/bank-banken.json` (in de APK). Alleen https en
  alleen de domeinen van de bank; de robot logt nooit zelf in (Rene doet dat met de app van de bank) en zoekt daarna
  "Transacties downloaden"; het bestand gaat in het geheugen rechtstreeks naar `Bank.importeer`. Na afloop cookies en
  websitegegevens van de bank weg. Eerste bank: Rabobank. Nieuwe bank = een blok met `robot: true`, `domeinen`, `apps`
  en de patronen; test met `tests/ui/bank-robot.test.js`. Geen PSD2-tussendiensten of andere partijen zonder Rene.
- **Rekeningen privé/zakelijk:** `store.rek[iban] = {naam, soort}` (zelf toegevoegde in `store.eigen`); een nieuwe rekening
  krijgt een vraag privé of zakelijk. Categorieën hebben een groep (`BK_CATS`: '' beide, 'p' privé, 'z' zakelijk); zakelijk
  eerst `BK_ZREGELS`, daarna de algemene regels omgezet met `BK_ZMAP`. Geld tussen privé en zakelijk (`BK_TUSSEN`) telt niet
  mee als beide kanten in beeld zijn (`bkSoort`). Eigen regels hebben `s` (soort) zodat dezelfde winkel privé en zakelijk anders kan.
- **Overzicht in tabbladen** (23-12-2026; `bkSubToon`, `#bk-sub`, `64b-bankzaken-vaste-lasten.js`): Kort, Uitgaven (per categorie,
  per naam of grootste, `bkUitgaven`), Vaste lasten en Verloop. **Vaste lasten: wat veranderde** (`bkVastNieuws`): duurder
  (`bkStap`: elke betaling sinds de stap ligt boven die ervoor; `bedrag` is wat het nu kost, los van de ingestelde drempel; ligt het voor of na de stap door elkaar, dan is het toeval en geen prijs), nieuw, en betalingen per kwartaal
  of jaar die eraan komen. Over al je afschriften, geen melding. Wat gezien is (`store.vastGezien`) en vanaf wanneer
  (`store.vastInst`: procent en dagen) staat in de versleutelde opslag van Bankzaken. Een naam aantikken = `bkAlleenZet`: de
  boekingen van die ene tegenpartij, daarna komt de gekozen periode terug. Test: `tests/ui/bankzaken-vaste-lasten.test.js`.
- **Lokale AI:** `LocalAi.privateChat` (geen geheugen, leren, acties of opgeslagen gesprek) via `bankAi`; de interface
  stuurt alleen een samenvatting met cijfers. Antwoorden altijd als tekst tonen (`textContent`), nooit als HTML.
