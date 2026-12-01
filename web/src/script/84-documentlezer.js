/* ---------- Documentlezer ----------
 * Wens van Rene (01-12-2026): alle gangbare bestanden openen met Tools. Java leest het bestand (DocLezer: Word, Excel,
 * PowerPoint, OpenDocument, RTF, tekst, CSV, JSON, XML, HTML, e-mail, zip) en geeft een model met blokken (DocModel.json);
 * de interface zet dat met de DOM neer (alleen textContent, nooit HTML uit het bestand; plaatjes alleen als data:image,
 * links alleen http(s) via Android.openUrl). Een zip of e-mail toont de bestanden: tikken opent dat bestand erbovenop
 * (Terug gaat er weer uit). PDF's en foto's gaan naar de eigen viewer, e-boeken naar de e-reader, audio en video naar de
 * speler. Zoeken (markeren), Voorlezen, Naar de kluis (het bestand zelf) en Omzetten naar PDF (wat je ziet). */
const dl = { r: null, sleutel: '', bezig: false, zoek: { q: '', hits: [], i: -1, t: 0 } };
const DL_ELDERS = { pdf: ['Openen in de PDF-viewer', 'document'], beeld: ['Groot bekijken', 'eye'], epub: ['Openen in de e-reader', 'document'], media: ['Afspelen', 'play'] };
const DL_SOORT = () => ({ docx: t('Word-document'), doc: t('Word-document (oud formaat)'), xlsx: t('Excel-werkmap'), xls: t('Excel-werkmap (oud formaat)'),
  pptx: t('PowerPoint-presentatie'), ppt: t('PowerPoint-presentatie (oud formaat)'), odt: t('OpenDocument-tekst'), ods: t('OpenDocument-rekenblad'),
  odp: t('OpenDocument-presentatie'), rtf: t('RTF-document'), txt: t('Tekst'), md: t('Markdown'), csv: t('CSV-tabel'), tsv: t('Tabel (tabs)'),
  json: t('JSON'), xml: t('XML'), svg: t('SVG-afbeelding'), html: t('Webpagina'), eml: t('E-mail'), msg: t('Outlook-bericht'), zip: t('Zip-bestand'),
  epub: t('E-boek'), pdf: t('PDF'), beeld: t('Afbeelding'), media: t('Audio of video') });
function dlKan(){ return typeof Android.docLezer === 'function'; }
function dlEnter(name, prev){
  if (name === 'doclezer') dlLaad(); else if (prev === 'doclezer') dlZoekSluit(true);
}
/** Ophalen wat open staat (na kiezen, Openen met, een item uit een zip) en tekenen als het iets anders is. */
function dlLaad(){
  if (!dlKan()) { dl.r = null; dlRender(); return; }
  const w = typeof Android.docLezerWacht === 'function' ? rdJson(Android.docLezerWacht() || '{}', {}) : {};
  if (w.error) toast(t(w.error));
  const s = Android.docLezer() || '';
  const r = s ? rdJson(s, null) : null;
  if (r && r.error) { toast(t(r.error)); dl.r = null; }
  else dl.r = r && r.model ? r : null;
  dlRender();
}
function dlRender(){
  const kan = dlKan(), r = dl.r;
  $('#dl-oud').hidden = kan;
  const leeg = $('#dl-leeg'); leeg.hidden = !kan || !!r;
  if (!leeg.hidden) leeg.innerHTML = dl.bezig ? '<p class="note wacht">' + esc(t('Openen…')) + '</p>'
    : uiEmpty('document', t('Open een document, spreadsheet, presentatie, e-mail of zip-bestand.'), t('Bestand openen'), 'dlKies()');
  $('#dl-kop').hidden = !r; $('#dl-zoekknop').hidden = !r || !dlHeeftTekst();
  if (!r) { $('#dl-doc').hidden = true; $('#dl-doc').textContent = ''; dl.sleutel = ''; dlZoekSluit(true); return; }
  const m = r.model, soort = m.soort || '';
  $('#dl-naam').textContent = r.naam || t('Document');
  $('#dl-wat').textContent = t('{soort} · {grootte}', { soort: DL_SOORT()[soort] || t('Bestand'), grootte: fmtSize(r.grootte) });
  $('#dl-afgekapt').hidden = !m.afgekapt;
  const terug = $('#dl-terug'); terug.hidden = !(r.diepte > 1); terug.textContent = t('Terug naar het vorige bestand');
  const el = DL_ELDERS[soort], b = $('#dl-elders');
  b.hidden = !el; if (el) { b.textContent = t(el[0]); b.dataset.icon = el[1]; }
  $('#dl-acties').hidden = !dlHeeftTekst() && soort !== 'beeld';
  $('#dl-kluisknop').hidden = isPlay();
  const sleutel = r.naam + '|' + r.diepte + '|' + r.grootte + '|' + m.blokken.length;
  if (sleutel !== dl.sleutel) { dl.sleutel = sleutel; dlZoekSluit(true); dlTeken(m); }
  $('#dl-doc').hidden = !m.blokken.length;
}
function dlHeeftTekst(){ const m = dl.r && dl.r.model; return !!m && m.blokken.some(b => b.s !== 'beeld' && b.s !== 'media' && b.s !== 'hr' && b.s !== 'bestand'); }

