/* ---------- Klembord delen: tekst en wachtwoorden met een browser op een ander apparaat ---------- */
// De pagina (docs/klembord/, renevanes.github.io/renes-tools/klembord/) maakt een sleutel en toont hem als QR-code; Tools
// scant die (jsQR) en Java (KlembordBridge) versleutelt alles met die sleutel. Via internet praat Java zelf met ntfy.sh;
// rechtstreeks loopt een WebRTC-verbinding hier in de interface, die alleen versleutelde stukken doorgeeft (klembordIn,
// onKlembordUit). Ontvangen tekst is gegevens: textContent en translate="no". De sessie stopt als je dit scherm verlaat.
let kb = { st: null, pc: null, dc: null, nr: 0, cam: null, camTimer: null, getoond: new Set(), bewaard: new Set(), klok: null, qr: '' };
const KB_MIN = [5, 10, 15, 30, 60], KB_WIS = [0, 30, 60, 120, 300], KB_STUN = 'stun:stun.l.google.com:19302';
const KB_SCHERMEN = ['klembord', 'klembordset', 'melden'];
function kbOud(){ return typeof Android.klembordStaat !== 'function'; }
function kbCfg(){
  const c = store.get('klembord', {}) || {};
  return { min: KB_MIN.includes(+c.min) ? +c.min : 10, wis: KB_WIS.includes(+c.wis) ? +c.wis : 60, vanzelf: c.vanzelf !== false, stun: c.v === 2 ? c.stun !== false : true }; // v2 (19-12-2026): STUN standaard aan, ook als het eerder uit stond
}
function kbEnter(name, prev){
  if (name === 'klembord') { kbRender(); kbKlok(true); }
  else if (name === 'klembordset') kbsRender();
  if (!KB_SCHERMEN.includes(name) && KB_SCHERMEN.includes(prev)) { kbKlok(false); kbCamDicht(); kbKlaarVergeet(); if (kb.st && kb.st.actief) kbStop(); else kbPcDicht(); }
}
function kbWeg(name){ // ook als een slotscherm (tsVoor) het openen onderschept
  if (!KB_SCHERMEN.includes(name)) kbKlaarVergeet();
  if (!KB_SCHERMEN.includes(name) && kb.st && kb.st.actief) { kbKlok(false); kbCamDicht(); kbStop(); }
}
function kbKlok(aan){
  clearInterval(kb.klok); kb.klok = null;
  if (aan) kb.klok = setInterval(() => { if (current === 'klembord' && kb.st && kb.st.actief) kbStand(); }, 15000);
}
function kbLees(){ kb.st = kbOud() ? null : (rdJson(Android.klembordStaat(), {}) || {}); return kb.st; }

