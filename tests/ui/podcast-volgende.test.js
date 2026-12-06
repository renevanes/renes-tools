// Podcasts: welke aflevering er vanzelf komt na een afgelopen aflevering (wens van Rene, 06-12-2026): één keuzelijst, met
// "meteen de nieuwste van een andere podcast" erbij; niet vanzelf als hij ouder is dan een gekozen periode; per podcast
// een eigen volgorde in die podcast.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const URL = 'file://' + require('path').join(__dirname, 'ui', 'index.html');
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(URL); await pg.waitForTimeout(300);
    const txt = async sel => ((await pg.textContent(sel)) || '').replace(/\s+/g, ' ').trim();
    const next = async () => { await pg.evaluate(() => psRender()); return txt('#ps-next'); };
    const VANDAAG = 'https://feeds.example.org/vandaag';

    await pg.evaluate(() => {
      Android._pc.subs = [Object.assign({ fresh: 0 }, Android._pc.top[0]), Object.assign({ fresh: 0 }, Android._pc.top[1])];
      const f = Android._pcFeed('https://feeds.example.org/vandaag'); Android.podPlay(JSON.stringify({ ep: f.items[5], pod: f.pod }));
      show('podsetspelen');
    });
    await pg.waitForTimeout(150);

    // Eén keuzelijst, met de nieuwe keuze erbij
    ok(JSON.stringify(await pg.$$eval('#ps-na option', o => o.map(x => x.value))) === '["stop","hierna","podcast","nieuw","ander"]', 'na een aflevering: de vaste keuzes en "meteen de nieuwste van een andere podcast"');
    ok(await pg.inputValue('#ps-na') === 'podcast' && await pg.isVisible('#ps-na-oud'), 'standaard de volgende van dezelfde podcast, met de grens voor oude afleveringen');
    ok(/Aflevering 60/.test(await next()), 'de volgende nieuwere van dezelfde podcast (' + await txt('#ps-next') + ')');
    await pg.evaluate(v => { Android._pcFeed(v).items.slice(0, 5).forEach(e => { Android._pc.prog[e.key] = { p: 0, d: 1200, done: true }; }); }, VANDAAG);
    ok(/Aflevering 58/.test(await next()), 'alle nieuwere gehoord: de oudere van dezelfde podcast (' + await txt('#ps-next') + ')');

    await pg.selectOption('#ps-na', 'nieuw'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._pc.na === 'nieuw' && JSON.parse(Android.podOverslaan()).naBinnen === 'nieuwer'), 'nieuwe afleveringen: bewaard als "nieuw"');
    ok(/Aflevering 64 <b>nieuw<\/b> · Tech in 20 minuten/.test(await next()), 'alle nieuwere gehoord: de nieuwste van een andere podcast (' + await txt('#ps-next') + ')');
    await pg.evaluate(() => { Android._pc.prog = {}; });
    ok(/Aflevering 60/.test(await next()), 'eerst de nieuwere van dezelfde podcast (' + await txt('#ps-next') + ')');

    await pg.selectOption('#ps-na', 'ander'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._pc.na === 'nieuw' && Android._ov.naBinnen === 'niet') && await pg.inputValue('#ps-na') === 'ander', 'meteen een andere podcast: bewaard als "nieuw", niet in dezelfde podcast');
    ok(/Aflevering 64 <b>nieuw<\/b> · Tech in 20 minuten/.test(await next()), 'meteen de nieuwste van een andere podcast (' + await txt('#ps-next') + ')');
    ok(/meteen de nieuwste aflevering die je nog niet hoorde van een andere podcast/.test(await txt('#ps-na-uitleg')), 'uitleg: ' + await txt('#ps-na-uitleg'));
    await pg.evaluate(() => { Android._pc.prog[Android._pcFeed('https://feeds.example.org/tech').items[0].key] = { p: 0, d: 1200, done: true }; });
    ok(/Aflevering 63 · Tech in 20 minuten/.test(await next()), 'de nieuwste die je nog niet hoorde (' + await txt('#ps-next') + ')');
    await pg.evaluate(() => { Android._pc.prog = {}; });

    // Per podcast een eigen volgorde
    const id = await pg.evaluate(() => Android._pc.subs[0].id);
    await pg.evaluate(() => { pdOpen(Android._pc.subs[0]); show('podskip'); }); await pg.waitForTimeout(250);
    ok(await pg.isVisible('#pk-na-binnen') && await pg.inputValue('#pk-na-binnen') === '', 'per podcast: standaard zoals bij alle podcasts');
    ok((await txt('#pk-na-binnen option:first-child')) === 'Zoals bij alle podcasts (Niet verder in dezelfde podcast)', 'per podcast: zegt hoe het voor alle podcasts staat');
    ok(!(await pg.$('#pk-na-vanzelf')), 'per podcast: geen schakelaar meer voor na een andere podcast');
    await pg.selectOption('#pk-na-binnen', 'nieuwer'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(i => JSON.stringify(JSON.parse(Android.podOverslaan()).per[i]), id) === '{"binnen":"nieuwer"}', 'per podcast: de eigen volgorde bewaard');
    await pg.evaluate(() => show('podsetspelen')); await pg.waitForTimeout(100);
    ok(/Aflevering 60/.test(await next()), 'deze podcast gaat toch verder in zichzelf (' + await txt('#ps-next') + ')');
    ok(/Eén podcast heeft hier een eigen instelling/.test(await txt('#ps-na-uitleg')), 'uitleg noemt de podcast met een eigen instelling');
    await pg.selectOption('#ps-na', 'podcast'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { pdOpen(Android._pc.subs[0]); show('podskip'); }); await pg.waitForTimeout(250);
    ok((await txt('#pk-na-binnen option:first-child')) === 'Zoals bij alle podcasts (De volgende nieuwere, in volgorde van verschijnen)', 'per podcast: volgt de keuze voor alle podcasts');
    await pg.selectOption('#pk-na-binnen', 'oudste'); await pg.waitForTimeout(80);
    await pg.evaluate(() => show('podsetspelen')); await pg.waitForTimeout(100);
    ok(/Aflevering 1\b/.test(await next()), 'per podcast vanaf de oudste: Aflevering 1 (' + await txt('#ps-next') + ')');

    // Niet vanzelf als hij ouder is dan een periode
    const jongste30 = await pg.evaluate(v => { const grens = Date.now() - 30 * 864e5; const l = Android._pcFeed(v).items.filter((e, i) => i !== 5 && e.date >= grens); return l[l.length - 1].title; }, VANDAAG);
    await pg.selectOption('#ps-na-oud', '30'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._ov.naOudDagen === 30) && (await next()).includes(jongste30 + ' ·') && /ouder dan 1 maand/.test(await txt('#ps-na-uitleg')), 'niet ouder dan een maand: ' + jongste30 + ' (' + await txt('#ps-next') + ')');
    await pg.selectOption('#ps-na-oud', '0'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { pdOpen(Android._pc.subs[0]); show('podskip'); }); await pg.waitForTimeout(250);
    await pg.selectOption('#pk-na-binnen', ''); await pg.waitForTimeout(80);
    ok(await pg.evaluate(i => !JSON.parse(Android.podOverslaan()).per[i], id), 'per podcast weer zoals bij alle podcasts: niets apart bewaard');

    // Het overzicht en de assistent
    await pg.evaluate(() => show('podset')); await pg.waitForTimeout(100);
    ok((await txt('#ps-sum-spelen')).startsWith('Na een aflevering verder met Hierna of dezelfde podcast'), 'overzicht: ' + await txt('#ps-sum-spelen'));
    ok(await pg.evaluate(() => { const r = SET_REG.find(x => x.id === 'podcast.na'); return r.set('ander') === '' && Android._pc.na === 'nieuw' && Android._ov.naBinnen === 'niet' && r.get() === 'ander'; }), 'register: meteen een andere podcast');
    ok((await txt('#ps-sum-spelen')).startsWith('Na een aflevering verder met Hierna of een andere podcast'), 'overzicht: ' + await txt('#ps-sum-spelen'));
    ok(await pg.evaluate(() => { const r = SET_REG.find(x => x.id === 'podcast.na'); return r.set('nieuw') === '' && Android._ov.naBinnen === 'nieuwer' && r.get() === 'nieuw'; }), 'register: nieuwe afleveringen gaat weer eerst in dezelfde podcast');
    ok(await pg.evaluate(() => SET_REG.find(x => x.id === 'podcast.naoud').set('90') === '' && Android._ov.naOudDagen === 90), 'register: de grens');
    ok(await pg.evaluate(() => ['podcast.nabinnen', 'podcast.naandere', 'podcast.naoffline'].every(i => !SET_REG.some(x => x.id === i))), 'register: geen keuzes meer die weg zijn');
    await pg.evaluate(() => show('podsetspelen')); await pg.waitForTimeout(100);
    await pg.selectOption('#ps-na', 'stop'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._pc.na === 'stop') && !(await pg.isVisible('#ps-na-oud')), 'stoppen: de grens gaat weg');

    // Engels
    await pg.selectOption('#ps-na', 'ander'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { rgSave({ lang: 'en' }); show('podsetspelen'); }); await pg.waitForTimeout(250);
    ok((await txt('#ps-na-uitleg')).startsWith('First Up next; if that is empty, straight away the newest episode'), 'Engels: ' + await txt('#ps-na-uitleg'));
    await pg.evaluate(() => rgSave({ lang: 'nl' }));
    await pg.close();
  }

  // Een oudere app (zonder naBinnen): de vier vaste keuzes, zonder grens of keuze per podcast
  const oud = await b.newPage({ viewport: { width: 390, height: 844 } });
  oud.on('pageerror', e => errs.push(e.message));
  await oud.goto(URL); await oud.waitForTimeout(300);
  await oud.evaluate(() => { const o = Android.podOverslaan.bind(Android); Android.podOverslaan = () => { const v = JSON.parse(o()); ['naBinnen', 'naOudDagen'].forEach(k => delete v[k]); return JSON.stringify(v); }; Android.podNaSet('nieuw', true); show('podsetspelen'); });
  await oud.waitForTimeout(150);
  ok(JSON.stringify(await oud.$$eval('#ps-na option', o => o.map(x => x.value))) === '["stop","hierna","podcast","nieuw"]' && await oud.inputValue('#ps-na') === 'nieuw', 'oudere app: de vier vaste keuzes');
  ok(!(await oud.isVisible('#ps-na-oud')), 'oudere app: geen grens');
  ok(await oud.evaluate(() => SET_REG.find(x => x.id === 'podcast.na').set('ander') === 'Dat kan pas met de nieuwe app' && Android._pc.na === 'nieuw'), 'oudere app: de assistent kan "meteen een andere podcast" niet zetten');
  await oud.evaluate(() => { pdOpen(Android._pc.top[0]); show('podskip'); }); await oud.waitForTimeout(250);
  ok(!(await oud.isVisible('#pk-na-binnen')), 'oudere app: per podcast ook niet');
  await oud.close();
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
