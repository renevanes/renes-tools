/* ---------- Documentlezer ----------
 * Wens van Rene (01-12-2026): alle gangbare bestanden openen met Tools. Java leest het bestand (DocLezer: Word, Excel,
 * PowerPoint, OpenDocument, RTF, tekst, CSV, JSON, XML, HTML, e-mail, zip) en geeft een model met blokken (DocModel.json);
 * de interface zet dat met de DOM neer (alleen textContent, nooit HTML uit het bestand; plaatjes alleen als data:image,
 * links alleen http(s) via Android.openUrl). Een zip of e-mail toont de bestanden: tikken opent dat bestand erbovenop
 * (Terug gaat er weer uit). PDF's en foto's gaan naar de eigen viewer, e-boeken naar de e-reader, audio en video naar de
 * speler. Zoeken (markeren), Voorlezen, Opslaan in de kluis (het bestand zelf) en Omzetten naar PDF (wat je ziet).
 * Wens van Rene (14-12-2026): het document gaat dicht zodra je de Documentlezer verlaat, tenzij je Open houden koos (⋯);
 * Java sluit het ook na afsluiten van de app (DocLezerBridge.naAfsluiten). Volledig scherm (dlVol): alleen het document. */
const dl = { r: null, sleutel: '', bezig: false, vol: false, blijf: false, diepte: 0, zoek: { q: '', hits: [], i: -1, t: 0 } };
/** Schermen van de e-reader: daar mag het document blijven als de Documentlezer er zelf heen ging (een e-boek). */
const DL_ER = ['ereader', 'erbook', 'ercontents', 'erset'];
const DL_ELDERS = { pdf: ['Openen in de PDF-viewer', 'document'], beeld: ['Groot bekijken', 'eye'], epub: ['Openen in de e-reader', 'document'], media: ['Afspelen', 'play'] };
const DL_SOORT = () => ({ docx: t('Word-document'), doc: t('Word-document (oud formaat)'), xlsx: t('Excel-werkmap'), xls: t('Excel-werkmap (oud formaat)'),
  pptx: t('PowerPoint-presentatie'), ppt: t('PowerPoint-presentatie (oud formaat)'), odt: t('OpenDocument-tekst'), ods: t('OpenDocument-rekenblad'),
  odp: t('OpenDocument-presentatie'), rtf: t('RTF-document'), txt: t('Tekst'), md: t('Markdown'), csv: t('CSV-tabel'), tsv: t('Tabel (tabs)'),
  json: t('JSON'), xml: t('XML'), svg: t('SVG-afbeelding'), html: t('Webpagina'), eml: t('E-mail'), msg: t('Outlook-bericht'), zip: t('Zip-bestand'),
  epub: t('E-boek'), pdf: t('PDF'), beeld: t('Afbeelding'), media: t('Audio of video') });
function dlKan(){ return typeof Android.docLezer === 'function'; }
function dlEnter(name, prev){
  if (name === 'doclezer') { dl.blijf = false; dlLaad(); return; }
  if (prev === 'doclezer') { dlZoekSluit(true); dlVol(false); }
  // Even weg (melden, of een e-boek in de e-reader): het document blijft; verder gaat het dicht, tenzij Open houden.
  if (name === 'melden' || (dl.blijf && DL_ER.includes(name))) return;
  dl.blijf = false;
  if ((dl.r || prev === 'doclezer') && !(dl.r && dl.r.houden)) dlSluit();
}
/** Ophalen wat open staat (na kiezen, Openen met, een item uit een zip) en tekenen als het iets anders is. */
function dlLaad(){
  if (!dlKan()) { dl.r = null; dlRender(); return; }
  const w = typeof Android.docLezerWacht === 'function' ? rdJson(Android.docLezerWacht() || '{}', {}) : {};
  const s = Android.docLezer() || '';
  const r = s ? rdJson(s, null) : null;
  if (r && r.error) { dl.r = null; dlRender(); dlFout(r.error, true); return; }
  dl.r = r && r.model ? r : null;
  dlRender();
  if (w.error) dlFout(w.error, true);
}
/** Na terugkomen in beeld: staat er nog hetzelfde open? (kan in een ander venster veranderd of gesloten zijn). Goedkoop:
 *  alleen naam, diepte en grootte; pas bij een verschil het hele document opnieuw (dlLaad). */
