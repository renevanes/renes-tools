// Documentpagina's vergroten met één vaste set (docZoom, kern/web/script/beeldzoom.js; wens van Rene 17-12-2026): de PDF-bewerker,
// het voorbeeld van Formulieren, Vergelijken en Bonnetjes. Knoppen − / 1× / +, dubbeltikken, schuiven als hij vergroot is,
// en in de bewerker sleept één vinger op een toevoeging nog steeds de toevoeging.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const path = require('path');
(async () => {
  const b = await chromium.launch(), errors = [];
  for (const colorScheme of ['light', 'dark']) {
    const p = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme }); p.on('pageerror', e => errors.push(e.message));
    await p.goto('file://' + path.join(__dirname, 'ui/index.html')); await p.evaluate(() => store.set('pdfKluisVanzelf', false));
    const breed = sel => p.$eval(sel, e => e.getBoundingClientRect().width);

    // PDF-bewerker
    await p.evaluate(() => openTool('pdf')); await p.click('#pdf-t-edit'); await p.click('#pdf-edit-pick');
    if (await p.isVisible('#sheet.on')) await p.click('#sheet-acts >> text=Bestand op de telefoon');
    await p.waitForFunction(() => pdfEd.revision && !pdfEd.loading && pdfEd.meta[0]);
    assert.equal(await p.isVisible('#pdf-edit-zoom-plus'), true, 'zoombalk onder de pagina');
    assert.equal(await p.isDisabled('#pdf-edit-zoom-min'), true, 'op 1× kan het niet kleiner');
    const w1 = await breed('#pdf-edit-paper');
    await p.click('#pdf-edit-zoom-plus');
    assert.equal(await p.evaluate(() => pdfEd.bz.zoom), 1.5);
    assert.ok(Math.abs(await breed('#pdf-edit-paper') - w1 * 1.5) < 3, 'de pagina wordt 1,5 keer zo breed');
    assert.equal(await p.textContent('#pdf-edit-zoom-n'), '1,5×');
    assert.equal(await p.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false, 'het scherm zelf schuift niet zijwaarts');
    // Een toevoeging slepen werkt vergroot nog steeds (één vinger op de toevoeging)
    await p.fill('#pdf-edit-text', 'Akkoord'); await p.click('#pdf-edit-add-text');
    await p.click('#pdf-edit-zoom-n'); // terug naar 1× zodat de toevoeging in beeld staat
    await p.click('#pdf-edit-zoom-plus'); await p.$eval('#pdf-edit-zoom-kader', e => { e.scrollLeft = 0; e.scrollTop = 0; });
    await p.$eval('#pdf-edit-zoom-kader', e => e.scrollIntoView({ block: 'center' }));
    const x0 = await p.evaluate(() => pdfEd.items[0].x);
    const box = await p.locator('#pdf-edit-layer').boundingBox(), o = await p.evaluate(() => pdfEd.items[0]);
    const kader = await p.locator('#pdf-edit-zoom-kader').boundingBox();
    const sx = Math.max(kader.x + 4, box.x + (o.x + 0.02) * box.width), sy = Math.max(kader.y + 4, box.y + (o.y + o.h / 2) * box.height);
    await p.mouse.move(sx, sy); await p.mouse.down(); await p.mouse.move(sx + 30, sy, { steps: 4 }); await p.mouse.up();
    assert.ok(await p.evaluate(x => pdfEd.items[0].x > x, x0), 'de toevoeging is versleept');
    // Naast een toevoeging schuift één vinger de vergrote pagina
    await p.evaluate(() => { pdfEd.items[0].y = .9; pdfEditDraw(); });
    const voor = await p.$eval('#pdf-edit-zoom-kader', e => e.scrollLeft);
    const bx = kader.x + kader.width - 20, by = kader.y + 30;
    await p.mouse.move(bx, by); await p.mouse.down(); await p.mouse.move(bx - 60, by, { steps: 4 }); await p.mouse.up();
    assert.ok(await p.$eval('#pdf-edit-zoom-kader', e => e.scrollLeft) > voor, 'de vergrote pagina schuift mee');
    // Dubbeltikken: terug naar 1× (en nog eens: inzoomen)
    await p.dblclick('#pdf-edit-zoom-kader', { position: { x: 60, y: 200 } });
    assert.equal(await p.evaluate(() => pdfEd.bz.zoom), 1, 'dubbeltik zoomt uit');
    await p.dblclick('#pdf-edit-zoom-kader', { position: { x: 60, y: 200 } });
    assert.equal(await p.evaluate(() => pdfEd.bz.zoom), 2.5, 'dubbeltik zoomt in');
    // Een andere pagina houdt de vergroting
    await p.click('#pdf-edit-next'); await p.waitForFunction(() => pdfEd.page === 1 && !pdfEd.loading);
    assert.equal(await p.evaluate(() => pdfEd.bz.zoom), 2.5, 'volgende pagina: zelfde vergroting');
    for (const sel of ['#pdf-edit-zoom-min', '#pdf-edit-zoom-n', '#pdf-edit-zoom-plus']) assert.ok((await p.$eval(sel, e => e.getBoundingClientRect().height)) >= 44, sel + ': raakvlak 44 px');
    await p.screenshot({ path: __dirname + '/shots/document-zoom-pdf-' + colorScheme + '.png' });

    // Vergelijken: de pagina in beeld vergroten
    await p.evaluate(() => { openTool('pdf'); }); await p.click('#pdf-t-cmp');
    await p.click('#cmp-a'); await p.locator('#sheet-acts').getByRole('button', { name: 'Bestand op de telefoon', exact: true }).click(); await p.waitForFunction(() => cmp.a);
    await p.click('#cmp-b'); await p.locator('#sheet-acts').getByRole('button', { name: 'Bestand op de telefoon', exact: true }).click(); await p.waitForFunction(() => cmp.b);
    assert.equal(await p.isVisible('#cmp-zoom-plus'), false, 'zonder pagina geen zoombalk');
    await p.click('#cmp-tab-beeld'); await p.click('#cmp-beeld-start'); await p.waitForFunction(() => cmp.paginas && $('#cmp-img').getAttribute('src') && !$('#cmp-img').hidden);
    assert.equal(await p.isVisible('#cmp-zoom-plus'), true);
    const c1 = await breed('#cmp-img'); await p.click('#cmp-zoom-plus'); await p.click('#cmp-zoom-plus');
    assert.ok(Math.abs(await breed('#cmp-img') - c1 * 2.25) < 3, 'Vergelijken: 2,25 keer');

    // Formulieren: het voorbeeld van de ingevulde PDF
    await p.evaluate(() => openTool('pdf')); await p.getByRole('button', { name: 'Formulieren invullen', exact: true }).click();
    await p.evaluate(() => { fm.view = 'stap'; fm.step = 99; fmRender(); });
    await p.waitForFunction(() => !$('#pff-papier').hidden && $('#pff-voorbeeld').complete);
    assert.equal(await p.isVisible('#pff-zoom-plus'), true, 'Formulieren: zoombalk bij het voorbeeld');
    const f1 = await breed('#pff-papier'); await p.click('#pff-zoom-plus');
    assert.ok(Math.abs(await breed('#pff-papier') - f1 * 1.5) < 3, 'Formulieren: 1,5 keer');
    await p.close();
  }
  await b.close();
  console.log('errors', errors);
  if (errors.length) process.exit(1);
})().catch(e => { console.error(e); process.exit(1); });
