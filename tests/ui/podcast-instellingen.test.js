// Instellingen van Podcasts (wens van Rene, 04-12-2026: niet één lange lijst): een overzicht met een rij per onderwerp
// (Weergave, Speler indelen, Afspelen, Reclame overslaan, Geluid, Avond en slapen, Downloaden en bijwerken, Abonnementen; indeling van 06-12-2026)
// en de stand eronder; elk onderwerp een eigen scherm.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const URL = 'file://' + require('path').join(__dirname, 'ui', 'index.html');
  const RIJEN = [['ps-r-weergave', 'podsetweergave', 'Weergave', '#pw-nieuw'], ['ps-r-spelen', 'podsetspelen', 'Afspelen', '#ps-na'], ['ps-r-reclame', 'podsetreclame', 'Reclame overslaan', '#ps-reclame'],
    ['ps-r-volume', 'podsetvolume', 'Geluid', '#ps-gelijk-st'], ['ps-r-avond', 'podsetavond', 'Avond en slapen', '#ps-slt-min'],
    ['ps-r-dl', 'podsetdl', 'Downloaden en bijwerken', '#ps-wifi'], ['ps-r-abo', 'podsetabo', 'Abonnementen', '#psa-import']];
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(URL); await pg.waitForTimeout(300);
    const txt = async sel => ((await pg.textContent(sel)) || '').replace(/\s+/g, ' ').trim();

    // Het overzicht: acht rijen, elk met de stand, en alles past op één scherm
    await pg.evaluate(() => show('podcasts')); await pg.waitForTimeout(200);
    await pg.click('#pc-set-btn'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podset'), 'schuifjes: het overzicht opent');
    const rijen = await pg.$$eval('#ps-hub .strow', x => x.filter(e => e.checkVisibility()).map(e => e.id));
    ok(JSON.stringify(rijen) === JSON.stringify([RIJEN[0][0], 'ps-r-indeling', ...RIJEN.slice(1).map(r => r[0])]), 'acht rijen in vaste volgorde: ' + rijen.join(', '));
    ok((await txt('#ps-r-indeling small')) === 'Standaard', 'Speler indelen: de stand (het indelen zelf: speler-indelen.test.js)');
    for (const [id] of RIJEN) ok((await txt('#' + id + ' small')).length > 0, id + ': de stand staat eronder (' + await txt('#' + id + ' small') + ')');
    const onder = await pg.evaluate(() => [...document.querySelectorAll('#s-podset main > *')].pop().getBoundingClientRect().bottom);
    ok(onder <= 844, 'het overzicht past op één scherm (' + Math.round(onder) + ' px)');
    ok(!(await pg.isVisible('#ps-na')) && !(await pg.isVisible('#ps-wifi')), 'op het overzicht zelf geen losse instellingen');
    ok(await pg.isVisible('#ps-hub-hint'), 'uitleg over per podcast instellen');
    const kleinste = await pg.$$eval('#ps-hub .strow', x => Math.min(...x.map(e => e.getBoundingClientRect().height)));
    ok(kleinste >= 44, 'rijen minstens 44 px hoog: ' + kleinste);

    // Elke rij opent zijn eigen scherm; terug gaat naar het overzicht
    for (const [id, scr, titel, veld] of RIJEN) {
      await pg.click('#' + id); await pg.waitForTimeout(150);
      ok(await pg.evaluate(s => current === s, scr), id + ' → ' + scr);
      ok((await txt('#s-' + scr + ' .hdr h1')) === titel, scr + ': titel ' + titel);
      ok(await pg.opScherm(veld), scr + ': de instelling ' + veld + ' staat erop');
      await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
      ok(await pg.evaluate(() => current === 'podset'), scr + ': terug naar het overzicht');
    }
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podcasts'), 'van het overzicht terug naar Podcasts');

    // De stand op het overzicht volgt wat je instelt
    await pg.evaluate(() => show('podset')); await pg.waitForTimeout(150);
    ok(/^Vanzelf downloaden: de afgelopen 2 weken · Alleen via wifi/.test(await txt('#ps-sum-dl')), 'Downloaden: ' + await txt('#ps-sum-dl'));
    ok((await txt('#ps-sum-reclame')) === 'Aan', 'Reclame overslaan zonder podcasts: ' + await txt('#ps-sum-reclame'));
    await pg.evaluate(() => { Android._pc.subs = [Object.assign({}, Android._pc.top[0]), Object.assign({}, Android._pc.top[1])]; show('podset'); });
    await pg.waitForTimeout(150);
    ok(/^Aan · werkt bij \d van de 2 podcasts$/.test(await txt('#ps-sum-reclame')), 'Reclame overslaan: ' + await txt('#ps-sum-reclame'));
    await pg.evaluate(() => { Android._pc.subs[1].hsOnbekend = true; show('podset'); });
    await pg.waitForTimeout(150);
    ok(/^Aan · werkt bij \d van de 1 podcasts waarvan het bekend is$/.test(await txt('#ps-sum-reclame')), 'Reclame overslaan, deels onbekend: ' + await txt('#ps-sum-reclame'));
    await pg.evaluate(() => { Android._pc.subs = []; show('podset'); });
    ok(/Volume gelijk houden: Gemiddeld/.test(await txt('#ps-sum-volume')) && !/Zacht beginnen/.test(await txt('#ps-sum-volume')), 'Geluid: ' + await txt('#ps-sum-volume'));
    ok(/^Zacht beginnen 's avonds · .*Gemist: vragen$/.test(await txt('#ps-sum-avond')), 'Avond en slapen: ' + await txt('#ps-sum-avond'));
    await pg.click('#ps-r-dl'); await pg.waitForTimeout(150);
    await pg.click('#ps-wifi'); await pg.click('#ps-periode'); await pg.waitForTimeout(80);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(/^Vanzelf downloaden uit · Ook via mobiele data/.test(await txt('#ps-sum-dl')), 'Downloaden na wijzigen: ' + await txt('#ps-sum-dl'));
    await pg.click('#ps-r-dl'); await pg.waitForTimeout(150);
    await pg.click('#ps-wifi'); await pg.click('#ps-periode'); await pg.waitForTimeout(80);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    await pg.click('#ps-r-spelen'); await pg.waitForTimeout(150);
    await pg.selectOption('#ps-na', 'stop'); await pg.selectOption('#ps-spoel-terug', '10'); await pg.waitForTimeout(80);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok((await txt('#ps-sum-spelen')) === 'Stopt na elke aflevering · Spoelen 10 s terug, 30 s vooruit', 'Afspelen na wijzigen: ' + await txt('#ps-sum-spelen'));
    await pg.evaluate(() => { Android.podNaSet('podcast', true); psEigenZet({ spoelTerug: 15 }); });
    await pg.click('#ps-r-reclame'); await pg.waitForTimeout(150);
    await pg.click('#ps-reclame'); await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok((await txt('#ps-sum-reclame')) === 'Uit', 'Reclame overslaan uit: ' + await txt('#ps-sum-reclame'));
    await pg.evaluate(() => { Android._ov.reclame = true; });

    // Terwijl het overzicht open staat: een download klaar of iets om na te kijken bij Avond en slapen = de stand volgt
    await pg.evaluate(() => { show('podset'); Android._dl.list = [{ key: 'k1', ep: { key: 'k1', title: 'A' }, pod: { title: 'P' }, t: Date.now(), state: 'done', bytes: 4e7, total: 4e7 }]; onPodDl(); });
    await pg.waitForTimeout(100);
    ok(/ · Eén aflevering op je telefoon$/.test(await txt('#ps-sum-dl')), 'download klaar: het overzicht volgt (' + await txt('#ps-sum-dl') + ')');
    await pg.evaluate(() => { Android._dl.list = []; onPodDl(); });
    const min = 60000, nu = Date.now();
    await pg.evaluate(r => { Android._slp.lijst = r; slpNa(); }, [1, 2].map(n => ({ key: 'e00000000000000' + n, van: 20 * min, d: 60 * min, t: nu - n * min, sessie: 1, st: 'open', auto: false, gezien: false,
      ep: { key: 'e00000000000000' + n, title: 'Aflevering ' + n, url: 'https://example.org/' + n + '.mp3', dur: 3600 }, pod: { id: 'p1', title: 'Nieuws van Vandaag' } })));
    await pg.waitForTimeout(100);
    ok(/ · Gemist: vragen · 2 afleveringen om na te kijken$/.test(await txt('#ps-sum-avond')), 'Avond en slapen met open regels: ' + await txt('#ps-sum-avond'));
    await pg.evaluate(() => { Android._slp.lijst = []; slpNa(); });

    // Via de assistent (register): de instelling opent op het scherm waar hij staat
    const paden = await pg.evaluate(() => ['podcast.wifi', 'podcast.tik', 'podcast.gelijk', 'podcast.slaapterug', 'podcast.reclame'].map(id => setPath(SET_REG.find(x => x.id === id).scr)));
    ok(JSON.stringify(paden) === JSON.stringify(['Downloaden en bijwerken', 'Weergave', 'Geluid', 'Avond en slapen', 'Reclame overslaan'].map(s => 'Podcasts → Instellingen van Podcasts → ' + s)), 'register: de weg erheen ' + paden.join(' | '));
    await pg.evaluate(() => { show('podcasts'); setOpen('podcast.zacht'); }); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => current === 'podsetavond') && await pg.isVisible('#ps-zacht'), 'register: Zacht beginnen opent bij Avond en slapen');
    ok(await pg.evaluate(() => SET_REG.find(x => x.id === 'podcast.wifi').set('aan') === '' && JSON.parse(Android.podDlPrefs()).wifiOnly === true), 'register: instellen werkt nog');

    // Engels
    await pg.evaluate(() => { rgSave({ lang: 'en' }); show('podset'); }); await pg.waitForTimeout(250);
    ok(/^Automatic downloads: the last 2 weeks · Wi-Fi only/.test(await txt('#ps-sum-dl')), 'Engels: ' + await txt('#ps-sum-dl'));
    ok(/^After an episode, continues with Up next or the same podcast · Skip 15 s back, 30 s forward$/.test(await txt('#ps-sum-spelen')), 'Engels: ' + await txt('#ps-sum-spelen'));
    ok((await txt('#ps-r-volume b')) === 'Sound' && (await txt('#ps-r-avond b')) === 'Evening and sleep', 'Engels: de namen van de rijen');
    await pg.evaluate(() => rgSave({ lang: 'nl' }));
    await pg.close();

    // Een oudere app: een onderwerp waar die niets van kan, staat er niet bij
    const oud = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    oud.on('pageerror', e => errs.push(e.message));
    await oud.goto(URL); await oud.waitForTimeout(300);
    await oud.evaluate(() => { ['podOverslaan', 'podSlaap', 'podZacht', 'podGelijkInfo', 'fijnVolume'].forEach(k => delete Android[k]); const dl = Android.podDlPrefs.bind(Android); Android.podDlPrefs = () => { const p = JSON.parse(dl()); delete p.bijwerkenUur; return JSON.stringify(p); }; pgInfoCache = null; show('podset'); });
    await oud.waitForTimeout(200);
    const zicht = await oud.$$eval('#ps-hub .strow', x => x.filter(e => e.checkVisibility()).map(e => e.id));
    ok(JSON.stringify(zicht) === '["ps-r-weergave","ps-r-indeling","ps-r-spelen","ps-r-avond","ps-r-dl","ps-r-abo"]', 'oudere app: alleen Weergave en Speler indelen (alleen de interface), Afspelen, Avond en slapen (de slaaptimer), Downloaden en Abonnementen (' + zicht.join(', ') + ')');
    ok(await oud.evaluate(() => ['#ps-spoel', '#ps-pauze', '#ps-meld-rij', '#ps-bw-achter-k'].every(s => $(s).hidden)), 'oudere app: geen spoelknoppen, pauze, meldingen of bijwerken op de achtergrond');
    ok(!(await oud.isVisible('#ps-hub-hint')), 'oudere app: geen verwijzing naar Instellingen van deze podcast');
    await oud.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
