// Podcasts: meer in te stellen (wens van Rene, 06-12-2026): spoelknoppen, verder na een pauze, bijwerken, een melding bij
// nieuwe afleveringen, de volgorde van de lijst en de standaardtijd van de slaaptimer; per podcast een eigen snelheid,
// spoelknoppen, melding en volgorde. Scherm 's avonds zacht staat ook bij Avond en slapen.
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
    const ov = () => pg.evaluate(() => JSON.parse(Android.podOverslaan()));

    // Afspelen: spoelknoppen en verder na een pauze
    await pg.evaluate(() => show('podsetspelen')); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#ps-spoel') && await pg.isVisible('#ps-pauze'), 'Afspelen: spoelknoppen en verder na een pauze');
    ok(await pg.inputValue('#ps-spoel-terug') === '15' && await pg.inputValue('#ps-spoel-vooruit') === '30', 'standaard 15 s terug en 30 s vooruit');
    ok(await pg.isDisabled('#ps-pauze-na') && (await txt('#ps-pauze-u')).includes('verder waar je was'), 'terug na een pauze staat standaard uit');
    await pg.selectOption('#ps-spoel-terug', '10'); await pg.selectOption('#ps-spoel-vooruit', '45'); await pg.waitForTimeout(80);
    ok(JSON.stringify([(await ov()).spoelTerug, (await ov()).spoelVooruit]) === '[10,45]', 'spoelknoppen bewaard');
    await pg.selectOption('#ps-pauze-terug', '5'); await pg.waitForTimeout(80);
    ok(!(await pg.isDisabled('#ps-pauze-na')) && /minstens 5 minuten begint de speler 5 seconden eerder/.test(await txt('#ps-pauze-u')), 'terug na een pauze: uitleg (' + await txt('#ps-pauze-u') + ')');
    await pg.selectOption('#ps-pauze-na', '0'); await pg.waitForTimeout(80);
    ok((await ov()).pauzeTerug === 5 && (await ov()).pauzeNa === 0 && (await txt('#ps-pauze-u')).startsWith('Na elke pauze'), 'na elke pauze: bewaard');
    ok(await pg.evaluate(() => { const st = pcSpoel(); return st.terug > 0 && st.vooruit > 0; }), 'de speler kent de spoelknoppen');

    // Downloaden en bijwerken: bij openen, op de achtergrond en de melding
    await pg.evaluate(() => show('podsetdl')); await pg.waitForTimeout(150);
    ok(await pg.inputValue('#ps-bw-open') === '180', 'bijwerken bij openen: standaard na 3 uur');
    await pg.selectOption('#ps-bw-open', '-1'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => store.get('podBijwerken') === -1), 'bijwerken alleen met ↻: bewaard');
    ok(await pg.isVisible('#ps-bw-achter') && (await txt('#ps-bw-u')).length > 0, 'op de achtergrond bijwerken: keuze met uitleg (' + await txt('#ps-bw-u') + ')');
    await pg.selectOption('#ps-bw-achter', '12'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => JSON.parse(Android.podDlPrefs()).bijwerkenUur === 12), 'op de achtergrond elke 12 uur: bewaard');
    ok(await pg.getAttribute('#ps-meld', 'aria-checked') === 'false', 'melding bij nieuwe afleveringen: standaard uit');
    await pg.click('#ps-meld'); await pg.waitForTimeout(80);
    ok((await ov()).melding === true && await pg.getAttribute('#ps-meld', 'aria-checked') === 'true', 'melding aan: bewaard');
    await pg.evaluate(() => show('podset')); await pg.waitForTimeout(100);
    ok(/Bijwerken met ↻ · Meldingen aan/.test(await txt('#ps-sum-dl')), 'overzicht: bijwerken en meldingen (' + await txt('#ps-sum-dl') + ')');
    ok((await txt('#ps-sum-spelen')).endsWith('Spoelen 10 s terug, 45 s vooruit'), 'overzicht: de spoelknoppen (' + await txt('#ps-sum-spelen') + ')');

    // Weergave: de volgorde van de lijst van een podcast
    await pg.evaluate(() => show('podsetweergave')); await pg.waitForTimeout(150);
    await pg.selectOption('#pw-lijst-volg', 'old'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => pwlVolg('p1') === 'old'), 'lijst: oudste eerst voor alle podcasts');

    // Instellingen van deze podcast: snelheid, spoelknoppen, melding en volgorde
    await pg.evaluate(() => { Android._pc.subs = [Object.assign({ fresh: 0 }, Android._pc.top[0]), Object.assign({ fresh: 0 }, Android._pc.top[1])]; pdOpen(Android._pc.subs[0]); }); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => pdSort === 'old'), 'de podcast opent in de volgorde voor alle podcasts');
    await pg.evaluate(() => show('podskip')); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#pk-spelen-k') && await pg.isVisible('#pk-meld'), 'per podcast: afspelen en melding');
    ok((await txt('#pk-meld option:first-child')) === 'Zoals bij alle podcasts (aan)', 'melding: zegt hoe het voor alle podcasts staat');
    ok((await txt('#pk-spoel-terug option:first-child')).includes('10 seconden'), 'spoelknop: de standaard van alle podcasts (' + await txt('#pk-spoel-terug option:first-child') + ')');
    await pg.selectOption('#pk-snel', '1.5'); await pg.selectOption('#pk-spoel-vooruit', '60'); await pg.selectOption('#pk-meld', '0'); await pg.waitForTimeout(80);
    const p1 = (await ov()).per.p1 || {};
    ok(p1.snelheid === 1.5 && p1.spoelVooruit === 60 && p1.melding === false && !('spoelTerug' in p1), 'per podcast bewaard: ' + JSON.stringify(p1));
    await pg.selectOption('#pk-lijst-volg', 'new'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => pwlVolg('p1') === 'new' && pwlVolg('p2') === 'old' && pdSort === 'new'), 'per podcast een eigen volgorde; de podcast zelf volgt meteen');
    await pg.selectOption('#pk-lijst-volg', ''); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => pwlVolg('p1') === 'old'), 'weer zoals bij alle podcasts');

    // Een tik op de melding van een nieuwe aflevering opent die podcast
    await pg.evaluate(() => { pdPod = null; show('home'); openTool('podcast-nieuw:p2'); }); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => current === 'podcast' && pdPod && pdPod.id === 'p2'), 'melding: opent de podcast');

    // Avond en slapen: de standaardtijd van de slaaptimer en het scherm 's avonds zacht
    await pg.evaluate(() => show('podsetavond')); await pg.waitForTimeout(150);
    await pg.selectOption('#ps-slt-min', '45'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => sleepStd() === 45), 'slaaptimer: standaard 45 minuten');
    ok(await pg.isVisible('#ps-hh'), "scherm 's avonds zacht staat ook bij Avond en slapen");
    await pg.evaluate(() => sleepOpen('pod')); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => { const s = document.querySelector('#sl-quick button.std'); return !!s && s.dataset.m === '45' && +$('#sl-range').value === 45; }), 'in de slaaptimer is 45 minuten de standaard');
    await pg.evaluate(() => sleepClose && sleepClose());

    // Engels
    await pg.evaluate(() => { rgSave({ lang: 'en' }); show('podsetspelen'); }); await pg.waitForTimeout(250);
    ok((await txt('#ps-pauze-u')).startsWith('After every pause'), 'Engels: ' + await txt('#ps-pauze-u'));
    await pg.evaluate(() => rgSave({ lang: 'nl' }));
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
