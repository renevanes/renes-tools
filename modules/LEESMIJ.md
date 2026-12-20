# Modulebladen

Wens van Rene (20-12-2026): elke toepassing in Tools wordt een module die je in een catalogus kiest. Keuzes:
eerst aan/uit plus losse interfacepakketjes (zware code later), pakketjes meegeleverd in de APK en ondertekend
bij te werken via een GitHub-release, bij verwijderen elke keer vragen (gegevens houden staat voorgekozen), en
hergebruik door andere apps eerst als broncode met controle (zoals de kern).

Dit is fase 0: elk blad beschrijft wat bij een module hoort. Er verandert nog niets aan de app.

## Een blad (`<id>.json`)

| Veld | Betekenis |
| --- | --- |
| `format` | altijd `1` |
| `id` | gelijk aan de bestandsnaam, kleine letters en cijfers |
| `naam`, `uitleg` | zoals de catalogus het straks toont |
| `soort` | `basis` (altijd aanwezig, precies één), `bibliotheek` (gedeeld onderdeel, zoals de speler) of `toepassing` |
| `tools` | de namen uit `TOOLS` (`web/src/script/00-tools.js`) die bij deze module horen |
| `nodig` | andere modules die deze module gebruikt (nooit `basis`: die is er altijd) |
| `web` | onderdelen uit `web/src/volgorde.txt` (scripts, schermen, CSS), patronen met `*` mogen |
| `java` | klassen in `app/src/nl/rene/tools` (naam zonder `.java`), patronen met `*` mogen |
| `play` | `true` als de module in de Play-versie zit |

## Regels

- Een nieuw script, scherm, CSS-bestand, Java-klasse of tool hoort in precies één blad. Een nieuwe toepassing krijgt een
  eigen blad.
- Gebruikt een module iets van een andere toepassing, dan staat die bij `nodig`. Gedeelde onderdelen worden een
  bibliotheekmodule in plaats van iets wat twee toepassingen allebei noemen.
- `tests/modules/controle.py` (vanuit `run-ui.sh`) bewaakt dit; `--zelftest` controleert de bewaker zelf.

## Wat er nog komt

Het plan (fase 1: catalogus en aan/uit, fase 2: brug per module, fase 3: interfacepakketjes, fase 4: proef met losse
code, fase 5: naar de kern) staat in het Claude-document "Tools modulair: catalogus met losse toepassingen".
