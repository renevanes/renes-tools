/* ---------- Bestanden: bladeren, openen en beheren (prullenbak) ---------- */
// Java (BestandenBridge) leest en verandert alleen binnen de opslag van de telefoon (Bestanden.binnen: geen ..,
// niet in de prullenbak). Namen van bestanden en mappen zijn gegevens: textContent/esc en translate="no".
const BS_SCHERMEN = ['bestanden', 'bestandenprul', 'bestandenset', 'bestandenruimte'];
// Wat de Documentlezer opent (zoals Bestanden.openMet): in een losse app gaat dat naar een andere app.
const BS_LEZER = new Set(['docx', 'docm', 'doc', 'xlsx', 'xlsm', 'xls', 'pptx', 'ppt', 'odt', 'ods', 'odp', 'rtf', 'txt', 'md', 'markdown',
  'csv', 'tsv', 'json', 'xml', 'htm', 'html', 'log', 'eml', 'msg', 'zip', 'epub']);
let bs = { zoek: null, d: null, plek: '0', pad: null, items: [], meer: false, keuze: new Set(), plak: null, fout: '', lang: 0, prul: null };

function bsOud(){ return typeof Android.bestanden !== 'function'; }
function bsCfg(){
  const c = store.get('bestanden', {}) || {};
  return { sort: ['naam', 'datum', 'grootte', 'soort'].includes(c.sort) ? c.sort : 'naam', mappenEerst: c.mappenEerst !== false, verborgen: c.verborgen === true,
    bereik: BS_BEREIK.includes(c.bereik) ? c.bereik : 'sub',
    ruimteHoud: ['map', 'oud', 'nieuw'].includes(c.ruimteHoud) ? c.ruimteHoud : 'map', ruimteMin: [100, 1000, 10000, 100000].includes(c.ruimteMin) ? c.ruimteMin : 1000,
    ruimteMaanden: [1, 3, 6, 12, 24].includes(c.ruimteMaanden) ? c.ruimteMaanden : 6 };
}
function bsCfgZet(k, v){ const c = bsCfg(); c[k] = v; store.set('bestanden', c); }
function bsLaad(){ bs.d = bsOud() ? null : rdJson(Android.bestanden(), null); return bs.d; }
function bsPlekNaam(id){ const p = ((bs.d && bs.d.plekken) || []).find(x => x.id === id); return p ? p.naam : t('Opslag'); }
function bsExt(n){ const i = String(n).lastIndexOf('.'); return i > 0 ? String(n).slice(i + 1).toLowerCase() : ''; }
/* Soort bestand: een pictogram, een kleur (de kleurrollen van Check-in, met een eigen tint in donker) en een kort label,
   zodat PDF, Word, Excel, foto's en muziek in een oogopslag van elkaar te onderscheiden zijn (wens van Rene, 18-12-2026). */
