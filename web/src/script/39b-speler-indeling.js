/* ---------- Speler indelen (wens van Rene, 22-12-2026) ----------
   De podcastspeler zelf indelen, in de speler zelf: knoppen slepen tussen de hoofdrij, de rij eronder en een extra rij, of
   eruit; hoes, titel, tijdbalk, rijen en volume omhoog, omlaag of weg; de hoes, de knoppen en de hoofdrij groter of anders
   uitgelijnd; en een paar voorbeelden. Slepen hoeft niet: tik een knop of onderdeel aan en gebruik de knoppen onderin.
   Elke wijziging geldt meteen (Ongedaan maken staat bovenin). De radio houdt de vaste indeling (PI_STD).
   Bewaard in store spelerIndeling (gaat mee in backups); piSchoon maakt van alles weer een geldige indeling. */
const PI_RIJEN = ['ctl', 'opts', 'extra'], PI_MAX = 5, PI_HOUD = 400; // vijf naast elkaar past ook op een smal scherm
const PI_EL = { back: 'pl-back', prev: 'pl-prev', pp: 'pl-pp', next: 'pl-next', fwd: 'pl-fwd', out: 'pl-out', speed: 'pl-speed', herhaal: 'pl-herhaal', golive: 'pl-golive', stop: 'pl-stop', sleep: 'pl-sleep',
  avond: 'pl-avond', bellen: 'pl-bellen', zweef: 'pl-zweef', begin: 'pl-begin', lees: 'pl-lees', deel: 'pl-deel' };
const PI_BLOK = { hoes: '#pl-cover', titel: '.pl-meta', plek: '#pl-seekwrap', ctl: '.pl-ctl', opts: '#pl-opts', extra: '#pl-extra', volume: '#pl-volwrap', over: '#pl-about', hierna: '.pl-queue' };
const PI_VAST = ['hoes', 'titel', 'plek', 'ctl', 'opts', 'extra', 'volume'], PI_ONDER = ['over', 'hierna'];
const PI_KEUS = { hoes: ['vol', 'klein'], titel: ['links', 'midden'], maat: ['gewoon', 'groot'], plaats: ['gespreid', 'links', 'midden', 'rechts'], tekst: ['aan', 'uit'] };
const PI_STD = { rijen: { ctl: ['back', 'prev', 'pp', 'next', 'fwd'], opts: ['out', 'speed', 'herhaal', 'stop', 'sleep'], extra: [] }, blok: PI_VAST, onder: PI_ONDER, weg: [], kies: { hoes: 'vol', titel: 'links', maat: 'gewoon', plaats: 'gespreid', tekst: 'aan' } };
let piAan = false, piLos = false, piSig = '', piTab = 'knop', piSel = null, piTerugLijst = [], piSleep = null, piKlikWeg = 0;

/* ---------- de indeling (zuiver) ---------- */
/** Een geldige indeling: alleen bekende knoppen, elk één keer, hooguit PI_MAX per rij, en ▶ altijd erin. */
function piSchoon(o){
  o = o && typeof o === 'object' ? o : {};
  const gehad = new Set(), r = o.rijen && typeof o.rijen === 'object' && PI_RIJEN.some(k => Array.isArray(o.rijen[k])) ? o.rijen : null, rijen = {};
  PI_RIJEN.forEach(k => { rijen[k] = (r ? (Array.isArray(r[k]) ? r[k] : []) : PI_STD.rijen[k]).filter(id => typeof id === 'string' && Object.prototype.hasOwnProperty.call(PI_EL, id) && id !== 'golive' && !gehad.has(id) && gehad.add(id)).slice(0, PI_MAX); });
  if (!PI_RIJEN.some(k => rijen[k].includes('pp'))) { const l = rijen.ctl; if (l.length >= PI_MAX) l.pop(); l.splice(Math.ceil(l.length / 2), 0, 'pp'); }
  const volg = (l, alle) => { const u = (Array.isArray(l) ? l : []).filter((x, i, a) => alle.includes(x) && a.indexOf(x) === i); alle.forEach(x => { if (!u.includes(x)) u.push(x); }); return u; };
  const kies = {}; Object.keys(PI_KEUS).forEach(k => { const v = o.kies && o.kies[k]; kies[k] = PI_KEUS[k].includes(v) ? v : PI_STD.kies[k]; });
  return { rijen, blok: volg(o.blok, PI_VAST), onder: volg(o.onder, PI_ONDER), weg: PI_VAST.concat(PI_ONDER).filter(x => !PI_RIJEN.includes(x) && Array.isArray(o.weg) && o.weg.includes(x)), kies };
}
function piCfg(){ return piSchoon(store.get('spelerIndeling', null)); }
function piIsStd(c){ return JSON.stringify(c) === JSON.stringify(piSchoon(null)); }
function piWaar(c, id){ for (const rij of PI_RIJEN) { const i = c.rijen[rij].indexOf(id); if (i >= 0) return { rij, i }; } return null; }
/** Knop id naar plek pos van een rij (null = eruit). Is die rij vol, dan wisselt hij met de knop die daar staat (nooit ▶ eruit).
    Geeft de nieuwe indeling, of null als het niet kan. */
