// Avondmodus op afroep (wens van Rene, 14-12-2026): volume en scherm meteen zacht, ook overdag; aan en uit met de knop
// Avond in de grote speler en op Instellingen van Podcasts → Avond en slapen, met een eigen herhaalkeuze die een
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
    ok(await pg.isVisible('#pl-avond'), 'knop Avond in de speler');
    ok(await pg.getAttribute('#pl-avond', 'aria-pressed') === 'false', 'staat uit');
    await pg.click('#pl-avond'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => JSON.parse(Android.avondmodus()).aan), 'aangezet');
    ok(await pg.getAttribute('#pl-avond', 'aria-pressed') === 'true', 'knop toont aan');
    ok(/volume en scherm zacht/.test(await pg.textContent('#toast')), 'melding: volume en scherm zacht');
    await pg.click('#pl-avond'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => !JSON.parse(Android.avondmodus()).aan) && /terug zoals ze waren/.test(await pg.textContent('#toast')), 'uitgezet: terug zoals het was');
    await pg.evaluate(() => { Android._avmScherm = false; }); await pg.click('#pl-avond'); await pg.waitForTimeout(150);
    ok(/systeeminstellingen/.test(await pg.textContent('#toast')), 'zonder toestemming voor het scherm: dat staat erbij');
    await pg.evaluate(() => { Android._avmScherm = true; Android.avondmodusZet(false); plClose(); });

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
    await pg.evaluate(() => { Android.avondmodus = undefined; psRender(); plOpen(); plRender(true); }); await pg.waitForTimeout(150);
    ok(!(await pg.isVisible('#pl-avond')), 'oudere app: geen knop Avond');
    ok(await pg.evaluate(() => $('#ps-avm').hidden), 'oudere app: geen kaart');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs); process.exit(errs.length ? 1 : 0);
})();
