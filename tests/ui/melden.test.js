const { chromium } = require('playwright');
/* Probleem melden: lang drukken op de titel van een scherm opent het, met dat scherm (en de factuur die open is) ingevuld;
   eerst zie je precies wat er weggaat, Versturen stuurt precies dat en toont een code; zonder bestemming alleen kopiëren;
   in Facturen is de leverancier terug te vinden met zijn kenmerk. */
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const errs = [];
    const ok = (c, m) => { if (!c) errs.push('✗ ' + m); };
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme, hasTouch: true });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);

    // Van Instellingen → Foutrapport: de rij opent het scherm
    await pg.evaluate(() => { show('settings'); show('setcrash'); }); await pg.waitForTimeout(150);
    await pg.click('#fc-lijst .strow >> nth=0'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'melden'), 'Foutrapport en statistieken → Probleem melden opent het scherm');
    ok(await pg.isVisible('#pm-invul') && !(await pg.isVisible('#pm-voorbeeld')), 'eerst invullen');
    ok(!(await pg.isVisible('#pm-geg-rij')), 'Instellingen geeft geen gegevens van een tool mee');
    ok(!(await pg.isVisible('#pm-eerder')), 'nog geen eerdere meldingen');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'setcrash'), 'terug gaat naar waar je was');

    // Een factuur in het dossier: lang drukken op de titel
    const sha = await pg.evaluate(() => { const f = Android._fa; f.dos = f.dos || {}; f.dos.m1 = { sha: 'm1', naam: 'KPN 1.pdf', leverancier: 'kpn-zakelijk', leverancierNaam: 'KPN Zakelijk', opgehaald: Date.now(), grootte: 1, bron: { soort: 'website' }, plekken: { app: { pad: '/x' } }, verzonden: {}, meta: { bron: '' } }; return 'm1'; });
    ok(!!sha, 'de testbrug heeft een factuur');
    await pg.evaluate(s => { show('home'); faNaar('facdos'); fdLaad(); fsToon(s); }, sha); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'facstuk') && await pg.isVisible('#fs-melden'), 'een factuur heeft de knop Probleem melden');
    const h = await pg.$('#s-facstuk .hdr h1'), box = await h.boundingBox();
    await pg.mouse.move(box.x + 10, box.y + box.height / 2); await pg.mouse.down(); await pg.waitForTimeout(750); await pg.mouse.up(); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => current === 'melden'), 'lang drukken op de titel opent Probleem melden');
    ok(await pg.evaluate(() => $('#pm-over').value === 'facstuk'), 'het scherm van de factuur is gekozen');
    ok(await pg.isVisible('#pm-item') && /Over deze factuur/.test(await pg.textContent('#pm-item')), 'gaat over deze factuur');
    ok(await pg.isVisible('#pm-geg-rij') && await pg.isChecked('#pm-geg'), 'Facturen geeft gegevens mee (aan)');
    const keuzes = await pg.$$eval('#pm-over option', o => o.map(x => x.value));
    ok(keuzes[0] === 'facstuk' && keuzes.includes('facdos') && !keuzes.includes('melden'), 'recente schermen om uit te kiezen ' + JSON.stringify(keuzes));

    // De vaste knop rechtsboven op elk scherm opent het ook
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'facstuk') && await pg.isVisible('#s-facstuk .nav-meld'), 'elke kop heeft de knop Probleem melden');
    ok(await pg.evaluate(() => [...document.querySelectorAll('section.screen > .hdr')].every(h => h.closest('#s-melden') ? !h.querySelector('.nav-meld') : !!h.querySelector('.nav-meld'))), 'op alle schermen behalve Probleem melden zelf');
    await pg.click('#s-facstuk .nav-meld'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'melden' && $('#pm-over').value === 'facstuk' && pm.item && pm.item.id === 'm1'), 'de knop opent het met de factuur ingevuld');
    // Zonder omschrijving niet verder
    await pg.click('#pm-maak'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#pm-invul') && !(await pg.isVisible('#pm-voorbeeld')), 'zonder omschrijving blijft het bij invullen');
    await pg.fill('#pm-tekst', 'Facturen van <b>A</b> staan bij B');
    await pg.click('#pm-maak'); await pg.waitForTimeout(250);
    ok(await pg.isVisible('#pm-voorbeeld') && !(await pg.isVisible('#pm-invul')), 'daarna eerst bekijken wat er weggaat');
    const inn = await pg.evaluate(() => Android._melding.laatst);
    ok(inn.tool === 'facturen' && inn.scherm === 'facstuk' && inn.gegevens && inn.logboek && inn.item && inn.item.soort === 'factuur' && inn.item.id === sha, 'Java krijgt tool, scherm, item en keuzes ' + JSON.stringify(inn));
    ok(inn.spoor.slice(-2).join() === 'facdos,facstuk' && !inn.spoor.includes('melden'), 'de weg ernaartoe, zonder het meldscherm zelf ' + inn.spoor);
    const uit = await pg.textContent('#pm-uit');
    ok(uit.includes('Facturen van <b>A</b>') && await pg.$eval('#pm-uit', e => !e.querySelector('b')), 'de tekst staat er als tekst, niet als HTML');
    ok(await pg.isDisabled('#pm-stuur') && /Nog geen bestemming/.test(await pg.textContent('#pm-waar')), 'zonder bestemming: versturen kan niet, kopiëren wel');
    await pg.click('#pm-voorbeeld button:has-text("Kopiëren")');
    ok(await pg.evaluate(() => Android._melding.gekopieerd.startsWith('Melding M-')), 'kopiëren neemt precies de getoonde melding');

    // Met bestemming: versturen
    await pg.evaluate(() => { Android._stat.repo = 'rene/stat'; Android._stat.token = true; pmRender(); });
    ok(!(await pg.isDisabled('#pm-stuur')) && /rene\/stat/.test(await pg.textContent('#pm-waar')), 'met bestemming: versturen kan, en zegt waarheen');
    const getoond = await pg.textContent('#pm-uit');
    await pg.click('#pm-stuur'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(t => Android._melding.verstuurd === t, getoond), 'precies de getoonde tekst is verstuurd');
    ok(await pg.isVisible('#pm-klaar') && /^M-/.test(await pg.textContent('#pm-code')), 'daarna de code om in de chat te zetten');
    ok(await pg.isVisible('#pm-eerder') && (await pg.textContent('#pm-lijst')).includes(await pg.textContent('#pm-code')), 'de melding staat bij Eerdere meldingen');
    ok(/issue klaar \(#1\)/.test(await pg.textContent('#pm-issue')), 'er is een issue gemaakt: ' + await pg.textContent('#pm-issue'));
    // De stand die Claude zet, komt terug in de lijst
    await pg.evaluate(() => { Android._melding.standen = { 1: { stand: 'klaar', versie: '1.350', nr: 1 } }; pmStandHaal(); });
    await pg.waitForTimeout(120);
    ok((await pg.textContent('#pm-lijst')).includes('Klaar in versie 1.350'), 'de stand uit het issue staat bij de melding');
    ok(await pg.isVisible('#pm-lijst button:has-text("Issue bekijken")'), 'het issue is te openen');
    await pg.evaluate(() => { Android._melding.standen = { 1: { stand: 'vraag', nr: 1 } }; pmStandHaal(); }); await pg.waitForTimeout(120);
    ok((await pg.textContent('#pm-lijst')).includes('Claude heeft een vraag'), 'een vraag van Claude is te zien');
    await pg.evaluate(() => { Android._melding.standFout = 'De sleutel mag geen issues maken in deze repository'; pmStandHaal(); }); await pg.waitForTimeout(120);
    ok(await pg.isVisible('#pm-stand-fout'), 'lukt de stand niet, dan staat dat er');
    await pg.evaluate(() => { Android._melding.standFout = ''; });
    await pg.click('#pm-klaar button:has-text("Nog iets melden")'); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#pm-invul') && (await pg.inputValue('#pm-tekst')) === '', 'nog een melding: weer leeg invullen');

    // Ook een idee, verbetering of uitbreiding: de vraag past zich aan, het logboek gaat dan standaard niet mee
    ok(await pg.inputValue('#pm-soort') === 'probleem' && await pg.textContent('#pm-tekst-kop') === 'Wat gaat er mis?', 'standaard een probleem');
    await pg.selectOption('#pm-soort', 'uitbreiding'); await pg.waitForTimeout(80);
    ok(await pg.textContent('#pm-tekst-kop') === 'Wat moet erbij?' && !(await pg.isChecked('#pm-log')), 'uitbreiding: eigen vraag, zonder foutlogboek');
    await pg.fill('#pm-tekst', 'Ook facturen uit een andere mailbox');
    await pg.click('#pm-maak'); await pg.waitForTimeout(250);
    const in2 = await pg.evaluate(() => Android._melding.laatst);
    ok(in2.soort === 'uitbreiding' && !in2.logboek, 'Java krijgt de soort ' + JSON.stringify(in2.soort));
    await pg.click('#pm-voorbeeld button:has-text("Aanpassen")'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { pmNieuw(); });
    ok(await pg.inputValue('#pm-soort') === 'probleem' && await pg.isChecked('#pm-log'), 'een nieuwe melding begint weer als probleem');

    // Een ander scherm kiezen: dan niet meer over de factuur; Facturen op slot = geen gegevens
    await pg.selectOption('#pm-over', 'home'); await pg.waitForTimeout(80);
    ok(!(await pg.isVisible('#pm-item')) && !(await pg.isVisible('#pm-geg-rij')), 'ander scherm: geen item en geen gegevens van Facturen');
    await pg.selectOption('#pm-over', 'facdos'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { window.__tsv = window.tsVerborgen; window.tsVerborgen = t => t === 'facturen'; pmRender(); });
    ok(!(await pg.isVisible('#pm-geg-rij')), 'Facturen op slot: geen gegevens van Facturen');
    await pg.evaluate(() => { window.tsVerborgen = window.__tsv; });

    // Een leverancier is terug te vinden met zijn kenmerk
    const lev = await pg.evaluate(() => { faLaad && faLaad(); const l = faSt.leveranciers.find(x => x.soort !== 'mail'); return l && { id: l.id, k: Android.meldingKenmerk('leverancier', l.id) }; });
    if (lev) ok(await pg.evaluate(l => faUitPast(faSt.leveranciers.find(x => x.id === l.id), l.k.toLowerCase()) && !faUitPast(faSt.leveranciers.find(x => x.id === l.id), 'l000000'), lev), 'zoeken op het kenmerk uit een melding vindt de leverancier');

    // Een app die de soort nog niet kent: geen keuze
    await pg.evaluate(() => { window.__ms = Android.meldingStand; Android.meldingStand = undefined; pmOpen(); }); await pg.waitForTimeout(120);
    ok(!(await pg.isVisible('#pm-soort')) && await pg.evaluate(() => pm.soort === 'probleem'), 'oudere app: geen keuze voor de soort');
    await pg.evaluate(() => { Android.meldingStand = window.__ms; });
    // Een oude app zonder de brugfunctie: de knop verdwijnt
    await pg.evaluate(s => { Android.meldingMaak = undefined; show('home'); faNaar('facdos'); fdLaad(); fsToon(s); }, sha); await pg.waitForTimeout(150);
    ok(!(await pg.isVisible('#fs-melden')), 'oude app: geen knop Probleem melden');
    await pg.evaluate(() => { document.querySelectorAll('.nav-meld').forEach(b => b.remove()); pmKnoppen(); });
    ok(!(await pg.isVisible('#s-facstuk .nav-meld')), 'oude app: geen knop in de kop');
    console.log(scheme, 'errors', errs);
    await pg.close();
  }
  await b.close();
})();
