// Assistent (lokale AI): model downloaden, vragen en antwoorden, stoppen, met mijn notities, bewaren, eerdere gesprekken,
// instellingen en slim zoeken in Zoeken. De AI zelf is nagebootst (testbrug).
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    ok(await pg.isVisible('#tile-ai') && (await pg.textContent('#tile-ai b')) === 'Assistent', 'tegel Assistent op het startscherm');
    await pg.click('#tile-ai'); await pg.waitForTimeout(300);
    // Nog geen model: kiezen en downloaden
    ok(await pg.isVisible('#ai-setup') && (await pg.getAttribute('#ai-in', 'placeholder')).includes('instellingen'), 'zonder model: uitleg en modelkeuze (vragen over de instellingen kan wel)');
    // Alleen de nieuwste modellen (Qwen3.5); de vervangen oude niet meer
    ok((await pg.$$('#ai-setup-models .aimodel')).length === 2 && !!(await pg.$('.aimodel[data-id="klein35"]')) && !!(await pg.$('.aimodel[data-id="groot35"]')), 'twee taalmodellen om te kiezen (de nieuwste)');
    await pg.click('.aimodel[data-id="klein35"] .mini'); await pg.waitForTimeout(300);
    ok(/↓ \d+%|Controleren/.test(await pg.textContent('.aimodel[data-id="klein35"] .aims')), 'voortgang van het downloaden');
    await pg.waitForTimeout(1800);
    ok(await pg.isVisible('#ai-chat') && !(await pg.isVisible('#ai-setup')), 'model klaar: het gesprek');
    ok(!(await pg.isVisible('#ai-notes')), 'zonder zoekmodel: geen "met mijn notities"');
    ok(await pg.isDisabled('#ai-send'), 'versturen pas met tekst');
    // Een vraag
    await pg.click('#ai-sugg .chip:has-text("Vertaal")'); await pg.waitForTimeout(100);
    ok((await pg.inputValue('#ai-in')).startsWith('Vertaal naar het Engels'), 'suggestie vult het invoerveld');
    await pg.fill('#ai-in', 'Wie ben jij?'); await pg.evaluate(() => aiGrow());
    // Wachten op de toestand (met een trager antwoord): bij de herkansing met dubbele wachttijd was het antwoord al klaar
    await pg.evaluate(() => { Android._ai.tokMs = 250; });
    await pg.click('#ai-send');
    await pg.waitForFunction(() => $('#ai-send').getAttribute('aria-label') === 'Stoppen', null, { timeout: 3000 }).catch(() => {});
    ok((await pg.getAttribute('#ai-send', 'aria-label')) === 'Stoppen', 'tijdens het antwoord: stopknop');
    await pg.waitForFunction(() => $('#ai-send').getAttribute('aria-label') === 'Versturen', null, { timeout: 15000 }).catch(() => {});
    await pg.evaluate(() => { delete Android._ai.tokMs; }); await pg.waitForTimeout(100);
    ok((await pg.textContent('#ai-msgs .aimsg:not(.me) .aib')).includes('Hallo! Ik ben je assistent.') && await pg.$('#ai-msgs .aimsg:not(.me) .aib b') && (await pg.$$('#ai-msgs .aimsg:not(.me) li')).length === 2, 'antwoord in stukjes, met opmaak');
    ok((await pg.getAttribute('#ai-send', 'aria-label')) === 'Versturen', 'klaar: weer versturen');
    ok(await pg.evaluate(() => Android._ai.last.messages.length === 1 && Android._ai.last.messages[0].content === 'Wie ben jij?' && !Android._ai.last.notes), 'de vraag gaat naar de assistent');
    // Stoppen halverwege (een langer antwoord: anders is het soms al klaar voordat de stopknop stil staat om op te tikken)
    const kort = await pg.evaluate(() => { const r = Android._ai.reply; Android._ai.reply = r + ' ' + 'en nog wat meer tekst '.repeat(12); return r; });
    // Wachten op de toestand, niet op een vaste tijd: de knop is na versturen 350 ms uit (tegen dubbel tikken); een tik
    // daarin telt niet, en dan was het antwoord onder belasting soms al klaar
    await pg.evaluate(() => { Android._ai.tokMs = 250; });
    await pg.fill('#ai-in', 'Nog een vraag'); await pg.evaluate(() => aiGrow()); await pg.click('#ai-send');
    await pg.waitForFunction(() => $('#ai-send').getAttribute('aria-label') === 'Stoppen' && !$('#ai-send').disabled, null, { timeout: 5000 }).catch(() => {});
    await pg.waitForTimeout(400);
    await pg.click('#ai-send');
    await pg.waitForFunction(() => ($('#ai-msgs .aimsg:last-child') || {}).textContent.includes('Gestopt'), null, { timeout: 5000 }).catch(() => {});
    await pg.evaluate(r => { Android._ai.reply = r; delete Android._ai.tokMs; }, kort);
    ok((await pg.textContent('#ai-msgs .aimsg:last-child')).includes('Gestopt'), 'stoppen: het antwoord tot dan blijft, met "Gestopt"');
    ok(await pg.evaluate(() => Android._ai.last.messages.length === 3), 'vervolgvraag: het gesprek gaat mee');
    // Antwoord bewaren als notitie, kopiëren
    await pg.click('#ai-msgs .aimsg:nth-child(2) .aiacts .linkish'); await pg.waitForTimeout(100);
    await pg.click('#sheet-acts button:has-text("Kopiëren")');
    ok(await pg.evaluate(() => Android._copied && Android._copied.includes('assistent')), 'kopiëren');
    const n0 = await pg.evaluate(() => notesGet().length);
    await pg.click('#ai-msgs .aimsg:nth-child(2) .aiacts .linkish'); await pg.waitForTimeout(100);
    await pg.click('#sheet-acts button:has-text("Als notitie bewaren")'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(n => notesGet().length === n + 1 && notesGet()[notesGet().length - 1].text.includes('assistent'), n0), 'antwoord als notitie bewaard');
    await pg.screenshot({ path: __dirname + '/shots/ai-' + scheme + '.png' });
    // Bewaard gesprek terugvinden
    await pg.click('#ai-menu'); await pg.click('#sheet-acts button:has-text("Eerdere gesprekken")'); await pg.waitForTimeout(200);
    ok((await pg.$$('#aic-list .pcep')).length === 1 && (await pg.textContent('#aic-list')).includes('Wie ben jij?'), 'eerdere gesprekken: het gesprek staat er');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(150);
    await pg.click('#ai-new'); await pg.waitForTimeout(100);
    ok((await pg.$$('#ai-msgs .aimsg')).length === 0 && await pg.isVisible('#ai-empty'), 'nieuw gesprek: leeg');
    await pg.click('#ai-menu'); await pg.click('#sheet-acts button:has-text("Eerdere gesprekken")'); await pg.waitForTimeout(150);
    await pg.click('#aic-list .pcep .pcepb'); await pg.waitForTimeout(200);
    ok((await pg.$$('#ai-msgs .aimsg')).length === 4, 'eerder gesprek weer open');
    // Nieuw gesprek tijdens een antwoord: het oude gesprek wordt (tot dan) bewaard, de nieuwe blijft leeg
    // Het antwoord loopt hier traag (400 ms per woord), zodat het onder belasting nog bezig is als je op Nieuw tikt
    await pg.evaluate(() => { Android._ai.tokMs = 400; });
    await pg.fill('#ai-in', 'Lange vraag'); await pg.evaluate(() => aiGrow()); await pg.click('#ai-send');
    await pg.waitForFunction(() => aiBusy && aiCur && aiCur.c, null, { timeout: 5000 }).catch(() => {});
    await pg.click('#ai-new'); await pg.waitForTimeout(300);
    await pg.evaluate(() => { delete Android._ai.tokMs; });
    ok((await pg.$$('#ai-msgs .aimsg')).length === 0 && (await pg.getAttribute('#ai-send', 'aria-label')) === 'Versturen', 'nieuw gesprek tijdens een antwoord: leeg en weer klaar');
    ok(await pg.evaluate(() => { const c = Android._ai.chats[0]; const l = c.msgs[c.msgs.length - 1]; return c.msgs.length === 6 && l.r === 'ai' && l.stopped; }), 'het onderbroken antwoord is bewaard in het oude gesprek');
    await pg.click('#ai-menu'); await pg.click('#sheet-acts button:has-text("Eerdere gesprekken")'); await pg.waitForTimeout(150);
    await pg.click('#aic-list .pcep .pcepb'); await pg.waitForTimeout(200);
    // Instellingen: zoekmodel downloaden, index, ander model
    await pg.click('#ai-menu'); await pg.click('#sheet-acts button:has-text("Instellingen")'); await pg.waitForTimeout(200);
    await pg.click('#s-aiset .strow:has-text("Taalmodel")'); await pg.waitForTimeout(150);
    ok((await pg.textContent('#ais-chat .aimodel.on')).includes('In gebruik'), 'instellingen: het model dat in gebruik is');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(100);
    await pg.click('#s-aiset .strow:has-text("Slim zoeken")'); await pg.waitForTimeout(150);
    await pg.click('#ais-embed .aimodel .mini'); await pg.waitForTimeout(1200);
    ok((await pg.textContent('#ais-embed')).includes('Klaar') && (await pg.textContent('#ais-index')).includes('uit 3 bronnen'), 'zoekmodel klaar, met de zoekindex');
    // de nagebootste index is langzamer klaar, zodat de tussenstand onder belasting niet al voorbij is
    await pg.evaluate(() => { Android._ai.idxMs = 1500; });
    await pg.click('#ais-index button.mini');
    ok(await pg.waitForFunction(() => $('#ais-index').textContent.includes('Bijwerken…'), null, { timeout: 1400 }).then(() => true, () => false), 'index bijwerken: voortgang');
    await pg.waitForFunction(() => !$('#ais-index').textContent.includes('Bijwerken…'), null, { timeout: 5000 }).catch(() => {});
    await pg.evaluate(() => { Android._ai.idxMs = 0; });
    ok(await pg.evaluate(() => Android._ai.calls.some(c => c[0] === 'index')), 'index bijgewerkt');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(100);
    await pg.click('#s-aiset .strow:has-text("Prestaties")'); await pg.waitForTimeout(150);
    await pg.click('#ais-wifi');
    ok(await pg.evaluate(() => Android._ai.wifiOnly === false) && (await pg.getAttribute('#ais-wifi', 'aria-checked')) === 'false', 'alleen via wifi uit te zetten');
    await pg.screenshot({ path: __dirname + '/shots/ai-set-' + scheme + '.png', fullPage: true });
    // Met mijn notities
    await pg.evaluate(() => { goBack(); goBack(); }); await pg.waitForTimeout(200);
    ok(await pg.isVisible('#ai-notes') && (await pg.getAttribute('#ai-notes', 'aria-checked')) === 'true', 'met zoekmodel: "met mijn notities" (aan)');
    await pg.fill('#ai-in', 'Wanneer moet de auto naar de garage?'); await pg.evaluate(() => aiGrow()); await pg.click('#ai-send'); await pg.waitForTimeout(1300);
    ok(await pg.evaluate(() => Android._ai.last.notes === true) && (await pg.textContent('#ai-msgs .aimsg:last-child .aisrc')).includes('[1]'), 'met mijn notities: bron bij het antwoord');
    await pg.click('#ai-notes');
    ok(await pg.evaluate(() => Android._ai.notes === false), 'met mijn notities uit te zetten');
    // Dubbele tik op versturen: één vraag, één antwoord
    const before = await pg.evaluate(() => { Android._ai.asked = 0; Android._ai.refused = 0; return aiChat.msgs.length; });
    await pg.fill('#ai-in', 'Dubbel getikt'); await pg.evaluate(() => aiGrow());
    await pg.dblclick('#ai-send');
    // het slot duurt 350 ms: meteen in de pagina zelf kijken en nog meer tikken (ook langs de knop heen); onder belasting
    // kan een extra rondgang met Playwright al te laat zijn, en dan stopt die tik het antwoord
    const uit = await pg.evaluate(() => { const d = $('#ai-send').disabled; aiSendOrStop(); $('#ai-send').click(); return d; });
    ok(uit, 'vlak na versturen: knop even uit');
    ok((await pg.getAttribute('#ai-send', 'aria-label')) === 'Stoppen' && await pg.evaluate(() => Android._ai.timer !== null), 'dubbele tik stopt het antwoord niet meteen weer');
    await pg.waitForTimeout(1100);
    ok(await pg.evaluate(b => Android._ai.asked === 1 && aiChat.msgs.length === b + 2 && aiChat.msgs.filter(m => m.c === 'Dubbel getikt').length === 1, before), 'dubbele tik: één vraag en één antwoord');
    // Weigert de app een vraag omdat er nog een antwoord loopt: geen tweede antwoord en de vraag blijft in het invoerveld
    const before2 = await pg.evaluate(() => { Android._ai.busy = true; return aiChat.msgs.length; });
    await pg.fill('#ai-in', 'Nog bezig?'); await pg.evaluate(() => aiGrow()); await pg.click('#ai-send'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(b => Android._ai.refused === 1 && aiChat.msgs.length === b && !aiBusy, before2) && (await pg.inputValue('#ai-in')) === 'Nog bezig?' && (await pg.textContent('#toast')).includes('nog bezig'), 'app nog bezig: vraag geweigerd, blijft staan, met melding');
    await pg.evaluate(() => { Android._ai.busy = false; $('#ai-in').value = ''; aiGrow(); });
    // Opnieuw antwoorden terwijl de app nog bezig is: het vorige antwoord blijft staan
    const lastAns = await pg.evaluate(() => { Android._ai.busy = true; Android._ai.refused = 0; return { n: aiChat.msgs.length, c: aiChat.msgs[aiChat.msgs.length - 1].c }; });
    await pg.click('#ai-msgs .aimsg:last-child .aiacts .linkish'); await pg.waitForTimeout(100);
    await pg.click('#sheet-acts button:has-text("Opnieuw antwoorden")'); await pg.waitForTimeout(150);
    ok(await pg.evaluate(l => Android._ai.refused === 1 && aiChat.msgs.length === l.n && aiChat.msgs[aiChat.msgs.length - 1].c === l.c && !aiBusy, lastAns) &&
      (await pg.textContent('#ai-msgs .aimsg:last-child .aib')).includes('assistent'), 'opnieuw antwoorden terwijl bezig: vorig antwoord blijft staan');
    await pg.evaluate(() => { Android._ai.busy = false; });
    await pg.click('#ai-msgs .aimsg:last-child .aiacts .linkish'); await pg.waitForTimeout(100);
    await pg.click('#sheet-acts button:has-text("Opnieuw antwoorden")'); await pg.waitForTimeout(1300);
    ok(await pg.evaluate(l => aiChat.msgs.length === l.n && aiChat.msgs[aiChat.msgs.length - 1].r === 'ai' && !aiBusy, lastAns), 'opnieuw antwoorden: nieuw antwoord in plaats van het oude');
    // Slim zoeken in Zoeken
    await pg.evaluate(() => { show('search'); $('#gs-q').value = 'garage'; gsInput(); }); await pg.waitForTimeout(1200);
    ok(await pg.isVisible('#gs-res .gs-ai') && await pg.isVisible('#gs-tabs [data-tab="ai"]'), 'Zoeken: Op betekenis als regel in Alles en als tabblad');
    await pg.click('#gs-res .gs-ai'); await pg.waitForTimeout(150);
    ok(await pg.isVisible('#gs-res .aigs') && (await pg.textContent('#gs-res .aigs')).includes('Auto naar de garage'), 'Zoeken: tabblad "Op betekenis"');
    await pg.click('#gs-res .aigs .gi:first-of-type'); await pg.waitForTimeout(200);
    ok(await pg.evaluate(() => current === 'note'), 'treffer opent de notitie');
    // Model weg: terug naar de keuze
    await pg.evaluate(() => { Android.aiDelete('klein35'); show('ai'); }); await pg.waitForTimeout(200);
    ok(await pg.isVisible('#ai-setup'), 'model verwijderd: weer de keuze');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
})();
