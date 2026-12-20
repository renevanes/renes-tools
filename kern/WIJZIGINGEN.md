# Wijzigingen van de kern

## 1.2.0 (20-12-2026)
- `Doorwerken` (werk loopt door met het scherm uit) en `Voortgang` (de balk bij bestanden toevoegen) naar de kern.
  Nieuw in het contract: `Kern.draden(…)` en `Kern.veilig(r)` (Tools: `App.veilig`), `Doorwerken.init(c, dienst, klaar)`
  (de voorgronddienst van de app en wat ze doet als alles klaar is; Tools: `DoorwerkDienst`) en `Voortgang.van(uit, …)`
  met `Voortgang.Uit` (Tools: `MainActivity` stuurt het als `onVoortgang` naar de interface).

## 1.1.0 (19-12-2026)
- `Taal` (vertalen in Java) naar de kern. Nieuw in het contract: `Kern.logboek(…)` (de app geeft haar logboek;
  Tools: `App.log`) en `Taal.kanalen` (de meldingskanalen van de app, Tools: `NotifCenter.KINDS`). Het woordenboek staat
  in de assets van de app op `Taal.ASSET` (`taal/en.json`).

## 1.0.0 (19-12-2026)
- Eerste versie, uit Tools gehaald: Java `Regio`, `LijstPagina`, `JsonFileStore`, `WebUpdateStore`, `UpdateDownload`,
  `ZoekWoorden`, `Opstart`, `Kern`; interface `basis`, `iconen`, `dialogen`, `regio`, `landen`, `taal`, `thema`,
  `patronen`, `beeldzoom` met `ontwerp.css` en `iconen.css`; het contract `kernApp`, `kernHaak`/`kernMeld`.
