// Geen lange lijsten (wens van Rene, 09-12-2026): lange instellingenschermen in tabbladen (data-kaarttabs, uiKaartTabs) en
// lijsten met gegevens die kunnen groeien eerst 100 rijen met Meer tonen (Kluis, Agenda zoeken, Signalen, Betalen,
// Pakketten, Gesprekken uitschrijven), de voorbeeldzinnen van Opdracht geven per onderwerp ingeklapt.
const { chromium } = require('playwright');
const errors = [];
const ok = (c, what) => { if (c) console.log('✓ ' + what); else { console.log('✗ ' + what); errors.push(what); } };
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errors.push(scheme + ': ' + e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
    const tag = scheme + ': ';

    // ----- Tabbladen uit kaarten -----
    ok(await pg.evaluate(() => !document.getElementById('s-podsetavond-kt-tabs')), tag + 'tabbladen pas bij het eerste openen');
    await pg.evaluate(() => show('podsetavond')); await pg.waitForTimeout(150);
    const tabs = () => pg.$$eval('#s-podsetavond-kt-tabs [role=tab]', x => x.filter(e => !e.hidden).map(e => e.textContent + (e.getAttribute('aria-selected') === 'true' ? '*' : '')));
    const t0 = await tabs();
    ok(t0.length >= 2 && t0[0].endsWith('*'), tag + 'Avond en slapen: tabbladen, het eerste gekozen (' + t0 + ')');
    ok(await pg.evaluate(() => { const p = document.getElementById('s-podsetavond-kt-p-1'); return p.getAttribute('role') === 'tabpanel' && !!p.querySelector('#ps-zk'); }), tag + 'de kaarten staan in hun paneel, met hun eigen id');
    // Een kaart die verborgen wordt: zijn tabblad verdwijnt; weer zichtbaar = weer terug
    const zk = await pg.evaluate(async () => { const z = $('#ps-zk'), h = $('#ps-hh'), m = $('#ps-avmax'), was = [z.hidden, h.hidden, m.hidden]; z.hidden = h.hidden = m.hidden = true; await new Promise(r => setTimeout(r, 30));
      const weg = document.getElementById('s-podsetavond-kt-tab-1').hidden, nu = document.querySelector('#s-podsetavond-kt-tabs [aria-selected=true]').id;
      z.hidden = was[0]; h.hidden = was[1]; m.hidden = was[2]; await new Promise(r => setTimeout(r, 30)); return [weg, nu, document.getElementById('s-podsetavond-kt-tab-1').hidden === (was[0] && was[1] && was[2])]; });
    ok(zk[0] && zk[1] !== 's-podsetavond-kt-tab-1' && zk[2], tag + 'alles in een tabblad verborgen: geen tabblad, een ander gekozen');
    await pg.click('#s-podsetavond-kt-tab-3'); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#ps-slp') && !(await pg.isVisible('#ps-slt')), tag + 'tikken op een tabblad toont alleen dat paneel');
    await pg.focus('#s-podsetavond-kt-tab-3'); await pg.keyboard.press('ArrowLeft'); await pg.waitForTimeout(50);
    ok(await pg.evaluate(() => document.activeElement.id === 's-podsetavond-kt-tab-2' && !$('#s-podsetavond-kt-p-2').hidden), tag + 'pijltjestoetsen wisselen van tabblad');
    await pg.evaluate(() => { show('podset'); }); await pg.waitForTimeout(80);
    await pg.evaluate(() => { show('podsetavond'); }); await pg.waitForTimeout(80);
    ok((await tabs())[0].endsWith('*'), tag + 'van buiten het scherm: weer het eerste tabblad');
    // Een instelling op een ander tabblad (zoeken, het register): uiOpenTo kiest dat tabblad
    await pg.evaluate(() => uiOpenTo($('#ps-slp'))); await pg.waitForTimeout(50);
    ok(await pg.isVisible('#ps-slp'), tag + 'uiOpenTo kiest het tabblad van een instelling');
    await pg.evaluate(() => { show('agsync'); }); await pg.waitForTimeout(100);
    ok((await pg.$$eval('#s-agsync-kt-tabs [role=tab]', x => x.map(e => e.textContent))).length === 4, tag + 'Agenda synchroniseren: vier tabbladen');
    ok(await pg.isVisible('#ags-stand'), tag + 'Agenda synchroniseren: de stand staat boven de tabbladen');
    // Overal hoogstens een paar tabbladen, met een naam die past
    const brede = await pg.evaluate(() => {
      const uit = [];
      document.querySelectorAll('[data-kaarttabs]').forEach(m => { const s = m.closest('section.screen'); if (s) show(s.id.slice(2)); });
      document.querySelectorAll('.pctabs[id$="-kt-tabs"]').forEach(l => {
        const n = l.querySelectorAll('[role=tab]').length;
        if (n < 2 || n > 4) uit.push(l.id + ':' + n);
        l.querySelectorAll('[role=tab]').forEach(b => { if (!b.hidden && b.offsetParent && b.scrollWidth > b.clientWidth + 1) uit.push(b.id + ' te breed'); });
      });
      return uit;
    });
    ok(!brede.length, tag + 'elk scherm met kaarttabbladen: 2 tot 4 tabbladen, namen passen (' + brede + ')');
    // Wat altijd zichtbaar hoort (Bewaren, de uitleg, een stand boven de tabbladen) staat nooit in een tabblad
    const vast = await pg.evaluate(() => [...document.querySelectorAll('[data-kaarttabs] [data-tabvast]')].filter(e => e.closest('.kt-paneel')).map(e => e.id || e.className));
    ok(!vast.length, tag + 'data-tabvast staat onder de tabbladen, niet erin (' + vast + ')');
    const fout = await pg.evaluate(() => [...document.querySelectorAll('[data-tab]')].filter(e => e.closest('[data-kaarttabs]') && !e.closest('.kt-paneel') && e.getAttribute('role') !== 'tab').map(e => e.dataset.tab));
    ok(!fout.length, tag + 'elk data-tab is een kind van het blok met data-kaarttabs (' + fout + ')');
    // Misschien gemist (vanuit ⋯ op Podcasts): het juiste tabblad
    await pg.evaluate(() => { show('podcasts'); slpLijstOpen(); }); await pg.waitForTimeout(120);
    ok(await pg.evaluate(() => current === 'podsetavond') && await pg.isVisible('#ps-slp'), tag + 'Misschien gemist opent op zijn eigen tabblad');
    // Eén tabblad over (Play-versie): geen balk
    const een = await pg.evaluate(async () => { show('gebruikontgr'); const f = document.getElementById('s-gebruikontgr-kt-p-1').firstElementChild; f.classList.add('play-weg'); await new Promise(r => setTimeout(r, 30));
      const weg = document.getElementById('s-gebruikontgr-kt-tabs').parentElement.hidden; f.classList.remove('play-weg'); await new Promise(r => setTimeout(r, 30)); return [weg, document.getElementById('s-gebruikontgr-kt-tabs').parentElement.hidden]; });
    ok(een[0] && !een[1], tag + 'nog maar één tabblad (Play-versie): geen tabbalk, anders weer wel');
    // Modellen: per soort een tabblad
    await pg.evaluate(() => show('models')); await pg.waitForTimeout(200);
    ok((await pg.$$eval('#s-models-kt-tabs [role=tab]', x => x.map(e => e.textContent))).join() === 'Assistent,Spraak,Zoeken,Voorlezen' || (await pg.$$eval('#s-models-kt-tabs [role=tab]', x => x.length)) === 4, tag + 'Modellen: per soort een tabblad');
    ok(await pg.$$eval('#md-cats .md-cat', x => x.length) === 4 && await pg.isVisible('#md-cat-ai .md-cat') && !(await pg.isVisible('#md-cat-tts .md-cat')), tag + 'Modellen: alleen de soort van het gekozen tabblad');

    // ----- Opdracht geven: voorbeelden per onderwerp ingeklapt -----
    await pg.evaluate(() => { show('aizeggen'); aizRender(); }); await pg.waitForTimeout(100);
    const g = await pg.$$eval('#aiz-lijst details.tg-groep', x => x.map(d => d.open));
    ok(g.length > 3 && g[0] && g.slice(1).every(o => !o), tag + 'Opdracht geven: onderwerpen ingeklapt, het eerste open (' + g.length + ')');
    await pg.click('#aiz-lijst details.tg-groep:nth-child(2) > summary'); await pg.evaluate(() => aizRender()); await pg.waitForTimeout(50);
    ok(await pg.$eval('#aiz-lijst details.tg-groep:nth-child(2)', d => d.open), tag + 'Opdracht geven: wat je openklapte blijft open');

    // ----- Lijsten met gegevens: pagina's van 15 (wens van Rene, 18-12-2026: ook 100 met Meer tonen was te lang) -----
    const meer = async (naam, vul, rij) => {
      const balk = rij.split(' ')[0] + ' .ui-pager';
      await pg.evaluate(vul); await pg.waitForTimeout(150);
      const n1 = await pg.$$eval(rij, x => x.length);
      ok(n1 === 15 && await pg.isVisible(balk), tag + naam + ': één pagina van 15 rijen met paginanummers (' + n1 + ')');
      await pg.click(balk + ' [aria-label="Volgende pagina"]'); await pg.waitForTimeout(150);
      const n2 = await pg.$$eval(rij, x => x.length);
      ok(n2 === 15 && (await pg.textContent(balk)).includes('16–30') && await pg.evaluate(() => document.activeElement && document.activeElement.getAttribute('aria-current') === 'page'), tag + naam + ': volgende pagina, de focus op het paginanummer (' + n2 + ')');
    };
    await meer('Signalen', () => { show('signalen'); sn.staat = Object.assign({}, sn.staat || {}, { items: Array.from({ length: 250 }, (_, i) => ({ id: 'x' + i, titel: 'Bericht ' + i, status: 'nieuw', t: Date.now() - i * 1000, bron: 'b' })) }); sn.maxF = null; snRender(); }, '#sn-lijst .sn-item', '#sn-meer');
    await meer('Betalen', () => { show('betalen'); bt.staat = Object.assign({}, bt.staat || {}, { betalingen: Array.from({ length: 250 }, (_, i) => ({ id: 'b' + i, naam: 'Rekening ' + i, status: 'open', bedrag: '10', gemaakt: i })) }); bt.maxF = null; btRender(); }, '#bt-lijst .sn-item', '#bt-meer');
    await meer('Pakketten', () => { show('pakketten'); pa.d = Object.assign({}, pa.d || {}, { zendingen: Array.from({ length: 250 }, (_, i) => ({ id: 'p' + i, code: 'CODE' + i, vervoerder: 'dhl', toegevoegd: i })) }); pa.maxF = null; paRender(); }, '#pa-lijst .pa-item', '#pa-meer');
    await meer('Agenda zoeken', () => { show('agenda'); Android.agendaZoek = () => JSON.stringify({ items: Array.from({ length: 250 }, (_, i) => ({ id: 'a' + i, titel: 'Afspraak ' + i, dag: '2026-12-' + String(1 + i % 28).padStart(2, '0'), van: '10:00' })) }); $('#ag-zoek').value = 'Afspraak'; agZoekNu(); }, '#ag-lijst .ag-item', '#ag-meer');
    await pg.evaluate(() => { Android._kl.docs = Array.from({ length: 250 }, (_, i) => ({ id: 'k' + i, name: 'Document ' + i, category: '', t: i, size: 10, mime: 'application/pdf' })); show('kluis'); });
    await pg.click('#ts-open'); await pg.waitForFunction(() => $('#kl-open').style.display === 'block');
    await meer('Kluis', () => { klMap = 'all'; klRender(); }, '#kl-list .kl-rij > button.trip', '#kl-meer');
    const nk = await pg.evaluate(async () => { $('#kl-search').value = 'Document 1'; klRender(); await new Promise(r => setTimeout(r, 50)); const n = document.querySelectorAll('#kl-list .kl-rij').length; $('#kl-search').value = ''; klRender(); return [n, document.querySelectorAll('#kl-list .kl-rij').length]; });
    ok(nk[0] <= 15 && nk[1] === 15, tag + 'Kluis: een andere zoekvraag begint weer op pagina 1 (' + nk + ')');
    await meer('Gesprekken uitschrijven', () => { show('transcripts'); Android.txList = () => JSON.stringify({ recordings: Array.from({ length: 250 }, (_, i) => ({ id: 'r' + i, name: 'Opname ' + i, mtime: Date.now() - i, duration: 1000, done: true })) }); txLoad(); $('#tx-home').style.display = 'block'; }, '#tx-list > button[onclick^="txOpenIdx"]', '#tx-meer');
    await pg.close();
  }
  await b.close();
  console.log('errors', JSON.stringify(errors));
  process.exit(errors.length ? 1 : 0);
})();