function piZet(c, id, rij, pos){
  c = piSchoon(c); const was = piWaar(c, id);
  if (!rij) { if (id === 'pp' || !was) return null; c.rijen[was.rij].splice(was.i, 1); return c; }
  const l = c.rijen[rij];
  if (was) c.rijen[was.rij].splice(was.i, 1);
  if (l.length >= PI_MAX) {
    let k = Math.max(0, Math.min(pos, l.length - 1));
    if (!was && l[k] === 'pp') k = k + 1 < l.length ? k + 1 : k - 1; // ▶ kan er niet uit
    const uit = l[k]; l[k] = id;
    if (was) c.rijen[was.rij].splice(was.i, 0, uit);
  } else l.splice(Math.max(0, Math.min(pos, l.length)), 0, id);
  return c;
}
/** Onderdeel een plek omhoog (-1) of omlaag (1); wat verborgen is wordt overgeslagen. */
function piSchuif(c, id, dir){
  c = piSchoon(c); const l = PI_ONDER.includes(id) ? c.onder : c.blok, i = l.indexOf(id);
  let j = i + dir; while (l[j] && !piZichtbaar(c, l[j])) j += dir;
  if (i < 0 || !l[j]) return null;
  l.splice(i, 1); l.splice(j, 0, id); return c;
}
function piZichtbaar(c, id){ return !c.weg.includes(id); }

/* ---------- namen ---------- */
function piNaam(id){
  const sp = pcSpoel();
  return ({ back: () => tn(sp.terug, '{n} seconde terug', '{n} seconden terug'), fwd: () => tn(sp.vooruit, '{n} seconde vooruit', '{n} seconden vooruit'), prev: () => t('Vorige aflevering'), next: () => t('Volgende aflevering'), pp: () => t('Afspelen en pauze'),
    out: () => t('Waar speelt het'), speed: () => t('Snelheid'), herhaal: () => t('Herhalen'), stop: () => t('Stop'), sleep: () => t('Slaaptimer'), avond: () => t('Avondmodus'), bellen: () => t('Doorspelen bij bellen'),
    zweef: () => t('Zwevende speler'), begin: () => t('Vanaf het begin'), lees: () => t('Beschrijving'), deel: () => t('Delen'),
    hoes: () => t('Hoes'), titel: () => t('Titel'), plek: () => t('Tijdbalk'), ctl: () => t('Hoofdrij'), opts: () => t('Tweede rij'), extra: () => t('Extra rij'), volume: () => t('Volume'), over: () => t('Over deze aflevering'), hierna: () => t('Hierna') }[id] || (() => id))();
}
/** Kort, voor onder een spoelknop of ⏮ ⏭ ▶ in de tweede of extra rij. */
function piKort(id){ const sp = pcSpoel(); return id === 'back' ? t('{n} s terug', { n: sp.terug }) : id === 'fwd' ? t('{n} s vooruit', { n: sp.vooruit }) : id === 'prev' ? t('Vorige') : id === 'next' ? t('Volgende') : ''; }
const PI_KIES_NAAM = () => ({ hoes: [t('Hoes'), { vol: t('Vullend'), klein: t('Klein') }], titel: [t('Titel'), { links: t('Links'), midden: t('In het midden') }], maat: [t('Hoofdknoppen'), { gewoon: t('Gewoon'), groot: t('Groot') }],
  plaats: [t('Hoofdrij'), { gespreid: t('Verdeeld'), links: t('Links'), midden: t('In het midden'), rechts: t('Rechts') }], tekst: [t('Knoptekst'), { aan: t('Aan'), uit: t('Uit') }] });
const PI_VOORBEELD = () => [
  { id: 'std', naam: t('Standaard'), uitleg: t('Zoals de speler altijd was'), c: {} },
  { id: 'eenvoudig', naam: t('Eenvoudig'), uitleg: t('Alleen spoelen en afspelen, met grote knoppen'), c: { rijen: { ctl: ['back', 'pp', 'fwd'], opts: ['speed', 'sleep'], extra: [] }, weg: ['volume'], kies: { maat: 'groot', plaats: 'midden', titel: 'midden' } } },
  { id: 'duim', naam: t('Met één hand'), uitleg: t('De belangrijkste knoppen rechts, bij je duim'), c: { rijen: { ctl: ['back', 'fwd', 'pp'], opts: ['prev', 'next', 'out', 'speed', 'sleep'], extra: [] }, kies: { maat: 'groot', plaats: 'rechts' } } },
  { id: 'alles', naam: t('Alles in beeld'), uitleg: t('Een extra rij knoppen'), c: { rijen: { ctl: PI_STD.rijen.ctl, opts: PI_STD.rijen.opts, extra: ['avond', 'bellen', 'zweef', 'begin', 'lees'].filter(piKan) } } }];
/** Kan deze app het (een oudere app, de Play-versie)? Zo niet, dan staat de knop niet bij de losse knoppen en de voorbeelden. */
function piKan(id){
  if (id === 'avond') { const s = plAvmStand(); return !!s && s.kan !== false; }
  return id === 'bellen' ? belKan() : id === 'herhaal' ? typeof Android.podHerhaal === 'function' : true;
}
/** Kort voor de rij op Instellingen van Podcasts. */
function piSamen(){ const c = piCfg(); if (piIsStd(c)) return t('Standaard'); const n = PI_RIJEN.reduce((s, r) => s + c.rijen[r].length, 0); return t('Eigen indeling') + ' · ' + tn(n, 'één knop', '{n} knoppen'); }

