/* ---------- De speler: één voor radio en podcasts ----------
   Mini-balk onderaan op elk scherm; tikken of omhoog vegen opent hem op volledig scherm. De achtergrond krijgt de
   kleur van de hoes. Vegen op de hoes = volgende/vorige; Hierna = de wachtrij (podcasts) of je favorieten (radio). */
let plDescSig = null, plDescHeel = '';
let plIsOpen = false, plSeeking = false, plHint = null, plQueueSig = '', plQueue = [], plBarSwiped = 0;
const plColors = {}, plColorAsked = {};

const PL_IC = {
  play: '<svg viewBox="0 0 24 24" width="100%" height="100%" fill="currentColor" aria-hidden="true"><path d="M8 5.6v12.8a1 1 0 0 0 1.52.85l10.2-6.4a1 1 0 0 0 0-1.7L9.52 4.75A1 1 0 0 0 8 5.6z"/></svg>',
  pause: '<svg viewBox="0 0 24 24" width="100%" height="100%" fill="currentColor" aria-hidden="true"><rect x="6" y="5" width="4.2" height="14" rx="1.3"/><rect x="13.8" y="5" width="4.2" height="14" rx="1.3"/></svg>',
  next: '<svg viewBox="0 0 24 24" width="26" height="26" fill="currentColor" aria-hidden="true"><path d="M5.5 6.3v11.4a1 1 0 0 0 1.55.83l8.2-5.7a1 1 0 0 0 0-1.66l-8.2-5.7A1 1 0 0 0 5.5 6.3z"/><rect x="16.6" y="5.5" width="2.6" height="13" rx="1.1"/></svg>',
  prev: '<svg viewBox="0 0 24 24" width="26" height="26" fill="currentColor" aria-hidden="true"><path d="M18.5 6.3v11.4a1 1 0 0 1-1.55.83l-8.2-5.7a1 1 0 0 1 0-1.66l8.2-5.7a1 1 0 0 1 1.55.83z"/><rect x="4.8" y="5.5" width="2.6" height="13" rx="1.1"/></svg>',
  back: n => '<svg viewBox="0 0 24 24" width="30" height="30" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4.5 12a7.5 7.5 0 1 0 2.2-5.3"/><path d="M6.7 2.8v3.9h3.9"/><text x="12" y="15.3" font-size="7.4" font-weight="700" text-anchor="middle" fill="currentColor" stroke="none" font-family="system-ui,sans-serif">' + n + '</text></svg>',
  fwd: n => '<svg viewBox="0 0 24 24" width="30" height="30" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19.5 12a7.5 7.5 0 1 1-2.2-5.3"/><path d="M17.3 2.8v3.9h-3.9"/><text x="12" y="15.3" font-size="7.4" font-weight="700" text-anchor="middle" fill="currentColor" stroke="none" font-family="system-ui,sans-serif">' + n + '</text></svg>',
  close: '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><path d="M6.5 6.5l11 11M17.5 6.5l-11 11"/></svg>',
  star: on => '<svg viewBox="0 0 24 24" width="26" height="26" fill="' + (on ? 'currentColor' : 'none') + '" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true"><path d="M12 3.2l2.7 5.6 6.1.8-4.5 4.2 1.1 6.1L12 17l-5.4 2.9 1.1-6.1-4.5-4.2 6.1-.8z"/></svg>'
};

function plSetText(el, tt){ tt = tt == null ? '' : String(tt); if (el.textContent !== tt) el.textContent = tt; }
function plSetHtml(el, h){ if (el._h !== h) { el._h = h; el.innerHTML = h; } }

/* Een afgelopen aflevering gaat na PL_AF_MS uit de balk (wens van Rene, 05-12-2026: wat af is hoeft niet te blijven staan);
   een gepauzeerde of van buiten de app gestopte blijft staan. Is de grote speler open, dan pas bij het sluiten. */
const PL_AF_MS = 6000;
let plAf = null;
function plAfWeg(){
  const e = pcSt && pcSt.status === 'ended' && pcSt.ep;
  if (!e) { plAf = null; return false; }
  const k = e.key || e.url;
  if (!plAf || plAf.k !== k) plAf = { k, t: Date.now() };
  return !plIsOpen && Date.now() - plAf.t >= PL_AF_MS;
}
/* Wat er nu in de speler hoort: wat net gestart is (even), anders wat de app zegt, anders wat er is. */
function plSrc(){
  const radioHas = !!(rdState && (rdState.station) && rdState.status && rdState.status !== 'stopped');
  const podHas = !!(pcSt && pcSt.ep && pcSt.ep.url && pcSt.status !== 'stopped' && !plAfWeg());
  let want = plHint && Date.now() - plHint.t < 4000 ? plHint.src : (Android.playerSrc() || '');
  if (want === 'radio' && radioHas) return 'radio';
  if (want === 'podcast' && podHas) return 'podcast';
  return podHas ? 'podcast' : radioHas ? 'radio' : '';
}
function plHintSrc(src){ plHint = { src, t: Date.now() }; }

/* Speelt het op een Chromecast? Dan komt alles van daar. */
let plCast = {}, plCastErr = '', plCastHint = null;
function plCastPoll(){
  plCast = rdJson(Android.castState(), {});
  // Na een verbroken verbinding: één keer melden (per sessie) en terug naar de telefoon
  if (!plCast.active && plCast.id) { const k = plCast.id + '|' + (plCast.error || ''); if (plCast.error && k !== plCastErr) { plCastErr = k; toast(plCast.error); } Android.castForget(); }
  // Net op ▶/❚❚ getikt: dat even laten zien tot de Chromecast het bevestigt
  if (plCast.active && plCastHint && Date.now() - plCastHint.t < 1500) plCast.playing = plCastHint.playing;
  return plCast;
}
function plModel(){
  if (piAan) return piModel(); // Speler indelen: de speler met een podcast erin, ook als er niets speelt
  if (plVb && plIsOpen) return plVbModel(); // een klaargezette aflevering (nog niet afgespeeld)
  return plEcht();
}
/* Wat er echt speelt (of klaarstaat in de app), los van een klaargezette aflevering */
function plEcht(){
  const cs = plCast;
  if (cs.active) {
    const status = cs.status === 'connecting' ? 'connecting' : cs.status;
    const radio = cs.src === 'radio', st = cs.station || {};
    return { src: cs.src, status, playing: !!cs.playing, key: cs.key, title: cs.title || '', sub: cs.sub || '', kind: radio ? 'Radio' : 'Podcast',
      from: radio ? (st.name || 'Radio') : ((cs.pod && cs.pod.title) || 'Podcast'), art: pcImg(cs.art), ini: radio ? String(st.name || '?').replace(/[^A-Za-z0-9]/g, '').slice(0, 2).toUpperCase() || '♪' : '🎧',
      pos: +cs.pos || 0, dur: +cs.dur || 0, error: cs.error, sleepAt: +cs.sleepAt || 0, sleepEnd: !!cs.sleepEnd, speed: cs.rate || 1,
      desc: (cs.ep && cs.ep.desc) || '', station: st, cast: cs.device, volume: cs.volume, pod: radio ? null : cs.pod, ep: radio ? null : cs.ep };
  }
  const src = plSrc();
  if (src === 'podcast') {
    const s = pcSt, e = s.ep || {}, p = s.pod || {}, status = s.status === 'idle' ? 'paused' : s.status;
    return { src, status, playing: status === 'playing' || status === 'connecting', key: e.key, title: e.title || 'Aflevering', sub: p.title || '',
      kind: 'Podcast', from: p.title || 'Podcast', art: pcImg(e.image) || pcImg(p.image), ini: '🎧', pos: +s.pos || 0, dur: +s.dur || 0,
      error: s.error, sleepAt: +s.sleepAt || 0, sleepEnd: !!s.sleepEnd, sleepWacht: +s.sleepWacht || 0, speed: s.speed || 1, desc: e.desc || '', buffering: !!s.buffering, pod: s.pod, ep: s.ep, bellen: !!s.bellen,
      herhaal: !!s.herhaal, herhaalKeuze: s.herhaalKeuze || null, sleepHerhaal: !!s.sleepHerhaal };
  }
  if (src === 'radio') {
    const s = rdState, st = s.station || {}, inf = s.info || {}, status = s.status || 'stopped';
    const song = status === 'playing' ? (inf.song || s.title || '') : '';
    const sub = status === 'connecting' ? t('Verbinden…') : status === 'paused' ? t('Gepauzeerd') + ' · ' + (st.name || '') : status === 'error' ? t(s.error || 'Zender niet te bereiken')
      : song ? [inf.song ? inf.artist : '', st.name].filter(Boolean).join(' · ') : (inf.desc || inf.genre || 'Live');
    const ini = String(st.name || '?').replace(/[^A-Za-z0-9]/g, '').slice(0, 2).toUpperCase() || '♪';
    return { src, status, playing: status === 'playing' || status === 'connecting', key: st.url, title: song || st.name || 'Radio', sub,
      kind: 'Radio', from: st.name || 'Radio', art: pcImg(st.logo), ini, shift: s.shift, error: s.error, sleepAt: +s.sleepAt || 0, sleepEnd: false, station: st, bellen: !!s.bellen };
  }
  return null;
}

/* Kleur uit de hoes (de app rekent die uit); zonder plaatje een vaste kleur bij de naam. */
function plHashColor(s){ let h = 0; s = String(s || ''); for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) | 0; return 'hsl(' + (Math.abs(h) % 360) + ',42%,30%)'; }
function plColorFor(m){
  if (m.art) {
    if (plColors[m.art]) return plColors[m.art];
    if (!plColorAsked[m.art]) { plColorAsked[m.art] = 1; Android.playerArt(m.art); }
  }
  return plHashColor(m.from + '|' + (m.src === 'podcast' ? '' : m.title));
}
window.onPlayerArt = function(r){
  if (!r || !r.url) return;
  const ok = /^#[0-9a-f]{6}$/i.test(r.color || '');
  plColors[r.url] = ok ? r.color : plHashColor(r.url);
  if (!ok) setTimeout(() => { delete plColors[r.url]; delete plColorAsked[r.url]; }, 120000); // geen netwerk? straks nog eens
  plArtKlaar(r.url, ok);
  plRender();
};

