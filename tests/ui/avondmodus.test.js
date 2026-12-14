// Avondmodus op afroep (wens van Rene, 14-12-2026): volume en scherm meteen zacht, ook overdag; aan en uit met de tegel
// Avondmodus in het menu ⋯ van de grote speler (niet op de voorkant) en op Instellingen van Podcasts → Avond en slapen, met een eigen herhaalkeuze die een
// aflevering krijgt die je kiest terwijl hij aan staat. Niet met een oudere app.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);

    await pg.evaluate(() => { const A = Android._pc; A.subs = [Object.assign({ fresh: 2 }, A.top[0])]; show('podcasts'); });
    await pg.waitForTimeout(250);
    await pg.evaluate(() => { const r = pcNew[0]; pcPlayEp(r.ep, r.pod); Android.podResume(); pcPoll(false); plOpen(); });
    await pg.waitForTimeout(300);
    ok(!(await pg.$('#pl-avond')), 'geen knop Avond op de voorkant van de speler');
    const tegel = () => pg.evaluate(() => { const x = [...document.querySelectorAll('#sheet-acts .sheet-tegel')].find(x => x.textContent === 'Avondmodus'); return x ? { aan: x.getAttribute('aria-pressed'), stand: x.dataset.stand, icoon: x.dataset.icon } : null; });
    const tik = () => pg.evaluate(() => [...document.querySelectorAll('#sheet-acts .sheet-tegel')].find(x => x.textContent === 'Avondmodus').click());
    await pg.evaluate(() => plMenu()); await pg.waitForTimeout(100);
    let tg = await tegel();
    ok(tg && tg.aan === 'false' && tg.stand === 'Uit' && tg.icoon === 'bed', 'menu ⋯: tegel Avondmodus, staat uit');
    ok(await pg.evaluate(() => document.querySelector('#sheet-acts > .sheet-tegels') === document.querySelector('#sheet-acts').firstElementChild), 'tegels bovenaan het menu');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts [role=group] button')].every(b => b.dataset.icon)), 'elke keuze in het menu heeft een pictogram');
    await tik(); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => JSON.parse(Android.avondmodus()).aan), 'aangezet');
    ok(/volume en scherm zacht/.test(await pg.textContent('#toast')), 'melding: volume en scherm zacht');
    tg = await tegel();
    ok(await pg.evaluate(() => !!document.querySelector('#sheet.on')) && tg && tg.aan === 'true' && tg.stand === 'Aan', 'het menu blijft open en de tegel toont aan');
    await tik(); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !JSON.parse(Android.avondmodus()).aan) && /terug zoals ze waren/.test(await pg.textContent('#toast')), 'uitgezet: terug zoals het was');
    await pg.evaluate(() => { Android._avmScherm = false; }); await tik(); await pg.waitForTimeout(150);
    ok(/systeeminstellingen/.test(await pg.textContent('#toast')), 'zonder toestemming voor het scherm: dat staat erbij');
    await pg.evaluate(() => { Android._avmScherm = true; Android.avondmodusZet(false); closeSheet(); plClose(); });

    // Instellingen van Podcasts → Avond en slapen
    await pg.evaluate(() => { show('podset'); show('podsetavond'); }); await pg.waitForTimeout(300);
    ok(await pg.isVisible('#ps-avm'), 'kaart Avondmodus');
    ok(await pg.evaluate(() => document.querySelectorAll('#ps-avm-her option').length === 7), 'herhaalkeuze: niet, steeds, 1-3 keer, lus van 2 of 3');
    await pg.selectOption('#ps-avm-her', 'keer:2'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => { const s = JSON.parse(Android.avondmodus()); return s.herhaal === 'keer' && s.n === 2; }), 'herhaalkeuze bewaard');
    await pg.click('#ps-avm-aan'); await pg.waitForTimeout(150);
    ok(await pg.getAttribute('#ps-avm-aan', 'aria-checked') === 'true' && /Aan tot/.test(await pg.textContent('#ps-avm-sub')), 'nu aan, met tot wanneer');
    ok(await pg.evaluate(() => Android._pc.her && Android._pc.her.wijze === 'keer' && Android._pc.her.key === Android._pc.st.ep.key), 'wat er speelt krijgt de herhaalkeuze van de avond');

    // Zelf een andere aflevering kiezen terwijl hij aan staat: ook die krijgt de keuze
    await pg.evaluate(() => { const r = pcNew.find(x => x.ep.key !== Android._pc.st.ep.key); Android.podPlay(JSON.stringify({ ep: r.ep, pod: r.pod })); pcPoll(true); });
    ok(await pg.evaluate(() => Android._pc.her && Android._pc.her.key === Android._pc.st.ep.key && Android._pc.her.n === 2), 'andere aflevering gekozen: herhaalkeuze van de avond');
    await pg.click('#ps-avm-aan'); await pg.waitForTimeout(150);
    ok(await pg.getAttribute('#ps-avm-aan', 'aria-checked') === 'false', 'weer uit');

    // Oudere app: geen knop en geen kaart
    await pg.evaluate(() => { Android.avondmodus = undefined; psRender(); plOpen(); plRender(true); plMenu(); }); await pg.waitForTimeout(150);
    ok(!(await tegel()), 'oudere app: geen tegel Avondmodus');
    await pg.evaluate(() => closeSheet());
    ok(await pg.evaluate(() => $('#ps-avm').hidden), 'oudere app: geen kaart');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
