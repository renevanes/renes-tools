# Regio, tijd en getallen
<!-- modules:  | paden: kern/web/script/regio.js kern/java/nl/rene/kern/Regio.java web/src/script/*regio* -->

- **Regio en taal**: datums, tijden, getallen, bedragen en eenheden die Rene ziet, altijd via de helpers in
  `kern/web/script/regio.js` (`fmtDate`, `fmtTime`, `fmtDT`, `fmtHm`, `fmtNum`, `fmtMoney`, `fmtDist`, `fmtTemp`, `fmtSize`, …) of
  `Regio.java` (`Regio.df`, `Regio.fmt`, `Regio.num`, `Regio.dist`, `Regio.deg`, `Regio.size`), nooit zelf met
  `toLocaleString('nl-NL')`, `toFixed().replace('.', ',')` of `SimpleDateFormat` met Nederlands. Machinale notaties (ISO voor
  opslag, bestandsnamen, parameters, tekst voor het taalmodel) blijven vast. `tests/ui/regio-guard.test.js` bewaakt dat
  (met een lijst uitzonderingen en de reden). Thuis, werk en de standaardplaats: `rgPlace()` / `Regio.home()`; thuis en
  werk staan alleen in Java (`regio.xml`, niet in localStorage/webstore en niet in de Android-backup). Getallen uit een
  invoerveld: `parseNum()`, vooraf invullen met `fmtNumIn()`.
  **Tijdzone:** standaard volgt de app de telefoon; kiest Rene een zone (Regio en taal → Tijdzone), dan rekent de hele
  app in die zone, de app-zone. Daglogica (vandaag, gisteren, per dag/week/maand) volgt de app-zone: `rgDayKey`, `rgToday`,
  `rgIsToday`, `rgIsYesterday`, `rgStartOfDay`, `rgParts` (interface) en `Regio.zone`, `Regio.cal`, `Regio.dayKey`,
  `Regio.isToday` (Java), nooit `toDateString`, `new Date(j, m, d)`, `setHours`, `Calendar.getInstance()` of
  `TimeZone.getDefault()`. Tijden uit de opslag ("07:30": wekkers, check-in, planningen, thema) zijn wandklok in de
  app-zone: plannen met `rgFromLocal`/`rgNextAt` of `Regio.toMillis`/`Regio.nextAt` (een tijd die door de zomertijd niet
  bestaat schuift mee: 02:30 wordt 03:30; een tijd die bij de wintertijd twee keer bestaat is de eerste keer, overal:
  interface, `Regio`, `Checkin.at`, `Planning.gepland`). WebView (Intl) en Android (Java) hebben elk een eigen
  tijdzonedatabase die los bijgewerkt wordt: een zone telt alleen als beide hem kennen (`rgTzOk` vraagt `regioTzOk`), en
  de interface geeft Java en de skin de zone die hij echt gebruikt (`rgTzState().sel`). Invoervelden: vooraf invullen met `rgLocalIn`/`rgHm`, lezen met
  `rgFromLocalIn`/`rgFromLocal`. Datum-alleen-waarden ('2026-11-03') verschuiven nooit: `fmtDate('2026-11-03')`.
  Een datum die als tekst uit gegevens komt (de verjaardag uit Contacten: "1980-05-17", "--05-17", "19800517"):
  `fmtDatumVrij(s, leeftijd)` (`rgVrijeDatum`), nooit de ruwe tekst tonen. Een bedrag in een invoerveld van Facturen of
  Bonnetjes: tonen met `fdIn`, naar Java met `fdUit` (Java bewaart het als 1234,56). `tests/ui/regio-velden.test.js` loopt
  alle schermen langs met een andere keuze (ISO, 12-uurs klok, punt, mijl, °F) en faalt op een vaste Nederlandse notatie
  die dan nog op een scherm staat (uitzonderingen met de reden in `MAG`).
  Bewust telefoontijd: bestandsnamen en logboek, de nachtelijke taken (backups, uitschrijven), schermtijd (Gebruik) en wat
  buiten de app gebeurt (Klok-app, agenda-app: hetzelfde moment). Een andere zone zet alle wekkers opnieuw (`regioSet`).
  `regio-guard.test.js` bewaakt ook dit (met een lijst uitzonderingen per regel en de reden).
  Tekst voor het taalmodel blijft vast nl-NL (niet via de helpers). In het Engels geeft `regioLocale()` en-GB, met je eigen scheidingstekens.