/* ---------- de indeling op de speler zetten ---------- */
/** De knoppen die niet in de vaste indeling zitten: [functie, pictogram, korte tekst, volledige naam, aan/uit]. */
const PI_NIEUW = () => ({ avond: [piAvond, 'bed', t('Avond'), t('Avondmodus'), 1], bellen: [piBellen, 'phone', t('Bij bellen'), t('Doorspelen bij bellen'), 0], zweef: [piZweef, 'smartphone', t('Zwevend'), t('Zwevende speler'), 1],
  begin: [piBegin, 'rotate-left', t('Begin'), t('Begin'), 0], lees: [plReadEp, 'document', t('Info'), t('Info over deze aflevering'), 0], deel: [piDeel, 'share', t('Delen'), t('Delen'), 0] });
/** Het element van een knop; een extra knop wordt pas gemaakt als hij nodig is (scheelt elementen bij het starten). */
function piEl(id){
  let b = document.getElementById(PI_EL[id]); if (b) return b;
  const [doe, icoon, kort, naam, schakel] = PI_NIEUW()[id];
  b = document.createElement('button'); b.className = 'pl-opt'; b.id = PI_EL[id]; b.dataset.icon = icoon; b.setAttribute('aria-label', naam);
  if (schakel) b.setAttribute('aria-pressed', 'false');
  const s = document.createElement('span'); s.className = 'pl-optl'; s.textContent = kort; b.appendChild(s);
  b.addEventListener('click', () => doe()); $('#pl-reserve').appendChild(b);
  return b;
}
function piPas(m){
  const eigen = m.src === 'podcast', c = eigen ? piCfg() : piSchoon(null), sig = eigen + JSON.stringify(c);
  if (sig === piSig) return;
  piSig = sig;
  const nu = document.activeElement, main = $('#pl-main'), scroll = $('#pl-scroll'), reserve = $('#pl-reserve');
  const inRij = new Set();
  PI_RIJEN.forEach(rij => {
    const box = $(PI_BLOK[rij]), ids = c.rijen[rij].slice();
    if (!eigen && rij === 'opts') ids.splice(ids.indexOf('stop'), 0, 'golive'); // alleen bij de radio
    ids.forEach(id => { inRij.add(id); box.appendChild(piEl(id)); });
    box.classList.toggle('pi-leeg', !ids.length);
  });
  Object.keys(PI_EL).forEach(id => { const b = !inRij.has(id) && document.getElementById(PI_EL[id]); if (b) reserve.appendChild(b); });
  c.blok.forEach(id => { main.appendChild($(PI_BLOK[id])); if (id === 'plek') main.appendChild($('#pl-livebadge')); });
  c.onder.forEach(id => scroll.appendChild($(PI_BLOK[id])));
  PI_VAST.concat(PI_ONDER).forEach(id => $(PI_BLOK[id]).classList.toggle(id === 'plek' ? 'pi-zonder' : 'pi-weg', c.weg.includes(id))); // zonder tijdbalk blijft de stand (laden, fout) te zien
  const p = $('#player');
  Object.keys(PI_KEUS).forEach(k => { p.dataset['pi' + k[0].toUpperCase() + k.slice(1)] = c.kies[k]; });
  p.classList.toggle('pi-kort', c.weg.includes('hoes') || c.kies.hoes === 'klein'); // de hoes vult het scherm niet: Hierna sluit meteen aan
  if (nu && nu !== document.activeElement && p.contains(nu) && nu.offsetParent) nu.focus({ preventScroll: true });
}
/** De stand van de knoppen die alleen in een eigen indeling staan (elke seconde, dus alleen wat er staat). */
let piZweefStand = null, piZweefT = 0;
function piKnoppen(m){
  if (m.src !== 'podcast') return;
  ['back', 'prev', 'next', 'fwd'].forEach(id => { const el = piEl(id), k = piKort(id); if (el.dataset.kort !== k) el.dataset.kort = k; });
  const staat = id => { const b = document.getElementById(PI_EL[id]); return !!b && !!b.closest('#pl-main'); };
  const zet = (id, aan, kan) => { const b = piEl(id); b.classList.toggle('on', !!aan); if (b.hasAttribute('aria-pressed')) b.setAttribute('aria-pressed', aan ? 'true' : 'false'); b.disabled = !kan && !piAan; };
  if (staat('avond')) { const s = plAvmStand(); zet('avond', s && s.aan, !!s && s.kan !== false && !m.cast); }
  if (staat('bellen')) { zet('bellen', belAan(), belKan()); const n = t('Doorspelen bij bellen') + ': ' + belSamen(), b = piEl('bellen'); if (b.getAttribute('aria-label') !== n) b.setAttribute('aria-label', n); }
  if (staat('zweef')) { if (!piZweefStand || Date.now() - piZweefT > 3000) { piZweefStand = rdJson(Android.floatState(), {}); piZweefT = Date.now(); } zet('zweef', piZweefStand.on && piZweefStand.allowed, true); }
  if (staat('begin')) zet('begin', false, m.voorbeeld || (m.dur > 0 && !m.cast));
  if (staat('lees')) zet('lees', false, !!m.ep);
  if (staat('deel')) zet('deel', false, !!m.ep);
}
function piAvond(){ const s = plAvmStand(true); if (s) avondZet(!s.aan); }
function piBellen(){ belBlad(); }
function piZweef(){ const f = rdJson(Android.floatState(), {}); plFloat(!(f.on && f.allowed)); piZweefStand = null; plRender(); }
function piBegin(){ const m = plModel(); if (!m) return; if (m.voorbeeld) { plVbSpeel(true); return; } Android.podSeek(0); pcSt.pos = 0; plRender(); }
function piDeel(){ const m = plModel(), e = m && m.ep, p = (m && m.pod) || {}; if (e) Android.podShare(e.title + (p.title ? ' · ' + p.title : ''), p.link || e.url); }

