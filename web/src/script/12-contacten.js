/* ---------- Contacten ---------- */
let ctTmr = null, ctCur = null, ctCurId = '', cvCur = 0;
function ctInfo(){ try { return JSON.parse(Android.contactsInfo()); } catch(e){ return {}; } }
function ctJson(s){ try { return JSON.parse(s); } catch(e){ return {error: 'Onverwachte fout'}; } }
function enterContacts(){
  const i = ctInfo();
  $('#ct-perm').style.display = i.perm ? 'none' : 'block';
  $('#ct-perm-btn').textContent = store.get('ctAsked', false) && !i.perm ? 'Instellingen openen' : 'Toegang geven';
  $('#ct-home').style.display = i.perm ? 'block' : 'none';
  $('#ct-fab').style.display = i.perm ? 'block' : 'none';
  if (!i.perm) return;
  const sn = ctJson(Android.contactsSnapshot());
  if (sn.error) toast(sn.error); else if (sn.v > 1) toast(t('Wijzigingen vastgelegd als versie {n}', { n: sn.v }));
  ctLoad();
}
window.onContactsChanged = function(){ if (current === 'contacts') enterContacts(); };
function ctAskPerm(){
  if (store.get('ctAsked', false) && !ctInfo().perm) { Android.openAppSettings(); return; }
  store.set('ctAsked', true); Android.contactsRequestPermission();
}
function ctSearchDo(){ clearTimeout(ctTmr); ctTmr = setTimeout(() => { uiPagNul('ct'); ctLoad(); }, 250); }
function ctLoad(){
  const d = ctJson(Android.contactsList($('#ct-search').value.trim()));
  const el = $('#ct-list');
  if (d.error) { el.innerHTML = '<p class=note style="padding:14px">' + esc(d.error) + '</p>'; return; }
  $('#ct-ver').textContent = t('{n} contacten', { n: fmtNum(d.total || 0) }) +
    (d.version ? ' · ' + t('versie {n} van {wanneer}', { n: d.version, wanneer: fmtD(d.versionT) }) : '');
  ctLijst = d.contacts || [];
  ctTeken();
}
/* Geen lange lijst (wens van Rene, 18-12-2026): één pagina contacten tegelijk (uiPagDeel) */
let ctLijst = [];
function ctTeken(){
  const el = $('#ct-list'), pag = uiPagDeel('ct', ctLijst, ctTeken);
  el.innerHTML = (pag.rijen.map(c =>
    '<button data-k="' + esc(c.k) + '" data-id="' + esc(c.id) + '" onclick="ctOpen(this.dataset.k, this.dataset.id)"><span class=r1><b translate="no">' + (c.fav ? '★ ' : '') + (c.n ? esc(c.n) : t('(zonder naam)')) + '</b>' +
    (c.u ? '<time>' + esc(fmtD(c.u)) + '</time>' : '') + '</span><span class=r2 translate="no">' + esc(c.sub || '') + '</span></button>').join('')
    || '<p class=note style="padding:14px">Geen contacten gevonden.</p>');
  uiPagZet('#ct-pag', pag.html); // buiten de lijst: de knoppen van de lijst zijn rijen
}
let ctDetail = null;
const ctRegioOud = new Set(); // schermen die opnieuw getekend moeten na een andere klok of datumnotatie (ctRegioNa)
function ctOpen(k, id){ ctCur = k; ctCurId = id || ''; ctRegioOud.delete('contact'); show('contact'); ctRenderDetail(); }
function ctRenderDetail(){
  const d = ctJson(Android.contactsDetail(ctCur, String(ctCurId)));
  if (d.error) { toast(d.error); show('contacts'); return; }
  ctDetail = d; ctCur = d.k; ctCurId = String(d.id);
  $('#ctd-title').textContent = d.n || t('Contact');
  const f = d.f || {};
  $('#ctd-fields').innerHTML = Object.keys(f).filter(k => k !== 'Naam').map(k =>
    '<dt>' + esc(t(k)) + '</dt><dd translate="no">' + esc(ctWaarde(k, f[k], true)).replace(/\n/g, '<br>') + '</dd>').join('') +
    (d.u ? '<dt>Laatst gewijzigd</dt><dd>' + esc(fmtFull(d.u)) + '</dd>' : '');
  ctRenderCalls(d);
  const h = d.history || [];
  $('#ctd-hist').innerHTML = h.length ? h.map(x =>
    '<div class=hist><b>' + t({'+': 'Toegevoegd', '-': 'Verwijderd', '~': 'Gewijzigd'}[x.kind] || '') + '</b> <small>' + t('versie {n}', { n: x.v }) + ' · ' + esc(fmtFull(x.t)) + '</small>' +
    (x.kind === '~' ? ctChanges(x.d) : '') + '</div>').join('')
    : '<p class=note style="margin:0">Nog geen wijzigingen sinds de eerste versie.</p>';
}
/** Oproepen met dit contact (alle nummers van het contact). */
let ctCallNums = [];
function ctRenderCalls(d){
  const box = $('#ctd-calls');
  ctCallNums = ((d.f || {}).Telefoon || '').split('\n').map(x => x.replace(/ \([^)]*\)$/, '').trim()).filter(Boolean);
  if (SOLO || !ctCallNums.length || !Android.callsHasPermission()) { box.style.display = 'none'; return; } // losse app: geen oproepen van een andere tool
  let r; try { r = JSON.parse(Android.callsList(JSON.stringify({ numbers: ctCallNums }))); } catch(e){ box.style.display = 'none'; return; }
  box.style.display = 'block';
  if (!r.count) { $('#ctd-calls-body').innerHTML = '<p class=note style="margin:0">Geen oproepen met dit contact in de oproepgeschiedenis.</p>'; return; }
  $('#ctd-calls-body').innerHTML =
    '<p class=note style="margin-top:0">' + t('{n} oproepen · {in} inkomend, {uit} uitgaand, {gemist} gemist · samen {duur}', { n: r.count, in: r.in || 0, uit: r.out || 0, gemist: r.missed || 0, duur: fmtHours((r.secIn||0) + (r.secOut||0)) }) + '</p>' +
    '<div class="clist calls">' + (r.calls || []).slice(0, 5).map(c =>
      '<div class="crow ' + esc(c.kind) + '"><span class=r1><b><span class=k>' + esc(c.label) + '</span></b><time>' + esc(fmtCallSpan(c)) + '</time></span>' +
      '<span class=r2>' + (c.number ? esc(c.number) : '') + (c.duration ? ' · ' + fmtCallDur(c.duration) : '') + '</span></div>').join('') + '</div>' +
    '<button class="big ghost" style="margin-top:10px" onclick="callsForPerson(ctDetail.n || \'Contact\', ctCallNums)">' + t('Alle {n} oproepen bekijken', { n: r.count }) + '</button>';
}
/* Een andere klok of datumnotatie (Regio en taal): een contact of versie die al getekend was, opnieuw tekenen.
 * Open = meteen, anders bij de volgende keer tonen (ctRegioNa vanuit show). */
