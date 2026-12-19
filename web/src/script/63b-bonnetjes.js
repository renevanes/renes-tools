/* ---------- Bonnetjes (Facturen) ----------
 * Een foto van een kassabon (of een geïmporteerde foto of PDF) wordt een PDF in het facturendossier, versleuteld in de
 * documentenkluis (Facturen › Bonnetjes). De foto: het bonnetje zoeken en rechtzetten (fbVoorstel/fbRender, dezelfde
 * bewerker als overal: fotoBewerk), scanfilter (ksFilter), dan als JPEG naar het geheugen van Java (facturenBonPagina).
 * Java leest de tekst op de telefoon (tekstherkenning) en doet een voorstel (Bonnetjes.herken); Rene controleert, en na
 * Bewaren gaat het bonnetje meteen naar de ontvangers die bonnetjes direct willen (FacturenAanlever.bonnenNu).
 * Meer bestanden tegelijk importeren: een rij die je één voor één controleert. Alles in het geheugen of de cache van de app. */
const BON_LANG = 2000; // langste zijde van een gescand bonnetje
const BON_CATS = () => [t('Zakelijk diner'), t('Lunch en koffie'), t('Kantoorartikelen'), t('Reiskosten'), t('Parkeren'), t('Brandstof'),
  t('Computer en elektronica'), t('Software en abonnementen'), t('Telefoon en internet'), t('Representatie en relatiegeschenken'),
  t('Vakliteratuur en cursussen'), t('Gereedschap en materiaal'), t('Overig')];
const BON_VELDEN = ['winkel', 'datum', 'totaal', 'btw21', 'btw9', 'betaal', 'cat'];
const bon = { rij: [], nr: 0, huidig: null, camNr: 0, stream: null, extra: false, bezig: false, gedaan: 0 };

function bonStart(){ faNaar('facbon'); bonTeken(); fdVoorbeelden(); }
/** Het formulier pas bij het eerste openen in het scherm zetten (minder elementen bij het starten van de app). */
function bonMaak(){
  const tpl = $('#bon-tpl'); if (!tpl) return;
  tpl.replaceWith(tpl.content);
  for (const id of ['totaal', 'btw21', 'btw9']) $('#bon-' + id).addEventListener('input', bonBtwHint);
  fdVoorbeelden(); // voorbeeldbedragen in de notatie van Regio en taal
  // Het bonnetje vergroten met de vaste set (docZoom, kern/web/script/beeldzoom.js): kleine bedragen en btw goed nalezen
  bon.bz = docZoom($('#bon-img').parentElement, { id: 'bon-zoom' }); $('#bon-img').addEventListener('load', () => bon.bz.herzien());
}
function bonOpen(){ return current === 'facbon'; }
function bonModusNu(){ const m = store.get('bonModus', 'scan'); return ['scan', 'kleur', 'foto'].includes(m) ? m : 'scan'; }

