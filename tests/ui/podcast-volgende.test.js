// Podcasts: welke aflevering er vanzelf komt na een afgelopen aflevering (wens van Rene, 06-12-2026): in dezelfde podcast
// de volgende nieuwere, de nieuwste, de vorige of vanaf de oudste; daarna een andere podcast (de nieuwste, eerst wat je half
// beluisterde, de volgende in de rij of willekeurig); grenzen (niet te oud, zonder internet alleen gedownload) en per podcast.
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

    await pg.evaluate(() => {
      Android._pc.subs = [Object.assign({ fresh: 0 }, Android._pc.top[0]), Object.assign({ fresh: 0 }, Android._pc.top[1])];
      const f = Android._pcFeed('https://feeds.example.org/vandaag'); Android.podPlay(JSON.stringify({ ep: f.items[5], pod: f.pod }));
      show('podsetspelen');
    });
    await pg.waitForTimeout(150);

    // De stap: drie keuzes; "vanzelf verder" toont welke aflevering en welke podcast
    ok(JSON.stringify(await pg.$$eval('#ps-na option', o => o.map(x => x.value))) === '["stop","hierna","verder"]', 'na een aflevering: Stoppen, Hierna of vanzelf verder');
    ok(await pg.isVisible('#ps-na-binnen') && await pg.isVisible('#ps-na-andere') && await pg.isVisible('#ps-na-oud') && await pg.isVisible('#ps-na-offline'), 'vanzelf verder: in dezelfde podcast, een andere podcast en de grenzen');
    ok(/Aflevering 60/.test(await next()), 'standaard de volgende nieuwere van dezelfde podcast (' + await txt('#ps-next') + ')');
    ok(/volgende nieuwere/.test(await txt('#ps-na-uitleg')) && /de oudere die je nog niet hoorde; daarna stopt hij/.test(await txt('#ps-na-uitleg')), 'uitleg: ' + await txt('#ps-na-uitleg'));

    // In dezelfde podcast
    await pg.selectOption('#ps-na-binnen', 'oudste'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._ov.naBinnen === 'oudste') && /Aflevering 1\b/.test(await next()), 'vanaf de oudste: Aflevering 1 (' + await txt('#ps-next') + ')');
    await pg.selectOption('#ps-na-binnen', 'nieuwste'); await pg.waitForTimeout(80);
    ok(/Aflevering 64/.test(await next()), 'meteen de nieuwste (' + await txt('#ps-next') + ')');
    await pg.evaluate(() => { Android._pc.prog[Android._pcFeed('https://feeds.example.org/vandaag').items[0].key] = { p: 0, d: 1200, done: true }; });
    ok(/Aflevering 63/.test(await next()), 'de nieuwste die je nog niet hoorde (' + await txt('#ps-next') + ')');
    await pg.selectOption('#ps-na-binnen', 'ouder'); await pg.waitForTimeout(80);
    ok(/Aflevering 58/.test(await next()), 'de vorige, oudere (' + await txt('#ps-next') + ')');
    await pg.selectOption('#ps-na-binnen', 'niet'); await pg.waitForTimeout(80);
    ok((await next()) === '' && /niet verder in dezelfde podcast/.test(await txt('#ps-na-uitleg')), 'niet in dezelfde podcast: niets');

    // Daarna een andere podcast
    await pg.selectOption('#ps-na-andere', 'nieuwste'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._pc.na === 'nieuw' && Android._ov.naAndere === 'nieuwste'), 'een andere podcast: bewaard als "nieuw"');
    ok(/Aflevering 64 <b>nieuw<\/b> · Tech in 20 minuten/.test(await next()), 'de nieuwste van een andere podcast (' + await txt('#ps-next') + ')');
    await pg.selectOption('#ps-na-andere', 'verder'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { const f = Android._pcFeed('https://feeds.example.org/tech'); Android._pc.recent = [{ ep: f.items[10], pod: f.pod, t: Date.now() }]; Android._pc.prog[f.items[10].key] = { p: 300, d: 1800 }; });
    ok(/Aflevering 54 · Tech in 20 minuten/.test(await next()), 'eerst wat je half beluisterd hebt (' + await txt('#ps-next') + ')');
    await pg.evaluate(() => { Android._pc.recent = []; });
    await pg.selectOption('#ps-na-andere', 'rij'); await pg.selectOption('#ps-na-binnen', 'nieuwer'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { const f = Android._pcFeed('https://feeds.example.org/vandaag'); f.items.slice(0, 5).forEach(e => { Android._pc.prog[e.key] = { p: 0, d: 1200, done: true }; }); });
    ok(/Aflevering 64 <b>nieuw<\/b> · Tech in 20 minuten/.test(await next()), 'alle nieuwere gehoord: de volgende podcast in de rij (' + await txt('#ps-next') + ')');
    await pg.selectOption('#ps-na-andere', 'willekeurig'); await pg.waitForTimeout(80);
    const w = await next();
    ok(/Tech in 20 minuten/.test(w) && w === await next(), 'willekeurig, en steeds dezelfde voor dezelfde aflevering (' + w + ')');
    ok((await txt('#ps-na-uitleg')).includes('willekeurige'), 'uitleg: willekeurig');

    // Grenzen
    await pg.selectOption('#ps-na-andere', 'rij'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { const ov = JSON.parse(Android.podOverslaan()); ov.per = { p2: { binnen: 'oudste' } }; Android.podOverslaanZet(JSON.stringify(ov)); });
    ok(/Aflevering 1 · Tech in 20 minuten/.test(await next()), 'per podcast: de volgende podcast vanaf zijn oudste (' + await txt('#ps-next') + ')');
    await pg.selectOption('#ps-na-oud', '30'); await pg.waitForTimeout(80);
    ok(/Aflevering 35 · Tech in 20 minuten/.test(await next()) && /ouder dan 1 maand/.test(await txt('#ps-na-uitleg')), 'niet ouder dan een maand (' + await txt('#ps-next') + ')');
    ok(/Eén podcast heeft hier een eigen instelling/.test(await txt('#ps-na-uitleg')), 'uitleg noemt de podcast met een eigen instelling');
    await pg.click('#ps-na-offline'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._ov.naOffline === true) && await pg.getAttribute('#ps-na-offline', 'aria-checked') === 'true', 'zonder internet alleen gedownload: aan');
    await pg.evaluate(() => { Android._pcOffline = true; });
    ok((await next()) === '', 'zonder internet en niets gedownload: niets');
    await pg.evaluate(() => { const e = Android._pcFeed('https://feeds.example.org/tech').items[3]; Android._dl.list = [{ key: e.key, ep: e, pod: { id: 'p2', title: 'Tech in 20 minuten' }, state: 'done', bytes: 1, total: 1, t: Date.now() }]; });
    ok(/Aflevering 61 · Tech in 20 minuten/.test(await next()), 'zonder internet: wat gedownload is (' + await txt('#ps-next') + ')');
    await pg.evaluate(() => { Android._pcOffline = false; Android._dl.list = []; });
    await pg.click('#ps-na-offline'); await pg.selectOption('#ps-na-oud', '0'); await pg.waitForTimeout(80);

    // Per podcast: welke aflevering na deze podcast, en niet vanzelf na een andere
    await pg.evaluate(() => { pdOpen(Android._pc.subs[1]); }); await pg.waitForTimeout(250);
    await pg.evaluate(() => show('podskip')); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#pk-na-binnen') && await pg.inputValue('#pk-na-binnen') === 'oudste', 'per podcast: de eigen keuze staat erop');
    ok((await txt('#pk-na-binnen option:first-child')) === 'Zoals bij alle podcasts (De volgende nieuwere, in volgorde van verschijnen)', 'per podcast: zegt hoe het voor alle podcasts staat');
    await pg.click('#pk-na-vanzelf'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => JSON.stringify(JSON.parse(Android.podOverslaan()).per.p2)) === '{"binnen":"oudste","vanzelf":false}', 'per podcast: niet vanzelf bewaard');
    ok((await txt('#pk-na-vanzelf-u')).includes('alleen als je hem zelf kiest'), 'uitleg bij niet vanzelf');
    await pg.evaluate(() => show('podsetspelen')); await pg.waitForTimeout(100);
    ok((await next()) === '', 'een podcast die niet vanzelf mag: komt niet na een andere');
    await pg.evaluate(() => { pdOpen(Android._pc.subs[1]); show('podskip'); }); await pg.waitForTimeout(250);
    await pg.click('#pk-na-vanzelf'); await pg.selectOption('#pk-na-binnen', ''); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !JSON.parse(Android.podOverslaan()).per.p2), 'per podcast weer zoals bij alle podcasts: niets apart bewaard');

    // Het overzicht en de assistent
    await pg.evaluate(() => show('podset')); await pg.waitForTimeout(100);
    ok((await txt('#ps-sum-spelen')).startsWith('Na een aflevering verder met Hierna, dezelfde podcast of de volgende podcast'), 'overzicht: ' + await txt('#ps-sum-spelen'));
    ok(await pg.evaluate(() => SET_REG.find(x => x.id === 'podcast.naandere').set('stop') === '' && Android._pc.na === 'podcast' && Android._ov.naAndere === 'rij'), 'register: geen andere podcast = alleen dezelfde podcast (de keuze blijft bewaard)');
    ok(await pg.evaluate(() => SET_REG.find(x => x.id === 'podcast.naandere').get() === 'stop' && SET_REG.find(x => x.id === 'podcast.naandere').set('willekeurig') === '' && Android._pc.na === 'nieuw'), 'register: een andere podcast kiezen zet hem aan');
    ok(await pg.evaluate(() => SET_REG.find(x => x.id === 'podcast.nabinnen').set('oudste') === '' && Android._ov.naBinnen === 'oudste' && SET_REG.find(x => x.id === 'podcast.naoud').set('90') === '' && Android._ov.naOudDagen === 90), 'register: in dezelfde podcast en de grens');
    await pg.evaluate(() => show('podsetspelen')); await pg.waitForTimeout(100);
    await pg.selectOption('#ps-na', 'stop'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._pc.na === 'stop') && !(await pg.isVisible('#ps-na-binnen')), 'stoppen: de keuzes voor vanzelf verder gaan weg');
    await pg.selectOption('#ps-na', 'verder'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._pc.na === 'podcast') && await pg.isVisible('#ps-na-binnen') && await pg.inputValue('#ps-na-binnen') === 'oudste', 'vanzelf verder: weer dezelfde podcast, de keuze voor binnen bleef');

    // Engels
    await pg.evaluate(() => { rgSave({ lang: 'en' }); show('podsetspelen'); }); await pg.waitForTimeout(250);
    ok((await txt('#ps-na-uitleg')).startsWith('First Up next; if that is empty, the oldest episode'), 'Engels: ' + await txt('#ps-na-uitleg'));
    await pg.evaluate(() => rgSave({ lang: 'nl' }));
    await pg.close();
  }

  // Een oudere app (zonder naBinnen): de vier vaste keuzes, zonder de nieuwe keuzelijsten
  const oud = await b.newPage({ viewport: { width: 390, height: 844 } });
  oud.on('pageerror', e => errs.push(e.message));
  await oud.goto(URL); await oud.waitForTimeout(300);
  await oud.evaluate(() => { const o = Android.podOverslaan.bind(Android); Android.podOverslaan = () => { const v = JSON.parse(o()); ['naBinnen', 'naAndere', 'naOudDagen', 'naOffline'].forEach(k => delete v[k]); return JSON.stringify(v); }; Android.podNaSet('nieuw', true); show('podsetspelen'); });
  await oud.waitForTimeout(150);
  ok(JSON.stringify(await oud.$$eval('#ps-na option', o => o.map(x => x.value))) === '["stop","hierna","podcast","nieuw"]' && await oud.inputValue('#ps-na') === 'nieuw', 'oudere app: de vier vaste keuzes');
  ok(!(await oud.isVisible('#ps-na-binnen')), 'oudere app: geen keuze welke aflevering');
  await oud.evaluate(() => { pdOpen(Android._pc.top[0]); show('podskip'); }); await oud.waitForTimeout(250);
  ok(!(await oud.isVisible('#pk-na-binnen')), 'oudere app: per podcast ook niet');
  await oud.close();
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
