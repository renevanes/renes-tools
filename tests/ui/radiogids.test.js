// Radiogids: per zender eerder/nu/hierna (Oorboekje, NPO), uitzendingen van Omny (BNR) en terug in de opname.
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
        { id: 'a5', name: 'Sky Radio', url: 'https://example.org/sky', logo: '', tags: 'easy listening', codec: 'MP3', bitrate: 128 },
        { id: 'n1', name: 'NPO Radio 1', url: 'https://icecast.omroep.nl/radio1-bb-mp3', logo: '', tags: 'news', codec: 'MP3', bitrate: 192 }];
    });
    await pg.evaluate(() => show('radio')); await pg.waitForTimeout(300);
    // Tabblad Gids op Radio: je favorieten met wat er nu is
    ok(await pg.isVisible('#rd-tab-gids'), 'Radio: tabblad Gids');
    await pg.click('#rd-tab-gids'); await pg.waitForTimeout(300);
    await pg.screenshot({ path: __dirname + '/shots/radio-gids-' + scheme + '.png' });
    ok((await pg.$$eval('#rd-gids .gd-zrij', x => x.length)) === 3, 'Gids: alle favorieten');
    const sub = await pg.$$eval('#rd-gids .gd-zrij small', x => x.map(e => e.textContent));
    ok(sub[0].includes('Nu: Het Nu') && sub[0].includes('daarna Straks een'), 'BNR: nu en daarna');
    ok(sub[1] === 'Live en opname', 'zender zonder gids');
    await pg.click('#rd-gids .gd-zrij:has-text("BNR")'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => current === 'radiogids'), 'tik → zenderpagina');
    ok((await pg.textContent('#gd-zender')) === 'BNR Nieuwsradio' && (await pg.textContent('#gd-nu')).includes('Het Nu'), 'live-kaart: nu');
    ok((await pg.textContent('#gd-straks')).includes('Straks een') && (await pg.textContent('#gd-live-knop')) === 'Live luisteren', 'hierna en Live luisteren');
    ok(await pg.isVisible('#gd-p-dag') && (await pg.$$eval('#gd-tabs [role=tab]:not([hidden])', x => x.length)) === 3, 'begint bij Programma\'s, drie tabbladen');
    ok((await pg.$$eval('#gd-d-lijst .srow', x => x.map(e => e.className.replace('srow ', '')).join())) === 'gd-eerder,gd-eerder,gd-eerder,gd-eerder,gd-nu,gd-straks,gd-straks', 'eerder, nu, straks');
    ok((await pg.$$eval('#gd-d-lijst .gd-straks .gd-prog', x => x.length)) === 0, 'straks is niet aan te tikken');
    ok((await pg.textContent('#gd-d-bron')).includes('Oorboekje'), 'bron Oorboekje genoemd');
    await pg.screenshot({ path: __dirname + '/shots/radiogids-dag-' + scheme + '.png' });
    // Eerder programma zonder opname: de uitzendingen van Omny met dezelfde naam
    await pg.click('#gd-d-lijst .gd-prog:has-text("Zakendoen")'); await pg.waitForTimeout(300);
    ok((await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent).join('|'))) === 'Uitzending afspelen|Uitzendingen van Zakendoen', 'eerder vandaag: uitzending of alle uitzendingen');
    await pg.click('#sheet-acts button:has-text("Uitzending afspelen")'); await pg.waitForTimeout(500);
    ok((await pg.textContent('#sheet-sub')) === 'Deze uitzending staat nog niet online.', 'vandaag: nog niet online');
    await pg.click('#sheet-acts button:has-text("Uitzendingen van")'); await pg.waitForTimeout(400);
    ok(await pg.isVisible('#gd-p-uitz') && (await pg.textContent('#gd-o-kop')).includes('Zakendoen'), 'Zakendoen → uitzendingen van Omny');
    await pg.click('#gd-o-lijst .gd-oclip'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => (pcSt.ep || {}).url === 'https://traffic.omny.fm/d/clips/voorbeeld/0.mp3' && pcSt.pod.title === 'Zakendoen'), 'uitzending speelt in de speler');
    await pg.click('#gd-o-kop .mini'); await pg.waitForTimeout(150);
    ok((await pg.$$eval('#gd-o-lijst .gd-oprog', x => x.length)) === 3, 'terug naar alle programma\'s');
    await pg.screenshot({ path: __dirname + '/shots/radiogids-' + scheme + '.png' });

    // Opname: zender speelt niet
    await pg.click('#gd-tabs [data-tab=opname]'); await pg.waitForTimeout(150);
    ok((await pg.textContent('#gd-r-stand')).includes('Luister live') && !(await pg.isVisible('#gd-r-terug')), 'niet aan het luisteren: uitleg');
    ok((await pg.$$eval('#gd-buffer option', x => x.map(o => o.value).join())) === '30,60,120,180' && (await pg.inputValue('#gd-buffer')) === '60', 'buffer: keuzes, standaard een uur');
    await pg.selectOption('#gd-buffer', '120');
    ok(await pg.evaluate(() => Android._gd.buffer === 120), 'buffer bewaard');
    await pg.click('#gd-live-knop'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => Android._rd.st.station && Android._rd.st.station.name === 'BNR Nieuwsradio'), 'live: BNR speelt');
    await pg.evaluate(() => { rdPollOnce(); plMenu(); }); await pg.waitForTimeout(150);
    ok((await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent))).includes('Radiogids'), 'speler ⋯: Radiogids');
    await pg.evaluate(() => closeSheet && closeSheet()); await pg.waitForTimeout(100);
    // Met een opname van 40 minuten: 5, 15 en 30 min terug
    await pg.evaluate(() => { Android._rd.st = { status: 'playing', station: Android._rd.favs[0], title: '', shift: { behind: 6, back: 2394, clip: 2400 } }; rdPollOnce(); gdOpname(); gdLiveKaart(); });
    ok((await pg.$$eval('#gd-r-terug button', x => x.map(e => e.dataset.min).join())) === '5,15,30', 'keuzes die in de opname passen');
    ok((await pg.textContent('#gd-r-stand')).includes('40 min') && !(await pg.isVisible('#gd-live-knop')), 'stand: tot 40 minuten terug, live');
    await pg.click('#gd-r-terug button[data-min="15"]'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._shiftTo === 906), '15 minuten terug vanaf live (6 s achter)');
    await pg.evaluate(() => { Android._rd.st.shift = { behind: 900, back: 1500, clip: 2400 }; rdPollOnce(); gdOpname(); gdLiveKaart(); });
    ok((await pg.$$eval('#gd-r-terug button', x => x.map(e => e.dataset.min).join())) === '5,15', 'vanaf 15 min achter live: alleen wat nog past');
    await pg.click('#gd-r-terug button[data-min="5"]'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._shiftTo === 1200), 'nog 5 minuten verder terug (20 min achter live)');
    // Het programma van nu: naar het begin in de opname (als dat erin past)
    await pg.evaluate(() => { Android._rd.st.shift = { behind: 0, back: 7200, clip: 7200 }; rdPollOnce(); gdOpname(); });
    await pg.click('#gd-tabs [data-tab=dag]'); await pg.waitForTimeout(150);
    await pg.click('#gd-d-lijst .gd-nu .gd-prog'); await pg.waitForTimeout(200);
    const acts = await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent));
    ok(acts.includes('Live') && acts.includes('Vanaf het begin (opname)'), 'nu: live of vanaf het begin');
    const verwacht = await pg.evaluate(() => Math.round((Date.now() - gdNu(gd.station).van) / 1000));
    await pg.click('#sheet-acts button:has-text("Vanaf het begin")'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(v => Math.abs(Android._shiftTo - v) <= 2, verwacht), 'naar het begin van het programma');
    // Speelt zonder opname: na een tijdje zegt het dat terug niet kan
    await pg.click('#gd-tabs [data-tab=opname]'); await pg.waitForTimeout(150);
    const st = await pg.evaluate(() => { const sh = Android._rd.st.shift; Android._rd.st.shift = null; Android._rd.st.status = 'playing'; rdPollOnce(); gdOpname(); gd.zonder = Date.now() - 20e3; gdOpname(); const t = $('#gd-r-stand').textContent; Android._rd.st.shift = { behind: 900, back: 1500, clip: 2400 }; rdPollOnce(); gdOpname(); gdLiveKaart(); return t; });
    ok(st.includes('niet op'), 'zonder opname: terug kan niet');
    ok(await pg.isVisible('#gd-live-knop') && (await pg.textContent('#gd-live-knop')) === 'Terug naar live', 'achter live: Terug naar live');
    await pg.click('#gd-live-knop'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._rd.st.shift.behind === 6), 'weer live');

    // Een eerdere dag (wens van Rene, 22-12-2026): gisteren, tot een week terug
    await pg.click('#gd-tabs [data-tab=dag]'); await pg.waitForTimeout(150);
    ok((await pg.$$eval('#gd-d-dag option', x => x.length)) === 8 && (await pg.inputValue('#gd-d-dag')) === '0', 'dag kiezen: vandaag en 7 dagen terug');
    ok((await pg.$$eval('#gd-d-dag option', x => x.slice(0, 2).map(o => o.textContent).join())) === 'Vandaag,Gisteren', 'vandaag, gisteren');
    await pg.selectOption('#gd-d-dag', '1'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => Android._gd.datums.includes(1)), 'gisteren gevraagd');
    ok((await pg.$$eval('#gd-d-lijst .srow', x => x.map(e => e.className.replace('srow ', '')).join())) === Array(7).fill('gd-eerder').join(), 'gisteren: alles is eerder');
    await pg.screenshot({ path: __dirname + '/shots/radiogids-gisteren-' + scheme + '.png' });
    await pg.click('#gd-d-lijst .gd-prog:has-text("Zakendoen")'); await pg.waitForTimeout(300);
    await pg.click('#sheet-acts button:has-text("Uitzending afspelen")'); await pg.waitForTimeout(500);
    ok(await pg.evaluate(() => (pcSt.ep || {}).url === 'https://traffic.omny.fm/d/clips/voorbeeld/0.mp3'), 'gisteren: de uitzending van die dag speelt');
    await pg.selectOption('#gd-d-dag', '3'); await pg.waitForTimeout(300);
    await pg.click('#gd-d-lijst .gd-prog:has-text("Zakendoen")'); await pg.waitForTimeout(300);
    await pg.click('#sheet-acts button:has-text("Uitzending afspelen")'); await pg.waitForTimeout(500);
    ok(await pg.evaluate(() => (pcSt.ep || {}).url === 'https://traffic.omny.fm/d/clips/voorbeeld/2.mp3'), 'drie dagen terug: de uitzending van die dag');
    await pg.selectOption('#gd-d-dag', '0'); await pg.waitForTimeout(200);

    // De speler bij de radio: de gids onderin, ook gisteren (wens van Rene, 22-12-2026)
    // Zonder eerst de zenderpagina: de speler weet nog niet welke programma's op Omny staan
    await pg.evaluate(() => { gd.oPer = {}; gd.omny = null; gd.oVragen = {}; Android._gd.vragen = []; });
    await pg.evaluate(() => { Android.podStop(); Android._rd.st = { status: 'playing', station: Android._rd.favs[0], title: '' }; plHintSrc('radio'); rdPollOnce(); plRender(); }); await pg.waitForTimeout(300);
    const dichtVragen = await pg.evaluate(() => Android._gd.datums.length);
    await pg.waitForTimeout(1200);
    ok(await pg.evaluate(n => Android._gd.datums.length === n, dichtVragen), 'speler dicht: de gids vraagt niets');
    await pg.evaluate(() => plOpen()); await pg.waitForTimeout(500);
    ok(await pg.isVisible('#pl-gids') && !(await pg.evaluate(() => $('#pl-gids').open)) && (await pg.textContent('#pl-gids-kort')) === 'Nu: Het Nu', 'speler: kaart Gids (dicht) met wat er nu is');
    await pg.click('#pl-gids summary'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => store.get('plGids') === true && !!gd.oPer.bnr), 'kaart open: onthouden, programma\'s van Omny opgehaald');
    ok((await pg.$$eval('#pl-gids-lijst .srow', x => x.length)) === 7, 'speler: programma\'s van vandaag');
    await pg.selectOption('#pl-gids-dag', '1'); await pg.waitForTimeout(300);
    ok((await pg.$$eval('#pl-gids-lijst .gd-eerder', x => x.length)) === 7, 'speler: gisteren');
    // Lukt een eerdere dag niet, dan vraagt de speler (elke seconde getekend) hem niet elke seconde opnieuw
    await pg.evaluate(() => { Android._gd.fout = true; Android._gd.datums = []; });
    await pg.selectOption('#pl-gids-dag', '5'); await pg.waitForTimeout(2500);
    ok(await pg.evaluate(() => Android._gd.datums.filter(x => x === 5).length === 1), 'fout bij een eerdere dag: één keer gevraagd');
    await pg.evaluate(() => { Android._gd.fout = false; });
    await pg.selectOption('#pl-gids-dag', '1'); await pg.waitForTimeout(300);
    const dagen = await pg.evaluate(() => JSON.parse(Android.radioGidsDagen('', '')));
    ok((await pg.$$eval('#pl-gids-dag option', x => x[3].textContent)) === (await pg.evaluate(d => fmtDate(d, { weekday: 'long', day: 'numeric', month: 'long' }), dagen[3])), 'dagnaam volgt de datum van Java');
    await pg.screenshot({ path: __dirname + '/shots/speler-gids-' + scheme + '.png' });
    await pg.click('#pl-gids-lijst .gd-prog:has-text("Beurs")'); await pg.waitForTimeout(300);
    ok(!(await pg.isVisible('#sheet.on')), 'Beurs gisteren: niet terug te luisteren (alleen een melding)');
    await pg.click('#pl-gids-lijst .gd-prog:has-text("Big Five")'); await pg.waitForTimeout(300);
    await pg.click('#sheet-acts button:has-text("Uitzending afspelen")'); await pg.waitForTimeout(500);
    ok(await pg.evaluate(() => (pcSt.ep || {}).url === 'https://traffic.omny.fm/d/clips/voorbeeld/0.mp3' && pcSt.pod.title === "BNR's Big Five"), 'speler: uitzending van gisteren speelt');
    await pg.evaluate(() => { plClose && plClose(); }); await pg.waitForTimeout(200);

    // NPO Radio 1: hele uitzending afspelen
    await pg.evaluate(() => gdOpen(Android._rd.favs[2])); await pg.waitForTimeout(400);
    ok((await pg.$$eval('#gd-tabs [role=tab]:not([hidden])', x => x.map(e => e.dataset.tab).join())) === 'dag,opname', 'NPO: Programma\'s en Opname');
    await pg.click('#gd-d-lijst .gd-prog:has-text("Ochtend")'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => (pcSt.ep || {}).url === 'https://audio.voorbeeld.nl/019d6710-1818-737e-8c77-ea290b6cd792.mp3' && pcSt.pod.title === 'NPO Radio 1'), 'NPO: eerdere uitzending speelt');

    // Een zender zonder gids en zonder Omny: alleen de opname, zonder tabbladen
    await pg.evaluate(() => gdOpen(Android._rd.favs[1])); await pg.waitForTimeout(400);
    ok(!(await pg.isVisible('#gd-tabs')) && await pg.isVisible('#gd-p-opname') && (await pg.textContent('#gd-zender')) === 'Sky Radio', 'andere zender: alleen de opname');
    ok((await pg.textContent('#gd-live-knop')) === 'Live luisteren' && (await pg.textContent('#gd-nu')) === 'Live', 'andere zender speelt niet: Live luisteren');
    // Daarna een zender met een gids: begint weer bij Programma's (niet bij het tabblad van de vorige zender)
    await pg.evaluate(() => { goBack(); gdOpen(Android._rd.favs[0]); }); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => $('#gd-tabs [aria-selected=true]').dataset.tab === 'dag'), 'volgende zender: weer Programma\'s');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
