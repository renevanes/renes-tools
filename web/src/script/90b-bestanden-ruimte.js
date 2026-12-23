/* ---------- Bestanden: ruimte vrijmaken ---------- */
// Java (BestandenRuimte) doet één ronde langs de opslag en houdt de uitkomst alleen in het geheugen. De interface noemt een
// bestand met zijn nummer (i) in die ronde (nr); Java kijkt vóór het weghalen of het nog hetzelfde bestand is en laat van
// dubbele bestanden er altijd één staan. Er gaat niets weg zonder dat Rene het kiest en bevestigt.
let bsr = { d: null, bezig: false, stopt: false, fout: '', keuze: new Set(), houd: {}, oud: null, oudL: [] };

function bsrKan(){ return typeof Android.bestandenRuimte === 'function'; }
function bsrTab(){ return uiTabNu('#bsr-tabs') || 'groot'; }
function bsrRonde(){ return (bsr.d && bsr.d.ronde) || null; }

function bsrEnter(prev){
  uiLaterScherm('bestandenruimte');
  // Van buiten: het eerste tabblad, niets gekozen (terug uit een geopend bestand of de instellingen: zoals het was)
  if (!BS_SCHERMEN.includes(prev) && prev !== 'doclezer' && prev !== 'melden') uiTab('#bsr-tabs', 'groot');
  bsrRender();
  if (bsrKan()) Android.bestandenRuimteStand();
}
/** Bestanden verlaten: niets meer gekozen. Wat gevonden is, houdt Java nog hooguit een dag in het geheugen. */
function bsrVerlaat(){ bsr.keuze.clear(); bsr.oud = null; bsr.oudL = []; bsr.houd = {}; }
/** Terug: eerst de keuze weg, dan uit een map met oude bestanden. true = gedaan. */
function bsrTerug(){
  if (bsr.keuze.size) { bsrKeuzeWeg(); return true; }
  if (bsr.oud !== null && bsrTab() === 'oud') { bsrOudDicht(); return true; }
  return false;
}

/* ---------- zoeken ---------- */
function bsrZoek(){
  const c = bsCfg(), r = Android.bestandenRuimte(JSON.stringify({ minKb: c.ruimteMin, verborgen: c.verborgen }));
  if (r) { const o = rdJson(r, {}) || {}; toast(o.fout || t('Zoeken lukte niet')); return; }
  bsr.bezig = true; bsr.stopt = false; bsr.fout = ''; bsrVerlaat();
  bsrWacht(t('Bestanden zoeken…'));
  bsrRender();
  const s = $('#bsr-stop'); if (s) s.focus({ preventScroll: true });
}
function bsrStop(){ bsr.stopt = true; Android.bestandenRuimteStop(); bsrWacht(t('Bezig met stoppen…')); $('#bsr-stop').disabled = true; }
function bsrWacht(tekst, deel){ uiWacht($('#bsr-wacht'), tekst, deel); }
/** De voortgang van het zoeken staat op het scherm zelf; anders (en bij het weghalen) in de balk onderin. */
uiVgEigen['bestanden-ruimte'] = r => {
  if (current !== 'bestandenruimte' || !bsr.bezig) return false;
  if (r.klaar || bsr.stopt) return true;
  if (r.stap === 'zoeken') bsrWacht(r.gedaan ? t('Bestanden zoeken… {n} bekeken', { n: fmtNum(r.gedaan) }) : t('Bestanden zoeken…'));
  else if (r.stap === 'vergelijken') bsrWacht(t('Dubbele bestanden vergelijken… {gedaan} van {totaal}', { gedaan: fmtSize(r.gedaan || 0), totaal: fmtSize(r.totaal || 0) }), r.totaal ? r.gedaan / r.totaal : undefined);
  return true;
};
window.onBestandenRuimte = function(r){
  r = r || {};
  if (r.ok) { bsrZet(r); if (!r.bezig) bsr.fout = ''; } else { bsr.bezig = false; bsr.fout = r.fout || t('Zoeken lukte niet'); }
  if (current === 'bestandenruimte') bsrRender();
};
/** Een nieuwe stand: hoort hij bij een andere ronde, dan passen de nummers niet meer en is er niets gekozen. */
function bsrZet(r){
  if (!bsr.d || bsr.d.nr !== r.nr) { bsrVerlaat(); ['bsrg', 'bsrd', 'bsrm', 'bsro'].forEach(k => uiPagNul(k)); }
  bsr.d = r.ronde ? r : null;
  bsr.bezig = !!r.bezig;
}