/* Hoesjes in de speler komen uit de eigen cache van de app (verkleind tot hooguit 1024 px, op de telefoon bewaard):
   meteen te zien, weinig data, snel te tekenen. Heeft de app hem nog niet, dan haalt die hem op (dezelfde vraag als
   voor de kleur, één keer downloaden) en daarna nog eens; lukt dat niet, dan het adres zelf. Een oudere app zonder
   die cache: meteen het adres zelf. */
function plArtLokaal(u, opnieuw){ return u && typeof Android.artLokaal === 'function' && Android.artLokaal() === '1' ? '/art?' + (opnieuw ? 'n=2&' : '') + 'u=' + encodeURIComponent(u) : ''; }
const plArtWachters = {};
function plArtWacht(url, cb){
  let w = plArtWachters[url];
  // Geen antwoord binnen 16 s (de app wacht zelf hooguit 15 s op internet): het adres zelf
  if (!w) { w = plArtWachters[url] = { cbs: [], t: setTimeout(() => plArtKlaar(url, false), 16000) }; if (!(plColorAsked[url] && !plColors[url])) Android.playerArt(url); } // loopt de vraag voor de kleur nog, dan komt het antwoord daarvan
  w.cbs.push(cb);
}
function plArtKlaar(url, ok){ const w = plArtWachters[url]; if (!w) return; delete plArtWachters[url]; clearTimeout(w.t); w.cbs.forEach(f => f(ok)); }
function plArtFallback(el,initials){
  if(initials==='🎧'||initials==='♪')el.innerHTML=uiIcon(initials==='🎧'?'headphones':'radio');else el.textContent=initials;
}
function plSetArt(el, m){
  const k = (m.art || '') + '|' + m.ini;
  if (el.dataset.k === k) return;
  el.dataset.k = k;
  if (!m.art) { plArtFallback(el, m.ini); el.classList.add('ini'); return; }
  // Met DOM in plaats van een HTML-tekst: Chromium's vooruitlezer zag zo'n tekst in een groot script soms aan voor een echt plaatje.
  // Pas tonen als het plaatje klaar is (geladen en uitgepakt): geen flitsende hoes. Duurt het langer dan even, dan
  // eerst het pictogram (niet de hoes van het vorige nummer bij de nieuwe titel).
  // Een late fout of een laat plaatje van een vorig nummer mag de hoes van het huidige niet vervangen.
  const nu = () => el.dataset.k === k;
  let getoond = false;
  setTimeout(() => { if (nu() && !getoond) { plArtFallback(el, m.ini); el.classList.add('ini'); } }, 350);
  const laad = (src, fout) => {
    const img = document.createElement('img'); img.alt = ''; img.decoding = 'async';
    const toon = () => { if (!nu()) return; getoond = true; el.textContent = ''; el.appendChild(img); el.classList.remove('ini'); };
    const mis = () => { if (nu()) fout(); };
    if (img.decode) { img.src = src; img.decode().then(toon, mis); } else { img.onload = toon; img.onerror = mis; img.src = src; }
  };
  const zelf = () => laad(m.art, () => { plArtFallback(el, m.ini); el.classList.add('ini'); });
  const lokaal = plArtLokaal(m.art);
  if (!lokaal) { zelf(); return; }
  laad(lokaal, () => plArtWacht(m.art, ok => { if (!nu()) return; if (ok) laad(plArtLokaal(m.art, true), zelf); else zelf(); }));
}

/** Volumeschuif in de grote speler: van de Chromecast tijdens casten, anders van de telefoon (met Fijner volume in de
 *  fijne stappen, zoals de knoppen). Toont het niveau live en laat stapjes en instellingen direct regelen. */
let plVolBezig = 0, plVolVoorDemp = 0, plVolMaxCap = 100;
function plVolToonGet(){ const v = store.get('plVolToon', 'pct'); return ['pct', 'stap', 'beide', 'uit'].includes(v) ? v : 'pct'; }
function plVolKnopGet(){ return store.get('plVolKnop', '1') !== '0'; }
function plVolToonNaam(w){
  return w === 'stap' ? t('Stappen') : w === 'beide' ? t('Procenten en stappen') : w === 'uit' ? t('Niet tonen') : t('Procenten');
}
function plVolTekst(n, max, wijze, isCast){
  if (wijze === 'uit') return '';
  const pct = Math.round(n / (max || 1) * 100);
  if (isCast || wijze === 'pct') return fmtNum(pct) + '%';
  if (wijze === 'stap') return fmtNum(n) + '/' + fmtNum(max);
  return fmtNum(pct) + '% · ' + fmtNum(n) + '/' + fmtNum(max);
}
function plVolTxt(r, m){
  const n = +r.value, max = +r.max || 1, pct = Math.round(n / max * 100);
  r.setAttribute('aria-valuetext', t('Volume {p}%', { p: fmtNum(pct) }));
  const v = $('#pl-vval'); if (!v) return;
  const wijze = plVolToonGet();
  v.hidden = wijze === 'uit';
  if (!v.hidden) {
    const txt = plVolTekst(n, max, wijze, !!(m && m.cast));
    if (v.textContent !== txt) v.textContent = txt;
    v.setAttribute('aria-label', t('Volume {p}%. Tik voor volume-instellingen', { p: fmtNum(pct) }));
  }
}
function plVolRender(m){
  const w = $('#pl-volwrap'), r = $('#pl-vol');
  const knop = plVolKnopGet();
  const dn = $('#pl-vdown'), up = $('#pl-vup');
  if (dn) dn.disabled = !knop;
  if (up) up.disabled = !knop;
  if (m && m.cast) {
    w.style.display = m.volume >= 0 ? '' : 'none';
    r.max = 20; r.setAttribute('aria-label', t('Volume van de Chromecast'));
    if (m.volume >= 0 && document.activeElement !== r) r.value = Math.round(m.volume * 20);
    plVolTxt(r, m);
    return;
  }
  const v = typeof Android.telefoonVolume === 'function' ? rdJson(Android.telefoonVolume(), {}) : {};
  w.style.display = v.max > 0 ? '' : 'none';
  if (!(v.max > 0)) return;
  plVolMaxCap = v.maxPct > 0 ? v.maxPct : 100;
  r.setAttribute('aria-label', t('Volume'));
  if (Date.now() - plVolBezig > 1200) { r.max = v.max; r.value = v.n; } // niet terugspringen terwijl je schuift
  plVolTxt(r, m);
}
function plVol(klaar){
  const r = $('#pl-vol'), m = plModel();
  if (!(m && m.cast) && plVolMaxCap < 100) {
    const cap = Math.max(1, Math.round((+r.max || 1) * plVolMaxCap / 100));
    if (+r.value > cap) r.value = cap;
  }
  plVolTxt(r, m);
  if (m && m.cast) { if (klaar) Android.castVolume(r.value / 20); return; }
  plVolBezig = Date.now();
  // Met de schaal erbij: is die intussen anders (Fijner volume net uit), dan rekent Java om in plaats van ineens harder
  if (typeof Android.telefoonVolumeZet === 'function') Android.telefoonVolumeZet(+r.value, +r.max, !!klaar); // meteen: je hoort het tijdens het schuiven
}
function plVolStap(dir){
  if (!plVolKnopGet()) return;
  const r = $('#pl-vol'), m = plModel();
  const d = dir > 0 ? 1 : -1;
  if (m && m.cast) {
    const nx = Math.max(0, Math.min(20, (+r.value | 0) + d));
    r.value = nx; plVolTxt(r, m); Android.castVolume(nx / 20); return;
  }
  if (typeof Android.telefoonVolumeStap === 'function') {
    plVolBezig = 0;
    Android.telefoonVolumeStap(d);
    return;
  }
  const max = +r.max || 1;
  r.value = Math.max(0, Math.min(max, (+r.value | 0) + d));
  plVol(true);
}
function plVolHerstelDoel(max, isCast){
  const fractie = plVolVoorDemp > 0 ? plVolVoorDemp : 0.25;
  let doel = Math.max(1, Math.min(max, Math.round(fractie * max)));
  if (!isCast && plVolMaxCap < 100) doel = Math.min(doel, Math.max(1, Math.round(max * plVolMaxCap / 100)));
  return doel;
}
function plVolDemp(demp){
  const r = $('#pl-vol'), m = plModel();
  const max = +r.max || 1, cur = +r.value | 0;
  if (demp) {
    if (cur > 0) plVolVoorDemp = Math.min(1, cur / max);
    r.value = 0;
  } else {
    r.value = plVolHerstelDoel(max, !!(m && m.cast));
  }
  plVol(true);
  if (m && m.cast) plRender();
}
function plNaarPodVolume(){ plClose(); jumpTo('podsetvolume'); }
function plPodVolAct(){
  if (typeof soloOk === 'function' && !soloOk('podsetvolume')) return null;
  return [t('Alle volume-instellingen'), () => plNaarPodVolume(), 'settings'];
}
function plVolMenu(){
  const r = $('#pl-vol'), m = plModel(); if (!r) return;
  const cur = +r.value | 0, max = +r.max || 1, pct = Math.round(cur / max * 100), isCast = !!(m && m.cast);
  const sub = isCast ? t('Nu {p}% op {apparaat}', { p: fmtNum(pct), apparaat: m.cast })
    : t('Nu {p}% ({n} van {max})', { p: fmtNum(pct), n: fmtNum(cur), max: fmtNum(max) });
  const acts = [];
  if (cur > 0) acts.push([t('Dempen (stil)'), () => plVolDemp(true), 'volume']);
  else acts.push([t('Geluid weer aan ({p}%)', { p: fmtNum(Math.round(plVolHerstelDoel(max, isCast) / max * 100)) }), () => plVolDemp(false), 'volume-high']);
  if (!isCast && typeof fvInfo === 'function') {
    const i = fvInfo();
    if (i && i.aan && typeof Android.fijnVolumeOpties === 'function') {
      acts.push([t('Stap per druk'), () => setTimeout(plVolStapKies, 0), 'volume-high', { stand: fvStapKort(i.stapPct) }]);
    }
    acts.push([t('Weergave van niveau'), () => setTimeout(plVolToonKies, 0), 'eye', { stand: plVolToonNaam(plVolToonGet()) }]);
    const inst = plPodVolAct(); if (inst) acts.push(inst);
  }
  openSheet(t('Volume'), sub, acts);
}
function plVolStapKies(){
  const i = typeof fvInfo === 'function' ? fvInfo() : null; if (!i) return;
  const nu = i.stapPct == null ? 0 : i.stapPct;
  const keuzes = [0, 1, 2, 3, 5, 7, 10, 15, 20];
  const acts = keuzes.map(p => [(nu === p ? '✓ ' : '') + (p === 0 ? t('Hoorbaar (±1 dB)') : t('{p}% per druk', { p: fmtNum(p) })), () => {
    Android.fijnVolumeOpties(JSON.stringify({ stapPct: p }));
    if (typeof fvRender === 'function') { fvRender('ps'); fvRender('sv'); }
    toast(p === 0 ? t('Stap per druk: hoorbaar (±1 dB)') : t('Stap per druk: {p}%', { p: fmtNum(p) }));
  }]);
  openSheet(t('Stap per druk'), t('Hoeveel het volume verandert bij één druk op de volumeknop'), acts);
}
function plVolToonKies(){
  const nu = plVolToonGet();
  const keuzes = [['pct', t('Procenten')], ['stap', t('Stappen')], ['beide', t('Procenten en stappen')], ['uit', t('Niet tonen')]];
  const acts = keuzes.map(([k, l]) => [(nu === k ? '✓ ' : '') + l, () => {
    store.set('plVolToon', k);
    plVolTxt($('#pl-vol'), plModel());
    if (typeof psPlVolRender === 'function') psPlVolRender();
  }]);
  openSheet(t('Volumeniveau in de speler'), t('Hoe het volume naast de schuif staat'), acts);
}

