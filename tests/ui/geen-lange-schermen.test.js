// Geen lange pagina's (wens van Rene, 18-12-2026, voor alles, ook nieuwe tools: "geen lange pagina's of lange lijsten
// die scrollen vereisen"). Deze bewaker loopt elk scherm langs met de gegevens van de testbrug en faalt als een scherm
// hoger wordt dan anderhalve schermhoogte (390×844), en op "Meer tonen" in de code: een lijst met gegevens krijgt
// pagina's (uiPagDeel/uiPagTot in kern/web/script/patronen.js), een lang scherm tabbladen (data-kaarttabs) of eigen schermen.
// Een uitzondering staat in UIT met de hoogte van nu en de reden; die mag niet groeien (alleen omlaag bijstellen).
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const errors = [];
const ok = (c, what) => { if (c) console.log('✓ ' + what); else { console.log('✗ ' + what); errors.push(what); } };
const HOOG = 844, GRENS = Math.round(HOOG * 1.5), SPEL = 60; // speling voor lettertypen en een andere machine
const UIT = {
  nieuws: [1540, 'een pagina artikelen met afbeeldingen (Rijen per pagina kiest Rene zelf)'],
  setslot: [1520, 'één groep tools tegelijk open; de uitleg over wat zichtbaar blijft hoort bij een veilige keuze'],
  facstuk: [1450, 'het formulier met de factuurgegevens'],
  homeedit: [1410, 'favorieten met de groepen ingeklapt'],
  ai: [1400, 'een gesprek; zonder taalmodel de modellen om uit te kiezen'],
  veilig: [1300, 'de stand en de bevindingen van de scan, in twee tabbladen'],
};
(async () => {
  // 1. Geen "Meer tonen" meer: pagina's in plaats daarvan
  const src = path.join(__dirname, '..', '..', 'web', 'src');
  const wd = require('../../tools/webdelen');
  const bestanden = [...wd.scripts(false).map(f => path.join(wd.ROOT, f)),
    ...fs.readdirSync(path.join(src, 'schermen')).map(f => path.join(src, 'schermen', f))];
  const meer = [];
  for (const f of bestanden) fs.readFileSync(f, 'utf8').split('\n').forEach((r, i) => {
    if (/Meer tonen/.test(r) && !/^\s*(\/\/|\/\*|\*)/.test(r)) meer.push(path.basename(f) + ':' + (i + 1));
  });
  ok(!meer.length, 'geen "Meer tonen" in de interface (gebruik pagina\'s: uiPagDeel) ' + meer.join(' '));
  // Ook niet in de vensters van Java (de wachtwoordmanager e.d.): daar LijstPagina
  const meerJava = [];
  for (const java of [path.join(__dirname, '..', '..', 'app', 'src', 'nl', 'rene', 'tools'), path.join(__dirname, '..', '..', 'kern', 'java', 'nl', 'rene', 'kern')])
  for (const f of fs.readdirSync(java).filter(f => f.endsWith('.java'))) fs.readFileSync(path.join(java, f), 'utf8').split('\n').forEach((r, i) => {
    if (/"(Meer tonen|Show more)/.test(r) && !/^\s*(\/\/|\/\*|\*)/.test(r)) meerJava.push(f + ':' + (i + 1));
  });
  ok(!meerJava.length, 'geen "Meer tonen" in Java (gebruik LijstPagina) ' + meerJava.join(' '));

  const b = await chromium.launch();
  const pg = await b.newPage({ viewport: { width: 390, height: HOOG } });
  pg.on('pageerror', e => errors.push(e.message));
  await pg.goto('file://' + path.join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(500);

  // 2. Pagina's: nooit meer rijen dan de gekozen paginagrootte, met de balk eronder
  const p = await pg.evaluate(() => {
    const l = Array.from({ length: 140 }, (_, i) => i), d = uiPagDeel('_proef', l);
    uiPag._proef = 99; const e = uiPagDeel('_proef', l);
    store.set('lijstPagina', 10); const k = uiPagDeel('_proef2', l); store.set('lijstPagina', 15);
    return [d.rijen.length, /ui-pg/.test(d.html), e.rijen.length, e.van, k.rijen.length, uiPagDeel('_proef3', [1, 2]).html];
  });
  ok(p[0] === 15 && p[1], 'een lijst toont 15 rijen per pagina met paginanummers');
  ok(p[2] === 5 && p[3] === 135, 'een pagina voorbij het einde wordt de laatste');
  ok(p[4] === 10, 'Rijen per pagina (Instellingen → Weergave) telt');
  ok(p[5] === '', 'een korte lijst krijgt geen paginabalk');

  // 3. Elk scherm hooguit anderhalve schermhoogte
  const ids = await pg.evaluate(() => [...document.querySelectorAll('section.screen')].map(s => s.id.slice(2)));
  const te = [], gemeten = {};
  for (const id of ids) {
    const h = await pg.evaluate(async n => {
      try { show(n); } catch (e) { return 0; }
      await new Promise(r => setTimeout(r, 120));
      const s = document.getElementById('s-' + n); if (!s || current !== n) return 0;
      return Math.max(document.documentElement.scrollHeight, s.scrollHeight);
    }, id);
    gemeten[id] = h;
    const max = UIT[id] ? UIT[id][0] : GRENS;
    if (h > max + SPEL) te.push(id + ' ' + h + 'px (mag ' + max + ')');
  }
  ok(!te.length, 'geen scherm langer dan ' + GRENS + 'px: ' + (te.join(', ') || 'alles past') +
    (te.length ? ' (deel op in tabbladen of eigen schermen, lijsten in pagina\'s; zie "Geen lange pagina\'s" in AGENTS.md)' : ''));
  for (const [id, [max]] of Object.entries(UIT)) if (gemeten[id] && gemeten[id] + 150 < max) console.log('  (uitzondering ' + id + ' kan omlaag naar ' + Math.max(GRENS, gemeten[id]) + ')');
  ok(Object.keys(UIT).every(id => ids.includes(id)), 'elke uitzondering bestaat nog');
  await b.close();
  console.log('errors', JSON.stringify(errors));
  process.exit(errors.length ? 1 : 0);
})();
