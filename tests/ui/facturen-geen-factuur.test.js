// Facturen: bijlagen uit de mail die geen factuur leken (keuze van Rene, 10-12-2026: meteen overslaan). De lijst
// Overgeslagen: geen factuur (Toch een factuur, Klopt), de regel bij Let op, en "Geen factuur: alleen dit soort document"
// bij een factuur in het dossier. Wat Tools verbetert, onthoudt het per leverancier (de zin op het scherm van een factuur).
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const errs = []; pg.on('pageerror', e => errs.push(e.message + ' ' + (e.stack || '').split('\n').slice(0, 3).join(' ')));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    const ok = (c, wat) => { if (!c) errs.push('mislukt: ' + wat); };
    const tekst = sel => pg.textContent(sel);
    const fa = () => pg.evaluate(() => Android._fa);
    const nu = Date.now();
    await pg.evaluate(nu => { const f = Android._fa;
      f.lev.push({ id: 'gmail', naam: 'Facturen in Gmail', soort: 'mail', sjabloon: 'gmail', schema: 'dag', tijd: '07:00', map: true, mail: { bron: 'gmail', woorden: 'factuur', afzenders: '', negeer: '', extra: '', max: 50 } });
      f.geen = [
        { sha: 'g1', afzender: 'Voorbeeld Energie', onderwerp: 'Je factuur van oktober', bijlage: 'Algemene voorwaarden.pdf', maildatum: nu - 86400000, t: nu - 1000 },
        { sha: 'g2', afzender: 'Webwinkel', onderwerp: 'Je bestelling', bijlage: 'Orderbevestiging 4711.pdf', maildatum: nu - 2 * 86400000, t: nu - 2000 }];
      f.dos = f.dos || {};
      f.dos.s1 = { sha: 's1', naam: 'Voorbeeld 2026-10.pdf', origineel: 'rapport.pdf', leverancier: 'gmail', leverancierNaam: 'Voorbeeld Energie', opgehaald: nu - 5000, grootte: 1000,
        bron: { soort: 'mail', afzender: 'Voorbeeld <noreply@voorbeeld.nl>', onderwerp: 'Je maandrapport', bijlage: 'rapport.pdf' }, plekken: {}, verzonden: {}, meta: { bron: 'herkend', datum: '2026-10-05' } };
    }, nu);
    await pg.click('#tile-facturen'); await pg.waitForTimeout(250);
    // Let op: nieuwe overgeslagen bijlagen
    ok((await tekst('#fa-let')).includes('2 bijlagen overgeslagen: geen factuur'), 'Let op noemt de overgeslagen bijlagen: ' + await tekst('#fa-let'));
    await pg.click('#fa-let button:has-text("overgeslagen")'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current) === 'facgeen', 'naar de lijst');
    ok((await pg.$$('#fa-geen .srow')).length === 2 && (await tekst('#fa-geen')).includes('Algemene voorwaarden.pdf') && (await tekst('#fa-geen')).includes('Webwinkel · Je bestelling'), 'twee rijen met bijlage, afzender en onderwerp');
    ok(await pg.$eval('#fa-geen .srow b', e => e.getAttribute('translate')) === 'no', 'gegevens niet vertalen');
    await pg.click('#fa-geen .srow:has-text("Orderbevestiging") button:has-text("Toch een factuur")'); await pg.waitForTimeout(150);
    let f = await fa();
    ok(f.calls.some(c => c[0] === 'tochFactuur' && c[1] === 'g2') && (await pg.$$('#fa-geen .srow')).length === 1, 'Toch een factuur: naar Java en uit de lijst');
    await pg.click('#fa-geen .srow button:has-text("Klopt")'); await pg.waitForTimeout(150);
    f = await fa();
    ok(f.calls.some(c => c[0] === 'geenWeg' && c[1] === 'g1') && await pg.isVisible('#fa-geen-leeg .empty, #fa-geen-leeg :first-child') && (await pg.$$('#fa-geen .srow')).length === 0, 'Klopt: uit de lijst, lege melding');
    // Terug naar Facturen: Let op is weg (bekeken), Instellingen van Facturen heeft de rij
    await pg.evaluate(() => { show('home'); show('facturen'); }); await pg.waitForTimeout(150);
    ok(!(await tekst('#fa-let')).includes('overgeslagen'), 'na bekijken niet meer bij Let op');
    await pg.evaluate(() => faNaar('facset')); await pg.waitForTimeout(150);
    ok((await tekst('#fa-set-lijst')).includes('Overgeslagen: geen factuur') && (await tekst('#fa-sum-geen')).includes('Nog niets overgeslagen'), 'rij op Instellingen van Facturen');
    // Een factuur in het dossier: de zin over leren en Geen factuur voor alleen dit soort document
    await pg.evaluate(() => { fdLaad(); fsToon('s1'); }); await pg.waitForTimeout(200);
    ok((await tekst('#fs-bron')).includes('onthoudt Tools voor de volgende factuur'), 'zegt dat Tools van verbeteringen leert');
    await pg.evaluate(() => fsWeg()); await pg.waitForTimeout(150);
    const k = await pg.$$eval('#sheet button', l => l.map(x => x.textContent));
    ok(k.includes('Geen factuur: alleen dit soort document overslaan'), 'keuze Geen factuur in het menu: ' + k.join(' | '));
    await pg.click('#sheet button:has-text("alleen dit soort document")'); await pg.waitForTimeout(200);
    f = await fa();
    ok(f.calls.some(c => c[0] === 'geenFactuur' && c[1] === 's1') && !f.dos.s1, 'Geen factuur: weg uit het dossier');
    console.log(scheme, 'errors', errs);
    await pg.close();
  }
  await b.close();
})();
