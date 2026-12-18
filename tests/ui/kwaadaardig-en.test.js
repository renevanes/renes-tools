// Vangnet a (AGENTS.md, "Beveiliging"): kwaadaardige tekst van buiten op elk scherm van de app, in het Engels.
// Het init-script uit tests/ui/_kwaadaardig.js omwikkelt de testbrug: overal komt tekst met HTML en script terug, en
// adressen als javascript: of met een uitbraak uit het attribuut. Faalt als er iets uitgevoerd wordt, als die HTML als element in de pagina komt, of als een
// element een javascript:-adres krijgt. Per scherm worden ook de eerste rijen aangetikt (items, detailschermen); Kluis,
// Bankzaken en Stamgegevens staan open met gegevens. Dit bestand doet de helft van de schermen (1/2), kwaadaardig-en-2.test.js de
// andere helft (tegelijk: samen alle schermen). Nederlands: kwaadaardig-nl.test.js; de skin: kwaadaardig-skin.test.js.
require('./_kwaadaardig').kwaadTest('en', '1/2');