/* ---------- het scherm ---------- */
function bonTeken(){
  bonMaak();
  const h = bon.huidig;
  $('#bon-begin').hidden = !!h; $('#bon-werk').hidden = !h; $('#bon-form').hidden = !h;
  $('#bon-overslaan').hidden = !bon.rij.length && !(h && h.uitRij);
  const rij = $('#bon-rij'), over = bon.rij.length;
  rij.hidden = !(h && (h.uitRij || over));
  if (!rij.hidden) rij.textContent = t('Bonnetje {nr} van {n}', { nr: fmtNum(bon.gedaan + 1), n: fmtNum(bon.gedaan + 1 + over) });
  $('#bon-modus').value = bonModusNu();
  if (!h) { if (bon.bz) bon.bz.leeg(); $('#bon-img').removeAttribute('src'); bonNaarTekst(); return; }
  const foto = h.soort === 'foto';
  $('#bon-fotoacts').hidden = !foto || !!h.laden; // geen tweede foto bij een bestand dat nog geladen wordt
  $('#bon-modus').hidden = !foto; $('label[for="bon-modus"]').hidden = !foto; // soort scan alleen bij een foto
  $('#bon-fotos').textContent = foto ? (h.fotos.length > 1 ? tn(h.fotos.length, 'Eén foto', '{n} foto\'s (één bonnetje)') : '') : t('PDF: wordt bewaard zoals hij is.');
  const eerste = foto ? h.fotos[0] && h.fotos[0].jpeg : h.beeld;
  if (eerste) $('#bon-img').src = eerste; else $('#bon-img').removeAttribute('src');
  bonLijsten(); bonNaarTekst(); bonBtwHint();
}
/** Suggesties: de categorieën (vaste en eerder gebruikte) en winkels van eerdere bonnetjes. */
function bonLijsten(){
  const items = ((typeof faDos !== 'undefined' && faDos) || {}).items || [];
  const cats = [...new Set(BON_CATS().concat(items.map(x => (x.meta || {}).categorie).filter(Boolean)))];
  $('#bon-cats').innerHTML = cats.map(c => '<option value="' + esc(c) + '">').join('');
  const winkels = [...new Set(items.filter(x => x.leverancier === 'bonnetjes').map(x => x.leverancierNaam).filter(Boolean))].slice(0, 60);
  $('#bon-winkels').innerHTML = winkels.map(w => '<option value="' + esc(w) + '">').join('');
}
/** Waar het bonnetje na Bewaren heen gaat (de ontvangers en hun keuze voor bonnetjes). */
function bonNaarTekst(){
  const el = $('#bon-naar'); if (!el) return;
  const l = rdJson(Android.facturenBonOntvangers ? Android.facturenBonOntvangers() : '[]', []).filter(o => o.actief !== false);
  const namen = k => l.filter(o => o.bonnen === k).map(o => '<span translate="no">' + esc(o.naam) + '</span>').join(', ');
  const direct = namen('direct'), mee = namen('schema');
  let html = direct ? t('Gaat na Bewaren meteen per mail naar {namen}.', { namen: direct }) : '';
  if (mee) html += (html ? ' ' : '') + t('Gaat mee met de facturen naar {namen}.', { namen: mee });
  if (!html) html = esc(t('Nog geen boekhouder die bonnetjes krijgt: het bonnetje blijft in je dossier.')) + ' <button class="linkish" onclick="faNaar(\'facaanl\')">' + esc(t('Ontvanger instellen')) + '</button>';
  el.innerHTML = html;
}
function bonBtwHint(){
  const tot = fdInvoer($('#bon-totaal').value), b21 = fdInvoer($('#bon-btw21').value) || 0, b9 = fdInvoer($('#bon-btw9').value) || 0;
  $('#bon-btwhint').textContent = tot !== '' && (b21 || b9) ? t('Zonder btw: {bedrag}', { bedrag: FD_EUR(Math.round((tot - b21 - b9) * 100) / 100) }) : '';
}
function bonModus(v){
  store.set('bonModus', ['scan', 'kleur', 'foto'].includes(v) ? v : 'scan');
  const h = bon.huidig; if (h && h.soort === 'foto' && h.fotos.length) bonVerwerkAlles(true);
}
function bonVeldenLeeg(){
  bonMaak();
  for (const id of BON_VELDEN.concat(['notitie'])) { const el = $('#bon-' + id); el.value = ''; delete el.dataset.auto; }
  $('#bon-msg').textContent = ''; $('#bon-lees').textContent = '';
}

