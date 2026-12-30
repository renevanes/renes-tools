/* ---------- Startscherm: groepen, volgorde, verbergen ----------
 * Indeling 2 (v: 2): "Handig" verdeeld over Documenten & geld, Dag & gezondheid, Onderweg en Slim; de groep
 * Telefoon (alleen de skin) is weg. Een nieuwe tool hoort in HOME_DEFAULT; homeCfg zet hem bij Rene in die groep. */
const HOME_LAYOUT = 2;
const HOME_OLD_HANDIG = ['ai', 'notes', 'pdf', 'tracks', 'car', 'kluis', 'vpn', 'loc', 'auto', 'sleep', 'checkin', 'apparaten', 'facturen', 'bank', 'masterdata', 'gebruik'];
const HOME_DEFAULT = { v: HOME_LAYOUT, grouped: true, compact: false, hidden: [], groups: [
  { name: 'Bellen & contacten', tools: ['redial', 'calls', 'contacts', 'recorder', 'transcripts'] },
  { name: 'Berichten & backup', tools: ['backup', 'wa', 'walive', 'sms', 'history'] },
  { name: 'Muziek & radio', tools: ['radio', 'podcasts', 'spotify', 'music'] },
  { name: 'Documenten & geld', tools: ['pdf', 'ereader', 'kluis', 'wachtwoordkluis', 'authenticator', 'facturen', 'bank', 'betalen', 'masterdata', 'foto', 'doclezer', 'bestanden'] },
  { name: 'Dag & gezondheid', tools: ['checkin', 'sleep', 'cpap', 'gebruik', 'nieuws', 'agenda', 'signalen'] },
  { name: 'Onderweg', tools: ['tracks', 'car', 'wc', 'loc', 'vpn', 'pakketten'] },
  { name: 'Slim', tools: ['ai', 'notes', 'auto', 'apparaten', 'veilig', 'veiligopenen', 'klembord', 'skin'] } ] };
/* De oude standaardindeling (indeling 1, tot en met versie 1.149), met per groep de lijsten die de app ooit als standaard
 * had (uit de geschiedenis van dit bestand). Gebruik stond er nooit in en kwam vanzelf achteraan in Handig.
 * in: per tool die later bij die groep kwam het volgnummer van de versie waarin hij verscheen (1.17 = 0), zodat
 * homeIsOld weet in welke volgorde de oude app ze er vanzelf achteraan zette. */
const HOME_OLD = [
  { name: 'Bellen & contacten', tools: ['redial', 'calls', 'contacts', 'recorder', 'transcripts'], was: [['redial', 'calls', 'contacts', 'transcripts']], in: { recorder: 4 } },
  { name: 'Berichten & backup', tools: ['backup', 'wa', 'sms', 'history'], was: [['backup', 'wa', 'sms']], in: { history: 3 } },
  { name: 'Muziek & radio', tools: ['radio', 'podcasts', 'spotify', 'music'], was: [['radio', 'music'], ['radio', 'podcasts', 'music']], in: { podcasts: 8, spotify: 9 } },
  { name: 'Handig', tools: HOME_OLD_HANDIG,
    was: [['notes', 'tracks'], ['notes', 'tracks', 'auto'], ['notes', 'tracks', 'car', 'auto'], ['notes', 'tracks', 'car', 'kluis', 'auto'], ['notes', 'pdf', 'tracks', 'car', 'kluis', 'auto'],
      ['notes', 'pdf', 'tracks', 'car', 'kluis', 'vpn', 'auto'], ['notes', 'pdf', 'tracks', 'car', 'kluis', 'vpn', 'loc', 'auto']].concat([9, 10, 11, 12, 13, 14, 15].map(n => HOME_OLD_HANDIG.slice(0, n))),
    in: { auto: 2, car: 5, kluis: 6, pdf: 7, vpn: 10, loc: 11, ai: 12, sleep: 13, checkin: 15, apparaten: 16, gebruik: 17, facturen: 18, bank: 19, masterdata: 20 } } ];
const TOOL_TILE = {}; Object.keys(TILE_TOOL).forEach(id => TOOL_TILE[TILE_TOOL[id]] = id);
const homeCopy = o => JSON.parse(JSON.stringify(o));
/** Konden deze extra tools achteraan een groep zo vanzelf ontstaan? De oude app zette nieuwe tools bij elk bewaren
 * achteraan (per keer in de volgorde van de tegels); een latere keer bevat alleen tools die later verschenen dan alles
 * van de keren ervoor. Dus: is extra op te delen in zulke opeenvolgende stukken? */
function homeBatchesOk(intro, extra){
  const ti = tk => Object.values(TILE_TOOL).indexOf(tk), at = tk => intro[tk] == null ? -1 : intro[tk], ok = [true];
  for (let j = 1; j <= extra.length; j++) {
    ok[j] = false;
    for (let i = 0; i < j && !ok[j]; i++) {
      if (!ok[i]) continue;
      const run = extra.slice(i, j);
      if (!run.every((tk, k) => !k || ti(run[k - 1]) < ti(tk))) continue;
      const first = Math.min(...run.map(at));
      if (extra.slice(0, i).every(tk => at(tk) < first)) ok[j] = true;
    }
  }
  return ok[extra.length];
}
/** Is deze bewaarde indeling (nog) de oude standaard? Dan heeft Rene groepen, volgorde en verborgen tools nooit aangepast.
 * Wat de oude homeCfg zelf deed telt niet als aanpassing: de groep Telefoon die er vanzelf bovenaan bij kwam, en per groep
 * een standaardlijst van toen met daarachter de tools die er later vanzelf bij kwamen (homeBatchesOk). Bij twijfel: niet
 * de oude standaard (dan blijft alles zoals het is; Standaard herstellen kan altijd). Andersom kan een zelf gemaakte volgorde
 * er precies zo uitzien: daarom bewaart homeCfg de vorige indeling (rt.homeV1) en kan Rene die terugzetten. */
function homeIsOld(s, known){
  if (!s || !Array.isArray(s.groups) || (s.v || 1) >= HOME_LAYOUT) return false;
  const kn = tk => known.includes(tk);
  if ((Array.isArray(s.hidden) ? s.hidden : []).some(kn)) return false;
  let gs = s.groups.map(g => ({ name: g && g.name, tools: (g && Array.isArray(g.tools) ? g.tools : []).filter(kn) }));
  if (gs.length && gs[0].name === 'Telefoon' && gs[0].tools.every(tk => tk === 'skin')) gs = gs.slice(1);
  if (gs.length !== HOME_OLD.length || gs.some((g, i) => g.name !== HOME_OLD[i].name)) return false;
  return gs.every((g, i) => {
    const o = HOME_OLD[i];
    return [o.tools].concat(o.was).some(h => {
      h = h.filter(kn);
      if (g.tools.length < h.length || h.some((tk, j) => g.tools[j] !== tk)) return false;
      const extra = g.tools.slice(h.length);
      return extra.every(tk => o.tools.includes(tk)) && homeBatchesOk(o.in, extra);
    });
  });
}
/** Zuiver: bewaarde indeling (of null) → indeling om te tonen. known = alle tools (in de volgorde van de tegels).
 *  - niets bewaard of nog de oude standaard → de nieuwe standaard (favorieten, compact, groepen aan/uit en Overzicht/Recent blijven);
 *  - zelf aangepast → precies zo gelaten; onbekende tools gaan weg en een nieuwe tool komt in zijn standaardgroep:
 *    de groep met dezelfde naam, anders de groep waar de meeste tools uit die standaardgroep staan, anders een nieuwe groep
 *    met die naam (nooit zomaar in de laatste groep). */