/* ---------- tekenen ---------- */
function bsrRender(){
  uiLaterScherm('bestandenruimte');
  const r = bsrRonde();
  $('#bsr-begin').hidden = bsr.bezig || !!r;
  $('#bsr-bezig').hidden = !bsr.bezig;
  $('#bsr-uit').hidden = bsr.bezig || !r;
  if (bsr.bezig) { if (!$('#bsr-wacht').textContent) bsrWacht(t('Bestanden zoeken…')); bsrOnder(); return; }
  $('#bsr-stop').disabled = false; bsrWacht('');
  if (bsr.fout) { toast(bsr.fout); bsr.fout = ''; }
  if (r) {
    $('#bsr-stand').textContent = bsSamen(t('Gezocht {wanneer}', { wanneer: fmtDT(r.t, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) }),
      tn(r.bestanden, 'één bestand', '{n} bestanden', { n: fmtNum(r.bestanden) }), fmtSize(r.bytes),
      r.gestopt ? t('gestopt, dus niet compleet') : (r.afgekapt || r.dubbelAfgekapt) && t('niet alles bekeken'));
    bsrGroot(); bsrDubbel(); bsrOud(); bsrTools(); bsrPrul();
  }
  bsrOnder();
}
/** Een rij: tik = kiezen, ⋯ = het menu. */
function bsrRij(it, o){
  const rij = document.createElement('div'); rij.className = 'bs-rij'; rij.classList.toggle('gekozen', o.gekozen); rij.setAttribute('role', 'listitem');
  const b = document.createElement('button'); b.type = 'button'; b.className = 'bs-hoofd'; b.setAttribute('aria-pressed', String(o.gekozen)); b.onclick = o.kies;
  const ic = document.createElement('span'); bsIcVul(ic, it, o.gekozen);
  const tx = document.createElement('span'); tx.className = 'bs-tx';
  const n = document.createElement('b'); n.textContent = it.n; n.setAttribute('translate', 'no');
  const sm = document.createElement('small'); sm.textContent = o.info; sm.setAttribute('translate', 'no');
  tx.append(n, sm); b.append(ic, tx);
  const m = document.createElement('button'); m.type = 'button'; m.className = 'icon-btn bs-menu';
  m.setAttribute('aria-label', t('Meer voor {naam}', { naam: it.n })); m.innerHTML = uiIcon('more'); m.onclick = o.menu;
  rij.append(b, m);
  return rij;
}
/** De map in een rij: kort, met de naam van de plek alleen als het niet de telefoon zelf is (het hele pad staat in het menu). */
function bsrMap(it){ return it.plek === '0' && it.p ? it.p : bsWaar(it); }
function bsrBestand(it, metDatum){
  const info = metDatum ? bsInfoTekst(it) : bsSamen(fmtSize(it.s || 0), bsrMap(it));
  return bsrRij(it, { gekozen: bsr.keuze.has(it.i), kies: () => bsrKies(it.i), info, menu: () => bsrMenu(it) });
}
function bsrLijst(box, pag, k, l, teken, rij, leeg){
  box = $(box); box.textContent = '';
  if (!l.length) { box.innerHTML = uiEmpty('check', leeg); uiPagZet(pag, ''); return; }
  const d = uiPagDeel(k, l, teken);
  d.rijen.forEach(x => box.appendChild(rij(x)));
  uiPagZet(pag, d.html);
}
function bsrGroot(){ bsrLijst('#bsr-groot', '#bsr-groot-pag', 'bsrg', bsrRonde().groot, bsrGroot, x => bsrBestand(x), t('Geen bestanden gevonden.')); }
function bsrDubbel(){
  const r = bsrRonde(), l = r.dubbel;
  $('#bsr-dubbel-t').textContent = !l.length ? '' : tn(r.dubbelN, 'Eén groep, {grootte} te winnen',
    '{n} groepen, {grootte} te winnen', { n: fmtNum(r.dubbelN), grootte: fmtSize(r.dubbelS) });
  $('#bsr-dubbel-alle').hidden = !l.length;
  bsrLijst('#bsr-dubbel', '#bsr-dubbel-pag', 'bsrd', l, bsrDubbel, bsrGroep,
    r.dubbelAfgekapt || r.gestopt ? t('Nog geen dubbele bestanden gevonden; niet alles is vergeleken.') : t('Geen dubbele bestanden gevonden.'));
}
function bsrGroep(g){
  const h = bsrHoud(g);
  return bsrRij(h, { gekozen: bsr.keuze.has(g.g), kies: () => bsrKies(g.g),
    info: t('{n}× {grootte} · blijft: {map}', { n: fmtNum(g.n), grootte: fmtSize(g.s), map: bsrMap(h) }), menu: () => bsrGroepMenu(g) });
}
/** Een map waar bestanden vaak als extra kopie terechtkomen: Downloads en de media van berichtenapps. */
function bsrDoorgang(it){ return /^(downloads?|whatsapp|whatsapp business|telegram)(\/|$)/i.test(it.p || '') || /^android\/media(\/|$)/i.test(it.p || ''); }
/** Welk bestand van een groep blijft: zelf gekozen, of volgens de instelling (stukken: de oudste eerst). */
function bsrHoud(g){
  const st = g.stukken, zelf = st.find(x => x.i === bsr.houd[g.g]); if (zelf) return zelf;
  const c = bsCfg().ruimteHoud;
  if (c === 'nieuw') return st.reduce((a, b) => (b.t || 0) > (a.t || 0) ? b : a);
  return (c === 'map' && st.find(x => !bsrDoorgang(x))) || st[0];
}
function bsrOud(){
  const r = bsrRonde(), mnd = bsCfg().ruimteMaanden, m = Math.max(0, r.maanden.indexOf(mnd)), open = r.oud.find(g => g.g === bsr.oud);
  if (!open) bsr.oud = null;
  $('#bsr-maanden').value = String(mnd);
  $('#bsr-oud-mappen').hidden = !!open; $('#bsr-oud-map').hidden = !open;
  const box = $('#bsr-oud'); box.textContent = '';
  const l = r.oud.filter(g => g.per[m][0] > 0).sort((a, b) => b.per[m][1] - a.per[m][1]);
  if (!l.length) box.innerHTML = uiEmpty('check', t('Geen oude bestanden in Downloads of je berichtenapps.'));
  const d = uiPagDeel('bsrm', l, bsrOud);
  d.rijen.forEach(g => box.appendChild(bsStRij(g.soort === 'download' ? 'download' : 'message', g.map.split('/').pop(),
    bsSamen(tn(g.per[m][0], 'één bestand', '{n} bestanden', { n: fmtNum(g.per[m][0]) }), fmtSize(g.per[m][1])), () => bsrOudOpen(g.g), true)));
  uiPagZet('#bsr-oudm-pag', d.html);
  if (open) bsrOudLijst();
}
function bsrOudOpen(g){
  bsr.oud = g; bsr.keuze.clear(); uiPagNul('bsro');
  if (!bsrOudHaal()) { bsr.oud = null; return; }
  bsrRender();
  const b = $('#bsr-oud-terug'); if (b) b.focus({ preventScroll: true });
}
function bsrOudHaal(){
  const r = rdJson(Android.bestandenRuimteOud(bsr.d.nr, bsr.oud, bsCfg().ruimteMaanden), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet')); return false; }
  bsr.oudL = r.items || []; bsr.oudN = r.n || 0; bsr.oudS = r.s || 0;
  return true;
}
function bsrOudLijst(){
  const g = bsrRonde().oud.find(x => x.g === bsr.oud), e = $('#bsr-oud-t');
  e.textContent = t('{map}: {n} bestanden, {grootte}', { map: g ? g.map.split('/').pop() : '', n: fmtNum(bsr.oudN), grootte: fmtSize(bsr.oudS) }); e.setAttribute('translate', 'no');
  $('#bsr-oud-alle').hidden = !bsr.oudL.length;
  bsrLijst('#bsr-oudl', '#bsr-oud-pag', 'bsro', bsr.oudL, bsrOudLijst, x => bsrBestand(x, true), t('Geen oude bestanden meer in deze map.'));
}
function bsrOudDicht(){ bsr.oud = null; bsr.oudL = []; bsr.keuze.clear(); bsrRender(); }
function bsrMaanden(){ bsCfgZet('ruimteMaanden', parseInt($('#bsr-maanden').value, 10) || 6); uiPagNul('bsrm'); bsrOud(); }

/* Wat Tools zelf gebruikt: [naam, pictogram, scherm] (zonder scherm: niets om heen te gaan) */
function bsrDelen(){
  return { modellen: [t('Modellen (taal, spraak, stemmen)'), 'download', 'models'], podcasts: [t('Podcasts'), 'headphones', 'podsetdl'],
    kluis: [t('Documentenkluis'), 'lock', 'kluis'], opnames: [t('Opgenomen gesprekken'), 'phone', 'recorder'], slaappraat: [t('Slaappraat'), 'moon', 'sleep'],
    ereader: [t('E-reader'), 'notes', 'ereader'], whatsapp: [t('WhatsApp in Tools'), 'message', 'wa'], backup: [t('Backup-map'), 'backup', 'bkset'],
    cache: [t('Tijdelijke bestanden'), 'clock', ''], overig: [t('Overige gegevens'), 'grid', ''] };
}
function bsrNaar(k, scherm){ if (k === 'backup') bkSetNaar('op', true); else jumpTo(scherm); }
function bsrTools(){
  const box = $('#bsr-tools'), namen = bsrDelen(); box.textContent = '';
  (bsr.d.tools || []).filter(x => namen[x.k]).forEach(x => {
    const [naam, icoon, scherm] = namen[x.k];
    const kan = scherm && !!document.getElementById('s-' + scherm) && (typeof soloOk !== 'function' || soloOk(scherm)) && !(typeof playWeg === 'function' && playWeg(scherm));
    const b = bsStRij(icoon, naam, x.meer && !x.s ? t('niet geteld') : x.meer ? t('meer dan {grootte}', { grootte: fmtSize(x.s) }) : fmtSize(x.s), kan ? () => bsrNaar(x.k, scherm) : null, false);
    if (!kan) { b.disabled = true; b.querySelector('.stchev').hidden = true; }
    box.appendChild(b);
  });
}
/** Wat nog in de prullenbak ligt, neemt evenveel ruimte in. */
function bsrPrul(){
  const d = bsr.d; $('#bsr-prul').hidden = !d.prul;
  if (d.prul) $('#bsr-prul-t').textContent = t('Prullenbak: {grootte}, nog niet vrij', { grootte: fmtSize(d.prulS || 0) });
}
function bsrLeeg(){ const r = rdJson(Android.bestandenPrullenbak(), null); bs.prul = r && r.ok ? r : { items: [] }; bspLeeg(); }

/* ---------- kiezen ---------- */
/** Wat er nu gekozen is: aantal bestanden dat weggaat en hoeveel ruimte dat is. */
function bsrTel(){
  let n = 0, s = 0; const r = bsrRonde(), tab = bsrTab();
  if (r) {
    if (tab === 'dubbel') r.dubbel.forEach(g => { if (bsr.keuze.has(g.g)) { n += g.n - 1; s += g.s * (g.n - 1); } });
    else (tab === 'groot' ? r.groot : tab === 'oud' ? bsr.oudL : []).forEach(x => { if (bsr.keuze.has(x.i)) { n++; s += x.s; } });
  }
  return { n, s };
}
function bsrHerteken(){ const tab = bsrTab(); if (bsrRonde()) { if (tab === 'dubbel') bsrDubbel(); else if (tab === 'oud') { if (bsr.oud !== null) bsrOudLijst(); } else if (tab === 'groot') bsrGroot(); } bsrOnder(); }
function bsrKies(id){ if (bsr.keuze.has(id)) bsr.keuze.delete(id); else bsr.keuze.add(id); Android.vibrate(10); bsrHerteken(); }
function bsrAlles(){ (bsrTab() === 'dubbel' ? bsrRonde().dubbel.map(g => g.g) : bsr.oudL.map(x => x.i)).forEach(i => bsr.keuze.add(i)); bsrHerteken(); }
function bsrKeuzeWeg(){ bsr.keuze.clear(); bsrHerteken(); }
function bsrOnder(){
  const { n, s } = bsrTel(), aan = !bsr.bezig && n > 0;
  $('#bsr-onder').hidden = !aan;
  if (aan) $('#bsr-gekozen').textContent = tn(n, 'Eén bestand weg: {grootte}', '{n} bestanden weg: {grootte}', { n: fmtNum(n), grootte: fmtSize(s) });
}
// Een ander tabblad: opnieuw kiezen (op Dubbel kies je groepen, elders bestanden)
document.addEventListener('uitab', e => { if (e.target && e.target.id === 'bsr-tabs') { bsr.keuze.clear(); if (bsrRonde()) bsrRender(); } });

function bsrMenu(it){
  openSheet(it.n, bsSamen(bsInfoTekst(it), bsWaar(it)), [[t('Openen'), () => bsOpenPad(it.plek, bsZoekPad(it), it.n), 'document'], [t('Naar de map'), () => bsrNaarMap(it), 'folder'],
    [bsr.keuze.has(it.i) ? t('Niet meer kiezen') : t('Kiezen'), () => bsrKies(it.i), 'check']]);
  bsrMenuVast();
}
function bsrMenuVast(){ ['#sheet-title', '#sheet-sub'].forEach(s => { const e = $(s); if (e) e.setAttribute('translate', 'no'); }); }
function bsrNaarMap(it){ bsNaarMap(it); show('bestanden'); }
/** Een groep dubbele bestanden: welk bestand blijft, of een ervan openen. */
function bsrGroepMenu(g){
  const h = bsrHoud(g);
  openSheet(h.n, t('Welk bestand moet blijven?'), g.stukken.map(x => [bsZoekPadVol(x), () => { bsr.houd[g.g] = x.i; bsrDubbel(); bsrOnder(); }, x === h ? 'check' : 'document'])
    .concat([[t('Openen'), () => bsOpenPad(h.plek, bsZoekPad(h), h.n), 'eye'], [t('Naar de map'), () => bsrNaarMap(h), 'folder']]));
  const e = $('#sheet-title'); if (e) e.setAttribute('translate', 'no');
}
function bsZoekPadVol(it){ const w = bsWaar(it); return w ? w + '/' + it.n : it.n; }

/* ---------- weghalen ---------- */
function bsrWeg(){
  const { n, s } = bsrTel(); if (!n) return;
  const prul = !(bs.d && bs.d.inst && bs.d.inst.prullenbak === false), w = { n: fmtNum(n), grootte: fmtSize(s) };
  let tekst = prul ? tn(n, 'Eén bestand ({grootte}) gaat naar de prullenbak. De ruimte komt vrij als je de prullenbak leegmaakt, of vanzelf na de bewaartijd.',
    '{n} bestanden ({grootte}) gaan naar de prullenbak. De ruimte komt vrij als je de prullenbak leegmaakt, of vanzelf na de bewaartijd.', w)
    : tn(n, 'Eén bestand ({grootte}) is daarna voorgoed weg. De prullenbak staat uit.', '{n} bestanden ({grootte}) zijn daarna voorgoed weg. De prullenbak staat uit.', w);
  const dubbel = bsrTab() === 'dubbel', o = { nr: bsr.d.nr, prul };
  if (dubbel) { o.dubbel = bsrRonde().dubbel.filter(g => bsr.keuze.has(g.g)).map(g => ({ g: g.g, houd: bsrHoud(g).i })); tekst = t('{tekst} Van elke groep blijft één bestand staan.', { tekst }); }
  else o.stukken = [...bsr.keuze];
  askConfirm(prul ? t('Naar de prullenbak?') : t('Voorgoed verwijderen?'), tekst, prul ? t('Verwijderen') : t('Voorgoed verwijderen'), () => {
    const r = Android.bestandenRuimteWeg(JSON.stringify(o));
    if (r) { const x = rdJson(r, {}) || {}; toast(x.fout || t('Dat lukte niet')); Android.bestandenRuimteStand(); return; }
    bsr.keuze.clear(); bsrHerteken();
    uiBezig(t('Bezig met verwijderen…'), 'onBestandenRuimteWeg');
  });
}
window.onBestandenRuimteWeg = function(r){
  r = r || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet')); if (bsrKan()) Android.bestandenRuimteStand(); return; }
  const w = { n: fmtNum(r.n), grootte: fmtSize(r.s || 0) };
  const goed = r.prullenbak ? tn(r.n, 'Eén bestand naar de prullenbak ({grootte})', '{n} bestanden naar de prullenbak ({grootte})', w) : tn(r.n, 'Eén bestand verwijderd ({grootte})', '{n} bestanden verwijderd ({grootte})', w);
  toast(bsSamen(goed, r.mis > 0 && t('{n} niet gelukt', { n: fmtNum(r.mis) }), r.anders > 0 && t('{n} overgeslagen: intussen veranderd of al weg', { n: fmtNum(r.anders) }), r.fout));
  if (r.stand && r.stand.ok) bsrZet(r.stand);
  if (bsr.oud !== null && !bsrOudHaal()) bsr.oud = null;
  bsLaad();
  if (current === 'bestandenruimte') bsrRender();
};
