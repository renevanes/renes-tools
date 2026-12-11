// Podcasts: afgespeeld met de slaaptimer. De kaart op Luisteren vraagt wat je echt hoorde (aangevinkt = weer niet
// beluisterd, vanaf waar je nog wakker was), na vanzelf terugzetten zie je wat er gebeurde, en op Instellingen van
// Podcasts staan de keuze en de lijst. Titels zijn gegevens: niet als HTML.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const min = 60000, nu = Date.now();
  const regel = (n, titel, van, st, extra) => Object.assign({ key: 'e000000000000000' + n, van, d: 60 * min, t: nu - (5 - n) * 30 * min, sessie: 1, st, auto: false, gezien: false,
    ep: { key: 'e000000000000000' + n, title: titel, url: 'https://example.org/' + n + '.mp3', dur: 3600 }, pod: { id: 'p1', title: 'Nieuws van Vandaag' } }, extra || {});
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);

    // Niets afgespeeld met de slaaptimer: geen kaart
    await pg.evaluate(() => show('podcasts')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => $('#pc-slaap').hidden && $('#pc-slaap-meld').hidden && $('#pc-tab-slaap-n').textContent === ''), 'niets bijgehouden: geen kaart, geen regel, geen teller');
    await pg.click('#pc-tab-slaap'); ok(await pg.evaluate(() => !$('#pc-p-slaap').hidden && $('#pc-slaap-leeg').offsetParent !== null), 'tabblad Slaaptimer: leeg met uitleg'); await pg.click('#pc-tab-listen');

    // Twee afleveringen liepen af terwijl de slaaptimer liep
    await pg.evaluate(([a, c]) => { Android._slp.lijst = [a, c]; Android._pc.prog[a.key] = { p: 0, d: a.d, done: true }; Android._pc.prog[c.key] = { p: 0, d: c.d, done: true }; pcSetTab('listen'); pcRenderListen(); },
      [regel(1, 'Eerste <b>vet</b>', 23 * min, 'open'), regel(2, 'Tweede', 0, 'open')]);
    await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !$('#pc-slaap-meld').hidden && /2 afleveringen heb je misschien gemist/.test($('#pc-slaap-meld').textContent) && $('#pc-tab-slaap-n').textContent === '2' && $('#pc-p-slaap').hidden), 'op Luisteren alleen een korte regel, met een teller op het tabblad');
    await pg.click('#pc-slaap-meld'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => pcTab === 'slaap' && !$('#pc-p-slaap').hidden && $('#pc-p-listen').hidden && !$('#pc-slaap').hidden && $('#pc-slaap-leeg').offsetParent === null), 'de regel opent het tabblad Gemist? met de kaart');
    ok(/2 afleveringen liepen af terwijl je misschien sliep/.test(await pg.textContent('#pc-slaap .hint')), 'zegt hoeveel: ' + await pg.textContent('#pc-slaap .hint'));
    ok(await pg.evaluate(() => $('#pc-slaap').querySelectorAll('input[data-key]:checked').length === 2), 'standaard allebei aangevinkt');
    ok(await pg.evaluate(() => !$('#pc-slaap b').querySelector('b') && /Eerste <b>vet<\/b>/.test($('#pc-slaap').textContent)), 'titel als tekst, niet als HTML');
    const tekst = await pg.textContent('#pc-slaap');
    ok(/vanaf 23 min/.test(tekst) && /vanaf het begin/.test(tekst), 'zegt waar hij weer klaarstaat: ' + tekst.replace(/\s+/g, ' ').slice(0, 200));
    ok(/Nieuws van Vandaag/.test(tekst) && /slaaptimer/.test(tekst), 'met de podcast en de reden erbij');
    // Niets aangevinkt: de knop doet niets
    await pg.evaluate(() => $('#pc-slaap').querySelectorAll('input[data-key]').forEach(i => { i.checked = false; i.dispatchEvent(new Event('change')); }));
    ok(await pg.evaluate(() => $('#pc-slaap-terug').disabled), 'niets aangevinkt: knop uit');
    // De speler tekent het tabblad opnieuw als er iets anders gaat spelen: de vinkjes blijven zoals Rene ze zette
    ok(await pg.evaluate(() => { slpRender(); return $('#pc-slaap').querySelectorAll('input[data-key]:checked').length === 0 && $('#pc-slaap-terug').disabled; }), 'opnieuw tekenen: de vinkjes blijven');
    // Alleen de eerste niet gehoord
    await pg.evaluate(() => { const i = $('#pc-slaap').querySelector('input[data-key="e0000000000000001"]'); i.checked = true; i.dispatchEvent(new Event('change')); });
    await pg.click('#pc-slaap-terug'); await pg.waitForTimeout(150);
    const prog = await pg.evaluate(() => Android._pc.prog);
    ok(prog.e0000000000000001.done === false && prog.e0000000000000001.p === 23 * min, 'aangevinkt: weer niet beluisterd, op de plek waar je nog wakker was');
    ok(prog.e0000000000000002.done === true, 'niet aangevinkt: blijft beluisterd');
    ok(await pg.evaluate(() => Android._slp.lijst.map(r => r.st).join()) === 'terug,gehoord', 'oordeel bewaard');
    ok(await pg.evaluate(() => $('#pc-slaap').hidden && $('#pc-slaap-meld').hidden && $('#pc-tab-slaap-n').textContent === ''), 'daarna zijn de kaart, de regel en de teller weg');
    ok(/niet beluisterd/i.test(await pg.textContent('#toast')), 'melding: ' + await pg.textContent('#toast'));

    // Vanzelf teruggezet: de kaart zegt wat er gebeurde, met Toch gehoord
    await pg.evaluate((r) => { Android._slp.lijst.push(r); Android._pc.prog[r.key] = { p: 12 * 60000, d: r.d, done: false }; pcRenderListen(); }, regel(3, 'Derde', 12 * min, 'terug', { auto: true }));
    await pg.waitForTimeout(100);
    ok(/Vanzelf als niet beluisterd gemarkeerd/.test(await pg.textContent('#pc-slaap')), 'vanzelf teruggezet: dat staat erbij');
    await pg.click('#pc-slaap-toch'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._pc.prog.e0000000000000003.done === true && $('#pc-slaap').hidden), 'Toch gehoord: weer beluisterd, kaart weg');

    // Instellingen van Podcasts → Avond en slapen: de keuze en de lijst
    await pg.evaluate(() => show('podsetavond')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => $('#ps-slp-wijze').value === 'vragen' && $('#ps-slp-plek').value === 'wakker'), 'standaard: vragen, vanaf waar je nog wakker was');
    ok(/vraagt Podcasts/.test(await pg.textContent('#ps-slp-uitleg')), 'uitleg bij vragen');
    await pg.selectOption('#ps-slp-wijze', 'vanzelf'); await pg.selectOption('#ps-slp-plek', 'begin');
    ok(await pg.evaluate(() => Android._slp.wijze === 'vanzelf' && Android._slp.plek === 'begin'), 'keuze bewaard');
    ok(/vanzelf weer klaar, vanaf het begin/.test(await pg.textContent('#ps-slp-uitleg')), 'uitleg past zich aan: ' + await pg.textContent('#ps-slp-uitleg'));
    await pg.evaluate((r) => { Android._slp.lijst.push(r); Android._pc.prog[r.key] = { p: 0, d: r.d, done: true }; }, regel(4, 'Vierde', 0, 'open'));
    await pg.selectOption('#ps-slp-wijze', 'uit'); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#modal-ok'), 'uit met een open regel: eerst een vraag');
    await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._slp.lijst[3].st === 'gehoord' && Android._pc.prog.e0000000000000004.done === true), 'uit: wat nog open stond telt als gehoord');
    await pg.evaluate(() => { Android._slp.lijst.pop(); });
    ok(await pg.evaluate(() => $('#ps-slp-plek').disabled), 'uit: de plek doet er niet toe');
    await pg.selectOption('#ps-slp-wijze', 'vragen'); await pg.selectOption('#ps-slp-plek', 'wakker');
    const rijen = await pg.$$eval('#ps-slp-lijst .pcslp-r', x => x.length);
    ok(rijen === 3, 'lijst met alle drie: ' + rijen);
    ok((await pg.textContent('#ps-slp-h')) === 'De afgelopen twee weken', 'de lijst heeft een kop');
    // Lang doorspelen 's nachts: de instelling en de reden in de lijst
    ok(await pg.evaluate(() => !$('#ps-lang').hidden && $('#ps-lang-aan').getAttribute('aria-checked') === 'true' && $('#ps-lang-drempel').value === '120' && $('#ps-lang-van').value === '22:00' && $('#ps-lang-tot').value === '08:00'), 'lang doorspelen: standaard aan, 2 uur, 22:00–08:00');
    ok(/2 uur achter elkaar/.test(await pg.textContent('#ps-lang-u')), 'uitleg met de drempel: ' + await pg.textContent('#ps-lang-u'));
    await pg.selectOption('#ps-lang-drempel', '180'); await pg.fill('#ps-lang-van', '23:30'); await pg.dispatchEvent('#ps-lang-van', 'change'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => Android._slp.lang.drempel === 180 && Android._slp.lang.van === 23 * 60 + 30 && Android._slp.lang.tot === 480), 'drempel en tijden bewaard');
    await pg.click('#ps-lang-aan'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => Android._slp.lang.aan === false && $('#ps-lang-meer').hidden), 'uit: de rest verdwijnt');
    await pg.click('#ps-lang-aan'); await pg.waitForTimeout(50);
    await pg.evaluate(() => { Android._slp.lijst[0].soort = 'lang'; psSlpRender(); });
    ok(/'s nachts lang doorgespeeld/.test(await pg.textContent('#ps-slp-lijst')), 'de lijst zegt waarom (lang doorgespeeld)');
    await pg.evaluate(() => { delete Android._slp.lijst[0].soort; psSlpRender(); });
    // In de lijst: de tweede (gehoord) toch als niet beluisterd
    await pg.click('#ps-slp-lijst button[data-key="e0000000000000002"]'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._pc.prog.e0000000000000002.done === false && Android._slp.lijst[1].st === 'terug'), 'vanuit de lijst: niet beluisterd');
    ok(await pg.evaluate(() => $('#ps-slp-lijst button[data-key="e0000000000000002"]').textContent === 'Toch gehoord'), 'knop wordt Toch gehoord');
    const kleinste = await pg.$$eval('#ps-slp-lijst button.mini', x => Math.min(...x.map(e => e.getBoundingClientRect().height)));
    ok(kleinste >= 44, 'knoppen in de lijst minstens 44 px hoog: ' + kleinste);

    // Via de schuifjes van Podcasts: naar de lijst
    await pg.evaluate(() => show('podcasts')); await pg.waitForTimeout(200);
    await pg.click('#pc-set-btn'); await pg.waitForTimeout(200);
    await pg.click('#ps-r-avond'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podsetavond'), 'opent Instellingen van Podcasts → Avond en slapen');
    await pg.evaluate(() => { goBack(); goBack(); }); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'podcasts'), 'terug: weer op Podcasts');

    // In het venster Slaaptimer: dezelfde keuze
    await pg.evaluate(() => { Android._slp.wijze = 'vragen'; sleepOpen('pod'); }); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#sl-slp'), 'slaaptimer: keuze staat in het venster');
    ok(await pg.inputValue('#sl-slp') === 'vragen', 'slaaptimer: huidige stand');
    await pg.selectOption('#sl-slp', 'vanzelf');
    ok(await pg.evaluate(() => Android._slp.wijze === 'vanzelf' && Android._slp.plek === 'wakker'), 'slaaptimer: keuze bewaard, plek blijft');
    ok(/vanzelf weer niet beluisterd/.test(await pg.textContent('#sl-slp-uitleg')), 'slaaptimer: uitleg past zich aan');
    await pg.selectOption('#sl-slp', 'vragen');
    await pg.evaluate(() => sleepClose()); await pg.waitForTimeout(100);
    // Beluisterd kiezen terwijl er nog iets open staat: eerst vragen
    await pg.evaluate((r) => { Android._slp.lijst.push(r); Android._pc.prog[r.key] = { p: 0, d: r.d, done: true }; sleepOpen('pod'); }, regel(5, 'Vijfde', 0, 'open'));
    await pg.waitForTimeout(150);
    await pg.selectOption('#sl-slp', 'uit'); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#modal-ok') && /nog één aflevering open/.test(await pg.textContent('#modal')), 'uit met open regels: eerst een vraag');
    ok(await pg.evaluate(() => Android._slp.wijze === 'vragen' && $('#sl-slp').value === 'vragen'), 'nog niets veranderd zolang de vraag open staat');
    await pg.click('#modal-cancel'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._slp.wijze === 'vragen' && Android._slp.lijst.find(r => r.key === 'e0000000000000005').st === 'open'), 'Annuleren: niets veranderd');
    await pg.selectOption('#sl-slp', 'uit'); await pg.waitForTimeout(150);
    await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._slp.wijze === 'uit' && Android._slp.lijst.find(r => r.key === 'e0000000000000005').st === 'gehoord' && $('#sl-slp').value === 'uit'), 'bevestigd: uit, open regel telt als gehoord');
    await pg.evaluate(() => { Android._slp.lijst.pop(); Android.podSlaapZet('vragen', 'wakker'); sleepClose(); }); await pg.waitForTimeout(100);
    // Tijdens casten: geen keuze (op een Chromecast wordt niets bijgehouden)
    await pg.evaluate(() => { window.__plCastOud = typeof plCast === 'object' ? plCast : undefined; plCast = { active: true }; sleepOpen('pod'); }); await pg.waitForTimeout(100);
    ok(!await pg.isVisible('#sl-slp'), 'slaaptimer tijdens casten: geen keuze');
    await pg.evaluate(() => { plCast = window.__plCastOud; sleepClose(); }); await pg.waitForTimeout(100);
    await pg.evaluate(() => sleepOpen('radio')); await pg.waitForTimeout(100);
    ok(!await pg.isVisible('#sl-slp'), 'slaaptimer bij de radio: geen keuze');
    await pg.evaluate(() => sleepClose()); await pg.waitForTimeout(100);

    // Engels
    await pg.evaluate(() => { rgSave({ lang: 'en' }); Android._slp.lijst.forEach(r => { r.st = 'open'; }); show('podcasts'); pcSetTab('listen'); pcRenderListen(); }); await pg.waitForTimeout(300);
    ok(/Maybe missed/.test(await pg.textContent('#pc-slaap h2')), 'Engels: kop');
    ok(/These 3 episodes ended while you may have been asleep/.test(await pg.textContent('#pc-slaap .hint')), 'Engels: ' + await pg.textContent('#pc-slaap .hint'));
    ok(/Eerste <b>vet<\/b>/.test(await pg.textContent('#pc-slaap')), 'Engels: titel blijft zoals hij is');
    await pg.evaluate(() => rgSave({ lang: 'nl' }));
    await pg.evaluate(() => { Android._slp.lijst = []; });
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
