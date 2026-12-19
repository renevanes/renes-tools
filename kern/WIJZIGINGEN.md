# Wijzigingen van de kern

## 1.1.0 (19-12-2026)
- `Taal` (vertalen in Java) naar de kern. Nieuw in het contract: `Kern.logboek(…)` (de app geeft haar logboek;
  Tools: `App.log`) en `Taal.kanalen` (de meldingskanalen van de app, Tools: `NotifCenter.KINDS`). Het woordenboek staat
  in de assets van de app op `Taal.ASSET` (`taal/en.json`).

## 1.0.0 (19-12-2026)
- Eerste versie, uit Tools gehaald: Java `Regio`, `LijstPagina`, `JsonFileStore`, `WebUpdateStore`, `UpdateDownload`,
  `ZoekWoorden`, `Opstart`, `Kern`; interface `basis`, `iconen`, `dialogen`, `regio`, `landen`, `taal`, `thema`,
  `patronen`, `beeldzoom` met `ontwerp.css` en `iconen.css`; het contract `kernApp`, `kernHaak`/`kernMeld`.