/* ---------- tekenen ---------- */
function kbRender(){
  uiLaterScherm('klembord'); // de inhoud staat pas na het eerste openen in het scherm
  const oud = kbOud();
  $('#kb-oud').hidden = !oud;
  if (oud) { ['#kb-start', '#kb-antwoord', '#kb-sessie', '#kb-klaar'].forEach(s => { $(s).hidden = true; }); return; }
  const st = kbLees(), actief = !!st.actief, wacht = actief && st.modus === 'd' && !st.verbonden;
  kbKlaarRender();
  $('#kb-adres').textContent = st.pagina || '';
  $('#kb-start').hidden = actief;
  $('#kb-antwoord').hidden = !wacht;
  $('#kb-sessie').hidden = !actief || wacht;
  if (!actief) { kb.getoond.clear(); kb.bewaard.clear(); $('#kb-camtip').hidden = kbLinkStand() !== 0; return; }
  kbStand();
  if (wacht) return;
  kbLijsten();
}
function kbStand(){
  const st = kbLees();
  if (!st.actief) { kbRender(); return; }
  kbKlaarRender();
  const min = Math.max(1, Math.ceil((st.over || 0) / 60000));
  const via = st.modus === 'd' ? t('rechtstreeks') : t('via {dienst}', { dienst: st.dienst || 'ntfy.sh' });
  const stand = st.verbonden ? t('Verbonden') : st.modus === 'n' && !st.dienstOk ? t('Verbinden met {dienst}…', { dienst: st.dienst || 'ntfy.sh' }) : t('Wacht op de pagina…');
  $('#kb-stand').textContent = t('{stand} · {via} · nog {min} min', { stand, via, min });
  // Zelfde code op de pagina = zelfde sleutel; meer dan één pagina = nog een apparaat heeft de sleutel
  for (const id of ['#kb-code', '#kb-dcode']) { const c = $(id); if (c) { c.hidden = !st.controle; c.textContent = st.controle ? t('Controlecode {code}: staat dezelfde code op de pagina?', { code: st.controle }) : ''; } }
  const tw = $('#kb-tweede'); if (tw) tw.hidden = !(st.paginas > 1);
  const d = $('#kb-dstand'); if (d) d.textContent = st.modus === 'd' && !st.verbonden ? (kb.qr ? t('Wacht op de pagina…') : t('Verbinding voorbereiden…')) : '';
}
function kbLijsten(){
  const st = kb.st || {}, inn = Array.isArray(st.ontvangen) ? st.ontvangen : [], uit = Array.isArray(st.verstuurd) ? st.verstuurd : [];
  const tab = $('#kb-tab-in'); tab.textContent = inn.length ? t('Ontvangen ({n})', { n: inn.length }) : t('Ontvangen');
  const box = $('#kb-in'); box.textContent = '';
  if (!inn.length) box.innerHTML = '<p class="note">' + esc(t('Nog niets ontvangen. Wat je op de pagina verstuurt, komt hier.')) + '</p>';
  inn.forEach(it => {
    const rij = document.createElement('div'); rij.className = 'kb-rij'; rij.setAttribute('role', 'listitem');
    const verborgen = it.gevoelig && !kb.getoond.has(it.id);
    const tekst = document.createElement('p'); tekst.className = 'kb-tekstje'; tekst.classList.toggle('kb-dicht', verborgen); tekst.setAttribute('translate', 'no');
    const s = String(it.tekst || '');
    tekst.textContent = verborgen ? '••••••••' : (s.length > 400 ? s.slice(0, 400) + '…' : s);
    const meta = document.createElement('small');
    meta.textContent = fmtTime(it.t) + ' · ' + (it.gevoelig ? t('gevoelig') : tn(s.length, 'Eén teken', '{n} tekens'));
    const kn = document.createElement('div'); kn.className = 'kb-rijknoppen';
    const kop = document.createElement('button'); kop.type = 'button'; kop.className = 'mini'; kop.dataset.icon = 'copy'; kop.textContent = t('Kopiëren');
    kop.addEventListener('click', () => kbKopieer(it.id, it.gevoelig));
    kn.appendChild(kop);
    if (typeof notesGet === 'function') {
      const al = kb.bewaard.has(it.id);
      const nt = document.createElement('button'); nt.type = 'button'; nt.className = 'mini'; nt.dataset.icon = 'notes';
      nt.textContent = al ? t('In Notities') : t('Naar Notities'); nt.disabled = al;
      nt.addEventListener('click', () => kbNaarNotitie(it.id));
      kn.appendChild(nt);
    }
    if (it.gevoelig) {
      const toon = document.createElement('button'); toon.type = 'button'; toon.className = 'mini'; toon.dataset.icon = 'eye'; toon.textContent = verborgen ? t('Tonen') : t('Verbergen');
      toon.addEventListener('click', () => kbToon(it.id));
      kn.appendChild(toon);
    }
    rij.append(tekst, meta, kn);
    box.appendChild(rij);
  });
  const ub = $('#kb-uit'); ub.textContent = ''; ub.hidden = !uit.length;
  if (uit.length) {
    const h = document.createElement('h2'); h.textContent = t('Verstuurd'); ub.appendChild(h);
    uit.forEach(it => {
      const rij = document.createElement('div'); rij.className = 'kb-rij'; rij.classList.add(it.status === 'afgeleverd' ? 'kb-ok' : it.status === 'mislukt' ? 'kb-mis' : 'kb-bezig'); rij.setAttribute('role', 'listitem');
      const b = document.createElement('p'); b.className = 'kb-tekstje';
      b.textContent = (it.gevoelig ? t('Gevoelige tekst') : t('Tekst')) + ' · ' + tn(+it.lengte || 0, 'Eén teken', '{n} tekens');
      const m = document.createElement('small');
      m.textContent = fmtTime(it.t) + ' · ' + (it.status === 'afgeleverd' ? t('Aangekomen') : it.status === 'mislukt' ? t('Niet verstuurd: probeer het opnieuw') : t('Onderweg…'));
      rij.append(b, m); ub.appendChild(rij);
    });
  }
}
/* Wens van Rene (19-12-2026): een ontvangen tekst bewaren, want de sessie onthoudt niets. Een gewone notitie (Notities is
 * niet versleuteld als een kluis): bij een gevoelige tekst eerst een vraag, met de wachtwoordmanager als betere plek. */