function plRender(){
  plCastPoll();
  const m = plModel(), bar = $('#plbar');
  const showBar = !!m && !plIsOpen;
  bar.style.display = showBar ? 'flex' : 'none';
  document.body.classList.toggle('has-plbar', showBar);
  if (!m) { if (plIsOpen) plClose(); return; }
  const col = plColorFor(m);
  bar.style.setProperty('--pl', col); $('#player').style.setProperty('--pl', col);
  if (plIsOpen) bars();
  // Mini-balk
  plSetArt($('#plbar-art'), m);
  plSetText($('#plbar-t'), m.title);
  plSetText($('#plbar-s'), m.status === 'error' ? (m.error || 'Fout') : m.cast ? m.cast + (m.sub && !/^Op /.test(m.sub) ? ' · ' + m.sub : '') : m.sub || m.from);
  const pp = m.playing ? 'pause' : 'play', ppLabel = m.playing ? 'Pauze' : 'Afspelen';
  for (const b of [$('#plbar-pp'), $('#pl-pp')]) { plSetHtml(b, PL_IC[pp]); if (b.getAttribute('aria-label') !== ppLabel) b.setAttribute('aria-label', ppLabel); }
  plSetHtml($('#plbar-next'), PL_IC.next);
  plSetHtml($('#plbar-x'), PL_IC.close);
  $('#plbar-next').setAttribute('aria-label', m.src === 'radio' ? 'Volgende zender' : 'Volgende aflevering');
  $('#plbar-open').setAttribute('aria-label', t('Speler openen: {titel}', { titel: m.title + (m.sub ? ', ' + m.sub : '') }));
  const pct = m.src === 'podcast' && m.dur > 0 ? Math.min(100, m.pos / m.dur * 100) : 0;
  $('#plbar-prog').style.width = pct.toFixed(2) + '%';
  $('#plbar-prog').parentNode.style.visibility = m.src === 'podcast' ? 'visible' : 'hidden'; // radio: live, geen voortgang
  plSetArt($('#pl-art'), m); // ook als de speler dicht is: dan staat de hoes al klaar als je hem opent
  if (!plIsOpen) return;
  piPas(m); // de indeling van Rene (podcast) of de vaste (radio)

  // Volledig scherm
  plSetText($('#pl-kind'), m.src === 'podcast' ? 'Podcast' : 'Radio');
  plSetText($('#pl-from'), m.from);
  $('#pl-cover').setAttribute('aria-label', t(m.src === 'radio' ? 'Hoes van {titel}. Veeg naar links voor de volgende zender, naar rechts voor de vorige.' : 'Hoes van {titel}. Veeg naar links voor de volgende aflevering, naar rechts voor de vorige.', { titel: m.title }));
  plSetText($('#pl-title'), m.title);
  plSetText($('#pl-sub'), m.sub);
  { // Waar de titel, de naam en de soort heen gaan (alleen als uitleg: de naam van de knop blijft de titel zelf)
    const dt = plDoel(m, 'titel'), db = plDoel(m, 'bron'), dk = plDoel(m, 'tool');
    const uitleg = (d, eigen) => !d ? '' : d.scherm === 'radio' ? t('Naar Radio') : d.scherm === 'podcasts' ? t('Naar Podcasts') : eigen;
    plSetText($('#pl-title-h'), uitleg(dt, t('Tonen tussen de afleveringen')));
    plSetText($('#pl-sub-h'), uitleg(db, t('Naar de podcast')));
    plSetText($('#pl-kind-h'), uitleg(dk, ''));
    [['#pl-titleb', dt], ['#pl-subb', db], ['#pl-kind', dk], ['#pl-from', db]].forEach(([id, d]) => { const el = $(id); if (d) el.removeAttribute('aria-disabled'); else el.setAttribute('aria-disabled', 'true'); });
  }
  $('#pl-sub').classList.toggle('bad', m.status === 'error');
  { // Datum en duur van de aflevering (zoals in de lijst), ook als hij alleen klaarstaat
    const e = m.src === 'podcast' ? m.ep : null, meta = $('#pl-epmeta');
    const tekst = !e ? '' : [typeof pcDate === 'function' ? pcDate(e.date) : '', +e.dur ? fmtMin(e.dur / 60) : '', e.done ? t('✓ beluisterd') : ''].filter(Boolean).join(' · ');
    if (meta.textContent !== tekst) meta.textContent = tekst;
    meta.hidden = !tekst;
  }
  const fav = $('#pl-fav');
  fav.style.visibility = m.src === 'radio' ? 'visible' : 'hidden';
  if (m.src === 'radio') { const on = rdIsFav(m.station); plSetHtml(fav, PL_IC.star(on)); fav.setAttribute('aria-label', on ? 'Uit favorieten' : 'Bij favorieten'); fav.classList.toggle('on', on); }

  // Plek: podcast = aflevering; radio = de buffer (terugspoelen), anders "live"
  const sh = m.src === 'radio' && m.shift && m.status !== 'stopped' ? m.shift : null;
  const behind = sh ? +sh.behind || 0 : 0, atLive = !sh || behind <= 8;
  const seekable = m.src === 'podcast' ? m.dur > 0 : !!sh;
  $('#pl-seekwrap').style.display = m.src === 'podcast' || sh ? '' : 'none';
  $('#pl-livebadge').style.display = m.src === 'radio' && !sh ? '' : 'none';
  $('#pl-livebadge').classList.toggle('on', m.playing);
  const seek = $('#pl-seek');
  seek.disabled = !seekable; // ook klaargezet: eerst de plek kiezen, dan ▶
  if (!plSeeking) {
    if (m.src === 'podcast') {
      seek.value = m.dur > 0 ? Math.round(m.pos / m.dur * 1000) : 0;
      plSetText($('#pl-pos'), fmtClock(m.pos));
      plSetText($('#pl-left'), m.dur > 0 ? '−' + fmtClock(m.dur - m.pos) : '');
      seek.setAttribute('aria-label', 'Plek in de aflevering');
    } else if (sh) {
      const total = Math.max(1, (+sh.back || 0) + behind);
      seek.value = Math.round((+sh.back || 0) / total * 1000);
      plSetText($('#pl-pos'), '−' + fmtBehind(total));
      plSetText($('#pl-left'), atLive ? 'Live' : '−' + fmtBehind(behind));
      seek.setAttribute('aria-label', 'Plek in de buffer (terugspoelen)');
    }
  }
  $('#pl-left').classList.toggle('live', m.src === 'radio' && atLive);
  plSetText($('#pl-state'), m.voorbeeld ? '' : m.status === 'connecting' ? 'Laden…' : m.buffering ? t('Bufferen…') : m.status === 'error' && m.src === 'podcast' ? (m.error || 'Fout') : m.status === 'ended' ? 'Afgelopen' : '');
  $('#pl-state').classList.toggle('bad', m.status === 'error');

  // Knoppen
  const back = $('#pl-back'), fwd = $('#pl-fwd');
  if (m.src === 'podcast') {
    const sp = pcSpoel();
    plSetHtml(back, PL_IC.back(sp.terug)); back.setAttribute('aria-label', tn(sp.terug, '{n} seconde terug', '{n} seconden terug'));
    plSetHtml(fwd, PL_IC.fwd(sp.vooruit)); fwd.setAttribute('aria-label', tn(sp.vooruit, '{n} seconde vooruit', '{n} seconden vooruit'));
    back.style.visibility = fwd.style.visibility = m.voorbeeld ? 'hidden' : 'visible'; back.disabled = fwd.disabled = !!m.voorbeeld;
  } else {
    plSetHtml(back, PL_IC.back(30)); back.setAttribute('aria-label', '30 seconden terug');
    plSetHtml(fwd, PL_IC.fwd(30)); fwd.setAttribute('aria-label', '30 seconden vooruit');
    back.style.visibility = fwd.style.visibility = sh ? 'visible' : 'hidden';
    back.disabled = !sh; fwd.disabled = !sh || atLive;
  }
  plSetHtml($('#pl-prev'), PL_IC.prev); plSetHtml($('#pl-next'), PL_IC.next);
  $('#pl-prev').setAttribute('aria-label', m.src === 'radio' ? 'Vorige zender' : 'Vorige aflevering (wat hiervoor speelde)');
  $('#pl-next').setAttribute('aria-label', m.src === 'radio' ? 'Volgende zender' : 'Volgende aflevering');
  $('#pl-prev').style.visibility = $('#pl-next').style.visibility = m.voorbeeld ? 'hidden' : ''; // klaargezet: eerst afspelen

  piKnoppen(m);

  // Waar het speelt
  $('#pl-castbar').style.display = m.cast ? '' : 'none';
  if (m.cast) plSetText($('#pl-castbar'), t('Speelt op {apparaat}', { apparaat: m.cast }));
  const waar = m.cast ? String(m.cast) : t('Deze telefoon');
  plSetText($('#pl-out-l'), waar); $('#pl-out').dataset.icon = m.cast ? 'cast' : 'volume';
  $('#pl-out').setAttribute('aria-label', t('Waar speelt het? Nu: {waar}', { waar }));
  $('#pl-out').classList.toggle('on', !!m.cast);
  plVolRender(m);
  // Opties
  $('#pl-speed').style.display = m.src === 'podcast' ? '' : 'none';
  const snel = pcSpeedTxt(m.speed);
  plSetText($('#pl-speed-v'), snel); $('#pl-speed').setAttribute('aria-label', t('Afspeelsnelheid {snelheid}', { snelheid: snel }));
  // Herhalen: altijd bij een podcast (ook klaargezet of losgelaten), niet bij de radio, een Chromecast of een oudere app
  const her = $('#pl-herhaal'), herKeuze = plHerKan();
  her.hidden = m.src !== 'podcast' || !!m.cast || typeof Android.podHerhaal !== 'function' || (!herKeuze && (!!m.voorbeeld || (pcSt && pcSt.status === 'idle') || m.status === 'stopped'));
  const herAan = plHerBij(m);
  her.classList.toggle('on', herAan); her.setAttribute('aria-pressed', herAan ? 'true' : 'false');
  plSetText($('#pl-herhaal-l'), herAan && herKeuze ? plHerKort(m.herhaalKeuze) : t('Herhalen'));
  her.setAttribute('aria-label', herAan && herKeuze ? t('Herhalen: {wat}', { wat: plHerLang(m.herhaalKeuze) }) : t('Herhalen'));
  $('#pl-golive').style.display = sh && !atLive ? '' : 'none';
  $('#pl-stop').style.display = m.voorbeeld ? 'none' : ''; // klaargezet: Stop zou wat er echt speelt stoppen
  // Slaaptimer: de stand staat onder het maantje (nog … min, of na deze aflevering); de tijd zelf in het venster
  const sl = $('#pl-sleep');
  // Gezet terwijl er nog niets speelde (sleepWacht): de gekozen tijd, die begint zodra er iets speelt
  const wacht = !m.sleepAt && !m.sleepEnd ? +m.sleepWacht || 0 : 0;
  const rest = m.sleepAt ? Math.max(0, Math.round((m.sleepAt - Date.now()) / 6e4)) : Math.max(0, wacht);
  const kort = rest >= 60 ? Math.floor(rest / 60) + ' ' + t('u') + ' ' + String(rest % 60).padStart(2, '0') : rest + ' min'; // kort: past onder het maantje
  plSetText($('#pl-sleep-l'), m.sleepAt ? t('nog {duur}', { duur: kort }) : m.sleepEnd || wacht === -1 ? t('na aflevering') : wacht > 0 ? kort : t('Slaaptimer'));
  sl.setAttribute('aria-label', m.sleepAt ? t('Slaaptimer, nog {duur}, stopt om {tijd}', { duur: fmtMin(rest), tijd: fmtTime(m.sleepAt, { hour: '2-digit', minute: '2-digit' }) })
    : m.sleepEnd ? t('Slaaptimer, na aflevering: stopt aan het einde van deze aflevering')
    : wacht > 0 ? t('Slaaptimer, {duur}: begint als je afspeelt', { duur: fmtMin(rest) })
    : wacht === -1 ? t('Slaaptimer, na aflevering: begint als je afspeelt') : t('Slaaptimer'));
  sl.classList.toggle('on', !!(m.sleepAt || m.sleepEnd || wacht));

  // Extra's
  $('#pl-radio').style.display = m.src === 'radio' && !m.cast ? '' : 'none';
  if (m.src === 'radio') { $('#rd-rec').disabled = m.status !== 'playing'; }
  if (typeof gdSpeler === 'function') gdSpeler(m); // de gids van de zender (08b-radiogids.js)
  // Over deze aflevering: de hele beschrijving (eens per aflevering opgehaald, niet bij elke tik van de klok)
  const epNu = m.src === 'podcast' ? m.ep : null; // ook tijdens casten: de aflevering van de speler zelf
  const descSig = epNu ? (epNu.key || '') + '|' + (m.desc || '').length : '';
  if (descSig !== plDescSig) {
    plDescSig = descSig;
    plDescHeel = epNu && typeof pcEpHeel === 'function' ? pcEpHeel(Object.assign({}, epNu, { desc: m.desc || epNu.desc }), m.pod || {}) : (m.desc || '');
    if (plDescHeel && typeof pcEpDesc === 'function') pcEpDesc($('#pl-desc'), plDescHeel);
  }
  $('#pl-about').style.display = m.src === 'podcast' && plDescHeel ? '' : 'none';
  plRenderQueue(m);
}

