/* ---------- Overal zoeken ---------- */
const GS = {
  tools:    ['🧰', 'Tools', '', '', () => {}],
  inst:     ['⚙️', 'Instellingen', '', '', () => {}],
  notes:    ['📝', 'Notities', 'notes', 'notes-search', () => renderNotes()],
  contacts: ['👤', 'Contacten', 'contacts', 'ct-search', () => ctSearchDo()],
  sms:      ['💬', "Sms'jes", 'sms', 'sms-search', v => smsSearchDo(v)],
  wa:       ['🟢', 'WhatsApp', 'chats', 'chat-search', v => chatSearch(v)],
  calls:    ['📞', 'Oproepen', 'calls', 'calls-search', () => callsSearchDo()],
  tx:       ['🎙️', 'Uitgeschreven gesprekken', 'transcripts', 'tx-search', () => txSearchDo()],
  sleep:    ['🌙', 'Slaappraat', 'sleep', '', () => {}],
  checkin:  ['🙂', 'Check-in', 'checkin', '', () => {}],
  gebruik:  ['📊', 'Gebruik', 'gebruik', '', () => {}],
  music:    ['🎵', 'Muziek', 'music', 'mu-search', () => muRenderHistory()],
  history:  ['🔔', 'Meldingsgeschiedenis', 'history', 'history-search', () => { uiPagNul('hi'); historyData = {}; loadHistory(); }],
  agenda:   ['📅', 'Agenda', 'agenda', 'ag-zoek', () => { if (typeof agZoekNu === 'function') agZoekNu(); }]
};
/* ---------- zoeken in de app zelf: schermen, kaarten en instellingen ---------- */
const GS_SYN = {'authenticator': 'tweestapsverificatie 2fa totp eenmalige code codes inlogcode otp qr herstelcode herstelcodes google microsoft authy verificatie wachtwoord', 'wachtwoordkluis': 'wachtwoord wachtwoorden manager wachtwoordmanager password passwords inloggegevens inloggen kluis bitwarden keepass', 'beveiligingscheck': 'beveiliging veiligheid scan scannen malware spyware stalkerware virus hack gehackt afluisteren meekijken meeluisteren doorschakelen certificaat root', 'cpap-analyse': 'myair resmed ahi masker maskerafdichting maskerlekkage', 'foto bewerken': 'foto afbeelding plaatje bijsnijden croppen draaien roteren rechtzetten belichting helderheid contrast zwart-wit afdekken scan paspoort id-kaart', 'e-reader': 'epub ebook eboek e-boek boeken lezen tekst reader bibliotheek voorlezen voorlees helderheid nachtfilter blauw licht blauwlicht prettig ogen volle scherm', nieuws: 'nieuwsfeed rss atom feed krant kranten koppen artikelen nos nu.nl rijnmond news',toiletten: 'wc toilet plassen urinoir douche douchen openbaar tankstation verzorgingsplaats camping rolstoel invalidentoilet hoge nood', 'leesbare chats': 'whatsapp sleutel 64 cijfers versleuteld lezen', 'pdf bekijken': 'pdf lezen viewer openen afdrukken', formulieren: 'formulier toestemming reistoestemming invulhulp', 'tekst naar pdf': 'e-mail mail eml bericht', 'id-kopie': 'identiteitsbewijs identiteitskaart idkaart id-kaart paspoort BSN documentnummer afschermen anonimiseren watermerk identity passport redact redaction watermark', meldingen: 'notificaties melding geluid trillen stil dempen uitzetten', 'app-slot': 'vingerafdruk pincode slot vergrendelen beveiliging wachtwoord',
  backup: 'reservekopie back-up opslaan bewaren', 'telefoon-skin': 'startscherm launcher thuisscherm skin', weergave: 'tekstgrootte letters groot thema donker dark mode licht nachtmodus',
  foutrapport: 'fout crash probleem bug', modellen: 'taalmodel spraakmodel zoekmodel ai opslag ruimte downloaden verwijderen wifi', slaappraat: 'slapen slaap praten nacht snurken dromen microfoon', apparaten: 'bluetooth wifi airtag tracker smarttag tile scanner zoeken kwijt oortjes netwerk router apparaat buurt', 'check-in': 'checkin stemming humeur gevoel score cijfer dagboek bijhouden vraag werk hoe voel', agenda: 'kalender afspraak afspraken weeknummer weeknummers calendar appointment google', versleutel: 'wachtwoord encryptie geheim', batterij: 'accu energie stroom'};
