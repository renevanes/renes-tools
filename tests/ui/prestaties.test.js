// Prestaties: wat vast te tellen is (taak Prestaties en stabiliteit, zie AGENTS.md "Prestaties: grenzen").
// Grootte van de interface, elementen en brugaanroepen bij het starten, en hoeveel rijen een lange lijst tekent.
// Tijden alleen met een zeer ruime grens: deze test draait naast veel andere tegelijk.
const { jsTokens } = require('../../tools/taal');
const { chromium } = require('playwright');
const fs = require('fs'), os = require('os'), path = require('path'), { execFileSync } = require('child_process');

// Grenzen (gemeten 19-11-2026, versie 1.229; zie het logboek "Prestaties en stabiliteit: logboek")
const GRENS = {
  // web/index.html zonder testbrug, in twee delen (10-12-2026: samen 4,48 MB, de oude grens van 4,5 MB was bijna op):
  codeBytes: 4500000,    // alles behalve het Engelse woordenboek (HTML, CSS, JS): 3,48 MB (24-12-2026: 3,97 MB; grens 4,0 → 4,5 MB, keuze van Rene)
  taalBytes: 1300000,    // het Engelse woordenboek (taal/en.json, als gegevens; alleen gelezen als de app Engels is): 1,0 MB
  domStart: 11000,       // elementen na het starten: 7.782 (10-12-2026: 9.330; 24-12-2026: 9.855, grens 10.000 → 11.000, keuze van Rene)
  brugStart: 100,        // brugaanroepen tot en met uiReady + 1,5 s: 51
  startMs: 5000,         // tot uiReady: ±300 ms op een ontwikkelmachine
  notesMs: 3000,         // Notities openen met 5000 notities: ±80 ms (was ±630 ms vóór de grens van 100 rijen; nu pagina's van 15)
};
const N = 5000;
const WACHT = parseFloat(process.env.UI_WACHT || '1') || 1;

