// De kern en de app samen: "Alles terugzetten" van de interface-instellingen (webStoreRestore in de kern) laat de
// sleutels staan die de app zelf uitzondert (kernWsSkip in 02-kern.js). Daarvoor moet de app eerst haar uitzonderingen
// geven en pas dan terugzetten (bij het laden), en het contract (kernApp) moet gevuld zijn.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const URL = 'file://' + path.join(__dirname, 'ui', 'index.html');
(async () => {
  const errs = [];
  const ok = (c, m) => { if (!c) errs.push('mislukt: ' + m); };
  // Volgorde in de samengevoegde pagina: eerst de uitzonderingen van de app, dan terugzetten
  const html = fs.readFileSync(path.join(__dirname, 'ui', 'index.html'), 'utf8');
  const skip = html.indexOf("kernWsSkip('autoDraft'"), terug = html.indexOf('\nwebStoreRestore();');
  ok(skip > 0 && terug > skip, 'webStoreRestore() pas na kernWsSkip van de app');
  ok(/const KERN_VERSIE = "\d+\.\d+\.\d+"/.test(html), 'KERN_VERSIE ingevuld');

  const b = await chromium.launch();
  const pg = await b.newPage({ viewport: { width: 390, height: 844 } });
  pg.on('pageerror', e => errs.push(e.message));
  await pg.goto(URL); await pg.waitForTimeout(300);
  const r = await pg.evaluate(() => {
    localStorage.setItem('rt.homeRecent', '["notes"]');
    localStorage.setItem('rt.autoDraft', '{"a":1}');
    localStorage.setItem('rt.oudeKeuze', '1');
    localStorage.setItem('rt.iemandAsked', '1');
    Android.webStorePending = () => JSON.stringify({ __replace: '1', 'rt.nieuweKeuze': '2', 'rt.homeRecent': '["x"]' });
    webStoreRestore();
    const g = k => localStorage.getItem('rt.' + k);
    return { recent: g('homeRecent'), draft: g('autoDraft'), oud: g('oudeKeuze'), asked: g('iemandAsked'), nieuw: g('nieuweKeuze'),
      contract: ['scherm', 'toon', 'ga', 'terug', 'ouder', 'balken'].every(k => typeof kernApp[k] === 'function'),
      scherm: kernApp.scherm() === current };
  });
  ok(r.recent === '["notes"]' && r.draft === '{"a":1}' && r.asked === '1', 'uitzonderingen blijven staan bij vervangen: ' + JSON.stringify(r));
  ok(r.oud === null && r.nieuw === '2', 'de rest wordt vervangen: ' + JSON.stringify(r));
  ok(r.contract && r.scherm, 'kernApp gevuld door de app');
  // De versie van de kern staat bij Versie en updates
  await pg.evaluate(() => { show('info'); renderInfo(); }); await pg.waitForTimeout(150);
  ok(await pg.evaluate(() => $('#i-kern').textContent === KERN_VERSIE), 'versie van de kern op Versie en updates');
  await b.close();
  console.log('errors', errs);
  if (errs.length) process.exit(1);
})();