function dlNaTerug(){
  if (!dlKan() || typeof Android.docLezerBoven !== 'function') return;
  const b = rdJson(Android.docLezerBoven() || 'null', null), r = dl.r;
  const zelfde = b ? !!r && r.naam === b.naam && r.diepte === b.diepte && r.grootte === b.grootte : !r;
  if (!zelfde) dlLaad();
}
/**
 * Openen lukte niet (wens van Rene, 15-12-2026: een melding die je ziet en wegklikt, geen korte pop-up). Met sluiten gaat
 * de Documentlezer daarna dicht: wat er nog open stond weg en terug naar waar Rene vandaan kwam. Een bestand uit een zip of
 * bijlage dat niet lukt, laat de zip zelf open (sluiten false).
 */
function dlFout(melding, sluiten){
  const klaar = () => {
    if (!sluiten) return;
    dlSluit();
    if (current === 'doclezer') goBack();
  };
  openModal(t('Kan dit bestand niet openen'), melding ? t(melding) : t('Dit bestand kan niet worden geopend'), null, sluiten ? t('Sluiten') : 'OK', klaar);
  const c = $('#modal-cancel'); c.style.display = 'none';
  dialogFocus.sync($('#modal-ok'));
}
function dlRender(){
  const kan = dlKan(), r = dl.r;
  $('#dl-oud').hidden = kan;
  const leeg = $('#dl-leeg'); leeg.hidden = !kan || !!r;
  if (!leeg.hidden) leeg.innerHTML = dl.bezig ? '<p class="note wacht">' + esc(t('Openen…')) + '</p>'
    : uiEmpty('document', t('Open een document, spreadsheet, presentatie, e-mail of zip-bestand.'), t('Bestand openen'), 'dlKies()');
  $('#dl-kop').hidden = !r; $('#dl-zoekknop').hidden = !r || !dlHeeftTekst();
  $('#dl-volknop').hidden = !r || !r.model.blokken.length;
  if (!r) { $('#dl-doc').hidden = true; $('#dl-doc').textContent = ''; dl.sleutel = ''; dl.diepte = 0; dlZoekSluit(true); dlVol(false); return; }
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
  const nieuw = sleutel !== dl.sleutel;
  if (nieuw) { dl.sleutel = sleutel; dlZoekSluit(true); dlTeken(m); dlZoomZet(dlZoomNu(), false, false); }
  $('#dl-doc').hidden = !m.blokken.length;
  if (!m.blokken.length) dlVol(false);
  // Meteen volledig scherm: alleen bij een nieuw bestand (niet terug uit een bestand in een zip of e-mail)
  else if (nieuw && r.diepte === 1 && !(dl.diepte > 1) && store.get('dlVolMeteen') === true && current === 'doclezer') dlVol(true);
  dl.diepte = r.diepte;
}
function dlHeeftTekst(){ const m = dl.r && dl.r.model; return !!m && m.blokken.some(b => b.s !== 'beeld' && b.s !== 'media' && b.s !== 'hr' && b.s !== 'bestand' && b.s !== 'wit'); }

/* ---------- tekenen ---------- */
/* Opmaak van Word (wens van Rene, 14-12-2026): Java geeft alleen gecontroleerde waarden (getallen, 6 hexcijfers), hier
 * nog eens nagekeken. Groottes en afstanden in em ten opzichte van de gewone tekst (basis), zodat het leesbaar blijft. */
