/* ---------- Foto bewerken (tool) en de koppelingen met Stamgegevens en ID-kopie ----------
 * De tool: een foto kiezen (bronKies: ook uit de kluis of Gemaakt), bewerken in de gedeelde bewerker (02-fotobewerken.js)
 * en bewaren. Java past de bewerking toe op de foto zelf (FotoBridge.fotoBewaar) en zet hem als JPG onder Gemaakt; daarna
 * gaat hij vanzelf de documentenkluis in (kcNaMaken), zoals elk resultaat van de PDF-tools.
 * Verbetering voorstellen (store fotoVoorstel, standaard aan): bij een nieuwe foto zoekt de app zelf het document, zet het
 * rechtop en verbetert de belichting. Ook bij een nieuwe kaartfoto in Stamgegevens (een voorstel op het documentkaartje,
 * met Toepassen) en bij ID-kopie (meteen toegepast; Bijsnijden en rechtzetten om het aan te passen of terug te draaien). */
const fob = { sessie: '', naam: '', src: '', ops: null, uit: '', bezig: false, nr: 0 };
// De vaste set bij een foto (kern/web/script/beeldzoom.js): vergroten en Bewerken
fob.bz = beeldZoom($('#fob-kijk'), { balk: $('#fob-zoom'), id: 'fob-zoom', knoppen: [{ id: 'fob-bewerk', tekst: t('Bewerken'), icoon: 'crop', actie: () => fobBewerk() }] });
function fobVoorstelAan(){ return store.get('fotoVoorstel', true) !== false; }
function fobSoort(){ const v = store.get('fotoSoort', 'doc'); return ['doc', 'idkaart', 'paspoort', 'foto'].includes(v) ? v : 'doc'; }
function fobEnter(name, prev){
  if (prev === 'foto' && name !== 'foto') { if (fbAan() && fb.opts.bron === 'foto') fbSluit(null); fobWis(); }
  if (name === 'foto') fobRender();
}
function fobWis(){
  fob.nr++; fob.sessie = ''; fob.naam = ''; fob.src = ''; fob.ops = null; fob.bezig = false;
  if (typeof Android.fotoWis === 'function') Android.fotoWis();
}
function fobRender(){
  const kan = typeof Android.fotoKies === 'function';
  $('#fob-oud').hidden = kan;
  const leeg = $('#fob-leeg'); leeg.hidden = !kan || !!fob.sessie;
  if (!leeg.hidden && !leeg.childElementCount) leeg.innerHTML = uiEmpty('image', t('Kies een foto om bij te snijden, te draaien of te verbeteren.'), t('Foto kiezen'), 'fobKies()');
  $('#fob-kaart').hidden = !fob.sessie;
  $('#fob-soort').value = fobSoort();
  const v = $('#fob-voorstel'), aan = fobVoorstelAan(); v.classList.toggle('on', aan); v.setAttribute('aria-checked', aan ? 'true' : 'false');
  if (fob.sessie) {
    $('#fob-naam').textContent = fob.naam;
    $('#fob-stand').textContent = fob.ops && fbIets(fob.ops) ? t('Bewerkt. Bewaren maakt een nieuwe foto; het origineel blijft waar het stond.') : t('Nog niet bewerkt.');
    $('#fob-bewaar').disabled = fob.bezig || !fob.ops || !fbIets(fob.ops); $('#fob-bewerk').disabled = fob.bezig;
  }
}
function fobKies(){
  if (fob.bezig || typeof Android.fotoKies !== 'function') return;
  bronKies({ titel: t('Foto kiezen'), soort: 'beeld', kiezer: 'foto', bestand: () => { fob.bezig = true; Android.fotoKies(); } });
}
window.onFotoGekozen = function(r){
  fob.bezig = false;
  if (!r || r.cancelled) { fobRender(); return; }
  if (r.error) { fobRender(); toast(t(r.error)); return; }
  fob.sessie = r.sessie; fob.naam = r.naam || t('Foto'); fob.src = r.image; fob.ops = null; fob.uit = '';
  $('#fob-naamin').value = t('{naam} bewerkt', { naam: fob.naam }).slice(0, 60);
  $('#fob-klaar').hidden = true; fob.bz.leeg(); $('#fob-beeld').src = r.image;
  fobRender(); fobBewerk(true);
};
async function fobBewerk(nieuw){
  if (!fob.sessie || fob.bezig) return;
  const nr = ++fob.nr, soort = fobSoort() === 'foto' ? '' : fobSoort();
  const res = await fotoBewerk({ src: fob.src, bron: 'foto', scherm: 'foto', titel: t('Foto bewerken'), knop: t('Klaar'), soort, ops: fob.ops || undefined,
    voorstel: nieuw === true && fobVoorstelAan(), uitleg: nieuw === true && fobVoorstelAan() ? t('Tools zoekt zelf een verbetering. Pas aan wat niet klopt.') : '' });
  if (!res || nr !== fob.nr || !fob.sessie) { fobRender(); return; }
  fob.ops = res.ops; fobRender(); fobVoorbeeld();
}
/** Het voorbeeld van de bewerkte foto op de tool. */
async function fobVoorbeeld(){
  const nr = fob.nr, img = new Image();
  img.onload = async () => {
    const c = document.createElement('canvas'); c.width = img.naturalWidth; c.height = img.naturalHeight; c.getContext('2d').drawImage(img, 0, 0);
    try { const u = await fbRender(c, fob.ops, 900); if (nr === fob.nr) { fob.bz.leeg(); $('#fob-beeld').src = u.toDataURL('image/jpeg', 0.85); } } catch (e) { }
  };
  img.src = fob.src;
}
function fobBewaar(){
  if (!fob.sessie || fob.bezig || !fob.ops) return;
  fob.bezig = true; fobRender(); uiWachtTekst($('#fob-stand'), t('Bewaren…'));
  Android.fotoBewaar(fob.sessie, JSON.stringify(fob.ops), $('#fob-naamin').value.trim() || t('Foto bewerkt'));
}
window.onFotoBewaard = function(r){
  fob.bezig = false;
  if (!r || r.error) { fobRender(); $('#fob-stand').textContent = t(r && r.error ? r.error : 'Opslaan lukte niet.'); return; }
  fob.uit = r.name; $('#fob-klaar-naam').textContent = r.name; $('#fob-klaar').hidden = false;
  $('#fob-klaar-t').textContent = kcAan() ? t('Bewaard. De foto gaat versleuteld de documentenkluis in (map Foto’s).') : t('Bewaard onder PDF → Gemaakt.');
  kcNaMaken([{ name: r.name, title: r.name, category: t('Foto’s'), source: 'foto', klaar: doc => { if (doc && fob.uit === r.name) $('#fob-klaar-naam').textContent = doc.title; } }]);
  fobRender();
};
function fobOpen(){ if (fob.uit) kcOpen(fob.uit); }
function fobDeel(){ if (fob.uit) kcShare(fob.uit); }
function fobOpslaan(){ if (fob.uit) kcSave(fob.uit); }
function fobSoortZet(v){ store.set('fotoSoort', ['doc', 'idkaart', 'paspoort', 'foto'].includes(v) ? v : 'doc'); }
function fobVoorstelZet(){ store.set('fotoVoorstel', !fobVoorstelAan()); fobRender(); }

