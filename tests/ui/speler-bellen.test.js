// Doorspelen als er gebeld wordt, tijdens een gesprek en naast andere apps (wens van Rene, 23-12-2026): elke keuze los aan of
// uit, altijd te bereiken (speelt, gepauzeerd, klaargezet, casten, of er speelt niets), bij podcasts en radio.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const NAAM = 'Doorspelen bij bellen';
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    const items = () => pg.evaluate(() => [...document.querySelectorAll('#sheet.on #sheet-acts button')].map(x => x.textContent));
    const tegel = naam => pg.evaluate(n => { const x = [...document.querySelectorAll('#sheet.on #sheet-acts button')].find(x => x.textContent === n); return x ? { aan: x.getAttribute('aria-pressed'), stand: x.dataset.stand || '' } : null; }, naam);
    const tik = async naam => { await pg.evaluate(n => { [...document.querySelectorAll('#sheet.on #sheet-acts button')].find(x => x.textContent === n).click(); }, naam); await pg.waitForTimeout(120); };
    const menu = async () => { await pg.evaluate(() => { closeSheet(); plMenu(); }); await pg.waitForTimeout(80); };
    const bel = () => pg.evaluate(() => Object.assign({}, Android._bel));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);

    // Er speelt niets: vanuit het menu van Radio en op Instellingen van Podcasts
    await pg.evaluate(() => { show('radio'); rdMenu(); }); await pg.waitForTimeout(80);
    let x = await tegel(NAAM);
    ok(x && x.aan === 'false' && x.stand === 'Pauzeert', 'er speelt niets: in het menu van Radio, staat uit');
    await tik(NAAM);
    let l = await items();
    ok(['Als het belt', 'Tijdens een gesprek', 'Starten in gesprek', 'Zelfde volume', 'Bij meldingen', 'Naast andere apps'].every(n => l.includes(n)), 'het blad heeft alle losse schakelaars');
    ok((await tegel('Zelfde volume')).aan === 'true' && (await tegel('Als het belt')).aan === 'false', 'begin: alleen Zelfde volume aan');
    await tik('Tijdens een gesprek');
    x = await bel();
    ok(x.gesprek && !x.over && !x.start && !x.meld && !x.apps && (await tegel('Tijdens een gesprek')).aan === 'true', 'één schakelaar aan: de rest blijft uit, het blad staat weer open');
    await tik('Tijdens een gesprek');
    ok(!(await bel()).gesprek, 'en weer uit');
    await tik('Altijd doorspelen, op hetzelfde volume');
    x = await bel();
    ok(x.over && x.gesprek && x.start && x.meld && x.apps && x.gelijk, 'in één keer alles aan');
    await pg.evaluate(() => belBlad()); await pg.waitForTimeout(80);
    ok(!(await items()).includes('Volume als het belt') && (await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts h4')].map(h => h.textContent))).join() === 'In één keer', 'zelfde volume: geen percentages');
    await tik('Zelfde volume');
    ok((await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts h4')].map(h => h.textContent))).includes('Volume tijdens bellen'), 'zelfde volume uit: kiezen hoe hard');
    await pg.evaluate(() => belPctKies('pctGesprek')); await pg.waitForTimeout(60); await tik('50% van het gewone volume');
    ok((await bel()).pctGesprek === 50 && (await bel()).pctOver === 30, 'volume in een gesprek apart gekozen');
    await tik('Alles uit');
    x = await bel(); ok(!x.over && !x.gesprek && !x.start && !x.meld && !x.apps, 'alles uit');

    // De kaarten op Instellingen van Podcasts → Afspelen → Bellen
    await pg.evaluate(() => { belBlad(); }); await pg.waitForTimeout(60); await tik('Uitleg en instellingen'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podsetspelen') && await pg.isVisible('#ps-bel') && await pg.isVisible('#ps-belander'), 'instellingen: meteen op het tabblad Bellen');
    await pg.click('#ps-bel-over'); await pg.waitForTimeout(80);
    ok((await bel()).over && await pg.getAttribute('#ps-bel-over', 'aria-checked') === 'true' && await pg.getAttribute('#ps-bel-gesprek', 'aria-checked') === 'false', 'schakelaar op de kaart: los aan');
    ok(await pg.isVisible('#ps-bel-pct') && await pg.inputValue('#ps-bel-pgesprek') === '50', 'zelfde volume uit: de volumes staan er');
    await pg.selectOption('#ps-bel-pover', '70'); await pg.waitForTimeout(60);
    ok((await bel()).pctOver === 70 && (await bel()).pctGesprek === 50, 'volume als het belt op de kaart');
    await pg.click('#ps-bel-gelijk'); await pg.waitForTimeout(60);
    ok((await bel()).gelijk && !(await pg.isVisible('#ps-bel-pct')), 'zelfde volume aan: de volumes gaan weg');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(120);
    ok(await pg.evaluate(() => current === 'radio'), 'terug: weer bij Radio');
    ok(await pg.evaluate(() => { const r = SET_REG.filter(s => /^speler\.bel/.test(s.id)); return r.length === 8 && r.every(s => !s.avail()) && r.find(s => s.id === 'speler.belgesprek').set('aan') === '' && Android._bel.gesprek === true; }).catch(e => { console.log(String(e)); return false; }), 'ook via de assistent in te stellen');
    await pg.evaluate(() => belZet({ over: false, gesprek: false }));

    // Podcast: klaargezet, spelend, gepauzeerd en op een Chromecast
    await pg.evaluate(() => { const A = Android._pc; A.subs = [Object.assign({ fresh: 2 }, A.top[0])]; show('podcasts'); }); await pg.waitForTimeout(250);
    await pg.evaluate(() => { const r = pcNew[0]; plVoorbeeld(r.ep, r.pod); }); await pg.waitForTimeout(150); await menu();
    ok(!!(await tegel(NAAM)), 'klaargezet: in het menu');
    await pg.evaluate(() => { closeSheet(); plVbSpeel(false); }); await pg.waitForTimeout(300); await menu();
    ok((await tegel(NAAM)).stand === 'Pauzeert', 'speelt: in het menu');
    await tik(NAAM); await tik('Als het belt'); await tik('Tijdens een gesprek'); await menu();
    x = await tegel(NAAM); ok(x.aan === 'true' && x.stand === 'Speelt door', 'aangezet: de tegel zegt het');
    await pg.evaluate(() => { closeSheet(); Android.podPause(); pcPoll(false); }); await menu();
    x = await tegel(NAAM); ok(x && x.aan === 'true', 'gepauzeerd: blijft staan en blijft aan');
    await pg.evaluate(() => { closeSheet(); Android.podStop(); pcPoll(true); });
    ok((await bel()).over, 'gestopt: de keuze blijft bewaard');

    // Radio
    await pg.evaluate(() => { plClose(); const st = rdJson(Android.radioFavorites(), [])[0] || { name: 'Testzender', url: 'https://stream.example.org/a' }; Android.radioPlay(JSON.stringify(st)); plHintSrc('radio'); });
    await pg.waitForTimeout(800); await pg.evaluate(() => { rdPollOnce(true); plOpen(); }); await pg.waitForTimeout(200); await menu();
    ok((await tegel(NAAM)).aan === 'true', 'radio: dezelfde keuze');
    await pg.evaluate(() => { closeSheet(); Android.radioPause(); rdPollOnce(true); }); await menu();
    ok(!!(await tegel(NAAM)), 'radio gepauzeerd: ook');

    // Afspelen mocht niet omdat er gebeld wordt: één keer vragen
    await pg.evaluate(() => { closeSheet(); belZet({ start: false }); window._toch = []; const o = Android.bellenToch; Android.bellenToch = function(s){ window._toch.push(s); o.call(Android, s); };
      Android._rd.st.belVraag = Date.now(); rdPollOnce(true); }); await pg.waitForTimeout(80);
    l = await items(); ok(l.includes('Nu toch afspelen') && l.includes('Voortaan altijd') && l.includes('Bij bellen instellen'), 'geweigerd: de vraag');
    await pg.evaluate(() => { closeSheet(); rdPollOnce(true); }); await pg.waitForTimeout(60);
    ok(!(await items()).length, 'dicht: niet nog eens dezelfde vraag');
    await pg.evaluate(() => { Android._rd.st.belVraag = Date.now() + 5; rdPollOnce(true); }); await pg.waitForTimeout(60); await tik('Nu toch afspelen');
    ok(await pg.evaluate(() => window._toch.join() === 'radio' && Android._rd.st.status === 'playing') && !(await bel()).start, 'nu toch: alleen deze keer');
    await pg.evaluate(() => { Android._pc.st.belVraag = Date.now(); pcPoll(false); }); await pg.waitForTimeout(60); await tik('Voortaan altijd');
    ok((await bel()).start && await pg.evaluate(() => window._toch.join() === 'radio,podcast'), 'voortaan altijd: bewaard, en meteen afspelen');
    await pg.evaluate(() => { closeSheet(); belGevraagd.podcast = 0; Android._pc.st.belVraag = Date.now() - 60000; pcPoll(false); }); await pg.waitForTimeout(60);
    ok(!(await items()).length, 'een oude weigering: geen vraag');

    // Een oudere app zonder deze functies
    await pg.evaluate(() => { Android.bellenStaat = undefined; belNu = null; }); await menu();
    ok(!(await tegel(NAAM)), 'oudere app: geen keuze');
    await pg.evaluate(() => { closeSheet(); plClose(); show('podsetspelen'); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => $('#ps-bel').hidden && $('#ps-belander').hidden), 'oudere app: geen kaarten');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
