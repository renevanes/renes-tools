// Wordt vóór elke interfacetest geladen (node -r). UI_WACHT > 1 maakt alle vaste wachttijden in de tests
// (page.waitForTimeout) zoveel keer langer: voor een trage machine, of bij de tweede poging van een test.
// Daarnaast: een handeling (click, fill, selectOption …) op iets in een verborgen tabblad van een lang scherm
// (elk verborgen tabpaneel: data-kaarttabs, eigen tabbladen, de groepen op het startscherm) kiest eerst dat tabblad, in een ingeklapt blok (data-inklap) klapt het dat open, en in een lijst van tools (details.tg-groep, één tegelijk open) opent het die groep, zoals Rene doet. Alleen voor die tabbladen: wat een test
// met isVisible nakijkt, blijft eerlijk.
const f = parseFloat(process.env.UI_WACHT || '1');
{
  const pw = require('playwright');
  const DOE = ['click', 'dblclick', 'tap', 'fill', 'type', 'press', 'check', 'uncheck', 'selectOption', 'focus', 'hover', 'setInputFiles', 'waitForSelector'];
  const toonTab = async (p, sel, opties) => {
    if (typeof sel !== 'string') return;
    if (opties && typeof opties === 'object' && (opties.state === 'hidden' || opties.state === 'detached')) return;
    try {
      const h = await p.$(sel); if (!h) return;
      const ging = await h.evaluate(el => { if (el.closest && (el.closest('[role=tabpanel][hidden], [data-inklap][hidden]') || (el.closest('details.tg-groep:not([open])') && !el.closest('summary'))) && typeof uiOpenTo === 'function') { uiOpenTo(el); return true; } return false; });
      if (ging && process.env.UI_TABLOG) console.log('↪ tabblad gekozen voor ' + sel);
      await h.dispose();
    } catch (e) { /* een selector die (nog) niets vindt: gewoon door */ }
  };
  // Eén keer per pagina (browser.newPage loopt zelf via newContext + context.newPage)
  const patch = p => {
    if (p.__traag) return p; p.__traag = true;
    if (f > 0 && f !== 1) { const w = p.waitForTimeout.bind(p); p.waitForTimeout = ms => w(Math.round(ms * f)); }
    // Staat het op het scherm (in zijn eigen tabblad)? Kiest eerst dat tabblad en kijkt dan of het zichtbaar is.
    p.opScherm = async sel => { await toonTab(p, sel); return p.isVisible(sel); };
    DOE.forEach(m => { const o = p[m] && p[m].bind(p); if (o) p[m] = async (sel, ...r) => { await toonTab(p, sel, r[r.length - 1]); return o(sel, ...r); }; });
    return p;
  };
  const wrapCtx = c => { if (c.__traag) return c; c.__traag = true; const np = c.newPage.bind(c); c.newPage = async (...a) => patch(await np(...a)); return c; };
  for (const name of ['chromium', 'firefox', 'webkit']) {
    const bt = pw[name]; if (!bt) continue;
    const launch = bt.launch.bind(bt);
    bt.launch = async (...a) => {
      const b = await launch(...a);
      const np = b.newPage.bind(b), nc = b.newContext.bind(b);
      b.newPage = async (...x) => patch(await np(...x));
      b.newContext = async (...x) => wrapCtx(await nc(...x));
      return b;
    };
  }
}
