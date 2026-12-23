// Bankzaken: de tabbladen van het overzicht en wat er bij de vaste lasten veranderde (duurder, nieuw, komt eraan), met
// gezien, instellingen, de boekingen van één naam en weer op slot. Alle gegevens zijn verzonnen.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const errs = []; pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    const ok = (c, wat) => { if (!c) errs.push('mislukt: ' + wat); };
    const tekst = async s => ((await pg.textContent(s)) || '').replace(/\u00a0/g, ' ');

    // Rekenen: een blijvende stap, en wat er juist geen is
    const stap = await pg.evaluate(() => {
      const s = (l, zelden, pct) => { const r = bkStap(l, 1, !!zelden, pct || 3); return r && [r.i, r.van, r.naar]; };
      return { gewoon: s([1399, 1399, 1399, 1599, 1599]), eenNa: s([1399, 1399, 1399, 1399, 1599]), teKort: s([1399, 1399, 1599]), eenmalig: s([8950, 8950, 8950, 8950, 24000]),
        terug: s([1399, 1399, 1599, 1399, 1399]), cent: s([1000, 1000, 1000, 1040, 1040]), klein: s([50000, 50000, 50000, 51000, 51000]), kleinWel: s([50000, 50000, 50000, 51000, 51000], false, 1),
        wisselt: s([4000, 5200, 4100, 5300, 4300, 5600, 5700]), tweemaal: s([1000, 1000, 1200, 1200, 1400, 1400]), jaar: s([6000, 6900], true), toeval: s([2000, 9000, 30000], true), los: s([2000, 9000, 30000, 31000], true), eersteAnders: s([2000, 9000, 9100], true), water: s([4800, 4100, 5500], true), waterVast: s([4800, 4850, 5500], true), elkJaar: s([10000, 10600, 11200], true),
        kort: s([10000, 10000, 10000, 10000, 10000, 10000, 12500, 12500, 12500, 14000, 14000]),
        tegoed: bkStap([1399, 1399, 1399, 1399, 1399, 900], -1, false, 1, 10), gelijk: s([1, 1, 1, 1]),
        omlaag: (r => r && [r.i, r.van, r.naar])(bkStap([2500, 2500, 2500, 1500, 1500], -1, false, 3)) };
    });
    const verwacht = { gewoon: [3, 1399, 1599], eenNa: [4, 1399, 1599], teKort: null, eenmalig: null, terug: null, cent: null, klein: null, kleinWel: [3, 50000, 51000],
      wisselt: null, tweemaal: [4, 1200, 1400], jaar: [1, 6000, 6900], toeval: null, los: null, eersteAnders: null, water: null, waterVast: [2, 4850, 5500], elkJaar: [2, 10600, 11200], kort: [9, 12500, 14000], tegoed: null, gelijk: null, omlaag: [3, 2500, 1500] };
    for (const k of Object.keys(verwacht)) ok(JSON.stringify(stap[k]) === JSON.stringify(verwacht[k]), 'stap ' + k + ': ' + JSON.stringify(stap[k]));

    // Afschriften van twee jaar
    await pg.evaluate(() => {
      window.BK_VANDAAG = '2026-10-31';
      const tx = [], acc = 'NL20INGB0001234567'; let n = 0;
      const add = (d, a, cp) => tx.push({ id: 'v' + (n++), acc, d, a: -a, cp, ci: '', ds: '', ty: '', src: 'ING', in: 1 });
      const mnd = []; for (let i = 0; i < 24; i++) { const m = 10 + i; mnd.push((2024 + Math.floor(m / 12)) + '-' + String(m % 12 + 1).padStart(2, '0')); } // 2024-11 t/m 2026-10
      for (const m of mnd) {
        add(m + '-01', 125000, 'Woonstichting Voorbeeld');
        add(m + '-03', m >= '2026-08' ? 1699 : 1399, 'Filmdienst <b>Plus</b>');
        add(m + '-09', m >= '2025-06' ? 2400 : 1900, 'Sportschool Oud');  // duurder, maar langer dan een jaar geleden
        if (m >= '2026-08') add(m + '-14', 799, 'Muziekdienst Nieuw');
        add(m + '-' + String(5 + mnd.indexOf(m) % 20).padStart(2, '0'), 2000 + (mnd.indexOf(m) * 7919) % 6000, 'ALBERT HEIJN ' + (1000 + mnd.indexOf(m)));
      }
      add('2024-11-18', 6000, 'Domeinhuis Voorbeeld'); add('2025-11-18', 6500, 'Domeinhuis Voorbeeld');     // één keer per jaar, twee keer betaald
      add('2024-12-20', 5000, 'Bol.com'); add('2025-12-20', 5100, 'Bol.com');                             // toeval bij een winkel
      for (const d of ['2025-11-10', '2026-02-10', '2026-05-10', '2026-08-10']) add(d, 9000, 'Waterbedrijf Voorbeeld');
      for (let i = 0; i < 20; i++) add(mnd[i] + '-22', 500 + i, 'Dienst nummer ' + 'abcdefghijklmnopqrst'[i]); // losse boekingen
      for (const [d, a] of [['2026-03-20', 2000], ['2026-06-18', 9000], ['2026-09-18', 30000]]) add(d, a, 'Warenhuis Voorbeeld'); // toeval, geen kwartaallast
      for (const m of mnd) add(m + '-02', m >= '2026-05' ? 102900 : 100000, 'Parkeerplaats Voorbeeld');  // 2,9% erbij: onder de drempel van 3%
      // Twee prijswijzigingen kort na elkaar: altijd wat het nu kost
      const reeks = (cp, l) => l.forEach((a, i) => add(mnd[mnd.length - l.length + i] + '-16', a, cp)), x = (n, a) => Array(n).fill(a);
      reeks('Kliniek Omlaag', [...x(12, 15000), ...x(3, 19000), ...x(3, 17000)]);
      reeks('Kliniek Twee', [...x(8, 10000), ...x(3, 12500), ...x(2, 14000)]);
      reeks('Kliniek Vijf', [...x(8, 10000), ...x(3, 12500), ...x(5, 14000)]);
      Android._bank.data = { v: 1, rev: 1, tx, imports: [], rek: { [acc]: { soort: 'prive' } } };
    });
    await pg.click('#tile-bank'); await pg.waitForTimeout(150); await pg.click('#ts-open');
    await pg.waitForSelector('#bk-sub', { timeout: 5000 });
    await pg.selectOption('#bk-periode', 'm3'); await pg.waitForTimeout(100);
    const v = await pg.evaluate(() => Object.fromEntries(bkTerugkerend().map(x => [x.naam, x])));
    ok(v['Filmdienst <b>Plus</b>'].bedrag === 1699 && v['Filmdienst <b>Plus</b>'].duurder.sinds === '2026-08-03' && v['Filmdienst <b>Plus</b>'].duurder.van === 1399, 'duurder: nieuw bedrag, sinds wanneer en hoeveel eerst');
    ok(v['Sportschool Oud'] && v['Sportschool Oud'].bedrag === 2400 && !v['Sportschool Oud'].duurder, 'een oude prijsverhoging: wel het bedrag van nu, geen verandering');
    ok(v['Muziekdienst Nieuw'].nieuw === '2026-08-14' && !v['Woonstichting Voorbeeld'].nieuw, 'nieuw');
    ok(v['Domeinhuis Voorbeeld'] && v['Domeinhuis Voorbeeld'].soort === 'jaarlijks' && !v['Bol.com'], 'jaarlijks na twee keer, niet bij een winkel');
    ok(!Object.keys(v).some(k => /ALBERT/.test(k)), 'boodschappen zijn geen vaste last');
    ok(!v['Warenhuis Voorbeeld'], 'drie losse bedragen om de drie maanden: geen vaste last');
    ok(v['Parkeerplaats Voorbeeld'].bedrag === 102900 && !v['Parkeerplaats Voorbeeld'].duurder, 'kleine verhoging: wel het bedrag van nu, niet als duurder');
    const nu = k => v[k] && [v[k].bedrag, v[k].duurder && v[k].duurder.van, v[k].duurder && v[k].duurder.naar].join();
    ok(nu('Kliniek Omlaag') === '17000,15000,17000' && nu('Kliniek Twee') === '14000,12500,14000' && nu('Kliniek Vijf') === '14000,12500,14000', 'twee wijzigingen: ' + ['Omlaag', 'Twee', 'Vijf'].map(k => nu('Kliniek ' + k)));
    const tien = await pg.evaluate(() => { const f = bkVastInst, s = bk.store.tx, l = [2963, 2963, 2963, 2963, 2963, 2963, 2963, 2963, 3704, 3704, 3704, 4000, 4000]; bk.store.tx = l.map((a, i) => ({ id: 'q' + i, acc: s[0].acc, d: rgDayAdd('2026-10-16', (i - 12) * 30), a: -a, cp: 'Tien', ci: '', ds: '' })); window.bkVastInst = () => ({ pct: 10, dagen: 30 }); const r = bkTerugkerend()[0]; window.bkVastInst = f; bk.store.tx = s; return [r.bedrag, r.duurder.van, r.duurder.naar]; });
    ok(tien.join() === '4000,2963,4000', 'bij 10%: van en naar kloppen met elkaar: ' + tien);
    // Alleen voor dit stukje; de rest van de test gaat over de andere vaste lasten
    await pg.evaluate(() => { bk.store.tx = bk.store.tx.filter(t => !t.cp.startsWith('Kliniek')); bkRender(); });
    const nieuws = await pg.evaluate(() => bkVastNieuws(bkTerugkerend()).map(x => x.wat.map(w => w.soort).join('+') + ':' + x.v.naam));
    ok(JSON.stringify(nieuws) === JSON.stringify(['duurder:Filmdienst <b>Plus</b>', 'duurder+komt:Domeinhuis Voorbeeld', 'komt:Waterbedrijf Voorbeeld', 'nieuw:Muziekdienst Nieuw']) , 'veranderingen in volgorde: ' + JSON.stringify(nieuws));

    // Tabbladen: eerst Kort, met een regel naar de vaste lasten
    ok(await pg.isVisible('#bk-sp-kort .bk-kpis') && !(await pg.isVisible('#bk-sp-vast')), 'begint op Kort');
    ok((await tekst('#bk-r-vast')).includes('Bij 4 veranderde iets'), 'regel met het aantal');
    await pg.screenshot({ path: __dirname + '/shots/bankzaken-kort-' + scheme + '.png' });
    await pg.click('#bk-r-vast'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#bk-sp-vast') && await pg.evaluate(() => document.activeElement.id === 'bk-st-vast'), 'naar het tabblad Vaste lasten');
    let t = await tekst('#bk-vast');
    ok(t.includes('Filmdienst <b>Plus</b>') && t.includes('Duurder: van € 13,99 naar € 16,99 (+21%) sinds 3 aug 2026'), 'de regel zegt van en naar: ' + t.slice(0, 200));
    ok(await pg.$('#bk-overzicht b b') === null, 'naam alleen als tekst');
    ok(t.includes('Komt eraan: ongeveer € 65,00 rond 18 nov 2026') && t.includes('Nieuw sinds 14 aug 2026: € 7,99'), 'komt eraan en nieuw');
    ok(!t.includes('Woonstichting Voorbeeld'), 'alleen wat veranderde');
    ok(await pg.$$eval('#bk-vast .bk-nieuws', l => l.length) === 4, 'per vaste last één regel');
    ok(await pg.evaluate(() => document.documentElement.scrollHeight) <= 1266, 'geen lang scherm: ' + await pg.evaluate(() => document.documentElement.scrollHeight));
    await pg.screenshot({ path: __dirname + '/shots/bankzaken-vast-' + scheme + '.png', fullPage: true });

    await pg.selectOption('#bk-vast-soort', 'alles'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-vast')).includes('Woonstichting Voorbeeld') && (await tekst('#bk-vast')).includes('jaarlijks') && !(await pg.$('.bk-nieuws')), 'alle vaste lasten');
    await pg.selectOption('#bk-vast-soort', 'nieuws'); await pg.waitForTimeout(100);

    // Gezien: één, en later weer tonen
    await pg.click('#bk-vast .bk-nieuws:has-text("Muziekdienst") .mini'); await pg.waitForTimeout(100);
    ok(!(await tekst('#bk-vast')).includes('Muziekdienst') && await pg.evaluate(() => Android._bank.data.vastGezien.length === 1), 'gezien: weg uit de lijst en bewaard');
    ok(await pg.isVisible('#bk-sp-vast'), 'blijft op het tabblad');
    await pg.click('#bk-vast button:has-text("Alles gezien")'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-vast')).includes('Niets duurder geworden') && !(await pg.$('#bk-r-vast')), 'alles gezien: niets meer te melden');
    await pg.click('#bk-vast button:has-text("Toon weer")'); await pg.waitForTimeout(100);
    ok(await pg.$$eval('#bk-vast .bk-nieuws', l => l.length) === 4, 'weer tonen');

    // Instellen: de uitklapper en de focus blijven staan
    await pg.click('#bk-vast summary'); await pg.focus('#bk-vast-dagen'); await pg.selectOption('#bk-vast-dagen', '14'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._bank.data.vastInst.dagen === 14 && document.querySelector('#bk-vast details').open && document.activeElement.id === 'bk-vast-dagen'), 'dagen bewaard, uitklapper en focus blijven');
    t = await tekst('#bk-vast');
    ok(!t.includes('rond 18 nov') && t.includes('Domeinhuis') && t.includes('Waterbedrijf'), '14 dagen: alleen wat dan al komt');
    await pg.selectOption('#bk-vast-pct', '10'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._bank.data.vastInst.pct === 10 && Android._bank.data.vastInst.dagen === 14), 'percentage bewaard');

    // Een naam aantikken: alle boekingen daarvan, over alle afschriften; daarna de periode terug
    await pg.click('#bk-vast .bk-nieuws:has-text("Filmdienst") .bk-tx'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => bk.tab === 'boekingen' && $('#bk-periode').value === 'alles') && (await tekst('#bk-lijst-telling')).startsWith('24 boekingen'), 'alle 24 boekingen: ' + await tekst('#bk-lijst-telling'));
    ok((await tekst('#bk-alleen')).includes('Filmdienst <b>Plus</b>') && await pg.$('#bk-alleen b') === null, 'boven de lijst staat van wie');
    await pg.click('#bk-alleen button'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => $('#bk-periode').value === 'm3' && $('#bk-alleen').hidden) && !(await tekst('#bk-lijst-telling')).startsWith('24 '), 'toon weer alles: de periode van daarvoor terug');
    await pg.click('#bk-tab-overzicht'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#bk-sp-vast'), 'terug op het overzicht: nog op Vaste lasten');

    // Uitgaven: per naam (verschillende winkels van één keten samen) en grootste, in pagina's
    await pg.click('#bk-st-uitgaven'); await pg.selectOption('#bk-periode', 'alles'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-sp-uitgaven')).includes('Boodschappen'), 'per categorie');
    await pg.selectOption('#bk-uit-soort', 'naam'); await pg.waitForTimeout(100);
    ok(await pg.$$eval('#bk-sp-uitgaven .bk-tx', l => l.length) === 15 && await pg.isVisible('#bk-sp-uitgaven .ui-pager'), 'per naam in pagina\'s');
    await pg.click('#bk-sp-uitgaven .ui-pager [data-p="1"]'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#bk-sp-uitgaven') && await pg.$$eval('#bk-sp-uitgaven .bk-tx', l => l.length > 3 && l.length <= 15), 'tweede pagina, zelfde tabblad');
    await pg.click('#bk-sp-uitgaven .ui-pager [data-p="0"]'); await pg.click('#bk-sp-uitgaven .bk-tx:has-text("ALBERT HEIJN")'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-lijst-telling')).startsWith('24 boekingen'), 'alle winkels van de keten samen');
    await pg.click('#bk-tab-overzicht'); await pg.selectOption('#bk-uit-soort', 'groot'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-sp-uitgaven .bk-tx')).includes('Woonstichting'), 'grootste uitgave bovenaan');
    await pg.click('#bk-st-verloop'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-sp-verloop')).includes('Per maand') && (await tekst('#bk-sp-verloop')).includes('zaterdag'), 'verloop');

    // Een periode zonder boekingen: vaste lasten blijven te zien
    await pg.selectOption('#bk-periode', 'eigen'); await pg.fill('#bk-van', '2020-01-01'); await pg.fill('#bk-tot', '2020-02-01'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-sp-kort')).includes('Geen boekingen in deze periode') && (await tekst('#bk-sp-vast')).includes('Filmdienst'), 'lege periode');

    // Een oud afschrift: niet stellig zeggen dat er niets veranderde. Opslaan lukt niet: de regel blijft staan
    await pg.selectOption('#bk-periode', 'm3');
    const oud = await pg.evaluate(() => { const was = BK_VANDAAG; window.BK_VANDAAG = '2028-01-31'; bk.sub = 'vast'; bkVastSoort('nieuws'); const t = $('#bk-vast').textContent; window.BK_VANDAAG = was; bkRender(); return t; });
    ok(oud.includes('Importeer een nieuwer afschrift') && !oud.includes('Niets duurder'), 'oud afschrift: ' + oud.slice(0, 200));
    const mis = await pg.evaluate(() => { const f = Android.bankSave, n = () => document.querySelectorAll('#bk-vast .bk-nieuws').length, voor = n(); Android.bankSave = () => 'Bewaren lukt niet'; bkVastZie(); const na = n(); Android.bankSave = f; return [voor, na]; });
    ok(mis[0] > 0 && mis[0] === mis[1], 'bewaren mislukt: niets verdwijnt: ' + mis);
    await pg.focus('#bk-vast .bk-nieuws .mini'); await pg.keyboard.press('Enter'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => document.activeElement.id) === 'bk-vast-soort', 'na Gezien blijft de focus op het tabblad');

    // Budgetten: de drie die het verst op zijn bij Kort, alle bij Uitgaven
    await pg.evaluate(() => { bk.store.budget = { Wonen: 100000, Boodschappen: 5000, Abonnementen: 9000, Zorg: 5000, Kleding: 5000 }; bk.sub = 'kort'; bkRender(); });
    ok(await pg.$$eval('#bk-sp-kort .bk-bar', l => l.length === 3 && l[0].textContent.includes('Wonen')), 'drie budgetten, het verst op eerst');
    await pg.click('#bk-budget-alle'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#bk-sp-uitgaven') && await pg.$$eval('#bk-sp-uitgaven .bk-bar', l => l.length) === 5, 'alle budgetten bij Uitgaven');

    // Weg uit Bankzaken: niets meer in beeld of in het geheugen; terug begint bij Kort
    await pg.evaluate(() => { bkAlleenZet('prive|x', 'Geheime naam', true); goBack(); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => current !== 'bank' && bk.store === null && bk.alleen === null && $('#bk-overzicht').innerHTML === '' && $('#bk-alleen').innerHTML === ''), 'alles weg na verlaten');
    console.log(scheme, 'errors', errs);
    await pg.close();
  }
  await b.close();
})();
