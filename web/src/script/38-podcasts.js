/* ---------- Podcasts: zoeken, volgen, luisteren, slaaptimer ---------- */
let pcSt = {}, pcPollT = null, pcSeeking = false, pcSearchT = null, pcTop = null, pcRes = null, pcLastSig = '';
let pdPod = null, pdFeed = null, pdShown = 50;
let pdNaar = ''; // na het laden deze aflevering in beeld brengen (tik op de titel in de speler)

/* Tijd als 1:02:03 of 4:05 */
function fmtClock(ms){
  const s = Math.max(0, Math.floor((+ms || 0) / 1000));
  return s >= 3600 ? Math.floor(s / 3600) + ':' + String(Math.floor(s / 60) % 60).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0')
    : Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
}
/* Minuten als "45 min" of "1 u 20 min" */
function fmtMin(m){ m = Math.max(0, Math.round(m)); return m >= 60 ? Math.floor(m / 60) + ' ' + t('u') + (m % 60 ? ' ' + (m % 60) + ' min' : '') : m + ' min'; }
function pcDate(ms){
  if (!ms) return '';
  const d = new Date(ms), ago = rgDayDiff(rgDayKey(ms), rgToday()); // dagen geleden, in de app-zone
  if (ago <= 0) return t('vandaag');
  if (ago === 1) return t('gisteren');
  if (ago <= 6) return fmtDate(d, { weekday: 'long' });
  return fmtDate(d, rgParts(d).y === rgParts().y ? { day: 'numeric', month: 'short' } : { day: 'numeric', month: 'short', year: 'numeric' });
}
/* Hoesje: alleen https (de app laadt niets onveiligs); anders een 🎧 */
function pcImg(u){ u = String(u || ''); if (u.startsWith('http://')) u = 'https://' + u.slice(7); return /^https:\/\//.test(u) ? u : ''; }
function pcArtInner(u){ const s = pcImg(u); return s ? '<img src="' + esc(s) + '" alt="" loading="lazy" onerror="this.parentNode.innerHTML=uiIcon(\'headphones\')">' : uiIcon('headphones'); }
function pcArt(u, cls){ return '<span class="pcart' + (cls ? ' ' + cls : '') + '" aria-hidden="true">' + pcArtInner(u) + '</span>'; }
function pcSetArt(el, u){ const s = pcImg(u); if (el.dataset.src === s && el.innerHTML) return; el.dataset.src = s; el.innerHTML = pcArtInner(u); }
function pcSpeedTxt(v){ return fmtNum(+(+v || 1).toFixed(2), { maximumFractionDigits: 2 }) + '×'; }
function pcSlimEp(e){ return { key: e.key, guid: e.guid, title: e.title, url: e.url, type: e.type, date: e.date, dur: e.dur, image: e.image, desc: String(e.desc || '').slice(0, 1500), ch: e.ch || '' }; }
function pcSlimPod(p){ p = p || {}; return { id: p.id, feed: p.feed, title: p.title, author: p.author, image: p.image, link: p.link }; }

/* ---------- hoofdscherm: drie tabbladen (Luisteren, Ontdekken, Downloads) ---------- */
let pcTab = 'listen', pcTabUser = false, pcTopLoading = false;
function pcSetTab(tt, byUser){
  if (!['listen', 'discover', 'dl', 'slaap'].includes(tt) || (tt === 'slaap' && $('#pc-tab-slaap').hidden)) tt = 'listen';
  if (byUser) pcTabUser = true;
  const changed = pcTab !== tt; pcTab = tt;
  document.querySelectorAll('#s-podcasts .pctabs [role=tab]').forEach(b => { const on = b.dataset.tab === tt; b.setAttribute('aria-selected', on ? 'true' : 'false'); b.tabIndex = on ? 0 : -1; });
  $('#pc-p-listen').hidden = tt !== 'listen'; $('#pc-p-discover').hidden = tt !== 'discover'; $('#pc-p-dl').hidden = tt !== 'dl'; $('#pc-p-slaap').hidden = tt !== 'slaap';
  if (tt === 'discover' && !$('#pc-q').value.trim() && !pcTopLoading && (!pcTop || !$('#pc-list .srow'))) pcShowTop();
  // Stond de focus in een tabblad dat nu verborgen is: naar het gekozen tabblad
  const a = document.activeElement;
  if (a && a.closest && a.closest('#s-podcasts [role=tabpanel][hidden]')) $('#pc-tab-' + tt).focus({ preventScroll: true });
  if (changed && byUser && scrollY > 0) scrollTo(0, 0);
}
/* Pijltjestoetsen tussen de tabbladen (zoals bij Notities) */
document.querySelector('#s-podcasts .pctabs').addEventListener('keydown', e => {
  if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(e.key)) return;
  const tabs = [...e.currentTarget.querySelectorAll('[role=tab]')], at = tabs.indexOf(document.activeElement); if (at < 0) return;
  e.preventDefault();
  const i = e.key === 'Home' ? 0 : e.key === 'End' ? tabs.length - 1 : (at + (e.key === 'ArrowRight' ? 1 : -1) + tabs.length) % tabs.length;
  pcSetTab(tabs[i].dataset.tab, true); tabs[i].focus({ preventScroll: true });
});
function enterPodcasts(){
  pcPoll(true);
  pcDlLoad(); pcRenderListen(); pcDlRefresh();
  // Eerste keer (of je koos nog niets): het tabblad uit Weergave (standaard Luisteren); volg je nog niets, dan Ontdekken
  if (!pcTabUser) pcSetTab(pcCont.length || pcSubs.length ? pwCfg().start : 'discover');
  else pcSetTab(pcTab);
  // Abonnementen bijwerken (nieuwe afleveringen) als het langer geleden is dan bij Downloaden en bijwerken gekozen (standaard 3 uur)
  const subs = rdJson(Android.podSubs(), []), na = typeof psBwOpenMin === 'function' ? psBwOpenMin() : 180;
  if (subs.length && na >= 0 && Date.now() - (+Android.podRefreshedAt() || 0) > na * 6e4) Android.podRefresh();
}
/* Pollen doet de speler (plTick, elke seconde); deze twee blijven voor oude aanroepen. */
function pcStartPoll(){}
function pcStopPoll(){}
function pcPoll(force){
  pcSt = rdJson(Android.podState(), {});
  const sig = JSON.stringify([pcSt.status, pcSt.ep && pcSt.ep.key, pcSt.speed, pcSt.sleepAt, pcSt.sleepEnd, pcSt.sleepWacht, pcSt.herhaal, JSON.stringify(pcSt.herhaalKeuze || null), pcSt.sleepHerhaal, pcSt.error, Math.floor(Date.now() / 3e4)]);
  if (force || sig !== pcLastSig) {
    const keyChanged = !pcLastSig || JSON.parse(pcLastSig)[1] !== (pcSt.ep && pcSt.ep.key);
    pcLastSig = sig;
    if (keyChanged && (current === 'podcasts' || current === 'podlijst')) { pcRenderCont(); pcRenderNew(); if (current === 'podcasts' && typeof slpRender === 'function') slpRender(); }
    if (current === 'podcast') { pdRefreshRows(); pdResumeShow(); } // ▶/❚❚ en voortgang in de lijst bijwerken
  }
  if (typeof pkMeld === 'function') pkMeld(pcSt);
  if (typeof pcMeldKort === 'function') pcMeldKort(pcSt);
  if (typeof plRender === 'function') plRender();
}
/* Net gestart: niet tot de volgende seconde wachten om te zien dat het speelt (de speler kijkt anders eens per seconde). */
function pcSnelKijken(){ [150, 400, 800, 1500].forEach(ms => setTimeout(() => { if (pcSt.status === 'connecting' && !appPaused) pcPoll(false); }, ms)); }
function pcActive(){ return pcSt.status === 'playing' || pcSt.status === 'connecting'; }
function pcPlayPause(){
  if (pcActive()) Android.podPause(); else Android.podResume();
  pcSt.status = pcActive() ? 'paused' : 'connecting'; plHintSrc('podcast'); plRender();
  setTimeout(() => pcPoll(true), 300); pcSnelKijken();
}
function pcSkip(s){ Android.podSkip(s); pcSt.pos = Math.max(0, (+pcSt.pos || 0) + s * 1000); plRender(); }
function pcSpeedMenu(){
  const opts = [0.8, 1, 1.1, 1.25, 1.5, 1.75, 2];
  openSheet(t('Afspeelsnelheid'), pcSt.speedEigen ? t('Nu {snelheid}, de eigen snelheid van deze podcast', { snelheid: pcSpeedTxt(pcSt.speed) }) : t('Nu {snelheid}', { snelheid: pcSpeedTxt(pcSt.speed) }), opts.map(v => [pcSpeedTxt(v) + (v === 1 ? ' ' + t('(normaal)') : ''), () => { Android.podSpeed(String(v)); pcSt.speed = v; plRender(); }]));
}
/* ⋯ in de speler, in twee groepen: deze aflevering, en de speler zelf (met de weg naar Instellingen van Podcasts) */
function pcNowMenu(){
  const st = pcSt; if (!st.ep) return;
  const m = plModel() || {};
  // Bovenaan tegels om snel aan of uit te zetten (wens van Rene, 14-12-2026: aantrekkelijker, met pictogrammen;
  // de Avondmodus hier en niet op de voorkant van de speler), daaronder de keuzes met een pictogram
  const acts = [{ tegels: [plAvondAct(m), plBellenAct(m), plFloatAct()] }, { kop: t('Deze aflevering') }];
  if (st.pod && st.pod.feed) acts.push(['Naar de podcast', () => pdOpen(st.pod), 'headphones']);
  if (st.ep.desc) acts.push(['Beschrijving', () => pcEpOpen(st.ep, st.pod, null), 'info']);
  acts.push(['Delen', () => Android.podShare(st.ep.title + (st.pod && st.pod.title ? ' · ' + st.pod.title : ''), (st.pod && st.pod.link) || st.ep.url), 'share']);
  if (st.pod && st.pod.feed) acts.push(['Deze podcast op startscherm', () => pcPinPod(st.pod), 'pin']);
  acts.push(['Stoppen', () => plStop(), 'stop'], { kop: t('Speler') });
  const gl = typeof pgSpelerAct === 'function' ? pgSpelerAct(Object.assign({}, st, { cast: m.cast })) : null; if (gl) acts.push(gl);
  acts.push(plThemaAct(), ['Verder luisteren op startscherm', () => pinTool('player'), 'grid'], plPodsetAct());
  openSheet(st.ep.title || 'Aflevering', (st.pod && st.pod.title) || '', acts);
}
/* Tekst om te lezen: met Afspelen + Sluiten, of alleen Sluiten (geen Annuleren: er valt niets te annuleren) */
function pcReadText(title, text, playLabel, onPlay){
  openModal(title, String(text || 'Geen beschrijving.'), null, onPlay ? playLabel : 'Sluiten', v => { if (v !== null && onPlay) onPlay(); });
  const c = $('#modal-cancel');
  if (onPlay) c.textContent = 'Sluiten'; else c.style.display = 'none';
}
function pcPlayEp(ep, pod, fromStart, plek){
  // De plek zelf haalt de app uit wat hij bewaard heeft (actueler dan deze lijst), tenzij Rene er zelf een koos (plek, ms)
  const gekozen = plek != null && plek >= 0, o = { ep: pcSlimEp(ep), pod: pcSlimPod(pod), fromStart: !!fromStart && !gekozen };
  if (gekozen) o.plek = Math.round(plek);
  const e = Android.podPlay(JSON.stringify(o));
  if (e) { toast(e); return; }
  pcSt = { status: 'connecting', ep: pcSlimEp(ep), pod: pcSlimPod(pod), pos: gekozen ? Math.round(plek) : fromStart ? 0 : (+ep.pos || 0), dur: (+ep.dur || 0) * 1000, speed: pcSt.speed || 1 };
  pcLastSig = ''; plHintSrc('podcast'); plRender();
  pcSnelKijken();
  if (current === 'podcast') { pdRefreshRows(); pdResumeShow(); } else { pcRenderCont(); pcRenderNew(); }
}

