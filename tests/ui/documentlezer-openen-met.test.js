// Documentlezer via "Openen met" (wens van Rene, 19-12-2026): alleen de lezer, als losse app. Geen startscherm, geen
// Wat is er nieuw (ook niet na een nieuwe versie), geen app-slot; een volgend document in hetzelfde venster; een e-boek
// gaat naar de e-reader in Tools zelf (ereader:<id>).
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const url = 'file://' + require('path').join(__dirname, 'ui', 'index.html');
  for (const scheme of ['light', 'dark']) {
    let pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    // Een oude versie gezien: de gewone app zou nu Wat is er nieuw tonen
    await pg.addInitScript(() => { window.__testSolo = 'doclezer'; try { localStorage.setItem('rt.seenVersion', '1'); } catch (e) { } });
    await pg.goto(url); await pg.waitForTimeout(900);
    ok(await pg.evaluate(() => SOLO === 'doclezer' && current === 'doclezer'), 'meteen de Documentlezer');
    ok(await pg.evaluate(() => !$('#modal').classList.contains('on')), 'geen Wat is er nieuw of andere melding');
    ok(await pg.evaluate(() => !$('#lockscr').classList.contains('on') && !document.getElementById('s-home').classList.contains('on')), 'geen app-slot en geen startscherm');
    // Het document dat Openen met klaarzette (Java roept openTool('doclezer') aan, ook bij een tweede document)
    await pg.evaluate(() => { Android._dlOpen('Verslag.docx', false); openTool('doclezer'); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'doclezer' && dl.r && dl.r.naam === 'Verslag.docx'), 'het document staat er');
    await pg.evaluate(() => { Android._dlOpen('Brief.eml', false); openTool('doclezer'); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => dl.r && dl.r.naam === 'Brief.eml' && Android._dlz.stapel.length === 1), 'een volgend document vervangt het vorige');
    // Terug in beeld met hetzelfde document: niet opnieuw opbouwen
    await pg.evaluate(() => { window._dlN = 0; const o = Android.docLezer.bind(Android); Android.docLezer = () => { window._dlN++; return o(); }; onResumeApp(); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => window._dlN === 0 && dl.r && dl.r.naam === 'Brief.eml'), 'na terugkomen met hetzelfde document: niets opnieuw');
    // Terug in beeld terwijl het document intussen elders gesloten is: de lezer toont dat (niet een oud document)
    await pg.evaluate(() => { Android._dlz.stapel = []; onResumeApp(); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !dl.r && !$('#dl-leeg').hidden), 'na terugkomen: wat er echt open staat');
    // Een e-boek: de e-reader hoort niet bij de losse app, dus Tools opent bij de e-reader met dat boek
    const epub = await pg.evaluate(() => Object.keys(Android._dlDocs()).find(n => Android._dlDocs()[n].soort === 'epub'));
    if (epub) {
      await pg.evaluate(n => { Android._dlz.calls = []; Android._dlOpen(n, false); openTool('doclezer'); }, epub); await pg.waitForTimeout(150);
      await pg.click('#dl-elders'); await pg.waitForTimeout(250);
      ok(await pg.evaluate(() => Android._dlz.calls.some(c => c[0] === 'naarEreader' && c[1] === 'b1') && current === 'doclezer'), 'e-boek: naar de e-reader in Tools');
    } else ok(false, 'testbrug heeft een e-boek');
    await pg.close();

    // Gewone app: ereader:<id> opent de e-reader met dat boek; een vreemd id doet niets
    pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(url); await pg.waitForTimeout(300);
    await pg.evaluate(() => { closeModal && $('#modal').classList.contains('on') && closeModal(); Android._erBooks.push({ id: 'b1', title: 'Boek', author: '', chapters: ['Een'], chapter: 0, offset: 0 }); Android._erTexts.b1 = ['Tekst van het boek.']; window._erOpen = []; const o = erOpen; window.erOpen = (id, s) => { window._erOpen.push(id); return o(id, s); }; });
    await pg.evaluate(() => openTool('ereader:b1')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => window._erOpen.includes('b1')), 'ereader:<id> opent het boek');
    await pg.evaluate(() => { show('home'); window._erOpen = []; openTool('ereader:"><x'); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'home' && !window._erOpen.length), 'een ongeldig id doet niets');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
