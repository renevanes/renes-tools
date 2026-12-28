# Tools

Android-app voor backups, notities, PDF’s en documenten, radio, podcasts, nieuws, agenda, pakketten, een beveiligingscheck, automatiseringen en een lokale assistent. Werkt vanaf Android 13 (arm64).

**Downloaden:** [APK downloaden](https://github.com/renevanes/renes-tools/releases/download/app/Renes-Tools.apk). Werkt op Android 13 en nieuwer (arm64-telefoons).

**Meedoen:** iedereen kan bijdragen, zie [CONTRIBUTING.md](CONTRIBUTING.md). Voor AI-agents (Claude, Codex …) en de technische details: [AGENTS.md](AGENTS.md). Beveiligingsproblemen: [SECURITY.md](SECURITY.md).

**Licentie:** vrije software onder de [GNU General Public License versie 3 of later](LICENSE) (GPL-3.0-or-later). Copyright © 2026 Rene van Es en bijdragers. Gebruikte onderdelen van anderen: Leaflet (BSD-2), jsQR (Apache-2.0), qrcode-generator (MIT), whisper.cpp, llama.cpp en musl (MIT), sherpa-onnx (Apache-2.0) met ONNX Runtime (MIT) en Apache Ant-codecs (Apache-2.0) voor de stem, Tesseract (Apache-2.0), Leptonica, libpng en libjpeg voor tekstherkenning, en kotpass (MIT) met okio en kotlin-stdlib (Apache-2.0) voor KeePass; hun licenties staan bij de bestanden in `web/vendor/`, `app/lib/`, `app/voorlezen/`, `app/ocr/licenses/` en `app/keepass/`, en in de app bij de licenties.

## Handleiding

Kies het onderwerp dat je nodig hebt. De volledige uitleg is per onderwerp bewaard.

- [Bellen en berichten](docs/bellen-en-berichten.md)
- [Notities, documenten en routes](docs/notities-en-documenten.md)
- [Slaap en Check-in](docs/slaap-en-checkin.md)
- [De lokale assistent](docs/assistent.md)
- [Muziek en podcasts](docs/muziek-en-podcasts.md)
- [Netwerk en apparaten](docs/netwerk-en-apparaten.md)
- [Toiletten en douches](docs/toiletten-en-douches.md)
- [Startscherm en automatiseringen](docs/startscherm-en-automatiseringen.md)
- [Backups en beveiliging](docs/backups-en-beveiliging.md)
- [Ontwikkelen en updates](docs/ontwikkelen-en-updates.md)
- [Noodplan](docs/noodplan.md): slechte versie, sleutel kwijt of gelekt, GitHub weg

## Ontwikkelen

Lees [CONTRIBUTING.md](CONTRIBUTING.md) voor installatie en tests en [AGENTS.md](AGENTS.md) voor de werkafspraken. De testafhankelijkheden zijn vastgezet in `package-lock.json`: gebruik `npm ci`.

Elke branch draait alle Java- en interfacetests vóór hij op main komt. Op main bouwt Publiceren precies de geteste broncommit, draait alle Java-tests en een vangnet van interfacetests, en publiceert. De Android-rooktest (API 33, 35 en 36), de Play-controle, alle interfacetests en CodeQL draaien 3x per dag op main in Volledige controle; een nieuwe APK installeer je het best pas als die groen is. De ondertekeningsstap controleert dat de gepubliceerde bron overeenkomt met de geteste commit.

Zie ook het [contract van opslag en de interfacebrug](docs/brug-en-opslag.md) en de [voorbereiding op een Google Play-versie](docs/play-store.md).