/* ---------- de bewerkstand ---------- */
function piMenuAct(){ return [t('Speler indelen'), () => piOpen(), 'edit']; }
/** De speler tijdens het indelen: wat er speelt (of klaarstaat), anders een voorbeeld. Altijd met alle knoppen te zien. */
function piModel(){
  const echt = plVb && plIsOpen ? plVbModel() : plEcht();
  const m = echt && echt.src === 'podcast' ? echt : { src: 'podcast', key: 'pi-voorbeeld', title: t('Voorbeeld van een aflevering'), sub: t('Naam van de podcast'), kind: 'Podcast', from: 'Podcast', art: '', ini: '🎧', pos: 754000, dur: 2700000, speed: 1, desc: '', ep: null, pod: null };
  return Object.assign({}, m, { status: m.playing ? 'playing' : 'paused', cast: '', voorbeeld: false, buffering: false, error: '' });
}
function piOpen(){
  if (piAan) return;
  if (typeof tsVerborgen === 'function' && tsVerborgen('podcasts')) { tsDaarna('podcasts', piOpen); return; }
  piLos = !plIsOpen; piAan = true; piSel = null; piTab = 'knop'; piTerugLijst = []; piSig = '';
  piBouw();
  $('#player').classList.add('pi-bewerk'); $('#player').setAttribute('aria-labelledby', 'pi-kop');
  if (plIsOpen) { $('#pl-scroll').scrollTop = 0; plRender(); setTimeout(plFocus, 30); } else plOpen();
  piTeken();
}
/** Uit de bewerkstand (de wijzigingen gelden al). Van Instellingen: ook de speler dicht. */
function piKlaar(){
  if (!piAan) return;
  if (piLos) { plClose(); if (current === 'podset') { psRender(); const r = $('#ps-r-indeling'); if (r) r.focus({ preventScroll: true }); } return; }
  piStop(); plQueueSig = ''; plDescSig = null; $('#pl-scroll').scrollTop = 0; plRender(); setTimeout(plFocus, 30);
}
function piStop(){ piLosLaten(); piAan = false; piSel = null; piSig = ''; piTerugLijst = []; $('#player').classList.remove('pi-bewerk', 'pi-knop', 'pi-blok'); $('#player').setAttribute('aria-labelledby', 'pl-title'); piMerk(); }
function piTerug(){ if (!piAan) return false; if (piSel) { piKies(null); return true; } piKlaar(); return true; }

/** Een wijziging bewaren en tonen; de vorige indeling voor Ongedaan maken. */
function piBewaar(c, zonderTerug){
  if (!c) return false;
  c = piSchoon(c); const voor = piCfg();
  if (JSON.stringify(c) === JSON.stringify(voor)) return false;
  if (!zonderTerug) { piTerugLijst.push(voor); if (piTerugLijst.length > 50) piTerugLijst.shift(); }
  store.set('spelerIndeling', piIsStd(c) ? null : Object.assign({ v: 1 }, c));
  plRender(); piTeken();
  return true;
}
function piOngedaan(){ const c = piTerugLijst.pop(); if (!c) return; if (piSel && (piSel.soort === 'knop' ? !piWaar(c, piSel.id) : c.weg.includes(piSel.id))) piSel = null; piBewaar(c, true); piTeken(); }
function piKies(sel){ piSel = sel; piTeken(); }
function piTabNaar(tab){ piTab = tab; piSel = null; piTeken(); }