/* ---------- tekenen ---------- */
function dlRuns(el, runs){
  for (const r of runs || []) {
    if (typeof r === 'string') { el.appendChild(document.createTextNode(r)); continue; }
    if (!r || typeof r.x !== 'string') continue;
    let n;
    const url = typeof r.a === 'string' && /^https?:\/\/[^\s]+$/i.test(r.a) ? r.a : '';
    if (url) { n = document.createElement('a'); n.href = '#'; n.className = 'dl-link'; n.title = url; n.addEventListener('click', e => { e.preventDefault(); Android.openUrl(url); }); }
    else n = document.createElement('span');
    n.textContent = r.x;
    if (r.b) n.style.fontWeight = '700';
    if (r.i) n.style.fontStyle = 'italic';
    const deco = [r.u && !url ? 'underline' : '', r.s ? 'line-through' : ''].filter(Boolean).join(' ');
    if (deco) n.style.textDecoration = deco;
    el.appendChild(n);
  }
  return el;
}
function dlMaak(tag, cls, tekst){ const e = document.createElement(tag); if (cls) e.className = cls; if (tekst != null) e.textContent = tekst; return e; }
function dlTeken(m){
  const doc = $('#dl-doc'), f = document.createDocumentFragment(), tel = [];
  doc.textContent = '';
  if (m.titel && !(m.blokken[0] && m.blokken[0].s === 'kop' && dlTekst(m.blokken[0].t) === m.titel)) f.appendChild(dlMaak('h2', 'dl-titel', m.titel));
  let meta = null;
  for (const b of m.blokken) {
    if (b.s !== 'meta') meta = null;
    if (b.s !== 'li') tel.length = 0;
    switch (b.s) {
      case 'kop': f.appendChild(dlRuns(dlMaak('h' + Math.min(6, Math.max(2, (b.n | 0) + 1)), 'dl-h'), b.t)); break;
      case 'p': f.appendChild(dlRuns(dlMaak('p', 'dl-p'), b.t)); break;
      case 'li': {
        const n = Math.max(0, Math.min(8, b.n | 0)); tel.length = n + 1; tel[n] = (tel[n] || 0) + 1; // dieper niveau begint opnieuw
        const p = dlMaak('p', 'dl-li'); p.style.setProperty('--dl-n', n);
        p.appendChild(dlMaak('span', 'dl-teken', b.o ? fmtNum(tel[n]) + '.' : '•'));
        f.appendChild(dlRuns(p, b.t)); break;
      }
      case 'pre': f.appendChild(dlMaak('pre', 'dl-pre', b.x)); break;
      case 'hr': f.appendChild(dlMaak('hr', 'dl-hr')); break;
      case 'sectie': f.appendChild(dlMaak('h2', 'dl-sectie', b.x)); break;
      case 'meta':
        if (!meta) { meta = dlMaak('dl', 'dl-meta'); f.appendChild(meta); }
        meta.appendChild(dlMaak('dt', '', b.k)); meta.appendChild(dlMaak('dd', '', b.v)); break;
      case 'beeld':
        if (typeof b.src === 'string' && /^data:image\/(png|jpeg|gif|webp|svg\+xml);base64,[A-Za-z0-9+/=]+$/.test(b.src)) {
          const img = dlMaak('img', 'dl-beeld'); img.src = b.src; img.alt = b.alt || ''; img.loading = 'lazy'; f.appendChild(img);
        }
        break;
      case 'bestand': {
        const knop = dlMaak('button', 'strow dl-bestand'); knop.type = 'button';
        knop.innerHTML = '<span class="stic">' + uiIcon('document') + '</span><span class="sttxt"><b></b><small></small></span><span class="ui-icon stchev" data-icon="chevron-right"></span>';
        knop.querySelector('b').textContent = b.naam; knop.querySelector('small').textContent = fmtSize(b.grootte);
        const i = b.i | 0; knop.addEventListener('click', () => dlItem(i));
        let lijst = f.lastChild && f.lastChild.classList && f.lastChild.classList.contains('dl-bestanden') ? f.lastChild : null;
        if (!lijst) { lijst = dlMaak('div', 'stlist dl-bestanden'); f.appendChild(lijst); }
        lijst.appendChild(knop); break;
      }
      case 'tabel': {
        const wrap = dlMaak('div', 'dl-tabel'), tab = dlMaak('table');
        (b.rijen || []).forEach((rij, ri) => {
          const tr = dlMaak('tr');
          rij.forEach(cel => tr.appendChild(dlRuns(dlMaak(ri === 0 && b.kop ? 'th' : 'td'), cel)));
          tab.appendChild(tr);
        });
        wrap.appendChild(tab); f.appendChild(wrap); break;
      }
      default: break;
    }
  }
  doc.appendChild(f);
}
function dlTekst(runs){ return (runs || []).map(r => typeof r === 'string' ? r : (r && r.x) || '').join(''); }
/** De platte tekst van het document (voor voorlezen). */
function dlPlat(){
  const m = dl.r && dl.r.model; if (!m) return '';
  const uit = [];
  if (m.titel) uit.push(m.titel);
  for (const b of m.blokken) {
    if (b.s === 'kop' || b.s === 'p' || b.s === 'li') uit.push(dlTekst(b.t));
    else if (b.s === 'pre' || b.s === 'sectie') uit.push(b.x);
    else if (b.s === 'meta') uit.push(b.k + ': ' + b.v);
    else if (b.s === 'tabel') (b.rijen || []).forEach(rij => uit.push(rij.map(dlTekst).join(', ')));
  }
  return uit.filter(x => x && x.trim()).join('\n\n');
}

