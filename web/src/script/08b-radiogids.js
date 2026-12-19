/* ---------- Radiogids (wens van Rene, 19-12-2026; Java: RadioGids, brug radioGids*) ----------
   Bij BNR de uitzendingen die BNR zelf op Omny zet (radioGidsOmny → onRadioGidsOmny) en bij elke zender terug in de
   eigen opname (Timeshift, radioShiftTo). Geen weekschema (keuze van Rene, 19-12-2026: zelf invullen wilde hij niet,
   en de site van BNR lezen staan hun voorwaarden niet toe). Namen en titels van Omny zijn tekst van buiten: esc/textContent. */
const gd = { zonder: 0, station: null, info: null, omny: null, prog: '', clips: null, vraag: 0, fout: '' };
/* Hoe ver terug in de opname (minuten) als snelle keuzes */
const GD_TERUG = [5, 15, 30, 60, 120, 180];

function gdKan(){ return typeof Android.radioGids === 'function' && !isPlay(); }
/** De gids van een zender openen (vanuit Radio, een favoriet of de speler). */
function gdOpen(s){
  if (!s || !gdKan()) return;
  gd.station = s; gd.zonder = 0; gd.omny = null; gd.prog = ''; gd.clips = null; gd.fout = '';
  uiPagNul('gdo');
  show('radiogids');
}
function gdEnter(){
  uiLaterScherm('radiogids'); // de inhoud staat pas na het eerste openen in het scherm
  gd.zonder = 0;
  if (!gd.station) { const s = rdState.station || rdState.last || rdFavs[0]; if (!s) { goBack(); return; } gd.station = s; }
  const s = gd.station;
  gd.info = rdJson(Android.radioGids(s.name || '', s.url || '', s.id || ''), {});
  $('#gd-zender').textContent = s.name || '';
  // Zonder uitzendingen (een zender zonder bron) alleen de opname, zonder tabbladen
  $('#gd-tabs-wrap').hidden = !gd.info.omny;
  uiTab('#gd-tabs', gd.info.omny ? 'uitz' : 'opname');
  $('#gd-help-omny').hidden = !gd.info.omny;
  gdBufferToon();
  gdOpname();
  gdKlok();
  if (gd.info.omny && !gd.omny) gdOmnyVraag('');
  else gdORender();
}

/* Zolang de gids open is: elke vijf seconden de stand van de opname bijwerken */
let gdTik = null;
function gdKlok(){
  clearInterval(gdTik);
  gdTik = setInterval(() => { if (current !== 'radiogids') { clearInterval(gdTik); gdTik = null; return; } if (!document.querySelector('#sheet.on')) gdOpname(); }, 5e3);
}
/* Hoeveel seconden achter live de opname reikt, als deze zender nu speelt met een opname; 0 = (nog) geen opname,
   -1 = de zender speelt niet */
function gdTerugMax(){
  if (!gd.station || !rdIsCur(gd.station)) { gd.zonder = 0; return -1; }
  const sh = rdState.shift; if (!sh) { if (!gd.zonder && rdState.status === 'playing') gd.zonder = Date.now(); return 0; }
  gd.zonder = 0;
  return Math.max(0, (+sh.back || 0) + (+sh.behind || 0));
}
function gdOpname(){
  const stand = $('#gd-r-stand'), box = $('#gd-r-terug'), knop = $('#gd-r-knop'); if (!stand) return;
  const max = gdTerugMax(), achter = (rdState.shift && +rdState.shift.behind) || 0;
  let keuzes = [];
  if (max < 0) {
    stand.textContent = t('Luister live naar deze zender; Tools neemt hem dan op, zodat je later een stuk terug kunt.');
    knop.hidden = false; knop.textContent = t('Live luisteren'); knop.onclick = gdLive;
  } else {
    // Terug gaat vanaf waar je nu luistert: alleen wat nog in de opname past
    keuzes = GD_TERUG.filter(m => achter + m * 60 <= max);
    stand.textContent = !max ? (gd.zonder && Date.now() - gd.zonder > 15e3 ? t('Bij deze zender neemt Tools nu niet op, dus terug kan niet. Staat terugspoelen bij Radio aan?') : t('De opname begint net; zo meteen kun je terug.'))
      : achter > 8 ? t('Je luistert {tijd} achter live. Je kunt nog {rest} verder terug.', { tijd: fmtBehind(achter), rest: gdDuur(Math.max(0, max - achter)) })
      : t('Je luistert live. In de opname kun je tot {max} terug.', { max: gdDuur(max) });
    knop.hidden = achter <= 8;
    knop.textContent = t('Terug naar live');
    knop.onclick = () => { Android.radioShift('live'); setTimeout(() => { rdPollOnce(); gdOpname(); }, 300); toast(t('Weer live')); };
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
function gdLive(){ if (!gd.station) return; Android.radioPlay(JSON.stringify(gd.station)); rdState = { status: 'connecting', station: gd.station, title: '' }; plHintSrc('radio'); rdShowNow(); plRender(); setTimeout(gdOpname, 400); }
/* sec seconden verder terug dan waar je nu luistert (radioShiftTo = seconden achter live) */
function gdTerug(sec){
  const max = gdTerugMax(); if (max <= 0) return;
  const doel = Math.min(((rdState.shift && +rdState.shift.behind) || 0) + sec, max);
  Android.radioShiftTo(doel); setTimeout(() => { rdPollOnce(); gdOpname(); }, 300); toast(t('Nu {tijd} achter live', { tijd: fmtBehind(doel) }));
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
  gd.vraag++; gd.fout = '';
  if (prog) gd.clips = null;
  Android.radioGidsOmny(gd.info.soort || '', prog || '', gd.vraag);
  gdORender();
}
window.onRadioGidsOmny = function(r){
  if (!r || r.vraag !== gd.vraag) return; // een oudere vraag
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