function kbNaarNotitie(id){
  const st = kb.st || {}, it = (Array.isArray(st.ontvangen) ? st.ontvangen : []).find(x => x.id === id);
  if (!it || typeof notesGet !== 'function' || kb.bewaard.has(id)) return;
  const doe = () => {
    const tekst = String(it.tekst || ''), eerste = (tekst.split('\n').find(r => r.trim()) || '').trim();
    const titel = it.gevoelig ? t('Gevoelige tekst van het klembord') : eerste.slice(0, 80) || t('Van het klembord');
    const n = { id: uid(), kind: 'note', title: titel, text: tekst, items: [], updated: Date.now() };
    notesGet().push(n);
    if (!notesSaveNow()) {
      const l = notesGet(), i = l.indexOf(n); if (i >= 0) l.splice(i, 1);
      toast(t('Bewaren in Notities lukte niet')); return;
    }
    kb.bewaard.add(id);
    toast(t('Bewaard in Notities'));
    if (current === 'klembord') kbLijsten();
  };
  if (it.gevoelig) askConfirm(t('Gevoelige tekst bewaren?'), t('Een notitie is niet zo goed beveiligd als de wachtwoordmanager: hij is te vinden met zoeken en leesbaar in de backup Toolgegevens. Voor een wachtwoord of sleutel is de wachtwoordmanager de betere plek. Toch in Notities bewaren?'), t('Toch bewaren'), doe);
  else doe();
}
function kbToon(id){
  if (kb.getoond.has(id)) kb.getoond.delete(id);
  else { kb.getoond.add(id); setTimeout(() => { if (kb.getoond.delete(id) && current === 'klembord') kbLijsten(); }, 15000); }
  kbLijsten();
}

/* ---------- versturen, kopiëren, plakken ---------- */
function kbStuur(){
  const veld = $('#kb-tekst'), tekst = veld.value, gev = $('#kb-gev').classList.contains('on');
  if (!tekst) { toast(t('Typ of plak eerst iets.')); veld.focus(); return; }
  const r = rdJson(Android.klembordStuur(tekst, gev), {}) || {};
  if (!r.ok) { toast(r.fout === 'te-lang' ? t('Te lang: hooguit 20.000 tekens per keer.') : r.fout === 'geen-sessie' ? t('Er is geen verbinding meer.') : t('Versturen lukte niet')); kbRender(); return; }
  veld.value = ''; const g = $('#kb-gev'); g.classList.remove('on'); g.setAttribute('aria-checked', 'false');
  kbRender();
}
function kbKopieer(id, gevoelig){
  if (!Android.klembordKopieer(id)) { toast(t('Kopiëren lukte niet')); return; }
  const w = kb.st && kb.st.actief ? +kb.st.wis || 0 : kbCfg().wis; // de tijd van deze sessie
  toast(gevoelig && w ? t('Gekopieerd. Over {n} seconden wordt het klembord leeggemaakt.', { n: w }) : t('Gekopieerd'));
}
function kbPlak(){
  const s = Android.klembordPlak() || '';
  if (!s) { toast(t('Het klembord is leeg.')); return; }
  const v = $('#kb-tekst'); v.value = s.slice(0, 20000); v.focus();
}
function kbAdresKopieer(){ if (typeof Android.klembordAdresKopieer === 'function') { Android.klembordAdresKopieer(); toast(t('Adres gekopieerd')); } }
function kbStop(){
  const pc = kb.pc, dc = kb.dc;
  if (dc) kb.afscheid = dc; // het afscheid van Java komt pas daarna (onKlembordUit)
  if (!kbOud()) Android.klembordStop();
  kb.pc = null; kb.dc = null; kb.qr = ''; kb.st = null; // gestopt: ook vanaf een ander scherm niet nog eens
  if (pc) setTimeout(() => { if (kb.afscheid === dc) kb.afscheid = null; try { pc.close(); } catch (e) { } }, 600); // eerst nog het afscheid naar de pagina
  kb.getoond.clear(); kb.bewaard.clear();
  if (current === 'klembord') kbRender();
}
function kbPcDicht(){
  const pc = kb.pc; kb.pc = null; kb.dc = null; kb.qr = '';
  if (pc) try { pc.close(); } catch (e) { }
}

