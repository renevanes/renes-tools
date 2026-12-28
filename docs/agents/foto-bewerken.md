# Foto bewerken (één bewerker voor de hele app)
<!-- modules: foto | paden: web/src/script/02-fotobewerken.js app/src/nl/rene/tools/FotoOps.java app/src/nl/rene/tools/FotoBewerk.java -->

Wens van Rene (26-11-2026): bijsnijden, draaien en meer, ook in andere tools (Stamgegevens, ID-kopie), met een voorstel dat
de app zelf doet. **De bewerker** (`web/src/script/02-fotobewerken.js`, venster `#fbdlg` in `vensters.html`, in `TS_LAGEN`,
`dialogFocus` en `navSluit`): `fotoBewerk({src, titel, knop, soort, zijde, ops, voorstel, afdekken, actief, bron})` →
`{ops, gewijzigd}` of null. Tabbladen Bijsnijden (vier hoeken en vier randen; een schuin of scheef vlak wordt rechtgetrokken,
verhoudingen ID-1, ID-3, A4, vierkant), Draaien (kwartslag, rechtzetten tot 45°), Licht (helderheid, contrast, zwart-wit,
automatisch: `fbNiveau`) en Afdekken (zwarte vlakken; uit met `afdekken: false`; verandert de uitsnede, dan gaan ze weg met
een melding, `fbVlakkenWeg`; een kwartslag draait ze mee; JS en Java nemen dezelfde marge, `fbVlakPix`/`FotoBewerk.vlak`). Ongedaan maken, Origineel, Automatisch
verbeteren. Onder de foto staat steeds het voorbeeld "Zo wordt hij" (`fbStraks`, `#fb-straks`; niet op Afdekken, daar toont de foto zelf de uitkomst). Het grote kader toont Bewerken of Zo wordt hij (`fbKijk`, `#fb-kijk-bewerk`/`#fb-kijk-uit`; een tik op het kleine voorbeeld of de knop toont de uitkomst groot, `fbTekenResultaat`; een tabblad kiezen = weer bewerken). Vergroten gaat overal met het gedeelde onderdeel `beeldZoom` (zie "Interface-patronen"): in beide weergaven en bij voor en na (één balk, beide foto's lopen samen). Indeling van boven naar beneden: foto, weergave en zoom, het kleine voorbeeld, de melding, de tabbladen met hun paneel, en onderaan wat voor de hele foto geldt (Automatisch verbeteren, Ongedaan maken, Origineel). Hij geeft alleen de **bewerking** terug (`ops`, zelfde vorm als `FotoOps.java`: draai, q, verhouding, licht,
contrast, niveau, grijs, vlakken); Java past die toe op de foto zelf (`FotoBewerk`: `Matrix.setPolyToPoly`, `ColorMatrix`),
zodat de volle resolutie blijft en een kaartfoto niet als pixels door de interface terug hoeft. `fbRender` rekent het
voorbeeld op dezelfde manier (zelfde `fbMaat`/`fbKleurAB` als `FotoOps.maat`/`kleur`; `FotoOpsTest`).
**Voorstel** (`fbVoorstel(foto, soort, zijde, pas)`): het document zoeken (`fbDocHoeken`: alles wat duidelijk anders is dan de
rand, grootste vlak, vier hoeken; bij een brief ook `ksHoekenUit`), rechtop (een pas of paspoort is liggend; de
machineleesbare strook hoort onderaan: `fbStrook`, alleen als die duidelijk te zien is), de verhouding van het document
(binnen 15%) en de belichting. Bijsnijden alleen als de vorm van het gevonden vlak bij het document past (`fbVormPast`, lange/korte kant tussen 0,8 en 1,3 keer die van het document; in ID-kopie met een onbekend soort: pas of paspoort): anders is het een stuk van de pas (een foto die al alleen de pas is) en werd het een platte, scheve strook. Instelling `fotoVoorstel` (store, standaard aan) en `fotoSoort` op het scherm van de tool.
**De tool** (`s-foto`, `82-foto-bewerken.js`, prefix `fob`; `FotoBridge`): kiezen via `bronKies` (kiezer `foto`), de foto
alleen in het geheugen (nooit leesbaar op schijf; weg bij verlaten of een nieuwe keuze), bewaren als JPG
onder Gemaakt en vanzelf de kluis in (`kcNaMaken`, herkomst `foto`). Niet in de Play-versie.
**Stamgegevens**: Foto bewerken op het documentkaartje (`masterPhotoBewerk` → `MasterStore.photoEdit`, Activiteiten
`photo_edit`; zonder afdekken: de app leest de foto nog) en na een nieuwe kaartfoto een voorstel op het kaartje
(`cmc.fbNa`, Toepassen/Aanpassen/Laten zo); ook op het bewerkscherm (blok Foto's, `cmiPhotoBewerk`). **Eerst een voorbeeld**
(`controle: true`): na Bewaren toont de bewerker voor en na naast elkaar (`fbControle`, `#fb-verg`), pas de tweede Bewaren
vervangt de foto. **Eerdere versies** (wens van Rene: terug kunnen): `photoEdit` bewaart de vorige foto in de tabel
`fotos_oud` van de stamgegevens (per rij één foto, versleuteld met `MasterCipher`, hooguit `MAX_OUD` per kant; weg bij een
andere foto, verwijderen van de foto of het document; wisselt mee bij omwisselen). Op het kaartje "N eerdere versies"
(`masterPhotoVersies`), een versie naast de foto van nu (`masterPhotoVersie`, `fbVergelijk`) en Terugzetten
(`masterPhotoTerug` → `photoRestore`, Activiteiten `photo_restore`; de foto van nu wordt zelf een eerdere versie). **ID-kopie**: per pagina `ops` (na `turn`), voorbeeld via
`idCopyPreviewBewerkt` (`volg` herkent oude antwoorden, `bron` = zonder bewerking voor de bewerker), mee in het plan van
`idCopySave` (`IdCopy.bewerkt`, op EDGE); bij een nieuwe pagina meteen het voorstel (alleen bijsnijden of draaien:
`fbVormVoorstel`), met Bijsnijden en rechtzetten (`#id-bewerk`) om het aan te passen of terug te draaien. Een oudere app
zonder die brugfuncties: de knoppen blijven weg. Tests: `FotoOpsTest`, `tests/ui/foto-bewerken.test.js`.
