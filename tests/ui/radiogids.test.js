// Radiogids: uitzendingen van Omny (BNR) en terug in de opname; geen weekschema (keuze van Rene, 19-12-2026).
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    await pg.evaluate(() => {
      Android._rd.favs = [{ id: 'bnr1', name: 'BNR Nieuwsradio', url: 'https://stream.voorbeeld.nl/bnr_mp3_128_20', logo: '', tags: 'news', codec: 'MP3', bitrate: 128 },
        { id: 'a5', name: 'Sky Radio', url: 'https://example.org/sky', logo: '', tags: 'easy listening', codec: 'MP3', bitrate: 128 }];
    });
    await pg.evaluate(() => show('radio')); await pg.waitForTimeout(300);
    // Via het menu van een favoriet
    await pg.click('#rd-favs .rdfav:nth-child(1) .rdfavm'); await pg.waitForTimeout(100);
    await pg.click('#sheet-acts button:has-text("Radiogids")'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => current === 'radiogids'), 'favoriet ⋯ → Radiogids');
    ok((await pg.textContent('#gd-zender')) === 'BNR Nieuwsradio' && await pg.isVisible('#gd-tabs'), 'BNR: zendernaam en tabbladen');
    ok(await pg.isVisible('#gd-p-uitz') && !(await pg.isVisible('#gd-p-opname')), 'begint bij Uitzendingen');
    ok(!(await pg.$('#gd-dagen')) && !(await pg.$('#s-radiogidsitem')), 'geen weekschema meer');
    // Uitzendingen van Omny
    ok((await pg.$$eval('#gd-o-lijst .gd-oprog', x => x.length)) === 3, 'programma\'s van Omny');
    await pg.click('#gd-o-lijst .gd-oprog:has-text("Zakendoen")'); await pg.waitForTimeout(400);
    ok((await pg.textContent('#gd-o-kop')).includes('Zakendoen'), 'uitzendingen van Zakendoen');
    ok((await pg.$$eval('#gd-o-lijst .srow', x => x.length)) === 15 && await pg.isVisible('#gd-o-pag .ui-pager'), 'uitzendingen in pagina\'s');
    await pg.click('#gd-o-lijst .gd-oclip'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => (pcSt.ep || {}).url === 'https://traffic.omny.fm/d/clips/voorbeeld/0.mp3' && pcSt.pod.title === 'Zakendoen'), 'uitzending speelt in de speler');
    await pg.click('#gd-o-kop .mini'); await pg.waitForTimeout(150);
    ok((await pg.$$eval('#gd-o-lijst .gd-oprog', x => x.length)) === 3, 'terug naar alle programma\'s');
    await pg.screenshot({ path: __dirname + '/shots/radiogids-' + scheme + '.png' });

    // Opname: zender speelt niet → Live luisteren
    await pg.click('#gd-tabs [data-tab=opname]'); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#gd-r-knop') && (await pg.textContent('#gd-r-knop')) === 'Live luisteren' && !(await pg.isVisible('#gd-r-terug')), 'niet aan het luisteren: Live luisteren');
    ok((await pg.$$eval('#gd-buffer option', x => x.map(o => o.value).join())) === '30,60,120,180' && (await pg.inputValue('#gd-buffer')) === '60', 'buffer: keuzes, standaard een uur');
    await pg.selectOption('#gd-buffer', '120');
    ok(await pg.evaluate(() => Android._gd.buffer === 120), 'buffer bewaard');
    await pg.click('#gd-r-knop'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => Android._rd.st.station && Android._rd.st.station.name === 'BNR Nieuwsradio'), 'live: BNR speelt');
    // Speler-menu van de radio heeft de gids
    await pg.evaluate(() => { rdPollOnce(); plMenu(); }); await pg.waitForTimeout(150);
    ok((await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent))).includes('Radiogids'), 'speler ⋯: Radiogids');
    await pg.evaluate(() => closeSheet && closeSheet()); await pg.waitForTimeout(100);
    // Met een opname van 40 minuten: 5, 15 en 30 min terug
    await pg.evaluate(() => { Android._rd.st = { status: 'playing', station: Android._rd.favs[0], title: '', shift: { behind: 6, back: 2394, clip: 2400 } }; rdPollOnce(); gdOpname(); });
    ok((await pg.$$eval('#gd-r-terug button', x => x.map(e => e.dataset.min).join())) === '5,15,30', 'keuzes die in de opname passen');
    ok((await pg.textContent('#gd-r-stand')).includes('40 min') && !(await pg.isVisible('#gd-r-knop')), 'stand: tot 40 minuten terug, live');
    await pg.click('#gd-r-terug button[data-min="15"]'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._shiftTo === 906), '15 minuten terug vanaf live (6 s achter)');
    await pg.evaluate(() => { Android._rd.st.shift = { behind: 900, back: 1500, clip: 2400 }; rdPollOnce(); gdOpname(); });
    ok((await pg.$$eval('#gd-r-terug button', x => x.map(e => e.dataset.min).join())) === '5,15', 'vanaf 15 min achter live: alleen wat nog past');
    await pg.click('#gd-r-terug button[data-min="5"]'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._shiftTo === 1200), 'nog 5 minuten verder terug (20 min achter live)');
    // Speelt zonder opname: na een tijdje zegt het dat terug niet kan
    const st = await pg.evaluate(() => { const sh = Android._rd.st.shift; Android._rd.st.shift = null; Android._rd.st.status = 'playing'; rdPollOnce(); gdOpname(); gd.zonder = Date.now() - 20e3; gdOpname(); const t = $('#gd-r-stand').textContent; Android._rd.st.shift = sh; rdPollOnce(); gdOpname(); return t; });
    ok(st.includes('niet op'), 'zonder opname: terug kan niet');
    ok(await pg.isVisible('#gd-r-knop') && (await pg.textContent('#gd-r-knop')) === 'Terug naar live', 'achter live: Terug naar live');
    await pg.click('#gd-r-knop'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._rd.st.shift.behind === 6), 'weer live');

    // Een zender zonder Omny: alleen de opname, zonder tabbladen
    await pg.evaluate(() => gdOpen(Android._rd.favs[1])); await pg.waitForTimeout(300);
    ok(!(await pg.isVisible('#gd-tabs')) && await pg.isVisible('#gd-p-opname') && (await pg.textContent('#gd-zender')) === 'Sky Radio', 'andere zender: alleen de opname');
    ok((await pg.textContent('#gd-r-knop')) === 'Live luisteren', 'andere zender speelt niet: Live luisteren');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
