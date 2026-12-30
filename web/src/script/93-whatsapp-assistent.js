/* ---------- WhatsApp-assistent: berichten uit de meldingen, analyse door het taalmodel op de telefoon, antwoorden ---------- */
// Lezen, analyseren en bewaren gebeurt in Java (WaLive, WaLiveLezer, WaLiveAi). Alles wat uit een gesprek of uit het taalmodel
// komt (namen, berichten, samenvatting, vragen, afspraken, concept) is gegevens: esc() of textContent, en translate="no".
// Er gaat alleen iets weg met wlcStuur, na een tik van Rene op Versturen en met precies de tekst die in het vak staat.
const WL_SCHERMEN = ['walive', 'wachat', 'waliveset'], WL_KIJK = 4000;
let wl = { d: null, filter: 'wacht', id: '', chat: null, bezig: false, schrijft: '', voor: '', tekst: {}, klaar: {}, model: {}, vraag: {}, open: {}, gezien: {}, getoond: '', vult: false, stand: '', klok: null };
function wlLaad(){ wl.d = rdJson(Android.walive(), {}) || {}; wl.stand = String(wl.d.stand || 0); if (wl.d.bezig) wl.bezig = true; return wl.d; }
function wlInst(){ return (wl.d && wl.d.inst) || {}; }
function wlChats(){ return (wl.d && wl.d.chats) || []; }
function wlEnter(name, prev){
  if (prev === 'wachat' && name !== 'wachat') wlcSchrijfStop();
  clearInterval(wl.klok); wl.klok = null;
  if (!WL_SCHERMEN.includes(name)) return;
  wl.bezig = false; wlLaad();
  if (name === 'walive') wlRender();
  else if (name === 'wachat') wlcRender(prev !== 'wachat');
  else wlsRender();
  wl.klok = setInterval(wlKijk, WL_KIJK);
}
/* Kwam er intussen iets bij (een melding, de analyse op de achtergrond)? Terug uit de instellingen van Android telt ook. */
function wlKijk(){
  if (document.hidden || !WL_SCHERMEN.includes(current)) return;
  if (current === 'waliveset') { const oud = wl.d && wl.d.toegang; if (wlLaad().toegang !== oud) wlsRender(); return; }
  if (current === 'walive' && wl.d && !wl.d.toegang) { if (wlLaad().toegang) wlRender(); return; }
  if (!wl.bezig && String(Android.waliveStand()) === wl.stand) return;
  const was = wl.bezig, stand = wl.stand;
  wl.bezig = false; wlLaad(); // een ronde op de achtergrond meldt zich niet: zelf kijken of hij klaar is
  if (was && wl.bezig && stand === wl.stand) return;
  if (current === 'walive') wlRender(); else wlcRender(false);
}
function wlWanneer(ms){ return !ms ? '' : rgIsToday(ms) ? fmtTime(ms) : fmtDT(ms, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }); }
function wlPuntWanneer(p){ return !p.dag ? '' : p.tijd ? t('{dag}, {tijd}', { dag: fmtDate(p.dag, 'lang'), tijd: fmtHm(p.tijd) }) : fmtDate(p.dag, 'lang'); }
function wlPuntSoort(p){ return p.soort === 'afspraak' ? t('Afspraak') : t('Taak'); }

