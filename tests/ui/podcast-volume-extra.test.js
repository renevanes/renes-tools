// Meer controle over het volume (wens van Rene, 17-12-2026): elke podcast zijn eigen volume (Geluid) en een hoogste volume
// voor de avond (Avond en slapen), de melding als een podcast zijn eigen volume krijgt,
// het register van de assistent, en een oudere app zonder deze functies (kaarten weg).
const { chromium } = require('playwright');
const path = require('path');
const URL = 'file://' + path.join(__dirname, 'ui', 'index.html');
(async () => {
  const b = await chromium.launch();
  const errs = [];
  const ok = (c, m) => { if (!c) errs.push('mislukt: ' + m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(URL); await pg.waitForTimeout(300);
    const txt = async sel => (await pg.textContent(sel)).replace(/\s+/g, ' ').trim();
    const schuif = async (sel, plek) => { await pg.$eval(sel, (r, v) => { r.value = String(v); r.dispatchEvent(new Event('input')); r.dispatchEvent(new Event('change')); }, plek); await pg.waitForTimeout(80); };

    // Volume per podcast op Geluid: standaard uit
    await pg.evaluate(() => show('podsetvolume')); await pg.waitForTimeout(200);
    ok(await pg.isVisible('#ps-pvk') && await pg.getAttribute('#ps-pv', 'aria-checked') === 'false', 'volume per podcast: kaart, standaard uit');
    ok((await txt('#ps-pv-u')).startsWith('Uit'), 'uit: uitleg');
    await pg.click('#ps-pv'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._pv.aan === true) && await pg.getAttribute('#ps-pv', 'aria-checked') === 'true', 'aanzetten bewaard');
    ok((await txt('#ps-pv-u')).includes('Nog geen podcast') && !(await pg.isVisible('#ps-pv-weg')), 'nog niets bewaard: geen knop vergeten');
    await pg.evaluate(() => { Android._pv.aantal = 3; psVolRender(); });
    ok((await txt('#ps-pv-u')).includes('3 podcasts hebben een eigen volume') && await pg.isVisible('#ps-pv-weg'), 'aantal en knop vergeten');
    await pg.click('#ps-pv-weg'); await pg.waitForTimeout(150);
    await pg.click('#modal-ok').catch(() => {}); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._pv.aantal === 0), 'na een vraag vergeten');

    // Hoogste volume 's avonds op Avond en slapen (tabblad Zacht)
    await pg.evaluate(() => show('podsetavond')); await pg.waitForTimeout(200);
    await pg.evaluate(() => uiOpenTo($('#ps-avmax'))); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#ps-avmax') && (await txt('#ps-avmax-t')) === 'Geen grens', 'standaard geen grens');
    await schuif('#ps-avmax-pct', 6);
    ok(await pg.evaluate(() => Android._pv.avondMax === 30) && (await txt('#ps-avmax-t')) === 'Niet harder dan 30% van het hoogste volume', 'grens bewaard (' + await txt('#ps-avmax-t') + ')');

    // Melding als een podcast zijn eigen volume krijgt
    await pg.evaluate(() => { pcMeldT = 1; pcMeldKort({ meld: { wat: 'podvol', t: Date.now() } }); }); await pg.waitForTimeout(80);
    ok((await txt('#toast')) === 'Het volume van deze podcast', 'melding: eigen volume van de podcast');

    // De assistent kan ze ook zetten
    const r = await pg.evaluate(() => { const e = setAll().find(x => x.id === 'podcast.avondmax'), p = setAll().find(x => x.id === 'podcast.volperpod');
      return { a: e.set('50'), na: Android._pv.avondMax, p: p.set('uit'), pa: Android._pv.aan }; });
    ok(r.a === '' && r.na === 50 && r.p === '' && r.pa === false, 'register: ' + JSON.stringify(r));

    // Oudere app: geen kaarten
    const oud = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    oud.on('pageerror', e => errs.push(e.message));
    await oud.goto(URL); await oud.waitForTimeout(300);
    await oud.evaluate(() => { delete Android.podVolume; show('podsetvolume'); }); await oud.waitForTimeout(150);
    ok(!(await oud.isVisible('#ps-pvk')), 'oudere app: geen kaart volume per podcast');
    await oud.evaluate(() => show('podsetavond')); await oud.waitForTimeout(150);
    ok(await oud.evaluate(() => $('#ps-avmax').hidden), 'oudere app: geen hoogste volume');
    await oud.close();
    await pg.close();
  }
  console.log('errors', errs);
  await b.close();
  if (errs.length) process.exitCode = 1;
})().catch(e => { console.error(e); process.exit(1); });
