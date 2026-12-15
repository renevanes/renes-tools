// Verjaardagen uit Contacten: als eigen agenda in Agenda (alleen weergave, uit te zetten, tik opent het contact)
// en als bron Verjaardagen in Signalen (op de dag zelf, en als je wilt een paar dagen van tevoren).
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const browser = await chromium.launch(), errors = [];
  for (const colorScheme of ['light', 'dark']) {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 }, colorScheme, timezoneId: 'Europe/Amsterdam' });
    page.on('pageerror', e => errors.push(colorScheme + ': ' + e.message));
    const ok = (v, m) => { console.log((v ? '✓ ' : '✗ ') + m); if (!v) errors.push(colorScheme + ': ' + m); };
    await page.goto('file://' + path.join(__dirname, 'ui/index.html'));
    await page.waitForTimeout(250);

    // ----- Agenda
    await page.evaluate(() => { Android._ct.perm = true; Android._agJarig([{ naam: 'Oma <b>Jansen</b>', lookup: 'k1', jaar: 1938, over: 0 }, { naam: 'Kees', lookup: 'k2', over: 1 }]); agView = 'week'; agKlaar = true; agAnker = rgToday(); show('agenda'); agZicht('lijst'); });
    await page.waitForTimeout(150);
    const rij = await page.evaluate(() => { const b = [...document.querySelectorAll('#ag-lijst .ag-item')].find(x => x.dataset.id.startsWith('v')); return b ? { tekst: b.textContent, html: b.innerHTML, id: b.dataset.id, kleur: b.style.getPropertyValue('--ag') } : null; });
    const jaar = await page.evaluate(() => +rgToday().slice(0, 4));
    ok(!!rij && rij.tekst.includes('wordt ' + (jaar - 1938)) && rij.tekst.includes('Verjaardagen') && rij.tekst.includes('Hele dag') && !/<b>Jansen/.test(rij.html.replace(/&lt;/g, '<').replace('<b translate', '')) && rij.html.includes('&lt;b&gt;'), 'verjaardag in de lijst: leeftijd, agenda Verjaardagen, hele dag, naam als tekst (' + (rij && rij.tekst) + ')');
    ok(await page.evaluate(() => [...document.querySelectorAll('#ag-lijst .ag-item')].some(b => b.textContent.includes('Kees jarig'))), 'zonder geboortejaar: "Kees jarig"');
    await page.click('#ag-lijst .ag-item[data-id="' + rij.id + '"]');
    await page.waitForTimeout(120);
    ok(await page.evaluate(() => current === 'agenda' && $('#sheet').classList.contains('on') && $('#sheet-acts').textContent.includes('Open in Contacten')), 'tik op een verjaardag: geen bewerkscherm maar een menu met Open in Contacten');
    ok(await page.evaluate(() => $('#sheet-title').textContent === 'Oma <b>Jansen</b>' && $('#sheet-sub').textContent.includes('Wordt')), 'menu: naam als tekst, wordt … en de datum');
    await page.evaluate(() => { const b = [...document.querySelectorAll('#sheet-acts button')].find(x => x.textContent.includes('Open in Contacten')); b.click(); });
    await page.waitForTimeout(150);
    ok(await page.evaluate(() => current === 'contact' && ctCur === 'k1'), 'Open in Contacten opent het contact (' + await page.evaluate(() => current) + ')');
    // zoeken over jaren vindt de verjaardag één keer
    await page.evaluate(() => { show('agenda'); $('#ag-zoek').value = 'Kees'; agZoekNu(); });
    await page.waitForTimeout(80);
    ok(await page.evaluate(() => document.querySelectorAll('#ag-lijst .ag-item').length === 1), 'zoeken op de naam: één keer, de eerstvolgende');
    await page.evaluate(() => { $('#ag-zoek').value = ''; agLaad(); });
    // uitzetten in de instellingen
    await page.evaluate(() => show('agaset'));
    await page.waitForTimeout(80);
    ok(await page.isVisible('#ag-jarig') && (await page.getAttribute('#ag-jarig', 'aria-checked')) === 'true', 'Agenda → Instellingen: schakelaar Verjaardagen, standaard aan');
    await page.click('#ag-jarig');
    await page.waitForTimeout(60);
    await page.evaluate(() => { show('agenda'); agZicht('lijst'); });
    await page.waitForTimeout(80);
    ok(await page.evaluate(() => ![...document.querySelectorAll('#ag-lijst .ag-item')].some(b => b.dataset.id.startsWith('v'))), 'uit: geen verjaardagen meer in de agenda');
    await page.evaluate(() => Android.agendaZet(JSON.stringify({ verjaardagen: true })));
    // dubbel met een verjaardagsagenda op de telefoon
    await page.evaluate(() => { const st = Android._agInit(); st.perm = true; st.extern.push({ id: 'x77_1', titel: 'Kees verjaardag', plek: '', notitie: '', dag: rgDayAdd(rgToday(), 1), eind: rgDayAdd(rgToday(), 1), van: '', tot: '', heleDag: true, herhaal: '', totDag: '', kalender: '1', naam: 'Agenda', kleur: '#1A73E8', ext: 77 }); agZicht('lijst'); });
    await page.waitForTimeout(80);
    ok(await page.evaluate(() => [...document.querySelectorAll('#ag-lijst .ag-item')].filter(b => /Kees/.test(b.textContent)).length === 1), 'staat de verjaardag al in een agenda op de telefoon, dan één keer');

    // Contacten op slot (Extra ontgrendelen): geen verjaardagen in Agenda of Overal zoeken
    const dicht = await page.evaluate(() => { const oud = window.tsVerborgen; window.tsVerborgen = t => t === 'contacts';
      agZicht('lijst'); const ag = [...document.querySelectorAll('#ag-lijst .ag-item')].some(b => b.dataset.id.startsWith('v'));
      const gs = (gsAgenda('Oma') || { items: [] }).items.length; window.tsVerborgen = oud; agZicht('lijst'); return { ag, gs }; });
    ok(!dicht.ag && dicht.gs === 0, 'Contacten op slot: verjaardagen verborgen in Agenda en Overal zoeken (' + JSON.stringify(dicht) + ')');
    ok(await page.evaluate(() => (gsAgenda('Oma') || { items: [] }).items.length === 1), 'Contacten open: Overal zoeken vindt de verjaardag');

    // ----- Signalen
    await page.evaluate(() => { show('signalen'); });
    await page.waitForTimeout(100);
    ok(await page.evaluate(() => snSoortenVrij().includes('verjaardagen')), 'Signalen: bron Verjaardagen is te kiezen');
    await page.evaluate(() => snBronNieuw('verjaardagen'));
    await page.waitForTimeout(100);
    ok(await page.evaluate(() => !$('#snb-r-jvooraf').hidden && $('#snb-r-elke').hidden && $('#snb-r-url').hidden && $('#snb-uitleg').textContent.includes('jarig')), 'bron: keuze van tevoren, geen adres of ritme, uitleg zichtbaar');
    await page.selectOption('#snb-jvooraf', '3');
    await page.evaluate(() => snbBewaar());
    await page.waitForTimeout(150);
    const b = await page.evaluate(() => snBronnen().find(x => x.soort === 'verjaardagen'));
    ok(!!b && b.dagenVooraf === 3 && b.elke === 1 && b.naam === 'Verjaardagen', 'bewaard met 3 dagen van tevoren (' + JSON.stringify(b) + ')');
    // een bericht van Verjaardagen: geen knop In agenda zetten, wel naar het contact
    await page.evaluate(() => { const st = Android._snInit(); st.items.unshift({ id: 'ijarig', bron: snBronnen().find(x => x.soort === 'verjaardagen').id, bronNaam: 'Verjaardagen', soort: 'verjaardagen', tool: 'contacts', titel: 'Vandaag jarig: Kees', tekst: '', link: '', open: 'contact:k2', gevonden: Date.now(), dag: rgToday(), tijd: '', status: 'nieuw', later: 0, gemeld: true }); snLaad(); sn.item = 'ijarig'; show('snitem'); });
    await page.waitForTimeout(100);
    ok(await page.evaluate(() => $('#sni-agenda').hidden && !$('#sni-web').hidden && $('#sni-web').textContent.includes('Contacten')), 'bericht: Open in Contacten, niet In agenda zetten');
    await page.evaluate(() => sniWeb());
    await page.waitForTimeout(150);
    ok(await page.evaluate(() => current === 'contact' && ctCur === 'k2'), 'Open in Contacten vanuit Signalen');
    ok(await page.evaluate(() => snDoel({ open: 'contact:x"><img src=x onerror=alert(1)>' }) === '' && snDoel({ open: 'javascript:alert(1)' }) === ''), 'alleen bestemmingen die Signalen zelf zet');

    await page.screenshot({ path: path.join(__dirname, 'shots', 'verjaardagen-' + colorScheme + '.png'), fullPage: true });
    await page.close();
  }
  await browser.close();
  console.log('errors', errors);
  process.exit(errors.length ? 1 : 0);
})();