const BS_SOORT = [
  ['pdf', 'document', 'red', 'PDF', ['pdf']],
  ['woord', 'document', 'blue', '', ['doc', 'docx', 'docm', 'dot', 'dotx', 'odt', 'rtf', 'pages']],
  ['rekenblad', 'grid', 'green', '', ['xls', 'xlsx', 'xlsm', 'ods', 'csv', 'tsv', 'numbers']],
  ['dia', 'image', 'orange', '', ['ppt', 'pptx', 'pps', 'ppsx', 'odp', 'key']],
  ['foto', 'image', 'purple', '', ['jpg', 'jpeg', 'png', 'webp', 'gif', 'heic', 'heif', 'bmp', 'svg', 'tif', 'tiff', 'dng', 'raw']],
  ['muziek', 'music', 'pink', '', ['mp3', 'm4a', 'aac', 'ogg', 'opus', 'wav', 'flac', 'amr', 'mid', 'wma']],
  ['video', 'play', 'red', '', ['mp4', 'm4v', 'webm', 'mkv', '3gp', 'mov', 'avi', 'wmv']],
  ['archief', 'package', 'amber', '', ['zip', 'rar', '7z', 'tar', 'gz', 'tgz', 'bz2', 'xz']],
  ['app', 'smartphone', 'teal', 'APK', ['apk', 'apks', 'xapk', 'aab']],
  ['boek', 'bookmark', 'teal', '', ['epub', 'mobi', 'azw', 'azw3', 'fb2', 'cbz']],
  ['mail', 'mail', 'blue', '', ['eml', 'msg']],
  ['contact', 'user', 'green', '', ['vcf']],
  ['agenda', 'calendar', 'orange', '', ['ics']],
  ['sleutel', 'lock', 'grey', '', ['kdbx', 'kdb', 'pem', 'p12', 'pfx', 'key', 'gpg', 'asc']],
  ['web', 'globe', 'blue', '', ['htm', 'html', 'url', 'webloc']],
  ['tekst', 'notes', 'grey', '', ['txt', 'md', 'markdown', 'log', 'json', 'xml', 'yaml', 'yml', 'ini', 'cfg', 'conf', 'js', 'css', 'py', 'java', 'kt', 'sh', 'sql', 'srt', 'vtt']],
  ['backup', 'backup', 'teal', '', ['rtb', 'bak']]
];
const BS_SOORT_EXT = (() => { const m = {}; BS_SOORT.forEach(([soort, icoon, kleur, label, exts]) => exts.forEach(e => { m[e] = { soort, icoon, kleur, label }; })); return m; })();
/** {soort, icoon, kleur, label}: label = het korte opschrift op het pictogram (de extensie), leeg bij mappen, foto's, muziek en video. */
function bsSoort(it){
  if (it.d) return { soort: 'map', icoon: 'folder', kleur: 'amber', label: '' };
  const e = bsExt(it.n), s = BS_SOORT_EXT[e];
  const label = e && e.length <= 4 ? e.toUpperCase() : '';
  if (!s) return { soort: 'anders', icoon: 'document', kleur: 'grey', label };
  const zonder = ['foto', 'muziek', 'video', 'contact', 'agenda'].includes(s.soort);
  return { soort: s.soort, icoon: s.icoon, kleur: s.kleur, label: s.label || (zonder ? '' : label) };
}
/** Het pictogram van een rij: een gekleurd vlak met het pictogram en (bij documenten) de extensie eronder. */
function bsIcVul(ic, it, gekozen){
  ic.className = 'bs-ic'; ic.textContent = '';
  if (gekozen) { ic.innerHTML = uiIcon('check'); return; }
  const s = bsSoort(it);
  ic.dataset.c = s.kleur; ic.dataset.soort = s.soort;
  ic.innerHTML = uiIcon(s.icoon);
  if (s.label) { ic.classList.add('met-label'); const l = document.createElement('span'); l.className = 'bs-label'; l.setAttribute('translate', 'no'); l.setAttribute('aria-hidden', 'true'); l.textContent = s.label; ic.appendChild(l); }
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
    else if (name === 'bestandenruimte') bsrEnter(prev);
    else bssRender();
    return;
  }
  // Bestanden verlaten (niet naar een geopend bestand): niets meer gekozen of klaar om te plakken
  if (BS_SCHERMEN.includes(prev) && name !== 'doclezer' && name !== 'melden') {
    bs.keuze.clear(); bs.plak = null; bs.prul = null; bsrVerlaat();
    if (bs.zoek && bsZoekKan()) Android.bestandenZoekStop();
  }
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
  $('#bs-zoekallesform').hidden = !bsZoekKan();
  const pl = $('#bs-plekken'); pl.textContent = '';
  (d.plekken || []).forEach(p => {
    const vrij = p.totaal ? t('{vrij} vrij van {totaal}', { vrij: fmtSize(p.vrij || 0), totaal: fmtSize(p.totaal) }) : '';
    pl.appendChild(bsStRij(p.soort === 'intern' ? 'smartphone' : 'save', p.naam, vrij, () => bsGa(p.id, ''), true));
  });
  const sn = $('#bs-snel'); sn.textContent = '';
  const namen = { Download: t('Downloads'), Documents: t('Documenten'), DCIM: t('Camera'), Pictures: t('Afbeeldingen'), Music: t('Muziek'), Movies: t("Video's") };
  (d.snel || []).forEach(s => sn.appendChild(bsStRij(s.icoon || 'folder', namen[s.pad] || s.pad, s.pad, () => bsGa(s.plek, s.pad), false)));
  $('#bs-snel').hidden = $('#bs-snelkop').hidden = !(d.snel || []).length;
  $('#bs-ruimterij').hidden = !bsrKan();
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
  bs.plek = plek; bs.pad = pad || ''; uiPagNul('bs'); bs.keuze.clear(); bs.fout = '';
  const z = $('#bs-zoek'); if (z) z.value = '';
  if (bs.zoek && bsZoekKan()) Android.bestandenZoekStop();
  bs.zoek = null; bs.bereik = null;
  bsLijstLaad(true); bsRender();
  const l = $('#bs-pad'); if (l) l.scrollLeft = l.scrollWidth;
}
/* Een map lezen gaat op een eigen draad (bestandenLijstLos → onBestandenLijst): een map met duizenden foto's liet de
   hele interface anders seconden stilstaan. Een oudere app kent dat nog niet: dan meteen (bestandenLijst). */