/* Verder luisteren: standaard één regel die de hele lijst opent (eigen scherm), of een lijst met zoveel als Weergave zegt
   (verderN) waar Meer tonen er telkens zoveel aan toevoegt; zelfde keuzes als Nieuwe afleveringen (pwCfg) */
let pcCont = [], pcContToon = 0;
const PC_CONT_MAX = 30, PC_SUBS_N = 4, PC_LIST_N = 10;
function pcRenderCont(){
  const cur = pcSt.ep && pcSt.ep.key, w = pwCfg(), regel = w.verder === 'regel', n = Math.max(w.verderN, pcContToon);
  pcCont = rdJson(Android.podContinue(), []).filter(r => r.ep && r.ep.key !== cur).slice(0, PC_CONT_MAX);
  $('#pc-cont-wrap').style.display = pcCont.length && !w.uit.includes('verder') ? 'block' : 'none';
  $('#pc-cont-regel').hidden = !regel; $('#pc-cont-lijst').hidden = regel;
  const r0 = pcCont[0];
  $('#pc-cont-rij-t').textContent = t('Verder luisteren · {n}', { n: pcCont.length });
  $('#pc-cont-rij-s').textContent = r0 ? [r0.ep.title, r0.pod && r0.pod.title].filter(Boolean).join(' · ') : '';
  $('#pc-cont-more').hidden = regel || pcCont.length <= n;
  pcListenEmpty();
  pcListRole($('#pc-cont'), !regel && pcCont.length);
  pcLijstZet($('#pc-cont'), regel ? '' : pcCont.slice(0, n).map(pcContRow).join(''));
  if (current === 'podlijst' && pcxKind === 'cont') pcxRender();
  pwPas();
}
/* Eén regel: podcast · hoe lang nog · wanneer je er het laatst in luisterde; daaronder hoe ver je bent */
function pcContInfo(r){
  const e = r.ep, d = +e.pd || (+e.dur || 0) * 1000, p = +e.pos || 0, dl = pcDlMap[e.key];
  return [d > 0 ? t('nog {duur}', { duur: fmtMin((d - p) / 6e4) }) : '', r.t ? pcDate(r.t) : '', dl && dl.state === 'done' ? '✓ Offline' : ''].filter(Boolean).join(' · ');
}
function pcContRow(r, i){
  const e = r.ep, d = +e.pd || (+e.dur || 0) * 1000, p = +e.pos || 0, pct = d > 0 ? Math.min(100, p / d * 100) : 0, pod = (r.pod && r.pod.title) || '', info = pcContInfo(r);
  return '<div class="pcep pccnt" role="listitem" data-key="' + esc(e.key || '') + '"><button class="pcepb" onclick="pcContTik(' + i + ')"' + (pcTikLees() ? '>' : ' aria-label="' + t('Verder luisteren: {titel}', { titel: esc(e.title) }) + '">') +
    '<span class="pcartw">' + pcArt(e.image || (r.pod && r.pod.image)) + '</span>' +
    '<span class="pctxt"><b translate="no">' + esc(e.title) + '</b>' +
    '<small class="pcnm"><span class="pcnp" translate="no">' + esc(pod) + '</span>' + (info ? '<span class="pcni">' + (pod ? '&nbsp;· ' : '') + esc(info) + '</span>' : '') + '</small>' +
    '<span class="pcprog"><i style="width:' + pct.toFixed(1) + '%"></i></span></span>' +
    pcPlayIc('play') + '</button>' +
    '<button class="pcmore" onclick="pcContMenu(' + i + ')" aria-label="' + t('Meer over {titel}', { titel: esc(e.title) }) + '">⋯</button></div>';
}
function pcContAll(){ pcxOpen('cont'); }
function pcContMeer(){
  const w = pwCfg(), voor = Math.max(w.verderN, pcContToon);
  pcContToon = voor + w.verderN; pcRenderCont();
  const r = document.querySelectorAll('#pc-cont .pcep')[voor]; if (r) { const b = r.querySelector('.pcepb'); if (b) b.focus({ preventScroll: true }); }
}
function pcContTik(i){ const r = pcCont[i]; if (r) pcTik(r.ep, r.pod, () => pcPlayEp(r.ep, r.pod, false)); }
function pcContMenu(i){
  const r = pcCont[i]; if (!r) return;
  const key = r.ep.key;
  openSheet(r.ep.title, (r.pod && r.pod.title) || '', [
    { tegels: [pcDlTegel(r.ep, r.pod)], opnieuw: () => { const j = pcCont.findIndex(x => x.ep && x.ep.key === key); if (j >= 0) pcContMenu(j); } },
    ['Verder luisteren', () => pcPlayEp(r.ep, r.pod, false), 'play'],
    ['Vanaf het begin', () => pcPlayEp(r.ep, r.pod, true), 'rotate-left'],
    ['Als volgende afspelen', () => plAddToQueue(r.ep, r.pod, true), 'up'],
    ['Toevoegen aan Hierna', () => plAddToQueue(r.ep, r.pod, false), 'plus'],
    ['Markeren als beluisterd', () => { Android.podMarkPlayed(r.ep.key, true); Android.podForget(r.ep.key); pcRenderCont(); pcRenderNew(); pcDlRefresh(); }, 'check'],
    ['Uit deze lijst halen', () => { Android.podForget(r.ep.key); pcRenderCont(); pcRenderNew(); }, 'close']].concat(pcDlWeg(r.ep)));
}
/* Een lijst opnieuw tekenen zonder de focus kwijt te raken: de speler tekent Luisteren opnieuw als er iets anders gaat
   spelen (pcPoll, elke seconde), en dan sprong de focus (TalkBack, toetsenbord) naar het begin van de pagina. Stond de
   focus op een rij, dan staat hij daarna op dezelfde aflevering (data-key); is die er niet meer, dan op dezelfde plek
   (of de laatste rij als de lijst korter werd). */
