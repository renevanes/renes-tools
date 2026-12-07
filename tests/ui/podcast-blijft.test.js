// De speler blijft staan (wens van Rene, 05-12-2026): is de speler van buiten de app gestopt (melding weggeveegd, Stoppen in de
// melding, Android stopt hem: LOS in PodcastService), dan staat de aflevering gepauzeerd in de balk en gaat ▶ verder waar je was,
// ook na het opnieuw openen van Podcasts. ✕ in de app stopt zoals altijd; een afgelopen aflevering gaat na een paar tellen weg.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    const s = scheme + ': ';
    await pg.evaluate(() => { const A = Android._pc; A.subs.push(Object.assign({ fresh: 0 }, A.top[0])); pdOpen(A.top[0]); });
    await pg.waitForTimeout(500);
    await pg.click('#pd-eps .pcep:nth-child(1) .pcepb'); await pg.evaluate(() => { if (plVb) plVbSpeel(); plClose(); }); await pg.waitForTimeout(500);
    const key = await pg.evaluate(() => (Android._pc.st.ep || {}).key);
    await pg.evaluate(() => { Android.podSeek(600000); }); await pg.waitForTimeout(300);

    // Van buiten de app gestopt: de balk blijft, gepauzeerd, met dezelfde aflevering
    await pg.evaluate(() => { Android._pcLos(); show('home'); }); await pg.waitForTimeout(1500);
    ok(await pg.isVisible('#plbar') && await pg.evaluate(k => pcSt.ep && pcSt.ep.key === k, key), s + 'na stoppen van buiten de app: de aflevering staat nog in de balk');
    ok((await pg.getAttribute('#plbar-pp', 'aria-label')) === 'Afspelen', s + 'gepauzeerd: de knop is Afspelen');
    // Ook als Podcasts opnieuw opent
    await pg.evaluate(() => { show('podcasts'); }); await pg.waitForTimeout(600);
    ok(await pg.isVisible('#plbar') && (await pg.textContent('#plbar-t')).length > 0, s + 'Podcasts opnieuw open: de balk staat er nog');
    await pg.click('#plbar-pp'); await pg.waitForTimeout(400);
    const st = await pg.evaluate(() => ({ status: Android._pc.st.status, key: (Android._pc.st.ep || {}).key, pos: Android._pc.st.pos }));
    ok(st.status === 'playing' && st.key === key && st.pos >= 600000 && st.pos < 610000, s + '▶ gaat verder waar je was (' + Math.round(st.pos / 1000) + ' s)');

    // ✕ in de app: stoppen en weg, zoals altijd
    await pg.click('#plbar-x'); await pg.waitForTimeout(1300);
    ok(!(await pg.isVisible('#plbar')) && await pg.evaluate(() => Android._pc.st.status === 'stopped'), s + '✕ stopt de speler en de balk is weg');
    await pg.click('#undo-b').catch(() => {}); await pg.waitForTimeout(600);

    // Afgelopen aflevering: eerst nog even te zien, na een paar tellen weg (niet zolang de grote speler open is)
    await pg.evaluate(() => { const st = Android._pc.st; st.status = 'ended'; st.pos = st.dur; }); await pg.waitForTimeout(1500);
    ok(await pg.isVisible('#plbar'), s + 'net afgelopen: nog in de balk');
    await pg.evaluate(() => plOpen()); await pg.waitForTimeout(5600);
    ok(await pg.evaluate(() => plIsOpen && !!plModel()), s + 'grote speler open: blijft staan');
    await pg.evaluate(() => plClose()); await pg.waitForTimeout(1500);
    ok(!(await pg.isVisible('#plbar')), s + 'na een paar tellen (en de grote speler dicht): weg uit de balk');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
})();
