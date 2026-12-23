/* Klembord delen: de pagina bij Tools → Klembord delen (zie AGENTS.md en app/src/nl/rene/tools/Klembord.java).
 * Deze pagina maakt een sleutel (32 bytes) en zet die in de QR-code; Tools scant hem. Alles wat de twee uitwisselen is
 * versleuteld met AES-256-GCM (extra gegevens "rt-klembord-1"), in stukken "rk1.<id>.<i>.<n>.<data>":
 *  - via internet: langs een ntfy-server (standaard ntfy.sh, of een andere die je hier kiest; die staat dan in de QR-code),
 *    op een onderwerp dat uit de sleutel volgt,
 *    zonder opslag bij de dienst (cache=no);
 *  - rechtstreeks: over een WebRTC-verbinding; het aanbod staat in de QR-code, het antwoord scant de webcam van Tools.
 * Niets wordt bewaard (geen cookies; alleen de gekozen server in localStorage); de sleutel is weg als de sessie stopt of de pagina sluit.
 * Tekst van de andere kant is gegevens: altijd textContent. */
'use strict';
(function () {
  // Niet in een frame van een andere site: daar zou die site de pagina kunnen sturen
  if (window.top !== window.self) { document.body.textContent = ''; return; }
  const PAGINA = 'https://renevanes.github.io/renes-tools/klembord/';
  const AAD = new TextEncoder().encode('rt-klembord-1');
  const STUK = 3000, MAX_STUKKEN = 40, MAX_TEKST = 20000, STUN = 'stun:stun.l.google.com:19302';
  const $ = id => document.getElementById(id);
  // Een ntfy-server: alleen een naam (kleine letters, geen IP-adres) met eventueel een poort; altijd via https/wss. Gelijk aan Klembord.DIENST_RE.
  const DIENST_RE = /^(?=.{4,100}$)[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*\.[a-z]([a-z0-9-]{0,61}[a-z0-9])?(:[0-9]{1,5})?$/;
  const STANDAARD = 'ntfy.sh', OPSLAG = 'rt-klembord-dienst';

  let s = null;          // de sessie: {modus, rauw, sleutel, onderwerp, tot, verbonden, ws, pc, dc, open, klaar, ontvangen, verstuurd, getoond, nr}
  let nr = 0, klok = null, camStream = null, camTimer = null, wisTimer = null, wegBeacon = '';

  // ----- hulpjes -----
  const b64 = b => { let x = ''; new Uint8Array(b).forEach(c => { x += String.fromCharCode(c); }); return btoa(x).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); };
  const unb64 = t => { if (!/^[A-Za-z0-9_-]*$/.test(t)) throw new Error('b64'); const x = atob(t.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((t.length + 3) % 4)); return Uint8Array.from(x, c => c.charCodeAt(0)); };
  const id = () => b64(crypto.getRandomValues(new Uint8Array(9)));
  // Altijd het adres van de echte pagina: Tools neemt alleen een QR-code van dat adres aan
  function adres() { return PAGINA; }
  /* Vier cijfers uit de sleutel; Tools toont dezelfde (Klembord.controle) */
  async function controle(rauw) {
    const h = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode('rt-klembord-controle:' + b64(rauw))));
    return String(((h[0] << 8) | h[1]) % 10000).padStart(4, '0');
  }
  function melding(t) { const m = $('melding'); m.textContent = t || ''; m.hidden = !t; }
  function tijd(t) { const d = new Date(t); return String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0'); }

  function dienstGoed(d) {
    d = String(d || '').trim().toLowerCase().replace(/^https?:\/\//, '').replace(/\/+$/, '');
    if (!DIENST_RE.test(d)) return '';
    const p = /:([0-9]+)$/.exec(d);
    return p && (+p[1] < 1 || +p[1] > 65535) ? '' : d;
  }
  function dienstBewaard() { try { return dienstGoed(localStorage.getItem(OPSLAG)) || STANDAARD; } catch (e) { return STANDAARD; } }
  function dienstBewaar(d) { try { if (d === STANDAARD) localStorage.removeItem(OPSLAG); else localStorage.setItem(OPSLAG, d); } catch (e) { } }
  /* De server zoals hij in de keuze staat: ntfy.sh, of het eigen adres als dat klopt (anders leeg) */
  function dienstKeuze() { return $('dienst-keuze').value === 'eigen' ? dienstGoed($('dienst-eigen').value) : STANDAARD; }
  function dienstToon(d) {
    const eigen = d !== STANDAARD;
    $('dienst-keuze').value = eigen ? 'eigen' : STANDAARD;
    $('dienst-eigen-rij').hidden = !eigen;
    if (eigen) $('dienst-eigen').value = d;
  }

  async function onderwerp(rauw) {
    const h = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode('rt-klembord:' + b64(rauw))));
    return b64(h.slice(0, 18));
  }
  async function versleutel(tekst) {
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData: AAD }, s.sleutel, new TextEncoder().encode(tekst)));
    const uit = new Uint8Array(12 + ct.length); uit.set(iv); uit.set(ct, 12);
    return b64(uit);
  }
  async function ontsleutel(data) {
    try {
      const b = unb64(data);
      if (b.length < 28) return null;
      return new TextDecoder().decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: b.slice(0, 12), additionalData: AAD }, s.sleutel, b.slice(12)));
    } catch (e) { return null; }
  }
  function stukken(mid, data) {
    const n = Math.max(1, Math.ceil(data.length / STUK)), uit = [];
    for (let i = 0; i < n; i++) uit.push('rk1.' + mid + '.' + i + '.' + n + '.' + data.slice(i * STUK, (i + 1) * STUK));
    return uit;
  }
  /* Zet stukken weer in elkaar; de hele versleutelde tekst of null */
  function erbij(stuk) {
    if (typeof stuk !== 'string' || stuk.length > STUK + 64) return null;
    const d = stuk.split('.');
    if (d.length !== 5 || d[0] !== 'rk1' || !/^[A-Za-z0-9_-]{1,24}$/.test(d[1]) || !/^\d{1,2}$/.test(d[2]) || !/^\d{1,2}$/.test(d[3]) || !/^[A-Za-z0-9_-]*$/.test(d[4])) return null;
    const i = +d[2], n = +d[3], m = d[1], nu = Date.now();
    if (n < 1 || n > MAX_STUKKEN || i >= n || s.klaar.has(m)) return null;
    for (const [k, o] of s.open) if (nu - o.sinds > 120000) s.open.delete(k);
    let o = s.open.get(m);
    if (!o) { if (s.open.size >= 8) s.open.delete(s.open.keys().next().value); o = { delen: new Array(n), binnen: 0, sinds: nu }; s.open.set(m, o); }
    if (o.delen.length !== n || o.delen[i] != null) return null;
    o.delen[i] = d[4]; o.binnen++;
    if (o.binnen < n) return null;
    s.open.delete(m); s.klaar.add(m);
    return o.delen.join('');
  }

  // ----- de korte vorm van de SDP (zelfde code als in Tools: web/src/script/91-klembord.js) -----
  function kbCompact(sdp) {
    const ufrag = (sdp.match(/a=ice-ufrag:(\S+)/) || [])[1], pwd = (sdp.match(/a=ice-pwd:(\S+)/) || [])[1];
    const fp = (sdp.match(/a=fingerprint:sha-256 ([0-9A-Fa-f:]+)/i) || [])[1];
    if (!ufrag || !pwd || !fp) return '';
    const c = [], gezien = new Set();
    sdp.split(/\r?\n/).forEach(l => {
      const m = l.match(/^a=candidate:\S+ \d+ udp \d+ (\S+) (\d+) typ (host|srflx)/i);
      if (!m || c.length >= 8) return;
      const k = (m[3].toLowerCase() === 'host' ? 'h' : 's') + ',' + m[1] + ',' + m[2];
      if (!gezien.has(k)) { gezien.add(k); c.push(k); }
    });
    if (!c.length) return '';
    return [ufrag, pwd, b64(fp.split(':').map(h => parseInt(h, 16))), ...c].join('~');
  }
  function kbSdp(o, setup) {
    const fp = [...unb64(o.fp)].map(b => b.toString(16).toUpperCase().padStart(2, '0')).join(':');
    const r = ['v=0', 'o=- 1 2 IN IP4 127.0.0.1', 's=-', 't=0 0', 'a=group:BUNDLE 0', 'a=msid-semantic: WMS',
      'm=application 9 UDP/DTLS/SCTP webrtc-datachannel', 'c=IN IP4 0.0.0.0', 'a=ice-ufrag:' + o.ufrag, 'a=ice-pwd:' + o.pwd,
      'a=fingerprint:sha-256 ' + fp, 'a=setup:' + setup, 'a=mid:0', 'a=sctp-port:5000', 'a=max-message-size:262144'];
    (o.kandidaten || []).forEach((k, i) => r.push('a=candidate:' + (i + 1) + ' 1 udp ' + (k.t === 'h' ? 2122260223 : 1686052607) + ' ' + k.a + ' ' + k.p + ' typ ' + (k.t === 'h' ? 'host' : 'srflx raddr 0.0.0.0 rport 0')));
    r.push('a=end-of-candidates');
    return r.join('\r\n') + '\r\n';
  }
  /* Het antwoord van Tools ("1a~ufrag~pwd~vingerafdruk~kandidaat…"), gecontroleerd zoals Tools het aanbod controleert */
  function leesAntwoord(t) {
    const d = String(t || '').trim().split('~');
    if (d[0] !== '1a' || d.length < 5 || d.length > 12) return null;
    const ice = /^[A-Za-z0-9+/]{4,256}$/, adresOk = /^([0-9a-fA-F:.]{2,45}|[0-9a-f-]{8,64}\.local)$/;
    if (!ice.test(d[1]) || !ice.test(d[2])) return null;
    try { if (unb64(d[3]).length !== 32) return null; } catch (e) { return null; }
    const kandidaten = [];
    for (const c of d.slice(4)) {
      const k = c.split(',');
      if (k.length !== 3 || !/^[hs]$/.test(k[0]) || !adresOk.test(k[1]) || !/^\d{1,5}$/.test(k[2]) || +k[2] < 1 || +k[2] > 65535) return null;
      kandidaten.push({ t: k[0], a: k[1], p: +k[2] });
    }
    return { ufrag: d[1], pwd: d[2], fp: d[3], kandidaten };
  }

  // ----- QR-code tekenen -----
  function qrTeken(el, tekst) {
    const q = qrcode(0, 'L'); q.addData(tekst); q.make();
    const n = q.getModuleCount(), rand = 4, schaal = Math.max(4, Math.floor(320 / (n + 2 * rand)));
    const c = document.createElement('canvas'); c.width = c.height = (n + 2 * rand) * schaal;
    const x = c.getContext('2d'); x.fillStyle = '#fff'; x.fillRect(0, 0, c.width, c.height); x.fillStyle = '#000';
    for (let r = 0; r < n; r++) for (let k = 0; k < n; k++) if (q.isDark(r, k)) x.fillRect((k + rand) * schaal, (r + rand) * schaal, schaal, schaal);
    el.textContent = ''; el.appendChild(c);
  }

  // ----- de sessie -----
  function modusNu() { return $('tab-d').getAttribute('aria-selected') === 'true' ? 'd' : 'n'; }
  function minuten() { const m = +$('minuten').value; return [5, 10, 15, 30, 60].includes(m) ? m : 10; }

  async function nieuw(modus, rauw, dienst) {
    stop(false);
    const mijn = ++nr;
    melding('');
    s = { modus, rauw: rauw || crypto.getRandomValues(new Uint8Array(32)), tot: Date.now() + minuten() * 60000, verbonden: false,
      open: new Map(), klaar: new Set(), ontvangen: [], verstuurd: [], getoond: new Set(), nr: mijn, dienst: dienst || dienstKeuze() || dienstBewaard(), pid: id() };
    s.sleutel = await crypto.subtle.importKey('raw', s.rauw, 'AES-GCM', false, ['encrypt', 'decrypt']);
    s.onderwerp = await onderwerp(s.rauw);
    s.controle = await controle(s.rauw);
    if (mijn !== nr) return;
    toonStart();
    clearInterval(klok); klok = setInterval(tik, 5000);
    if (modus === 'n') {
      qrTeken($('qr-n'), adres() + '#1n~' + b64(s.rauw) + (s.dienst === STANDAARD ? '' : '~' + s.dienst));
      $('stand-n').textContent = 'Verbinden met ' + s.dienst + '…';
      luister(mijn);
    } else await aanbod(mijn);
  }
  function tik() {
    if (!s) return;
    if (Date.now() > s.tot) { stop(true); klaar('De tijd is om; de sessie is gestopt.'); return; }
    if (s.verbonden) stand();
  }
  function stand() {
    const min = Math.max(1, Math.ceil((s.tot - Date.now()) / 60000));
    $('stand').textContent = 'Verbonden met Tools · ' + (s.modus === 'd' ? 'rechtstreeks' : 'via ' + s.dienst) + ' · nog ' + min + ' min';
    $('code').textContent = 'Controlecode ' + s.controle + ': staat dezelfde code in Tools?';
  }
  function stop(zeg) {
    clearInterval(klok); klok = null;
    camDicht();
    const oud = s; s = null; wegBeacon = '';
    if (!oud) return;
    if (zeg && oud.verbonden) {
      if (oud.modus === 'd' && oud.dc && oud.dc.readyState === 'open' && oud.weg) oud.weg.forEach(x => { try { oud.dc.send(x); } catch (e) { } });
      else if (oud.modus === 'n' && oud.weg) oud.weg.forEach(x => post(oud, x));
    }
    if (oud.ws) { oud.ws.onclose = null; try { oud.ws.close(); } catch (e) { } }
    if (oud.pc) setTimeout(() => { try { oud.pc.close(); } catch (e) { } }, 500);
  }
  function klaar(tekst) {
    $('start').hidden = true; $('sessie').hidden = true; $('klaar').hidden = false;
    $('klaar-tekst').textContent = tekst;
  }
  function toonStart() {
    $('start').hidden = false; $('sessie').hidden = true; $('klaar').hidden = true;
    $('paneel-n').hidden = s.modus !== 'n'; $('paneel-d').hidden = s.modus !== 'd';
    $('opt-n').hidden = s.modus !== 'n'; $('opt-d').hidden = s.modus !== 'd';
    $('dienst-naam').textContent = s.dienst;
    $('code-n').textContent = $('code-d').textContent = 'Controlecode ' + s.controle + ' (Tools toont na het scannen dezelfde)';
  }
  async function verbonden() {
    if (!s || s.verbonden) return;
    s.verbonden = true;
    // Het afscheid alvast klaar: bij het sluiten van de pagina is er geen tijd om te versleutelen
    const w = { v: 1, van: 'web', pid: s.pid, soort: 'weg', id: id(), t: Date.now() };
    s.weg = stukken(w.id, await versleutel(JSON.stringify(w)));
    if (s.modus === 'n') wegBeacon = s.weg.length === 1 ? s.weg[0] : '';
    $('start').hidden = true; $('sessie').hidden = false; $('klaar').hidden = true;
    stand(); lijsten();
    $('tekst').focus();
  }

  async function verstuur(env) {
    if (!s) return 0;
    env.pid = s.pid; // een id per pagina: zo ziet Tools of er nog een apparaat meedoet
    const ss = s, st = stukken(env.id, await versleutel(JSON.stringify(env)));
    if (ss !== s) return 0;
    if (st.length > MAX_STUKKEN) return -2; // Tools neemt het niet aan
    if (ss.modus === 'd') { if (!ss.dc || ss.dc.readyState !== 'open') return 0; st.forEach(x => ss.dc.send(x)); return st.length; }
    for (const x of st) if (!(await post(ss, x))) return -1;
    return st.length;
  }
  async function post(ss, stuk) {
    for (let i = 0; i < 2; i++) {
      try {
        const r = await fetch('https://' + ss.dienst + '/' + ss.onderwerp + '?cache=no&firebase=no', { method: 'POST', body: stuk, cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer', redirect: 'error' });
        if (r.ok) return true;
      } catch (e) { /* opnieuw */ }
      await new Promise(r => setTimeout(r, 1500));
    }
    return false;
  }
  async function ontvang(stuk) {
    if (!s) return;
    const ss = s, data = erbij(stuk);
    if (!data) return;
    const mid = stuk.split('.')[1];
    const plat = await ontsleutel(data);
    if (ss !== s || plat == null) return;
    let env; try { env = JSON.parse(plat); } catch (e) { return; }
    if (!env || env.v !== 1 || env.van === 'web') return; // de eigen berichten komen bij de dienst ook terug
    if (env.id !== mid) return; // een oud bericht onder een nieuw id telt niet
    if (env.soort === 'hallo') {
      if (!env.antwoord) verstuur({ v: 1, van: 'web', soort: 'hallo', antwoord: true, id: id(), t: Date.now() });
      verbonden();
    } else if (env.soort === 'tekst' && typeof env.tekst === 'string' && env.tekst && env.tekst.length <= MAX_TEKST) {
      s.ontvangen.unshift({ id: String(env.id || id()), tekst: env.tekst, gevoelig: !!env.gevoelig, t: Date.now() });
      s.ontvangen.length = Math.min(s.ontvangen.length, 20);
      verstuur({ v: 1, van: 'web', soort: 'ontvangen', ref: String(env.id || ''), id: id(), t: Date.now() });
      await verbonden(); lijsten();
    } else if (env.soort === 'ontvangen') {
      s.verstuurd.forEach(v => { if (v.id === env.ref) v.status = 'afgeleverd'; }); lijsten();
    } else if (env.soort === 'weg') {
      stop(false); klaar('Tools heeft de sessie gestopt.');
    }
  }

  // ----- via internet (ntfy: WebSocket om te luisteren, POST om te sturen) -----
  function luister(mijn, poging) {
    if (!s || s.nr !== mijn) return;
    const ss = s;
    let ws;
    try { ws = new WebSocket('wss://' + ss.dienst + '/' + ss.onderwerp + '/ws'); } catch (e) { $('stand-n').textContent = ss.dienst + ' is niet bereikbaar.'; return; }
    ss.ws = ws;
    ws.onmessage = e => {
      let ev; try { ev = JSON.parse(e.data); } catch (x) { return; }
      if (!ev || ss !== s) return;
      if (ev.event === 'open') {
        poging = 0;
        if (!ss.verbonden) $('stand-n').textContent = 'Klaar: scan de QR-code met Tools.';
        verstuur({ v: 1, van: 'web', soort: 'hallo', id: id(), t: Date.now() });
      } else if (ev.event === 'message' && typeof ev.message === 'string') ontvang(ev.message);
    };
    ws.onclose = () => {
      if (ss !== s) return;
      const p = (poging || 0) + 1;
      if (ss.verbonden) $('stand').textContent = 'Verbinding met ' + ss.dienst + ' kwijt, opnieuw verbinden…';
      else $('stand-n').textContent = ss.dienst + ' is niet bereikbaar, opnieuw proberen…';
      setTimeout(() => { if (ss === s) { luister(mijn, p); if (ss.verbonden) stand(); } }, Math.min(30000, 2000 * p));
    };
  }

  // ----- rechtstreeks (WebRTC) -----
  async function aanbod(mijn) {
    if (typeof RTCPeerConnection !== 'function') { $('stand-d').textContent = 'Rechtstreeks kan in deze browser niet. Kies Via internet.'; return; }
    const ss = s;
    $('qr-d').textContent = ''; $('stand-d').textContent = 'Verbinding voorbereiden…'; $('antwoord').disabled = true;
    try {
      const pc = new RTCPeerConnection({ iceServers: $('stun').checked ? [{ urls: STUN }] : [] });
      ss.pc = pc;
      const dc = pc.createDataChannel('klembord', { ordered: true });
      ss.dc = dc;
      dc.onopen = () => { if (ss === s) verstuur({ v: 1, van: 'web', soort: 'hallo', id: id(), t: Date.now() }); };
      dc.onmessage = e => { if (ss === s && typeof e.data === 'string') ontvang(e.data); };
      dc.onclose = () => { if (ss === s && ss.verbonden) { stop(false); klaar('De verbinding met Tools is verbroken.'); } };
      await pc.setLocalDescription(await pc.createOffer());
      await new Promise(res => {
        if (pc.iceGatheringState === 'complete') { res(); return; }
        const tm = setTimeout(res, 3000);
        pc.addEventListener('icegatheringstatechange', () => { if (pc.iceGatheringState === 'complete') { clearTimeout(tm); res(); } });
      });
      if (ss !== s || mijn !== nr) return;
      const c = kbCompact(pc.localDescription.sdp);
      if (!c) { $('stand-d').textContent = 'Geen netwerk gevonden voor een directe verbinding. Kies Via internet.'; return; }
      qrTeken($('qr-d'), adres() + '#1d~' + b64(ss.rauw) + '~' + c);
      $('stand-d').textContent = 'Scan de QR-code met Tools.';
      $('antwoord').disabled = false;
    } catch (e) { if (ss === s) $('stand-d').textContent = 'Rechtstreeks verbinden lukte niet. Kies Via internet.'; }
  }
  async function antwoordTekst(t) {
    if (!s || s.modus !== 'd' || !s.pc) return false;
    const o = leesAntwoord(t);
    if (!o) { melding('Dit is niet de QR-code van Tools. Scan de code die Tools na het scannen toont.'); return false; }
    try {
      await s.pc.setRemoteDescription({ type: 'answer', sdp: kbSdp(o, 'active') });
      $('stand-d').textContent = 'Verbinden…';
      melding('');
      return true;
    } catch (e) { melding('Verbinden lukte niet. Maak een nieuwe code.'); return false; }
  }

  // ----- webcam voor het antwoord -----
  function camStart() {
    const v = $('video'), msg = $('cam-tekst');
    $('cam').hidden = false; msg.textContent = 'Webcam starten…';
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { msg.textContent = 'Deze browser kan de webcam niet gebruiken.'; return; }
    navigator.mediaDevices.getUserMedia({ video: true, audio: false }).then(stream => {
      if ($('cam').hidden) { stream.getTracks().forEach(x => x.stop()); return; }
      camStream = stream; v.srcObject = stream; v.play().catch(() => {});
      msg.textContent = 'Houd de QR-code van Tools voor de webcam';
      const c = document.createElement('canvas'), x = c.getContext('2d', { willReadFrequently: true });
      clearInterval(camTimer);
      camTimer = setInterval(async () => {
        if (!v.videoWidth) return;
        const w = Math.min(960, v.videoWidth), h = Math.round(v.videoHeight * w / v.videoWidth);
        c.width = w; c.height = h; x.drawImage(v, 0, 0, w, h);
        const code = jsQR(x.getImageData(0, 0, w, h).data, w, h);
        if (code && code.data) {
          if (code.data.startsWith('1a~')) { camDicht(); await antwoordTekst(code.data); }
          else msg.textContent = 'Dit is een andere QR-code. Houd de code van Tools voor de webcam.';
        }
      }, 250);
    }).catch(() => { msg.textContent = 'De webcam start niet. Sta de webcam toe in de browser.'; });
  }
  function camDicht() {
    clearInterval(camTimer); camTimer = null;
    if (camStream) { camStream.getTracks().forEach(x => x.stop()); camStream = null; }
    $('video').srcObject = null; $('cam').hidden = true;
  }

  // ----- lijsten -----
  function lijsten() {
    if (!s) return;
    const box = $('in'); box.textContent = '';
    if (!s.ontvangen.length) { const p = document.createElement('p'); p.className = 'klein'; p.textContent = 'Nog niets ontvangen.'; box.appendChild(p); }
    s.ontvangen.forEach(it => {
      const rij = document.createElement('div'); rij.className = 'item';
      const dicht = it.gevoelig && !s.getoond.has(it.id);
      const p = document.createElement('p'); p.className = 'tekst' + (dicht ? ' dicht' : '');
      p.textContent = dicht ? '••••••••' : it.tekst;
      const m = document.createElement('small'); m.textContent = tijd(it.t) + (it.gevoelig ? ' · gevoelig' : ' · ' + it.tekst.length + ' tekens');
      const kn = document.createElement('div'); kn.className = 'knoppen';
      const kop = knop('Kopiëren', () => kopieer(it)); kn.appendChild(kop);
      if (it.gevoelig) kn.appendChild(knop(dicht ? 'Tonen' : 'Verbergen', () => {
        if (s.getoond.has(it.id)) s.getoond.delete(it.id);
        else { s.getoond.add(it.id); const ss = s; setTimeout(() => { if (ss === s && s.getoond.delete(it.id)) lijsten(); }, 15000); }
        lijsten();
      }));
      rij.append(p, m, kn); box.appendChild(rij);
    });
    const ub = $('uit'); ub.textContent = '';
    s.verstuurd.forEach(it => {
      const rij = document.createElement('div'); rij.className = 'item ' + (it.status === 'afgeleverd' ? 'ok' : it.status === 'mislukt' ? 'mis' : '');
      const p = document.createElement('p'); p.className = 'tekst'; p.textContent = (it.gevoelig ? 'Gevoelige tekst' : 'Tekst') + ' · ' + it.lengte + ' tekens';
      const m = document.createElement('small'); m.textContent = tijd(it.t) + ' · ' + (it.status === 'afgeleverd' ? 'Aangekomen op de telefoon' : it.status === 'mislukt' ? 'Niet verstuurd: probeer het opnieuw' + (s && s.modus === 'n' ? ', of kies een andere server' : '') : 'Onderweg…');
      rij.append(p, m); ub.appendChild(rij);
    });
  }
  function knop(tekst, fn) { const b = document.createElement('button'); b.type = 'button'; b.className = 'knop'; b.textContent = tekst; b.addEventListener('click', fn); return b; }
  async function kopieer(it) {
    try { await navigator.clipboard.writeText(it.tekst); } catch (e) { melding('Kopiëren lukte niet. Sta het klembord toe in de browser.'); return; }
    melding('');
    clearTimeout(wisTimer);
    const sec = +$('wis').value;
    if (it.gevoelig && sec > 0) wisTimer = setTimeout(() => { navigator.clipboard.writeText('').catch(() => {}); }, sec * 1000);
  }
  async function stuur() {
    if (!s || !s.verbonden) return;
    const tekst = $('tekst').value, gev = $('gevoelig').checked;
    if (!tekst) { melding('Typ of plak eerst iets.'); return; }
    if (tekst.length > MAX_TEKST) { melding('Te lang: hooguit 20.000 tekens per keer.'); return; }
    melding('');
    const env = { v: 1, van: 'web', soort: 'tekst', id: id(), tekst, gevoelig: gev, t: Date.now() };
    const v = { id: env.id, gevoelig: gev, lengte: tekst.length, status: 'onderweg', t: Date.now() };
    s.verstuurd.unshift(v); s.verstuurd.length = Math.min(s.verstuurd.length, 20);
    $('tekst').value = ''; $('gevoelig').checked = false;
    lijsten();
    const n = await verstuur(env);
    if (n === -2) melding('Te lang om in één keer te versturen. Verstuur het in delen.');
    if (n <= 0) { v.status = 'mislukt'; lijsten(); }
  }

  // ----- knoppen -----
  function kiesTab(m) {
    $('tab-n').setAttribute('aria-selected', m === 'n' ? 'true' : 'false');
    $('tab-d').setAttribute('aria-selected', m === 'd' ? 'true' : 'false');
    nieuw(m);
  }
  $('tab-n').addEventListener('click', () => kiesTab('n'));
  $('tab-d').addEventListener('click', () => kiesTab('d'));
  $('nieuw').addEventListener('click', () => nieuw(modusNu()));
  $('minuten').addEventListener('change', () => nieuw(modusNu()));
  $('stun').addEventListener('change', () => nieuw('d'));
  $('dienst-keuze').addEventListener('change', () => {
    const eigen = $('dienst-keuze').value === 'eigen';
    $('dienst-eigen-rij').hidden = !eigen;
    if (eigen) { $('dienst-eigen').focus(); if (!dienstGoed($('dienst-eigen').value)) return; }
    const d = dienstKeuze(); dienstBewaar(d); nieuw('n', null, d);
  });
  $('dienst-eigen').addEventListener('change', () => {
    if ($('dienst-keuze').value !== 'eigen') return; // de keuze ging al terug naar ntfy.sh
    const d = dienstKeuze();
    if (!d) { melding('Dit is geen geldig adres. Vul alleen de naam van de server in, zoals ntfy.voorbeeld.nl.'); return; }
    melding(''); $('dienst-eigen').value = d;
    if (s && s.dienst === d) return; // dezelfde server (de browser meldt een wijziging soms nog eens bij het verlaten van het veld)
    dienstBewaar(d); nieuw('n', null, d);
  });
  $('opnieuw').addEventListener('click', () => nieuw(modusNu()));
  $('stop').addEventListener('click', () => { stop(true); klaar('Gestopt. De sleutel is weg.'); });
  $('antwoord').addEventListener('click', camStart);
  $('cam-dicht').addEventListener('click', camDicht);
  $('stuur').addEventListener('click', stuur);
  $('plak').addEventListener('click', async () => {
    try { const t = await navigator.clipboard.readText(); if (t) { $('tekst').value = t.slice(0, MAX_TEKST); melding(''); } else melding('Het klembord is leeg.'); }
    catch (e) { melding('Plakken lukte niet. Gebruik Ctrl+V of sta het klembord toe in de browser.'); }
  });
  $('tekst').addEventListener('keydown', e => { if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) { e.preventDefault(); stuur(); } });
  window.addEventListener('pagehide', () => {
    if (s && s.verbonden) {
      if (s.modus === 'n' && wegBeacon && navigator.sendBeacon) navigator.sendBeacon('https://' + s.dienst + '/' + s.onderwerp + '?cache=no&firebase=no', wegBeacon);
      else if (s.modus === 'd' && s.dc && s.dc.readyState === 'open' && s.weg) s.weg.forEach(x => { try { s.dc.send(x); } catch (e) { } });
    }
  });

  // Voor de tests (Playwright): het antwoord van Tools zonder webcam aanbieden
  window.kbPagina = { antwoord: antwoordTekst, compact: kbCompact, sdp: kbSdp, leesAntwoord };

  // Begin: meedoen met een sessie uit een gescande link (#1n~sleutel), anders een nieuwe code via internet
  const h = location.hash.slice(1);
  const mee = /^1n~([A-Za-z0-9_-]{43})(?:~([^~]+))?$/.exec(h);
  dienstToon(dienstBewaard());
  if (mee && (!mee[2] || dienstGoed(mee[2]) === mee[2])) {
    history.replaceState(null, '', location.pathname + location.search);
    let rauw = null; try { rauw = unb64(mee[1]); } catch (e) { rauw = null; }
    const d = mee[2] || STANDAARD; // de server van de link (niet bewaard: alleen voor deze sessie)
    // Een sleutel uit een link kan van iemand anders komen: eerst vragen, standaard een nieuwe code
    $('start').hidden = true;
    $('link').hidden = false;
    if (d !== STANDAARD) { $('link-dienst').textContent = 'Deze link gaat via de server ' + d + '.'; $('link-dienst').hidden = false; }
    $('link-nieuw').focus();
    $('link-nieuw').addEventListener('click', () => { $('link').hidden = true; nieuw('n'); });
    $('link-mee').addEventListener('click', () => {
      $('link').hidden = true;
      dienstToon(d);
      nieuw('n', rauw && rauw.length === 32 ? rauw : null, d);
    });
  } else {
    if (h) history.replaceState(null, '', location.pathname + location.search);
    nieuw('n'); // wist de melding meteen (vóór het eerste await), dus de melding pas daarna
    if (mee) melding('De server in deze link klopt niet; er is een nieuwe code gemaakt.');
  }
})();