function pcLijstZet(el, html){
  if (!el) return;
  const a = document.activeElement, rijen = el.contains(a) ? [...el.querySelectorAll('.pcep')] : [];
  const i = rijen.findIndex(r => r.contains(a)), knop = a && a.classList && a.classList.contains('pcmore') ? '.pcmore' : '.pcepb';
  const key = i >= 0 ? rijen[i].dataset.key : '';
  el.innerHTML = html;
  if (i < 0) return;
  const nu = el.querySelectorAll('.pcep'), r = (key && el.querySelector('.pcep[data-key="' + CSS.escape(key) + '"]')) || nu[Math.min(i, nu.length - 1)], b = r && r.querySelector(knop);
  if (b) b.focus({ preventScroll: true });
}
/* Een lijst is pas een lijst (voor TalkBack) als er rijen in staan; anders staat er alleen een melding in */
function pcListRole(el, has){ if (!el) return; if (has) el.setAttribute('role', 'list'); else el.removeAttribute('role'); }
/* Alles op Luisteren opnieuw: nieuwe afleveringen (zonder wat bij verder luisteren staat), verder luisteren en mijn podcasts,
   in de volgorde uit Weergave (pwPas) */
function pcRenderListen(){ pcRenderCont(); pcRenderSubs(); pcRenderNew(); if (typeof slpRender === 'function') slpRender(); }

/* Nieuwe afleveringen: de nieuwste die je nog niet beluisterde, van alles wat je volgt. Uit de bewaarde feeds
   (Android.podLatest leest geen internet); bijwerken gebeurt op de achtergrond met ↻ of vanzelf om de paar uur.
   Op Luisteren een lijst met zoveel als Weergave zegt (nieuwN), waar Meer tonen er telkens zoveel aan toevoegt, of één
   regel die de hele lijst opent (pcxOpen('nieuw')). */
let pcNew = [], pcNewToon = 0;
const PC_NEW_MAX = 60;
function pcNewInfo(r){
  const e = r.ep, d = +e.pd || (+e.dur || 0) * 1000, p = +e.pos || 0, dl = pcDlMap[e.key];
  return [pcDate(e.date), e.dur ? fmtMin(e.dur / 60) : '', p > 0 && d > 0 ? t('nog {duur}', { duur: fmtMin((d - p) / 6e4) }) : '', dl && dl.state === 'done' ? '✓ Offline' : ''].filter(Boolean).join(' · ');
}
function pcRenderNew(){
  const wrap = $('#pc-new-wrap'); if (!wrap) return;
  const w = pwCfg(), aan = !w.uit.includes('nieuw');
  // Waar je in bezig bent, staat al bij Verder luisteren (als dat er staat)
  const skip = new Set(w.uit.includes('verder') ? [] : pcCont.map(r => r.ep && r.ep.key));
  if (pcSt.ep && pcSt.ep.key && pcSt.status !== 'ended') skip.add(pcSt.ep.key);
  pcNew = pcSubs.length ? rdJson(Android.podLatest(PC_NEW_MAX + 10), []).filter(r => r && r.ep && r.pod && r.ep.key && !skip.has(r.ep.key)).slice(0, PC_NEW_MAX) : [];
  wrap.style.display = pcSubs.length && aan ? 'block' : 'none';
  const regel = w.nieuw === 'regel', n = Math.max(w.nieuwN, pcNewToon), toon = regel ? [] : pcNew.slice(0, n), r0 = pcNew[0];
  $('#pc-new-regel').hidden = !regel; $('#pc-new-lijst').hidden = regel;
  $('#pc-new-rij-t').textContent = pcNew.length ? t('Nieuwe afleveringen · {n}', { n: pcNew.length }) : t('Nieuwe afleveringen');
  $('#pc-new-rij-s').textContent = r0 ? [r0.ep.title, r0.pod.title].filter(Boolean).join(' · ') : t('Geen nieuwe afleveringen.');
  $('#pc-new-more').hidden = regel || pcNew.length <= n;
  pcListRole($('#pc-new'), toon.length);
  pcLijstZet($('#pc-new'), regel ? '' : toon.map(pcNewRow).join('') || '<p class="note" style="padding:14px">' + esc(t('Geen nieuwe afleveringen. Tik op ↻ om je podcasts bij te werken.')) + '</p>');
  if (current === 'podlijst' && pcxKind === 'nieuw') pcxRender();
  pwPas();
}
function pcNewMeer(){
  const w = pwCfg(), voor = Math.max(w.nieuwN, pcNewToon);
  pcNewToon = voor + w.nieuwN; pcRenderNew();
  const r = document.querySelectorAll('#pc-new .pcep')[voor]; if (r) { const b = r.querySelector('.pcepb'); if (b) b.focus({ preventScroll: true }); }
}
/* Eén regel: podcast · datum · duur onder de titel (geen aparte regel voor de podcastnaam: dat maakt de lijst lang) */
function pcNewRow(r, i){
  const e = r.ep, d = +e.pd || (+e.dur || 0) * 1000, p = +e.pos || 0;
  return '<div class="pcep pcnew' + (e.isNew ? ' isnew' : '') + '" role="listitem" data-key="' + esc(e.key || '') + '"><button class="pcepb" onclick="pcNewTik(' + i + ')">' +
    '<span class="pcartw">' + pcArt(e.image || r.pod.image) + (e.isNew ? '<span class="pcnewdot"></span>' : '') + '</span>' +
    '<span class="pctxt"><b>' + (e.isNew ? '<span class="sr-only">' + esc(t('Nieuw:')) + ' </span>' : '') + '<span translate="no">' + esc(e.title) + '</span></b>' +
    '<small class="pcnm"><span class="pcnp" translate="no">' + esc(r.pod.title || '') + '</span>' + (pcNewInfo(r) ? '<span class="pcni">&nbsp;· ' + esc(pcNewInfo(r)) + '</span>' : '') + '</small>' +
    (p > 0 && d > 0 ? '<span class="pcprog"><i style="width:' + Math.min(100, p / d * 100).toFixed(1) + '%"></i></span>' : '') + '</span>' +
    pcPlayIc('play') + '</button>' +
    '<button class="pcmore" onclick="pcNewMenu(' + i + ')" aria-label="' + t('Meer over {titel}', { titel: esc(e.title) }) + '">⋯</button></div>';
}