/* Berichten uit Java */
window.onKlembord = function(e){
  e = e || {};
  const st = kbLees();
  if (e.soort === 'nieuw') {
    const cfg = kbCfg(), wis = st && st.actief ? +st.wis || 0 : cfg.wis;
    if (current === 'klembord' && !$('#kb-tekst').value) uiTab('#kb-tabs', 'in'); // niet midden in het typen
    if (cfg.vanzelf && current === 'klembord' && !document.hidden && Android.klembordKopieer(e.id))
      toast(e.gevoelig && wis ? t('Ontvangen en gekopieerd. Over {n} seconden wordt het klembord leeggemaakt.', { n: wis }) : t('Ontvangen en gekopieerd'));
    else toast(e.gevoelig ? t('Gevoelige tekst ontvangen') : t('Tekst ontvangen'));
  } else if (e.soort === 'weg') { kbPcDicht(); toast(t('De pagina heeft de sessie gestopt.')); }
  else if (e.soort === 'verlopen') { kbPcDicht(); toast(t('De tijd is om; de sessie is gestopt.')); }
  else if (e.soort === 'verbonden') toast(t('Verbonden met de pagina'));
  else if (e.soort === 'tweede') toast(t('Let op: nog een apparaat doet mee met deze sessie. Stop als je dat niet bent.'));
  else if (e.soort === 'verbroken' && st && st.actief) toast(t('De verbinding is verbroken.'));
  if (current === 'klembord') kbRender();
};
window.onKlembordUit = function(r){
  const dc = kb.dc || kb.afscheid;
  if (!r || !Array.isArray(r.stukken)) return;
  if (!dc || dc.readyState !== 'open') { if (kb.pc) toast(t('Versturen lukte niet')); return; }
  r.stukken.forEach(s => { try { dc.send(String(s)); } catch (e) { } });
};

