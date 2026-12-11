// Notities: het overzicht (schermcheck 11-12-2026). Op een klein scherm (360×640) staan de eerste notities meteen in beeld:
// geen grote teltegels meer maar één regel, de filters op één regel die opzij schuift, Inspreken in de kop en
// Backup maken in het menu ⋯ (wat je zelden doet). Uitleg ingeklapt onder Hoe werkt dit?.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const [scheme, w, h] of [['light', 360, 640], ['dark', 390, 844]]) {
    const s = scheme + ' ' + w + ': ';
    const pg = await b.newPage({ viewport: { width: w, height: h }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    await pg.evaluate(() => {
      const n = Date.now();
      Android._notes = JSON.stringify([
        { id: 'a1', title: 'Boodschappen', text: '', updated: n, items: [{ id: 'i1', text: 'Melk', done: false }, { id: 'i2', text: 'Brood', done: true }] },
        { id: 'a2', title: '', text: 'Garage bellen', updated: n - 1e5, items: [] },
        { id: 'a3', title: 'Vakantie', text: '', updated: n - 2e5, items: [{ id: 'j1', text: 'Paspoort', done: false }, { id: 'j2', text: 'Opladers', done: false }] }]);
      notes = null; show('notes');
    });
    await pg.waitForTimeout(250);
    ok((await pg.textContent('#notes-tel')) === '1 notitie · 2 lijsten · 3 open items', s + 'één regel met de aantallen: ' + await pg.textContent('#notes-tel'));
    const r = await pg.evaluate(() => $('#notes-list .nrow').getBoundingClientRect().bottom);
    ok(r <= h, s + 'de eerste notitie staat zonder scrollen in beeld (' + Math.round(r) + ' van ' + h + ')');
    const f = await pg.evaluate(() => { const k = [...document.querySelectorAll('.notes-scopes button')].map(x => x.getBoundingClientRect()); return { rij: k.every(x => Math.abs(x.top - k[0].top) < 1), hoog: k.every(x => x.height >= 44), breed: document.documentElement.scrollWidth <= innerWidth }; });
    ok(f.rij && f.hoog && f.breed, s + 'filters op één regel, 44 px hoog, zonder dat de pagina opzij schuift ' + JSON.stringify(f));
    // Kop: Inspreken en het menu ⋯ met Backup maken; geen losse knoppen meer onderaan
    ok(await pg.isVisible('#notes-voice') && await pg.isVisible('#notes-menu'), s + 'Inspreken en ⋯ in de kop');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#s-notes .hdr .icon-btn')].filter(x => x.offsetParent).every(x => { const q = x.getBoundingClientRect(); return q.width >= 44 && q.height >= 44; })), s + 'kopknoppen minstens 44 px');
    await pg.click('#notes-voice'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !!document.querySelector('#voice.on')), s + 'Inspreken opent het inspreekvenster');
    await pg.keyboard.press('Escape'); await pg.evaluate(() => { try { voiceClose && voiceClose(); } catch (e) { } }); await pg.waitForTimeout(150);
    await pg.evaluate(() => { if (current !== 'notes') show('notes'); });
    await pg.click('#notes-menu'); await pg.waitForTimeout(150);
    const sheet = await pg.evaluate(() => { const el = document.querySelector('#sheet'); return el ? el.textContent : ''; });
    ok(/Backup maken/.test(sheet) && /1 notitie/.test(sheet), s + 'menu ⋯: Backup maken, met de aantallen');
    await pg.evaluate(() => closeSheet());
    ok(await pg.locator('#s-notes details.help summary').count() === 1 && !(await pg.evaluate(() => $('#s-notes details.help').open)), s + 'uitleg ingeklapt onder Hoe werkt dit?');
    await pg.screenshot({ path: __dirname + '/shots/notities-overzicht-' + scheme + '.png' });
    await pg.close();
  }
  // Als losse app: het menu ⋯ houdt Backup maken (soloSrcOk leest de broncode van de keuze)
  {
    const ctx = await b.newContext({ viewport: { width: 390, height: 844 } });
    await ctx.addInitScript(() => { window.__testSolo = 'notes'; });
    const pg = await ctx.newPage();
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    const solo = await pg.evaluate(() => typeof SOLO !== 'undefined' && SOLO);
    await pg.evaluate(() => { if (current !== 'notes') show('notes'); });
    await pg.click('#notes-menu'); await pg.waitForTimeout(150);
    ok(solo === 'notes' && /Backup maken/.test(await pg.evaluate(() => $('#sheet').classList.contains('on') ? $('#sheet-acts').textContent : '')), 'losse app (' + solo + '): menu ⋯ toont Backup maken');
    await ctx.close();
  }
  console.log('errors', errs);
  await b.close();
  if (errs.length) process.exit(1);
})();
