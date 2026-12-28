# Reisverzoek ondertekenen (een ontvangen reistoestemming)
<!-- modules: reisverzoek | paden:  -->

Wens van Rene (16-12-2026; keuzes: concept in Gmail, paspoortkopie standaard alleen BSN, strook en QR zwart). Scherm
`s-reisteken` (`41b-reisverzoek.html`, `72b-reisverzoek.js`, prefix `rv`; rij `#fm-reisteken` op Formulieren bij de
reistoestemming); Java `ReisVerzoek` (zuiver deel in `ReisVerzoekTest`), `ReisBridge`. Niet in de Play-versie.
- **Zoeken** via de Google-koppeling van Facturen (recht `gmail`, alleen lezen): `ReisVerzoek.zoekvraag` (PDF-bijlage,
  `newer_than`, zoekwoorden ook als bestandsnaam, eventueel `from:`), hooguit `MAX_MAILS`. Instellingen in store `reisZoek`
  (`dagen` uit `RV_DAGEN`, standaard 7; `woorden`; `afzenders`), de plaats in `reisPlaats`, een eigen tekst in `reisTekst`.
- **Plat maken** (`PdfPlat`, zuiver, `PdfPlatTest`; wens van Rene 16-12-2026: een in een PDF-lezer ingevuld formulier gaf
  "Deze pagina bevat annotaties of formuliervelden"): `laad` maakt een PDF met annotaties vanzelf plat in een nieuw bestand
  (`PdfSplit.Writer`): het uiterlijk van elk zichtbaar veld of elke annotatie (`/AP /N`, bij een vinkje de stand uit `/AS`)
  wordt een formulier-XObject bovenop de pagina-inhoud; een tekst- of keuzeveld zonder uiterlijk krijgt er een in Helvetica
  uit `/V` en `/DA`; verborgen annotaties en popups vallen weg, net als `/AcroForm`. Hooguit `MAX_PAGINAS`/`MAX_ANNOTATIES`.
  Logregel alleen aantallen.
- **Het formulier** (`laad`) staat alleen in het geheugen van Java (`pdf`, `mail`), weg bij `reisSluit` (verlaten, behalve
  naar `RV_ONDERWEG`) of als de app stopt. Voorbeeld via een tijdelijk bestand in de cache dat meteen weg gaat.
- **Ondertekenen**: `rvLaag` tekent alleen het blok van de gekozen toestemminggever (`FM_REIS_POS`, zonder BSN), datum,
  plaats en Renes eigen handtekening op beide lijnen (`RV_SIG`); `ReisVerzoek.maak` met `PdfEditor.layers`/`PdfOverlay.write`.
  Met gegevens uit Stamgegevens (`cmPick`) via `MasterExport` zoals een formulier (`masterFormBound`).
- **Paspoortkopie**: `idc.voorReis` (ontvanger, doel) en `idCopyUitStam`; `idCopyAanStandaard` zet dan alleen de velden die
  weg moeten aan. `onIdCopySaved` geeft de kopie aan `rvKopieKlaar` in plaats van `kcNaMaken`.
- **Concept** (`ReisVerzoek.concept`, recht `gmailconcept` = `gmail.compose`, `FacturenDrive.gmailConcept`): drafts.create
  in dezelfde draad (`threadId`, In-Reply-To, References), altijd aan het adres uit de mail (Reply-To, anders From; de
  interface kan het niet kiezen), bijlagen alleen uit Gemaakt (`PdfTools.output`, hooguit 5, samen `MAX_BIJLAGEN`). Tools
  verstuurt niets. Daarna (en bij verlaten zonder concept) gaan formulier en kopie via `kcNaMaken` de kluis in.
- **Apart van zelf een reis maken** (wens van Rene, 16-12-2026; 17-12-2026: eerst kiezen, geen lange schermen): op Formulieren
  bij de reistoestemming twee tabbladen (`#fm-richting`, `kt-paneel`): Zelf aanvragen (nieuwe reis, vaste gegevens, je reizen,
  het formulier zelf invullen) en Ontvangen (`#fm-ontvangen`: zoeken in Gmail, de ontvangen verzoeken met het aantal
  concepten, vaste gegevens). Op `s-reisteken` staat een open verzoek in stappen als tabbladen (`#rv-stappen`: Formulier,
  Gegevens, Tekenen, Versturen; `rvStap`, met Verder-knoppen) en de lijst (`#rv-start`: concepten, zoeken) is dan weg.
  Terug in een open verzoek (`rvTerug` in `goBack`) bewaart het concept en gaat naar de lijst (de gevonden mails blijven).
