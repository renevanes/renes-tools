// Vangnet: kwaadaardige tekst van buiten in de interface (AGENTS.md, "Beveiliging", vangnet a).
// Gedeeld door kwaadaardig-*.test.js. Het init-script kwaadInit zet de vlag window.__testKwaadaardig en omwikkelt de
// testbrug (app én skin): van elke tekst die Android.… teruggeeft en van de argumenten van de terugroepfuncties
// (window.on…(…), toast, nativeSheet, …) maakt het een kwaadaardige versie: HTML en script voor en achter gewone tekst,
// en een https-adres wordt om en om een javascript:-adres of een adres dat uit een attribuut breekt. De testbrug zelf en
// zijn gegevens veranderen niet: alleen tests met dit init-script zien het.
// De test faalt als er iets uitgevoerd wordt (window.__xss of een alert), als er een .xss-merk-element in de pagina staat,
// als een attribuut een javascript:-adres heeft, of als tekst van buiten als code in een on…-handler staat.
// Ook gevuld (anders leeg in de testbrug): Toiletten, WhatsApp-chats, Facturen-leveranciers, een e-boek en de documentlezer.
// Bekende grenzen: gegevens uit store/localStorage (bijv. na terugzetten), de URL-hash en het klembord worden niet
// kwaadaardig gemaakt; shadow DOM en iframes worden niet doorzocht (de app gebruikt ze niet). De app gebruikt geen
// alert/confirm/prompt: komt dat er ooit, dan faalt de test bij een aangetikte rij (zo bedoeld).

