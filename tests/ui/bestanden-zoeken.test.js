// Bestanden (wens van Rene, 18-12-2026): duidelijke pictogrammen per bestandstype, zoeken over alle mappen heen en bij
// foto's in een map vorige en volgende in de viewer.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    const namen = () => pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-tx b')].map(x => x.textContent));

    // Pictogrammen: per soort een eigen pictogram en kleur, en bij documenten de extensie
    await pg.evaluate(() => { show('bestanden'); bsGa('0', 'Download'); }); await pg.waitForTimeout(100);
    const ic = await pg.evaluate(() => Object.fromEntries([...document.querySelectorAll('#bs-lijst .bs-rij')].map(r => {
      const i = r.querySelector('.bs-ic'), l = i.querySelector('.bs-label');
      return [r.querySelector('.bs-tx b').textContent, { soort: i.dataset.soort, kleur: i.dataset.c, icoon: (i.querySelector('.ui-icon') || {}).dataset.icon, label: l ? l.textContent : '',
        bg: getComputedStyle(i).backgroundColor, kl: getComputedStyle(i).color }];
    })));
    ok(ic['Factuur.pdf'].soort === 'pdf' && ic['Factuur.pdf'].label === 'PDF' && ic['Verslag.docx'].soort === 'woord' && ic['Verslag.docx'].label === 'DOCX', 'PDF en Word met hun extensie');
    ok(ic['foto.jpg'].icoon === 'image' && !ic['foto.jpg'].label && ic['liedje.mp3'].icoon === 'music' && ic['setup.apk'].label === 'APK', 'foto, muziek en app');
    const kleuren = new Set(['Factuur.pdf', 'Verslag.docx', 'foto.jpg', 'liedje.mp3', 'setup.apk'].map(n => ic[n].kl));
    ok(kleuren.size === 5, 'elke soort een eigen kleur (' + [...kleuren].join(' ') + ')');
    ok(Object.values(ic).every(x => x.kl !== x.bg), 'pictogram leesbaar op zijn vlak');
    await pg.evaluate(() => bsGa('0', '')); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => { const r = [...document.querySelectorAll('#bs-lijst .bs-rij')].find(x => x.querySelector('.bs-tx b').textContent === 'Download'); return r.querySelector('.bs-ic').dataset.soort === 'map'; }), 'een map: het mappictogram');

    // Zoeken in een map: standaard ook in de mappen eronder
    await pg.evaluate(() => { Android._bs.calls = []; bsGa('0', ''); }); await pg.waitForTimeout(60);
    await pg.fill('#bs-zoek', 'img_'); await pg.waitForTimeout(500);
    ok(await pg.isVisible('#bs-bereik') && await pg.evaluate(() => $('#bs-bereik [data-bereik="sub"]').getAttribute('aria-pressed') === 'true'), 'keuze waar je zoekt, standaard met de mappen eronder');
    ok((await namen()).length === 3 && (await namen()).every(n => /^IMG_/.test(n)), 'vindt de foto\'s in DCIM/Camera');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-tx small')][0].textContent.includes('DCIM/Camera')), 'de map staat erbij');
    ok(/3 gevonden/.test(await pg.textContent('#bs-stand')), 'het aantal');
    ok(await pg.evaluate(() => Android._bs.calls.filter(c => c[0] === 'zoek').length === 1), 'één zoekopdracht na typen (niet per letter)');
    // Deze map: alleen filteren in de lijst
    await pg.evaluate(() => bsBereikKies('map')); await pg.waitForTimeout(60);
    ok(/Niets gevonden in deze map/.test(await pg.textContent('#bs-lijst')), 'alleen deze map: niets');
    // Overal: ook de SD-kaart
    await pg.fill('#bs-zoek', 'nummer'); await pg.evaluate(() => bsBereikKies('overal')); await pg.waitForTimeout(120);
    ok((await namen()).join() === 'nummer.flac' && await pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-tx small')][0].textContent.includes('SD-kaart')), 'overal: ook op de SD-kaart');
    // Een treffer openen en naar zijn map
    await pg.evaluate(() => { Android._bs.calls = []; document.querySelector('#bs-lijst .bs-hoofd').click(); }); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => Android._bs.calls.some(c => c[0] === 'open' && c[1] === 'Muziek/nummer.flac')), 'een treffer openen');
    await pg.evaluate(() => document.querySelector('#bs-lijst .bs-menu').click()); await pg.waitForTimeout(60);
    await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts button')].find(x => x.textContent === 'Naar de map').click()); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => bs.plek === '1' && bs.pad === 'Muziek' && !$('#bs-zoek').value && bs.zoek === null), 'naar de map van een treffer');
    // Terug met een zoekvraag: eerst de vraag weg
    await pg.fill('#bs-zoek', 'nummer'); await pg.waitForTimeout(400);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => bs.pad === 'Muziek' && !$('#bs-zoek').value), 'terug: eerst de zoekvraag weg');
    // Kwaadaardige naam in een treffer: tekst
    await pg.evaluate(() => bsGa('0', '')); await pg.fill('#bs-zoek', 'onerror'); await pg.waitForTimeout(450);
    ok(await pg.evaluate(() => !document.querySelector('#bs-lijst img') && document.querySelector('#bs-lijst .bs-tx b').textContent.startsWith('<img')), 'een naam met HTML blijft tekst');
    // Een late, oudere uitkomst telt niet
    await pg.evaluate(() => onBestandenZoek({ nr: -5, ok: true, items: [{ plek: '0', n: 'oud.txt', p: '', d: false, s: 1, t: 1 }] }));
    ok(!(await namen()).includes('oud.txt'), 'een oudere uitkomst telt niet');

    // Vanaf het begin: zoeken in alle bestanden
    await pg.evaluate(() => { show('home'); show('bestanden'); }); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#bs-zoekalles'), 'op het begin: zoeken in alle bestanden');
    await pg.fill('#bs-zoekalles', 'notities'); await pg.press('#bs-zoekalles', 'Enter'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => bs.pad === '' && bsBereik() === 'overal') && (await namen()).join() === 'Notities.txt', 'zoekt overal');

    // Instelling: standaard alleen in de map
    await pg.evaluate(() => { show('bestandenset'); $('#bss-bereik').value = 'map'; bssBewaar('bereik'); goBack(); bsGa('0', ''); }); await pg.waitForTimeout(60);
    await pg.fill('#bs-zoek', 'img'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => bsBereik() === 'map') && /Niets gevonden in deze map/.test(await pg.textContent('#bs-lijst')), 'instelling: standaard alleen in de map');
    await pg.evaluate(() => { store.set('bestanden', Object.assign(store.get('bestanden', {}), { bereik: 'sub' })); });

    // Foto's in een map: openen met vorige en volgende (de andere foto's van de map, in de volgorde van de lijst)
    await pg.evaluate(() => { Android._bs.calls = []; bsGa('0', 'DCIM/Camera'); }); await pg.waitForTimeout(80);
    await pg.evaluate(() => [...document.querySelectorAll('#bs-lijst .bs-hoofd')].find(x => x.textContent.includes('IMG_0002.jpg')).click()); await pg.waitForTimeout(60);
    const reeks = await pg.evaluate(() => Android._bs.calls.find(c => c[0] === 'reeks'));
    ok(reeks && reeks[1] === 'DCIM/Camera' && reeks[2].join() === 'IMG_0001.jpg,IMG_0002.jpg,IMG_0003.png' && reeks[3] === 1, 'een foto opent met de foto\'s van de map (geen video)');
    await pg.evaluate(() => { Android._bs.calls = []; [...document.querySelectorAll('#bs-lijst .bs-hoofd')].find(x => x.textContent.includes('video.mp4')).click(); }); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => Android._bs.calls.some(c => c[0] === 'open' && c[2] === 'media') && !Android._bs.calls.some(c => c[0] === 'reeks')), 'een video: gewoon de speler');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