/* ---------- foto's: rechtzetten en scannen ---------- */
/** Eén foto verwerken: bijsnijden/rechtzetten volgens ops, dan het scanfilter. Geeft een JPEG (data-URL). */
async function bonVerwerk(f){
  const c = await fbRender(f.foto, f.ops, BON_LANG), m = bonModusNu();
  if (m !== 'foto') { const cx = c.getContext('2d'); cx.putImageData(ksFilter(cx.getImageData(0, 0, c.width, c.height), m), 0, 0); }
  return c.toDataURL('image/jpeg', m === 'scan' ? 0.75 : 0.82);
}
/** Alle foto's opnieuw verwerken (na bijsnijden of een andere soort scan), naar Java, en eventueel opnieuw lezen. */
async function bonVerwerkAlles(lees){
  const h = bon.huidig; if (!h || h.soort !== 'foto') return;
  const nr = ++h.versie;
  uiWachtTekst($('#bon-lees'), t('Bonnetje rechtzetten…'));
  try { for (const f of h.fotos) { f.jpeg = await bonVerwerk(f); if (bon.huidig !== h || h.versie !== nr) return; } }
  catch (e) { $('#bon-lees').textContent = t('Rechtzetten lukt niet. Probeer Bijsnijden.'); return; }
  let fout = '';
  try { Android.facturenBonWis(); for (const f of h.fotos) { fout = Android.facturenBonPagina(f.jpeg) || ''; if (fout) break; } } catch (e) { fout = t('Deze foto is niet te lezen'); }
  bonTeken();
  if (fout) { $('#bon-lees').textContent = fout; return; }
  if (lees) bonLees(); else $('#bon-lees').textContent = '';
}
/** Een nieuwe foto: het bonnetje zoeken (voorstel), verwerken en lezen. erbij = nog een foto van hetzelfde (lange) bonnetje. */
async function bonNieuweFoto(c, erbij, uitRij){
  if (!erbij || !bon.huidig || bon.huidig.soort !== 'foto') { bonVeldenLeeg(); bon.huidig = { soort: 'foto', fotos: [], versie: 0, leesNr: 0, uitRij: uitRij || null }; }
  const h = bon.huidig;
  bonTeken(); uiWachtTekst($('#bon-lees'), t('Bonnetje zoeken…'));
  let ops = fbLeeg();
  try { const v = await fbVoorstel(c, 'doc'); if (v) ops = v.ops; } catch (e) { /* dan de hele foto */ }
  if (bon.huidig !== h) return;
  h.fotos.push({ foto: c, ops });
  await bonVerwerkAlles(true);
}

/* ---------- camera (in de interface, alleen zolang hij open is) ---------- */
function bonCamOpen(){ const c = $('#bon-cam'); return !!c && c.classList.contains('on'); }
function bonCamera(erbij){ if (bon.bezig || (bon.huidig && bon.huidig.laden)) return; bon.extra = !!erbij; Android.facturenBonCamera(); }
window.onFacturenBonCamera = function(ok){
  if (!bonOpen()) { Android.facturenBonCameraDone(); return; }
  if (!ok) { toast(t('Zonder toestemming voor de camera kan de app geen foto maken')); return; }
  const box = $('#bon-cam'), v = $('#bon-video');
  box.classList.add('on'); bon.camNr++; $('#bon-camfoto').disabled = true; $('#bon-cammsg').textContent = t('Camera starten…');
  dialogFocus.base($('#s-facbon'), true);
  if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { $('#bon-cammsg').textContent = t('De camera is hier niet beschikbaar.'); return; }
  navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment', width: { ideal: 3840 }, height: { ideal: 2160 } }, audio: false }).then(stream => {
    if (!bonCamOpen()) { stream.getTracks().forEach(tt => tt.stop()); return; }
    bon.stream = stream; v.srcObject = stream; v.play().catch(() => {});
    $('#bon-cammsg').textContent = t('Leg het bonnetje op een donkere ondergrond en houd het helemaal in beeld');
    $('#bon-camfoto').disabled = false;
  }).catch(() => { $('#bon-cammsg').textContent = t('De camera start niet.'); });
};
function bonCamDicht(){
  const box = $('#bon-cam'), was = bonCamOpen();
  if (bon.stream) { bon.stream.getTracks().forEach(tt => tt.stop()); bon.stream = null; }
  const v = $('#bon-video'); if (v) v.srcObject = null;
  if (box) box.classList.remove('on');
  if (was) dialogFocus.base($('#s-facbon'), false);
  Android.facturenBonCameraDone();
}
async function bonCamKlik(){
  const knop = $('#bon-camfoto');
  if (knop.disabled || !$('#bon-video').videoWidth) return;
  knop.disabled = true; $('#bon-cammsg').textContent = t('Foto maken… houd de telefoon stil');
  const nr = bon.camNr, c = await camFoto($('#bon-video'), bon.stream, 3200);
  if (!bonCamOpen() || bon.camNr !== nr) return;
  bonCamDicht();
  if (!c) { toast(t('De foto is niet gelukt. Probeer het opnieuw.')); return; }
  bonNieuweFoto(c, bon.extra);
}

