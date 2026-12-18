/* ---------- Bestanden: bladeren, openen en beheren (prullenbak) ---------- */
// Java (BestandenBridge) leest en verandert alleen binnen de opslag van de telefoon (Bestanden.binnen: geen ..,
// niet in de prullenbak). Namen van bestanden en mappen zijn gegevens: textContent/esc en translate="no".
const BS_SCHERMEN = ['bestanden', 'bestandenprul', 'bestandenset'];
const BS_STAP = 100;
// Wat de Documentlezer opent (zoals Bestanden.openMet): in een losse app gaat dat naar een andere app.
const BS_LEZER = new Set(['docx', 'docm', 'doc', 'xlsx', 'xlsm', 'xls', 'pptx', 'ppt', 'odt', 'ods', 'odp', 'rtf', 'txt', 'md', 'markdown',
  'csv', 'tsv', 'json', 'xml', 'htm', 'html', 'log', 'eml', 'msg', 'zip', 'epub']);
let bs = { d: null, plek: '0', pad: null, items: [], meer: false, keuze: new Set(), plak: null, max: BS_STAP, fout: '', lang: 0, pmax: BS_STAP, prul: null };

function bsOud(){ return typeof Android.bestanden !== 'function'; }
function bsCfg(){
  const c = store.get('bestanden', {}) || {};
  return { sort: ['naam', 'datum', 'grootte', 'soort'].includes(c.sort) ? c.sort : 'naam', mappenEerst: c.mappenEerst !== false, verborgen: c.verborgen === true };
}
function bsCfgZet(k, v){ const c = bsCfg(); c[k] = v; store.set('bestanden', c); }
function bsLaad(){ bs.d = bsOud() ? null : rdJson(Android.bestanden(), null); return bs.d; }
function bsPlekNaam(id){ const p = ((bs.d && bs.d.plekken) || []).find(x => x.id === id); return p ? p.naam : t('Opslag'); }
function bsExt(n){ const i = String(n).lastIndexOf('.'); return i > 0 ? String(n).slice(i + 1).toLowerCase() : ''; }
function bsIcoon(it){
  if (it.d) return 'folder';
  const e = bsExt(it.n);
  if (['jpg', 'jpeg', 'png', 'webp', 'gif', 'heic'].includes(e)) return 'image';
  if (['mp3', 'm4a', 'aac', 'ogg', 'opus', 'wav', 'flac'].includes(e)) return 'music';
  if (['mp4', 'm4v', 'webm', 'mkv', '3gp'].includes(e)) return 'play';
  if (e === 'apk') return 'download';
  return 'document';
}
/** Stukjes tekst met een puntje ertussen (vertaald als geheel, niet aan elkaar geplakt). */
function bsSamen(...delen){ const l = delen.filter(Boolean); return l.length ? l.reduce((a, b) => t('{a} · {b}', { a, b })) : ''; }
function bsPadVan(naam){ return bs.pad ? bs.pad + '/' + naam : naam; }

function bsEnter(name, prev){
  if (BS_SCHERMEN.includes(name)) {
    bsLaad();
    if (name === 'bestanden') {
      // Van buiten Bestanden (niet terug uit de instellingen, de prullenbak of een geopend bestand): weer bij het begin
      if (!BS_SCHERMEN.includes(prev) && prev !== 'doclezer' && prev !== 'melden') { bs.pad = null; bs.keuze.clear(); bs.plak = null; }
      bsRender();
    } else if (name === 'bestandenprul') bspLaad();
    else bssRender();
    return;
  }
  // Bestanden verlaten (niet naar een geopend bestand): niets meer gekozen of klaar om te plakken
  if (BS_SCHERMEN.includes(prev) && name !== 'doclezer' && name !== 'melden') { bs.keuze.clear(); bs.plak = null; bs.prul = null; }
}