/** De balk bovenin en het paneel onderin, pas bij het eerste gebruik. */
function piBouw(){
  if ($('#pi-top')) return;
  const p = $('#player'), top = document.createElement('div'), paneel = document.createElement('div');
  top.id = 'pi-top'; paneel.id = 'pi-paneel';
  const stand = document.createElement('p'); stand.id = 'pi-stand'; stand.className = 'sr-only'; stand.setAttribute('role', 'status');
  p.insertBefore(top, p.firstChild); p.appendChild(paneel); p.appendChild(stand);
  p.addEventListener('click', piKlik, true);
  p.addEventListener('pointerdown', piPak, true);
  ['input', 'change'].forEach(ev => p.addEventListener(ev, e => { if (piAan && e.target.closest('#pl-scroll')) e.stopPropagation(); }, true));
  p.addEventListener('keydown', e => { if (piAan && e.target.matches('#pl-scroll input') && e.key !== 'Tab') { e.preventDefault(); e.stopPropagation(); } }, true);
  paneel.addEventListener('keydown', e => { // de tabbladen met de pijltjes
    if (!e.target.matches('[role=tab]')) return;
    const T = ['knop', 'blok', 'vb'], i = T.indexOf(piTab), n = { ArrowRight: (i + 1) % 3, ArrowLeft: (i + 2) % 3, Home: 0, End: 2 }[e.key];
    if (n === undefined) return;
    e.preventDefault(); piTabNaar(T[n]); $('#pi-t-' + T[n]).focus({ preventScroll: true });
  });
  p.addEventListener('touchmove', e => { if (piSleep && piSleep.op && e.cancelable) e.preventDefault(); }, { passive: false }); // een vastgehouden onderdeel: slepen, niet scrollen
  p.addEventListener('contextmenu', e => { if (piAan) e.preventDefault(); });
  addEventListener('pointermove', piBeweeg); addEventListener('pointerup', piLaat); addEventListener('pointercancel', piLosLaten);
  document.addEventListener('visibilitychange', () => { if (document.hidden) piLosLaten(); });
}
function piIcoon(id){ const el = piEl(id); return id === 'pp' ? PL_IC.play : id === 'prev' || id === 'next' ? PL_IC[id] : id === 'back' || id === 'fwd' ? PL_IC[id](id === 'back' ? pcSpoel().terug : pcSpoel().vooruit) : id === 'speed' ? '<b translate="no">1×</b>' : uiIcon(el.dataset.icon); }
/** Wat er gekozen is en waar het staat, voor de schermlezer. */
function piStand(c){
  if (!piSel) return '';
  const w = piSel.soort === 'knop' ? piWaar(c, piSel.id) : null;
  return w ? t('{wat}: {rij}, plek {n} van {van}', { wat: piNaam(piSel.id), rij: piNaam(w.rij), n: w.i + 1, van: c.rijen[w.rij].length }) : piNaam(piSel.id);
}
function piTeken(){
  if (!piAan) return;
  const c = piCfg(), p = $('#player'), focus = document.activeElement && document.activeElement.dataset ? document.activeElement.dataset.pi : '';
  p.classList.toggle('pi-knop', piTab === 'knop'); p.classList.toggle('pi-blok', piTab === 'blok');
  const knop = (doe, tekst, icoon, uit) => '<button class="pi-doe" data-pi="' + doe + '"' + (icoon ? ' data-icon="' + icoon + '"' : '') + (uit ? ' disabled' : '') + '>' + esc(tekst) + '</button>';
  $('#pi-top').innerHTML = '<h2 id="pi-kop" tabindex="-1">' + esc(t('Speler indelen')) + '</h2>' +
    '<button class="pl-ic" data-pi="terug" data-icon="rotate-left" aria-label="' + esc(t('Ongedaan maken')) + '"' + (piTerugLijst.length ? '' : ' disabled') + '></button><button class="pi-klaar" data-pi="klaar">' + esc(t('Klaar')) + '</button>';
  const tabs = [['knop', t('Knoppen')], ['blok', t('Onderdelen')], ['vb', t('Voorbeelden')]];
  let h = '';
  const kiezer = ks => { const N = PI_KIES_NAAM(); return '<div class="pi-keuzes drie">' + ks.map(k => '<button class="pi-keuze" data-pi="keus:' + k + '"><small>' + esc(N[k][0]) + '</small><b>' + esc(N[k][1][c.kies[k]]) + '</b></button>').join('') + '</div>'; };
  if (piSel) {
    const id = piSel.id;
    h = '<div class="pi-selkop"><b>' + esc(piNaam(id)) + '</b><button class="pl-ic" data-pi="niets" data-icon="close" aria-label="' + esc(t('Niets kiezen')) + '"></button></div><div class="pi-knoppen">';
    if (piSel.soort === 'knop') {
      const w = piWaar(c, id), r = PI_RIJEN.indexOf(w.rij);
      h += knop('links', t('Links'), 'left', w.i === 0) + knop('rechts', t('Rechts'), 'right', w.i === c.rijen[w.rij].length - 1) + knop('op', t('Rij omhoog'), 'up', !piRijNaast(c, r, -1)) + knop('neer', t('Rij omlaag'), 'down', !piRijNaast(c, r, 1)) + (id === 'pp' ? '' : knop('weg', t('Weghalen'), 'close'));
    } else {
      const ks = { hoes: ['hoes'], titel: ['titel'], ctl: ['maat', 'plaats'], opts: ['tekst'], extra: ['tekst'] }[id];
      h += knop('hoger', t('Omhoog'), 'up', !piSchuif(c, id, -1)) + knop('lager', t('Omlaag'), 'down', !piSchuif(c, id, 1)) + (PI_RIJEN.includes(id) ? '' : knop('blokweg', t('Verbergen'), 'close'));
      if (ks) h += '</div><div>' + kiezer(ks);
    }
    h += '</div>';
  } else if (piTab === 'knop') {
    const los = Object.keys(PI_EL).filter(id => id !== 'golive' && !piWaar(c, id) && piKan(id));
    h = '<p>' + esc(t('Sleep een knop naar een andere plek, of hierheen om hem weg te halen. Tikken kan ook.')) + '</p><div class="' + (los.length ? 'pi-lade' : 'pi-la') + '">' + (los.map(id => '<button class="pi-chip" data-pi="erbij:' + id + '" data-piknop="' + id + '"><span class="pi-ic" aria-hidden="true">' + piIcoon(id) + '</span>' + esc(piNaam(id)) + '</button>').join('') || '<span class="pi-stil">' + esc(t('Alle knoppen staan in de speler.')) + '</span>') + '</div>';
  } else if (piTab === 'blok') {
    h = '<p>' + esc(t('Tik een onderdeel aan, of houd het vast en sleep.')) + '</p><div class="pi-lade een">' + c.weg.concat(c.blok, c.onder).filter((id, i, a) => a.indexOf(id) === i).map(id => { const uit = c.weg.includes(id); return '<button class="pi-chip" data-weg="' + (uit ? 1 : 0) + '" data-pi="' + (uit ? 'toon:' : 'kies:') + id + '"' + (uit ? ' aria-label="' + esc(t('{wat} weer tonen', { wat: piNaam(id) })) + '"' : '') + '>' + (uit ? '<span class="pi-ic" aria-hidden="true">' + uiIcon('plus') + '</span>' : '') + esc(piNaam(id)) + '</button>'; }).join('') + '</div>' + kiezer(Object.keys(PI_KEUS));
  } else {
    const nu = JSON.stringify(c);
    h = '<div class="pi-keuzes">' + PI_VOORBEELD().map(v => { const aan = JSON.stringify(piSchoon(v.c)) === nu; return '<button class="pi-keuze' + (aan ? ' on' : '') + '" data-pi="vb:' + v.id + '" aria-pressed="' + aan + '"><b>' + esc(v.naam) + '</b><small>' + esc(v.uitleg) + '</small></button>'; }).join('') + '</div>';
  }
  const lade = $('.pi-lade'), opzij = lade ? lade.scrollLeft : 0;
  $('#pi-paneel').innerHTML = '<div class="pi-tabs" role="tablist" aria-label="' + esc(t('Speler indelen')) + '">' + tabs.map(([k, n]) => '<button role="tab" id="pi-t-' + k + '" data-pi="tab:' + k + '" aria-controls="pi-inhoud" aria-selected="' + (k === piTab) + '" tabindex="' + (k === piTab ? 0 : -1) + '">' + esc(n) + '</button>').join('') + '</div>' +
    '<div id="pi-inhoud" role="tabpanel" aria-labelledby="pi-t-' + piTab + '">' + h + '</div>';
  if (opzij && $('.pi-lade')) $('.pi-lade').scrollLeft = opzij;
  piMerk();
  const stand = piStand(c); if ($('#pi-stand').textContent !== stand) $('#pi-stand').textContent = stand;
  if (focus) { const all = [...p.querySelectorAll('#pi-top [data-pi], #pi-paneel [data-pi]')], f = all.find(e => e.dataset.pi === focus && !e.disabled) || (piSel ? all.find(e => e.closest('.pi-knoppen') && !e.disabled) : $('#pi-t-' + piTab)); if (f) f.focus({ preventScroll: true }); }
}
/** Wat gekozen is krijgt een rand in de speler; lege extra rij en onderdelen krijgen hun naam. */
function piMerk(){
  document.querySelectorAll('#pl-scroll .pi-gekozen').forEach(e => e.classList.remove('pi-gekozen'));
  Object.keys(PI_BLOK).forEach(id => { const e = $(PI_BLOK[id]); if (piAan) e.dataset.pinaam = piNaam(id); else delete e.dataset.pinaam; });
  if (!piAan || !piSel) return;
  const e = piSel.soort === 'knop' ? piEl(piSel.id) : $(PI_BLOK[piSel.id]);
  if (e) { e.classList.add('pi-gekozen'); if (!piSleep) e.scrollIntoView({ block: 'nearest' }); }
}
/** De rij erboven of eronder zoals die op het scherm staat (dir -1/1), of ''. De lege extra rij telt mee. */
function piRijNaast(c, r, dir){ const l = c.blok.filter(x => PI_RIJEN.includes(x)), i = l.indexOf(PI_RIJEN[r]); return l[i + dir] || ''; }
function piErbij(id){
  const c = piCfg(), rij = ['opts', 'extra', 'ctl'].find(r => c.rijen[r].length < PI_MAX);
  if (!rij) { toast(t('Alle rijen zijn vol. Haal eerst een knop weg, of sleep deze op de knop die hij vervangt.')); return; }
  piSel = { soort: 'knop', id }; piBewaar(piZet(c, id, rij, PI_MAX));
}
function piDoe(doe){
  const [wat, arg] = doe.split(':'), c = piCfg(), id = piSel && piSel.id, w = piSel && piSel.soort === 'knop' ? piWaar(c, id) : null;
  if (wat === 'klaar') piKlaar();
  else if (wat === 'terug') piOngedaan();
  else if (wat === 'tab') piTabNaar(arg);
  else if (wat === 'niets') piKies(null);
  else if (wat === 'erbij') piErbij(arg);
  else if (wat === 'kies') piKies({ soort: 'blok', id: arg });
  else if (wat === 'toon') { c.weg = c.weg.filter(x => x !== arg); piSel = { soort: 'blok', id: arg }; piBewaar(c); }
  else if (wat === 'keus') { const l = PI_KEUS[arg]; c.kies[arg] = l[(l.indexOf(c.kies[arg]) + 1) % l.length]; piBewaar(c); }
  else if (wat === 'vb') { const v = PI_VOORBEELD().find(x => x.id === arg); if (v) piBewaar(v.c); }
  else if (w && (wat === 'links' || wat === 'rechts')) piBewaar(piZet(c, id, w.rij, w.i + (wat === 'links' ? -1 : 1)));
  else if (w && (wat === 'op' || wat === 'neer')) { const rij = piRijNaast(c, PI_RIJEN.indexOf(w.rij), wat === 'op' ? -1 : 1); if (rij) piBewaar(piZet(c, id, rij, w.i)); }
  else if (w && wat === 'weg') { piSel = null; piBewaar(piZet(c, id, null)); }
  else if (id && (wat === 'hoger' || wat === 'lager')) piBewaar(piSchuif(c, id, wat === 'hoger' ? -1 : 1));
  else if (id && wat === 'blokweg') { c.weg.push(id); piSel = null; piBewaar(c); }
}
/** Welke knop of welk onderdeel van de speler ligt hier? */
function piVan(el){
  if (!el || !el.closest || !el.closest('#pl-scroll')) return null;
  if (piTab === 'knop') { const b = el.closest('button'), id = b && Object.keys(PI_EL).find(k => PI_EL[k] === b.id); return id ? { soort: 'knop', id, el: b } : null; }
  if (piTab === 'blok') { const id = Object.keys(PI_BLOK).find(k => el.closest(PI_BLOK[k])); return id ? { soort: 'blok', id, el: $(PI_BLOK[id]) } : null; }
  return null;
}
/** Tijdens het indelen doet geen enkele knop van de speler zijn eigen werk. */
function piKlik(e){
  if (!piAan) return;
  e.preventDefault(); e.stopPropagation();
  const b = e.target.closest('[data-pi]');
  if (Date.now() - piKlikWeg < 400 && (!b || b.dataset.piknop)) return; // net gesleept
  if (b) { if (!b.disabled) piDoe(b.dataset.pi); return; }
  const v = piVan(e.target);
  if (v) piKies(piSel && piSel.id === v.id ? null : { soort: v.soort, id: v.id });
}

