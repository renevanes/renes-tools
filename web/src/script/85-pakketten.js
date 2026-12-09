/* ---------- Pakketten: zendingen van DHL, PostNL, DPD en GLS volgen ---------- */
// Java vraagt de stand op bij de vervoerder (PakketStand) en bewaart alles (Pakketten). Alles wat van een vervoerder of
// uit een mail komt (de stand in hun woorden, plaatsen, onderwerpen) is gegevens: textContent/esc en translate="no".
// Een adres gaat alleen via Android.openUrl, en alleen het adres dat Java zelf maakte (web).
const PA_SCHERMEN = ['pakketten', 'pakket', 'pakketset'];
const PA_V = { dhl: 'DHL', postnl: 'PostNL', dpd: 'DPD', gls: 'GLS' }; // merknamen: niet vertalen
let pa = { d: null, filter: 'open', id: '', gev: [], keuze: -1, bron: 'hand', bezig: false, mail: false };
function paOud(){ return typeof Android.pakketten !== 'function'; }
function paLaad(){ pa.d = paOud() ? {} : (rdJson(Android.pakketten(), {}) || {}); return pa.d; }
function paZendingen(){ return (pa.d && pa.d.zendingen) || []; }
function paInst(){ return (pa.d && pa.d.instellingen) || {}; }
/* De postcode uit de instellingen: zelf ingevuld, anders die uit Stamgegevens (zoals Pakketten.eigenPostcode) */
function paPc(){ const i = paInst(); return i.postcode || (i.stamgegevens !== false && i.stamPostcode) || ''; }
function paZending(id){ return paZendingen().find(z => z.id === id); }
function paEnter(name){
  paLaad();
  if (name === 'pakketten') { paRender(); paDeel(); }
  else if (name === 'pakket') pakRender();
  else if (name === 'pakketset') pasRender();
}
function paFaseTekst(f){
  switch (f) {
    case 'voorgemeld': return t('Aangemeld bij de vervoerder');
    case 'onderweg': return tc('pakket', 'Onderweg');
    case 'bezorger': return t('De bezorger is onderweg naar je toe');
    case 'afhaalpunt': return t('Ligt klaar bij een afhaalpunt');
    case 'bezorgd': return t('Bezorgd');
    case 'probleem': return t('Er is een probleem met de bezorging');
    case 'retour': return t('Gaat terug naar de afzender');
    default: return t('Stand onbekend');
  }
}
/* Klaar = bezorgd, of door Rene zelf weggezet (archief) */
function paKlaar(z){ const s = z.stand || {}; return !!z.archief || s.fase === 'bezorgd' || (s.fase === 'retour' && z.volgt === false); }
function paDag(ms){
  const k = rgDayKey(ms), v = rgToday();
  return k === v ? t('vandaag') : k === rgDayAdd(v, 1) ? t('morgen') : fmtDate(ms, 'wdm');
}
function paEta(eta){
  if (!eta || !eta.van) return '';
  const dag = paDag(eta.van);
  return eta.tot ? t('Verwacht {dag} tussen {van} en {tot}', { dag, van: fmtTime(eta.van), tot: fmtTime(eta.tot) })
    : t('Verwacht {dag} rond {tijd}', { dag, tijd: fmtTime(eta.van) });
}
function paNaam(z){ return z.naam || t('Pakket van {vervoerder}', { vervoerder: PA_V[z.vervoerder] || z.vervoerder }); }
/* Eén regel over de stand: fase, verwacht moment of waarom Tools niet (meer) kijkt */
function paRegel(z){
  const s = z.stand;
  if (z.postcodeNodig) return t('Vul de postcode in om dit pakket te volgen.');
  if (!s) return z.fout ? z.fout : t('Nog niet nagekeken');
  if (s.fase === 'bezorgd' && s.bezorgd) return t('Bezorgd op {wanneer}', { wanneer: fmtDT(s.bezorgd, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) });
  const eta = paEta(s.eta);
  return paFaseTekst(s.fase) + (eta ? ' · ' + eta : '');
}
function paRender(){
  const d = pa.d || {}, oud = paOud();
  $('#pa-oud').hidden = !oud;
  ['#pa-nu', '#pa-set', '#pa-toevoeg', '#pa-filter'].forEach(s => { $(s).hidden = oud; });
  if (oud) { $('#pa-lijst').innerHTML = ''; $('#pa-stand').textContent = ''; return; }
  document.querySelectorAll('#pa-filter button').forEach(b => { const on = b.dataset.f === pa.filter; b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false'); });
  const alle = paZendingen(), open = alle.filter(z => !paKlaar(z));
  const stand = $('#pa-stand');
  if (pa.bezig) uiWachtTekst(stand, t('Bezig met nakijken…'));
  else if (pa.mail) uiWachtTekst(stand, t('Bezig met zoeken in Gmail…'));
  else {
    const laatst = Math.max(0, ...open.map(z => z.gecontroleerd || 0));
    stand.textContent = d.onleesbaar ? t('De gegevens van Pakketten zijn niet leesbaar. Er is niets overschreven.')
      : !alle.length ? '' : (tn(open.length, 'Eén pakket onderweg', '{n} pakketten onderweg')
        + (laatst ? ' · ' + t('laatst nagekeken {wanneer}', { wanneer: fmtDT(laatst, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) }) : ''));
  }
  $('#pa-toevoeg').hidden = !$('#pa-nieuw').hidden;
  const lijst = alle.filter(z => pa.filter === 'klaar' ? paKlaar(z) : !paKlaar(z));
  lijst.sort((a, b) => pa.filter === 'klaar' ? ((b.stand && b.stand.bezorgd) || b.toegevoegd || 0) - ((a.stand && a.stand.bezorgd) || a.toegevoegd || 0)
    : ((a.stand && a.stand.eta && a.stand.eta.van) || 9e15) - ((b.stand && b.stand.eta && b.stand.eta.van) || 9e15) || (b.toegevoegd || 0) - (a.toegevoegd || 0));
  const box = $('#pa-lijst');
  if (!lijst.length) {
    box.innerHTML = pa.filter === 'open' ? uiEmpty('package', alle.length ? t('Er is niets onderweg.') : t('Plak een volgcode of deel de mail van de vervoerder met Tools.'))
      : uiEmpty('package', t('Nog niets bezorgd.'));
    return;
  }
  // Lange lijst (bewaren kan voor altijd): eerst PA_STAP, Meer tonen telkens evenveel erbij; opnieuw bij een ander filter
  if (pa.maxF !== pa.filter) { pa.maxF = pa.filter; pa.max = PA_STAP; }
  const nog = lijst.length - pa.max;
  box.innerHTML = lijst.slice(0, pa.max).map(z => {
    const fase = (z.stand && z.stand.fase) || '', fout = z.fout && z.stand ? ' · ' + t('nakijken lukte niet') : '';
    return '<button type="button" class="pa-item' + (fase ? ' pa-' + esc(fase) : '') + '" data-id="' + esc(z.id) + '">'
      + '<span class="pa-ic ui-icon" data-icon="package" aria-hidden="true"></span><span class="pa-tx">'
      + '<b translate="no">' + esc(paNaam(z)) + '</b>'
      + '<small>' + esc(paRegel(z) + fout) + '</small>'
      + '<small class="pa-code" translate="no">' + esc((PA_V[z.vervoerder] || z.vervoerder) + ' · ' + z.code) + '</small></span></button>';
  }).join('') + (nog > 0 ? '<button class="big ghost" id="pa-meer" onclick="paMeer()">' + esc(t('Meer tonen ({n} nog)', { n: nog })) + '</button>' : '');
  box.querySelectorAll('.pa-item').forEach(b => b.addEventListener('click', () => paOpen(b.dataset.id)));
}
const PA_STAP = 100;
function paMeer(){ const n = pa.max; pa.max += PA_STAP; paRender(); const r = document.querySelectorAll('#pa-lijst .pa-item')[n]; if (r) r.focus({ preventScroll: true }); }
function paFilter(f){ pa.filter = f; paRender(); }
function paOpen(id){ if (!paZending(id)) { toast(t('Dit pakket staat er niet meer.')); return; } pa.id = id; show('pakket'); }

/* ----- toevoegen ----- */
function paNieuw(tekst, bron, gevonden){
  if (paOud()) return;
  $('#pa-nieuw').hidden = false; $('#pa-toevoeg').hidden = true;
  $('#pa-plak').value = tekst || ''; $('#pa-naam').value = ''; $('#pa-pc').value = ''; $('#pa-vervoerder').value = '';
  pa.bron = bron || 'hand'; pa.gev = []; pa.keuze = -1;
  if (Array.isArray(gevonden)) { pa.gev = gevonden.slice(0, 20); pa.keuze = pa.gev.length ? 0 : -1; paToon(); } // gedeeld: Java zocht al in de hele tekst
  else paHerken();
  if (current === 'pakketten') paRender();
  if (!tekst) setTimeout(() => { try { $('#pa-plak').focus(); } catch (e) { } }, 50);
}
function paNieuwDicht(){ $('#pa-nieuw').hidden = true; $('#pa-plak').value = ''; pa.gev = []; paRender(); }
function paHerken(){
  const tekst = $('#pa-plak').value || '';
  pa.gev = tekst.trim() ? (rdJson(Android.pakketHerken(tekst), []) || []) : [];
  if (pa.keuze >= pa.gev.length) pa.keuze = -1;
  if (pa.keuze < 0 && pa.gev.length) pa.keuze = 0;
  paToon();
}
function paToon(){
  const tekst = $('#pa-plak').value || '';
  const box = $('#pa-gevonden');
  box.innerHTML = '';
  if (tekst.trim() && !pa.gev.length) {
    const p = document.createElement('p'); p.className = 'hint'; p.textContent = t('Hier staat geen volgcode in die Tools herkent.'); box.appendChild(p);
  } else if (pa.gev.length > 1) {
    const p = document.createElement('p'); p.className = 'hint'; p.textContent = t('Er staan meer codes in. Kies welke je wilt volgen.'); box.appendChild(p);
    pa.gev.forEach((g, i) => {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'pa-keus' + (i === pa.keuze ? ' on' : ''); b.setAttribute('role', 'radio'); b.setAttribute('aria-checked', i === pa.keuze ? 'true' : 'false');
      b.setAttribute('translate', 'no'); b.textContent = (PA_V[g.vervoerder] || t('Onbekende vervoerder')) + ' · ' + g.code;
      b.addEventListener('click', () => { pa.keuze = i; paToon(); });
      box.appendChild(b);
    });
  }
  paKies();
}
function paKies(){
  const g = pa.gev[pa.keuze];
  if (g) {
    if (g.vervoerder) $('#pa-vervoerder').value = g.vervoerder;
    if (g.postcode) $('#pa-pc').value = g.postcode;
  }
  paNieuwPc();
}
function paNieuwPc(){
  const v = $('#pa-vervoerder').value, nodig = v === 'postnl' || v === 'gls';
  $('#pa-pc-r').hidden = !nodig;
  $('#pa-pc-hint').textContent = paPc() ? t('Leeg: de postcode uit de instellingen.') : t('Zonder postcode geeft deze vervoerder niets.');
}
function paVolg(){
  const g = pa.gev[pa.keuze], tekst = ($('#pa-plak').value || '').trim();
  const code = g ? g.code : '';
  if (!code) { toast(tekst ? t('Hier staat geen volgcode in die Tools herkent.') : t('Plak eerst een volgcode of link.')); return; }
  const v = $('#pa-vervoerder').value;
  if (!v) { toast(t('Kies de vervoerder.')); return; }
  const r = rdJson(Android.pakketToevoegen(JSON.stringify({ vervoerder: v, code, postcode: $('#pa-pc').value || '', land: (g && g.land) || 'NL', naam: $('#pa-naam').value || '', bron: pa.bron })), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); return; }
  $('#pa-nieuw').hidden = true; $('#pa-plak').value = ''; pa.gev = [];
  pa.filter = 'open'; pa.bezig = true;
  toast(r.al ? t('Dit pakket stond er al.') : t('Toegevoegd. Tools kijkt nu bij de vervoerder.'));
  paLaad(); paRender();
}
/* Gedeeld vanuit een andere app (Delen → Pakket volgen) */
function paDeel(){
  if (paOud() || typeof Android.pakketDeelWacht !== 'function') return;
  const r = rdJson(Android.pakketDeelWacht() || 'null', null);
  if (!r || !r.tekst) return;
  paNieuw(r.tekst, 'gedeeld', r.gevonden);
}

/* ----- nakijken ----- */
function paNu(){
  if (paOud()) return;
  if (!paZendingen().some(z => !paKlaar(z))) { toast(t('Er is niets onderweg.')); return; }
  pa.bezig = true; Android.pakketBijwerken(''); paRender();
}
window.onPakketten = function(r){
  pa.bezig = false;
  paLaad();
  if (current === 'pakketten') paRender(); else if (current === 'pakket') pakRender();
  if (!r || typeof r !== 'object') return;
  if (r.ok === false) toast(r.fout || t('Nakijken lukte niet.'));
  else if (r.bezig) toast(t('Tools is al bezig met nakijken.'));
  else if (r.fouten && r.bekeken && r.fouten >= r.bekeken) toast(t('Nakijken lukte niet.'));
};
function paMail(){
  if (paOud()) return;
  if (!(pa.d && pa.d.gmail)) { toast(t('Koppel eerst Google (Facturen → Instellingen → Koppelingen) en geef toegang tot Gmail')); return; }
  pa.mail = true; Android.pakketMail();
  if (current === 'pakketten') paRender(); else if (current === 'pakketset') pasRender();
}
window.onPakketMail = function(r){
  pa.mail = false;
  paLaad();
  if (current === 'pakketten') paRender(); else if (current === 'pakketset') pasRender();
  if (!r || typeof r !== 'object') return;
  if (r.ok === false) toast(r.fout || t('Zoeken in Gmail lukte niet.'));
  else toast(r.nieuw ? tn(r.nieuw, 'Eén nieuw pakket gevonden', '{n} nieuwe pakketten gevonden') : t('Geen nieuwe pakketten in je mail.'));
};

/* ----- één pakket ----- */
function pakRender(){
  const z = paZending(pa.id);
  if (!z) { $('#pak-h1').textContent = t('Pakket'); $('#pak-fase').textContent = t('Dit pakket staat er niet meer.'); $('#pak-lijn').innerHTML = ''; return; }
  const s = z.stand || null;
  $('#pak-h1').textContent = paNaam(z);
  $('#pak-fase').textContent = z.postcodeNodig ? t('Vul de postcode in om dit pakket te volgen.') : s ? paFaseTekst(s.fase) : t('Nog niet nagekeken');
  const eta = $('#pak-eta'), et = s && s.fase !== 'bezorgd' ? paEta(s.eta) : s && s.bezorgd ? t('Bezorgd op {wanneer}', { wanneer: fmtDT(s.bezorgd, { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' }) }) : '';
  eta.hidden = !et; eta.textContent = et;
  const meta = $('#pak-meta');
  meta.textContent = '';
  const code = document.createElement('span'); code.setAttribute('translate', 'no'); code.textContent = (PA_V[z.vervoerder] || z.vervoerder) + ' · ' + z.code; meta.appendChild(code);
  meta.appendChild(document.createTextNode(' · ' + (z.gecontroleerd ? t('nagekeken {wanneer}', { wanneer: fmtDT(z.gecontroleerd, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) }) : t('nog niet nagekeken'))
    + (!z.volgt && !paKlaar(z) && !z.postcodeNodig ? ' · ' + t('Tools kijkt niet meer vanzelf') : '')));
  const fout = $('#pak-fout'); fout.hidden = !z.fout; fout.textContent = z.fout ? t('Nakijken lukte niet: {reden}', { reden: z.fout }) : '';
  $('#pak-web').hidden = !/^https:\/\//.test(z.web || '');
  const nu = $('#pak-nu');
  nu.textContent = pa.bezig ? t('Bezig met nakijken…') : t('Nu nakijken');
  nu.disabled = pa.bezig;
  // het verloop: nieuwste eerst; de woorden van de vervoerder zijn gegevens
  const ol = $('#pak-lijn'), lijst = (s && s.gebeurtenissen) || [];
  ol.innerHTML = '';
  if (!lijst.length) {
    const li = document.createElement('li'); li.className = 'pa-leeg'; li.textContent = s ? t('De vervoerder meldt nog niets.') : t('Nog niet nagekeken'); ol.appendChild(li);
  }
  lijst.forEach(g => {
    const li = document.createElement('li');
    const b = document.createElement('b'); b.textContent = g.vast ? t(g.tekst) : g.tekst; if (!g.vast) b.setAttribute('translate', 'no'); li.appendChild(b);
    const sm = document.createElement('small');
    if (g.t) sm.appendChild(document.createTextNode(fmtDT(g.t, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })));
    if (g.plek) { const p = document.createElement('span'); p.setAttribute('translate', 'no'); p.textContent = (g.t ? ' · ' : '') + g.plek; sm.appendChild(p); }
    li.appendChild(sm); ol.appendChild(li);
  });
  if (document.activeElement !== $('#pak-naam')) $('#pak-naam').value = z.naam || '';
  $('#pak-naam').placeholder = paNaam(z);
  $('#pak-vervoerder').value = z.vervoerder;
  if (document.activeElement !== $('#pak-pc')) $('#pak-pc').value = z.postcode || '';
  $('#pak-pc').placeholder = (paInst().postcode || '1234 AB');
  $('#pak-pc-hint').textContent = (z.vervoerder === 'postnl' || z.vervoerder === 'gls') ? (paPc() ? t('Leeg: de postcode uit de instellingen.') : t('Zonder postcode geeft deze vervoerder niets.'))
    : t('Niet nodig bij deze vervoerder.');
  const bron = $('#pak-bron'), m = z.mail;
  bron.hidden = !(m && (m.onderwerp || m.van));
  bron.textContent = bron.hidden ? '' : t('Uit je mail: {wat}', { wat: [m.onderwerp, m.van].filter(Boolean).join(' · ') });
}
function pakWeb(){ const z = paZending(pa.id); if (z && /^https:\/\//.test(z.web || '')) Android.openUrl(z.web); }
function pakNu(){ if (!paZending(pa.id) || pa.bezig) return; pa.bezig = true; Android.pakketBijwerken(pa.id); pakRender(); }
function pakBewaar(veld){
  const z = paZending(pa.id); if (!z) return;
  const w = { id: z.id };
  w[veld] = veld === 'naam' ? $('#pak-naam').value : veld === 'postcode' ? $('#pak-pc').value : $('#pak-vervoerder').value;
  const r = rdJson(Android.pakketWijzig(JSON.stringify(w)), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); paLaad(); pakRender(); return; }
  if (r.nakijken) pa.bezig = true; // alleen als Java opnieuw nakijkt (dan komt onPakketten)
  paLaad(); pakRender();
}
function pakMenu(){
  const z = paZending(pa.id); if (!z) return;
  const acts = [[t('Volgcode kopiëren'), () => { if (Android.pakketKopieer(z.id)) toast(t('Gekopieerd')); }, 'copy']];
  if (z.archief) acts.push([t('Terug naar Onderweg'), () => pakArchief(false), 'repeat']);
  else if (!paKlaar(z)) acts.push([t('Naar Bezorgd'), () => pakArchief(true), 'check']);
  acts.push([t('Verwijderen'), () => pakWeg(), 'trash']);
  openSheet(paNaam(z), '', acts);
}
function pakArchief(aan){
  const r = rdJson(Android.pakketWijzig(JSON.stringify({ id: pa.id, archief: !!aan })), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); return; }
  paLaad(); pakRender(); toast(aan ? t('Staat nu bij Bezorgd. Tools kijkt niet meer.') : t('Staat weer bij Onderweg.'));
}
function pakWeg(){
  askConfirm(t('Pakket verwijderen?'), t('Tools volgt dit pakket dan niet meer. Uit Gmail komt het niet terug.'), t('Verwijderen'), () => {
    const r = rdJson(Android.pakketWeg(pa.id), {}) || {};
    if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); return; }
    paLaad(); goBack();
  });
}

/* ----- instellingen ----- */
function pasZet(id, on){ const b = $(id); b.classList.toggle('on', !!on); b.setAttribute('aria-checked', on ? 'true' : 'false'); }
function pasRender(){
  const i = paInst(), d = pa.d || {};
  if (document.activeElement !== $('#pas-pc')) $('#pas-pc').value = i.postcode || '';
  // uit Stamgegevens: de postcode zelf niet tonen zolang Stamgegevens op slot staat (Extra ontgrendelen)
  const stam = i.stamgegevens !== false, dicht = typeof tsVerborgen === 'function' && tsVerborgen('masterdata');
  pasZet('#pas-stam', stam);
  $('#pas-stamstand').textContent = !stam ? '' : !i.stamPostcode ? t('Nog niet overgenomen. Open Stamgegevens één keer; je app-profiel moet naar jezelf wijzen en een adres hebben.')
    : i.postcode ? t('Stamgegevens heeft ook een postcode; die hierboven gaat voor.')
    : dicht ? t('Overgenomen uit Stamgegevens.') : t('Overgenomen uit Stamgegevens: {pc}', { pc: i.stamPostcode });
  $('#pas-stamopen').hidden = !stam || !!i.stamPostcode;
  $('#pas-pc').placeholder = stam && i.stamPostcode && !dicht ? i.stamPostcode : '1234 AB';
  // de bron in Signalen is de waarheid (daar kun je hem ook uitzetten); zonder bron de instelling
  const meld = d.signalenBron ? !!d.signalen : i.meldingen !== false;
  pasZet('#pas-meld', meld);
  $('#pas-meldstand').textContent = !meld ? t('Je ziet de stand dan alleen hier.')
    : d.signalenBron ? t('De meldingen komen van Signalen; daar staat ook alles terug te lezen.') : t('Zodra je een pakket volgt, zet Tools dit aan in Signalen.');
  pasZet('#pas-mail', !!i.mail);
  const m = d.mail || {}, ms = $('#pas-mailstand');
  if (pa.mail) uiWachtTekst(ms, t('Bezig met zoeken in Gmail…'));
  else ms.textContent = !d.gmail ? t('Tools heeft nog geen toegang tot Gmail. Koppel Google bij Facturen → Instellingen → Koppelingen en vink Gmail lezen aan.')
    : m.fout ? t('Zoeken lukte niet: {reden}', { reden: m.fout })
    : m.laatst ? t('Laatst gezocht {wanneer}', { wanneer: fmtDT(m.laatst, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) })
    : t('Tools leest alleen; het verandert niets in je mail. Van een mail bewaart het alleen het onderwerp, de afzender en de datum.');
  $('#pas-mailnu').hidden = !d.gmail; $('#pas-mailnu').disabled = pa.mail;
  $('#pas-kopp').hidden = !!d.gmail;
  $('#pas-bewaar').value = String(i.bewaarDagen == null ? 14 : i.bewaarDagen);
}
function pasBewaar(veld){
  const w = {};
  if (veld === 'postcode') w.postcode = $('#pas-pc').value;
  else if (veld === 'meldingen') w.meldingen = $('#pas-meld').classList.contains('on');
  else if (veld === 'stamgegevens') w.stamgegevens = $('#pas-stam').classList.contains('on');
  else if (veld === 'mail') {
    w.mail = $('#pas-mail').classList.contains('on');
    if (w.mail && !(pa.d && pa.d.gmail)) toast(t('Koppel eerst Google (Facturen → Instellingen → Koppelingen) en geef toegang tot Gmail'));
  } else if (veld === 'bewaarDagen') w.bewaarDagen = +$('#pas-bewaar').value;
  const r = rdJson(Android.pakketInstellen(JSON.stringify(w)), {}) || {};
  if (!r.ok) toast(r.fout || t('Dat lukte niet.'));
  paLaad(); pasRender();
}
/* Stamgegevens openen: daarbij neemt Java je postcode over (MasterStore.refreshContext). Eerst bewaren, zodat Pakketten
   in gebruik is (zonder bestand neemt Tools niets over). Een losse app kan er niet heen. */
function pasStam(){
  const r = rdJson(Android.pakketInstellen(JSON.stringify({ stamgegevens: true })), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); return; }
  pasStamOpen();
}
function pasStamOpen(){
  if (typeof soloOk === 'function' && !soloOk('masterdata')) { toast(t('Open Stamgegevens één keer; daarna staat je postcode hier.')); return; }
  show('masterdata');
}
/* Gmail koppelen gebeurt bij Facturen (dezelfde Google-koppeling); een losse app kan daar niet heen */
function pasKoppel(){
  if (typeof soloOk === 'function' && !soloOk('facgoogle')) { toast(t('Open Facturen → Instellingen → Koppelingen → Google om Gmail te koppelen.')); return; }
  show('facturen');
  if (typeof tsDaarna === 'function') tsDaarna('facturen', () => { faNaar('fackopp'); faNaar('facgoogle'); }); else { faNaar('fackopp'); faNaar('facgoogle'); }
}