/* ----- de lijst ----- */
/* Wat er nog moet gebeuren voor het werkt; één stap tegelijk */
function wlWat(){
  const d = wl.d || {};
  if (!wlInst().aan) return 'aan';
  if (!d.toegang) return 'toegang';
  return d.model ? '' : 'model';
}
function wlStapToon(){
  const w = wlWat();
  $('#wl-begin').hidden = !w;
  if (!w) return;
  $('#wl-stap').textContent = w === 'aan' ? t('Zet de assistent aan') : w === 'toegang' ? t('Laat Tools de meldingen lezen') : t('Download een taalmodel');
  $('#wl-staphint').textContent = w === 'aan' ? t('Tools leest dan nieuwe WhatsApp-berichten uit de meldingen en laat het taalmodel op je telefoon kijken wie er op antwoord wacht. De berichten blijven op je telefoon.')
    : w === 'toegang' ? t('Zet Tools aan in het scherm van Android dat nu opent. Zonder die toegang ziet Tools geen nieuwe berichten.')
    : t('Tools leest de berichten al, maar zonder taalmodel komt er geen samenvatting.');
  $('#wl-stapknop').textContent = w === 'aan' ? t('Aanzetten') : w === 'toegang' ? t('Toegang geven') : t('Taalmodel kiezen');
}
function wlStap(){
  const w = wlWat();
  if (w === 'aan') { if (wlZet({ aan: true })) { wlRender(); if (!wl.d.toegang) Android.waliveToegang(); } }
  else if (w === 'toegang') Android.waliveToegang();
  else if (w === 'model') wlModel();
}
function wlModel(){
  if (typeof soloOk === 'function' && !soloOk('models')) { toast(t('Download het taalmodel in Tools: Instellingen → Taalmodel.')); return; }
  show('models');
}
function wlZet(o){
  const r = rdJson(Android.waliveInstellen(JSON.stringify(o)), {}) || {};
  if (!r.ok) toast(r.fout || t('Dat lukte niet.'));
  wlLaad();
  return !!r.ok;
}
function wlRender(){
  uiLaterScherm('walive');
  wlStapToon();
  document.querySelectorAll('#wl-filter button').forEach(b => { const on = b.dataset.f === wl.filter; b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false'); });
  const alle = wlChats(), volgt = alle.filter(c => c.volgt), wacht = volgt.filter(c => c.wacht), doen = volgt.filter(c => c.teDoen || c.mislukt);
  const stand = $('#wl-stand');
  if (wl.bezig) uiWachtTekst(stand, t('Het taalmodel leest de berichten…'));
  else { uiWachtTekst(stand, ''); stand.textContent = !alle.length ? '' : (wacht.length ? tn(wacht.length, 'Eén chat wacht op antwoord', '{n} chats wachten op antwoord') : t('Niemand wacht op antwoord'))
    + (doen.length ? ' · ' + tn(doen.length, 'één chat nog niet gelezen', '{n} chats nog niet gelezen') : ''); }
  if (wl.maxF !== wl.filter) { wl.maxF = wl.filter; uiPagNul('wl'); }
  const box = $('#wl-lijst');
  if (wl.filter === 'punten') { wlPunten(box, volgt); return; }
  const lijst = wl.filter === 'wacht' ? wacht : volgt.concat(alle.filter(c => !c.volgt));
  if (!lijst.length) {
    uiHtml(box, uiEmpty('message', !alle.length ? t('Nog geen berichten. Ze komen hier zodra WhatsApp een melding geeft.') : t('Je hoeft niemand te antwoorden.')));
    return;
  }
  const pag = uiPagDeel('wl', lijst, wlRender);
  box.innerHTML = pag.rijen.map(c => {
    const regel = !c.volgt ? t('Wordt niet gelezen') : c.wacht && c.vraag ? c.vraag : c.samenvatting || (c.laatstIk ? t('Ik: {tekst}', { tekst: c.laatst }) : c.laatst);
    return '<button type="button" class="wl-item' + (c.wacht ? ' wl-open' : '') + '" data-id="' + esc(c.id) + '"><b translate="no">' + esc(c.naam) + '</b>'
      + '<small translate="no">' + esc(regel) + '</small><small>' + esc([wlWanneer(c.t), c.wacht && wl.filter === 'alle' ? t('wacht op antwoord') : '', c.volgt && c.teDoen ? t('nieuwe berichten, nog niet gelezen') : c.volgt && c.mislukt ? t('nieuwe berichten, het lezen lukte niet') : ''].filter(Boolean).join(' · ')) + '</small></button>';
  }).join('') + pag.html;
  box.querySelectorAll('.wl-item').forEach(b => b.addEventListener('click', () => wlOpen(b.dataset.id)));
}
/* Alle open afspraken en taken bij elkaar: wat het eerst komt bovenaan, zonder datum achteraan */
function wlPunten(box, chats){
  const l = [];
  chats.forEach(c => (c.punten || []).forEach(p => l.push({ c, p })));
  l.sort((a, b) => ((a.p.dag || '9999') + (a.p.tijd || '')).localeCompare((b.p.dag || '9999') + (b.p.tijd || '')) || (b.p.t || 0) - (a.p.t || 0));
  if (!l.length) { uiHtml(box, uiEmpty('calendar', t('Geen afspraken of taken gevonden.'))); return; }
  const pag = uiPagDeel('wl', l, wlRender);
  box.innerHTML = pag.rijen.map(x => '<button type="button" class="wl-item" data-id="' + esc(x.c.id) + '"><b translate="no">' + esc(x.p.wat) + '</b><small>' + esc([wlPuntSoort(x.p), wlPuntWanneer(x.p)].filter(Boolean).join(' · ')) + '</small><small translate="no">' + esc(x.c.naam) + '</small></button>').join('') + pag.html;
  box.querySelectorAll('.wl-item').forEach(b => b.addEventListener('click', () => wlOpen(b.dataset.id)));
}
function wlFilter(f){ wl.filter = f; wlRender(); }
function wlOpen(id){
  if (!wl.d) wlLaad();
  if (!wlChats().some(c => c.id === id)) { toast(t('Deze chat staat er niet meer.')); return; }
  wl.id = id; show('wachat');
}
function wlNu(){
  if (wlWat() === 'model') { toast(t('Download eerst een taalmodel.')); return; }
  if (!wlChats().some(c => c.volgt && (c.teDoen || c.mislukt))) { toast(t('Alles is al gelezen.')); return; }
  wlLees('');
}
function wlLees(id){
  if (!Android.waliveAnalyse(id)) { toast(t('Het taalmodel is al bezig met de berichten.')); return; }
  wl.bezig = true;
  if (current === 'walive') wlRender(); else if (current === 'wachat') wlcRender(false);
}
window.onWalive = function(r){
  wl.bezig = false; if (r && (r.aangevuld !== undefined || r.ok === false)) wl.vult = false;
  wlLaad();
  if (current === 'walive') wlRender(); else if (current === 'wachat') wlcRender(false); else if (current === 'waliveset') wlsRender();
  if (!r || typeof r !== 'object' || !WL_SCHERMEN.includes(current)) return;
  if (r.geenModel) toast(t('Download eerst een taalmodel.'));
  else if (r.bezig) toast(t('Het taalmodel is al bezig met de berichten.'));
  else if (r.ok === false) toast(r.fout || t('Dat lukte niet.'));
  else if (r.aangevuld !== undefined) toast(r.aangevuld ? tn(r.aangevuld, 'Eén chat aangevuld', '{n} chats aangevuld') : t('Er was niets nieuws in de backup.'));
  else if (r.bezet) toast(t('Het taalmodel is met iets anders bezig. Probeer het zo nog eens.'));
  else if (r.fouten && !r.gedaan) toast(t('Het taalmodel kwam er niet uit.'));
};

/* ----- één chat ----- */
function wlcRender(nieuw){
  uiLaterScherm('wachat');
  if (wl.getoond !== wl.id) { nieuw = true; wlcSchrijfStop(); wl.getoond = wl.id; } // van chat naar chat: niets van de vorige blijft staan
  const c = wl.chat = rdJson(Android.waliveChat(wl.id), {}) || {};
  if (!c.ok) { wl.chat = null; $('#wlc-h1').textContent = t('Chat'); $('#wlc-sam').textContent = t('Deze chat staat er niet meer.'); ['#wlc-vraag', '#wlc-klaar', '#wlc-punten', '#wlc-antw', '#wlc-menu'].forEach(s => { $(s).hidden = true; }); $('#wlc-meta').textContent = ''; $('#wlc-ber').innerHTML = ''; return; }
  if (nieuw) { uiTab('#wlc-tabs', 'over'); uiPagNul('wlc'); }
  const a = c.analyse || {}, sam = $('#wlc-sam');
  $('#wlc-menu').hidden = false;
  $('#wlc-h1').textContent = c.naam;
  if (a.samenvatting) { sam.setAttribute('translate', 'no'); sam.textContent = a.samenvatting; }
  else { sam.removeAttribute('translate'); sam.textContent = c.volgt === false ? t('Tools leest deze chat niet.') : c.mislukt ? t('Het taalmodel kwam er niet uit. Lees de berichten zelf, of laat het opnieuw proberen in het menu.') : t('Nog niet gelezen door het taalmodel.'); }
  const v = $('#wlc-vraag'); v.hidden = !(c.wacht && a.vraag); v.textContent = c.wacht ? a.vraag || '' : '';
  $('#wlc-klaar').hidden = !c.wacht;
  const meta = $('#wlc-meta');
  if (wl.bezig) uiWachtTekst(meta, t('Het taalmodel leest de berichten…'));
  else { uiWachtTekst(meta, ''); meta.textContent = [a.op ? t('gelezen {wanneer}', { wanneer: wlWanneer(a.op) }) : '', a.op && (c.teDoen || c.mislukt) ? t('daarna kwam er iets nieuws') : ''].filter(Boolean).join(' · '); }
  wlcPunten(c);
  $('#wlc-antw').hidden = c.volgt === false;
  wlcVak(c, nieuw);
  $('#wlc-hoe').textContent = c.direct ? (c.groep ? t('Gaat meteen via WhatsApp naar de groep.') : t('Gaat meteen via WhatsApp weg.'))
    : t('De melding van deze chat is er niet meer: WhatsApp opent met je tekst klaar en daar verstuur je hem.');
  wlcSchrijfToon();
  wlcBerichten();
}
/* Het concept van het model klaarzetten. Staat het er eenmaal, dan verandert het niet meer terwijl Rene leest: anders gaat er bij
   Versturen iets anders weg dan hij las. Een nieuwer concept komt pas als hij de chat opnieuw opent (en er zelf niets aan veranderde). */
function wlcVak(c, nieuw){
  const vak = $('#wlc-tekst'), id = c.id, vers = c.wacht ? (c.analyse || {}).concept || '' : '';
  if (wl.schrijft === id) return;
  // in WhatsApp zelf verstuurd (er staat een nieuwer bericht van mij), of leeg gelaten: niet blijven bewaren
  const ik = (c.berichten || []).filter(b => b.ik).reduce((m, b) => Math.max(m, b.t), 0);
  if ((wl.open[id] !== undefined && ik > wl.open[id] && document.activeElement !== vak) || (nieuw && wl.tekst[id] === '')) { delete wl.tekst[id]; delete wl.open[id]; delete wl.gezien[id]; if (!nieuw) { vak.value = ''; return; } } // het vak wordt eerst leeg: nooit in één keer een andere tekst
  if (wl.klaar[id] !== undefined && wl.tekst[id] === wl.klaar[id] && (nieuw || (!c.wacht && document.activeElement !== vak))) { delete wl.tekst[id]; delete wl.klaar[id]; delete wl.gezien[id]; }
  if (wl.tekst[id] === undefined && vers && (nieuw || document.activeElement !== vak)) { wl.tekst[id] = wl.klaar[id] = vers; wlcPin(c, c.analyse); } // het concept hoort bij wat het model las, niet bij wat er sindsdien bij kwam
  if (nieuw || document.activeElement !== vak) vak.value = wl.tekst[id] || '';
}
function wlcBerichten(){
  const c = wl.chat, box = $('#wlc-ber');
  if (!c) return;
  const l = (c.berichten || []).slice().reverse(); // nieuwste eerst: pagina 1 is waar het nu over gaat
  if (!l.length) { uiHtml(box, uiEmpty('message', t('Geen berichten bewaard.'))); return; }
  const pag = uiPagDeel('wlc', l, wlcBerichten);
  box.innerHTML = pag.rijen.map(b => '<div class="wl-ber' + (b.ik ? ' wl-r' : '') + '"><small>' + (b.ik ? esc(t('Ik')) : '<span translate="no">' + esc(b.van || c.naam) + '</span>') + ' · ' + esc(wlWanneer(b.t)) + '</small><p translate="no">' + esc(b.tekst) + '</p></div>').join('') + pag.html;
}
function wlcPunten(c){
  const l = (c.punten || []).filter(p => p.st === 'open').slice(0, 5), box = $('#wlc-punten');
  box.hidden = !l.length;
  const kanAgenda = typeof soloOk !== 'function' || soloOk('agenda');
  box.innerHTML = l.map(p => '<div class="wl-punt"><b translate="no">' + esc(p.wat) + '</b><small>' + esc([wlPuntSoort(p), wlPuntWanneer(p)].filter(Boolean).join(' · ')) + '</small><div class="wl-knoppen">'
    + (p.dag && kanAgenda ? '<button type="button" class="mini" data-doe="agenda" data-p="' + esc(p.id) + '" data-icon="calendar">' + esc(t('In agenda zetten')) + '</button>' : '<button type="button" class="mini" data-doe="notitie" data-p="' + esc(p.id) + '" data-icon="notes">' + esc(t('Notitie maken')) + '</button>')
    + '<button type="button" class="mini" data-doe="klaar" data-p="' + esc(p.id) + '" data-icon="check">' + esc(t('Afgehandeld')) + '</button></div></div>').join('');
  box.querySelectorAll('button[data-doe]').forEach(b => b.addEventListener('click', () => wlcDoe(b.dataset.doe, b.dataset.p)));
}
function wlcDoe(wat, pid){
  const c = wl.chat, p = c && (c.punten || []).find(x => x.id === pid);
  if (!p) return;
  if (wat === 'agenda' && !wlcAgenda(c, p)) return;
  if (wat === 'notitie' && !wlcNotitie(c, p)) return;
  const r = rdJson(Android.walivePunt(c.id, pid, true), {}) || {};
  if (!r.ok) toast(r.fout || t('Dat lukte niet.'));
  wlLaad(); wlcRender(false);
}
function wlcAgenda(c, p){
  const st = rdJson(Android.agendaStaat(), {}) || {};
  let tot = '';
  if (p.tijd) { const m = Math.min(23 * 60 + 59, (+p.tijd.slice(0, 2)) * 60 + (+p.tijd.slice(3)) + 60); tot = String(Math.floor(m / 60)).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0'); }
  const r = rdJson(Android.agendaBewaar(JSON.stringify({ id: '', titel: p.wat.slice(0, 200), plek: '', notitie: t('Uit WhatsApp: {naam}', { naam: c.naam }), dag: p.dag, eind: p.dag,
    van: p.tijd || '09:00', tot: tot || '10:00', heleDag: !p.tijd, herhaal: '', totDag: '', kalender: st.standaard || '', ext: 0 })), {});
  if (!r || !r.ok) { toast((r && r.fout) || t('Opslaan lukte niet.')); return false; }
  toast(t('In je agenda gezet op {dag}', { dag: fmtDate(p.dag, 'kort') }));
  return true;
}
function wlcNotitie(c, p){
  if (typeof notesGet !== 'function') return false;
  notesGet().push({ id: uid(), kind: 'note', title: p.wat.slice(0, 80), text: [p.wat, wlPuntWanneer(p), t('Uit WhatsApp: {naam}', { naam: c.naam })].filter(Boolean).join('\n\n'), items: [], updated: Date.now() });
  notesSaveNow();
  toast(t('Notitie gemaakt'));
  return true;
}
function wlcKlaar(){
  const r = rdJson(Android.waliveKlaar(wl.id), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); return; }
  wlLaad(); wlcRender(false);
}

/* ----- antwoorden ----- */
/* Het laatste bericht van een ander dat in beeld is. Kwam er na het begin van een antwoord iets bij, dan vraagt Java om eerst te kijken. */
function wlcLaatst(c){ return ((c && c.berichten) || []).filter(b => !b.ik).reduce((m, b) => Math.max(m, b.t), 0); }
/* Bij welke stand van de chat hoort het antwoord in het vak: "millis|adres" (WaLive.nieuwerDan). Met a (de analyse) de stand die het model las. */
function wlcPin(c, a){ if (c) wl.gezien[c.id] = (a ? Math.min(a.tot || 0, wlcLaatst(c)) : wlcLaatst(c)) + '|' + ((a || c).jid || ''); }
function wlcTyp(){
  if (wl.gezien[wl.id] === undefined) wlcPin(wl.chat);
  wl.tekst[wl.id] = $('#wlc-tekst').value; delete wl.open[wl.id];
}
function wlcStuur(){
  const c = wl.chat, tekst = $('#wlc-tekst').value.trim();
  if (!c || wl.schrijft) return;
  if (!tekst) { toast(t('Schrijf eerst een antwoord.')); return; }
  const r = rdJson(Android.waliveAntwoord(c.id, tekst, wl.gezien[c.id] || '0|'), {}) || {};
  if (r.nieuw) { toast(r.fout); wlLaad(); wlcRender(false); wlcPin(wl.chat); uiTab('#wlc-tabs', 'ber'); return; }
  if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); return; }
  if (r.hoe === 'melding') { delete wl.tekst[c.id]; delete wl.klaar[c.id]; delete wl.vraag[c.id]; delete wl.gezien[c.id]; $('#wlc-tekst').value = ''; $('#wlc-tekst').blur(); toast(t('Doorgegeven aan WhatsApp')); }
  else { wl.tekst[c.id] = tekst; wl.open[c.id] = Date.now() - 1000; toast(t('Verstuur het in WhatsApp')); } // de tekst blijft staan: of het daar weggaat, weet Tools niet
  wlLaad(); wlcRender(false);
}
function wlcSchrijf(){
  const c = wl.chat;
  if (!c || !c.ok) return;
  if (wl.schrijft) { wlcSchrijfStop(); wlcSchrijfToon(); return; }
  const vak = $('#wlc-tekst');
  wl.voor = vak.value;
  // wat het model zelf schreef is geen aanwijzing van Rene: dan geldt wat Rene er eerder bij zei
  const eigen = wl.voor !== (wl.klaar[c.id] || '') && wl.voor !== (wl.model[c.id] || '');
  if (eigen) wl.vraag[c.id] = wl.voor;
  const fout = Android.waliveConcept(c.id, wl.vraag[c.id] || '');
  if (fout) { toast(fout); return; }
  if (wl.gezien[c.id] === undefined) wlcPin(c);
  wl.schrijft = c.id; vak.value = ''; vak.blur();
  wlcSchrijfToon();
}
/* Stoppen zet terug wat er stond */
function wlcSchrijfStop(){
  if (!wl.schrijft) return;
  Android.waliveConceptStop();
  wl.schrijft = ''; $('#wlc-tekst').value = wl.voor;
}
function wlcSchrijfToon(){
  const s = $('#wlc-schrijft'), aan = !!wl.schrijft;
  $('#wlc-tekst').readOnly = aan; $('#wlc-stuur').disabled = aan;
  $('#wlc-schrijf').textContent = aan ? t('Stoppen') : t('Laat uitwerken');
  s.hidden = !aan;
  uiWachtTekst(s, aan ? t('Het taalmodel schrijft een antwoord…') : '');
}
window.onWaliveToken = function(id, s){ if (wl.schrijft !== id || current !== 'wachat') return; $('#wlc-tekst').value += String(s || ''); };
window.onWaliveKlaar = function(id, fout){
  if (wl.schrijft !== id) return;
  const vak = $('#wlc-tekst'), tekst = vak.value.trim();
  wl.schrijft = '';
  vak.value = tekst || wl.voor;
  wl.tekst[id] = vak.value;
  if (tekst) { wl.model[id] = tekst; delete wl.open[id]; }
  if (current === 'wachat') wlcSchrijfToon();
  if (fout) toast(String(fout)); else if (!tekst) toast(t('Het taalmodel kwam er niet uit.'));
};
function wlcMenu(){
  const c = wl.chat; if (!c) return;
  const acts = [];
  if (c.volgt !== false) acts.push([t('Opnieuw laten lezen'), () => { if (wl.d && !wl.d.model) toast(t('Download eerst een taalmodel.')); else wlLees(c.id); }, 'refresh']);
  acts.push([t('Openen in WhatsApp'), () => { const r = rdJson(Android.waliveOpen(c.id), {}) || {}; if (!r.ok) toast(r.fout || t('Dat lukte niet.')); }, 'message']);
  if (c.volgt === false) acts.push([t('Weer laten lezen'), () => wlcVolg(true), 'check']);
  else acts.push([t('Deze chat niet lezen'), () => askConfirm(t('Deze chat niet lezen?'), t('Tools wist wat er van deze chat bewaard is en leest nieuwe berichten niet meer. In WhatsApp verandert er niets.'), t('Niet lezen'), () => wlcVolg(false)), 'close']);
  openSheet(c.naam, '', acts);
}
function wlcVolg(aan){
  const r = rdJson(Android.waliveVolg(wl.id, aan), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); return; }
  delete wl.tekst[wl.id]; delete wl.klaar[wl.id]; delete wl.gezien[wl.id];
  wlLaad(); wlcRender(false);
}