const DL_HEX = /^[0-9A-F]{6}$/;
function dlGetal(x, min, max){ const n = Number(x); return Number.isFinite(n) ? Math.max(min, Math.min(max, n)) : 0; }
function dlKleur(x){ return typeof x === 'string' && DL_HEX.test(x) ? '#' + x : ''; }
/** Relatieve helderheid (WCAG) van 6 hexcijfers. */
function dlLicht(hex){
  const c = [0, 2, 4].map(i => { const v = parseInt(hex.substr(i, 2), 16) / 255; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); });
  return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
}
/** Een tekstkleur die op deze achtergrond te lezen is: "automatisch" wordt wit op donker, een kleur die wegvalt verdwijnt. */
function dlLeesbaar(tekst, achter){
  const a = dlLicht(achter || 'FFFFFF');
  if (!tekst) return a < 0.18 ? '#FFFFFF' : '';
  const t = dlLicht(tekst), ratio = (Math.max(a, t) + 0.05) / (Math.min(a, t) + 0.05);
  return ratio < 1.5 ? (a < 0.18 ? '#FFFFFF' : '#000000') : '#' + tekst;
}
function dlLetter(n, r, basis, achter){
  if (!basis) return;
  const z = typeof r.z === 'number' && r.z >= 4 && r.z <= 96 ? r.z : 0; if (z) n.style.fontSize = (Math.max(0.5, Math.min(4, z / basis))).toFixed(3) + 'em';
  const h = dlKleur(r.h); if (h) n.style.backgroundColor = h;
  const c = dlLeesbaar(dlKleur(r.c).slice(1), h ? h.slice(1) : achter) || (h ? '#000000' : ''); if (c) n.style.color = c; // eigen markering: niet de witte tekst van een donkere cel erven
  if (r.v === 1 || r.v === 2) { n.style.verticalAlign = r.v === 1 ? 'super' : 'sub'; if (!z) n.style.fontSize = '.75em'; }
  if (r.f === 'serif') n.style.fontFamily = 'Georgia,"Times New Roman",serif'; else if (r.f === 'mono') n.style.fontFamily = 'ui-monospace,monospace';
}
function dlVorm(el, b, basis){
  if (!basis || !el) return el;
  const em = pt => (dlGetal(pt, -300, 300) / basis).toFixed(3) + 'em';
  if (b.j === 'c' || b.j === 'r' || b.j === 'b') el.style.textAlign = { c: 'center', r: 'right', b: 'justify' }[b.j];
  if (b.il) el.style.paddingLeft = 'min(' + em(Math.max(0, b.il)) + ', 40%)';
  if (b.fi) el.style.textIndent = b.fi < 0 ? 'max(' + em(b.fi) + ', -40%)' : em(b.fi);
  if (b.vb != null) el.style.marginTop = em(Math.max(0, b.vb));
  el.style.marginBottom = em(Math.max(0, b.na || 0));
  const bg = dlKleur(b.bg);
  if (bg) {
    el.style.backgroundColor = bg; el.style.paddingTop = el.style.paddingBottom = '.15em'; el.style.paddingRight = '.3em';
    if (!el.classList.contains('dl-li')) el.style.paddingLeft = b.il ? 'min(' + em(Math.max(0, b.il)) + ', 40%)' : '.3em'; // een lijstpunt houdt zijn inspringen
    const c = dlLeesbaar('', bg.slice(1)); if (c) el.style.color = c;
  }
  return el;
}
function dlRuns(el, runs, basis, achter){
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
    dlLetter(n, r, basis, achter);
    el.appendChild(n);
  }
  return el;
}
function dlMaak(tag, cls, tekst){ const e = document.createElement(tag); if (cls) e.className = cls; if (tekst != null) e.textContent = tekst; return e; }
function dlTeken(m){
  const doc = $('#dl-doc'), f = document.createDocumentFragment(), tel = [];
  doc.textContent = '';
  // Word als pagina: wit, met de opmaak van het document; basis = grootte van de gewone tekst (punten)
  const pag = m.pagina === true, basis = pag ? dlGetal(m.basis, 6, 40) || 11 : 0, breedte = pag ? dlGetal(m.breedte, 100, 2000) || 451 : 0;
  doc.classList.toggle('dl-pagina', pag);
  doc.classList.toggle('dl-serif', pag && m.letter === 'serif');
  if (m.titel && !pag && !(m.blokken[0] && m.blokken[0].s === 'kop' && dlTekst(m.blokken[0].t) === m.titel)) f.appendChild(dlMaak('h2', 'dl-titel', m.titel));
  let meta = null;
  for (const b of m.blokken) {
    if (b.s !== 'meta') meta = null;
    if (b.s !== 'li') tel.length = 0;
    switch (b.s) {
      case 'kop': {
        const h = dlRuns(dlMaak('h' + Math.min(6, Math.max(2, (b.n | 0) + 1)), 'dl-h'), b.t, basis, dlKleur(b.bg).slice(1));
        if (pag && (b.t || []).some(r => r && r.z)) h.classList.add('dl-hz'); // grootte uit het document
        f.appendChild(dlVorm(h, b, basis)); break;
      }
      case 'p': f.appendChild(dlVorm(dlRuns(dlMaak('p', 'dl-p'), b.t, basis, dlKleur(b.bg).slice(1)), b, basis)); break;
      case 'wit': if (pag) f.appendChild(dlVorm(dlMaak('p', 'dl-p dl-wit', '\u00a0'), b, basis)); break;
      case 'li': {
        const n = Math.max(0, Math.min(8, b.n | 0)); tel.length = n + 1; tel[n] = (tel[n] || 0) + 1; // dieper niveau begint opnieuw
        const p = dlMaak('p', 'dl-li'); p.style.setProperty('--dl-n', n);
        p.appendChild(dlMaak('span', 'dl-teken', b.o ? fmtNum(tel[n]) + '.' : '•'));
        if (pag) { const v = Object.assign({}, b); delete v.il; delete v.fi; dlVorm(p, v, basis); } // inspringen van de lijst zelf blijft
        f.appendChild(dlRuns(p, b.t, basis, dlKleur(b.bg).slice(1))); break;
      }
      case 'pre': f.appendChild(dlMaak('pre', 'dl-pre', b.x)); break;
      case 'hr': f.appendChild(dlMaak('hr', 'dl-hr')); break;
      case 'sectie': f.appendChild(dlMaak('h2', 'dl-sectie', b.x)); break;
      case 'meta':
        if (!meta) { meta = dlMaak('dl', 'dl-meta'); f.appendChild(meta); }
        meta.appendChild(dlMaak('dt', '', b.k)); meta.appendChild(dlMaak('dd', '', b.v)); break;
      case 'beeld':
        if (typeof b.src === 'string' && /^data:image\/(png|jpeg|gif|webp|svg\+xml);base64,[A-Za-z0-9+/=]+$/.test(b.src)) {
          const img = dlMaak('img', 'dl-beeld'); img.src = b.src; img.alt = b.alt || ''; img.loading = 'lazy';
          if (pag) {
            const w = dlGetal(b.w, 0, 5000); if (w) img.style.width = Math.min(100, w / breedte * 100).toFixed(1) + '%';
            img.style.marginLeft = b.j === 'c' || b.j === 'r' ? 'auto' : '0'; img.style.marginRight = b.j === 'c' ? 'auto' : '0';
          }
          f.appendChild(img);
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
          rij.forEach((cel, ci) => {
            const bg = pag && Array.isArray(b.bg) && Array.isArray(b.bg[ri]) ? dlKleur(b.bg[ri][ci]) : '';
            const td = dlRuns(dlMaak(ri === 0 && b.kop ? 'th' : 'td'), cel, basis, bg.slice(1));
            if (bg) { td.style.backgroundColor = bg; const c = dlLeesbaar('', bg.slice(1)); if (c) td.style.color = c; }
            tr.appendChild(td);
          });
          tab.appendChild(tr);
        });
        wrap.appendChild(tab); f.appendChild(wrap); break;
      }
      default: break;
    }
  }
  // Een eigen laag voor de inhoud: daarop staat de zoom, zodat marges en hoogte van het document zelf niet meeschalen
  const inhoud = dlMaak('div', 'dl-inhoud'); inhoud.appendChild(f); doc.appendChild(inhoud);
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
  bronKies({ titel: t('Bestand openen'), soort: 'alles', kiezer: 'doclezer', zonder: ['kluis'], bestand: () => { dl.bezig = true; dl.item = false; if (dl.r) dl.r.houden = false; dl.diepte = 0; dlRender(); Android.docLezerKies(); } });
}
window.onDocLezer = function(r){
  dl.bezig = false;
  const item = dl.item; dl.item = false;
  // Niets nieuws open (geannuleerd, een fout): de stand opnieuw uit Java (ook Open houden van wat er al stond)
  if (!r || r.cancelled || r.media) { if (current === 'doclezer') dlLaad(); else dlRender(); return; }
  if (r.error) {
    dlRender();
    if (current === 'doclezer') dlFout(r.error, !item);
    return;
  }
  // Klaar terwijl Rene de lezer al verliet: meteen weer dicht (tenzij Open houden of even weg)
  if (current !== 'doclezer' && current !== 'melden' && !dl.blijf && !(dl.r && dl.r.houden)) { dlSluit(); return; }
  if (current === 'doclezer') { dlLaad(); window.scrollTo(0, 0); }
};
function dlItem(i){
  if (dl.bezig) return;
  dl.bezig = true; dl.item = true; uiBezig(t('Openen…'), 'onDocLezer'); Android.docLezerItem(i);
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
    if (typeof SOLO !== 'undefined' && SOLO && typeof soloOk === 'function' && !soloOk('ereader')) {
      // Losse app (ook via Openen met): Tools zelf opent bij de e-reader met dit boek; een oudere app zegt alleen dat het erin staat
      if (typeof Android.docLezerNaarEreader === 'function') Android.docLezerNaarEreader(r.ereader); else toast(t('Boek toegevoegd aan de e-reader'));
      return;
    }
    dlNaarEreader(r.ereader);
  }
};
function dlNaarEreader(id){ dl.blijf = true; jumpTo('ereader', () => { show('ereader'); if (typeof erOpen === 'function') erOpen(id); }); }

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
/* ---------- volledig scherm en open houden ---------- */
/** Alleen het document op het scherm (zonder kop, knoppen en balken van Android); terug of ✕ gaat eruit. */
function dlVol(aan){
  aan = !!aan && !!dl.r && dl.r.model.blokken.length > 0 && current === 'doclezer';
  if (aan === dl.vol) return;
  dl.vol = aan;
  document.body.classList.toggle('dl-vol', aan);
  document.body.classList.remove('dl-rust');
  $('#dl-volweg').hidden = !aan; $('#dl-volbalk').hidden = !aan; $('#dl-voortgang').hidden = !aan;
  dlVenster(aan);
  if (aan && dl.zoek.i < 0) window.scrollTo(0, 0);
  else if (aan) { const m = dl.zoek.hits[dl.zoek.i]; if (m) m.scrollIntoView({ block: 'center' }); }
  dlVoortgang();
}
/** De balken van Android weg of terug (zoals de e-reader); sessionStorage onthoudt het voor als de pagina opnieuw laadt. */
function dlVenster(aan){
  if (typeof Android.ereaderWindow !== 'function') return;
  try { Android.ereaderWindow(aan ? '{"full":true}' : '{}'); if (aan) sessionStorage.setItem('rt.dlVol', '1'); else sessionStorage.removeItem('rt.dlVol'); } catch (e) { }
}
// De pagina laadde opnieuw terwijl het volle scherm aan stond: de balken terug (de interface begint zonder volledig scherm)
try { if (sessionStorage.getItem('rt.dlVol')) dlVenster(false); } catch (e) { }
// Terug in de app: de balken opnieuw weg (Android 10 en ouder laat ze na een ander venster soms weer zien)
{ const vorige = window.onResumeApp; window.onResumeApp = function(){ if (typeof vorige === 'function') vorige(); if (dl.vol && current === 'doclezer') dlVenster(true); }; }
/** Terug (goBack): eerst uit volledig scherm. true = gedaan. */
function dlVolTerug(){
  if (!dl.vol) return false;
  if (!$('#dl-zoek').hidden) dlZoekSluit(); else dlVol(false);
  return true;
}
/* ---------- leestools (wens van Rene, 15-12-2026: ook op volledig scherm zoomen, zoeken en wat gebruikelijk is) ----------
 * Zoomen = de tekst groter of kleiner (CSS zoom op het document: de regels lopen opnieuw af, zoals zoomen in een browser),
 * met de knoppen, ⋯ of twee vingers; bewaard in store dlZoom. Op volledig scherm een balk onderin (kleiner, grootte,
 * groter, zoeken, voorlezen, naar boven) en bovenin een lijntje hoe ver je bent; een tik op het document verbergt of
 * toont de knoppen. */