function homeMigrate(s, known){
  let c;
  if (!s || !Array.isArray(s.groups)) c = homeCopy(HOME_DEFAULT);
  else if (homeIsOld(s, known)) c = Object.assign(homeCopy(s), { groups: homeCopy(HOME_DEFAULT.groups), hidden: [] });
  else c = homeCopy(s);
  c.v = HOME_LAYOUT;
  c.hidden = Array.isArray(c.hidden) ? c.hidden.filter(tk => known.includes(tk)) : [];
  c.fav = Array.isArray(c.fav) ? c.fav.filter((tk, i, a) => known.includes(tk) && a.indexOf(tk) === i) : []; // favorieten: bovenaan
  const seen = new Set();
  c.groups = c.groups.filter(g => g && typeof g === 'object').map(g => ({ name: String(g.name == null ? '' : g.name), tools: (Array.isArray(g.tools) ? g.tools : []).filter(tk => known.includes(tk) && !seen.has(tk) && seen.add(tk)) }));
  if (!c.groups.length) c.groups.push({ name: 'Tools', tools: [] });
  // Ontbrekende (nieuwe) tools in de volgorde van de standaardindeling, zodat ze ook onderling goed staan
  const flat = [].concat(...HOME_DEFAULT.groups.map(g => g.tools)), at = tk => { const i = flat.indexOf(tk); return i < 0 ? flat.length : i; };
  known.slice().sort((a, b) => at(a) - at(b)).forEach(tk => {
    if (seen.has(tk)) return;
    seen.add(tk);
    const d = HOME_DEFAULT.groups.find(g => g.tools.includes(tk));
    let g = d && c.groups.find(x => x.name === d.name);
    if (!g && d) {
      const score = x => x.tools.filter(o => d.tools.includes(o)).length, best = Math.max(...c.groups.map(score));
      g = best > 0 ? c.groups.find(x => score(x) === best) : null;
      if (!g) { g = { name: d.name, tools: [] }; c.groups.push(g); }
    }
    (g || c.groups[c.groups.length - 1]).tools.push(tk);
  });
  return c;
}
function homeCfg(){ return homeMigrate(store.get('home', null), Object.keys(TOOL_TILE)); }
/* ---------- De vorige indeling (indeling 1) bewaren en terugzetten ----------
 * Een zelf gemaakte volgorde kan er precies uitzien als een oude standaard en wordt dan ook omgezet. Daarom: bij de overstap
 * de bewaarde indeling apart zetten (rt.homeV1: { cfg, kaart }) en de nieuwe meteen bewaren; op het startscherm één keer
 * een kaart "Nieuwe indeling" met Vorige terugzetten, en in Startscherm aanpassen blijft Vorige indeling terugzetten staan. */
function homeV1Store(){
  const s = store.get('home', null);
  if (!s || !Array.isArray(s.groups) || (s.v || 1) >= HOME_LAYOUT || !homeIsOld(s, Object.keys(TOOL_TILE))) return;
  if (!store.get('homeV1', null)) store.set('homeV1', { cfg: s, kaart: true });
  store.set('home', homeCfg());
}
function homeV1(){ const o = store.get('homeV1', null); return o && o.cfg && Array.isArray(o.cfg.groups) ? o : null; }
/** De groepen, volgorde en verborgen tools van toen terug (als je eigen indeling, v: 2: niet opnieuw omzetten); je
 *  favorieten en weergave blijven zoals ze nu zijn. Ongedaan maken kan meteen. */
function homeV1Restore(){
  const o = homeV1(); if (!o) return;
  const nu = homeCfg(), terug = Object.assign(homeCopy(nu), { groups: homeCopy(o.cfg.groups), hidden: Array.isArray(o.cfg.hidden) ? homeCopy(o.cfg.hidden) : [], v: HOME_LAYOUT });
  store.set('homeV1', Object.assign(o, { kaart: false }));
  heSaveEdit(homeMigrate(terug, Object.keys(TOOL_TILE)));
  undoToast(t('Vorige indeling teruggezet'), () => heSaveEdit(nu));
}
function homeV1Dismiss(){ const o = homeV1(); if (o) store.set('homeV1', Object.assign(o, { kaart: false })); renderHomeNew(); }
/* ---------- Aan de slag: na een nieuwe installatie (terugzetten overgeslagen) drie stappen op het startscherm ----------
 * Favorieten kiezen, een backup-map kiezen en het app-slot aanzetten. Elke rij laat de stand zien en gaat naar het
 * scherm waar je het regelt; de kaart gaat weg als alles gedaan is of met "Niet meer tonen". */