- **Concepten** (`ReisConcept`, `ReisConceptTest`): kiezen = meteen bewaren, daarna na elke wijziging (`rvConceptLater`) en bij
  verlaten (`rvConceptNu`). `filesDir/reisverzoek/<gmailId>-<bijlage>.concept` (platte PDF, mail-meta en de staat: alleen de
  velden van `ReisConcept.staat`) en een klein `.info` voor de lijst, beide met `AppData.seal(Secure.deviceKey())`; `FILE_SKIP`
  (niet in backups, zoals Formulieren). Hooguit `MAX`; weg na `bewaar` dagen zonder wijziging (store `reisZoek.bewaar`,
  `RV_BEWAAR`, standaard 30; `ReisConcept.verlopen`). De brug neemt het open formulier (`ReisVerzoek.huidig`) en het
  volgnummer (`volgende`) vast vóór de draad: een oudere vraag overschrijft nooit een nieuwere. Waarden uit Stamgegevens
  (`rv.stam`) gaan niet in het concept en weg bij op slot gaan (`cmLockedUI`).
- **Verbeteren**: `PdfPlat` geeft de ingevulde tekst met zijn plek mee (`Uitkomst.teksten`, `waarde`: geen wachtwoordvelden),
  `ReisVerzoek.teksten` zet die om naar punten vanaf linksboven en `rvHerken` koppelt ze aan de velden van `FM_REIS_POS`
  (officieel formulier). `rvLaag` maakt bij een gewijzigd veld het vak en de oude tekst wit en zet de nieuwe erop.
  Vaste gegevens: `cmPickVast` (Stamgegevens, soort `formulier`) → `masterFormProfile`; eigen blok invullen, de rest als
  verschil met Overnemen (`rv.vast`). Plaats: `rvPlaatsStandaard` (instelling `reisZoek.plaats`, de woonplaats op het
  formulier, `appIdentity.self.plaats`).
- **ID-kopie mee of niet** (`#rv-mee`, altijd zichtbaar, ook vóór de kopie) en twee mailteksten (store `reisTekst2` `{met, zonder}`;
  wens van Rene, 17-12-2026: de tekst wisselt mee met de schakelaar). De tekst volgt `rv.mee`, de bijlage `rvMetKopie` (kopie én
  mee); `rv.tekstMet` = welke tekst er staat, zodat `rvTekstBewaar` vóór het wisselen onder de goede keuze bewaart. Aan zonder
  kopie = bij Ondertekenen de vraag; Toch zonder zet de schakelaar uit (en de tekst zonder).
- **Voorbeeld vergroten** (wens van Rene, 17-12-2026: zoomen en zoeken): het voorbeeld (`#rv-kijk` met `#rv-papier`) gebruikt
  `beeldZoom` (`rv.bz`, pas aangemaakt bij het eerste beeld: het scherm is `ui-later`), met de knop Volledig scherm (`#rv-vol`,
  `rvBekijk`): `reisBekijk` → `ReisVerzoek.bekijk` schrijft het formulier met de lagen naar `pdf-view/reis-…` en opent
  `PdfViewActivity` met `EXTRA_ALLEEN_KIJKEN` (zoomen, zoeken, bladeren; geen delen, opslaan, afdrukken of doorgeven, FLAG_SECURE,
  het bestand weg als de viewer sluit). Alleen de laatste kopie blijft; weg bij `reisSluit`, een ander formulier (`generatie`) en bij opstarten
  (`ruimOp`). Met gegevens uit Stamgegevens: zoals `reisMaak` (`masterFormBound`, regel in Activiteiten via `MasterExport.attempt`).
- Tekst uit de mail (onderwerp, afzender, bestandsnaam) alleen met `textContent` en `translate="no"`. Logsoort `REISVERZOEK`
  alleen aantallen en vaste woorden. Tests: `tests/ui/reisverzoek.test.js`, `ReisVerzoekTest`.
