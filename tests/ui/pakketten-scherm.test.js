// Pakketten: de schermen zelf (schermcheck 25-12-2026). Op de lijst staan de pakketten meteen bovenaan: de uitleg over
// wat de telefoon verlaat staat nu in Pakket toevoegen, zichtbaar op het moment dat je een pakket gaat volgen. Op één
// pakket staat het verloop meteen in beeld: Nu nakijken (Tools kijkt vanzelf) zit in het menu ⋯, en het wachten blijft
// zichtbaar. Alles minstens 44 px, licht en donker, Nederlands en Engels, 360×640 en 390×844.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const [scheme, w, h, en] of [['light', 360, 640, false], ['dark', 360, 640, true], ['light', 390, 844, false], ['dark', 390, 844, false]]) {
    const s = scheme + ' ' + w + (en ? ' (Engels)' : '') + ': ';
    const pg = await b.newPage({ viewport: { width: w, height: h }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    if (en) { await pg.evaluate(() => rgSave({ lang: 'en' })); await pg.waitForTimeout(150); }
    await pg.evaluate(() => show('pakketten')); await pg.waitForTimeout(200);
    // De lijst: geen uitleg boven de pakketten; beide pakketten en Hoe werkt dit? passen in beeld
    const l = await pg.evaluate(() => ({
      hintBoven: [...document.querySelectorAll('#s-pakketten main > .hint')].filter(x => x.offsetParent).length,
      items: [...document.querySelectorAll('#pa-lijst .pa-item')].map(x => x.getBoundingClientRect().bottom),
      knop: $('#pa-toevoeg').getBoundingClientRect().top,
      priv: $('#pa-priv').closest('#pa-nieuw') !== null }));
    ok(!l.hintBoven, s + 'geen uitleg boven de lijst');
    ok(l.items.length === 2 && l.items.every(y => y <= h), s + 'de pakketten staan zonder scrollen in beeld (' + l.items.map(Math.round) + ' van ' + h + ')');
    ok(l.knop < 200, s + 'Pakket toevoegen staat bovenaan (' + Math.round(l.knop) + ')');
    ok(l.priv, s + 'wat de telefoon verlaat staat bij Pakket toevoegen');
    await pg.click('#pa-toevoeg'); await pg.waitForTimeout(100);
    const priv = await pg.evaluate(() => { const p = $('#pa-priv'), v = $('#pa-volg'); return { zien: !!p.offsetParent && p.textContent.length > 40, voor: p.getBoundingClientRect().bottom <= v.getBoundingClientRect().top }; });
    ok(priv.zien && priv.voor, s + 'bij toevoegen: de uitleg staat zichtbaar vóór Volgen');
    ok(en ? /tracking code/.test(await pg.textContent('#pa-priv')) : /volgcode/.test(await pg.textContent('#pa-priv')), s + 'uitleg in de goede taal');
    await pg.evaluate(() => paNieuwDicht());
    // Eén pakket: geen grote knop Nu nakijken, het verloop staat in beeld
    await pg.evaluate(() => paOpen('p1')); await pg.waitForTimeout(200);
    const d = await pg.evaluate(() => ({ grote: [...document.querySelectorAll('#s-pakket main button.big')].filter(x => x.offsetParent).map(x => x.id),
      lijn: $('#pak-lijn li').getBoundingClientRect().bottom, titel: (() => { const e = $('#pak-h1'); return e.scrollWidth <= e.clientWidth + 1; })() }));
    ok(d.grote.join() === 'pak-web', s + 'één grote knop: Bekijk bij de vervoerder (' + d.grote + ')');
    ok(d.lijn <= h, s + 'het verloop staat zonder scrollen in beeld (' + Math.round(d.lijn) + ')');
    ok(d.titel, s + 'de naam in de kop past');
    // Nu nakijken in het menu, en het wachten is zichtbaar
    await pg.click('#pak-menu'); await pg.waitForTimeout(150);
    const knop = pg.locator('#sheet .sheet-box button', { hasText: en ? 'Check now' : 'Nu nakijken' });
    ok(await knop.count() === 1, s + 'Nu nakijken staat in het menu ⋯');
    await pg.evaluate(() => { Android._pa.traag = 400; }); await knop.click(); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !$('#pak-bezig').hidden && $('#pak-bezig').classList.contains('wacht') && /nakijken|Checking/.test($('#pak-bezig').textContent)), s + 'tijdens nakijken een zichtbare wachtregel');
    ok(await pg.evaluate(() => Android._pa.calls.some(c => c[0] === 'bijwerken' && c[1] === 'p1')), s + 'nakijken gaat naar Java voor dit pakket');
    await pg.waitForTimeout(600);
    ok(await pg.evaluate(() => $('#pak-bezig').hidden), s + 'daarna is de wachtregel weg');
    // Aanraakdoelen en niet opzij schuiven
    for (const sc of ['pakket', 'pakketten']) {
      await pg.evaluate(n => show(n), sc); await pg.waitForTimeout(150);
      const klein = await pg.evaluate(n => [...document.querySelectorAll('#s-' + n + ' button, #s-' + n + ' select, #s-' + n + ' input, #s-' + n + ' summary')]
        .filter(x => x.offsetParent).map(x => [x.id || x.className || x.textContent.trim(), x.getBoundingClientRect()]).filter(([, q]) => q.height < 44 || q.width < 44).map(([k, q]) => k + ' ' + Math.round(q.width) + '×' + Math.round(q.height)), sc);
      ok(!klein.length, s + sc + ': alles minstens 44 px (' + klein.join(', ') + ')');
      ok(await pg.evaluate(() => document.documentElement.scrollWidth <= innerWidth), s + sc + ': schuift niet opzij');
    }
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
})().catch(e => { console.error(e); process.exitCode = 1; });