/* ---------- tekenen ---------- */
function bsRender(){
  const oud = bsOud(), d = bs.d || {};
  $('#bs-oud').hidden = !oud;
  $('#bs-set').hidden = oud;
  const toegang = !oud && d.ok !== false && d.toegang === true;
  $('#bs-toegang').hidden = oud || toegang;
  $('#bs-start').hidden = !toegang || bs.pad !== null;
  $('#bs-map').hidden = !toegang || bs.pad === null;
  if (!toegang) { bs.pad = null; bsOnder(); return; }
  if (bs.pad === null) bsStart(); else bsMap();
  bsOnder();
}
function bsStart(){
  const d = bs.d || {};
  const pl = $('#bs-plekken'); pl.textContent = '';
  (d.plekken || []).forEach(p => {
    const vrij = p.totaal ? t('{vrij} vrij van {totaal}', { vrij: fmtSize(p.vrij || 0), totaal: fmtSize(p.totaal) }) : '';
    pl.appendChild(bsStRij(p.soort === 'intern' ? 'smartphone' : 'save', p.naam, vrij, () => bsGa(p.id, ''), true));
  });
  const sn = $('#bs-snel'); sn.textContent = '';
  const namen = { Download: t('Downloads'), Documents: t('Documenten'), DCIM: t('Camera'), Pictures: t('Afbeeldingen'), Music: t('Muziek'), Movies: t("Video's") };
  (d.snel || []).forEach(s => sn.appendChild(bsStRij(s.icoon || 'folder', namen[s.pad] || s.pad, s.pad, () => bsGa(s.plek, s.pad), false)));
  $('#bs-snel').hidden = $('#bs-snelkop').hidden = !(d.snel || []).length;
  const n = d.prullenbak || 0;
  $('#bs-prulstand').textContent = bsSamen(n ? tn(n, 'Eén item', '{n} items') : t('Leeg'), d.inst && d.inst.prullenbak === false
    ? t('uit: verwijderen is meteen voorgoed') : tn((d.inst && d.inst.dagen) || 30, 'Eén dag bewaard', '{n} dagen bewaard'));
}
/* Een rij zoals in een overzicht (.strow). gegevens = de naam komt van de telefoon (niet vertalen). */
function bsStRij(icoon, titel, sub, fn, gegevens){
  const b = document.createElement('button'); b.type = 'button'; b.className = 'strow'; b.onclick = fn;
  const ic = document.createElement('span'); ic.className = 'stic'; ic.innerHTML = uiIcon(icoon);
  const tx = document.createElement('span'); tx.className = 'sttxt';
  const bb = document.createElement('b'); bb.textContent = titel; if (gegevens) bb.setAttribute('translate', 'no');
  const sm = document.createElement('small'); sm.textContent = sub || ''; sm.setAttribute('translate', 'no');
  tx.append(bb, sm);
  const ch = document.createElement('span'); ch.className = 'ui-icon stchev'; ch.dataset.icon = 'chevron-right';
  b.append(ic, tx, ch);
  return b;
}
function bsGa(plek, pad){
  bs.plek = plek; bs.pad = pad || ''; bs.max = BS_STAP; bs.keuze.clear(); bs.fout = '';
  const z = $('#bs-zoek'); if (z) z.value = '';
  bsLijstLaad(); bsRender();
  const l = $('#bs-pad'); if (l) l.scrollLeft = l.scrollWidth;
}
function bsLijstLaad(){
  const r = rdJson(Android.bestandenLijst(bs.plek, bs.pad || ''), {}) || {};
  if (r.ok) { bs.items = r.items || []; bs.meer = !!r.meer; bs.fout = ''; bs.pad = r.pad || ''; }
  else { bs.items = []; bs.meer = false; bs.fout = r.fout || t('Deze map kan niet gelezen worden'); }
  for (const k of [...bs.keuze]) if (!bs.items.some(i => i.n === k)) bs.keuze.delete(k);
}
function bsGesorteerd(){
  const c = bsCfg(), zoek = (($('#bs-zoek') || {}).value || '').trim().toLowerCase();
  let l = bs.items.filter(i => (c.verborgen || !i.n.startsWith('.')) && (!zoek || i.n.toLowerCase().includes(zoek)));
  const naam = (a, b) => a.n.localeCompare(b.n, undefined, { numeric: true, sensitivity: 'base' });
  const per = { naam, datum: (a, b) => (b.t || 0) - (a.t || 0) || naam(a, b), grootte: (a, b) => (b.s || 0) - (a.s || 0) || naam(a, b),
    soort: (a, b) => bsExt(a.n).localeCompare(bsExt(b.n)) || naam(a, b) }[c.sort];
  l.sort((a, b) => (c.mappenEerst && a.d !== b.d ? (a.d ? -1 : 1) : 0) || per(a, b));
  return l;
}
function bsMap(){
  // Het pad: de plek en elke map, elk een knop
  const pad = $('#bs-pad'); pad.textContent = '';
  const delen = bs.pad ? bs.pad.split('/') : [];
  const stuk = (tekst, p, laatste, gegevens) => {
    const b = document.createElement('button'); b.type = 'button'; b.className = 'bs-stuk'; b.textContent = tekst;
    if (gegevens) b.setAttribute('translate', 'no');
    if (laatste) b.setAttribute('aria-current', 'location'); else b.onclick = () => bsGa(bs.plek, p);
    pad.appendChild(b);
  };
  stuk(bsPlekNaam(bs.plek), '', !delen.length, true);
  delen.forEach((m, i) => { const s = document.createElement('span'); s.className = 'bs-sep'; s.setAttribute('aria-hidden', 'true'); s.textContent = '›'; pad.appendChild(s); stuk(m, delen.slice(0, i + 1).join('/'), i === delen.length - 1, true); });

  const box = $('#bs-lijst'), stand = $('#bs-stand');
  box.textContent = '';
  if (bs.fout) { stand.textContent = bs.fout; $('#bs-meer').hidden = true; return; }
  const l = bsGesorteerd(), zoek = ($('#bs-zoek').value || '').trim();
  const mappen = l.filter(i => i.d).length;
  stand.textContent = !bs.items.length ? '' : bsSamen(tn(mappen, 'Eén map', '{n} mappen'), tn(l.length - mappen, 'één bestand', '{n} bestanden'), bs.meer && t('niet alles getoond'));
  if (!l.length) {
    box.innerHTML = zoek ? uiEmpty('search', t('Niets gevonden in deze map.')) : uiEmpty('folder', t('Deze map is leeg.'));
    $('#bs-meer').hidden = true; return;
  }
  l.slice(0, bs.max).forEach(it => box.appendChild(bsRij(it)));
  $('#bs-meer').hidden = l.length <= bs.max;
}
function bsInfoTekst(it){
  const wanneer = it.t ? fmtDT(it.t, { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' }) : '';
  return it.d ? (wanneer ? t('Map · {wanneer}', { wanneer }) : t('Map')) : bsSamen(fmtSize(it.s || 0), wanneer);
}
function bsRij(it){
  const kies = bs.keuze.size > 0, gekozen = bs.keuze.has(it.n);
  const rij = document.createElement('div'); rij.className = 'bs-rij'; rij.classList.toggle('gekozen', gekozen); rij.setAttribute('role', 'listitem');
  const b = document.createElement('button'); b.type = 'button'; b.className = 'bs-hoofd';
  if (kies) b.setAttribute('aria-pressed', String(gekozen));
  const ic = document.createElement('span'); ic.className = 'bs-ic'; ic.innerHTML = uiIcon(gekozen ? 'check' : bsIcoon(it));
  const tx = document.createElement('span'); tx.className = 'bs-tx';
  const n = document.createElement('b'); n.textContent = it.n; n.setAttribute('translate', 'no');
  const sm = document.createElement('small'); sm.textContent = bsInfoTekst(it);
  tx.append(n, sm); b.append(ic, tx);
  b.onclick = () => { if (Date.now() - bs.lang < 700) return; if (bs.keuze.size) bsKies(it.n); else bsTik(it); };
  b.addEventListener('contextmenu', e => { e.preventDefault(); bs.lang = Date.now(); bsKies(it.n); });
  const m = document.createElement('button'); m.type = 'button'; m.className = 'icon-btn bs-menu';
  m.setAttribute('aria-label', t('Meer voor {naam}', { naam: it.n })); m.innerHTML = uiIcon('more');
  m.onclick = () => bsMenu(it);
  rij.append(b, m);
  return rij;
}
function bsMeer(){ bs.max += BS_STAP; bsMap(); const r = document.querySelectorAll('#bs-lijst .bs-hoofd')[bs.max - BS_STAP]; if (r) r.focus(); }
function bsZoek(){ bs.max = BS_STAP; bsMap(); }

/* De balk onderin: wat gekozen is, of wat klaar staat om te plakken */
function bsOnder(){
  const kies = bs.pad !== null && bs.keuze.size > 0;
  $('#bs-keuze').hidden = !kies;
  if (kies) {
    $('#bs-keuzen').textContent = tn(bs.keuze.size, 'Eén gekozen', '{n} gekozen');
    $('#bs-keuzedeel').hidden = [...bs.keuze].some(n => (bs.items.find(i => i.n === n) || {}).d);
  }
  const plak = !kies && !!bs.plak && bs.pad !== null;
  $('#bs-plak').hidden = !plak;
  if (plak) {
    $('#bs-plaktxt').textContent = bs.plak.actie === 'kopieer' ? tn(bs.plak.paden.length, 'Eén item kopiëren', '{n} items kopiëren')
      : tn(bs.plak.paden.length, 'Eén item verplaatsen', '{n} items verplaatsen');
    $('#bs-plakknop').disabled = bs.plak.actie === 'verplaats' && bs.plak.plek === bs.plek && bs.plak.map === bs.pad;
  }
  document.body.classList.toggle('bs-onderbalk', kies || plak);
}

/* ---------- tikken en kiezen ---------- */
function bsTik(it){
  if (it.d) { bsGa(bs.plek, bsPadVan(it.n)); return; }
  bsOpen(it);
}
function bsKies(naam){
  if (bs.keuze.has(naam)) bs.keuze.delete(naam); else bs.keuze.add(naam);
  Android.vibrate(10); bsMap(); bsOnder();
}
function bsAllesKiezen(){ bsGesorteerd().forEach(i => bs.keuze.add(i.n)); bsMap(); bsOnder(); }
function bsKeuzeWeg(){ bs.keuze.clear(); bsMap(); bsOnder(); }
/** Terug: eerst de keuze weg, dan een map omhoog, dan naar het begin. true = gedaan. */
function bsTerug(){
  if (bs.pad === null) return false;
  if (bs.keuze.size) { bsKeuzeWeg(); return true; }
  if (bs.pad) { bsGa(bs.plek, bs.pad.split('/').slice(0, -1).join('/')); return true; }
  bs.pad = null; bsLaad(); bsRender(); return true;
}

/* ---------- openen ---------- */
function bsOpen(it){
  const pad = bsPadVan(it.n);
  // In een losse app kan de Documentlezer niet: dan een andere app
  if (BS_LEZER.has(bsExt(it.n)) && typeof soloOk === 'function' && !soloOk('doclezer')) { bsElders(pad); return; }
  const r = rdJson(Android.bestandenOpen(bs.plek, pad), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dit bestand kan niet worden geopend')); return; }
  if (r.met === 'lezer') bsNaarLezer();
}
function bsNaarLezer(){
  if (typeof dl !== 'undefined') { dl.bezig = true; dl.item = false; if (dl.r) dl.r.houden = false; dl.diepte = 0; }
  jumpTo('doclezer');
}
function bsElders(pad){ const r = rdJson(Android.bestandenElders(bs.plek, pad), {}) || {}; if (!r.ok) toast(r.fout || t('Dat lukte niet')); }
window.onBestandenOpen = function(r){ if (typeof dl !== 'undefined' && current === 'doclezer') dl.bezig = false; toast((r && r.fout) || t('Dat lukte niet')); };
function bsDeel(paden){ const r = rdJson(Android.bestandenDeel(bs.plek, JSON.stringify(paden)), {}) || {}; if (!r.ok) toast(r.fout || t('Delen lukte niet')); }
function bsDeelKeuze(){ bsDeel([...bs.keuze].map(bsPadVan)); }

/* Naar de documentenkluis (een eigen hulpfunctie: een losse app filtert menukeuzes die naar een andere tool gaan) */
function bsNaarKluis(pad){ klMetKluis(() => { uiBezig(t('Bezig met bewaren in de kluis…'), 'onBestandenKluis'); Android.bestandenNaarKluis(bs.plek, pad); }); }
window.onBestandenKluis = function(r){ toast(r && r.ok ? t('Bewaard in de documentenkluis') : ((r && r.fout) || t('Bewaren in de kluis lukte niet.'))); };

/* ---------- menu per item ---------- */
function bsMenu(it){
  const pad = bsPadVan(it.n), kluis = !it.d && typeof Android.kluisList === 'function' && !(typeof isPlay === 'function' && isPlay());
  const acts = [
    [t('Openen'), () => bsTik(it), it.d ? 'folder' : 'document'],
  ];
  if (!it.d) acts.push([t('Openen met een andere app'), () => bsElders(pad), 'external'], [t('Delen'), () => bsDeel([pad]), 'share']);
  acts.push([t('Kiezen'), () => bsKies(it.n), 'check'],
    [t('Hernoemen'), () => bsHernoem(it), 'edit'],
    [t('Kopiëren'), () => bsKlaarZetten('kopieer', [it.n]), 'copy'],
    [t('Verplaatsen'), () => bsKlaarZetten('verplaats', [it.n]), 'right']);
  if (kluis) acts.push([t('Naar de documentenkluis'), () => bsNaarKluis(pad), 'lock']);
  acts.push([t('Eigenschappen'), () => bsInfo(it), 'info'], [t('Verwijderen'), () => bsWeg([it.n]), 'trash']);
  openSheet(it.n, bsInfoTekst(it), acts);
  const tt = $('#sheet-title'); if (tt) tt.setAttribute('translate', 'no');
}
function bsInfo(it){
  const r = rdJson(Android.bestandenInfo(bs.plek, bsPadVan(it.n)), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet')); return; }
  const regels = [t('Waar: {plek}', { plek: bsPlekNaam(bs.plek) + '/' + bsPadVan(it.n) }),
    t('Grootte: {grootte}', { grootte: fmtSize(r.s || 0) + (r.afgekapt ? '+' : '') })];
  if (r.d) regels.push(r.afgekapt ? t('{n} of meer bestanden erin', { n: fmtNum(r.n || 0) }) : tn(r.n || 0, 'Eén bestand erin', '{n} bestanden erin'));
  if (r.t) regels.push(t('Gewijzigd: {wanneer}', { wanneer: fmtDT(r.t) }));
  openSheet(it.n, bsSamen(...regels), [[t('Sluiten'), () => {}, 'close']]);
  ['#sheet-title', '#sheet-sub'].forEach(s => { const e = $(s); if (e) e.setAttribute('translate', 'no'); });
}

/* ---------- beheren ---------- */
function bsNieuweMap(){
  askInput(t('Nieuwe map'), t('Naam van de map'), '', t('Maken'), naam => {
    const r = rdJson(Android.bestandenNieuweMap(bs.plek, bs.pad || '', naam), {}) || {};
    if (!r.ok) { toast(r.fout || t('Een map maken lukte niet')); return; }
    bsLijstLaad(); bsMap(); toast(t('Map gemaakt'));
  });
}
function bsHernoem(it){
  askInput(t('Hernoemen'), '', it.n, t('Hernoemen'), naam => {
    const r = rdJson(Android.bestandenHernoem(bs.plek, bsPadVan(it.n), naam), {}) || {};
    if (!r.ok) { toast(r.fout || t('Hernoemen lukte niet')); return; }
    bs.keuze.delete(it.n); bsLijstLaad(); bsMap(); bsOnder();
  });
}
/** Kopiëren of verplaatsen klaarzetten: daarna naar de map waar het heen moet en Hier plakken. */
function bsKlaarZetten(actie, namen){
  const l = namen || [...bs.keuze];
  if (!l.length) return;
  bs.plak = { actie, plek: bs.plek, map: bs.pad || '', paden: l.map(bsPadVan) };
  bs.keuze.clear(); bsMap(); bsOnder();
  toast(t('Ga naar de map waar het heen moet en tik op Hier plakken'));
}
function bsPlakWeg(){ bs.plak = null; bsOnder(); }
function bsPlak(){
  const p = bs.plak; if (!p || bs.pad === null) return;
  const r = Android.bestandenWerk(JSON.stringify({ actie: p.actie, plek: p.plek, paden: p.paden, naarPlek: bs.plek, naar: bs.pad }));
  if (r) { const o = rdJson(r, {}) || {}; toast(o.fout || t('Dat lukte niet')); return; }
  bs.plak = null; bsOnder();
  uiBezig(p.actie === 'kopieer' ? t('Bezig met kopiëren…') : t('Bezig met verplaatsen…'), 'onBestanden');
}
function bsWegKeuze(){ bsWeg([...bs.keuze]); }
function bsWeg(namen){
  if (!namen.length) return;
  const prul = !(bs.d && bs.d.inst && bs.d.inst.prullenbak === false), n = namen.length;
  const wat = n === 1 ? namen[0] : tn(n, 'Eén item', '{n} items');
  const tekst = prul ? t('{wat} gaat naar de prullenbak. Daar kun je het terugzetten.', { wat })
    : t('{wat} is daarna voorgoed weg. De prullenbak staat uit.', { wat });
  askConfirm(prul ? t('Naar de prullenbak?') : t('Voorgoed verwijderen?'), tekst, prul ? t('Verwijderen') : t('Voorgoed verwijderen'), () => {
    const r = Android.bestandenWerk(JSON.stringify({ actie: 'weg', plek: bs.plek, paden: namen.map(bsPadVan) }));
    if (r) { const o = rdJson(r, {}) || {}; toast(o.fout || t('Dat lukte niet')); return; }
    bs.keuze.clear(); bsOnder();
    uiBezig(t('Bezig met verwijderen…'), 'onBestanden');
  });
}
window.onBestanden = function(r){
  r = r || {};
  const n = r.n || 0, mis = r.mis || 0;
  let m = r.fout || '';
  if (r.ok) m = r.actie === 'kopieer' ? tn(n, 'Eén item gekopieerd', '{n} items gekopieerd')
    : r.actie === 'verplaats' ? tn(n, 'Eén item verplaatst', '{n} items verplaatst')
    : r.actie === 'definitief' ? tn(n, 'Eén item voorgoed verwijderd', '{n} items voorgoed verwijderd')
    : r.prullenbak ? tn(n, 'Eén item naar de prullenbak', '{n} items naar de prullenbak') : tn(n, 'Eén item verwijderd', '{n} items verwijderd');
  else if (mis && n) m = t('{n} gelukt, {mis} niet: {fout}', { n, mis, fout: m || t('Dat lukte niet') });
  toast(m || t('Dat lukte niet'));
  bsLaad();
  if (current === 'bestanden') { if (bs.pad !== null) bsLijstLaad(); bsRender(); }
  else if (current === 'bestandenprul') bspLaad();
};
function bsToegang(){ Android.bestandenToegang(); }
/* Terug in de app (na Toegang tot alle bestanden): opnieuw kijken */
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'visible' && typeof current !== 'undefined' && current === 'bestanden' && !bsOud()) {
    bsLaad(); if (bs.pad !== null) bsLijstLaad(); bsRender();
  }
});
function bsSorteerMenu(){
  const c = bsCfg();
  const k = (w, label) => [label, () => { bsCfgZet('sort', w); bsMap(); }, w === c.sort ? 'check' : 'sort'];
  openSheet(t('Sorteren op'), '', [k('naam', t('Naam')), k('datum', t('Datum (nieuwste eerst)')), k('grootte', t('Grootte (grootste eerst)')), k('soort', t('Soort')),
    { tegels: [sheetSchakel(t('Mappen bovenaan'), c.mappenEerst, () => { bsCfgZet('mappenEerst', !c.mappenEerst); bsMap(); }, 'folder'),
      sheetSchakel(t('Verborgen bestanden'), c.verborgen, () => { bsCfgZet('verborgen', !c.verborgen); bsMap(); }, 'eye')], opnieuw: bsSorteerMenu }]);
}

/* ---------- prullenbak ---------- */
function bspLaad(){
  const r = bsOud() ? null : rdJson(Android.bestandenPrullenbak(), null);
  bs.prul = r && r.ok ? r : { items: [], dagen: 30, fout: r && r.fout };
  bs.pmax = BS_STAP; bspRender();
}
function bspRender(){
  const r = bs.prul || { items: [] }, box = $('#bsp-lijst'), uit = bs.d && bs.d.inst && bs.d.inst.prullenbak === false;
  const items = (r.items || []).slice().sort((a, b) => (b.t || 0) - (a.t || 0));
  $('#bsp-uitleg').textContent = r.fout ? r.fout : uit ? t('De prullenbak staat uit: wat je nu verwijdert, is meteen voorgoed weg.')
    : tn(r.dagen || 30, 'Wat hier ligt, is na één dag voorgoed weg.', 'Wat hier ligt, is na {n} dagen voorgoed weg.');
  box.textContent = '';
  $('#bsp-leeg').hidden = !items.length && !r.fout;
  if (!items.length) { if (r.fout) { $('#bsp-meer').hidden = true; return; } box.innerHTML = uiEmpty('trash', t('De prullenbak is leeg.')); $('#bsp-meer').hidden = true; return; }
  const meer = ((bs.d && bs.d.plekken) || []).length > 1;
  items.slice(0, bs.pmax).forEach(it => {
    const rij = document.createElement('div'); rij.className = 'bs-rij'; rij.setAttribute('role', 'listitem');
    const b = document.createElement('button'); b.type = 'button'; b.className = 'bs-hoofd';
    const ic = document.createElement('span'); ic.className = 'bs-ic'; ic.innerHTML = uiIcon(it.d ? 'folder' : bsIcoon({ n: it.naam }));
    const tx = document.createElement('span'); tx.className = 'bs-tx';
    const n = document.createElement('b'); n.textContent = it.naam; n.setAttribute('translate', 'no');
    const sm = document.createElement('small');
    const waar = document.createElement('span'); waar.setAttribute('translate', 'no'); waar.textContent = (meer ? it.plekNaam + '/' : '') + (it.pad || '');
    const wanneer = document.createElement('span');
    wanneer.className = 'bs-na'; // het puntje ervoor zet de opmaak (::before)
    wanneer.textContent = (bsSamen(t('verwijderd {wanneer}', { wanneer: fmtDT(it.t, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) }),
      !uit && t('weg op {dag}', { dag: fmtDate(it.weg) })));
    sm.append(waar, wanneer);
    tx.append(n, sm); b.append(ic, tx);
    b.onclick = () => bspMenu(it);
    rij.append(b);
    box.appendChild(rij);
  });
  $('#bsp-meer').hidden = items.length <= bs.pmax;
}
function bspMeer(){ bs.pmax += BS_STAP; bspRender(); }
function bspMenu(it){
  openSheet(it.naam, it.pad || '', [
    [t('Terugzetten'), () => {
      const r = rdJson(Android.bestandenTerug(JSON.stringify([{ plek: it.plek, id: it.id }])), {}) || {};
      toast(r.ok ? t('Teruggezet') : (r.fout || t('Terugzetten lukte niet')));
      bsLaad(); bspLaad();
    }, 'refresh'],
    [t('Voorgoed verwijderen'), () => askConfirm(t('Voorgoed verwijderen?'), t('Dit kan niet ongedaan worden.'), t('Voorgoed verwijderen'), () => {
      const r = Android.bestandenDefinitief(JSON.stringify([{ plek: it.plek, id: it.id }]));
      if (r) { const o = rdJson(r, {}) || {}; toast(o.fout || t('Dat lukte niet')); return; }
      uiBezig(t('Bezig met verwijderen…'), 'onBestanden');
    }), 'trash']
  ]);
  ['#sheet-title', '#sheet-sub'].forEach(s => { const e = $(s); if (e) e.setAttribute('translate', 'no'); });
}
function bspLeeg(){
  const n = ((bs.prul && bs.prul.items) || []).length;
  askConfirm(t('Prullenbak leegmaken?'), tn(n, 'Eén item is daarna voorgoed weg.', '{n} items zijn daarna voorgoed weg.'), t('Leegmaken'), () => {
    const r = Android.bestandenDefinitief('alles');
    if (r) { const o = rdJson(r, {}) || {}; toast(o.fout || t('Dat lukte niet')); return; }
    uiBezig(t('Bezig met verwijderen…'), 'onBestanden');
  });
}

/* ---------- instellingen ---------- */
function bssRender(){
  const i = (bs.d && bs.d.inst) || {}, c = bsCfg();
  const zet = (sel, aan) => { const b = $(sel); b.classList.toggle('on', !!aan); b.setAttribute('aria-checked', aan ? 'true' : 'false'); };
  zet('#bss-prul', i.prullenbak !== false);
  $('#bss-dagen').value = String(i.dagen || 30);
  $('#bss-dagen').disabled = i.prullenbak === false;
  $('#bss-sort').value = c.sort;
  zet('#bss-mappen', c.mappenEerst);
  zet('#bss-verborgen', c.verborgen);
}
function bssBewaar(k){
  if (k === 'prullenbak' || k === 'dagen') {
    const r = rdJson(Android.bestandenInst(JSON.stringify({ prullenbak: $('#bss-prul').classList.contains('on'), dagen: parseInt($('#bss-dagen').value, 10) || 30 })), {}) || {};
    if (!r.ok) toast(r.fout || t('Dat lukte niet'));
    bsLaad();
  } else if (k === 'sort') bsCfgZet('sort', $('#bss-sort').value);
  else bsCfgZet(k, $(k === 'mappenEerst' ? '#bss-mappen' : '#bss-verborgen').classList.contains('on'));
  bssRender();
}
