# Tests op een nagebootste telefoon

`./tests/run-android.sh` draait `tests/android/**/*Test.java` op de computer met [Robolectric](https://robolectric.org): de
echte Android-code (Android 16) op een gewone Java, dus zonder emulator. Bedoeld voor code met een `Context`: bestanden,
instellingen, versleutelen, backup en terugzetten. Logica zonder Android hoort in `tests/jvm/`, een scherm in `tests/ui/`,
en wat een echt toestel nodig heeft (meldingen, geluid, WebView, sleutelchip) in `tests/telefoon/`.

## Een test schrijven
- Breid `Toestel` uit: elke test begint met een lege telefoon (`c` is de Context) met backup-map, sleutelopslag en klok.
  `nieuweTelefoon()` geeft een lege tweede telefoon met dezelfde backup-map; `vrij(mb)` zet de vrije ruimte.
- `BackupProef` vult een telefoon met gegevens van alle soorten, maakt een backup en vergelijkt (`stand()`). Een nieuwe tool
  met een eigen bestand of eigen instellingen gaat vanzelf mee; een nieuwe soort (geheim, eigen onderdeel) zet je erbij.
- `ProefMappen.storing` laat een actie in de backup-map mislukken (schrijven, lezen, hernoemen).
- Elke testklasse draait in een eigen JVM; de naam eindigt op `Test`. Alleen verzonnen gegevens.

## Wat is nagebootst
- `ProefSleutels`: de Android-sleutelopslag, in het geheugen (alleen AES-GCM). Slot, vingerafdruk en de chip niet.
- `ProefMappen`: de mappen-app, op een tijdelijke map. Grillen van echte mappen-apps (OneDrive) alleen via `storing`.
- `androidx/test/…`: lege stand-ins voor `androidx.test:monitor`, die Robolectric aanroept. Die staat alleen bij Google
  Maven en dat is niet overal bereikbaar.

## Bijwerken
`tests/android/deps.py` legt elk bestand vast op versie en SHA-256 (±400 MB, in `$TOOLS/robolectric`; op GitHub uit de
cache). Nieuwe Robolectric: neem de versies uit zijn `pom.xml` over, met de `android-all-instrumented` die `DefaultSdkProvider`
noemt, bereken de SHA-256 en vergelijk die met een tweede bron. Niets hiervan komt in de app.
