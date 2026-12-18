// Volumeschuif in de grote speler: van de telefoon (met Fijner volume in de fijne stappen), van de Chromecast tijdens
// casten, de volumeknoppen zetten hem mee, en een oudere app zonder deze brugfunctie.
const { chromium } = require('playwright');
const path = require('path');
const URL = 'file://' + path.join(__dirname, 'ui', 'index.html');
(async () => {
  const b = await chromium.launch();
  const errs = [];
  const ok = (c, m) => { if (!c) errs.push('mislukt: ' + m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(URL); await pg.waitForTimeout(300);
    await pg.evaluate(() => { const f = Android._pcFeed('https://feeds.example.org/vandaag'); Android.podPlay(JSON.stringify({ ep: f.items[3], pod: f.pod })); pcPoll(true); });
    await pg.waitForFunction(() => pcSt.ep, null, { timeout: 5000 });
    await pg.evaluate(() => plOpen()); await pg.waitForTimeout(300);

    // Telefoon, Fijner volume aan (3 keer zo fijn): 45 stappen, en volumeniveau zichtbaar naast de schuif
    ok(await pg.isVisible('#pl-vol'), 'schuif zichtbaar zonder Chromecast');
    ok(await pg.isVisible('#pl-vval') && (await pg.textContent('#pl-vval')) === '67%', 'volumeniveau zichtbaar: 67% (' + await pg.textContent('#pl-vval') + ')');
    ok(await pg.evaluate(() => Android._spelerOpen === true), 'spelerOpenZet(true) aangeroepen');
    ok(await pg.getAttribute('#pl-vol', 'max') === '45' && await pg.inputValue('#pl-vol') === '30', 'fijne stappen: 30 van 45');
    ok(await pg.getAttribute('#pl-vol', 'aria-label') === 'Volume' && (await pg.getAttribute('#pl-vol', 'aria-valuetext')) === 'Volume 67%', 'naam en stand voor de schermlezer');

    // Stapknoppen naast de schuif: tikken op + en − past volume en tekst direct aan
    await pg.evaluate(() => Android.fijnVolumeOpties(JSON.stringify({ stapPct: 5 })));
    await pg.click('#pl-vup'); await pg.waitForTimeout(80);
    ok(await pg.inputValue('#pl-vol') === '32' && (await pg.textContent('#pl-vval')) === '71%', 'stapknop +: 30 → 32 (71%)');
    await pg.click('#pl-vdown'); await pg.waitForTimeout(80);
    ok(await pg.inputValue('#pl-vol') === '30' && (await pg.textContent('#pl-vval')) === '67%', 'stapknop −: 32 → 30 (67%)');
    await pg.evaluate(() => Android.fijnVolumeOpties(JSON.stringify({ stapPct: 0 })));

    // Weergave van het niveau: stappen, beide, uit, terug naar procenten
    await pg.evaluate(() => { store.set('plVolToon', 'stap'); plRender(); }); await pg.waitForTimeout(60);
    ok((await pg.textContent('#pl-vval')) === '30/45', 'weergave stappen: 30/45 (' + await pg.textContent('#pl-vval') + ')');
    await pg.evaluate(() => { store.set('plVolToon', 'beide'); plRender(); }); await pg.waitForTimeout(60);
    ok((await pg.textContent('#pl-vval')) === '67% · 30/45', 'weergave beide: 67% · 30/45 (' + await pg.textContent('#pl-vval') + ')');
    await pg.evaluate(() => { store.set('plVolToon', 'uit'); plRender(); }); await pg.waitForTimeout(60);
    ok(!(await pg.isVisible('#pl-vval')), 'weergave uit: niveau verborgen');
    await pg.evaluate(() => { store.set('plVolToon', 'pct'); plRender(); }); await pg.waitForTimeout(60);

    // Tikken op het volumeniveau: snel volumemenu met Dempen en Geluid weer aan (ook na schaalwissel niet ineens 100%)
    await pg.click('#pl-vval'); await pg.waitForTimeout(120);
    ok((await pg.textContent('#sheet-title')).trim() === 'Volume' && (await pg.textContent('#sheet-sub')).includes('67%'), 'volumemenu toont stand');
    await pg.locator('#sheet-acts button', { hasText: 'Dempen (stil)' }).click(); await pg.waitForTimeout(100);
    ok(await pg.inputValue('#pl-vol') === '0' && (await pg.textContent('#pl-vval')) === '0%', 'dempen zet op 0%');
    // Schaalwissel (Fijner volume uit: max 15): herstel op 67% = 10 van 15, niet 15 van 15 (100%)
    await pg.evaluate(() => { Android.fijnVolumeSet(false, 3); plVolBezig = 0; plRender(); }); await pg.waitForTimeout(60);
    await pg.click('#pl-vval'); await pg.waitForTimeout(120);
    await pg.locator('#sheet-acts button', { hasText: 'Geluid weer aan' }).click(); await pg.waitForTimeout(100);
    ok(await pg.inputValue('#pl-vol') === '10' && (await pg.textContent('#pl-vval')) === '67%', 'geluid weer aan na schaalwissel: 10 van 15 (67%)');
    await pg.evaluate(() => { Android.fijnVolumeSet(true, 3); Android._tv = 30; plVolBezig = 0; plRender(); });

    // Maximumvolume: schuif en + knop gaan niet boven de bovengrens
    await pg.evaluate(() => { Android.fijnVolumeOpties(JSON.stringify({ maxPct: 60 })); Android._tv = 24; plVolBezig = 0; plRender(); }); await pg.waitForTimeout(60);
    await pg.fill('#pl-vol', '40'); await pg.dispatchEvent('#pl-vol', 'input'); await pg.waitForTimeout(60);
    ok(await pg.inputValue('#pl-vol') === '27' && (await pg.textContent('#pl-vval')) === '60%', 'maximumvolume 60% begrenst schuif (' + await pg.inputValue('#pl-vol') + ')');
    await pg.evaluate(() => { Android.fijnVolumeOpties(JSON.stringify({ maxPct: 100 })); plVolBezig = 0; plRender(); });

    // Stapknoppen uitzetten
    await pg.evaluate(() => { store.set('plVolKnop', '0'); plRender(); }); await pg.waitForTimeout(60);
    ok(await pg.isDisabled('#pl-vdown') && await pg.isDisabled('#pl-vup'), 'stapknoppen uit: niet klikbaar');
    await pg.evaluate(() => { store.set('plVolKnop', '1'); plRender(); });

    // Schuiven zet het volume meteen
    await pg.fill('#pl-vol', '12'); await pg.dispatchEvent('#pl-vol', 'input'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._tv === 12) && (await pg.textContent('#pl-vval')) === '27%', 'schuiven zet het volume en werkt niveau bij');
    // Schaal intussen anders (Fijner volume net uit): omrekenen, niet ineens harder (12 van 45 → 4 van 15)
    await pg.evaluate(() => Android.fijnVolumeSet(false, 3));
    await pg.dispatchEvent('#pl-vol', 'change'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => Android._tv === 4 && Android._tvKlaar === true), 'andere schaal: omgerekend');
    await pg.evaluate(() => { Android.fijnVolumeSet(true, 3); Android._tv = 20; });
    // De volumeknoppen zetten de schuif en het niveau mee, zonder melding eroverheen
    await pg.evaluate(() => { document.getElementById('toast').textContent = ''; onFijnVolume(20, 45); }); await pg.waitForTimeout(80);
    ok(await pg.inputValue('#pl-vol') === '20' && (await pg.textContent('#pl-vval')) === '44%' && (await pg.textContent('#toast')) === '', 'knop: schuif en niveau mee, geen melding');

    // Fijner volume uit: de stappen van Android
    await pg.evaluate(() => { Android.fijnVolumeSet(false, 3); plRender(); }); await pg.waitForTimeout(1300);
    await pg.evaluate(() => plRender());
    ok(await pg.getAttribute('#pl-vol', 'max') === '15', 'uit: 15 stappen van Android');
    await pg.evaluate(() => { Android.fijnVolumeSet(true, 3); Android._tv = 12; });

    // Chromecast: dezelfde schuif, stapknoppen en niveau voor het volume van de Chromecast
    await pg.evaluate(() => document.activeElement.blur());
    await pg.evaluate(() => { Android._cast = { active: true, device: 'Woonkamer', src: 'podcast', status: 'playing', playing: true, title: 'Aflevering', volume: 0.5 }; plRender(); }); await pg.waitForTimeout(100);
    ok(await pg.getAttribute('#pl-vol', 'max') === '20' && await pg.getAttribute('#pl-vol', 'aria-label') === 'Volume van de Chromecast' && await pg.inputValue('#pl-vol') === '10' && (await pg.textContent('#pl-vval')) === '50%', 'Chromecast: eigen schaal, naam en 50%');
    // Telefoonvolume-gebeurtenis tijdens casten overschrijft Chromecast-schuif niet
    await pg.evaluate(() => onFijnVolume(40, 45, 1)); await pg.waitForTimeout(50);
    ok(await pg.getAttribute('#pl-vol', 'max') === '20' && await pg.inputValue('#pl-vol') === '10' && (await pg.textContent('#pl-vval')) === '50%', 'Chromecast negeert onFijnVolume van de telefoon');
    await pg.click('#pl-vup'); await pg.waitForTimeout(60);
    ok(await pg.inputValue('#pl-vol') === '11' && (await pg.textContent('#pl-vval')) === '55%' && await pg.evaluate(() => Math.abs(Android._cast.volume - 0.55) < 1e-6), 'Chromecast: stapknop + werkt');
    await pg.fill('#pl-vol', '5'); await pg.dispatchEvent('#pl-vol', 'change'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => Android._cast.volume === 0.25 && Android._tv === 12), 'Chromecast: volume van de Chromecast, niet van de telefoon');
    await pg.evaluate(() => { Android._cast = { active: false }; plClose(); });
    ok(await pg.evaluate(() => Android._spelerOpen === false), 'spelerOpenZet(false) bij sluiten');
    await pg.close();

    // Oudere app zonder telefoonVolume: geen schuif zonder Chromecast
    const oud = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    oud.on('pageerror', e => errs.push(e.message));
    await oud.goto(URL); await oud.waitForTimeout(300);
    await oud.evaluate(() => { delete Android.telefoonVolume; const f = Android._pcFeed('https://feeds.example.org/vandaag'); Android.podPlay(JSON.stringify({ ep: f.items[3], pod: f.pod })); pcPoll(true); });
    await oud.waitForFunction(() => pcSt.ep, null, { timeout: 5000 });
    await oud.evaluate(() => plOpen()); await oud.waitForTimeout(300);
    ok(!(await oud.isVisible('#pl-vol')), 'oudere app: geen schuif');
    await oud.close();
  }
  console.log('errors', errs);
  await b.close();
  if (errs.length) process.exitCode = 1;
})().catch(e => { console.error(e); process.exit(1); });