/* Hierna: podcasts = wachtrij; radio = favorieten (tik = die zender) */
function plRenderQueue(m, force){
  // Bij podcasts ook de slaaptimer: die bepaalt of er daarna vanzelf iets komt
  const sig = m.src + '|' + m.key + '|' + (m.src === 'radio' ? JSON.stringify(rdFavs.map(f => f.url)) : (m.sleepAt > 0) + '|' + !!m.sleepEnd + '|' + plHerhaaltNu(m) + '|' + JSON.stringify(m.herhaalKeuze || null));
  if (!force && sig === plQueueSig) return;
  plQueueSig = sig;
  const box = $('#pl-queue');
  const qhead = $('#pl-qtitle') ? $('#pl-qtitle').closest('.pl-qhead') : null, qcard = box.closest('.pl-queue');
  if (qhead) qhead.style.display = '';
  if (qcard) qcard.style.display = '';
  if (m.voorbeeld) { if (qcard) qcard.style.display = 'none'; return; } // klaargezet: Hierna hoort bij wat er speelt
  if (m.src === 'podcast') {
    plQueue = rdJson(Android.podQueue(), []);
    plSetText($('#pl-qtitle'), 'Hierna');
    $('#pl-qclear').style.display = plQueue.length > 1 ? '' : 'none';
    box.innerHTML = plQueue.map((r, i) => {
      const e = r.ep || {}, p = r.pod || {};
      return '<div class="pl-qrow"><button class="pl-qb" onclick="plQueueTik(' + i + ')">' + pcArt(e.image || p.image) +
        '<span class="pltxt"><b translate="no">' + esc(e.title || t('Aflevering')) + '</b><small><span translate="no">' + esc(p.title || '') + '</span>' + (e.dur ? ' · ' + esc(fmtMin(e.dur / 60)) : '') + '</small></span></button>' +
        '<button class="pl-ic" onclick="plQueueMenu(' + i + ')" aria-label="' + t('Meer over {titel}', { titel: esc(e.title || t('aflevering')) }) + '"><svg width="22" height="22" viewBox="0 0 24 24" fill="currentColor"><circle cx="5" cy="12" r="2"/><circle cx="12" cy="12" r="2"/><circle cx="19" cy="12" r="2"/></svg></button></div>';
    }).join('');
    // Wat er vanzelf komt als Hierna leeg is (volgens Instellingen van Podcasts): als aflevering, zoals de rest van Hierna
    // Herhalen: deze aflevering komt eerst nog eens (vóór Hierna)
    const herNu = plHerhaaltNu(m);
    if (herNu) {
      const p = document.createElement('p'); p.className = 'pl-auto';
      const k = plHerBij(m) && m.herhaalKeuze ? m.herhaalKeuze : null;
      p.textContent = k && k.wijze === 'lus' ? t('Daarna speelt de volgende uit de lus van {n} afleveringen (Herhalen staat aan).', { n: (k.lus || []).length })
        : k && k.wijze === 'keer' ? tn(k.n, 'Deze aflevering begint daarna opnieuw (nog één keer).', 'Deze aflevering begint daarna opnieuw (nog {n} keer).')
        : plHerBij(m) ? t('Deze aflevering begint daarna opnieuw (Herhalen staat aan).') : t('Deze aflevering begint daarna opnieuw, tot de slaaptimer afloopt.');
      box.prepend(p);
    }
    const na = typeof psNa === 'function' ? psNa() : {}, auto = !herNu && !plQueue.length && na.next && na.next.via !== 'hierna' && na.next.ep ? na.next : null;
    plAuto = auto;
    if (auto) {
      const e = auto.ep, p = auto.pod || {}, rij = document.createElement('div');
      rij.className = 'pl-qrow pl-autorij';
      rij.innerHTML = '<button class="pl-qb" onclick="plAutoTik()">' + pcArt(e.image || p.image) +
        '<span class="pltxt"><b translate="no">' + esc(e.title || t('Aflevering')) + '</b><small><span translate="no">' + esc(p.title || '') + '</span>' + (p.title ? ' · ' : '') + esc(t('komt vanzelf')) + (e.dur ? ' · ' + esc(fmtMin(e.dur / 60)) : '') + '</small></span></button>';
      box.append(rij);
    } else if (na.nu === 'stop' && !herNu) {
      const p = document.createElement('p'); p.className = 'pl-auto';
      p.textContent = t('Na deze aflevering stopt de speler.');
      box.append(p);
    }
    // Eerder afgespeeld: terug naar wat er al gespeeld is, ook wat al beluisterd is (⏮ doet hetzelfde, stap voor stap)
    plEerder = typeof Android.podEerder === 'function' ? rdJson(Android.podEerder(), []).filter(r => r && r.ep && r.ep.key).slice(0, PL_EERDER_N) : [];
    if (plEerder.length) {
      const kop = document.createElement('h3'); kop.className = 'pl-qkop'; kop.textContent = t('Eerder afgespeeld'); box.append(kop);
      const lijst = document.createElement('div'); lijst.id = 'pl-eerder';
      lijst.innerHTML = plEerder.map((r, i) => {
        const e = r.ep, p = r.pod || {};
        return '<div class="pl-qrow"><button class="pl-qb" onclick="plEerderTik(' + i + ')">' + pcArt(e.image || p.image) +
          '<span class="pltxt"><b translate="no">' + esc(e.title || t('Aflevering')) + '</b><small><span translate="no">' + esc(p.title || '') + '</span>' + (r.done ? (p.title ? ' · ' : '') + esc(t('beluisterd')) : '') + '</small></span></button></div>';
      }).join('');
      box.append(lijst);
    }
    // Geen afleveringen in Hierna en niets wat vanzelf komt: het kopje 'Hierna' weg; staat er ook niets 'Eerder afgespeeld', de hele kaart weg
    const heeftHierna = plQueue.length || auto || na.nu === 'stop' || herNu;
    if (qhead) qhead.style.display = heeftHierna ? '' : 'none';
    if (qcard) qcard.style.display = (heeftHierna || plEerder.length) ? '' : 'none';
  } else {
    plSetText($('#pl-qtitle'), 'Je zenders');
    $('#pl-qclear').style.display = 'none';
    const cur = m.station && m.station.url;
    box.innerHTML = rdFavs.map((s, i) => '<div class="pl-qrow' + (s.url === cur ? ' cur' : '') + '"><button class="pl-qb" onclick="plFavPlay(' + i + ')"' + (s.url === cur ? ' aria-current="true"' : '') + '>' + rdLogo(s) +
      '<span class="pltxt"><b translate="no">' + esc(s.name) + '</b><small>' + (s.url === cur ? 'Speelt nu' : esc((s.tags || '').split(',').filter(Boolean).slice(0, 2).join(', '))) + '</small></span></button></div>').join('') ||
      '<p class="pl-empty">Tik op ☆ om zenders bij je favorieten te zetten; dan wissel je hier en met vegen op het logo snel tussen je zenders.</p>';
  }
}
/* Tikken op een rij in Hierna of Eerder afgespeeld: die aflevering klaarzetten in de speler, of meteen afspelen
   (instelling podTik, 46e-podcast-lezen.js). */
