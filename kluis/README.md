# René Kluis voor Android

Zelfstandige testapp met een eigen pictogram, pakket (`nl.rene.kluis`) en opslag. Je kunt hem naast René Tools installeren. Er worden geen bestaande sleutels of gegevens uit Tools geïmporteerd of gewist.

## Bitwarden Cloud testen

Gebruik alleen een aparte persoonlijke testkluis met verzonnen logins. Volg de [testinstructies voor Bitwarden](../docs/bitwarden-proef.md), maar open rechtstreeks **René Kluis** in plaats van Documentenkluis in Tools. Koppel opnieuw met de persoonlijke API-sleutel; deel die niet. Kies EU of VS en voer de ID's van een paar testlogins in. Wijzig daarna één van die logins in Bitwarden. Controleer of zowel de tijd als de controlecode veranderen bij **Nu synchroniseren**. Zet voor de achtergrondproef **Achtergrondsync** aan, wijzig nogmaals iets en sluit de app normaal. Android bepaalt wanneer de periodieke taak draait; na geforceerd stoppen moet je de app opnieuw openen.

De app haalt alleen op, rechtstreeks van Bitwarden Cloud. Ze bewaart geselecteerde persoonlijke logins nog uitsluitend versleuteld. Dit is geen volledige wachtwoordmanager: er is nog geen wachtwoordweergave, autofill, terugschrijven of ondersteuning voor organisaties. Niet getest met een echte kluis. Ontkoppelen wist alleen de kopie en sleutel van deze app en stopt de geplande taak.

## Ontwikkelen

`KluisBron` beschrijft een bron die alleen een versleutelde kopie ophaalt. De eerste implementatie is `BitwardenCloud`; de scheduler, installatie, vergrendeling en lokale opslag hangen niet aan het Bitwarden-protocol. De eerste versie houdt één bronverbinding tegelijk bij. Een andere provider krijgt een eigen bron-ID, eigen invoervelden en controles en voert nooit de Bitwarden-sleutel door. Controleer per provider of een ondersteunde vorm van synchronisatie beschikbaar is.

`./kluis/bouw.sh` bouwt en verifieert de APK met Android-platform 36 en Android build-tools. Stel `ANDROID_JAR`, `BUILD_TOOLS`, `KLUIS_KEYSTORE` en `KLUIS_KEYSTORE_PASS` in. De sleutelalias is standaard `release`. Voor een lokale test zonder echte gegevens kan een testsleutel worden gebruikt; APK-upgrades vereisen dezelfde ondertekeningssleutel. Zet optioneel `KLUIS_JSON_JAR` om ook de JVM-protocoltest uit te voeren. Het bouwscript hergebruikt de protocolimplementatie en tests uit Tools.
