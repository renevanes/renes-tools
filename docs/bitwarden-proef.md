# Bitwarden Cloud naar Tools: proef op Android

Dit is een eenrichtingsproef voor één **afzonderlijke testkluis** in Bitwarden Cloud. Gebruik alleen verzonnen logins. De proef haalt rechtstreeks vanaf de telefoon gegevens op: geen tussenserver, exports, login-wijzigingen of verwijderingen in Bitwarden. De app kan nog geen gebruikersnamen of wachtwoorden tonen.

1. Open in René Tools **Start → Wachtwoordkluis → Bitwarden Cloud**. Ontgrendel op het native Android-scherm met de schermvergrendeling.
Je bestaande koppeling, instellingen en lokale kopie blijven bij deze verplaatsing behouden. Dit is een tegel in René Tools, geen tweede APK.

2. Selecteer de regio (EU of VS). Gebruik de persoonlijke API-sleutel uit de beveiligingsinstellingen van je **testaccount**. Zet daar één of twee verzonnen logins in; voer hun UUID’s in, bijvoorbeeld de ID aan het eind van een itemlink in de Bitwarden-webkluis. Deel de sleutel niet via chat, een issue of schermafdruk. Er is geen hoofdwachtwoord nodig.
3. Bevestig dat het een afzonderlijke testkluis is. Na **Koppel en haal de testkopie op** toont Tools het aantal gevonden items, de laatste synchronisatie en een korte controlecode van de versleutelde kopie. Verandert een testlogin echt, dan moet de controlecode ook veranderen. Voeg een wijziging toe aan een bestaand geselecteerd testitem in Bitwarden en probeer **Nu synchroniseren**. Als je een geselecteerd testitem verwijdert of archiveert, moet het aantal na succesvolle synchronisatie dalen.
4. Met **Achtergrondsync aanzetten** plant Android een netwerktaak ongeveer elk uur, na de eerste telefoonontgrendeling sinds opstarten. Bij het weghalen van de schermvergrendeling stopt de taak. Android bepaalt het precieze tijdstip; open het Bitwarden-scherm opnieuw na geforceerd stoppen. Controleer het tijdstip wanneer je terugkomt. Met een onbekend kluisformaat of een tijdelijk probleem blijft de laatste goede kopie staan.
5. Met **Ontkoppelen en lokale kopie wissen** stopt de Android-taak en wist Tools zijn kopie en bewaarde sleutel. Er verandert niets in Bitwarden. Wil je de test-API-sleutel ook aan de bron ongeldig maken, roteer deze dan in Bitwarden.

## Afbakening en beveiliging

- De persoonlijke API-sleutel blijft nodig voor een nieuwe sessie op de achtergrond. Tools bewaart die versleuteld met een afzonderlijke sleutel uit Android Keystore; het native invoerscherm blokkeert schermafdrukken, Android-autofill en opgeslagen veldstatus. Instellingen en kopie staan buiten back-ups. Er is geen ontsleuteling van Bitwarden-inhoud of overdracht aan de WebView.
- Alleen vaste Bitwarden Cloud API- en identity-hosts (EU/VS), zonder doorverwijzingen. Het volledige versleutelde antwoord kan door de API worden geleverd; de app bewaart alleen versleutelde naam, item-sleutel, gebruikersnaam, wachtwoord en URI van geselecteerde persoonlijke logins van het gekoppelde account. Geen organisatie-items, TOTP, passkeys, bijlagen of notities.
- V2-bitwardenitems bewaren extra velden in één container; de proef weigert die container, zodat geen onbedoelde gegevens in de lokale kopie komen. Voor inzage en bredere compatibiliteit is werk met het interne Bitwarden SDK of een ondersteunde opvolger nodig; schrijf geen eigen Bitwarden-cryptografie.
- Geen productiekluis gebruiken voor de proef. Bron: [Bitwarden persoonlijke API-sleutel](https://bitwarden.com/help/personal-api-key/), [referentieclient Android](https://github.com/bitwarden/android/tree/main/network/src/main/kotlin/com/bitwarden/network) en [status van de Password Manager SDK](https://github.com/bitwarden/sdk-internal).