/* ---------- Stamgegevens: een kaartfoto bewerken, en een voorstel bij een nieuwe kaartfoto ---------- */
function cmfKan(){ return typeof Android.masterPhotoBewerk === 'function'; }
function cmfSoort(r){ return (typeof idCopySoort === 'function' && idCopySoort(r.soort || (r.fields || {}).documentsoort)) || 'idkaart'; }
const cmfVoor = cmcPhotos;
cmcPhotos = function(box, r, blok){
  cmfVoor(box, r, blok);
  if (!cmfKan() || !(r.images?.front || r.images?.back)) return;
  const grid = document.querySelector('#cmc-foto-front')?.parentNode, sec = grid?.parentNode; if (!sec) return;
  const plek = cmEl('div', undefined, 'cmf-voorstellen'); plek.id = 'cmf-voorstellen'; grid.after(plek);
  let acts = sec.querySelector('.cmi-actions'); if (!acts) { acts = cmEl('div', undefined, 'row cmi-actions'); sec.append(acts); }
  const b = cmEl('button', t('Foto bewerken'), 'mini'); b.type = 'button'; b.id = 'cmc-bewerk'; b.dataset.icon = 'crop'; b.onclick = () => cmfKies(); acts.prepend(b);
  cmfVersiesLaad(r, acts);
};
/* ---------- eerdere versies van een kaartfoto: bekijken naast de foto van nu, en terugzetten ---------- */
function cmfVersiesKan(){ return typeof Android.masterPhotoVersies === 'function'; }
function cmfControleTekst(){ return cmfVersiesKan() ? t('Controleer wat er verandert. Bewaren vervangt de foto; de foto van nu blijft bewaard bij Eerdere versies, zodat je terug kunt.') : t('Controleer wat er verandert. Bewaren vervangt de foto.'); }
function cmfVersiesLaad(r, acts){
  if (!cmfVersiesKan() || !cmOpen()) return;
  cmRequest('masterPhotoVersies', [r.id], out => {
    if (cmc.rec?.id !== r.id || !acts.isConnected) return;
    const lijst = ['front', 'back'].flatMap(side => (out[side] || []).map(v => ({ side, n: v.n, t: v.t })));
    cmc.versies = lijst; const oud = $('#cmc-versies'); if (oud) oud.remove();
    if (!lijst.length) return;
    const b = cmEl('button', tn(lijst.length, 'Eén eerdere versie', '{n} eerdere versies'), 'mini'); b.type = 'button'; b.id = 'cmc-versies'; b.dataset.icon = 'clock'; b.onclick = cmfVersies;
    document.querySelector('#cmc-bewerk')?.after(b);
  }, false, () => {});
}
function cmfVersies(){
  const r = cmc.rec, lijst = cmc.versies || []; if (!cmOpen() || cm.mutating || !r || !lijst.length) return;
  openSheet(t('Eerdere versies'), t('Na elke bewerking blijft de vorige foto bewaard (hooguit vijf per kant), versleuteld op je telefoon. Kies er een om hem naast de foto van nu te zien.'),
    lijst.map(v => [v.side === 'front' ? t('Voorkant van {moment}', { moment: fmtDT(v.t) }) : t('Achterkant van {moment}', { moment: fmtDT(v.t) }), () => cmfVersieToon(r, v), 'image']));
}
async function cmfVersieToon(r, v){
  if (!cmOpen() || cm.mutating || cmc.rec?.id !== r.id) return;
  const nu = await cmfFoto(v.side); if (!cmOpen() || cmc.rec?.id !== r.id) return;
  cmRequest('masterPhotoVersie', [r.id, v.side, v.n], async out => {
    if (cmc.rec?.id !== r.id || typeof out.image !== 'string' || !/^data:image\/jpeg;base64,[A-Za-z0-9+/=]+$/.test(out.image)) return;
    cmTouch();
    const ja = await fbVergelijk({ bron: 'stam', voor: nu || out.image, na: out.image, titel: t('Eerdere versie'), knop: t('Terugzetten'),
      voorTekst: t('Zo is hij nu'), naTekst: t('De versie van {moment}', { moment: fmtDT(v.t) }),
      uitleg: t('Terugzetten vervangt de foto van nu; die blijft zelf bewaard als eerdere versie.') });
    if (!ja || !cmOpen() || cm.mutating || cmc.rec?.id !== r.id) return;
    cmBusy(true);
    cmRequest('masterPhotoTerug', [r.id, cmc.rec.revision, v.side, v.n], () => { cmBusy(false); cmListLoad(() => cmKaartLoad(r.id, t('De eerdere versie is teruggezet.'))); });
  });
}
function cmfKies(){
  const r = cmc.rec; if (!cmOpen() || cm.mutating || !r) return;
  const zijden = ['front', 'back'].filter(s => r.images?.[s]);
  if (zijden.length === 1) { cmfBewerk(zijden[0]); return; }
  openSheet(t('Welke foto?'), '', [[t('Voorkant'), () => cmfBewerk('front'), 'image'], [t('Achterkant'), () => cmfBewerk('back'), 'image']]);
}
async function cmfFoto(side){
  for (let i = 0; i < 50 && cmOpen() && !cmc.fotos[side]; i++) { if (i === 0) cmcPhotoLoad(side); await new Promise(r => setTimeout(r, 100)); }
  return cmc.fotos[side] || '';
}
async function cmfBewerk(side, ops){
  const r = cmc.rec; if (!cmOpen() || cm.mutating || !r || !cmfKan()) return;
  const src = await cmfFoto(side); if (!src || cmc.rec !== r) return;
  cmTouch();
  const res = await fotoBewerk({ src, bron: 'stam', titel: side === 'front' ? t('Voorkant bewerken') : t('Achterkant bewerken'), knop: t('Bewaren'),
    soort: cmfSoort(r), zijde: side, ops, afdekken: false, actief: cmTouch, controle: true, controleUitleg: cmfControleTekst(),
    uitleg: ops ? t('Dit is het voorstel. Pas aan wat niet klopt en tik op Bewaren.') : '' });
  if (!res || !res.gewijzigd || !cmOpen() || cmc.rec?.id !== r.id) return;
  cmfToepassen(r, side, res.ops);
}
function cmfToepassen(r, side, ops){
  if (!cmOpen() || cm.mutating) return;
  cmBusy(true); cmfWeg(side);
  cmRequest('masterPhotoBewerk', [r.id, r.revision, side, JSON.stringify(fbSchoon(ops))], () => { cmBusy(false); cmListLoad(() => cmKaartLoad(r.id, t('Kaartfoto bewerkt.'))); });
}
/* Na een nieuwe kaartfoto: welke kant(en) een voorstel mogen krijgen (alleen dit document, kort daarna) */
const cmfNa0 = cmiPhotoAfterUnlock;
cmiPhotoAfterUnlock = function(photo){
  if (photo && !photo.error && photo.saved && photo.id && cmfKan() && fobVoorstelAan())
    cmc.fbNa = { id: photo.id, zijden: photo.side === 'front' || photo.side === 'back' ? [photo.side] : ['front', 'back'], tot: Date.now() + 5 * 60000 };
  return cmfNa0(photo);
};
const cmfPut0 = cmcPhotoPut;
cmcPhotoPut = function(side){
  cmfPut0(side);
  const r = cmc.rec, na = cmc.fbNa;
  if (!r || !na || na.id !== r.id || Date.now() > na.tot || !na.zijden.includes(side)) return;
  na.zijden = na.zijden.filter(s => s !== side); cmfVoorstel(r, side);
};
async function cmfVoorstel(r, side){
  const src = cmc.fotos[side]; if (!src) return;
  const c = await fbCanvas(src); if (!c) return;
  let v = null; try { v = await fbVoorstel(c, cmfSoort(r), side); } catch (e) { v = null; }
  if (!fbVormVoorstel(v) || !cmOpen() || cmc.rec?.id !== r.id || cmc.rec.revision !== r.revision) return;
  const klein = await fbRender(c, v.ops, 240), plek = $('#cmf-voorstellen');
  if (!plek || !cmOpen() || cmc.rec?.id !== r.id || cmc.rec.revision !== r.revision) return;
  cmfWeg(side);
  const kaart = cmEl('div', undefined, 'card fob-voorstel'); kaart.id = 'cmf-' + side;
  const img = cmEl('img'); img.src = klein.toDataURL('image/jpeg', 0.8); img.alt = t('Voorbeeld van het voorstel');
  const tekst = cmEl('div'), p = cmEl('p', side === 'front' ? t('Voorstel voor de voorkant: {wat}.', { wat: fbRedenTekst(v.redenen) }) : t('Voorstel voor de achterkant: {wat}.', { wat: fbRedenTekst(v.redenen) }), 'note');
  const rij = cmEl('div', undefined, 'row');
  const ja = cmEl('button', t('Toepassen'), 'mini'); ja.type = 'button'; ja.onclick = () => cmfToepassen(r, side, v.ops);
  const pas = cmEl('button', t('Aanpassen'), 'mini'); pas.type = 'button'; pas.onclick = () => { cmfWeg(side); cmfBewerk(side, fbSchoon(v.ops)); };
  const nee = cmEl('button', t('Laten zo'), 'mini'); nee.type = 'button'; nee.onclick = () => cmfWeg(side);
  rij.append(ja, pas, nee); tekst.append(p, rij); kaart.append(img, tekst); plek.append(kaart);
}
/** Vanzelf alleen bij bijsnijden of draaien (alleen de belichting is bij een kaartfoto of ID-kopie geen reden om te storen). */
function fbVormVoorstel(v){ return !!v && v.redenen.some(x => x === 'bijsnijden' || x === 'draaien'); }
function cmfWeg(side){ const k = $('#cmf-' + side); if (k) k.remove(); }
/* Ook op het bewerkscherm (blok Foto's): per kant een knop zodra de foto getoond is */
async function cmiPhotoBewerk(side){
  if (!cmfKan() || !cmiPhotoCanChange()) return;
  const r = cm.edit, src = $('#cmi-' + side + '-image').getAttribute('src'); if (!src || !r.images?.[side]) return;
  cmTouch();
  const res = await fotoBewerk({ src, bron: 'stam', titel: side === 'front' ? t('Voorzijde bewerken') : t('Achterzijde bewerken'), knop: t('Bewaren'),
    soort: cmfSoort(r), zijde: side, afdekken: false, actief: cmTouch, controle: true, controleUitleg: cmfControleTekst() });
  if (!res || !res.gewijzigd || !cmOpen() || cm.edit !== r || cm.mutating) return;
  cmBusy(true);
  cmRequest('masterPhotoBewerk', [r.id, r.revision, side, JSON.stringify(res.ops)], out => { cmBusy(false); r.revision = out.revision; cmiEditor(); if (!cmi.show) cmiPhotoShow(); cmNote(t('Kaartfoto bewerkt.')); });
}
function cmfKnoppen(){ for (const side of ['front', 'back']) { const b = document.getElementById(['cmi', side, 'bewerk'].join('-')), z = document.getElementById(['cmi', side, 'zoom'].join('-')); const weg = z ? z.hidden || !cmfKan() : true; if (b && b.hidden !== weg) b.hidden = weg; } } // alleen bij verschil: anders roept de waarnemer zichzelf eindeloos aan
if ($('#cmi-photos')) new MutationObserver(cmfKnoppen).observe($('#cmi-photos'), { subtree: true, attributes: true, attributeFilter: ['hidden'] });
const cmfClear0 = cmClearCentral;
cmClearCentral = function(){ if (fbAan() && fb.opts.bron === 'stam') fbSluit(null); cmc.fbNa = null; return cmfClear0.apply(this, arguments); };
/** Een plaatje (data-adres) als canvas. */
function fbCanvas(src){
  return new Promise(ok => { const img = new Image(); img.onload = () => { const c = document.createElement('canvas'); c.width = img.naturalWidth; c.height = img.naturalHeight; c.getContext('2d').drawImage(img, 0, 0); ok(c); }; img.onerror = () => ok(null); img.src = src; });
}

