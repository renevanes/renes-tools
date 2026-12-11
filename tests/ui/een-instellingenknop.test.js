// Eén knop Instellingen in de kop (wens van Rene, 04-12-2026: "twee type instellingenmenu's"): naast de zon alleen de
// schuifjes, geen ⋯ ernaast. Wat in ⋯ stond, staat nu op een vaste plek: Podcasts → Instellingen → Abonnementen
// (Spotify, importeren, exporteren), een podcast → Instellingen van deze podcast (ook vastzetten, delen, volgen en
// vanzelf downloaden), Nieuws (Alles als gelezen markeren boven de lijst, bronnen overzetten bij Instellingen),
// Toiletten (Plek toevoegen onder de lijst). Het menu ⋯ van de speler is in groepen ingedeeld.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const kop = (pg, s) => pg.evaluate(s => [...document.querySelectorAll('#s-' + s + ' > .hdr .icon-btn:not(.nav-home):not(.nav-meld)')].filter(x => !x.hidden).map(x => x.id).join(','), s);
  const groepen = pg => pg.evaluate(() => [...document.querySelectorAll('#sheet-acts > [role=group]')].map(g => ({ kop: g.querySelector('.sheet-kop').textContent, items: [...g.querySelectorAll('button')].map(x => x.textContent) })));
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);

    // In elke kop met schuifjes: geen ⋯ ernaast
    await pg.evaluate(() => show('podcasts')); await pg.waitForTimeout(200);
    ok((await kop(pg, 'podcasts')) === 'pc-thema,pc-set-btn', scheme + ': Podcasts: zon en schuifjes: ' + await kop(pg, 'podcasts'));
    ok(await pg.evaluate(() => !document.querySelector('#s-podcasts [data-icon="more"]') && typeof pcMenu === 'undefined'), scheme + ': Podcasts: het menu ⋯ is weg');
    for (const s of ['nieuws', 'pakketten', 'wc']) {
      await pg.evaluate(s => show(s), s); await pg.waitForTimeout(150);
      const k = await kop(pg, s);
      ok(await pg.evaluate(s => !!document.querySelector('#s-' + s + ' > .hdr .hset') && !document.querySelector('#s-' + s + ' > .hdr [data-icon="more"]'), s), scheme + ': ' + s + ': schuifjes en geen ⋯: ' + k);
    }
    ok(await pg.evaluate(() => ![...document.querySelectorAll('.screen .hint, .screen .note, .screen .help-body')].some(e => /⋯ → Overslaan/.test(e.textContent))), scheme + ': geen verwijzing meer naar het oude menu ⋯ → Overslaan');
    ok(await pg.evaluate(() => typeof nwMenu === 'undefined' && typeof paMenu === 'undefined' && typeof wcMenu === 'undefined'), scheme + ': de oude menu\'s van Nieuws, Pakketten en Toiletten zijn weg');

    // Abonnementen (vanuit Instellingen van Podcasts)
    await pg.evaluate(() => { show('home'); show('podcasts'); }); await pg.waitForTimeout(150);
    await pg.click('#pc-set-btn'); await pg.waitForTimeout(200);
    ok(/Je volgt nog geen podcasts/.test(await pg.textContent('#ps-sum-abo')), scheme + ': rij Abonnementen: ' + await pg.textContent('#ps-sum-abo'));
    await pg.click('#ps-r-abo'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podsetabo'), scheme + ': Abonnementen opent');
    ok(await pg.isVisible('#psa-spotify') && await pg.isVisible('#psa-import') && !(await pg.isVisible('#psa-export')), scheme + ': Spotify en importeren; exporteren pas als je iets volgt');
    await pg.evaluate(() => { const A = Android._pc; A.subs = [Object.assign({ fresh: 0 }, A.top[0]), Object.assign({ fresh: 0 }, A.top[1])]; psRender(); });
    ok(await pg.isVisible('#psa-export') && /^Je volgt 2 podcasts/.test(await pg.textContent('#psa-stand')), scheme + ': met podcasts: exporteren en de stand: ' + await pg.textContent('#psa-stand'));
    await pg.evaluate(() => { window._isPlay = isPlay; isPlay = () => true; psAboRender(); });
    ok(!(await pg.isVisible('#psa-spotify')) && await pg.evaluate(() => $('#psa-help-spotify').hidden), scheme + ': Play-versie: geen Spotify, ook niet in de uitleg');
    await pg.evaluate(() => { isPlay = window._isPlay; psAboRender(); });
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podset') && /Je volgt 2 podcasts/.test(await pg.textContent('#ps-sum-abo')), scheme + ': terug naar Instellingen van Podcasts, met het aantal');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podcasts') && await pg.isVisible('#pc-refresh'), scheme + ': Bijwerken (↻) staat op Luisteren');

    // Een podcast: verversen in de kop, de schuifjes openen Instellingen van deze podcast
    await pg.evaluate(() => pdOpen(Android._pc.subs[0])); await pg.waitForTimeout(250);
    ok((await kop(pg, 'podcast')) === 'pd-thema,pd-ververs,pd-set', scheme + ': podcast: zon, verversen en schuifjes: ' + await kop(pg, 'podcast'));
    await pg.click('#pd-set'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podskip') && (await pg.textContent('#s-podskip h1')) === 'Instellingen van deze podcast', scheme + ': Instellingen van deze podcast');
    ok(await pg.opScherm('#pk-dl-k') && await pg.opScherm('#pk-pin') && await pg.opScherm('#pk-volg') && await pg.opScherm('#pk-reclame-k'), scheme + ': downloaden, vastzetten, volgen en reclame op één scherm');
    const dl0 = await pg.getAttribute('#pk-dl', 'aria-checked');
    await pg.click('#pk-dl'); await pg.waitForTimeout(150);
    ok((await pg.getAttribute('#pk-dl', 'aria-checked')) !== dl0, scheme + ': vanzelf downloaden om te zetten');
    await pg.click('#pk-dl'); await pg.waitForTimeout(150);
    // Een oudere app zonder overslaan: alleen wat wel kan
    await pg.evaluate(() => { window._po = Android.podOverslaan; Android.podOverslaan = undefined; pkRender(); });
    ok(!(await pg.opScherm('#pk-reclame-k')) && await pg.opScherm('#pk-dl-k') && await pg.opScherm('#pk-pin'), scheme + ': oudere app: geen reclamekaarten, wel downloaden en vastzetten');
    await pg.evaluate(() => { Android.podOverslaan = window._po; pkRender(); });
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podcast'), scheme + ': terug naar de podcast');

    // Het menu ⋯ van de speler: Deze aflevering en Speler, en de weg naar Instellingen van Podcasts
    await pg.evaluate(() => { show('podcasts'); const r = pcNew[0] || { ep: pdFeed.items[0], pod: pdFeed.pod }; pcPlayEp(r.ep, r.pod); Android.podResume(); pcPoll(false); plOpen(); });
    await pg.waitForTimeout(300);
    await pg.evaluate(() => plMenu()); await pg.waitForTimeout(100);
    let g = await groepen(pg);
    ok(g.length === 2 && g[0].kop === 'Deze aflevering' && g[1].kop === 'Speler', scheme + ': speler: twee groepen: ' + g.map(x => x.kop).join(','));
    ok(g[0] && g[0].items.includes('Stoppen') && g[0].items.includes('Delen') && g[1].items.includes('Licht en donker') && g[1].items[g[1].items.length - 1] === 'Instellingen van Podcasts', scheme + ': indeling: ' + JSON.stringify(g));
    await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts button')].find(x => x.textContent === 'Instellingen van Podcasts').click());
    await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => current === 'podset' && !plIsOpen), scheme + ': naar Instellingen van Podcasts, de speler dicht');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podcasts'), scheme + ': terug naar het scherm onder de speler');
    // Klaargezet (nog niet afgespeeld)
    await pg.evaluate(() => { const r = pcNew[1] || pcNew[0]; plVoorbeeld(Object.assign({}, r.ep, { key: 'vb-' + r.ep.key }), r.pod); }); await pg.waitForTimeout(200);
    await pg.evaluate(() => plMenu()); await pg.waitForTimeout(100);
    g = await groepen(pg);
    ok(g.length === 2 && g[0].kop === 'Deze aflevering' && g[0].items.includes('Beschrijving') && g[1].items.includes('Instellingen van Podcasts'), scheme + ': klaargezet: zelfde groepen: ' + JSON.stringify(g));
    await pg.evaluate(() => { closeSheet(); plClose(); Android.podStop(); pcPoll(false); });
    // Radio
    await pg.evaluate(() => { const st = rdJson(Android.radioFavorites(), [])[0] || { name: 'Testzender', url: 'https://stream.example.org/a' }; Android.radioPlay(JSON.stringify(st)); plHintSrc('radio'); });
    await pg.waitForTimeout(800);
    await pg.evaluate(() => { rdPollOnce(true); plOpen(); plMenu(); }); await pg.waitForTimeout(150);
    g = await groepen(pg);
    ok(g.length === 2 && g[0].kop === 'Deze zender' && g[0].items.includes('Stoppen') && g[1].kop === 'Speler' && g[1].items.includes('Licht en donker'), scheme + ': radio: Deze zender en Speler: ' + JSON.stringify(g));
    await pg.evaluate(() => { closeSheet(); plClose(); Android.radioStop && Android.radioStop(); });
    // Een kopje zonder keuzes erna verschijnt niet
    await pg.evaluate(() => openSheet('Proef', '', [{ kop: 'Leeg' }, { kop: 'Vol' }, ['Een', () => {}]]));
    g = await groepen(pg);
    ok(g.length === 1 && g[0].kop === 'Vol' && g[0].items.join() === 'Een', scheme + ': kopje zonder keuzes valt weg');
    await pg.evaluate(() => closeSheet());

    // Nieuws: Alles als gelezen markeren staat boven de lijst
    await pg.evaluate(() => show('nieuws')); await pg.waitForTimeout(250);
    ok(await pg.isVisible('#nw-allesgelezen') && /ongelezen/.test(await pg.textContent('.nw-kop span')), scheme + ': Nieuws: ongelezen en Alles als gelezen markeren');
    await pg.click('#nw-allesgelezen'); await pg.waitForTimeout(200);
    ok(!(await pg.isVisible('#nw-allesgelezen')), scheme + ': alles gelezen: de regel verdwijnt');
    await pg.click('#nw-set-btn'); await pg.waitForTimeout(200); await pg.click('#nws-tab-over'); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#nws-import') && await pg.isVisible('#nws-export'), scheme + ': Instellingen van Nieuws: bronnen overzetten');

    // Toiletten: Plek toevoegen onder de lijst, pas met een plek om te zoeken
    await pg.evaluate(() => show('wc')); await pg.waitForTimeout(400);
    const wcPlek = await pg.evaluate(() => !!wcPunt);
    ok((await pg.isVisible('#wc-toevoeg')) === wcPlek, scheme + ': Toiletten: Plek toevoegen ' + (wcPlek ? 'zichtbaar' : 'verborgen zonder plek'));

    // Engels
    await pg.evaluate(() => { rgSave({ lang: 'en' }); show('podset'); }); await pg.waitForTimeout(250);
    ok((await pg.textContent('#ps-r-abo b')) === 'Subscriptions' && /^You follow 2 podcasts/.test(await pg.textContent('#ps-sum-abo')), scheme + ': Engels: ' + await pg.textContent('#ps-sum-abo'));
    await pg.evaluate(() => { pdOpen(Android._pc.subs[0]); show('podskip'); }); await pg.waitForTimeout(200);
    ok((await pg.textContent('#s-podskip h1')) === 'Settings for this podcast', scheme + ': Engels: ' + await pg.textContent('#s-podskip h1'));
    await pg.evaluate(() => rgSave({ lang: 'nl' }));
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
