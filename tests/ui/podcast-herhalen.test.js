// Herhalen in de podcastspeler (wens van Rene, 14-12-2026): een knop Herhalen in de rij onder de knoppen van de grote
// speler (alleen deze aflevering: uit bij een andere aflevering of Stop), en in het venster Slaaptimer "Aflevering
// herhalen" (tot de timer afloopt; niet bij "einde van deze aflevering"). Niet bij de radio of met een oudere app.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);

    await pg.evaluate(() => { const A = Android._pc; A.subs = [Object.assign({ fresh: 2 }, A.top[0])]; show('podcasts'); });
    await pg.waitForTimeout(250);
    await pg.evaluate(() => { const r = pcNew[0]; pcPlayEp(r.ep, r.pod); Android.podResume(); pcPoll(false); plOpen(); });
    await pg.waitForTimeout(300);
    ok(await pg.isVisible('#pl-herhaal'), 'knop Herhalen in de rij onder de knoppen');
    ok(await pg.getAttribute('#pl-herhaal', 'aria-pressed') === 'false', 'staat uit');
    await pg.click('#pl-herhaal'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._pc.st.herhaal === true), 'aangezet voor deze aflevering');
    ok(await pg.getAttribute('#pl-herhaal', 'aria-pressed') === 'true' && await pg.evaluate(() => $('#pl-herhaal').classList.contains('on')), 'knop toont aan');
    ok(/Herhalen aan/.test(await pg.textContent('#toast')), 'melding: herhalen aan');
    ok(/begint daarna opnieuw/.test(await pg.textContent('#pl-queue')), 'Hierna zegt dat deze aflevering opnieuw begint');

    // Aflevering af: begint opnieuw; met "einde van deze aflevering" gaat de slaaptimer voor
    await pg.evaluate(() => { Android._pcAf(); pcPoll(true); });
    ok(await pg.evaluate(() => Android._pc.st.status === 'playing' && Android._pc.st.pos === 0), 'af: dezelfde aflevering begint opnieuw');
    await pg.evaluate(() => { Android.podSleep(-1); pcPoll(true); plRender(true); }); await pg.waitForTimeout(100);
    ok(!/begint daarna opnieuw/.test(await pg.textContent('#pl-queue')), 'einde van deze aflevering: Hierna zegt niet dat hij opnieuw begint');
    await pg.evaluate(() => { Android._pcAf(); pcPoll(true); });
    ok(await pg.evaluate(() => Android._pc.st.status !== 'playing'), 'einde van deze aflevering: stopt, ook met Herhalen');
    await pg.evaluate(() => { const st = Android._pc.st; Android.podPlay(JSON.stringify({ ep: st.ep, pod: st.pod })); Android.podHerhaal(true); pcPoll(true); });

    // Dezelfde aflevering opnieuw kiezen: blijft aan; een andere: uit
    await pg.evaluate(() => { const st = Android._pc.st; Android.podPlay(JSON.stringify({ ep: st.ep, pod: st.pod })); pcPoll(true); });
    ok(await pg.evaluate(() => plModel().herhaal), 'zelfde aflevering: blijft aan');
    await pg.evaluate(() => { const r = pcNew.find(x => x.ep.key !== Android._pc.st.ep.key); Android.podPlay(JSON.stringify({ ep: r.ep, pod: r.pod })); pcPoll(true); });
    ok(await pg.evaluate(() => !plModel().herhaal), 'andere aflevering: weer uit');
    await pg.evaluate(() => { Android.podHerhaal(true); pcPoll(true); });
    await pg.evaluate(() => { Android.podStop(); Android.podPlay(JSON.stringify({ ep: pcNew[0].ep, pod: pcNew[0].pod })); pcPoll(true); });
    ok(await pg.evaluate(() => !plModel().herhaal), 'na Stop: uit');

    // Slaaptimer: Aflevering herhalen tot de timer afloopt
    await pg.evaluate(() => sleepOpen('pod')); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#sl-her-rij'), 'slaaptimer: keuze Aflevering herhalen');
    await pg.click('#sl-her'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._pc.st.sleepHerhaal === true), 'slaaptimer: herhalen aangezet');
    await pg.evaluate(() => sleepKies(30)); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => Android._pc.st.sleepHerhaal === true && Android._pc.st.sleepAt > 0), 'timer gestart: herhalen blijft aan');
    await pg.evaluate(() => { pcPoll(true); if (!plIsOpen) plOpen(); plRender(); }); await pg.waitForTimeout(150);
    ok(/tot de slaaptimer afloopt/.test(await pg.textContent('#pl-queue')), 'Hierna: opnieuw tot de slaaptimer afloopt');
    await pg.evaluate(() => sleepOpen('pod')); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => $('#sl-her').checked), 'venster toont de stand');
    await pg.evaluate(() => sleepOff()); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !Android._pc.st.sleepHerhaal), 'timer uit: herhalen ook uit');

    // Aangezet maar geen timer gestart: bij sluiten weer uit
    await pg.evaluate(() => sleepOpen('pod')); await pg.waitForTimeout(100);
    await pg.click('#sl-her'); await pg.waitForTimeout(100);
    await pg.evaluate(() => sleepClose()); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !Android._pc.st.sleepHerhaal), 'gesloten zonder timer: herhalen uit');

    // Einde van deze aflevering: geen herhalen
    await pg.evaluate(() => { Android.podSleep(-1); pcPoll(true); sleepOpen('pod'); }); await pg.waitForTimeout(100);
    ok(!(await pg.isVisible('#sl-her-rij')), 'einde van de aflevering: geen keuze herhalen');
    await pg.evaluate(() => sleepOff());

    // Oudere app: geen knop en geen keuze
    await pg.evaluate(() => { window._ph = Android.podHerhaal; window._psh = Android.podSleepHerhaal; Android.podHerhaal = undefined; Android.podSleepHerhaal = undefined; plRender(true); sleepOpen('pod'); });
    await pg.waitForTimeout(100);
    ok(!(await pg.isVisible('#pl-herhaal')) && !(await pg.isVisible('#sl-her-rij')), 'oudere app: geen knop en geen keuze');
    await pg.evaluate(() => { sleepClose(); Android.podHerhaal = window._ph; Android.podSleepHerhaal = window._psh; });

    // Losgelaten (melding weggeveegd): de speler blijft staan, maar Herhalen pas na Afspelen
    await pg.evaluate(() => { plOpen(); Android._pcLos(); pcPoll(true); plRender(); }); await pg.waitForTimeout(150);
    ok(!(await pg.isVisible('#pl-herhaal')), 'losgelaten: geen knop Herhalen');
    await pg.evaluate(() => { Android.podResume(); pcPoll(true); plRender(); }); await pg.waitForTimeout(250);
    ok(await pg.isVisible('#pl-herhaal'), 'weer afgespeeld: knop Herhalen terug');

    // Radio: geen Herhalen
    await pg.evaluate(() => { plClose(); Android.podStop(); const st = rdJson(Android.radioFavorites(), [])[0] || { name: 'Testzender', url: 'https://stream.example.org/a' };
      Android.radioPlay(JSON.stringify(st)); plHintSrc('radio'); });
    await pg.waitForTimeout(800);
    await pg.evaluate(() => { rdPollOnce(true); plOpen(); }); await pg.waitForTimeout(250);
    ok(!(await pg.isVisible('#pl-herhaal')), 'radio: geen Herhalen');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
