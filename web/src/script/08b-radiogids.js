/* ---------- Radiogids (wens van Rene, 19-12-2026; Java: RadioGids, brug radioGids*) ----------
   Per zender een eigen weekschema (Rene vult het zelf in), terug naar het begin van een programma in de opname
   (Timeshift, radioShiftTo) en bij BNR de uitzendingen die BNR zelf op Omny zet (radioGidsOmny → onRadioGidsOmny).
   Tijden in het schema zijn wandklok in de app-zone. Namen en titels van Omny zijn tekst van buiten: esc/textContent. */
const gd = { station: null, info: null, dag: '', item: null, omny: null, prog: '', clips: null, vraag: 0, fout: '' };

function gdKan(){ return typeof Android.radioGids === 'function' && !isPlay(); }
/** De gids van een zender openen (vanuit Radio, een favoriet of de speler). */
function gdOpen(s){
  if (!s || !gdKan()) return;
  gd.station = s; gd.dag = rgToday(); gd.omny = null; gd.prog = ''; gd.clips = null; gd.fout = '';
  uiPagNul('gd'); uiPagNul('gdo');
  show('radiogids');
}
function gdLaad(){
  const s = gd.station || {};
  gd.info = rdJson(Android.radioGids(s.name || '', s.url || '', s.id || ''), {});
  if (!gd.info.schema) gd.info.schema = { naam: '', items: [] };
}
function gdEnter(){
  uiLaterScherm('radiogids'); // de inhoud staat pas na het eerste openen in het scherm
  if (!gd.station) { const s = rdState.station || rdState.last || rdFavs[0]; if (!s) { goBack(); return; } gd.station = s; gd.dag = rgToday(); }
  gdLaad();
  $('#gd-zender').textContent = gd.station.name || '';
  $('#gd-tab-terug').hidden = !gd.info.omny;
  if (!gd.info.omny) uiTab('#gd-tabs', 'gids');
  gdBufferToon();
  $('#gd-help-omny').hidden = !gd.info.omny;
  gdRender();
  gdKlok();
  if (gd.info.omny && !gd.omny) gdOmnyVraag('');
  else gdORender();
}

