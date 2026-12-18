// Tegels op het startscherm verslepen (wens van Rene, 07-12-2026): ingedrukt houden en tussen de andere tegels loslaten
// verandert de volgorde (homeTegelZet). Bij de favorieten loslaten = favoriet op die plek; in een groep loslaten = in die
// groep en geen favoriet meer. Bewaard (ook na herladen), met Ongedaan maken; een gewone tik opent nog steeds de tool.
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const browser = await chromium.launch();
  const W = +(process.env.UI_WACHT || 1);
  for (const scheme of ['light', 'dark']) {
    const pg = await browser.newPage({ viewport: { width: 390, height: 5000 }, colorScheme: scheme, hasTouch: true });
    const errors = []; pg.on('pageerror', e => errors.push(e.message));
    const ok = (c, m) => { if (!c) errors.push('mislukt: ' + m); else console.log('✓ ' + m); };
    // Het scherm is zo hoog dat alle tegels tegelijk in beeld staan: niets schuift tussen bron en doel
    const midden = async sel => { const r = await pg.locator(sel).first().boundingBox(); r.right = r.x + r.width; return [r.x + r.width / 2, r.y + r.height / 2, r]; };
    // Ingedrukt houden (muis) en slepen naar (x, y)
    const sleep = async (van, x, y, tussen) => {
      const [x0, y0] = await midden(van);
      await pg.mouse.move(x0, y0); await pg.mouse.down();
      await pg.waitForTimeout(650 * W);
      const n = 8; for (let k = 1; k <= n; k++) { await pg.mouse.move(x0 + (x - x0) * k / n, y0 + (y - y0) * k / n); await pg.waitForTimeout(16); }
      if (tussen) await tussen();
      await pg.mouse.up(); await pg.waitForTimeout(150 * W);
    };
    // De groepen staan als tabbladen: de groep van een tegel openen, en slepen via het tabblad van een andere groep
    const toon = tk => pg.evaluate(tk => { const p = document.getElementById(TOOL_TILE[tk]).closest('.hgroup[hidden]'); if (p) homeTab(+p.id.replace('home-g-', '')); }, tk);
    const groepNaam = tk => pg.evaluate(tk => { const c = homeCfg(); return c.fav.includes(tk) ? '★ Favorieten' : c.groups[heGroupOf(c, tk)].name; }, tk);
    const sleepVia = async (van, naam, doel) => {
      const [x0, y0] = await midden(van);
      await pg.mouse.move(x0, y0); await pg.mouse.down();
      await pg.waitForTimeout(650 * W);
      const [tx, ty] = await midden('#home-gtabs [role=tab][data-g="' + naam + '"]');
      const n = 8; for (let k = 1; k <= n; k++) { await pg.mouse.move(x0 + (tx - x0) * k / n, y0 + (ty - y0) * k / n); await pg.waitForTimeout(16); }
      await pg.waitForTimeout(700 * W);
      const [x, y] = await doel();
      for (let k = 1; k <= n; k++) { await pg.mouse.move(tx + (x - tx) * k / n, ty + (y - ty) * k / n); await pg.waitForTimeout(16); }
      await pg.mouse.up(); await pg.waitForTimeout(150 * W);
    };
    // Rechte volgorde zoals hij op het scherm staat
    const volgorde = () => pg.$$eval('#home-groups .tile', x => x.map(el => TILE_TOOL[el.id])); // alle groepen, ook de verborgen tabbladen
    const cfg = () => pg.evaluate(() => homeCfg());

    await pg.goto('file://' + path.join(__dirname, 'ui', 'index.html'));
    await pg.evaluate(() => { store.set('home', null); store.set('homeGroepenDicht', []); renderHome(); show('home'); });
    await pg.waitForTimeout(150 * W);

    await toon('notes');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#home-groups .hgroup:not([hidden]) .tile')].every(el => el.getBoundingClientRect().bottom < document.getElementById('tabs').getBoundingClientRect().top - 30)), 'alle tegels tegelijk in beeld (boven de balk)');

    // Zuiver: homeTegelZetIn
    ok(await pg.evaluate(() => {
      const c = { fav: ['a', 'b'], hidden: ['x'], groups: [{ name: 'G', tools: ['a', 'p', 'q', 'x'] }, { name: 'H', tools: ['b', 'r'] }] };
      homeTegelZetIn(c, 'q', 'p', false); if (c.groups[0].tools.join() !== 'a,q,p,x') return 'voor';
      homeTegelZetIn(c, 'q', 'r', true); if (c.groups[0].tools.join() !== 'a,p,x' || c.groups[1].tools.join() !== 'b,r,q') return 'andere groep';
      homeTegelZetIn(c, 'r', 'a', false); if (c.fav.join() !== 'r,a,b' || c.groups[1].tools.join() !== 'b,r,q') return 'naar favorieten';
      homeTegelZetIn(c, 'a', 'q', false); if (c.fav.join() !== 'r,b' || c.groups[1].tools.join() !== 'b,r,a,q') return 'uit favorieten';
      homeTegelZetIn(c, 'x', 'p', true); if (c.hidden.length) return 'verborgen';
      return !homeTegelZetIn(c, 'p', 'p', true) && 'ok';
    }) === 'ok', 'homeTegelZetIn: vóór/na, andere groep, favorieten in en uit');

    // In één groep: Notities naar vóór de eerste tegel van zijn groep
    const groepVan = async tk => pg.evaluate(tk => { const c = homeCfg(); return c.groups[heGroupOf(c, tk)].tools.filter(x => !c.hidden.includes(x)); }, tk);
    let g = await groepVan('notes');
    const eerste = g.find(x => x !== 'notes');
    ok(g.indexOf('notes') > 0 || g.length > 1, 'Notities staat in een groep met andere tools');
    let [ex, ey, er] = await midden('#' + await pg.evaluate(tk => TOOL_TILE[tk], eerste));
    // De streep verschijnt tijdens het slepen
    let streep = false;
    await sleep('#tile-notes', er.x + 8, ey, async () => { streep = await pg.evaluate(() => !!document.querySelector('#home-groups .tile.ob-voor') && document.getElementById('tile-notes').classList.contains('ob-leeg')); });
    ok(streep, 'tijdens slepen: een streep bij de plek, de tegel zelf vaag');
    g = await groepVan('notes');
    ok(g.indexOf('notes') === g.indexOf(eerste) - 1, 'Notities staat nu vóór ' + eerste);
    ok(await pg.evaluate(() => !document.querySelector('.tile.ob-voor, .tile.ob-na, .tile.ob-leeg, .ob-geest')), 'na loslaten: geen streep of schaduw meer');
    ok(await pg.evaluate(() => current === 'home' && !document.getElementById('sheet').classList.contains('on')), 'slepen opent de tool en het menu niet');
    ok(await pg.evaluate(() => /verplaatst|moved/.test(document.querySelector('#undo').textContent)), 'melding met Ongedaan maken');

    // Bewaard na herladen
    const na = await volgorde();
    await pg.reload(); await pg.evaluate(() => show('home')); await pg.waitForTimeout(150 * W);
    ok((await volgorde()).join() === na.join(), 'volgorde bewaard na herladen');

    // Naar een andere groep: Radio oppakken, even op het tabblad van de groep van Notities houden (die gaat open) en
    // na de laatste tegel van die groep loslaten
    const laatste = (await groepVan('notes')).filter(x => x !== 'radio').pop();
    await toon('radio');
    await sleepVia('#tile-radio', await groepNaam('notes'), async () => { const [, y, r] = await midden('#' + await pg.evaluate(tk => TOOL_TILE[tk], laatste)); return [r.right - 8, y]; });
    g = await groepVan('notes');
    ok(g.includes('radio') && g.indexOf('radio') === g.indexOf(laatste) + 1, 'Radio naar een andere groep, na ' + laatste);

    // Ongedaan maken (na een halve tel: de tik die bij het loslaten hoort, telt niet)
    await pg.waitForTimeout(500);
    await pg.evaluate(() => { document.getElementById('undo-b').click(); });
    await pg.waitForTimeout(150 * W);
    ok(!(await groepVan('notes')).includes('radio') || laatste === 'radio', 'Ongedaan maken zet Radio terug');

    // Favorieten: naar de favorieten slepen en er weer uit
    await pg.evaluate(() => { const c = homeCfg(); c.fav = ['ai']; c.grouped = true; store.set('home', c); renderHome(); scrollTo(0, 0); });
    await pg.waitForTimeout(100 * W);
    await toon('notes');
    await sleepVia('#tile-notes', '★ Favorieten', async () => { const [, y, r] = await midden('#tile-ai'); return [r.right - 8, y]; });
    ok((await cfg()).fav.join() === 'ai,notes', 'naar de favorieten gesleept: favoriet, na de Assistent');
    await toon('notes');
    await sleepVia('#tile-notes', await groepNaam('radio'), async () => { const [, y, r] = await midden('#tile-radio'); return [r.x + 8, y]; });
    const c2 = await cfg();
    ok(c2.fav.join() === 'ai' && c2.groups[await pg.evaluate(() => heGroupOf(homeCfg(), 'radio'))].tools.includes('notes'), 'uit de favorieten gesleept: weer in een groep');

    // Op de eigen plek of ver van een tegel loslaten: niets verandert
    const voor = (await volgorde()).join();
    await toon('notes');
    [ex, ey] = await midden('#tile-notes');
    await sleep('#tile-notes', ex + 3, ey + 14);
    ok((await volgorde()).join() === voor, 'op de eigen plek losgelaten: niets veranderd');

    // De tegel van de Telefoon-skin (kan niet in de balk) is ook te verplaatsen
    if (await pg.evaluate(() => !!document.getElementById('tile-skin') && !document.getElementById('tile-skin').closest('.play-weg') && homeCfg().groups[heGroupOf(homeCfg(), 'skin')].name === homeCfg().groups[heGroupOf(homeCfg(), 'notes')].name)) {
      [ex, ey, er] = await midden('#tile-notes');
      await sleep('#tile-skin', er.x + 8, ey);
      const v = await volgorde();
      ok(v.indexOf('skin') === v.indexOf('notes') - 1, 'Telefoon-skin vóór Notities gesleept');
    }

    // Een gewone tik opent nog steeds de tool, vasthouden zonder schuiven geeft het menu
    await toon('radio');
    await pg.click('#tile-radio'); await pg.waitForTimeout(150 * W);
    ok(await pg.evaluate(() => current === 'radio'), 'gewone tik opent de tool');
    await pg.evaluate(() => show('home')); await pg.waitForTimeout(100 * W);
    await toon('radio');
    [ex, ey] = await midden('#tile-radio');
    await pg.mouse.move(ex, ey); await pg.mouse.down(); await pg.waitForTimeout(650 * W); await pg.mouse.up(); await pg.waitForTimeout(150 * W);
    ok(await pg.evaluate(() => document.getElementById('sheet').classList.contains('on')), 'vasthouden zonder schuiven: het menu');
    await pg.evaluate(() => closeSheet());

    // Vlak boven de balk even stil houden: het startscherm schuift mee (op een gewoon scherm)
    await pg.setViewportSize({ width: 390, height: 844 });
    // zonder groepen (alles onder elkaar) is het startscherm lang genoeg om te schuiven
    await pg.evaluate(() => { store.set('home', null); const c = homeCfg(); c.grouped = false; store.set('home', c); renderHome(); show('home'); document.getElementById('tile-radio').scrollIntoView({ block: 'center' }); });
    await pg.waitForTimeout(100 * W);
    const rr = await pg.locator('#tile-radio').boundingBox(), boven = await pg.evaluate(() => document.getElementById('tabs').getBoundingClientRect().top);
    const y0 = await pg.evaluate(() => scrollY);
    await pg.mouse.move(rr.x + 20, rr.y + 20); await pg.mouse.down(); await pg.waitForTimeout(650 * W);
    await pg.mouse.move(rr.x + 20, boven - 60, { steps: 10 }); await pg.waitForTimeout(1200);
    ok(await pg.evaluate(y0 => scrollY > y0 + 100, y0), 'vlak boven de balk vastgehouden: het startscherm schuift mee');
    await pg.mouse.up(); await pg.waitForTimeout(150 * W);

    console.log(scheme, 'errors', JSON.stringify(errors));
    await pg.close();
  }
  await browser.close();
})();
