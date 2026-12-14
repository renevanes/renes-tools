// Podcasts downloaden voor offline: per aflevering, de lijst Gedownload, instellingen en vanzelf downloaden.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    await pg.evaluate(() => show('podcasts')); await pg.waitForTimeout(300);
    ok(!(await pg.isVisible('#pc-dl-wrap')), 'nog geen downloads: geen lijst');
    await pg.click('#pc-tab-dl'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#pc-dl-empty') && (await pg.textContent('#pc-tab-dl-n')) === '', 'tabblad Downloads: leeg, zonder getal');
    await pg.click('#pc-tab-discover'); await pg.waitForTimeout(200);
    // Podcast openen, aflevering downloaden via het menu
    await pg.evaluate(() => pdOpen(Android._pc.top[0])); await pg.waitForTimeout(400);
    ok(!(await pg.isVisible('#pd-dl')), 'niet gevolgd: geen "vanzelf downloaden"');
    await pg.click('#pd-eps .pcep[data-i="1"] .pcmore'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !!document.querySelector('#sheet-acts .sheet-tegel[data-icon=download][aria-pressed=false]')), 'menu: tegel Gedownload (uit)');
    await pg.click('#sheet-acts .sheet-tegel:has-text("Gedownload")'); await pg.waitForTimeout(500);
    ok(await pg.evaluate(() => !!document.querySelector('#sheet.on .sheet-tegel[data-icon=download][aria-pressed=true]')), 'menu blijft open: Gedownload aan');
    await pg.evaluate(() => closeSheet());
    ok(/↓ \d+%|↓ Bezig/.test(await pg.textContent('#pd-eps .pcep[data-i="1"] small')), 'voortgang in de rij');
    await pg.waitForTimeout(2600);
    ok((await pg.textContent('#pd-eps .pcep[data-i="1"] small')).includes('✓ Offline'), 'klaar: offline');
    await pg.click('#pd-eps .pcep[data-i="1"] .pcmore'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => { const b = document.querySelector('#sheet-acts .sheet-tegel[data-icon=download]'); return b && b.getAttribute('aria-pressed') === 'true' && !b.dataset.stand; }), 'menu: Gedownload aan (tik = weghalen)');
    await pg.evaluate(() => closeSheet());
    // Beluisterd markeren: de download gaat vanzelf weg
    await pg.click('#pd-eps .pcep[data-i="2"] .pcmore'); await pg.waitForTimeout(100);
    await pg.click('#sheet-acts .sheet-tegel:has-text("Gedownload")'); await pg.waitForTimeout(100); await pg.evaluate(() => closeSheet()); await pg.waitForTimeout(2500);
    ok((await pg.textContent('#pd-eps .pcep[data-i="2"] small')).includes('✓ Offline'), 'tweede download klaar');
    await pg.click('#pd-eps .pcep[data-i="2"] .pcmore'); await pg.waitForTimeout(100);
    await pg.click('#sheet-acts .sheet-tegel:has-text("Beluisterd")'); await pg.waitForTimeout(200); await pg.evaluate(() => closeSheet());
    ok(await pg.evaluate(() => Android._dl.list.length === 1) && !(await pg.$$eval('#pd-eps .pcep small', x => x.map(e => e.textContent))).some(t => t.includes('✓ beluisterd') && t.includes('Offline')), 'beluisterd: download weg');
    // Volgen en vanzelf downloaden (hier met "alleen waar je het aanzet"; "alle podcasts" staat in podcast-periode.test.js)
    await pg.evaluate(() => Android.podDlPeriode(JSON.stringify({ periodeWelke: 'gekozen' })));
    await pg.click('#pd-sub'); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#pd-dl') && (await pg.getAttribute('#pd-dl', 'aria-checked')) === 'false', 'gevolgd: "vanzelf downloaden" zichtbaar, nog uit');
    await pg.click('#pd-dl'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._pc.subs[0].dl === true) && (await pg.getAttribute('#pd-dl', 'aria-checked')) === 'true', 'vanzelf downloaden aan');
    await pg.click('#pd-set'); await pg.waitForTimeout(200);
    ok((await pg.getAttribute('#pk-dl', 'aria-checked')) === 'true' && /De nieuwste 3|Wat je nog niet beluisterde/.test(await pg.textContent('#pk-dl-n')), 'Instellingen van deze podcast: vanzelf downloaden staat aan: ' + await pg.textContent('#pk-dl-n'));
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    await pg.screenshot({ path: __dirname + '/shots/podcast-dl-' + scheme + '.png' });
    // Hoofdscherm: lijst Gedownload
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => pcTab === 'discover'), 'terug: hetzelfde tabblad als je koos');
    ok((await pg.textContent('#pc-tab-dl-n')) === '1', 'tabblad Downloads toont het aantal');
    await pg.click('#pc-tab-dl'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#pc-dl-wrap') && (await pg.textContent('#pc-dl-sum')).includes('1 aflevering'), 'lijst Gedownload met totaal');
    await pg.click('#pc-dl .pcepb'); await pg.evaluate(() => { if (plVb) plVbSpeel(); plClose(); }); /* tik = speler klaar; ▶ = afspelen */ await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => Android._pc.st.ep && Android._pc.st.ep.key === Android._dl.list[0].key), 'afspelen vanuit Gedownload');
    await pg.screenshot({ path: __dirname + '/shots/podcast-dl-list-' + scheme + '.png' });
    // "Verder luisteren": ook daar het downloadmenu
    await pg.click('#pc-tab-listen'); await pg.waitForTimeout(100);
    await pg.evaluate(() => { const e = Object.assign({}, Android._pc.top[0].eps ? Android._pc.top[0].eps[0] : {}, { key: 'verder-1', title: 'Verder-aflevering', url: 'https://example.org/a.mp3' }); Android._pc.recent.push({ ep: e, pod: Android._pc.top[0], t: Date.now() }); pcRenderCont(); });
    await pg.click('#pc-cont-rij'); await pg.waitForTimeout(150);
    await pg.click('#pcx-new .pcep:last-child .pcmore'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !!document.querySelector('#sheet-acts .sheet-tegel[data-icon=download]')), 'verder luisteren: downloaden in het menu');
    await pg.evaluate(() => { closeSheet(); goBack(); }); await pg.waitForTimeout(150);
    // Instellingen
    await pg.click('#pc-tab-dl'); await pg.waitForTimeout(100);
    // Instellingen voor downloaden staan op Instellingen van Podcasts → Downloaden
    await pg.click('#pc-dl-wrap button:has-text("Instellingen")'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podsetdl'), 'Instellingen opent Instellingen van Podcasts → Downloaden');
    ok(/^Op je telefoon: \d+ aflevering(en)? · /.test(await pg.textContent('#ps-dl-stand')), 'Downloaden: wat er op de telefoon staat ' + JSON.stringify(await pg.textContent('#ps-dl-stand')));
    await pg.click('#ps-wifi'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._dl.prefs.wifiOnly === false), 'alleen via wifi uit te zetten');
    await pg.click('#s-podsetdl button:has-text("Alle downloads verwijderen")'); await pg.waitForTimeout(100);
    await pg.click('#modal-ok'); await pg.waitForTimeout(200);
    ok((await pg.textContent('#ps-dl-stand')) === 'Nog niets gedownload', 'Downloaden: na verwijderen niets meer op de telefoon');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(!(await pg.isVisible('#pc-dl-wrap')) && await pg.evaluate(() => Android._dl.list.length === 0), 'alles verwijderd');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
})();