/* "Alle": een eigen scherm met de hele lijst (verder luisteren, nieuwe afleveringen of al je podcasts); Luisteren zelf blijft kort */
let pcxKind = 'cont';
function pcxOpen(kind){ pcxKind = ['subs', 'nieuw'].includes(kind) ? kind : 'cont'; jumpTo('podlijst'); pcxRender(); }
/* Bij binnenkomen (ook via terug of na het ontgrendelen) de lijsten opnieuw lezen: die tekenen dit scherm mee */
function enterPodLijst(){ pcRenderCont(); pcRenderSubs(); pcRenderNew(); pcxRender(); }
function pcxRender(){
  const subs = pcxKind === 'subs', nw = $('#pcx-new'), gr = $('#pcx-subs');
  $('#pcx-h1').textContent = subs ? t('Mijn podcasts') : pcxKind === 'nieuw' ? t('Nieuwe afleveringen') : t('Verder luisteren');
  nw.hidden = subs; gr.hidden = !subs;
  if (subs) {
    pcSubTile.inst = typeof pkInst === 'function' ? pkInst() : null;
    gr.innerHTML = pcSubs.map(pcSubTile).join('') || '<p class="note" style="padding:14px">Je volgt nog geen podcasts.</p>';
    pcListRole(gr, pcSubs.length);
  } else if (pcxKind === 'nieuw') {
    nw.innerHTML = pcNew.map(pcNewRow).join('') || '<p class="note" style="padding:14px">' + esc(t('Geen nieuwe afleveringen.')) + '</p>';
    pcListRole(nw, pcNew.length);
  } else {
    nw.innerHTML = pcCont.map(pcContRow).join('') || '<p class="note" style="padding:14px">' + esc(t('Je bent nergens in bezig.')) + '</p>';
    pcListRole(nw, pcCont.length);
  }
}
/* De beschrijving zit niet in de lijst (die blijft klein); pas ophalen bij afspelen of als je erom vraagt */
function pcNewDesc(r){ if (r.ep.desc == null) r.ep.desc = String(Android.podEpDesc(r.pod.id || '', r.ep.key) || ''); return r.ep.desc; }
function pcNewTik(i){ const r = pcNew[i]; if (r) pcTik(r.ep, r.pod, () => { pcNewDesc(r); pcPlayEp(r.ep, r.pod, false); }); } // de aflevering zelf: de lijst kan intussen veranderen
function pcNewMenu(i){
  const r = pcNew[i]; if (!r) return;
  const e = r.ep, play = () => { pcNewDesc(r); pcPlayEp(e, r.pod, false); };
  const acts = [{ tegels: [pcDlTegel(e, r.pod)], opnieuw: () => { const j = pcNew.findIndex(x => x.ep && x.ep.key === e.key); if (j >= 0) pcNewMenu(j); } },
    [+e.pos > 0 ? 'Verder luisteren' : 'Afspelen', play, 'play'],
    ['Als volgende afspelen', () => plAddToQueue(e, r.pod, true), 'up'], ['Toevoegen aan Hierna', () => plAddToQueue(e, r.pod, false), 'plus'],
    ['Markeren als beluisterd', () => { Android.podMarkPlayed(e.key, true); pcRenderNew(); pcDlRefresh(); }, 'check'],
    ['Uit deze lijst halen', () => { Android.podLatestHide(e.key); pcRenderNew(); }, 'close']].concat(pcDlWeg(e));
  if (r.pod.feed) acts.push(['Naar de podcast', () => pdOpen(r.pod), 'headphones']);
  acts.push(['Beschrijving', () => pcEpOpen(Object.assign({}, e, { desc: pcNewDesc(r) }), r.pod, play), 'info']);
  acts.push(['Delen', () => Android.podShare(e.title + ' · ' + (r.pod.title || ''), r.pod.link || e.url), 'share']);
  openSheet(e.title, [r.pod.title, pcDate(e.date), e.dur ? fmtMin(e.dur / 60) : ''].filter(Boolean).join(' · '), acts);
}

/* Mijn podcasts: standaard die met nieuwe afleveringen eerst, als een smalle rij om opzij te vegen (Alle = raster); Weergave
   kiest ook een raster op Luisteren zelf en een andere volgorde (pwCfg) */
let pcSubs = [];
function pcSubsAll(){ pcxOpen('subs'); }
function pcListenEmpty(){ const e = $('#pc-listen-empty'); if (e) e.style.display = pcCont.length || pcSubs.length ? 'none' : ''; }
function pcSubsVolg(subs, volg){
  const naam = s => String(s.title || '');
  const cmp = volg === 'gevolgd' ? () => 0 : volg === 'naam' ? (a, b) => naam(a).localeCompare(naam(b), regioLocale(), { sensitivity: 'base', numeric: true })
    : volg === 'recent' ? (a, b) => (+b.newest || 0) - (+a.newest || 0) : (a, b) => (+b.fresh > 0) - (+a.fresh > 0);
  return subs.map((s, i) => [s, i]).sort((a, b) => cmp(a[0], b[0]) || a[1] - b[1]).map(x => x[0]);
}
function pcRenderSubs(){
  const w = pwCfg(), rij = w.mijn === 'rij';
  pcSubs = pcSubsVolg(rdJson(Android.podSubs(), []), w.mijnVolg);
  $('#pc-subs-wrap').style.display = pcSubs.length && !w.uit.includes('mijn') ? 'block' : 'none';
  $('#pc-subs').classList.toggle('pcrow', rij);
  const more = $('#pc-subs-more'), many = rij && pcSubs.length > PC_SUBS_N;
  more.hidden = !many;
  more.textContent = t('Alle {n}', { n: pcSubs.length });
  more.setAttribute('aria-label', t('Alle {n} podcasts tonen', { n: pcSubs.length }));
  pcListenEmpty();
  pcListRole($('#pc-subs'), pcSubs.length);
  pcSubTile.inst = typeof pkInst === 'function' ? pkInst() : null; // één keer per keer tekenen
  $('#pc-subs').innerHTML = pcSubs.map(pcSubTile).join('');
  if (current === 'podlijst' && pcxKind === 'subs') pcxRender();
  pwPas();
  const n = pcSubs.reduce((a, s) => a + (+s.fresh || 0), 0), el = $('#tile-podcasts-sub');
  if (el) el.textContent = n ? tn(n, '{n} nieuwe aflevering', '{n} nieuwe afleveringen') : t('Zoeken, volgen en luisteren');
}
function pcSubTile(s, i){
  const st = typeof pkStatus === 'function' ? pkStatus(s, pcSubTile.inst) : '', rc = st === 'aan' || st === 'deel';
  return '<div class="pcsubw" role="listitem"><button class="pcsub" translate="no" onclick="pdOpenSub(' + i + ')" aria-label="' + esc(s.title) + (s.fresh ? ', ' + t('{n} nieuw', { n: s.fresh }) : '') + (rc ? ', ' + t('reclame overslaan werkt hier') : '') + '">' +
    pcArt(s.image) + (s.fresh ? '<span class="badge">' + (+s.fresh > 99 ? '99+' : +s.fresh) + '</span>' : '') + (rc ? '<span class="pcrc" aria-hidden="true">' + uiIcon('scissors') + '</span>' : '') + '<span class="t">' + esc(s.title) + '</span></button></div>';
}
/* Vanuit de lijst "Alle": terug komt weer bij die lijst uit */
function pdOpenSub(i){ const s = pcSubs[i]; if (!s) return; if (current === 'podlijst') jumpTo('podcast', () => pdOpen(s)); else pdOpen(s); }
function pcRefresh(){ const b = $('#pc-refresh'); b.classList.add('busy'); b.disabled = true; b.setAttribute('aria-label', 'Bezig met bijwerken'); Android.podRefresh(); }
window.onPodRefreshed = function(r){
  const b = $('#pc-refresh'); b.classList.remove('busy'); b.disabled = false; b.setAttribute('aria-label', 'Alle podcasts bijwerken');
  if (current === 'podcasts' || current === 'podlijst') { pcRenderSubs(); pcRenderNew(); } else if (typeof refreshPodTile === 'function') refreshPodTile();
};
function refreshPodTile(){
  const el = $('#tile-podcasts-sub'); if (!el) return;
  const n = rdJson(Android.podSubs(), []).reduce((a, s) => a + (+s.fresh || 0), 0);
  el.textContent = n ? tn(n, '{n} nieuwe aflevering', '{n} nieuwe afleveringen') : t('Zoeken, volgen en luisteren');
}

