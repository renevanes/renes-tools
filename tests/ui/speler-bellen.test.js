// Doorspelen als er gebeld wordt (wens van Rene, 30-11-2026): met de hand aan te zetten in het menu ⋯ van de speler,
// bij podcasts en radio, tot je stopt of pauzeert. Niet als er niets speelt, op een Chromecast of met een oudere app.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const items = pg => pg.evaluate(() => [...document.querySelectorAll('#sheet-acts button')].map(x => x.textContent));
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);

    // Podcast: start een aflevering en open de speler
    await pg.evaluate(() => { const A = Android._pc; A.subs = [Object.assign({ fresh: 2 }, A.top[0])]; show('podcasts'); });
    await pg.waitForTimeout(250);
    await pg.evaluate(() => { const r = pcNew[0]; pcPlayEp(r.ep, r.pod); Android.podResume(); pcPoll(false); plOpen(); });
    await pg.waitForTimeout(300);
    await pg.evaluate(() => plMenu()); await pg.waitForTimeout(100);
    let l = await items(pg);
    ok(l.includes('Doorspelen bij bellen'), 'menu ⋯ van de speler: tegel Doorspelen bij bellen');
    ok(await pg.evaluate(() => { const x = [...document.querySelectorAll('#sheet-acts .sheet-tegel')].find(x => x.textContent === 'Doorspelen bij bellen'); return x && x.getAttribute('aria-pressed') === 'false' && x.dataset.stand === 'Uit'; }), 'tegel staat uit');
    await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts button')].find(x => x.textContent === 'Doorspelen bij bellen').click());
    await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._pc.st.bellen === true), 'aangezet voor wat er nu speelt');
    ok(/Speelt door als het belt/.test(await pg.textContent('#toast')), 'melding: speelt door, bij opnemen pauzeert hij');
    await pg.evaluate(() => { pcPoll(false); plMenu(); }); await pg.waitForTimeout(100);
    l = await items(pg);
    ok(await pg.evaluate(() => { const x = [...document.querySelectorAll('#sheet-acts .sheet-tegel')].find(x => x.textContent === 'Doorspelen bij bellen'); return x && x.getAttribute('aria-pressed') === 'true' && x.dataset.stand === 'Aan'; }), 'aan: de tegel toont aan');
    await pg.evaluate(() => closeSheet());

    // Pauzeren zet het weer uit
    await pg.evaluate(() => { Android.podPause(); pcPoll(false); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !plModel().bellen), 'na pauzeren weer uit');
    await pg.evaluate(() => plMenu()); await pg.waitForTimeout(100);
    l = await items(pg);
    ok(!l.some(x => /Doorspelen/.test(x)), 'gepauzeerd: niet in het menu');
    await pg.evaluate(() => closeSheet());

    // Een oudere app zonder de brugfunctie: de keuze blijft weg
    await pg.evaluate(() => { Android.podResume(); pcPoll(false); window._pb = Android.podBellen; Android.podBellen = undefined; plMenu(); }); await pg.waitForTimeout(100);
    ok(!(await items(pg)).some(x => /Doorspelen/.test(x)), 'oudere app: geen keuze');
    await pg.evaluate(() => { closeSheet(); Android.podBellen = window._pb; });

    // Radio: zelfde keuze
    await pg.evaluate(() => { plClose(); Android.podStop(); const st = rdJson(Android.radioFavorites(), [])[0] || { name: 'Testzender', url: 'https://stream.example.org/a' };
      Android.radioPlay(JSON.stringify(st)); plHintSrc('radio'); });
    await pg.waitForTimeout(800);
    await pg.evaluate(() => { rdPollOnce(true); plOpen(); }); await pg.waitForTimeout(250);
    await pg.evaluate(() => plMenu()); await pg.waitForTimeout(100);
    ok((await items(pg)).includes('Doorspelen bij bellen'), 'radio: ook in het menu');
    await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts button')].find(x => x.textContent === 'Doorspelen bij bellen').click());
    await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._rd.st.bellen === true), 'radio: aangezet');
    await pg.evaluate(() => { Android.radioPause(); rdPollOnce(true); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !Android._rd.st.bellen), 'radio: na pauzeren weer uit');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
