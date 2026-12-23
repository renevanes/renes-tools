// Bankzaken: ontgrendelen, importeren, overzicht, boekingen, regels, lokale AI, automatisch ophalen, op slot en wissen.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const errs = []; pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    await pg.evaluate(() => { window.BK_VANDAAG = '2026-10-31'; });
    const ok = (c, wat) => { if (!c) errs.push('mislukt: ' + wat); };
    const tekst = async s => (await pg.textContent(s)) || '';

    // Tegel en op slot: het centrale slotscherm (Bankzaken heeft geen eigen slotscherm of ontgrendelknop)
    ok(await pg.opScherm('#tile-bank'), 'tegel Bankzaken zichtbaar');
    await pg.click('#tile-bank'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => tsZichtbaar() && ts.tool === 'bank' && current !== 'bank'), 'begint op slot: eerst het slotscherm');
    ok(await pg.locator('#s-bank button', { hasText: 'Ontgrendelen' }).count() === 0, 'geen eigen ontgrendelknop');
    // Ontgrendelen mislukt: melding op het slotscherm, Bankzaken blijft dicht
    await pg.evaluate(() => { Android._tslot.nee = 'Niet ontgrendeld'; });
    await pg.click('#ts-open'); await pg.waitForTimeout(250);
    ok((await tekst('#ts-msg')).includes('Niet ontgrendeld') && await pg.evaluate(() => current !== 'bank' && !Android._bank.open), 'mislukte ontgrendeling: blijft op slot');
    // Openen lukt niet (een fout van Java): de melding in Bankzaken, verder niets
    await pg.evaluate(() => { Android._bank.ontgrendelFout = 'Openen lukt niet'; });
    await pg.click('#ts-open'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => current) === 'bank', 'scherm Bankzaken open');
    ok((await tekst('#bk-msg')).includes('Openen lukt niet') && await pg.isVisible('#bk-dicht') && !(await pg.isVisible('#bk-los')), 'fout bij openen: melding, blijft dicht');
    ok(await pg.evaluate(() => Android._bank.secure), 'schermbeveiliging aan (geen schermafdrukken)');
    await pg.evaluate(() => { Android._bank.ontgrendelFout = ''; goBack(); }); await pg.waitForTimeout(100);
    await pg.click('#tile-bank'); await pg.waitForTimeout(150); await pg.click('#ts-open'); await pg.waitForTimeout(300);
    // Ontgrendelen loopt via een terugroepfunctie van de testbrug: onder belasting (12 tests tegelijk) soms later dan 300 ms
    await pg.waitForFunction(() => ['#bk-los', '#bk-leeg'].every(s => document.querySelector(s)?.offsetParent), null, { timeout: 5000 }).catch(() => {});
    ok(await pg.isVisible('#bk-los') && await pg.isVisible('#bk-leeg') && !(await pg.isVisible('#bk-dicht')), 'open en nog leeg');
    ok(await pg.evaluate(() => JSON.stringify(Android._bank.calls.filter(c => c[0] === 'unlock' || c[0] === 'vanzelf' || c[0] === 'vraag'))) === '[["unlock"],["unlock"]]', 'opent alleen met de ontgrendeling van het slotscherm');
    ok((await tekst('#bk-leeg')).includes('Rabobank'), 'Rabobank automatisch ophalen aangeboden');

    // Automatisch ophalen bij de Rabobank (nog niets: 13 maanden terug)
    await pg.click('#bk-leeg .bk-auto-lijst button'); await pg.waitForTimeout(100);
    const k = await pg.evaluate(() => Android._bank.calls.find(c => c[0] === 'koppel'));
    ok(k && k[1] === 'rabobank' && /^2025-(09|10)-/.test(k[2]), 'ophalen gestart voor Rabobank vanaf 13 maanden terug: ' + JSON.stringify(k));
    // Uitkomst van het ophalen, na terugkomen in de app
    await pg.evaluate(() => { Android._bank.uitkomst = JSON.stringify({ bank: 'Rabobank', bestanden: [{ ok: true, sum: { nieuw: 0, dubbel: 0 } }] }); onResumeApp(); });
    await pg.waitForTimeout(150);
    ok((await tekst('#toast')).includes('Rabobank: 0 nieuwe boekingen'), 'melding na automatisch ophalen');

    // Zelf importeren
    await pg.click('#bk-leeg button.big'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => JSON.stringify(Android._bank.calls.find(c => c[0] === 'import'))) === '["import",true]', 'importeren: bronbestand verwijderen staat standaard aan');
    ok(await pg.isVisible('#modal.on') && (await tekst('#modal')).includes('nieuwe boekingen') && (await tekst('#modal')).includes('foto.jpg'), 'uitkomst met nieuwe boekingen en wat niet lukte');
    await pg.click('#modal button:has-text("OK")'); await pg.waitForTimeout(200);
    // Nieuwe rekening: privé of zakelijk?
    ok(await pg.isVisible('#modal.on') && (await tekst('#modal')).includes('Privé of zakelijk') && (await tekst('#modal')).includes('NL20'), 'vraagt bij een nieuwe rekening of hij privé of zakelijk is');
    await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._bank.data.rek['NL20INGB0001234567'].soort === 'prive') && !(await pg.isVisible('#modal.on')), 'privé bewaard');

    // Overzicht laatste 3 maanden
    await pg.selectOption('#bk-periode', 'm3'); await pg.waitForTimeout(150);
    ok((await tekst('#bk-periode-txt')).includes('nieuwste boeking 30 okt 2026'), 'datum van de nieuwste boeking');
    const ov = await tekst('#bk-overzicht');
    ok(ov.includes('€ 9.325,00'), 'inkomsten: salaris + terugbetaling');
    ok(ov.includes('€ 4.549,11'), 'uitgaven zonder sparen');
    ok(ov.includes('€ 600,00'), 'gespaard apart');
    ok(ov.includes('Wonen') && ov.includes('Boodschappen') && ov.includes('Abonnementen') && ov.includes('Energie & water'), 'categorieën herkend');
    ok(ov.includes('Vaste lasten') && ov.includes('Netflix International') && ov.includes('maandelijks'), 'vaste lasten gevonden');
    ok(ov.includes('Saldo') && ov.includes('Per maand'), 'saldo en maanden');
    await pg.selectOption('#bk-uit-soort', 'naam'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-overzicht')).includes('<img src=x onerror=alert(1)>') && await pg.$('#s-bank img') === null, 'namen uit afschriften alleen als tekst (geen HTML)');
    await pg.selectOption('#bk-uit-soort', 'cat'); await pg.waitForTimeout(100);
    await pg.screenshot({ path: __dirname + '/shots/bankzaken-' + scheme + '.png', fullPage: true });

    // Categorie aantikken → boekingen
    await pg.click('#bk-overzicht .bk-bar:has-text("Wonen")'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => bk.tab) === 'boekingen' && (await tekst('#bk-lijst-telling')).startsWith('3 boekingen'), 'Wonen: 3 boekingen');
    await pg.selectOption('#bk-cat', ''); await pg.fill('#bk-zoek', '23,45'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-lijst')).includes('ALBERT HEIJN'), 'zoeken op bedrag');
    await pg.fill('#bk-zoek', 'kapper'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-lijst')).includes('Kapper Knip') && (await tekst('#bk-lijst')).includes('Persoonlijke verzorging'), 'zoeken op naam, kapper herkend');

    // Lokale AI: vraag en analyse
    await pg.click('#bk-tab-ai'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-ai-model')).includes('onthoudt niets'), 'uitleg: AI op de telefoon, onthoudt niets');
    await pg.click('#bk-ai-chips button:has-text("Waar gaat mijn geld heen")'); await pg.waitForTimeout(300);
    const v = await pg.evaluate(() => Android._bank.ai[0]);
    ok(v.mode === 'vraag' && v.messages.length === 1 && v.messages[0].content.includes('Inkomsten') && v.messages[0].content.includes('Wonen'), 'vraag met cijfers naar de lokale AI');
    ok((await tekst('#bk-ai-uit')).includes('Wonen'), 'antwoord getoond');
    await pg.click('#bk-ai-sam'); await pg.waitForTimeout(300);
    ok((await tekst('#bk-ai-uit')).includes('<script>abonnementen</script>') && await pg.$('#bk-ai-uit script') === null, 'antwoord van de AI alleen als tekst');
    await pg.fill('#bk-ai-in', 'Hoeveel gaf ik uit bij Jumbo?'); await pg.click('#bk-ai-stuur'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => Android._bank.ai[2].messages[0].content.includes('Boekingen die bij de vraag passen (3')), 'vraag over een winkel: die boekingen erbij');

    // Beheer: AI-voorstellen voor categorieën
    await pg.click('#bk-tab-beheer'); await pg.waitForTimeout(150);
    ok((await tekst('#bk-zonder')).includes('staan nog bij Overig'), 'aantal zonder categorie');
    await pg.click('#bk-ai-cat'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => Android._bank.ai[3].mode === 'categorie' && Android._bank.ai[3].messages[0].content.includes('Categorieën voor privé: Boodschappen') && !Android._bank.ai[3].messages[0].content.includes('voor zakelijk')), 'categorieën-vraag met de lijst');
    ok(await pg.$$eval('#bk-ai-cat-uit .bk-voorstel', l => l.length) === 1 && await pg.$('#bk-ai-cat-uit img') === null, 'één bruikbaar voorstel (onbekende categorie genegeerd), naam als tekst');
    await pg.click('#bk-ai-cat-uit button.big'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._bank.data.rules.length === 1 && Android._bank.data.rules[0].cat === 'Persoonlijke verzorging'), 'voorstel overgenomen als regel');
    ok((await tekst('#bk-regels')).includes('Persoonlijke verzorging'), 'regel zichtbaar onder Mijn regels');
    ok((await tekst('#bk-veilig')).includes('AES-256-GCM') && (await tekst('#bk-veilig')).includes('15 minuten'), 'uitleg beveiliging');

    // Regel via een boeking
    await pg.click('#bk-tab-boekingen'); await pg.fill('#bk-zoek', 'restaurant'); await pg.waitForTimeout(100);
    await pg.click('#bk-lijst .bk-tx'); await pg.waitForTimeout(150);
    await pg.click('#sheet button:has-text("Altijd zo indelen")'); await pg.waitForTimeout(150);
    await pg.click('#sheet button:has-text("Vrije tijd & sport")'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._bank.data.rules[0].p === 'restaurant de kade' && Android._bank.data.rules[0].cat === 'Vrije tijd & sport'), 'regel gemaakt vanuit een boeking');
    ok((await tekst('#bk-lijst')).includes('Vrije tijd & sport'), 'boekingen direct anders ingedeeld');

    // Import op de achtergrond klaar terwijl het scherm een oudere versie had: niets kwijt, scherm bijgewerkt
    await pg.evaluate(() => { Android._bank.data.rev += 1; Android._bank.data.tx.push(Object.assign({}, Android._bank.data.tx[0], { id: 'laat', cp: 'Later Geimporteerd' })); });
    await pg.click('#bk-lijst .bk-tx'); await pg.waitForTimeout(150);
    await pg.click('#sheet button:has-text("Categorie wijzigen")'); await pg.waitForTimeout(150);
    await pg.click('#sheet button:has-text("Reizen & vakantie")'); await pg.waitForTimeout(200);
    ok(await pg.isVisible('#modal.on') && (await tekst('#modal')).includes('intussen iets geïmporteerd'), 'oudere versie: opslaan geweigerd met uitleg');
    ok(await pg.evaluate(() => Android._bank.data.tx.some(t => t.id === 'laat') && bk.store.tx.some(t => t.id === 'laat')), 'de import blijft bewaard en staat in het scherm');
    await pg.click('#modal button:has-text("OK")'); await pg.waitForTimeout(100);
    // Vergelijking met de periode ervoor
    ok(await pg.evaluate(() => JSON.stringify(bkVorige('2026-09-01', '2026-11-03'))) === '["2026-06-01","2026-08-03"]', 'vorige periode: zelfde stuk maanden ervoor');
    ok(await pg.evaluate(() => JSON.stringify(bkVorige('2026-03-01', '2026-03-31'))) === '["2026-02-01","2026-02-28"]', 'vorige maand afgekapt op de maandlengte');
    ok(await pg.evaluate(() => JSON.stringify(bkVorige('2026-10-10', '2026-10-19'))) === '["2026-09-30","2026-10-09"]', 'andere periode: even lang ervoor');

    // Meerdere rekeningen: een zakelijke rekening erbij, met geld van zakelijk naar privé
    await pg.evaluate(() => { const d = Android._bank.data, z = 'NL99RABO0123456789', p = 'NL20INGB0001234567';
      const add = o => d.tx.push(Object.assign({ acc: z, ci: '', ds: '', ty: '', src: 'Rabobank', in: 1 }, o));
      add({ id: 'z1', d: '2026-10-10', a: 500000, cp: 'Klant B.V.', ds: 'Factuur 2026-014' });
      add({ id: 'z2', d: '2026-10-11', a: -12000, cp: 'Amazon Web Services EMEA', ds: 'AWS' });
      add({ id: 'z3', d: '2026-10-12', a: -4500, cp: 'Restaurant De Kade', ds: '' });
      add({ id: 'z4', d: '2026-10-28', a: -200000, cp: 'R van Es', ci: p, ds: 'Opname' });
      d.tx.push({ id: 'p9', acc: p, d: '2026-10-28', a: 200000, cp: 'Mijn Bedrijf', ci: z, ds: 'Opname', ty: '', src: 'ING', in: 1 });
      d.rev += 1; bkTab('overzicht'); bkLaad(); });
    await pg.waitForTimeout(150);
    ok(await pg.isVisible('#modal.on') && (await tekst('#modal')).includes('NL99'), 'vraagt naar de nieuwe zakelijke rekening');
    await pg.click('#modal-cancel'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._bank.data.rek['NL99RABO0123456789'].soort === 'zakelijk'), 'zakelijk bewaard');
    ok(await pg.$$eval('#bk-rek option', l => ['alle', 'prive', 'zakelijk', 'NL20INGB0001234567', 'NL99RABO0123456789'].every(v => l.some(o => o.value === v))) && await pg.isVisible('#bk-rek'), 'kiezen: alle, privé, zakelijk of één rekening');
    const tot = await pg.evaluate(() => { const o = {}; for (const x of ['alle', 'prive', 'zakelijk']) { $('#bk-rek').value = x; const [a, b] = bkPeriodeVan(); o[x] = bkTotalen(bkSelectie(a, b)); } $('#bk-rek').value = 'alle'; return o; });
    ok(tot.zakelijk.in === 500000 && tot.zakelijk.uit === 16500 && tot.zakelijk.naarPrive === 200000, 'zakelijk: omzet, kosten en privé-opname apart: ' + JSON.stringify(tot.zakelijk));
    ok(tot.prive.in === tot.alle.in - 500000 + 200000 && tot.alle.uit === tot.prive.uit + 16500 && tot.alle.naarPrive === 0, 'privé: uit eigen bedrijf telt als inkomsten; samen telt het geld ertussen niet mee');
    await pg.selectOption('#bk-rek', 'alle'); await pg.waitForTimeout(150);
    ok((await tekst('#bk-overzicht')).includes('Privé en zakelijk'), 'alle rekeningen: privé en zakelijk apart');
    await pg.selectOption('#bk-rek', 'zakelijk'); await pg.waitForTimeout(150);
    const zo = await tekst('#bk-overzicht');
    ok(zo.includes('Kosten') && zo.includes('Resultaat') && zo.includes('Naar privé') && zo.includes('Software & abonnementen') && zo.includes('Representatie') && !zo.includes('Boodschappen'), 'zakelijk overzicht: kosten, resultaat, zakelijke categorieën');
    ok(await pg.evaluate(() => bkFeiten('').includes('Omzet en inkomsten € 5.000,00') && bkFeiten('').includes('zakelijk')), 'de AI krijgt zakelijke cijfers');
    await pg.selectOption('#bk-rek', 'prive'); await pg.waitForTimeout(150);
    ok((await tekst('#bk-overzicht')).includes('Uit eigen bedrijf') && !(await tekst('#bk-overzicht')).includes('Software & abonnementen'), 'privé overzicht: uit eigen bedrijf, geen zakelijke kosten');
    // Categorie kiezen op een zakelijke boeking: zakelijke categorieën
    await pg.selectOption('#bk-rek', 'zakelijk'); await pg.click('#bk-tab-boekingen'); await pg.fill('#bk-zoek', 'klant'); await pg.waitForTimeout(150);
    await pg.click('#bk-lijst .bk-tx'); await pg.click('#sheet button:has-text("Categorie wijzigen")'); await pg.waitForTimeout(150);
    ok((await tekst('#sheet')).includes('Omzet') && !(await tekst('#sheet')).includes('Boodschappen'), 'zakelijke boeking: zakelijke categorieën om uit te kiezen');
    await pg.evaluate(() => closeSheet());
    // Zelf toegevoegde zakelijke rekening die later ook geïmporteerd wordt: geen eindeloze vraag; zonder import telt geld uit je bedrijf mee
    const extra = await pg.evaluate(() => { const d = Android._bank.data, k = 'NL77KNAB0123456789', p = 'NL20INGB0001234567';
      d.eigen = (d.eigen || []).concat([{ iban: k, naam: 'BV', soort: 'zakelijk' }]);
      d.tx.push({ id: 'k1', acc: p, d: '2026-10-29', a: 150000, cp: 'Mijn BV', ci: k, ds: 'Dividend', ty: '', src: 'ING', in: 1 });
      d.tx.push({ id: 'k2', acc: 'NL99RABO0123456789', d: '2026-10-29', a: 121000, cp: 'Klant Twee', ci: '', ds: 'Factuur 15 incl. btw', ty: '', src: 'Rabobank', in: 1 });
      d.rev += 1; bkLaad();
      $('#bk-rek').value = 'alle'; const [a, b] = bkPeriodeVan(); const tt = bkTotalen(bkSelectie(a, b));
      return { modal: !!document.querySelector('#modal.on'), cat1: bkCat(d.tx.find(t => t.id === 'k1')), cat2: bkCat(d.tx.find(t => t.id === 'k2')), soort: bkSoort(d.tx.find(t => t.id === 'k1')), inn: tt.in }; });
    await pg.waitForTimeout(200);
    ok(!extra.modal && !(await pg.isVisible('#modal.on')), 'rekening met soort in "eigen": geen vraag meer');
    ok(extra.cat1 === 'Uit eigen bedrijf' && extra.soort === 'in', 'geld van een zelf toegevoegde (niet geïmporteerde) zakelijke rekening telt als inkomsten: ' + JSON.stringify(extra));
    ok(extra.cat2 === 'Omzet', 'betaling van een klant "incl. btw" is omzet, geen btw: ' + extra.cat2);
    await pg.click('#bk-tab-overzicht'); await pg.waitForTimeout(100);

    // Beheer: soort wijzigen
    await pg.click('#bk-tab-beheer'); await pg.waitForTimeout(100);
    ok((await tekst('#bk-rekeningen')).includes('zakelijk') && (await tekst('#bk-rekeningen')).includes('privé'), 'Mijn rekeningen toont privé en zakelijk');
    await pg.click('#bk-rekeningen .bk-rij:has-text("NL99") button'); await pg.waitForTimeout(100);
    await pg.click('#sheet button:has-text("Privérekening")'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._bank.data.rek['NL99RABO0123456789'].soort === 'prive'), 'soort te wijzigen');
    ok(await pg.evaluate(() => !!document.querySelector('#sheet.on .sheet-tegel[aria-pressed=true][data-icon=user]')), 'menu blijft open: Privérekening gevuld');
    await pg.click('#sheet button:has-text("Zakelijke rekening")'); await pg.waitForTimeout(150);
    await pg.evaluate(() => closeSheet());
    await pg.click('#bk-tab-boekingen'); await pg.selectOption('#bk-rek', 'alle'); await pg.fill('#bk-zoek', 'restaurant'); await pg.waitForTimeout(150);

    // Open boeking-menu en dan app uit beeld: menu dicht en leeg
    await pg.click('#bk-lijst .bk-tx'); await pg.waitForTimeout(150);

    // App uit beeld: alles uit het geheugen
    await pg.evaluate(() => onPauseApp()); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => bk.store === null) && (await tekst('#bk-overzicht')) === '' && !(await pg.isVisible('#bk-los')) && !(await pg.isVisible('#bk-dicht')), 'app uit beeld: gegevens weg uit het geheugen');
    ok(!(await pg.isVisible('#sheet.on')) && (await tekst('#sheet-title')) === '' && (await tekst('#bk-lijst-telling')) === '' && await pg.$$eval('#bk-rek option', l => l.length) === 0, 'ook geen open menu of tekst met gegevens meer');
    await pg.evaluate(() => { Android._bank.open = false; onToolSlotWeg(''); onResumeApp(); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => tsZichtbaar() && ts.tool === 'bank' && current === 'bank') && !(await pg.isVisible('#bk-los')), 'terug in de app: op slot (het slotscherm)');

    // Een afschrift dat aan het inlezen was toen Bankzaken op slot ging (scherm uit): Java maakt het af, de uitslag pas na ontgrendelen
    await pg.evaluate(() => onBankImport({ bestanden: [{ naam: 'afschrift.csv', ok: true, sum: { bank: 'ING', nieuw: 3, dubbel: 0 } }] }));
    await pg.waitForTimeout(100);
    ok(!(await pg.isVisible('#modal.on')) && await pg.evaluate(() => !!bk.importUit), 'op slot: de uitslag wacht');
    // Weg uit Bankzaken: op slot en schermbeveiliging uit
    await pg.click('#ts-open'); await pg.waitForTimeout(250);
    ok(await pg.isVisible('#bk-los'), 'weer open');
    await pg.waitForSelector('#modal.on', { timeout: 3000 }).catch(() => {});
    ok((await tekst('#modal')).includes('3 nieuwe boekingen') && await pg.evaluate(() => !bk.importUit), 'na ontgrendelen: de uitslag van het inlezen');
    await pg.click('#modal button:has-text("OK")'); await pg.waitForTimeout(200);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current) === 'home' && await pg.evaluate(() => !Android._bank.open && !Android._bank.secure && bk.store === null), 'weg uit Bankzaken: op slot, beveiliging uit, geheugen leeg');

    // Wissen
    await pg.click('#tile-bank'); await pg.waitForTimeout(100); await pg.click('#ts-open'); await pg.waitForTimeout(250);
    await pg.click('#bk-tab-beheer'); await pg.waitForTimeout(100);
    await pg.click('#bk-p-beheer .bk-gevaar'); await pg.waitForTimeout(100);
    await pg.click('#modal button:has-text("Wissen")'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => Android._bank.data === null) && !(await pg.isVisible('#bk-los')), 'alles gewist');
    await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => tsZichtbaar() && ts.tool === 'bank') && /De eerste keer maakt Bankzaken een sleutel/.test(await tekst('#ts-msg')), 'opnieuw beginnen: het slotscherm, voor een nieuwe sleutel');
    await pg.evaluate(() => goBack());
    console.log(scheme, 'errors', errs);
    await pg.close();
  }
  await b.close();
})();