let plAuto = null;
function plRijTik(r, play){ if (typeof pcTikLees === 'function' && pcTikLees()) plVoorbeeld(r.ep, r.pod || {}); else play(); }
function plQueueTik(i){ const r = plQueue[i]; if (r) plRijTik(r, () => { plQueue = rdJson(Android.podQueue(), []); if (plQueue.some(x => x && x.ep && x.ep.key === r.ep.key)) plQueuePlay(i, r.ep.key); else pcPlayEp(r.ep, r.pod || {}, false); }); }
function plEerderTik(i){ const r = plEerder[i]; if (r) plRijTik(r, () => { pcPlayEp(r.ep, r.pod || {}); plQueueSig = ''; }); }
function plAutoTik(){ const r = plAuto; if (r) plRijTik(r, () => plAutoPlay(r)); }
function plAutoPlay(r){ r = r || plAuto; if (!r || !r.ep) return; pcPlayEp(r.ep, r.pod || {}, false); plQueueSig = ''; if (plIsOpen) plRender(); setTimeout(plTick, 400); }
/* Klaarzetten (instelling podTik 'lezen', wens van Rene 30-11-2026): een tik op een aflevering opent de speler met die
   aflevering, met de details en de beschrijving, maar speelt nog niet af. Wat er speelde, speelt door tot je op ▶ tikt.
   Alleen in de interface: plVb = {ep, pod, pos (ms, alleen tonen)}; weg zodra de speler dichtgaat of je afspeelt.
   Afspelen begint waar je was (de app weet dat zelf), of op de plek die Rene vooraf met de schuif koos (plVb.gekozen,
   wens van Rene 10-12-2026: eerst de plek kiezen, dan ▶; Java: podPlay met plek). De spoelknoppen pas als hij speelt. */
let plVb = null;
function plVoorbeeld(ep, pod){
  if (!ep) return;
  const echt = plEcht(), nu = !!(echt && echt.src === 'podcast' && echt.key === ep.key && echt.status !== 'stopped');
  if (typeof tsVerborgen === 'function' && tsVerborgen('podcasts')) { // extra ontgrendelen: eerst Podcasts, dan pas klaarzetten
    plVb = null;
    if (tsTool(current) !== 'podcasts') show('podcasts');
    if (tsWacht('podcasts')) ts.daarna = () => plVoorbeeld(ep, pod);
    return;
  }
  plVb = nu ? null : { ep: Object.assign({}, ep), pod: Object.assign({}, pod || {}), pos: ep.done ? 0 : Math.max(0, +ep.pos || 0), gekozen: false };
  plQueueSig = ''; plDescSig = null;
  if (plIsOpen) { $('#pl-scroll').scrollTop = 0; plRender(); setTimeout(plFocus, 30); } // de rij die je aantikte is weg
  else plOpen();
  const ab = $('#pl-about');
  if (ab && plVb && plIsOpen && !ab.open) { ab.open = true; plAboutDoorVb = true; } // de details en de beschrijving meteen te lezen
  // Zacht beginnen en de avondmodus (wens van Rene, 15-12-2026): het volume al bij het klaarzetten zacht, niet pas bij ▶
  if (plVb && !plCast.active && typeof Android.podZachtVooraf === 'function') Android.podZachtVooraf();
}
/** Antwoord van podZachtVooraf: het volume is zacht gezet. De schuif meteen bijwerken. */
window.onPodZachtVooraf = function(zacht){
  if (!zacht) return;
  if (plIsOpen) plRender();
  toast(t('Volume zacht gezet. Harder kan met de volumeknoppen.'));
};
let plAboutDoorVb = false;
function plVbModel(){
  const e = plVb.ep, p = plVb.pod, dur = +e.pd || (+e.dur || 0) * 1000, echt = plEcht() || {};
  // Slaaptimer, casten, volume en snelheid horen bij de speler zelf: die van wat er echt speelt
  return { src: 'podcast', status: 'paused', playing: false, voorbeeld: true, key: e.key, title: e.title || t('Aflevering'), sub: p.title || '',
    kind: 'Podcast', from: p.title || 'Podcast', art: pcImg(e.image) || pcImg(p.image), ini: '🎧', pos: dur > 0 ? Math.min(plVb.pos, dur) : plVb.pos,
    dur, speed: echt.speed || (pcSt && pcSt.speed) || 1, desc: e.desc || '', pod: p, ep: e,
    sleepAt: echt.sleepAt || 0, sleepEnd: !!echt.sleepEnd, sleepWacht: echt.sleepWacht || (!plCast.active && echt.src !== 'radio' && +pcSt.sleepWacht) || 0, cast: echt.cast, volume: echt.volume,
    herhaalKeuze: (pcSt && pcSt.herhaalKeuze) || null }; // Herhalen kan al gekozen worden; het geldt als hij speelt
}
/* ▶ in de speler: nu echt afspelen, waar je was (of vanaf het begin) */
function plVbSpeel(vanafBegin){
  const v = plVb; if (!v) return;
  if (!vanafBegin && v.gekozen) pcPlayEp(v.ep, v.pod, false, v.pos); // de plek die Rene met de schuif koos
  else pcPlayEp(v.ep, v.pod, !!vanafBegin || !!v.ep.done);
  if (!(pcSt.ep && pcSt.ep.key === v.ep.key)) return; // afspelen lukte niet (de melding staat er): klaar laten staan
  plVb = null; plQueueSig = ''; plDescSig = null;
  plRender(); setTimeout(plTick, 400);
}
function plVbMenu(){
  const v = plVb; if (!v) return;
  const acts = [{ tegels: [plAvondAct(plModel()), plFloatAct()] }, { kop: t('Deze aflevering') }, [v.gekozen ? t('Afspelen vanaf {tijd}', { tijd: fmtClock(v.pos) }) : +v.pos > 0 ? 'Verder luisteren' : 'Afspelen', () => plVbSpeel(false), 'play']];
  if (+v.pos > 0) acts.push(['Vanaf het begin', () => plVbSpeel(true), 'rotate-left']);
  acts.push(['Als volgende afspelen', () => { plAddToQueue(v.ep, v.pod, true); }, 'up'], ['Toevoegen aan Hierna', () => plAddToQueue(v.ep, v.pod, false), 'plus']);
  if (v.pod && v.pod.feed && plDoel(plModel(), 'bron')) acts.push(['Naar de podcast', () => { plClose(); pdOpen(v.pod); }, 'headphones']);
  acts.push(['Beschrijving', () => plReadEp(), 'info'], { kop: t('Speler') }, piMenuAct(), plThemaAct(), plPodsetAct());
  openSheet(v.ep.title || t('Aflevering'), v.pod.title || '', acts);
}
/** De weg van de speler naar Instellingen van Podcasts (terug gaat naar het scherm onder de speler). */
function plPodsetAct(){ return [t('Instellingen van Podcasts'), () => { plClose(); jumpTo('podset'); }, 'settings']; }
/* Eerder afgespeeld (Java: podEerder) */
let plEerder = [];
const PL_EERDER_N = 8;
function plQueuePlay(i, key){
  // Vanaf het leesscherm: op sleutel, want de lijst kan intussen veranderd zijn
  const r = key ? plQueue.find(x => x && x.ep && x.ep.key === key) : plQueue[i]; if (!r || !r.ep) return;
  const e = Android.podQueuePlay(r.ep.key); // op sleutel: de lijst kan intussen veranderd zijn
  if (e) { toast(e); plQueueSig = ''; plRender(); return; }
  pcSt = { status: 'connecting', ep: r.ep, pod: r.pod, pos: 0, dur: (+r.ep.dur || 0) * 1000, speed: pcSt.speed || 1 }; plHintSrc('podcast');
  plQueueSig = ''; plRender(); setTimeout(plTick, 400);
}
function plQueueMenu(i){
  const r = plQueue[i]; if (!r) return;
  const acts = [['Nu afspelen', () => plQueuePlay(i), 'play']];
  if (i > 0) acts.push(['Bovenaan (als volgende)', () => { Android.podQueueMove(r.ep.key, 0); plQueueSig = ''; plRender(); }, 'up']);
  if (i < plQueue.length - 1) acts.push(['Eén omlaag', () => { Android.podQueueMove(r.ep.key, i + 1); plQueueSig = ''; plRender(); }, 'down']);
  acts.push(['Uit Hierna halen', () => { Android.podQueueRemove(r.ep.key); plQueueSig = ''; plRender(); }, 'close']);
  openSheet(r.ep.title || 'Aflevering', (r.pod && r.pod.title) || '', acts);
}
function plQueueClear(){ askConfirm('Hierna wissen?', t('Alle {n} afleveringen gaan uit Hierna (niet uit de podcast).', { n: plQueue.length }), 'Wissen', () => { Android.podQueueClear(); plQueueSig = ''; plRender(); }); }
function plFavPlay(i){ const s = rdFavs[i]; if (!s) return; Android.radioPlay(JSON.stringify(s)); rdState = { status: 'connecting', station: s, title: '' }; plHintSrc('radio'); plRender(); }
/* Vanuit een afleveringsmenu */
function plAddToQueue(ep, pod, next){
  const e = Android.podQueueAdd(JSON.stringify({ ep: pcSlimEp(ep), pod: pcSlimPod(pod) }), !!next);
  if (e) { toast(e); return; }
  toast(next ? 'Speelt hierna' : '＋ In Hierna gezet');
  plQueueSig = ''; if (plIsOpen) plRender();
}

