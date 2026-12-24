// Bestanden (wens van Rene, 18-12-2026: "Voeg een bestand browser toe"; keuzes: bladeren, openen en beheren, en
// verwijderen eerst naar een prullenbak, standaard 30 dagen, instelbaar): plekken en snelle mappen, bladeren met het pad,
// openen in de eigen viewers, het menu per item, kiezen met lang drukken, kopiëren/verplaatsen met plakken,
// verwijderen naar de prullenbak, terugzetten, leegmaken, instellingen en zonder toegang.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => !!TOOLS.bestanden && BACK.bestanden === 'home' && BACK.bestandenprul === 'bestanden' && BACK.bestandenset === 'bestanden' && !!document.getElementById('tile-bestanden')), 'tool, tegel en terug geregistreerd');
    const naam = sel => pg.evaluate(s => [...document.querySelectorAll(s + ' .bs-tx b')].map(x => x.textContent), sel);
    const knop = async label => { await pg.evaluate(l => { const k = [...document.querySelectorAll('#sheet-acts button')].find(x => x.textContent === l); if (!k) throw new Error('geen knop ' + l); k.click(); }, label); await pg.waitForTimeout(60); };
    const menu = async n => { await pg.evaluate(n => { const r = [...document.querySelectorAll('#bs-lijst .bs-rij')].find(x => x.querySelector('.bs-tx b').textContent === n); r.querySelector('.bs-menu').click(); }, n); await pg.waitForTimeout(60); };

    // Het begin: plekken met vrije ruimte, snelle mappen en de prullenbak
    await pg.evaluate(() => show('bestanden')); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#bs-start') && !(await pg.isVisible('#bs-map')) && !(await pg.isVisible('#bs-toegang')), 'het begin: plekken en snelle mappen');
    const plekken = await pg.evaluate(() => [...document.querySelectorAll('#bs-plekken .strow')].map(x => x.textContent));
    ok(plekken.length === 2 && /Interne opslag/.test(plekken[0]) && /vrij van/.test(plekken[0]) && /SD-kaart/.test(plekken[1]), 'interne opslag en SD-kaart met vrije ruimte');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#bs-snel .strow b')].map(x => x.textContent).join() === 'Downloads,Documenten,Camera,Afbeeldingen,Muziek,Video\'s'), 'snelle mappen met een gewone naam');
    ok(/Leeg/.test(await pg.textContent('#bs-prulstand')) && /30 dagen/.test(await pg.textContent('#bs-prulstand')), 'prullenbak: leeg, 30 dagen bewaard');

    // Bladeren
    await pg.click('#bs-snel .strow >> nth=0'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#bs-map') && !(await pg.isVisible('#bs-start')), 'een map opent');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#bs-pad .bs-stuk')].map(x => x.textContent).join('/') === 'Interne opslag/Download'), 'het pad bovenaan');
    let namen = await naam('#bs-lijst');
    ok(namen.length === 6 && namen[0] === '<img src=x onerror=alert(1)>.txt', 'de bestanden, gesorteerd op naam');
    ok(await pg.evaluate(() => !document.querySelector('#bs-lijst img') && [...document.querySelectorAll('#bs-lijst .bs-tx b')].every(x => x.getAttribute('translate') === 'no')), 'namen als tekst, niet vertaald');
    ok(/6 bestanden/.test(await pg.textContent('#bs-stand')), 'de telling');
    await pg.evaluate(() => { bsCfgZet('sort', 'grootte'); bsMap(); });
    ok((await naam('#bs-lijst'))[0] === 'setup.apk', 'sorteren op grootte');
    await pg.evaluate(() => { bsCfgZet('sort', 'naam'); bsMap(); });
    await pg.fill('#bs-zoek', 'verslag'); await pg.evaluate(() => bsBereikKies('map')); await pg.waitForTimeout(50);
    ok((await naam('#bs-lijst')).join() === 'Verslag.docx', 'zoeken in de map');
    await pg.fill('#bs-zoek', 'xyz'); await pg.dispatchEvent('#bs-zoek', 'input'); await pg.waitForTimeout(50);
    ok(/Niets gevonden/.test(await pg.textContent('#bs-lijst')), 'niets gevonden');
    await pg.fill('#bs-zoek', ''); await pg.dispatchEvent('#bs-zoek', 'input');

    // Openen: PDF in de viewer, Word in de Documentlezer, onbekend met een andere app
    await pg.evaluate(() => { Android._bs.calls = []; });
    await pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-hoofd')].find(x => x.textContent.includes('Factuur.pdf')).click()); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => Android._bs.calls.some(c => c[0] === 'open' && c[1] === 'Download/Factuur.pdf' && c[2] === 'pdf') && current === 'bestanden'), 'PDF: de viewer (Java), het scherm blijft');
    await pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-hoofd')].find(x => x.textContent.includes('Verslag.docx')).click()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'doclezer' && !!dl.r), 'Word: de Documentlezer');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => current === 'bestanden' && bs.pad === 'Download'), 'terug uit de Documentlezer: dezelfde map');

    // Het menu van een item
    await menu('setup.apk');
    const keuzes = await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts button')].map(x => x.textContent));
    ok(['Openen', 'Openen met een andere app', 'Delen', 'Kiezen', 'Hernoemen', 'Kopiëren', 'Verplaatsen', 'Naar de documentenkluis', 'Eigenschappen', 'Verwijderen'].every(k => keuzes.includes(k)), 'menu met alle keuzes');
    ok(await pg.evaluate(() => $('#sheet-title').getAttribute('translate') === 'no'), 'naam in het menu niet vertaald');
    await knop('Delen');
    ok(await pg.evaluate(() => Android._bs.calls.some(c => c[0] === 'deel' && c[1][0] === 'Download/setup.apk')), 'delen');
    await menu('setup.apk'); await knop('Hernoemen');
    await pg.fill('#modal-input', 'app.apk'); await pg.click('#modal-ok'); await pg.waitForTimeout(80);
    ok((await naam('#bs-lijst')).includes('app.apk') && !(await naam('#bs-lijst')).includes('setup.apk'), 'hernoemen');
    await menu('app.apk'); await knop('Hernoemen');
    await pg.fill('#modal-input', '../x'); await pg.click('#modal-ok'); await pg.waitForTimeout(80);
    ok(/naam kan niet/.test(await pg.textContent('#toast')), 'een naam met een schuine streep: geweigerd');
    await menu('app.apk'); await knop('Eigenschappen');
    ok(/Grootte/.test(await pg.textContent('#sheet-sub')), 'eigenschappen');
    await pg.evaluate(() => closeSheet());

    // Nieuwe map
    await pg.click('#bs-nieuw'); await pg.fill('#modal-input', 'Archief'); await pg.click('#modal-ok'); await pg.waitForTimeout(80);
    ok((await naam('#bs-lijst'))[0] === 'Archief', 'nieuwe map, bovenaan');

    // Kiezen met lang drukken, dan verplaatsen naar Archief
    await pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-hoofd')].find(x => x.textContent.includes('foto.jpg')).dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true })));
    await pg.waitForTimeout(800);
    await pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-hoofd')].find(x => x.textContent.includes('liedje.mp3')).click()); await pg.waitForTimeout(60);
    ok(await pg.isVisible('#bs-keuze') && /2 gekozen/.test(await pg.textContent('#bs-keuzen')), 'lang drukken kiest, daarna tikken kiest er meer bij');
    ok(await pg.evaluate(() => document.querySelectorAll('#bs-lijst .bs-rij.gekozen').length === 2), 'gekozen rijen zijn te zien');
    await pg.evaluate(() => bsKlaarZetten('verplaats')); await pg.waitForTimeout(60);
    ok(await pg.isVisible('#bs-plak') && !(await pg.isVisible('#bs-keuze')) && await pg.evaluate(() => $('#bs-plakknop').disabled), 'klaar om te plakken (niet in dezelfde map)');
    await pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-hoofd')].find(x => x.textContent.includes('Archief')).click()); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => bs.pad === 'Download/Archief' && !$('#bs-plakknop').disabled) && /2 items verplaatsen/.test(await pg.textContent('#bs-plaktxt')), 'in Archief: Hier plakken');
    await pg.click('#bs-plakknop'); await pg.waitForTimeout(200);
    ok((await naam('#bs-lijst')).join() === 'foto.jpg,liedje.mp3' && /2 items verplaatst/.test(await pg.textContent('#toast')) && !(await pg.isVisible('#bs-plak')), 'verplaatst');

    // Terug: een map omhoog, dan het begin
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => current === 'bestanden' && bs.pad === 'Download'), 'terug = een map omhoog');
    ok(!(await naam('#bs-lijst')).includes('foto.jpg'), 'weg uit Download');

    // Kopiëren van een map naar de SD-kaart
    await menu('Archief'); await knop('Kopiëren');
    await pg.evaluate(() => bsGa('1', 'Muziek')); await pg.waitForTimeout(60);
    await pg.click('#bs-plakknop'); await pg.waitForTimeout(200);
    ok((await naam('#bs-lijst')).includes('Archief') && /gekopieerd/.test(await pg.textContent('#toast')), 'map gekopieerd naar de SD-kaart');
    await pg.evaluate(() => bsGa('0', 'Download')); await pg.waitForTimeout(60);
    ok((await naam('#bs-lijst')).includes('Archief'), 'het origineel staat er nog');

    // Verwijderen naar de prullenbak
    await menu('Factuur.pdf'); await knop('Verwijderen');
    ok(/prullenbak/.test(await pg.textContent('#modal-text')) && /Factuur\.pdf/.test(await pg.textContent('#modal-text')), 'eerst een vraag: naar de prullenbak');
    await pg.click('#modal-ok'); await pg.waitForTimeout(200);
    ok(!(await naam('#bs-lijst')).includes('Factuur.pdf') && /naar de prullenbak/.test(await pg.textContent('#toast')), 'naar de prullenbak');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => bs.pad === ''), 'terug uit Download: de hele opslag');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(60);
    ok(await pg.isVisible('#bs-start') && /Eén item/.test(await pg.textContent('#bs-prulstand')), 'terug bij het begin: één item in de prullenbak');
    await pg.click('#bs-prulrij'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => current === 'bestandenprul') && (await naam('#bsp-lijst')).join() === 'Factuur.pdf' && /30 dagen/.test(await pg.textContent('#bsp-uitleg')), 'de prullenbak');
    ok(/Download\/Factuur\.pdf/.test(await pg.textContent('#bsp-lijst')) && /weg op/.test(await pg.textContent('#bsp-lijst')), 'waar het stond en wanneer het weg is');
    await pg.click('#bsp-lijst .bs-hoofd'); await pg.waitForTimeout(60); await knop('Terugzetten'); await pg.waitForTimeout(60);
    ok(/Teruggezet/.test(await pg.textContent('#toast')) && /leeg/.test(await pg.textContent('#bsp-lijst')), 'terugzetten');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(60);
    await pg.evaluate(() => bsGa('0', 'Download')); await pg.waitForTimeout(60);
    ok((await naam('#bs-lijst')).includes('Factuur.pdf'), 'weer terug in Download');

    // Meer tegelijk weg, en leegmaken
    await pg.evaluate(() => { bsKies('Factuur.pdf'); bsKies('Verslag.docx'); }); await pg.waitForTimeout(50);
    await pg.evaluate(() => bsWegKeuze()); await pg.waitForTimeout(50);
    ok(/2 items/.test(await pg.textContent('#modal-text')), 'meer tegelijk: de vraag noemt het aantal');
    await pg.click('#modal-ok'); await pg.waitForTimeout(200);
    await pg.evaluate(() => show('bestandenprul')); await pg.waitForTimeout(80);
    ok((await naam('#bsp-lijst')).length === 2 && await pg.isVisible('#bsp-leeg'), 'twee in de prullenbak');
    await pg.click('#bsp-leeg'); ok(/voorgoed weg/.test(await pg.textContent('#modal-text')), 'leegmaken vraagt eerst'); await pg.click('#modal-ok'); await pg.waitForTimeout(200);
    ok(/leeg/.test(await pg.textContent('#bsp-lijst')) && /voorgoed verwijderd/.test(await pg.textContent('#toast')), 'prullenbak leeg');

    // Instellingen: prullenbak uit en bewaartermijn
    await pg.evaluate(() => show('bestandenset')); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => $('#bss-prul').getAttribute('aria-checked') === 'true' && $('#bss-dagen').value === '30'), 'standaard: prullenbak aan, 30 dagen');
    await pg.selectOption('#bss-dagen', '7'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => Android._bs.dagen === 7), 'dagen instelbaar');
    await pg.click('#bss-prul'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => Android._bs.prul === false && $('#bss-dagen').disabled), 'prullenbak uit');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => current === 'bestanden' && bs.pad === 'Download'), 'terug uit de instellingen: dezelfde map');
    await pg.evaluate(() => { bs.pad = null; bsRender(); });
    ok(/meteen voorgoed/.test(await pg.textContent('#bs-prulstand')), 'het begin zegt dat de prullenbak uit staat');
    await pg.evaluate(() => bsGa('0', 'Download')); await pg.waitForTimeout(60);
    await menu('app.apk'); await knop('Verwijderen');
    ok(/Voorgoed/.test(await pg.textContent('#modal-title')), 'zonder prullenbak: de vraag zegt voorgoed');
    await pg.click('#modal-ok'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => Android._bs.bak.length === 0) && !(await naam('#bs-lijst')).includes('app.apk'), 'voorgoed weg, niet in de prullenbak');
    await pg.evaluate(() => show('bestandenset')); await pg.click('#bss-prul'); await pg.waitForTimeout(40);
    await pg.click('#bss-verborgen'); await pg.waitForTimeout(40);
    await pg.evaluate(() => { goBack(); bsGa('0', ''); }); await pg.waitForTimeout(60);
    ok((await naam('#bs-lijst')).includes('.verborgen'), 'verborgen bestanden aan: te zien');

    // Een map lezen gaat op een eigen draad (prestaties, 24-12-2026): eerst Laden…, dan de lijst; een oud antwoord telt niet
    await pg.evaluate(() => { Android._bs.lijstTraag = 700; bsGa('0', 'Download'); }); await pg.waitForTimeout(40);
    ok(await pg.textContent('#bs-stand') === '', 'een kleine map: geen flits van Laden…');
    await pg.waitForTimeout(300);
    ok(/Laden/.test(await pg.textContent('#bs-stand')) && (await naam('#bs-lijst')).length === 0, 'grote map: eerst Laden…, de interface wacht niet');
    await pg.evaluate(() => bsGa('0', 'DCIM')); await pg.waitForTimeout(1000);
    ok(await pg.evaluate(() => bs.pad === 'DCIM' && !bs.laden) && !(await naam('#bs-lijst')).includes('Verslag.docx'), 'een antwoord voor een vorige map telt niet');
    await pg.evaluate(() => { Android._bs.lijstTraag = 0; });
    const oudeLijst = await pg.evaluate(() => { const f = Android.bestandenLijstLos; delete Android.bestandenLijstLos; Android.__lijst = f; bsGa('0', 'Download'); return bs.items.length; });
    ok(oudeLijst > 0, 'een oudere app zonder bestandenLijstLos: meteen');
    await pg.evaluate(() => { Android.bestandenLijstLos = Android.__lijst; });

    // Weg uit de tool en terug: weer bij het begin, niets gekozen
    await pg.evaluate(() => { bsKies('Download'); show('home'); show('bestanden'); }); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => bs.pad === null && bs.keuze.size === 0 && !bs.plak) && await pg.isVisible('#bs-start'), 'opnieuw openen: het begin');

    // Zonder toegang
    await pg.evaluate(() => { Android._bs.toegang = false; show('home'); show('bestanden'); }); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#bs-toegang') && !(await pg.isVisible('#bs-start')), 'zonder toegang: de vraag om toegang');
    await pg.click('#bs-toegang button'); await pg.waitForTimeout(40);
    ok(await pg.evaluate(() => Android._bs.calls.some(c => c[0] === 'toegang')), 'Toegang geven opent Android');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