/* Zoeken en populair: 10 tegelijk */
let pcListN = PC_LIST_N, pcListAll = [];
function pcListMore(){ pcListN += PC_LIST_N; pcListShow(); }
function pcListShow(){
  const b = $('#pc-list-more'); b.hidden = pcListAll.length <= pcListN;
  const k = pcListAll === pcTop ? 't' : 's';
  $('#pc-list').innerHTML = pcRowList(pcListAll.slice(0, pcListN), k) || '<p class="note" style="padding:14px">' + (k === 't' ? 'Geen podcasts gevonden.' : 'Geen podcast gevonden.') + '</p>';
}
function pcRowList(list, kind){
  return list.map((p, i) => '<div class="srow"><button class="sbtn" onclick="pdOpenFrom(\'' + kind + '\',' + i + ')">' + pcArt(p.image) +
    '<span class="stxt"><b translate="no">' + esc(p.title) + '</b><small>' + esc([p.author, p.genre].filter(Boolean).join(' · ')) + '</small></span></button></div>').join('');
}
function pdOpenFrom(kind, i){ pcTabUser = true; const p = (kind === 't' ? pcTop : pcRes) || []; if (p[i]) pdOpen(p[i]); }
function pcShowTop(){
  $('#pc-list-label').textContent = 'Populair in Nederland';
  if (pcTop) { if (pcListAll !== pcTop) pcListN = PC_LIST_N; pcListAll = pcTop; pcListShow(); return; }
  $('#pc-list-more').hidden = true;
  $('#pc-list').innerHTML = '<p class="note wacht" style="padding:14px">Laden…</p>';
  if (pcTopLoading) return;
  pcTopLoading = true;
  Android.podTop();
}
window.onPodTop = function(r){
  pcTopLoading = false;
  if (r.error) { if (!$('#pc-q').value.trim()) $('#pc-list').innerHTML = '<p class="note" style="padding:14px">' + esc(r.error) + '. <a href="#" onclick="pcTop=null;pcShowTop();return false">Opnieuw</a></p>'; return; }
  pcTop = r.results || [];
  if (!$('#pc-q').value.trim()) pcShowTop();
};
function pcSearchSoon(){
  pcTabUser = true; // je bent aan het zoeken: bij terugkomen blijf je bij Ontdekken
  clearTimeout(pcSearchT);
  const q = $('#pc-q').value.trim();
  if (!q) { pcShowTop(); return; }
  pcSearchT = setTimeout(() => { $('#pc-list-label').textContent = 'Zoekresultaten'; $('#pc-list-more').hidden = true; $('#pc-list').innerHTML = '<p class="note wacht" style="padding:14px">Zoeken…</p>'; Android.podSearch(q); }, 500);
}
window.onPodSearch = function(r){
  if ((r.q || '') !== $('#pc-q').value.trim()) return; // verouderd antwoord
  if (r.error) { $('#pc-list').innerHTML = '<p class="note" style="padding:14px">' + esc(r.error) + '. <a href="#" onclick="pcSearchSoon();return false">Opnieuw</a></p>'; return; }
  pcRes = r.results || [];
  pcListAll = pcRes; pcListN = PC_LIST_N; pcListShow();
};

/* ---------- één podcast ----------
   Indeling: een compacte kop (hoesje, titel, maker, aantal), één rij knoppen (Volgen, Vanzelf downloaden, Over), dan meteen
   de afleveringen. Bijwerken staat in de balk; de rest (eigen instellingen, op startscherm, delen, ontvolgen) achter de
   schuifjes: Instellingen van deze podcast (podskip, 46c-podcast-overslaan.js). */
