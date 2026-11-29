// Podcasts: tikken op een aflevering leest eerst (titel en hele beschrijving), afspelen met het rondje ernaast;
// in te stellen op Instellingen van Podcasts (Meteen afspelen). In de speler toont Hierna wat vanzelf komt als aflevering.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    await pg.evaluate(() => {
      const A = Android._pc;
      A.subs = [Object.assign({ fresh: 2 }, A.top[0]), Object.assign({ fresh: 0 }, A.top[1])];
      pcTabUser = false; show('home'); show('podcasts');
    });
    await pg.waitForTimeout(300);

    // Standaard: lezen. Een tik op de rij opent het leesscherm en speelt niets af
    ok(await pg.evaluate(() => pcTikLees()), 'standaard: eerst lezen');
    const r0 = await pg.evaluate(() => ({ key: pcNew[0].ep.key, title: pcNew[0].ep.title }));
    // De hele beschrijving (Java bewaart die apart): langer dan de lijst meegeeft
    const lang = 'Begin van de beschrijving. ' + 'Nog meer tekst over het onderwerp. '.repeat(80) + 'EINDE van de shownotes.';
    await pg.evaluate(([k, t]) => { Android._pc.heel = { [k]: t }; }, [r0.key, lang]);
    await pg.click('#pc-new .pcep:nth-child(1) .pcepb'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podep'), 'tik op de rij: het leesscherm');
    ok(await pg.evaluate(() => !Android._pc.st.ep || Android._pc.st.status !== 'playing'), 'en er speelt niets');
    ok((await pg.textContent('#pe-title')) === r0.title, 'met de titel');
    ok(/EINDE van de shownotes/.test(await pg.textContent('#pe-desc')), 'de hele beschrijving, niet afgebroken');
    ok((await pg.textContent('#pe-play')).trim() === 'Afspelen', 'knop Afspelen');
    await pg.click('#pe-play'); await pg.waitForTimeout(450);
    ok(await pg.evaluate(k => Android._pc.st.ep && Android._pc.st.ep.key === k, r0.key), 'Afspelen op het leesscherm speelt die aflevering');
    ok(await pg.evaluate(() => { pcPoll(true); return true; }), 'poll');
    await pg.waitForTimeout(200); await pg.evaluate(() => pcEpKnop());
    ok((await pg.textContent('#pe-play')).trim() === 'Naar de speler', 'speelt hij: Naar de speler');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podcasts'), 'terug naar Podcasts');

    // Het rondje ▶ is een eigen knop (44 px) die meteen afspeelt
    const r1 = await pg.evaluate(() => pcNew[1].ep.key);
    const bx = await pg.evaluate(() => { const r = document.querySelector('#pc-new .pcep:nth-child(2) .pcplayb').getBoundingClientRect(); return { w: r.width, h: r.height }; });
    ok(bx.w >= 44 && bx.h >= 44, 'afspeelknop minstens 44×44 (' + bx.w + '×' + bx.h + ')');
    ok(await pg.evaluate(() => !document.querySelector('#pc-new .pcepb .pcplayi')), 'het rondje zit niet meer in de rij-knop');
    await pg.click('#pc-new .pcep:nth-child(2) .pcplayb'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(k => current === 'podcasts' && Android._pc.st.ep.key === k, r1), 'rondje: meteen afspelen, op dezelfde plek');

    // Instellen: Meteen afspelen
    await pg.evaluate(() => show('podset')); await pg.waitForTimeout(150);
    ok((await pg.inputValue('#ps-tik')) === 'lezen', 'instelling staat op lezen');
    ok(/rondje/.test(await pg.textContent('#ps-tik-uitleg')), 'uitleg bij lezen');
    await pg.selectOption('#ps-tik', 'spelen'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => store.get('podTik') === 'spelen' && !pcTikLees()), 'bewaard (gaat mee in de backup via store)');
    ok(/Beschrijving/.test(await pg.textContent('#ps-tik-uitleg')), 'uitleg bij meteen afspelen');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => !document.querySelector('#pc-new .pcplayb') && !!document.querySelector('#pc-new .pcepb .pcplayi')), 'lijst opnieuw getekend: rondje weer in de rij');
    const r2 = await pg.evaluate(() => pcNew[0].ep.key);
    await pg.click('#pc-new .pcep:nth-child(1) .pcepb'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(k => current === 'podcasts' && Android._pc.st.ep.key === k, r2), 'meteen afspelen: tik op de rij speelt');
    await pg.evaluate(() => pcTikZet('lezen'));

    // Afleveringen van één podcast: tik leest, het rondje speelt
    await pg.evaluate(() => pdOpen(Android._pc.subs[0])); await pg.waitForTimeout(400);
    await pg.click('#pd-eps .pcep:nth-child(3) .pcepb'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podep'), 'podcastpagina: tik leest');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podcast'), 'terug naar de podcast');

    // Speler: Hierna leeg = de aflevering die vanzelf komt, als rij; tikken leest (speler dicht), het rondje speelt
    await pg.evaluate(() => { Android._pc.q = []; Android.podNaSet('podcast', true); const f = Android._pcFeed('https://feeds.example.org/vandaag'); Android.podPlay(JSON.stringify({ ep: f.items[5], pod: f.pod })); pcPoll(true); });
    await pg.waitForFunction(() => pcSt.ep && pcSt.status === 'playing', null, { timeout: 5000 });
    await pg.evaluate(() => { plOpen(); plQueueSig = ''; plRender(); }); await pg.waitForTimeout(300);
    const rij = await pg.evaluate(() => { const r = document.querySelector('#pl-queue .pl-autorij'); return r ? { t: r.textContent, art: !!r.querySelector('.pcart'), play: !!r.querySelector('.pl-qplay') } : null; });
    ok(rij && /Aflevering 60/.test(rij.t) && rij.art && rij.play, 'Hierna: de volgende aflevering als rij met plaatje en afspeelknop');
    ok(!/Daarna vanzelf/.test(await pg.textContent('#pl-queue')), 'geen tekstregel meer');
    await pg.click('#pl-queue .pl-autorij .pl-qb'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => current === 'podep' && !plIsOpen && /Aflevering 60/.test($('#pe-title').textContent)), 'tik op de rij: speler dicht, leesscherm');
    await pg.evaluate(() => { goBack(); plOpen(); plQueueSig = ''; plRender(); }); await pg.waitForTimeout(250);
    await pg.click('#pl-queue .pl-autorij .pl-qplay'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => /Aflevering 60/.test(Android._pc.st.ep.title)), 'rondje: die aflevering speelt');

    // Hele beschrijving ook in de speler (Over deze aflevering)
    const kNu = await pg.evaluate(() => pcSt.ep.key);
    await pg.evaluate(([k, t]) => { Android._pc.heel = { [k]: t }; plDescSig = null; pcPoll(true); plRender(); }, [kNu, lang]);
    await pg.waitForTimeout(250);
    ok(/EINDE van de shownotes/.test(await pg.textContent('#pl-desc')), 'speler: de hele beschrijving');
    await pg.evaluate(() => plClose());
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
