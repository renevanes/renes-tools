// Facturen → Dossier: een onbekende factuurdatum toont niet de dag van ophalen, en Alles opnieuw controleren verbetert
// de gegevens uit de factuur, behalve wat Rene zelf invulde (per veld). Bewaren met alleen een notitie houdt de rest herkend.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const errs = []; pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    const ok = (c, wat) => { if (!c) errs.push('mislukt: ' + wat); };
    const tekst = sel => pg.textContent(sel);
    await pg.evaluate(() => {
      const f = Android._fa, t = new Date('2026-12-05T10:00').getTime();
      f.lev.push({ id: 'kpn-zakelijk', naam: 'KPN Zakelijk', soort: 'website', schema: 'maand', dag: 5, tijd: '08:00', startUrl: 'https://mijnkpnzakelijk.kpn.com' });
      const stuk = (sha, meta, pdf) => ({ sha, naam: sha + '.pdf', leverancier: 'kpn-zakelijk', leverancierNaam: 'KPN Zakelijk', opgehaald: t, grootte: 1, bron: { soort: 'website' }, plekken: {}, verzonden: {}, meta, _pdf: pdf });
      f.dos = {
        // oude herkenning: de ophaaldag als factuurdatum
        fout: stuk('fout', { bron: 'herkend', versie: 5, nummer: 'F-1', datum: '2026-12-05', bedrag: '10,00' }, { nummer: 'F-1', datum: '2026-11-03', bedrag: '10,00' }),
        // geen datum te vinden
        leeg: stuk('leeg', { bron: 'herkend', versie: 5, nummer: 'F-2', bedrag: '20,00' }, { nummer: 'F-2', bedrag: '20,00' }),
        // Rene vulde de datum zelf in
        zelf: stuk('zelf', { bron: 'herkend', versie: 5, zelf: ['datum'], nummer: 'F-3', datum: '2026-10-10', bedrag: '30,00' }, { nummer: 'F-3', datum: '2026-10-01', bedrag: '31,00' }),
      };
    });
    await pg.evaluate(() => faNaar('facdos')); await pg.waitForTimeout(200);
    await pg.click('#fd-tab-weer'); await pg.selectOption('#fd-groep', ''); await pg.click('#fd-tab-lijst'); await pg.waitForTimeout(80);
    const rij = sha => pg.evaluate(s => { const r = [...document.querySelectorAll('#fd-lijst tr.fd-rij')].find(x => (x.getAttribute('onclick') || x.dataset.sha || '').includes(s) || x.outerHTML.includes("'" + s + "'") || x.outerHTML.includes('"' + s + '"')); return r ? r.textContent : ''; }, sha);
    ok((await rij('leeg')).includes('onbekend *') && !(await rij('leeg')).includes('5 dec'), 'onbekende datum: niet de dag van ophalen ' + await rij('leeg'));
    ok((await tekst('#fd-lijst')).includes('Factuurdatum niet gevonden'), 'uitleg bij een onbekende datum');
    // Alles opnieuw controleren
    await pg.click('#fd-tab-meer'); await pg.waitForTimeout(60);
    ok(await pg.isVisible('#fd-ctrl'), 'knop Alles opnieuw controleren op Meer');
    await pg.click('#fd-ctrl'); await pg.waitForTimeout(40);
    ok(await pg.isDisabled('#fd-ctrl'), 'knop uit zolang het loopt');
    await pg.waitForTimeout(400);
    ok(!(await pg.isDisabled('#fd-ctrl')) && (await tekst('#fd-ctrl-msg')).includes('bij 2 facturen zijn gegevens verbeterd'), 'klaar met een telling: ' + await tekst('#fd-ctrl-msg'));
    const m = await pg.evaluate(() => { const d = Android._fa.dos; return { fout: d.fout.meta, zelf: d.zelf.meta }; });
    ok(m.fout.datum === '2026-11-03', 'de verkeerde datum is verbeterd');
    ok(m.zelf.datum === '2026-10-10' && m.zelf.bedrag === '31,00', 'zelf ingevulde datum blijft, het bedrag volgt de factuur');
    ok(await pg.evaluate(() => Android._fa.calls.some(c => c[0] === 'controleer')), 'de app is gevraagd alles te controleren');
    // Bewaren met alleen een notitie: de gegevens blijven herkend
    await pg.evaluate(() => fsToon('fout')); await pg.waitForTimeout(150);
    ok((await tekst('#fs-bron')).includes('Herkend uit de factuur'), 'herkend');
    await pg.fill('#fs-notitie', 'alleen een notitie');
    await pg.evaluate(() => fsBewaar()); await pg.waitForTimeout(150);
    const na = await pg.evaluate(() => Android._fa.dos.fout.meta);
    ok(na.bron === 'herkend' && Array.isArray(na.zelf) && na.zelf.length === 0, 'alleen een notitie: niets wordt zelf ' + JSON.stringify(na));
    await pg.evaluate(() => fsToon('fout')); await pg.waitForTimeout(100);
    await pg.fill('#fs-datum', '2026-11-04');
    await pg.evaluate(() => fsBewaar()); await pg.waitForTimeout(150);
    const na2 = await pg.evaluate(() => Android._fa.dos.fout.meta);
    ok(JSON.stringify(na2.zelf) === '["datum"]' && na2.bron === 'herkend', 'datum veranderd: alleen de datum is zelf ' + JSON.stringify(na2));
    await pg.evaluate(() => fsToon('fout')); await pg.waitForTimeout(100);
    ok((await tekst('#fs-bron')).includes('Deels door jou ingevuld'), 'deels zelf ingevuld');
    console.log(scheme, 'errors', errs);
    await pg.close();
  }
  await b.close();
})();