let pdSort = 'new', pdHide = false, pdSortZelf = false, pdRes = null, pdResHtml = '';
function pdOpen(p){
  pdPod = pcSlimPod(p); pdFeed = null; pdShown = 50; pdRes = null; pdNaar = '';
  show('podcast');
  // Volgorde en Verberg beluisterd zoals bij Instellingen van Podcasts → Weergave (46g-podcast-eigen.js)
  pdSortZelf = false; pdSort = typeof pwlVolg === 'function' ? pwlVolg(pdPod.id) : 'new'; pdSortShow();
  pdHide = typeof pwlCfg === 'function' && pwlCfg().verberg; $('#pd-hide').setAttribute('aria-pressed', pdHide ? 'true' : 'false');
  $('#pd-h1').textContent = p.title || 'Podcast';
  pcSetArt($('#pd-art'), p.image);
  $('#pd-title').textContent = p.title || '';
  $('#pd-author').textContent = p.author || '';
  $('#pd-meta').textContent = '';
  $('#pd-stale').style.display = 'none';
  pdSubBtn(rdJson(Android.podSubs(), []).some(s => s.feed === p.feed));
  pdResumeShow();
  pdTitleBar();
  pcListRole($('#pd-eps'), false);
  $('#pd-eps').innerHTML = '<p class="note wacht" style="padding:14px">Afleveringen laden…</p>';
  $('#pd-more').style.display = 'none';
  Android.podOpen(p.feed, false);
  pcStartPoll();
}
/* Snelkoppeling: tikken = meteen verder luisteren met deze podcast */
function pcPinPod(p){
  if (!p || !p.feed) return;
  const e = Android.shortcutPinPodcast(JSON.stringify(pcSlimPod(p)));
  toast(e || t('Bevestig op je startscherm om {naam} toe te voegen', { naam: p.title || t('de podcast') }));
}
function pdPin(){ pcPinPod(pdPod); }
function pdSubBtn(on){
  pdDlRow(on);
  const b = $('#pd-sub');
  b.innerHTML = uiIcon(on ? 'check' : 'plus') + '<span>' + t('Volgen') + '</span>'; // vaste naam; aan of uit zegt aria-pressed (en het vinkje)
  b.setAttribute('aria-pressed', on ? 'true' : 'false');
  b.classList.toggle('cta', !on);
  b.dataset.on = on ? '1' : '';
  if (current === 'podskip' && typeof pkRender === 'function') pkRender();
}
/* "64 afleveringen · nieuwste vandaag" */
function pdMeta(){
  const l = (pdFeed && pdFeed.items) || [];
  $('#pd-meta').textContent = l.length ? [tn(l.length, '{n} aflevering', '{n} afleveringen'), l[0].date ? t('nieuwste {datum}', { datum: pcDate(l[0].date) }) : ''].filter(Boolean).join(' · ') : '';
  if (typeof pkRcRegel === 'function') pkRcRegel();
}
window.onPodFeed = function(r){
  if (!pdPod || r.feedUrl !== pdPod.feed) return;
  if (r.error) { pcListRole($('#pd-eps'), false); $('#pd-eps').innerHTML = '<p class="note" style="padding:14px">' + esc(r.error) + '. <a href="#" onclick="Android.podOpen(pdPod.feed, true);return false">Opnieuw</a></p>'; return; }
  pdFeed = r;
  if (r.pod) {
    pdPod = Object.assign(pdPod, pcSlimPod(r.pod), { link: r.pod.link });
    $('#pd-h1').textContent = r.pod.title || 'Podcast';
    $('#pd-title').textContent = r.pod.title || '';
    $('#pd-author').textContent = r.pod.author || '';
    if (r.pod.image) pcSetArt($('#pd-art'), r.pod.image);
  }
  $('#pd-stale').style.display = r.stale ? 'block' : 'none';
  if (r.stale) $('#pd-stale').textContent = t('Bijwerken lukte niet ({fout}); je ziet de laatst bekende afleveringen.', { fout: t(r.stale) });
  if (!pdSortZelf && typeof pwlVolg === 'function' && pwlVolg(pdPod.id) !== pdSort) { pdSort = pwlVolg(pdPod.id); pdSortShow(); }
  pdMeta();
  pdSubBtn(!!r.subscribed);
  if (r.subscribed && r.pod) Android.podSeen(r.pod.id);
  pcDlRefresh(); pdRender();
  if (pdNaar) pdToon(pdNaar);
};
/** Een aflevering in het overzicht in beeld brengen en even laten oplichten. */
let pdFlitsKey = '', pdFlitsTot = 0;
function pdToon(key){
  pdNaar = '';
  let l = pdList(), i = l.findIndex(e => e.key === key);
  if (i < 0 && pdHide && pdFeed && (pdFeed.items || []).some(e => e.key === key)) { pdHideToggle(); l = pdList(); i = l.findIndex(e => e.key === key); } // beluisterd en verborgen: weer tonen
  if (i < 0) return;
  pdFlitsKey = key; pdFlitsTot = Date.now() + 1800; // ook na het verversen van de rij (pdRefreshRows)
  if (i >= pdShown) pdShown = i + 10;
  pdRender();
  const row = document.querySelector('#pd-eps .pcep[data-i="' + i + '"]'); if (!row) return;
  row.scrollIntoView({ block: 'center' });
  const b = row.querySelector('.pcepb'); if (b) b.focus({ preventScroll: true });
  setTimeout(() => { pdFlitsKey = ''; document.querySelectorAll('#pd-eps .pcep-hl').forEach(r => r.classList.remove('pcep-hl')); }, 1850);
}
function pdAbout(){
  const desc = pdFeed && pdFeed.pod && pdFeed.pod.desc;
  pcReadText(pdPod.title || 'Over deze podcast', desc);
}
/* De titel staat al groot in de kop; in de balk bovenaan pas als de kop uit beeld geschoven is */
function pdTitleBar(){
  const sec = $('#s-podcast'), head = sec && sec.querySelector('.pdhead'), bar = sec && sec.querySelector('.hrow');
  if (!head || !bar) return;
  const past = current === 'podcast' && head.getBoundingClientRect().bottom <= bar.getBoundingClientRect().bottom + 4;
  sec.classList.toggle('pd-titled', past);
  // Eén kop tegelijk voor de schermlezer (de titel in de kop is dan dé titel, niveau 1): de verborgen h1 in de balk niet; na scrollen is de titel in de kop gewone tekst
  // (niet verborgen: de focus kan er nog op staan)
  const h1 = $('#pd-h1'), tt = $('#pd-title');
  if (h1) { if (past || document.activeElement === h1) h1.removeAttribute('aria-hidden'); else h1.setAttribute('aria-hidden', 'true'); }
  if (tt) { if (past) { tt.removeAttribute('role'); tt.removeAttribute('aria-level'); } else { tt.setAttribute('role', 'heading'); tt.setAttribute('aria-level', '1'); } }
}
addEventListener('scroll', () => { if (current === 'podcast') pdTitleBar(); }, { passive: true });
function pdUpdate(){ if (!pdPod || !pdPod.feed) return; uiBezig(t('Afleveringen bijwerken…'), 'onPodFeed'); Android.podOpen(pdPod.feed, true); }
function pdSortToggle(){
  pdSort = pdSort === 'old' ? 'new' : 'old'; pdSortZelf = true; pdSortShow(); pdShown = 50; pdRender();
  if (pdPod && pdPod.id && typeof pwlOnthoud === 'function') pwlOnthoud(pdPod.id, pdSort);
}
function pdSortShow(){
  const b = $('#pd-sort'), tt = pdSort === 'old' ? 'Oudste eerst' : 'Nieuwste eerst';
  b.dataset.v = pdSort; b.querySelector('.lang').textContent = tt; b.querySelector('.kort').textContent = pdSort === 'old' ? 'Oudste' : 'Nieuwste';
  b.setAttribute('aria-label', t('Volgorde: {volgorde}', { volgorde: t(tt).toLowerCase() }));
}
function pdHideToggle(){ pdHide = !pdHide; $('#pd-hide').setAttribute('aria-pressed', pdHide ? 'true' : 'false'); pdRender(); }
function pdList(){
  let l = (pdFeed && pdFeed.items || []).slice();
  if (pdSort === 'old') l.reverse();
  if (pdHide) l = l.filter(e => !e.done);
  return l;
}
let pdRows = [], pdCurKey = null;
/* De regel onder de titel: datum · duur · nog te gaan · download */
function pdRowInfo(e){
  const d = +e.pd || (+e.dur || 0) * 1000, p = +e.pos || 0;
  return [pcDate(e.date), e.dur ? fmtMin(e.dur / 60) : '', e.done ? t('✓ beluisterd') : p > 0 && d > 0 ? t('nog {duur}', { duur: fmtMin((d - p) / 6e4) }) : '', pcDlTxt(pcDlMap[e.key])].filter(Boolean).join(' · ');
}
/* Wat speelt: de plek uit de speler (blijft kloppen als er later iets anders speelt) */
function pdSyncCur(e, cur){
  if (e.key !== cur) return false;
  if (pcSt.status === 'ended') { e.done = true; e.pos = 0; }
  else { e.pos = +pcSt.pos || 0; if (+pcSt.dur) e.pd = +pcSt.dur; if (e.pos > 0 && pcActive()) e.done = false; } // opnieuw aan het luisteren; gepauzeerd en net als beluisterd gemarkeerd: blijft beluisterd
  return true;
}
function pdRowHtml(e, i, cur){
  const isCur = pdSyncCur(e, cur);
  const d = +e.pd || (+e.dur || 0) * 1000, p = +e.pos || 0;
  const info = pdRowInfo(e);
  return '<div class="pcep' + (e.done ? ' done' : '') + (isCur ? ' cur' : '') + (e.key === pdFlitsKey && Date.now() < pdFlitsTot ? ' pcep-hl' : '') + '" role="listitem" data-i="' + i + '"><button class="pcepb" onclick="pdTik(' + i + ')">' +
    '<span class="pctxt"><b translate="no">' + esc(e.title) + '</b><small>' + esc(info) + '</small>' +
    (p > 0 && d > 0 && !e.done ? '<span class="pcprog"><i style="width:' + Math.min(100, p / d * 100).toFixed(1) + '%"></i></span>' : '') + '</span>' +
    pcPlayIc(isCur && pcActive() ? 'pause' : 'play') + '</button>' +
    '<button class="pcmore" onclick="pdEpMenu(' + i + ')" aria-label="' + t('Meer over {titel}', { titel: esc(e.title) }) + '">⋯</button></div>';
}
function pdRender(){
  if (!pdFeed) return;
  const cur = pcSt.ep && pcSt.ep.key, l = pdList();
  pdCurKey = cur;
  pdRows = l.slice(0, pdShown);
  pcListRole($('#pd-eps'), pdRows.length);
  $('#pd-eps').innerHTML = pdRows.map((e, i) => pdRowHtml(e, i, cur)).join('') ||
    '<p class="note" style="padding:14px">' + (pdHide ? 'Alles is beluisterd.' : 'Geen afleveringen gevonden.') + '</p>';
  $('#pd-more').style.display = l.length > pdShown ? 'block' : 'none';
  pdRes = pdFindResume(); pdResumeShow();
  pdTitleBar();
}
/* Bij het pollen alleen de rij van wat speelt (en wat net speelde) vervangen: de rest van de lijst blijft staan,
   zodat een tik of de focus van TalkBack niet verloren gaat. */
function pdRefreshRows(){
  if (!pdFeed) return;
  const cur = pcSt.ep && pcSt.ep.key, keys = [cur, pdCurKey].filter(Boolean);
  pdCurKey = cur;
  pdRows.forEach((e, i) => {
    if (keys.indexOf(e.key) < 0) return;
    const old = document.querySelector('#pd-eps .pcep[data-i="' + i + '"]'); if (!old) return;
    const act = document.activeElement, focusCls = act && old.contains(act) ? act.className : null;
    old.outerHTML = pdRowHtml(e, i, cur);
    if (focusCls) { const n = document.querySelector('#pd-eps .pcep[data-i="' + i + '"] .' + focusCls.split(' ')[0]); if (n) n.focus(); }
  });
}
/* Verder luisteren bij deze podcast: de laatst gestarte aflevering die nog niet af is, bovenaan en gemarkeerd.
   Wordt gekozen bij het laden van de lijst (niet bij elke tik), zodat de rij niet verspringt als je iets anders start. */
