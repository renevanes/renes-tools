// Podcasts: de slaaptimer zetten terwijl er nog niets speelt (een klaargezette aflevering, of de speler losgelaten):
// de gekozen tijd staat meteen onder het maantje en de timer begint zodra er iets speelt (wens van Rene 11-12-2026).
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    const ep = { key: 'sw1', title: 'Avondaflevering', url: 'https://voorbeeld.test/a.mp3', dur: 7200 };
    await pg.evaluate(e => { show('podcasts'); plVoorbeeld(e, { title: 'Testpodcast' }); }, ep); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => plIsOpen && !!plVb && !Android._pc.st.ep), 'klaargezet, er speelt nog niets');
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    await pg.click('#sl-quick button[data-m="60"]'); await pg.waitForTimeout(400);
    ok(!/Start eerst/.test(await pg.evaluate(() => $('#toast') ? $('#toast').textContent : '')), 'geen melding "Start eerst een aflevering"');
    const l = (await pg.textContent('#pl-sleep-l')).trim();
    ok(/1 u 00/.test(l), 'onder het maantje staat de gekozen tijd: ' + l);
    ok(await pg.evaluate(() => $('#pl-sleep').classList.contains('on')), 'het maantje staat aan');
    ok(/begint als je afspeelt/.test(await pg.getAttribute('#pl-sleep', 'aria-label')), 'de schermlezer hoort dat hij begint bij afspelen');
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    ok(/begint als je afspeelt/.test(await pg.textContent('#sl-state')), 'het venster zegt dat hij wacht: ' + await pg.textContent('#sl-state'));
    ok(await pg.isVisible('#sl-off'), 'en hij is uit te zetten');
    await pg.evaluate(() => sleepClose()); await pg.waitForTimeout(100);
    await pg.click('#pl-pp'); await pg.waitForTimeout(400);
    const st = await pg.evaluate(() => Android._pc.st);
    ok(st.ep && st.ep.key === 'sw1' && st.sleepAt > Date.now() + 59 * 6e4 && st.sleepAt <= Date.now() + 60 * 6e4 + 2000, 'na ▶ loopt de timer: een uur vanaf nu');
    await pg.evaluate(() => pcPoll(true)); await pg.waitForTimeout(100);
    ok(/nog (1 u 00|59 min)/.test(await pg.textContent('#pl-sleep-l')), 'en de speler telt af: ' + await pg.textContent('#pl-sleep-l'));
    // Losgelaten (melding weggeveegd): de speler is weg, de timer wacht weer tot er iets speelt; uitzetten kan ook
    await pg.evaluate(() => { Android.podSleep(0); Android._pcLos(); pcPoll(true); }); await pg.waitForTimeout(100);
    await pg.evaluate(() => { sleepOpen('pod'); sleepKies(30); }); await pg.waitForTimeout(300);
    ok(/30 min/.test(await pg.textContent('#pl-sleep-l')) && !(await pg.evaluate(() => Android._pc.st.sleepAt)), 'losgelaten: 30 min wacht');
    await pg.evaluate(() => { sleepOpen('pod'); sleepAdd(10); }); await pg.waitForTimeout(400);
    ok(/40 min/.test(await pg.textContent('#pl-sleep-l')), '+10 min op een wachtende timer: 40 min');
    await pg.evaluate(() => { sleepOpen('pod'); sleepEnd(); }); await pg.waitForTimeout(300);
    ok(/na aflevering/.test(await pg.textContent('#pl-sleep-l')) && await pg.evaluate(() => Android._pc.wacht === -1), 'na de aflevering wacht ook');
    await pg.evaluate(() => { sleepOpen('pod'); sleepOff(); }); await pg.waitForTimeout(300);
    ok(/Slaaptimer/.test(await pg.textContent('#pl-sleep-l')) && !(await pg.evaluate(() => Android._pc.wacht)), 'uitgezet: niets wacht meer');
    await pg.close();
  }
  console.log('errors', errs); await b.close(); process.exit(errs.length ? 1 : 0);
})();
