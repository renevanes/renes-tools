// Herhalen in de podcastspeler (wens van Rene, 14-12-2026): een knop Herhalen in de rij onder de knoppen van de grote
// speler, altijd te zien (ook klaargezet of losgelaten), met een keuzemenu: deze aflevering steeds of nog 1 tot 3 keer,
// of de nieuwste 2 of 3 van de podcast in een lus (uit bij een andere aflevering of Stop), en in het venster Slaaptimer "Aflevering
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
    const kies = async (tekst) => { await pg.click('#pl-herhaal'); await pg.waitForTimeout(120); await pg.click('#sheet-acts button:has-text("' + tekst + '")'); await pg.waitForTimeout(150); };
    ok(await pg.isVisible('#pl-herhaal'), 'knop Herhalen in de rij onder de knoppen');
    ok(await pg.getAttribute('#pl-herhaal', 'aria-pressed') === 'false', 'staat uit');
    await pg.click('#pl-herhaal'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => $('#sheet').classList.contains('on') && document.querySelectorAll('#sheet-acts button').length === 7), 'tik = keuzemenu met zes manieren en Niet herhalen');
    await pg.evaluate(() => closeSheet());
    await kies('Deze aflevering, steeds');
    ok(await pg.evaluate(() => Android._pc.her && Android._pc.her.wijze === 'steeds' && Android._pc.her.key === Android._pc.st.ep.key), 'steeds: aangezet voor deze aflevering');
    ok(await pg.getAttribute('#pl-herhaal', 'aria-pressed') === 'true' && await pg.evaluate(() => $('#pl-herhaal').classList.contains('on')), 'knop toont aan');
    ok(/Steeds/.test(await pg.textContent('#pl-herhaal-l')), 'onder de knop: Steeds');
    ok(/begint daarna opnieuw/.test(await pg.textContent('#pl-queue')), 'Hierna zegt dat deze aflevering opnieuw begint');

    // Aflevering af: begint opnieuw; met "einde van deze aflevering" gaat de slaaptimer voor
    await pg.evaluate(() => { Android._pcAf(); pcPoll(true); });
    ok(await pg.evaluate(() => Android._pc.st.status === 'playing' && Android._pc.st.pos === 0), 'af: dezelfde aflevering begint opnieuw');
    await pg.evaluate(() => { Android.podSleep(-1); pcPoll(true); plRender(true); }); await pg.waitForTimeout(100);
    ok(!/begint daarna opnieuw/.test(await pg.textContent('#pl-queue')), 'einde van deze aflevering: Hierna zegt niet dat hij opnieuw begint');
    await pg.evaluate(() => { Android._pcAf(); pcPoll(true); });
    ok(await pg.evaluate(() => Android._pc.st.status !== 'playing'), 'einde van deze aflevering: stopt, ook met Herhalen');
    await pg.evaluate(() => { const st = Android._pc.st; Android.podPlay(JSON.stringify({ ep: st.ep, pod: st.pod })); pcPoll(true); if (!plIsOpen) plOpen(); plRender(true); }); await pg.waitForTimeout(200);

    // Nog 2 keer: twee keer opnieuw, daarna gewoon verder
    await kies('Deze aflevering, nog 2 keer');
    ok(/Nog 2×/.test(await pg.textContent('#pl-herhaal-l')), 'onder de knop: Nog 2×');
    ok(/nog 2 keer/.test(await pg.textContent('#pl-queue')), 'Hierna: nog 2 keer');
    await pg.evaluate(() => { Android._pcAf(); Android._pcAf(); pcPoll(true); });
    ok(await pg.evaluate(() => Android._pc.st.status === 'playing' && !Android._pcHerBij(Android._pc.st.ep.key)), 'na twee keer herhalen staat hij niet meer aan');
    await pg.evaluate(() => { Android._pcAf(); pcPoll(true); });
    ok(await pg.evaluate(() => Android._pc.st.status === 'ended' && !Android._pc.her), 'daarna gewoon verder (en de keuze is weg)');

    // Dezelfde aflevering opnieuw kiezen: blijft aan; een andere: uit
    await pg.evaluate(() => { const st = Android._pc.st; Android.podPlay(JSON.stringify({ ep: st.ep, pod: st.pod })); Android.podHerhaal(true); pcPoll(true); });
    await pg.evaluate(() => { const st = Android._pc.st; Android.podPlay(JSON.stringify({ ep: st.ep, pod: st.pod })); pcPoll(true); });
    ok(await pg.evaluate(() => plHerBij(plModel())), 'zelfde aflevering: blijft aan');
    await pg.evaluate(() => { const r = pcNew.find(x => x.ep.key !== Android._pc.st.ep.key); Android.podPlay(JSON.stringify({ ep: r.ep, pod: r.pod })); pcPoll(true); });
    ok(await pg.evaluate(() => !plHerBij(plModel())), 'andere aflevering: weer uit');

    // De nieuwste 2 van de podcast in een lus: na de nieuwste weer de op één na nieuwste
    const [kOud, kNieuw] = await pg.evaluate(() => { const st = Android._pc.st, l = Android._pcFeed(st.pod.feed).items.slice().sort((a, b) => (b.date || 0) - (a.date || 0)); return [l[1].key, l[0].key]; });
    await pg.evaluate(() => plRender(true));
    await kies('De nieuwste 2 van deze podcast in een lus');
    ok(/Lus van 2/.test(await pg.textContent('#pl-herhaal-l')), 'onder de knop: Lus van 2');
    ok(/lus van 2 afleveringen/.test(await pg.textContent('#pl-queue')), 'Hierna: de volgende uit de lus');
    await pg.evaluate(() => { Android._pcAf(); pcPoll(true); });
    const na1 = await pg.evaluate(() => Android._pc.st.ep.key);
    ok(na1 === kOud || na1 === kNieuw, 'lus: daarna een van de nieuwste twee');
    await pg.evaluate(() => { Android._pcAf(); pcPoll(true); });
    ok(await pg.evaluate(k => Android._pc.st.ep.key === k && plHerBij(plModel()), na1 === kOud ? kNieuw : kOud), 'lus: dan de andere, nog steeds aan');
    await pg.evaluate(() => { Android._pcAf(); pcPoll(true); });
    ok(await pg.evaluate(k => Android._pc.st.ep.key === k, na1), 'lus: en weer rond');
    await kies('Niet herhalen');
    ok(await pg.evaluate(() => !plHerBij(plModel())) && /Herhalen uit/.test(await pg.textContent('#toast')), 'Niet herhalen: uit');
    await pg.evaluate(() => { Android.podHerhaal(true); pcPoll(true); });
    await pg.evaluate(() => { Android.podStop(); Android.podPlay(JSON.stringify({ ep: pcNew[0].ep, pod: pcNew[0].pod })); pcPoll(true); });
    ok(await pg.evaluate(() => !plHerBij(plModel())), 'na Stop: uit');

    // Al vóór het afspelen: een klaargezette aflevering (de knop staat er, het geldt zodra hij speelt)
    await pg.evaluate(() => { const r = pcNew.find(x => x.ep.key !== Android._pc.st.ep.key); window._vb = r; plVoorbeeld(r.ep, r.pod); }); await pg.waitForTimeout(250);
    ok(await pg.isVisible('#pl-herhaal'), 'klaargezet: knop Herhalen staat er al');
    await kies('Deze aflevering, steeds');
    ok(await pg.evaluate(() => Android._pc.her && Android._pc.her.key === window._vb.ep.key && !Android._pcHerBij(Android._pc.st.ep.key)), 'klaargezet: hoort bij de klaargezette, niet bij wat er speelt');
    ok(await pg.getAttribute('#pl-herhaal', 'aria-pressed') === 'true', 'klaargezet: knop toont aan');
    await pg.evaluate(() => { plVbSpeel(); pcPoll(true); }); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => Android._pc.st.ep.key === window._vb.ep.key && plHerBij(plModel())), 'afgespeeld: Herhalen staat aan');

    // Slaaptimer: Aflevering herhalen tot de timer afloopt
    await pg.evaluate(() => { Android.podHerhaalZet(JSON.stringify({ wijze: '' })); pcPoll(true); });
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

    // App van 1.354 (alleen aan of uit): de knop zet aan of uit, zonder menu
    await pg.evaluate(() => { window._phz = Android.podHerhaalZet; Android.podHerhaalZet = undefined; Android.podHerhaal(false); pcPoll(true); plRender(true); }); await pg.waitForTimeout(100);
    await pg.click('#pl-herhaal'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !$('#sheet').classList.contains('on') && Android._pc.her && Android._pc.her.wijze === 'steeds'), 'app van 1.354: aan zonder menu');
    await pg.evaluate(() => { Android.podHerhaal(false); Android.podHerhaalZet = window._phz; pcPoll(true); });
    // Oudere app: geen knop en geen keuze
    await pg.evaluate(() => { window._ph = Android.podHerhaal; window._psh = Android.podSleepHerhaal; window._phz = Android.podHerhaalZet; Android.podHerhaal = undefined; Android.podSleepHerhaal = undefined; Android.podHerhaalZet = undefined; plRender(true); sleepOpen('pod'); });
    await pg.waitForTimeout(100);
    ok(!(await pg.isVisible('#pl-herhaal')) && !(await pg.isVisible('#sl-her-rij')), 'oudere app: geen knop en geen keuze');
    await pg.evaluate(() => { sleepClose(); Android.podHerhaal = window._ph; Android.podSleepHerhaal = window._psh; Android.podHerhaalZet = window._phz; });

    // Losgelaten (melding weggeveegd): de speler blijft staan, en Herhalen kan al vóór Afspelen
    await pg.evaluate(() => { if (!plIsOpen) plOpen(); Android._pcLos(); pcPoll(true); plRender(); }); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#pl-herhaal'), 'losgelaten: knop Herhalen staat er');
    await kies('Deze aflevering, nog 1 keer');
    ok(await pg.evaluate(() => plHerBij(plModel())), 'losgelaten: Herhalen aan');
    await pg.evaluate(() => { Android.podResume(); pcPoll(true); plRender(); }); await pg.waitForTimeout(250);
    ok(await pg.isVisible('#pl-herhaal') && await pg.evaluate(() => plHerBij(plModel())), 'weer afgespeeld: Herhalen nog aan');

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