/** Bijsnijden en rechtzetten met de bewerker van de app (bij meer foto's: eerst kiezen welke). */
function bonBijsnijden(){
  const h = bon.huidig; if (!h || h.soort !== 'foto' || !h.fotos.length) return;
  const bewerk = async i => {
    const f = h.fotos[i];
    const r = await fotoBewerk({ src: f.foto, ops: f.ops, titel: t('Bonnetje bijsnijden'), knop: t('Klaar'), afdekken: false });
    if (!r || bon.huidig !== h || !h.fotos[i]) return;
    f.ops = r.ops; bonVerwerkAlles(true);
  };
  if (h.fotos.length === 1) { bewerk(0); return; }
  openSheet(t('Welke foto?'), '', h.fotos.map((f, i) => [t('Foto {n}', { n: fmtNum(i + 1) }), () => bewerk(i)]).concat([[t('Foto {n} weghalen', { n: fmtNum(h.fotos.length) }), () => { h.fotos.pop(); bonVerwerkAlles(true); }]]));
}

/* ---------- lezen (tekstherkenning op de telefoon) ---------- */
function bonLees(){
  const h = bon.huidig; if (!h || h.laden) return;
  h.leesNr = ++bon.nr;
  uiWachtTekst($('#bon-lees'), t('Bonnetje lezen…'));
  Android.facturenBonLees(h.soort === 'pdf' ? h.token : '', h.leesNr);
}
window.onFacturenBonGelezen = function(r){
  if (typeof r === 'string') r = rdJson(r, {});
  const h = bon.huidig; if (!h || !r || r.nr !== h.leesNr) return;
  if (r.error) { $('#bon-lees').textContent = r.error; return; }
  const zet = (id, v) => { const el = $('#bon-' + id); if (v == null || v === '') return; if (el.value === '' || el.value === el.dataset.auto) { el.value = v; el.dataset.auto = v; } };
  zet('winkel', r.winkel); zet('datum', r.datum); zet('totaal', r.totaal && fdIn(r.totaal)); zet('btw21', r.btw21 && fdIn(r.btw21)); zet('btw9', r.btw9 && fdIn(r.btw9)); zet('betaal', r.betaalwijze); zet('cat', r.categorie);
  const n = ['winkel', 'datum', 'totaal', 'btw21', 'btw9', 'betaalwijze'].filter(k => r[k]).length;
  $('#bon-lees').textContent = !r.tekst ? t('Er is geen tekst gevonden. Vul de gegevens zelf in, of maak een scherpere foto.')
    : n ? t('Ingevuld wat Tools herkende. Controleer het en vul aan waar nodig.') : t('Tools herkende niets. Vul de gegevens zelf in.');
  bonBtwHint();
};

