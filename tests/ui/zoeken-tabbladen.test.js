// Zoeken (s-search): treffers per categorie (wens van Rene, 12-12-2026). Tabblad Alles met per categorie de 3 beste,
// de categorieën op relevantie; een tabblad per categorie met alles, 25 per pagina en een paginator; losse woorden.
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const b = await chromium.launch();
  const errors = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errors.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errors.push(e.message));
    await pg.goto('file://' + path.join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    await pg.evaluate(() => { const n = notesGet(); n.push({ id: 'wm', title: 'Wachtwoord manager', text: 'Kluis voor alle inlogs', items: [], updated: Date.now() - 9e8 });
      n.push({ id: 'w2', title: 'Boodschappen', text: 'manager bellen over het wachtwoord van de wifi', items: [], updated: Date.now() }); });
    await pg.evaluate(() => show('search'));
    const klaar = () => pg.waitForFunction(() => !gsData.pending && $('#gs-res .gsg'), null, { timeout: 8000 });

    // 1. Losse woorden: andere volgorde vindt de notitie; de titel die past gaat voor een tekst waarin de woorden staan
    await pg.fill('#gs-q', 'manager wachtwoord'); await klaar();
    const tabs = () => pg.$$eval('#gs-tabs [role=tab]', x => x.map(e => e.dataset.tab));
    let tb = await tabs();
    ok(tb[0] === 'alles' && tb.includes('notes') && tb.includes('sms'), scheme + ': tabbladen Alles en per categorie (' + tb.join(', ') + ')');
    ok(tb.indexOf('notes') < tb.indexOf('sms'), scheme + ': Notities (titel past) vóór Sms\'jes (alleen in de tekst)');
    const eersteCat = await pg.$eval('#gs-res .gsg h2 .gsn', e => e.textContent);
    ok(eersteCat === 'Notities', scheme + ': samenvatting begint met de best passende categorie (' + eersteCat + ')');
    const notes = await pg.$$eval('#gs-res .gi[data-k="notes"] b', x => x.map(e => e.textContent));
    ok(notes.length === 2 && notes[0] === 'Wachtwoord manager', scheme + ': beide notities, de passende titel eerst (' + notes.join(' / ') + ')');
    ok(await pg.$$eval('#gs-res .gi[data-k="notes"] mark', x => x.length) >= 2, scheme + ': beide woorden gemarkeerd');
    ok(await pg.getAttribute('#gs-tabs [data-tab="alles"]', 'aria-selected') === 'true', scheme + ': Alles is gekozen');

    // Accenten: "café" vindt een notitie met café, ook als cafe getypt
    await pg.evaluate(() => notesGet().push({ id: 'cf', title: 'Afspraak in het café', text: '', items: [], updated: Date.now() }));
    for (const q of ['café', 'cafe afspraak']) { await pg.fill('#gs-q', q); await klaar(); ok((await pg.$$eval('#gs-res .gi[data-k="notes"] b', x => x.map(e => e.textContent))).includes('Afspraak in het café'), scheme + ': ' + q + ' vindt de notitie met café'); }
    // De tool Wachtwoordkluis: "wachtwoord manager" vindt hem, en Functies van de app staat dan bovenaan
    if (await pg.evaluate(() => !!document.querySelector('#s-wachtwoordkluis, [id^="s-wachtwoord"]'))) {
      await pg.fill('#gs-q', 'wachtwoord manager'); await klaar();
      const apps = await pg.$$eval('#gs-res .gi[data-k="app"] b', x => x.map(e => e.textContent));
      ok(apps.some(x => /Wachtwoordkluis/.test(x)), scheme + ': wachtwoord manager vindt de Wachtwoordkluis (' + apps.join(', ') + ')');
      const cats = await pg.$$eval('#gs-res .gsg h2 .gsn', x => x.map(e => e.textContent));
      ok(cats.indexOf('In de app: functies en instellingen') >= 0 && cats.indexOf('In de app: functies en instellingen') < cats.indexOf("Sms'jes"), scheme + ': functies van de app vóór de sms\'jes (' + cats.join(', ') + ')');
    }
    // 2. Veel treffers: de samenvatting toont er 3, Alle 60 opent het tabblad
    await pg.fill('#gs-q', 'veel'); await klaar(); await pg.waitForTimeout(800); // ook zoeken op betekenis is dan klaar (tekent opnieuw)
    ok(await pg.$$eval('#gs-res .gi[data-k="sms"]', x => x.length) === 3, scheme + ': samenvatting: 3 sms\'jes');
    await pg.click('#gs-res .more[data-k="sms"]'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'search' && gsTab === 'sms'), scheme + ': Alle 60 opent het tabblad Sms\'jes in Zoeken');
    ok(await pg.getAttribute('#gs-tabs [data-tab="sms"]', 'aria-selected') === 'true', scheme + ': tabblad gemarkeerd als gekozen');
    let rijen = await pg.$$eval('#gs-res .gi[data-k="sms"] b', x => x.map(e => e.textContent.split(' ·')[0]));
    ok(rijen.length === 25 && rijen[0] === 'Afzender 1', scheme + ': pagina 1: 25 rijen, de nieuwste eerst');
    ok(/1–25 van 60/.test(await pg.textContent('#gs-res .gs-pinfo')), scheme + ': welke rijen je ziet');
    const pager = await pg.$$eval('#gs-res .gs-pager button', x => x.map(e => ({ t: e.textContent, w: e.getBoundingClientRect().width, h: e.getBoundingClientRect().height, cur: e.getAttribute('aria-current') })));
    ok(pager.every(p => p.w >= 43.5 && p.h >= 43.5), scheme + ': knoppen van de paginator minstens 44×44 (' + JSON.stringify(pager.map(p => [p.w, p.h])) + ')');
    ok(pager.some(p => p.t === '1' && p.cur === 'page') && pager.some(p => p.t === '3'), scheme + ': paginanummers 1 t/m 3, 1 is de huidige');
    await pg.click('#gs-res .gs-pager button[aria-label="Volgende pagina"]'); await pg.waitForTimeout(100);
    rijen = await pg.$$eval('#gs-res .gi[data-k="sms"] b', x => x.map(e => e.textContent.split(' ·')[0]));
    ok(rijen[0] === 'Afzender 26' && rijen.length === 25, scheme + ': Volgende: pagina 2 (' + rijen[0] + ')');
    await pg.click('#gs-res .gs-pager button[data-p="2"]'); await pg.waitForTimeout(100);
    rijen = await pg.$$eval('#gs-res .gi[data-k="sms"] b', x => x.map(e => e.textContent.split(' ·')[0]));
    ok(rijen.length === 10 && rijen[9] === 'Afzender 60', scheme + ': laatste pagina: 10 rijen');
    ok(!(await pg.$('#gs-res .gs-pager button[aria-label="Volgende pagina"]')), scheme + ': op de laatste pagina geen Volgende');
    // Een treffer openen en terug: zelfde tabblad en pagina
    await pg.click('#gs-res .gi[data-k="sms"]'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current) === 'smschat', scheme + ': treffer opent het gesprek');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(400);
    ok(await pg.evaluate(() => current === 'search' && gsTab === 'sms' && gsPag.sms === 2), scheme + ': terug: zelfde tabblad en pagina');
    // Openen in de tool zelf
    ok(await pg.isVisible('#gs-res .gs-open[data-k="sms"]'), scheme + ': knop Openen in Sms\'jes');
    // Pijltjestoetsen tussen de tabbladen
    await pg.focus('#gs-tabs [data-tab="sms"]'); await pg.keyboard.press('Home'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => gsTab === 'alles' && document.activeElement.dataset.tab === 'alles'), scheme + ': Home gaat naar Alles, met de focus');
    await pg.screenshot({ path: __dirname + '/shots/zoeken-tabbladen-' + scheme + '.png' });
    // 3. Een andere zoekvraag: weer pagina 1; een tabblad zonder treffers valt terug op Alles
    await pg.evaluate(() => gsTabNaar('sms')); await pg.evaluate(() => gsPagina('sms', 1));
    await pg.fill('#gs-q', 'veel meer'); await klaar();
    ok(await pg.evaluate(() => gsTab === 'sms' && !gsPag.sms), scheme + ': andere zoekvraag: tabblad blijft, weer pagina 1');
    await pg.fill('#gs-q', 'piet'); await klaar();
    await pg.evaluate(() => gsTabNaar('contacts'));
    await pg.fill('#gs-q', 'qqqq'); await pg.waitForTimeout(700);
    ok(await pg.evaluate(() => gsTab === 'alles'), scheme + ': tabblad zonder treffers: terug naar Alles');
    // Op betekenis zonder zoekopdracht (te kort, of geen zoekmodel): niet blijven hangen op dat tabblad
    await pg.evaluate(() => { gsTab = 'ai'; }); await pg.fill('#gs-q', 'pi'); await pg.waitForTimeout(900);
    ok(await pg.evaluate(() => gsTab === 'alles'), scheme + ': tabblad Op betekenis zonder zoekopdracht: terug naar Alles');
    await pg.fill('#gs-q', ''); await pg.waitForTimeout(100);
    ok(!(await pg.isVisible('#gs-tabwrap')), scheme + ': lege zoekbalk: geen tabbladen');
    await pg.close();
  }
  await b.close();
  console.log('errors', errors);
  process.exit(errors.length ? 1 : 0);
})();
