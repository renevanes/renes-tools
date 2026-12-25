// Speler indelen (wens van Rene, 22-12-2026): de podcastspeler zelf indelen door in de speler te slepen of te tikken.
// Knoppen naar links, rechts, een andere rij of eruit; onderdelen omhoog, omlaag of weg; voorbeelden; Ongedaan maken.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const URL = 'file://' + require('path').join(__dirname, 'ui', 'index.html');
  const zelfde = (a, c) => JSON.stringify(a) === JSON.stringify(c);
  const STD = { ctl: ['back', 'prev', 'pp', 'next', 'fwd'], opts: ['out', 'speed', 'herhaal', 'stop', 'sleep'], extra: [] };
  for (const [scheme, w, h] of [['light', 390, 844], ['dark', 360, 640]]) {
    const wie = scheme + ' ' + w + '×' + h + ': ';
    const ctx = await b.newContext({ viewport: { width: w, height: h }, colorScheme: scheme }), pg = await ctx.newPage();
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(URL); await pg.waitForTimeout(300);
    const rijen = () => pg.evaluate(() => piCfg().rijen);
    const rij = sel => pg.$$eval(sel + ' > button', x => x.filter(e => e.checkVisibility()).map(e => [Math.round(e.getBoundingClientRect().left), e.id]).sort((p, q) => p[0] - q[0]).map(e => e[1]));
    const mid = sel => pg.$eval(sel, e => { const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; });
    const sleep = async (van, naar) => { const a = await mid(van); await pg.mouse.move(...a); await pg.mouse.down(); await pg.mouse.move((a[0] + naar[0]) / 2, (a[1] + naar[1]) / 2, { steps: 4 }); await pg.mouse.move(...naar, { steps: 4 }); await pg.mouse.up(); await pg.waitForTimeout(450); };
    const doe = async d => { await pg.click('[data-pi="' + d + '"]'); await pg.waitForTimeout(60); };

    // Zuiver: van alles een geldige indeling maken
    const raar = await pg.evaluate(() => [null, 5, 'x', [], { rijen: 3 }, { rijen: { ctl: ['weg', 'pp', 'pp', 'constructor', '__proto__', null, 'golive'], opts: ['pp', 'stop'] }, blok: ['x', 'volume'], weg: ['ctl', 'hoes', 'y'], kies: { maat: 'reus', tekst: 'uit' } }, { rijen: { ctl: ['back', 'prev', 'next', 'fwd', 'stop'], opts: [], extra: [] } }].map(piSchoon));
    ok(raar.slice(0, 5).every(c => zelfde(c.rijen, STD)), wie + 'onzin wordt de standaardindeling');
    ok(zelfde(raar[5].rijen, { ctl: ['pp'], opts: ['stop'], extra: [] }) && raar[5].blok[0] === 'volume' && raar[5].blok.length === 7 && zelfde(raar[5].weg, ['hoes']) && raar[5].kies.maat === 'gewoon' && raar[5].kies.tekst === 'uit', wie + 'onbekende namen vallen weg, rijen zelf kunnen niet verborgen');
    ok(raar[6].rijen.ctl.includes('pp') && raar[6].rijen.ctl.length === 5, wie + '▶ komt er altijd in, ook in een volle rij');

    ok(zelfde(await pg.evaluate(() => [{ rijen: [] }, { rijen: {} }].map(o => piSchoon(o).rijen.ctl.length)), [5, 5]), wie + 'half beschadigd: de standaardrijen');
    // Openen vanuit Instellingen van Podcasts, zonder dat er iets speelt
    await pg.evaluate(() => show('podset')); await pg.click('#ps-r-indeling'); await pg.waitForTimeout(500);
    ok(await pg.isVisible('#pi-paneel') && /Voorbeeld van een aflevering/.test(await pg.textContent('#pl-title')), wie + 'opent met een voorbeeld als er niets speelt');
    for (const r of ['.pl-ctl', '#pl-opts', '#pl-extra']) { const [, y] = await mid(r), p = await pg.$eval('#pi-paneel', e => e.getBoundingClientRect().top); ok(y < p, wie + r + ' staat boven het paneel'); }
    const klein = await pg.$$eval('#pi-top button, #pi-paneel button', x => x.map(e => { const r = e.getBoundingClientRect(); return [e.dataset.pi, r.width, r.height]; }).filter(r => r[1] < 44 || r[2] < 44));
    ok(!klein.length, wie + 'tikvlakken minstens 44 px ' + JSON.stringify(klein));

    // Slepen: 30 s vooruit helemaal naar links, terug naar een andere rij, en eruit
    const [xb, yb] = await mid('#pl-back');
    await sleep('#pl-fwd', [xb - 22, yb]);
    ok(zelfde((await rijen()).ctl, ['fwd', 'back', 'prev', 'pp', 'next']) && zelfde(await rij('.pl-ctl'), ['pl-fwd', 'pl-back', 'pl-prev', 'pl-pp', 'pl-next']), wie + 'slepen naar links: ' + (await rijen()).ctl);
    await sleep('#pl-back', await mid('#pl-extra'));
    ok(zelfde((await rijen()).extra, ['back']) && !(await rijen()).ctl.includes('back'), wie + 'slepen naar de extra rij');
    const paneel = [w / 2, h - 40];
    await sleep('#pl-stop', paneel);
    ok(!(await rijen()).opts.includes('stop') && await pg.isVisible('[data-pi="erbij:stop"]'), wie + 'naar het paneel slepen haalt de knop weg');
    await sleep('#pl-pp', paneel);
    ok((await rijen()).ctl.includes('pp'), wie + '▶ kan niet weg');
    ok(await pg.$eval('#pi-inhoud', e => e.scrollHeight <= e.clientHeight + 1), wie + 'de losse knoppen passen in het paneel (opzij schuiven)');
    await pg.$eval('[data-piknop="deel"]', e => e.scrollIntoView({ inline: 'center' }));
    await sleep('[data-piknop="deel"]', await mid('#pl-extra'));
    ok((await rijen()).extra.includes('deel'), wie + 'een nieuwe knop de speler in slepen');
    // Een volle rij: wisselen
    await pg.evaluate(() => piBewaar({})); await sleep('#pl-stop', await mid('#pl-prev'));
    ok((await rijen()).ctl[1] === 'stop' && (await rijen()).opts[3] === 'prev', wie + 'volle rij: de knoppen wisselen van plek');

    // Zonder slepen: aantikken en de knoppen onderin; de speler doet intussen niets
    await pg.evaluate(() => { piBewaar({}); window._teller = 0; ['podToggle', 'podSeek', 'podSkip', 'podStop', 'podPlay'].forEach(n => { const o = Android[n]; if (o) Android[n] = (...a) => { window._teller++; return o.apply(Android, a); }; }); });
    await pg.click('#pl-fwd'); await pg.waitForTimeout(60);
    ok(/30 seconden vooruit/.test(await pg.textContent('.pi-selkop')) && await pg.isDisabled('[data-pi="rechts"]'), wie + 'aantikken kiest de knop');
    await doe('links'); ok((await rijen()).ctl[3] === 'fwd', wie + 'Links');
    ok(await pg.evaluate(() => document.activeElement.dataset.pi === 'links'), wie + 'de focus blijft op Links');
    ok(/hoofdrij, plek 4 van 5/i.test(await pg.textContent('#pi-stand')), wie + 'schermlezer: ' + await pg.textContent('#pi-stand'));
    await doe('neer'); ok((await rijen()).opts.includes('fwd'), wie + 'Rij omlaag');
    await doe('neer'); ok((await rijen()).extra.includes('fwd'), wie + 'nog een rij omlaag');
    await doe('weg'); ok(!JSON.stringify(await rijen()).includes('fwd'), wie + 'Weghalen');
    await doe('terug'); ok((await rijen()).extra.includes('fwd'), wie + 'Ongedaan maken');
    await pg.click('#pl-pp'); await pg.click('#pl-back'); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => window._teller) === 0, wie + 'tijdens het indelen doen de knoppen hun eigen werk niet');
    await pg.evaluate(() => goBack()); ok(await pg.isVisible('#pi-paneel') && !(await pg.$('.pi-selkop')), wie + 'terug: eerst niets meer gekozen');

    // Onderdelen: verbergen, terugzetten, omhoog; uiterlijk
    await doe('tab:blok'); await pg.click('#pl-cover'); await doe('blokweg');
    ok(!(await pg.isVisible('#pl-cover')) && zelfde(await pg.evaluate(() => piCfg().weg), ['hoes']), wie + 'de hoes verbergen');
    await doe('toon:hoes'); ok(await pg.isVisible('#pl-cover'), wie + 'en weer tonen');
    await doe('lager'); ok(await pg.evaluate(() => piCfg().blok.slice(0, 2).join() === 'titel,hoes' && document.querySelector('.pl-meta').compareDocumentPosition(document.querySelector('#pl-cover')) === 4), wie + 'de hoes onder de titel');
    await doe('niets'); await doe('keus:maat'); await doe('keus:tekst');
    ok(await pg.$eval('#pl-pp', e => e.getBoundingClientRect().width) === 88 && !(await pg.isVisible('#pl-speed .pl-optl')), wie + 'grote hoofdknoppen, zonder tekst');
    // Terugzetten en dan Ongedaan maken: het paneel hoort niet meer bij het verborgen onderdeel
    await doe('tab:blok'); await doe('kies:hoes'); await doe('blokweg'); await doe('toon:hoes'); await doe('terug');
    ok(!(await pg.$('.pi-selkop')) && await pg.isVisible('[data-pi="toon:hoes"]'), wie + 'Ongedaan maken na terugzetten: niets meer gekozen');
    // Toetsenbord: de tabbladen met de pijltjes
    await pg.focus('#pi-t-blok'); await pg.keyboard.press('ArrowRight');
    ok(await pg.evaluate(() => piTab === 'vb' && document.activeElement.id === 'pi-t-vb'), wie + 'pijl rechts: het volgende tabblad');
    await pg.keyboard.press('Home'); ok(await pg.evaluate(() => piTab) === 'knop', wie + 'Home: het eerste tabblad');
    // Voorbeelden, en alles blijft bewaard
    for (const v of ['eenvoudig', 'duim', 'alles', 'std']) {
      await doe('tab:vb'); await doe('vb:' + v);
      ok(await pg.getAttribute('[data-pi="vb:' + v + '"]', 'aria-pressed') === 'true' && await pg.evaluate(() => { const s = document.querySelector('#pl-scroll'); return s.scrollWidth <= s.clientWidth; }), wie + 'voorbeeld ' + v + ' past in de breedte');
    }
    ok(await pg.evaluate(() => store.get('spelerIndeling', null)) === null, wie + 'Standaard = niets bewaard');
    await doe('vb:duim'); await doe('klaar'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => current === 'podset' && !plIsOpen) && /^Eigen indeling · 8 knoppen$/.test((await pg.textContent('#ps-sum-indeling')).trim()), wie + 'Klaar: terug op Instellingen met de stand');
    await pg.reload(); await pg.waitForTimeout(300);
    ok(zelfde((await rijen()).ctl, ['back', 'fwd', 'pp']), wie + 'blijft na opnieuw openen van de app');

    // De echte speler: de eigen indeling werkt, ook de nieuwe knoppen
    await pg.evaluate(() => { piBewaar({ rijen: { ctl: ['back', 'pp', 'fwd'], opts: ['begin', 'lees', 'zweef', 'avond', 'bellen'], extra: ['deel', 'speed'] } }); Android._pc.subs = []; show('podcasts'); }); await pg.waitForTimeout(200);
    await pg.click('#pc-list .srow:nth-child(1) .sbtn'); await pg.waitForTimeout(300);
    await pg.click('#pd-eps .pcep:nth-child(2) .pcepb'); await pg.waitForTimeout(300);
    ok(await pg.isVisible('#pl-begin') && !(await pg.isVisible('#pl-stop')) && !(await pg.isVisible('#pi-paneel')), wie + 'klaargezet: de eigen indeling');
    await pg.click('#pl-pp'); await pg.waitForTimeout(700);
    ok(await pg.evaluate(() => plModel().playing), wie + '▶ speelt');
    await pg.click('#pl-fwd'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => plModel().pos) > 20000, wie + '30 s vooruit werkt');
    await pg.click('#pl-begin'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => plModel().pos) < 5000, wie + 'Vanaf het begin');
    const av = await pg.getAttribute('#pl-avond', 'aria-pressed'); await pg.click('#pl-avond'); await pg.waitForTimeout(200);
    ok(await pg.getAttribute('#pl-avond', 'aria-pressed') !== av, wie + 'Avondmodus wisselt');
    await pg.click('#pl-bellen'); await pg.waitForTimeout(200);
    ok(await pg.isVisible('#sheet .sheet-box') && /Doorspelen bij bellen/.test(await pg.textContent('#sheet-title')), wie + 'Bij bellen opent de losse schakelaars');
    await pg.click('#sheet button:has-text("Als het belt")'); await pg.waitForTimeout(150); await pg.evaluate(() => closeSheet());
    ok(await pg.evaluate(() => { plRender(); return Android._bel.over && $('#pl-bellen').classList.contains('on'); }), wie + 'de knop laat zien dat het aan staat');
    // Vanuit het menu van de speler; Klaar laat de speler open
    await pg.click('#player [onclick="plMenu()"]'); await pg.waitForTimeout(200);
    await pg.click('#sheet button:has-text("Speler indelen")'); await pg.waitForTimeout(300);
    ok(await pg.isVisible('#pi-paneel') && !/Voorbeeld/.test(await pg.textContent('#pl-title')), wie + 'uit het menu ⋯, met wat er speelt');
    await doe('klaar'); ok(await pg.evaluate(() => plIsOpen && !piAan) && !(await pg.isVisible('#pi-paneel')), wie + 'Klaar: de speler blijft open');

    // Zwevende speler: schakelt, en het menu blijft dicht
    await pg.evaluate(() => { Android._float.allowed = true; piZweefStand = null; });
    const zw = await pg.evaluate(() => JSON.parse(Android.floatState()).on); await pg.click('#pl-zweef'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => JSON.parse(Android.floatState()).on) !== zw && !(await pg.isVisible('#sheet .sheet-box')), wie + 'Zwevend wisselt zonder het menu te openen');
    // Volume uit de speler gehaald: de volumeknop geeft een melding
    const melding = () => pg.evaluate(() => { const o = window.toast; let n = ''; window.toast = x => { n = x; }; onFijnVolume(5, 10, false); window.toast = o; return n; });
    ok(await melding() === '', wie + 'volumeschuif in beeld: geen melding');
    await pg.evaluate(() => piBewaar(Object.assign(piCfg(), { weg: ['volume'] })));
    ok(/50/.test(await melding()), wie + 'zonder volumeschuif: een melding met het volume');

    // De radio houdt zijn vaste indeling
    // In één evaluate: de speler tekent zich elke seconde opnieuw (plRender met de podcast), en dat kon tussen piPas en
    // het nakijken vallen (wankel op 22-12-2026, 3×).
    const radio = await pg.evaluate(() => { piPas({ src: 'radio' }); return { ctl: [...document.querySelectorAll('.pl-ctl > button')].map(e => e.id), live: !!document.querySelector('#pl-opts #pl-golive'), extra: document.querySelector('#pl-extra').children.length }; });
    ok(zelfde(radio.ctl, ['pl-back', 'pl-prev', 'pl-pp', 'pl-next', 'pl-fwd']) && radio.live && !radio.extra, wie + 'radio: de vaste indeling ' + JSON.stringify(radio));
    await pg.evaluate(() => plRender());
    ok(zelfde(await pg.$$eval('.pl-ctl > button', x => x.map(e => e.id)), ['pl-back', 'pl-pp', 'pl-fwd']), wie + 'daarna weer de eigen indeling');
    await ctx.close();
  }
  // Met de vinger (klein scherm): vegen scrollt en verplaatst niets; vasthouden en slepen verplaatst
  {
    const ctx = await b.newContext({ viewport: { width: 360, height: 640 }, hasTouch: true, isMobile: true }), pg = await ctx.newPage();
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(URL); await pg.waitForTimeout(300);
    const cdp = await ctx.newCDPSession(pg), raak = (type, x, y) => cdp.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x, y }] });
    const veeg = async (x0, y0, x1, y1, houd) => { await raak('touchStart', x0, y0); if (houd) await pg.waitForTimeout(houd); for (let i = 1; i <= 8; i++) { await raak('touchMove', x0 + (x1 - x0) * i / 8, y0 + (y1 - y0) * i / 8); await pg.waitForTimeout(16); } await raak('touchEnd'); await pg.waitForTimeout(450); };
    await pg.evaluate(() => { piOpen(); piDoe('tab:blok'); }); await pg.waitForTimeout(400);
    await veeg(180, 340, 180, 140);
    ok(await pg.evaluate(() => document.querySelector('#pl-scroll').scrollTop) > 60 && await pg.evaluate(() => piIsStd(piCfg())), 'vinger: vegen scrollt en verplaatst niets');
    await raak('touchStart', 180, 340); for (let i = 1; i <= 25; i++) { await raak('touchMove', 180, 340 - i * 4); await pg.waitForTimeout(25); } await raak('touchEnd'); await pg.waitForTimeout(450);
    ok(await pg.evaluate(() => piIsStd(piCfg())), 'vinger: ook langzaam vegen verplaatst niets');
    await pg.evaluate(() => { document.querySelector('#pl-scroll').scrollTop = 0; });
    const [, yh] = await pg.$eval('#pl-cover', e => { const r = e.getBoundingClientRect(); return [0, r.y + r.height / 2]; }), yt = await pg.$eval('.pl-meta', e => e.getBoundingClientRect().bottom - 6);
    await veeg(180, yh, 180, yt, 600);
    ok(await pg.evaluate(() => piCfg().blok[0]) === 'titel', 'vinger: vasthouden en slepen verplaatst de hoes onder de titel');
    // De losse knoppen onderin: opzij is schuiven, omhoog is oppakken
    await pg.evaluate(() => { piBewaar({}); piDoe('tab:knop'); });
    const c = await pg.$eval('[data-piknop="avond"]', e => { const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; });
    await veeg(c[0] + 60, c[1], c[0] - 60, c[1]);
    ok(await pg.$eval('.pi-lade', e => e.scrollLeft) > 30 && await pg.evaluate(() => piIsStd(piCfg())), 'vinger: de losse knoppen opzij schuiven');
    await pg.$eval('.pi-lade', e => { e.scrollLeft = 0; }); await pg.waitForTimeout(100);
    const x = await pg.$eval('#pl-extra', e => { const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; });
    await veeg(c[0], c[1], x[0], x[1]);
    ok((await pg.evaluate(() => piCfg().rijen.extra)).includes('avond'), 'vinger: een losse knop omhoog de speler in slepen');
    // Liggend: het paneel naast de speler, alle drie de rijen in beeld, en ernaartoe slepen haalt weg
    await pg.setViewportSize({ width: 800, height: 360 }); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => { const p = document.querySelector('#pi-paneel').getBoundingClientRect(); return ['.pl-ctl', '#pl-opts', '#pl-extra'].every(q => { const r = document.querySelector(q).getBoundingClientRect(); return r.right <= p.left && r.top >= 0 && r.bottom <= innerHeight; }); }), 'liggend: het paneel staat naast de speler');
    const st = await pg.$eval('#pl-stop', e => { const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; });
    await veeg(st[0], st[1], 700, 300);
    ok(!(await pg.evaluate(() => piCfg().rijen.opts)).includes('stop'), 'liggend: naar het paneel slepen haalt de knop weg');
    await pg.setViewportSize({ width: 360, height: 640 });
    // Een oudere app zonder deze functies biedt de knoppen niet aan
    await pg.evaluate(() => { piBewaar({}); delete Android.avondmodus; delete Android.bellenStaat; piTeken(); });
    ok(await pg.evaluate(() => !document.querySelector('[data-piknop="avond"], [data-piknop="bellen"]') && !!document.querySelector('[data-piknop="deel"]')), 'oudere app: geen knoppen die niet werken');
    await ctx.close();
  }
  await b.close();
  console.log('errors', JSON.stringify(errs)); process.exit(errs.length ? 1 : 0);
})();
