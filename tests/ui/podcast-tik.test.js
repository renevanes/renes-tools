// Podcasts: een tik op een aflevering opent de speler met die aflevering, maar speelt nog niet af (wens van Rene
// 30-11-2026); in de speler de details en de hele beschrijving. In de lijst alleen plaatje en titel. In te stellen op
// Instellingen van Podcasts (Meteen afspelen). In de speler toont Hierna wat vanzelf komt als aflevering.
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

    // Standaard: de speler openen, niet afspelen. De rij is alleen plaatje en titel (geen afspeelrondje)
    ok(await pg.evaluate(() => pcTikLees()), 'standaard: speler openen zonder afspelen');
    ok(await pg.evaluate(() => !document.querySelector('#pc-new .pcplayi') && !!document.querySelector('#pc-new .pcep .pcart')), 'rij: plaatje en titel, geen ▶');
    const r0 = await pg.evaluate(() => ({ key: pcNew[0].ep.key, title: pcNew[0].ep.title }));
    // De hele beschrijving (Java bewaart die apart): langer dan de lijst meegeeft
    const lang = 'Begin van de beschrijving. ' + 'Nog meer tekst over het onderwerp. '.repeat(80) + 'EINDE van de shownotes.';
    await pg.evaluate(([k, t]) => { Android._pc.heel = { [k]: t }; }, [r0.key, lang]);
    await pg.click('#pc-new .pcep:nth-child(1) .pcepb'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => plIsOpen && !!plVb), 'tik: de speler gaat open, met de aflevering klaar');
    ok(await pg.evaluate(() => !Android._pc.st.ep || Android._pc.st.status !== 'playing'), 'en er speelt niets');
    ok((await pg.textContent('#pl-title')) === r0.title, 'speler: de titel van die aflevering');
    ok((await pg.textContent('#pl-state')).trim() === '', 'geen overbodige uitleg in de speler');
    ok(await pg.isVisible('#pl-epmeta') && /min/.test(await pg.textContent('#pl-epmeta')), 'datum en duur van de aflevering onder de titel: ' + await pg.textContent('#pl-epmeta'));
    ok(await pg.evaluate(() => $('#pl-about').open && /EINDE van de shownotes/.test($('#pl-desc').textContent)), 'details open, met de hele beschrijving');
    ok(await pg.evaluate(() => !$('#pl-seek').disabled && getComputedStyle($('#pl-prev')).visibility === 'hidden'), 'de schuif werkt al (plek kiezen), nog niet naar de vorige');
    ok(await pg.evaluate(() => getComputedStyle($('#pl-pp')).display !== 'none') && (await pg.getAttribute('#pl-pp', 'aria-label')) === 'Afspelen', 'knop Afspelen');
    await pg.click('#pl-pp'); await pg.waitForTimeout(450);
    ok(await pg.evaluate(k => !plVb && Android._pc.st.ep && Android._pc.st.ep.key === k, r0.key), '▶ speelt die aflevering af');
    ok(await pg.evaluate(() => plIsOpen), 'de speler blijft open');
    await pg.evaluate(() => plClose()); await pg.waitForTimeout(150);

    // Iets speelt al: een andere aflevering aantikken laat dat doorspelen tot ▶
    const speelt = await pg.evaluate(() => Android._pc.st.ep.key);
    await pg.evaluate(() => { pcRenderNew(); });
    const r1 = await pg.evaluate(k => pcNew.findIndex(r => r.ep.key !== k), speelt);
    await pg.click('#pc-new .pcep:nth-child(' + (r1 + 1) + ') .pcepb'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(k => plIsOpen && !!plVb && Android._pc.st.ep.key === k, speelt), 'wat speelde, speelt door; de andere staat klaar');
    ok(await pg.evaluate(() => $('.pl-queue').style.display === 'none'), 'klaargezet: Hierna (van wat speelt) verborgen');
    ok(await pg.evaluate(() => getComputedStyle($('#pl-stop')).display === 'none'), 'klaargezet: geen Stop (die zou wat speelt stoppen)');
    await pg.evaluate(() => { Android.podSleep(30); pcPoll(true); }); await pg.waitForFunction(() => pcSt.sleepAt > 0, null, { timeout: 5000 });
    ok(await pg.evaluate(() => plModel().voorbeeld && plModel().sleepAt > 0), 'klaargezet: de slaaptimer van wat speelt blijft te zien');
    await pg.evaluate(() => { Android.podSleep(0); pcPoll(true); });
    // Afspelen lukt niet: de aflevering blijft klaarstaan
    await pg.evaluate(() => plVoorbeeld({ key: 'kapot1', title: 'Zonder adres', url: 'ftp://x/a.mp3', dur: 60 }, { title: 'Test' })); await pg.waitForTimeout(150);
    await pg.click('#pl-pp'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(k => !!plVb && plVb.ep.key === 'kapot1' && Android._pc.st.ep.key === k, speelt), 'afspelen lukt niet: blijft klaarstaan, wat speelde speelt door');
    await pg.evaluate(() => plClose()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(k => !plVb && $('#plbar').style.display !== 'none' && plModel().key === k, speelt), 'dicht: de balk toont weer wat speelt');
    // De aflevering die al speelt aantikken: gewoon de speler
    await pg.evaluate(() => pcTik(pcSt.ep, pcSt.pod, () => {})); await pg.waitForTimeout(250);
    ok(await pg.evaluate(k => plIsOpen && !plVb && plModel().key === k, speelt), 'wat al speelt: de speler zonder klaarzetten');
    await pg.evaluate(() => plClose()); await pg.waitForTimeout(150);

    // Instellen: Meteen afspelen (Instellingen van Podcasts → Weergave; terug gaat naar Podcasts)
    await pg.evaluate(() => jumpTo('podsetweergave')); await pg.waitForTimeout(150);
    ok((await pg.inputValue('#ps-tik')) === 'lezen', 'instelling staat op speler openen');
    ok(/speler gaat open/.test(await pg.textContent('#ps-tik-uitleg')), 'uitleg bij speler openen');
    await pg.selectOption('#ps-tik', 'spelen'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => store.get('podTik') === 'spelen' && !pcTikLees()), 'bewaard (gaat mee in de backup via store)');
    ok(/Beschrijving/.test(await pg.textContent('#ps-tik-uitleg')), 'uitleg bij meteen afspelen');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => !!document.querySelector('#pc-new .pcepb .pcplayi')), 'lijst opnieuw getekend: het afspeelrondje staat er weer');
    const r2 = await pg.evaluate(() => pcNew[0].ep.key);
    await pg.click('#pc-new .pcep:nth-child(1) .pcepb'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(k => !plIsOpen && Android._pc.st.ep.key === k, r2), 'meteen afspelen: tik op de rij speelt');
    await pg.evaluate(() => pcTikZet('lezen'));

    // Afleveringen van één podcast: ook de speler klaar
    await pg.evaluate(() => pdOpen(Android._pc.subs[0])); await pg.waitForTimeout(400);
    await pg.click('#pd-eps .pcep:nth-child(3) .pcepb'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => plIsOpen && !!plVb), 'podcastpagina: speler klaar');
    // ⋯ in de klaargezette speler
    await pg.click('#player button[onclick="plMenu()"]'); await pg.waitForTimeout(150);
    ok(/Als volgende afspelen/.test(await pg.textContent('#sheet-acts')), 'menu ⋯ van de klaargezette aflevering');
    await pg.evaluate(() => { closeSheet(); plClose(); }); await pg.waitForTimeout(150);

    // Speler: Hierna leeg = de aflevering die vanzelf komt, als rij; tik zet hem klaar in de speler
    await pg.evaluate(() => { Android._pc.q = []; Android.podNaSet('podcast', true); const f = Android._pcFeed('https://feeds.example.org/vandaag'); Android.podPlay(JSON.stringify({ ep: f.items[5], pod: f.pod })); pcPoll(true); });
    await pg.waitForFunction(() => pcSt.ep && pcSt.status === 'playing', null, { timeout: 5000 });
    await pg.evaluate(() => { plOpen(); plQueueSig = ''; plRender(); }); await pg.waitForTimeout(300);
    const rij = await pg.evaluate(() => { const r = document.querySelector('#pl-queue .pl-autorij'); return r ? { t: r.textContent, art: !!r.querySelector('.pcart') } : null; });
    ok(rij && /Aflevering 60/.test(rij.t) && rij.art, 'Hierna: de volgende aflevering als rij met plaatje');
    ok(!/Daarna vanzelf/.test(await pg.textContent('#pl-queue')), 'geen tekstregel meer');
    await pg.click('#pl-queue .pl-autorij .pl-qb'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => plIsOpen && !!plVb && /Aflevering 60/.test($('#pl-title').textContent)), 'tik op de rij: die aflevering klaar in de speler');
    await pg.click('#pl-pp'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => /Aflevering 60/.test(Android._pc.st.ep.title)), '▶: die aflevering speelt');
    await pg.evaluate(() => plClose());
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
