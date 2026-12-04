// Vangnet a (AGENTS.md, "Beveiliging"): kwaadaardige tekst van buiten in de Telefoon-skin (web/start.html), in de drie
// standen (klassiek, Vandaag, overlay), Nederlands en Engels. App-namen, afspraken, notities, contacten, weer, plaatsen,
// widgets en de stand van de tools komen uit de omwikkelde testbrug met HTML en script (tests/ui/_kwaadaardig.js). Faalt als
// er iets uitgevoerd wordt, als die HTML als element in de pagina komt, of als een element een javascript:-adres krijgt.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const { kwaadInit, kwaadControle, kwaadZelftest } = require('./_kwaadaardig');

(async () => {
  const b = await chromium.launch();
  const errs = [], info = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const url = 'file://' + path.join(__dirname, '..', '..', 'web', 'start.html');
  const dict = fs.readFileSync(path.join(__dirname, '..', '..', 'web', 'src', 'taal', 'en.json'), 'utf8');
  for (const taal of ['nl', 'en']) for (const stand of ['', 'today', 'overlay']) {
    const naam = taal + '/' + (stand || 'klassiek');
    const ctx = await b.newContext({ viewport: { width: 390, height: 844 }, timezoneId: 'Europe/Amsterdam' });
    if (taal === 'en') await ctx.addInitScript(d => { try { localStorage.setItem('skinTestTaal', d); localStorage.setItem('skinTestRegio', '{"lang":"en"}'); } catch (e) { } }, dict);
    await ctx.addInitScript(kwaadInit);
    const pg = await ctx.newPage();
    pg.on('dialog', d => { errs.push(naam + ': venster ' + d.type() + ': ' + d.message().slice(0, 80)); d.dismiss().catch(() => {}); });
    pg.on('pageerror', e => info.push(e.message.slice(0, 120)));
    await pg.goto(url + (stand ? '#' + stand : '')); await pg.waitForTimeout(600);
    ok(await pg.evaluate(() => window.__testKwaadaardig === true && Android.__kwaad === true), naam + ': testbrug met kwaadaardige tekst');
    if (!stand && taal === 'nl') {
      const zt = await kwaadZelftest(pg);
      ok(zt.some(m => /uitgevoerd/.test(m)) && zt.some(m => /als element/.test(m)) && zt.some(m => /javascript/.test(m)) && zt.some(m => /^handler: .*onclick/.test(m)) && zt.includes('omwikkeling: brugantwoord kwaadaardig') && zt.includes('omwikkeling: terugroepfunctie meteen kwaadaardig'), 'zelftest in de skin: ' + zt.length);
    }
    const mis = [];
    const stap = async (wat, f, arg) => {
      await pg.evaluate(([w, f, arg]) => { window.__xssScherm = w; try { const r = window[f] && window[f](arg); return r; } catch (e) { } }, [naam + ' ' + wat, f, arg]);
      await pg.waitForTimeout(150);
      mis.push(...await kwaadControle(pg, naam + ' ' + wat));
    };
    mis.push(...await kwaadControle(pg, naam + ' start'));
    await stap('weer', 'weatherTap');
    await stap('tools', 'renderTools'); await stap('agenda', 'renderCal'); await stap('notities', 'renderNotes');
    await stap('alle apps', 'openDrawer');
    // Zoeken: apps, notities, contacten (de testbrug geeft die bij "melk" en "ki")
    for (const q of ['melk', 'ki', 'a']) {
      await pg.evaluate(q => { const i = document.querySelector('#q'); if (i) { i.value = q; i.dispatchEvent(new Event('input', { bubbles: true })); } }, q);
      await pg.waitForTimeout(350);
      mis.push(...await kwaadControle(pg, naam + ' zoeken ' + q));
    }
    const k = await pg.evaluate(() => { const a = document.querySelector('.app[data-k]'); return a ? a.dataset.k : ''; });
    await stap('menu van een app', 'appSheet', k); await stap('menu van het startscherm', 'homeSheet');
    await pg.evaluate(() => { try { closeSheet(); } catch (e) { } });
    await stap('notitie', 'noteSheet', 'n1'); await pg.evaluate(() => { try { closeSheet(); } catch (e) { } });
    await stap('apps kiezen', 'pickApps', 'pinned'); await stap('uiterlijk', 'openLook');
    await pg.evaluate(() => { try { Android.widgetPicker(); } catch (e) { } }); await pg.waitForTimeout(150);
    mis.push(...await kwaadControle(pg, naam + ' widgets'));
    await pg.evaluate(() => { try { Android.cities('Rot'); } catch (e) { } }); await pg.waitForTimeout(150);
    // Wat alleen Java aanroept: het menu van een app (titel = de naam van de app) en een map een naam geven
    await pg.evaluate(() => { window.__xssScherm = 'nativeSheet'; try { if (typeof nativeSheet === 'function') nativeSheet({ title: 'App van buiten', key: 'com.x/.Main', acts: [['Info', 'info']] }); } catch (e) { } });
    await pg.waitForTimeout(150); mis.push(...await kwaadControle(pg, naam + ' menu van Android'));
    await pg.evaluate(() => { try { closeSheet(); } catch (e) { } try { if (typeof askFolderName === 'function') askFolderName({ name: 'Map van buiten' }); } catch (e) { } });
    await pg.waitForTimeout(150); mis.push(...await kwaadControle(pg, naam + ' mapnaam'));
    await stap('plaats kiezen', 'askPlace');
    // De kaarten na een tik op de tegels nog eens (radio speelt: titel van het nummer)
    await pg.evaluate(() => { try { Android.radio('play'); refreshCards(); } catch (e) { } }); await pg.waitForTimeout(200);
    mis.push(...await kwaadControle(pg, naam + ' radio'));
    const gezien = await pg.evaluate(() => document.body.textContent.split('class="xss-merk"').length - 1);
    ok(gezien > 3, naam + ': de kwaadaardige tekst staat als gewone tekst in de skin (' + gezien + '×)');
    ok(!mis.length, naam + ': niets uitgevoerd of als HTML neergezet' + (mis.length ? ':\n  ' + [...new Set(mis)].slice(0, 30).join('\n  ') : ''));
    await ctx.close();
  }
  ok(!info.length, 'geen fouten in de pagina door de vreemde gegevens' + (info.length ? ': ' + [...new Set(info)].slice(0, 6).join(' | ') : ''));
  await b.close();
  console.log('errors', errs);
})();
