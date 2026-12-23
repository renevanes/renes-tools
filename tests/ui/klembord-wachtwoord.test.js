// Naar de browser sturen uit de wachtwoordmanager (wens van Rene, #94): de manager zet een veld klaar in het geheugen van
// Java (GevoeligDoorgeven) en opent Klembord delen. Hier: de kaart toont alleen soort en titel (nooit de tekst), versturen
// kan pas met een verbonden pagina en na een vraag met de controlecode, het gaat als gevoelige tekst, en weg van het scherm
// = het klaargezette veld is weg.
const { chromium } = require('playwright');
const path = require('path');

(async () => {
  const b = await chromium.launch();
  const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    await pg.goto('file://' + path.join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(300);
    const zet = (soort, tekst, titel) => pg.evaluate(([s, x, ti]) => { Android._kbInit().klaar = { soort: s, titel: ti, tekst: x, tot: Date.now() + 300000 }; }, [soort, tekst, titel]);

    // Vanuit de manager: openTool('klembord-ww'), nog geen sessie
    await zet('wachtwoord', 'Geheim-123!', '<b>Mijn bank</b>');
    await pg.evaluate(() => openTool('klembord-ww')); await pg.waitForTimeout(150);
    ok(await pg.evaluate(() => current === 'klembord'), 'opent Klembord delen');
    ok(await pg.isVisible('#kb-klaar') && await pg.isVisible('#kb-start'), 'kaart staat er, met het koppelen eronder');
    const wat = await pg.textContent('#kb-klaar-wat');
    ok(/Wachtwoord/.test(wat) && wat.includes('<b>Mijn bank</b>') && !(await pg.$('#kb-klaar-wat b')), 'soort en titel, titel als tekst (geen HTML)');
    ok(await pg.evaluate(() => document.querySelector('#kb-klaar-wat span').getAttribute('translate') === 'no'), 'titel niet vertaald');
    ok(!(await pg.evaluate(() => document.getElementById('s-klembord').textContent.includes('Geheim-123!'))), 'het wachtwoord zelf staat nergens op het scherm');
    ok(!(await pg.isVisible('#kb-klaar-stuur')) && /Koppel eerst/.test(await pg.textContent('#kb-klaar-hint')), 'zonder sessie: nog niet versturen');
    ok(/Staat nog 5 min klaar/.test(await pg.textContent('#kb-klaar-hint')), 'de tijd die het nog klaarstaat');
    ok(await pg.evaluate(() => document.querySelectorAll('#s-klembord .big:not(.tonal):not(.ghost)').length <= 1), 'hooguit één hoofdknop');

    // Koppelen (via internet, de pagina nagebootst), nog niet verbonden
    const sleutel = 'AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8';
    await pg.evaluate(s => kbKoppel('https://renevanes.github.io/renes-tools/klembord/#1n~' + s), sleutel); await pg.waitForTimeout(80);
    ok(await pg.isVisible('#kb-sessie') && await pg.isVisible('#kb-klaar'), 'sessie: kaart blijft staan');
    ok(!(await pg.isVisible('#kb-klaar-stuur')) && /Wacht tot de pagina verbonden/.test(await pg.textContent('#kb-klaar-hint')), 'niet verbonden: nog niet versturen');
    ok(await pg.evaluate(() => JSON.parse(Android.klembordKlaarStuur()).fout === 'niet-verbonden' && !!Android._kb.klaar), 'Java weigert zonder verbinding en houdt het veld');
    // De pagina zegt hallo: verbonden
    await pg.evaluate(async s => {
      const ub = x => Uint8Array.from(atob(x.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((x.length + 3) % 4)), c => c.charCodeAt(0));
      const bb = a => { let x = ''; a.forEach(c => { x += String.fromCharCode(c); }); return btoa(x).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); };
      const key = await crypto.subtle.importKey('raw', ub(s), 'AES-GCM', false, ['encrypt', 'decrypt']);
      window._kbKey = key; window._kbUb = ub;
      const env = { v: 1, van: 'web', soort: 'hallo', id: 'h1', antwoord: true, pid: 'p1', t: Date.now() };
      const iv = crypto.getRandomValues(new Uint8Array(12));
      const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData: new TextEncoder().encode('rt-klembord-1') }, key, new TextEncoder().encode(JSON.stringify(env))));
      const all = new Uint8Array(12 + ct.length); all.set(iv); all.set(ct, 12);
      await Android._kbIn('rk1.h1.0.1.' + bb(all));
    }, sleutel);
    await pg.waitForTimeout(80);
    ok(await pg.isVisible('#kb-klaar-stuur'), 'verbonden: Versturen');

    // Annuleren in de vraag: er gaat niets
    const posts0 = await pg.evaluate(() => Android._kb.posts.length);
    await pg.click('#kb-klaar-stuur'); await pg.waitForTimeout(60);
    ok(/Controlecode|controlecode/.test(await pg.textContent('#modal-text')) && /2823/.test(await pg.textContent('#modal-text')), 'de vraag noemt de controlecode');
    await pg.click('#modal-cancel'); await pg.waitForTimeout(60);
    ok(await pg.evaluate(p => Android._kb.posts.length === p && !!Android._kb.klaar, posts0), 'annuleren: niets verstuurd, veld blijft klaar');
    // Versturen
    await pg.click('#kb-klaar-stuur'); await pg.waitForTimeout(60);
    await pg.click('#modal-ok'); await pg.waitForTimeout(150);
    ok(/Verstuurd naar de browser/.test(await pg.textContent('#toast')), 'melding: verstuurd');
    ok(!(await pg.isVisible('#kb-klaar')) && !(await pg.evaluate(() => Android._kb.klaar)), 'daarna staat er niets meer klaar');
    const verstuurd = await pg.evaluate(() => Android._kb.s.verstuurd[0]);
    ok(verstuurd && verstuurd.gevoelig === true && verstuurd.lengte === 'Geheim-123!'.length, 'als gevoelige tekst verstuurd');
    // Wat er echt over de lijn ging, ontsleuteld zoals de pagina
    const plat = await pg.evaluate(async () => {
      const st = Android._kb.posts[Android._kb.posts.length - 1].split('.');
      const bytes = window._kbUb(st[4]);
      const p = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: bytes.slice(0, 12), additionalData: new TextEncoder().encode('rt-klembord-1') }, window._kbKey, bytes.slice(12));
      return JSON.parse(new TextDecoder().decode(p));
    });
    ok(plat.soort === 'tekst' && plat.tekst === 'Geheim-123!' && plat.gevoelig === true, 'de pagina krijgt het wachtwoord als gevoelig');
    ok(/Gevoelige tekst/.test(await pg.textContent('#kb-uit')) && !(await pg.textContent('#kb-uit')).includes('Geheim'), 'Verstuurd toont alleen soort en lengte');

    // Niet versturen
    await zet('code', '123456', 'Mail');
    await pg.evaluate(() => kbRender());
    ok(/2FA-code/.test(await pg.textContent('#kb-klaar-wat')), '2FA-code klaar');
    await pg.click('#kb-klaar button.mini'); await pg.waitForTimeout(60);
    ok(!(await pg.isVisible('#kb-klaar')) && await pg.evaluate(() => !Android._kb.klaar && Android._kb.calls.some(c => c[0] === 'klaarWis')), 'Niet versturen: weg');

    // Verlopen: een melding, niets verstuurd
    await pg.evaluate(() => { Android._kbInit().klaar = { soort: 'gebruiker', titel: 'x', tekst: 'rene', tot: Date.now() - 1 }; });
    await pg.evaluate(() => openTool('klembord-ww')); await pg.waitForTimeout(100);
    ok(/niets meer klaar/.test(await pg.textContent('#toast')) && !(await pg.isVisible('#kb-klaar')), 'verlopen: melding');

    // Weg van het scherm = het veld is weg (en de sessie stopt zoals altijd)
    await zet('gebruiker', 'rene', 'x');
    await pg.evaluate(() => kbRender());
    ok(await pg.isVisible('#kb-klaar'), 'weer klaar');
    await pg.evaluate(() => goBack()); await pg.waitForTimeout(100);
    ok(await pg.evaluate(() => current !== 'klembord' && !Android._kb.klaar), 'scherm verlaten: veld weg');
    await pg.close();
  }
  await b.close();
  console.log('errors', JSON.stringify(errs));
  process.exit(errs.length ? 1 : 0);
})();