/* ---------- QR-code scannen ---------- */
function kbCamOpen(){ const c = $('#kb-cam'); return !!c && c.classList.contains('on'); }
function kbScan(){ if (!kbOud()) Android.klembordCamera(); }
window.onKlembordCamera = function(ok){
  if (current !== 'klembord') { Android.klembordCameraDone(); return; }
  if (!ok) { toast(t('Zonder toestemming voor de camera kan Tools de QR-code niet scannen.')); return; }
  kbLaadQr(kbCamStart);
};
function kbLaadQr(klaar){
  if (window.jsQR) { klaar(); return; }
  const s = document.createElement('script'); s.src = 'vendor/jsQR.js';
  s.onload = klaar; s.onerror = () => { Android.klembordCameraDone(); toast(t('QR-lezer laden lukt niet')); };
  document.head.appendChild(s);
}
function kbCamStart(){
  const box = $('#kb-cam'), v = $('#kb-video'), msg = $('#kb-cammsg');
  box.classList.add('on'); msg.textContent = t('Camera starten…');
  if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { msg.textContent = t('De camera is hier niet beschikbaar.'); return; }
  navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' }, audio: false }).then(stream => {
    if (!kbCamOpen()) { stream.getTracks().forEach(x => x.stop()); return; }
    kb.cam = stream; v.srcObject = stream; v.play().catch(() => {});
    msg.textContent = t('Richt de camera op de QR-code van de pagina');
    const c = document.createElement('canvas'), x = c.getContext('2d', { willReadFrequently: true });
    clearInterval(kb.camTimer);
    kb.camTimer = setInterval(() => {
      if (!v.videoWidth) return;
      const w = Math.min(960, v.videoWidth), h = Math.round(v.videoHeight * w / v.videoWidth);
      c.width = w; c.height = h; x.drawImage(v, 0, 0, w, h);
      const code = jsQR(x.getImageData(0, 0, w, h).data, w, h, { inversionAttempts: 'dontInvert' });
      if (code && code.data) {
        if (/#1[nd]~/.test(code.data)) { kbCamDicht(); kbKoppel(code.data); }
        else msg.textContent = t('Dit is een andere QR-code. Scan die op de pagina Klembord delen.');
      }
    }, 300);
  }).catch(() => { msg.textContent = t('De camera start niet.'); });
}
function kbCamDicht(){
  clearInterval(kb.camTimer); kb.camTimer = null;
  if (kb.cam) { kb.cam.getTracks().forEach(x => x.stop()); kb.cam = null; }
  const v = $('#kb-video'); if (v) v.srcObject = null;
  const box = $('#kb-cam'); if (box && box.classList.contains('on')) { box.classList.remove('on'); if (!kbOud()) Android.klembordCameraDone(); }
}

/* De gescande code: de sessie in Java, en rechtstreeks ook de verbinding hier */
function kbKoppel(tekst){
  kbPcDicht();
  const cfg = kbCfg();
  const r = rdJson(Android.klembordStart(tekst, JSON.stringify({ min: cfg.min, wis: cfg.wis })), {}) || {};
  if (!r.ok) {
    toast(({ 'geen-code': t('Dit is geen QR-code van Klembord delen.'), 'andere-pagina': t('Deze QR-code komt niet van de pagina van Tools. Open het adres dat hier staat.'), versie: t('Deze QR-code is van een nieuwere versie. Werk Tools bij.'), 'kan-niet': t('Klembord delen kan hier niet.') })[r.fout] || t('Deze QR-code klopt niet. Laat de pagina een nieuwe maken.'));
    kbRender(); return;
  }
  kbRender();
  if (r.modus === 'd') kbRechtstreeks(r.aanbod || {});
}

