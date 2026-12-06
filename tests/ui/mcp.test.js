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
    ok(lijst.length === 1 && /AI Report/.test(lijst[0]) && /Niet verbonden/.test(lijst[0]), 'AI Report staat er, nog niet verbonden');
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
    ok(await pg.evaluate(() => current === 'mcp' && document.querySelectorAll('#mc-lijst .strow').length === 1), 'weggehaald na een vraag');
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
    // Een koppeling die niet bestaat of niet verbonden is: gewoon de assistent, of een uitleg
    ok(await pg.evaluate(() => aiMcpFor('zoek in mijn notities naar boodschappen') === null && aiMcpFor('Zoek op internet naar AI Report') === null), 'zinnen zonder koppeling gaan niet naar een server');
    ok(await pg.evaluate(() => { const r = aiMcpFor('Search AI Report for agents'); return r && r.srv.id === 'aireport' && r.vraag === 'agents'; }), 'ook in het Engels');
    await pg.evaluate(() => { Android.mcpUitloggen('aireport'); aiNew(); $('#ai-in').value = 'Zoek in AI Report naar modellen'; aiSendOrStop(); }); await pg.waitForTimeout(200);
    ok(/nog niet gekoppeld/.test(await pg.evaluate(() => aiChat.msgs[aiChat.msgs.length - 1].c)), 'niet verbonden: de assistent zegt waar je inlogt');
    await pg.close();
  }
  await b.close();
  console.log('errors', errs);
  process.exit(errs.length ? 1 : 0);
})();
