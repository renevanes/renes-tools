// Wordt vóór elke interfacetest geladen (node -r). UI_WACHT > 1 maakt alle vaste wachttijden in de tests
// (page.waitForTimeout) zoveel keer langer: voor een trage machine, of bij de tweede poging van een test.
// Daarnaast: een handeling (click, fill, selectOption …) op iets in een verborgen tabblad van een lang scherm
// (elk verborgen tabpaneel: data-kaarttabs, eigen tabbladen, de groepen op het startscherm) kiest eerst dat tabblad, in een ingeklapt blok (data-inklap) klapt het dat open, en in een lijst van tools (details.tg-groep, één tegelijk open) opent het die groep, zoals Rene doet. Alleen voor die tabbladen: wat een test
// met isVisible nakijkt, blijft eerlijk.
// En page.rust(): wachten tot de pagina klaar is met wat er loopt, in plaats van een vaste tijd. Klaar = geen korte timers
// (tot 700 ms, ook die elkaar opvolgen), geen verzoeken en geen lopende animaties meer, twee beelden achter elkaar. Op een snelle
// machine is dat meteen, op een trage duurt het zo lang als nodig. Een vaste wachttijd (waitForTimeout) is alleen nog voor wat
// echt over tijd gaat: een melding die na 3 s weggaat, lang indrukken, of een tussenstand die je wilt zien vóór iets klaar is.
const f = parseFloat(process.env.UI_WACHT || '1');
// Loopt in elke pagina vóór de scripts van de app: houdt bij welke korte timers en verzoeken er nog lopen
// (opnieuw = nog eens, bovenop de nagebootste klok van page.clock; het wachten zelf gaat altijd op de echte klok)
const volg = opnieuw => {
  if (window.__rust && !opnieuw) return;
  const st = window.setTimeout, ct = window.clearTimeout, ci = window.clearInterval, raf = window.requestAnimationFrame, caf = window.cancelAnimationFrame, haal = window.fetch;
  const echt = window.__rustKlok = window.__rustKlok || { st: st.bind(window), raf: raf.bind(window), nu: performance.now.bind(performance) };
  const open = new Set(); let keten = 0, verzoeken = 0;
  // keten = hoe lang timers elkaar al opvolgen: iets wat zichzelf blijft herhalen (een klok, een animatielus) telt na 700 ms niet meer
  const zet = (soort, plan, duur, fn, args) => {
    const samen = keten + duur, telt = samen <= 700;
    const nr = plan(function (...x) { open.delete(soort + nr); const was = keten; keten = samen; try { return fn.apply(this, args || x); } finally { keten = was; } });
    if (telt) open.add(soort + nr);
    return nr;
  };
  window.setTimeout = (fn, ms, ...args) => typeof fn === 'function' ? zet('t', f => st(f, ms), Math.max(0, +ms || 0), fn, args) : st(fn, ms, ...args);
  window.clearTimeout = nr => { open.delete('t' + nr); ct(nr); };
  window.clearInterval = nr => { open.delete('t' + nr); ci(nr); }; // mag ook op een setTimeout
  window.requestAnimationFrame = fn => zet('b', f => raf(f), 16, fn);
  window.cancelAnimationFrame = nr => { open.delete('b' + nr); caf(nr); };
  if (haal) window.fetch = function (...a) { verzoeken++; const klaar = () => { verzoeken--; }; return haal.apply(this, a).then(r => { klaar(); return r; }, e => { klaar(); throw e; }); };
  // new Image(): meetellen tot het geladen (of mislukt) is
  const Beeld = window.Image, beelden = new Set();
  window.Image = function (...a) { const i = new Beeld(...a); beelden.add(i); return i; };
  window.Image.prototype = Beeld.prototype;
  const laadt = () => { let n = 0; beelden.forEach(i => { if (!i.getAttribute('src')) return; if (i.complete) beelden.delete(i); else n++; }); return n > 0; };
  const beweegt = () => document.getAnimations().some(x => { if (x.playState !== 'running' || !x.effect) return false; const t = x.effect.getComputedTiming(); return isFinite(t.endTime) && t.endTime - (t.localTime || 0) <= 1000; });
  window.__rust = async max => {
    const begin = echt.nu(); let stil = 0;
    while (echt.nu() - begin < max) {
      await new Promise(r => { let k = 0; const ga = () => { if (!k++) echt.st(r, 0); }; echt.raf(ga); echt.st(ga, 60); });
      // een animatie die steeds opnieuw begint (de geluidsmeter) houdt het niet langer dan 700 ms op
      if (open.size || verzoeken || laadt() || (echt.nu() - begin < 700 && beweegt())) stil = 0; else if (++stil === 2) return true;
    }
    return false;
  };
};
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
    // Een nagebootste klok vervangt de timers: daarna opnieuw meekijken
    ['install', 'setFixedTime', 'setSystemTime', 'pauseAt'].forEach(m => { const o = p.clock[m].bind(p.clock); p.clock[m] = async (...x) => { await o(...x); if (!p.__klok) { p.__klok = true; await p.addInitScript(volg, true); await p.evaluate(volg, true); } }; });
    p.rust = async () => {
      for (let poging = 0; ; poging++) {
        try {
          if (!await p.evaluate(m => window.__rust(m), 8000)) console.log('↪ rust: na 8 s liep er nog iets (gewoon verder)');
          return;
        } catch (e) { // de pagina laadde net opnieuw
          if (poging > 2 || !/context was destroyed|navigat/i.test(e.message)) throw e;
          await p.waitForLoadState();
        }
      }
    };
    // Staat het op het scherm (in zijn eigen tabblad)? Kiest eerst dat tabblad en kijkt dan of het zichtbaar is.
    p.opScherm = async sel => { await toonTab(p, sel); return p.isVisible(sel); };
    DOE.forEach(m => { const o = p[m] && p[m].bind(p); if (o) p[m] = async (sel, ...r) => { await toonTab(p, sel, r[r.length - 1]); return o(sel, ...r); }; });
    return p;
  };
  const wrapCtx = c => { if (c.__traag) return c; c.__traag = true; const np = c.newPage.bind(c); c.newPage = async (...a) => patch(await np(...a)); return c; };
  const metVolg = async c => { await c.addInitScript(volg); return c; };
  for (const name of ['chromium', 'firefox', 'webkit']) {
    const bt = pw[name]; if (!bt) continue;
    const launch = bt.launch.bind(bt);
    bt.launch = async (...a) => {
      const b = await launch(...a);
      const np = b.newPage.bind(b), nc = b.newContext.bind(b);
      b.newPage = async (...x) => { const p = await np(...x); await p.addInitScript(volg); return patch(p); };
      b.newContext = async (...x) => wrapCtx(await metVolg(await nc(...x)));
      return b;
    };
  }
}