/* ---------- rechtstreeks (WebRTC) ---------- */
async function kbRechtstreeks(aanbod){
  const nr = ++kb.nr;
  if (typeof RTCPeerConnection !== 'function') { toast(t('Rechtstreeks kan op deze telefoon niet. Kies op de pagina Via internet.')); kbStop(); return; }
  let pc;
  try {
    pc = new RTCPeerConnection({ iceServers: kbCfg().stun ? [{ urls: KB_STUN }] : [] });
    kb.pc = pc;
    pc.ondatachannel = e => { if (kb.pc === pc) kbKanaal(e.channel, pc); };
    pc.onconnectionstatechange = () => {
      if (kb.pc !== pc || !['failed', 'closed'].includes(pc.connectionState)) return;
      if (!kb.dc || kb.dc.readyState !== 'open') { // nooit verbonden geweest: niet blijven wachten
        if (pc.connectionState === 'failed') { toast(t('Rechtstreeks verbinden lukte niet. Probeer het opnieuw of kies Via internet.')); kbStop(); }
        return;
      }
      Android.klembordVerbonden(false); if (current === 'klembord') kbRender();
    };
    await pc.setRemoteDescription({ type: 'offer', sdp: kbSdp(aanbod, 'actpass') });
    await pc.setLocalDescription(await pc.createAnswer());
    await kbIceKlaar(pc, 3000);
    if (nr !== kb.nr || kb.pc !== pc) return;
    const c = kbCompact(pc.localDescription.sdp);
    if (!c) throw new Error('geen kandidaten');
    kb.qr = '1a~' + c;
    await kbQrToon(kb.qr);
    kbStand();
  } catch (e) {
    if (nr !== kb.nr) return;
    toast(t('Rechtstreeks verbinden lukte niet. Probeer het opnieuw of kies Via internet.'));
    kbStop();
  }
}
function kbKanaal(ch, pc){
  kb.dc = ch;
  ch.onopen = () => { if (kb.pc !== pc) return; Android.klembordVerbonden(true); if (current === 'klembord') kbRender(); };
  ch.onmessage = e => { if (kb.pc === pc && typeof e.data === 'string' && e.data.length < 3200) Android.klembordIn(e.data); };
  ch.onclose = () => { if (kb.pc === pc) { Android.klembordVerbonden(false); if (current === 'klembord') kbRender(); } };
}
function kbIceKlaar(pc, ms){
  return new Promise(res => {
    if (pc.iceGatheringState === 'complete') { res(); return; }
    const tm = setTimeout(res, ms);
    pc.addEventListener('icegatheringstatechange', () => { if (pc.iceGatheringState === 'complete') { clearTimeout(tm); res(); } });
  });
}
/* Een korte vorm van de SDP (zelfde code als op de pagina): ufrag~pwd~vingerafdruk~kandidaat… */
function kbB64(bytes){ let s = ''; bytes.forEach(b => { s += String.fromCharCode(b); }); return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); }
function kbUnB64(s){ const b = atob(s.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((s.length + 3) % 4)); return Uint8Array.from(b, c => c.charCodeAt(0)); }
function kbCompact(sdp){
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
  return [ufrag, pwd, kbB64(fp.split(':').map(h => parseInt(h, 16))), ...c].join('~');
}
function kbSdp(o, setup){
  const fp = [...kbUnB64(o.fp)].map(b => b.toString(16).toUpperCase().padStart(2, '0')).join(':');
  /* taal-vast-begin: SDP, geen tekst voor Rene */
  const r = ['v=0', 'o=- 1 2 IN IP4 127.0.0.1', 's=-', 't=0 0', 'a=group:BUNDLE 0', 'a=msid-semantic: WMS',
    'm=application 9 UDP/DTLS/SCTP webrtc-datachannel', 'c=IN IP4 0.0.0.0', 'a=ice-ufrag:' + o.ufrag, 'a=ice-pwd:' + o.pwd,
    'a=fingerprint:sha-256 ' + fp, 'a=setup:' + setup, 'a=mid:0', 'a=sctp-port:5000', 'a=max-message-size:262144'];
  (o.kandidaten || []).forEach((k, i) => r.push('a=candidate:' + (i + 1) + ' 1 udp ' + (k.t === 'h' ? 2122260223 : 1686052607) + ' ' + k.a + ' ' + k.p + ' typ ' + (k.t === 'h' ? 'host' : 'srflx raddr 0.0.0.0 rport 0')));
  /* taal-vast-eind */
  r.push('a=end-of-candidates');
  return r.join('\r\n') + '\r\n';
}
/* De QR-code voor de webcam van de pagina (qrcode-generator, getekend op een canvas) */
function kbQrToon(tekst){
  return new Promise(res => {
    const teken = () => {
      const q = qrcode(0, 'L'); q.addData(tekst); q.make();
      const n = q.getModuleCount(), rand = 4, schaal = Math.max(3, Math.floor(300 / (n + 2 * rand)));
      const c = document.createElement('canvas'); c.width = c.height = (n + 2 * rand) * schaal;
      const x = c.getContext('2d'); x.fillStyle = '#fff'; x.fillRect(0, 0, c.width, c.height); x.fillStyle = '#000';
      for (let r = 0; r < n; r++) for (let k = 0; k < n; k++) if (q.isDark(r, k)) x.fillRect((k + rand) * schaal, (r + rand) * schaal, schaal, schaal);
      const box = $('#kb-qr'); box.textContent = ''; box.appendChild(c);
      res();
    };
    if (typeof qrcode === 'function') { teken(); return; }
    const s = document.createElement('script'); s.src = 'vendor/qrcode.js'; s.onload = teken;
    s.onerror = () => { toast(t('QR-code maken lukt niet')); res(); };
    document.head.appendChild(s);
  });
}

