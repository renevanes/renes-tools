/* ---------- Gesprekken uitschrijven ---------- */
let txPoll = null, txTmr = null, txCur = null, txRecs = [], txT = null, txLastRunning = false, txPlayPoll = null;
function txJson(s){ try { return JSON.parse(s); } catch(e){ return {error: 'Onverwachte fout'}; } }
function txInfo(){ return txJson(Android.txInfo()); }
function fmtMs(ms){ const s = Math.floor((ms||0)/1000); const h = Math.floor(s/3600), m = Math.floor(s%3600/60), x = s%60;
  return (h ? h + ':' + String(m).padStart(2,'0') : m) + ':' + String(x).padStart(2,'0'); }
function enterTranscripts(){
  const i = txInfo();
  $('#tx-unsup').style.display = i.supported ? 'none' : 'block';
  $('#tx-files').style.display = i.supported && !i.files ? 'block' : 'none';
  $('#tx-calls').style.display = i.files && !i.calls ? 'block' : 'none';
  $('#tx-lang').value = i.lang || 'nl';
  $('#tx-folder-note').innerHTML = i.folder ? t('Extra map: <b>{map}</b> · <a href="#" onclick="Android.txClearFolder();enterTranscripts();return false">weghalen</a>', { map: esc(i.folder) }) : '';
  $('#tx-models').innerHTML = (i.models || []).map(m =>
    '<div class="row mrow"><label style="flex:1"><input type=radio name=trm value="' + esc(m.id) + '"' + (i.model === m.id ? ' checked' : '') +
    (m.installed ? '' : ' disabled') + ' onchange="Android.txSetModel(this.value)"> ' + esc(m.label) + '</label>' +
    (m.installed ? '<button class="mini" onclick="txDelModel(' + jsq(m.id) + ')">Verwijderen</button>'
                 : '<button class="mini" onclick="txDownload(' + jsq(m.id) + ')">Downloaden</button>') + '</div>').join('');
  $('#tx-home').style.display = i.supported && i.files ? 'block' : 'none';
  $('#tx-search').value = ''; $('#tx-results').innerHTML = '';
  if (i.supported && i.files) { if (!txRecs.length) $('#tx-list').innerHTML = '<p class="note wacht" style="padding:14px">Opnames zoeken…</p>'; setTimeout(txLoad, 30); }
  txAutoRender();
  txPollOnce(); stopTrPoll(); txPoll = setInterval(txPollOnce, 700);
}
function stopTrPoll(){ if (txPoll) { clearInterval(txPoll); txPoll = null; } }
window.onTrChanged = function(){ if (current === 'transcripts') enterTranscripts(); };
function txDownload(id){ const e = Android.txDownload(id); if (e) toast(e); else { $('#tx-result').className = 'result'; txPollOnce(); } }
function txDelModel(id){ askConfirm('Spraakmodel verwijderen?', 'Je kunt het later opnieuw downloaden. Bestaande transcripten blijven bewaard.', 'Verwijderen', () => { Android.txDeleteModel(id); enterTranscripts(); }); }
const TXKIND = {in:'Inkomend', out:'Uitgaand', missed:'Gemist', rejected:'Geweigerd'};
function txLoad(){
  const d = txJson(Android.txList());
  const el = $('#tx-list');
  if (d.error) { el.innerHTML = '<p class=note style="padding:14px">' + esc(d.error) + '</p>'; return; }
  txRecs = d.recordings || [];
  const todo = txRecs.filter(r => !r.done && !r.gone);
  $('#tx-all').textContent = todo.length ? t('Alles uitschrijven ({n})', { n: todo.length }) : t('Alles uitgeschreven');
  $('#tx-all').disabled = !todo.length;
  // Lange lijst: eerst TX_STAP opnames, Meer tonen telkens evenveel erbij
  const nog = txRecs.length - txMax;
  el.innerHTML = txRecs.slice(0, txMax).map((r, i) =>
    '<button onclick="txOpenIdx(' + i + ')"><span class=r1><b translate="no">' + esc(r.name || r.file) + '</b><time>' + esc(fmtD(r.mtime)) + '</time></span>' +
    '<span class=r2>' + (r.kind ? esc(TXKIND[r.kind] || '') + ' · ' : '') + (r.duration ? fmtMs(r.duration) + ' · ' : '') +
    (r.done ? (r.gone ? 'opname verwijderd · ' : '') + '<b class=ok>uitgeschreven</b>' + (r.preview ? ' — ' + esc(r.preview) : '') : 'nog niet uitgeschreven') +
    '</span></button>').join('') + (nog > 0 ? '<button class="tx-meer" id="tx-meer" onclick="txMeer()"><span class=r1><b>' + esc(t('Meer tonen ({n} nog)', { n: nog })) + '</b></span></button>' : '') ||
    '<p class=note style="padding:14px">Geen gespreksopnames gevonden. Zie hieronder hoe je opnemen aanzet.</p>';
}
const TX_STAP = 100; let txMax = TX_STAP;
function txMeer(){ const n = txMax; txMax += TX_STAP; txLoad(); const r = document.querySelectorAll('#tx-list > button[onclick^="txOpenIdx"]')[n]; if (r) r.focus({ preventScroll: true }); }
function txOpenIdx(i){
  const r = txRecs[i]; if (!r) return;
  if (r.done) { txOpen(r.id); return; }
  askConfirm(t('Gesprek uitschrijven?'), t('{gesprek}. Dit duurt even en gaat door als je de app verlaat.', { gesprek: (r.name ? r.name + ' · ' : '') + fmtMs(r.duration) }), t('Uitschrijven'), () => txStart([r.path]));
}
function txStart(paths){
  const e = Android.txStart(JSON.stringify(paths));
  if (e) { toast(e); return; }
  $('#tx-result').className = 'result'; txPollOnce();
}
function txStartAll(){
  const todo = txRecs.filter(r => !r.done && !r.gone);
  if (!todo.length) return;
  const total = todo.reduce((a, r) => a + (r.duration || 0), 0);
  askConfirm(tn(todo.length, '{n} gesprek uitschrijven?', '{n} gesprekken uitschrijven?'), t('Samen {duur} aan opnames. Dit kan een tijd duren; het gaat door als je de app verlaat. Laat de telefoon liefst aan de lader.', { duur: fmtMs(total) }), 'Starten', () => txStart(todo.map(r => r.path)));
}
function txPollOnce(){
  const s = txJson(Android.txStatus());
  $('#tx-run').style.display = s.running ? 'block' : 'none';
  $('#tx-setup').style.display = s.running && s.phase === 'download' ? 'none' : 'block';
  if (s.running) {
    $('#tx-run-title').textContent = s.phase === 'download' ? 'Spraakmodel downloaden' : s.phase === 'decode' ? 'Opname voorbereiden' : 'Uitschrijven';
    $('#tx-run-file').textContent = s.file || '';
    $('#tx-bar').style.width = (s.pct || 0) + '%';
    $('#tx-run-sub').textContent = (s.pct || 0) + '%' + (s.left ? ' · ' + t('nog {n} in de wachtrij', { n: s.left }) : '');
  } else if (txLastRunning) {
    txLastRunning = false;
    const r = $('#tx-result');
    if (s.error || s.failed) { r.textContent = (s.done ? t('{n} gelukt', { n: s.done }) + ', ' : '') + t('{n} mislukt: {fout}', { n: s.failed || 1, fout: t(s.error || '') }); r.className = 'result on error'; }
    else if (s.stopped) { r.textContent = 'Gestopt'; r.className = 'result on other'; }
    else { r.textContent = s.done ? tn(s.done, '✓ {n} gesprek uitgeschreven', '✓ {n} gesprekken uitgeschreven') : t('✓ Spraakmodel klaar'); r.className = 'result on answered'; }
    enterTranscripts();
  }
  txLastRunning = !!s.running;
  const tt = $('#tile-tx-sub');
  if (tt) tt.textContent = s.running ? 'Bezig met uitschrijven…' : 'Opnames omzetten naar tekst';
  $('#tile-tr').classList.toggle('live', !!s.running);
}
function txSearchDo(){
  clearTimeout(txTmr);
  txTmr = setTimeout(() => {
    const q = $('#tx-search').value.trim();
    const box = $('#tx-results');
    $('#tx-list').style.display = q.length >= 2 ? 'none' : 'block';
    $('#tx-actions').style.display = q.length >= 2 ? 'none' : 'flex';
    if (q.length < 2) { box.innerHTML = ''; return; }
    const d = txJson(Android.txSearch(q));
    const ql = q.toLowerCase();
    box.innerHTML = '<div class="clist card">' + ((d.results || []).map(x =>
      '<button data-id="' + esc(x.id) + '" data-ms="' + (+x.from || 0) + '" onclick="txOpen(this.dataset.id, +this.dataset.ms)"><span class=r1><b translate="no">' + esc(x.name) + '</b><time>' + esc(fmtD(x.mtime)) + ' · ' + fmtMs(x.from) + '</time></span>' +
      '<span class=r2 translate="no" style="white-space:normal">' + hl(x.text, ql) + '</span></button>').join('') ||
      '<p class=note style="padding:14px">Niets gevonden.</p>') + '</div>';
  }, 300);
}
function txOpen(id, ms){
  const tt = txJson(Android.txGet(id));
  if (tt.error) { toast(tt.error); return; }
  txCur = id; txT = tt;
  $('#txd-title').textContent = tt.name || tt.file;
  const when = tt.callDate || tt.mtime;
  $('#txd-sub').textContent = fmtDT(when, {weekday:'long', day:'numeric', month:'long', hour:'2-digit', minute:'2-digit'}) +
    ' · ' + fmtMs(tt.duration) + (tt.kind ? ' · ' + (TXKIND[tt.kind] || '') : '') + (tt.number && tt.number !== tt.name ? ' · ' + tt.number : '');
  $('#txd-segs').innerHTML = (tt.segments || []).map((s, i) =>
    '<p class=seg id="seg' + i + '" data-ms="' + (+s.from || 0) + '" onclick="txSegTap(this)"><time>' + fmtMs(s.from) + '</time>' + esc(s.text) + '</p>').join('') ||
    '<p class=note>Er is geen spraak herkend in deze opname.</p>' +
    '<p class=note>Speel de opname af om te controleren of de stemmen hoorbaar zijn. Is de opname stil? Android kan de microfoon tijdens bellen dempen. Gebruik dan de opnamefunctie van je telefoon-app; uitschrijven kan ontbrekende stemmen niet terughalen.</p>' +
    '<p class=note>Hoor je wel spraak? Kies bij Gesprekken uitschrijven het model Nauwkeurig en de juiste taal en probeer het opnieuw. Bij stilte of ruis kan het spraakmodel tekst verzinnen.</p>';
  txSelEnd();
  show('txd');
  if (ms != null) { const i = (tt.segments || []).findIndex(s => s.from >= ms); const el = $('#seg' + Math.max(0, i)); if (el) { el.classList.add('now'); el.scrollIntoView({block:'center'}); } }
}
function txSeek(ms){ const e = Android.txPlay(txCur, String(ms)); if (e) toast(e); else txWatch(); }
function txToggle(){
  const st = txJson(Android.txPlayState());
  if (st.playing) { Android.txPause(); txWatch(); return; }
  txSeek(st.dur && st.pos >= st.dur - 500 ? 0 : (st.pos || 0));
}
function txWatch(){
  if (txPlayPoll) clearInterval(txPlayPoll);
  const tick = () => {
    const st = txJson(Android.txPlayState());
    $('#txd-play').textContent = st.playing ? 'Pauze' : 'Afspelen'; $('#txd-play').dataset.icon=st.playing?'pause':'play';
    const segs = (txT && txT.segments) || [];
    let cur = -1; for (let i = 0; i < segs.length; i++) if (segs[i].from <= st.pos) cur = i;
    document.querySelectorAll('#txd-segs .seg.now').forEach(e => { if (e.id !== 'seg' + cur) e.classList.remove('now'); });
    const el = $('#seg' + cur);
    if (el && !el.classList.contains('now') && st.playing) { el.classList.add('now'); el.scrollIntoView({block:'center', behavior:'smooth'}); }
    if (!st.playing) { clearInterval(txPlayPoll); txPlayPoll = null; }
  };
  tick(); txPlayPoll = setInterval(tick, 400);
}
function leaveTrd(){ if (txPlayPoll) { clearInterval(txPlayPoll); txPlayPoll = null; } Android.txStop(); $('#txd-play').textContent = 'Afspelen'; $('#txd-play').dataset.icon='play'; }
function txExport(id){
  if (!plainOk(id ? 'Het transcript' : 'Elk transcript', () => txExport(id))) return;
  uiBezigNu(t('Transcripten opslaan…'), () => Android.txExport(id || '')).then(r =>
  toast(r.startsWith('ok:') ? tn(+r.slice(3), '✓ {n} transcript opgeslagen in de map Gesprekken', '✓ {n} transcripten opgeslagen in de map Gesprekken') : r));
}
function txDel(){
  askConfirm('Transcript verwijderen?', 'De opname zelf blijft staan; je kunt hem later opnieuw uitschrijven.', 'Verwijderen', () => { Android.txDelete(txCur); show('transcripts'); });
}
function txRedo(){
  if (!txT || !txT.path) return;
  askConfirm('Opnieuw uitschrijven?', 'Handig na het kiezen van een ander spraakmodel of andere taal. Het huidige transcript wordt vervangen.', 'Uitschrijven', () => { show('transcripts'); txStart([txT.path]); });
}

