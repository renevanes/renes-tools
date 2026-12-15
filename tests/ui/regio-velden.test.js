// Regio en taal in de velden: elke datum, tijd, elk getal en elke eenheid die Rene ziet volgt Instellingen → Regio en taal,
// ook gegevens die als tekst binnenkomen (de verjaardag uit Contacten: "1956-03-02", "--03-02", "19560302") en bedragen
// in invoervelden (Facturen, Bonnetjes). Daarna een ronde langs alle schermen met een andere keuze (ISO-datum, 12-uurs
// klok, punt als decimaalteken, mijl, Fahrenheit): nergens mag dan nog de vaste Nederlandse notatie staan.
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const b = await chromium.launch();
  const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const ctx = await b.newContext({ viewport: { width: 390, height: 844 }, timezoneId: 'Europe/Amsterdam' });
  const pg = await ctx.newPage();
  pg.on('pageerror', e => errs.push(e.message));
  pg.on('dialog', d => d.dismiss().catch(() => { }));
  await pg.goto('file://' + path.join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);

  // 1. Een datum als tekst (zoals Android hem bewaart) in elke notatie
  {
    const r = await pg.evaluate(() => {
      const uit = {};
      for (const date of ['dmy', 'dmon', 'iso']) {
        rgSave({ date });
        uit[date] = ['1956-03-02', '--03-02', '19560302', '02-03-1956', '2.3.1956', '1956-03-02T00:00:00Z', '0000-03-02', 'onbekend', ''].map(s => fmtDatumVrij(s));
      }
      rgSave({ date: 'dmy' });
      return uit;
    });
    ok(JSON.stringify(r.dmy) === JSON.stringify(['2-3-1956', '2-3', '2-3-1956', '2-3-1956', '2-3-1956', '2-3-1956', '2-3', 'onbekend', '']), 'datum als tekst, 31-10-2026: ' + r.dmy.join(' | '));
    ok(JSON.stringify(r.dmon) === JSON.stringify(['2 mrt 1956', '2 mrt', '2 mrt 1956', '2 mrt 1956', '2 mrt 1956', '2 mrt 1956', '2 mrt', 'onbekend', '']), 'datum als tekst, 31 okt 2026: ' + r.dmon.join(' | '));
    ok(JSON.stringify(r.iso) === JSON.stringify(['1956-03-02', '--03-02', '1956-03-02', '1956-03-02', '1956-03-02', '1956-03-02', '--03-02', 'onbekend', '']), 'datum als tekst, 2026-10-31: ' + r.iso.join(' | '));
    const ong = await pg.evaluate(() => [fmtDatumVrij('1980-02-31'), fmtDatumVrij('1981-02-29'), fmtDatumVrij('--02-29'), fmtDatumVrij('--0517'), fmtDatumVrij(String(+rgToday().slice(0, 4) - 1) + rgToday().slice(4), true)]);
    ok(ong[0] === '1980-02-31' && ong[1] === '1981-02-29' && ong[2] === '29-2' && ong[3] === '17-5' && /\(1 jaar\)$/.test(ong[4]), 'geen datum die niet bestaat (dan de tekst zoals hij was); 1 jaar in het enkelvoud: ' + ong.join(' | '));
    const lf = await pg.evaluate(() => { const v = rgToday(), y = +v.slice(0, 4), k = (v.slice(5)); return [fmtDatumVrij((y - 40) + '-' + k, true), fmtDatumVrij('--' + k, true), rgVrijeLeeftijd(rgVrijeDatum((y - 40) + '-' + k)), rgVrijeLeeftijd(rgVrijeDatum((y - 40) + '-12-31')) <= 40]; });
    ok(/\(40 jaar\)$/.test(lf[0]) && !/jaar/.test(lf[1]) && lf[2] === 40 && lf[3], 'leeftijd erbij (alleen met een jaar; vandaag jarig telt mee): ' + lf[0]);
  }

  // 2. Contacten: de verjaardag volgt de keuze, ook in de wijzigingen
  {
    await pg.evaluate(() => { Android._ct.perm = true; rgSave({ date: 'dmon' }); ctOpen('k1', 1); });
    await pg.waitForTimeout(150);
    const dd = await pg.evaluate(() => [...document.querySelectorAll('#ctd-fields dt')].map(d => [d.textContent, d.nextElementSibling.textContent]));
    const v = (dd.find(x => x[0] === 'Verjaardag') || [])[1] || '';
    ok(/^2 mrt 1956 \(\d+ jaar\)$/.test(v), 'contact: verjaardag als 2 mrt 1956 met leeftijd: ' + v);
    ok(await pg.evaluate(() => /2 mrt 1956/.test($('#ctd-hist').textContent)), 'contact: de wijziging toont de verjaardag ook in de notatie');
    await pg.evaluate(() => { rgSave({ date: 'iso' }); ctRenderDetail(); });
    const v2 = await pg.evaluate(() => [...document.querySelectorAll('#ctd-fields dt')].find(d => d.textContent === 'Verjaardag').nextElementSibling.textContent);
    ok(/^1956-03-02 \(/.test(v2), 'contact: andere notatie, andere weergave: ' + v2);
    await pg.evaluate(() => { cvOpen(2); });
    await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => { const x = $('#cvd-list').textContent; return x.includes('--03-02') && x.includes('1956-03-02'); }), 'versie van de contacten: verjaardag zonder jaar als --03-02 (ISO)');
    await pg.evaluate(() => rgSave({ date: 'dmy' }));
  }

  // 3. Bedragen in invoervelden: met het gekozen decimaalteken tonen, en wat Rene zo typt komt goed aan
  {
    const r = await pg.evaluate(() => {
      rgSave({ dec: '.', grp: ',' });
      const a = [fdIn('1234,56'), fdIn('12,5'), fdIn(''), fdUit('1234.56'), fdUit('1,234.56'), fdUit('12'), fdUit(''), fdUit('veel')];
      rgSave({ dec: ',', grp: '.' });
      const c = [fdIn('1234,56'), fdUit('1234,56'), fdUit('1.234,56'), fdUit('12,5')];
      return { a, c };
    });
    ok(JSON.stringify(r.a) === JSON.stringify(['1234.56', '12.50', '', '1234.56', '1234.56', '12.00', '', 'veel']), 'bedragen met punt: ' + r.a.join(' | '));
    ok(JSON.stringify(r.c) === JSON.stringify(['1234,56', '1234.56', '1234.56', '12.50']), 'bedragen met komma: ' + r.c.join(' | '));
    // Bonnetje: het voorbeeld in het veld en de melding volgen de keuze
    const bon = await pg.evaluate(() => { ['facstuk', 'facbon'].forEach(s => uiLater(document.getElementById('s-' + s))); bonMaak(); rgSave({ dec: '.', grp: ',' }); fdVoorbeelden(); const x = [$('#bon-totaal').placeholder, $('#fs-bedrag').placeholder]; rgSave({ dec: ',', grp: '.' }); fdVoorbeelden(); return x.concat([$('#bon-totaal').placeholder]); });
    const fout = await pg.evaluate(() => { rgSave({ dec: ',', grp: '.' }); const a = [fdUit('12,345'), fdBedragFout('12,345'), fdBedragFout('veel', true), fdBedragFout(''), fdBedragFout('12,5')]; rgSave({ dec: '.', grp: ',' }); a.push(fdBedragFout('veel')); rgSave({ dec: ',', grp: '.' }); return a; });
    ok(fout[0] === '12,345' && fout[1] === 'Bedrag als 123,45' && fout[2] === 'Btw als 21,43' && fout[3] === '' && fout[4] === '' && fout[5] === 'Bedrag als 123.45', 'meer dan twee decimalen niet stil afronden; melding met een voorbeeld in de gekozen notatie: ' + fout.join(' | '));
    ok(bon[0] === '12.50' && bon[1] === '123.45' && bon[2] === '12,50', 'voorbeeldbedragen in de velden volgen de keuze: ' + bon.join(' | '));
  }

  // 4. Vaste getallen in instellingen: stilte in een gesprek, straal van een plek
  {
    const r = await pg.evaluate(() => {
      rgSave({ dec: '.', grp: ',' }); aicRender();
      const a = [...document.querySelectorAll('#aic-talkSilence button')].map(x => x.textContent);
      rgSave({ dec: ',', grp: '.' }); aicRender();
      const c = [...document.querySelectorAll('#aic-talkSilence button')].map(x => x.textContent);
      const s = [aeStraal(200), aeStraal(1000)]; rgSave({ dist: 'mi' }); s.push(aeStraal(200), aeStraal(1000)); rgSave({ dist: 'km', dec: ',', grp: '.' });
      return { a, c, s };
    });
    ok(r.a.join('|') === '1 s|1.3 s|1.6 s|2.2 s' && r.c.join('|') === '1 s|1,3 s|1,6 s|2,2 s', 'stilte voordat hij antwoordt: ' + r.a.join(' ') + ' / ' + r.c.join(' '));
    ok(r.s.join('|') === '200 m|1 km|656 ft|0,6 mi', 'straal van een plek in meter of voet/mijl: ' + r.s.join(' | '));
  }

  // 5. Alle schermen met een andere keuze: geen vaste Nederlandse notatie meer
  {
    await pg.evaluate(() => { rgSave({ date: 'iso', clock: '12', dec: '.', grp: ' ', dist: 'mi', temp: 'f', cur: 'USD', speed: 'mph', size: '1000' }); Android._ct.perm = true; });
    const ids = await pg.evaluate(() => [...document.querySelectorAll('section.screen')].map(s => s.id.slice(2)));
    // Wat bewust zo blijft, met de reden
    const MAG = {
      setregio: ['dmy', 'dmon', '24u', 'km', '°C', '€'], // de voorbeelden van de keuzes zelf
      aizeggen: ['24u'], // voorbeeldzinnen voor de assistent: vast Nederlands, zo ontleedt de app ze
      facstuk: ['€'], facbon: ['€'], // facturen en bonnetjes zijn in euro
    };
    const DAG = /\b(maandag|dinsdag|woensdag|donderdag|vrijdag|zaterdag|zondag)\b/i;
    const RE = [['dmy', /\b\d{1,2}-\d{1,2}-\d{4}\b/], ['dmon', /\b\d{1,2} (jan|feb|mrt|apr|mei|jun|jul|aug|sep|okt|nov|dec)[a-z]*\.? \d{4}\b/i],
      ['24u', /(^|[^:\w])(1[3-9]|2[0-3]):[0-5]\d(?!:)/], ['komma', /\d,\d/], ['km', /\d\s?km\b/], ['°C', /°C/], ['€', /€/]];
    const fout = [];
    for (const id of ids) {
      await pg.evaluate(id => { try { show(id); } catch (e) { } }, id); await pg.waitForTimeout(60);
      const txt = await pg.evaluate(id => { const s = document.getElementById('s-' + id); return s && current === id ? s.innerText : ''; }, id); // alleen wat echt open staat
      for (const line of txt.split('\n')) for (const [n, re] of RE) {
        if (!re.test(line) || (MAG[id] || []).includes(n) || (n === 'dmon' && DAG.test(line))) continue;
        fout.push(id + ' (' + n + '): ' + line.trim().slice(0, 100));
      }
    }
    ok(ids.length > 60 && !fout.length, ids.length + ' schermen volgen een andere keuze' + (fout.length ? ':\n  ' + fout.join('\n  ') : ''));
  }

  console.log('errors', JSON.stringify(errs));
  await b.close();
  process.exit(errs.length ? 1 : 0);
})();