/* ---------- kiezen en openen ---------- */
function dlKies(){
  if (dl.bezig || !dlKan()) return;
  bronKies({ titel: t('Bestand openen'), soort: 'alles', kiezer: 'doclezer', zonder: ['kluis'], bestand: () => { dl.bezig = true; dlRender(); Android.docLezerKies(); } });
}
window.onDocLezer = function(r){
  dl.bezig = false;
  if (!r || r.cancelled || r.media) { dlRender(); return; }
  if (r.error) { toast(t(r.error)); dlRender(); return; }
  if (current === 'doclezer') { dlLaad(); window.scrollTo(0, 0); }
};
function dlItem(i){
  if (dl.bezig) return;
  dl.bezig = true; uiBezig(t('Openen…'), 'onDocLezer'); Android.docLezerItem(i);
}
/** Terug naar het bestand eronder (zip of e-mail). true = gedaan. */
function dlTerug(){
  if (!dl.r || !(dl.r.diepte > 1) || typeof Android.docLezerTerug !== 'function' || !Android.docLezerTerug()) return false;
  dlLaad(); return true;
}
function dlSluit(){
  if (typeof Android.docLezerSluit === 'function') Android.docLezerSluit();
  dl.r = null; dl.sleutel = ''; dlRender();
}
function dlElders(){
  if (!dl.r || dl.bezig) return;
  dl.bezig = true; uiBezig(t('Openen…'), 'onDocLezerElders'); Android.docLezerElders();
}
window.onDocLezerElders = function(r){
  dl.bezig = false;
  if (r && r.error) { toast(t(r.error)); return; }
  if (r && r.ereader) {
    if (typeof SOLO !== 'undefined' && SOLO && typeof soloOk === 'function' && !soloOk('ereader')) { toast(t('Boek toegevoegd aan de e-reader')); return; }
    dlNaarEreader(r.ereader);
  }
};
function dlNaarEreader(id){ jumpTo('ereader', () => { show('ereader'); if (typeof erOpen === 'function') erOpen(id); }); }