/** Draait in de pagina vóór alle scripts (addInitScript). */
function kwaadInit() {
  window.__testKwaadaardig = true;
  window.__xssHits = [];
  window.__xss = w => { window.__xssHits.push(String(w) + ' @ ' + (window.__xssScherm || '?')); };
  // Eerst wat uit een on…-handler breekt (tussen enkele of dubbele aanhalingstekens of in een template), dan HTML en een
  // javascript:-adres. VOOR staat ook vooraan: dan valt het niet weg als de app de tekst afkapt.
  const VOOR = '<i class="xss-merk">v</i>';
  const PL = ' \');__xss(\'q1\');//");__xss("q2");//`);__xss(\'q3\');// <i class="xss-merk">x</i><img src=x onerror="__xss(\'img\')"><svg onload="__xss(\'svg\')"></svg><a href="javascript:__xss(\'a\')">a</a>"\'><svg onload="__xss(\'svg2\')"></svg>';
  // Adressen om en om: een javascript:-adres, en een https-adres dat uit een attribuut breekt (dat laat een ^https:-controle door)
  const URL_PL = ['javascript:__xss(\'url\')//', 'https://x.example/"\'><i class="xss-merk">u</i><img src=x onerror="__xss(\'url2\')">?'];
  let urlNr = 0;
  // Teksten die de app zelf meegeeft (woordenboek, instellingen, versie): geen tekst van buiten
  const VERTROUWD = /^(taal|regio|regioCfg|version|themeColors|cfg|lastManifest|webStorePending|soloTool|soloList|lockState|toolSlotState|permissions|settingsInfo|_.*)$/;
  // Velden die een sleutel of vaste waarde zijn (id's, soorten): blijven zoals ze zijn, anders werkt de pagina niet meer
  const VAST = /^(id|ids|key|mime|lang|tool|soort|kind|state|phase|mode|bron|request|revision|session|generation|volg|view|token|ts|ver|format|version)$|Id$|_id$/;
  const kwaad = (v, k) => {
    if (typeof v === 'string') {
      if (!v || (k && VAST.test(k))) return v;
      if (/^https?:\/\//i.test(v)) { const u = URL_PL[urlNr++ % 2]; return u.startsWith('javascript:') ? u + v : u; }
      if (v.startsWith('data:') || /^#[0-9a-f]{3,8}$/i.test(v)) return v;
      if (/^[a-z0-9_.:\-\/+%=?&,]*$/.test(v)) return v; // vaste woorden (ok, playing, pdf), datums, tijden, getallen
      if (/^[\[{]/.test(v)) { try { return JSON.stringify(kwaad(JSON.parse(v), k)); } catch (e) { } }
      return VOOR + v + PL;
    }
    if (Array.isArray(v)) return v.map(x => kwaad(x, k));
    if (v && typeof v === 'object') { const o = {}; for (const x of Object.keys(v)) o[x] = kwaad(v[x], x); return o; }
    return v;
  };
  window.__kwaad = kwaad;
  const brug = obj => {
    if (!obj || obj.__kwaad) return obj;
    for (const naam of Object.keys(obj)) {
      const f = obj[naam];
      if (typeof f !== 'function' || VERTROUWD.test(naam)) continue;
      // Eerst de terugroepfuncties omwikkelen: de pagina zet window.onX vaak vlak voor de aanroep
      obj[naam] = function () { roep(); const r = f.apply(this, arguments); return typeof r === 'string' ? kwaad(r) : r; };
    }
    Object.defineProperty(obj, '__kwaad', { value: true });
    return obj;
  };
  // window.Android wordt door de testbrug gezet (if (!window.Android) window.Android = …): dan meteen omwikkelen
  let echt;
  Object.defineProperty(window, 'Android', { configurable: true, get: () => echt, set: v => { echt = brug(v); } });
  // Terugroepfuncties die Java aanroept (window.onPdf(…), toast(…); in de skin ook widgetPicker, nativeSheet, askFolderName):
  // de argumenten ook kwaadaardig. Bij elke brugaanroep en regelmatig opnieuw, want de pagina zet er later meer.
  const ROEP_VERTROUWD = /^(onLock|onUnlocked|onLockFail|onLockResult|onToolSlot|onSettingsChanged|onUpdateStatus|onAppIdentity)$/;
  const roep = () => {
    for (const naam of Object.getOwnPropertyNames(window)) {
      if (!/^(on[A-Z]|widgetPicker$|toast$|nativeSheet$|askFolderName$)/.test(naam) || ROEP_VERTROUWD.test(naam)) continue;
      let f; try { f = window[naam]; } catch (e) { continue; }
      if (typeof f !== 'function' || f.__kwaad) continue;
      const w = function () { return f.apply(this, [...arguments].map(x => kwaad(x))); };
      w.__kwaad = true;
      try { window[naam] = w; } catch (e) { }
    }
  };
  window.__kwaadRoep = roep;
  document.addEventListener('DOMContentLoaded', roep);
  setInterval(roep, 50);
}

/** Controle na een scherm: geeft een lijst met wat er mis is (leeg = in orde). */
async function kwaadControle(pg, scherm) {
  await pg.waitForTimeout(60); // onerror van een plaatje komt iets later
  return pg.evaluate(scherm => {
    const mis = [];
    for (const h of window.__xssHits.splice(0)) mis.push('uitgevoerd: ' + h);
    const merk = document.querySelectorAll('.xss-merk');
    if (merk.length) {
      const el = merk[0], p = el.closest('[id]');
      mis.push('HTML van buiten als element (' + merk.length + '×) in #' + (p ? p.id : '?') + ': ' + (el.parentElement ? el.parentElement.outerHTML.slice(0, 160) : ''));
      merk.forEach(m => m.remove());
    }
    // Tekst van buiten in een on…-handler (onclick="f('…')" met esc() in plaats van jsq()): na het weghalen van alle
    // tekenreeksen staat de aanroep er dan nog als code in. Zonder te tikken te zien.
    const STR = /'(?:[^'\\\n]|\\.)*'|"(?:[^"\\\n]|\\.)*"|`(?:[^`\\]|\\.)*`/g;
    for (const el of document.querySelectorAll('*')) {
      for (const at of [...el.attributes]) {
        if (!/^on/i.test(at.name) || !at.value.includes('__xss')) continue;
        if (/__xss\s*\(/.test(at.value.replace(STR, '""'))) {
          const p = el.closest('[id]');
          mis.push('tekst van buiten als code in ' + at.name + ' in #' + (p ? p.id : '?') + ': ' + at.value.slice(0, 120));
          el.removeAttribute(at.name);
        }
      }
    }
    // Elk attribuut met een javascript:-adres (href, src, action, xlink:href, srcdoc, …)
    for (const el of document.querySelectorAll('*')) {
      for (const at of [...el.attributes]) {
        if (/^on/i.test(at.name)) continue;
        if (/^javascript:/i.test(at.value.replace(/[\u0000- ]/g, '')) || (at.name === 'srcdoc' && at.value.includes('__xss'))) {
          const p = el.closest('[id]');
          mis.push(at.name + '="javascript:…" in #' + (p ? p.id : '?') + ' (' + el.tagName.toLowerCase() + ')');
          el.removeAttribute(at.name);
        }
      }
    }
    return mis.map(m => scherm + ': ' + m);
  }, scherm);
}

// Rijen en knoppen die verder gaan (een item, een detailscherm): de eerste paar per scherm aantikken
const RIJEN = '.strow, .row, .item, li[onclick], li button, [data-id], .card[onclick], .tile, .list > button, .list > div[onclick]';

/** Zelftest: zou de controle het zien als de pagina tekst van buiten als HTML neerzet? */
async function kwaadZelftest(pg) {
  // Fout: als HTML neergezet (uitgevoerd, element, javascript:-adres)
  await pg.evaluate(() => { const d = document.createElement('div'); d.id = 'kwaad-zelftest'; d.innerHTML = __kwaad('Naam van buiten'); document.body.append(d); });
  // onerror van een plaatje komt onder belasting soms pas na de 60 ms van kwaadControle: wachten tot het uitgevoerd is
  await pg.waitForFunction(() => window.__xssHits.length > 0, null, { timeout: 5000 }).catch(() => {});
  const mis = await kwaadControle(pg, 'zelftest');
  // Fout: esc() in een onclick (de browser maakt van &#39; weer een '); goed: jsq()
  await pg.evaluate(() => { const d = document.createElement('div'); d.id = 'kwaad-zelftest'; const x = __kwaad('Naam van buiten');
    // zoals esc() en jsq() in 02-kern.js (de skin heeft geen jsq)
    const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])), jsq = s => esc(JSON.stringify(String(s)));
    d.innerHTML = '<button class="fout" onclick="void(\'' + esc(x) + '\')">a</button><button onclick="void(' + jsq(x) + ')">b</button><b>' + esc(x) + '</b>'; document.body.append(d); });
  const handler = await kwaadControle(pg, 'zelftest');
  mis.push(...handler.map(m => 'handler: ' + m));
  // Ook esc() tussen dubbele aanhalingstekens in een onclick
  await pg.evaluate(() => { const d = document.getElementById('kwaad-zelftest'); const x = __kwaad('Naam van buiten');
    const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    d.innerHTML = '<button onclick="void(&quot;' + esc(x).replace(/&quot;/g, '&quot;') + '&quot;)">c</button>'; });
  mis.push(...(await kwaadControle(pg, 'zelftest')).map(m => 'handler2: ' + m));
  // De omwikkeling zelf: brugantwoorden, een terugroepfunctie die de pagina net zet, en adressen
  const omw = await pg.evaluate(() => {
    const pl = s => typeof s === 'string' && s.includes('xss-merk');
    // Een lijst zonder bijwerkingen: de notities (app) of de apps van de telefoon (skin)
    const f = typeof Android.notesLoad === 'function' ? 'notesLoad' : 'apps';
    const lijst = pl(Android[f]());
    // Net gezet, en meteen na een brugaanroep aangeroepen (zonder op de ronde van 50 ms te wachten)
    let terug = '';
    window.onKwaadZelftest = x => { terug = x; };
    Android[f]();
    window.onKwaadZelftest('Naam van buiten');
    const u1 = __kwaad('https://a.example/x'), u2 = __kwaad('https://a.example/y');
    return { lijst, terug: pl(terug), url: [u1, u2].some(u => u.startsWith('javascript:')) && [u1, u2].some(u => u.startsWith('https://x.example/"')) };
  });
  if (omw.lijst) mis.push('omwikkeling: brugantwoord kwaadaardig');
  if (omw.terug) mis.push('omwikkeling: terugroepfunctie meteen kwaadaardig');
  if (omw.url) mis.push('omwikkeling: adressen om en om');
  await pg.evaluate(() => { const d = document.getElementById('kwaad-zelftest'); if (d) d.remove(); });
  return mis;
}

