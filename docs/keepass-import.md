# KeePass importeren in René Tools

1. Open **Start → Wachtwoordkluis → KeePass** en ontgrendel je telefoon.
2. Tik **Kies een .kdbx-bestand**, selecteer je KeePass-bestand en bevestig je schermvergrendeling opnieuw.
3. Vul het KeePass-hoofdwachtwoord alleen in het beveiligde scherm in. Tools geeft je alleen-lezen toegang tot titels, gebruikersnamen, sites en wachtwoorden. Tik bij een vermelding om het wachtwoord vijftien seconden te tonen of te kopiëren (het klembord wordt na 45 seconden leeggemaakt), of om de website te openen. Sluiten of weggaan vergrendelt de kluis.

De app maakt een **eenmalige lokale kopie**, geen synchronisatie. Tools verandert het origineel niet, schrijft niets terug en toont de wachtwoorden niet in de WebView, recente apps of schermafdrukken. De kopie is hetzelfde versleutelde bestand, niet een leesbare export. Het hoofdwachtwoord blijft niet opgeslagen. Een nieuw bestand vervangt de lokale kopie pas als het succesvol opent. Bij een verwijderactie blijft het origineel staan, evenals eventuele oudere back-ups.

Deze eerste versie ondersteunt Android 8+, KDBX 4/4.1 tot 8 MB en alleen een hoofdwachtwoord (geen extra sleutelbestand of hardwaretoken). De cryptografie en bestandsdecoder komen uit Kotpass. Tools begrenst bestand, sleutelafleiding, decompressie en de XML-structuur. Bijlagen, notities, aangepaste velden en geschiedenis blijven in het originele formaat bewaard maar zijn niet zichtbaar in Tools.

## Back-up en herstel

Ga naar **Alles back-uppen → Alle appgegevens** met versleuteling aan. De lokale kopie gaat daar standaard mee. De leesbare Toolgegevens en Androids eigen back-up nemen die niet mee. Na herstel van het versleutelde archief kun je de KeePass-kluis weer met het oorspronkelijke KeePass-hoofdwachtwoord openen; dat wachtwoord zit niet in de Tools-back-up. Een oude of onvolledige back-up zonder bruikbaar KeePass-bestand wist een bestaande lokale kopie niet.