/* ----- instellingen ----- */
function wlsTg(id, on){ const b = $(id); b.classList.toggle('on', !!on); b.setAttribute('aria-checked', on ? 'true' : 'false'); }
function wlsRender(){
  const i = wlInst(), d = wl.d || {};
  wlsTg('#wls-aan', i.aan); wlsTg('#wls-groepen', i.groepen !== false); wlsTg('#wls-laden', i.laden); wlsTg('#wls-signalen', d.signalen);
  $('#wls-bewaar').value = String(i.bewaar || 7); $('#wls-bundel').value = String(i.bundel === undefined ? 5 : i.bundel);
  $('#wls-toegang').textContent = d.toegang ? t('Tools mag de meldingen lezen.') : t('Tools mag de meldingen nog niet lezen. Zonder die toegang komen er overdag geen berichten binnen.');
  $('#wls-geef').hidden = !!d.toegang;
  $('#wls-model').textContent = d.model ? t('Het taalmodel op je telefoon staat klaar.') : t('Er staat nog geen taalmodel op je telefoon. Zonder taalmodel komt er geen samenvatting.');
  $('#wls-modelknop').hidden = !!d.model;
  $('#wls-backup').textContent = (d.backup ? t('Na de nachtelijke WhatsApp-backup vult Tools alles aan wat overdag geen melding gaf: gedempte en gearchiveerde chats en je eigen berichten.')
    : t('Zet bij WhatsApp de automatische backup en leesbare chats aan. Dan vult Tools \'s nachts gedempte en gearchiveerde chats en je eigen berichten aan.'))
    + (d.aangevuldAt ? ' ' + t('Laatst aangevuld: {wanneer}.', { wanneer: wlWanneer(d.aangevuldAt) }) : '');
  $('#wls-vul').hidden = !d.leesbaar; $('#wls-vul').disabled = !i.aan || wl.vult;
  $('#wls-wa').hidden = !!d.backup;
}
function wlsBewaar(veld){
  const aan = id => $(id).classList.contains('on'), o = {};
  if (veld === 'bewaar' || veld === 'bundel') o[veld] = +$('#wls-' + veld).value;
  else o[veld] = aan('#wls-' + veld);
  wlZet(o); wlsRender();
}
function wlsVul(){
  const r = rdJson(Android.waliveVul(), {}) || {};
  if (!r.ok) { toast(r.fout || t('Dat lukte niet.')); return; }
  wl.vult = true; wlsRender();
  uiBezig(t('Bezig met aanvullen…'), 'onWalive');
}
function wlsWa(){
  if (typeof soloOk === 'function' && !soloOk('wa')) { toast(t('Stel dit in Tools in: WhatsApp-backup.')); return; }
  show('wa');
}
function wlsWis(){
  askConfirm(t('Alles van de assistent wissen?'), t('De bewaarde berichten, samenvattingen, afspraken en taken gaan weg, ook uit Signalen. Welke chats Tools niet leest blijft onthouden. WhatsApp zelf en je backups blijven.'), t('Wissen'), () => {
    const r = rdJson(Android.waliveWis(), {}) || {};
    toast(r.ok ? t('Gewist') : r.fout || t('Dat lukte niet.'));
    wl.tekst = {}; wl.klaar = {}; wl.model = {}; wl.vraag = {}; wl.open = {}; wl.gezien = {}; wlLaad(); wlsRender();
  });
}