/* Zolang de gids open is: elke halve minuut opnieuw (nu, af, straks en of terug nog kan) */
let gdTik = null;
function gdKlok(){
  clearInterval(gdTik);
  gdTik = setInterval(() => { if (current !== 'radiogids') { clearInterval(gdTik); gdTik = null; return; } if (!document.querySelector('#sheet.on')) gdRender(); }, 30e3);
}
/* Wanneer een programma van het schema op een dag ('JJJJ-MM-DD') loopt: {start, eind} in ms; tot ≤ van = na middernacht. */
function gdTijd(it, dag){
  const start = rgFromLocal(dag, it.van);
  let eind = rgFromLocal(dag, it.tot);
  if (!(eind > start)) eind = rgFromLocal(rgDayAdd(dag, 1), it.tot);
  return { start, eind };
}
/* ISO-weekdag (1 = maandag) van een datum */
function gdIso(dag){ const w = rgWeekday(dag); return w === 0 ? 7 : w; }
/** De programma's van een dag, op volgorde, met hun tijden en stand (nu, af, straks). */
function gdVanDag(dag){
  const items = (gd.info && gd.info.schema && gd.info.schema.items) || [], nu = Date.now(), begin = rgFromLocal(dag, '00:00');
  const van = (d, filter) => items.filter(it => String(it.dagen || '').includes(String(gdIso(d)))).map(it => Object.assign({}, it, gdTijd(it, d))).filter(filter);
  // Ook wat gisteren begon en na middernacht nog loopt (23:00–01:00), zodat het om 00:30 bij vandaag als "nu" staat
  return van(rgDayAdd(dag, -1), x => x.eind > begin).map(x => Object.assign(x, { gisteren: true })).concat(van(dag, () => true))
    .map(x => Object.assign(x, { stand: nu >= x.eind ? 'af' : nu >= x.start ? 'nu' : 'straks' })).sort((a, b) => a.start - b.start);
}
function gdDagNaam(dag){
  const d = rgDayDiff(rgToday(), dag);
  if (d === 0) return t('Vandaag');
  if (d === -1) return t('Gisteren');
  if (d === 1) return t('Morgen');
  return fmtDate(rgFromLocal(dag, '12:00'), { weekday: 'short', day: 'numeric' });
}
function gdRender(){
  if (!gd.info) return;
  const box = $('#gd-dagen'), vandaag = rgToday();
  box.innerHTML = [-3, -2, -1, 0, 1, 2, 3].map(n => {
    const d = rgDayAdd(vandaag, n), aan = d === gd.dag;
    return '<button role="radio" data-d="' + d + '" aria-checked="' + aan + '" tabindex="' + (aan ? 0 : -1) + '" class="' + (aan ? 'on' : '') + '">' + esc(gdDagNaam(d)) + '</button>';
  }).join('');
  const lijst = gdVanDag(gd.dag), pag = uiPagDeel('gd', lijst, gdRender), el = $('#gd-lijst');
  gd.rijen = pag.rijen;
  if (!lijst.length) {
    el.innerHTML = uiEmpty('radio', (gd.info.schema.items || []).length ? t('Op deze dag staat niets in je schema.') : t('Nog geen programma\'s. Vul zelf in wanneer wat op deze zender is.'), '', '');
  } else {
    el.innerHTML = pag.rijen.map((x, i) => '<div class="srow' + (x.stand === 'nu' ? ' playing' : '') + '"><button class="sbtn gd-rij" data-i="' + i + '">' +
      '<span class="gd-tijd">' + esc(fmtHm(x.van)) + '<small>' + esc(fmtHm(x.tot)) + '</small></span>' +
      '<span class="stxt"><b translate="no">' + esc(x.titel) + '</b><small>' + esc(gdStandTekst(x)) + '</small></span></button></div>').join('');
  }
  uiPagZet('#gd-pag', pag.html);
}
function gdStandTekst(x){
  if (x.stand === 'nu') return gdTerugKan(x) ? t('Nu op de radio · terug naar het begin kan') : t('Nu op de radio');
  if (x.stand === 'af') return x.omny ? t('Afgelopen · uitzendingen op Omny') : gdTerugKan(x) ? t('Afgelopen · nog in de opname') : t('Afgelopen');
  return x.omny ? t('Straks · uitzendingen op Omny') : t('Straks');
}
/* Speelt deze zender nu met een opname, en zit het begin van het programma er nog in? Geeft de seconden terug, of 0. */
function gdTerugSec(x){
  if (!gd.station || !rdIsCur(gd.station) || !rdState.shift) return 0;
  const sec = Math.round((Date.now() - x.start) / 1000), totaal = (+rdState.shift.back || 0) + (+rdState.shift.behind || 0);
  return sec > 0 && sec <= totaal ? sec : 0;
}
function gdTerugKan(x){ return gdTerugSec(x) > 0; }
document.addEventListener('click', e => {
  const d = e.target.closest && e.target.closest('#gd-dagen [data-d]');
  if (d) { gd.dag = d.dataset.d; uiPagNul('gd'); gdRender(); const nb = $('#gd-dagen [aria-checked=true]'); if (nb) nb.focus({ preventScroll: true }); return; }
  const r = e.target.closest && e.target.closest('#gd-lijst .gd-rij');
  if (r) gdMenu(+r.dataset.i);
});
document.addEventListener('keydown', e => {
  if (!['ArrowLeft', 'ArrowRight'].includes(e.key) || !e.target.closest || !e.target.closest('#gd-dagen')) return;
  const bs = [...$('#gd-dagen').querySelectorAll('button')], at = bs.indexOf(document.activeElement); if (at < 0) return;
  e.preventDefault();
  const b = bs[Math.max(0, Math.min(bs.length - 1, at + (e.key === 'ArrowRight' ? 1 : -1)))];
  gd.dag = b.dataset.d; uiPagNul('gd'); gdRender(); const nb = $('#gd-dagen [aria-checked=true]'); if (nb) nb.focus({ preventScroll: true });
});
function gdMenu(i){
  const x = (gd.rijen || [])[i]; if (!x) return;
  const acts = [], sec = gdTerugSec(x), live = gd.station && rdIsCur(gd.station);
  if (x.stand === 'nu') {
    if (sec) acts.push(['Terug naar het begin', () => gdNaar(sec), 'repeat']);
    if (!live) acts.push(['Live luisteren', () => gdLive(), 'play']);
    else if (rdState.shift && (+rdState.shift.behind || 0) > 8) acts.push(['Terug naar live', () => { Android.radioShift('live'); setTimeout(rdPollOnce, 300); toast(t('Weer live')); }, 'radio']);
  } else if (x.stand === 'af' && sec) acts.push(['Terugluisteren uit de opname', () => gdNaar(sec), 'repeat']);
  if (x.omny && gd.info.omny) acts.push(['Uitzendingen op Omny', () => { uiTab('#gd-tabs', 'terug', true); gdOProg(x.omny); }, 'headphones']);
  acts.push(['Aanpassen', () => gdBewerk(x.id), 'edit'], ['Verwijderen', () => gdWeg(x.id), 'trash']);
  const sub = fmtHm(x.van) + '–' + fmtHm(x.tot) + ' · ' + gdDagNaam(x.gisteren ? rgDayAdd(gd.dag, -1) : gd.dag);
  openSheet(x.titel, x.stand === 'nu' && !sec && live ? sub + ' · ' + t('het begin zit niet meer in de opname') : sub, acts);
  $('#sheet-title').setAttribute('translate', 'no'); // de naam van Rene, geen tekst van de app
}
function gdLive(){ if (!gd.station) return; Android.radioPlay(JSON.stringify(gd.station)); rdState = { status: 'connecting', station: gd.station, title: '' }; plHintSrc('radio'); rdShowNow(); plRender(); setTimeout(gdRender, 400); }
function gdNaar(sec){ Android.radioShiftTo(sec); setTimeout(() => { rdPollOnce(); gdRender(); }, 300); toast(t('Terug: {tijd}', { tijd: fmtBehind(sec) })); }
function gdWeg(id){
  const s = gd.info.schema, x = (s.items || []).find(i => i.id === id); if (!x) return;
  askConfirm(t('{naam} verwijderen?', { naam: x.titel }), t('Alleen uit je eigen schema; uitzendingen blijven gewoon te beluisteren.'), t('Verwijderen'), () => {
    gdBewaar(Object.assign({}, s, { items: s.items.filter(i => i.id !== id) }));
    gdRender();
  });
}
function gdBewaar(schema){
  const r = rdJson(Android.radioGidsZet(gd.info.sleutel, JSON.stringify(schema)), {});
  if (r.error) { toast(r.error); return false; }
  gd.info.schema = r;
  return true;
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

/* ---------- Eén programma bewerken (s-radiogidsitem) ---------- */
function gdNieuw(){ gd.item = null; show('radiogidsitem'); }
function gdBewerk(id){ gd.item = ((gd.info.schema || {}).items || []).find(i => i.id === id) || null; show('radiogidsitem'); }
function gdiEnter(){
  uiLaterScherm('radiogidsitem');
  if (!gd.info) { goBack(); return; }
  const x = gd.item;
  $('#gdi-kop').textContent = x ? t('Programma aanpassen') : t('Programma toevoegen');
  $('#gdi-titel').value = x ? x.titel : '';
  $('#gdi-van').value = x ? x.van : '07:00';
  $('#gdi-tot').value = x ? x.tot : '09:00';
  const dagen = x ? String(x.dagen) : String(gdIso(gd.dag || rgToday()));
  document.querySelectorAll('#gdi-dagen button').forEach(b => { const aan = dagen.includes(b.dataset.d); b.classList.toggle('on', aan); b.setAttribute('aria-pressed', aan); });
  $('#gdi-weg').hidden = !x;
  $('#gdi-fout').textContent = '';
  $('#gdi-omny-blok').hidden = !gd.info.omny;
  gdiOmnyKeuzes(x ? x.omny || '' : '');
  if (gd.info.omny && !gd.omny) gdOmnyVraag('');
}
function gdiOmnyKeuzes(waarde){
  const sel = $('#gdi-omny'); if (!sel) return;
  const l = gd.omny || [];
  sel.innerHTML = '<option value="">' + esc(t('Geen')) + '</option>' + l.map(p => '<option value="' + esc(p.id) + '" translate="no">' + esc(p.naam) + '</option>').join('');
  if (waarde && !l.some(p => p.id === waarde)) sel.insertAdjacentHTML('beforeend', '<option value="' + esc(waarde) + '">' + esc(t('Gekozen programma')) + '</option>');
  sel.value = waarde || '';
}
document.addEventListener('click', e => {
  const b = e.target.closest && e.target.closest('#gdi-dagen button'); if (!b) return;
  const aan = !b.classList.contains('on'); b.classList.toggle('on', aan); b.setAttribute('aria-pressed', aan);
});
/* Kiest Rene een programma van Omny en is de naam nog leeg, dan die naam */
document.addEventListener('change', e => {
  if (!e.target || e.target.id !== 'gdi-omny') return;
  const p = (gd.omny || []).find(x => x.id === $('#gdi-omny').value);
  if (p && !$('#gdi-titel').value.trim()) $('#gdi-titel').value = p.naam;
});
function gdiBewaar(){
  const titel = $('#gdi-titel').value.trim(), van = $('#gdi-van').value, tot = $('#gdi-tot').value;
  const dagen = [...document.querySelectorAll('#gdi-dagen button.on')].map(b => b.dataset.d).join('');
  const fout = !titel ? t('Geef het programma een naam.') : !dagen ? t('Kies minstens één dag.') : !/^\d\d:\d\d$/.test(van) || !/^\d\d:\d\d$/.test(tot) ? t('Vul een begin- en eindtijd in.') : van === tot ? t('Begin en eind zijn gelijk.') : '';
  if (fout) { $('#gdi-fout').textContent = fout; return; }
  const s = gd.info.schema || { items: [] }, items = (s.items || []).slice();
  const nieuw = { id: gd.item ? gd.item.id : '', titel, dagen, van, tot, omny: gd.info.omny ? $('#gdi-omny').value : (gd.item && gd.item.omny) || '' };
  const at = gd.item ? items.findIndex(i => i.id === gd.item.id) : -1;
  if (at >= 0) items[at] = nieuw; else items.push(nieuw);
  if (!gdBewaar(Object.assign({}, s, { naam: s.naam || (gd.station && gd.station.name) || '', items }))) return;
  toast(t('Bewaard'));
  goBack();
}
function gdiWeg(){ if (!gd.item) return; const id = gd.item.id; goBack(); setTimeout(() => gdWeg(id), 0); }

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
  else if (r.programmas) { gd.omny = r.programmas; if (current === 'radiogidsitem') gdiOmnyKeuzes($('#gdi-omny').value || (gd.item && gd.item.omny) || ''); }
  else if (r.items && r.programma === gd.prog) gd.clips = r.items;
  if (current === 'radiogids') { gdORender(); gdRender(); }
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
