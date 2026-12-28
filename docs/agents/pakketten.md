# Pakketten (zendingen volgen)
<!-- modules: pakketten | paden:  -->

Wens van Rene (02-12-2026). Schermen `s-pakketten`, `s-pakket`, `s-pakketset` (`85-pakketten.js`, prefix `pa`/`pak`/`pas`;
`PakketBridge`). Vervoerders: DHL, PostNL, DPD en GLS. Niet in de Play-versie.
- **Herkennen** (`PakketCode`, zuiver, `PakketTest`): codes uit links van de vervoerders (ook verpakte doorverwijzingen in
  base64, zoals die van DHL eCommerce) en losse codes in tekst; een losse code van alleen cijfers telt alleen met de naam van de
  vervoerder ervoor. Toevoegen: plakken (code, link of hele mail), Delen → Pakket volgen (`PakketDeelActivity`, alleen tekst,
  `pakketDeelWacht`) of vanzelf uit Gmail (`PakketMail`, via de Google-koppeling van Facturen, alleen lezen; standaard uit).
- **Nakijken alleen in Java** (`Pakketten.haal`): alleen https naar de vaste adressen van de vervoerders (`PakketStand.vraagAdres`),
  openbaar (`NetAdres.intern`), begrensd in tijd en grootte; doorsturen alleen binnen de site van de vervoerder
  (`basisDomein`); een vaste User-Agent (`Pakketten.UA`, zonder merk of model). De volgcode gaat mee en een postcode alleen als die bij
  het pakket hoort (uit de link of zelf ingevuld); de postcode uit de instellingen alleen naar PostNL en GLS (`postcodeVan`).
  **Postcode uit Stamgegevens** (wens van Rene, 02-12-2026; `stamgegevens`, standaard aan): opent of bewaart Rene
  Stamgegevens, dan neemt `MasterStore.refreshContext` de postcode van de persoon van het app-profiel over
  (`MasterIdentity.eigenPostcode` → `Pakketten.uitStamgegevens`, alleen als `pakketten.json` al bestaat; fouten raken
  Stamgegevens nooit). De kopie staat apart in `pakketten/stamgegevens.json` (`PATH_SKIP`: in geen backup, net als
  Stamgegevens; `bewaar` schrijft hem nooit in `pakketten.json`) en gaat weg als Stamgegevens gewist wordt (`stamWeg`). Een zelf ingevulde postcode gaat voor (`eigenPostcode`). Staat Stamgegevens op slot, dan toont
  Pakketten alleen dát hij is overgenomen, niet de postcode (`tsVerborgen('masterdata')`). De antwoorden (geen officiële API's) lezen `PakketStand.dhl/postnl/dpd/gls` tot een stand met fase,
  verwacht moment en verloop. Verandert een vervoerder zijn pagina, dan faalt alleen het nakijken (met een vaste reden in het
  logboek, soort `PAKKET`, nooit codes of postcodes); "Bekijk bij de vervoerder" (`PakketCode.webadres`) werkt altijd.
  Nieuwe vervoerder = `PakketCode` (herkennen, webadres), `PakketStand` (adres en lezen, met een voorbeeld met verzonnen
  gegevens in `PakketTest`), `PA_V`, de keuzelijsten en de testbrug.
- **Plannen** (`PakkettenJob`, job 4861): elke 20 minuten als de bezorger onderweg is of het pakket vandaag komt, anders elk uur
  (aangemeld of bij een afhaalpunt: elke 3 uur), na fouten langer; stopt na de bezorging, een retour dat een week stil is, of na
  45 dagen. Wat klaar is (`klaarSinds`: bezorgd, zelf naar Bezorgd gezet, retour, opgegeven) gaat na `bewaarDagen` weg (0 = altijd
  bewaren) en komt dan niet terug uit Gmail (`weg`). Uit de mail: codes van alleen cijfers (DPD, GLS) alleen van een mail van
  de vervoerder zelf (`PakketMail.vanVervoerder`); een mail zet een pakket dat Rene naar Bezorgd zette niet terug.
- **Melden via Signalen** (soort `pakketten`, `SignalenIntern.pakketten`): alleen belangrijke momenten (`PakketStand.momenten`):
  bezorgtijd bekend of verschoven naar een andere dag of ander uur, bezorger onderweg, bij een afhaalpunt, bezorgd, retour,
  probleem. De eerste stand van een pakket meldt niet dat hij al bezorgd is.
- **Opslag**: `pakketten/pakketten.json` gaat mee in "Alle appgegevens", niet in de Android-backup en niet in de leesbare
  Toolgegevens (postcode, onderwerpen van mails). Stand en verloop van de vervoerder zijn tekst van buiten (`textContent`,
  `translate="no"`); een adres alleen via `Android.openUrl` met het adres dat Java maakte.
- **Indeling** (schermcheck 25-12-2026): bovenaan de stand, Pakket toevoegen en de lijst; wat er naar de vervoerder gaat
  (`#pa-priv`) staat zichtbaar in de kaart Pakket toevoegen, vóór Volgen. Op één pakket is Bekijk bij de vervoerder de enige
  grote knop; Nu nakijken zit in het menu ⋯ (`pakMenu`), het wachten staat in `#pak-bezig` (`uiWachtTekst`).
- Tests: `tests/ui/pakketten.test.js`, `tests/ui/pakketten-scherm.test.js`; Java: `PakketTest`.
