const { chromium } = require('playwright');
const assert = require('node:assert/strict');
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const errs = []; pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    await pg.evaluate(() => { Android._wa.info.dest = true; }); await pg.click('#tile-backup'); await pg.waitForTimeout(200);
    await pg.click('#bk-row-set'); await pg.waitForTimeout(200);
    console.log('enc state', await pg.textContent('#bk-enc-state'), '| rotate', await pg.isChecked('#bk-rotate'));
    // wachtwoord: te kort, ongelijk, goed
    await pg.evaluate(() => uiTab('#bk-tabs', 'enc')); 
    await pg.click('#bk-enc-btn'); await pg.waitForTimeout(100);
    console.log('input type', await pg.getAttribute('#modal-input', 'type'));
    assert.equal(await pg.getAttribute('#modal-input', 'type'), 'password');
    await pg.fill('#modal-input', 'kort'); await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    console.log('toast', await pg.textContent('#toast'));
    assert.equal(await pg.evaluate(() => Android._sec.on), false, 'Te kort wachtwoord activeert versleuteling niet');
    await pg.click('#bk-enc-btn'); await pg.waitForTimeout(100);
    await pg.fill('#modal-input', 'goedwachtwoord'); await pg.click('#modal-ok'); await pg.waitForTimeout(200);
    console.log('second', await pg.textContent('#modal-title'), await pg.getAttribute('#modal-input', 'type'));
    await pg.fill('#modal-input', 'anders123'); await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    console.log('toast', await pg.textContent('#toast'));
    assert.equal(await pg.evaluate(() => Android._sec.on), false, 'Verschillende wachtwoorden worden geweigerd');
    await pg.click('#bk-enc-btn'); await pg.waitForTimeout(100);
    await pg.fill('#modal-input', 'goedwachtwoord'); await pg.click('#modal-ok'); await pg.waitForTimeout(200);
    await pg.fill('#modal-input', 'goedwachtwoord'); await pg.click('#modal-ok'); await pg.waitForTimeout(400);
    console.log('toast', await pg.textContent('#toast'), '| state', await pg.textContent('#bk-enc-state'), '| btn', await pg.textContent('#bk-enc-btn'), '| off visible', await pg.isVisible('#bk-enc-off'));
    assert.equal(await pg.evaluate(() => Android._sec.on), true);
    assert.equal(await pg.isVisible('#bk-enc-off'), true);
    // Oude backups opruimen: standaard aan, de laatste 7; instelbaar
    await pg.evaluate(() => uiTab('#bk-tabs', 'op')); 
    assert.equal(await pg.isChecked('#bk-rotate'), true, 'opruimen staat standaard aan');
    assert.equal(await pg.inputValue('#bk-keep'), '7', 'standaard de laatste 7');
    assert.match(await pg.textContent('#bk-keep-txt'), /laatste 7 volledige backups/);
    await pg.selectOption('#bk-keep', '14'); await pg.waitForTimeout(50);
    assert.equal(await pg.evaluate(() => Android._sec.keep), 14, 'keuze gaat naar Java');
    assert.match(await pg.textContent('#bk-keep-txt'), /laatste 14 volledige backups/);
    await pg.selectOption('#bk-keep', '0'); await pg.waitForTimeout(50);
    assert.match(await pg.textContent('#bk-keep-txt'), /nieuwste per maand/);
    await pg.click('#bk-rotate'); await pg.waitForTimeout(50);
    assert.equal(await pg.evaluate(() => Android._sec.rotate), false, 'uit te zetten');
    assert.match(await pg.textContent('#bk-keep-txt'), /^Uit/);
    await pg.click('#bk-rotate'); await pg.selectOption('#bk-keep', '7'); console.log('rotate on', await pg.evaluate(() => Android._sec.rotate));
    // backup met archief en opruimen
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    await pg.click('#bk-run'); await pg.waitForTimeout(1600);
    console.log('last', await pg.$$eval('#bk-parts-res .bkres', x => x.slice(-2).map(e => e.innerText.replace(/\n/g, ' '))));
    // opruimen
    await pg.click('#bk-row-set'); await pg.waitForTimeout(150); await pg.evaluate(() => uiTab('#bk-tabs', 'op')); 
    await pg.click('button:has-text("Nu opruimen")'); await pg.waitForTimeout(300);
    console.log('rotate dialog', await pg.textContent('#modal-title'), '|', await pg.textContent('#modal-text'));
    assert.match(await pg.textContent('#modal-text'), /laatste 7 volledige backups/, 'de vraag noemt wat er blijft');
    await pg.click('#modal-ok'); await pg.waitForTimeout(250);
    console.log('toast', await pg.textContent('#toast'), 'deleted', await pg.evaluate(() => Android._sec.rotated));
    // ruimte
    await pg.evaluate(() => uiTab('#bk-tabs', 'alg')); 
    await pg.click('#bk-space-btn'); await pg.waitForTimeout(400);
    console.log('space', await pg.$$eval('#bk-space .spc', x => x.map(e => e.innerText.replace(/\n/g, ' '))));
    // archief openen: vraagt wachtwoord, fout, goed
    await pg.evaluate(() => show('bkrestore')); await pg.waitForTimeout(150);
    await pg.click('#bk-arc-btn'); await pg.waitForTimeout(400);
    console.log('pw ask', await pg.textContent('#modal-title'), await pg.getAttribute('#modal-input', 'type'));
    await pg.fill('#modal-input', 'fout'); await pg.click('#modal-ok'); await pg.waitForTimeout(300);
    console.log('toast', await pg.textContent('#toast')); await pg.waitForTimeout(500);
    console.log('asks again', await pg.textContent('#modal-title'));
    assert.equal(await pg.isVisible('#modal'), true, 'Verkeerd archiefwachtwoord opent geen inhoud');
    assert.equal(await pg.isVisible('#sheet'), false);
    await pg.fill('#modal-input', 'goedwachtwoord'); await pg.click('#modal-ok'); await pg.waitForTimeout(400);
    console.log('sheet', await pg.textContent('#sheet-title'), '|', await pg.textContent('#sheet-sub'), await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent)));
    assert.equal(await pg.isVisible('#sheet'), true);
    assert.ok(await pg.locator('#sheet-acts button').count() > 0);
    await pg.screenshot({ path: __dirname + '/shots/sec-sheet-' + scheme + '.png' });
    await pg.click('#sheet-acts button:has-text("Contacten terugzetten")'); await pg.waitForTimeout(300);
    console.log('restore', await pg.evaluate(() => Android._arcRestore), '|', await pg.textContent('#modal-title'));
    await pg.click('#modal-cancel'); await pg.waitForTimeout(100);
    await pg.screenshot({ path: __dirname + '/shots/sec-' + scheme + '.png', fullPage: true });
    // uitzetten
    await pg.evaluate(() => { show('bkset'); uiTab('#bk-tabs', 'enc'); }); await pg.waitForTimeout(150);
    await pg.click('#bk-enc-off'); await pg.waitForTimeout(100); await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    console.log('off', await pg.textContent('#bk-enc-state'));
    assert.equal(await pg.evaluate(() => Android._sec.on), false);
    // gewone invoer daarna weer tekst
    await pg.evaluate(() => askInput('x', '', 'a', 'OK', () => {})); console.log('plain input type', await pg.getAttribute('#modal-input', 'type'));
    await pg.click('#modal-cancel');
    assert.equal(await pg.inputValue('#modal-input'), '', 'Wachtwoorden blijven niet in de verborgen invoer staan');
    assert.deepEqual(errs, []);
    console.log('errors', errs);
  }
  // ontsleutelen.html met een echt archief uit de JVM-test (indien aanwezig)
  const fs = require('fs'), path = require('path'), os = require('os');
  const rtb = path.join(os.tmpdir(), 'rt-test.rtb');
  if (fs.existsSync(rtb)) {
    const pg = await b.newPage({ acceptDownloads: true }); const errs = []; pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + path.join(__dirname, '..', '..', 'web', 'ontsleutelen.html'));
    await pg.setInputFiles('#f', rtb); await pg.fill('#pw', 'fout'); await pg.click('#go'); await pg.waitForTimeout(800);
    console.log('decrypt wrong', await pg.textContent('#msg'));
    await pg.fill('#pw', 'geheim-wachtwoord');
    const [dl] = await Promise.all([pg.waitForEvent('download'), pg.click('#go')]);
    const out = await dl.path(); console.log('decrypt ok', dl.suggestedFilename(), JSON.stringify(fs.readFileSync(out, 'utf8')), await pg.textContent('#msg'));
    console.log('errors', errs);
    assert.deepEqual(errs, []);
  } else console.log('decrypt skipped (run LogicTest first)', 'errors', process.env.CI ? ['✗ rt-test.rtb ontbreekt: in CI draaien de Java-tests altijd eerst'] : []);
  await b.close();
})();