function bsLosKan(){ return typeof Android.bestandenLijstLos === 'function'; }
let bsLijstNr = 0;
const BS_LADEN_MS = 250;
function bsLijstLaad(nieuw){
  if (bsLosKan()) {
    const nr = bs.laden = ++bsLijstNr;
    bs.ladenSinds = Date.now();
    if (nieuw) { bs.items = []; bs.meer = false; }
    Android.bestandenLijstLos(bs.plek, bs.pad || '', nr);
    // Laden… pas na een kwart seconde: een kleine map staat er anders met een flits van een lege lijst met balk
    setTimeout(() => { if (bs.laden === nr && current === 'bestanden' && bs.pad !== null) bsMap(); }, BS_LADEN_MS);
    return;
  }
  bsLijstZet(rdJson(Android.bestandenLijst(bs.plek, bs.pad || ''), {}) || {});
}
function bsLijstZet(r){
  if (r.ok) { bs.items = r.items || []; bs.meer = !!r.meer; bs.fout = ''; bs.pad = r.pad || ''; }
  else { bs.items = []; bs.meer = false; bs.fout = r.fout || t('Deze map kan niet gelezen worden'); }
  for (const k of [...bs.keuze]) if (!bs.items.some(i => i.n === k)) bs.keuze.delete(k);
}
window.onBestandenLijst = function(r){
  r = r || {};
  if (!bs.laden || r.nr !== bs.laden) return; // een oudere vraag
  if (bs.pad === null) { bs.laden = 0; return; } // intussen weer bij het begin
  bs.laden = 0;
  bsLijstZet(r);
  if (current === 'bestanden') { bsMap(); bsOnder(); }
};
function bsGesorteerd(){
  const c = bsCfg(), zoek = (($('#bs-zoek') || {}).value || '').trim().toLowerCase();
  const woorden = zoek.split(/\s+/).filter(Boolean); // alle woorden, in elke volgorde (zoals ZoekWoorden)
  let l = bs.items.filter(i => (c.verborgen || !i.n.startsWith('.')) && woorden.every(w => i.n.toLowerCase().includes(w)));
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
  bsBereikToon();
  if (bsZoekBreed()) { bsZoekToon(); return; }
  if (bs.fout) { stand.textContent = bs.fout; uiPagZet('#bs-pag', ''); return; }
  if (bs.laden && !bs.items.length) { if (Date.now() - (bs.ladenSinds || 0) >= BS_LADEN_MS) uiWachtTekst(stand, t('Laden…')); else stand.textContent = ''; uiPagZet('#bs-pag', ''); return; }
  const l = bsGesorteerd(), zoek = ($('#bs-zoek').value || '').trim();
  const mappen = l.filter(i => i.d).length;
  stand.textContent = !bs.items.length ? '' : bsSamen(tn(mappen, 'Eén map', '{n} mappen'), tn(l.length - mappen, 'één bestand', '{n} bestanden'), bs.meer && t('niet alles getoond'));
  if (!l.length) {
    box.innerHTML = zoek ? uiEmpty('search', t('Niets gevonden in deze map.')) : uiEmpty('folder', t('Deze map is leeg.'));
    uiPagZet('#bs-pag', ''); return;
  }
  bsToonRijen(l, bsRij);
}
/** De rijen van de lijst (een map of de zoekresultaten): één pagina tegelijk (wens van Rene, 18-12-2026: geen lange lijst). */
function bsToonRijen(l, rij){
  const box = $('#bs-lijst'), d = uiPagDeel('bs', l, bsMap);
  d.rijen.forEach(it => box.appendChild(rij(it)));
  uiPagZet('#bs-pag', d.html);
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
  const ic = document.createElement('span'); bsIcVul(ic, it, gekozen);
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
function bsZoek(){ uiPagNul('bs'); bsZoekStart(); bsMap(); }

/* ---------- zoeken in alle mappen (wens van Rene, 18-12-2026) ----------
   In deze map filtert meteen in de lijst; met submappen en overal zoekt Java (een eigen draad, begrensd) en geeft
   onBestandenZoek. Een nieuwe vraag stopt de vorige (nr). */
const BS_BEREIK = ['map', 'sub', 'overal'];
let bsZoekTimer = 0, bsZoekNr = 0;
/** Wat de viewer kan tonen (zoals Bestanden.openMet "beeld"): alleen die gaan in een reeks met vorige en volgende. */
const BS_BEELD = new Set(['jpg', 'jpeg', 'png', 'webp', 'gif', 'heic']);
function bsZoekKan(){ return typeof Android.bestandenZoek === 'function'; }
function bsVraag(){ return (($('#bs-zoek') || {}).value || '').trim(); }
function bsBereik(){ return bs.bereik || bsCfg().bereik; }
/** Of de lijst nu zoekresultaten van Java toont (niet: alleen deze map filteren). */
function bsZoekBreed(){ return bsZoekKan() && bsBereik() !== 'map' && bsVraag().length >= 2; }
function bsBereikToon(){
  const r = $('#bs-bereik'); if (!r) return;
  r.hidden = !bsZoekKan() || bsVraag().length < 2;
  r.querySelectorAll('button').forEach(b => { const aan = b.dataset.bereik === bsBereik(); b.classList.toggle('on', aan); b.setAttribute('aria-pressed', String(aan)); });
}
function bsBereikKies(w){ if (!BS_BEREIK.includes(w)) return; bs.bereik = w; uiPagNul('bs'); bsZoekStart(true); bsMap(); }
function bsZoekStart(meteen){
  clearTimeout(bsZoekTimer);
  if (!bsZoekBreed()) { if (bs.zoek && bsZoekKan()) Android.bestandenZoekStop(); bs.zoek = null; return; }
  const vraag = bsVraag(), overal = bsBereik() === 'overal', nr = ++bsZoekNr, verborgen = bsCfg().verborgen;
  bs.zoek = { nr, vraag, overal, verborgen, bezig: true, items: [], afgekapt: false, fout: '' };
  bsZoekTimer = setTimeout(() => { if (bs.zoek && bs.zoek.nr === nr) Android.bestandenZoek(bs.plek, bs.pad || '', vraag, overal, verborgen, nr); }, meteen ? 0 : 350);
}
window.onBestandenZoek = function(r){
  r = r || {};
  if (!bs.zoek || r.nr !== bs.zoek.nr) return; // een oudere vraag
  bs.zoek.bezig = false;
  bs.zoek.items = r.ok ? (r.items || []) : [];
  bs.zoek.afgekapt = !!r.afgekapt;
  bs.zoek.fout = r.ok ? '' : (r.fout || t('Zoeken lukte niet'));
  if (current === 'bestanden' && bs.pad !== null) bsMap();
};
/** Treffers op volgorde: de naam is precies de vraag, begint ermee, daarna de nieuwste. */
function bsZoekVolgorde(l, vraag){
  const q = vraag.toLowerCase(), cijfer = it => { const n = it.n.toLowerCase(); return n === q ? 0 : n.startsWith(q) ? 1 : 2; };
  return l.slice().sort((a, b) => cijfer(a) - cijfer(b) || (b.t || 0) - (a.t || 0) || a.n.localeCompare(b.n, undefined, { numeric: true, sensitivity: 'base' }));
}
function bsZoekToon(){
  // Geen of een verouderde zoekopdracht (een andere instelling sinds): opnieuw zoeken
  const c0 = bsCfg();
  if (!bs.zoek || bs.zoek.vraag !== bsVraag() || bs.zoek.overal !== (bsBereik() === 'overal') || bs.zoek.verborgen !== c0.verborgen) bsZoekStart(true);
  const z = bs.zoek, stand = $('#bs-stand'), box = $('#bs-lijst');
  if (!z || z.bezig) { uiWachtTekst(stand, t('Zoeken…')); uiPagZet('#bs-pag', ''); return; }
  if (z.fout) { stand.textContent = z.fout; uiPagZet('#bs-pag', ''); return; }
  const c = bsCfg(), l = bsZoekVolgorde(z.items.filter(i => c.verborgen || !i.n.startsWith('.')), z.vraag);
  stand.textContent = bsSamen(tn(l.length, 'Eén gevonden', '{n} gevonden'), z.overal ? t('overal') : t('in deze map en de mappen eronder'), z.afgekapt && t('niet alles doorzocht'));
  if (!l.length) { box.innerHTML = uiEmpty('search', t('Niets gevonden.')); uiPagZet('#bs-pag', ''); return; }
  bsToonRijen(l, bsZoekRij);
}
/** Waar een treffer staat: de plek (als er meer zijn) en de map. */
function bsWaar(it){
  const meer = ((bs.d && bs.d.plekken) || []).length > 1;
  return [meer || !it.p ? bsPlekNaam(it.plek) : '', it.p || ''].filter(Boolean).join('/');
}
function bsZoekPad(it){ return it.p ? it.p + '/' + it.n : it.n; }
function bsZoekRij(it){
  const rij = document.createElement('div'); rij.className = 'bs-rij'; rij.setAttribute('role', 'listitem');
  const b = document.createElement('button'); b.type = 'button'; b.className = 'bs-hoofd';
  const ic = document.createElement('span'); bsIcVul(ic, it, false);
  const tx = document.createElement('span'); tx.className = 'bs-tx';
  const n = document.createElement('b'); n.textContent = it.n; n.setAttribute('translate', 'no');
  const sm = document.createElement('small');
  const waar = document.createElement('span'); waar.setAttribute('translate', 'no'); waar.textContent = bsWaar(it);
  const info = document.createElement('span'); info.className = 'bs-na'; info.textContent = bsInfoTekst(it);
  sm.append(waar, info);
  tx.append(n, sm); b.append(ic, tx);
  b.onclick = () => bsZoekTik(it);
  const m = document.createElement('button'); m.type = 'button'; m.className = 'icon-btn bs-menu';
  m.setAttribute('aria-label', t('Meer voor {naam}', { naam: it.n })); m.innerHTML = uiIcon('more');
  m.onclick = () => bsZoekMenu(it);
  rij.append(b, m);
  return rij;
}
function bsZoekWeg(){ const z = $('#bs-zoek'); if (z) z.value = ''; bs.bereik = null; bsZoekStart(); }
function bsZoekTik(it){
  if (it.d) { bsZoekWeg(); bsGa(it.plek, bsZoekPad(it)); return; }
  bsOpenPad(it.plek, bsZoekPad(it), it.n);
}
function bsNaarMap(it){ bsZoekWeg(); bsGa(it.plek, it.p || ''); }
function bsZoekMenu(it){
  const pad = bsZoekPad(it);
  const acts = [[t('Openen'), () => bsZoekTik(it), it.d ? 'folder' : 'document'], [t('Naar de map'), () => bsNaarMap(it), 'folder']];
  if (!it.d) acts.push([t('Openen met een andere app'), () => bsElders(pad, it.plek), 'external'], [t('Delen'), () => bsDeel([pad], it.plek), 'share']);
  openSheet(it.n, bsWaar(it), acts);
  ['#sheet-title', '#sheet-sub'].forEach(s => { const e = $(s); if (e) e.setAttribute('translate', 'no'); });
}
/** Zoeken vanaf het begin: in alle opslag. */
function bsZoekAlles(){
  const v = (($('#bs-zoekalles') || {}).value || '').trim();
  if (!v) return;
  const plek = (((bs.d && bs.d.plekken) || [])[0] || {}).id || '0';
  $('#bs-zoekalles').value = '';
  bsGa(plek, '');
  $('#bs-zoek').value = v; bs.bereik = 'overal';
  bsZoekStart(true); bsMap();
  $('#bs-zoek').focus();
}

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
  if (bsVraag()) { bsZoekWeg(); uiPagNul('bs'); bsMap(); return true; }
  if (bs.pad) { bsGa(bs.plek, bs.pad.split('/').slice(0, -1).join('/')); return true; }
  bs.pad = null; bsLaad(); bsRender(); return true;
}

