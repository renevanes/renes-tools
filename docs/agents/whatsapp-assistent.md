# WhatsApp-assistent (berichten bijna live lezen, analyseren en beantwoorden)
<!-- modules: walive | paden:  -->

Wens van Rene (29-12-2026): alle WhatsApp-berichten (bijna) live lezen, met AI analyseren, en kunnen terugsturen. Schermen
`s-walive` (lijst), `s-wachat` (één chat) en `s-waliveset` (instellingen); `web/src/script/93-whatsapp-assistent.js`, `WaLive*.java`.
- **Keuze van Rene (kaart, 30-12-2026): live via meldingen, 's nachts aanvullen uit de backup.** Dus geen gekoppeld apparaat
  (whatsmeow, Baileys): dat is niet officieel, tegen de voorwaarden van WhatsApp en kan zijn nummer laten blokkeren.
- **Lezen** (`WaLiveLezer.lees`, zuivere opslag in `WaLive`): `HistoryListener` geeft elke melding aan de haak
  `ModuleHaak.melding` (alleen voor apps uit `wilMelding`), ook als Meldingsgeschiedenis uit staat. WhatsApp plaatst dezelfde melding steeds opnieuw met de
  laatste berichten erin: `WaLive.binnen` voegt alleen toe wat er nog niet staat. Alleen echte berichten (MessagingStyle), geen
  samenvatting, oproep of voortgang, en niet uit een gekloonde WhatsApp of werkprofiel (zelfde pakketnaam, andere gebruiker).
- **Welke chat** (`WaLive.zoek`, `vanBackup`): eerst op adres (met nummer, of zonder: "lid"). Op naam alleen als er maar één chat
  zo heet; bij twee naamgenoten komt er een losse chat bij. `WaChats.recent` geeft ook de namen die in
  de hele backup vaker voorkomen. Voor een antwoord is het strenger (`WaLiveLezer.past`): heeft een van beide een adres, dan telt
  alleen het adres; elk antwoord onthoudt bij welke stand en welk adres het begon (bij een concept: wat het model
  las). Kreeg de chat intussen een ander adres, of zonder adres een nieuw bericht, dan eerst kijken (`wlcPin`, `nieuwerDan`).
  Geeft WhatsApp nooit adressen in meldingen, dan opent een antwoord dus steeds WhatsApp.
- **Grenzen van meldingen**: gedempte, gearchiveerde en op dat moment geopende chats en wat Rene op een ander apparaat typt
  komen (vermoedelijk) niet live binnen. Aanvullen (`WaLive.uitBackup`, haak `chatsLeesbaar`) gebeurt zodra WhatsApp backup de
  Leesbare chats bijwerkt, dus alleen als die automatisch lopen. Nieuwsbrieven, statusberichten en chats met WhatsApp's
  chatvergrendeling slaat `WaChats.recent` over.
- **Analyse** (`WaLiveAi`, taak 4871 in `WaLiveJob`): alleen met het taalmodel op de telefoon, nooit een dienst op internet. Per
  chat samenvatting, wacht iemand op antwoord en waarop, afspraken en taken, een concept. Het model antwoordt in vaste regels;
  `lees` verdraagt rommel en neemt niets over wat het niet herkent. Het hoort de datum van het bericht, niet van nu, dus
  "morgen" klopt ook als hij later leest. De achtergrond wijkt voor een vraag van Rene en voor Slim zoeken
  (`LocalAi.achtergrondJob`). Duurt een chat te lang (`MAX_WACHT`), dan probeert hij die berichten niet nog eens; bij een
  andere fout één keer (`misluk`). Wat al bekend was (wie wacht) blijft staan en het scherm zegt dat het lezen niet lukte.
- **Tekst van anderen is gegevens**: een bericht kan opdrachten aan het model bevatten. Het model krijgt daarom geen acties,
  geen koppelingen en geen geheugen, en wat eruit komt staat er als tekst. Een afspraak of notitie ontstaat pas na een tik.
- **Versturen gebeurt alleen na een tik van Rene op Versturen**, met precies de tekst uit het vak (`waliveAntwoord`). Nooit
  automatisch, ook niet als het model zeker lijkt; wil Rene dat ooit, dan is dat zijn keuze. De antwoordknop komt uit de
  melding die er nu staat (`knopVoor`); past er niet precies één chat bij, dan `null` en opent WhatsApp met de tekst erin.
  Tools weet dan niet of het verstuurd is, dus de chat blijft wachten. Het concept in het vak verandert niet zolang de chat open
  is (`wlcVak`): anders verstuurt Rene iets anders dan hij las. Is het antwoord weg, dan geeft de brug nooit meer een fout.
- **Signalen**: één bron van soort `whatsapp` (haak `ModuleHaak.signalen`), standaard in het dagelijkse overzicht. Een item
  verdwijnt zodra Rene antwoordde of "Antwoord niet nodig" tikte.
  Niet lezen en Wissen halen de items echt weg (`Signalen.wisItems`).
- **Opslag**: per chat een bestand in `files/walive/`, begrensd in chats, berichten en dagen (instelbaar); een open
  taak zonder datum blijft een maand staan. Welke chats Rene niet laat lezen blijft altijd onthouden, ook na Wissen. Gaat alleen mee in de
  versleutelde backup, niet in leesbare Toolgegevens en niet in de Google-backup. In het logboek (`WHATSAPP`) alleen aantallen.
- **Niet in de Play-versie** (`play: false`): Google staat meldingentoegang hiervoor niet zomaar toe.
- **Nog op een telefoon na te gaan**: antwoorden via de melding, wat er bij gedempte chats gebeurt, en of de `shortcutId` van
  een melding het WhatsApp-adres van de chat is (anders vindt `WaLive` de chat op naam), en of de tijden in melding en backup gelijk zijn.
- Tests: `WaLiveTest` (zuiver), `WaLiveMeldingTest` (nagebootste meldingen en antwoordknop), `AiGateTest`, `whatsapp-assistent.test.js`.
