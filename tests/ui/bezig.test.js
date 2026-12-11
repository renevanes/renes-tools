const { chromium } = require('playwright');
/* Scherm Bezig op de achtergrond: een tik op de melding "Tools maakt iets af" opent het (openTool('bezig')). Toont wat
   nu loopt en wat net klaar is, met de tool en wat er gebeurt; een tik gaat naar die tool; leeg = een lege melding;
   een app zonder de brugfunctie zegt dat. */
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const errs = [];
    const ok = (c, m) => { if (!c) errs.push('✗ ' + m); };
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    // Leeg
    await pg.evaluate(() => openTool('bezig')); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'bezig'), 'de melding opent het scherm Bezig');
    ok(/Er loopt nu niets op de achtergrond/.test(await pg.textContent('#bz-loopt')), 'leeg: zegt dat er niets loopt');
    ok(!(await pg.isVisible('#bz-klaar-kaart')), 'leeg: geen Net klaar');
    // Iets loopt en iets is net klaar; het scherm ververst vanzelf
    await pg.evaluate(() => {
      const nu = Date.now();
      Android._bezig.loopt = [{ soort: 'pdf-split', sinds: nu - 75000 }, { soort: 'allbackup', sinds: nu - 5000 }, { soort: '<b>x</b>', sinds: nu }];
      Android._bezig.klaar = [{ soort: 'facturen-csv', sinds: nu - 70000, klaar: nu - 10000 }];
    });
    // Wachten tot het scherm de drie rijen toont (het kijkt elke seconde), niet een vaste tijd: onder belasting kwam het later
    await pg.waitForFunction(() => current === 'bezig' && document.querySelectorAll('#bz-loopt .strow').length === 3 && /^PDF: /.test(document.querySelector('#bz-loopt .strow').innerText), null, { timeout: 6000 }).catch(() => {});
    const rijen = await pg.$$eval('#bz-loopt .strow', x => x.map(e => e.innerText.replace(/\s+/g, ' ').trim()));
    ok(rijen.length === 3 && /^PDF: Document maken of bewaren Bezig sinds .*(één|1) minuut/.test(rijen[0]), 'loopt: tool, wat en hoe lang ' + JSON.stringify(rijen));
    ok(/Alles back-uppen: Backup maken/.test(rijen[1] || ''), 'backup herkend ' + rijen[1]);
    ok(/^Tools: Bezig/.test(rijen[2] || '') && await pg.$eval('#bz-loopt', el => !el.querySelector('b b')), 'onbekende soort: als tekst, zonder doorklikken');
    ok((await pg.$$('#bz-loopt button.strow')).length === 2, 'alleen bekende tools zijn aan te tikken');
    const klaar = (await pg.innerText('#bz-klaar')).replace(/\s+/g, ' ');
    ok(await pg.isVisible('#bz-klaar-kaart') && /Facturen: Exporteren Klaar om .*, duurde (één|1) minuut/.test(klaar), 'net klaar met de duur ' + klaar);
    ok(/Er lopen nu 3 dingen/.test(await pg.textContent('#bz-aantal')), 'aantal voor de schermlezer');
    // Tussen twee rondes blijft de rij hetzelfde element (alleen de duur verandert): focus en tikken gaan niet verloren
    await pg.evaluate(() => { window.__rij = document.querySelector('#bz-loopt .strow'); }); await pg.waitForTimeout(1100);
    ok(await pg.evaluate(() => document.querySelector('#bz-loopt .strow') === window.__rij), 'niet elke seconde opnieuw opgebouwd');
    // Een tool op slot: niet zeggen welke tool het is
    await pg.evaluate(() => { window.__tsv = window.tsVerborgen; window.tsVerborgen = tool => tool === 'pdf'; }); await pg.waitForTimeout(1100);
    const dicht = (await pg.innerText('#bz-loopt')).replace(/\s+/g, ' ');
    ok(/Een tool op slot/.test(dicht) && !/PDF:/.test(dicht), 'tool op slot verborgen ' + dicht);
    await pg.evaluate(() => { window.tsVerborgen = window.__tsv; }); await pg.waitForTimeout(1100);
    await pg.click('#bz-loopt button.strow >> nth=1'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => current === 'backup'), 'tik gaat naar de tool');
    // Oude app zonder de brugfunctie
    await pg.evaluate(() => { Android.doorwerken = undefined; show('home'); show('bezig'); }); await pg.waitForTimeout(200);
    ok(await pg.isVisible('#bz-oud') && !(await pg.isVisible('#bz-loopt-kaart')), 'oude app: zegt dat het de nieuwe app nodig heeft');
    console.log(scheme, 'errors', errs);
    await pg.close();
  }
  await b.close();
})();