/**
 * Alle schermen van de app (tests/ui/ui/index.html) in één taal, met kwaadaardige tekst; per scherm ook de eerste
 * paar rijen aangetikt. Geeft { ids, mis, gezien, alerts, info (paginafouten), zelftest, rijen, schermenMetRijen, bezocht }.
 * deel 'k/n': alleen het k-de aaneengesloten blok van n (in de volgorde van de pagina), zodat de schermen over n
 * testbestanden verdeeld zijn die tegelijk draaien; samen zijn dat precies alle schermen. Aaneengesloten, niet om en om:
 * een detailscherm volgt in de pagina op zijn lijst, en de tik op een rij daar zet het item klaar dat het detailscherm toont.
 */
function kwaadBlok(ids, deel) {
  const [dk, dn] = deel.split('/').map(Number), per = Math.ceil(ids.length / dn);
  return ids.slice((dk - 1) * per, dk * per);
}

async function kwaadSchermen(b, taal, deel = '1/1') {
  const path = require('path');
  const ctx = await b.newContext({ viewport: { width: 390, height: 844 }, timezoneId: 'Europe/Amsterdam' });
  // Kluis, Bankzaken en Stamgegevens zonder slotscherm, zodat hun schermen met gegevens te zien zijn
  await ctx.addInitScript(() => { window.__testEigenUit = ['bank', 'kluis', 'masterdata']; });
  await ctx.addInitScript(kwaadInit);
  const pg = await ctx.newPage();
  const r = { ids: [], mis: [], gezien: 0, alerts: [], info: [], zelftest: [], rijen: 0, schermenMetRijen: 0 };
  pg.on('dialog', d => { r.alerts.push(d.type() + ': ' + d.message().slice(0, 80)); d.dismiss().catch(() => {}); });
  pg.on('pageerror', e => r.info.push(e.message.slice(0, 120) + ' @ ' + pg.__scherm));
  await pg.goto('file://' + path.join(__dirname, 'ui', 'index.html')); await pg.waitForTimeout(400);
  if (taal === 'en') { await pg.evaluate(() => rgSave({ lang: 'en' })); await pg.reload(); await pg.waitForTimeout(400); }
  r.lang = await pg.evaluate(() => document.documentElement.lang);
  r.brug = await pg.evaluate(() => window.__testKwaadaardig === true && Android.__kwaad === true);
  // Bronnen die anders leeg blijven: sms, oproepen, contacten, en de tools achter het slot met gegevens
  await pg.evaluate(() => {
    const A = Android;
    try { A._sms.perm = true; A._sms.contacts = true; A._smsDemo(); } catch (e) { }
    try { A._calls.perm = true; A._calls.contacts = true; } catch (e) { }
    try { A._ct.perm = true; A._ct.write = true; } catch (e) { }
    try { A._kl.open = true; } catch (e) { }
    try { A._bank.data = A._bankVoorbeeld(); A._bank.open = true; } catch (e) { }
    try { A._cm.open = true; A._cm.records = [{ id: 'r1', type: 'persoon', label: 'Zoë Jansen', revision: 1, fields: { naam: 'Jansen', voornamen: 'Zoë' } }]; } catch (e) { }
    // Toiletten: opgehaalde plekken (namen en openingstijden uit een bron van buiten) en een plek om te zoeken
    try { A._wc.ingesteld = true; A._wc.cache = JSON.parse(JSON.stringify(A._wc.data)); wcPunt = { lat: 51.9231, lon: 4.487, bron: 'kaart' }; } catch (e) { }
    // Leesbare WhatsApp-chats (namen en berichten van anderen)
    try { A._wr.hasKey = true; A._wr.contacts = true; A._mkDemo(); } catch (e) { }
    // Facturen: een leverancier met een website en een uit de mail (naam, adres en herkenning van buiten)
    try {
      A._fa.lev.push({ id: 'kw1', sjabloon: 'kpn-zakelijk', naam: 'Leverancier Website', soort: 'website', startUrl: 'https://leverancier.example', schema: 'uit' },
        { id: 'kw2', sjabloon: 'uitmail', naam: 'Leverancier Mail', soort: 'uitmail', nieuw: true, bronnen: ['gmail'], schema: 'uit', herken: { domeinen: ['leverancier.example'], afzenders: ['factuur@leverancier.example'] } });
    } catch (e) { }
    // E-reader: een boek (titel, schrijver, hoofdstukken en tekst uit het bestand)
    try {
      A._erBooks.push({ id: 'kwboek', title: 'Boek van buiten', author: 'Schrijver van buiten', language: 'nl', chapters: ['Hoofdstuk één', 'Hoofdstuk twee'], toc: [{ label: 'Inhoud één', chapter: 0, depth: 0 }], format: 'EPUB', chapter: 0, offset: 0, last: Date.now() });
      A._erTexts.kwboek = ['Tekst van het eerste hoofdstuk.', 'Tekst van het tweede hoofdstuk.'];
    } catch (e) { }
  });
  // Documentlezer: in het Nederlands een mail (afzender, onderwerp, tekst) met het verslag als bijlage (aantikken opent het:
  // links en beelden), in het Engels een document met opmaak (kleuren, groottes en achtergronden uit het bestand)
  await pg.evaluate(t => { try { const A = Android; if (t === 'en') A._dlOpen('Nieuwsbrief.docx', false); else { A._dlOpen('Verslag.docx', false); A._dlOpen('Brief.eml', true); } } catch (e) { } }, taal);
  r.zelftest = await kwaadZelftest(pg);
  r.ids = await pg.evaluate(() => [...document.querySelectorAll('section.screen')].map(s => s.id.slice(2)));
  const kandidaten = id => pg.evaluate(([id, sel]) => {
    const s = document.getElementById('s-' + id);
    window.__kandidaten = s ? [...s.querySelectorAll(sel)].filter(e => !e.closest('.hdr') && e.getClientRects().length && !e.matches('.tg,.danger,[disabled]')) : [];
    return window.__kandidaten.length;
  }, [id, RIJEN]);
  const naar = id => { pg.__scherm = id; return pg.evaluate(id => { window.__xssScherm = id; try { show(id); } catch (e) { } }, id); };
  r.mis.push(...await kwaadControle(pg, taal + '/start'));
  const lijst = kwaadBlok(r.ids, deel);
  r.bezocht = lijst.length;
  for (const id of lijst) {
    await naar(id); await pg.waitForTimeout(90);
    r.mis.push(...await kwaadControle(pg, taal + '/' + id));
    const n = Math.min(await kandidaten(id), 3);
    if (n) { r.schermenMetRijen++; r.rijen += n; }
    for (let i = 0; i < n; i++) {
      await pg.evaluate(([id, i]) => { window.__xssScherm = id + ' > rij ' + i; const e = window.__kandidaten[i]; try { if (e && e.isConnected) e.click(); } catch (x) { } }, [id, i]);
      await pg.waitForTimeout(120);
      r.mis.push(...await kwaadControle(pg, taal + '/' + id + ' > rij ' + i));
      await pg.keyboard.press('Escape').catch(() => {});
      await naar(id); await pg.waitForTimeout(60);
      if (i + 1 < n) await kandidaten(id);
    }
  }
  // Wat pas na het laatste scherm komt (een plaatje, een timer van de laatste tik)
  await pg.waitForTimeout(200);
  r.mis.push(...await kwaadControle(pg, taal + '/na afloop'));
  r.gezien = await pg.evaluate(() => document.body.textContent.split('class="xss-merk"').length - 1);
  await ctx.close();
  return r;
}