/* ---------- importeren: meer foto's en PDF's tegelijk ---------- */
function bonImport(){ if (bon.bezig) return; uiBezig(t('Bestanden inlezen…'), 'onFacturenBonImport'); Android.facturenBonImport(); }
window.onFacturenBonImport = function(r){
  if (typeof r === 'string') r = rdJson(r, {});
  if (!r || r.error === '') return; // geen bestand gekozen
  if (r.error) { toast(r.error); return; }
  if (r.fouten) toast(tn(r.fouten, 'Eén bestand is niet te lezen en overgeslagen', '{n} bestanden zijn niet te lezen en overgeslagen'));
  if (!(r.items || []).length) return;
  if (!bonOpen()) faNaar('facbon');
  const nieuw = !bon.huidig;
  bon.rij = bon.rij.concat(r.items);
  if (nieuw) { bon.gedaan = 0; bonVolgende(); } else bonTeken();
};
/** Het volgende bonnetje uit de rij, of klaar. */
async function bonVolgende(){
  bonVeldenLeeg();
  const it = bon.rij.shift();
  if (!it) { bon.huidig = null; bonTeken(); return; }
  // het beeld maakt Java op een eigen draad (een grote foto of PDF): intussen staat er wat er gebeurt
  bon.huidig = { soort: it.soort === 'pdf' ? 'pdf' : 'foto', fotos: [], token: it.token, versie: 0, leesNr: 0, uitRij: it, laden: true };
  bonTeken(); uiWachtTekst($('#bon-lees'), t('Bonnetje openen…'));
  const nr = ++bon.nr, h0 = bon.huidig;
  const beeld = await new Promise(klaar => { bon.beeldWacht = { nr, klaar }; Android.facturenBonBeeld(it.token, nr); });
  if (bon.huidig !== h0) return; // intussen geannuleerd of overgeslagen
  if (!beeld) { Android.facturenBonWeg(it.token); toast(t('Dit bestand is niet te lezen en overgeslagen')); bon.gedaan++; bon.huidig = null; bonVolgende(); return; }
  if (it.soort === 'pdf') {
    bon.huidig = { soort: 'pdf', token: it.token, beeld, leesNr: 0, uitRij: it };
    bonTeken(); bonLees(); return;
  }
  const img = new Image(); img.src = beeld;
  try { await img.decode(); } catch (e) { if (bon.huidig !== h0) return; Android.facturenBonWeg(it.token); bon.gedaan++; bon.huidig = null; bonVolgende(); return; }
  const c = document.createElement('canvas'); c.width = img.naturalWidth; c.height = img.naturalHeight; c.getContext('2d').drawImage(img, 0, 0);
  if (bon.huidig !== h0) return;
  bon.huidig = null; bonNieuweFoto(c, false, it);
}
window.onFacturenBonBeeld = function(r){
  if (typeof r === 'string') r = rdJson(r, {});
  const w = bon.beeldWacht; if (!w || !r || r.nr !== w.nr) return;
  bon.beeldWacht = null; w.klaar(r.beeld || '');
};

