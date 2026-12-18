// Startscherm: de groepen staan als tabbladen (wens van Rene, 18-12-2026: geen lange pagina's). Je ziet één groep
// tegelijk; de keuze blijft na opnieuw openen; pijltjestoetsen wisselen; zonder groepen staat alles er gewoon.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const ctx = await b.newContext({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const pg = await ctx.newPage();
    pg.on('pageerror', e => errs.push(e.message));
    const url = 'file://' + require('path').join(__dirname, 'ui', 'index.html');
    await pg.goto(url); await pg.waitForTimeout(300);
    const stand = () => pg.evaluate(() => ({
      tabs: [...document.querySelectorAll('#home-gtabs [role=tab]')].map(b => ({ g: b.dataset.g, aan: b.getAttribute('aria-selected') === 'true', h: b.getBoundingClientRect().height })),
      zicht: [...document.querySelectorAll('#home-groups .hgroup')].filter(g => !g.hidden).map(g => g.dataset.g),
      tegels: [...document.querySelectorAll('#home-groups .tile')].filter(t => t.getClientRects().length).length,
      hoog: document.documentElement.scrollHeight }));
    let s = await stand();
    ok(s.tabs.length >= 4 && s.tabs[0].aan && s.tabs.every(t => t.h >= 44), scheme + ': een tabblad per groep, het eerste gekozen, tikvlak 44 px');
    ok(s.zicht.length === 1 && s.zicht[0] === s.tabs[0].g && s.tegels > 0, scheme + ': één groep zichtbaar (' + s.zicht + ')');
    ok(s.hoog <= 844 * 1.5, scheme + ': het startscherm is kort (' + s.hoog + ' px)');
    ok(await pg.evaluate(() => { const p = document.querySelector('#home-groups .hgroup:not([hidden])'); return p.getAttribute('role') === 'tabpanel' && !!document.querySelector('[aria-controls="' + p.id + '"]'); }), scheme + ': paneel en tabblad horen bij elkaar');
    const tweede = s.tabs[1].g;
    await pg.click('#home-gtabs [role=tab] >> nth=1'); await pg.waitForTimeout(100);
    s = await stand();
    ok(s.tabs[1].aan && s.zicht.join() === tweede, scheme + ': tikken kiest een andere groep');
    await pg.keyboard.press('ArrowRight'); await pg.waitForTimeout(80);
    s = await stand();
    ok(s.tabs[2].aan && await pg.evaluate(() => document.activeElement.id === 'home-gtab-2'), scheme + ': pijltjestoetsen wisselen van groep');
    await pg.click('#home-gtabs [role=tab] >> nth=1'); await pg.waitForTimeout(80);
    await pg.reload(); await pg.waitForTimeout(300);
    s = await stand();
    ok(s.tabs[1].aan && s.zicht.join() === tweede, scheme + ': onthouden na opnieuw openen');
    ok(await pg.evaluate(() => { show('contacts'); return current === 'contacts'; }), scheme + ': een tool in een andere groep opent gewoon (zoeken, snelkoppeling)');
    await pg.evaluate(() => show('home')); await pg.waitForTimeout(100);
    // Een tegel in een andere groep: uiOpenTo kiest die groep
    const ander = await pg.evaluate(() => { const t = document.querySelector('#home-groups .hgroup[hidden] .tile'); uiOpenTo(t); return t.getClientRects().length > 0; });
    ok(ander, scheme + ': uiOpenTo kiest de groep van een tegel');
    // Zonder groepen: geen tabbladen, alles staat er
    await pg.evaluate(() => { const c = homeCfg(); c.grouped = false; homeSave(c); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !document.querySelector('#home-gtabs') && [...document.querySelectorAll('#home-groups .tile')].filter(t => t.getClientRects().length).length > 20), scheme + ': zonder groepen staat alles er');
    await pg.screenshot({ path: __dirname + '/shots/home-tabbladen-' + scheme + '.png' });
    await ctx.close();
  }
  console.log('errors', errs);
  await b.close();
  if (errs.length) process.exit(1);
})();
