// Podcasts: in een klaargezette aflevering (nog niet afgespeeld) eerst met de schuif een plek kiezen en dan ▶: hij
// begint daar (wens van Rene 10-12-2026). Wat er al speelde, verspringt niet.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    const ep = { key: 'plek1', title: 'Lange aflevering', url: 'https://voorbeeld.test/a.mp3', dur: 3600 };
    await pg.evaluate(e => { show('podcasts'); plVoorbeeld(e, { title: 'Testpodcast' }); }, ep); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => plIsOpen && !!plVb && !$('#pl-seek').disabled), 'klaargezet: de schuif is te gebruiken');
    // Schuif naar de helft (zoals slepen: input en daarna change)
    await pg.evaluate(() => { const s = $('#pl-seek'); s.value = 500; s.dispatchEvent(new Event('input')); s.dispatchEvent(new Event('change')); });
    await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => plVb && plVb.gekozen && plVb.pos === 1800000), 'de gekozen plek is onthouden (30 minuten)');
    ok(/30:00/.test(await pg.textContent('#pl-pos')), 'de tijd staat bij de schuif: ' + await pg.textContent('#pl-pos'));
    ok(await pg.evaluate(() => !Android._pc.st.ep || Android._pc.st.status !== 'playing'), 'er speelt nog niets');
    await pg.click('#pl-pp'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => !plVb && Android._pc.st.ep && Android._pc.st.ep.key === 'plek1'), '▶ speelt de aflevering');
    ok(await pg.evaluate(() => Android._pc.st.pos >= 1800000 && Android._pc.st.pos < 1810000 && !Android._pc.st.meld), 'en begint op de gekozen plek (zonder melding "terug")');
    // Iets speelt al: een andere klaarzetten en schuiven laat wat speelt op zijn plek
    const voor = await pg.evaluate(() => Android._pcPos());
    await pg.evaluate(() => plVoorbeeld({ key: 'plek2', title: 'Andere', url: 'https://voorbeeld.test/b.mp3', dur: 1200 }, { title: 'Testpodcast' }));
    await pg.waitForTimeout(150);
    await pg.evaluate(() => { const s = $('#pl-seek'); s.value = 250; s.dispatchEvent(new Event('input')); s.dispatchEvent(new Event('change')); });
    await pg.waitForTimeout(150);
    ok(await pg.evaluate(v => Android._pc.st.ep.key === 'plek1' && Math.abs(Android._pcPos() - v) < 5000, voor), 'wat speelt verspringt niet');
    await pg.evaluate(() => plVbMenu()); await pg.waitForTimeout(150);
    ok(/Afspelen vanaf 5:00/.test(await pg.textContent('#sheet')), '⋯: Afspelen vanaf de gekozen plek');
    await pg.evaluate(() => closeSheet && closeSheet()); await pg.waitForTimeout(100);
    await pg.click('#pl-pp'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._pc.st.ep.key === 'plek2' && Android._pc.st.pos >= 300000 && Android._pc.st.pos < 310000), 'de andere begint op 5:00');
    await pg.close();
  }
  console.log('errors', errs); await b.close(); process.exit(errs.length ? 1 : 0);
})();