function pdFindResume(){
  if (!pdPod) return null;
  const mine = r => r && r.ep && r.pod && ((pdPod.id && r.pod.id === pdPod.id) || (pdPod.feed && r.pod.feed === pdPod.feed));
  const cur = pcSt.ep && pcSt.ep.key;
  const r = rdJson(Android.podContinue(), []).find(x => mine(x) && (+x.ep.pos > 0 || (x.ep.key === cur && pcSt.status !== 'ended')));
  if (!r) return null;
  const f = pdFeed && (pdFeed.items || []).find(e => e.key === r.ep.key); // met beschrijving en datum uit de feed
  if (f && f.done) return null;
  return Object.assign({}, f || {}, r.ep, { pos: +r.ep.pos || 0, pd: +r.ep.pd || (f && +f.pd) || 0, done: false });
}
function pdResumeShow(){
  const el = $('#pd-resume'); if (!el) return;
  const e = pdRes;
  if (!e || (pdSyncCur(e, pcSt.ep && pcSt.ep.key) && e.done)) { el.hidden = true; el.innerHTML = ''; pdResHtml = ''; return; }
  const isCur = !!(pcSt.ep && pcSt.ep.key === e.key);
  const d = +e.pd || (+e.dur || 0) * 1000, p = +e.pos || 0, left = d > 0 && p > 0 ? t('nog {duur}', { duur: fmtMin((d - p) / 6e4) }) : '';
  const html = '<div class="pcep resume"><button class="pcepb" onclick="pdResumePlay()">' +
    '<span class="pctxt"><span class="pclab">' + t(isCur && pcActive() ? 'Speelt nu' : 'Verder luisteren') + (left ? ' · ' + esc(left) : '') + '</span><b translate="no">' + esc(e.title) + '</b>' +
    (p > 0 && d > 0 ? '<span class="pcprog"><i style="width:' + Math.min(100, p / d * 100).toFixed(1) + '%"></i></span>' : '') + '</span>' +
    '<span class="pcplayi" aria-hidden="true">' + uiIcon(isCur && pcActive() ? 'pause' : 'play') + '</span></button>' +
    '<button class="pcmore" onclick="pdResumeMenu()" aria-label="' + t('Meer over {titel}', { titel: esc(e.title) }) + '">⋯</button></div>';
  el.hidden = false;
  if (html === pdResHtml) return;
  const act = document.activeElement, focusCls = act && el.contains(act) ? act.className.split(' ')[0] : null;
  el.innerHTML = html; pdResHtml = html;
  if (focusCls) { const n = el.querySelector('.' + focusCls); if (n) n.focus(); }
}
function pdResumePlay(){
  const e = pdRes; if (!e) return;
  if (pcSt.ep && pcSt.ep.key === e.key && pcSt.status !== 'ended') { pcPlayPause(); setTimeout(pdResumeShow, 320); return; }
  pcPlayEp(e, pdPod, false);
}
function pdResumeMenu(){ if (pdRes) pdEpMenuFor(pdRes); }
function pdMore(){ pdShown += 50; pdRender(); }
function pdTik(i){ const e = pdRows[i], pod = pdPod; if (e) pcTik(e, pod, () => pdSpeel(e, pod)); } // de aflevering zelf: de lijst kan intussen veranderen
function pdSpeel(e, pod){
  if (pcSt.ep && pcSt.ep.key === e.key) { pcPlayPause(); return; } // de rij volgt via pcPoll
  pcPlayEp(e, pod, !!e.done); // al beluisterd: weer vanaf het begin
}
/* Beluisterd (of niet): in de lijst en in de rij Verder luisteren */
function pdMarkPlayed(e, done){
  Android.podMarkPlayed(e.key, done);
  [e].concat((pdFeed && pdFeed.items || []).filter(x => x.key === e.key)).forEach(x => { x.done = done; x.pos = 0; });
  pdRender(); pcDlRefresh();
}
function pdEpMenu(i){ const e = pdRows[i]; if (e) pdEpMenuFor(e); }
function pdEpMenuFor(e){
  // Bovenaan tegels (beluisterd, gedownload; het menu blijft open met de nieuwe stand), daaronder de keuzes met een pictogram
  const acts = [{ tegels: [sheetSchakel(t('Beluisterd'), !!e.done, () => pdMarkPlayed(e, !e.done), 'check', false), pcDlTegel(e, pdPod)], opnieuw: () => pdEpMenuFor(e) },
    [e.pos > 0 && !e.done ? 'Verder luisteren' : 'Afspelen', () => pcPlayEp(e, pdPod, !!e.done), 'play']];
  if (e.pos > 0 && !e.done) acts.push(['Vanaf het begin', () => pcPlayEp(e, pdPod, true), 'rotate-left']);
  if (!(pcSt.ep && pcSt.ep.key === e.key)) acts.push(['Als volgende afspelen', () => plAddToQueue(e, pdPod, true), 'up'], ['Toevoegen aan Hierna', () => plAddToQueue(e, pdPod, false), 'plus']);
  pcDlWeg(e).forEach(a => acts.push(a));
  if (e.desc) acts.push(['Beschrijving', () => pcEpOpen(e, pdPod, () => pcPlayEp(e, pdPod, !!e.done)), 'info']);
  acts.push(['Delen', () => Android.podShare(e.title + ' · ' + (pdPod.title || ''), pdPod.link || e.url), 'share']);
  openSheet(e.title, [pcDate(e.date), e.dur ? fmtMin(e.dur / 60) : ''].filter(Boolean).join(' · '), acts);
}
function pdSubToggle(){
  if (!pdPod) return;
  if ($('#pd-sub').dataset.on) {
    askConfirm('Niet meer volgen?', t('"{titel}" verdwijnt uit Mijn podcasts. Waar je was in afleveringen blijft bewaard.', { titel: pdPod.title || t('Deze podcast') }), 'Niet meer volgen', () => { Android.podUnsubscribe(pdPod.id); pdSubBtn(false); });
    return;
  }
  const e = Android.podSubscribe(JSON.stringify(pdPod));
  if (e) { toast(e); return; }
  pdSubBtn(true); toast(t('✓ Je volgt nu {titel}', { titel: pdPod.title || t('deze podcast') }));
  if (pdPod.id) Android.podSeen(pdPod.id);
}

/* ---------- slaaptimer (gedeeld door Podcasts en Radio) ---------- */
let slTarget = 'pod';
function sleepState(){ return slTarget === 'pod' ? rdJson(Android.podState(), {}) : rdJson(Android.radioState(), {}); }
const SL_SNEL = [10, 15, 20, 30, 45, 60, 90, 120];
function sleepOpen(target){
  slTarget = target === 'radio' ? 'radio' : 'pod';
  const st = sleepState(), wacht = !st.sleepAt && !st.sleepEnd ? +st.sleepWacht || 0 : 0, active = !!(st.sleepAt || st.sleepEnd || wacht);
  // De standaardtijd uit Instellingen van Podcasts → Avond en slapen, anders de laatst gekozen tijd
  const std = typeof sleepStd === 'function' ? sleepStd() : 0;
  $('#sl-range').value = Math.max(1, Math.min(240, std || +store.get('sleepMin', 30) || 30));
  // Eén tik op een tijd start de timer meteen
  $('#sl-quick').innerHTML = SL_SNEL.map(m => '<button data-m="' + m + '" onclick="sleepKies(' + m + ')"' + (m === std ? ' class="std"' : '')
    + ' aria-label="' + esc(m === std ? t('{n} minuten (standaard)', { n: m }) : t('{n} minuten', { n: m })) + '"><b>' + m + '</b><small>' + (m === std ? esc(t('standaard')) : 'min') + '</small></button>').join('');
  $('#sl-end').style.display = slTarget === 'pod' && !st.sleepEnd && wacht !== -1 ? '' : 'none'; // loopt hij al tot het einde: dat staat in de stand
  $('#sl-nu').hidden = !active;
  $('#sl-state').textContent = st.sleepAt ? t('Stopt om {tijd} · nog {duur}', { tijd: fmtTime(st.sleepAt, { hour: '2-digit', minute: '2-digit' }), duur: fmtMin((st.sleepAt - Date.now()) / 6e4) })
    : st.sleepEnd ? t('Stopt aan het einde van deze aflevering')
    : wacht > 0 ? t('{duur}, begint als je afspeelt', { duur: fmtMin(wacht) }) : wacht === -1 ? t('Na de aflevering, begint als je afspeelt') : '';
  $('#sl-add').style.display = st.sleepAt || wacht > 0 ? '' : 'none';
  $('#sl-off').style.display = active ? '' : 'none';
  $('#sl-vraag').textContent = active ? t('Of stop na') : t(slTarget === 'pod' ? 'Stop de podcast na' : 'Stop de radio na');
  $('#sl-eigen').open = false;
  const d = rgParts(Date.now() + 60 * 6e4); // over een uur, in de app-zone
  $('#sl-time').value = String(d.hh).padStart(2, '0') + ':' + String(Math.floor(d.mm / 5) * 5).padStart(2, '0');
  sleepShow();
  sleepFadeToon();
  if (typeof sleepSlpToon === 'function') sleepSlpToon();
  sleepHerhaalToon(st, wacht);
  $('#sleepdlg').classList.add('on');
  dialogFocus.sync($('#sl-t')); // focus op de kop: één Enter mag niet meteen een timer starten
}
function sleepKies(m){ $('#sl-range').value = m; sleepStart(); }
/* Hoe lang het geluid aan het eind langzaam zachter wordt (podcast en radio; ook voor een timer die al loopt).
   Een oudere app zonder deze keuze: de regel blijft weg. */