/* ---------- instellingen ---------- */
function kbsRender(){
  uiLaterScherm('klembordset');
  const c = kbCfg(), zet = (sel, aan) => { const b = $(sel); b.classList.toggle('on', !!aan); b.setAttribute('aria-checked', aan ? 'true' : 'false'); };
  $('#kbs-min').value = String(c.min); $('#kbs-wis').value = String(c.wis);
  zet('#kbs-vanzelf', c.vanzelf); zet('#kbs-stun', c.stun);
  kbsLinkRender();
}
/* Scannen met de gewone camera: Tools opent de link van de pagina (KlembordLinkActivity), als Android dat toestaat */
function kbLinkStand(){ return typeof Android.klembordLinkStand === 'function' ? (rdJson(Android.klembordLinkStand(), {}) || {}).stand : null; }
function kbsLinkRender(){
  const kaart = $('#kbs-link-kaart'), st = kbLinkStand();
  if (!kaart) return;
  kaart.hidden = st === null || st === undefined;
  if (kaart.hidden) return;
  $('#kbs-link-stand').textContent = st === 1 ? t('Aan: de camera opent Tools.')
    : st === 0 ? t('Uit: de camera opent de pagina in de browser. Kies in Android bij Standaard openen: Link toevoegen, en vink renevanes.github.io aan.')
    : t('Android vraagt na het scannen met welke app je de link opent: kies Tools.');
  $('#kbs-link').textContent = st === 1 ? t('Instellingen van Android') : t('Aanzetten in Android');
}
function kbsLink(){ if (typeof Android.klembordLinkInstellen === 'function') Android.klembordLinkInstellen(); }
/* Geopend via de link met een code: eerst vragen (een andere app kan deze link ook openen, met een eigen sleutel) */
function kbLink(){
  if (kbOud() || typeof Android.klembordLinkWacht !== 'function') return;
  const r = rdJson(Android.klembordLinkWacht() || '', null);
  if (!r || typeof r.code !== 'string' || !r.code) return;
  const st = kbLees();
  if (st && st.actief) { toast(t('Er loopt al een sessie. Stop die eerst en scan dan opnieuw.')); return; } // nooit een lopende sessie laten vervangen
  if (r.fout || !/^\d{4}$/.test(r.controle || '')) { kbKoppel(r.code); return; } // een kapotte code: alleen de melding, er gebeurt niets
  if (kb.linkVraag) { toast(t('Er kwam nog een link binnen; die telt niet. Scan opnieuw als dat nodig is.')); return; } // de vraag die openstaat niet vervangen
  kb.linkVraag = true;
  askConfirm(t('Verbinden met de pagina?'), t('Er kwam een link van de pagina binnen. Verbind alleen als je net zelf de QR-code scande en de pagina controlecode {code} toont.', { code: r.controle }),
    t('Verbinden'), () => { kb.linkVraag = false; const nu = kbLees(); if (nu && nu.actief) { toast(t('Er loopt al een sessie. Stop die eerst en scan dan opnieuw.')); return; } kbKoppel(r.code); },
    () => { kb.linkVraag = false; });
}
document.addEventListener('visibilitychange', () => { if (!document.hidden && current === 'klembordset') kbsLinkRender(); }); // terug uit de instellingen van Android

function kbsBewaar(){
  store.set('klembord', { v: 2, min: parseInt($('#kbs-min').value, 10) || 10, wis: parseInt($('#kbs-wis').value, 10) || 0,
    vanzelf: $('#kbs-vanzelf').classList.contains('on'), stun: $('#kbs-stun').classList.contains('on') });
  kbsRender();
}

/* ---------- uit de wachtwoordmanager (wens van Rene, #94) ----------
 * De manager zet een gebruikersnaam, wachtwoord of 2FA-code klaar in het geheugen van Java (GevoeligDoorgeven) en opent
 * dit scherm. Hier staat alleen wat het is (soort en titel, nooit de tekst zelf); Versturen gaat pas na een tik en een
 * vraag met de controlecode, en alleen met een verbonden pagina. Weg van dit scherm = het klaargezette veld is weg. */