/** De test zelf (kwaadaardig-nl/-en en hun tweede helft): alle schermen in één taal, of een deel ervan ('k/n'). */
async function kwaadTest(taal, deel) {
  const { chromium } = require('playwright');
  const TAAL = taal;
  const b = await chromium.launch();
  const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const r = await kwaadSchermen(b, TAAL, deel);
  ok(r.brug, TAAL + ': testbrug met kwaadaardige tekst (window.__testKwaadaardig)');
  ok(r.lang === TAAL, TAAL + ': de app staat in de goede taal (' + r.lang + ')');
  const zt = r.zelftest.filter(m => /^zelftest: /.test(m)), zh = r.zelftest.filter(m => /^handler: /.test(m));
  ok(zt.some(m => /uitgevoerd/.test(m)) && zt.some(m => /als element/.test(m)) && zt.some(m => /javascript/.test(m)),
    'zelftest: tekst als HTML neergezet wordt gezien (uitgevoerd, element, javascript:-adres): ' + zt.length);
  ok(r.zelftest.some(m => /^handler2: .*als code in onclick/.test(m)), 'zelftest: esc() tussen dubbele aanhalingstekens in een onclick wordt ook gezien');
  ok(['brugantwoord', 'terugroepfunctie meteen', 'adressen om en om'].every(w => r.zelftest.includes('omwikkeling: ' + w + (w === 'brugantwoord' ? ' kwaadaardig' : w === 'terugroepfunctie meteen' ? ' kwaadaardig' : ''))),
    'zelftest: brugantwoorden, een net gezette terugroepfunctie en adressen worden kwaadaardig');
  ok(zh.length === 1 && /als code in onclick/.test(zh[0]), 'zelftest: esc() in een onclick wordt gezien, jsq() en esc() in tekst niet' + (zh.length === 1 ? '' : ': ' + zh.join(' | ')));
  ok(r.ids.length > 150, TAAL + ': ' + r.ids.length + ' schermen');
  const dn = Number(deel.split('/')[1]);
  ok(r.bezocht === kwaadBlok(r.ids, deel).length && r.bezocht > 150 / dn, TAAL + ' deel ' + deel + ': ' + r.bezocht + ' schermen nagelopen');
  ok(r.gezien > 400 / dn, TAAL + ': de kwaadaardige tekst staat als gewone tekst op de schermen (' + r.gezien + '×)');
  const mis = [...new Set(r.mis)];
  ok(!mis.length, TAAL + ': niets uitgevoerd of als HTML neergezet' + (mis.length ? ':\n  ' + mis.slice(0, 40).join('\n  ') : ''));
  ok(!r.alerts.length, TAAL + ': geen alert of ander venster van de pagina' + (r.alerts.length ? ': ' + r.alerts.slice(0, 5).join(' | ') : ''));
  console.log('dekking: ' + r.bezocht + ' van ' + r.ids.length + ' schermen (deel ' + deel + '), ' + r.rijen + ' rijen aangetikt op ' + r.schermenMetRijen + ' schermen');
  // Een fout in de pagina laat een scherm leeg (en dus ongetest): dat telt ook
  ok(!r.info.length, TAAL + ': geen fouten in de pagina door de vreemde gegevens' + (r.info.length ? ': ' + [...new Set(r.info)].slice(0, 8).join(' | ') : ''));
  await b.close();
  console.log('errors', errs);
}

module.exports = { kwaadInit, kwaadControle, kwaadZelftest, kwaadSchermen, kwaadTest };
