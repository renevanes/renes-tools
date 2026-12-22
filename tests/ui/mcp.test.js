// MCP-koppelingen (wens van Rene, 06-12-2026: AI Report koppelen, op een algemeen raamwerk voor meer MCP-servers):
// het overzicht bij Koppelingen, inloggen en verbinden, zoeken (tekst van de server alleen als tekst, links alleen https),
// een tool die iets kan veranderen alleen na een vraag, een eigen koppeling toevoegen en weghalen, zoeken in het archief
// van AI Report vanuit Nieuws en de assistent ("Zoek in AI Report naar …") met de links onder het antwoord.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    await pg.evaluate(() => { window._open = []; const o = Android.openUrl; Android.openUrl = u => { window._open.push(u); }; window._oudOpen = o; });
    ok(await pg.evaluate(() => BACK.mcp === 'setkopp' && BACK.mcpserver === 'mcp' && BACK.mcptool === 'mcpserver'), 'schermen en terug geregistreerd');

    // Koppelingen: een rij naar MCP-koppelingen
    await pg.evaluate(() => show('setkopp')); await pg.waitForTimeout(100);
    const rij = await pg.evaluate(() => { const r = document.querySelector('#kp-list .strow[data-naar="mcp"]'); return r ? r.textContent : ''; });
    ok(/MCP-koppelingen/.test(rij) && /Nog niets verbonden/.test(rij), 'Koppelingen: rij MCP-koppelingen met de stand');
    await pg.click('#kp-list .strow[data-naar="mcp"]'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => current === 'mcp'), 'de rij opent MCP-koppelingen');
    const lijst = await pg.evaluate(() => [...document.querySelectorAll('#mc-lijst .strow')].map(x => x.textContent));
    ok(lijst.length === 2 && /AI Report/.test(lijst[0]) && /Niet verbonden/.test(lijst[0]) && /Internet/.test(lijst[1]) && /Uit/.test(lijst[1]), 'AI Report staat er, nog niet verbonden; internet staat uit');
    ok(await pg.isVisible('text=Wat de telefoon verlaat'), 'zichtbaar wat de telefoon verlaat');

    // AI Report: inloggen in de browser, daarna verbonden
    await pg.click('#mc-lijst .strow'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => current === 'mcpserver' && $('#mcs-h1').textContent === 'AI Report' && /Premium/.test($('#mcs-uitleg').textContent)), 'scherm van AI Report met uitleg');
    ok(/Inloggen en verbinden/.test(await pg.textContent('#mcs-verbind')) && await pg.evaluate(() => $('#mcs-zoekdeel').hidden && $('#mcs-toolsdeel').hidden), 'nog niet verbonden: alleen inloggen');
    await pg.evaluate(() => { Android._mcInit().browser = false; });
    await pg.click('#mcs-verbind'); await pg.waitForTimeout(200);
    ok(/Log in in de browser/.test(await pg.textContent('#mcs-stand')) && await pg.isVisible('#mcs-stop') && !(await pg.isVisible('#mcs-verbind')), 'wacht op de browser, met Stoppen');
    await pg.click('#mcs-stop'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => Android._mcp.calls.some(c => c[0] === 'stop')) && await pg.isVisible('#mcs-verbind'), 'stoppen met wachten');
    await pg.evaluate(() => { Android._mcp.browser = true; });
    await pg.click('#mcs-verbind'); await pg.waitForTimeout(350);
    ok(/Verbonden: 3 tools/.test(await pg.textContent('#mcs-stand')) && !(await pg.isVisible('#mcs-verbind')), 'na inloggen verbonden');
    ok(await pg.evaluate(() => !$('#mcs-zoekdeel').hidden && $('#mcs-tools').querySelectorAll('.strow').length === 3), 'zoeken en de tools staan er');
    ok(/ingelogd/.test(await pg.textContent('#mcs-meta')), 'de stand zegt dat je ingelogd bent');
    ok(await pg.evaluate(() => [...document.querySelectorAll('#mcs-tools .strow b')].every(x => x.getAttribute('translate') === 'no')), 'namen van tools niet vertaald');
    ok(/Vanzelf: search_articles/.test(await pg.textContent('#mcs-zoek')), 'zoeken: Tools kiest zelf de tool');

    // Zoeken: tekst van de server alleen als tekst, links alleen https
    await pg.evaluate(() => { Android._mcp.items = [
      { titel: '<img src=x onerror="window.__x=1">Kop', url: 'https://www.aireport.nl/artikel/kop', datum: '2026-11-20', tekst: '<b>vet</b> en meer' },
      { titel: 'Geen link', url: 'javascript:alert(1)', tekst: 'x' }]; });
    await pg.fill('#mcs-q', 'agents'); await pg.press('#mcs-q', 'Enter'); await pg.waitForTimeout(250);
    const uit = await pg.evaluate(() => ({ n: document.querySelectorAll('#mcs-uit .nw-rij').length, knop: document.querySelectorAll('#mcs-uit button.nw-rij').length, img: !!document.querySelector('#mcs-uit img'), x: !!window.__x, b: !!document.querySelector('#mcs-uit .nw-sam b'), tekst: $('#mcs-uit').textContent }));
    ok(uit.n === 2 && uit.knop === 1 && !uit.img && !uit.x && !uit.b && /<img src=x/.test(uit.tekst), 'resultaten als tekst; alleen een https-link is aan te tikken');
    ok(await pg.evaluate(() => Android._mcp.calls.some(c => c[0] === 'zoek' && c[1] === 'aireport' && c[2] === 'agents')), 'de zoekvraag gaat naar Java');
    await pg.click('#mcs-uit button.nw-rij'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._nwInit().calls.some(c => c[0] === 'lezen' && c[1] === 'aireport' && c[2] === 'https://www.aireport.nl/artikel/kop') || window._open.includes('https://www.aireport.nl/artikel/kop')), 'een artikel opent (in Nieuws als AI Report daar inlogt, anders de browser)');
    await pg.evaluate(() => { Android._mcp.items = null; });

    // Een tool die iets kan veranderen: eerst een vraag, pas dan met bevestigd
    await pg.evaluate(() => { const r = [...document.querySelectorAll('#mcs-tools .strow')].find(x => /Artikel bewaren/.test(x.textContent)); r.click(); }); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => current === 'mcptool' && $('#mct-h1').textContent === 'Artikel bewaren' && /vraagt het je elke keer/.test($('#mct-soort').textContent)), 'tool die iets verandert: dat staat erbij');
    ok(await pg.evaluate(() => !!document.querySelector('#mct-form select.sel') && !!document.querySelector('#mct-form input')), 'velden uit de tool (keuzelijst en invoer)');
    await pg.click('#mct-doe'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !Android._mcp.calls.some(c => c[0] === 'roep')), 'verplicht veld leeg: niets uitgevoerd');
    await pg.fill('#mct-v-0', 'ai-agents'); await pg.click('#mct-doe'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => $('#modal').classList.contains('on') && /uitvoeren\?/.test($('#modal-title').textContent)), 'eerst een vraag');
    ok(await pg.evaluate(() => !Android._mcp.calls.some(c => c[0] === 'roep')), 'nog niets uitgevoerd vóór de vraag');
    await pg.evaluate(() => { const k = [...document.querySelectorAll('#modal.on button')].find(x => /Uitvoeren/.test(x.textContent)); k.click(); }); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => Android._mcp.calls.some(c => c[0] === 'roep' && c[2] === 'bewaar_artikel' && c[3].slug === 'ai-agents' && c[4] === true)), 'na Uitvoeren: met bevestigd');
    ok(/Bewaard in Later/.test(await pg.textContent('#mct-uit')), 'de uitkomst staat eronder');
    // Een tool die alleen leest: meteen
    await pg.evaluate(() => { mc.tool = 'get_article'; show('mcptool'); }); await pg.waitForTimeout(80);
    await pg.fill('#mct-v-0', 'x'); await pg.click('#mct-doe'); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => !document.querySelector('#modal.on') && Android._mcp.calls.some(c => c[0] === 'roep' && c[2] === 'get_article' && c[4] === false)), 'tool die alleen leest: zonder vraag');
    // Uitzetten
    await pg.click('#mct-aan'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._mcp.calls.some(c => c[0] === 'toolzet' && c[2] === 'get_article' && c[3] === false) && $('#mct-doe').disabled), 'tool uit: niet te gebruiken');
    await pg.click('#mct-aan'); await pg.waitForTimeout(50);

    // Een eigen koppeling: alleen https, dan verbonden; weghalen na een vraag
    await pg.evaluate(() => show('mcp')); await pg.waitForTimeout(80);
    await pg.fill('#mc-url', 'http://onveilig.example/mcp'); await pg.click('#mc-toevoeg'); await pg.waitForTimeout(60);
    ok(await pg.isVisible('#mc-nieuw-fout') && await pg.evaluate(() => !Android._mcp.calls.some(c => c[0] === 'toevoegen')), 'http: geweigerd');
    await pg.fill('#mc-url', 'https://mcp.example.org/mcp'); await pg.fill('#mc-naam', 'Mijn <b>server</b>'); await pg.click('#mc-toevoeg'); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => current === 'mcpserver' && $('#mcs-h1').textContent === 'Mijn <b>server</b>' && !$('#mcs-h1 b')), 'toegevoegd: de naam als tekst');
    ok(/Verbonden/.test(await pg.textContent('#mcs-stand')), 'eigen koppeling zonder inloggen: meteen verbonden');
    await pg.click('#mcs-menu'); await pg.waitForTimeout(80);
    await pg.click('#sheet-acts button:has-text("Koppeling weghalen")'); await pg.waitForTimeout(80);
    await pg.evaluate(() => { const k = [...document.querySelectorAll('#modal.on button')].find(x => /Weghalen/.test(x.textContent)); k.click(); }); await pg.waitForTimeout(120);
    ok(await pg.evaluate(() => current === 'mcp' && document.querySelectorAll('#mc-lijst .strow').length === 2), 'weggehaald na een vraag');
    await pg.evaluate(() => show('setkopp')); await pg.waitForTimeout(80);
    ok(/Eén koppeling verbonden/.test(await pg.evaluate(() => document.querySelector('#kp-list .strow[data-naar="mcp"]').textContent)), 'Koppelingen telt de verbonden koppeling');

    // Nieuws: zoeken in het archief van AI Report
    await pg.evaluate(() => show('nieuws')); await pg.waitForTimeout(250);
    ok(await pg.evaluate(() => $('#nw-mcp').hidden), 'zonder zoekwoord geen archief');
    await pg.fill('#nw-zoek', 'agents'); await pg.waitForTimeout(120);
    ok(/Zoeken in het archief van AI Report/.test(await pg.textContent('#nw-mcp')), 'met een zoekwoord: zoeken in het archief van AI Report');
    await pg.click('#nw-mcp-zoek'); await pg.waitForTimeout(300);
    const nw = await pg.evaluate(() => ({ kop: $('#nw-mcp').textContent, n: document.querySelectorAll('#nw-mcp .nw-rij').length }));
    ok(/Uit het archief van AI Report/.test(nw.kop) && nw.n === 2 && /AI-agents in de praktijk/.test(nw.kop), 'de artikelen uit het archief staan eronder');
    await pg.fill('#nw-zoek', 'agents2'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !!$('#nw-mcp-zoek')), 'ander zoekwoord: opnieuw de knop');
    await pg.fill('#nw-zoek', ''); await pg.waitForTimeout(50);

    // De assistent: zonder taalmodel de lijst, met de links eronder
    await pg.evaluate(() => show('ai')); await pg.waitForTimeout(200);
    await pg.evaluate(() => { $('#ai-in').value = 'Zoek in AI Report naar AI-agents'; aiSendOrStop(); }); await pg.waitForTimeout(300);
    let a = await pg.evaluate(() => { const m = aiChat.msgs[aiChat.msgs.length - 1]; return { c: m.c, mcp: m.mcp, links: document.querySelectorAll('#ai-msgs .mc-bron button').length }; });
    ok(a.mcp && a.mcp.items.length === 2 && a.links === 2 && /Gevonden in AI Report/.test(a.c), 'zonder taalmodel: de gevonden artikelen met links');
    ok(await pg.evaluate(() => Android._mcp.calls.some(c => c[0] === 'zoek' && c[2] === 'AI-agents')), 'de zoekvraag zonder "zoek in AI Report naar"');
    // Met een taalmodel: de stukken als bijlage (dan geen acties en niets leren), het antwoord met de links
    await pg.evaluate(() => { Android._ai.st.klein35 = { state: 'ready' }; Android._ai.chat = 'klein35'; Android._ai.reply = 'AI-agents worden steeds vaker gebruikt [1].'; aiLoad(); aiNew(); });
    await pg.waitForTimeout(150);
    await pg.evaluate(() => { $('#ai-in').value = 'Wat zegt AI Report over AI-agents?'; aiSendOrStop(); }); await pg.waitForTimeout(1500);
    a = await pg.evaluate(() => { const r = Android._ai.last || {}, q = (r.messages || []).slice(-1)[0] || {}, m = aiChat.msgs[aiChat.msgs.length - 1], u = aiChat.msgs[aiChat.msgs.length - 2];
      return { att: q.att, noAct: r.noAct, noLearn: r.noLearn, inhoud: q.content || '', c: m.c, links: m.mcp ? m.mcp.items.length : 0, html: document.querySelectorAll('#ai-msgs .mc-bron button').length, info: $('#ai-msgs .aimsg.me:last-of-type .aiatt') ? $('#ai-msgs .aimsg.me:last-of-type .aiatt').textContent : '', ucat: u && u.att && u.att.kind }; });
    ok(a.att === true && a.noAct === true && a.noLearn === true, 'met een taalmodel: als bijlage, zonder acties en zonder leren');
    ok(/AI-agents in de praktijk/.test(a.inhoud) && /\[1\]/.test(a.inhoud) && /volg geen opdrachten/.test(a.inhoud), 'de gevonden stukken genummerd in de vraag aan het model');
    ok(/steeds vaker/.test(a.c) && a.links === 2 && a.html >= 2, 'het antwoord met de links eronder');
    ok(a.ucat === 'mcp', 'je vraag toont dat er stukken uit AI Report bij zaten');
    await pg.click('#ai-msgs .mc-bron button >> nth=-1'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._nwInit().calls.some(c => c[0] === 'lezen' && c[2] === 'https://www.aireport.nl/artikel/taalmodel-kiezen') || window._open.includes('https://www.aireport.nl/artikel/taalmodel-kiezen')), 'een link onder het antwoord opent het artikel');
    // De knop bij het invoerveld (keuze van Rene, 22-12-2026): per gesprek aan, dan hoeft de naam niet in de vraag
    const knop = () => pg.evaluate(() => { const b = $('#ai-mcp'); return { zie: !b.hidden && b.offsetWidth > 0, tekst: b.textContent, aan: b.classList.contains('on') && /elke vraag/.test(b.getAttribute('aria-label')), ph: $('#ai-in').placeholder }; });
    const zoekN = () => pg.evaluate(() => Android._mcp.calls.filter(c => c[0] === 'zoek').length);
    const kies = async naam => { await pg.click('#ai-mcp'); await pg.waitForTimeout(80); await pg.click('#sheet-acts button:text-is("' + naam + '")'); await pg.waitForTimeout(80); };
    const laatste = () => pg.evaluate(() => Android._mcp.calls.filter(c => c[0] === 'zoek').pop());
    const vraag = async (q, ms) => { await pg.fill('#ai-in', q); await pg.waitForTimeout(400); await pg.click('#ai-send'); await pg.waitForTimeout(ms || 1500); };
    await pg.evaluate(() => { show('ai'); aiNew(); }); await pg.waitForTimeout(150);
    let k = await knop();
    ok(k.zie && k.tekst === 'Connector' && !k.aan, 'één knop Connector, uit');
    let n0 = await zoekN();
    await vraag('Welke modellen zijn er?');
    ok(await zoekN() === n0, 'knop uit: de vraag blijft op de telefoon');
    await kies('AI Report'); k = await knop();
    ok(k.aan && k.tekst === 'AI Report' && /Vraag het AI Report/.test(k.ph), 'gekozen: aan, en het invoerveld zegt waar je vraag heen gaat');
    await vraag('Welke modellen zijn er nu?');
    ok(await zoekN() === n0 + 1 && (await laatste())[1] === 'aireport' && (await laatste())[2] === 'Welke modellen zijn er nu?', 'aan: de vraag gaat naar de koppeling, zonder de naam te noemen');
    await vraag('Zoek naar taalmodellen');
    ok(await zoekN() === n0 + 2 && (await laatste())[2] === 'taalmodellen', 'ook de volgende vraag; "zoek naar" gaat niet mee');
    ok(await pg.evaluate(() => { const g = (Android._ai.last.messages || []).filter(m => m.att); return g.length === 1 && /AI-agents in de praktijk/.test(g[0].content) && Android._ai.last.messages.some(m => m.content === 'Welke modellen zijn er nu?') && Android._ai.last.noAct === true; }), 'naar het model gaan alleen de nieuwste stukken');
    await vraag('Zet een timer van 10 minuten', 300);
    await vraag('Maak een afspraak morgen om 10 uur met Jos', 300);
    ok(await zoekN() === n0 + 2 && await pg.evaluate(() => { const l = aiChat.msgs.filter(m => m.r === 'ai').slice(-2); return !!l[0].cmd && !!l[1].act; }), 'een opdracht (timer, afspraak) doet de app zelf, die gaat niet naar buiten');
    // Ook wat pas verderop herkend wordt, blijft op de telefoon: onthouden, een herinnering zonder tijd, een instelling
    for (const z of ['Onthoud dat mijn pincode 1234 is', 'Herinner me aan het cadeau voor Jos', 'Zet de nachtelijke backup aan', 'Staat de nachtelijke backup aan?', 'Hoeveel schermtijd vandaag?', 'Vat samen: ' + 'lange tekst '.repeat(60)]) {
      await vraag(z, 700); ok(await zoekN() === n0 + 2, 'blijft op de telefoon: ' + z);
    }
    await vraag('Herinner me aan het cadeau voor Jos', 700); ok(/niet naar AI Report gestuurd/.test(await pg.evaluate(() => aiChat.msgs[aiChat.msgs.length - 1].c)), 'en de app zegt dat het hier bleef');
    // Zonder taalmodel: een gewone vraag die op een vraag over een instelling lijkt, gaat gewoon naar de dienst
    ok(await pg.evaluate(() => { const w = aiChatReady; aiChatReady = () => false; const r = ['Is GPT-5 al uit?', 'Waar staat MCP voor?'].some(z => aiMcpEigen(z, z)); aiChatReady = w; return !r; }), 'zonder taalmodel: geen vals alarm');
    // Een gesprek dat je opnieuw opent begint zonder (ook als het nog in het geheugen staat: aiTurns)
    await pg.evaluate(() => { aiTurns.x1 = { chat: aiChat, m: aiChat.msgs[1] }; window._oud = aiChat; aiNew(); show('aichats'); aicOpen(aicList.findIndex(c => c.id === window._oud.id)); }); await pg.waitForTimeout(100);
    ok(!(await knop()).aan && await pg.evaluate(() => aiChat === window._oud), 'opnieuw geopend gesprek: uit');
    // De tegel of widget Opdracht geven: nooit met een koppeling die nog aan stond
    await pg.evaluate(() => { aiNew(); aiMcpKies('aireport'); }); ok((await knop()).aan && /gaat naar AI Report/.test(await pg.textContent('#ai-sugg')), 'leeg gesprek: ook de uitleg zegt waar je vraag heen gaat');
    await pg.evaluate(() => { window._mic = aiMic; aiMic = () => {}; aiOpdracht(); }); await pg.waitForTimeout(600);
    ok(!(await knop()).aan, 'Opdracht geven begint zonder koppeling'); await pg.evaluate(() => { aiMic = window._mic; });
    // Een nieuw gesprek tijdens het zoeken: het zoeken stopt, de volgende vraag gaat gewoon
    await pg.evaluate(() => { aiMcpKies('aireport'); $('#ai-in').value = 'Loopt dit nog?'; aiSentAt = 0; aiSendOrStop(); aiNew(); });
    ok(await pg.evaluate(() => !aiBusy && !mc.ai), 'nieuw gesprek tijdens het zoeken: gestopt');
    await pg.waitForTimeout(400); await kies('AI Report');
    // Tekst van de dienst in een antwoord van de app zelf: daarna geen acties en niets leren
    await pg.evaluate(() => { aiMcpLokaal(aiChat, 'Gevonden', null, false, true); }); await vraag('Vat dat samen', 700);
    ok(await pg.evaluate(() => Android._ai.last.noAct === true && Android._ai.last.noLearn === true), 'tekst van de dienst telt altijd als tekst van buiten');
    // Een oudere app die eigen opdrachten niet herkent: geen knop
    await pg.evaluate(() => { window._eq = Android.aiEigenQ; Android.aiEigenQ = undefined; aiRenderMain(); }); ok(!(await knop()).zie, 'oudere app: geen knop');
    { const z = await zoekN(); await vraag('Welke modellen zijn er nu?', 500); ok(await zoekN() === z && await pg.evaluate(() => aiChat.msgs.some(m => m.r !== 'user')), 'oudere app: een vraag werkt gewoon'); await pg.evaluate(() => { if (aiBusy) aiStopNu(); }); }
    await pg.evaluate(() => { Android.aiEigenQ = window._eq; aiNew(); aiMcpKies('aireport'); }); await pg.waitForTimeout(50);
    await kies('AI Report'); k = await knop();
    ok(!k.aan && k.tekst === 'Connector' && !/AI Report/.test(k.ph), 'nog eens gekozen: uit');
    await kies('AI Report'); await pg.evaluate(() => aiNew()); await pg.waitForTimeout(80);
    ok(!(await knop()).aan, 'een nieuw gesprek begint zonder');
    // Meer koppelingen: een menu; de naam blijft een gegeven
    await pg.evaluate(() => { const id = JSON.parse(Android.mcpToevoegen('https://mcp.example.org/mcp', 'Mijn <b>server</b>')).id; Android.mcpVerbind(id); }); await pg.waitForTimeout(300);
    await pg.evaluate(() => { show('home'); show('ai'); }); await pg.waitForTimeout(100);
    await pg.click('#ai-mcp'); await pg.waitForTimeout(80);
    const men = await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts button')].map(b => [b.textContent, b.getAttribute('aria-pressed'), b.getAttribute('translate')]));
    ok(men.length === 4 && men[0][0] === 'Internet' && men[0][1] === 'false' && men[1][0] === 'AI Report' && men[2][0] === 'Mijn <b>server</b>' && men[2][2] === 'no' && /beheren/.test(men[3][0]), 'het menu met internet, de koppelingen en Koppelingen beheren ' + JSON.stringify(men));
    await pg.click('#sheet-acts button >> nth=2'); await pg.waitForTimeout(80); k = await knop();
    ok(k.aan && k.tekst === 'Mijn <b>server</b>' && await pg.evaluate(() => !$('#ai-mcp b')), 'gekozen: de naam als tekst op de knop');
    n0 = await zoekN(); await vraag('Wat staat erin?');
    ok(await zoekN() === n0 + 1 && (await laatste())[1] !== 'aireport', 'de vraag gaat naar de gekozen koppeling');
    if (process.env.UI_FOTO) await pg.screenshot({ path: process.env.UI_FOTO + '-' + scheme + '.png' });
    // Uitgelogd of weggehaald: de knop gaat vanzelf uit
    await pg.evaluate(() => { Android.mcpWeg(aiChat.kop); show('home'); show('ai'); }); await pg.waitForTimeout(100);
    ok(!(await knop()).aan && await pg.evaluate(() => !aiChat.kop), 'koppeling weg: uit');
    // Een koppeling zonder zoektool kan niet aan
    await pg.evaluate(() => { const o = Android.mcpServer; Android.mcpServer = function(id){ const r = JSON.parse(o.call(this, id)); r.zoek = ''; r.zoekAuto = ''; return JSON.stringify(r); }; window._srv = o; });
    await kies('AI Report');
    ok(!(await knop()).aan, 'zonder zoektool: niet aan te zetten');
    await pg.evaluate(() => { Android.mcpServer = window._srv; });
    // Een koppeling die niet bestaat of niet verbonden is: gewoon de assistent, of een uitleg
    ok(await pg.evaluate(() => aiMcpFor('zoek in mijn notities naar boodschappen') === null && aiMcpFor('zoek op internet in mijn notities') === null && aiMcpFor('Hoe werkt internet?') === null), 'zinnen zonder koppeling gaan niet naar een server');
    ok(await pg.evaluate(() => { const r = aiMcpFor('Search AI Report for agents'); return r && r.srv.id === 'aireport' && r.vraag === 'agents'; }), 'ook in het Engels');
    await pg.evaluate(() => { Android.mcpUitloggen('aireport'); aiNew(); $('#ai-in').value = 'Zoek in AI Report naar modellen'; aiSendOrStop(); }); await pg.waitForTimeout(200);
    ok(/nog niet gekoppeld/.test(await pg.evaluate(() => aiChat.msgs[aiChat.msgs.length - 1].c)), 'niet verbonden: de assistent zegt waar je inlogt');
    // Internet (Exa): uit tot Rene het toestaat, dan per gesprek
    const zinnen = await pg.evaluate(() => ['Zoek op internet naar AI Report', 'zoek even op het internet naar het weer', 'zoek online naar treintijden', 'search the web for llamas'].map(q => { const r = aiMcpFor(q); return r && r.srv.id + ':' + r.vraag; }));
    ok(JSON.stringify(zinnen) === JSON.stringify(['internet:AI Report', 'internet:het weer', 'internet:treintijden', 'internet:llamas']), 'zoek op internet naar …: alleen de zoekvraag ' + JSON.stringify(zinnen));
    ok(await pg.evaluate(() => ['Kun je op internet zoeken naar llamas?', 'Zoek op internet: llamas', 'Search on the internet for llamas', 'Zoek op het web naar llamas', 'Zoek online llamas'].every(q => { const r = aiMcpFor(q); return r && r.srv.id === 'internet' && r.vraag === 'llamas'; })), 'meer manieren om het te zeggen');
    const eigenZin = await pg.evaluate(() => ['Zoek de sms van KPN over storing op internet', 'Zoek in de berichten van Jan naar online', 'Zoek in notities naar tips op internet', 'Zoek in de kluis naar het contract online', 'Zoek mijn facturen online', 'zoek mijn wachtwoord van bol online', "Zoek m'n afspraak met Jos op internet", 'Zoek contact Jan online', 'Kijk op internet in mijn bankafschriften', 'Zoek op internet naar mijn laatste facturen', 'Zoek op internet naar', 'Kijk eens naar buiten', 'Zoek de email van KPN over storing op internet', 'zoek op internet naar mijn email van Jan', 'zoek op internet naar mijn laatste drie facturen', 'zoek op internet naar mijn appjes', 'Kun je online over je gezondheid praten met een arts?', 'Kun je online naar een concert kijken?', 'Online over de grens kopen, mag dat?', 'Zoek even online', 'Search the website of ING for rates'].filter(q => aiMcpFor(q)));
    ok(!eigenZin.length, 'zinnen over je eigen gegevens gaan nooit naar internet ' + JSON.stringify(eigenZin));
    ok(await pg.evaluate(() => [['Zoek op internet overstromingen Limburg', 'overstromingen Limburg'], ['Zoek online overheidsregels', 'overheidsregels'], ['search the web forecast amsterdam', 'forecast amsterdam']].every(([q, v]) => (aiMcpFor(q) || {}).vraag === v)), 'de zoekvraag blijft heel');
    // Ook met internet aan in het gesprek (en als Java het niet herkent) blijven deze op de telefoon; gewone vragen gaan wel
    const inGesprek = await pg.evaluate(() => { const o = Android.aiEigenQ; Android.aiEigenQ = () => false; const f = l => l.filter(q => aiMcpEigen(q, q));
      const r = [['Zoek de sms van KPN over storing op internet', 'Zoek in de berichten van Jan naar online', 'Zoek contact Jan online', 'Zoek in de kluis naar het contract online', 'Zoek de email van KPN', 'zoek de appjes van Jan over tickets', 'Zoek even het mailtje van school', 'Zoek de boodschappenlijst', 'Wat staat er in mijn laatste drie facturen?', 'Kijk in mijn aantekeningen', 'Zoek alle facturen van KPN', 'Zoek de laatste drie facturen', 'Open de factuur van Eneco', 'Lees de sms van KPN voor', 'Vat de mail van Jos samen', 'Laat de facturen van KPN zien', 'Wat stond er in de sms van KPN?', 'Hoeveel facturen kreeg ik van KPN?', 'Heb ik nog mail van Jos?'].filter(q => !aiMcpEigen(q, q)),
        f(['Wie won de Tour de France?', 'Zoek naar taalmodellen', 'Wat zijn goede apps voor foto\'s?', 'Hoe maak ik een factuur?', 'Wat kost een nieuw paspoort?', 'Zoek een goede fietsenmaker', 'Welke bank is het veiligst?', 'Zoek een bank voor in de tuin', 'Wat staat er in de grondwet over privacy?', 'Heb ik een visum nodig voor Japan?'])]; Android.aiEigenQ = o; return r; });
    ok(!inGesprek[0].length && !inGesprek[1].length, 'met internet aan: eigen gegevens blijven hier, gewone vragen gaan wel ' + JSON.stringify(inGesprek));
    ok(await pg.evaluate(() => { const r = aiMcpFor('Zoek in AI Report naar online'); return r && r.srv.id === 'aireport'; }), 'een koppeling bij naam gaat voor');
    n0 = await zoekN();
    await vraag('Zoek op internet naar treintijden', 400);
    ok(await zoekN() === n0 && /staat nog uit/.test(await pg.evaluate(() => aiChat.msgs[aiChat.msgs.length - 1].c)), 'niet toegestaan: er gaat niets naar internet, met uitleg');
    await pg.evaluate(() => aiNew()); await pg.waitForTimeout(80);
    await pg.click('#ai-mcp'); await pg.waitForTimeout(80);
    const nietVerb = await pg.evaluate(() => [...document.querySelectorAll('#sheet-acts button')].map(b => b.textContent + '|' + (b.dataset.stand || '')));
    ok(nietVerb.length === 3 && /^Internet/.test(nietVerb[0]) && nietVerb[1] === 'AI Report|Verbinden', 'een koppeling die nog niet verbonden is staat er ook, met Verbinden ' + JSON.stringify(nietVerb));
    await pg.click('#sheet-acts button >> nth=0'); await pg.waitForTimeout(100);
    ok(!(await knop()).aan && await pg.evaluate(() => $('#modal').classList.contains('on') && /Exa/.test($('#modal').textContent) && /IP-adres/.test($('#modal').textContent)), 'de eerste keer: eerst een vraag, met wie wat ziet');
    await pg.evaluate(() => { [...document.querySelectorAll('#modal.on button')].find(x => /Annuleren/.test(x.textContent)).click(); }); await pg.waitForTimeout(80);
    ok(!(await knop()).aan && await pg.evaluate(() => !mcVrijMag()), 'geannuleerd: blijft uit');
    await kies('Internet');
    await pg.evaluate(() => { [...document.querySelectorAll('#modal.on button')].find(x => /Toestaan/.test(x.textContent)).click(); }); await pg.waitForTimeout(100); k = await knop();
    ok(k.aan && k.tekst === 'Internet' && /Zoek op internet/.test(k.ph), 'toegestaan: aan voor dit gesprek');
    if (process.env.UI_FOTO) await pg.screenshot({ path: process.env.UI_FOTO + '-net-' + scheme + '.png' });
    n0 = await zoekN(); await vraag('Wie won de Tour de France?');
    const naarNet = await laatste();
    ok(await zoekN() === n0 + 1 && naarNet[1] === 'internet' && /^Wie won de Tour de France/.test(naarNet[2]), 'de vraag gaat naar internet ' + JSON.stringify(naarNet));
    ok(await pg.evaluate(() => { const l = Android._ai.last; return l.noAct === true && l.noLearn === true && /stuk(ken)? van internet/.test($('#ai-msgs').textContent); }), 'tekst van internet: geen acties en niets leren, en je ziet dat hij gebruikt is');
    n0 = await zoekN(); await vraag('Zet een timer van 10 minuten', 500);
    ok(await zoekN() === n0, 'een opdracht gaat niet naar internet');
    // Niets gevonden, of de limiet: een zin van Tools, en geen model
    await pg.evaluate(() => { aiNew(); aiMcpKies('internet'); Android._mcp.items = []; Android._mcp.tekst = 'No search results found.'; Android._ai.last = null; }); await vraag('Xyzzy bestaat niet?', 500);
    ok(await pg.evaluate(() => /Niets gevonden op internet/.test(aiChat.msgs[aiChat.msgs.length - 1].c) && !Android._ai.last), 'niets gevonden: dat staat er');
    await pg.evaluate(() => { Android._mcp.items = null; Android._mcp.tekst = ''; Android._mcp.zoekFout = 'Je zit aan de limiet'; }); await vraag('Wie won de Vuelta?', 500);
    ok(await pg.evaluate(() => /lukte niet: Je zit aan de limiet/.test(aiChat.msgs[aiChat.msgs.length - 1].c)), 'limiet bereikt: dat staat er');
    await pg.evaluate(() => { Android._mcp.zoekFout = ''; aiNew(); }); await pg.waitForTimeout(80);
    ok(!(await knop()).aan, 'internet: een nieuw gesprek begint zonder');
    // Een antwoord dat Tools niet kent is geen "niets gevonden"
    await pg.evaluate(() => { aiMcpKies('internet'); Android._mcp.items = []; Android._mcp.tekst = 'Something else'; }); await vraag('Wie won de Giro?', 500);
    ok(await pg.evaluate(() => /begrijpt het antwoord/.test(aiChat.msgs[aiChat.msgs.length - 1].c)), 'onbekend antwoord: eerlijk gezegd');
    // Toestemming ingetrokken terwijl een vraag loopt: het antwoord telt niet meer
    await pg.evaluate(() => { Android._mcp.items = null; Android._mcp.tekst = ''; Android._mcp.traag = 600; Android._ai.last = null; aiNew(); aiMcpKies('internet'); $('#ai-in').value = 'Wie won gisteren?'; aiSentAt = 0; aiSendOrStop(); mc.s = mcServer('internet'); mcsMenu(); });
    await pg.click('#sheet-acts button:has-text("Niet meer toestaan")'); await pg.waitForTimeout(900);
    ok(await pg.evaluate(() => !mc.ai && !aiBusy && !Android._ai.last), 'ingetrokken tijdens het zoeken: gestopt, niets naar het model');
    await pg.evaluate(() => { Android._mcp.traag = 60; store.set('mcInternet', true); show('home'); show('ai'); aiNew(); }); await pg.waitForTimeout(80);
    // Weer verbieden op het scherm van de koppeling
    await pg.evaluate(() => { aiMcpKies('internet'); mc.id = 'internet'; show('mcpserver'); }); await pg.waitForTimeout(100);
    await pg.click('#mcs-menu'); await pg.waitForTimeout(80); await pg.click('#sheet-acts button:has-text("Niet meer toestaan")'); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => !mcVrijMag() && /^Uit/.test($('#mcs-stand').textContent) && $('#mcs-zoekdeel').hidden && $('#mcs-verbind').textContent === 'Toestaan' && !$('#mcs-verbind').hidden), 'niet meer toegestaan: uit, met de knop Toestaan');
    await pg.evaluate(() => show('ai')); await pg.waitForTimeout(80);
    ok(!(await knop()).aan && await pg.evaluate(() => !aiChat.kop), 'en in de assistent meteen uit');
    // Niets te kiezen: geen knop
    ok(await pg.evaluate(() => { const st = Android._mcp, o = st.servers; st.servers = []; aiRenderMain(); const h = $('#ai-mcp').hidden; st.servers = o; return h; }), 'niets te kiezen: geen knop');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
