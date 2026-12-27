// Zacht beginnen en de avondmodus (wens van Rene, 15-12-2026): het volume gaat al zacht als een aflevering klaargezet
// wordt, niet pas bij ▶. De schuif in de speler toont dat meteen. Niet bij casten (Java kijkt verder of er iets speelt).
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    await pg.evaluate(() => { Android._tv = 30; Android._pc.zachtVooraf = true; show('podcasts'); });
    await pg.waitForTimeout(200);
    await pg.evaluate(() => plVoorbeeld({ key: 'zk1', title: 'Aflevering voor de avond', url: 'https://example.com/a.mp3', dur: 600 }, { title: 'Test' }));
    await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => plIsOpen && !!plVb), 'klaargezet, er speelt niets');
    ok(await pg.evaluate(() => Android._pc.vooraf === 1), 'klaarzetten vraagt Java het volume al zacht te zetten');
    ok(await pg.evaluate(() => +$('#pl-vol').value === 1), 'de schuif toont meteen het zachte volume (' + await pg.evaluate(() => $('#pl-vol').value) + ')');
    ok(/Volume zacht gezet/.test(await pg.evaluate(() => document.body.textContent)), 'een korte melding dat het volume zacht staat');
    await pg.evaluate(() => plClose()); await pg.waitForTimeout(150);
    // Zelf harder gezet en een andere aflevering klaargezet: dezelfde beurt, het volume blijft van Rene
    await pg.evaluate(() => { Android._tv = 25; });
    await pg.evaluate(() => plVoorbeeld({ key: 'zk3', title: 'Nog een', url: 'https://example.com/c.mp3', dur: 600 }, { title: 'Test' }));
    await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._pc.vooraf === 2 && +$('#pl-vol').value === 25), 'tweede keer klaarzetten: het volume blijft zoals je het zette');
    await pg.evaluate(() => plClose()); await pg.waitForTimeout(150);
    // Tijdens casten: niets vragen
    await pg.evaluate(() => { Android._castWas = Android._cast; Android._cast = Object.assign({}, Android._cast, { active: true }); plCast = { active: true }; });
    await pg.evaluate(() => plVoorbeeld({ key: 'zk4', title: 'Cast', url: 'https://example.com/d.mp3', dur: 600 }, { title: 'Test' }));
    await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => Android._pc.vooraf === 2), 'casten: het volume van de telefoon blijft');
    await pg.evaluate(() => { Android._cast = Android._castWas; plCast = {}; plClose(); }); await pg.waitForTimeout(150);
    await pg.evaluate(() => { Android._pc.voorafT = 0; });
    // Niets zacht te zetten (overdag, al zacht): geen melding, schuif blijft
    await pg.evaluate(() => { Android._tv = 20; Android._pc.zachtVooraf = false; });
    await pg.evaluate(() => plVoorbeeld({ key: 'zk2', title: 'Overdag', url: 'https://example.com/b.mp3', dur: 600 }, { title: 'Test' }));
    await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._pc.vooraf === 3 && +$('#pl-vol').value === 20), 'niets te doen: het volume blijft');
    await pg.evaluate(() => plClose()); await pg.waitForTimeout(150);
    // De speler openen met een gepauzeerde aflevering (27-12-2026: het volume stond daar 's nachts nog op zijn hoogst)
    const gepauzeerd = async status => pg.evaluate(s => { Android._pc.voorafT = 0; Android._pc.zachtVooraf = true; Android._pc.vooraf = 0; Android._tv = 45; plVb = null;
      Android._src = 'podcast'; Android._pc.st = { status: s, ep: { key: 'zk9', title: 'Gepauzeerd', url: 'https://example.com/e.mp3', dur: 600 }, pod: { title: 'Test' }, pos: 60000, dur: 600000, speed: 1 }; pcPoll(true); }, status);
    await gepauzeerd('paused');
    await pg.evaluate(() => plOpen()); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => plIsOpen && !plVb && Android._pc.vooraf === 1 && +$('#pl-vol').value === 1), 'speler open met een gepauzeerde aflevering: meteen zacht, vóór ▶');
    // De speler stond nog open toen de telefoon weer aanging
    await gepauzeerd('paused');
    await pg.evaluate(() => { onPauseApp(); onResumeApp(); }); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => Android._pc.vooraf === 1 && +$('#pl-vol').value === 1), 'terug in beeld met de speler open: meteen zacht');
    // Dezelfde aflevering nog eens aantikken: er wordt niets nieuws klaargezet, wel zacht
    await gepauzeerd('paused');
    await pg.evaluate(() => plVoorbeeld(pcSt.ep, pcSt.pod)); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => !plVb && Android._pc.vooraf === 1 && +$('#pl-vol').value === 1), 'de gepauzeerde aflevering aantikken: ook zacht');
    await pg.evaluate(() => plClose()); await pg.waitForTimeout(150);
    // Speelt hij al, of is de speler dicht: het volume met rust laten
    await gepauzeerd('paused');
    await pg.evaluate(() => { onPauseApp(); onResumeApp(); }); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => Android._pc.vooraf === 0), 'speler dicht: niets doen');
    await gepauzeerd('playing');
    await pg.evaluate(() => plOpen()); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => plModel().playing && Android._pc.vooraf === 0 && Android._tv === 45), 'hij speelt al: het volume blijft');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
