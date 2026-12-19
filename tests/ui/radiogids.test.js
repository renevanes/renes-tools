// Radiogids: eigen weekschema per zender, terug naar het begin in de opname, uitzendingen van Omny (BNR).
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
    ok((await pg.textContent('#gd-zender')) === 'BNR Nieuwsradio' && await pg.isVisible('#gd-tab-terug'), 'BNR: zendernaam en tabblad Uitzendingen');
    ok((await pg.$$eval('#gd-dagen button', x => x.length)) === 7 && (await pg.textContent('#gd-dagen button[aria-checked=true]')) === 'Vandaag', 'zeven dagen, vandaag gekozen');
    ok(await pg.isVisible('#gd-lijst .empty'), 'nog leeg: uitleg');
    ok((await pg.$$eval('#gd-buffer option', x => x.map(o => o.value).join())) === '30,60,120,180' && (await pg.inputValue('#gd-buffer')) === '60', 'buffer: keuzes, standaard een uur');
    await pg.selectOption('#gd-buffer', '120');
    ok(await pg.evaluate(() => Android._gd.buffer === 120), 'buffer bewaard');

    // Programma toevoegen dat nu loopt (begon 40 minuten geleden), gekoppeld aan Omny
    await pg.click('#gd-nieuw'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => current === 'radiogidsitem') && !(await pg.isVisible('#gdi-weg')), 'nieuw programma: formulier zonder Verwijderen');
    const tijden = await pg.evaluate(() => ({ van: rgHm(Date.now() - 40 * 6e4), tot: rgHm(Date.now() + 80 * 6e4), dag: String(gdIso(rgToday())) }));
    ok(await pg.evaluate(d => document.querySelector('#gdi-dagen button[data-d="' + d + '"]').classList.contains('on'), tijden.dag), 'de gekozen dag staat al aan');
    ok((await pg.$$eval('#gdi-omny option', x => x.length)) === 4, 'programma\'s van Omny om uit te kiezen');
    await pg.selectOption('#gdi-omny', '5545a5c7-1fba-4b30-83b6-ace500d94314');
    ok((await pg.inputValue('#gdi-titel')) === 'Zakendoen', 'naam van Omny overgenomen');
    await pg.fill('#gdi-van', tijden.van); await pg.fill('#gdi-tot', tijden.tot);
    await pg.click('#s-radiogidsitem .big:not(.ghost)'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => current === 'radiogids'), 'bewaard: terug naar de gids');
    ok((await pg.$$eval('#gd-lijst .srow', x => x.length)) === 1 && await pg.isVisible('#gd-lijst .srow.playing'), 'het programma staat in de gids, nu op de radio');
    // Lege naam weigert
    await pg.click('#gd-nieuw'); await pg.waitForTimeout(300);
    await pg.fill('#gdi-titel', ''); await pg.click('#s-radiogidsitem .big:not(.ghost)');
    ok((await pg.textContent('#gdi-fout')).includes('naam') && await pg.evaluate(() => current === 'radiogidsitem'), 'zonder naam: melding');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);

    // Zender speelt niet: Live luisteren
    await pg.click('#gd-lijst .gd-rij'); await pg.waitForTimeout(150);
    let acts = await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent));
    ok(acts.includes('Live luisteren') && !acts.includes('Terug naar het begin') && acts.includes('Uitzendingen op Omny'), 'niet aan het luisteren: Live luisteren en Omny');
    await pg.click('#sheet-acts button:has-text("Live luisteren")'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => Android._rd.st.station && Android._rd.st.station.name === 'BNR Nieuwsradio'), 'live: BNR speelt');
    // Speler-menu van de radio heeft de gids
    await pg.evaluate(() => { rdPollOnce(); plMenu(); }); await pg.waitForTimeout(150);
    ok((await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent))).includes('Radiogids'), 'speler ⋯: Radiogids');
    await pg.evaluate(() => closeSheet && closeSheet()); await pg.waitForTimeout(100);
    // Met een opname van een uur: terug naar het begin (40 minuten)
    await pg.evaluate(() => { Android._rd.st = { status: 'playing', station: Android._rd.favs[0], title: '', shift: { behind: 6, back: 3600, clip: 3600 } }; rdPollOnce(); gdRender(); });
    await pg.click('#gd-lijst .gd-rij'); await pg.waitForTimeout(150);
    acts = await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent));
    ok(acts.includes('Terug naar het begin'), 'in de opname: Terug naar het begin');
    await pg.click('#sheet-acts button:has-text("Terug naar het begin")'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => Math.abs(Android._shiftTo - 2400) < 90), 'terug naar 40 minuten geleden');
    // Te korte opname: niet terug
    await pg.evaluate(() => { Android._rd.st.shift = { behind: 6, back: 600, clip: 600 }; rdPollOnce(); gdRender(); });
    await pg.click('#gd-lijst .gd-rij'); await pg.waitForTimeout(150);
    acts = await pg.$$eval('#sheet-acts button', x => x.map(e => e.textContent));
    ok(!acts.includes('Terug naar het begin') && (await pg.textContent('#sheet-sub')).includes('niet meer in de opname'), 'begin niet meer in de opname: zegt het');
    await pg.click('#sheet-acts button:has-text("Uitzendingen op Omny")'); await pg.waitForTimeout(400);
    ok(await pg.isVisible('#gd-p-terug') && (await pg.textContent('#gd-o-kop')).includes('Zakendoen'), 'naar de uitzendingen van Zakendoen');
    ok((await pg.$$eval('#gd-o-lijst .srow', x => x.length)) === 15 && await pg.isVisible('#gd-o-pag .ui-pager'), 'uitzendingen in pagina\'s');
    await pg.click('#gd-o-lijst .gd-oclip'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => (pcSt.ep || {}).url === 'https://traffic.omny.fm/d/clips/voorbeeld/0.mp3' && pcSt.pod.title === 'Zakendoen'), 'uitzending speelt in de speler');
    await pg.click('#gd-o-kop .mini'); await pg.waitForTimeout(150);
    ok((await pg.$$eval('#gd-o-lijst .gd-oprog', x => x.length)) === 3, 'terug naar alle programma\'s');
    await pg.screenshot({ path: __dirname + '/shots/radiogids-' + scheme + '.png' });

    // Andere dag: leeg; aanpassen en verwijderen
    await pg.click('#gd-tabs [data-tab=gids]');
    await pg.focus('#gd-dagen button[aria-checked=true]'); await pg.keyboard.press('ArrowRight'); await pg.waitForTimeout(100);
    ok((await pg.textContent('#gd-dagen button[aria-checked=true]')) === 'Morgen', 'pijltje: morgen');
    await pg.click('#gd-dagen button:has-text("Vandaag")');
    await pg.click('#gd-lijst .gd-rij'); await pg.click('#sheet-acts button:has-text("Aanpassen")'); await pg.waitForTimeout(300);
    ok((await pg.inputValue('#gdi-titel')) === 'Zakendoen' && await pg.isVisible('#gdi-weg'), 'aanpassen: ingevuld, met Verwijderen');
    await pg.click('#gdi-weg'); await pg.waitForTimeout(200);
    await pg.click('#modal-ok'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => !Object.keys(Android._gd.alles).length), 'verwijderd');

    // Over middernacht: wat gisteren om 23:59 begon en nog loopt, staat vandaag als nu (niet vlak voor middernacht testen)
    const middernacht = await pg.evaluate(() => {
      if (rgParts().hh >= 22) return 'overslaan';
      const gist = String(gdIso(rgDayAdd(rgToday(), -1)));
      gdBewaar({ naam: '', items: [{ titel: 'Nachtprogramma', dagen: gist, van: '23:59', tot: rgHm(Date.now() + 60 * 6e4) }] });
      gd.dag = rgToday(); gdRender();
      const x = gdVanDag(rgToday()).find(i => i.titel === 'Nachtprogramma');
      gdBewaar({ naam: '', items: [] }); gdRender();
      return x && x.stand;
    });
    ok(middernacht === 'nu' || middernacht === 'overslaan', 'over middernacht: vandaag als nu (' + middernacht + ')');
    // Een zender zonder Omny: geen tabblad Uitzendingen
    await pg.evaluate(() => gdOpen(Android._rd.favs[1])); await pg.waitForTimeout(300);
    ok(!(await pg.isVisible('#gd-tab-terug')) && (await pg.textContent('#gd-zender')) === 'Sky Radio', 'andere zender: alleen de gids');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