addEventListener('regiochange', () => { ctRegioOud.add('contact'); ctRegioOud.add('cversion'); if (typeof current !== 'undefined') ctRegioNa(current); });
function ctRegioNa(name){
  if (!ctRegioOud.delete(name)) return;
  if (name === 'contact' && ctDetail) ctRenderDetail();
  if (name === 'cversion' && cvCur) cvRender();
}
function fmtFull(tt){ return fmtDT(tt, {day:'numeric', month:'short', year:'numeric', hour:'2-digit', minute:'2-digit'}); }
/** Een veld zoals Rene het leest: een verjaardag in de notatie van Regio en taal (Android bewaart hem als tekst). */
const CT_DATUM = new Set(['Verjaardag']);
function ctWaarde(k, v, leeftijd){ return CT_DATUM.has(k) && v ? String(v).split('\n').map(x => fmtDatumVrij(x, leeftijd)).join('\n') : v; }
function ctChanges(d){
  return '<ul class=chg>' + (d || []).map(c => '<li><span>' + esc(t(c[0])) + '</span>' +
    (c[1] ? '<del translate="no">' + esc(ctWaarde(c[0], c[1])).replace(/\n/g, '<br>') + '</del>' : '') +
    (c[2] ? '<ins translate="no">' + esc(ctWaarde(c[0], c[2])).replace(/\n/g, '<br>') + '</ins>' : '') + '</li>').join('') + '</ul>';
}
function ctEdit(){ if (ctDetail) Android.contactsEdit(ctCur, String(ctDetail.id)); }
function enterVersions(){
  const d = ctJson(Android.contactsVersions());
  const el = $('#cv-list');
  if (d.error) { el.innerHTML = '<p class=note style="padding:14px">' + esc(d.error) + '</p>'; return; }
  el.innerHTML = (d.versions || []).map(v =>
    '<button onclick="cvOpen(' + v.v + ')"><span class=r1><b>' + t('Versie {n}', { n: v.v }) + '</b><time>' + esc(fmtFull(v.t)) + '</time></span>' +
    '<span class=r2>' + t('{n} contacten', { n: v.count }) + ' · ' + (v.first ? t('eerste versie') :
      [v.added ? t('+{n} nieuw', { n: v.added }) : '', v.changed ? t('~{n} gewijzigd', { n: v.changed }) : '', v.removed ? t('−{n} verwijderd', { n: v.removed }) : ''].filter(Boolean).join(' · ')) +
    '</span></button>').join('') || '<p class=note style="padding:14px">Nog geen versies.</p>';
}
function cvOpen(v){ cvCur = v; ctRegioOud.delete('cversion'); show('cversion'); cvRender(); }
function cvRender(){
  const d = ctJson(Android.contactsVersion(String(cvCur)));
  if (d.error) { toast(d.error); return; }
  $('#cvd-title').textContent = t('Versie {n}', { n: d.v });
  $('#cvd-sum').textContent = fmtFull(d.t) + ' · ' + t('{n} contacten', { n: d.count }) + (d.first ? ' · ' + t('eerste versie') : '');
  $('#cvd-export').style.display = d.full ? 'block' : 'none';
  const groups = [['-', 'Verwijderd'], ['~', 'Gewijzigd'], ['+', 'Nieuw']];
  $('#cvd-list').innerHTML = groups.map(([k, label]) => {
    const l = (d.changes || []).filter(x => x.kind === k); if (!l.length) return '';
    return '<div class=card><h2>' + t(label) + ' (' + l.length + ')</h2>' + l.map(x =>
      '<div class=hist><b>' + esc(x.n || '(zonder naam)') + '</b>' +
      (k === '-' ? (x.restored ? ' <button class="mini" disabled>Teruggezet</button>'
        : ' <button class="mini" data-k="' + esc(x.k) + '" onclick="cvRestore(this.dataset.k, this)">Terugzetten</button>') : '') +
      ctChanges(k === '~' ? x.d : (x.d || []).filter(c => c[0] !== 'Naam')) + '</div>').join('') + '</div>';
  }).join('') || (d.first ? '' : '<p class=note>Geen wijzigingen.</p>');
}
function cvRestore(k, btn){
  const i = ctInfo();
  if (!i.write) { toast('Geef eerst toestemming om contacten te wijzigen'); Android.contactsRequestPermission(); return; }
  askConfirm('Contact terugzetten?', 'Het contact wordt opnieuw aangemaakt op deze telefoon, met de gegevens van vóór het verwijderen.', 'Terugzetten', () => {
    const r = Android.contactsRestore(String(cvCur), k);
    if (r.startsWith('ok:')) { toast(t('✓ {naam} is teruggezet', { naam: r.slice(3) })); btn.disabled = true; btn.textContent = t('Teruggezet'); }
    else toast(r);
  });
}
function ctExport(v){
  if (!plainOk('De contactenlijst', () => ctExport(v))) return;
  uiBezigNu(t('Contacten opslaan…'), () => Android.contactsExport(String(v || 0))).then(r =>
  toast(r.startsWith('ok:') ? t('✓ {n} contacten opgeslagen in de map Contacten backup', { n: r.slice(3) }) : t(r)));
}

