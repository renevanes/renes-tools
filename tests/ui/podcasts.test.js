// Podcasts: zoeken, volgen, afspelen, snelheid, verder luisteren en de slaaptimer.
const { chromium } = require('playwright');
const assert = require('node:assert');
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const errs = []; pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    const P = () => pg.evaluate(() => JSON.parse(JSON.stringify(Android._pc)));

    // Tegel en populair
    await pg.click('#tile-podcasts'); await pg.waitForTimeout(300);
    assert.strictEqual(await pg.evaluate(() => current), 'podcasts');
    assert.strictEqual(await pg.isVisible('#plbar'), false, 'nog niets aan het luisteren');
    assert.strictEqual(await pg.$$eval('#pc-list .srow', x => x.length), 2, 'populair geladen');
    assert.match(await pg.textContent('#pc-list-label'), /Populair in Nederland/);
    // Zonder hoesje blijft het lokale podcasticoon zichtbaar.
    assert.strictEqual(await pg.locator('#pc-list .srow:nth-child(2) .pcart [data-icon="headphones"]').count(),1);
    assert.notStrictEqual(await pg.locator('#pc-list .srow:nth-child(2) .pcart .ui-icon').evaluate(e=>getComputedStyle(e,'::before').maskImage),'none');

    // Zoeken (met fout en opnieuw)
    await pg.fill('#pc-q', 'fout'); await pg.waitForTimeout(800);
    assert.match(await pg.textContent('#pc-list'), /Geen internetverbinding/);
    await pg.fill('#pc-q', 'tech'); await pg.waitForTimeout(800);
    assert.match(await pg.textContent('#pc-list-label'), /Zoekresultaten/);
    assert.strictEqual(await pg.$$eval('#pc-list .srow', x => x.length), 1);
    assert.match(await pg.textContent('#pc-list'), /Rene & Co/);
    await pg.fill('#pc-q', ''); await pg.waitForTimeout(150);
    assert.match(await pg.textContent('#pc-list-label'), /Populair/);

    // Podcast openen
    await pg.click('#pc-list .srow:nth-child(1) .sbtn'); await pg.waitForTimeout(300);
    assert.strictEqual(await pg.evaluate(() => current), 'podcast');
    assert.strictEqual(await pg.textContent('#pd-title'), 'Nieuws van Vandaag');
    assert.strictEqual(await pg.$$eval('#pd-eps .pcep', x => x.length), 50, 'eerste 50 afleveringen');
    assert.strictEqual(await pg.isVisible('#pd-more'), true);
    await pg.click('#pd-more');
    assert.strictEqual(await pg.$$eval('#pd-eps .pcep', x => x.length), 64);
    // titel met HTML blijft tekst
    assert.strictEqual(await pg.$$eval('#pd-eps b b', x => x.length), 0, 'geen HTML uit de feed');
    assert.match(await pg.textContent('#pd-eps .pcep:first-child b'), /Aflevering 64 <b>nieuw<\/b>/);
    // oudste eerst
    await pg.click('#pd-sort');
    assert.match(await pg.textContent('#pd-eps .pcep:first-child b'), /^Aflevering 1$/);
    assert.strictEqual(await pg.getAttribute('#pd-sort', 'aria-label'), 'Volgorde: oudste eerst');
    await pg.click('#pd-sort');
    assert.match(await pg.textContent('#pd-eps .pcep:first-child b'), /Aflevering 64/);

    // Volgen
    await pg.click('#pd-sub'); await pg.waitForTimeout(100);
    assert.strictEqual((await pg.textContent('#pd-sub')).trim(), 'Volgen', 'vaste naam');
    assert.strictEqual(await pg.getAttribute('#pd-sub', 'aria-pressed'), 'true');
    assert.strictEqual((await P()).subs.length, 1);

    // Afspelen vanuit de lijst → mini-speler
    await pg.click('#pd-eps .pcep:nth-child(2) .pcepb'); await pg.evaluate(() => { if (plVb) plVbSpeel(); plClose(); }); /* tik = speler klaar; ▶ = afspelen */ await pg.waitForTimeout(400);
    assert.strictEqual(await pg.isVisible('#plbar'), true, 'mini-speler zichtbaar');
    assert.match(await pg.textContent('#plbar-t'), /Aflevering 63/);
    assert.match(await pg.textContent('#pd-eps .pcep.cur b'), /Aflevering 63/, 'huidige aflevering gemarkeerd');
    // markeren als beluisterd
    await pg.click('#pd-eps .pcep:nth-child(3) .pcmore'); await pg.waitForTimeout(150);
    await pg.click('#sheet-acts .sheet-tegel:has-text("Beluisterd")'); await pg.waitForTimeout(80); await pg.evaluate(() => closeSheet());
    assert.strictEqual(await pg.$$eval('#pd-eps .pcep.done', x => x.length), 1);
    await pg.click('#pd-hide');
    assert.strictEqual(await pg.getAttribute('#pd-hide', 'aria-pressed'), 'true');
    assert.strictEqual(await pg.$$eval('#pd-eps .pcep', x => x.length), 50, 'beluisterd verborgen (nog 50 getoond)');
    assert.strictEqual(await pg.$$eval('#pd-eps .pcep.done', x => x.length), 0);
    await pg.click('#pd-hide');

    // Naar het hoofdscherm, dan de speler openen
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(300);
    assert.strictEqual(await pg.evaluate(() => current), 'podcasts');
    assert.strictEqual(await pg.$$eval('#pc-subs .pcsub', x => x.length), 1, 'mijn podcasts');
    await pg.click('#plbar-open'); await pg.waitForTimeout(400);
    assert.strictEqual(await pg.isVisible('#player'), true);
    assert.strictEqual(await pg.getAttribute('#pl-pp', 'aria-label'), 'Pauze');
    // vooruit/terug
    await pg.click('#player [aria-label="30 seconden vooruit"]');
    assert.strictEqual((await P()).lastSkip, 30);
    await pg.click('#player [aria-label="15 seconden terug"]');
    assert.strictEqual((await P()).lastSkip, -15);
    // schuiven
    await pg.evaluate(() => { const s = $('#pl-seek'); s.value = 500; s.dispatchEvent(new Event('input')); s.dispatchEvent(new Event('change')); });
    const st = await pg.evaluate(() => JSON.parse(Android.podState()));
    assert.ok(Math.abs((await P()).lastSeek - st.dur / 2) < 2000, 'naar het midden');
    // snelheid
    await pg.click('#pl-speed'); await pg.waitForTimeout(150);
    await pg.click('#sheet-acts >> text=1,5×'); await pg.waitForTimeout(1200);
    assert.strictEqual((await P()).speed, 1.5);
    assert.strictEqual(await pg.textContent('#pl-speed-v'), '1,5×');
    assert.strictEqual(await pg.getAttribute('#pl-speed', 'aria-label'), 'Afspeelsnelheid 1,5×');
    // pauze
    await pg.click('#pl-pp'); await pg.waitForTimeout(400);
    assert.strictEqual((await P()).st.status, 'paused');
    assert.strictEqual(await pg.getAttribute('#pl-pp', 'aria-label'), 'Afspelen');
    await pg.click('#pl-pp'); await pg.waitForTimeout(400);
    assert.strictEqual((await P()).st.status, 'playing');

    // Slaaptimer: het knopje heeft een maantje (pictogram), geen teken dat de telefoon misschien niet kent
    assert.strictEqual(await pg.getAttribute('#pl-sleep', 'data-icon'), 'moon');
    assert.strictEqual(await pg.textContent('#pl-sleep'), 'Slaaptimer');
    // één tik op een tijd start meteen
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    assert.strictEqual(await pg.isVisible('#sleepdlg'), true);
    assert.strictEqual(await pg.isVisible('#sl-end'), true, 'einde aflevering bij podcasts');
    assert.strictEqual(await pg.isVisible('#sl-nu'), false, 'nog niets aan: geen stand');
    assert.strictEqual(await pg.isVisible('#sl-off'), false, 'nog niets aan: geen Uitzetten');
    assert.strictEqual(await pg.isVisible('#sl-go'), false, 'eigen tijd is ingeklapt');
    assert.deepStrictEqual(await pg.$$eval('#sl-quick button', x => x.map(b => b.dataset.m)), ['10', '15', '20', '30', '45', '60', '90', '120']);
    assert.strictEqual(await pg.getAttribute('#sl-quick button[data-m="45"]', 'aria-label'), '45 minuten');
    await pg.click('#sl-quick button[data-m="45"]'); await pg.waitForTimeout(1300);
    assert.strictEqual(await pg.isVisible('#sleepdlg'), false, 'na één tik dicht');
    assert.strictEqual((await P()).lastSleep, 45);
    assert.match(await pg.textContent('#pl-sleep'), /nog 4[45] min/);
    assert.match(await pg.getAttribute('#pl-sleep', 'aria-label'), /^Slaaptimer, nog 4[45] min, stopt om \d\d:\d\d$/, 'naam begint met wat er staat');
    assert.strictEqual(await pg.evaluate(() => $('#pl-sleep').classList.contains('on')), true);
    assert.strictEqual(await pg.evaluate(() => store.get('sleepMin', 0)), 45, 'onthouden voor de volgende keer');
    // eigen tijd: per minuut
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    assert.match(await pg.textContent('#sl-state'), /Stopt om \d\d:\d\d · nog 4[45] min/);
    assert.strictEqual(await pg.textContent('#sl-vraag'), 'Of stop na');
    await pg.click('#sl-eigen summary');
    assert.strictEqual(await pg.textContent('#sl-min'), '45');
    await pg.click('[aria-label="Minuut meer"]'); await pg.click('[aria-label="Minuut meer"]');
    assert.strictEqual(await pg.textContent('#sl-min'), '47', 'per minuut instelbaar');
    await pg.click('#sl-go'); await pg.waitForTimeout(1300);
    assert.strictEqual((await P()).lastSleep, 47);
    assert.match(await pg.textContent('#pl-sleep'), /nog 4[67] min/);
    // erbij
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    assert.strictEqual(await pg.isVisible('#sl-add'), true);
    assert.strictEqual(await pg.isVisible('#sl-off'), true);
    assert.strictEqual(await pg.textContent('#sl-off'), 'Uitzetten');
    await pg.click('#sl-add >> text=+15 min'); await pg.waitForTimeout(1300);
    assert.match(await pg.textContent('#pl-sleep'), /^nog 1 u 0[12]$/, 'kort onder het maantje');
    // einde aflevering
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    await pg.click('#sl-end'); await pg.waitForTimeout(1300);
    assert.strictEqual((await P()).lastSleep, -1);
    assert.strictEqual(await pg.textContent('#pl-sleep'), 'na aflevering');
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    assert.strictEqual(await pg.textContent('#sl-state'), 'Stopt aan het einde van deze aflevering');
    assert.strictEqual(await pg.isVisible('#sl-add'), false, 'erbij alleen bij een tijd');
    assert.strictEqual(await pg.isVisible('#sl-end'), false, 'einde aflevering al gekozen: niet nog eens als keuze');
    await pg.click('#sl-sluit'); await pg.waitForTimeout(150);
    // tot tijdstip
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    await pg.click('#sl-eigen summary');
    await pg.fill('#sl-time', '23:59'); await pg.click('#sl-at'); await pg.waitForTimeout(1300);
    assert.ok((await P()).lastSleep > 0);
    assert.match(await pg.getAttribute('#pl-sleep', 'aria-label'), /23:59/);
    // terug-knop sluit het venster
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    await pg.evaluate(() => goBack());
    assert.strictEqual(await pg.isVisible('#sleepdlg'), false);
    assert.strictEqual(await pg.isVisible('#player'), true, 'eerst alleen het venster dicht');
    assert.strictEqual(await pg.evaluate(() => current), 'podcasts');
    // uitzetten
    await pg.click('#pl-sleep'); await pg.waitForTimeout(150);
    await pg.click('#sl-off'); await pg.waitForTimeout(1300);
    assert.strictEqual((await P()).lastSleep, 0);
    assert.strictEqual(await pg.textContent('#pl-sleep'), 'Slaaptimer');
    assert.strictEqual(await pg.evaluate(() => /⏾/.test($('#player').textContent + $('#sleepdlg').textContent)), false, 'nergens het teken ⏾');
    if (scheme === 'light') await pg.screenshot({ path: __dirname + '/shots/podcasts-light.png', fullPage: true });
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(350);
    assert.strictEqual(await pg.isVisible('#player'), false, 'terug verkleint de speler');

    // Andere aflevering → de vorige staat bij Verder luisteren
    await pg.evaluate(() => pdOpen({ feed: 'https://feeds.example.org/tech', title: 'Tech in 20 minuten' })); await pg.waitForTimeout(300);
    await pg.click('#pd-eps .pcep:nth-child(1) .pcepb'); await pg.evaluate(() => { if (plVb) plVbSpeel(); plClose(); }); /* tik = speler klaar; ▶ = afspelen */ await pg.waitForTimeout(300);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(300);
    await pg.click('#pc-tab-listen'); await pg.waitForTimeout(100); // je zocht eerder: dan blijft Ontdekken open
    assert.strictEqual(await pg.isVisible('#pc-cont-wrap'), true);
    assert.match(await pg.textContent('#pc-cont-rij-s'), /Aflevering 63/, 'de regel Verder luisteren noemt de laatste');
    await pg.click('#pc-cont-rij'); await pg.waitForTimeout(200); // één regel: opent de hele lijst
    assert.match(await pg.textContent('#pcx-new'), /Aflevering 63/);
    assert.match(await pg.textContent('#pcx-new'), /nog/);
    await pg.click('#pcx-new .pcep:first-child .pcepb'); await pg.evaluate(() => { if (plVb) plVbSpeel(); plClose(); }); /* tik = speler klaar; ▶ = afspelen */ await pg.waitForTimeout(300);
    assert.match(await pg.textContent('#plbar-t'), /Aflevering 63/, 'verder luisteren speelt af');
    assert.ok((await P()).st.pos > 0, 'vanaf de bewaarde plek');
    if (scheme === 'dark') await pg.screenshot({ path: __dirname + '/shots/podcasts-dark.png', fullPage: true });

    // Ontvolgen
    await pg.evaluate(() => pdOpen({ feed: 'https://feeds.example.org/vandaag', title: 'Nieuws van Vandaag', id: 'p1' })); await pg.waitForTimeout(300);
    await pg.click('#pd-sub'); await pg.click('#modal-ok'); await pg.waitForTimeout(100);
    assert.strictEqual((await P()).subs.length, 0);
    assert.match(await pg.textContent('#pd-sub'), /Volgen/);
    assert.strictEqual(await pg.getAttribute('#pd-sub', 'aria-pressed'), 'false');

    // Opnieuw dezelfde aflevering uit de lijst: verder waar je was (niet vanaf 0)
    await pg.evaluate(() => { Android._pc.prog[Android._pc.st.ep.key] = { p: 600000, d: 3600000, done: false }; });
    const key = await pg.evaluate(() => Android._pc.st.ep.key);
    await pg.evaluate(() => { const e = pdFeed.items.find(x => x.key === Android._pc.st.ep.key); Android._pc.st = { status: 'stopped' }; pcPlayEp(Object.assign({}, e, { pos: 0 }), pdPod, false); });
    await pg.waitForTimeout(100);
    assert.ok((await P()).st.pos >= 600000, 'bewaarde plek gebruikt: ' + (await P()).st.pos);
    // Gestopt: de slaaptimer wacht tot er weer iets speelt (wens van Rene 11-12-2026)
    await pg.evaluate(() => { Android.podStop(); pcPoll(true); sleepOpen('pod'); });
    await pg.click('#sl-quick button[data-m="30"]'); await pg.waitForTimeout(150);
    assert.match(await pg.textContent('#toast'), /begint als je afspeelt/);
    assert.strictEqual(await pg.evaluate(() => Android._pc.wacht), 30);
    await pg.evaluate(() => { sleepOpen('pod'); sleepOff(); });
    assert.strictEqual(await pg.isVisible('#plbar'), false, 'gestopt: geen speler meer');
    // Terug: podcast → podcasts → home
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    assert.strictEqual(await pg.evaluate(() => current), 'podcasts');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    assert.strictEqual(await pg.evaluate(() => current), 'home');
    // zoeken vindt Podcasts, maar niet het losse podcast-scherm
    await pg.evaluate(() => show('search')); await pg.fill('#gs-q', 'podcasts'); await pg.waitForTimeout(600);
    assert.ok((await pg.$$eval('#gs-res .gi', x => x.map(e => e.innerText))).some(t => /Podcasts/.test(t)));
    assert.ok(await pg.evaluate(() => !gsIndex.some(x => x.scr === 'podcast')));

    assert.deepStrictEqual(errs, []);
    await pg.close();
  }
  console.log('errors []');
  await b.close();
})().catch(e => { console.error(e); console.log('errors [' + e.message + ']'); process.exit(1); });
