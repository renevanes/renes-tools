/* ---------- SMS-backup ---------- */
let smsPoll = null, smsSearchTmr = null;
function smsInfo(){ try { return JSON.parse(Android.smsInfo()); } catch(e){ return {}; } }
function smsInfoC(){ return cached('smsInfo', 30000, smsInfo); }
function enterSms(){
  uncache('smsInfo');
  const i = smsInfoC();
  $('#sms-perm').style.display = i.perm ? 'none' : 'block';
  $('#sms-perm-btn').textContent = store.get('smsAsked', false) && !i.perm ? 'Instellingen openen' : 'Toegang geven';
  $('#sms-home').style.display = i.perm ? 'block' : 'none';
  $('#sms-contacts').style.display = (i.perm && !i.contacts) ? 'block' : 'none';
  $('#sms-count-note').textContent = i.total ? t('{n} berichten op deze telefoon', { n: fmtNum(i.total) }) +
    (i.lastExport ? ' · ' + t('laatste export {wanneer}', { wanneer: fmtD(i.lastExport) }) : '') : '';
  $('#sms-dest-name').textContent=i.dest?(i.destName||'Gekozen backup-map'):'Nog niet gekozen';
  $('#sms-search').value = ''; $('#sms-results').innerHTML = '';
  if (i.perm) loadSmsList();
  smsPollOnce();
  stopSmsPoll(); smsPoll = setInterval(smsPollOnce, 600);
}
function stopSmsPoll(){ if (smsPoll) { clearInterval(smsPoll); smsPoll = null; } }
window.onSmsChanged = function(){ enterSms(); };
function smsAskPerm(){
  if (store.get('smsAsked', false) && !Android.smsHasPermission()) { Android.openAppSettings(); return; }
  store.set('smsAsked', true); Android.smsRequestPermission();
}
// Geen lange lijst (wens van Rene, 18-12-2026): één pagina gesprekken tegelijk (uiPagDeel); zoeken kijkt in alle berichten
let smsConvs = [];
function loadSmsList(){
  let d; try { d = JSON.parse(Android.smsConversations()); } catch(e){ return; }
  if (d.error) { smsConvs = []; $('#sms-list').innerHTML = '<p class=note style="padding:14px">' + esc(d.error) + '</p>'; uiPagZet('#sms-meer', ''); return; }
  smsConvs = d.conversations || [];
  smsRenderList();
}
function smsRenderList(){
  const el = $('#sms-list'), pag = uiPagDeel('sms', smsConvs, smsRenderList);
  el.innerHTML = pag.rijen.map(cv =>
    '<button onclick="openSms(' + Number(cv.thread) + ',' + jsq(cv.name) + ')">' +
    '<span class=r1><b translate="no">' + esc(cv.name) + '</b><time>' + esc(fmtD(cv.last)) + '</time></span>' +
    '<span class=r2 translate="no">' + esc(cv.lastText || '') + ' · ' + cv.count + '</span></button>').join('');
  if (!smsConvs.length) el.innerHTML = '<p class=note style="padding:14px">Geen sms-berichten gevonden.</p>';
  uiPagZet('#sms-meer', pag.html);
}
let smsChatCur = null;
function openSms(thread, name){ smsChatCur = thread; $('#sms-title').textContent = name; show('smschat'); loadSmsMsgs(); }
function loadSmsMsgs(){
  let msgs; try { msgs = JSON.parse(Android.smsMessages(String(smsChatCur))); } catch(e){ return; }
  const box = $('#sms-msgs');
  if (msgs.error) { box.innerHTML = '<p class=note>' + esc(msgs.error) + '</p>'; return; }
  box.innerHTML = smsRenderMsgs(msgs);
  window.scrollTo(0, document.body.scrollHeight);
}
function smsRenderMsgs(msgs){
  let out = '', lastDay = '';
  for (const m of msgs) {
    const d = new Date(m.t), dd = fmtDate(d, {weekday:'long', day:'numeric', month:'long', year:'numeric'});
    if (dd !== lastDay) { out += '<div class=dsep>' + esc(dd) + '</div>'; lastDay = dd; }
    out += '<div translate="no" class="bub' + (m.me ? ' me' : '') + '">' + esc(m.text || '') +
      '<span class=tm>' + fmtTime(d, {hour:'2-digit', minute:'2-digit'}) + '</span></div>';
  }
  return out || '<p class=note>Geen berichten.</p>';
}
function smsSearchDo(q){
  clearTimeout(smsSearchTmr);
  const sr = $('#sms-results'), cl = $('#sms-list');
  const meer = $('#sms-meer');
  if (!q || q.trim().length < 2) { sr.innerHTML = ''; cl.style.display = 'block'; meer.style.display = ''; return; }
  smsSearchTmr = setTimeout(() => {
    let msgs; try { msgs = JSON.parse(Android.smsSearch(q.trim())); } catch(e){ return; }
    cl.style.display = 'none'; meer.style.display = 'none';
    if (msgs.error) { sr.innerHTML = '<p class=note>' + esc(msgs.error) + '</p>'; return; }
    if (!msgs.length) { sr.innerHTML = '<p class=note style="text-align:center">Niets gevonden</p>'; return; }
    smsZoekUit = msgs; uiPagNul('smsz'); smsZoekTeken();
  }, 250);
}
/* De treffers van zoeken: één pagina tegelijk (uiPagDeel) */
let smsZoekUit = [];
function smsZoekTeken(){
  const msgs = smsZoekUit, pag = uiPagDeel('smsz', msgs, smsZoekTeken);
  $('#sms-results').innerHTML = '<p class=note>' + tn(msgs.length, '{n} resultaat', '{n} resultaten') + '</p><div class="msgs">' + pag.rijen.map(m =>
    '<div translate="no" class="bub' + (m.me ? ' me' : '') + '" onclick="openSms(' + m.thread + ',' + jsq(m.name||'') + ')">' +
    '<span class=snd>' + esc(m.name || '') + '</span>' + esc(m.text || '') +
    '<span class=tm>' + fmtD(m.t) + '</span></div>').join('') + '</div>' + pag.html;
}
function smsExport(){
  if (!plainOk('De sms-backup', smsExport)) return;
  const err = Android.smsExport();
  if (err) { toast(err); return; }
  $('#sms-result').className = 'result'; $('#sms-recovery').style.display='none'; smsLastDone = false; setTimeout(smsPollOnce, 150);
}
function smsErrorText(error){
  const text=String(error||'Controleer de vrije ruimte en probeer opnieuw.');
  return /Bundle.*getParcelable/.test(text)?'De app voor je backup-map gaf geen geldig antwoord. Probeer opnieuw, of kies een map op je telefoon met Andere backup-map.':text;
}
let smsLastDone = false;
function smsPollOnce(){
  let s; try { s = JSON.parse(Android.smsStatus()); } catch(e){ return; }
  $('#sms-run').style.display = s.running ? 'block' : 'none';
  $('#sms-home').style.display = (s.running || !smsInfoC().perm) ? 'none' : 'block';
  if (s.running) {
    $('#sms-recovery').style.display='none';
    const pct = s.total ? 100 * s.done / s.total : 0;
    $('#sms-bar').style.width = pct.toFixed(0) + '%';
    $('#sms-run-count').textContent = t('{n} van {totaal} berichten', { n: s.done || 0, totaal: s.total || 0 });
  } else if (s.ok !== undefined && !smsLastDone) {
    smsLastDone = true;
    const r = $('#sms-result');
    r.innerHTML = s.ok ? uiIcon('check')+' '+t('{n} berichten geëxporteerd naar de map SMS backup', { n: esc(s.count) }) : '<strong>' + t('Exporteren niet gelukt') + '</strong><p style="margin:6px 0 0">'+esc(smsErrorText(s.error))+'</p>';
    r.className = 'result on ' + (s.ok ? 'answered' : 'error');
    $('#sms-recovery').style.display=s.ok?'none':'flex';
    enterSms();
  }
  refreshSmsTile(s);
}
function refreshSmsTile(s){
  const tile = $('#tile-sms'); if (!tile) return;
  tile.classList.toggle('live', !!(s && s.running));
  const sub = $('#tile-sms-sub');
  if (sub) { const i = smsInfoC(); sub.textContent = (s && s.running) ? 'Bezig met exporteren…' : (i.lastExport ? t('Laatste export: {wanneer}', { wanneer: fmtD(i.lastExport) }) : t('Bewaar je sms-berichten')); }
}

