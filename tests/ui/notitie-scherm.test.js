// Notities: het scherm van één lijst of notitie (schermcheck 18-12-2026). Op een klein scherm (360×640) staan de items en
// het invoerveld voor een nieuw item meteen in beeld: een compacte kop zonder de regel "Losse lijst", lagere tabbladen,
// geen dubbele knop Lijstopties (het tabblad Extra staat er al), en alles minstens 44 px (ook Op het startscherm van
// Tools, nu een schakelaar). Licht en donker, Nederlands en Engels.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const [scheme, w, h, en] of [['light', 360, 640, false], ['dark', 360, 640, true], ['light', 390, 844, false]]) {
    const s = scheme + ' ' + w + (en ? ' (Engels)' : '') + ': ';
    const pg = await b.newPage({ viewport: { width: w, height: h }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    if (en) { await pg.evaluate(() => show('setregio')); await pg.selectOption('#rg-lang', 'en'); await pg.waitForTimeout(200); }
    await pg.evaluate(() => {
      const n = Date.now();
      Android._notes = JSON.stringify([
        { id: 'a1', title: 'Boodschappen', text: '', updated: n, items: [{ id: 'i1', text: 'Melk', done: false }, { id: 'i2', text: 'Brood', done: true }, { id: 'i3', text: 'Kaas', done: false }] },
        { id: 'a2', title: 'Onder', text: '', updated: n - 1e5, parentNoteId: 'a1', items: [{ id: 'j1', text: 'Thee', done: false }] }]);
      notes = null; show('notes'); openNote('a1');
    });
    await pg.waitForTimeout(300);
    const r = await pg.evaluate(() => ({ add: $('#note-add').getBoundingClientRect().bottom, item: $('#note-open li').getBoundingClientRect().bottom }));
    ok(r.add <= h && r.item <= h, s + 'items en Nieuw item staan zonder scrollen in beeld (' + Math.round(r.add) + ' van ' + h + ')');
    ok(await pg.evaluate(() => $('#note-list-location').hidden), s + 'een losse lijst heeft geen regel "Losse lijst"');
    ok(!(await pg.evaluate(() => [...document.querySelectorAll('#s-note button')].some(x => x.offsetParent && /Lijstopties|List options/.test(x.textContent)))), s + 'geen dubbele knop Lijstopties');
    const klein = await pg.evaluate(() => [...document.querySelectorAll('#s-note .hdr .icon-btn, #s-note [role=tab], #note-title, #note-add, .additem button')]
      .filter(x => x.offsetParent).map(x => [x.id || x.textContent.trim(), x.getBoundingClientRect()]).filter(([, q]) => q.height < 44 || q.width < 44).map(([n, q]) => n + ' ' + Math.round(q.width) + '×' + Math.round(q.height)));
    ok(!klein.length, s + 'kop, tabbladen, titel en invoer minstens 44 px (' + klein.join(', ') + ')');
    ok(await pg.evaluate(() => document.documentElement.scrollWidth <= innerWidth), s + 'de pagina schuift niet opzij');
    // Snelkoppeling: een schakelaar van 44 px hoog
    await pg.click('#note-tab-extra'); await pg.click('#note-extra-pins summary'); await pg.waitForTimeout(100);
    const pin = await pg.evaluate(() => { const i = $('#note-pin-app'), l = i.closest('label'); return { rol: i.getAttribute('role'), hoog: l.getBoundingClientRect().height, hr: $('#note-rem').getBoundingClientRect().height }; });
    ok(pin.rol === 'switch' && pin.hoog >= 44 && pin.hr >= 44, s + 'Op het startscherm van Tools is een schakelaar en de datum van een herinnering minstens 44 px ' + JSON.stringify(pin));
    await pg.click('#note-pin-app'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => $('#note-pin-app').checked && notePins('app').includes('a1')), s + 'schakelaar zet de lijst op het startscherm');
    ok(/Vastgezet|Pinned/.test(await pg.textContent('#note-pin-summary')), s + 'stand in de kop van de groep: ' + await pg.textContent('#note-pin-summary'));
    await pg.click('#note-pin-app'); await pg.waitForTimeout(100);
    // Een sublijst toont wel waar hij onder hangt (een knop terug naar de bovenliggende lijst)
    await pg.evaluate(() => openNote('a2')); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => !$('#note-list-location').hidden && !!$('#note-list-location button')), s + 'een sublijst toont de bovenliggende lijst');
    if (w === 360 && !en) await pg.screenshot({ path: __dirname + '/shots/notitie-scherm-' + scheme + '.png' });
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
})().catch(e => { console.error(e); process.exitCode = 1; });
