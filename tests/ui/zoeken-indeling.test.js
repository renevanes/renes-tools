// Zoeken (s-search, 18-overal-zoeken.js): indeling na de schermcheck van 04-12-2026.
// Lege zoekbalk: waarin gezocht wordt als lijst (uit GS, dus altijd volledig; een tool op slot ontbreekt).
// Treffers: groepen als h2 met een vertaalde naam, "Alle N" met een tikvlak van 44 px dat de kop niet hoger maakt,
// markering in de kleuren van het thema en één statusregel voor TalkBack als het zoeken klaar is.
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const b = await chromium.launch();
  const errors = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errors.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 360, height: 640 }, colorScheme: scheme });
    pg.on('pageerror', e => errors.push(e.message));
    await pg.goto('file://' + path.join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    await pg.click('#s-home .hsearch');
    await pg.waitForFunction(() => current === 'search');
    // 1. Lege zoekbalk: de bronnen staan er, met Tools en Instellingen bovenaan
    const bronnen = () => pg.$$eval('#gs-bronnen li', x => x.map(e => e.textContent.trim()));
    let br = await bronnen();
    ok(['Notities', 'Contacten', "Sms'jes", 'WhatsApp', 'Oproepen', 'Uitgeschreven gesprekken', 'Agenda', 'Meldingsgeschiedenis'].every(n => br.includes(n)), scheme + ': lege zoekbalk noemt de bronnen (' + br.join(', ') + ')');
    ok(br[0] === 'Tools (de tegels van het startscherm)' && br[1] === 'Instellingen', scheme + ': Tools en Instellingen bovenaan (' + br.slice(0, 2).join(', ') + ')');
    ok(await pg.isVisible('#gs-hint') && !(await pg.isVisible('#gs-res')), scheme + ': bronnen zichtbaar, geen treffers');
    const kop = await pg.evaluate(() => { const r = $('#gs-bronnen').getBoundingClientRect(); return r.bottom; });
    ok(kop < 640, scheme + ': de hele lijst past op 360×640 zonder scrollen (' + Math.round(kop) + ')');
    // 2. Een tool op slot staat er niet bij
    await pg.evaluate(() => Android.toolSlotSet('notes', true, 'Notities')); await pg.waitForTimeout(150);
    await pg.evaluate(() => { show('home'); show('search'); }); await pg.waitForTimeout(100);
    br = await bronnen();
    ok(!br.includes('Notities') && br.includes('Contacten'), scheme + ': Notities op slot staat niet in de lijst');
    await pg.evaluate(() => Android.toolSlotSet('notes', false, 'Notities')); await pg.waitForTimeout(150);
    await pg.evaluate(() => { show('home'); show('search'); }); await pg.waitForTimeout(100);
    ok((await bronnen()).includes('Notities'), scheme + ': na uitzetten weer wel');

    // 3. Zoeken: groepen als h2, statusregel pas als het klaar is
    await pg.fill('#gs-q', 'piet');
    await pg.waitForFunction(() => !gsData.pending && $('#gs-res .gsg'), null, { timeout: 8000 });
    const groepen = await pg.$$eval('#gs-res .gsg h2 .gsn', x => x.map(e => e.textContent));
    ok(groepen.includes("Sms'jes") && groepen.includes('Uitgeschreven gesprekken'), scheme + ': groepen met hun naam (' + groepen.join(', ') + ')');
    ok(await pg.$$eval('#gs-res h3', x => x.length) === 0, scheme + ': geen h3 meer onder de h1');
    const stand = await pg.textContent('#gs-stand');
    ok(/^\d+ treffers getoond$/.test(stand), scheme + ': statusregel voor TalkBack: ' + stand);
    ok(await pg.getAttribute('#gs-stand', 'role') === 'status', scheme + ': statusregel heeft role=status');
    // "Alle N": tikvlak van 44 px, naam met de groep, en de kop wordt er niet hoger van
    const m = await pg.evaluate(() => {
      const more = $('#gs-res .more'), r = more.getBoundingClientRect();
      // een lange naam (Uitgeschreven gesprekken op 360 px) mag over twee regels; die telt hier niet mee
      const hs = [...document.querySelectorAll('#gs-res .gsg:not(.aigs) h2')].filter(h => h.querySelector('.gsn').getClientRects().length === 1 && h.querySelector('.gsn').getBoundingClientRect().height < 30).map(h => ({ more: !!h.querySelector('.more'), h: Math.round(h.getBoundingClientRect().height) }));
      return { w: r.width, h: r.height, label: more.getAttribute('aria-label'), hs };
    });
    ok(m.w >= 44 && m.h >= 44, scheme + ': Alle N is minstens 44×44 (' + Math.round(m.w) + '×' + Math.round(m.h) + ')');
    ok(/^Alle \d+\+? tonen: /.test(m.label || ''), scheme + ': Alle N heeft een naam met de groep: ' + m.label);
    const met = m.hs.filter(x => x.more).map(x => x.h), zonder = m.hs.filter(x => !x.more).map(x => x.h);
    ok(met.length && zonder.length && Math.max(...met) === Math.max(...zonder), scheme + ': kop met en zonder Alle N even hoog (' + JSON.stringify(m.hs) + ')');
    // Markering in de kleuren van het thema (niet het felgele van de browser), tekst houdt zijn kleur
    const mk = await pg.evaluate(() => { const e = $('#gs-res mark'), s = getComputedStyle(e), p = getComputedStyle(e.parentElement); return { bg: s.backgroundColor, c: s.color, pc: p.color }; });
    ok(mk.bg !== 'rgb(255, 255, 0)' && mk.c === mk.pc, scheme + ': markering volgt het thema (' + mk.bg + ')');
    await pg.screenshot({ path: __dirname + '/shots/zoeken-' + scheme + '.png' });

    // 4. Zoekbalk leeg: status weg, bronnen terug
    await pg.fill('#gs-q', ''); await pg.waitForTimeout(100);
    ok(await pg.textContent('#gs-stand') === '' && await pg.isVisible('#gs-hint'), scheme + ': lege zoekbalk: status leeg, bronnen terug');

    // 5. Engels: groepsnamen en bronnen vertaald, de uitgeschreven gesprekken niet ook "Calls"
    await pg.evaluate(() => show('settings')); await pg.waitForTimeout(100);
    await pg.click('button.strow:has-text("Regio en taal")'); await pg.waitForTimeout(150);
    await pg.selectOption('#rg-lang', 'en'); await pg.waitForTimeout(300);
    await pg.evaluate(() => show('search')); await pg.waitForTimeout(150);
    const brEn = await bronnen();
    ok(brEn.includes('Text messages') && brEn.includes('Transcribed calls') && brEn.includes('Tools (the tiles on the home screen)') && brEn.includes('Settings'), scheme + ': bronnen in het Engels (' + brEn.join(', ') + ')');
    ok(await pg.textContent('#s-search .gs-kop') === 'Searches all at once in', scheme + ': kop in het Engels');
    await pg.fill('#gs-q', 'piet');
    await pg.waitForFunction(() => !gsData.pending && $('#gs-res .gsg'), null, { timeout: 8000 });
    const gEn = await pg.$$eval('#gs-res .gsg h2 .gsn', x => x.map(e => e.textContent));
    ok(gEn.includes('Text messages') && gEn.includes('Transcribed calls') && gEn.filter(x => x === 'Calls').length === 1, scheme + ': groepen in het Engels, één keer Calls (' + gEn.join(', ') + ')');
    ok(/^\d+ results shown$/.test(await pg.textContent('#gs-stand')), scheme + ': statusregel in het Engels');
    ok(/^Show all \d+\+?: /.test(await pg.getAttribute('#gs-res .more', 'aria-label')), scheme + ': naam van Alle N in het Engels');
    await pg.close();
  }
  await b.close();
  console.log('errors', errors);
  process.exit(errors.length ? 1 : 0);
})();
