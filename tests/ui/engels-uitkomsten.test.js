// Teksten die uit Java komen, in het Engels (issue #89): het lijstje na terugzetten (Herstel.ITEMS en de losse regels),
// de foutreden van een export als de brug die teruggeeft, en een bewaarde uitkomst met een HTTP-code bij Foutrapport en
// statistieken ("Versturen lukte niet (HTTP 403)"). In het Nederlands blijft alles zoals het was.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const url = 'file://' + require('path').join(__dirname, 'ui', 'index.html');
  for (const lang of ['en', 'nl']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 } });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto(url); await pg.waitForTimeout(300);
    await pg.evaluate(l => rgSave({ lang: l }), lang); await pg.waitForTimeout(100);
    const en = lang === 'en';
    // Het lijstje na terugzetten
    const lijst = await pg.evaluate(() => {
      const h = Android._hs; h.after = true;
      h.items = [{ id: 'files', name: 'Alle bestanden', used: 'WhatsApp-backup, Gesprekken uitschrijven', ok: false },
        { id: 'wa', name: 'Leesbare WhatsApp-chats', used: 'Worden opnieuw gemaakt uit de WhatsApp-backup (WhatsApp-backup → Leesbare chats)', ok: false, info: true }];
      h.models = {};
      hsList();
      return $('#hs-items').innerText.replace(/\s+/g, ' ');
    });
    ok(en ? /All files/.test(lijst) && /WhatsApp backup, Transcribe calls/.test(lijst) && /Readable WhatsApp chats/.test(lijst) && !/Gesprekken uitschrijven|Leesbare/.test(lijst)
      : /Alle bestanden/.test(lijst) && /WhatsApp-backup, Gesprekken uitschrijven/.test(lijst), lang + ': lijstje na terugzetten (' + lijst.slice(0, 90) + '…)');
    // Foutreden van een export
    const fout = await pg.evaluate(() => { onCarExport('Exporteren lukt niet'); const a = $('#toast').textContent; onArchiveUnpacked('Uitpakken mislukt'); return [a, $('#toast').textContent]; });
    ok(en ? fout[0] === 'Export failed' && fout[1] === 'Unpacking failed' : fout[0] === 'Exporteren lukt niet' && fout[1] === 'Uitpakken mislukt', lang + ': foutreden van een export (' + fout.join(' / ') + ')');
    const gelukt = await pg.evaluate(() => { onCarExport('ok:3'); return $('#toast').textContent; });
    ok(/3/.test(gelukt), lang + ': gelukte export blijft werken');
    // Bewaarde uitkomst met een HTTP-code
    const http = await pg.evaluate(() => [fcUitkomst('Versturen lukte niet (HTTP 403)'), fcUitkomst('Versturen lukte niet (geen verbinding?)'), fcUitkomst('Iets onbekends (HTTP 500)')]);
    ok(en ? http[0] === 'Sending failed (HTTP 403)' && http[1] === 'Sending failed (no connection?)' && http[2] === 'Iets onbekends (HTTP 500)'
      : http[0] === 'Versturen lukte niet (HTTP 403)' && http[1] === 'Versturen lukte niet (geen verbinding?)', lang + ': uitkomst met HTTP-code (' + http.join(' / ') + ')');
    await pg.close();
  }
  await b.close();
  console.log('errors', JSON.stringify(errs));
  process.exit(errs.length ? 1 : 0);
})();
