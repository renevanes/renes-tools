/* ---------- Radiogids (wens van Rene, 19-12-2026; Java: RadioGids, brug radioGids*) ----------
   Per zender: live luisteren, wat er eerder was, nu is en hierna komt (radioGidsDag → onRadioGidsDag: Oorboekje, en bij
   NPO Radio 1 de gids van de NPO met hele uitzendingen), bij BNR de uitzendingen die BNR zelf op Omny zet
   (radioGidsOmny → onRadioGidsOmny) en terug in de eigen opname (Timeshift, radioShiftTo). Op Radio het tabblad Gids met
   je favorieten. Namen en teksten uit een gids zijn tekst van buiten: esc/textContent. */
const gd = { zonder: 0, station: null, info: null, omny: null, prog: '', clips: null, vraag: 0, fout: '', dag: {}, vragen: {}, uvraag: 0 };
/* Hoe ver terug in de opname (minuten) als snelle keuzes */
const GD_TERUG = [5, 15, 30, 60, 120, 180];
/* Na zoveel minuten vraagt de interface de gids opnieuw (Java houdt zelf een kopie bij, dus dat kost meestal geen internet) */
const GD_VERS_MS = 10 * 60e3;

function gdKan(){ return typeof Android.radioGids === 'function' && !isPlay(); }
function gdDagKan(){ return typeof Android.radioGidsDag === 'function'; }
function gdSleutel(s){ return (s && (s.id || s.url || s.name)) || ''; }
/** De gids van een zender openen (vanuit Radio, een favoriet of de speler). */
function gdOpen(s){
  if (!s || !gdKan()) return;
  gd.station = s; gd.zonder = 0; gd.omny = null; gd.prog = ''; gd.clips = null; gd.fout = ''; gd.tab = '';
  uiPagNul('gdo'); uiPagNul('gdd'); gd.dagPag = '';
  show('radiogids');
}
function gdEnter(){
  uiLaterScherm('radiogids'); // de inhoud staat pas na het eerste openen in het scherm
  gd.zonder = 0;
  if (!gd.station) { const s = rdState.station || rdState.last || rdFavs[0]; if (!s) { goBack(); return; } gd.station = s; }
  const s = gd.station;
  gd.info = rdJson(Android.radioGids(s.name || '', s.url || '', s.id || ''), {});
  $('#gd-zender').textContent = s.name || '';
  $('#gd-logo').innerHTML = rdLogo(s);
  gdBufferToon();
  gdTabs();
  gdOpname(); gdLiveKaart(); gdKlok();
  gdDagVraag(s);
  gdDagRender();
  if (gd.info.omny && !gd.omny) gdOmnyVraag('');
  else gdORender();
}
/* Welke tabbladen er zijn: Programma's (als de gids er is), Uitzendingen (bij een bron als Omny) en altijd Opname */
function gdTabs(){
  const d = gd.dag[gdSleutel(gd.station)], dag = gdDagKan() && !(d && d.geen), omny = !!gd.info.omny;
  const tabs = $('#gd-tabs');
  tabs.querySelector('[data-tab=dag]').hidden = !dag;
  tabs.querySelector('[data-tab=uitz]').hidden = !omny;
  const n = 1 + dag + omny;
  $('#gd-tabs-wrap').hidden = n < 2;
  tabs.classList.toggle('drie', n === 3); tabs.classList.toggle('two', n === 2);
  // Wat Rene bij deze zender koos; anders Programma's, Uitzendingen of Opname (niet het tabblad van de vorige zender)
  let kies = gd.tab;
  if (!kies || tabs.querySelector('[data-tab=' + kies + ']').hidden) kies = dag ? 'dag' : omny ? 'uitz' : 'opname';
  gd.vanzelf = true; try { uiTab('#gd-tabs', kies); } finally { gd.vanzelf = false; }
}
document.addEventListener('uitab', e => { if (!gd.vanzelf && e.target && e.target.id === 'gd-tabs' && typeof e.detail === 'string') gd.tab = e.detail; });

/* Zolang de gids open is: elke vijf seconden de opname en wat er nu is bijwerken */
let gdTik = null;
function gdKlok(){
  clearInterval(gdTik);
  gdTik = setInterval(() => {
    if (current !== 'radiogids') { clearInterval(gdTik); gdTik = null; return; }
    if (document.querySelector('#sheet.on')) return;
    gdOpname(); gdLiveKaart();
    const nu = gdNu(gd.station);
    if ((nu ? nu.van : 0) !== gd.nuVan) { gd.nuVan = nu ? nu.van : 0; gdDagRender(); }
    gdDagVraag(gd.station);
  }, 5e3);
}

