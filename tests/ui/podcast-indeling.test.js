// Indeling van Podcasts: tabbladen Luisteren / Ontdekken / Downloads; op Luisteren de nieuwe afleveringen voorop, Verder
// luisteren als één regel, Mijn podcasts als rij; Spotify in het menu. Weergave instellen: podcast-weergave.test.js.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    await pg.evaluate(() => {
      const A = Android._pc;
      A.top = Array.from({ length: 25 }, (_, i) => ({ id: 'p' + i, feed: 'https://feeds.example.org/f' + i, title: 'Podcast ' + i, author: 'Maker ' + i, image: '', genre: 'Nieuws' }));
    });
    // Nog niets gevolgd: meteen Ontdekken, met populaire in pagina's (geen lange lijst)
    await pg.evaluate(() => show('podcasts')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => pcTab === 'discover') && await pg.isVisible('#pc-q'), 'leeg: begint bij Ontdekken');
    ok(!(await pg.isVisible('#pc-from-spotify')), 'Spotify niet meer bovenaan');
    ok((await pg.$$eval('#pc-list .srow', x => x.length)) === 15 && await pg.isVisible('#pc-list-more .ui-pager'), '15 populaire, met paginanummers');
    await pg.click('#pc-list .srow:nth-child(15) .sbtn'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => current === 'podcast' && pdPod.feed === 'https://feeds.example.org/f14'), 'de juiste podcast geopend');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    await pg.click('#pc-list-more [aria-label="Volgende pagina"]'); await pg.waitForTimeout(100);
    await pg.click('#pc-list .srow:nth-child(1) .sbtn'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => current === 'podcast' && pdPod.feed === 'https://feeds.example.org/f15'), 'volgende pagina: de juiste podcast geopend');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    // Zoeken: weinig resultaten = geen Meer tonen; na volgen en terug blijf je bij je zoekresultaten
    await pg.fill('#pc-q', 'Podcast 3'); await pg.waitForTimeout(800);
    ok((await pg.$$eval('#pc-list .srow', x => x.length)) >= 1 && !(await pg.isVisible('#pc-list-more .ui-pager')), 'weinig zoekresultaten: geen paginanummers');
    await pg.click('#pc-list .srow:nth-child(1) .sbtn'); await pg.waitForTimeout(300);
    await pg.click('#pd-sub'); await pg.waitForTimeout(100);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => pcTab === 'discover') && (await pg.inputValue('#pc-q')) === 'Podcast 3', 'na volgen terug: nog bij je zoekresultaten');
    await pg.click('#pc-tab-listen'); await pg.waitForTimeout(100);
    ok(!(await pg.isVisible('#pc-subs-more')), 'weinig podcasts: geen Alle-knop');
    await pg.evaluate(() => { Android._pc.subs = []; pcRenderSubs(); $('#pc-q').value = ''; pcSearchSoon(); });
    // Pijltjestoetsen tussen de tabbladen
    await pg.focus('#pc-tab-listen'); await pg.keyboard.press('ArrowRight');
    ok(await pg.evaluate(() => pcTab === 'discover' && document.activeElement.id === 'pc-tab-discover' && document.activeElement.tabIndex === 0), 'pijltje rechts: volgend tabblad');
    await pg.keyboard.press('End'); ok(await pg.evaluate(() => pcTab === 'slaap'), 'End: laatste tabblad');
    await pg.keyboard.press('ArrowRight'); ok(await pg.evaluate(() => pcTab === 'listen'), 'rond: weer het eerste');
    // Leeg tabblad Luisteren: uitleg, zoeken en (klein) Spotify
    await pg.click('#pc-tab-listen'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#pc-listen-empty') && await pg.isVisible('#pc-from-spotify'), 'Luisteren leeg: uitleg en kleine Spotify-link');
    await pg.click('#pc-listen-empty .big'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => pcTab === 'discover' && document.activeElement.id === 'pc-q'), 'Podcasts zoeken: naar Ontdekken met het zoekveld');
    // Veel gevolgd en geluisterd: Luisteren, met korte lijsten
    await pg.evaluate(() => {
      const A = Android._pc;
      A.subs = A.top.slice(0, 9).map((p, i) => Object.assign({ fresh: i === 7 ? 3 : 0 }, p));
      A.recent = [0, 1, 2, 3, 4].map(i => ({ ep: { key: 'k' + i, title: 'Aflevering ' + i, url: 'https://x/a.mp3', dur: 1800 }, pod: A.top[i], t: Date.now() - i }));
      pcTabUser = false; show('home'); show('podcasts');
    });
    await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => pcTab === 'listen') && !(await pg.isVisible('#pc-q')), 'met podcasts: begint bij Luisteren');
    // Nieuwe afleveringen voorop (wens van Rene, 05-12-2026), daaronder één regel Verder luisteren, onderaan Mijn podcasts
    const top = await pg.evaluate(() => ['#pc-new-wrap', '#pc-cont-wrap', '#pc-subs-wrap'].map(s => $(s).getBoundingClientRect().top));
    ok(top[0] < top[1] && top[1] < top[2], 'volgorde: Nieuwe afleveringen, Verder luisteren, Mijn podcasts');
    const nw = await pg.evaluate(() => { const c = $('#pc-new'), r = [...c.querySelectorAll('.pcep')].map(x => x.getBoundingClientRect()); return { n: r.length, onder: r.every((x, i) => !i || x.top >= r[i - 1].bottom - 1), wide: document.documentElement.scrollWidth, boven: r.length && r[0].top < 400 }; });
    ok(nw.n === 10 && nw.onder && nw.boven && nw.wide <= 390, 'nieuwe afleveringen: een lijst met 10 onder elkaar, meteen in beeld');
    ok(await pg.isVisible('#pc-new-more') && (await pg.textContent('#pc-new-more')).trim() === 'Alles tonen', 'met Alles tonen');
    // De speler tekent Luisteren opnieuw als er iets anders gaat spelen (pcPoll): de focus blijft op dezelfde rij
    await pg.focus('#pc-new .pcep:nth-child(4) .pcepb');
    ok(await pg.evaluate(() => { pcRenderListen(); return document.activeElement === document.querySelectorAll('#pc-new .pcepb')[3]; }), 'opnieuw tekenen: de focus blijft op die rij');
    // Schuift de lijst (de bovenste verdwijnt), dan blijft de focus op dezelfde aflevering, niet op dezelfde plek
    ok(await pg.evaluate(() => { const k = document.activeElement.closest('.pcep').dataset.key, eerste = document.querySelector('#pc-new .pcep').dataset.key;
      Android.podLatestHide(eerste); pcRenderNew(); const nu = document.activeElement.closest('.pcep'); return !!k && nu && nu.dataset.key === k; }), 'lijst schuift: de focus blijft op dezelfde aflevering');
    await pg.click('#pc-new-more'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podlijst' && document.querySelectorAll('#pcx-new .pcep').length === Math.min(15, pcNew.length)), 'Alles tonen: de hele lijst in pagina\'s op een eigen scherm');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !!document.querySelector('#pc-new-fla #pc-refresh')) && await pg.isVisible('#pc-refresh'), 'bijwerken (↻) bij Nieuwe afleveringen');
    ok(await pg.isVisible('#pc-cont-rij') && !(await pg.isVisible('#pc-cont')) && (await pg.textContent('#pc-cont-rij-t')) === 'Verder luisteren · 5', 'verder luisteren: één regel met het aantal');
    ok((await pg.textContent('#pc-cont-rij-s')).includes('Aflevering 0'), 'de regel noemt waar je het laatst in bezig was');
    ok(await pg.evaluate(() => !pcNew.some(r => /^k\d$/.test(r.ep.key))), 'wat bij Verder luisteren staat, staat niet nog eens bij Nieuwe afleveringen');
    await pg.click('#pc-cont-rij'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podlijst' && $('#pcx-h1').textContent === 'Verder luisteren' && document.querySelectorAll('#pcx-new .pcep').length === 5), 'de regel opent een eigen lijst met alle vijf');
    ok(/nog \d/.test(await pg.textContent('#pcx-new .pcep')), 'per aflevering: hoe lang nog');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok((await pg.$$eval('#pc-subs .pcsub', x => x.length)) === 9 && await pg.evaluate(() => $('#pc-subs').classList.contains('pcrow')) && (await pg.textContent('#pc-subs-more')) === 'Alle 9', 'mijn podcasts: één rij om te vegen, met Alle 9');
    ok((await pg.textContent('#pc-subs .pcsubw:first-child .t')) === 'Podcast 7', 'podcast met nieuwe afleveringen vooraan');
    await pg.click('#pc-subs .pcsubw:first-child .pcsub'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => pdPod.feed === 'https://feeds.example.org/f7'), 'de juiste podcast geopend');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    await pg.click('#pc-subs-more'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podlijst') && (await pg.$$eval('#pcx-subs .pcsub', x => x.length)) === 9 && (await pg.textContent('#pcx-h1')) === 'Mijn podcasts' && !(await pg.isVisible('#pcx-new')), 'Alle: eigen scherm met alle 9 als raster');
    await pg.click('#pcx-subs .pcsubw:nth-child(3) .pcsub'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => current === 'podcast' && pdPod.feed === pcSubs[2].feed), 'podcast uit de lijst geopend');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podlijst'), 'terug: weer bij de lijst');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podcasts' && pcTab === 'listen'), 'nog eens terug: Luisteren');
    ok(!(await pg.isVisible('#pc-listen-empty')), 'geen lege uitleg als er iets is');
    await pg.screenshot({ path: __dirname + '/shots/podcast-indeling-' + scheme + '.png' });
    // Kop: alleen licht en donker en de schuifjes; Spotify via Instellingen → Abonnementen
    ok(await pg.evaluate(() => [...document.querySelectorAll('#s-podcasts > .hdr .icon-btn:not(.nav-home):not(.nav-meld)')].map(e => e.id).join(',')) === 'pc-thema,pc-set-btn', 'kop: zonnetje en één knop Instellingen');
    await pg.click('#pc-set-btn'); await pg.waitForTimeout(200);
    await pg.click('#ps-r-abo'); await pg.waitForTimeout(200);
    await pg.click('#psa-spotify'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podspotify'), 'Spotify via Instellingen → Abonnementen');
    await pg.evaluate(() => { goBack(); goBack(); goBack(); }); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podcasts'), 'terug: weer op Podcasts');
    // Tabbladen bereikbaar en aangeduid voor schermlezers
    ok(await pg.evaluate(() => [...document.querySelectorAll('#s-podcasts [role=tab]')].filter(t => t.getAttribute('aria-selected') === 'true').length === 1), 'precies één tabblad gekozen');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
})();