(async () => {
  const errors = [];
  const ok = (v, m) => { console.log((v ? '✓ ' : '✗ ') + m); if (!v) errors.push(m); };

  // 1. Grootte van de echte interface (zonder de nagebootste brug)
  const tmp = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'prest-')), 'index.html');
  execFileSync('python3', [path.join(__dirname, '..', '..', 'tools', 'web-samenvoegen.py'), '--zonder-testbrug', tmp], { stdio: 'ignore' });
  const bytes = fs.statSync(tmp).size, html = fs.readFileSync(tmp, 'utf8');
  const tb = /<script type="application\/json" id="taal-en">[\s\S]*?<\/script>/.exec(html), taal = tb ? Buffer.byteLength(tb[0]) : 0;
  ok(taal > 0, 'het Engelse woordenboek staat in web/index.html');
  ok(bytes - taal <= GRENS.codeBytes, 'web/index.html zonder woordenboek ' + (bytes - taal) + ' bytes (grens ' + GRENS.codeBytes + ')');
  ok(taal <= GRENS.taalBytes, 'Engels woordenboek ' + taal + ' bytes (grens ' + GRENS.taalBytes + ')');

  // Het samenvoegen maakt regels die met // beginnen leeg: dat mag nooit midden in een tekst met backticks of een /* */-blok zijn
  const midden = [];
  for (const f of require('../../tools/webdelen').scripts(false)) {
    const bron = fs.readFileSync(path.join(__dirname, '..', '..', f), 'utf8');
    for (const tk of jsTokens(bron)) if (tk.q === '`' && /\n[ \t]*\/\//.test(bron.slice(tk.at, tk.end))) midden.push(path.basename(f) + ': tekst');
    for (const m of bron.matchAll(/^[ \t]*\/\*[\s\S]*?\*\//gm)) if (/\n[ \t]*\/\/[^\n]*\*\/$/.test(m[0])) midden.push(path.basename(f) + ': blok');
  }
  ok(!midden.length, 'geen // aan het begin van een regel binnen een tekst of blok ' + midden.join(', '));

  const browser = await chromium.launch();
  for (const colorScheme of ['light', 'dark']) {
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, colorScheme, isMobile: true, hasTouch: true });
    // Brugaanroepen tellen: de testbrug zet window.Android; hier komt er een teller omheen
    await ctx.addInitScript(() => {
      window.__brug = 0; window.__klaar = 0;
      let echt;
      Object.defineProperty(window, 'Android', { configurable: true, get(){ return echt; }, set(v){
        echt = new Proxy(v, { get(t, k){ const x = t[k];
          if (typeof x !== 'function' || typeof k !== 'string' || k.startsWith('_')) return x;
          return function(...a){ window.__brug++; if (k === 'uiReady' && !window.__klaar) window.__klaar = performance.now(); return x.apply(t, a); }; } });
      } });
    });
    const page = await ctx.newPage();
    page.on('pageerror', e => errors.push(colorScheme + ': ' + e.message));
    await page.goto('file://' + path.join(__dirname, 'ui/index.html'));
    await page.waitForFunction(() => window.__klaar > 0, null, { timeout: 30000 * WACHT });
    await page.waitForTimeout(1500);
    const st = await page.evaluate(() => ({ ms: Math.round(window.__klaar), dom: document.getElementsByTagName('*').length, brug: window.__brug }));
    ok(st.ms <= GRENS.startMs * WACHT, colorScheme + ': start tot uiReady ' + st.ms + ' ms (grens ' + GRENS.startMs + ')');
    ok(st.dom <= GRENS.domStart, colorScheme + ': ' + st.dom + ' elementen na het starten (grens ' + GRENS.domStart + ')');
    ok(st.brug <= GRENS.brugStart, colorScheme + ': ' + st.brug + ' brugaanroepen bij het starten (grens ' + GRENS.brugStart + ')');

    // 2. Lange lijsten: niet alles tegelijk tekenen
    await page.evaluate((N) => {
      const A = Android;
      const n0 = JSON.parse(A._notes), ns = [];
      for (let i = 0; i < N; i++) ns.push(Object.assign({}, n0[i % n0.length], { id: 'p' + i, title: 'Proef ' + i, updated: Date.now() - i * 6e4 }));
      A._notes = JSON.stringify(ns); A._nv = (A._nv || 1) + 1; notes = null;
      const h = A._historyRows, hs = []; for (let i = 0; i < N; i++) hs.push(Object.assign({}, h[i % h.length], { time: Date.now() - i * 6e4, title: 'T' + i })); A._historyRows = hs;
      A._ct.perm = true; const c = A._ct.list, cs = []; for (let i = 0; i < N; i++) cs.push(Object.assign({}, c[i % c.length], { id: 'c' + i, n: 'Contact ' + i })); A._ct.list = cs;
      const s = A._nwInit(), as = []; for (let i = 0; i < N; i++) as.push(Object.assign({}, s.artikelen[i % s.artikelen.length], { id: 'a' + i, titel: 'Artikel ' + i, datum: Date.now() - i * 6e4 })); s.artikelen = as;
      const dag = rgToday();
      A._cpNachten = Array.from({length: N}, (_, i) => ({ day: rgDayAdd(dag, -i), mask: 'Masker ' + i, seal: 18 }));
    }, N);
    const open = tool => page.evaluate(async t => { show('home'); const s = performance.now(); openTool(t); await new Promise(r => requestAnimationFrame(() => setTimeout(r, 0))); return Math.round(performance.now() - s); }, tool);

    const ms = await open('notes');
    await page.waitForTimeout(300);
    const rijen = () => page.evaluate(() => document.querySelectorAll('#notes-list .nrow').length);
    ok(await rijen() === 15, colorScheme + ': Notities met ' + N + ' notities tekent één pagina van 15 rijen (' + await rijen() + ')');
    ok(ms <= GRENS.notesMs * WACHT, colorScheme + ': Notities openen ' + ms + ' ms (grens ' + GRENS.notesMs + ')');
    ok(await page.isVisible('#notes-meer .ui-pager'), colorScheme + ': paginanummers onder de lijst');
    await page.click('#notes-meer [aria-label="Volgende pagina"]'); await page.waitForTimeout(100);
    ok(await rijen() === 15 && (await page.textContent('#notes-meer')).includes('16–30'), colorScheme + ': volgende pagina: rij 16–30');
    // Terug uit een notitie houdt de pagina; opnieuw openen vanaf het startscherm begint weer bij pagina 1
    await page.evaluate(() => openNote('p20')); await page.waitForTimeout(150);
    ok(await page.evaluate(() => current) === 'note', colorScheme + ': notitie 20 te openen');
    await page.evaluate(() => goBack()); await page.waitForTimeout(200);
    ok(await page.evaluate(() => current) === 'notes' && (await page.textContent('#notes-meer')).includes('16–30'), colorScheme + ': terug uit de notitie: nog op pagina 2');
    await open('notes'); await page.waitForTimeout(100);
    ok((await page.textContent('#notes-meer')).includes('1–15'), colorScheme + ': opnieuw openen: weer pagina 1');
    // Zoeken vindt ook wat (nog) niet getekend was
    await page.fill('#notes-search', 'Proef 4999'); await page.evaluate(() => renderNotes()); await page.waitForTimeout(100);
    ok(await rijen() === 1 && !(await page.isVisible('#notes-meer .ui-pager')), colorScheme + ': zoeken vindt notitie 4999, zonder paginanummers');
    await page.fill('#notes-search', ''); await page.evaluate(() => renderNotes());
    // Weinig notities: geen knop
    await page.evaluate(() => notesFilter('lists')); await page.waitForTimeout(50);
    ok(await rijen() <= 15, colorScheme + ': filter Lijsten begrensd (' + await rijen() + ')');
    await page.evaluate(() => notesFilter('all'));

    await open('contacts'); await page.waitForTimeout(400);
    const ct = await page.evaluate(() => document.querySelectorAll('#ct-list button').length);
    ok(ct > 0 && ct <= 600, colorScheme + ': Contacten met ' + N + ' contacten tekent hooguit 600 rijen (' + ct + ')');
    await open('history'); await page.waitForTimeout(400);
    const hi = await page.evaluate(() => document.querySelectorAll('#history-list .history-entry').length);
    ok(hi > 0 && hi <= 200, colorScheme + ': Meldingsgeschiedenis tekent hooguit 200 meldingen (' + hi + ')');
    await open('nieuws'); await page.waitForTimeout(600);
    const nwr = await page.evaluate(() => document.querySelectorAll('#nw-lijst .nw-rij').length);
    ok(nwr > 0 && nwr <= 25, colorScheme + ': Nieuws met ' + N + ' artikelen tekent hooguit 25 rijen (' + nwr + ')');
    // SMS-backup: duizenden gesprekken in pagina's
    await page.evaluate((N) => {
      const A = Android; A._sms.perm = true; A._smsDemo();
      const c = A._sms.convs, cs = [];
      for (let i = 0; i < N; i++) { cs.push(Object.assign({}, c[i % c.length], { thread: 9000 + i, name: 'Gesprek ' + i, last: Date.now() - i * 6e4 })); A._sms.msgs[9000 + i] = A._sms.msgs[c[i % c.length].thread]; }
      A._sms.convs = cs;
    }, N);
    await open('sms'); await page.waitForTimeout(300);
    const smsRijen = () => page.evaluate(() => document.querySelectorAll('#sms-list > button').length);
    ok(await smsRijen() === 15, colorScheme + ': SMS-backup met ' + N + ' gesprekken tekent één pagina (' + await smsRijen() + ')');
    await page.click('#sms-meer [aria-label="Volgende pagina"]'); await page.waitForTimeout(100);
    ok(await smsRijen() === 15 && (await page.textContent('#sms-meer')).includes('16–30'), colorScheme + ': SMS-backup: volgende pagina');
    await page.evaluate(() => onSmsChanged()); await page.waitForTimeout(100);
    ok((await page.textContent('#sms-meer')).includes('16–30'), colorScheme + ': SMS-backup: opnieuw laden in het scherm houdt de pagina');
    await page.evaluate(() => { show('smschat'); goBack(); }); await page.waitForTimeout(150);
    ok((await page.textContent('#sms-meer')).includes('16–30'), colorScheme + ': SMS-backup: terug uit een gesprek houdt de pagina');
    await page.fill('#sms-search', 'zz'); await page.evaluate(() => smsSearchDo('zz')); await page.waitForTimeout(400);
    ok(!(await page.isVisible('#sms-meer .ui-pager')), colorScheme + ': SMS-backup: tijdens zoeken niet de pagina\'s van de gesprekken');
    await page.fill('#sms-search', ''); await page.evaluate(() => smsSearchDo(''));
    await open('sms'); await page.waitForTimeout(200);
    ok((await page.textContent('#sms-meer')).includes('1–15'), colorScheme + ': SMS-backup: opnieuw openen begint weer bij pagina 1');
    await open('cpap');
    await page.selectOption('#cp-periode', 'all');
    const cpap = await page.evaluate(() => ({nachten: document.querySelectorAll('#cp-nachten button').length,
      maskers: document.querySelectorAll('#cp-maskers article').length}));
    ok(cpap.nachten === 30 && cpap.maskers === 12, colorScheme + ': CPAP tekent eerst 30 nachten en 12 maskers');
    // E-reader: een grote boekenkast in pagina's
    await page.evaluate((N) => {
      const A = Android, b0 = (A._erBooks && A._erBooks[0]) || { id: 'b', title: 'Boek', author: 'Auteur', chapters: ['1'], lengths: [1] };
      A._erBooks = Array.from({ length: N }, (_, i) => Object.assign({}, b0, { id: 'boek' + i, title: 'Boek ' + i, author: 'Auteur ' + (i % 50), last: Date.now() - i * 6e4, cover: false }));
    }, N);
    await page.evaluate(() => { const e = document.getElementById('er-search'); if (e) e.value = ''; store.set('erFilter', 'all'); });
    const erMs = await open('ereader'); await page.waitForTimeout(200);
    const erRijen = () => page.evaluate(() => document.querySelectorAll('#er-list .er-book-open').length);
    ok(await erRijen() === 15, colorScheme + ': E-reader met ' + N + ' boeken tekent één pagina (' + await erRijen() + ', ' + erMs + ' ms)');
    await page.click('#er-meer [aria-label="Volgende pagina"]'); await page.waitForTimeout(100);
    ok(await erRijen() === 15 && (await page.textContent('#er-meer')).includes('16–30'), colorScheme + ': E-reader: volgende pagina');
    await page.evaluate(() => { show('erbook'); goBack(); }); await page.waitForTimeout(150);
    ok((await page.textContent('#er-meer')).includes('16–30'), colorScheme + ': E-reader: terug uit een boek houdt de pagina');
    await page.fill('#er-search', 'Boek 4999'); await page.waitForTimeout(150);
    ok(await erRijen() === 1 && !(await page.isVisible('#er-meer .ui-pager')), colorScheme + ': E-reader: zoeken vindt boek 4999, zonder paginanummers');
    await page.fill('#er-search', '');
    await open('ereader'); await page.waitForTimeout(150);
    ok((await page.textContent('#er-meer')).includes('1–15'), colorScheme + ': E-reader: opnieuw openen begint weer bij pagina 1');
    await ctx.close();
  }
  await browser.close();
  console.log('errors', JSON.stringify(errors));
  process.exit(errors.length ? 1 : 0);
})();
