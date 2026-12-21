// Knop Nieuw in Notities (wens van Rene, 21-12-2026): een tik maakt de standaard (lijst), het pijltje toont alle keuzes.
const {chromium} = require('playwright');
const assert = require('node:assert/strict');
(async () => {
  const browser = await chromium.launch();
  try {
    for (const scheme of ['light', 'dark']) {
      const p = await browser.newPage({viewport: {width: 390, height: 844}, colorScheme: scheme});
      const errors = [];
      p.on('pageerror', e => errors.push(e.message));
      await p.goto('file://' + require('path').join(__dirname, 'ui', 'index.html'));
      await p.waitForTimeout(200);
      await p.click('#tile-notes');
      await p.waitForTimeout(150);
      assert.equal((await p.textContent('#note-new')).trim(), '+ Nieuw');
      assert.equal(await p.getAttribute('#note-new', 'aria-label'), 'Nieuw: lijst');
      const kader = await p.locator('#note-new-keuze').boundingBox();
      assert.ok(kader.width >= 44 && kader.height >= 44, 'pijltje is groot genoeg om op te tikken');

      // Standaard: een lijst
      await p.click('#note-new');
      await p.waitForFunction(() => current === 'note');
      assert.equal(await p.evaluate(() => noteById(noteCur).kind), 'list');
      await p.fill('#note-title', 'Boodschappen');
      await p.click('#s-note .back');
      await p.waitForFunction(() => current === 'notes');

      // Pijltje: alle keuzes, de standaard gemarkeerd
      await p.click('#note-new-keuze');
      await p.waitForSelector('#sheet.on');
      const knoppen = await p.$$eval('#sheet-acts button', b => b.map(x => x.textContent));
      for (const k of ['Notitie', 'Lijst', 'Sublijst onder een lijst…', 'Spraaknotitie', 'Een tik op Nieuw maakt']) assert.ok(knoppen.includes(k), k);
      assert.equal(await p.getAttribute('#sheet-acts button:text-is("Lijst")', 'data-stand'), 'Standaard');
      assert.equal(await p.getAttribute('#sheet-acts button:text-is("Een tik op Nieuw maakt")', 'data-stand'), 'Lijst');

      // Notitie maken
      await p.click('#sheet-acts button:text-is("Notitie")');
      await p.waitForFunction(() => current === 'note');
      assert.equal(await p.evaluate(() => noteById(noteCur).kind), 'note');
      await p.fill('#note-text', 'Iets om te onthouden');
      await p.click('#s-note .back');
      await p.waitForFunction(() => current === 'notes');

      // Sublijst onder Boodschappen
      await p.click('#note-new-keuze');
      await p.click('#sheet-acts button:text-is("Sublijst onder een lijst…")');
      await p.waitForSelector('#note-sub-zoek');
      await p.fill('#note-sub-zoek', 'boodsch');
      await p.click('#note-sub-keuzes button:has-text("Boodschappen")');
      await p.waitForFunction(() => current === 'note');
      const ouder = await p.evaluate(() => noteById(noteById(noteCur).parentNoteId).title);
      assert.equal(ouder, 'Boodschappen');
      await p.fill('#note-title', 'Markt');
      await p.click('#s-note .back');
      await p.waitForFunction(() => current === 'notes');

      // Standaard naar notitie
      await p.click('#note-new-keuze');
      await p.click('#sheet-acts button:text-is("Een tik op Nieuw maakt")');
      assert.equal(await p.evaluate(() => store.get('noteNieuw')), 'note');
      await p.waitForSelector('#sheet.on');
      assert.equal(await p.getAttribute('#sheet-acts button:text-is("Een tik op Nieuw maakt")', 'data-stand'), 'Notitie');
      assert.equal(await p.getAttribute('#sheet-acts button:text-is("Notitie")', 'data-stand'), 'Standaard');
      await p.evaluate(() => closeSheet());
      assert.equal(await p.getAttribute('#note-new', 'aria-label'), 'Nieuw: notitie');
      await p.click('#note-new');
      await p.waitForFunction(() => current === 'note');
      assert.equal(await p.evaluate(() => noteById(noteCur).kind), 'note');
      await p.click('#s-note .back');
      await p.waitForFunction(() => current === 'notes');

      // Lang drukken opent ook de keuzes en maakt niets
      const voor = await p.evaluate(() => notesGet().length);
      const b = await p.locator('#note-new').boundingBox();
      await p.mouse.move(b.x + 20, b.y + 20); await p.mouse.down(); await p.waitForTimeout(700); await p.mouse.up();
      await p.waitForSelector('#sheet.on');
      assert.equal(await p.evaluate(() => notesGet().length), voor);
      assert.equal(await p.evaluate(() => current), 'notes');
      await p.evaluate(() => { closeSheet(); store.set('noteNieuw', 'list'); });

      console.log(scheme, 'errors', errors);
      await p.close();
      // Losse app Notities: de sublijstkiezer gaat ook daar open
      const q = await browser.newPage({viewport: {width: 390, height: 844}, colorScheme: scheme});
      q.on('pageerror', e => errors.push(e.message));
      await q.addInitScript(() => { window.__testSolo = 'notes'; });
      await q.goto('file://' + require('path').join(__dirname, 'ui', 'index.html'));
      await q.waitForTimeout(400);
      await q.evaluate(() => { notesGet().push({ id: 'x1', kind: 'list', title: 'Klussen', text: '', items: [], updated: Date.now() }); renderNotes(); });
      await q.click('#note-new-keuze');
      await q.click('#sheet-acts button:text-is("Sublijst onder een lijst…")');
      await q.waitForSelector('#sheet.on #note-sub-keuzes button');
      await q.click('#note-sub-keuzes button:has-text("Klussen")');
      await q.waitForFunction(() => current === 'note');
      assert.equal(await q.evaluate(() => noteById(noteCur).parentNoteId), 'x1');
      console.log(scheme, 'losse app errors', errors);
      await q.close();
    }
  } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exit(1); });
