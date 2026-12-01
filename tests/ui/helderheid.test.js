// Scherm 's avonds zacht (wens van Rene, 01-12-2026): Instellingen → Weergave. Aan/uit, toestemming, wanneer (als Tools
// donker wordt of op vaste tijden), hoe zacht, even laten zien en 's ochtends terugzetten; alles naar Java (Helderheid).
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    await pg.evaluate(() => { show('settings'); show('setlook'); enterSettings(); }); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#st-hh'), 'kaart Scherm \'s avonds zacht op Weergave');
    ok(!(await pg.isVisible('#st-hh-meer')) && (await pg.textContent('#st-hh-sub')).trim() === 'Uit', 'standaard uit, zonder de rest');
    await pg.click('#st-hh-aan'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._hh.aan === true), 'aanzetten gaat naar Java');
    ok(await pg.isVisible('#st-hh-mag') && /Toestemming nodig/.test(await pg.textContent('#st-hh-sub')), 'zonder toestemming: zichtbaar wat er nodig is');
    await pg.click('#st-hh-mag button'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._hhVraag === 1), 'Toestemming geven opent de instellingen van Android');
    // Terug uit Android met toestemming
    await pg.evaluate(() => { Android._hh.mag = true; hhRender(); }); await pg.waitForTimeout(100);
    ok(!(await pg.isVisible('#st-hh-mag')) && /Aan, zodra Tools donker wordt/.test(await pg.textContent('#st-hh-sub')), 'met toestemming: de balk weg, de stand zegt wanneer');
    ok(!(await pg.isVisible('#st-hh-tijd')), 'als Tools donker wordt: geen tijden');
    await pg.selectOption('#st-hh-wanneer', 'tijden'); await pg.waitForTimeout(400);
    ok(await pg.isVisible('#st-hh-tijd') && await pg.evaluate(() => Android._hh.wanneer === 'tijden'), 'op vaste tijden: van en tot');
    await pg.fill('#st-hh-van', '21:30'); await pg.dispatchEvent('#st-hh-van', 'change'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._hh.van === '21:30') && /21:30/.test(await pg.textContent('#st-hh-sub')), 'van bewaard en in de stand');
    await pg.evaluate(() => { const r = $('#st-hh-pct'); r.value = '12'; r.dispatchEvent(new Event('input')); r.dispatchEvent(new Event('change')); }); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._hh.pct === 12) && /12%/.test(await pg.textContent('#st-hh-pt')), 'hoe zacht: bewaard en getoond');
    await pg.click('text=Even laten zien'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._hhProef === 1), 'even laten zien');
    await pg.click('#st-hh-terug'); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._hh.terug === false) && (await pg.getAttribute('#st-hh-terug', 'aria-checked')) === 'false', '\'s ochtends terugzetten uit');
    // Een oudere app zonder de brugfunctie: geen kaart
    await pg.evaluate(() => { window._hhB = Android.helderheid; Android.helderheid = undefined; hhRender(); });
    ok(!(await pg.isVisible('#st-hh')), 'oudere app: de kaart blijft weg');
    await pg.evaluate(() => { Android.helderheid = window._hhB; Android._hh.kan = false; hhRender(); });
    ok(!(await pg.isVisible('#st-hh')), 'Play-versie (kan niet): de kaart blijft weg');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
