# Wijzigingen van de kern

## 1.4.0 (20-12-2026)
- `Lock` (het app-slot: schermvergrendeling, vingerafdruk of eigen app-code) naar de kern, ongewijzigd. Het bewaart zijn
  instellingen in het instellingenbestand `lock` van de app; de app toont zelf het slotscherm en vertaalt de meldingen.

## 1.3.0 (20-12-2026)
- `Updater` (de app en de interface bijwerken, met de controle van de handtekening) en `WebStart` (een interface die niet
  start wordt afgekeurd) naar de kern. Nieuw in het contract: `Updater.app(new Updater.AppGegevens(…))` met versiecode,
  versienaam, niveau, repository, updatemap, naam van de APK, het installatiescherm met zijn actie en het token (Tools:
  `App.updateGegevens()`, in `App.onCreate` vóór alles). Zonder gegevens werkt de app zichzelf niet bij (een fout).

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
