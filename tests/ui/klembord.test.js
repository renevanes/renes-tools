// Klembord delen (wens van Rene, 18-12-2026): tekst en wachtwoorden uitwisselen met een browser op een ander apparaat,
// eind-tot-eind versleuteld. Hier: het scherm in Tools (met de testbrug, die echt versleutelt zoals Java), de pagina
// (docs/klembord) en die twee samen: via internet (ntfy.sh nagebootst met routeWebSocket en route) en rechtstreeks
// (WebRTC tussen twee pagina's). De QR-codes worden echt gelezen met jsQR.
const { chromium } = require('playwright');
const path = require('path'), fs = require('fs');
const DOCS = path.join(__dirname, '..', '..', 'docs', 'klembord');
const PAGINA = 'https://renevanes.github.io/renes-tools/klembord/';
const TYPE = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css' };

(async () => {
  const b = await chromium.launch({ args: ['--disable-features=WebRtcHideLocalIpsWithMdns'] });
  const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const wacht = async (fn, ms = 4000) => { const eind = Date.now() + ms; while (Date.now() < eind) { if (await fn()) return true; await new Promise(r => setTimeout(r, 40)); } return false; };

  // De kopieën op de pagina zijn gelijk aan die in de app
  for (const f of ['qrcode.js', 'jsQR.js', 'QRCODE-LICENSE', 'JSQR-LICENSE'])
    ok(fs.readFileSync(path.join(DOCS, f)).equals(fs.readFileSync(path.join(__dirname, '..', '..', 'web', 'vendor', f))), 'docs/klembord/' + f + ' gelijk aan web/vendor');
  ok(fs.existsSync(path.join(__dirname, '..', '..', 'docs', '.nojekyll')), 'docs/.nojekyll staat er (GitHub Pages)');

  // ---------- het scherm in Tools ----------
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto('file://' + path.join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    ok(await pg.evaluate(() => !!TOOLS.klembord && BACK.klembord === 'home' && BACK.klembordset === 'klembord' && !!document.getElementById('tile-klembord') && TILE_TOOL['tile-klembord'] === 'klembord'), 'tool, tegel en terug geregistreerd');
    await pg.evaluate(() => show('klembord')); await pg.waitForTimeout(100);
    ok(await pg.isVisible('#kb-start') && !(await pg.isVisible('#kb-sessie')) && !(await pg.isVisible('#kb-oud')), 'begin: uitleg en scannen');
    ok((await pg.textContent('#kb-adres')) === PAGINA, 'het adres van de pagina staat er');
    ok(await pg.evaluate(() => document.querySelectorAll('#s-klembord .big:not(.tonal):not(.ghost)').length <= 1), 'hooguit één hoofdknop');
    ok(await pg.isVisible('#kb-net'), 'zichtbaar: wat er via internet gaat');
    // Een verkeerde QR-code
    await pg.evaluate(() => kbKoppel('https://example.com/#hallo'));
    ok(/geen QR-code van Klembord delen/.test(await pg.textContent('#toast')), 'andere code: een melding');
    await pg.evaluate(() => kbKoppel('https://renevanes.github.io/renes-tools/klembord/#2n~abc'));
    ok(/nieuwere versie/.test(await pg.textContent('#toast')), 'nieuwere versie: bijwerken');
    await pg.evaluate(() => kbKoppel('https://renevanes.github.io/renes-tools/klembord/#1n~kort'));
    ok(/klopt niet/.test(await pg.textContent('#toast')), 'kapotte sleutel: klopt niet');
    await pg.evaluate(() => kbKoppel('https://renevanes.github.io.evil.example/renes-tools/klembord/#1n~AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8'));
    ok(/niet van de pagina van Tools/.test(await pg.textContent('#toast')), 'een andere pagina met een sleutel: geweigerd');
    await pg.evaluate(() => kbKoppel('https://renevanes.github.io/renes-tools/klembord/#1n~AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8~192.168.1.1'));
    ok(/klopt niet/.test(await pg.textContent('#toast')), 'een ongeldige server in de code: geweigerd');
    ok(!(await pg.isVisible('#kb-sessie')), 'geen sessie na een verkeerde code');

    // Een goede code (via internet, de dienst nagebootst): wat Tools stuurt komt terug als bericht van de pagina
    const sleutel = 'AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8';
    await pg.evaluate(s => kbKoppel('https://renevanes.github.io/renes-tools/klembord/#1n~' + s), sleutel); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => Android._kb.calls.some(c => c[0] === 'start' && /"min":10/.test(c[2]) && /"wis":60/.test(c[2]))), 'instellingen gaan mee (10 min, 60 s)');
    ok(await pg.isVisible('#kb-sessie') && /Wacht op de pagina/.test(await pg.textContent('#kb-stand')) && /via ntfy\.sh/.test(await pg.textContent('#kb-stand')), 'sessie: wacht op de pagina, via ntfy.sh');
    ok(await pg.evaluate(() => Android._kb.posts.length === 1 && /^rk1\./.test(Android._kb.posts[0])), 'Tools zegt hallo (versleuteld stuk)');
    // De pagina nagebootst in deze pagina: dezelfde sleutel, versleutelen zoals de pagina
    await pg.evaluate(async s => {
      const ub = x => Uint8Array.from(atob(x.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((x.length + 3) % 4)), c => c.charCodeAt(0));
      const bb = a => { let x = ''; a.forEach(c => { x += String.fromCharCode(c); }); return btoa(x).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); };
      const key = await crypto.subtle.importKey('raw', ub(s), 'AES-GCM', false, ['encrypt']);
      window._webStuur = async (env, stukId) => {
        if (!('pid' in env)) env = Object.assign({ pid: 'pagina1' }, env);
        const iv = crypto.getRandomValues(new Uint8Array(12));
        const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData: new TextEncoder().encode('rt-klembord-1') }, key, new TextEncoder().encode(JSON.stringify(env))));
        const all = new Uint8Array(12 + ct.length); all.set(iv); all.set(ct, 12);
        await Android._kbIn('rk1.' + (stukId || env.id) + '.0.1.' + bb(all));
      };
    }, sleutel);
    await pg.evaluate(() => _webStuur({ v: 1, van: 'web', soort: 'hallo', id: 'h1', antwoord: true, t: Date.now() })); await pg.waitForTimeout(60);
    ok(/^Verbonden/.test(await pg.textContent('#kb-stand')), 'hallo van de pagina: verbonden');
    ok(/Controlecode 2823/.test(await pg.textContent('#kb-code')), 'controlecode zoals Java (KlembordTest)');
    // Een bericht zonder id van de pagina telt niet
    await pg.evaluate(() => _webStuur({ v: 1, van: 'web', pid: '', soort: 'tekst', id: 'zp', tekst: 'zonder pagina', t: Date.now() })); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => Android._kb.zonderPid === 1 && !/zonder pagina/.test($('#kb-in').textContent)), 'bericht zonder pagina-id genegeerd');
    // Een tekst van buiten staat er als tekst, en wordt vanzelf gekopieerd
    await pg.evaluate(() => _webStuur({ v: 1, van: 'web', soort: 'tekst', id: 't1', tekst: '<img src=x onerror=window._xss=1>Hallo', t: Date.now() })); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => !document.querySelector('#kb-in img') && !window._xss && /<img src=x/.test($('#kb-in').textContent)), 'ontvangen tekst als tekst');
    ok(await pg.evaluate(() => $('#kb-in .kb-tekstje').getAttribute('translate') === 'no'), 'ontvangen tekst niet vertaald');
    ok(await pg.evaluate(() => Android._copied === '<img src=x onerror=window._xss=1>Hallo') && /Ontvangen en gekopieerd/.test(await pg.textContent('#toast')), 'vanzelf gekopieerd');
    ok(/Ontvangen \(1\)/.test(await pg.textContent('#kb-tab-in')), 'telling op het tabblad');
    // Gevoelig: verborgen, Tonen, kopiëren met leegmaken
    await pg.evaluate(() => _webStuur({ v: 1, van: 'web', soort: 'tekst', id: 't2', tekst: 'geheim-wachtwoord', gevoelig: true, t: Date.now() })); await pg.waitForTimeout(60);
    ok(/over 60 seconden/i.test(await pg.textContent('#toast')), 'gevoelig: melding dat het klembord leeg wordt gemaakt');
    const eerste = () => pg.evaluate(() => $('#kb-in .kb-rij .kb-tekstje').textContent);
    ok((await eerste()) === '••••••••' && !(await pg.evaluate(() => $('#kb-in').textContent.includes('geheim-wachtwoord'))), 'gevoelig: verborgen in de lijst');
    await pg.click('#kb-in .kb-rij >> text=Tonen');
    ok((await eerste()) === 'geheim-wachtwoord', 'Tonen laat het even zien');
    await pg.click('#kb-in .kb-rij >> text=Verbergen');
    ok((await eerste()) === '••••••••', 'Verbergen verbergt het weer');
    // Een oud bericht opnieuw, onder een ander id: telt niet
    await pg.evaluate(() => _webStuur({ v: 1, van: 'web', soort: 'tekst', id: 't2', tekst: 'geheim-wachtwoord', gevoelig: true, t: Date.now() }, 'anders'));
    await pg.evaluate(() => _webStuur({ v: 1, van: 'web', soort: 'tekst', id: 't2', tekst: 'geheim-wachtwoord', gevoelig: true, t: Date.now() })); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => Android._kb.s.ontvangen.length === 2 && Android._kb.herhaald >= 1), 'herhaald bericht telt niet');
    // Naar Notities (wens van Rene, 19-12-2026): gewoon meteen, gevoelig na een vraag; daarna In Notities
    const nVoor = await pg.evaluate(() => notesGet().length);
    await pg.click('#kb-in .kb-rij:has-text("Hallo") >> text=Naar Notities'); await pg.waitForTimeout(40);
    ok(await pg.evaluate(n => notesGet().length === n + 1 && notesGet().some(x => x.text === '<img src=x onerror=window._xss=1>Hallo' && x.title === '<img src=x onerror=window._xss=1>Hallo'), nVoor), 'naar Notities: notitie met de tekst');
    ok(await pg.evaluate(() => { const b = [...document.querySelectorAll('#kb-in .kb-rij:nth-child(2) button')].find(x => /Notities/.test(x.textContent)); return b && b.disabled && /In Notities/.test(b.textContent); }), 'naar Notities: daarna In Notities');
    await pg.click('#kb-in .kb-rij:first-child >> text=Naar Notities'); await pg.waitForTimeout(40);
    ok(await pg.isVisible('#modal') && /wachtwoordmanager/.test(await pg.textContent('#modal-text')) && await pg.evaluate(n => notesGet().length === n + 1, nVoor), 'gevoelig naar Notities: eerst een vraag');
    await pg.click('#modal-ok'); await pg.waitForTimeout(40);
    ok(await pg.evaluate(n => notesGet().length === n + 2 && notesGet().some(x => x.text === 'geheim-wachtwoord' && x.title === 'Gevoelige tekst van het klembord'), nVoor), 'gevoelig naar Notities: na ja bewaard, zonder de tekst in de titel');
    // Een eigen bericht, een stuk dat niet klopt, een echo van Tools zelf
    await pg.evaluate(() => Android._kbIn('rk1.x.0.1.AAAA')); await pg.evaluate(() => Android._kbIn('onzin')); await pg.waitForTimeout(40);
    ok(await pg.evaluate(() => Android._kb.s.ontvangen.length === 2), 'kapotte stukken tellen niet');
    // Versturen
    ok(await pg.evaluate(() => $('#kb-tab-in').getAttribute('aria-selected') === 'true'), 'iets ontvangen: het tabblad Ontvangen');
    await pg.click('#kb-tab-uit');
    await pg.click('#kb-stuur'); await pg.waitForTimeout(30);
    ok(/Typ of plak eerst iets/.test(await pg.textContent('#toast')), 'leeg versturen: een melding');
    await pg.evaluate(() => { $('#kb-tekst').value = 'x'.repeat(20001); }); // maxlength houdt typen al tegen
    await pg.click('#kb-stuur'); await pg.waitForTimeout(30);
    ok(/Te lang/.test(await pg.textContent('#toast')), 'te lang: een melding');
    await pg.fill('#kb-tekst', 'mijn-wachtwoord');
    await pg.click('#kb-gev'); await pg.click('#kb-stuur'); await pg.waitForTimeout(80);
    ok((await pg.inputValue('#kb-tekst')) === '' && !(await pg.evaluate(() => $('#kb-gev').classList.contains('on'))), 'na versturen: veld leeg, gevoelig weer uit');
    ok(await pg.evaluate(() => { const v = Android._kb.s.verstuurd[0]; return v.gevoelig && v.lengte === 15; }), 'als gevoelig verstuurd');
    ok(/Gevoelige tekst · 15 tekens/.test(await pg.textContent('#kb-uit')) && !(await pg.evaluate(() => $('#kb-uit').textContent.includes('mijn-wachtwoord'))), 'verstuurd: alleen soort en lengte, niet de tekst');
    ok(/Onderweg/.test(await pg.textContent('#kb-uit')), 'eerst onderweg');
    await pg.evaluate(() => _webStuur({ v: 1, van: 'web', soort: 'ontvangen', id: 'o1', ref: Android._kb.s.verstuurd[0].id, t: Date.now() })); await pg.waitForTimeout(60);
    ok(/Aangekomen/.test(await pg.textContent('#kb-uit')), 'bevestiging: aangekomen');
    // Plakken
    await pg.evaluate(() => { Android._kb.klembord = 'van het klembord'; });
    await pg.click('#kb-sessie >> text=Plakken');
    ok((await pg.inputValue('#kb-tekst')) === 'van het klembord', 'plakken zet het klembord in het veld');
    // De pagina stopt
    await pg.evaluate(() => _webStuur({ v: 1, van: 'web', soort: 'weg', id: 'w1', t: Date.now() })); await pg.waitForTimeout(60);
    ok(/De pagina heeft de sessie gestopt/.test(await pg.textContent('#toast')) && await pg.isVisible('#kb-start') && !(await pg.isVisible('#kb-sessie')), 'de pagina stopt: terug naar het begin');
    // Verlaten = stoppen (met een afscheid)
    await pg.evaluate(s => kbKoppel('https://renevanes.github.io/renes-tools/klembord/#1n~' + s), sleutel); await pg.waitForTimeout(60);
    const voor = await pg.evaluate(() => Android._kb.posts.length);
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(60);
    ok(await pg.evaluate(v => Android._kb.s === null && Android._kb.posts.length > v, voor), 'scherm verlaten: sessie gestopt, de pagina hoort het');
    // Naar Melden en terug houdt de sessie
    await pg.evaluate(() => show('klembord'));
    await pg.evaluate(s => kbKoppel('https://renevanes.github.io/renes-tools/klembord/#1n~' + s), sleutel); await pg.waitForTimeout(40);
    await pg.evaluate(() => show('klembordset')); await pg.waitForTimeout(40);
    ok(await pg.evaluate(() => !!Android._kb.s), 'naar de instellingen: sessie loopt door');
    // Instellingen
    await pg.selectOption('#kbs-min', '30'); await pg.selectOption('#kbs-wis', '0'); ok(await pg.evaluate(() => kbCfg().stun === true && $('#kbs-stun').getAttribute('aria-checked') === 'true'), 'STUN standaard aan');
    await pg.click('#kbs-vanzelf'); await pg.click('#kbs-stun');
    ok(await pg.evaluate(() => { const c = kbCfg(); return c.min === 30 && c.wis === 0 && c.vanzelf === false && c.stun === false; }), 'instellingen bewaard');
    ok(await pg.evaluate(() => { const oud = store.get('klembord'); store.set('klembord', { min: 10, wis: 60, vanzelf: true, stun: false }); const r = kbCfg().stun === true; store.set('klembord', oud); return r; }), 'STUN eenmalig aan, ook als hij vroeger uit stond');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(40);
    ok(await pg.evaluate(() => current === 'klembord' && !!Android._kb.s), 'terug uit de instellingen: sessie loopt nog');
    await pg.click('#kb-stop'); await pg.waitForTimeout(40);
    ok(await pg.evaluate(() => Android._kb.s === null) && await pg.isVisible('#kb-start'), 'Stoppen');
    // De gewone camera (wens van Rene, 19-12-2026): uit = een tip op het begin, en een kaart in de instellingen
    ok(await pg.isVisible('#kb-camtip'), 'link nog niet aan: tip over de gewone camera');
    await pg.click('#kb-camtip'); await pg.waitForTimeout(40);
    ok(await pg.evaluate(() => current === 'klembordset') && /Uit: de camera opent de pagina/.test(await pg.textContent('#kbs-link-stand')), 'instellingen: de stand van de link');
    await pg.click('#kbs-link'); await pg.waitForTimeout(40);
    await pg.evaluate(() => document.dispatchEvent(new Event('visibilitychange'))); await pg.waitForTimeout(20);
    ok(await pg.evaluate(() => Android._kb.calls.some(c => c[0] === 'linkInstellen')) && /Aan: de camera opent Tools/.test(await pg.textContent('#kbs-link-stand')), 'naar Android en terug: aan');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(40);
    ok(!(await pg.isVisible('#kb-camtip')), 'link aan: geen tip meer');
    // Geopend via de link: eerst een vraag, pas dan verbinden; een tweede keer niets
    await pg.evaluate(s => { Android._kb.link = 'https://renevanes.github.io/renes-tools/klembord/#1n~' + s; show('home'); openTool('klembord-link'); }, sleutel); await pg.waitForTimeout(60);
    ok(await pg.evaluate(() => current === 'klembord' && !Android._kb.s) && await pg.isVisible('#modal') && /controlecode 1234/.test(await pg.textContent('#modal-text')), 'via de link: eerst de vraag met de controlecode, nog geen sessie');
    await pg.evaluate(s => { Android._kb.link = 'https://renevanes.github.io/renes-tools/klembord/#1n~' + s.split('').reverse().join(''); Android._kb.linkControle = '9999'; openTool('klembord-link'); }, sleutel); await pg.waitForTimeout(60);
    ok(/controlecode 1234/.test(await pg.textContent('#modal-text')) && /nog een link binnen/.test(await pg.textContent('#toast')), 'een tweede link vervangt de open vraag niet');
    await pg.evaluate(() => { Android._kb.linkControle = ''; });
    await pg.click('#modal-cancel'); await pg.waitForTimeout(40);
    ok(await pg.evaluate(() => !Android._kb.s) && await pg.isVisible('#kb-start'), 'via de link: nee = niets');
    await pg.evaluate(s => { Android._kb.link = 'https://renevanes.github.io/renes-tools/klembord/#1n~' + s; openTool('klembord-link'); }, sleutel); await pg.waitForTimeout(60);
    await pg.click('#modal-ok'); await pg.waitForTimeout(80);
    ok(await pg.evaluate(() => !!Android._kb.s) && await pg.isVisible('#kb-sessie'), 'via de link: ja = verbonden');
    await pg.evaluate(() => openTool('klembord-link')); await pg.waitForTimeout(40);
    ok(!(await pg.isVisible('#modal')), 'de code geldt één keer');
    await pg.evaluate(s => { Android._kb.link = 'https://renevanes.github.io/renes-tools/klembord/#1n~' + s.split('').reverse().join(''); openTool('klembord-link'); }, sleutel); await pg.waitForTimeout(60);
    ok(!(await pg.isVisible('#modal')) && /loopt al een sessie/.test(await pg.textContent('#toast')) && await pg.evaluate(() => !!Android._kb.s), 'een link tijdens een sessie: geweigerd, de sessie blijft');
    await pg.evaluate(() => { Android._kb.link = 'https://renevanes.github.io/renes-tools/klembord/#1n~kort'; Android._kb.s = null; kbRender(); openTool('klembord-link'); }); await pg.waitForTimeout(60);
    ok(!(await pg.isVisible('#modal')) && /klopt niet/.test(await pg.textContent('#toast')), 'een kapotte code: alleen een melding');
    await pg.evaluate(s => kbKoppel('https://renevanes.github.io/renes-tools/klembord/#1n~' + s), sleutel); await pg.waitForTimeout(40);
    await pg.click('#kb-stop'); await pg.waitForTimeout(40);
    // Camera: geen toestemming
    await pg.evaluate(() => { Android._kb.cam = false; }); await pg.click('#kb-scan'); await pg.waitForTimeout(60);
    ok(/Zonder toestemming voor de camera/.test(await pg.textContent('#toast')), 'camera geweigerd: een melding');
    // Een oudere app zonder Klembord delen
    await pg.evaluate(() => { window._kbStaat = Android.klembordStaat; delete Android.klembordStaat; Android.klembordStaat = undefined; kbRender(); });
    ok(await pg.isVisible('#kb-oud') && !(await pg.isVisible('#kb-start')), 'oudere app: uitleg om bij te werken');
    await pg.evaluate(() => { Android.klembordStaat = window._kbStaat; });
    await pg.close();
  }

  // ---------- de pagina en Tools samen ----------
  const ctx = await b.newContext({ viewport: { width: 1000, height: 900 } });
  await ctx.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: 'https://renevanes.github.io' });
  await ctx.route(PAGINA + '**', r => {
    const u = new URL(r.request().url()); let f = u.pathname.replace('/renes-tools/klembord/', '') || 'index.html';
    if (!/^[A-Za-z0-9.-]+$/.test(f)) return r.fulfill({ status: 404, body: '' });
    const p = path.join(DOCS, f);
    if (!fs.existsSync(p)) return r.fulfill({ status: 404, body: '' });
    r.fulfill({ status: 200, contentType: TYPE[path.extname(f)] || 'application/octet-stream', body: fs.readFileSync(p) });
  });
  // ntfy.sh nagebootst: wat iemand op een onderwerp zet, krijgen alle luisteraars op dat onderwerp (ook de afzender)
  const luisteraars = new Map(); let app = null, appOnderwerp = null; const verkeer = [];
  const verdeel = (onderwerp, stuk) => {
    verkeer.push(stuk);
    (luisteraars.get(onderwerp) || []).forEach(ws => ws.send(JSON.stringify({ event: 'message', topic: onderwerp, message: stuk })));
    if (app && onderwerp === appOnderwerp) app.evaluate(s => Android._kbIn(s), stuk).catch(() => {});
  };
  const dienstPosts = [];
  await ctx.routeWebSocket(/^wss:\/\/(ntfy\.sh|push\.voorbeeld\.nl)\/.*\/ws$/, ws => {
    const onderwerp = new URL(ws.url()).pathname.split('/')[1];
    if (!luisteraars.has(onderwerp)) luisteraars.set(onderwerp, []);
    luisteraars.get(onderwerp).push(ws);
    ws.onClose(() => { const l = luisteraars.get(onderwerp); l.splice(l.indexOf(ws), 1); });
    setTimeout(() => ws.send(JSON.stringify({ event: 'open', topic: onderwerp })), 30);
  });
  await ctx.route(/^https:\/\/(ntfy\.sh|push\.voorbeeld\.nl)\/.*/, r => {
    const u = new URL(r.request().url()); dienstPosts.push(u.host);
    ok(r.request().method() === 'POST' && u.searchParams.get('cache') === 'no' && u.searchParams.get('firebase') === 'no', 'de pagina post zonder opslag bij de dienst');
    verdeel(u.pathname.split('/')[1], r.request().postData() || '');
    r.fulfill({ status: 200, contentType: 'application/json', body: '{}' });
  });

  const web = await ctx.newPage(); web.on('pageerror', e => errs.push('pagina: ' + e.message));
  await web.goto(PAGINA);
  await wacht(() => web.evaluate(() => !!document.querySelector('#qr-n canvas')));
  ok(await wacht(async () => /scan de QR-code met Tools/.test(await web.textContent('#stand-n'))), 'pagina: verbonden met de dienst, klaar om te scannen');
  ok(await web.evaluate(() => !document.querySelector('#meer').open) && await web.isVisible('#qr-n canvas') && !(await web.isVisible('#tab-d')) && !(await web.isVisible('#dienst-keuze')),
    'pagina eenvoudig: alleen de QR-code via internet, de rest onder Meer opties');
  // Hoe de pagina zijn QR-code leest: jsQR op het canvas
  const leesQr = (pg, sel) => pg.evaluate(sel => { const c = document.querySelector(sel); return jsQR(c.getContext('2d').getImageData(0, 0, c.width, c.height).data, c.width, c.height).data; }, sel);
  const code = await leesQr(web, '#qr-n canvas');
  ok(/^https:\/\/renevanes\.github\.io\/renes-tools\/klembord\/#1n~[A-Za-z0-9_-]{43}$/.test(code), 'QR-code van de pagina: adres met sleutel');

  const appStuur = async (tekst, gevoelig) => { await app.click('#kb-tab-uit'); await app.fill('#kb-tekst', tekst); if (gevoelig) await app.click('#kb-gev'); await app.click('#kb-stuur'); };
  app = await ctx.newPage({ viewport: { width: 390, height: 844 } }); app.on('pageerror', e => errs.push('app: ' + e.message));
  await app.exposeFunction('__kbPost', (onderwerp, stuk, dienst) => { appOnderwerp = onderwerp; dienstPosts.push(dienst); verdeel(onderwerp, stuk); });
  await app.goto('file://' + path.join(__dirname, 'ui', 'index.html')); await app.waitForTimeout(300);
  await app.evaluate(() => show('klembord'));
  await app.evaluate(c => kbKoppel(c), code);
  appOnderwerp = await app.evaluate(() => Android._kb.s.onderwerp);
  ok(await wacht(() => web.isVisible('#sessie')), 'pagina: verbonden met Tools');
  ok(await wacht(async () => /^Verbonden · via ntfy\.sh/.test(await app.textContent('#kb-stand'))), 'Tools: verbonden met de pagina');
  const codeTools = (await app.textContent('#kb-code')).match(/\d{4}/)[0];
  ok((await web.textContent('#code')).includes(codeTools) && (await web.textContent('#code-n')).includes(codeTools), 'zelfde controlecode in Tools en op de pagina');
  ok(!(await app.isVisible('#kb-tweede')), 'één pagina: geen waarschuwing');
  ok(verkeer.every(x => /^rk1\.[A-Za-z0-9_-]+\.\d+\.\d+\.[A-Za-z0-9_-]+$/.test(x)) && !verkeer.some(x => /hallo|tekst/.test(x)), 'bij de dienst alleen versleutelde stukken');
  // Van de browser naar de telefoon, gevoelig
  await web.fill('#tekst', 'S3cret!wachtwoord'); await web.check('#gevoelig'); await web.click('#stuur');
  ok(await wacht(() => app.evaluate(() => Android._kb.s && Android._kb.s.ontvangen.some(x => x.tekst === 'S3cret!wachtwoord' && x.gevoelig))), 'browser → telefoon: aangekomen en ontsleuteld');
  ok(!verkeer.some(x => x.includes('S3cret')), 'het wachtwoord gaat niet leesbaar langs de dienst');
  ok(await wacht(async () => /Aangekomen op de telefoon/.test(await web.textContent('#uit'))), 'pagina: aangekomen op de telefoon');
  // Van de telefoon naar de browser (lang: in meer stukken)
  const lang = 'regel '.repeat(1500);
  await appStuur(lang);
  ok(await wacht(async () => (await web.evaluate(() => document.querySelector('#in .tekst') && document.querySelector('#in .tekst').textContent)) === lang), 'telefoon → browser: lange tekst in meer stukken');
  ok(await wacht(async () => /Aangekomen/.test(await app.textContent('#kb-uit'))), 'Tools: aangekomen bij de pagina');
  await web.click('#in .item >> text=Kopiëren');
  ok((await web.evaluate(() => navigator.clipboard.readText())) === lang, 'pagina: kopiëren naar het klembord');
  // Kwaadaardige tekst op de pagina
  await appStuur('<img src=x onerror="window._xss=1">');
  await wacht(async () => /<img/.test(await web.textContent('#in')));
  ok(await web.evaluate(() => !document.querySelector('#in img') && !window._xss), 'pagina: ontvangen tekst als tekst');
  // Gevoelig van de telefoon: op de pagina verborgen
  await appStuur('sleutel-123', true);
  ok(await wacht(async () => (await web.textContent('#in .item .tekst')) === '••••••••'), 'pagina: gevoelig verborgen');
  // Nog een apparaat met dezelfde sleutel (de link uit de QR-code geopend): Tools waarschuwt
  const p3 = await ctx.newPage(); p3.on('pageerror', e => errs.push('pagina 3: ' + e.message));
  await p3.goto(code);
  await p3.click('#link-mee'); // eerst gevraagd: alleen doorgaan als je de code zelf scande
  ok(await wacht(() => app.isVisible('#kb-tweede'), 6000), 'tweede apparaat: Tools waarschuwt');
  await p3.evaluate(() => { navigator.sendBeacon = () => true; }); // het afscheid bij sluiten niet naar buiten
  await p3.close();
  // Tools stopt: de pagina hoort het
  await app.click('#kb-stop');
  ok(await wacht(async () => (await web.isVisible('#klaar')) && /Tools heeft de sessie gestopt/.test(await web.textContent('#klaar-tekst'))), 'Tools stopt: de pagina stopt ook');

  // ---------- een andere ntfy-server ----------
  await web.click('#opnieuw');
  await web.click('#meer summary');
  await web.selectOption('#dienst-keuze', 'eigen');
  ok(await web.isVisible('#dienst-eigen'), 'andere server: adresveld zichtbaar');
  await web.fill('#dienst-eigen', 'https://192.168.1.5/'); await web.dispatchEvent('#dienst-eigen', 'change');
  ok(/geen geldig adres/.test(await web.textContent('#melding')), 'andere server: een IP-adres geweigerd');
  await web.fill('#dienst-eigen', 'https://Push.Voorbeeld.nl/'); await web.dispatchEvent('#dienst-eigen', 'change');
  ok(await wacht(async () => /scan de QR-code met Tools/.test(await web.textContent('#stand-n'))), 'andere server: pagina luistert daar');
  const codeE = await leesQr(web, '#qr-n canvas');
  ok(/#1n~[A-Za-z0-9_-]{43}~push\.voorbeeld\.nl$/.test(codeE), 'andere server: staat in de QR-code');
  ok((await web.textContent('#dienst-naam')) === 'push.voorbeeld.nl', 'andere server: genoemd op de pagina');
  ok(await web.evaluate(() => localStorage.getItem('rt-klembord-dienst')) === 'push.voorbeeld.nl', 'andere server: onthouden');
  const postsVoor = dienstPosts.length;
  await app.evaluate(c => kbKoppel(c), codeE);
  appOnderwerp = await app.evaluate(() => Android._kb.s.onderwerp);
  ok(await wacht(async () => /^Verbonden · via push\.voorbeeld\.nl/.test(await app.textContent('#kb-stand'))), 'andere server: Tools verbonden via die server');
  ok(await wacht(() => web.isVisible('#sessie')), 'andere server: pagina verbonden met Tools');
  await web.fill('#tekst', 'andere server'); await web.click('#stuur');
  ok(await wacht(() => app.evaluate(() => Android._kb.s && Android._kb.s.ontvangen.some(x => x.tekst === 'andere server'))), 'andere server: browser → telefoon');
  ok(dienstPosts.slice(postsVoor).length > 0 && dienstPosts.slice(postsVoor).every(d => d === 'push.voorbeeld.nl'), 'andere server: alles via die server');
  await app.click('#kb-stop');
  await wacht(() => web.isVisible('#klaar'));
  await web.click('#opnieuw'); await web.selectOption('#dienst-keuze', 'ntfy.sh');
  ok(await wacht(async () => /#1n~[A-Za-z0-9_-]{43}$/.test(await leesQr(web, '#qr-n canvas'))) && await web.evaluate(() => localStorage.getItem('rt-klembord-dienst')) === null, 'terug naar ntfy.sh');

  // ---------- rechtstreeks ----------
  if (await web.isVisible('#opnieuw')) await web.click('#opnieuw');
  if (!(await web.evaluate(() => document.querySelector('#meer').open))) await web.click('#meer summary');
  await web.click('#tab-d');
  ok(await web.isVisible('#stun') && await web.isChecked('#stun') && !(await web.isVisible('#dienst-keuze')), 'rechtstreeks: STUN standaard aan, geen keuze voor de dienst');
  const heeftD = await wacht(() => web.evaluate(() => !!document.querySelector('#qr-d canvas')), 8000);
  if (!heeftD) console.log('· rechtstreeks overgeslagen: ' + (await web.textContent('#stand-d')));
  else {
    const codeD = await leesQr(web, '#qr-d canvas');
    ok(/#1d~[A-Za-z0-9_-]{43}~/.test(codeD), 'QR-code rechtstreeks: sleutel en aanbod');
    verkeer.length = 0;
    await app.evaluate(c => kbKoppel(c), codeD);
    ok(await wacht(() => app.evaluate(() => !!document.querySelector('#kb-qr canvas')), 8000), 'Tools toont zijn antwoord als QR-code');
    ok(await app.isVisible('#kb-antwoord') && !(await app.isVisible('#kb-sessie')), 'Tools: eerst het antwoord, nog geen sessie');
    // De webcam van de pagina nagebootst: het beeld van de QR-code van Tools, gelezen met jsQR op de pagina
    const beeld = await app.evaluate(() => document.querySelector('#kb-qr canvas').toDataURL());
    const antwoord = await web.evaluate(async src => {
      const img = new Image(); img.src = src; await img.decode();
      const c = document.createElement('canvas'); c.width = img.width; c.height = img.height; const x = c.getContext('2d'); x.drawImage(img, 0, 0);
      return jsQR(x.getImageData(0, 0, c.width, c.height).data, c.width, c.height).data;
    }, beeld);
    ok(/^1a~/.test(antwoord), 'antwoord van Tools gelezen');
    ok(await web.evaluate(a => kbPagina.antwoord(a), antwoord), 'pagina neemt het antwoord aan');
    ok(await wacht(() => web.isVisible('#sessie'), 8000), 'rechtstreeks: pagina verbonden');
    ok(await wacht(async () => /^Verbonden · rechtstreeks/.test(await app.textContent('#kb-stand')), 8000), 'rechtstreeks: Tools verbonden');
    await web.fill('#tekst', 'direct!'); await web.click('#stuur');
    ok(await wacht(() => app.evaluate(() => Android._kb.s && Android._kb.s.ontvangen.some(x => x.tekst === 'direct!'))), 'rechtstreeks: browser → telefoon');
    await appStuur('terug!');
    ok(await wacht(async () => (await web.textContent('#in')).includes('terug!')), 'rechtstreeks: telefoon → browser');
    ok(verkeer.length === 0, 'rechtstreeks: niets langs ntfy.sh');
    ok(await web.evaluate(() => kbPagina.leesAntwoord('1a~abc~def~xx~h,1.2.3.4,1') === null && kbPagina.leesAntwoord('1a~abcd~defg~' + 'A'.repeat(43) + '~h,<b>,1') === null), 'pagina: een vreemd antwoord telt niet');
    await app.evaluate(() => { show('klembordset'); show('home'); }); // weg via de instellingen: één keer stoppen, het afscheid gaat nog mee
    ok(await wacht(async () => (await web.isVisible('#klaar')) && /Tools heeft de sessie gestopt/.test(await web.textContent('#klaar-tekst'))), 'rechtstreeks: Tools stopt, het afscheid komt nog aan');
    ok(await app.evaluate(() => Android._kb.s === null), 'rechtstreeks: sessie in Tools weg');
  }
  // Meedoen via een link (#1n~sleutel): de pagina neemt de sleutel over en haalt hem uit het adres
  const p2 = await ctx.newPage(); p2.on('pageerror', e => errs.push('pagina 2: ' + e.message));
  await p2.goto(PAGINA + '#1n~AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8~push.voorbeeld.nl');
  await p2.waitForTimeout(300);
  ok(await p2.isVisible('#link') && !(await p2.isVisible('#start')) && !(await p2.evaluate(() => !!document.querySelector('#qr-n canvas'))),
    'link met sleutel: eerst een vraag, nog geen QR-code of verbinding');
  ok(/push\.voorbeeld\.nl/.test(await p2.textContent('#link-dienst')) && !(await p2.evaluate(() => location.hash)), 'link met sleutel: server genoemd, sleutel uit het adres gehaald');
  ok(await p2.evaluate(() => document.activeElement && document.activeElement.id === 'link-nieuw'), 'link met sleutel: Nieuwe code maken is de standaard');
  await p2.click('#link-mee');
  await wacht(() => p2.evaluate(() => !!document.querySelector('#qr-n canvas')));
  ok(/#1n~AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8~push\.voorbeeld\.nl$/.test(await leesQr(p2, '#qr-n canvas')), 'link met sleutel: na Doorgaan overgenomen');
  const p4 = await ctx.newPage(); p4.on('pageerror', e => errs.push('pagina 4: ' + e.message));
  await p4.goto(PAGINA + '#1n~AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8');
  await p4.click('#link-nieuw');
  await wacht(() => p4.evaluate(() => !!document.querySelector('#qr-n canvas')));
  ok(!/AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8/.test(await leesQr(p4, '#qr-n canvas')), 'link met sleutel: Nieuwe code maken gebruikt een eigen sleutel');
  // In een frame van een andere site doet de pagina niets
  const p5 = await ctx.newPage(); p5.on('pageerror', e => errs.push('pagina 5: ' + e.message));
  await p5.setContent('<iframe id="f" src="' + PAGINA + '"></iframe>');
  await wacht(() => p5.frames().some(f => f.url().startsWith(PAGINA)));
  const fr = p5.frames().find(f => f.url().startsWith(PAGINA));
  if (fr) await fr.waitForLoadState('load').catch(() => {});
  const inFrame = fr ? await fr.evaluate(() => ({ qr: !!document.querySelector('#qr-n canvas'), tekst: document.body.textContent.trim().length, start: !!document.getElementById('start') })) : null;
  ok(!!inFrame && !inFrame.qr && inFrame.tekst === 0 && !inFrame.start, 'in een frame: geen code ' + JSON.stringify(inFrame));
  for (const p of [web, p2, p4]) await p.evaluate(() => { navigator.sendBeacon = () => true; }).catch(() => {});
  await ctx.close();
  await b.close();
  console.log('errors', JSON.stringify(errs));
  process.exit(errs.length ? 1 : 0);
})();
