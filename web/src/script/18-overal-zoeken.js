/* ---------- Overal zoeken ---------- */
const GS = {
  app:      ['⚙️', 'In de app: functies en instellingen', '', '', () => {}],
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
  history:  ['🔔', 'Meldingsgeschiedenis', 'history', 'history-search', () => { historyLimit = 200; loadHistory(); }],
  agenda:   ['📅', 'Agenda', 'agenda', 'ag-zoek', () => { if (typeof agZoekNu === 'function') agZoekNu(); }]
};
/* ---------- zoeken in de app zelf: schermen, kaarten en instellingen ---------- */
const GS_SYN = {'beveiligingscheck': 'beveiliging veiligheid scan scannen malware spyware stalkerware virus hack gehackt afluisteren meekijken meeluisteren doorschakelen certificaat root', 'cpap-analyse': 'myair resmed ahi masker maskerafdichting maskerlekkage', 'foto bewerken': 'foto afbeelding plaatje bijsnijden croppen draaien roteren rechtzetten belichting helderheid contrast zwart-wit afdekken scan paspoort id-kaart', 'e-reader': 'epub ebook eboek e-boek boeken lezen tekst reader bibliotheek voorlezen voorlees helderheid nachtfilter blauw licht blauwlicht prettig ogen volle scherm', nieuws: 'nieuwsfeed rss atom feed krant kranten koppen artikelen nos nu.nl rijnmond news',toiletten: 'wc toilet plassen urinoir douche douchen openbaar tankstation verzorgingsplaats camping rolstoel invalidentoilet hoge nood', 'leesbare chats': 'whatsapp sleutel 64 cijfers versleuteld lezen', 'pdf bekijken': 'pdf lezen viewer openen afdrukken', formulieren: 'formulier toestemming reistoestemming invulhulp', 'tekst naar pdf': 'e-mail mail eml bericht', 'id-kopie': 'identiteitsbewijs identiteitskaart idkaart id-kaart paspoort BSN documentnummer afschermen anonimiseren watermerk identity passport redact redaction watermark', meldingen: 'notificaties melding geluid trillen stil dempen uitzetten', 'app-slot': 'vingerafdruk pincode slot vergrendelen beveiliging wachtwoord',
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
function gsApp(q){
  if (!gsIndex) gsBuildIndex();
  const words = norm2(q).split(/\s+/).filter(Boolean);
  // Begin van een woord telt zwaarder dan midden in een woord ("stemming" vindt eerst Check-in, dan pas Bestemming)
  const begin = (t, w) => { let i = t.indexOf(w); while (i >= 0) { if (i === 0 || !/[a-z0-9]/.test(t[i - 1])) return true; i = t.indexOf(w, i + 1); } return false; };
  const hits = gsIndex.map((x, i) => { if (!words.every(w => x.key.includes(w))) return {x, i, s: 0}; const ti = norm2(x.title), w = words[0];
    return {x, i, s: begin(ti, w) ? 4 : begin(x.key, w) ? 3 : ti.includes(w) ? 2 : 1}; }).filter(h => h.s).sort((a, b) => b.s - a.s);
  return {items: hits.slice(0, 6).map(h => ({i: h.i, title: h.x.title, sub: h.x.sub})), total: Math.min(hits.length, 6)};
}
function gsHistory(q){
  if (typeof isPlay === 'function' && isPlay()) return null;
  if (typeof Android.historyListBy !== 'function') return null;
  let d; try { d = JSON.parse(Android.historyListBy(q, '', 4)); } catch(e){ return null; }
  if (!d || !d.rows || !d.count) return null;
  return {items: d.rows.map(r => ({app: r.app || r.package, title: r.title, text: r.text, t: r.time})), total: d.count};
}
/* Een tool met extra ontgrendelen (op slot) laat in zoeken niets zien */
function gsDicht(k){ return !!GS[k] && typeof tsVerborgen === 'function' && tsVerborgen(tsTool(GS[k][2])); }
/* Waarin gezocht wordt (lege zoekbalk): alleen wat in deze versie bestaat en niet op slot staat */
function gsBronKeys(){
  const play = typeof isPlay === 'function' && isPlay();
  return Object.keys(GS).filter(k => k === 'app' || (!gsDicht(k) && !(typeof playWeg === 'function' && playWeg(GS[k][2])) && (!play || k === 'notes' || k === 'agenda')));
}
function gsBronnen(){
  const ul = $('#gs-bronnen'); if (!ul) return;
  const keys = gsBronKeys().filter(k => k !== 'app').concat('app');
  ul.innerHTML = keys.map(k => '<li>' + uiToolIcon(k) + '<span>' + esc(k === 'app' ? t('Functies en instellingen van de app') : t(GS[k][1])) + '</span></li>').join('');
}
let gsTmr = null, gsId = 0, gsQ = '', gsData = {};
function gsInput(){
  const q = $('#gs-q').value.trim();
  clearTimeout(gsTmr);
  const on = q.length >= 2;
  $('#gs-res').style.display = on ? 'block' : 'none';
  $('#gs-hint').style.display = on ? 'none' : '';
  if (!on) { if (gsQ) Android.searchAll(''); gsQ = ''; gsData = {}; gsStand(''); gsBronnen(); return; }
  // Vorige treffers blijven (gedimd) staan tot de nieuwe binnen zijn: geen verspringende pagina.
  const prev = gsData; gsQ = q; gsData = { app: gsApp(q), notes: gsDicht('notes') ? null : gsNotes(q), history: gsDicht('history') ? null : gsHistory(q), agenda: gsDicht('agenda') ? null : gsAgenda(q), pending: !isPlay(), stale: {} };
  for (const k of Object.keys(GS)) if (!['notes', 'app', 'history', 'agenda'].includes(k) && prev[k]) gsData.stale[k] = prev[k];
  gsRender();
  if (isPlay()) return;
  gsTmr = setTimeout(() => { gsId = Android.searchAll(q); }, 300);
  if (typeof aiSearchSoon === 'function') aiSearchSoon(q); // op betekenis (als het zoekmodel er is)
}
function gsAgenda(q){
  if (typeof Android.agendaZoek !== 'function') return null;
  let d; try { d = JSON.parse(Android.agendaZoek(q, '', '')); } catch (e) { return null; }
  const all = d && d.items || [];
  return { items: all.slice(0, 5).map(it => ({ id: it.id, title: it.titel, dag: it.dag, van: it.van, heleDag: it.heleDag, plek: it.plek })), total: all.length };
}
function gsNotes(q){
  const ql = q.toLowerCase(), out = [];
  for (const n of notesGet()) {
    const label = noteLabel(n) || t('Zonder titel'), stored = n.title || '', text = (n.text || '').replace(/\s+/g, ' ');
    const item = (n.items || []).find(i => (i.text || '').toLowerCase().includes(ql));
    if (stored.toLowerCase().includes(ql) || label.toLowerCase().includes(ql) || text.toLowerCase().includes(ql) || item) out.push({ id: n.id, title: label, snip: item ? item.text : text, u: n.updated || 0 });
  }
  out.sort((a, b) => b.u - a.u);
  return { items: out.slice(0, 5), total: out.length };
}
window.onSearchAll = function(r){
  if (!r || r.id !== gsId || r.q !== gsQ) return;
  gsData.stale = gsData.stale || {};
  for (const k of Object.keys(GS)) if (!['notes', 'app', 'history', 'agenda'].includes(k)) { if (r[k]) gsData[k] = r[k]; if (r.done || r[k]) delete gsData.stale[k]; }
  if (r.done) { gsData.pending = false; gsData.stale = {}; }
  gsRender();
};
function gsSnip(text, ql){
  text = String(text || ''); const i = text.toLowerCase().indexOf(ql);
  if (i > 40) text = '…' + text.slice(i - 30);
  return hl(text.length > 160 ? text.slice(0, 160) + '…' : text, ql);
}
function gsItem(kind, x, ql){
  // Gevonden gegevens niet vertalen (translate="no"); alleen treffers in de app zelf (ui) wel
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
    case 'app': return gi(hl(t(x.title), ql), esc(t(x.sub)), {i: x.i}, true);
    case 'history': return gi(esc(x.app) + ' <small style="display:inline">· ' + esc(fmtD(x.t)) + '</small>', (x.title ? esc(x.title) + ': ' : '') + gsSnip(x.text, ql), {});
    case 'agenda': return gi(hl(x.title, ql), esc((x.heleDag ? t('Hele dag') : (x.van ? fmtHm(x.van) : '')) + (x.dag ? ' · ' + fmtDate(x.dag, 'kort') : '') + (x.plek ? ' · ' + x.plek : '')), { id: x.id });
  }
  return '';
}
function gsRender(){
  const ql = gsQ.toLowerCase();
  const st = gsData.stale || {};
  const html = Object.keys(GS).filter(k => !gsDicht(k) && (gsData[k] || st[k]) && (gsData[k] || st[k]).total).map(k => {
    const g = gsData[k] || st[k], d = GS[k], tot = g.total + (g.capped ? '+' : '');
    const naam = t(d[1]);
    return '<div class="card gsg' + (gsData[k] ? '' : ' stale') + '"><h2>'+uiToolIcon(k) + '<span class=gsn>' + esc(naam) + '</span> <span class=n>' + tot + '</span>' +
      (g.total > g.items.length ? '<button class=more data-k="' + k + '" aria-label="' + esc(t('Alle {n} tonen: {wat}', { n: tot, wat: naam })) + '" onclick="gsMore(this.dataset.k)">' + t('Alle {n} ›', { n: tot }) + '</button>' : '') + '</h2>' +
      g.items.map(x => gsItem(k, x, ql)).join('') + '</div>';
  }).join('');
  const ai = !isPlay() && typeof aiSearchHtml === 'function' ? aiSearchHtml(ql) : '';
  $('#gs-res').innerHTML = (ai + html) || (gsData.pending ? '<p class="gs-empty wacht">' + t('Zoeken…') : '<p class=gs-empty>' + t('Niets gevonden voor "{q}"', { q: esc(gsQ) })) + '</p>';
  if (html && gsData.pending) $('#gs-res').innerHTML += '<p class="gs-empty wacht" style="padding:8px 0">' + t('Verder zoeken…') + '</p>';
  // Voor TalkBack: één korte regel als het zoeken klaar is (niet bij elke tussenstand)
  if (!gsData.pending) { const n = $('#gs-res').querySelectorAll('.gi').length; gsStand(n ? tn(n, 'Eén treffer getoond', '{n} treffers getoond') : t('Niets gevonden')); }
}
function gsStand(tekst){ const el = $('#gs-stand'); if (el && el.textContent !== tekst) el.textContent = tekst; }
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
  else if (k === 'app') {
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