/* ---------- bewaren ---------- */
function bonGegevens(){
  return { winkel: $('#bon-winkel').value.trim(), datum: $('#bon-datum').value, totaal: fdUit($('#bon-totaal').value), btw21: fdUit($('#bon-btw21').value),
    btw9: fdUit($('#bon-btw9').value), betaalwijze: $('#bon-betaal').value, categorie: $('#bon-cat').value.trim(), notitie: $('#bon-notitie').value.trim() };
}
function bonBewaar(){
  const h = bon.huidig; if (!h || h.laden || bon.bezig) return;
  const g = bonGegevens(), m = $('#bon-msg');
  if (!g.winkel) { m.textContent = t('Vul de winkel of het restaurant in'); $('#bon-winkel').focus(); return; }
  if (!g.datum) { m.textContent = t('Vul de datum van het bonnetje in'); $('#bon-datum').focus(); return; }
  if (fdGetal(g.totaal) === '') { m.textContent = t('Vul het totaalbedrag in, bijv. {bedrag}', { bedrag: fmtNumIn(12.5, 2) }); $('#bon-totaal').focus(); return; }
  { const f = fdBedragFout($('#bon-totaal').value) || fdBedragFout($('#bon-btw21').value, true) || fdBedragFout($('#bon-btw9').value, true); if (f) { m.textContent = f; return; } }
  if (h.soort === 'foto' && !h.fotos.length) { m.textContent = t('Maak eerst een foto van het bonnetje'); return; }
  const doe = () => {
    bon.bezig = true; $('#bon-bewaar').disabled = true; m.classList.remove('bad'); uiWachtTekst(m, t('Bewaren…'));
    h.bewaarNr = ++bon.nr;
    Android.facturenBonBewaar(h.soort === 'pdf' ? h.token : '', JSON.stringify(g), h.bewaarNr);
  };
  // Staat hetzelfde bonnetje er al (zelfde winkel, dag en bedrag)?
  if (typeof fdLaad === 'function' && !faDos) fdLaad();
  const tot = fdGetal(g.totaal), al = (((typeof faDos !== 'undefined' && faDos) || {}).items || []).find(x => x.leverancier === 'bonnetjes' && (x.meta || {}).datum === g.datum
    && fdGetal((x.meta || {}).bedrag) === tot && String(x.leverancierNaam || '').toLowerCase() === g.winkel.toLowerCase());
  if (al) { askConfirm(t('Staat dit bonnetje er al?'), t('Er is al een bonnetje van {winkel} op {datum} van {bedrag}. Toch bewaren?', { winkel: g.winkel, datum: FD_DAG(g.datum), bedrag: FD_EUR(tot) }), t('Toch bewaren'), doe); return; }
  doe();
}
window.onFacturenBon = function(r){
  if (typeof r === 'string') r = rdJson(r, {});
  const h = bon.huidig; bon.bezig = false;
  const k = $('#bon-bewaar'); if (k) k.disabled = false;
  if (!h || !r || r.nr !== h.bewaarNr) return;
  const m = $('#bon-msg');
  if (r.error) { m.classList.add('bad'); m.textContent = r.error; return; }
  m.textContent = '';
  const naar = (r.namen || []).join(', ');
  toast(r.aantal && naar ? t('✓ Bewaard en verstuurd aan {naam}', { naam: naar }) : (r.fouten || []).length ? t('✓ Bewaard. Versturen lukte nog niet; Tools probeert het later opnieuw.') : r.bezig ? t('✓ Bewaard. Het gaat zo naar je boekhouder.') : t('✓ Bewaard in het dossier'));
  if (h.uitRij && h.soort === 'foto') Android.facturenBonWeg(h.uitRij.token);
  if (typeof fdLaad === 'function') { fdLaad(); faLaad(); faSamenvatting(); }
  bon.gedaan++;
  if (bon.rij.length) { bonVolgende(); return; }
  bon.huidig = null; bon.gedaan = 0; bonVeldenLeeg(); bonTeken();
};
function bonOverslaan(){
  const h = bon.huidig; if (!h || bon.bezig) return;
  if (h.uitRij) Android.facturenBonWeg(h.uitRij.token);
  bon.gedaan++; bon.huidig = null; Android.facturenBonWis(); bonVolgende();
}
/** Stoppen: het bonnetje (en wat nog in de rij staat) niet bewaren. */
function bonAnnuleer(){
  if (bon.bezig) { toast(t('Even wachten: het bonnetje wordt bewaard')); return; }
  const weg = () => {
    if (bon.huidig && bon.huidig.uitRij) Android.facturenBonWeg(bon.huidig.uitRij.token);
    bon.rij.forEach(it => Android.facturenBonWeg(it.token));
    bon.rij = []; bon.huidig = null; bon.gedaan = 0; Android.facturenBonWis(); bonVeldenLeeg(); bonTeken();
  };
  if (bon.rij.length) askConfirm(t('Stoppen met importeren?'), tn(bon.rij.length, 'Dit bonnetje en het volgende worden niet bewaard.', 'Dit bonnetje en de {n} andere worden niet bewaard.'), t('Stoppen'), weg);
  else weg();
}
(function(){
  const pauze = window.onPauseApp; window.onPauseApp = function(){ if (pauze) pauze(); if (bonCamOpen()) bonCamDicht(); }; // de camera nooit op de achtergrond
})();
