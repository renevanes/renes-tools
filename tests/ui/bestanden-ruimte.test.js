// Ruimte vrijmaken in Bestanden (keuze van Rene, 23-12-2026): één keer zoeken geeft de grootste, dubbele en oude bestanden en
// wat Tools zelf gebruikt; kiezen, bevestigen, naar de prullenbak (veel tegelijk als één regel) of voorgoed weg, en van dubbele
// bestanden blijft er altijd één staan.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    // Een opslag met dubbele en oude bestanden
    await pg.evaluate(() => {
      const nu = Date.now(), dag = 864e5, f = (s, d, h) => ({ d: false, s, t: nu - d * dag, h: h || '' }), m = kids => ({ d: true, t: nu, kids });
      const beelden = {}; for (let i = 0; i < 50; i++) beelden['IMG-' + String(i).padStart(3, '0') + '.jpg'] = f(200000 + i, 400);
      Android._bs.fs = { '0': m({
        Download: m({ 'film.mp4': f(900 * 1048576, 5), 'Verslag.pdf': f(4 * 1048576, 100, 'a'), '<img src=x onerror=alert(1)>.zip': f(7e6, 200), 'klein.txt': f(500, 3, 'k') }),
        Documents: m({ 'Verslag (definitief).pdf': f(4 * 1048576, 90, 'a'), 'Kopie verslag.pdf': f(4 * 1048576, 10, 'a'), 'klein2.txt': f(500, 3, 'k') }),
        Android: m({ data: m({ 'geheim.bin': f(5e9, 1) }), media: m({ 'com.whatsapp': m({ WhatsApp: m({ Media: m({ 'WhatsApp Images': m(beelden) }) }) }) }) }) }),
        '1': m({ Muziek: m({ 'nummer.flac': f(30 * 1048576, 700) }) }) };
    });
    const calls = k => pg.evaluate(k => Android._bs.calls.filter(c => c[0] === k), k);
    const rijen = sel => pg.evaluate(s => [...document.querySelectorAll(s + ' .bs-rij')].map(x => x.querySelector('.bs-tx').innerText.replace(/\n/g, '|')), sel);
    const knop = async label => { await pg.evaluate(l => { const k = [...document.querySelectorAll('#sheet-acts button')].find(x => x.textContent === l); if (!k) throw new Error('geen knop ' + l); k.click(); }, label); await pg.waitForTimeout(80); };
    const ja = async () => { await pg.click('#modal-ok'); await pg.waitForTimeout(150); };
    const tik = (sel, i) => pg.evaluate(([s, i]) => document.querySelectorAll(s + ' .bs-rij .bs-hoofd')[i].click(), [sel, i]);

    // Vanaf Bestanden, eerst de uitleg en één knop
    await pg.evaluate(() => show('bestanden')); await pg.waitForTimeout(120);
    await pg.click('#bs-ruimterij'); await pg.waitForTimeout(120);
    ok(await pg.isVisible('#bsr-start') && !(await pg.isVisible('#bsr-uit')) && !(await pg.isVisible('#bsr-onder')), 'eerst uitleg en de knop om te zoeken');

    // Zoeken: voortgang op het scherm zelf, met Stoppen
    await pg.evaluate(() => { Android._bs.traag = 3000; });
    await pg.click('#bsr-start'); await pg.waitForFunction(() => /bekeken/.test($('#bsr-wacht').textContent));
    ok(await pg.isVisible('#bsr-stop') && await pg.evaluate(() => $('#vg').hidden), 'voortgang op het scherm, niet ook in de balk onderin');
    await pg.waitForFunction(() => /vergelijken/.test($('#bsr-wacht').textContent)); ok(true, 'dan vergelijken, met hoeveel');
    await pg.waitForSelector('#bsr-uit:not([hidden])'); await pg.evaluate(() => { Android._bs.traag = 20; });
    ok(JSON.stringify((await calls('ruimte'))[0][1]) === '{"minKb":1000,"verborgen":false}', 'standaard: dubbel vanaf 1 MB, zonder verborgen bestanden');

    // Groot
    let l = await rijen('#bsr-groot');
    ok(l.length === 15 && /^film\.mp4\|900 MB · Download$/.test(l[0]) && /nummer\.flac/.test(l[1]), 'Groot: de grootste eerst, met grootte en map (' + l[0] + ')');
    ok(!(await pg.evaluate(() => /geheim\.bin/.test($('#s-bestandenruimte').textContent) || !!document.querySelector('#bsr-groot img'))), 'niet uit Android/data; een naam blijft tekst');
    ok(/57 bestanden|5\d bestanden/.test(await pg.textContent('#bsr-stand')), 'wat er bekeken is');
    await tik('#bsr-groot', 0); await tik('#bsr-groot', 1);
    ok(/2 bestanden weg: 930 MB/.test(await pg.textContent('#bsr-gekozen')) && await pg.evaluate(() => document.querySelector('#bsr-groot .bs-hoofd').getAttribute('aria-pressed') === 'true'), 'kiezen: aantal en ruimte onderin');
    await pg.evaluate(() => goBack());
    ok(!(await pg.isVisible('#bsr-onder')) && await pg.evaluate(() => current === 'bestandenruimte'), 'terug haalt eerst de keuze weg');
    await tik('#bsr-groot', 0); await pg.click('#bsr-weg');
    ok(/900 MB/.test(await pg.textContent('#modal')) && /prullenbak/.test(await pg.textContent('#modal')) && !(await calls('ruimteweg')).length, 'eerst een vraag met de grootte');
    await ja();
    ok(!/film/.test((await rijen('#bsr-groot')).join()) && await pg.evaluate(() => !Android._bs.fs['0'].kids.Download.kids['film.mp4']), 'weg uit de lijst en uit de map');
    ok(await pg.isVisible('#bsr-prul') && /900 MB/.test(await pg.textContent('#bsr-prul-t')), 'de prullenbak neemt nog ruimte in');
    await pg.click('#bsr-prul button'); await ja();
    ok(!(await pg.isVisible('#bsr-prul')) && await pg.evaluate(() => Android._bs.bak.length === 0), 'leegmaken vanaf dit scherm');

    // Dubbel: van elke groep blijft er één
    await pg.click('#bsr-tab-dubbel'); await pg.waitForTimeout(60);
    l = await rijen('#bsr-dubbel');
    ok(l.length === 1 && /3× 4 MB · blijft: Documents/.test(l[0]) && /definitief/.test(l[0]), 'Dubbel: dezelfde inhoud, en niet die in Downloads blijft (' + l[0] + ')');
    await pg.click('#bsr-dubbel .bs-menu'); await pg.waitForTimeout(80);
    await knop('Interne opslag/Documents/Kopie verslag.pdf');
    ok(/^Kopie verslag/.test((await rijen('#bsr-dubbel'))[0]), 'zelf kiezen welk bestand blijft');
    await pg.click('#bsr-dubbel-alle');
    ok(/2 bestanden weg: 8 MB/.test(await pg.textContent('#bsr-gekozen')), 'alles kiezen telt wat er weggaat, niet wat blijft');
    await pg.click('#bsr-weg'); ok(/blijft één bestand staan/.test(await pg.textContent('#modal')), 'de vraag zegt dat er één blijft'); await ja();
    ok(await pg.evaluate(() => { const k = Android._bs.fs['0'].kids; return !!k.Documents.kids['Kopie verslag.pdf'] && !k.Documents.kids['Verslag (definitief).pdf'] && !k.Download.kids['Verslag.pdf']; }), 'precies het gekozen bestand staat er nog');
    ok(/Geen dubbele bestanden/.test(await pg.textContent('#bsr-dubbel')) && !(await pg.isVisible('#bsr-dubbel-alle')), 'daarna geen dubbele meer');

    // Oud: per map, met de leeftijd
    await pg.click('#bsr-tab-oud'); await pg.waitForTimeout(60);
    const mappen = () => pg.evaluate(() => [...document.querySelectorAll('#bsr-oud .strow')].map(x => x.innerText.replace(/\n/g, '|')));
    let g = await mappen();
    ok(g.length === 2 && /WhatsApp Images\|50 bestanden/.test(g[0]) && /Download\|één bestand/.test(g[1]), 'Oud: per map, standaard ouder dan 6 maanden (' + g.join(' / ') + ')');
    await pg.selectOption('#bsr-maanden', '12');
    ok((await mappen()).length === 1 && await pg.evaluate(() => bsCfg().ruimteMaanden === 12), 'ouder dan een jaar, en dat blijft bewaard');
    await pg.click('#bsr-oud .strow'); await pg.waitForTimeout(60);
    ok((await rijen('#bsr-oudl')).length === 15 && await pg.isVisible('#bsr-oud-pag') && !(await pg.isVisible('#bsr-maanden')), 'een map: de bestanden in pagina\'s');
    await pg.evaluate(() => goBack()); ok(await pg.isVisible('#bsr-maanden'), 'terug = alle mappen');
    await pg.click('#bsr-oud .strow'); await pg.click('#bsr-oud-alle'); await pg.click('#bsr-weg'); await ja();
    ok(await pg.evaluate(() => Android._bs.bak.filter(x => x.samen === 50).length === 1), '50 tegelijk = één regel in de prullenbak');
    ok(await pg.isVisible('#bsr-maanden') && /Geen oude bestanden/.test(await pg.textContent('#bsr-oud')), 'de map is leeg: terug bij de mappen');

    // Leegmaken noemt hoeveel bestanden en hoeveel ruimte, ook van de ene regel met 50
    await pg.click('#bsr-prul button');
    ok(await pg.evaluate(() => /^5[0-9] items \([\d,]+ MB\) zijn daarna voorgoed weg/.test($('#modal').textContent.replace(/^.*leegmaken\?/s, '').trim())), 'leegmaken telt elk bestand (' + (await pg.textContent('#modal')).slice(0, 80) + ')');
    await pg.evaluate(() => closeModal(null));

    // De prullenbak: alles samen terug
    await pg.evaluate(() => show('bestandenprul')); await pg.waitForTimeout(120);
    ok(await pg.evaluate(() => /Ruimte vrijmaken: 50 bestanden/.test($('#bsp-lijst').textContent)), 'de prullenbak zegt wat het was');
    await pg.evaluate(() => [...document.querySelectorAll('#bsp-lijst .bs-hoofd')].find(x => /50 bestanden/.test(x.textContent)).click()); await pg.waitForTimeout(80);
    await knop('Terugzetten'); await pg.waitForTimeout(250);
    ok((await calls('teruglos')).length === 1, 'veel tegelijk terug: niet op de draad van de interface');
    ok(await pg.evaluate(() => Object.keys(Android._bs.fs['0'].kids.Android.kids.media.kids['com.whatsapp'].kids.WhatsApp.kids.Media.kids['WhatsApp Images'].kids).length === 50), 'en alles kan in één keer terug');

    // Tools zelf
    await pg.evaluate(() => show('bestandenruimte')); await pg.click('#bsr-tab-tools'); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => { const k = [...document.querySelectorAll('#bsr-tools .strow')]; return k.length === 5 && /Modellen/.test(k[0].textContent) && !k[0].disabled && k.find(x => /Tijdelijke/.test(x.textContent)).disabled; }), 'Tools: per onderdeel, met een weg naar de tool');
    await pg.click('#bsr-tools .strow'); await pg.waitForTimeout(120);
    ok(await pg.evaluate(() => current === 'models'), 'een tik gaat naar de tool'); await pg.evaluate(() => goBack()); await pg.waitForTimeout(120);
    ok(await pg.evaluate(() => current === 'bestandenruimte'), 'en terug naar Ruimte vrijmaken');

    // Naar de map en openen
    await pg.evaluate(() => uiTab('#bsr-tabs', 'groot')); await pg.click('#bsr-groot .bs-menu'); await pg.waitForTimeout(80); await knop('Naar de map'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => current === 'bestanden' && bs.plek === '1' && bs.pad === 'Muziek'), 'naar de map van het bestand');

    // Intussen veranderd: overslaan en zeggen
    await pg.evaluate(() => show('bestandenruimte')); await pg.waitForTimeout(80);
    await pg.evaluate(() => { Android._bs.fs['1'].kids.Muziek.kids['nummer.flac'].t = Date.now(); });
    await tik('#bsr-groot', 0); await pg.click('#bsr-weg'); await ja();
    ok(await pg.evaluate(() => !!Android._bs.fs['1'].kids.Muziek.kids['nummer.flac'] && /overgeslagen/.test(document.querySelector('#toast').textContent)), 'een veranderd bestand gaat niet weg');

    // Instellingen: prullenbak uit = voorgoed, wat blijft en vanaf welke grootte
    await pg.evaluate(() => { Android.bestandenInst('{"prullenbak":false,"dagen":30}'); show('bestandenset'); }); await pg.waitForTimeout(80);
    await pg.evaluate(() => uiOpenTo($('#bss-houd'))); await pg.selectOption('#bss-min', '100'); await pg.selectOption('#bss-houd', 'nieuw');
    await pg.evaluate(() => show('bestandenruimte')); await pg.click('#bsr-uit .icon-btn'); await pg.waitForTimeout(200);
    ok((await calls('ruimte')).pop()[1].minKb === 100, 'de gekozen grootte geldt bij de volgende keer zoeken');
    await tik('#bsr-groot', 0); await pg.click('#bsr-weg');
    ok(/voorgoed/.test(await pg.textContent('#modal')), 'prullenbak uit: de vraag zegt voorgoed');
    await pg.evaluate(() => closeModal(null));

    // Stoppen en een nieuwe ronde vergeet de keuze
    await pg.evaluate(() => { Android._bs.traag = 400; bsrZoek(); }); await pg.waitForTimeout(60); await pg.click('#bsr-stop'); await pg.waitForTimeout(500);
    ok(/niet compleet/.test(await pg.textContent('#bsr-stand')) && !(await pg.isVisible('#bsr-onder')), 'gestopt: dat staat erbij');
    ok(await pg.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'past in de breedte');

    // Een oudere app: geen rij
    await pg.evaluate(() => { const f = Android.bestandenRuimte; Android.bestandenRuimte = undefined; bs.pad = null; show('bestanden'); bsRender(); window._f = f; });
    ok(!(await pg.isVisible('#bs-ruimterij')), 'zonder deze functie in de app geen rij');
    await pg.close();
  }
  await b.close();
  console.log('errors', JSON.stringify(errs)); if (errs.length) process.exit(1);
})();