/* ---------- Wat er vandaag is (Oorboekje of de NPO) ---------- */
function gdDagVraag(s, opnieuw){
  if (!s || !gdDagKan()) return;
  const k = gdSleutel(s), d = gd.dag[k];
  // Een vraag zonder antwoord (het venster werd intussen opnieuw opgebouwd) telt na een minuut niet meer
  if (d && ((d.bezig && Date.now() - d.gevraagd < 60e3) || (!d.bezig && !opnieuw && Date.now() - d.t < (d.error ? 60e3 : GD_VERS_MS)))) return;
  const vraag = ++gd.vraag;
  gd.vragen[vraag] = k;
  gd.dag[k] = Object.assign({}, d || {}, { bezig: true, gevraagd: Date.now(), t: d ? d.t : 0 });
  Android.radioGidsDag(s.name || '', s.url || '', vraag);
}
window.onRadioGidsDag = function(r){
  const k = r && gd.vragen[r.vraag]; if (k == null) return;
  delete gd.vragen[r.vraag];
  const oud = gd.dag[k] || {};
  gd.dag[k] = r.error ? Object.assign({}, oud, { bezig: false, t: Date.now(), error: r.error })
    : { t: Date.now(), geen: !!r.geen, bron: r.bron || '', slug: r.slug || '', soort: r.soort || '', items: Array.isArray(r.items) ? r.items : [] };
  if (current === 'radiogids' && gdSleutel(gd.station) === k) { gdTabs(); gdLiveKaart(); gdDagRender(); }
  if (current === 'radio' && rdTab === 'gids') gdLijst();
};
function gdItems(s){ const d = gd.dag[gdSleutel(s)]; return (d && d.items) || []; }
/** Het programma dat nu loopt (of null) */
function gdNu(s){ const n = Date.now(); return gdItems(s).find(p => p.van <= n && n < p.tot) || null; }
function gdNa(s){ const n = Date.now(); return gdItems(s).find(p => p.van >= n) || null; }
function gdTijd(p){ return fmtTime(p.van) + '–' + fmtTime(p.tot); }
function gdLiveKaart(){
  const s = gd.station, nuEl = $('#gd-nu'), straks = $('#gd-straks'), knop = $('#gd-live-knop'); if (!s || !nuEl) return;
  const d = gd.dag[gdSleutel(s)], nu = gdNu(s), na = gdNa(s);
  nuEl.textContent = nu ? t('Nu: {naam} · tot {tijd}', { naam: nu.naam, tijd: fmtTime(nu.tot) }) : d && d.bezig && !d.items ? t('Laden…') : t('Live');
  straks.textContent = na ? t('Hierna: {naam} om {tijd}', { naam: na.naam, tijd: fmtTime(na.van) }) : '';
  straks.hidden = !na;
  const speelt = rdIsCur(s), achter = (speelt && rdState.shift && +rdState.shift.behind) || 0;
  if (!speelt) { knop.hidden = false; knop.textContent = t('Live luisteren'); knop.onclick = gdLive; }
  else if (achter > 8) { knop.hidden = false; knop.textContent = t('Terug naar live'); knop.onclick = gdNaarLive; }
  else knop.hidden = true;
}
function gdDagRender(){
  const el = $('#gd-d-lijst'), bron = $('#gd-d-bron'); if (!el || !gd.station) return;
  const s = gd.station, d = gd.dag[gdSleutel(s)];
  bron.innerHTML = '';
  if (d && d.bron === 'oorboekje') {
    bron.append(t('Programmering van Oorboekje.nl, door vrijwilligers bijgehouden.') + ' ');
    const a = document.createElement('button'); a.className = 'linkish'; a.textContent = t('Bekijk op Oorboekje');
    a.onclick = () => Android.openUrl('https://www.oorboekje.nl/' + encodeURIComponent(d.slug)); bron.append(a);
  } else if (d && d.bron === 'npo') bron.textContent = t('Programmering en uitzendingen van NPO Radio 1.');
  if (!d || (!d.items && !d.error)) { el.innerHTML = '<p class="note wacht" style="padding:14px">' + esc(t('Laden…')) + '</p>'; uiPagZet('#gd-d-pag', ''); return; }
  if (!d.items || !d.items.length) {
    el.innerHTML = '<p class="note" style="padding:14px">' + esc(d.error || t('Voor deze zender is geen gids')) + (d.error ? ' <button class="mini" onclick="gdDagVraag(gd.station, true)">' + esc(t('Opnieuw')) + '</button>' : '') + '</p>';
    uiPagZet('#gd-d-pag', ''); return;
  }
  const n = Date.now(), lijst = d.items.filter(p => p.tot > n - 20 * 3600e3 && p.van < n + 20 * 3600e3);
  // De eerste keer de pagina waarop het programma van nu staat (met twee eerdere erboven)
  if (gd.dagPag !== gdSleutel(s)) {
    gd.dagPag = gdSleutel(s);
    const nu = lijst.findIndex(p => p.tot > n), i = nu < 0 ? lijst.length - 1 : Math.max(0, nu - 2);
    uiPag.gdd = Math.floor(i / uiPagGrootte());
  }
  const pag = uiPagDeel('gdd', lijst, gdDagRender);
  gd.dRijen = pag.rijen;
  el.innerHTML = pag.rijen.map((p, i) => {
    const soort = p.tot <= n ? 'eerder' : p.van <= n ? 'nu' : 'straks';
    const kan = soort !== 'straks';
    const binnen = '<span class="gd-tijd">' + esc(fmtTime(p.van)) + '</span><span class="stxt"><b translate="no">' + esc(p.naam) + '</b><small translate="no">' +
      esc(soort === 'nu' ? t('Nu · tot {tijd}', { tijd: fmtTime(p.tot) }) : (p.wie || p.tekst || gdTijd(p))) + '</small></span>' +
      (soort === 'nu' ? '<span class="gd-nu-tag">' + esc(t('Nu')) + '</span>' : kan ? '<span class="ui-icon" data-icon="play" aria-hidden="true"></span>' : '');
    return '<div class="srow gd-' + soort + '">' + (kan ? '<button class="sbtn gd-prog" data-i="' + i + '">' + binnen + '</button>' : '<div class="sbtn" aria-disabled="true">' + binnen + '</div>') + '</div>';
  }).join('');
  uiPagZet('#gd-d-pag', pag.html);
}
document.addEventListener('click', e => {
  const b = e.target.closest && e.target.closest('#gd-d-lijst .gd-prog');
  if (b) gdProg((gd.dRijen || [])[+b.dataset.i]);
});
/** Een programma uit de gids: terug in de opname, de hele uitzending (NPO) of de uitzendingen van Omny. */
function gdProg(p){
  if (!p) return;
  const n = Date.now(), max = gdTerugMax(), terug = Math.round((n - p.van) / 1000), opties = [];
  const nuLoopt = p.van <= n && n < p.tot;
  if (max > 0 && terug <= max) opties.push([t('Vanaf het begin (opname)'), () => gdTerugNaar(terug), 'replay']);
  if (p.pad && !nuLoopt) opties.push([t('Hele uitzending afspelen'), () => gdUitzending(p), 'play']);
  const o = gdOmnyBij(p.naam);
  if (o) opties.push([t('Uitzendingen van {naam}', { naam: o.naam }), () => { uiTab('#gd-tabs', 'uitz'); gdOProg(o.id); }, 'podcast']);
  if (nuLoopt) opties.unshift([rdIsCur(gd.station) ? t('Live') : t('Live luisteren'), () => rdIsCur(gd.station) ? gdNaarLive() : gdLive(), 'radio']);
  if (!opties.length) { toast(max < 0 ? t('Luister live naar deze zender; dan kun je later in de opname terug.') : t('Dit programma is niet terug te luisteren.')); return; }
  if (opties.length === 1 && !nuLoopt) { opties[0][1](); return; }
  openSheet(p.naam, gdTijd(p), opties);
}
/** Een programma van Omny met (ongeveer) dezelfde naam als een programma uit de gids */
function gdOmnyBij(naam){
  const nn = x => String(x || '').toLowerCase().replace(/&/g, 'en').replace(/^bnr\s+/, '').replace(/[^a-z0-9]/g, '');
  const a = nn(naam); if (a.length < 4 || !gd.omny) return null;
  return gd.omny.find(o => nn(o.naam) === a) || gd.omny.find(o => { const b = nn(o.naam); return b.length >= 5 && (a.includes(b) || b.includes(a)); }) || null;
}
/* Een hele uitzending van de NPO: Java zoekt het geluid op, dan speelt hij in de speler van Podcasts */
function gdUitzending(p){
  if (typeof Android.radioGidsUitzending !== 'function') return;
  const d = gd.dag[gdSleutel(gd.station)] || {};
  gd.uitz = { vraag: ++gd.uvraag, p, station: gd.station };
  uiBezig(t('Uitzending ophalen…'), 'onRadioGidsUitzending');
  Android.radioGidsUitzending(d.soort || (gd.info && gd.info.soort) || '', p.pad, gd.uvraag);
}
window.onRadioGidsUitzending = function(r){
  const u = gd.uitz; if (!r || !u || r.vraag !== u.vraag) return;
  gd.uitz = null;
  if (r.error || !r.audio) { toast(r.error || t('De uitzending ophalen lukt niet')); return; }
  pcPlayEp({ title: r.titel || u.p.naam, url: r.audio, type: 'audio/mpeg', date: r.start || u.p.van, dur: r.dur || Math.round((u.p.tot - u.p.van) / 1000), image: r.beeld || u.p.beeld || '', desc: r.tekst || '' },
    { id: 'gids-' + gdSleutel(u.station), title: (u.station && u.station.name) || '', image: r.beeld || u.p.beeld || '' });
};