/* Wat de geïnstalleerde app kent (de interface werkt zichzelf eerder bij dan de app): versie 1.210 nog zonder 20 s,
   met 1 minuut als standaard. */
function sleepFadeLijst(){
  const o = typeof Android.sleepFadeKeuzes === 'function' ? rdJson(Android.sleepFadeKeuzes(), null) : null;
  return o && Array.isArray(o.keuzes) && o.keuzes.length ? { keuzes: o.keuzes.map(Number), std: +o.standaard } : { keuzes: [0, 15, 30, 60, 120, 180], std: 60 };
}
function sleepFadeNaam(s, std){ return s === std ? t('{duur} (standaard)', { duur: sleepFadeTekst(s) }) : sleepFadeTekst(s); }
function sleepFadeTekst(s){ return s === 0 ? t('Uit') : s < 60 || s % 60 ? t('{n} seconden', { n: s }) : tn(s / 60, '1 minuut', '{n} minuten'); }
/* Kort, voor de rustige regel onderin het venster (past op één regel, ook op een klein scherm). De assistent noemt de
   standaard wel (sleepFadeNaam); de schermlezer krijgt de waarde voluit (aria-label). */
function sleepFadeKort(s){ return s === 0 ? t('Uit') : s < 60 || s % 60 ? t('{n} s', { n: s }) : t('{n} min', { n: s / 60 }); }
function sleepFadeToon(){
  const kan = typeof Android.sleepFade === 'function';
  $('#sl-fade-rij').hidden = !kan;
  if (!kan) return;
  $('#sl-fade-cast').hidden = !(typeof plCast === 'object' && plCast && plCast.active); // de Chromecast stopt meteen
  const nu = +Android.sleepFade();
  const l = sleepFadeLijst();
  $('#sl-fade').innerHTML = l.keuzes.map(s => '<option value="' + s + '"' + (s === nu ? ' selected' : '') + ' aria-label="' + esc(sleepFadeTekst(s)) + '">' + esc(sleepFadeKort(s)) + '</option>').join('');
}
function sleepFadeKies(v){
  if (!Android.sleepFadeSet(+v)) { toast(t('Dat kan niet')); sleepFadeToon(); return; }
  toast(+v ? t('Aan het eind {duur} langzaam zachter', { duur: sleepFadeTekst(+v) }) : t('Aan het eind niet zachter: meteen stoppen'));
}
function sleepDicht(){ $('#sleepdlg').classList.remove('on'); } // na een keuze die de timer zet
function sleepClose(){
  sleepDicht();
  // Herhalen aangezet maar geen timer gestart: niet blijven hangen voor een timer van later
  if (slTarget === 'pod' && typeof Android.podSleepHerhaal === 'function') {
    const st = sleepState();
    if (st.sleepHerhaal && !st.sleepAt && !(+st.sleepWacht > 0)) Android.podSleepHerhaal(false);
  }
}
/* Aflevering herhalen tot de timer afloopt (wens van Rene, 14-12-2026): alleen bij podcasts met een timer op tijd (bij
   "einde van deze aflevering" valt er niets te herhalen), niet op een Chromecast en niet met een oudere app. */
function sleepHerhaalToon(st, wacht){
  const rij = $('#sl-her-rij'); if (!rij) return;
  const cast = typeof plCast === 'object' && plCast && plCast.active;
  rij.hidden = slTarget !== 'pod' || typeof Android.podSleepHerhaal !== 'function' || !!cast || !!st.sleepEnd || wacht === -1;
  $('#sl-her').checked = !rij.hidden && !!st.sleepHerhaal;
}
function sleepHerhaalKies(aan){
  const e = Android.podSleepHerhaal(!!aan);
  if (e) { toast(e); $('#sl-her').checked = false; return; }
  const st = sleepState();
  if (aan) toast(st.sleepAt || +st.sleepWacht > 0 ? t('Deze aflevering begint opnieuw tot de timer afloopt') : t('Kies nu hoe lang de timer loopt'));
  pcPoll(true);
}
function sleepShow(){
  const m = +$('#sl-range').value;
  $('#sl-min').textContent = m;
}
function sleepStep(d){ $('#sl-range').value = Math.max(1, Math.min(240, +$('#sl-range').value + d)); sleepShow(); }
/* Wacht de podcasttimer tot er iets speelt (gezet terwijl er nog niets speelde)? */
function sleepWacht(){ return slTarget === 'pod' ? +sleepState().sleepWacht || 0 : 0; }
function sleepApply(m){
  if (slTarget === 'pod') { const e = Android.podSleep(m); if (e) { toast(e); return false; } } else Android.radioSleep(m);
  if (slTarget === 'pod') pcPoll(true); // meteen zichtbaar onder het maantje (ook als hij wacht tot er iets speelt)
  setTimeout(() => { if (slTarget === 'pod') pcPoll(true); else if (typeof rdPollOnce === 'function') rdPollOnce(); }, 250);
  return true;
}
function sleepStart(){
  const m = +$('#sl-range').value;
  store.set('sleepMin', m);
  sleepDicht();
  if (sleepApply(m)) toast(sleepWacht() ? t('Slaaptimer: {duur}, begint als je afspeelt', { duur: fmtMin(m) }) : t('Slaaptimer: stopt over {duur}', { duur: fmtMin(m) }));
}
function sleepEnd(){ if (slTarget !== 'pod') return; sleepDicht(); if (sleepApply(-1)) toast(sleepWacht() ? t('Slaaptimer: na de aflevering, begint als je afspeelt') : 'Slaaptimer: stopt aan het einde van deze aflevering'); }
function sleepAt(){
  const v = /^(\d{1,2}):(\d{2})$/.exec($('#sl-time').value || '');
  if (!v) { toast('Kies een tijd'); return; }
  // Wandklok in de app-zone: de eerstvolgende keer dat het die tijd is
  const when = new Date(rgNextAt(v[1].padStart(2, '0') + ':' + v[2], Date.now()));
  const m = Math.max(1, Math.ceil((when.getTime() - Date.now()) / 6e4));
  sleepDicht();
  if (sleepApply(m)) toast(sleepWacht() ? t('Slaaptimer: {duur}, begint als je afspeelt', { duur: fmtMin(m) }) : t('Slaaptimer: stopt om {tijd}', { tijd: fmtTime(when, { hour: '2-digit', minute: '2-digit' }) }));
}
function sleepAdd(n){
  const st = sleepState();
  sleepDicht();
  if (slTarget === 'pod') { const e = Android.podSleepAdd(n); if (e) { toast(e); return; } }
  else Android.radioSleep(Math.max(1, Math.ceil(((st.sleepAt || Date.now()) - Date.now()) / 6e4)) + n);
  toast(t('Slaaptimer: {n} minuten erbij', { n }));
  setTimeout(() => { if (slTarget === 'pod') pcPoll(true); else if (typeof rdPollOnce === 'function') rdPollOnce(); }, 250);
}
function sleepOff(){
  const st = sleepState();
  if (st.sleepAt || st.sleepEnd || +st.sleepWacht) { sleepApply(0); toast('Slaaptimer uit'); }
  sleepClose();
}
