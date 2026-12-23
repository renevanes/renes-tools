// Fijner volume met de volumeknoppen: dezelfde instelling bij Podcasts → Instellingen en bij Spraak, een schuif van 1,25 tot 4
// keer zo fijn, een grote stap op een telefoon met veel stappen (160), de uitleg, de melding bij een knop terwijl Tools speelt, Engels, een app die 1,5 nog niet kent, en een
// oudere app zonder deze functie (kaart weg).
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
    // De schuif: plek 0..6 = 1,25 / 1,5 / 1,75 / 2 / 2,5 / 3 / 4 keer zo fijn
    const schuif = async (sel, plek) => { await pg.$eval(sel, (r, v) => { r.value = String(v); r.dispatchEvent(new Event('input')); r.dispatchEvent(new Event('change')); }, plek); await pg.waitForTimeout(80); };

    // Podcasts → Instellingen → Geluid: Volume in de speler + Volumeknoppen
    await pg.evaluate(() => show('podcasts')); await pg.waitForTimeout(150);
    await pg.click('#pc-set-btn'); await pg.waitForTimeout(150);
    await pg.click('#ps-r-volume'); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#ps-plvol'), 'kaart Volume in de speler zichtbaar');
    ok((await txt('#ps-plvol-nu')) === 'Nu: 67% (30 van 45)', 'huidige stand in Geluid (' + await txt('#ps-plvol-nu') + ')');
    await pg.selectOption('#ps-plvol-toon', 'beide'); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => plVolToonGet() === 'beide'), 'weergave beide bewaard');
    await pg.selectOption('#ps-plvol-sp', 'eigen'); await pg.waitForTimeout(60);
    ok(await pg.isVisible('#ps-plvol-speigen'), 'eigen spelerstap zichtbaar');
    await schuif('#ps-plvol-sppct', 10);
    ok(await pg.evaluate(() => Android._fv.spelerPct === 10), 'spelerstap 10% bewaard');
    await pg.selectOption('#ps-plvol-sp', 'zelfde'); await pg.waitForTimeout(60);
    await pg.selectOption('#ps-plvol-toon', 'pct'); await pg.waitForTimeout(60);

    ok(await pg.opScherm('#ps-fvk'), 'kaart Volumeknoppen bij Podcasts');
    ok(await pg.getAttribute('#ps-fv', 'aria-checked') === 'true', 'standaard aan');
    ok(await pg.inputValue('#ps-fvstap') === '5' && await pg.getAttribute('#ps-fvstap', 'max') === '6', 'standaard 3 keer zo fijn (plek 5 van 0..6)');
    ok((await txt('#ps-fvst')) === '45 stappen (3 keer zo fijn); gewoon is 15', 'tekst onder de schuif (' + await txt('#ps-fvst') + ')');
    await schuif('#ps-fvstap', 0);
    ok(await pg.evaluate(() => Android._fv.fijn === 1.25) && (await txt('#ps-fvst')) === '19 stappen (1,25 keer zo fijn); gewoon is 15', 'tussenstapje 1,25 (' + await txt('#ps-fvst') + ')');
    ok(await pg.getAttribute('#ps-fvstap', 'aria-valuetext') === '19 stappen (1,25 keer zo fijn); gewoon is 15', 'schuif zegt het ook voor de schermlezer');
    await schuif('#ps-fvstap', 4);
    ok(await pg.evaluate(() => Android._fv.fijn === 2.5), 'tussenstapje 2,5');
    await schuif('#ps-fvstap', 5);
    ok((await txt('#ps-fvu')).includes('45 stappen in plaats van 15'), 'uitleg (' + await txt('#ps-fvu') + ')');

    // Fijner kiezen
    await schuif('#ps-fvstap', 6);
    ok(await pg.evaluate(() => Android._fv.fijn === 4 && Android._fv.aan === true), '4 keer zo fijn bewaard');
    ok((await txt('#ps-fvu')).includes('60 stappen in plaats van 15'), 'uitleg bij 4');
    // Minder fijn: 1,5 keer
    await schuif('#ps-fvstap', 1);
    ok(await pg.evaluate(() => Android._fv.fijn === 1.5) && await pg.inputValue('#ps-fvstap') === '1', '1,5 keer zo fijn bewaard');
    ok((await txt('#ps-fvu')) === 'Elke druk verandert het volume met zo\'n 1 dB, zodat je het hoort (de schuif in de speler heeft 23 stappen in plaats van 15). Vasthouden of snel drukken: 7%.', 'uitleg bij 1,5 (' + await txt('#ps-fvu') + ')');
    await schuif('#ps-fvstap', 6);

    // Vrij instelbare stapgroottes, snel drukken en maximumvolume
    ok(await pg.opScherm('#ps-fvopties') && await pg.inputValue('#ps-fvstappct') === '0', 'stap per druk: standaard 0 (fijn stapje)');
    await schuif('#ps-fvstappct', 5);
    ok(await pg.evaluate(() => Android._fv.stapPct === 5) && (await txt('#ps-fvstappct-t')) === '5% (3 fijne stapjes)', 'stap 5% op 15 stappen (' + await txt('#ps-fvstappct-t') + ')');
    await schuif('#ps-fvsnelpct', 12);
    ok(await pg.evaluate(() => Android._fv.snelPct === 12) && (await txt('#ps-fvu')).includes('Vasthouden of snel drukken: 12%.'), 'snelle stap 12%');
    await pg.selectOption('#ps-fvsnelna', '1'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._fv.snelNa === 1), 'snelNa = 1 (vanaf 2e druk)');
    await schuif('#ps-fvmax', 80);
    ok(await pg.evaluate(() => Android._fv.maxPct === 80) && (await txt('#ps-fvmax-t')) === 'Hooguit 80% van het hoogste volume' && (await txt('#ps-fvu')).includes('Maximum: 80%.'), 'maximumvolume 80% (' + await txt('#ps-fvmax-t') + ')');

    // Een telefoon met 160 stappen (zoals Rene's OPPO): 5% = 8 stappen van Android
    await pg.evaluate(() => { Android._fvStappen = 160; fvRender('ps'); });
    ok((await txt('#ps-fvstappct-t')) === '5% (8 stappen van Android)' && (await txt('#ps-fvst')) === '640 stappen (4 keer zo fijn); gewoon is 160', '160 stappen: 5% = 8 stappen van Android (' + await txt('#ps-fvstappct-t') + ')');
    await schuif('#ps-fvstap', 0);
    ok((await txt('#ps-fvst')) === '200 stappen (1,25 keer zo fijn); gewoon is 160', '160 stappen: tussen gewoon en 240 kan nu 200');
    await pg.evaluate(() => { Android._fvStappen = 0; }); await schuif('#ps-fvstap', 6);
    await schuif('#ps-fvstappct', 0); await schuif('#ps-fvsnelpct', 7); await pg.selectOption('#ps-fvsnelna', '2'); await schuif('#ps-fvmax', 100);

    // Oudere app zonder fijnVolumeOpties: terugval op keuzelijst klein/gemiddeld/groot
    await pg.evaluate(() => { Android._fvOptOud = Android.fijnVolumeOpties; delete Android.fijnVolumeOpties; fvRender('ps'); });
    ok(await pg.isVisible('#ps-fvdruk') && !(await pg.isVisible('#ps-fvopties')), 'oudere app: terugval op klein/gemiddeld/groot');
    await pg.evaluate(() => { Android.fijnVolumeOpties = Android._fvOptOud; fvRender('ps'); });

    // Uit: knoppen-keuzes grijs, maximumvolume blijft instelbaar voor de schuif, uitleg zegt Uit
    await pg.click('#ps-fv'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._fv.aan === false && Android._fv.fijn === 4), 'uit bewaard, keuze blijft');
    ok(await pg.isDisabled('#ps-fvstap') && await pg.isDisabled('#ps-fvstappct') && !(await pg.isDisabled('#ps-fvmax')) && (await txt('#ps-fvu')).startsWith('Uit'), 'uit: knoppen-keuzes grijs, uitleg');

    // Spraak toont dezelfde instelling
    await pg.evaluate(() => show('spraak')); await pg.waitForTimeout(200);
    ok(await pg.opScherm('#sv-fvk') && await pg.getAttribute('#sv-fv', 'aria-checked') === 'false' && await pg.inputValue('#sv-fvstap') === '6' && await pg.isVisible('#sv-fvopties'), 'Spraak: dezelfde stand');
    await pg.click('#sv-fv'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._fv.aan === true) && !(await pg.isDisabled('#sv-fvstap')), 'Spraak: weer aan');

    // Via het register (zoeken in Instellingen / de assistent)
    ok(await pg.evaluate(() => { const r = SET_REG.find(x => x.id === 'podcast.fijnstap'); return r.set('1.5') === '' && Android._fv.fijn === 1.5 && r.get() === '1.5' && r.set('2') === '' && Android._fv.fijn === 2 && r.get() === '2'; }), 'register: hoe fijn');
    ok(await pg.evaluate(() => {
      const r1 = SET_REG.find(x => x.id === 'podcast.volumestappct'), r2 = SET_REG.find(x => x.id === 'podcast.volumemax'), r3 = SET_REG.find(x => x.id === 'podcast.volumetoon');
      const ok1 = r1.set('5') === '' && r1.get() === '5' && r2.set('80') === '' && r2.get() === '80' && r3.set('stap') === '' && r3.get() === 'stap';
      r1.set('0'); r2.set('100'); r3.set('pct');
      return ok1;
    }), 'register: stapPct, maxPct en volumetoon');
    // Een app die 1,5 nog niet kent: die keuze staat er niet en het register zegt dat het pas met de nieuwe app kan
    const oudeKeuzes = await pg.evaluate(() => {
      const echt = Android.fijnVolume; Android.fijnVolume = () => JSON.stringify({ aan: true, fijn: 2, keuzes: [2, 3, 4], stappen: 15 });
      const uit = SET_REG.find(x => x.id === 'podcast.fijnstap').set('1.5'); fvRender('ps');
      const r = document.querySelector('#ps-fvstap'), o = r.max + '/' + r.value + '/' + document.querySelector('#ps-fvst').textContent;
      Android.fijnVolume = echt; fvRender('ps'); return { uit, o, fijn: Android._fv.fijn };
    });
    ok(oudeKeuzes.uit === 'Dat kan pas met de nieuwe app' && oudeKeuzes.o === '2/0/30 stappen (2 keer zo fijn); gewoon is 15' && oudeKeuzes.fijn === 2, 'oudere app zonder 1,5 (' + JSON.stringify(oudeKeuzes) + ')');
    ok(await pg.evaluate(() => { const r = SET_REG.find(x => x.id === 'voorlezen.fijnvolume'); const ok1 = r.set('uit') === '' && Android._fv.aan === false && r.get() === 'uit'; r.set('aan'); return ok1 && Android._fv.aan === true && Android._fv.fijn === 2; }), 'register bij Spraak: aan en uit');
    // De assistent: "zet het volume uit" is niet deze instelling
    ok(await pg.evaluate(() => { const r = setHandle('zet het volume uit'); return !(r && /volumeknoppen/i.test(r.text || '')) && Android._fv.aan === true; }), 'volume uit raakt de volumeknoppen niet');

    // Een volumeknop terwijl Tools speelt: korte melding met het volume; stil=1 geeft geen melding
    await pg.evaluate(() => onFijnVolume(23, 45)); await pg.waitForTimeout(100);
    ok((await txt('#toast')) === 'Volume 51%', 'melding bij de knop (' + await txt('#toast') + ')');
    await pg.evaluate(() => { document.getElementById('toast').textContent = ''; onFijnVolume(25, 45, 1); }); await pg.waitForTimeout(80);
    ok((await txt('#toast')) === '', 'stil=1 geeft geen melding');

    // Engels
    await pg.evaluate(() => { rgSave({ lang: 'en' }); show('podsetvolume'); }); await pg.waitForTimeout(250);
    ok((await txt('#ps-fvst')) === '30 steps (2 times as fine); normal is 15', 'Engels: schuif (' + await txt('#ps-fvst') + ')');
    ok((await txt('#ps-fvu')) === 'Each press changes the volume by about 1 dB, so you can hear it (the slider in the player has 30 steps instead of 15). Holding or pressing quickly: 7%.', 'Engels: uitleg (' + await txt('#ps-fvu') + ')');
    await pg.evaluate(() => rgSave({ lang: 'nl' }));
    await pg.close();

    // Oudere app zonder fijn volume: geen kaart Volumeknoppen
    const oud = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    oud.on('pageerror', e => errs.push(e.message));
    await oud.goto(URL); await oud.waitForTimeout(300);
    await oud.evaluate(() => { delete Android.fijnVolume; show('podsetvolume'); }); await oud.waitForTimeout(150);
    ok(!(await oud.isVisible('#ps-fvk')), 'oudere app: geen kaart');
    await oud.close();
  }
  console.log('errors', errs);
  await b.close();
  if (errs.length) process.exitCode = 1;
})().catch(e => { console.error(e); process.exit(1); });
