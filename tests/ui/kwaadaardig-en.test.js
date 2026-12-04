// Vangnet a (AGENTS.md, "Beveiliging"): kwaadaardige tekst van buiten op elk scherm van de app, in het Engels.
// Het init-script uit tests/ui/_kwaadaardig.js omwikkelt de testbrug: overal komt tekst met HTML en script terug, en
// adressen als javascript: of met een uitbraak uit het attribuut. Faalt als er iets uitgevoerd wordt, als die HTML als element in de pagina komt, of als een
// element een javascript:-adres krijgt. Per scherm worden ook de eerste rijen aangetikt (items, detailschermen); Kluis,
// Bankzaken en Stamgegevens staan open met gegevens. Nederlands: kwaadaardig-nl.test.js; de skin: kwaadaardig-skin.test.js.
const { chromium } = require('playwright');
const { kwaadSchermen } = require('./_kwaadaardig');
const TAAL = 'en';

(async () => {
  const b = await chromium.launch();
  const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const r = await kwaadSchermen(b, TAAL);
  ok(r.brug, TAAL + ': testbrug met kwaadaardige tekst (window.__testKwaadaardig)');
  ok(r.lang === TAAL, TAAL + ': de app staat in de goede taal (' + r.lang + ')');
  const zt = r.zelftest.filter(m => /^zelftest: /.test(m)), zh = r.zelftest.filter(m => /^handler: /.test(m));
  ok(zt.some(m => /uitgevoerd/.test(m)) && zt.some(m => /als element/.test(m)) && zt.some(m => /javascript/.test(m)),
    'zelftest: tekst als HTML neergezet wordt gezien (uitgevoerd, element, javascript:-adres): ' + zt.length);
  ok(r.zelftest.some(m => /^handler2: .*als code in onclick/.test(m)), 'zelftest: esc() tussen dubbele aanhalingstekens in een onclick wordt ook gezien');
  ok(['brugantwoord', 'terugroepfunctie meteen', 'adressen om en om'].every(w => r.zelftest.includes('omwikkeling: ' + w + (w === 'brugantwoord' ? ' kwaadaardig' : w === 'terugroepfunctie meteen' ? ' kwaadaardig' : ''))),
    'zelftest: brugantwoorden, een net gezette terugroepfunctie en adressen worden kwaadaardig');
  ok(zh.length === 1 && /als code in onclick/.test(zh[0]), 'zelftest: esc() in een onclick wordt gezien, jsq() en esc() in tekst niet' + (zh.length === 1 ? '' : ': ' + zh.join(' | ')));
  ok(r.ids.length > 150, TAAL + ': ' + r.ids.length + ' schermen');
  ok(r.gezien > 50, TAAL + ': de kwaadaardige tekst staat als gewone tekst op de schermen (' + r.gezien + '×)');
  const mis = [...new Set(r.mis)];
  ok(!mis.length, TAAL + ': niets uitgevoerd of als HTML neergezet' + (mis.length ? ':\n  ' + mis.slice(0, 40).join('\n  ') : ''));
  ok(!r.alerts.length, TAAL + ': geen alert of ander venster van de pagina' + (r.alerts.length ? ': ' + r.alerts.slice(0, 5).join(' | ') : ''));
  console.log('dekking: ' + r.ids.length + ' schermen, ' + r.rijen + ' rijen aangetikt op ' + r.schermenMetRijen + ' schermen');
  // Een fout in de pagina laat een scherm leeg (en dus ongetest): dat telt ook
  ok(!r.info.length, TAAL + ': geen fouten in de pagina door de vreemde gegevens' + (r.info.length ? ': ' + [...new Set(r.info)].slice(0, 8).join(' | ') : ''));
  await b.close();
  console.log('errors', errs);
})();