/* ---------- Op Radio: het tabblad Gids met je favorieten (elke minuut bijgewerkt zolang het open is) ---------- */
let gdLijstTik = null;
function gdLijst(){
  const el = $('#rd-gids'); if (!el) return;
  if (!gdLijstTik) gdLijstTik = setInterval(() => {
    if (current !== 'radio' || rdTab !== 'gids') { clearInterval(gdLijstTik); gdLijstTik = null; return; }
    if (!document.querySelector('#sheet.on')) gdLijst();
  }, 60e3);
  if (!rdFavs.length) { el.innerHTML = uiEmpty('radio', t('Nog geen favorieten. Tik bij een zender op ☆.'), t('Zenders bekijken'), "rdSetTab('all', true)"); uiPagZet('#rd-gids-pag', ''); return; }
  const pag = uiPagDeel('rdg', rdFavs, gdLijst);
  pag.rijen.forEach(s => gdDagVraag(s));
  el.innerHTML = pag.rijen.map((s, i) => {
    const d = gd.dag[gdSleutel(s)], nu = gdNu(s), na = gdNa(s);
    const sub = nu ? t('Nu: {naam}', { naam: nu.naam }) + (na ? ' · ' + t('daarna {naam}', { naam: na.naam }) : '')
      : d && d.bezig && !d.items ? t('Laden…') : d && d.items && d.items.length ? t('Live en programma\'s') : t('Live en opname');
    return '<div class="srow' + (rdIsCur(s) ? ' playing' : '') + '"><button class="sbtn gd-zrij" data-i="' + (pag.van + i) + '">' + rdLogo(s) +
      '<span class="stxt"><b translate="no">' + esc(s.name) + '</b><small translate="no">' + esc(sub) + '</small></span><span class="ui-icon stchev" data-icon="chevron-right" aria-hidden="true"></span></button></div>';
  }).join('');
  uiPagZet('#rd-gids-pag', pag.html);
}
document.addEventListener('click', e => {
  const b = e.target.closest && e.target.closest('#rd-gids .gd-zrij');
  if (b) gdOpen(rdFavs[+b.dataset.i]);
});

