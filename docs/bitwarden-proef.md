# Bitwarden Cloud naar Tools: versleutelde leesproef

Doel: één persoonlijke kluis op Bitwarden Cloud (EU of VS), rechtstreeks naar Tools op Android. Eén richting, geen tussenserver, geen exports en geen wijzigingen aan Bitwarden. Bij een later ingeschakelde functie kan een Android-netwerktaak versleutelde data bijwerken terwijl Tools gesloten is. Inzien gebeurt pas na het bestaande slot van Tools.

## Wat deze proef al afdekt

De proef legt het transport en de selectie vast, zonder bediening, taakplanning of toegang tot een echte kluis. Het transport gebruikt alleen HTTPS naar de twee vaste regionale Bitwarden-API-hosts en volgt geen doorverwijzingen. Het schrijft niets naar Bitwarden. De selectie controleert het gekoppelde account-ID en laat alleen expliciet gekozen persoonlijke logins door. Het volledige versleutelde antwoord kan door de API worden geleverd; de app slaat het in deze proef nergens op en verwerkt organisatie-items, notities, bijlagen, TOTP, passkeys en domeinlijsten niet verder. Een onbekend formaat levert geen nieuwe kopie op. De JVM-test gebruikt verzonnen accounts en velden.

## Voor een werkende proef op Android

1. Kies in de app EU/VS en koppel met een afzonderlijke testkluis. Implementeer aanmelden en vernieuwen via de Bitwarden-clientarchitectuur; bescherm de achtergrondsessie met Android Keystore (geen hoofdwachtwoord of persoonlijke API-sleutel als blijvende app-instelling, geen sessie via WebView, logs of appback-ups). Alleen het ophalen mag zonder schermontgrendeling. Geen eigen implementatie van Bitwarden-cryptografie.
2. Verifieer met die testkluis welke formaatversie de server levert. Het huidige interne Bitwarden-model kent ook V2-versleuteling, waarin velden samen zitten. De proef weigert die container: de achtergrondtaak kan ongewenste velden er niet apart uithalen. Een passende Bitwarden-crypto-adapter en gegevensgrens na ontgrendeling zijn nodig voordat dit voor V2 verder kan.
3. Bewaar een goedgekeurde kopie atomair in native appopslag buiten back-ups. Een fout houdt de laatste succesvolle kopie intact. Een echt ontbrekend, ingetrokken of verwijderd item verdwijnt uit de lokale selectie; bij ontkoppelen: taak stoppen, sessie en kopie wissen. Doe de UI-test achter het Tools-slot en test Android ook in app-achtergrond, na herstart, met verlopen sessie en zonder internet.
4. Houd per koppeling regio, account, selectie en het beleid voor toegestane gegevens gescheiden. Voeg organisaties pas toe met aparte selectie, machtigingen en tests. Geen echte kluis gebruiken totdat de proef met een afzonderlijke testkluis en veiligheidsreview slaagt.

Referenties: [Bitwarden over aanmelden tegenover ontgrendelen](https://bitwarden.com/help/understand-log-in-vs-unlock/), [referentieclient Android](https://github.com/bitwarden/android/tree/main/network/src/main/kotlin/com/bitwarden/network), [status interne Password Manager SDK](https://github.com/bitwarden/sdk-internal).