/* ---------- ID-kopie: bijsnijden en rechtzetten per pagina; bij een nieuwe pagina meteen een voorstel ---------- */
function idfKan(){ return typeof Android.idCopyPreviewBewerkt === 'function'; }
const idfPreview0 = window.onIdCopyPreview;
window.onIdCopyPreview = function(r){
  if (r && r.bron) { const w = idc.bronWacht; if (w && r.volg === w.volg) { idc.bronWacht = null; w.klaar(r.error || r.session !== idc.session || r.revision !== idc.revision ? '' : r.image); } return; }
  if (r && r.volg != null && r.volg !== idc.volg) return; // een ouder antwoord
  const p0 = idc.pages[idc.page];
  if (r && r.error && p0 && p0.ops && r.page === idc.page && r.session === idc.session && r.revision === idc.revision) {
    // De bewerking lukt niet (meer): zonder bewerking verder, zodat de pagina niet vastloopt
    p0.ops = null; p0.auto = true; p0.checked = false; idc.loading = false; idc.melding = t('De bewerking lukte niet; de pagina staat weer zoals hij was.'); idCopyLoad(); return;
  }
  idfPreview0(r);
  const p = idc.pages[idc.page];
  if (!r || r.error || !p || !idfKan() || !fobVoorstelAan() || p.ops || p.auto !== undefined || r.page !== idc.page) return;
  p.auto = false; p.autoBezig = true; // velden zoeken wacht tot duidelijk is of de pagina nog bijgesneden wordt
  idfVoorstel0(p, r.image).then(toegepast => toegepast, () => false).then(toegepast => { p.autoBezig = false; if (!toegepast && typeof idCopyHerkenStart === 'function') idCopyHerkenStart(); });
};
async function idfVoorstel0(p, src){
  const rev = idc.revision, page = idc.page, turn = p.turn, vlakken = JSON.stringify(p.rects), c = await fbCanvas(src); if (!c) return false;
  let v = null; try { v = await fbVoorstel(c, idfSoort(), '', true); } catch (e) { v = null; } // zeker een pas of paspoort
  if (!fbVormVoorstel(v) || current !== 'idcopy' || idc.revision !== rev || idc.page !== page || p.turn !== turn || p.ops || idc.busy || idc.loading || JSON.stringify(p.rects) !== vlakken) return false;
  p.autoBezig = false; p.ops = fbSchoon(v.ops); p.opsTurn = p.turn; p.auto = true; p.checked = false;
  idc.melding = t('Voorstel toegepast: {wat}. Niet goed? Tik op Bijsnijden en rechtzetten.', { wat: fbRedenTekst(v.redenen) });
  idCopyLoad(); return true;
}
function idfSoort(){ return (typeof idCopySoort === 'function' && idCopySoort(idc.bron && idc.bron.soort)) || 'doc'; }
/** De pagina zonder bewerking (om in de bewerker te openen). */
function idfBron(p){
  if (!p.ops) return Promise.resolve($('#id-image').getAttribute('src') || '');
  return new Promise(klaar => { const volg = ++idc.volg; idc.bronWacht = { volg, klaar }; Android.idCopyPreviewBewerkt(idc.revision, idc.page, p.turn, '', volg, true); setTimeout(() => { if (idc.bronWacht && idc.bronWacht.volg === volg) { idc.bronWacht = null; klaar(''); } }, 20000); });
}
async function idCopyBewerk(){
  const p = idc.pages[idc.page]; if (idc.busy || idc.loading || !idc.meta || !p || !idfKan()) return;
  const rev = idc.revision, page = idc.page;
  idc.busy = true; idCopyControls(); uiWachtTekst($('#id-status'), t('Pagina laden…'));
  const src = await idfBron(p); idc.busy = false; idCopyControls(); $('#id-status').textContent = '';
  if (!src || idc.revision !== rev || idc.page !== page) return;
  const res = await fotoBewerk({ src, bron: 'id', titel: t('Pagina bewerken'), knop: t('Gebruiken'), soort: idfSoort(), ops: p.ops || undefined, afdekken: false, pas: true,
    voorstel: !p.ops && fobVoorstelAan(), uitleg: t('Zwart maken doe je daarna met de afschermvlakken.') });
  if (!res || idc.revision !== rev || idc.page !== page || current !== 'idcopy') return;
  p.ops = res.gewijzigd ? res.ops : null; p.opsTurn = p.turn; p.auto = true; p.checked = false; if (res.gewijzigd) p.rechtop = 'zelf'; // zelf bewerkt: niet meer vanzelf draaien
  idc.melding = p.rects.length ? t('Pagina aangepast. Controleer of de afschermvlakken nog goed liggen.') : t('Pagina aangepast.');
  idCopyLoad();
}
const idfControls0 = idCopyControls;
idCopyControls = function(){
  idfControls0();
  const b = $('#id-bewerk'); if (!b) return;
  b.hidden = !idfKan(); b.disabled = idc.busy || idc.loading || !idc.meta;
};
const idfReset0 = idCopyReset;
idCopyReset = function(){ if (fbAan() && fb.opts.bron === 'id') fbSluit(null); idc.bronWacht = null; return idfReset0.apply(this, arguments); };
const idfLeave0 = idCopyLeave;
idCopyLeave = function(){ if (fbAan() && fb.opts.bron === 'id') fbSluit(null); idc.bronWacht = null; return idfLeave0.apply(this, arguments); };