/* ---------- Opname ---------- */
/* Hoeveel seconden achter live de opname reikt, als deze zender nu speelt met een opname; 0 = (nog) geen opname,
   -1 = de zender speelt niet */
function gdTerugMax(){
  if (!gd.station || !rdIsCur(gd.station)) { gd.zonder = 0; return -1; }
  const sh = rdState.shift; if (!sh) { if (!gd.zonder && rdState.status === 'playing') gd.zonder = Date.now(); return 0; }
  gd.zonder = 0;
  return Math.max(0, (+sh.back || 0) + (+sh.behind || 0));
}
function gdOpname(){
  const stand = $('#gd-r-stand'), box = $('#gd-r-terug'); if (!stand) return;
  const max = gdTerugMax(), achter = (rdState.shift && +rdState.shift.behind) || 0;
  let keuzes = [];
  if (max < 0) stand.textContent = t('Luister live naar deze zender; Tools neemt hem dan op, zodat je later een stuk terug kunt.');
  else {
    // Terug gaat vanaf waar je nu luistert: alleen wat nog in de opname past
    keuzes = GD_TERUG.filter(m => achter + m * 60 <= max);
    stand.textContent = !max ? (gd.zonder && Date.now() - gd.zonder > 15e3 ? t('Bij deze zender neemt Tools nu niet op, dus terug kan niet. Staat terugspoelen bij Radio aan?') : t('De opname begint net; zo meteen kun je terug.'))
      : achter > 8 ? t('Je luistert {tijd} achter live. Je kunt nog {rest} verder terug.', { tijd: fmtBehind(achter), rest: gdDuur(Math.max(0, max - achter)) })
      : t('Je luistert live. In de opname kun je tot {max} terug.', { max: gdDuur(max) });
  }
  // Alleen opnieuw opbouwen als de keuzes veranderen (anders verspringt de focus elke paar seconden)
  const sleutel = keuzes.join();
  if (box.dataset.k !== sleutel) {
    box.dataset.k = sleutel;
    box.innerHTML = keuzes.map(m => '<button data-min="' + m + '">' + esc(m >= 60 ? tn(m / 60, '1 uur terug', '{n} uur terug') : t('{n} min terug', { n: m })) + '</button>').join('');
  }
  box.hidden = !keuzes.length;
}
document.addEventListener('click', e => {
  const b = e.target.closest && e.target.closest('#gd-r-terug [data-min]');
  if (b) gdTerug(+b.dataset.min * 60);
});
function gdNa300(){ setTimeout(() => { rdPollOnce(); gdOpname(); gdLiveKaart(); }, 300); }
function gdLive(){ if (!gd.station) return; Android.radioPlay(JSON.stringify(gd.station)); rdState = { status: 'connecting', station: gd.station, title: '' }; plHintSrc('radio'); rdShowNow(); plRender(); setTimeout(() => { gdOpname(); gdLiveKaart(); }, 400); }
function gdNaarLive(){ Android.radioShift('live'); gdNa300(); toast(t('Weer live')); }
/* sec seconden verder terug dan waar je nu luistert (radioShiftTo = seconden achter live) */
function gdTerug(sec){
  const max = gdTerugMax(); if (max <= 0) return;
  gdTerugNaar(Math.min(((rdState.shift && +rdState.shift.behind) || 0) + sec, max));
}
/* Naar doel seconden achter live (binnen de opname) */
function gdTerugNaar(doel){
  const max = gdTerugMax(); if (max <= 0) return;
  doel = Math.max(0, Math.min(doel, max));
  Android.radioShiftTo(doel); gdNa300(); toast(t('Nu {tijd} achter live', { tijd: fmtBehind(doel) }));
}

