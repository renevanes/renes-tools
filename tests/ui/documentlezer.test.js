// Documentlezer (wens van Rene, 01-12-2026): een bestand kiezen, het model van Java leesbaar tonen (koppen, opmaak, lijsten,
// tabellen, plaatjes, links), tekst van buiten alleen als tekst, een zip of e-mail met bestanden die je opent (en Terug),
// PDF/e-boek/media elders openen, zoeken met markeren, voorlezen, naar de kluis, omzetten naar PDF, Openen met en sluiten.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => !!TOOLS.doclezer && BACK.doclezer === 'home' && !!document.getElementById('tile-doclezer')), 'tool, tegel en terug geregistreerd');
    await pg.evaluate(() => show('doclezer')); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#dl-leeg') && /Bestand openen/.test(await pg.textContent('#dl-leeg')) && !(await pg.isVisible('#dl-kop')), 'leeg: één knop Bestand openen');
    // Kiezen: Bestand op de telefoon (het menu van bronKies)
    await pg.evaluate(() => dlKies()); await pg.waitForTimeout(100);
    if (await pg.isVisible('#sheet.on')) { await pg.evaluate(() => [...$('#sheet-acts').children].find(x => /telefoon/.test(x.textContent)).click()); }
    await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => Android._dlz.calls.some(c => c[0] === 'kies')), 'kiezen gaat naar Java');
    ok(await pg.isVisible('#dl-kop') && (await pg.textContent('#dl-naam')) === 'Verslag.docx' && /Word-document/.test(await pg.textContent('#dl-wat')), 'kop met naam en soort');
    ok(!(await pg.isVisible('#dl-elders')), 'Word-document: geen knop Openen (de inhoud staat er al)');
    ok(await pg.evaluate(() => $('#dl-naam').getAttribute('translate') === 'no' && $('#dl-doc').getAttribute('translate') === 'no'), 'naam en inhoud niet vertaald');
    ok(await pg.evaluate(() => !!$('#dl-doc h2') && [...$('#dl-doc').querySelectorAll('span')].some(s => s.textContent === 'jaarverslag' && s.style.fontWeight === '700')), 'koppen en vet');
    ok(await pg.evaluate(() => [...$('#dl-doc').querySelectorAll('.dl-li .dl-teken')].map(e => e.textContent).join('|') === '1.|2.|•'), 'genummerde lijst en opsomming');
    ok(await pg.evaluate(() => $('#dl-doc table th') && $('#dl-doc table th').textContent === 'Naam' && $('#dl-doc table').rows.length === 3), 'tabel met kopregel');
    ok(await pg.evaluate(() => { const imgs = [...$('#dl-doc').querySelectorAll('img')]; return imgs.length === 1 && imgs[0].src.startsWith('data:image/png'); }), 'alleen plaatjes als data:image (niet van internet)');
    ok(await pg.evaluate(() => !$('#dl-doc').querySelector('img[src="x"]') && $('#dl-doc').textContent.includes('<img src=x onerror=alert(1)>')), 'HTML uit het bestand staat er als tekst');
    ok(await pg.evaluate(() => { const a = [...$('#dl-doc').querySelectorAll('a')]; return a.length === 1 && a[0].getAttribute('href') === '#' && a[0].textContent === 'de website'; }), 'alleen https-links klikbaar, javascript: niet');
    await pg.evaluate(() => { window._open = []; const o = Android.openUrl; Android.openUrl = u => window._open.push(u); window._oo = o; });
    await pg.click('#dl-doc a'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => window._open[0] === 'https://example.org/'), 'een link opent via Android.openUrl');
    await pg.evaluate(() => { Android.openUrl = window._oo; });
    // Zoeken
    await pg.click('#dl-zoekknop'); await pg.fill('#dl-zoekin', 'jaarverslag'); await pg.waitForTimeout(450);
    ok(await pg.evaluate(() => $('#dl-doc').querySelectorAll('mark.dl-hit').length === 3 && $('#dl-doc').querySelectorAll('mark.cur').length === 1), 'zoeken markeert alles (ook hoofdletters)');
    ok(/1 van 3/.test(await pg.textContent('#dl-zoekn')), 'teller 1 van 3');
    await pg.press('#dl-zoekin', 'Enter'); await pg.waitForTimeout(50);
    ok(/2 van 3/.test(await pg.textContent('#dl-zoekn')), 'Enter = volgende');
    await pg.fill('#dl-zoekin', 'onbekendwoord'); await pg.waitForTimeout(450);
    ok(/Niet gevonden/.test(await pg.textContent('#dl-zoekn')) && !(await pg.evaluate(() => $('#dl-doc').querySelector('mark'))), 'niet gevonden, oude markeringen weg');
    await pg.evaluate(() => dlZoekSluit());
    ok(await pg.evaluate(() => $('#dl-doc').textContent.includes('Het jaarverslag eindigt hier.')), 'na zoeken is de tekst heel');
    // Voorlezen
    await pg.evaluate(() => { window._lees = null; window._spT = spText; spText = (s, src) => { window._lees = s; }; dlVoorlezen(); spText = window._spT; });
    ok(await pg.evaluate(() => /Jaarverslag/.test(window._lees) && /Leden, 42/.test(window._lees) && !/<img/.test('') ), 'voorlezen: de platte tekst, ook de tabel');
    // Opslaan (in de kluis)
    ok((await pg.textContent("#dl-kluisknop")).trim() === "Opslaan", "knop heet Opslaan");
    await pg.evaluate(() => { Android._kl.open = true; dlNaarKluis(); }); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => Android._dlz.calls.some(c => c[0] === 'kluis' && c[1] === 'Verslag.docx')), 'naar de kluis (na ontgrendelen)');
    ok(/documentenkluis/.test(await pg.textContent('#toast')), 'melding bewaard');
    // Omzetten naar PDF
    await pg.evaluate(() => { window._kc = null; window._kcN = kcNaMaken; kcNaMaken = i => { window._kc = i; return true; }; dlPdf(); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => window._kc && window._kc[0].name === 'Jaarverslag.pdf' && window._kc[0].source === 'lezer'), 'omzetten naar PDF: daarna vanzelf de kluis in (herkomst lezer)');
    await pg.evaluate(() => { kcNaMaken = window._kcN; });
    // Word als pagina met opmaak (wens van Rene, 14-12-2026)
    await pg.evaluate(() => { Android._dlz.kies = 'Nieuwsbrief.docx'; dlKies(); }); await pg.waitForTimeout(100);
    if (await pg.isVisible('#sheet.on')) await pg.evaluate(() => [...$('#sheet-acts').children].find(x => /telefoon/.test(x.textContent)).click());
    await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => $('#dl-doc').classList.contains('dl-pagina') && getComputedStyle($('#dl-doc')).backgroundColor === 'rgb(255, 255, 255)' && !$('#dl-doc .dl-titel')), 'Word: witte pagina, ook in ' + scheme + ', zonder dubbele titel');
    ok(await pg.evaluate(() => { const h = $('#dl-doc .dl-h'), s = h.querySelector('span'); return getComputedStyle(h).textAlign === 'center' && s.style.color === 'rgb(47, 84, 150)' && parseFloat(getComputedStyle(s).fontSize) > parseFloat(getComputedStyle($('#dl-doc')).fontSize) * 2; }), 'kop: kleur, grootte en gecentreerd');
    ok(await pg.evaluate(() => { const p = $('#dl-doc .dl-p'), sp = [...p.querySelectorAll('span')]; return p.style.backgroundColor === 'rgb(238, 238, 238)' && p.style.textIndent.startsWith('max(-') && sp[0].style.color === 'rgb(192, 0, 0)' && sp[1].style.backgroundColor === 'rgb(255, 255, 0)'; }), 'alinea: achtergrond, inspringen, kleur en markering');
    ok(await pg.evaluate(() => { const s = [...$('#dl-doc .dl-p').querySelectorAll('span')][2]; return s.textContent === 'boos' && !s.style.color && !s.style.background && !s.style.fontSize; }), 'een rare kleur of grootte wordt niet gebruikt');
    ok(await pg.evaluate(() => !!$('#dl-doc .dl-wit') && $('#dl-doc img.dl-beeld').style.width === '49.9%' && $('#dl-doc td').style.backgroundColor === 'rgb(31, 78, 121)'), 'witregel, plaatje op zijn breedte, tabelcel met kleur');
    ok(await pg.evaluate(() => getComputedStyle($('#dl-doc td')).color === 'rgb(255, 255, 255)'), 'tekst zonder eigen kleur op een donkere cel wordt wit (zoals in Word)');
    await pg.evaluate(() => { Android._dlz.kies = ''; });
    // Een zip: bestanden openen, Terug
    await pg.evaluate(() => { Android._dlz.kies = 'Map.zip'; dlKies(); }); await pg.waitForTimeout(100);
    if (await pg.isVisible('#sheet.on')) await pg.evaluate(() => [...$('#sheet-acts').children].find(x => /telefoon/.test(x.textContent)).click());
    await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => $('#dl-doc').querySelectorAll('.dl-bestand').length === 3) && /Zip-bestand/.test(await pg.textContent('#dl-wat')), 'zip: de bestanden als rijen');
    ok(!(await pg.isVisible('#dl-zoekknop')), 'zip zonder tekst: geen zoekknop');
    await pg.click('.dl-bestand >> nth=0'); await pg.waitForTimeout(250);
    ok((await pg.textContent('#dl-naam')) === 'Verslag.docx' && await pg.isVisible('#dl-terug'), 'een bestand uit de zip opent erbovenop, met Terug');
    ok(await pg.evaluate(() => goBack() === true) && (await pg.textContent('#dl-naam')) === 'Map.zip', 'terug gaat eerst naar de zip');
    ok(!(await pg.isVisible('#dl-terug')), 'in de zip geen Terug-knop');
    await pg.click('.dl-bestand >> nth=1'); await pg.waitForTimeout(250);
    ok(await pg.isVisible('#dl-elders') && /e-reader/.test(await pg.textContent('#dl-elders')), 'e-boek: Openen in de e-reader');
    await pg.click('#dl-elders'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => current === 'ereader' && Android._dlz.calls.some(c => c[0] === 'elders' && c[1] === 'epub')), 'naar de e-reader');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'doclezer'), 'terug uit de e-reader naar de lezer');
    await pg.evaluate(() => dlTerug()); await pg.click('.dl-bestand >> nth=2'); await pg.waitForTimeout(250);
    ok(/Afspelen/.test(await pg.textContent('#dl-elders')), 'video: Afspelen');
    // Een e-mail met kopregels en bijlage
    await pg.evaluate(() => { Android._dlz.kies = 'Brief.eml'; Android._dlz.stapel = []; onDocLezer({ ok: true }); Android._dlOpen('Brief.eml', false); dlLaad(); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => [...$('#dl-doc').querySelectorAll('.dl-meta dt')].map(e => e.textContent).join('|') === 'Van|Onderwerp' && $('#dl-doc').querySelectorAll('.dl-bestand').length === 1), 'e-mail: kopregels en bijlage');
    // Openen met: een fout uit Java is een melding om weg te klikken, daarna gaat de lezer dicht (wens van Rene, 15-12-2026)
    await pg.evaluate(() => { Android._dlz.calls = []; Android._dlz.wacht = JSON.stringify({ error: 'Dit document is beveiligd met een wachtwoord' }); openTool('doclezer'); }); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => $('#modal').classList.contains('on') && /wachtwoord/.test($('#modal-text').textContent) && /niet openen/.test($('#modal-title').textContent) && getComputedStyle($('#modal-cancel')).display === 'none' && current === 'doclezer'), 'Openen met: foutmelding blijft staan tot je hem wegklikt');
    await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !$('#modal').classList.contains('on') && current !== 'doclezer' && !dl.r && Android._dlz.stapel.length === 0 && Android._dlz.calls.some(c => c[0] === 'sluit')), 'na wegklikken: de Documentlezer is dicht');
    // Zelf kiezen dat niet lukt: ook een melding en daarna dicht; terug sluit de melding net zo
    await pg.evaluate(() => { show('doclezer'); Android._dlz.antwoord = { error: 'Dit soort bestand kan de Documentlezer niet openen' }; dlKies(); }); await pg.waitForTimeout(100);
    if (await pg.isVisible('#sheet.on')) await pg.evaluate(() => [...$('#sheet-acts').children].find(x => /telefoon/.test(x.textContent)).click());
    await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => $('#modal').classList.contains('on') && /niet openen/.test($('#modal-text').textContent)), 'kiezen mislukt: melding');
    await pg.evaluate(() => { Android._dlz.antwoord = null; goBack(); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !$('#modal').classList.contains('on') && current !== 'doclezer'), 'terug klikt de melding weg en sluit de lezer');
    // Een bestand uit een zip dat niet lukt: melding, maar de zip blijft open
    await pg.evaluate(() => { show('doclezer'); Android._dlz.stapel = []; Android._dlOpen('Map.zip', false); dlLaad(); }); await pg.waitForTimeout(100);
    await pg.evaluate(() => dlItem(99)); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => $('#modal').classList.contains('on') && /archief/.test($('#modal-text').textContent)), 'zip-item mislukt: melding');
    await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'doclezer' && dl.r && dl.r.naam === 'Map.zip'), 'zip-item mislukt: de zip blijft open');
    await pg.evaluate(() => { Android._dlz.stapel = []; Android._dlOpen('Brief.eml', false); dlLaad(); }); await pg.waitForTimeout(100);
    // Menu en sluiten
    await pg.evaluate(() => dlMenu()); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => [...$('#sheet-acts').children].map(b => b.textContent).join('|').includes('Sluiten')), 'menu met Sluiten');
    await pg.evaluate(() => [...$('#sheet-acts').children].find(x => x.textContent === 'Sluiten').click()); await pg.waitForTimeout(100);
    ok(!(await pg.isVisible('#dl-kop')) && await pg.isVisible('#dl-leeg') && await pg.evaluate(() => Android._dlz.calls.some(c => c[0] === 'sluit')), 'sluiten: alles weg');
    // Wens van Rene (14-12-2026): weg na het verlaten, tenzij Open houden; volledig scherm
    const openDoc = async naam => { await pg.evaluate(n => { show('doclezer'); Android._dlOpen(n, false); dlLaad(); }, naam); await pg.waitForTimeout(80); };
    await openDoc('Verslag.docx');
    await pg.evaluate(() => show('home')); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._dlz.stapel.length === 0 && !dl.r), 'verlaten: het document gaat dicht');
    await pg.evaluate(() => show('doclezer')); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#dl-leeg') && !(await pg.isVisible('#dl-kop')), 'terugkomen: een lege lezer');
    await openDoc('Verslag.docx');
    await pg.evaluate(() => show('melden')); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._dlz.stapel.length === 1), 'even melden: het document blijft');
    await pg.evaluate(() => show('home')); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._dlz.stapel.length === 0), 'daarna naar het startscherm: dicht');
    await openDoc('Verslag.docx');
    await pg.evaluate(() => dlMenu()); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => [...$('#sheet').querySelectorAll('[aria-pressed]')].map(b => b.textContent).join('|').includes('Open houden')), 'menu: tegel Open houden');
    await pg.evaluate(() => [...$('#sheet').querySelectorAll('[aria-pressed]')].find(b => /Open houden/.test(b.textContent)).click()); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => dl.r.houden === true && Android._dlz.houden === true), 'Open houden staat aan');
    await pg.evaluate(() => { closeSheet(); window._dlN = Android._dlz.calls.length; show('home'); }); await pg.waitForTimeout(80);
    await pg.evaluate(() => show('doclezer')); await pg.waitForTimeout(80);
    ok((await pg.textContent('#dl-naam')) === 'Verslag.docx' && await pg.evaluate(() => !Android._dlz.calls.slice(window._dlN).some(c => c[0] === 'sluit')), 'met Open houden: na terugkomen staat het er nog');
    await openDoc('Brief.eml');
    ok(await pg.evaluate(() => dl.r.houden === false), 'een nieuw bestand: Open houden weer uit');
    // Volledig scherm
    await openDoc('Verslag.docx');
    ok(await pg.isVisible('#dl-volknop'), 'knop Volledig scherm in de kop');
    await pg.click('#dl-volknop'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => document.body.classList.contains('dl-vol') && Android._erWin.full === true), 'volledig scherm: ook zonder balken van Android');
    ok(!(await pg.isVisible('#s-doclezer .hdr')) && !(await pg.isVisible('#dl-kop')) && await pg.isVisible('#dl-doc') && await pg.isVisible('#dl-volweg'), 'alleen het document en de knop om eruit te gaan');
    ok(await pg.evaluate(() => goBack() === true && current === 'doclezer' && !document.body.classList.contains('dl-vol') && !Android._erWin.full), 'terug: eerst uit volledig scherm');
    await pg.click('#dl-volknop'); await pg.click('#dl-volweg'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => !dl.vol) && await pg.isVisible('#dl-kop') && !(await pg.isVisible('#dl-volweg')), 'de knop rechtsboven gaat eruit (en verdwijnt)');
    // Leestools op volledig scherm (wens van Rene, 15-12-2026): zoomen, zoeken, voorlezen, naar boven
    await pg.evaluate(() => store.set('dlZoom', 100));
    await pg.click('#dl-volknop'); await pg.waitForTimeout(60);
    ok(await pg.isVisible('#dl-volbalk') && await pg.isVisible('#dl-voortgang'), 'volledig scherm: de balk met leestools en het lijntje bovenin');
    const zoomVan = () => pg.evaluate(() => [document.querySelector('#dl-doc .dl-inhoud').style.zoom, store.get('dlZoom'), document.getElementById('dl-zoompct').textContent]);
    await pg.click('#dl-volbalk [aria-label="Tekst groter"]'); await pg.waitForTimeout(30);
    let zv = await zoomVan(); ok(zv[0] === '1.1' && zv[1] === 110 && zv[2] === '110%', 'groter: 110% en bewaard ' + zv);
    await pg.click('#dl-volbalk [aria-label="Tekst groter"]'); await pg.click('#dl-volbalk [aria-label="Tekst kleiner"]'); await pg.click('#dl-volbalk [aria-label="Tekst kleiner"]'); await pg.click('#dl-volbalk [aria-label="Tekst kleiner"]'); await pg.waitForTimeout(30);
    zv = await zoomVan(); ok(zv[0] === '0.9' && zv[1] === 90, 'kleiner: 90% ' + zv);
    await pg.click('#dl-zoompct'); zv = await zoomVan(); ok(zv[0] === '' && zv[1] === 100 && zv[2] === '100%', 'tik op het percentage: gewone grootte ' + zv);
    await pg.evaluate(() => store.set('dlZoom', 300)); await pg.evaluate(() => dlZoomZet(dlZoomNu()));
    await pg.click('#dl-volbalk [aria-label="Tekst groter"]'); zv = await zoomVan(); ok(zv[1] === 300 && zv[0] === '3', 'niet groter dan 300% ' + zv);
    await pg.click('#dl-volbalk [aria-label="Zoeken in de tekst"]'); await pg.waitForTimeout(30);
    ok(await pg.isVisible('#dl-zoek') && await pg.evaluate(() => getComputedStyle(document.getElementById('dl-zoek')).position === 'fixed'), 'zoeken op volledig scherm: de zoekbalk bovenin');
    await pg.fill('#dl-zoekin', 'jaarverslag'); await pg.waitForTimeout(450);
    ok(/1 van/.test(await pg.textContent('#dl-zoekn')) && await pg.evaluate(() => dl.vol), 'zoeken werkt en blijft op volledig scherm');
    ok(await pg.evaluate(() => goBack() === true && dl.vol && document.getElementById('dl-zoek').hidden), 'terug: eerst de zoekbalk dicht, nog op volledig scherm');
    await pg.click('#dl-volbalk [aria-label="Voorlezen"]'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !!sp.active), 'voorlezen vanuit de balk');
    await pg.click('#dl-volbalk [aria-label="Naar boven"]');
    await pg.click('#dl-doc', { position: { x: 40, y: 200 } }); await pg.waitForTimeout(30);
    ok(await pg.evaluate(() => document.body.classList.contains('dl-rust')) && !(await pg.isVisible('#dl-volbalk')) && !(await pg.isVisible('#dl-volweg')), 'tik op het document: de knoppen weg');
    await pg.click('#dl-doc', { position: { x: 40, y: 200 } }); await pg.waitForTimeout(30);
    ok(await pg.isVisible('#dl-volbalk') && await pg.isVisible('#dl-volweg'), 'nog een tik: de knoppen terug');
    await pg.evaluate(() => { if (typeof spStop === 'function') spStop(); dlZoomZet(100); dlVol(false); });
    ok(!(await pg.isVisible('#dl-volbalk')), 'uit volledig scherm: geen balk');
    await pg.evaluate(() => dlZoomZet(150)); await openDoc('Brief.eml');
    ok(await pg.evaluate(() => document.querySelector('#dl-doc .dl-inhoud').style.zoom === '1.5'), 'de grootte geldt ook voor het volgende document');
    const zm = await pg.evaluate(() => { dlVol(true); dlZoomZet(300); const d = document.getElementById('dl-doc'), a = [dl.vol && d.style.zoom === '' && d.querySelector('.dl-inhoud').style.zoom === '3', Math.round(d.getBoundingClientRect().height), innerHeight]; dlZoomZet(50); const laatste = d.querySelector('.dl-inhoud').getBoundingClientRect().bottom, onder = d.getBoundingClientRect().bottom; a.push(onder - laatste); dlVol(false); return a; });
    ok(zm[0] && zm[3] >= 90, 'zoom schaalt de marges en hoogte van het document niet mee ' + zm);
    await pg.evaluate(() => dlZoomZet(100)); await openDoc('Verslag.docx');
    await pg.evaluate(() => store.set('dlVolMeteen', true)); await openDoc('Brief.eml');
    ok(await pg.evaluate(() => dl.vol), 'Meteen volledig scherm: een nieuw document opent zo');
    await pg.evaluate(() => show('home')); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !dl.vol && !document.body.classList.contains('dl-vol') && !Android._erWin.full && Android._dlz.stapel.length === 0), 'verlaten: volledig scherm uit en het document dicht');
    await openDoc('Map.zip');
    ok(await pg.evaluate(() => dl.vol), 'Meteen volledig scherm: ook een zip');
    await pg.click('.dl-bestand >> nth=0'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => goBack() === true && !dl.vol) && await pg.evaluate(() => goBack() === true && !dl.vol && dl.r.naam === 'Map.zip'), 'terug uit een bestand in de zip: niet opnieuw volledig scherm');
    await pg.evaluate(() => store.set('dlVolMeteen', false));
    // Via de e-reader (een e-boek uit een zip): het document blijft
    await pg.evaluate(() => dlItem(1)); await pg.waitForTimeout(250); await pg.click('#dl-elders'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => current === 'ereader' && Android._dlz.stapel.length === 2), 'naar de e-reader: het document blijft');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'doclezer' && !!dl.r), 'terug uit de e-reader: het document staat er nog');
    // Klaar met openen terwijl je al weg bent: meteen weer dicht
    await pg.evaluate(() => { Android._dlz.traag = 300; Android._dlz.kies = 'Verslag.docx'; Android.docLezerKies(); show('home'); }); await pg.waitForTimeout(500);
    ok(await pg.evaluate(() => Android._dlz.stapel.length === 0), 'later klaar met openen na het verlaten: toch dicht');
    await pg.evaluate(() => { Android._dlz.traag = 30; Android._dlz.kies = ''; show('doclezer'); }); await pg.waitForTimeout(80);
    // Oudere app zonder de brug
    await pg.evaluate(() => { window._dlB = Android.docLezer; Android.docLezer = undefined; dlRender(); });
    ok(await pg.isVisible('#dl-oud') && !(await pg.isVisible('#dl-leeg')), 'oudere app: melding');
    await pg.evaluate(() => { Android.docLezer = window._dlB; dlRender(); });
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
