// Pakketten (wens van Rene, 02-12-2026): een volgcode, link of mail plakken (herkennen, kiezen, postcode als het moet),
// de lijst Onderweg/Bezorgd, één pakket met verloop (tekst van de vervoerder alleen als tekst), Bekijk bij de vervoerder,
// gegevens wijzigen, naar Bezorgd, verwijderen, instellingen (postcode, meldingen via Signalen, Gmail, bewaren) en delen.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => !!TOOLS.pakketten && BACK.pakketten === 'home' && BACK.pakket === 'pakketten' && BACK.pakketset === 'pakketten' && !!document.getElementById('tile-pakketten')), 'tool, tegel en terug geregistreerd');
    await pg.evaluate(() => show('pakketten')); await pg.waitForTimeout(150);
    // De lijst: alleen wat onderweg is, met de stand en het verwachte moment
    const rijen = await pg.evaluate(() => [...document.querySelectorAll('#pa-lijst .pa-item')].map(x => x.textContent));
    // De testbrug zet de bezorging een uur vooruit: vlak voor middernacht is dat morgen
    const dag = await pg.evaluate(() => rgIsToday(pa.d.zendingen.find(z => z.id === 'p1').stand.eta.van) ? 'vandaag' : 'morgen');
    ok(rijen.length === 2 && /Schoenen/.test(rijen[0]) && /bezorger is onderweg/.test(rijen[0]) && rijen[0].includes('Verwacht ' + dag + ' tussen'), 'onderweg: de stand met het verwachte moment, eerstvolgende eerst');
    ok(/Vul de postcode in/.test(rijen[1]), 'PostNL zonder postcode: vraagt om de postcode');
    ok(/2 pakketten onderweg/.test(await pg.textContent('#pa-stand')), 'de stand bovenaan');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#pa-lijst .pa-item b')].every(x => x.getAttribute('translate') === 'no')), 'namen niet vertaald');
    await pg.evaluate(() => paFilter('klaar')); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => { const r = [...document.querySelectorAll('#pa-lijst .pa-item')]; return r.length === 1 && r[0].querySelector('b').textContent === '<b>Boek</b>' && !r[0].querySelector('b b') && /Bezorgd op/.test(r[0].textContent); }), 'bezorgd: naam als tekst, met de dag');
    await pg.evaluate(() => paFilter('open'));
    // Toevoegen: een mail plakken met een link van DHL
    await pg.click('#pa-toevoeg'); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#pa-nieuw') && !(await pg.isVisible('#pa-toevoeg')), 'het toevoegen gaat open (één hoofdknop)');
    await pg.fill('#pa-plak', 'Hoi, je bestelling is verzonden. Volg hem: https://www.example.org/x?tc=JVGL01234567890123 bezorgadres 3011 AB'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => $('#pa-vervoerder').value === 'dhl' && $('#pa-pc').value === '3011AB'), 'vervoerder en postcode herkend');
    ok(!(await pg.isVisible('#pa-pc-r')), 'DHL: geen postcode nodig');
    await pg.fill('#pa-naam', 'Jas'); await pg.click('#pa-volg'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => { const c = Android._pa.calls.find(x => x[0] === 'toevoegen'); return c && c[1].code === 'JVGL01234567890123' && c[1].vervoerder === 'dhl' && c[1].naam === 'Jas' && c[1].bron === 'hand'; }), 'toevoegen gaat naar Java');
    ok(!(await pg.isVisible('#pa-nieuw')) && await pg.evaluate(() => [...document.querySelectorAll('#pa-lijst .pa-item b')].some(x => x.textContent === 'Jas')), 'daarna staat hij in de lijst');
    // Meer codes: kiezen
    await pg.evaluate(() => paNieuw()); await pg.fill('#pa-plak', 'JVGL01111111111 en 3SABCD123456789'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => document.querySelectorAll('#pa-gevonden .pa-keus').length === 2), 'twee codes: kiezen');
    await pg.click('#pa-gevonden .pa-keus >> nth=1'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => $('#pa-vervoerder').value === 'postnl' && !$('#pa-pc-r').hidden && $('#pa-gevonden .pa-keus.on').textContent.includes('3SABCD')), 'PostNL gekozen: postcode gevraagd');
    await pg.fill('#pa-plak', 'zomaar wat tekst zonder iets'); await pg.waitForTimeout(80);
    ok(/geen volgcode/.test(await pg.textContent('#pa-gevonden')), 'geen code: dat staat er');
    await pg.click('#pa-volg'); await pg.waitForTimeout(50);
    ok(/geen volgcode/.test(await pg.textContent('#toast')), 'volgen zonder code: een melding');
    await pg.evaluate(() => paNieuwDicht());
    // Eén pakket
    await pg.evaluate(() => paOpen('p1')); await pg.waitForTimeout(120);
    ok(await pg.evaluate(() => current === 'pakket'), 'het pakket opent');
    ok((await pg.textContent('#pak-h1')) === 'Schoenen' && /onderweg naar je toe/.test(await pg.textContent('#pak-fase')) && await pg.isVisible('#pak-eta'), 'kop, stand en verwacht');
    const lijn = await pg.evaluate(() => [...document.querySelectorAll('#pak-lijn li')].map(x => x.textContent));
    ok(lijn.length === 3 && /Rotterdam/.test(lijn[0]) && /Wordt gesorteerd/.test(lijn[1]), 'het verloop, nieuwste eerst, met de plaats');
    ok(await pg.evaluate(() => !$('#pak-lijn img') && $('#pak-lijn').textContent.includes('<img src=x onerror=alert(1)>')), 'tekst van de vervoerder staat er als tekst');
    await pg.evaluate(() => { window._open = []; window._oo = Android.openUrl; Android.openUrl = u => window._open.push(u); });
    await pg.click('#pak-web'); await pg.waitForTimeout(30);
    ok(await pg.evaluate(() => window._open[0] === 'https://www.example.org/volg/JVGL09999999990000000001'), 'Bekijk bij de vervoerder opent het adres van Java');
    await pg.evaluate(() => { Android.openUrl = window._oo; });
    await pg.evaluate(() => pakNu()); await pg.waitForTimeout(120); // in het menu ⋯ (pakketten-scherm.test.js)
    ok(await pg.evaluate(() => Android._pa.calls.some(c => c[0] === 'bijwerken' && c[1] === 'p1')), 'Nu nakijken voor dit pakket');
    await pg.fill('#pak-naam', 'Nieuwe schoenen'); await pg.dispatchEvent('#pak-naam', 'change'); await pg.waitForTimeout(50);
    ok((await pg.textContent('#pak-h1')) === 'Nieuwe schoenen' && await pg.evaluate(() => !pa.bezig && $('#pak-bezig').hidden), 'naam wijzigen (blijft niet op bezig staan)');
    await pg.fill('#pak-pc', ''); await pg.dispatchEvent('#pak-pc', 'change'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !pa.bezig && $('#pak-bezig').hidden), 'dezelfde postcode: niet bezig');
    await pg.fill('#pak-pc', 'abc'); await pg.dispatchEvent('#pak-pc', 'change'); await pg.waitForTimeout(50);
    ok(/geen postcode/.test(await pg.textContent('#toast')), 'een verkeerde postcode wordt geweigerd');
    await pg.evaluate(() => pakMenu()); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => [...$('#sheet-acts').children].map(x => x.textContent).join('|').includes('Naar Bezorgd')), 'menu: kopiëren, naar Bezorgd, verwijderen');
    await pg.evaluate(() => [...$('#sheet-acts').children].find(x => /kopi/.test(x.textContent)).click()); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => Android._copied === 'JVGL09999999990000000001'), 'volgcode kopiëren');
    await pg.evaluate(() => pakArchief(true)); await pg.waitForTimeout(50);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => ![...document.querySelectorAll('#pa-lijst .pa-item b')].some(x => /schoenen/.test(x.textContent))), 'naar Bezorgd: weg uit Onderweg');
    await pg.evaluate(() => { pa.id = 'p2'; pakWeg(); }); await pg.waitForTimeout(80);
    await pg.evaluate(() => { $('#modal-ok').click(); }); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._pa.calls.some(c => c[0] === 'weg' && c[1] === 'p2')), 'verwijderen na een vraag');
    // Instellingen
    await pg.evaluate(() => show('pakketset')); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => $('#pas-meld').getAttribute('aria-checked') === 'true' && $('#pas-mail').getAttribute('aria-checked') === 'false' && $('#pas-bewaar').value === '14'), 'instellingen: meldingen aan, Gmail uit, twee weken');
    await pg.fill('#pas-pc', '3011 AB'); await pg.dispatchEvent('#pas-pc', 'change'); await pg.waitForTimeout(30);
    await pg.click('#pas-mail'); await pg.waitForTimeout(30);
    await pg.selectOption('#pas-bewaar', '30'); await pg.waitForTimeout(30);
    ok(await pg.evaluate(() => { const i = Android._paInit().instellingen; return i.postcode === '3011AB' && i.mail === true && i.bewaarDagen === 30; }), 'postcode, Gmail en bewaren worden bewaard');
    // Postcode uit Stamgegevens
    await pg.evaluate(() => { const i = Android._paInit().instellingen; i.postcode = ''; i.stamPostcode = ''; paLaad(); pasRender(); });
    ok(await pg.evaluate(() => $('#pas-stam').getAttribute('aria-checked') === 'true' && /Nog niet overgenomen/.test($('#pas-stamstand').textContent) && !$('#pas-stamopen').hidden), 'postcode uit Stamgegevens: standaard aan, nog niet overgenomen, knop Stamgegevens openen');
    await pg.evaluate(() => { window._tsV = window.tsVerborgen; window.tsVerborgen = () => false; Android._paInit().instellingen.stamPostcode = '3011AB'; paLaad(); pasRender(); });
    ok(await pg.evaluate(() => /Overgenomen uit Stamgegevens: 3011AB/.test($('#pas-stamstand').textContent) && $('#pas-stamopen').hidden && $('#pas-pc').placeholder === '3011AB'), 'overgenomen: de postcode staat erbij');
    ok(await pg.evaluate(() => paPc() === '3011AB' && Android._paUit().zendingen.every(z => !z.postcodeNodig)), 'PostNL gebruikt de postcode uit Stamgegevens');
    await pg.evaluate(() => { window.tsVerborgen = tool => tool === 'masterdata'; pasRender(); });
    ok(await pg.evaluate(() => $('#pas-stamstand').textContent === 'Overgenomen uit Stamgegevens.' && $('#pas-pc').placeholder === '1234 AB'), 'Stamgegevens op slot: de postcode zelf niet tonen');
    await pg.evaluate(() => { window.tsVerborgen = window._tsV; });
    await pg.click('#pas-stam'); await pg.waitForTimeout(30);
    ok(await pg.evaluate(() => { const i = Android._paInit().instellingen; return i.stamgegevens === false && i.stamPostcode === '' && paPc() === '' && $('#pas-stamstand').textContent === ''; }), 'uit: niets meer uit Stamgegevens');
    await pg.click('#pas-stam'); await pg.waitForTimeout(30);
    await pg.click('#pas-mailnu'); await pg.waitForTimeout(120);
    ok(await pg.evaluate(() => Android._pa.calls.some(c => c[0] === 'mail')) && /nieuw pakket/.test(await pg.textContent('#toast')), 'nu zoeken in Gmail');
    await pg.evaluate(() => { Android._pa.gmail = false; paLaad(); pasRender(); });
    ok(await pg.isVisible('#pas-kopp') && !(await pg.isVisible('#pas-mailnu')) && /geen toegang tot Gmail/.test(await pg.textContent('#pas-mailstand')), 'zonder Gmail: koppelen bij Facturen');
    await pg.evaluate(() => { Android._pa.gmail = true; });
    // Delen vanuit een andere app
    await pg.evaluate(() => { Android._pa.deel = 'Je pakket van DPD: 01234567890123'; openTool('pakketten'); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !$('#pa-nieuw').hidden && $('#pa-vervoerder').value === 'dpd' && pa.bron === 'gedeeld'), 'gedeelde tekst: toevoegen staat klaar');
    await pg.evaluate(() => { Android._pa.deel = 'x'.repeat(30000) + ' JVGL0777777777777777'; openTool('pakketten'); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => pa.gev.length === 1 && pa.gev[0].code === 'JVGL0777777777777777' && $('#pa-vervoerder').value === 'dhl'), 'lange gedeelde tekst: de code achteraan wordt toch gevonden');
    await pg.evaluate(() => paNieuwDicht());
    // Signalen kent de bron
    ok(await pg.evaluate(() => typeof SN_SOORTEN.pakketten[0]() === 'string' && snSoortKan('pakketten') && snDoel({ open: 'pakketten' }) === 'Pakketten'), 'Signalen: bron Pakketten en Open in Pakketten');
    ok(await pg.evaluate(() => snDoel({ open: 'javascript:alert(1)' }) === ''), 'Signalen opent geen andere bestemmingen');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