/* Opnamebuffer: hoe ver terug (minuten, Java kiest uit de vaste keuzes) */
function gdBufferToon(){
  const sel = $('#gd-buffer'), k = gd.info.keuzes || [];
  sel.innerHTML = k.map(m => '<option value="' + m + '"' + (m === gd.info.buffer ? ' selected' : '') + '>' + esc(m >= 60 ? tn(m / 60, 'Eén uur', '{n} uur') : t('{n} minuten', { n: m })) + '</option>').join('');
  $('#gd-buffer-uitleg').textContent = t('Ongeveer {mb} MB opslag zolang de radio speelt; geldt vanaf de volgende keer dat je een zender kiest.', { mb: fmtNum(Math.round((gd.info.buffer || 60) * 60 * gdKbps() * 125 / 1048576)) });
}
/* Zoals RadioGids.bufferBytes: de bitrate van de zender (128–512), onbekend = 192 kbps */
function gdKbps(){ const k = +((gd.station || {}).bitrate) || 0; return k > 0 ? Math.max(128, Math.min(512, k)) : 192; }
function gdBuffer(v){
  if (!Android.radioBufferZet(+v)) { toast(t('Die keuze kent de app niet')); return; }
  gd.info.buffer = +v; gdBufferToon();
}

/* ---------- Uitzendingen van Omny ---------- */
function gdOmnyVraag(prog){
  gd.vraag++; gd.oVraag = gd.vraag; gd.fout = '';
  if (prog) gd.clips = null;
  Android.radioGidsOmny(gd.info.soort || '', prog || '', gd.vraag);
  gdORender();
}
window.onRadioGidsOmny = function(r){
  if (!r || r.vraag !== gd.oVraag) return; // een oudere vraag
  if (r.error) gd.fout = r.error;
  else if (r.programmas) gd.omny = r.programmas;
  else if (r.items && r.programma === gd.prog) gd.clips = r.items;
  if (current === 'radiogids') gdORender();
};
function gdOProg(id){ gd.prog = id || ''; uiPagNul('gdo'); if (gd.prog || !gd.omny) gdOmnyVraag(gd.prog); else gdORender(); }
function gdONaam(id){ const p = (gd.omny || []).find(x => x.id === id); return p ? p.naam : t('Programma'); }
function gdORender(){
  const kop = $('#gd-o-kop'), el = $('#gd-o-lijst'); if (!kop || !el) return;
  if (gd.fout) { kop.innerHTML = ''; el.innerHTML = '<p class="note" style="padding:14px">' + esc(gd.fout) + ' <button class="mini" onclick="gdOmnyVraag(gd.prog)">' + esc(t('Opnieuw')) + '</button></p>'; uiPagZet('#gd-o-pag', ''); return; }
  if (!gd.prog) {
    kop.innerHTML = '';
    if (!gd.omny) { el.innerHTML = '<p class="note wacht" style="padding:14px">' + esc(t('Laden…')) + '</p>'; uiPagZet('#gd-o-pag', ''); return; }
    const pag = uiPagDeel('gdo', gd.omny, gdORender);
    el.innerHTML = pag.rijen.map(p => '<div class="srow"><button class="sbtn gd-oprog" data-id="' + esc(p.id) + '">' +
      (p.beeld ? '<span class="logo"><img src="' + esc(p.beeld) + '" alt="" loading="lazy"></span>' : '<span class="logo">♪</span>') +
      '<span class="stxt"><b translate="no">' + esc(p.naam) + '</b></span><span class="ui-icon stchev" data-icon="chevron-right" aria-hidden="true"></span></button></div>').join('') ||
      '<p class="note" style="padding:14px">' + esc(t('Geen uitzendingen gevonden.')) + '</p>';
    uiPagZet('#gd-o-pag', pag.html);
    return;
  }
  kop.innerHTML = '<button class="mini" onclick="gdOProg(\'\')">' + esc(t('‹ Alle programma\'s')) + '</button><b translate="no">' + esc(gdONaam(gd.prog)) + '</b>';
  if (!gd.clips) { el.innerHTML = '<p class="note wacht" style="padding:14px">' + esc(t('Laden…')) + '</p>'; uiPagZet('#gd-o-pag', ''); return; }
  const pag = uiPagDeel('gdo', gd.clips, gdORender);
  gd.oRijen = pag.rijen;
  el.innerHTML = pag.rijen.map((c, i) => '<div class="srow"><button class="sbtn gd-oclip" data-i="' + i + '">' +
    '<span class="stxt"><b translate="no">' + esc(c.titel) + '</b><small>' + esc(fmtDT(c.start, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) + (c.dur ? ' · ' + gdDuur(c.dur) : '')) + '</small></span>' +
    '<span class="ui-icon" data-icon="play" aria-hidden="true"></span></button></div>').join('') ||
    '<p class="note" style="padding:14px">' + esc(t('Geen uitzendingen gevonden.')) + '</p>';
  uiPagZet('#gd-o-pag', pag.html);
}
function gdDuur(s){ const m = Math.round(s / 60); return m >= 60 ? t('{u} u {m} min', { u: Math.floor(m / 60), m: m % 60 }) : t('{m} min', { m: Math.max(1, m) }); }
document.addEventListener('click', e => {
  const p = e.target.closest && e.target.closest('#gd-o-lijst .gd-oprog');
  if (p) { gdOProg(p.dataset.id); return; }
  const c = e.target.closest && e.target.closest('#gd-o-lijst .gd-oclip');
  if (c) gdOSpeel(+c.dataset.i);
});
/** Een uitzending afspelen in de speler van Podcasts (zonder dat je de podcast hoeft te volgen). */
function gdOSpeel(i){
  const c = (gd.oRijen || [])[i]; if (!c) return;
  const p = (gd.omny || []).find(x => x.id === gd.prog) || {};
  pcPlayEp({ title: c.titel, url: c.audio, type: 'audio/mpeg', date: c.start, dur: c.dur, image: c.beeld || p.beeld || '', desc: c.tekst || '' },
    { id: 'omny-' + gd.prog, title: p.naam || (gd.station && gd.station.name) || '', image: p.beeld || '' });
}