/* ---------- bediening ---------- */
function plPlayPause(){
  if (plVb && plIsOpen) { plVbSpeel(false); return; }
  const m = plModel(); if (!m) return;
  if (m.cast) { Android.playerPlayPause(); plCastHint = { playing: !m.playing, t: Date.now() }; plRender(); setTimeout(plTick, 600); return; }
  if (m.src === 'podcast') pcPlayPause(); else rdPlayPause();
  plHintSrc(m.src);
  if (m.src === 'radio') { rdState.status = m.playing ? 'paused' : 'connecting'; }
  plRender();
}
function plNext(){ plStep(1); }
function plPrev(){ plStep(-1); }
function plStep(dir){
  if (plVb && plIsOpen) { plCoverBack(); return; } // klaargezet: geen vorige of volgende
  const m = plModel(); if (!m) return;
  const e = dir > 0 ? Android.playerNext(m.src) : Android.playerPrev(m.src);
  if (e) { toast(e); plCoverBack(); return; }
  plHintSrc(m.src);
  plCoverIn(dir);
  plQueueSig = '';
  setTimeout(plTick, 350); setTimeout(plTick, 900);
}
function plSkip(dir){
  const m = plModel(); if (!m) return;
  if (m.voorbeeld) return; // klaargezet: spoelen kan als hij speelt
  if (m.src === 'podcast') { const sp = pcSpoel(); pcSkip(dir < 0 ? -sp.terug : sp.vooruit); } else rdShift(dir < 0 ? 'rew' : 'fwd');
  plRender();
}
function plSleep(){ const m = plEcht() || plModel(); if (m) sleepOpen(m.src === 'radio' ? 'radio' : 'pod'); } // de timer van wat er echt speelt
function plStop(){
  const m = plModel(); if (!m || m.voorbeeld) return; // klaargezet: er is niets van deze aflevering te stoppen
  if (m.src === 'podcast') Android.podStop(); else Android.radioStop();
  plClose(); setTimeout(plTick, 300);
  setTimeout(() => { const h = document.querySelector('.screen.on h1'); if (h) h.focus({ preventScroll: true }); }, 350); // de balk is dan weg
}
/* De minispeler sluiten (✕ of omlaag vegen op de balk): stoppen en de balk weg, op elk scherm.
   Bij een podcast blijft je plek bewaard (Verder luisteren). Speelde het, dan kan het even terug met Ongedaan maken. */
function plDismiss(){
  const m = plModel(); if (!m) return;
  const inBar = $('#plbar').contains(document.activeElement);
  const cast = m.cast ? String(m.cast) : '';
  const pod = m.src === 'podcast' && !cast && pcSt.ep && pcSt.ep.url ? { ep: Object.assign({}, pcSt.ep), pod: Object.assign({}, pcSt.pod || {}) } : null;
  const station = m.src === 'radio' && !cast && m.station && m.station.url ? m.station : null, wasPlaying = m.playing;
  if (m.src === 'podcast') Android.podStop(); else Android.radioStop(); // stopt ook het casten
  if (m.src === 'podcast') pcSt = { status: 'stopped' }; else rdState = Object.assign({}, rdState, { status: 'stopped' });
  if (cast) plCast = {};
  plRender(); if (current === 'radio' && typeof rdRender === 'function') rdRender();
  setTimeout(plTick, 300);
  // Focus alleen verplaatsen als die op de balk stond (anders geen toetsenbord dichtklappen)
  if (inBar) setTimeout(() => { const h = document.querySelector('.screen.on h1'); if (h) h.focus({ preventScroll: true }); }, 50);
  const where = m.src === 'podcast' ? 'Podcasts → Verder luisteren' : 'Radio';
  if (cast) { toast(t('Gestopt op {apparaat}', { apparaat: cast })); return; }
  if (!wasPlaying || (!pod && !station)) { toast(t('Speler gesloten · staat klaar bij {waar}', { waar: t(where) })); return; }
  undoToast(pod ? 'Speler gesloten · je plek is bewaard' : 'Speler gesloten', () => {
    if (plModel()) { toast('Er speelt al iets anders'); return; } // intussen iets anders gestart: dat niet vervangen
    if (pod) pcPlayEp(pod.ep, pod.pod, false); // de app weet zelf waar je was
    else { Android.radioPlay(JSON.stringify(station)); rdState = { status: 'connecting', station, title: '' }; plHintSrc('radio'); plRender(); if (current === 'radio' && typeof rdRender === 'function') rdRender(); }
  });
}
function plFav(){ rdFavNow(); plQueueSig = ''; plRender(); }
/** Waar een tik op de bron, de titel of de soort heen gaat; null = nergens (bijv. buiten deze losse app). */
function plDoel(m, wat){
  if (!m) return null;
  const pod = m.src === 'podcast' && m.pod && m.pod.feed ? m.pod : null;
  const d = wat === 'tool' || !(m.src === 'podcast') ? (m.src === 'podcast' ? 'podcasts' : 'radio') : pod ? 'podcast' : 'podcasts';
  return typeof soloOk === 'function' && !soloOk(d) ? null : { scherm: d, pod };
}
function plGoSource(){
  const m = plModel(), d = plDoel(m, 'bron'); if (!d) return;
  if (d.pod) pdOpen(d.pod); else show(d.scherm);
}
/** Tik op de titel: bij een podcast het overzicht van de podcast, met deze aflevering in beeld; bij de radio de zenders. */
function plGoEp(){
  const m = plModel(), d = plDoel(m, 'titel'); if (!d) return;
  if (d.pod) { pdOpen(d.pod); if (m.key) pdNaar = m.key; } else show(d.scherm);
}
/** Tik op "Podcast" of "Radio" bovenaan: het overzicht van die tool. */
function plGoTool(){
  const d = plDoel(plModel(), 'tool'); if (d) show(d.scherm);
}
function plMenu(){
  const m = plModel(); if (!m) return;
  if (m.voorbeeld) { plVbMenu(); return; }
  if (m.src === 'podcast') { pcNowMenu(); return; }
  const acts = [{ tegels: [plAvondAct(m), plBellenAct(m), plFloatAct()] }, { kop: t('Deze zender') }, ['Naar Radio', () => show('radio'), 'radio'], ...(m.station && gdKan() ? [['Radiogids', () => gdOpen(m.station), 'calendar']] : []), ['Zender op startscherm', () => rdPinStation(), 'pin']];
  if (m.shift) acts.push(['Fragment bewaren', () => rdClipMenu(), 'scissors']);
  acts.push(['Stoppen', () => plStop(), 'stop'], { kop: t('Speler') });
  acts.push(plThemaAct(), ['Verder luisteren op startscherm', () => pinTool('player'), 'grid']);
  openSheet(m.from, 'Radio', acts);
}
/* Doorspelen als er gebeld wordt (wens van Rene, 30-11-2026): met de hand aan, tot stoppen of pauzeren (DoorBellen) */
function plBellenAct(m){
  if (!m || m.cast || m.voorbeeld || !m.playing || (m.src !== 'podcast' && m.src !== 'radio')) return null;
  const radio = m.src === 'radio';
  if (typeof (radio ? Android.radioBellen : Android.podBellen) !== 'function') return null; // een oudere app kan het nog niet
  const aan = !!m.bellen;
  return [t('Doorspelen bij bellen'), () => { if (plBellen(radio, !aan)) plMenuOpnieuw(); }, 'phone', { aan, stand: aan ? t('Aan') : t('Uit') }];
}
function plBellen(radio, aan){
  const e = radio ? Android.radioBellen(aan) : Android.podBellen(aan);
  if (e) { toast(e); return false; }
  if (radio) rdState.bellen = aan; else pcSt.bellen = aan;
  toast(aan ? 'Speelt door als het belt. Neem je op, dan pauzeert hij.' : 'Pauzeert weer als er gebeld wordt');
  plRender();
  return true;
}
/* Zwevende speler boven andere apps */
function plFloatAct(){
  const f = rdJson(Android.floatState(), {}), aan = !!(f.on && f.allowed);
  return [t('Zwevende speler'), () => { if (plFloat(!aan)) plMenuOpnieuw(); }, 'smartphone', { aan, stand: aan ? t('Aan') : t('Uit') }];
}
/** Zet de zwevende speler aan of uit; false = eerst de toestemming. */
function plFloat(aan){
  if (Android.floatSet(aan) === 'perm') { toast('Zet "Weergeven over andere apps" aan voor Tools en kom terug'); return false; }
  toast(aan ? 'Zwevende speler aan: je ziet hem zodra je de app verlaat' : 'Zwevende speler uit');
  return true;
}
/* Licht en donker in het menu van de speler: opent het menu van het thema */
function plThemaAct(){
  return [t('Licht en donker'), () => setTimeout(thMenu, 0), (thState || {}).dark ? 'moon' : 'sun'];
}

