// Facturen → Bonnetje toevoegen: foto met de camera, rechtzetten en lezen (voorstel invullen, eigen invoer blijft staan),
// bewaren in het dossier en meteen naar de ontvanger die bonnetjes direct krijgt; meer bestanden tegelijk importeren;
// per ontvanger de keuze voor bonnetjes; een bonnetje in het dossier toont zijn eigen velden.
const { chromium } = require('playwright');
const path = require('path');
const W = +process.env.UI_WACHT || 1;
(async () => {
  const browser = await chromium.launch(), errors = [];
  for (const colorScheme of ['light', 'dark']) {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 }, colorScheme, timezoneId: 'Europe/Amsterdam' });
    page.on('pageerror', e => errors.push(colorScheme + ': ' + e.message));
    const ok = (v, m) => { console.log((v ? '✓ ' : '✗ ') + m); if (!v) errors.push(colorScheme + ': ' + m); };
    const wacht = ms => page.waitForTimeout(ms * W);
    const tot = async (fn, ms = 4000) => { const eind = Date.now() + ms * W; while (Date.now() < eind) { if (await page.evaluate(fn)) return true; await page.waitForTimeout(50); } return false; };
    // Een camera voor de test: een wit bonnetje op een donkere ondergrond
    await page.addInitScript(() => {
      window.__testCamera = true;
      const md = navigator.mediaDevices || {};
      md.getUserMedia = async () => { const c = document.createElement('canvas'); c.width = 640; c.height = 480; const x = c.getContext('2d');
        const teken = () => { x.fillStyle = '#333'; x.fillRect(0, 0, 640, 480); x.fillStyle = '#fafafa'; x.fillRect(220, 40, 200, 400); x.fillStyle = '#111'; for (let i = 0; i < 12; i++) x.fillRect(240, 70 + i * 28, 150, 6); };
        teken(); window.__camTimer = setInterval(teken, 100); return c.captureStream(10); };
      if (!navigator.mediaDevices) Object.defineProperty(navigator, 'mediaDevices', { value: md });
    });
    await page.goto('file://' + path.join(__dirname, 'ui/index.html'));
    await wacht(250);
    // Een ontvanger die bonnetjes direct krijgt
    await page.evaluate(() => { Android._fa.ec = { ...(Android._fa.ec || {}), url: 'https://cloud.example.invalid', heeftWachtwoord: true }; Android._fa.ontv = [{ id: 'o1', naam: 'Boekhouder Test', kanaal: 'email', aan: 'boek@example.invalid', via: 'eigencloud', actief: true, schema: 'maand', dag: 1, weekdag: 1, tijd: '09:00', leveranciers: [], vanaf: 0, bonnen: 'direct' }]; });

    await page.evaluate(() => { show('facturen'); }); await wacht(150);
    ok(await page.isVisible('#fa-bon'), 'Facturen toont Bonnetje toevoegen');
    await page.click('#fa-bon'); await wacht(150);
    ok(await page.evaluate(() => current === 'facbon' && BACK.facbon === 'facturen'), 'opent het scherm Bonnetje, terug naar Facturen');
    ok(await page.isVisible('#bon-begin') && !(await page.isVisible('#bon-form')), 'begin: kiezen tussen foto en importeren, nog geen formulier');
    ok((await page.textContent('#bon-naar')).includes('Boekhouder Test'), 'zegt waar het bonnetje heen gaat: ' + (await page.textContent('#bon-naar')));

    // ---- Foto maken
    await page.evaluate(() => { Android._bon.herkend = { winkel: 'Restaurant Testlust', datum: '2026-12-05', totaal: '84,50', btw21: '3,12', btw9: '5,94', betaalwijze: 'pin', categorie: 'Zakelijk diner' }; });
    await page.evaluate(() => bonCamera());
    ok(await tot(() => bonCamOpen() && !$('#bon-camfoto').disabled && $('#bon-video').videoWidth > 0), 'camera open met beeld');
    await page.evaluate(() => bonCamKlik());
    ok(await tot(() => !bonCamOpen() && Android._bon.camDicht > 0), 'na de foto gaat de camera dicht');
    ok(await tot(() => Android._bon.paginas.length === 1 && $('#bon-winkel').value === 'Restaurant Testlust', 6000), 'foto rechtgezet, als JPEG naar Java en gelezen');
    ok(await page.evaluate(() => $('#bon-datum').value === '2026-12-05' && $('#bon-totaal').value === '84,50' && $('#bon-btw21').value === '3,12' && $('#bon-btw9').value === '5,94'
      && $('#bon-betaal').value === 'pin' && $('#bon-cat').value === 'Zakelijk diner'), 'velden ingevuld uit de herkenning');
    ok((await page.textContent('#bon-btwhint')).length > 0, 'toont het bedrag zonder btw');
    ok(await page.evaluate(() => !!$('#bon-img').src && $('#bon-img').src.startsWith('data:image/jpeg')), 'het rechtgezette bonnetje staat in beeld');

    // eigen invoer blijft staan als er opnieuw gelezen wordt
    await page.fill('#bon-winkel', 'Mijn eigen naam');
    await page.evaluate(() => { Android._bon.herkend = { winkel: 'Iets anders', totaal: '99,00' }; bonLees(); });
    ok(await tot(() => $('#bon-totaal').value === '99,00'), 'opnieuw lezen: het voorstel wordt bijgewerkt');
    ok(await page.evaluate(() => $('#bon-winkel').value === 'Mijn eigen naam'), 'wat Rene zelf invulde blijft staan');
    await page.fill('#bon-totaal', '84,50');

    // geen winkel = melding, niets bewaard
    await page.fill('#bon-winkel', '');
    await page.click('#bon-bewaar'); await wacht(100);
    ok((await page.textContent('#bon-msg')).includes('winkel') && (await page.evaluate(() => Android._bon.bewaar.length)) === 0, 'zonder winkel: een melding en niets bewaard');
    await page.fill('#bon-winkel', 'Restaurant Testlust');
    await page.fill('#bon-notitie', 'Etentje met klant');
    await page.click('#bon-bewaar');
    ok(await tot(() => Object.values(Android._fa.dos || {}).some(s => s.leverancier === 'bonnetjes' && s.leverancierNaam === 'Restaurant Testlust')), 'bewaard in het dossier');
    const g = await page.evaluate(() => Android._bon.bewaar[0][1]);
    ok(g.winkel === 'Restaurant Testlust' && g.totaal === '84.50' && g.btw21 === '3.12' && g.btw9 === '5.94' && g.betaalwijze === 'pin' && g.notitie === 'Etentje met klant', 'alle velden gaan mee naar Java');
    ok(await page.evaluate(() => Object.values(Android._fa.dos).find(s => s.leverancier === 'bonnetjes').verzonden.o1.ok), 'meteen verstuurd aan de ontvanger met bonnetjes direct');
    ok(await tot(() => !bon.huidig && !$('#bon-begin').hidden), 'daarna weer klaar voor het volgende bonnetje');

    // hetzelfde bonnetje nog eens: eerst een vraag
    await page.evaluate(() => { bonNieuweFoto((() => { const c = document.createElement('canvas'); c.width = 300; c.height = 500; const x = c.getContext('2d'); x.fillStyle = '#fff'; x.fillRect(0, 0, 300, 500); return c; })()); });
    ok(await tot(() => Android._bon.paginas.length === 1 && bon.huidig && bon.huidig.versie > 0), 'nieuwe foto verwerkt');
    await page.evaluate(() => { const zet = (id, v) => { $('#bon-' + id).value = v; }; zet('winkel', 'restaurant testlust'); zet('datum', '2026-12-05'); zet('totaal', '84,50'); });
    await page.click('#bon-bewaar'); await wacht(150);
    ok(await page.evaluate(() => Android._bon.bewaar.length === 1 && $('#modal-title').textContent.includes('al') && !!_modalCb), 'zelfde winkel, dag en bedrag: eerst een vraag');
    await page.evaluate(() => closeModal(null)); await wacht(100);
    ok(await page.evaluate(() => Android._bon.bewaar.length === 1), 'Annuleren: niet nog eens bewaard');
    await page.evaluate(() => bonAnnuleer()); await wacht(80);
    ok(await page.evaluate(() => !bon.huidig && Android._bon.paginas.length === 0), 'annuleren: de foto is weg');

    // ---- Meer bestanden tegelijk importeren
    const jpeg = await page.evaluate(() => { const c = document.createElement('canvas'); c.width = 200; c.height = 320; const x = c.getContext('2d'); x.fillStyle = '#222'; x.fillRect(0, 0, 200, 320); x.fillStyle = '#fff'; x.fillRect(30, 20, 140, 280); return c.toDataURL('image/jpeg', 0.8); });
    await page.evaluate(j => { Android._bon.beelden = { tokenaaaa1: j, tokenaaaa2: j }; Android._bon.importUit = { items: [{ token: 'tokenaaaa1', soort: 'pdf' }, { token: 'tokenaaaa2', soort: 'foto' }, { token: 'tokenaaaa3', soort: 'foto' }], fouten: 1 };
      Android._bon.herkend = { winkel: 'Kiosk Test', datum: '2026-11-30', totaal: '4,20', betaalwijze: 'contant' }; }, jpeg);
    await page.evaluate(() => bonImport());
    ok(await tot(() => bon.huidig && bon.huidig.soort === 'pdf' && $('#bon-winkel').value === 'Kiosk Test'), 'import: de eerste (PDF) staat klaar en is gelezen');
    ok((await page.textContent('#bon-rij')).includes('1') && (await page.textContent('#bon-rij')).includes('3'), 'toont welk bonnetje van hoeveel: ' + await page.textContent('#bon-rij'));
    ok(await page.evaluate(() => Android._bon.lees.some(l => l[0] === 'tokenaaaa1')), 'een PDF wordt gelezen met zijn eigen bestand');
    ok(await page.evaluate(() => $('#bon-modus').hidden && $('label[for="bon-modus"]').hidden), 'bij een PDF geen keuze voor de soort scan');
    await page.click('#bon-bewaar');
    ok(await tot(() => bon.huidig && bon.huidig.soort === 'foto' && Android._bon.paginas.length === 1), 'na bewaren de volgende (een foto)');
    ok(await page.evaluate(() => Android._bon.bewaar[1][0] === 'tokenaaaa1'), 'de PDF is bewaard zoals hij is (zijn token)');
    await page.click('#bon-overslaan');
    ok(await tot(() => !bon.huidig && Android._bon.weg.includes('tokenaaaa2') && Android._bon.weg.includes('tokenaaaa3')), 'overslaan; een bestand dat niet te lezen is wordt overgeslagen en opgeruimd');

    // ---- Ontvanger: keuze voor bonnetjes
    await page.evaluate(() => { faNaar('facaanl'); }); await wacht(150);
    await page.evaluate(() => foOpen ? foOpen('o1') : null).catch(() => {});
    await page.evaluate(() => { if (current !== 'facontv') { const o = Android._fa.ontv[0]; foForm(o, false); } }); await wacht(120);
    ok(await page.evaluate(() => current === 'facontv' && $('#fo-bonnen').value === 'direct'), 'ontvanger: Bonnetjes staat op meteen');
    await page.evaluate(() => uiTab('#fo-tabs', 'wat'));
    await page.selectOption('#fo-bonnen', 'schema');
    await page.evaluate(() => foBewaar()); await wacht(150);
    ok(await page.evaluate(() => (Android._fa.ontv[0] || {}).bonnen === 'schema'), 'keuze bewaard: met de facturen mee');
    await page.evaluate(() => { faNaar('facbon'); bonTeken(); }); await wacht(80);
    ok((await page.textContent('#bon-naar')).includes('met de facturen'), 'het bonnetjesscherm zegt het ook');

    // ---- Een bonnetje in het dossier
    const sha = await page.evaluate(() => Object.values(Android._fa.dos).find(s => s.leverancier === 'bonnetjes').sha);
    await page.evaluate(s => { faNaar('facdos'); fdLaad(); fsToon(s); }, sha); await wacht(150);
    ok(await page.evaluate(() => !$('#fs-bonrij').hidden && $('#fs-btw21').value === '3,12' && $('#fs-betaalw').value === 'pin' && $('#fs-verval').closest('div').parentElement.hidden), 'dossier: een bonnetje toont btw per tarief en betaalwijze, geen vervaldatum');
    await page.fill('#fs-btw9', '6,00');
    await page.evaluate(() => fsBewaar()); await wacht(100);
    ok(await page.evaluate(s => Android._fa.dos[s].meta.btw9 === '6,00', sha), 'aanpassen in het dossier bewaart de btw per tarief');

    // tekst van buiten blijft tekst
    await page.evaluate(() => { Android._bon.herkend = { winkel: '<img src=x onerror="window.__xss=1">' }; Android._fa.dos.x = { sha: 'x'.repeat(64), leverancier: 'bonnetjes', leverancierNaam: '<b onmouseover=1>W</b>', opgehaald: 1, verzonden: {}, meta: { categorie: '"><img src=x onerror="window.__xss=1">' } }; fdLaad(); faNaar('facbon'); bonTeken(); }); await wacht(100);
    ok(await page.evaluate(() => !window.__xss && !document.querySelector('#bon-winkels img, #bon-cats img')), 'namen en categorieën uit het dossier komen als tekst in de suggesties');
    await page.close();
  }
  await browser.close();
  console.log('errors', errors);
  process.exit(errors.length ? 1 : 0);
})();