const KB_KLAAR_SOORT = { gebruiker: 'Gebruikersnaam', wachtwoord: 'Wachtwoord', code: '2FA-code' };
function kbKlaar(){ return typeof Android.klembordKlaar === 'function' ? rdJson(Android.klembordKlaar(), null) : null; }
function kbKlaarVergeet(){ if (typeof Android.klembordKlaarWis === 'function') Android.klembordKlaarWis(); }
function kbKlaarRender(){
  const kaart = $('#kb-klaar'); if (!kaart) return;
  const k = kbKlaar(), st = kb.st || {};
  kaart.hidden = !k || !KB_KLAAR_SOORT[k.soort];
  if (kaart.hidden) return;
  const wat = $('#kb-klaar-wat'); wat.textContent = '';
  wat.append(t('Klaar om naar de browser te sturen: {soort}', { soort: t(KB_KLAAR_SOORT[k.soort]) }));
  if (k.titel) { const n = document.createElement('span'); n.setAttribute('translate', 'no'); n.textContent = ' · ' + k.titel; wat.appendChild(n); }
  const klaar = !!(st.actief && st.verbonden);
  const min = Math.max(1, Math.ceil((+k.over || 0) / 60000));
  $('#kb-klaar-hint').textContent = (!st.actief ? t('Koppel eerst met de pagina op je computer. Daarna kun je het versturen.')
    : !klaar ? t('Wacht tot de pagina verbonden is.') : t('Het gaat als gevoelige tekst: op de pagina verborgen tot je het toont.'))
    + ' ' + t('Staat nog {min} min klaar.', { min });
  $('#kb-klaar-stuur').hidden = !klaar;
  // Elke halve minuut de tijd bijwerken, en weg zodra het verlopen is (ook zonder sessie: dan loopt kbKlok niet)
  clearTimeout(kb.klaarKlok);
  kb.klaarKlok = setTimeout(() => { if (current === 'klembord') kbKlaarRender(); }, Math.min(30000, (+k.over || 0) + 500));
}
function kbKlaarToon(){
  if (current !== 'klembord') return;
  const k = kbKlaar();
  if (!k) { toast(t('Er staat niets meer klaar. Kies het opnieuw in de wachtwoordmanager.')); return; }
  kbRender();
  const kaart = $('#kb-klaar'); if (kaart && !kaart.hidden) kaart.scrollIntoView({ block: 'nearest' });
}
function kbKlaarWeg(){ kbKlaarVergeet(); kbRender(); toast(t('Niet verstuurd')); }
function kbKlaarStuur(){
  const st = kbLees(), k = kbKlaar();
  if (!k) { toast(t('Er staat niets meer klaar. Kies het opnieuw in de wachtwoordmanager.')); kbRender(); return; }
  if (!st.actief || !st.verbonden) { toast(t('Nog niet verbonden met de pagina.')); kbRender(); return; }
  const code = st.controle ? t('Staat controlecode {code} op de pagina? Alleen dan gaat het naar je eigen browser.', { code: st.controle }) : t('Controleer of de pagina op je eigen computer openstaat.');
  const tweede = st.paginas > 1 ? ' ' + t('Let op: nog een apparaat doet mee met deze sessie.') : '';
  askConfirm(t('Naar de browser sturen?'), code + tweede, t('Versturen'), () => {
    const r = rdJson(Android.klembordKlaarStuur(), {}) || {};
    if (r.ok) { toast(t('Verstuurd naar de browser')); uiTab('#kb-tabs', 'uit'); }
    else toast(r.fout === 'niet-verbonden' ? t('Nog niet verbonden met de pagina.') : r.fout === 'geen-sessie' ? t('Er is geen verbinding meer.')
      : r.fout === 'te-lang' ? t('Te lang: hooguit 20.000 tekens per keer.') : t('Er staat niets meer klaar. Kies het opnieuw in de wachtwoordmanager.'));
    kbRender();
  });
}