function homeStartStappen(){
  const bk = rdJson(Android.backupState(true), {}), lk = rdJson(Android.lockState(), {}), fav = homeCfg().fav.length;
  const bkKlaar = !!bk.dest && !!(bk.auto || bk.last), slotWerkt = !!lk.on && !!(lk.secure || lk.code);
  return [
    { id: 'fav', icon: 'star', naar: 'homeedit', klaar: fav > 0, titel: t('Kies je favorieten'), stand: fav ? tn(fav, 'Eén favoriet bovenaan', '{n} favorieten bovenaan') : t('Zet bovenaan wat je vaak gebruikt') },
    { id: 'backup', icon: 'shield', naar: 'backup', klaar: bkKlaar, titel: t('Stel je backup in'),
      stand: bkKlaar ? t('Backup ingesteld') : bk.dest ? t('Map gekozen: maak nu je eerste backup of zet automatisch aan') : t('Nog niet: zonder backup ben je alles kwijt bij een nieuwe telefoon') },
    { id: 'slot', icon: 'lock', naar: 'setlock', klaar: slotWerkt, titel: t('Zet het app-slot aan'),
      stand: slotWerkt ? t('App-slot staat aan') : lk.on ? t('Aan, maar werkt pas met een schermvergrendeling of een eigen code') : t('Uit: iedereen die je ontgrendelde telefoon vasthoudt, kan Tools openen') }
  ].filter(s => document.getElementById('s-' + s.naar) && !(typeof playWeg === 'function' && playWeg(s.naar)));
}
function homeStartKlaar(){ store.set('homeStart', 0); renderHomeStart(); }
function homeStartNaar(naar){ jumpTo(naar); }
function renderHomeStart(){
  const el = $('#home-start'); if (!el) return;
  if (!store.get('homeStart', 0) || SOLO) { el.hidden = true; return; }
  let st; try { st = homeStartStappen(); } catch (e) { el.hidden = true; return; }
  if (!st.length || st.every(s => s.klaar)) { store.set('homeStart', 0); el.hidden = true; return; }
  $('#home-start-list').innerHTML = st.map(s => '<button class="strow" data-naar="' + s.naar + '" data-klaar="' + (s.klaar ? 1 : 0) + '"><span class="stic"><span class="ui-icon" data-icon="' + (s.klaar ? 'check' : s.icon) + '" aria-hidden="true"></span></span>'
    + '<span class="sttxt"><b>' + esc(s.titel) + '</b><small>' + esc(s.stand) + '</small></span><span class="ui-icon stchev" data-icon="chevron-right" aria-hidden="true"></span></button>').join('');
  $('#home-start-list').querySelectorAll('.strow').forEach(b => b.addEventListener('click', () => homeStartNaar(b.dataset.naar)));
  el.hidden = false;
}
function renderHomeNew(){ const el = $('#home-new'); if (el) el.hidden = !(homeV1() && homeV1().kaart); }
function homeSave(c){ store.set('home', c); renderHome(); renderDash(); }
function homeGroepenDicht(){ const d = store.get('homeGroepenDicht', []); return Array.isArray(d) ? d.filter(x => typeof x === 'string') : []; }
/** Groep in- of uitklappen; namen van groepen die niet meer bestaan vallen eraf. */
function homeKlap(name){
  if (!name) return;
  const namen = ['★ Favorieten'].concat(homeCfg().groups.map(g => g.name)), d = homeGroepenDicht().filter(x => namen.includes(x));
  store.set('homeGroepenDicht', d.includes(name) ? d.filter(x => x !== name) : d.concat(name));
  renderHome();
  const h = [...document.querySelectorAll('#home-groups .hgroup h3')].find(e => e.dataset.g === name), k = h && h.querySelector('.hgkop'); if (k) k.focus({ preventScroll: true });
}
/* De kop van een groep: een echte knop in de h3 (schermlezers horen kop én knop, Enter en spatie werken vanzelf) */
(function(){ const box = document.getElementById('home-groups'); if (!box) return;
  box.addEventListener('click', e => { const k = e.target.closest && e.target.closest('.hgroup .hgkop'), h = k && k.closest('h3[data-g]'); if (h) homeKlap(h.dataset.g); });
})();
/** Een groep kiezen in de tabbladen van het startscherm (zonder opnieuw tekenen: de tegels blijven dezelfde knoppen). */
function homeTab(i, focus){
  const lijst = $('#home-gtabs'); if (!lijst) return;
  const tabs = [...lijst.querySelectorAll('[role=tab]')], b = tabs[i]; if (!b) return;
  tabs.forEach(x => { const aan = x === b; x.setAttribute('aria-selected', aan ? 'true' : 'false'); x.tabIndex = aan ? 0 : -1;
    const p = document.getElementById(x.getAttribute('aria-controls')); if (p) p.hidden = !aan; });
  store.set('homeTab', b.dataset.g);
  if (focus) b.focus({ preventScroll: true });
  b.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  homeTegelPasStraks();
}
(function(){ const box = document.getElementById('home-groups'); if (!box) return;
  box.addEventListener('click', e => { const b = e.target.closest && e.target.closest('#home-gtabs [role=tab]'); if (b) homeTab([...b.parentNode.children].indexOf(b)); });
  box.addEventListener('keydown', e => {
    const b = e.target.closest && e.target.closest('#home-gtabs [role=tab]'); if (!b || !['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(e.key)) return;
    e.preventDefault(); const n = b.parentNode.children.length, at = [...b.parentNode.children].indexOf(b);
    homeTab(e.key === 'Home' ? 0 : e.key === 'End' ? n - 1 : (at + (e.key === 'ArrowRight' ? 1 : -1) + n) % n, true);
  });
})();
/** De kop van een groep: naam, en ingeklapt ook hoeveel tools erin staan. */
function homeKop(name, n, dicht){
  const h = document.createElement('h3'); h.dataset.g = name;
  const k = document.createElement('button'); k.type = 'button'; k.className = 'hgkop'; k.setAttribute('aria-expanded', dicht ? 'false' : 'true');
  const s = document.createElement('span'); s.className = 'hgnaam'; s.textContent = name; k.appendChild(s);
  if (dicht) { const m = document.createElement('small'); m.className = 'hgn'; m.textContent = tn(n, '{n} tool', '{n} tools'); k.appendChild(m); }
  h.appendChild(k); return h;
}
function renderHome(){
  const c = homeCfg(), box = $('#home-groups'), pool = $('#tile-pool');
  // Tegels eerst terug in de verborgen pool, dan opnieuw verdelen (de tegels zelf blijven dezelfde knoppen)
  Object.values(TOOL_TILE).forEach(id => { const tk = document.getElementById(id); if (tk) pool.appendChild(tk); });
  box.innerHTML = '';
  box.classList.toggle('compact', !!c.compact);
  const delen = [];
  const mk = (name, tools) => {
    const vis = tools.filter(tk => !c.hidden.includes(tk) && !playWeg(tk)); if (vis.length) delen.push([name, vis]);
  };
  // Favorieten eerst, in de volgorde die je koos; ze staan dan niet nog eens in hun eigen groep
  const fav = c.fav.filter(tk => !c.hidden.includes(tk)), notFav = tk => !fav.includes(tk);
  if (c.grouped) { if (fav.length) mk('★ Favorieten', fav); c.groups.forEach(g => mk(g.name, g.tools.filter(notFav))); }
  else mk('', fav.concat([].concat(...c.groups.map(g => g.tools)).filter(notFav)));
  // Groepen als tabbladen (wens van Rene, 18-12-2026: geen lange pagina's): één groep tegelijk, de keuze onthouden (homeTab)
  const tabs = c.grouped && delen.length > 1;
  let kies = tabs ? delen.findIndex(d => d[0] === store.get('homeTab', '')) : -1; if (tabs && kies < 0) kies = 0;
  if (tabs) {
    const wrap = document.createElement('div'); wrap.className = 'gs-tabwrap hgtabwrap';
    const lijst = document.createElement('div'); lijst.className = 'gs-tabs hgtabs'; lijst.id = 'home-gtabs';
    lijst.setAttribute('role', 'tablist'); lijst.setAttribute('aria-label', t('Groepen'));
    delen.forEach(([name], i) => {
      const b = document.createElement('button'); b.type = 'button'; b.setAttribute('role', 'tab'); b.id = 'home-gtab-' + i;
      b.dataset.g = name; b.setAttribute('aria-controls', 'home-g-' + i); b.setAttribute('aria-selected', i === kies ? 'true' : 'false');
      b.tabIndex = i === kies ? 0 : -1; b.textContent = name; // vertaalt de observer (kern/web/script/taal.js), ook na een andere taal
      lijst.appendChild(b);
    });
    wrap.appendChild(lijst); box.appendChild(wrap);
  }
  delen.forEach(([name, vis], i) => {
    const g = document.createElement('div'); g.className = 'hgroup';
    if (tabs) {
      g.id = 'home-g-' + i; g.setAttribute('role', 'tabpanel'); g.setAttribute('aria-labelledby', 'home-gtab-' + i); g.dataset.g = name; g.hidden = i !== kies; // de naam staat op het tabblad (geen extra kop: telt mee in prestaties)
    } else {
      // Een groep met een naam klap je in en uit met een tik op de kop (onthouden per groep, homeGroepenDicht)
      const dicht = !!name && homeGroepenDicht().includes(name);
      if (name) g.appendChild(homeKop(name, vis.length, dicht));
      if (dicht) g.classList.add('dicht');
    }
    const grid = document.createElement('div'); grid.className = 'tiles'+(vis.length===1?' single':vis.length%2?' oneven':''); // oneven: de laatste tegel over de volle breedte, geen gat
    vis.forEach(tk => { const el = document.getElementById(TOOL_TILE[tk]); if (el) grid.appendChild(el); });
    g.appendChild(grid); box.appendChild(g);
  });
  pool.style.display = 'none';
  renderHomeRecent();
  renderHomeNew();
  renderHomeStart();
  homeBlokPas(c);
  homeTegelPasStraks();
}
/* ---------- Lange tegelnamen niet midden in een woord afbreken ----------
 * Past het langste woord van een naam (Automatiseringen, Documentenkluis; in het Engels andere woorden) niet op de
 * tegel, dan wordt alleen die naam iets kleiner (hooguit tot 10 px). Breken tussen woorden mag gewoon; past het ook dan
 * niet, dan breekt de CSS het woord als laatste redmiddel (overflow-wrap: break-word). */
let homeTpRaf = 0;
function homeTegelPasStraks(){ if (!homeTpRaf) homeTpRaf = requestAnimationFrame(() => { homeTpRaf = 0; homeTegelPas(); }); }
/* Woorden, en bij een streepje (SMS-backup) mag de regel daarna ook verder: elk deel telt apart */
function homeTpDelen(tekst){ return tekst.trim().split(/\s+/).flatMap(w => w.match(/[^-]+-?|-/g) || []); }
function homeTegelPas(){
  const tiles = [...document.querySelectorAll('#home-groups .tile > b')];
  if (!tiles.length) return;
  // Eerst alles terug, dan alles meten, dan pas schrijven: zo rekent de pagina de opmaak maar een paar keer uit.
  // Meten gebeurt in de pagina zelf (een onzichtbare kopie van de woorden met dezelfde letter op de tegel), zodat het
  // precies klopt met hoe de WebView de naam tekent.
  tiles.forEach(b => { b.style.fontSize = ''; });
  const meet = tiles.map(b => {
    const ruimte = b.getBoundingClientRect().width; // precies (clientWidth rondt af); max-width 100%: nooit breder dan zijn plek op de tegel
    if (!(ruimte > 0)) return null; // niet in beeld: bij tonen opnieuw (ResizeObserver hieronder)
    const bs = getComputedStyle(b), m = document.createElement('span');
    m.className = 'tpmeet'; m.setAttribute('aria-hidden', 'true'); m.setAttribute('translate', 'no');
    ['fontFamily', 'fontWeight', 'fontSize', 'fontStyle', 'fontStretch', 'letterSpacing', 'wordSpacing', 'fontVariationSettings', 'fontFeatureSettings', 'fontKerning'].forEach(k => { m.style[k] = bs[k]; });
    homeTpDelen(b.textContent).forEach(w => { const d = document.createElement('span'); d.textContent = w; m.appendChild(d); });
    return { b, ruimte, fs: parseFloat(bs.fontSize), m };
  });
  meet.forEach(x => { if (x) x.b.parentElement.appendChild(x.m); });
  const nieuw = meet.map(x => {
    if (!x) return null;
    const breed = Math.max(0, ...[...x.m.children].map(d => d.getBoundingClientRect().width));
    // Een pixel speling: afronden in de WebView mag een woord dat net past niet alsnog laten breken
    return breed > x.ruimte - 1 ? Math.max(10, Math.floor(x.fs * (x.ruimte - 2) / breed * 2) / 2) + 'px' : null;
  });
  meet.forEach(x => { if (x) x.m.remove(); });
  tiles.forEach((b, i) => { if (nieuw[i]) b.style.fontSize = nieuw[i]; });
}
(function(){
  const box = document.getElementById('home-groups'); if (!box) return;
  // Ook als het startscherm weer in beeld komt, de breedte verandert (draaien, compact) of de taal wisselt
  if (typeof ResizeObserver === 'function') new ResizeObserver(homeTegelPasStraks).observe(box);
  if (typeof MutationObserver === 'function') new MutationObserver(recs => { if (recs.some(r => { const e = r.type === 'characterData' ? r.target.parentElement : r.target; return e && e.closest && e.closest('.tile > b'); })) homeTegelPasStraks(); })
    .observe(box, { subtree: true, characterData: true, childList: true });
})();
/* ---------- Recent gebruikt: de laatste tools die Rene opende (hoeveel: homeRecentN, Weergave) ----------
 * Alleen welke tool (bijv. "pdf"), geen tijden of wat erin gebeurde; alleen in deze WebView (localStorage rt.homeRecent).
 * Het is gebruik, geen instelling: niet in de interface-instellingen voor Alles back-uppen (kernWsSkip in 02-kern.js).
 * Uit in Startscherm aanpassen = niets meer bijhouden en de lijst wissen. Lang indrukken: hetzelfde menu als een tegel. */
const HOME_RECENT_MAX = 8; // bewaard; hoeveel er staan kies je bij Weergave (homeRecentN)
function homeRecentList(){ const r = store.get('homeRecent', []); return Array.isArray(r) ? r.filter((tk, i, a) => TOOL_TILE[tk] && tk !== 'skin' && a.indexOf(tk) === i).slice(0, HOME_RECENT_MAX) : []; }
/** Zuiver: tk vooraan, zonder dubbele, hooguit max. */
function homeRecentPush(list, tk, max){ return [tk].concat(list.filter(x => x !== tk)).slice(0, max); }
function homeRecentAdd(tk){
  if (!TOOL_TILE[tk] || tk === 'skin' || homeCfg().recent === false) return;
  const r = homeRecentList(); if (r[0] === tk) return;
  store.set('homeRecent', homeRecentPush(r, tk, HOME_RECENT_MAX));
}
function renderHomeRecent(){
  const box = $('#home-recent'), list = $('#home-recent-list'); if (!box || !list) return;
  const c = homeCfg(), r = c.recent === false ? [] : homeRecentList().filter(tk => !c.hidden.includes(tk) && !playWeg(tk)).slice(0, homeRecentN(c));
  box.hidden = !r.length;
  const key = r.join() + '|' + taalId();
  if (list.dataset.k === key) return;
  list.dataset.k = key;
  list.innerHTML = r.map(tk => '<button class="hrtool" data-t="' + tk + '" onclick="show(this.dataset.t)"><span class="ic">' + uiToolIcon(tk) + '</span><b>' + esc(homeShy(t(TOOLS[tk][0]))) + '</b></button>').join('');
  list.querySelectorAll('.hrtool').forEach(el => toolPress(el, el.dataset.t));
}
/* Lange namen in de smalle knoppen: alleen op een nette plek afbreken (zacht afbreekstreepje), nooit midden in een woord. */
// Alleen hier (niet in en.json): een zacht afbreekstreepje in de vertaling zelf zou ook in zoeken, voorlezen en vergelijken terechtkomen.
const HOME_SHY = { Beveiligingscheck: 'Beveiligings\u00adcheck', Meldingsgeschiedenis: 'Meldings\u00adgeschiedenis', Automatiseringen: 'Automati\u00adseringen', Stamgegevens: 'Stam\u00adgegevens', Automations: 'Auto\u00admations' };
function homeShy(s){ return String(s).split(' ').map(w => HOME_SHY[w] || w).join(' '); }
function heRecent(on){ const c = homeCfg(); c.recent = !!on; if (!on) store.set('homeRecent', []); homeSave(c); if (current === 'homeedit') enterHomeEdit(); }
// Elk scherm van een tool dat echt open gaat (ook via zoeken, een snelkoppeling of de assistent) telt als gebruikt
(function(){
  const inner = show;
  show = function(name){
    const r = inner.apply(this, arguments);
    try { if (current === name) { if (name === 'home') { renderHomeRecent(); renderHomeStart(); } else homeRecentAdd(name); } } catch (e) { }
    return r;
  };
  try { if (current !== 'home') homeRecentAdd(current); } catch (e) { } // al geopend bij het starten (snelkoppeling, widget)
})();
addEventListener('taalchange', () => { try { renderHomeRecent(); } catch (e) { } });
/* ---------- Startscherm aanpassen ----------
 * Groepen in een eigen volgorde (pijlen bij de groep), tools slepen (ook naar een andere groep), of via ⋯:
 * naar een groep, omhoog/omlaag, verbergen. "Tool toevoegen" onder een groep haalt een tool uit een andere groep. */
function heName(tk){ return t((TOOLS[tk] || [tk])[0]); }
function heGroupOf(c, tk){ return c.groups.findIndex(g => g.tools.includes(tk)); }
function heRow(c, tk, fav){
  if (playWeg(tk)) return '';
  const nm = heName(tk), off = c.hidden.includes(tk), on = c.fav.includes(tk);
  return '<div class="herow' + (off ? ' off' : '') + '" role="listitem" data-t="' + tk + '">' +
    '<span class="hedrag" aria-hidden="true" title="Slepen">⠿</span>' +
    '<span class=nm>' + esc(nm) + (off ? '<small>Verborgen</small>' : '') + '</span>' +
    '<button class="mv star' + (on ? ' on' : '') + '" data-t="' + tk + '" onclick="toggleFav(this.dataset.t)" aria-pressed="' + on + '" aria-label="' + (fav ? t('{naam} uit favorieten', { naam: esc(nm) }) : t('{naam} als favoriet', { naam: esc(nm) })) + '">' + (on ? '★' : '☆') + '</button>' +
    '<button class="mv more" data-t="' + tk + '" onclick="heToolMenu(this.dataset.t, ' + (fav ? 'true' : 'false') + ')" aria-label="' + (fav ? t('{naam}: omhoog, omlaag, uit favorieten', { naam: esc(nm) }) : t('{naam}: verplaatsen, verbergen …', { naam: esc(nm) })) + '">⋯</button></div>';
}
function enterHomeEdit(){
  const c = homeCfg();
  $('#he-v1').style.display = homeV1() ? '' : 'none';
  { const on = c.dash !== false, b = $('#he-dash'); b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false'); }
  heOvRender(c); heWeerRender(c); if (typeof obEditRender === 'function') obEditRender(); // tabbladen Overzicht en Weergave (31b-startscherm-aanpassen.js)
  $('#he-fav').innerHTML = '<h2>★ Favorieten</h2>' + (c.fav.length ? '<div class="helist" data-fav="1" role="list" aria-label="Favorieten">' + c.fav.map(tk => heRow(c, tk, true)).join('') + '</div>'
    : '<p class=note style="margin:0">Tik op ☆ bij een tool (hieronder, of houd de tegel ingedrukt) om hem bovenaan te zetten.</p>');
  const n = c.groups.length;
  $('#he-groups').innerHTML = (c.grouped ? '' : '<p class="note">Zonder groepen staan de tools in deze volgorde onder elkaar (zet In groepen aan voor de kopjes).</p>') +
    c.groups.map((g, gi) => '<div class="card hegroup" data-g="' + gi + '">' +
      '<div class=heghead><h2 class="hegname-h"><button class="hegname" data-g="' + gi + '" onclick="heRename(+this.dataset.g)" aria-label="' + esc(t(g.name) + ', ' + tn(g.tools.length, '{n} tool', '{n} tools') + ', ' + t('hernoemen')) + '">' + esc(g.name) + '<small>' + tn(g.tools.length, '{n} tool', '{n} tools') + ' · ✎</small></button></h2>' +
      '<button class="mv" data-g="' + gi + '" onclick="heGroupMove(+this.dataset.g,-1)"' + (gi === 0 ? ' disabled' : '') + ' aria-label="' + t('Groep {naam} omhoog', { naam: esc(t(g.name)) }) + '">↑</button>' +
      '<button class="mv" data-g="' + gi + '" onclick="heGroupMove(+this.dataset.g,1)"' + (gi === n - 1 ? ' disabled' : '') + ' aria-label="' + t('Groep {naam} omlaag', { naam: esc(t(g.name)) }) + '">↓</button>' +
      '<button class="mv more" data-g="' + gi + '" onclick="heGroupMenu(+this.dataset.g)" aria-label="' + t('Groep {naam}: meer', { naam: esc(t(g.name)) }) + '">⋯</button>' +
      '<button class="mv heopen" data-g="' + gi + '" onclick="heGroupOpen(+this.dataset.g)" aria-expanded="' + heGrOpen.has(g.name) + '" aria-controls="he-body-' + gi + '" aria-label="' + esc(t('Tools van {naam}', { naam: t(g.name) })) + '">' + uiIcon(heGrOpen.has(g.name) ? 'up' : 'chevron-down') + '</button></div>' +
      '<div class="hebody" data-inklap id="he-body-' + gi + '"' + (heGrOpen.has(g.name) ? '' : ' hidden') + '><div class="helist" data-g="' + gi + '" role="list" aria-label="' + esc(g.name) + '">' + g.tools.map(tk => heRow(c, tk, false)).join('') +
      (g.tools.length ? '' : '<div class="hedrop" role="listitem">Leeg: sleep hier een tool naartoe, of tik op Tool toevoegen.</div>') + '</div>' +
      '<button class="linkish headd" data-g="' + gi + '" onclick="heAddTo(+this.dataset.g)">+ Tool toevoegen</button></div></div>').join('');
}
/* Geen lange pagina (wens van Rene, 18-12-2026): de groepen staan dicht, met het aantal tools in de kop; open klappen met
   het pijltje. Wat open staat (op naam, ook na ↑/↓) alleen in het geheugen, weer dicht bij binnenkomen van buiten (heOpen). Een tool die naar
   een groep gaat, klapt die groep open. */
const heGrOpen = new Set();
function heGroupOpen(gi){
  const g = homeCfg().groups[gi]; if (!g) return;
  const open = !heGrOpen.has(g.name); if (open) heGrOpen.add(g.name); else heGrOpen.delete(g.name);
  // alleen omzetten, niet opnieuw tekenen: wie een rij erin vasthoudt (uiOpenTo, zoeken), houdt hem in beeld
  const body = document.getElementById('he-body-' + gi), b = document.querySelector('#he-groups .heopen[data-g="' + gi + '"]');
  if (!body || !b) { enterHomeEdit(); return; }
  body.hidden = !open; b.setAttribute('aria-expanded', String(open)); b.innerHTML = uiIcon(open ? 'up' : 'chevron-down');
}
/** Bewaren en opnieuw tonen; focus = waar de focus daarna heen moet (de knop van de tool of groep), voor een schermlezer. */
function heSaveEdit(c, msg, focus){
  homeSave(c); setDynamicShortcuts();
  if (current === 'homeedit') { enterHomeEdit(); if (focus) { const el = document.querySelector('#s-homeedit ' + focus); if (el) el.focus(); } }
  if (msg) toast(msg);
}
/* Favorieten: bovenaan het startscherm (en de eerste keuzes bij lang indrukken van het app-icoon) */
function isFav(tk){ return homeCfg().fav.includes(tk); }
function toggleFav(tk){
  const c = homeCfg(), on = !c.fav.includes(tk);
  c.fav = on ? c.fav.concat([tk]) : c.fav.filter(x => x !== tk);
  if (on) c.hidden = c.hidden.filter(x => x !== tk); // een favoriet verbergen heeft geen zin
  heSaveEdit(c, on ? t('★ {naam} staat nu bovenaan', { naam: heName(tk) }) : t('{naam} uit favorieten', { naam: heName(tk) }), '#he-groups [data-t="' + tk + '"] button.star');
}
function heFavMove(tk, dir){
  const c = homeCfg(), i = c.fav.indexOf(tk), j = i + dir;
  if (i < 0 || j < 0 || j >= c.fav.length) return;
  c.fav.splice(i, 1); c.fav.splice(j, 0, tk);
  heSaveEdit(c, '', '#he-fav [data-t="' + tk + '"] button.more');
}
function heSet(k, v){ const c = homeCfg(); c[k] = v; homeSave(c); if (current === 'homeedit') enterHomeEdit(); }
function heToggle(tk, on){ const c = homeCfg(); c.hidden = c.hidden.filter(x => x !== tk); if (!on) { c.hidden.push(tk); c.fav = c.fav.filter(x => x !== tk); } heSaveEdit(c, '', '#he-groups [data-t="' + tk + '"] button.more'); } // verborgen = ook geen favoriet meer
/** Eén plek omhoog/omlaag; aan de rand van een groep schuift de tool naar de groep ernaast. Zuiver op c. */
function heMoveIn(c, tk, dir){
  const gi = heGroupOf(c, tk); if (gi < 0) return false;
  const g = c.groups[gi], i = g.tools.indexOf(tk), j = i + dir;
  if (j >= 0 && j < g.tools.length) { g.tools.splice(i, 1); g.tools.splice(j, 0, tk); return true; }
  const ng = c.groups[gi + dir]; if (!ng) return false;
  g.tools.splice(i, 1);
  if (dir < 0) ng.tools.push(tk); else ng.tools.unshift(tk);
  return true;
}
function heMove(tk, dir){ const c = homeCfg(); if (heMoveIn(c, tk, dir)) heSaveEdit(c, '', '#he-groups [data-t="' + tk + '"] button.more'); }
/** Tool naar groep gi (achteraan, of op plek at). Zuiver op c. */
function heMoveToIn(c, tk, gi, at){
  const from = heGroupOf(c, tk), g = c.groups[gi]; if (!g) return false;
  if (from >= 0) c.groups[from].tools.splice(c.groups[from].tools.indexOf(tk), 1);
  g.tools.splice(at == null ? g.tools.length : Math.max(0, Math.min(at, g.tools.length)), 0, tk);
  return true;
}
/** Tegel tk op het startscherm vóór (of na) tegel doel zetten (slepen, 43b-onderbalk.js). Zuiver op c.
 *  Staat doel bij de favorieten, dan wordt tk een favoriet op die plek; anders gaat tk naar de groep van doel en is hij
 *  geen favoriet meer (anders stond hij niet waar je hem losliet). */
function homeTegelZetIn(c, tk, doel, na){
  if (!tk || !doel || tk === doel) return false;
  c.hidden = c.hidden.filter(x => x !== tk);
  if (c.fav.includes(doel)) {
    c.fav = c.fav.filter(x => x !== tk);
    c.fav.splice(c.fav.indexOf(doel) + (na ? 1 : 0), 0, tk);
    return true;
  }
  const gi = heGroupOf(c, doel); if (gi < 0) return false;
  c.fav = c.fav.filter(x => x !== tk);
  const from = heGroupOf(c, tk); if (from >= 0) c.groups[from].tools.splice(c.groups[from].tools.indexOf(tk), 1);
  const g = c.groups[gi].tools; g.splice(g.indexOf(doel) + (na ? 1 : 0), 0, tk);
  return true;
}
function homeTegelZet(tk, doel, na){
  const was = homeCfg(), c = homeCfg(), fav = was.fav.includes(tk);
  if (!homeTegelZetIn(c, tk, doel, na)) return;
  homeSave(c);
  const nuFav = c.fav.includes(tk);
  undoToast(fav && !nuFav ? t('{naam} verplaatst en uit favorieten', { naam: heName(tk) }) : !fav && nuFav ? t('★ {naam} staat nu bij de favorieten', { naam: heName(tk) }) : t('{naam} verplaatst', { naam: heName(tk) }),
    () => homeSave(was));
}
function heMoveTo(tk, gi){ const c = homeCfg(); if (c.groups[gi]) heGrOpen.add(c.groups[gi].name); if (heMoveToIn(c, tk, gi)) heSaveEdit(c, t('{naam} staat nu in {groep}', { naam: heName(tk), groep: t(c.groups[gi].name) }), '#he-groups [data-t="' + tk + '"] button.more'); }
/** Menu bij een tool (ook vanaf een tegel op het startscherm). */
function heToolMenu(tk, fav){
  const c = homeCfg(), gi = heGroupOf(c, tk), off = c.hidden.includes(tk);
  const acts = [];
  if (fav) {
    const i = c.fav.indexOf(tk);
    if (i > 0) acts.push(['Omhoog', () => heFavMove(tk, -1), 'up']);
    if (i < c.fav.length - 1) acts.push(['Omlaag', () => heFavMove(tk, 1), 'down']);
    acts.push(['Uit favorieten', () => toggleFav(tk), 'star']);
  } else {
    acts.push(['Naar een andere groep…', () => heMoveSheet(tk), 'folder']);
    const flat = [].concat(...c.groups.map(g => g.tools)), i = flat.indexOf(tk);
    if (i > 0) acts.push(['Omhoog', () => heMove(tk, -1), 'up']);
    if (i < flat.length - 1) acts.push(['Omlaag', () => heMove(tk, 1), 'down']);
    acts.push([off ? 'Tonen op het startscherm' : 'Verbergen van het startscherm', () => heToggle(tk, off), 'eye']);
  }
  openSheet(heName(tk), gi >= 0 ? t('In {groep}', { groep: t(c.groups[gi].name) }) + (off ? ' · ' + t('verborgen') : '') : '', acts);
}
/** Kies de groep waar de tool heen moet (met "Nieuwe groep…"). */
function heMoveSheet(tk){
  const c = homeCfg(), gi = heGroupOf(c, tk);
  openSheet(t('{naam} verplaatsen', { naam: heName(tk) }), t('Naar welke groep?'), c.groups.map((g, i) => [t(g.name) + (i === gi ? ' ' + t('(nu)') : ''), () => { if (i !== gi) heMoveTo(tk, i); }, i === gi ? 'check' : 'folder'])
    .concat([['Nieuwe groep…', () => askInput('Nieuwe groep', 'Naam van de groep', '', 'Maken', v => { v = v.trim(); if (!v) return; const d = homeCfg(); d.groups.push({ name: v.slice(0, 40), tools: [] }); heMoveToIn(d, tk, d.groups.length - 1); heSaveEdit(d, t('{naam} staat nu in {groep}', { naam: heName(tk), groep: v.slice(0, 40) })); }), 'plus']]));
}
/** "Tool toevoegen" onder een groep: een tool uit een andere groep hierheen halen (blijft open voor nog een). */
function heAddTo(gi){
  const c = homeCfg(), g = c.groups[gi]; if (!g) return;
  const others = [].concat(...c.groups.map((x, i) => i === gi ? [] : x.tools.filter(tk => !playWeg(tk)).map(tk => [tk, x.name])));
  if (!others.length) { toast('Alle tools staan al in deze groep'); return; }
  openSheet(t('Toevoegen aan {groep}', { groep: t(g.name) }), 'Tik op een tool om hem hierheen te halen', [['Klaar', () => {}, 'check']].concat(others.map(([tk, from]) => [t('{naam} (uit {groep})', { naam: heName(tk), groep: t(from) }), () => { const d = homeCfg(); if (heMoveToIn(d, tk, gi)) { heSaveEdit(d, t('{naam} toegevoegd aan {groep}', { naam: heName(tk), groep: t(g.name) })); setTimeout(() => { if (current === 'homeedit' && !$('#sheet').classList.contains('on')) heAddTo(gi); }, 250); } }, 'plus'])));
}
function heGroupMove(gi, dir){
  const c = homeCfg(), j = gi + dir; if (j < 0 || j >= c.groups.length) return;
  const [g] = c.groups.splice(gi, 1); c.groups.splice(j, 0, g);
  heSaveEdit(c);
  // Focus op dezelfde pijl (of, aan de rand, op de andere pijl of de naam van de groep)
  setTimeout(() => { const q = s => document.querySelector('#he-groups .hegroup[data-g="' + j + '"] ' + s);
    const b = [q('.mv[aria-label$="' + (dir < 0 ? 'omhoog' : 'omlaag') + '"]'), q('.mv[aria-label$="' + (dir < 0 ? 'omlaag' : 'omhoog') + '"]'), q('.hegname')].find(x => x && !x.disabled); if (b) b.focus(); }, 0);
}
function heGroupMenu(gi){
  const c = homeCfg(), g = c.groups[gi]; if (!g) return;
  const acts = [['Hernoemen', () => heRename(gi), 'edit'], ['Tool toevoegen', () => heAddTo(gi), 'plus']];
  if (gi > 0) acts.push(['Bovenaan zetten', () => { const d = homeCfg(); const [x] = d.groups.splice(gi, 1); d.groups.unshift(x); heSaveEdit(d); }, 'up']);
  if (gi < c.groups.length - 1) acts.push(['Onderaan zetten', () => { const d = homeCfg(); const [x] = d.groups.splice(gi, 1); d.groups.push(x); heSaveEdit(d); }, 'down']);
  if (c.groups.length > 1) acts.push(['Groep weghalen', () => heDelGroup(gi), 'trash']);
  openSheet(g.name, g.tools.length + (g.tools.length === 1 ? ' tool' : ' tools'), acts);
}
function heRename(gi){ const c = homeCfg(); askInput('Groep hernoemen', '', c.groups[gi].name, 'Opslaan', v => { v = v.trim(); if (!v) return; const oud = c.groups[gi].name; c.groups[gi].name = v.slice(0, 40); if (heGrOpen.delete(oud)) heGrOpen.add(c.groups[gi].name); heSaveEdit(c); }); }
function heAddGroup(){ askInput('Nieuwe groep', 'Naam van de groep', '', 'Toevoegen', v => { v = v.trim(); if (!v) return; const c = homeCfg(); c.groups.push({ name: v.slice(0, 40), tools: [] }); heSaveEdit(c); setTimeout(() => { if (current === 'homeedit' && !$('#sheet').classList.contains('on')) heAddTo(c.groups.length - 1); }, 250); }); }
/** Groep weg; de tools erin gaan naar de groep erboven (of eronder als het de eerste is). */
function heDelGroup(gi){
  const c = homeCfg(), g = c.groups[gi]; if (!g || c.groups.length < 2) return;
  const to = gi > 0 ? gi - 1 : 1, go = () => { const d = homeCfg(); const [x] = d.groups.splice(gi, 1); const tk = d.groups[gi > 0 ? gi - 1 : 0]; tk.tools.push(...x.tools); heSaveEdit(d, t('Groep {naam} weggehaald', { naam: t(x.name) })); };
  if (!g.tools.length) { go(); return; }
  askConfirm(t('Groep {naam} weghalen?', { naam: t(g.name) }), tn(g.tools.length, 'De {n} tool gaat naar {groep}.', 'De {n} tools gaan naar {groep}.', { groep: t(c.groups[to].name) }), 'Weghalen', go);
}
function heReset(){ askConfirm('Standaard herstellen?', 'Groepen, volgorde en verborgen tools gaan terug naar de standaardindeling. Je favorieten blijven.', 'Herstellen', () => { const was = homeCfg(); store.set('home', Object.assign(homeCopy(HOME_DEFAULT), { fav: was.fav, recent: was.recent, compact: was.compact, grouped: was.grouped, dash: was.dash, ov: was.ov, blok: was.blok, notes: was.notes, tip: was.tip, sub: was.sub, recentN: was.recentN })); /* je weergave (compact, groepen, Overzicht, Recent) blijft ook */ renderHome(); renderDash(); setDynamicShortcuts(); enterHomeEdit(); }); }

/* ---------- slepen (aan ⠿): binnen de favorieten, of tussen alle groepen ---------- */
(function(){
  let drag = null;
  const rowsIn = scope => [...document.querySelectorAll(scope)];
  function start(e){
    if (drag || !e.isPrimary || (e.pointerType === 'mouse' && e.button !== 0)) return; // één vinger, linkerknop
    const h = e.target && e.target.closest && e.target.closest('#he-p-tools .hedrag'); if (!h) return;
    const row = h.closest('.herow'), list = row.closest('.helist'); if (!row || !list) return;
    e.preventDefault();
    const r = row.getBoundingClientRect(), ghost = row.cloneNode(true);
    ghost.className += ' heghost'; ghost.setAttribute('aria-hidden', 'true'); ghost.removeAttribute('role'); ghost.style.width = r.width + 'px'; ghost.style.left = r.left + 'px'; ghost.style.top = r.top + 'px';
    document.body.appendChild(ghost);
    row.classList.add('hedragging');
    drag = { row, ghost, fav: !!list.dataset.fav, from: list.dataset.g, dy: e.clientY - r.top, y: e.clientY, y0: e.clientY, moved: false, id: e.pointerId, raf: 0 };
    try { h.setPointerCapture(e.pointerId); } catch (x) { }
    if (navigator.vibrate) navigator.vibrate(10);
    scroll();
  }
  function scroll(){
    if (!drag) return;
    if (!drag.moved) { drag.raf = requestAnimationFrame(scroll); return; } // pas meeschuiven als de vinger beweegt
    const edge = 90, y = drag.y, sp = y < edge ? -Math.ceil((edge - y) / 8) : y > innerHeight - edge ? Math.ceil((y - innerHeight + edge) / 8) : 0;
    if (sp) { const sc = document.querySelector('#s-homeedit main') || document.scrollingElement; const before = sc.scrollTop; sc.scrollTop += sp; if (sc.scrollTop === before) window.scrollBy(0, sp); place(); }
    drag.raf = requestAnimationFrame(scroll);
  }
  /** De rij zelf meeschuiven naar de plek onder de vinger (de schaduw volgt de vinger). */
  function place(){
    const d = drag; d.ghost.style.top = (d.y - d.dy) + 'px';
    const scope = d.fav ? '#he-fav .helist' : '#he-groups .helist';
    let best = null;
    for (const list of rowsIn(scope)) {
      const lr = list.getBoundingClientRect();
      if (d.y < lr.top - 24 || d.y > lr.bottom + 24) continue;
      const rows = [...list.querySelectorAll('.herow')].filter(x => x !== d.row);
      let before = null;
      for (const x of rows) { const rr = x.getBoundingClientRect(); if (d.y < rr.top + rr.height / 2) { before = x; break; } }
      best = { list, before }; break;
    }
    if (!best) return;
    const drop = best.list.querySelector('.hedrop');
    if (best.before) { if (d.row.nextSibling !== best.before) best.list.insertBefore(d.row, best.before); }
    else if (drop) best.list.insertBefore(d.row, drop);
    else if (best.list.lastElementChild !== d.row) best.list.appendChild(d.row);
  }
  function move(e){
    if (!drag || e.pointerId !== drag.id) return;
    e.preventDefault(); drag.y = e.clientY;
    if (!drag.moved && Math.abs(drag.y - drag.y0) > 8) drag.moved = true;
    if (drag.moved) place();
  }
  function end(e){
    if (!drag || (e && e.pointerId !== drag.id)) return;
    const d = drag; drag = null;
    cancelAnimationFrame(d.raf); d.ghost.remove(); d.row.classList.remove('hedragging');
    document.querySelectorAll('.heghost').forEach(g => g.remove());
    if (!e || e.type === 'pointercancel') { if (current === 'homeedit') enterHomeEdit(); return; }
    if (!d.moved) return; // alleen aangetikt: niets veranderd
    const c = homeCfg(), tk = d.row.dataset.t;
    if (d.fav) c.fav = [...document.querySelectorAll('#he-fav .helist .herow')].map(x => x.dataset.t);
    else c.groups.forEach((g, gi) => { const l = document.querySelector('#he-groups .helist[data-g="' + gi + '"]'); if (l) g.tools = [...l.querySelectorAll('.herow')].map(x => x.dataset.t); });
    const gi = heGroupOf(c, tk);
    heSaveEdit(c, !d.fav && gi >= 0 && String(gi) !== d.from ? t('{naam} staat nu in {groep}', { naam: heName(tk), groep: t(c.groups[gi].name) }) : '', (d.fav ? '#he-fav ' : '#he-groups ') + '[data-t="' + tk + '"] button.more');
  }
  /** Weg van het scherm (terug, app naar de achtergrond) tijdens het slepen: niets bewaren, schaduw weg. */
  window.heDragCancel = () => { if (drag) end(null); };
  document.addEventListener('visibilitychange', () => { if (document.hidden) window.heDragCancel(); });
  document.addEventListener('pointerdown', start);
  document.addEventListener('pointermove', move, { passive: false });
  document.addEventListener('pointerup', end);
  document.addEventListener('pointercancel', end);
})();
homeV1Store();
renderHome();
setTimeout(renderDash, 50);

// Snelle keuzes bij lang indrukken van het app-icoon: eerst je favorieten, aangevuld met de standaard
function setDynamicShortcuts(){
  // Opdracht geven (de assistent met de microfoon aan) als eerste, daarna je favorieten; niet als je de assistent verborg
  const opdr = TOOLS.ai && !playWeg('ai') && document.getElementById('s-ai') && !(homeCfg().hidden || []).includes('ai') ? [['ai-spreek', t('Opdracht geven'), TOOLS.ai[1], '🎙️']] : [];
  const list = homeCfg().fav.concat(['player', 'radio', 'podcasts', 'notes', 'redial']).filter((k, i, a) => TOOLS[k] && k !== 'skin' && !playWeg(k) && a.indexOf(k) === i).slice(0, 4 - opdr.length);
  Android.shortcutsDynamic(JSON.stringify(opdr.concat(list.map(k => [k, t(TOOLS[k][0]), TOOLS[k][1], TOOLS[k][2]]))));
}
addEventListener('taalchange', () => { try { setDynamicShortcuts(); } catch (e) { } });
setDynamicShortcuts();
