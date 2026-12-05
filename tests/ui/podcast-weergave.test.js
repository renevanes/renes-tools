// Weergave van Luisteren (wens van Rene, 05-12-2026: de nieuwe afleveringen voorop, en zoveel mogelijk zelf in te stellen):
// Instellingen van Podcasts → Weergave. Volgorde en aan/uit van de blokken; Nieuwe afleveringen en Verder luisteren met
// dezelfde keuzes (één regel of een lijst met 3 tot 30 en Meer tonen), Mijn podcasts als rij of raster en de volgorde
// daarvan, het tabblad waarop Podcasts opent, Standaardweergave.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const URL = 'file://' + require('path').join(__dirname, 'ui', 'index.html');
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(URL); await pg.waitForTimeout(300);
    const s = scheme + ': ';
    const txt = async sel => ((await pg.textContent(sel)) || '').replace(/\s+/g, ' ').trim();
    const blokken = () => pg.evaluate(() => [...document.querySelectorAll('#pc-blokken > [data-blok]')].filter(e => e.style.display !== 'none').map(e => e.dataset.blok).join(','));
    const ververs = () => pg.evaluate(() => [...document.querySelectorAll('#pc-new-fla #pc-refresh, #pc-new-rfla #pc-refresh, #pc-subs-fla #pc-refresh')].map(e => e.parentNode.id).join(','));
    await pg.evaluate(() => {
      const A = Android._pc;
      A.top = Array.from({ length: 9 }, (_, i) => ({ id: 'p' + i, feed: 'https://feeds.example.org/f' + i, title: ['Zebra', 'appel', 'Mango', 'banaan', 'Kiwi', 'Citroen', 'peer', 'Druif', 'Ananas'][i], author: 'Maker', image: '', genre: 'Nieuws' }));
      A.subs = A.top.map((p, i) => Object.assign({ fresh: i === 5 ? 2 : 0, newest: Date.now() - (i === 3 ? 0 : (i + 1) * 864e5) }, p));
      A.recent = [0, 1, 2, 3, 4].map(i => ({ ep: { key: 'k' + i, title: 'Aflevering ' + i, url: 'https://x/a.mp3', dur: 1800 }, pod: A.top[i], t: Date.now() - i }));
      pcTabUser = false; show('podcasts');
    });
    await pg.waitForTimeout(300);
    ok((await blokken()) === 'nieuw,verder,mijn' && (await ververs()) === 'pc-new-fla', s + 'standaard: Nieuwe afleveringen, Verder luisteren (regel), Mijn podcasts; ↻ bij Nieuwe afleveringen');

    // Het overzicht van Instellingen van Podcasts: de rij Weergave met de stand
    await pg.click('#pc-set-btn'); await pg.waitForTimeout(200);
    ok((await txt('#ps-sum-weergave')) === 'Nieuwe afleveringen bovenaan · Verder luisteren als één regel', s + 'stand op het overzicht: ' + await txt('#ps-sum-weergave'));
    await pg.click('#ps-r-weergave'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podsetweergave') && (await txt('#s-podsetweergave .hdr h1')) === 'Weergave', s + 'Weergave opent een eigen scherm');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#pw-volg .herow')].map(r => r.dataset.id).join(',')) === 'nieuw,verder,mijn', s + 'de drie blokken in de volgorde van Luisteren');
    const keuzes = sel => pg.$$eval(sel + ' option', o => o.map(x => x.value + '=' + x.textContent.trim()).join('|'));
    ok((await keuzes('#pw-nieuw')) === (await keuzes('#pw-verder')) && (await pg.$$eval('#pw-nieuw option', o => o.map(x => x.value).join())) === 'regel,3,5,10,20,30', s + 'Nieuwe afleveringen en Verder luisteren: dezelfde keuzes');
    ok((await pg.inputValue('#pw-nieuw')) === '10' && (await pg.inputValue('#pw-verder')) === 'regel', s + 'standaard: 10 nieuwe afleveringen, Verder luisteren als regel');
    const klein = await pg.$$eval('#pw-volg .mv', x => Math.min(...x.map(e => Math.min(e.getBoundingClientRect().width, e.getBoundingClientRect().height))));
    ok(klein >= 40, s + 'knoppen omhoog en omlaag groot genoeg: ' + klein); // de schakelaar heeft een groter tikvlak (.tg::before)

    // Volgorde: Mijn podcasts twee keer omhoog; de focus blijft op de knop (of de andere als die niet meer kan)
    await pg.click('#pw-volg .mv[data-id="mijn"][data-dir="-1"]'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => document.activeElement.matches('#pw-volg .mv[data-id="mijn"][data-dir="-1"]')), s + 'focus blijft op omhoog');
    await pg.click('#pw-volg .mv[data-id="mijn"][data-dir="-1"]'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => document.activeElement.matches('#pw-volg .mv[data-id="mijn"][data-dir="1"]')), s + 'bovenaan: de focus naar omlaag');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#pw-volg .herow')].map(r => r.dataset.id).join(',')) === 'mijn,nieuw,verder', s + 'Mijn podcasts bovenaan');
    // Verder luisteren als lijst met 5, Mijn podcasts als raster op naam, 5 nieuwe afleveringen
    await pg.selectOption('#pw-verder', '5'); await pg.selectOption('#pw-mijn', 'raster'); await pg.selectOption('#pw-mijn-volg', 'naam'); await pg.selectOption('#pw-nieuw', '5');
    await pg.waitForTimeout(80);
    ok(JSON.stringify(await pg.evaluate(() => store.get('podWeergave'))) === JSON.stringify({ volg: ['mijn', 'nieuw', 'verder'], uit: [], nieuw: 'lijst', nieuwN: 5, verder: 'lijst', verderN: 5, mijn: 'raster', mijnVolg: 'naam', start: 'listen' }), s + 'bewaard in store podWeergave');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok((await txt('#ps-sum-weergave')) === 'Mijn podcasts bovenaan', s + 'stand na wijzigen: ' + await txt('#ps-sum-weergave'));
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podcasts'), s + 'terug op Podcasts');
    ok((await blokken()) === 'mijn,nieuw,verder' && (await ververs()) === 'pc-subs-fla', s + 'Luisteren volgt: Mijn podcasts bovenaan, met ↻');
    ok(!(await pg.evaluate(() => $('#pc-subs').classList.contains('pcrow'))) && (await pg.$$eval('#pc-subs .pcsub', x => x.length)) === 9 && !(await pg.isVisible('#pc-subs-more')), s + 'raster: alle 9, geen Alle-knop');
    ok((await pg.$$eval('#pc-subs .pcsubw .t', x => x.map(e => e.textContent))).join(',') === 'Ananas,appel,banaan,Citroen,Druif,Kiwi,Mango,peer,Zebra', s + 'op naam (zonder op hoofdletters te letten)');
    ok(!(await pg.isVisible('#pc-cont-rij')) && (await pg.$$eval('#pc-cont .pcep', x => x.length)) === 5 && !(await pg.isVisible('#pc-cont-more')), s + 'Verder luisteren als lijst met 5');
    ok((await pg.$$eval('#pc-new .pcep', x => x.length)) === 5 && await pg.isVisible('#pc-new-more'), s + '5 nieuwe afleveringen, met Meer tonen');
    await pg.click('#pc-new-more'); await pg.waitForTimeout(100);
    ok((await pg.$$eval('#pc-new .pcep', x => x.length)) === 10, s + 'Meer tonen: 5 erbij');
    await pg.evaluate(() => { show('home'); show('podcasts'); }); await pg.waitForTimeout(200);
    ok((await pg.$$eval('#pc-new .pcep', x => x.length)) === 5, s + 'weg uit Podcasts en terug: weer kort');
    // Andere volgorde van Mijn podcasts
    await pg.evaluate(() => pwZet('mijnVolg', 'recent'));
    ok((await pg.textContent('#pc-subs .pcsubw:first-child .t')) === 'banaan', s + 'nieuwste aflevering eerst');
    await pg.evaluate(() => pwZet('mijnVolg', 'nieuw'));
    ok((await pg.textContent('#pc-subs .pcsubw:first-child .t')) === 'Citroen', s + 'met nieuwe afleveringen eerst');
    await pg.evaluate(() => pwZet('mijnVolg', 'gevolgd'));
    ok((await pg.textContent('#pc-subs .pcsubw:first-child .t')) === 'Zebra', s + 'in de volgorde waarin je ze ging volgen');

    // Nieuwe afleveringen als één regel (met ↻ erin) die de hele lijst opent; Verder luisteren met 3 en Meer tonen
    await pg.evaluate(() => { pwMove('mijn', 1); pwMove('mijn', 1); pwToon('nieuw', 'regel'); pwToon('verder', '3'); }); await pg.waitForTimeout(100);
    ok((await blokken()) === 'nieuw,verder,mijn' && (await ververs()) === 'pc-new-rfla', s + 'Nieuwe afleveringen als regel: ↻ in die regel');
    ok(await pg.isVisible('#pc-new-rij') && !(await pg.isVisible('#pc-new')) && !(await pg.isVisible('#pc-new-more')), s + 'als regel: geen lijst en geen Meer tonen');
    const eerste = await pg.evaluate(() => ({ n: pcNew.length, s: pcNew[0].ep.title + ' · ' + pcNew[0].pod.title }));
    ok(eerste.n > 5 && (await txt('#pc-new-rij-t')) === 'Nieuwe afleveringen · ' + eerste.n && (await txt('#pc-new-rij-s')) === eerste.s, s + 'de regel: het aantal en de nieuwste (' + await txt('#pc-new-rij-s') + ')');
    const rb = await pg.$eval('#pc-refresh', e => e.getBoundingClientRect()), rr = await pg.$eval('#pc-new-rij', e => e.getBoundingClientRect());
    ok(rb.width >= 44 && rb.height >= 44 && rb.left >= rr.right - 1 && rb.top >= rr.top - 1 && rb.bottom <= rr.bottom + 1, s + '↻ naast de regel, groot genoeg');
    await pg.click('#pc-new-rij'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podlijst') && (await txt('#pcx-h1')) === 'Nieuwe afleveringen' && (await pg.$$eval('#pcx-new .pcep', x => x.length)) === eerste.n, s + 'de regel opent de hele lijst');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podcasts'), s + 'terug op Luisteren');
    ok(!(await pg.isVisible('#pc-cont-rij')) && (await pg.$$eval('#pc-cont .pcep', x => x.length)) === 3 && await pg.isVisible('#pc-cont-more'), s + 'Verder luisteren: 3, met Meer tonen');
    await pg.click('#pc-cont-more'); await pg.waitForTimeout(100);
    ok((await pg.$$eval('#pc-cont .pcep', x => x.length)) === 5 && !(await pg.isVisible('#pc-cont-more')), s + 'Meer tonen: de rest erbij');
    ok(await pg.evaluate(() => document.activeElement === document.querySelectorAll('#pc-cont .pcepb')[3]), s + 'de focus op de eerste nieuwe rij');
    await pg.evaluate(() => { show('home'); show('podcasts'); }); await pg.waitForTimeout(200);
    ok((await pg.$$eval('#pc-cont .pcep', x => x.length)) === 3, s + 'weg uit Podcasts en terug: Verder luisteren weer kort');
    await pg.evaluate(() => show('podset')); await pg.waitForTimeout(150);
    ok((await txt('#ps-sum-weergave')) === 'Nieuwe afleveringen bovenaan · Nieuwe afleveringen als één regel', s + 'stand: ' + await txt('#ps-sum-weergave'));
    await pg.evaluate(() => { pwToon('verder', 'regel'); });
    ok((await txt('#ps-sum-weergave')) === 'Nieuwe afleveringen bovenaan · Nieuwe afleveringen en Verder luisteren als één regel', s + 'stand met beide als regel');
    await pg.evaluate(() => { pwToon('nieuw', '10'); pwToon('verder', 'x'); show('podcasts'); }); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => pwCfg().verder === 'regel' && pwCfg().nieuw === 'lijst') && (await ververs()) === 'pc-new-fla', s + 'een onbekende keuze verandert niets; ↻ terug bij de lijst');

    // Blokken uit: Nieuwe afleveringen uit → ↻ gaat mee naar Mijn podcasts; wat bij Verder luisteren staat mag dan bij Nieuw
    await pg.evaluate(() => { pwAan('nieuw', false); pwMove('mijn', 1); pwMove('mijn', 1); });
    ok((await blokken()) === 'verder,mijn' && (await ververs()) === 'pc-subs-fla', s + 'Nieuwe afleveringen uit: ↻ bij Mijn podcasts');
    await pg.evaluate(() => { pwAan('nieuw', true); pwAan('verder', false); });
    ok((await blokken()) === 'nieuw,mijn' && (await ververs()) === 'pc-new-fla', s + 'Verder luisteren uit');
    ok(await pg.evaluate(() => pcNew.some(r => /^k\d$/.test(r.ep.key)) || !Android._pc.recent.some(r => Android._pcFeed(r.pod.feed).items.some(e => e.key === r.ep.key))), s + 'zonder Verder luisteren worden die afleveringen niet weggelaten');
    await pg.evaluate(() => { pwAan('nieuw', false); pwAan('mijn', false); });
    ok(await pg.isVisible('#pc-listen-uit') && !(await pg.isVisible('#pc-listen-empty')), s + 'alles uit: een melding met Weergave aanpassen');
    ok((await pg.textContent('#pc-listen-uit-t')) === 'Je zette alle onderdelen van Luisteren uit.', s + 'die zegt dat alles uit staat');
    await pg.click('#pc-listen-uit .big'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'podsetweergave'), s + 'Weergave aanpassen opent Weergave');
    ok((await pg.$$eval('#pw-volg .herow.off', x => x.length)) === 3 && await pg.evaluate(() => ['#pw-nieuw-k', '#pw-verder-k', '#pw-mijn-k'].every(k => $(k).classList.contains('pw-uit'))), s + 'uitgezette blokken grijs, ook hun kaart');
    await pg.click('#pw-volg .tg[data-id="verder"]'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => document.activeElement.matches('#pw-volg .tg[data-id="verder"]') && document.activeElement.getAttribute('aria-checked') === 'true'), s + 'schakelaar aan, de focus blijft erop');

    // Openen op een ander tabblad (alleen zolang je zelf niets koos)
    await pg.selectOption('#pw-start', 'dl'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { pcTabUser = false; show('home'); show('podcasts'); }); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => pcTab === 'dl'), s + 'Podcasts opent op Downloads');
    await pg.click('#pc-tab-listen'); await pg.evaluate(() => { show('home'); show('podcasts'); }); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => pcTab === 'listen'), s + 'zelf een tabblad gekozen: dat blijft');
    await pg.evaluate(() => { const subs = Android._pc.subs, rec = Android._pc.recent; Android._pc.subs = []; Android._pc.recent = []; pcTabUser = false; show('home'); show('podcasts'); Android._pc.subs = subs; Android._pc.recent = rec; });
    await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => pcTab === 'discover'), s + 'nog niets gevolgd: toch Ontdekken');

    // Standaardweergave
    await pg.evaluate(() => show('podsetweergave')); await pg.waitForTimeout(150);
    await pg.screenshot({ path: __dirname + '/shots/podcast-weergave-' + scheme + '.png', fullPage: true });
    await pg.click('#pw-standaard'); await pg.waitForTimeout(150);
    ok(JSON.stringify(await pg.evaluate(() => pwCfg())) === JSON.stringify({ volg: ['nieuw', 'verder', 'mijn'], uit: [], nieuw: 'lijst', nieuwN: 10, verder: 'regel', verderN: 3, mijn: 'rij', mijnVolg: 'nieuw', start: 'listen' }), s + 'Standaardweergave zet alles terug');
    ok((await txt('#toast')).includes('Standaardweergave terug'), s + 'met een melding');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#pw-volg .herow')].map(r => r.dataset.id).join(',')) === 'nieuw,verder,mijn' && (await pg.inputValue('#pw-nieuw')) === '10' && (await pg.inputValue('#pw-verder')) === 'regel', s + 'het scherm volgt');
    // Een kapotte of oude waarde wordt de standaard
    await pg.evaluate(() => store.set('podWeergave', { volg: ['mijn', 'x', 'mijn'], uit: 'nieuw', nieuw: 'raar', nieuwN: 7, verder: 'raar', verderN: 4, mijn: 3, start: 'home' }));
    ok(JSON.stringify(await pg.evaluate(() => pwCfg())) === JSON.stringify({ volg: ['mijn', 'nieuw', 'verder'], uit: [], nieuw: 'lijst', nieuwN: 10, verder: 'regel', verderN: 3, mijn: 'rij', mijnVolg: 'nieuw', start: 'listen' }), s + 'onbekende waarden: de standaard');

    // Het register: de instellingen zijn te vinden en te zetten
    const reg = await pg.evaluate(() => { const r = SET_REG.filter(x => x.id.startsWith('podcast.weergave.')); const v = r.find(x => x.id === 'podcast.weergave.verdertoon'), nw = r.find(x => x.id === 'podcast.weergave.nieuwtoon');
      return { n: r.length, scr: r.every(x => x.scr === 'podsetweergave'), uit: v.set('20') + nw.set('regel'), w: pwCfg(), get: v.get() + ',' + nw.get(), zelfde: JSON.stringify(v.vals) === JSON.stringify(nw.vals), pad: setPath('podsetweergave') }; });
    ok(reg.n === 8 && reg.scr && reg.uit === '' && reg.w.verder === 'lijst' && reg.w.verderN === 20 && reg.w.nieuw === 'regel' && reg.get === '20,regel' && reg.zelfde, s + 'register: 8 instellingen op Weergave, instellen werkt, dezelfde keuzes');
    ok(reg.pad === 'Podcasts → Instellingen van Podcasts → Weergave', s + 'register: de weg erheen ' + reg.pad);

    // Engels
    await pg.evaluate(() => { rgSave({ lang: 'en' }); show('podsetweergave'); }); await pg.waitForTimeout(300);
    ok((await txt('#s-podsetweergave .hdr h1')) === 'Layout' && /Default layout/.test(await txt('#pw-standaard')), s + 'Engels: ' + await txt('#s-podsetweergave .hdr h1'));
    await pg.evaluate(() => rgSave({ lang: 'nl' }));
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
})();