/* ---------- waar speelt het: telefoon, Bluetooth (Android) of een Chromecast ---------- */
let plCastDevs = [], plOutScanning = false;
function plOutput(){
  plOutScanning = true; Android.castScan();
  plOutSheet();
}
function plOutSheet(){
  const m = plModel(); if (!m) return;
  const acts = [];
  if (m.cast) acts.push(['Terug naar deze telefoon', () => { Android.castStop(true); toast('Speelt weer op de telefoon'); setTimeout(plTick, 800); }, 'smartphone'],
                        ['Stoppen met casten', () => { Android.castStop(false); setTimeout(plTick, 500); }, 'stop']);
  acts.push(['Bluetooth, koptelefoon of speaker…', () => { const e = Android.outputSwitcher(); if (e) toast(e); }, 'headphones']);
  plCastDevs.forEach((d, i) => { if (d.name !== m.cast) acts.push([d.model ? t('{naam} ({model})', { naam: d.name, model: d.model }) : d.name, () => plCastTo(i), 'cast']); });
  openSheet('Waar speelt het?', plOutScanning ? 'Zoeken naar Chromecasts in je wifi…' : plCastDevs.length ? 'Chromecasts in je wifi' : 'Geen Chromecast gevonden (zelfde wifi?)', acts);
  if (plOutScanning) uiWachtTekst($('#sheet-sub'), t('Zoeken naar Chromecasts in je wifi…'));
}
window.onCastDevices = function(r){
  plOutScanning = false;
  plCastDevs = (r && r.devices) || [];
  if ($('#sheet').classList.contains('on') && $('#sheet-title').textContent === 'Waar speelt het?') plOutSheet();
};
function plCastTo(i){
  const d = plCastDevs[i]; if (!d) return;
  const e = Android.castStart(d.id);
  if (e) { toast(e); return; }
  toast(t('Verbinden met {naam}…', { naam: d.name }));
  setTimeout(plTick, 500); setTimeout(plTick, 2000);
}

/* Schuif: podcast = plek in de aflevering, radio = plek in de buffer */
function plSeekDrag(){
  plSeeking = true;
  const m = plModel(); if (!m) return;
  const v = +$('#pl-seek').value / 1000;
  if (m.src === 'podcast') plSetText($('#pl-pos'), fmtClock(m.dur * v));
  else if (m.shift) { const total = (+m.shift.back || 0) + (+m.shift.behind || 0), b = Math.round(total * (1 - v)); plSetText($('#pl-left'), b <= 8 ? 'Live' : '−' + fmtBehind(b)); }
}
function plSeekDone(){
  plSeeking = false;
  const m = plModel(); if (!m) return;
  const v = +$('#pl-seek').value / 1000;
  if (m.voorbeeld) { if (plVb && m.dur > 0) { plVb.pos = Math.min(Math.round(m.dur * v), Math.max(0, m.dur - 20000)); plVb.gekozen = true; } plRender(); return; } // klaargezet: ▶ begint daar (helemaal aan het eind: de laatste 20 s, vlak bij het einde springt de speler niet)
  if (m.src === 'podcast') { if (!(m.dur > 0)) return; const ms = Math.round(m.dur * v); Android.podSeek(ms); pcSt.pos = ms; }
  else if (m.shift) { const total = (+m.shift.back || 0) + (+m.shift.behind || 0); Android.radioShiftTo(Math.round(total * (1 - v))); setTimeout(plTick, 300); }
  plRender();
}
['pointerup', 'touchend', 'blur'].forEach(ev => $('#pl-seek').addEventListener(ev, () => setTimeout(() => { plSeeking = false; }, 50)));

/* ---------- openen en sluiten ---------- */
function plOpen(){
  const m = plVb ? plVbModel() : plModel(); if (!m) return;
  const tool = m.src === 'podcast' ? 'podcasts' : 'radio';
  if (typeof tsVerborgen === 'function' && tsVerborgen(tool)) { // extra ontgrendelen: eerst de tool, dan de speler
    plVb = null; // niets klaargezet laten hangen terwijl de speler dicht is
    if (tsTool(current) !== tool) show(tool);
    if (tsWacht(tool)) ts.daarna = plOpen;
    return;
  }
  plIsOpen = true; plQueueSig = '';
  if (typeof Android.spelerOpenZet === 'function') Android.spelerOpenZet(true);
  rdFavs = rdJson(Android.radioFavorites(), []); // ook als het radioscherm nog niet open was (bijv. gestart vanaf de widget)
  const p = $('#player');
  p.classList.add('on'); p.setAttribute('aria-hidden', 'false');
  document.body.classList.add('pl-open');
  plInert(true);
  $('#pl-scroll').scrollTop = 0;
  plRender();
  setTimeout(plFocus, 30);
  bars();
}
/** De focus op de titel, of (titel uit de speler gehaald) op ▶; tijdens het indelen op de kop daarvan. */
function plFocus(){ const e = piAan ? $('#pi-kop') : $('.pl-meta').classList.contains('pi-weg') ? $('#pl-pp') : $('#pl-titleh'); if (e && plIsOpen) e.focus({ preventScroll: true }); }
function plClose(){
  if (!plIsOpen) return;
  if (piAan) piStop();
  plIsOpen = false; plVb = null; plQueueSig = ''; plDescSig = null;
  if (typeof Android.spelerOpenZet === 'function') Android.spelerOpenZet(false);
  if (plAboutDoorVb) { plAboutDoorVb = false; const ab = $('#pl-about'); if (ab) ab.open = false; } // alleen voor het klaarzetten opengeklapt
  const p = $('#player');
  p.classList.remove('on'); p.setAttribute('aria-hidden', 'true');
  document.body.classList.remove('pl-open');
  plInert(false);
  plRender(); bars();
  const b = $('#plbar-open'); if (b && $('#plbar').style.display !== 'none') b.focus({ preventScroll: true });
}

/* Terug in beeld (na het ontgrendelen; MainActivity.beeldKijk): de grote speler is een eigen laag en bleef op sommige
 * telefoons zwart tot een tik. Even een eigen laag voor de inhoud maken en weer weghalen laat hem opnieuw tekenen. */
window.onWeergaveTerug = function(){
  if (!plIsOpen) return;
  const p = $('#player'); if (!p) return;
  p.classList.add('pl-her');
  requestAnimationFrame(() => requestAnimationFrame(() => p.classList.remove('pl-her')));
};

/* Wat achter de speler ligt is niet bereikbaar (TalkBack, toetsenbord) zolang hij open is. */
function plInert(on){ document.querySelectorAll('.screen, #plbar').forEach(el => dialogFocus.base(el, on)); }

/* ---------- vegen ---------- */
function plCoverIn(dir){
  const a = $('#pl-art'); if (!a) return;
  a.style.transition = 'none'; a.style.transform = 'translateX(' + (dir > 0 ? 60 : -60) + 'px)'; a.style.opacity = '0';
  requestAnimationFrame(() => { a.style.transition = 'transform .25s ease, opacity .25s ease'; a.style.transform = ''; a.style.opacity = ''; });
}
function plCoverBack(){ const a = $('#pl-art'); if (a) { a.style.transition = 'transform .2s ease'; a.style.transform = ''; a.style.opacity = ''; } }
/* Vegen: begint op de hoes, de bovenrand of de mini-balk; de rest volgt op het hele venster (ook als de vinger
   buiten het element komt). */