const DL_ZOOM = [50, 60, 70, 80, 90, 100, 110, 125, 150, 175, 200, 250, 300], DL_ZOOM_MIN = 50, DL_ZOOM_MAX = 300;
function dlZoomNu(){ const z = Number(store.get('dlZoom')); return Number.isFinite(z) && z >= DL_ZOOM_MIN && z <= DL_ZOOM_MAX ? Math.round(z) : 100; }
/** De zoom op de inhoud van het document zetten; de plek in het document (als deel ervan) blijft, behalve met blijf false (een nieuw document). */
function dlZoomZet(z, bewaar, blijf){
  z = Math.round(Math.max(DL_ZOOM_MIN, Math.min(DL_ZOOM_MAX, Number(z) || 100)));
  const doc = $('#dl-doc'), inhoud = doc && doc.querySelector('.dl-inhoud');
  const deel = () => doc && doc.offsetHeight > 0 ? (window.scrollY - doc.offsetTop) / doc.offsetHeight : 0;
  const was = deel();
  if (bewaar !== false) store.set('dlZoom', z);
  if (inhoud) inhoud.style.zoom = z === 100 ? '' : String(z / 100);
  const pct = $('#dl-zoompct');
  if (pct) { pct.textContent = t('{n}%', { n: fmtNum(z) }); pct.setAttribute('aria-label', t('Tekstgrootte {n} procent: tik voor de gewone grootte', { n: fmtNum(z) })); }
  if (blijf !== false && doc && !doc.hidden && was > 0) window.scrollTo(0, doc.offsetTop + was * doc.offsetHeight);
  dlVoortgang();
  return z;
}
function dlZoomStap(d){
  const z = dlZoomNu();
  const volgende = d > 0 ? DL_ZOOM.find(x => x > z) : DL_ZOOM.slice().reverse().find(x => x < z);
  const n = dlZoomZet(volgende == null ? z : volgende);
  if (n === z) toast(d > 0 ? t('Groter kan niet') : t('Kleiner kan niet'));
}
/** Zoomen met twee vingers op het document (niet-passief alleen op het document zelf, alleen bij twee vingers). */
(function(){
  let begin = 0, van = 100, nu = 100;
  const afstand = e => Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY);
  const doc = document.getElementById('dl-doc'); if (!doc) return;
  doc.addEventListener('touchstart', e => { if (e.touches.length === 2) { begin = afstand(e); van = nu = dlZoomNu(); } }, { passive: true });
  doc.addEventListener('touchmove', e => {
    if (e.touches.length !== 2 || !begin) return;
    if (e.cancelable) e.preventDefault();
    const z = Math.round(van * afstand(e) / begin / 5) * 5;
    if (z !== nu) nu = dlZoomZet(z, false);
  }, { passive: false });
  const klaar = e => { if (begin && e.touches.length < 2) { begin = 0; dlZoomZet(nu); } };
  doc.addEventListener('touchend', klaar, { passive: true });
  doc.addEventListener('touchcancel', klaar, { passive: true });
  // Een tik op het document (niet op een link, knop of geselecteerde tekst) verbergt of toont de knoppen op volledig scherm
  doc.addEventListener('click', e => {
    if (!dl.vol || e.target.closest('a,button,[role="button"],.dl-link')) return;
    const sel = window.getSelection && window.getSelection(); if (sel && String(sel).length) return;
    document.body.classList.toggle('dl-rust');
  });
})();
/** Hoe ver je bent (lijntje bovenin op volledig scherm). */
function dlVoortgang(){
  const v = $('#dl-voortgang'); if (!v || !dl.vol) return;
  const h = document.documentElement.scrollHeight - window.innerHeight;
  const deel = h > 0 ? Math.max(0, Math.min(1, window.scrollY / h)) : 1;
  v.firstElementChild.style.width = (deel * 100).toFixed(1) + '%';
}
window.addEventListener('resize', () => { if (dl.vol) dlVoortgang(); });
{ let wacht = false; window.addEventListener('scroll', () => { if (!dl.vol || wacht) return; wacht = true; requestAnimationFrame(() => { wacht = false; dlVoortgang(); }); }, { passive: true }); }
function dlNaarBoven(){ window.scrollTo({ top: 0, behavior: 'smooth' }); }
function dlHouden(aan){
  if (!dl.r || typeof Android.docLezerHouden !== 'function') return;
  dl.r.houden = !!Android.docLezerHouden(!!aan);
  toast(dl.r.houden ? t('Dit document blijft open als je de Documentlezer verlaat') : t('Dit document gaat dicht als je de Documentlezer verlaat'));
}
function dlMenu(){
  const acts = [[t('Bestand openen'), () => dlKies(), 'folder']];
  if (dl.r) {
    const tegels = [];
    if (typeof Android.docLezerHouden === 'function') tegels.push(sheetSchakel(t('Open houden'), dl.r.houden, () => dlHouden(!dl.r.houden), 'pin'));
    tegels.push(sheetSchakel(t('Meteen volledig scherm'), store.get('dlVolMeteen') === true, () => store.set('dlVolMeteen', store.get('dlVolMeteen') !== true), 'fullscreen'));
    acts.unshift({ tegels, opnieuw: () => { if (current === 'doclezer' && !dl.vol) dlMenu(); } });
    if (dl.r.model.blokken.length) {
      const z = t('{n}%', { n: fmtNum(dlZoomNu()) });
      acts.push([t('Volledig scherm'), () => dlVol(true), 'fullscreen'],
        [t('Tekst groter'), () => { dlZoomStap(1); dlMenu(); }, 'plus', { stand: z }], [t('Tekst kleiner'), () => { dlZoomStap(-1); dlMenu(); }, 'minus', { stand: z }]);
    }
    if (dlHeeftTekst()) acts.push([t('Zoeken in de tekst'), () => dlZoekOpen(), 'search'], [t('Voorlezen'), () => dlVoorlezen(), 'volume']);
    if (!isPlay()) acts.push([t('Opslaan in de documentenkluis'), () => dlNaarKluis(), 'save']);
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
