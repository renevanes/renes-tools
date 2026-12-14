# Wachtwoordkluis: Bitwarden en KeePass

Alles alleen lezen; Tools verandert niets in Bitwarden of in je KeePass-bestand.

## Bitwarden Cloud
1. **Start → Wachtwoordkluis → Bitwarden Cloud**, ontgrendel met de schermvergrendeling.
2. Kies de regio (EU of VS) en vul je persoonlijke API-sleutel in (webkluis: **Instellingen → Beveiliging → Sleutels →
   API-sleutel bekijken**; `client_id` begint met `user.`). Het hoofdwachtwoord vraagt Tools hier niet.
3. **Koppel en haal de kluis op** haalt alle persoonlijke logins en die van je organisaties op, versleuteld zoals Bitwarden
   ze bewaart (`/sync`). Achtergrondsync staat daarna aan (ongeveer elk uur, Android kiest het moment).
4. **Kluis openen** met je hoofdwachtwoord: Tools leidt de sleutel af (PBKDF2-SHA256 of Argon2id, zoals je account
   ingesteld is) en ontsleutelt alleen in het geheugen van het venster, hooguit 5 minuten en zolang het in beeld is.
   Zoeken, bekijken, kopiëren (het klembord wordt na 45 seconden leeggemaakt) en een website openen.

Niet ondersteund: accounts zonder hoofdwachtwoord (SSO, key connector), TOTP-codes, bijlagen en andere soorten items dan
logins. Een login in een onbekend formaat wordt overgeslagen en geteld; de rest gaat door.

## KeePass
Een kopie van een KeePass-bestand (KeePass 2: `.kdbx` 3.1, 4 of 4.1; KeePass 1: `.kdb`, AES of Twofish; tot 8 MB) blijft versleuteld op de telefoon. Openen met het
hoofdwachtwoord, een sleutelbestand of allebei geeft dezelfde lijst: zoeken, bekijken en kopiëren. Van het sleutelbestand
onthoudt Tools alleen de plek (met leesrecht van Android), niet de inhoud; na terugzetten kies je het opnieuw. De
sleutelafleiding mag zwaar zijn (tot 100 miljoen AES-rondes, Argon2 tot 1 GiB en een deel van het geheugen); openen kan
dan tot een minuut duren. Met het oogje naast het wachtwoordveld zie je wat je typt. Het logboek (soort `KEEPASS`)
noemt per poging alleen gelukt of de vaste reden, het formaat en de sleutelafleiding.

## Alle wachtwoorden (KeePass en Bitwarden samen)
**Start → Wachtwoordkluis → Alle wachtwoorden** (ook in de losse app Wachtwoordkluis): na de schermvergrendeling vul je
de hoofdwachtwoorden in van de kluizen die er zijn (een leeg veld slaat die kluis over; gebruik je voor KeePass een
sleutelbestand, dan kies je met een vinkje of KeePass meedoet). Daarna staan alle items samen in één lijst, op naam, met bij elk item uit welke kluis het komt. Lukt één kluis
niet, dan zie je de andere en een melding. Zelfde regels als hierboven: alleen lezen, alleen in het geheugen, hooguit
5 minuten.

## Privacy
- De API-sleutel en de kopie staan versleuteld met een eigen sleutel uit de Android Keystore, buiten de Android-back-up.
  De koppeling (met API-sleutel) gaat alleen mee in de versleutelde **Alle appgegevens**; de kopie van de kluis niet
  (opnieuw op te halen). Na terugzetten staat achtergrondsync uit tot je hem aanzet.
- Het hoofdwachtwoord en wat ontsleuteld is worden nooit bewaard, gelogd of aan de WebView gegeven.
- Het logboek (soort `BITWARDEN`) bevat alleen vaste woorden en aantallen.