/* ---------- slepen ---------- */
function piPak(e){
  if (!piAan) return;
  e.stopPropagation(); // niet vegen op de hoes
  if (e.button > 0 || piSleep) return;
  const chip = e.target.closest('[data-piknop]'), v = chip ? { soort: 'knop', id: chip.dataset.piknop, el: chip } : piVan(e.target);
  if (v) piSleep = { ...v, pid: e.pointerId, x0: e.clientX, y0: e.clientY, x: e.clientX, y: e.clientY, lade: !!chip && e.pointerType !== 'mouse', op: false, doel: null };
  // Een onderdeel met de vinger: eerst even vasthouden, want vegen is scrollen
  if (v && v.soort === 'blok' && e.pointerType !== 'mouse') { const s = piSleep; s.wacht = setTimeout(() => { s.wacht = 0; s.vast = true; if (piSleep === s) { if (tsZichtbaar()) piLosLaten(); else piOp(s); } }, PI_HOUD); }
}
/** Opgepakt: de knop of het onderdeel volgt de vinger. */
function piOp(s){
  s.op = true; $('#player').classList.add('pi-sleept');
  const g = s.geest = document.createElement('div');
  g.className = 'pi-geest'; g.setAttribute('aria-hidden', 'true');
  if (s.soort === 'knop') g.innerHTML = '<span class="pi-ic">' + piIcoon(s.id) + '</span>'; else g.textContent = piNaam(s.id);
  $('#player').appendChild(g); s.el.classList.add('pi-op');
  const rol = () => { // tegen de rand van de speler: meeschuiven
    if (piSleep !== s) return;
    const b = $('#pl-scroll'), k = b.getBoundingClientRect(), d = s.x > k.right ? 0 : s.y < k.top + 28 ? -6 : s.y > k.bottom - 28 && s.y < k.bottom + 12 ? 6 : 0;
    if (d) { const was = b.scrollTop; b.scrollTop += d; if (b.scrollTop !== was) piDoel(s); }
    s.raf = requestAnimationFrame(rol);
  };
  rol();
  piGeest(s);
}
function piBeweeg(e){
  const s = piSleep; if (!s || e.pointerId !== s.pid) return;
  if (tsZichtbaar()) { piLosLaten(); return; } // een slotscherm eroverheen
  s.x = e.clientX; s.y = e.clientY;
  if (!s.op) {
    if (Math.hypot(s.x - s.x0, s.y - s.y0) < 8) return;
    if (s.wacht) { piLosLaten(); return; } // een veeg: scrollen
    if (s.lade && Math.abs(s.x - s.x0) > Math.abs(s.y - s.y0)) { piSleep = null; return; } // de knoppen onderin opzij schuiven
    piOp(s);
  }
  piGeest(s);
  piDoel(s);
}
function piGeest(s){ s.geest.style.transform = 'translate(' + Math.round(s.x) + 'px,' + Math.round(s.y) + 'px) translate(-50%,-50%)'; }
function piOpPaneel(s){ const r = $('#pi-paneel').getBoundingClientRect(); return s.x >= r.left && s.y >= r.top; } // onder de speler, of liggend ernaast
function piWisDoel(){ document.querySelectorAll('#player .pi-voor, #player .pi-na, #player .pi-ruil, #player .pi-hier').forEach(el => el.classList.remove('pi-voor', 'pi-na', 'pi-ruil', 'pi-hier')); }
function piDoel(s){
  piWisDoel(); s.doel = null;
  const c = piCfg(), kader = $('#pl-scroll').getBoundingClientRect();
  if (s.soort === 'knop') {
    if (piOpPaneel(s)) { if (piWaar(c, s.id) && s.id !== 'pp') { s.doel = { rij: null }; $('#pi-paneel').classList.add('pi-hier'); } return; }
    let box = null, bd = 48;
    PI_RIJEN.forEach(rij => { const r = $(PI_BLOK[rij]).getBoundingClientRect(); if (!r.height) return; const d = Math.max(r.top - s.y, 0, s.y - r.bottom); if (d < bd) { bd = d; box = rij; } });
    if (!box) return;
    const el = $(PI_BLOK[box]); el.classList.add('pi-hier');
    const l = c.rijen[box].filter(id => id !== s.id).map(id => ({ id, el: piEl(id) })), midden = x => { const r = x.el.getBoundingClientRect(); return r.left + r.width / 2; };
    if (l.length >= PI_MAX) { // vol: wisselen met de dichtstbijzijnde
      const van = piWaar(c, s.id); let k = -1, best = Infinity;
      l.forEach((x, i) => { const d = Math.abs(midden(x) - s.x); if (d < best && (van || x.id !== 'pp')) { best = d; k = i; } });
      l[k].el.classList.add('pi-ruil'); s.doel = { rij: box, pos: k };
    } else {
      let pos = l.findIndex(x => s.x < midden(x)); if (pos < 0) pos = l.length;
      if (l[pos]) l[pos].el.classList.add('pi-voor'); else if (l.length) l[l.length - 1].el.classList.add('pi-na');
      s.doel = { rij: box, pos };
    }
  } else {
    if (piOpPaneel(s)) { if (!PI_RIJEN.includes(s.id)) { s.doel = { weg: true }; $('#pi-paneel').classList.add('pi-hier'); } return; }
    const groep = PI_ONDER.includes(s.id) ? 'onder' : 'blok', l = c[groep].filter(id => id !== s.id && $(PI_BLOK[id]).getBoundingClientRect().height > 0);
    const voor = l.find(id => { const r = $(PI_BLOK[id]).getBoundingClientRect(); return s.y < r.top + r.height / 2; });
    if (voor) $(PI_BLOK[voor]).classList.add('pi-voor'); else if (l.length) $(PI_BLOK[l[l.length - 1]]).classList.add('pi-na');
    s.doel = { groep, voor: voor || null, na: voor ? null : l[l.length - 1] };
  }
}
function piLaat(e){
  const s = piSleep; if (!s || e.pointerId !== s.pid) return;
  const { op, doel, id, soort } = s, stil = s.vast && Math.hypot(s.x - s.x0, s.y - s.y0) < 8; piLosLaten();
  if (stil) { piKlikWeg = Date.now(); piKies({ soort, id }); return; } // vastgehouden zonder te slepen: kiezen
  if (!op) return; // een tik: piKlik
  piKlikWeg = Date.now();
  if (!doel) return;
  const c = piCfg();
  if (soort === 'knop') { piSel = null; if (!piBewaar(piZet(c, id, doel.rij, doel.pos))) piTeken(); return; }
  piSel = null;
  if (doel.weg) c.weg.push(id);
  else { const l = c[doel.groep]; l.splice(l.indexOf(id), 1); l.splice(doel.voor ? l.indexOf(doel.voor) : l.indexOf(doel.na) + 1, 0, id); }
  if (!piBewaar(c)) piTeken();
}
function piLosLaten(e){
  const s = piSleep; if (!s || (e && e.pointerId !== undefined && e.pointerId !== s.pid)) return;
  piSleep = null; clearTimeout(s.wacht); cancelAnimationFrame(s.raf); piWisDoel();
  if (s.geest) s.geest.remove();
  s.el.classList.remove('pi-op'); $('#player').classList.remove('pi-sleept');
}
addEventListener('taalchange', () => { Object.keys(PI_NIEUW()).forEach(id => { const b = document.getElementById(PI_EL[id]); if (b) b.remove(); }); piSig = ''; if (piAan) { plRender(); piTeken(); } });