/* ---------- openen ---------- */
function bsOpen(it){
  const pad = bsPadVan(it.n);
  // Een foto in een map: met vorige en volgende (de foto's van deze map, in de volgorde van de lijst)
  if (BS_BEELD.has(bsExt(it.n)) && typeof Android.bestandenOpenReeks === 'function') {
    const namen = bsGesorteerd().filter(i => !i.d && BS_BEELD.has(bsExt(i.n))).map(i => i.n);
    const at = namen.indexOf(it.n);
    if (at >= 0 && namen.length > 1) {
      const r = rdJson(Android.bestandenOpenReeks(bs.plek, bs.pad || '', JSON.stringify(namen.slice(Math.max(0, at - 1000), at + 1000)), Math.min(at, 1000)), {}) || {};
      if (r.ok) return;
    }
  }
  bsOpenPad(bs.plek, pad, it.n);
}
function bsOpenPad(plek, pad, naam){
  // In een losse app kan de Documentlezer niet: dan een andere app
  if (BS_LEZER.has(bsExt(naam)) && typeof soloOk === 'function' && !soloOk('doclezer')) { bsElders(pad, plek); return; }
  const r = rdJson(Android.bestandenOpen(plek, pad), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dit bestand kan niet worden geopend')); return; }
  if (r.met === 'lezer') bsNaarLezer();
}
function bsNaarLezer(){
  if (typeof dl !== 'undefined') { dl.bezig = true; dl.item = false; if (dl.r) dl.r.houden = false; dl.diepte = 0; }
  jumpTo('doclezer');
}
function bsElders(pad, plek){ const r = rdJson(Android.bestandenElders(plek || bs.plek, pad), {}) || {}; if (!r.ok) toast(r.fout || t('Dat lukte niet')); }
window.onBestandenOpen = function(r){ if (typeof dl !== 'undefined' && current === 'doclezer') dl.bezig = false; toast((r && r.fout) || t('Dat lukte niet')); };
function bsDeel(paden, plek){ const r = rdJson(Android.bestandenDeel(plek || bs.plek, JSON.stringify(paden)), {}) || {}; if (!r.ok) toast(r.fout || t('Delen lukte niet')); }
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
/* Eigenschappen: een grote map tellen kan seconden duren, dus ook op een eigen draad (bestandenInfoLos). */
let bsInfoNr = 0, bsInfoWacht = null;
function bsInfo(it){
  if (typeof Android.bestandenInfoLos === 'function') {
    if (bsInfoWacht && bsInfoWacht.klaar) bsInfoWacht.klaar();
    bsInfoWacht = { nr: ++bsInfoNr, it, plek: bs.plek, pad: bsPadVan(it.n) };
    bsInfoWacht.klaar = uiBezig(t('Bezig met tellen…'));
    Android.bestandenInfoLos(bsInfoWacht.plek, bsInfoWacht.pad, bsInfoWacht.nr);
    return;
  }
  bsInfoToon(it, bs.plek, bsPadVan(it.n), rdJson(Android.bestandenInfo(bs.plek, bsPadVan(it.n)), {}) || {});
}
window.onBestandenInfo = function(r){
  const w = bsInfoWacht; r = r || {};
  if (!w || r.nr !== w.nr) return;
  bsInfoWacht = null;
  if (w.klaar) w.klaar();
  if (current === 'bestanden') bsInfoToon(w.it, w.plek, w.pad, r);
};
function bsInfoToon(it, plek, pad, r){
  if (!r.ok) { toast(r.fout || t('Dat lukte niet')); return; }
  const regels = [t('Waar: {plek}', { plek: bsPlekNaam(plek) + '/' + pad }),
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
    : r.actie === 'terug' ? t('Teruggezet')
    : r.actie === 'definitief' ? tn(n, 'Eén item voorgoed verwijderd', '{n} items voorgoed verwijderd')
    : r.prullenbak ? tn(n, 'Eén item naar de prullenbak', '{n} items naar de prullenbak') : tn(n, 'Eén item verwijderd', '{n} items verwijderd');
  else if (mis && n) m = t('{n} gelukt, {mis} niet: {fout}', { n, mis, fout: m || t('Dat lukte niet') });
  toast(m || t('Dat lukte niet'));
  bsLaad();
  if (current === 'bestanden') { if (bs.pad !== null) bsLijstLaad(); bsRender(); }
  else if (current === 'bestandenprul') bspLaad();
  else if (current === 'bestandenruimte') Android.bestandenRuimteStand();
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
  uiPagNul('bsp'); bspRender();
}
function bspRender(){
  uiLaterScherm('bestandenprul');
  const r = bs.prul || { items: [] }, box = $('#bsp-lijst'), uit = bs.d && bs.d.inst && bs.d.inst.prullenbak === false;
  const items = (r.items || []).slice().sort((a, b) => (b.t || 0) - (a.t || 0));
  $('#bsp-uitleg').textContent = r.fout ? r.fout : uit ? t('De prullenbak staat uit: wat je nu verwijdert, is meteen voorgoed weg.')
    : tn(r.dagen || 30, 'Wat hier ligt, is na één dag voorgoed weg.', 'Wat hier ligt, is na {n} dagen voorgoed weg.');
  box.textContent = '';
  $('#bsp-leeg').hidden = !items.length && !r.fout;
  if (!items.length) { uiPagZet('#bsp-pag', ''); if (r.fout) return; box.innerHTML = uiEmpty('trash', t('De prullenbak is leeg.')); return; }
  const meer = ((bs.d && bs.d.plekken) || []).length > 1;
  const d = uiPagDeel('bsp', items, bspRender);
  d.rijen.forEach(it => {
    const rij = document.createElement('div'); rij.className = 'bs-rij'; rij.setAttribute('role', 'listitem');
    const b = document.createElement('button'); b.type = 'button'; b.className = 'bs-hoofd';
    const ic = document.createElement('span'); bsIcVul(ic, { n: it.naam, d: it.d }, false);
    const tx = document.createElement('span'); tx.className = 'bs-tx';
    const n = document.createElement('b'); n.textContent = bspNaam(it); n.setAttribute('translate', 'no');
    const sm = document.createElement('small');
    const waar = document.createElement('span'); waar.setAttribute('translate', 'no'); waar.textContent = it.samen ? bsSamen(meer && it.plekNaam, fmtSize(it.s || 0)) : (meer ? it.plekNaam + '/' : '') + (it.pad || '');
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
  uiPagZet('#bsp-pag', d.html);
}
/** Hoe een regel van de prullenbak heet: het bestand, of hoeveel er met Ruimte vrijmaken samen weggingen. */
function bspNaam(it){ return it.samen ? tn(it.samen, 'Ruimte vrijmaken: één bestand', 'Ruimte vrijmaken: {n} bestanden') : it.naam; }
function bspMenu(it){
  const terug = () => {
    if (it.samen) { // veel bestanden: op een eigen draad, antwoord onBestanden
      const f = Android.bestandenTerugLos(JSON.stringify([{ plek: it.plek, id: it.id }]));
      if (f) { const o = rdJson(f, {}) || {}; toast(o.fout || t('Terugzetten lukte niet')); return; }
      uiBezig(t('Bezig met terugzetten…'), 'onBestanden'); return;
    }
    const r = rdJson(Android.bestandenTerug(JSON.stringify([{ plek: it.plek, id: it.id }])), {}) || {};
    toast(r.ok ? t('Teruggezet') : (r.fout || t('Terugzetten lukte niet')));
    bsLaad(); bspLaad();
  };
  openSheet(bspNaam(it), it.samen ? t('Alles gaat terug naar zijn eigen map.') : it.pad || '', [
    [t('Terugzetten'), terug, 'refresh'],
    [t('Voorgoed verwijderen'), () => askConfirm(t('Voorgoed verwijderen?'), t('Dit kan niet ongedaan worden.'), t('Voorgoed verwijderen'), () => {
      const r = Android.bestandenDefinitief(JSON.stringify([{ plek: it.plek, id: it.id }]));
      if (r) { const o = rdJson(r, {}) || {}; toast(o.fout || t('Dat lukte niet')); return; }
      uiBezig(t('Bezig met verwijderen…'), 'onBestanden');
    }), 'trash']
  ]);
  ['#sheet-title', '#sheet-sub'].forEach(s => { const e = $(s); if (e) e.setAttribute('translate', 'no'); });
}
function bspLeeg(){
  const l = (bs.prul && bs.prul.items) || [], n = l.reduce((a, x) => a + (x.samen || 1), 0), grootte = fmtSize(l.reduce((a, x) => a + (x.s || 0), 0)), heel = !(bs.prul && bs.prul.fout);
  askConfirm(t('Prullenbak leegmaken?'), n && heel ? tn(n, 'Eén item ({grootte}) is daarna voorgoed weg.', '{n} items ({grootte}) zijn daarna voorgoed weg.', { n: fmtNum(n), grootte }) : t('Dit kan niet ongedaan worden.'), t('Leegmaken'), () => {
    const r = Android.bestandenDefinitief('alles');
    if (r) { const o = rdJson(r, {}) || {}; toast(o.fout || t('Dat lukte niet')); return; }
    uiBezig(t('Bezig met verwijderen…'), 'onBestanden');
  });
}

/* ---------- instellingen ---------- */
function bssRender(){
  uiLaterScherm('bestandenset');
  const i = (bs.d && bs.d.inst) || {}, c = bsCfg();
  const zet = (sel, aan) => { const b = $(sel); b.classList.toggle('on', !!aan); b.setAttribute('aria-checked', aan ? 'true' : 'false'); };
  zet('#bss-prul', i.prullenbak !== false);
  $('#bss-dagen').value = String(i.dagen || 30);
  $('#bss-dagen').disabled = i.prullenbak === false;
  $('#bss-sort').value = c.sort;
  zet('#bss-mappen', c.mappenEerst);
  zet('#bss-verborgen', c.verborgen);
  $('#bss-ruimte').hidden = !bsrKan(); $('#bss-houd').value = c.ruimteHoud; $('#bss-min').value = String(c.ruimteMin);
  const zb = $('#bss-bereik'); if (zb) { zb.value = c.bereik; zb.closest('.bss-zoek').hidden = !bsZoekKan(); }
}
function bssBewaar(k){
  if (k === 'prullenbak' || k === 'dagen') {
    const r = rdJson(Android.bestandenInst(JSON.stringify({ prullenbak: $('#bss-prul').classList.contains('on'), dagen: parseInt($('#bss-dagen').value, 10) || 30 })), {}) || {};
    if (!r.ok) toast(r.fout || t('Dat lukte niet'));
    bsLaad();
  } else if (k === 'sort') bsCfgZet('sort', $('#bss-sort').value);
  else if (k === 'ruimteHoud') bsCfgZet(k, $('#bss-houd').value);
  else if (k === 'ruimteMin') bsCfgZet(k, parseInt($('#bss-min').value, 10));
  else if (k === 'bereik') bsCfgZet('bereik', $('#bss-bereik').value);
  else bsCfgZet(k, $(k === 'mappenEerst' ? '#bss-mappen' : '#bss-verborgen').classList.contains('on'));
  bssRender();
}