let gsIndex = null;
function gsBuildIndex(){
  gsIndex = [];
  uiLater(document); // ook wat pas bij het eerste openen in een scherm komt, is te vinden
  const fold = tt => norm2(tt);
  // Detailschermen (één notitie, chat, route …) hebben iets nodig om te tonen: die niet los openen
  const DETAIL = ['erbook', 'ercontents', 'erset', 'nieuwsart', 'note', 'chat', 'smschat', 'track', 'txd', 'contact', 'cversion', 'autoed', 'podcast', 'podlijst', 'podep', 'podskip', 'sleepnight', 'cpapnacht', 'veiligitem', 'checkined', 'checkinq', 'apdev', 'agafspraak'];
  const tiles = []; // tegels op een overzicht (bijv. PDF): {to, title, key, sub}
  document.querySelectorAll('section.screen[id^="s-"]').forEach(sec => {
    const scr = sec.id.slice(2);
    if (['masterdata','cmedit','cmlog','cmwis','cmlijst','cmkaart','cmai','formulieren','idcopy','pdfcmp'].includes(scr)) return; // centrale gegevens en afgeleide concepten nooit indexeren
    if (typeof playWeg === 'function' && playWeg(scr)) return;
    if (scr === 'home' || scr === 'search' || DETAIL.includes(scr)) return;
    const h1 = sec.querySelector('.hdr h1'), screen = h1 ? h1.textContent.trim() : scr;
    // Eigen scherm van een tool (bijv. Terugzetten bij Alles back-uppen en bij WhatsApp backup): de naam van die tool eronder, zodat twee gelijke namen te onderscheiden zijn
    const ph = BACK[scr] && BACK[scr] !== 'home' && document.querySelector('#s-' + BACK[scr] + ' .hdr h1');
    const own = {scr, el: null, title: screen, sub: ph ? ph.textContent.trim() : 'Openen', key: fold(screen + ' ' + scr + ' ' + Object.keys(GS_SYN).filter(k => fold(screen).includes(k)).map(k => GS_SYN[k]).join(' '))};
    gsIndex.push(own);
    if (scr === 'cpap') return; // alleen de vaste schermnaam en zoekwoorden, geen metingen of maskernamen
    // Rijen op dit scherm (bijv. de losse onderdelen bij Terugzetten): hun namen horen bij dit scherm
    sec.querySelectorAll('.stlist .strow .sttxt b').forEach(b => { if (!b.closest('.play-weg')) own.key += ' ' + fold(b.textContent); });
    sec.querySelectorAll('.card').forEach(card => {
      if (card.classList.contains('play-weg')) return;
      const h = card.querySelector('h2, h3') || (card.matches('.bvz-stap') && card.querySelector('.setup-h')); if (!h) return; // een stap van Zelf nakijken: de kop staat in de summary
      const head = h.textContent.trim(); if (!head) return;
      const labels = [...card.querySelectorAll('label, .setrow > span, button.big, button.ghost, .chk')].filter(e => !e.closest('.play-weg')).map(e => e.textContent.trim()).filter(Boolean).slice(0, 12);
      const syn = Object.keys(GS_SYN).filter(k => fold(head).includes(k)).map(k => GS_SYN[k]).join(' ');
      // Kaart met dezelfde naam als het scherm (bijv. een instellingenscherm): één treffer, het scherm zelf
      if (head === screen) { own.key += ' ' + fold(labels.join(' ') + ' ' + syn); return; }
      gsIndex.push({scr, el: card, title: head, sub: screen, key: fold(head + ' ' + screen + ' ' + labels.join(' ') + ' ' + syn)});
    });
    // Tegels naar een eigen scherm: alleen de vaste tekst van de tegel (niet de inhoud van dat scherm)
    sec.querySelectorAll('.tiles .tile[onclick]').forEach(tile => {
      const m = /\bshow\(['"]([a-z]+)['"]\)/.exec(tile.getAttribute('onclick') || ''), b = tile.querySelector('b');
      if (!m || !b || tile.classList.contains('play-weg') || (typeof playWeg === 'function' && playWeg(m[1]))) return;
      const title = b.textContent.trim(), small = tile.querySelector('small');
      const syn = Object.keys(GS_SYN).filter(k => fold(title).includes(k)).map(k => GS_SYN[k]).join(' ');
      tiles.push({to: m[1], title, sub: screen, key: fold(title + ' ' + (small ? small.textContent : '') + ' ' + screen + ' ' + syn)});
    });
    // Rijen van een overzicht (hub) naar een eigen scherm: de naam van de rij (niet de stand eronder) hoort bij dat scherm
    sec.querySelectorAll('.stlist .strow[onclick]').forEach(row => {
      const m = /\b(?:show|jumpTo)\(['"]([a-z]+)['"]\)/.exec(row.getAttribute('onclick') || ''), b = row.querySelector('.sttxt b');
      if (!m || !b || m[1] === scr || row.classList.contains('play-weg') || (typeof playWeg === 'function' && playWeg(m[1]))) return;
      const title = b.textContent.trim(), syn = Object.keys(GS_SYN).filter(k => fold(title).includes(k)).map(k => GS_SYN[k]).join(' ');
      tiles.push({to: m[1], title, sub: screen, row: true, key: fold(title + ' ' + screen + ' ' + syn)});
    });
  });
  // Heeft het scherm van de tegel al een eigen treffer, dan krijgt die de woorden erbij; anders (bijv. ID-kopie) een treffer voor de tegel
  for (const x of tiles) {
    const own = gsIndex.find(i => i.scr === x.to && !i.el);
    if (own) own.key += ' ' + x.key; else if (!x.row) gsIndex.push({scr: x.to, el: null, title: x.title, sub: x.sub, key: x.key});
  }
}
function norm2(s){ return String(s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase(); }
function gsApp(q, max){
  if (!gsIndex) gsBuildIndex();
  const words = norm2(q).split(/\s+/).filter(Boolean);
  // Begin van een woord telt zwaarder dan midden in een woord ("stemming" vindt eerst Check-in, dan pas Bestemming)
  const begin = (t, w) => { let i = t.indexOf(w); while (i >= 0) { if (i === 0 || !/[a-z0-9]/.test(t[i - 1])) return true; i = t.indexOf(w, i + 1); } return false; };
  const hits = gsIndex.map((x, i) => { if (!words.every(w => x.key.includes(w))) return {x, i, s: 0}; const ti = norm2(x.title), w = words[0];
    return {x, i, s: begin(ti, w) ? 4 : begin(x.key, w) ? 3 : ti.includes(w) ? 2 : 1}; }).filter(h => h.s).sort((a, b) => b.s - a.s);
  return {items: hits.slice(0, max || GS_MAX).map(h => ({i: h.i, title: h.x.title, sub: h.x.sub})), total: hits.length};
}
/* Tools en Instellingen apart (wens van Rene, 19-12-2026: los zoeken op de tools en los op instellingen).
   Instellingen = een kaart op een scherm, of een scherm onder Instellingen of een instellingenscherm van een tool
   (een id met "set"). Tools = de tegels van het startscherm (met hun menu: losse app, favoriet …) en de andere
   schermen van een tool (zoals ID-kopie of Terugzetten). */
const GS_LOS = ['notes', 'history', 'agenda', 'tools', 'inst']; // in de interface gezocht, niet via Java
function gsIsInst(scr){
  for (let s = scr, n = 0; s && s !== 'home' && n < 10; s = BACK[s], n++) if (s === 'settings' || s.includes('set')) return true;
  return false;
}
/* De tegels van het startscherm: id van de tool → de tegel (ook verborgen tegels: zo vind je ze terug) */
function gsTegels(){
  const uit = [];
  for (const [id, tool] of Object.entries(TILE_TOOL)) {
    const el = document.getElementById(id), b = el && el.querySelector('b');
    if (!b || el.classList.contains('play-weg') || (typeof playWeg === 'function' && playWeg(tool))) continue;
    uit.push({ tool, naam: b.textContent.trim(), sub: TEGEL_UITLEG[id] || '' });
  }
  return uit;
}
function gsSplits(q){
  if (!gsIndex) gsBuildIndex();
  const words = gsWoorden(q), heeft = key => words.every(w => key.includes(w));
  const tegels = gsTegels(), metTegel = new Set(tegels.map(x => x.tool));
  const tools = [], inst = [];
  for (const x of tegels) {
    const naam = t(x.naam), own = gsIndex.find(i => i.scr === x.tool && !i.el);
    const syn = Object.keys(GS_SYN).filter(k => norm2(x.naam).includes(k) || norm2(naam).includes(k)).map(k => GS_SYN[k]).join(' ');
    const key = norm2(naam + ' ' + x.naam + ' ' + x.tool + ' ' + t(x.sub) + ' ' + x.sub + ' ' + syn) + (own ? ' ' + own.key : '');
    if (heeft(key)) tools.push({ tool: x.tool, title: naam, sub: t(x.sub), key });
  }
  gsApp(q, Infinity).items.forEach(h => { // alles: pas na het splitsen afkappen
    const it = gsIndex[h.i];
    if (!it.el && metTegel.has(it.scr)) return; // het scherm van een tool zelf: die staat al als tegel
    const key = it.key + ' ' + norm2(t(it.title));
    if (it.el || gsIsInst(it.scr)) inst.push({ i: h.i, title: it.title, sub: it.sub, key }); else tools.push({ i: h.i, title: it.title, sub: it.sub, key });
  });
  return { tools: { items: tools.slice(0, GS_MAX), total: tools.length }, inst: { items: inst.slice(0, GS_MAX), total: inst.length } };
}
function gsHistory(q){
  if (typeof isPlay === 'function' && isPlay()) return null;
  if (typeof Android.historyListBy !== 'function') return null;
  let d; try { d = JSON.parse(Android.historyListBy(q, '', GS_MAX)); } catch(e){ return null; }
  if (!d || !d.rows || !d.count) return null;
  return {items: d.rows.map(r => ({app: r.app || r.package, title: r.title, text: r.text, t: r.time})), total: d.count};
}
/* Een tool met extra ontgrendelen (op slot) laat in zoeken niets zien */
function gsDicht(k){ return !!GS[k] && typeof tsVerborgen === 'function' && tsVerborgen(tsTool(GS[k][2])); }
/* Waarin gezocht wordt (lege zoekbalk): alleen wat in deze versie bestaat en niet op slot staat */
function gsBronKeys(){
  const play = typeof isPlay === 'function' && isPlay();
  return Object.keys(GS).filter(k => k === 'tools' || k === 'inst' || (!gsDicht(k) && !(typeof playWeg === 'function' && playWeg(GS[k][2])) && (!play || k === 'notes' || k === 'agenda')));
}
function gsBronnen(){
  const ul = $('#gs-bronnen'); if (!ul) return;
  const keys = gsBronKeys().filter(k => k !== 'tools' && k !== 'inst');
  ul.innerHTML = ['tools', 'inst'].concat(keys).map(k => '<li>' + uiToolIcon(k) + '<span>' + esc(k === 'tools' ? t('Tools (de tegels van het startscherm)') : t(GS[k][1])) + '</span></li>').join('');
}
let gsTmr = null, gsId = 0, gsQ = '', gsData = {};
function gsInput(){
  const q = $('#gs-q').value.trim();
  clearTimeout(gsTmr);
  const on = q.length >= 2;
  $('#gs-res').style.display = on ? 'block' : 'none';
  $('#gs-hint').style.display = on ? 'none' : '';
  if (!on) { if (gsQ) Android.searchAll(''); gsQ = ''; gsData = {}; gsTab = 'alles'; gsPag = {}; gsStand(''); gsBronnen(); const tl = $('#gs-tabs'), wr = $('#gs-tabwrap'); if (tl) tl.innerHTML = ''; if (wr) wr.hidden = true; return; }
  if (q !== gsQ) gsPag = {}; // een andere zoekvraag: elk tabblad weer op de eerste pagina (het tabblad zelf blijft)
  // Vorige treffers blijven (gedimd) staan tot de nieuwe binnen zijn: geen verspringende pagina.
  const prev = gsData; gsQ = q; gsData = { ...gsSplits(q), notes: gsDicht('notes') ? null : gsNotes(q), history: gsDicht('history') ? null : gsHistory(q), agenda: gsDicht('agenda') ? null : gsAgenda(q), pending: !isPlay(), stale: {} };
  for (const k of Object.keys(GS)) if (!GS_LOS.includes(k) && prev[k]) gsData.stale[k] = prev[k];
  if (!isPlay() && typeof aiSearchSoon === 'function') aiSearchSoon(q); // op betekenis (als het zoekmodel er is); vóór gsRender: het tabblad Op betekenis weet dan dat er iets komt
  gsRender();
  if (isPlay()) return;
  gsTmr = setTimeout(() => { gsId = Android.searchAll(q); }, 300);
}
function gsAgenda(q){
  if (typeof Android.agendaZoek !== 'function') return null;
  let d; try { d = JSON.parse(Android.agendaZoek(q, '', '')); } catch (e) { return null; }
  const all = typeof agZonderJarig === 'function' ? agZonderJarig(d && d.items) : (d && d.items || []); // verjaardagen: niet als Contacten op slot staat
  return { items: all.slice(0, GS_MAX).map(it => ({ id: it.id, title: it.titel, dag: it.dag, van: it.van, heleDag: it.heleDag, plek: it.plek })), total: all.length };
}
function gsNotes(q){
  // Losse woorden: alle woorden ergens in de notitie (titel, tekst of lijstpunten), in elke volgorde
  const w = gsWoorden(q), out = [], heeft = s => w.every(x => s.includes(x));
  for (const n of notesGet()) {
    const label = noteLabel(n) || t('Zonder titel'), stored = n.title || '', text = (n.text || '').replace(/\s+/g, ' ');
    const punten = (n.items || []).map(i => i.text || '');
    if (!heeft(norm2(stored + '\n' + label + '\n' + text + '\n' + punten.join('\n')))) continue;
    // Fragment: het lijstpunt met de meeste woorden die niet al in titel of tekst staan (anders de tekst)
    const rest = w.filter(x => !norm2(label + ' ' + text).includes(x));
    let item = '', best = 0;
    for (const p of punten) { const n = rest.filter(x => norm2(p).includes(x)).length; if (n > best) { best = n; item = p; } }
    out.push({ id: n.id, title: label, snip: item || text, u: n.updated || 0 });
  }
  out.sort((a, b) => b.u - a.u);
  return { items: out.slice(0, GS_MAX), total: out.length };
}
window.onSearchAll = function(r){
  if (!r || r.id !== gsId || r.q !== gsQ) return;
  gsData.stale = gsData.stale || {};
  for (const k of Object.keys(GS)) if (!GS_LOS.includes(k)) { if (r[k]) gsData[k] = r[k]; if (r.done || r[k]) delete gsData.stale[k]; }
  if (r.done) { gsData.pending = false; gsData.stale = {}; }
  gsRender();
};
/* ---------- Treffers tonen: samenvatting en een tabblad per categorie (wens van Rene, 12-12-2026) ----------
   Tabblad Alles: per categorie de GS_SAMEN beste treffers, de categorieën op relevantie (de beste treffer eerst; bij
   gelijke stand de volgorde van GS). Een tabblad per categorie: alles wat de bron gaf, op relevantie, GS_PAGINA per
   pagina met een paginator. Zoeken op betekenis heeft een eigen tabblad. Relevantie (gsScore): de naam of titel gaat
   voor de inhoud (een functie die zo heet gaat voor een sms waarin het woord staat), daarna de nieuwste. */
const GS_SAMEN = 3, GS_PAGINA = 25, GS_MAX = 200;
let gsTab = 'alles', gsPag = {};
function gsWoorden(q){ return [...new Set(norm2(q).split(/\s+/).filter(Boolean))]; }
/* Wat de naam en wat de inhoud van een treffer is, per soort; en wanneer hij was (voor gelijke relevantie) */
const GS_VELD = {
  tools: x => [t(x.title), x.key], inst: x => [t(x.title), x.key],
  notes: x => [x.title, x.snip], contacts: x => [x.n, x.sub], sms: x => [x.name || x.address, x.text],
  wa: x => [x.chatName, (x.sender || '') + ' ' + (x.text || x.label || '')], calls: x => [x.name || x.number, x.number],
  tx: x => [x.name, x.text], music: x => [x.title, (x.artist || '') + ' ' + (x.album || '')], sleep: x => ['', x.text],
  checkin: x => [x.title, x.text], history: x => [x.title, (x.app || '') + ' ' + (x.text || '')], agenda: x => [x.title, x.plek]
};
function gsTijd(x){ return +(x.t || x.date || x.mtime || x.u || (x.dag ? Date.parse(x.dag) : 0)) || 0; }
/* Hoe goed een treffer past: 100 (de naam is precies de zoekvraag) tot 10 (gevonden op iets anders, zoals cijfers) */
function gsScore(naam, inhoud, q){
  const p = norm2(q).replace(/\s+/g, ' ').trim(), w = gsWoorden(q), n = norm2(naam), i = norm2(inhoud);
  if (!p) return 0;
  const begin = (tt, x) => { let k = tt.indexOf(x); while (k >= 0) { if (k === 0 || !/[a-z0-9]/.test(tt[k - 1])) return true; k = tt.indexOf(x, k + 1); } return false; };
  if (n) {
    if (n === p) return 100;
    if (n.startsWith(p)) return 90;
    if (begin(n, p)) return 80;
    if (w.every(x => begin(n, x))) return 70;
    if (w.every(x => n.includes(x))) return 60;
    // Een deel van de woorden in de naam, de rest in de inhoud (de tool Wachtwoordkluis bij "wachtwoord manager", een sms van Piet over taart)
    if (w.some(x => begin(n, x)) && w.every(x => (n + ' ' + i).includes(x))) return 50;
  }
  if (i) {
    if (begin(i, p)) return 40;
    if (i.includes(p)) return 35;
    if (w.every(x => begin(i, x))) return 30;
  }
  if (w.every(x => (n + ' ' + i).includes(x))) return 20;
  return 10;
}
/* De treffers van één soort op relevantie (één keer per zoekvraag en antwoord berekend) */
function gsRang(k, g){
  if (g._r && g._q === gsQ) return g._r;
  const veld = GS_VELD[k] || (x => ['', '']);
  g._r = g.items.map((x, n) => { const v = veld(x); return { x, n, s: gsScore(v[0] || '', v[1] || '', gsQ), tm: gsTijd(x) }; })
    // Instellingen: gsApp rangschikt al (met zoekwoorden en het begin van de titel); bij gelijke score die volgorde houden
    .sort((a, b) => b.s - a.s || b.tm - a.tm || a.n - b.n);
  g._q = gsQ; g._best = g._r.reduce((m, h) => Math.max(m, h.s), 0);
  return g._r;
}
function gsSnip(text, ql){
  text = String(text || ''); const w = gsWoorden(ql), low = norm2(text);
  let i = -1; for (const x of w) { const j = low.indexOf(x); if (j >= 0 && (i < 0 || j < i)) i = j; }
  if (i > 40 && low.length === text.length) text = '…' + text.slice(i - 30);
  return gsHl(text.length > 160 ? text.slice(0, 160) + '…' : text, ql);
}
/* Markeert elk zoekwoord (losse woorden), zonder accenten of hoofdletters te tellen */
function gsHl(text, ql){
  text = String(text || ''); const w = gsWoorden(ql), low = norm2(text);
  if (!w.length || low.length !== text.length) return hl(text, String(ql || '').toLowerCase());
  const aan = new Array(text.length).fill(false);
  for (const x of w) { let k = low.indexOf(x); while (k >= 0) { for (let j = k; j < k + x.length; j++) aan[j] = true; k = low.indexOf(x, k + x.length); } }
  let uit = '', i = 0;
  while (i < text.length) { let j = i; while (j < text.length && aan[j] === aan[i]) j++; uit += aan[i] ? '<mark>' + esc(text.slice(i, j)) + '</mark>' : esc(text.slice(i, j)); i = j; }
  return uit;
}
function gsItem(kind, x, ql){
  // Gevonden gegevens niet vertalen (translate="no"); alleen treffers in de app zelf (ui) wel
  const hl = gsHl;
  const gi = (title, sub, act, ui) => '<button class=gi data-k="' + kind + '" data-x="' + esc(JSON.stringify(act)) + '" onclick="gsOpen(this)"><b' + (ui ? '' : ' translate="no"') + '>' + title + '</b>' + (sub ? '<small' + (ui ? '' : ' translate="no"') + '>' + sub + '</small>' : '') + '</button>';
  switch (kind) {
    case 'notes': return gi(hl(x.title, ql), x.snip && x.snip !== x.title ? gsSnip(x.snip, ql) : '', {id: x.id});
    case 'contacts': return gi(x.n ? hl(x.n, ql) : esc(t('(zonder naam)')), esc(x.sub || ''), {k: x.k, id: x.id});
    case 'sms': return gi(esc(x.name || x.address || '') + ' <small style="display:inline">· ' + esc(fmtD(x.t)) + '</small>', gsSnip(x.text, ql), {thread: x.thread, name: x.name || ''});
    case 'wa': return gi(esc(x.chatName || '') + ' <small style="display:inline">· ' + esc(fmtD(x.t)) + '</small>', (x.sender && !x.me ? esc(x.sender) + ': ' : '') + gsSnip(x.text || x.label, ql), {chat: x.chat, name: x.chatName || ''});
    case 'calls': return gi(x.name || x.number ? hl(x.name || x.number, ql) : esc(t('Onbekend')), esc(t(x.label || '') + ' · ' + fmtD(x.date) + (x.number && x.number !== x.name ? ' · ' + x.number : '')), {ck: x.ck || '', cid: x.cid || '', number: x.number || ''});
    case 'tx': return gi(esc(x.name) + ' <small style="display:inline">· ' + esc(fmtD(x.mtime)) + '</small>', gsSnip(x.text, ql), {id: x.id, from: x.from});
    case 'music': return gi(hl(x.title || '', ql), hl(x.artist || '', ql) + ' · ' + esc(fmtD(x.t)), {t: x.t});
    case 'sleep': return gi(esc(typeof slNightName === 'function' ? slNightName(x.t) : fmtD(x.t)) + ' <small style="display:inline">· ' + esc(fmtTime(x.t, { hour: '2-digit', minute: '2-digit' })) + '</small>', gsSnip(x.text, ql), {night: x.night, clip: x.clip});
    case 'checkin': return gi(esc(x.title) + ' <small style="display:inline">· ' + esc(typeof ciKeyLabel === 'function' ? ciKeyLabel(x.p) : fmtD(x.t)) + '</small>', gsSnip(x.text, ql), {q: x.q, p: x.p});
    case 'inst': return gi(hl(t(x.title), ql), esc(t(x.sub)), {i: x.i}, true);
    case 'tools':
      if (!x.tool) return gi(hl(t(x.title), ql), esc(t(x.sub)), {i: x.i}, true); // een ander scherm van een tool
      // Een tegel: openen zoals op het startscherm, en ⋯ = het menu van de tegel (losse app, favoriet, snelkoppeling …)
      return '<div class="gs-tegel">' + gi('<span class="gs-tic" aria-hidden="true">' + uiToolIcon(x.tool) + '</span><span>' + hl(x.title, ql) + '</span>', esc(x.sub), {tool: x.tool}, true) +
        (TOOLS[x.tool] ? '<button class="icon-btn gs-tmenu" data-tool="' + x.tool + '" onclick="toolMenu(this.dataset.tool)" aria-label="' + esc(t('Meer voor {naam}', { naam: x.title })) + '">' + uiIcon('more') + '</button>' : '') + '</div>';
    case 'history': return gi(esc(x.app) + ' <small style="display:inline">· ' + esc(fmtD(x.t)) + '</small>', (x.title ? esc(x.title) + ': ' : '') + gsSnip(x.text, ql), {});
    case 'agenda': return gi(hl(x.title, ql), esc((x.heleDag ? t('Hele dag') : (x.van ? fmtHm(x.van) : '')) + (x.dag ? ' · ' + fmtDate(x.dag, 'kort') : '') + (x.plek ? ' · ' + x.plek : '')), { id: x.id });
  }
  return '';
}
/* De soorten met treffers, de best passende eerst */
function gsSoorten(){
  const st = gsData.stale || {}, volg = Object.keys(GS);
  return volg.filter(k => !gsDicht(k) && (gsData[k] || st[k]) && (gsData[k] || st[k]).total && (gsData[k] || st[k]).items.length)
    .map(k => { const g = gsData[k] || st[k]; gsRang(k, g); return { k, g, s: g._best }; })
    .sort((a, b) => (gsData.pending ? 0 : b.s - a.s) || volg.indexOf(a.k) - volg.indexOf(b.k)); // pas op relevantie als alles binnen is: geen verspringende kaarten
}
function gsAiItems(){
  if (isPlay() || typeof aiSearchRes === 'undefined' || !aiSearchRes || aiSearchRes.q !== gsQ) return null;
  if (aiSearchRes.pending) return { pending: true, n: 0 };
  const n = (aiSearchRes.items || []).filter(h => typeof aiHitGs !== 'function' || !gsDicht(aiHitGs(h)[0])).length;
  return n ? { n } : null;
}
function gsTot(g){ return g.total + (g.capped ? '+' : ''); }
function gsKop(k, g, meer){
  const naam = t(GS[k][1]), tot = gsTot(g);
  return '<h2>' + uiToolIcon(k) + '<span class=gsn>' + esc(naam) + '</span> <span class=n>' + tot + '</span>' +
    (meer ? '<button class=more data-k="' + k + '" aria-label="' + esc(t('Alle {n} tonen: {wat}', { n: tot, wat: naam })) + '" onclick="gsTabNaar(this.dataset.k)">' + t('Alle {n} ›', { n: tot }) + '</button>' : '') + '</h2>';
}
function gsTabs(soorten, ai){
  const knop = (tab, inhoud, label) => '<button role="tab" id="gs-tab-' + tab + '" data-tab="' + tab + '" aria-selected="' + (gsTab === tab) + '" tabindex="' + (gsTab === tab ? 0 : -1) + '" aria-controls="gs-res"' + (label ? ' aria-label="' + esc(label) + '"' : '') + '>' + inhoud + '</button>';
  return knop('alles', esc(t('Alles'))) + soorten.map(({ k, g }) => knop(k, uiToolIcon(k) + '<span>' + esc(t(GS[k][1])) + '</span><span class=pctabn>' + gsTot(g) + '</span>', t('{wat}: {n}', { wat: t(GS[k][1]), n: gsTot(g) }))).join('') +
    (ai ? knop('ai', uiIcon('sparkle') + '<span>' + esc(t('Op betekenis')) + '</span><span class=pctabn>' + (ai.pending ? '…' : ai.n) + '</span>') : '');
}
/* Paginator: Vorige, de paginanummers (met … bij veel pagina's) en Volgende; elk tikvlak 44 px */
function gsPager(k, pag, n){
  if (n <= 1) return '';
  const nrs = [];
  for (let p = 0; p < n; p++) if (p === 0 || p === n - 1 || Math.abs(p - pag) <= 1) nrs.push(p); else if (nrs[nrs.length - 1] !== -1) nrs.push(-1);
  const b = (p, inhoud, label, extra) => '<button class="gs-pg' + (extra || '') + '" data-k="' + k + '" data-p="' + p + '" onclick="gsPagina(this.dataset.k,+this.dataset.p)"' + (label ? ' aria-label="' + esc(label) + '"' : '') + (p === pag && !extra ? ' aria-current="page"' : '') + '>' + inhoud + '</button>';
  return '<nav class="gs-pager" aria-label="' + esc(t('Pagina\'s')) + '">' +
    (pag > 0 ? b(pag - 1, '‹', t('Vorige pagina'), ' gs-pv') : '<span class="gs-pg gs-pv" aria-hidden="true"></span>') +
    nrs.map(p => p < 0 ? '<span class="gs-pg gs-puit" aria-hidden="true">…</span>' : b(p, String(p + 1), t('Pagina {n} van {m}', { n: p + 1, m: n }))).join('') +
    (pag < n - 1 ? b(pag + 1, '›', t('Volgende pagina'), ' gs-pv') : '<span class="gs-pg gs-pv" aria-hidden="true"></span>') + '</nav>';
}
function gsRender(){
  const ql = gsQ, st = gsData.stale || {};
  const soorten = gsSoorten(), ai = gsAiItems();
  // Een tabblad dat (na een nieuwe zoekvraag) niets meer heeft: terug naar Alles, maar pas als het zoeken klaar is
  // Het tabblad Op betekenis wacht alleen als er echt een zoekopdracht gepland is of loopt
  const aiWacht = gsTab === 'ai' && typeof aiSearchSoon === 'function' && (aiSearchSoon.gepland === gsQ || (!!aiSearchRes && aiSearchRes.q === gsQ && !!aiSearchRes.pending));
  if (gsTab !== 'alles' && !gsData.pending && !aiWacht && !(gsTab === 'ai' ? ai : soorten.some(x => x.k === gsTab))) gsTab = 'alles';
  const lijst = $('#gs-tabs'), fTab = document.activeElement && document.activeElement.closest && document.activeElement.closest('#gs-tabs [role=tab]');
  if (lijst) { lijst.innerHTML = soorten.length || ai ? gsTabs(soorten, ai) : ''; const wr = $('#gs-tabwrap'); if (wr) wr.hidden = !(soorten.length || ai); }
  if (fTab && lijst) { const nb = lijst.querySelector('[data-tab="' + fTab.dataset.tab + '"]'); if (nb) nb.focus({ preventScroll: true }); }
  let html = '';
  if (gsTab === 'ai') html = typeof aiSearchHtml === 'function' ? aiSearchHtml(ql.toLowerCase()) : '';
  else if (gsTab !== 'alles') {
    const x = soorten.find(y => y.k === gsTab);
    if (x) {
      const r = gsRang(x.k, x.g), n = Math.ceil(r.length / GS_PAGINA), pag = Math.min(gsPag[x.k] || 0, Math.max(0, n - 1));
      const d = GS[x.k], tool = d[2] && !(typeof playWeg === 'function' && playWeg(d[2]));
      html = '<div class="card gsg gs-vol' + (gsData[x.k] ? '' : ' stale') + '" data-k="' + x.k + '">' + gsKop(x.k, x.g, false) +
        (n > 1 ? '<p class="gs-pinfo">' + esc(t('{a}–{b} van {n}', { a: pag * GS_PAGINA + 1, b: Math.min(r.length, (pag + 1) * GS_PAGINA), n: r.length })) + '</p>' : '') +
        r.slice(pag * GS_PAGINA, (pag + 1) * GS_PAGINA).map(h => gsItem(x.k, h.x, ql)).join('') + gsPager(x.k, pag, n) +
        (x.g.capped || x.g.total > r.length ? '<p class="hint gs-afgekapt">' + esc(t('Hier staan de eerste {n} die de bron gaf. Zoek preciezer, of open alles in de tool zelf.', { n: r.length })) + '</p>' : '') +
        (tool ? '<button class="big ghost gs-open" data-k="' + x.k + '" onclick="gsMore(this.dataset.k)">' + esc(t('Openen in {wat}', { wat: t(GS[x.k][1]) })) + '</button>' : '') + '</div>';
    }
  } else {
    html = soorten.map(({ k, g }) => {
      const r = gsRang(k, g);
      return '<div class="card gsg' + (gsData[k] ? '' : ' stale') + '">' + gsKop(k, g, g.total > GS_SAMEN || r.length > GS_SAMEN) + r.slice(0, GS_SAMEN).map(h => gsItem(k, h.x, ql)).join('') + '</div>';
    }).join('');
    if (ai && !ai.pending) html += '<button class="card gs-ai" onclick="gsTabNaar(\'ai\')">' + uiIcon('sparkle') + '<span>' + esc(tn(ai.n, 'Op betekenis: één treffer', 'Op betekenis: {n} treffers')) + '</span><span class="ui-icon" data-icon="chevron-right" aria-hidden="true"></span></button>';
  }
  const box = $('#gs-res'); if (!box) return;
  if ($('#gs-tab-' + gsTab)) box.setAttribute('aria-labelledby', 'gs-tab-' + gsTab); else box.removeAttribute('aria-labelledby');
  box.innerHTML = html || (gsData.pending || (ai && ai.pending) ? '<p class="gs-empty wacht">' + t('Zoeken…') : '<p class=gs-empty>' + t('Niets gevonden voor "{q}"', { q: esc(gsQ) })) + '</p>';
  if (html && gsData.pending && gsTab === 'alles') box.innerHTML += '<p class="gs-empty wacht" style="padding:8px 0">' + t('Verder zoeken…') + '</p>';
  // Voor TalkBack: één korte regel als het zoeken klaar is (niet bij elke tussenstand)
  if (!gsData.pending) { const n = box.querySelectorAll('.gi').length; gsStand(n ? tn(n, 'Eén treffer getoond', '{n} treffers getoond') : t('Niets gevonden')); }
}
function gsStand(tekst){ const el = $('#gs-stand'); if (el && el.textContent !== tekst) el.textContent = tekst; }
/* Naar een tabblad (ook vanuit de samenvatting: Alle N); bovenaan de treffers beginnen */
function gsTabNaar(tab, doorToets){
  gsTab = tab; gsRender();
  const lijst = $('#gs-tabs'), b = lijst && lijst.querySelector('[data-tab="' + tab + '"]');
  if (b) { b.scrollIntoView({ block: 'nearest', inline: 'center' }); if (doorToets !== false) b.focus({ preventScroll: true }); }
  const m = $('#s-search main'); if (m && m.scrollTop > 0) m.scrollTop = 0; window.scrollTo(0, 0);
}
function gsPagina(k, p){
  gsPag[k] = p; gsRender();
  const kop = $('#gs-res .gs-vol h2'); if (kop) { kop.tabIndex = -1; kop.focus({ preventScroll: true }); kop.scrollIntoView({ block: 'start' }); }
}
document.addEventListener('click', e => { const b = e.target.closest && e.target.closest('#gs-tabs [role=tab]'); if (b) gsTabNaar(b.dataset.tab); });
document.addEventListener('keydown', e => {
  if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(e.key)) return;
  const lijst = e.target.closest && e.target.closest('#gs-tabs'); if (!lijst) return;
  const tabs = [...lijst.querySelectorAll('[role=tab]')], at = tabs.indexOf(document.activeElement); if (at < 0) return;
  e.preventDefault();
  const i = e.key === 'Home' ? 0 : e.key === 'End' ? tabs.length - 1 : (at + (e.key === 'ArrowRight' ? 1 : -1) + tabs.length) % tabs.length;
  gsTabNaar(tabs[i].dataset.tab);
});
/* Openen in de tool zelf, met de zoekvraag (de knop onder een tabblad) */
function gsMore(k){
  const d = GS[k];
  jumpTo(d[2]);
  if (k === 'calls') Object.assign(callsF, { kind: 'all', period: 'all', from: '', to: '', who: 'all', dur: 'all', person: null });
  const inp = d[3] ? $('#' + d[3]) : null; if (inp) { inp.value = gsQ; if (k === 'calls') callsSyncUi(); d[4](gsQ); }
  if (d[3]) gsUsed[d[3]] = gsQ;
}
function gsOpen(el){
  const k = el.dataset.k; let x; try { x = JSON.parse(el.dataset.x); } catch(e){ return; }
  if (k === 'notes') jumpTo('note', () => openNote(x.id));
  else if (k === 'contacts') jumpTo('contact', () => ctOpen(x.k, x.id));
  else if (k === 'sms') jumpTo('smschat', () => openSms(x.thread, x.name));
  else if (k === 'wa') jumpTo('chat', () => openChat(x.chat, x.name));
  else if (k === 'calls') { if (x.ck) jumpTo('contact', () => ctOpen(x.ck, x.cid)); else gsMoreCalls(x.number); }
  else if (k === 'tx') jumpTo('txd', () => txOpen(x.id, x.from));
  else if (k === 'music') { jumpTo('music'); setTimeout(() => muOpen(x.t), 50); }
  else if (k === 'sleep') { slNightId = String(x.night || ''); slFocusClip = x.clip || (x.t ? 't:' + x.t : ''); slFilterV = 'praten'; jumpTo('sleepnight'); }
  else if (k === 'checkin') ciFromHit(x);
  else if (k === 'history') gsMore('history');
  else if (k === 'agenda' && typeof agOpen === 'function') jumpTo('agafspraak', () => agOpen(x.id));
  else if (k === 'tools' && x.tool) { const tg = Object.keys(TILE_TOOL).find(id => TILE_TOOL[id] === x.tool), el = tg && document.getElementById(tg); if (el) el.click(); }
  else if (k === 'tools' || k === 'inst') {
    const it = gsIndex && gsIndex[x.i]; if (!it) return;
    jumpTo(it.scr);
    if (it.el) setTimeout(() => { uiOpenTo(it.el); it.el.scrollIntoView({block: 'start', behavior: 'smooth'}); it.el.classList.add('gsflash'); setTimeout(() => it.el.classList.remove('gsflash'), 1600); }, 120);
  }
}
function gsMoreCalls(num){
  jumpTo('calls'); Object.assign(callsF, { kind: 'all', period: 'all', from: '', to: '', who: 'all', dur: 'all', person: null });
  const i = $('#calls-search'); if (i) { i.value = num || gsQ; gsUsed['calls-search'] = i.value; callsSyncUi(); callsSearchDo(); }
}
/* Zoekterm die overal-zoeken in een tool heeft gezet: weghalen als je die tool later gewoon via de tegel opent. */
const gsUsed = {};
function gsResetTool(name){
  const d = Object.values(GS).find(x => x[2] === name); if (!d || !d[3]) return;
  const inp = $('#' + d[3]);
  if (inp && gsUsed[d[3]] != null && inp.value === gsUsed[d[3]]) { inp.value = ''; delete gsUsed[d[3]]; d[4](''); }
}