/* ---------- acties ---------- */
function dlVoorlezen(){
  let s = dlPlat();
  if (!s.trim()) { toast(t('Er is geen tekst om voor te lezen')); return; }
  if (s.length > 120000) { s = s.slice(0, s.lastIndexOf('\n\n', 120000) > 0 ? s.lastIndexOf('\n\n', 120000) : 120000); toast(t('Alleen het begin wordt voorgelezen')); }
  spText(s, 'text');
}
function dlNaarKluis(){
  if (!dl.r || dl.bezig || isPlay()) return;
  klMetKluis(() => { dl.bezig = true; uiBezig(t('Bewaren in de documentenkluis…'), 'onDocLezerKluis'); Android.docLezerNaarKluis(); });
}
window.onDocLezerKluis = function(r){
  dl.bezig = false; klDichtBuiten();
  toast(r && r.error ? t(r.error) : t('Bewaard in de documentenkluis'));
};
function dlPdf(){
  if (!dl.r || dl.bezig) return;
  if (!dlHeeftTekst() && dl.r.model.soort !== 'beeld') { toast(t('Hier valt niets van te maken')); return; }
  dl.bezig = true; uiBezig(t('PDF maken…'), 'onDocLezerPdf'); Android.docLezerPdf();
}
window.onDocLezerPdf = function(r){
  dl.bezig = false;
  if (!r || r.error) { toast(t((r && r.error) || 'Omzetten naar PDF lukte niet')); return; }
  const titel = (dl.r && dl.r.naam || '').replace(/\.[A-Za-z0-9]{1,5}$/, '');
  if (!kcNaMaken([{ name: r.name, title: titel || r.name, category: 'Documenten', source: 'lezer' }])) toast(t('PDF gemaakt: hij staat onder PDF → Gemaakt'));
  else toast(t('PDF gemaakt'));
};
function dlMenu(){
  const acts = [[t('Bestand openen'), () => dlKies(), 'folder']];
  if (dl.r) {
    if (dlHeeftTekst()) acts.push([t('Zoeken in de tekst'), () => dlZoekOpen(), 'search'], [t('Voorlezen'), () => dlVoorlezen(), 'volume']);
    if (!isPlay()) acts.push([t('Bewaren in de documentenkluis'), () => dlNaarKluis(), 'lock']);
    if (dlHeeftTekst() || dl.r.model.soort === 'beeld') acts.push([t('Omzetten naar PDF'), () => dlPdf(), 'document']);
    acts.push([t('Sluiten'), () => dlSluit(), 'close']);
  }
  openSheet(t('Documentlezer'), '', acts);
}

/* ---------- zoeken ---------- */
function dlZoekOpen(){
  if (!dl.r) return;
  $('#dl-zoek').hidden = false; const i = $('#dl-zoekin'); i.focus(); if (i.value) dlZoek(i.value);
}
function dlZoekSluit(stil){
  dlZoekWis(); const z = $('#dl-zoek'); if (!z) return;
  z.hidden = true; $('#dl-zoekin').value = ''; $('#dl-zoekn').textContent = ''; dl.zoek.q = '';
}
function dlZoekTyp(){ clearTimeout(dl.zoek.t); dl.zoek.t = setTimeout(() => dlZoek($('#dl-zoekin').value), 250); }
function dlZoekWis(){
  const doc = $('#dl-doc'); if (!doc) return;
  doc.querySelectorAll('mark.dl-hit').forEach(m => { const p = m.parentNode; p.replaceChild(document.createTextNode(m.textContent), m); p.normalize(); });
  dl.zoek.hits = []; dl.zoek.i = -1;
}
const DL_MAX_HITS = 2000;
function dlZoek(q){
  dlZoekWis(); q = (q || '').trim(); dl.zoek.q = q;
  const n = $('#dl-zoekn');
  if (q.length < 2) { n.textContent = ''; return; }
  const doc = $('#dl-doc'), laag = q.toLocaleLowerCase(), knopen = [];
  const w = document.createTreeWalker(doc, NodeFilter.SHOW_TEXT);
  for (let k = w.nextNode(); k; k = w.nextNode()) if (k.nodeValue.toLocaleLowerCase().includes(laag)) knopen.push(k);
  const hits = [];
  for (const k of knopen) {
    if (hits.length >= DL_MAX_HITS) break;
    let node = k;
    for (;;) {
      const i = node.nodeValue.toLocaleLowerCase().indexOf(laag);
      if (i < 0 || hits.length >= DL_MAX_HITS) break;
      const hit = node.splitText(i), rest = hit.splitText(q.length);
      const m = dlMaak('mark', 'dl-hit'); hit.parentNode.replaceChild(m, hit); m.appendChild(hit);
      hits.push(m); node = rest;
    }
  }
  dl.zoek.hits = hits;
  if (!hits.length) { n.textContent = t('Niet gevonden'); return; }
  dlZoekStap(1);
}
function dlZoekStap(d){
  const z = dl.zoek; if (!z.hits.length) { if ($('#dl-zoekin').value.trim() !== z.q) dlZoek($('#dl-zoekin').value); return; }
  if (z.i >= 0 && z.hits[z.i]) z.hits[z.i].classList.remove('cur');
  z.i = (z.i + d + z.hits.length) % z.hits.length;
  const m = z.hits[z.i]; m.classList.add('cur'); m.scrollIntoView({ block: 'center' });
  $('#dl-zoekn').textContent = t('{n} van {m}', { n: fmtNum(z.i + 1), m: z.hits.length >= DL_MAX_HITS ? fmtNum(DL_MAX_HITS) + '+' : fmtNum(z.hits.length) });
}