(function(){
  let g = null; // { kind: 'cover'|'top'|'bar', x0, y0, dx, dy }
  const art = () => $('#pl-art');
  const start = kind => e => { if (e.button > 0) return; g = { kind, x0: e.clientX, y0: e.clientY, dx: 0, dy: 0 }; if (kind === 'cover') art().style.transition = 'none'; };
  $('#pl-cover').addEventListener('pointerdown', start('cover'));
  // Omlaag vegen op de hoes (bovenaan): niet laten scrollen, anders breekt de browser het vegen af
  let ty0 = 0, tx0 = 0;
  $('#pl-cover').addEventListener('touchstart', e => { ty0 = e.touches[0].clientY; tx0 = e.touches[0].clientX; }, { passive: true });
  $('#pl-cover').addEventListener('touchmove', e => {
    const dy = e.touches[0].clientY - ty0, dx = e.touches[0].clientX - tx0;
    if (dy > 8 && dy > Math.abs(dx) && $('#pl-scroll').scrollTop <= 0 && e.cancelable) e.preventDefault();
  }, { passive: false });
  $('#pl-top').addEventListener('pointerdown', start('top'));
  $('#plbar').addEventListener('pointerdown', start('bar'));
  // Na vegen over de balk geen klik meer op de knop waar de vinger losliet
  $('#plbar').addEventListener('click', e => { if (Date.now() - plBarSwiped < 400) { e.stopPropagation(); e.preventDefault(); } }, true);
  window.addEventListener('pointermove', e => {
    if (!g) return;
    g.dx = e.clientX - g.x0; g.dy = e.clientY - g.y0;
    if (g.kind === 'cover' && Math.abs(g.dx) > Math.abs(g.dy)) {
      art().style.transform = 'translateX(' + g.dx + 'px) rotate(' + (g.dx / 30).toFixed(1) + 'deg)';
      art().style.opacity = String(Math.max(.35, 1 - Math.abs(g.dx) / 400));
    }
  });
  window.addEventListener('pointercancel', () => { if (g && g.kind === 'cover') plCoverBack(); g = null; });
  window.addEventListener('pointerup', () => {
    if (!g) return;
    const { kind, dx, dy } = g; g = null;
    const horiz = Math.abs(dx) > 70 && Math.abs(dx) > Math.abs(dy), down = dy > 70 && dy > Math.abs(dx), up = dy < -35 && -dy > Math.abs(dx);
    if (kind === 'cover') {
      if (horiz) {
        const a = art(); a.style.transition = 'transform .18s ease, opacity .18s ease'; a.style.transform = 'translateX(' + (dx < 0 ? -320 : 320) + 'px)'; a.style.opacity = '0';
        setTimeout(() => plStep(dx < 0 ? 1 : -1), 160);
      } else { plCoverBack(); if (down && $('#pl-scroll').scrollTop <= 0) plClose(); }
    } else if (kind === 'top') { if (down) plClose(); }
    else if (kind === 'bar') {
      if (up) { plOpen(); plBarSwiped = Date.now(); } // de klik die nog volgt niet nog eens
      else if (horiz) { plBarSwiped = Date.now(); plStep(dx < 0 ? 1 : -1); }
      else if (dy > 40 && dy > Math.abs(dx)) { plBarSwiped = Date.now(); plDismiss(); } // omlaag vegen = sluiten
    }
  });
})();

/* ---------- één klok voor alles ---------- */
function plTick(){ if (appPaused) return; rdPollOnce(true); pcPoll(false); } // op de achtergrond niet (scheelt accu)
setInterval(plTick, 1000);
setTimeout(plTick, 0);

/* Herhalen (wens van Rene, 14-12-2026): is deze aflevering af, dan begint hij opnieuw. Alleen deze aflevering: kies je
   een andere of druk je op Stop, dan staat het weer uit (PodcastService.herhaal). */
function plHerhaaltNu(m){ return !!(m && m.src === 'podcast' && !m.voorbeeld && !m.sleepEnd && (plHerBij(m) || (m.sleepHerhaal && m.sleepAt > 0))); }
/* Keuzes (wens van Rene, 14-12-2026): deze aflevering steeds, nog 1 tot 3 keer, of de nieuwste 2 of 3 van de podcast in een lus
   (PodcastHerhaal). Kan al vóór het afspelen: dan hoort hij bij de klaargezette aflevering. Een oudere app: aan of uit. */
function plHerKan(){ return typeof Android.podHerhaalZet === 'function'; }
function plHerBij(m){
  if (!m) return false;
  const k = m.herhaalKeuze;
  if (!plHerKan() || !k) return !m.voorbeeld && !!m.herhaal;
  if (k.wijze === 'lus') return k.key === m.key || (k.lus || []).includes(m.key);
  return !!k.wijze && k.key === m.key && (k.wijze !== 'keer' || k.n > 0);
}
const PL_HER = () => [
  { w: 'steeds', n: 0, l: t('Deze aflevering, steeds') },
  { w: 'keer', n: 1, l: t('Deze aflevering, nog 1 keer') },
  { w: 'keer', n: 2, l: t('Deze aflevering, nog 2 keer') },
  { w: 'keer', n: 3, l: t('Deze aflevering, nog 3 keer') },
  { w: 'lus', n: 2, l: t('De nieuwste 2 van deze podcast in een lus') },
  { w: 'lus', n: 3, l: t('De nieuwste 3 van deze podcast in een lus') }];
function plHerKort(k){ return !k ? t('Herhalen') : k.wijze === 'keer' ? t('Nog {n}×', { n: k.n }) : k.wijze === 'lus' ? t('Lus van {n}', { n: (k.lus || []).length }) : t('Steeds'); }
function plHerLang(k){ return !k ? t('uit') : k.wijze === 'keer' ? tn(k.n, 'deze aflevering nog één keer', 'deze aflevering nog {n} keer') : k.wijze === 'lus' ? t('de nieuwste {n} van deze podcast in een lus', { n: (k.lus || []).length }) : t('deze aflevering steeds'); }
function plHerhaal(){
  const m = plModel(); if (!m || m.src !== 'podcast') return;
  if (!plHerKan()) { // oudere app: aan of uit
    const aan = !m.herhaal, e = Android.podHerhaal(aan);
    if (e) { toast(e); return; }
    pcSt.herhaal = aan;
    toast(aan ? t('Herhalen aan: deze aflevering begint opnieuw als hij af is') : t('Herhalen uit'));
    plRender(); return;
  }
  const bij = plHerBij(m), k = m.herhaalKeuze || {};
  const acts = PL_HER().map(o => [(bij && k.wijze === o.w && (o.w === 'steeds' || (o.w === 'keer' ? k.n === o.n : (k.lus || []).length === o.n)) ? '✓ ' : '') + o.l, () => plHerZet(m, o.w, o.n)]);
  acts.push([t('Niet herhalen'), () => plHerZet(m, '', 0)]);
  openSheet(t('Herhalen'), m.voorbeeld ? t('Geldt zodra je deze aflevering afspeelt') : t('Als de aflevering af is'), acts);
}
function plHerZet(m, wijze, n){
  const o = { wijze, n };
  if (m.voorbeeld) { o.ep = m.ep; o.pod = m.pod; } // klaargezet: hoort bij die aflevering
  const e = Android.podHerhaalZet(JSON.stringify(o));
  if (e) { toast(e); return; }
  pcPoll(true); plRender();
  toast(wijze ? t('Herhalen: {wat}', { wat: plHerLang((pcSt && pcSt.herhaalKeuze) || { wijze, n }) }) : t('Herhalen uit'));
}

/* Avondmodus op afroep (wens van Rene, 14-12-2026): volume en scherm meteen zacht, ook overdag; nog een tik = terug. */
let plAvm = null, plAvmT = 0;
function plAvmStand(nu){
  if (typeof Android.avondmodus !== 'function') return null;
  if (nu || !plAvm || Date.now() - plAvmT > 3000) { plAvm = rdJson(Android.avondmodus(), null); plAvmT = Date.now(); }
  return plAvm;
}
/* Avondmodus in het menu ⋯ van de speler (wens van Rene, 14-12-2026: niet op de voorkant): een tegel die de stand toont */
function plAvondAct(m){
  const s = plAvmStand(true); if (!s || s.kan === false || (m && m.cast)) return null;
  return [t('Avondmodus'), () => { avondZet(!s.aan); plMenuOpnieuw(); }, 'bed', { aan: !!s.aan, stand: s.aan ? t('Aan') : t('Uit') }];
}
/* Na een schakelaar in het menu: het menu weer open met de nieuwe stand (alleen als de speler nog open is) */
function plMenuOpnieuw(){ if (plIsOpen) setTimeout(() => { if (plIsOpen && !document.querySelector('#sheet.on')) plMenu(); }, 0); }
function avondZet(aan){
  Android.avondmodusZet(!!aan);
  const s = plAvmStand(true) || {};
  toast(!aan ? t('Avondmodus uit: volume en scherm terug zoals ze waren')
    : s.scherm === false ? t('Avondmodus aan: volume zacht. Het scherm kan pas zacht als Tools systeeminstellingen mag wijzigen (Instellingen → Weergave).')
    : t('Avondmodus aan: volume en scherm zacht'));
  if (typeof plRender === 'function' && plIsOpen) plRender();
  if (typeof psAvmRender === 'function') psAvmRender();
}

/* Avondmodus op Instellingen van Podcasts → Avond en slapen (#ps-avm): aan/uit en de herhaalkeuze van de avond */
function psAvmRender(){
  const card = $('#ps-avm'); if (!card) return;
  const s = plAvmStand(true);
  card.hidden = !s || s.kan === false;
  if (card.hidden) return;
  const b = $('#ps-avm-aan'); b.classList.toggle('on', !!s.aan); b.setAttribute('aria-checked', s.aan ? 'true' : 'false');
  $('#ps-avm-sub').textContent = s.aan && s.tot ? t('Aan tot uiterlijk {tijd}', { tijd: fmtTime(s.tot, { hour: '2-digit', minute: '2-digit' }) }) : t('Uit');
  $('#ps-avm-scherm').hidden = s.scherm !== false;
  const sel = $('#ps-avm-her'), waarde = s.herhaal ? s.herhaal + ':' + (s.n || 0) : '';
  sel.innerHTML = '';
  [{ w: '', n: 0, l: t('Niet herhalen') }].concat(PL_HER()).forEach(o => { const op = document.createElement('option'); op.value = o.w ? o.w + ':' + o.n : ''; op.textContent = o.l; sel.appendChild(op); });
  sel.value = waarde;
}
function psAvmAan(){ const s = plAvmStand(true); if (s) avondZet(!s.aan); }
function psAvmHer(v){ const [w, n] = String(v || '').split(':'); Android.avondHerhaalZet(w || '', +n || 0); plAvmStand(true); psAvmRender(); }
