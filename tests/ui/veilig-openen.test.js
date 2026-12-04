// Veilig openen (wens van Rene, 04-12-2026): een link of hele tekst plakken of delen, de links nagekeken op de telefoon
// (oordeel en bevindingen), Eindbestemming opzoeken (de weg van de link), Veilig openen (het afgeschermde venster, met een
// vraag bij een ernstige link), Meer (browser na een vraag, kopiëren), alles als tekst en niets bewaard na het verlaten.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => !!TOOLS.veiligopenen && BACK.veiligopenen === 'home' && !!document.getElementById('tile-veiligopenen') && TILE_TOOL['tile-veiligopenen'] === 'veiligopenen'), 'tool, tegel en terug geregistreerd');
    await pg.evaluate(() => show('veiligopenen')); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#vo-in') && !(await pg.isVisible('#vo-oud')), 'invoer zichtbaar');
    ok(await pg.evaluate(() => document.querySelectorAll('#s-veiligopenen .big:not(.tonal):not(.ghost)').length === 1), 'één hoofdknop (Controleren)');
    ok(!(await pg.isVisible('#vo-net')), 'zonder link: nog geen regel over internet');
    // Leeg
    await pg.click('#vo-check'); await pg.waitForTimeout(50);
    ok(/Plak eerst een link/.test(await pg.textContent('#toast')), 'leeg: een melding');
    // Een tekst met drie links en een opdracht voor een andere app
    // Alleen een opdracht voor een andere app
    await pg.fill('#vo-in', 'tel:0612345678'); await pg.click('#vo-check'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => { const k = document.querySelectorAll('#vo-uit .vo-link'); return k.length === 1 && /Geen gewone weblink/.test(k[0].textContent) && /andere app \(tel:\)/.test(k[0].textContent) && !k[0].querySelector('button'); }), 'tel: geen website, geen knoppen');
    ok(!(await pg.isVisible('#vo-net')), 'geen weblink: geen regel over internet');
    // Een tekst met drie links
    await pg.fill('#vo-in', 'Beste klant, log in via https://rabobank-veilig.example/login of kijk op rabobank.nl en bit.ly/abc');
    await pg.click('#vo-check'); await pg.waitForTimeout(80);
    ok(/3 links nagekeken/.test(await pg.textContent('#vo-stand')), 'de stand: aantal nagekeken links');
    const kaarten = await pg.evaluate(() => [...document.querySelectorAll('#vo-uit .vo-link')].map(k => ({ klas: k.className, tekst: k.textContent })));
    ok(kaarten.length === 3, 'een kaart per link');
    ok(/vo-hoog/.test(kaarten[0].klas) && /Ernstig/.test(kaarten[0].tekst) && /Noemt Rabobank, maar is niet van Rabobank/.test(kaarten[0].tekst) && /rabobank\.nl/.test(kaarten[0].tekst), 'nagemaakte naam: Ernstig, met het echte adres');
    ok(/vo-officieel/.test(kaarten[1].klas) && /Dit adres is van Rabobank/.test(kaarten[1].tekst) && /geen garantie/.test(kaarten[1].tekst), 'echt adres: van wie, en geen garantie');
    ok(/Zonder http of https ervoor/.test(kaarten[1].tekst), 'zonder schema: Tools leest hem als https');
    ok(/vo-midden/.test(kaarten[2].klas) && /Verkorte link \(bit\.ly\)/.test(kaarten[2].tekst), 'verkorte link: Let op');
    ok(await pg.isVisible('#vo-net') && !(await pg.isVisible('#vo-geen-venster')), 'de regel over internet staat zichtbaar');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#vo-uit .vo-host, #vo-uit .vo-url, #vo-uit .vo-bev b, #vo-uit .vo-bev span')].every(x => x.closest('[translate="no"]'))), 'adressen en bevindingen niet vertaald');
    ok(await pg.evaluate(() => { const k = document.querySelector('#vo-l0 .vo-bev li'); return k && k.className === 'hoog' && /Ernstig/.test(k.querySelector('small').textContent); }), 'bevinding met ernst');
    // Eindbestemming opzoeken
    await pg.evaluate(() => { Android._vo.traag = 150; });
    await pg.click('#vo-l2 .vo-knoppen button >> text=Eindbestemming opzoeken'); await pg.waitForTimeout(30);
    ok(await pg.isVisible('#vo-weg2 .wacht'), 'opzoeken: zichtbaar wachten');
    await pg.waitForTimeout(250);
    const weg = await pg.evaluate(() => ({ stappen: [...document.querySelectorAll('#vo-weg2 .vo-stappen li')].map(x => x.textContent), tekst: $('#vo-weg2').textContent }));
    ok(weg.stappen.length === 2 && /De link zelf/.test(weg.stappen[0]) && /bit\.ly\/abc/.test(weg.stappen[0]) && /Doorgestuurd door de server/.test(weg.stappen[1]) && /example\.com\/eind/.test(weg.stappen[1]), 'de weg van de link, stap voor stap');
    ok(/Titel van de pagina: Voorbeeldpagina/.test(weg.tekst) && /Eindbestemming: Geen aanwijzingen gevonden/.test(weg.tekst), 'titel en de eindbestemming nagekeken');
    ok(await pg.evaluate(() => Android._vo.calls.some(c => c[0] === 'volg' && c[1] === 'https://bit.ly/abc')), 'het adres gaat naar Java');
    // Tekst van buiten (titel, stappen, foutcode, bestand) alleen als tekst
    await pg.evaluate(() => { Android._vo.traag = 20; Android._vo.volg = { ok: true, stappen: [{ url: 'https://a.example/<img src=x onerror=window._xss=1>', soort: 'start', code: 302 }, { url: 'https://b.example/"><svg onload=window._xss=2>', soort: 'script', code: 404 }], eind: 'https://b.example/x', code: 404, titel: '<img src=x onerror=window._xss=3>', type: 'application/<b>x</b>', controle: { ok: true, oordeel: 'midden', bevindingen: [{ soort: 'platform', ernst: 'midden', platform: '<img src=x onerror=window._xss=4>' }] } }; });
    await pg.click('#vo-l0 .vo-knoppen button >> text=Eindbestemming opzoeken'); await pg.waitForTimeout(120);
    const kwaad = await pg.evaluate(() => ({ img: !!document.querySelector('#vo-weg0 img, #vo-weg0 svg, #vo-weg0 b b'), xss: window._xss, tekst: $('#vo-weg0').textContent }));
    ok(!kwaad.img && !kwaad.xss && /onerror=window\._xss=3/.test(kwaad.tekst) && /Doorgestuurd door een script · 404/.test(kwaad.tekst), 'tekst van de website staat er als tekst');
    ok(/foutcode 404/.test(kwaad.tekst) && /geen webpagina maar een bestand/.test(kwaad.tekst) && /Pagina op <img/.test(kwaad.tekst), 'foutcode, bestand en bevinding van de eindbestemming');
    await pg.evaluate(() => { Android._vo.volg = { ok: false, stappen: [{ url: 'https://c.example/', soort: 'start', code: 0 }], reden: 'intern' }; });
    await pg.click('#vo-l1 .vo-knoppen button >> text=Eindbestemming opzoeken'); await pg.waitForTimeout(80);
    ok(/thuisnetwerk. Tools gaat daar niet heen/.test(await pg.textContent('#vo-weg1')), 'gestopt: waarom');
    // Kwaadaardige uitkomst van de controle zelf
    await pg.evaluate(() => { window._vc = Android.veiligControleer; Android.veiligControleer = () => JSON.stringify({ links: [
      { ok: true, url: 'https://x.example/<img src=x onerror=window._xss=5>', host: 'x.example', weergave: '<img src=x onerror=window._xss=6>.x.example', domein: 'x.example', oordeel: 'hoog', officieel: '<b>Bank</b>', bevindingen: [{ soort: 'merknaam', ernst: 'hoog', merk: '<img src=x onerror=window._xss=7>', echt: 'a.example', domein: 'x.example' }, { soort: '<script>', ernst: '"><img>' }] },
      { ok: false, invoer: '<img src=x onerror=window._xss=8>', reden: 'geen-web', schema: '<i>js</i>' }] }); });
    await pg.click('#vo-check'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !document.querySelector('#vo-uit img, #vo-uit i, #vo-uit .vo-link b b') && !window._xss && $('#vo-uit').textContent.includes('onerror=window._xss=7')), 'adres, naam en merk als tekst; onbekende bevinding weggelaten');
    await pg.evaluate(() => { Android.veiligControleer = window._vc; });
    // Een late uitkomst van een vorige ronde telt niet
    await pg.fill('#vo-in', 'https://rabobank.nl/x'); await pg.click('#vo-check'); await pg.waitForTimeout(50);
    await pg.evaluate(() => { Android._vo.volg = null; Android._vo.traag = 200; voVolg(0); });
    await pg.fill('#vo-in', 'https://bit.ly/nieuw'); await pg.click('#vo-check'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => $('#vo-weg0').hidden && !vo.weg[0] && /bit\.ly\/nieuw/.test($('#vo-l0').textContent)), 'opnieuw controleren: de oude uitkomst blijft weg');
    await pg.evaluate(() => { Android._vo.traag = 20; });
    // Veilig openen
    await pg.fill('#vo-in', 'https://bit.ly/abc en https://rabobank-veilig.example/login'); await pg.click('#vo-check'); await pg.waitForTimeout(50);
    await pg.click('#vo-l0 .vo-knoppen button >> text=Veilig openen'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => { const c = Android._vo.calls.filter(x => x[0] === 'open').pop(); return c && c[1] === 'https://bit.ly/abc' && c[2] === false; }) && !(await pg.isVisible('#modal')), 'Let op: meteen afgeschermd openen, JavaScript uit');
    const voor = await pg.evaluate(() => Android._vo.calls.filter(x => x[0] === 'open').length);
    await pg.click('#vo-l1 .vo-knoppen button >> text=Veilig openen'); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#modal') && /Toch openen/.test(await pg.textContent('#modal-title')) && await pg.evaluate(n => Android._vo.calls.filter(x => x[0] === 'open').length === n, voor), 'Ernstig: eerst een vraag');
    await pg.click('#modal-ok'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => { const c = Android._vo.calls.filter(x => x[0] === 'open').pop(); return c[1] === 'https://rabobank-veilig.example/login'; }), 'na ja: afgeschermd openen');
    // Meer: kopiëren en de browser (na een vraag)
    await pg.click('#vo-l0 .vo-knoppen button >> text=Meer'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => $('#sheet').classList.contains('on') && $('#sheet-sub').getAttribute('translate') === 'no' && [...document.querySelectorAll('#sheet-acts button')].map(x => x.textContent).join('|') === 'Openen in je browser|Link kopiëren'), 'Meer: browser en kopiëren');
    await pg.click('#sheet-acts button >> text=Link kopiëren'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => Android._copied === 'https://bit.ly/abc') && /Gekopieerd/.test(await pg.textContent('#toast')), 'kopiëren');
    await pg.evaluate(() => { window._open = []; window._oo = Android.openUrl; Android.openUrl = u => window._open.push(u); });
    await pg.evaluate(() => voMeer(1)); await pg.waitForTimeout(50);
    await pg.click('#sheet-acts button >> text=Openen in je browser'); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#modal') && /misleiden/.test(await pg.textContent('#modal-text')) && /rabobank-veilig\.example/.test(await pg.textContent('#modal-text')) && await pg.evaluate(() => !window._open.length), 'browser: eerst een vraag met het adres');
    await pg.click('#modal-ok'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => window._open[0] === 'https://rabobank-veilig.example/login'), 'na ja: de browser');
    await pg.evaluate(() => { Android.openUrl = window._oo; });
    // Weg van het scherm = alles weg, ook een uitkomst die nog komt
    await pg.evaluate(() => { Android._vo.traag = 150; voVolg(0); });
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => current === 'home' && !vo.links.length && !Object.keys(vo.weg).length && $('#vo-in').value === '' && $('#vo-uit').innerHTML === ''), 'verlaten: alles weg');
    await pg.evaluate(() => show('veiligopenen')); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !document.querySelector('#vo-uit .vo-link') && $('#vo-stand').textContent === ''), 'terugkomen: leeg');
    await pg.evaluate(() => { Android._vo.traag = 20; });
    // Delen vanuit een andere app
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(50);
    await pg.evaluate(() => { Android._vo.deel = 'Uw pakket wacht: https://bit.ly/pakket'; openTool('veiligopenen'); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'veiligopenen' && $('#vo-in').value.includes('bit.ly/pakket') && vo.links.length === 1 && Android._vo.deel === ''), 'gedeelde tekst: meteen nagekeken, één keer');
    // Zonder afgeschermd venster (Android 8 en ouder)
    await pg.evaluate(() => { Android._vo.venster = false; vo.kan = null; voControleer(); }); await pg.waitForTimeout(50);
    ok(await pg.isVisible('#vo-geen-venster') && await pg.evaluate(() => ![...document.querySelectorAll('#vo-l0 button')].some(x => x.textContent === 'Veilig openen')), 'Android 8: geen knop Veilig openen, wel uitleg');
    await pg.evaluate(() => { Android._vo.venster = true; vo.kan = null; voControleer(); });
    // Een oudere app zonder Veilig openen
    await pg.evaluate(() => { window._vco = Android.veiligControleer; delete Android.veiligControleer; Android.veiligControleer = undefined; voRender(); }); await pg.waitForTimeout(30);
    ok(await pg.isVisible('#vo-oud') && !(await pg.isVisible('#vo-invoer')), 'oudere app: installeer de nieuwste versie');
    await pg.evaluate(() => { Android.veiligControleer = window._vco; voRender(); });
    // Uitleg ingeklapt, wat er naar internet gaat zichtbaar
    ok(await pg.evaluate(() => { const d = document.querySelector('#s-veiligopenen details.help'); return d && !d.open && /afgeschermd venster/.test(d.textContent); }), 'Hoe werkt dit? ingeklapt');
    // Beveiligingscheck: een rij naar Veilig openen, terug gaat naar de check
    await pg.evaluate(() => show('veilig')); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !!document.getElementById('bv-r-link')), 'rij in Beveiligingscheck');
    await pg.evaluate(() => $('#bv-r-link').click()); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => current === 'veiligopenen'), 'de rij opent Veilig openen');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => current === 'veilig'), 'terug: naar de Beveiligingscheck');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
