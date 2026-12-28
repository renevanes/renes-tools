# Publiceren naast andere agents
<!-- modules:  | paden: publish.sh bump.sh tools/publicatie-* tests/apk/* keys/* tools/check-publish-source.sh .github/workflows/* -->

## Tegelijk werken met andere agents
**Hoe agents elkaar niet in de weg zitten (de publicatiewachtrij, sinds 26-11-2026).** Je zet je werk zelf op main; het
publiceren (testen, bouwen, ondertekenen) doet GitHub, één tegelijk. Meerdere agents mogen dus vlak na elkaar pushen:
- **Elke push naar main start een run Publiceren** (behalve als alleen `VERSION`, `changelog.json`, `update/` of
  `wijzigingen/` veranderden: dan geen run). Sinds 19-12-2026 (keuze van Rene) draait die geen emulators en niet meer
  alle interfacetests: in de taak publiceren bouwt `publish.sh`, draait alle Java-tests en een vangnet van
  interfacetests (`PUBLICEREN_UI=vangnet` → `run-ui.sh` met `UI_ALLEEN=vangnet`: de app en de skin starten, versie en
  updates werken, zodat een fout vanzelf weer weg te publiceren is), en publiceert. Alles draaide al op je branch
  (Bouwen en testen); de emulators, Play en CodeQL draaien 3x per dag in Volledige controle. ±4 minuten.
- **De taak publiceren gaat één tegelijk**, in de wachtrij van GitHub Actions (`concurrency: publiceren`,
  `queue: max`, tot 100 wachtenden; geen wachtende wordt afgebroken). Daarbinnen bewaakt het publicatieslot (branch
  `publiceren-slot`, `tools/publicatie-slot.sh`) dat er nooit twee tegelijk naar main pushen.
- **Alleen de geteste bron gaat live:** ging main tijdens jouw tests verder, dan publiceert jouw run precies wat getest is
  en komt het nieuwere werk met de run van die push. Een run waarvan het werk al in een nieuwere versie staat, stopt
  zodra hij aan de beurt is ("Al gepubliceerd?"). Zo gaat er geen werk verloren en komt er nooit ongeteste code op een telefoon.
- **Wat jij doet:** main samenvoegen (merge), branch één keer groen, `git push origin HEAD:main`, en daarna nakijken of jouw commit
  in de laatste versie zit (stap 6 van "Werkwijze voor geplande taken"). Wordt de push geweigerd omdat main net verder is:
  opnieuw samenvoegen en pushen. Lokaal `./publish.sh` (alleen met de echte sleutel, zie regel 4) neemt hetzelfde slot.
- **Nakijken of het werkt:** `gh api "repos/renevanes/renes-tools/actions/workflows/publiceren.yml/runs?per_page=20" --jq
  '.workflow_runs[]|[.head_sha[0:7],.status,.conclusion]|@tsv'`; een geannuleerde run met `event` push wijst op een
  probleem in de wachtrij. De regels op main zelf (ruleset "Protect Main") verbieden alleen force-pushen en weghalen.

**Publiceren gaat vanzelf (zoals bij renes-spelletjes):** elke push naar main die de app verandert, wordt door de
GitHub-workflow `Publiceren` (`.github/workflows/publiceren.yml`) getest, gebouwd, ondertekend en gepubliceerd, één
tegelijk. Je hebt de sleutel dus **niet** nodig: zet je werk (met een bestand in `wijzigingen/`) op main en klaar.
**Vaste opdracht van Rene:** publiceer functionele wijzigingen standaard, na geslaagde tests en een onafhankelijke
review; een aparte bevestiging per wijziging is niet nodig. Kijk na het pushen of de run `Publiceren` slaagt (tabblad
Actions, of `gh api repos/renevanes/renes-tools/actions/runs`) en meld Rene de nieuwe versie, of concreet wat misging.
**Altijd zelf publiceren** (vaste opdracht van Rene, 25-11-2026): laat een publicatie nooit voor Rene liggen. Mislukt
Publiceren door iets buiten je wijziging (een emulator die blijft hangen, een download die de bouwmachine weigert) en is
je werk daardoor niet gepubliceerd, start dan zelf de mislukte taken opnieuw
(`gh api -X POST repos/renevanes/renes-tools/actions/runs/<id>/rerun-failed-jobs`) of Publiceren op main
(`gh workflow run publiceren.yml --ref main`), hooguit twee keer per wijziging; ligt het aan je wijziging, los het dan op
en push opnieuw. Alleen `allow_grow` (APK meer dan 10% groter) en `major` (hoofdversie omhoog) blijven voor Rene.

1. **Werk in je eigen branch of git-worktree** (`git worktree add ../rt-codex -b codex/onderwerp origin/main`), nooit
   met twee agents in dezelfde map. Een nieuwe worktree heeft geen `node_modules` (installeer Playwright) en geen
   `keys/release.p12`/`keys/keystore.pass`; die heb je alleen nodig als je lokaal met `./publish.sh` publiceert
   (kopiëren uit de hoofdmap, nooit committen).
2. **Raak niet aan:** `VERSION`, `changelog.json` en `update/` — die maakt alleen `./publish.sh`. `web/index.html` wordt gegenereerd.
3. **Wijzigingsregels:** schrijf per wijziging een eigen bestand `wijzigingen/<onderwerp>.txt` (één regel per wijziging,
   Nederlands, zoals Rene het in "Wat is er nieuw" leest). Of `./bump.sh "regel" …`, dat zo'n bestand maakt.
   Zo botsen agents nooit op het wijzigingslog.
4. **Publiceren:** push naar main (`git push origin HEAD:main`, na `git pull` / merge van de nieuwste main); de workflow
   doet de rest. Een push wordt geweigerd als main intussen verder is: `git pull` (merge, geen rebase) en opnieuw.
   Lokaal mag ook `AGENT=Codex ./publish.sh` als je de echte sleutel hebt (Claude-sessies geven `CLAUDE_SESSION_URL`
   mee) en een `gh` met schrijfrecht op releases (de APK gaat vóór de push in de release `app`; zonder stopt het veilig). De workflow gebruikt hetzelfde script. Het script:
   legt je werk vast, neemt het **publicatieslot** (branch `publiceren-slot` op GitHub; is iemand anders bezig, dan wacht
   het), voegt de nieuwste main samen (merge), bepaalt het versienummer vanaf main (`NATIVE_LEVEL` gaat vanzelf omhoog
   als iets uit `APK_PATHS` veranderde: `app/`, `kern/java`, de meegeleverde pagina's en lijsten, de bibliotheken van
   `tools/*/deps.*`, de scripts die Java maken; van een moduleblad alleen `haak` en `brug`, via `tools/publicatie-modules.py`.
   Zet `build.sh` iets nieuws in de APK, dan faalt `tests/apk/controle.py` tot het in `APK_PATHS` staat of een reden heeft), schrijft het wijzigingslog, bouwt, draait alle tests en pusht "Versie X.Y" naar main.
   Botst je werk met main, dan stopt het: los de merge op, test en publiceer opnieuw.
   Versienummer en versiecode worden bij de publicatie samen met main atomair geregistreerd als tags
   `versie-<nummer>` en `versiecode-<code>`, met leasecontrole op het slot in dezelfde push. Verwijder of overschrijf
   die tags nooit. Bij een botsing haalt het script
   de nieuwste main en registraties op en bepaalt het een nieuw nummer; een verloren of onleesbaar slot stopt de
   publicatie. Testvoorbereiding (`VOORBEREIDEN`) reserveert niets en mag hetzelfde toekomstige nummer tonen.
   **Alleen de geteste bron** (op GitHub, `TESTED_SOURCE_SHA`): ging main tijdens het testen verder met nieuwe bron, dan
   wordt die niet samengevoegd (die is niet getest) en de run ook niet overgeslagen: de versie wordt gebouwd van precies
   de geteste bron, met versienummer en wijzigingslog van main, en `tools/publicatie-samenvoegen.sh` zet hem op main met
   een samenvoegcommit die alleen `VERSION`, `changelog.json`, `update/` en de verwerkte wijzigingsregels verandert
   (niets van main teruggedraaid). De volgende run ziet het nieuwere werk als nieuw; een oudere run die pas later klaar
   is, publiceert niets meer ("al in een nieuwere versie"). Test: `tests/publicatie-geteste-bron.sh`. Zo gaat er geen
   run meer verloren als agents vlak na elkaar pushen, en staat een wijziging meestal binnen ±20 minuten live.
   Op GitHub draait de taak publiceren alleen het vangnet van interfacetests (`PUBLICEREN_UI=vangnet`, zie hierboven).
   `VOORBEREIDEN=… ./publish.sh` (dezelfde merge, versie en wijzigingslog, zonder sleutel of push) en `UI_GETEST` werken
   nog voor wie de interfacetests weer apart wil draaien (tot 19-12-2026 `interfacetests.yml`). `publish.sh` slaat de interfacetests alleen
   over als de vingerafdruk (bron, `VERSION`, `changelog.json`) precies gelijk is. Is alleen de bron gelijk (een andere
   run publiceerde intussen een versie, dus alleen versienummer en wijzigingslog anders: `UI_GETEST_BRON`, het bestand
   `voorbereid.txt.bron`), dan draait hij alleen de tests die die gegevens lezen (`run-ui.sh` met `UI_ALLEEN=versie`: wie
   `CHANGELOG`, `VERSION_NAME`/`VERSION_CODE`, `seenVersion`, Wat is er nieuw, `show(.info.)` e.d. noemt, plus `prestaties`; keuze van
   Rene, 17-12-2026: dat deed eerst 10 minuten alles opnieuw binnen het slot, en bij drukte liep de wachtrij op tot een
   half uur). Leest een nieuwe test versie of wijzigingslog, noem dan een van die namen erin. Anders draait hij alles; de
   Java-tests draait hij altijd; bij precies dezelfde vingerafdruk alleen `WebSigTest` (de echte handtekening; de andere slaagden al bij het voorbereiden, anders is er geen vingerafdruk; `JVM_ALLEEN` in `run-jvm.sh`, keuze van Rene 18-12-2026). `tests/publicatie-voorbereiden.sh` bewaakt dat.
   Een interfacetest die iets van de Java-tests nodig heeft (archieven in `herstel`, `sec`) slaat lokaal over als dat
   ontbreekt, maar faalt in CI (`process.env.CI`): daar draaien de Java-tests altijd eerst.
5. **Kun je zelf niet pushen** (bijv. Codex in de cloud, of weigert je sessie de push naar main; zie stap 10 van
   "Van begin tot gepubliceerd"): open een pull request met je wijziging en een bestand in
   `wijzigingen/`, zonder `VERSION`, `changelog.json` of `update/` (de CI keurt dat af). Na het samenvoegen publiceert
   de workflow het vanzelf. **Kun je wel pushen** (ook Cursor-agents in de cloud), dan is een pull request niet genoeg:
   push het na geslaagde tests en review zelf naar main (vaste opdracht van Rene).
6. **Bijdragen van buitenaf** (pull requests van anderen): de app heeft toegang tot sms, oproepen, contacten en
   locatie en werkt telefoons automatisch bij. Een agent voegt een pull request van iemand anders **nooit zelf**
   samen: alles wat op main komt, staat binnen ±15 minuten op Rene's telefoon. Rene beslist; bekijk zo'n wijziging wel kritisch op verborgen
   verbindingen naar buiten, het doorsturen van gegevens of het verzwakken van de updatecontrole.
7. **Nooit** force-pushen naar main of gepubliceerde geschiedenis herschrijven (`rebase`/`amend` van wat op main staat):
   telefoons en andere agents bouwen erop voort. Samenvoegen gaat met `merge`.
8. Laat vóór het publiceren een onafhankelijke review doen (een tweede agent) en los de bevindingen op. Geef de
   reviewer altijd ook de **beveiligingslijst** uit "Beveiliging" mee.

## De ondertekeningssleutel
Alle versies moeten met **dezelfde** sleutel ondertekend worden, anders kan de telefoon de update niet installeren.
`keys/signing-key.enc` is versleuteld. De wachtwoordzin staat alleen als geheim `SIGNING_PASSPHRASE` in de GitHub-omgeving
`publiceren` (alleen branch main mag erbij; dat zet Rene). De workflow `Publiceren` pakt er de sleutel mee uit, pas
nadat het gereedschap is geïnstalleerd, en haalt hem na afloop weer weg.
- Zet de wachtwoordzin nooit in de repository, in commits, in logs of in andere workflows, en druk hem nooit af.
- Lokaal publiceren kan ook: `PASSPHRASE=… ./keys/unlock.sh` (maakt `keys/release.p12` en `keys/keystore.pass`, in
  `.gitignore`), dan `./publish.sh`. `./publish.sh` controleert de vingerafdruk, dus met een testsleutel publiceer je niet.
- Commit nooit `keys/release.p12` of `keys/keystore.pass`.
- Workflows die door pull requests van buitenaf draaien (`pull_request`), krijgen het geheim niet. Gebruik nooit
  `pull_request_target` met het geheim en zet nergens anders `environment: publiceren`.
- Groeit de APK meer dan 10% of moet de hoofdversie omhoog: start de workflow met de hand (Actions → Publiceren →
  Run workflow) met `allow_grow` of `major`.
