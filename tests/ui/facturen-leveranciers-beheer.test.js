// Facturen: leveranciers beheren (wens van Rene, 09-12-2026). Te beoordelen (nieuw uit de mail, met Klopt), verwijderen
// en blokkeren (domein voorgesteld, adres of naam), Genegeerde afzenders (terugzetten, zelf toevoegen), "Geen factuur"
// bij een factuur, en zelf een leverancier uit de mail of alleen handmatig toevoegen.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const errs = []; pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    const ok = (c, wat) => { if (!c) errs.push('mislukt: ' + wat); };
    // Leveranciers heeft subtabs (Alle, Te beoordelen, Genegeerd, Bronnen): eerst naar de subtab waar het element staat
    const sub = async s => { await pg.evaluate(x => uiTab('#fa-lt', x, true), s); await pg.waitForTimeout(60); };
    const klik = async sel => { const e = await pg.$(sel); if (e) await e.evaluate(el => { const p = el.closest('[id^="fa-lp-"]'); if (p) uiTab('#fa-lt', p.id.slice(6), true); }); await pg.waitForTimeout(40); await pg.click(sel); };
    const tekst = sel => pg.textContent(sel);
    const fa = () => pg.evaluate(() => Android._fa);
    const lev = async id => (await fa()).lev.find(l => l.id === id);
    const sheet = () => pg.$$eval('#sheet button', l => l.map(x => x.textContent));
    await pg.evaluate(() => { const f = Android._fa; f.drive = { gekoppeld: true, gebruiker: 'rene@gmail.com', rechtGmail: true, rechtDrive: false };
      f.lev.push({ id: 'gmail', naam: 'Facturen in Gmail', soort: 'mail', sjabloon: 'gmail', schema: 'dag', tijd: '07:00', map: true, mail: { bron: 'gmail', woorden: 'factuur', afzenders: '', negeer: '', extra: '', max: 50 } }); });
    await pg.click('#tile-facturen'); await pg.waitForTimeout(200);
    await pg.evaluate(() => faNu('gmail', false)); await pg.waitForTimeout(1000);
    await pg.evaluate(() => faTab('lev', true)); await pg.waitForTimeout(100);
    // Te beoordelen: apart, met Klopt en verwijderen in de rij
    ok((await pg.$$('#fa-beoor .srow')).length === 3 && !(await tekst('#fa-lijst')).includes('Eneco'), 'drie te beoordelen');
    ok((await tekst('#fa-beoor-blok')).includes('pas naar je boekhouder'), 'zegt dat ze nog niet naar de boekhouder gaan');
    await klik('#fa-beoor .srow:has-text("Eneco") button.mini'); await pg.waitForTimeout(150);
    ok(!(await lev('eneco')).nieuw && (await pg.$$('#fa-beoor .srow')).length === 2 && (await tekst('#fa-lijst')).includes('Eneco'), 'Klopt in de rij: in de gewone lijst');
    // Verwijderen en blokkeren: het domein voorgesteld, ook een los adres
    await klik('#fa-beoor .srow:has-text("KPN") .icon-btn'); await pg.waitForTimeout(150);
    let k = await sheet();
    ok(k[0] === 'Alles van kpn.com' && k.includes('Alleen noreply@kpn.com') && k.some(x => x.startsWith('Zelf een adres')), 'keuzes: domein eerst, dan het adres: ' + k.join(' | '));
    await pg.click('#sheet button:has-text("Alles van kpn.com")'); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#modal.on') && (await tekst('#modal')).includes('Genegeerde afzenders') && (await tekst('#modal')).includes('Eén factuur'), 'vraagt eerst, zegt waar terugzetten kan');
    await pg.click('#modal button:has-text("Verwijderen")'); await pg.waitForTimeout(150);
    const kpn = await lev('kpn');
    ok(kpn.overslaan && kpn.negeer && JSON.stringify(kpn.herken) === '{"afzenders":["kpn.com"]}' && !Object.values((await fa()).dos).some(s => s.leverancier === 'kpn'), 'KPN: een regel op het domein, facturen weg');
    ok(!(await tekst('#fa-lp-alle') + await tekst('#fa-lp-beoor')).includes('KPN') && (await tekst('#fa-lneg')).includes('kpn.com'), 'KPN staat niet meer in de lijst');
    await pg.evaluate(() => { show('home'); show('facturen'); }); await pg.waitForTimeout(150);
    ok(await pg.getAttribute('#fa-tab-ov', 'aria-selected') === 'true', 'van buiten Facturen: weer het overzicht');
    await pg.evaluate(() => faNaarLev('neg')); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#fa-lneg .srow:has-text("kpn.com")'), 'subtab Genegeerd toont de regel');
    await pg.evaluate(() => faTab('lev', true)); await pg.evaluate(() => { show('home'); show('facturen'); faTab('lev', true); }); await pg.waitForTimeout(100);
    ok(await pg.getAttribute('#fa-lt-alle', 'aria-selected') === 'true', 'van buiten Facturen: subtab Alle');
    // Bij een platform: de naam, niet het adres van het platform
    await klik('#fa-beoor .srow:has-text("Bakkerij") .icon-btn'); await pg.waitForTimeout(150);
    k = await sheet();
    ok(k.some(x => x.includes('bakkerij jansen')) && !k.some(x => x.includes('moneybird')), 'platform: blokkeren op de naam: ' + k.join(' | '));
    await pg.evaluate(() => closeSheet()); await pg.waitForTimeout(100);
    // Menu: Bewerken en Verwijderen en blokkeren; Niet herkend alleen overslaan
    await klik('#fa-lijst .sbtn:has-text("Eneco")'); await pg.waitForTimeout(150);
    k = await sheet();
    ok(k.some(x => x.startsWith('Bewerken')) && k.includes('Verwijderen en blokkeren…') && !k.includes('Overslaan…'), 'menu: ' + k.join(' | '));
    await pg.evaluate(() => closeSheet()); await pg.waitForTimeout(100);
    // Genegeerde afzenders: KPN staat er, zelf een domein toevoegen, terugzetten
    await pg.evaluate(() => faNaar('facset')); await pg.waitForTimeout(150);
    ok((await tekst('#fa-sum-neg')) === '1 afzender', 'instellingen: 1 genegeerde afzender');
    await pg.click('#fa-set-lijst .strow:has-text("Genegeerde afzenders")'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current) === 'facneg' && (await tekst('#fa-neg')).includes('Domein: kpn.com'), 'scherm Genegeerd met de regel');
    await pg.click('#s-facneg button.big'); await pg.waitForTimeout(100);
    await pg.fill('#modal-input', 'Nieuwsbrief.Winkel.nl'); await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    const nb = (await fa()).lev.find(l => l.negeer && (l.herken.afzenders || [])[0] === 'nieuwsbrief.winkel.nl');
    ok(nb && nb.overslaan && (await pg.$$('#fa-neg .srow')).length === 2, 'zelf een domein negeren');
    await pg.click('#fa-neg .srow:has-text("kpn.com") button.mini'); await pg.waitForTimeout(150);
    ok(!(await lev('kpn')) && (await pg.$$('#fa-neg .srow')).length === 1, 'terugzetten: de regel is weg (de volgende mail is weer te beoordelen)');
    // Geen factuur: alleen dit adres, de factuur gaat weg
    await pg.evaluate(() => { show('facturen'); faTab('lev', true); }); await pg.waitForTimeout(100);
    const sha = Object.values((await fa()).dos).find(s => s.leverancier === 'eneco').sha;
    await pg.evaluate(sha => { show('facdos'); fsToon(sha); }, sha); await pg.waitForTimeout(150);
    await pg.evaluate(() => fsWeg()); await pg.waitForTimeout(100);
    await pg.click('#sheet button:has-text("Geen factuur")'); await pg.waitForTimeout(150);
    await pg.click('#sheet button:has-text("Alleen factuur@eneco.nl")'); await pg.waitForTimeout(150);
    const d = await fa();
    ok(!d.dos[sha] && d.lev.some(l => l.negeer && (l.herken.afzenders || [])[0] === 'factuur@eneco.nl') && d.lev.some(l => l.id === 'eneco' && !l.overslaan), 'geen factuur: weg, adres genegeerd, Eneco zelf blijft');
    // Zelf toevoegen: uit de mail (met herkenning) en alleen handmatig
    await pg.evaluate(() => { show('facturen'); faTab('lev', true); }); await pg.waitForTimeout(100);
    await pg.click('#fa-nieuw'); await pg.waitForTimeout(150);
    await pg.click('#sheet button:has-text("Leverancier uit je mail")'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current) === 'faclev' && await pg.isVisible('#fl-h-afz') && (await tekst('#fl-tip')).includes('Laat Herkennen leeg'), 'opent Herkennen met uitleg');
    await pg.fill('#fl-naam', 'Kapper Kees'); await pg.fill('#fl-h-afz', 'kapperkees.nl'); await pg.click('#fl-save'); await pg.waitForTimeout(200);
    const kk = await lev('kapper-kees');
    ok(kk && kk.zelf && kk.soort === 'uitmail' && kk.herken.afzenders[0] === 'kapperkees.nl' && kk.bronnen[0] === 'gmail' && !kk.nieuw, 'bewaard als zelf toegevoegd, uit Gmail');
    ok((await tekst('#fa-lijst')).includes('Kapper Kees') && (await tekst('#fa-lijst')).includes('herkend aan kapperkees.nl') && (await tekst('#fa-lijst')).includes('Zelf toegevoegd, uit Gmail') && !(await tekst('#fa-beoor-blok')).includes('Kapper Kees'), 'staat bij Leveranciers, als zelf toegevoegd');
    await pg.click('#fa-nieuw'); await pg.waitForTimeout(150);
    await pg.click('#sheet button:has-text("Alleen handmatig")'); await pg.waitForTimeout(200);
    await pg.fill('#fl-naam', 'Loodgieter'); await pg.click('#fl-save'); await pg.waitForTimeout(200);
    ok((await lev('loodgieter')).zelf && (await tekst('#fa-lijst')).includes('alleen handmatig'), 'alleen handmatig');
    await pg.evaluate(() => fdToevoegen()); await pg.waitForTimeout(150);
    ok((await sheet()).includes('Loodgieter'), 'kan als leverancier bij een zelf toegevoegde factuur');
    await pg.evaluate(() => closeSheet()); await pg.waitForTimeout(100);
    await klik('#fa-lijst .sbtn:has-text("Loodgieter")'); await pg.waitForTimeout(150);
    k = await sheet();
    ok(k.includes('Verwijderen…') && !k.includes('Verwijderen en blokkeren…') && !k.includes('Klopt'), 'zelf toegevoegd: gewoon verwijderen: ' + k.join(' | '));
    await pg.click('#sheet button:has-text("Verwijderen…")'); await pg.waitForTimeout(100); await pg.click('#modal button:has-text("Verwijderen")'); await pg.waitForTimeout(150);
    ok(!(await lev('loodgieter')), 'verwijderd');
    // Tekst van buiten: een naam met HTML blijft tekst
    await pg.evaluate(() => { Android._fa.lev.push({ id: 'x', naam: '<img src=x onerror="window.__xss=1">', soort: 'uitmail', nieuw: true, bronnen: ['gmail'], herken: {} },
      { id: 'y', naam: '<b onmouseover=1>Y</b>', soort: 'uitmail', overslaan: true, negeer: true, bronnen: ['gmail'], herken: { afzenders: ['"><img src=x onerror="window.__xss=1">'] } });
      faLaad(); faRender(); faNaar('facneg'); }); await pg.waitForTimeout(150);
    ok(!(await pg.evaluate(() => window.__xss)) && !(await pg.$('#fa-beoor img, #fa-neg img, #fa-neg b b')), 'namen en regels als tekst');
    console.log('errors', errs);
  }
  await b.close();
})();
