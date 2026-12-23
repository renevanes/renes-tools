/* Bankzaken → Overzicht: de tabbladen (Kort, Uitgaven, Vaste lasten, Verloop) en wat er bij de vaste lasten veranderde:
 * duurder geworden, nieuw, en betalingen per kwartaal of jaar die eraan komen. Alles wordt op de telefoon berekend uit je
 * afschriften; wat je gezien hebt en vanaf wanneer je het wilt weten, staat in de versleutelde opslag van Bankzaken zelf
 * (store.vastGezien, store.vastInst). Namen uit afschriften zijn tekst van buiten: altijd met esc(). */

const BK_DAG = 864e5;
// Twee betalingen met een jaar ertussen zijn bij een winkel, een restaurant of een reis meestal toeval, geen vaste last
const BK_GEEN_JAAR = new Set(['Boodschappen', 'Uit eten & drinken', 'Winkelen', 'Kleding', 'Persoonlijke verzorging', 'Vrije tijd & sport', 'Reizen & vakantie', 'Vervoer', 'Contant geld', 'Inkoop & materiaal', 'Reis- en autokosten', 'Representatie']);
const BK_PCT = [1, 3, 5, 10], BK_VOORAF = [14, 30, 60];
const BK_DUURDER_DAGEN = 365, BK_NIEUW_DAGEN = 120, BK_NIEUW_NA = 45, BK_OUD_DAGEN = 35, BK_MAX_GEZIEN = 200;
const bkTijdVan = d => new Date(d + 'T12:00:00').getTime();
const bkMediaan = a => { const s = a.slice().sort((x, y) => x - y); return s[Math.floor(s.length / 2)]; };

function bkVastInst(){
  const i = bk.store && bk.store.vastInst || {};
  return { pct: BK_PCT.includes(i.pct) ? i.pct : 3, dagen: BK_VOORAF.includes(i.dagen) ? i.dagen : 30 };
}
const bkVastDeel = a => { const m = bkMediaan(a); return a.filter(b => Math.abs(b - m) <= m * 0.15 + 100).length / a.length; }; // welk deel ongeveer gelijk is
/** Waar het bedrag (centen, op volgorde van datum) voor het laatst blijvend omhoog (teken 1) of omlaag (-1) ging:
 *  {i, van, naar}, of null. Blijvend = elke betaling sindsdien ligt duidelijk verder dan de (hooguit zes) betalingen
 *  ervoor. Wisselt een bedrag altijd al wat, dan moet het verschil groter zijn dan die wisselingen; ligt het vlak
 *  ervoor of erna door elkaar, dan is het geen prijs. min = het kleinste verschil in centen. */
function bkStap(bedragen, teken, zelden, pct, min){
  const n = bedragen.length;
  for (let i = n - 1; i >= 1; i--) {
    const voor = bedragen.slice(Math.max(0, i - 6), i), na = bedragen.slice(i);
    if (voor.length < (zelden ? 1 : 2)) break;
    const van = bkMediaan(voor.slice(-3)), naar = bkMediaan(na);
    const wissel = voor.length > 2 ? bkMediaan(voor.slice(1).map((b, j) => Math.abs(b - voor[j]))) : 0;
    const drempel = Math.max(min || 50, van * pct / 100, wissel);
    if (Math.min(...na.map(b => b * teken)) < Math.max(...voor.map(b => b * teken)) + drempel) continue;
    // Eén betaling na de stap is pas genoeg omhoog, en als het bedrag altijd vast was (of zelden betaald wordt)
    if (na.length < 2 && (teken < 0 || !zelden && !(voor.length >= 4 && voor.every(b => Math.abs(b - van) <= van * 0.01)))) continue;
    // Een rekening per kwartaal of jaar die op en neer gaat (water, energie) is met één hogere betaling niet duurder; elk jaar
    // wat erbij (een verzekering) wel
    if (na.length < 2 && zelden && voor.slice(-3).some((b, j, r) => j && (r[j - 1] - b) * teken > van * 0.05)) continue;
    // Met één betaling aan een kant lijkt een groot verschil op een eenmalige rekening, geen prijswijziging
    if (Math.min(na.length, voor.length) < 2 && Math.abs(naar - van) > van * 0.4) continue;
    return bkVastDeel(voor.slice(-3)) >= 0.6 && bkVastDeel(na) >= 0.6 ? { i, van, naar } : null;
  }
  return null;
}
/** Vaste lasten en abonnementen: dezelfde tegenpartij, regelmatig (week/maand/kwartaal/jaar), ongeveer hetzelfde bedrag
 *  (of voor en na een prijswijziging elk ongeveer hetzelfde). bedrag = wat het nu kost. */
function bkTerugkerend(){
  const groep = new Map(), begin = new Map(), pct = bkVastInst().pct;
  for (const tt of bk.store.tx) {
    if (!begin.has(tt.acc) || tt.d < begin.get(tt.acc)) begin.set(tt.acc, tt.d);
    if (tt.a >= 0 || !bkInZicht(tt.acc)) continue;
    const s = bkSoort(tt); if (s === 'neutraal' || s === 'tussen') continue;
    const k = bkVastSleutel(tt); if (!groep.has(k)) groep.set(k, []); groep.get(k).push(tt);
  }
  const uit = [], nu = bkTijdVan(bkVandaag());
  for (const [k, l] of groep) {
    if (l.length < 2) continue;
    l.sort((a, b) => a.d < b.d ? -1 : a.d > b.d ? 1 : 0);
    const d = []; for (let i = 1; i < l.length; i++) d.push(Math.round((bkTijdVan(l[i].d) - bkTijdVan(l[i - 1].d)) / BK_DAG));
    const iv = bkMediaan(d), laatst = l[l.length - 1], cat = bkCat(laatst);
    const soort = iv >= 6 && iv <= 8 ? ['wekelijks', 52 / 12] : iv >= 25 && iv <= 35 ? ['maandelijks', 1] : iv >= 85 && iv <= 95 ? ['per kwartaal', 1 / 3] : iv >= 350 && iv <= 380 ? ['jaarlijks', 1 / 12] : null;
    if (!soort) continue;
    const bedragen = l.map(tt => -tt.a), zelden = iv > 80;
    if (l.length === 2 && (iv < 350 || BK_GEEN_JAAR.has(cat) || Math.abs(bedragen[1] - bedragen[0]) > bedragen[0] * 0.15)) continue;
    // Wat het nu kost: na de laatste stap, ook een kleine; of het "duurder" heet, bepaalt de instelling hieronder
    const op = bkStap(bedragen, 1, zelden, 1, 10), neer = bkStap(bedragen, -1, zelden, 1, 10);
    const stap = op && neer ? (op.i > neer.i ? op : neer) : op || neer;
    if (bkVastDeel(bedragen) < 0.6 && (!stap || zelden && BK_GEEN_JAAR.has(cat))) continue;
    // Twee keer achter elkaar hetzelfde: dat is de prijs van nu, ook na twee wijzigingen kort na elkaar
    const [vorig, net] = bedragen.slice(-2), gelijk = Math.abs(net - vorig) <= Math.max(10, vorig * 0.01);
    const bedrag = gelijk ? net : stap ? stap.naar : bkMediaan(bedragen), volgende = rgDayAdd(laatst.d, Math.round(iv)); // een kalenderdatum ('JJJJ-MM-DD'): fmtDate verschuift hem niet
    const gestopt = nu - bkTijdVan(laatst.d) > iv * 1.6 * BK_DAG;
    const v = { k, naam: laatst.cp || laatst.ci, cat, soort: soort[0], bedrag, perMaand: Math.round(bedrag * soort[1]), laatst: laatst.d, volgende, gestopt, n: l.length, acc: laatst.acc };
    const duur = bkStap(bedragen, 1, zelden, pct);
    if (duur && (!neer || duur.i > neer.i) && bedrag - duur.van >= Math.max(50, duur.van * pct / 100) && nu - bkTijdVan(l[duur.i].d) <= BK_DUURDER_DAGEN * BK_DAG) v.duurder = { van: duur.van, naar: bedrag, sinds: l[duur.i].d };
    const eerste = bkTijdVan(l[0].d);
    if (nu - eerste <= BK_NIEUW_DAGEN * BK_DAG && eerste - bkTijdVan(begin.get(l[0].acc)) >= BK_NIEUW_NA * BK_DAG) v.nieuw = l[0].d;
    if (zelden) v.zelden = true;
    uit.push(v);
  }
  return uit.sort((a, b) => (a.gestopt - b.gestopt) || b.perMaand - a.perMaand);
}
/** Dezelfde tegenpartij op een privé- of zakelijke rekening. */
function bkVastSleutel(tt){ return bkRekSoort(tt.acc) + '|' + bkSleutel(tt); }

/** Wat er veranderde, per vaste last één regel, het belangrijkste eerst: [{v, wat: [{soort: duurder|komt|nieuw, id}]}].
 *  Het id verandert mee met de volgende keer (een nieuwe prijs, de betaling van volgend jaar). */
function bkVastNieuws(vast){
  const uit = [], nu = bkTijdVan(bkVandaag()), dagen = bkVastInst().dagen, volg = ['duurder', 'komt', 'nieuw'];
  for (const v of vast) {
    if (v.gestopt) continue;
    const wat = [], over = (bkTijdVan(v.volgende) - nu) / BK_DAG, erbij = (soort, d) => wat.push({ soort, id: [v.k, soort, d].join('|') });
    if (v.duurder) erbij('duurder', v.duurder.sinds);
    if (v.zelden && over >= -7 && over <= dagen) erbij('komt', v.volgende);
    if (v.nieuw) erbij('nieuw', v.nieuw);
    if (wat.length) uit.push({ v, wat });
  }
  return uit.sort((a, b) => volg.indexOf(a.wat[0].soort) - volg.indexOf(b.wat[0].soort) || b.v.perMaand - a.v.perMaand);
}
function bkVastGezien(){ return new Set(bk.store && Array.isArray(bk.store.vastGezien) ? bk.store.vastGezien : []); }
/** Wat je nog niet gezien hebt. */
function bkVastOpen(vast){ const g = bkVastGezien(); return bkVastNieuws(vast).map(x => ({ v: x.v, wat: x.wat.filter(w => !g.has(w.id)) })).filter(x => x.wat.length); }

function bkVastTekst(v, soort){
  if (soort === 'duurder') return t('Duurder: van {van} naar {naar} (+{pct}%) sinds {datum}', { van: bkEuro(v.duurder.van), naar: bkEuro(v.duurder.naar), pct: Math.round((v.duurder.naar - v.duurder.van) / Math.max(1, v.duurder.van) * 100), datum: bkDatum(v.duurder.sinds) });
  if (soort === 'komt') return t('Komt eraan: ongeveer {bedrag} rond {datum}', { bedrag: bkEuro(v.bedrag), datum: bkDatum(v.volgende) });
  return t('Nieuw sinds {datum}: {bedrag}', { datum: bkDatum(v.nieuw), bedrag: bkEuro(v.bedrag) });
}
/** Tabblad Vaste lasten: wat er veranderde of alle vaste lasten, één keuze tegelijk (geen lange pagina). Zonder eigen
 *  keuze eerst de veranderingen, als die er zijn. */
function bkVastPaneel(vast, open){
  const soort = bk.vastSoort || (open.length || !vast.length ? 'nieuws' : 'alles');
  return '<div class="card" id="bk-vast"><h2>' + esc(t('Vaste lasten en abonnementen')) + '</h2>'
    + '<select class="sel" id="bk-vast-soort" aria-label="' + esc(t('Vaste lasten tonen')) + '" onchange="bkVastSoort(this.value)">'
    + [['nieuws', t('Wat veranderde ({n})', { n: open.length })], ['alles', t('Alle vaste lasten ({n})', { n: vast.length })]].map(([k, n]) => '<option value="' + k + '"' + (k === soort ? ' selected' : '') + '>' + esc(n) + '</option>').join('') + '</select>'
    + (soort === 'alles' ? bkVastAlles(vast) : bkVastVeranderd(vast, open)) + '</div>';
}
function bkVastSoort(v){ bk.vastSoort = v; uiPagNul('bkn'); uiPagNul('bkv'); bkRender(); }
const bkVastRij = (v, klein, rechts) => '<button class="bk-tx" onclick="bkAlleenZet(' + jsq(v.k) + ',' + jsq(v.naam || '') + ',true)"><span class="bk-naam"><b translate="no">' + esc(v.naam || t('Onbekend')) + '</b>' + klein.map(k => '<small>' + esc(k) + '</small>').join('') + '</span>' + (rechts || '') + '</button>';
function bkVastVeranderd(vast, open){
  const pn = uiPagDeel('bkn', open, bkRender), aantal = l => l.reduce((s, x) => s + x.wat.length, 0), gezien = aantal(bkVastNieuws(vast)) > aantal(open), inst = bkVastInst();
  // Een oud afschrift: niet zeggen dat er niets veranderde. De rekening met vaste lasten die het verst achterloopt telt
  // (een rekening waar al een jaar niets op staat niet, zolang er andere zijn)
  const per = new Map(); for (const tt of bk.store.tx) if (bkInZicht(tt.acc) && tt.d > (per.get(tt.acc) || '')) per.set(tt.acc, tt.d);
  const datums = [...new Set(vast.map(v => v.acc))].map(a => per.get(a)).filter(Boolean).sort(), jaar = rgDayAdd(bkVandaag(), -365);
  const laatste = datums.find(d => d >= jaar) || datums[datums.length - 1] || '';
  const oud = laatste && bkTijdVan(bkVandaag()) - bkTijdVan(laatste) > BK_OUD_DAGEN * BK_DAG;
  const kies = (id, label, lijst, nu, tekst) => '<label class="f" for="bk-vast-' + id + '">' + esc(label) + '</label><select class="sel" id="bk-vast-' + id + '" onchange="bkVastZet(' + jsq(id) + ', this.value)">' + lijst.map(p => '<option value="' + p + '"' + (p === nu ? ' selected' : '') + '>' + esc(tekst(p)) + '</option>').join('') + '</select>';
  return (open.length ? '<div class="bk-uit">' + pn.rijen.map(x => '<div class="bk-nieuws">' + bkVastRij(x.v, x.wat.map(w => bkVastTekst(x.v, w.soort)))
      + '<button class="mini" onclick="bkVastZie(' + jsq(x.v.k) + ')" aria-label="' + esc(t('Gezien: {naam}', { naam: x.v.naam || t('Onbekend') })) + '">' + esc(t('Gezien')) + '</button></div>').join('') + '</div>' + pn.html
    : '<p class="note">' + esc(oud && vast.length ? t(per.size > 1 ? 'Op minstens één rekening is de nieuwste boeking van {datum}. Importeer een nieuwer afschrift om te zien wat er veranderde.' : 'Je nieuwste boeking is van {datum}. Importeer een nieuwer afschrift om te zien wat er veranderde.', { datum: bkDatum(laatste) }) : vast.length ? t('Niets duurder geworden, niets nieuws en geen kwartaal- of jaarbetaling die eraan komt.') : t('Nog geen vaste lasten gevonden. Daarvoor zijn een paar maanden aan afschriften nodig.')) + '</p>')
    + (open.length > 1 ? '<button class="big ghost" id="bk-vast-zie" onclick="bkVastZie()">' + esc(t('Alles gezien')) + '</button>' : '')
    + (gezien ? '<button class="big ghost" id="bk-vast-weer" onclick="bkVastWeer()">' + esc(t('Toon weer wat je al zag')) + '</button>' : '')
    + '<details class="help in" data-k="bk-vast-inst"><summary data-icon="settings">' + esc(t('Wanneer wil je het weten?')) + '</summary><div class="help-body">'
    + kies('pct', t('Duurder vanaf'), BK_PCT, inst.pct, p => t('{pct}% erbij', { pct: p })) + kies('dagen', t('Kwartaal- en jaarbetalingen'), BK_VOORAF, inst.dagen, p => t('{n} dagen van tevoren', { n: p }))
    + '<p>' + esc(t('Een prijs telt als duurder als elke betaling sindsdien hoger is dan daarvoor, en minstens 50 cent. Bankzaken kijkt naar al je afschriften, niet alleen naar de gekozen periode. Je krijgt hier geen melding van.')) + '</p></div></details>';
}
function bkVastAlles(vast){
  if (!vast.length) return '<p class="note">' + esc(t('Nog geen vaste lasten gevonden. Daarvoor zijn een paar maanden aan afschriften nodig.')) + '</p>';
  const actief = vast.filter(v => !v.gestopt), som = actief.reduce((s, v) => s + v.perMaand, 0), pv = uiPagDeel('bkv', vast, bkRender);
  return '<p class="note">' + t('Samen ongeveer <b>{bedrag}</b> per maand ({n} terugkerende betalingen).', { bedrag: esc(bkEuro(som)), n: actief.length }) + '</p>'
    + '<div>' + pv.rijen.map(v => bkVastRij(v, [t(v.cat) + ' · ' + t(v.soort) + ' · ' + (v.gestopt ? t('mogelijk gestopt (laatst {datum})', { datum: bkDatum(v.laatst) }) : t('volgende rond {datum}', { datum: fmtDate(v.volgende, { day: 'numeric', month: 'short' }) }))],
      '<span class="bk-bedrag' + (v.gestopt ? ' bk-neutraal' : '') + '">' + esc(bkEuro(v.bedrag)) + '</span>')).join('') + '</div>' + pv.html;
}
/** Bewaren en opnieuw tekenen; lukt het niet, dan blijft het zoals het was. De focus blijft op het tabblad. */
function bkVastBewaar(veld, waarde){
  const st = bk.store, was = st[veld];
  st[veld] = waarde;
  if (!bkSave()) { if (was === undefined) delete st[veld]; else st[veld] = was; }
  bkRender();
  const f = $('#bk-vast-soort'); if (f && (document.activeElement === document.body || !document.activeElement)) f.focus({ preventScroll: true });
}
/** Gezien: wat er bij één vaste last staat (k) of alles. */
function bkVastZie(k){
  if (!bk.store) return;
  const g = bkVastGezien();
  for (const x of bkVastOpen(bkTerugkerend())) if (!k || x.v.k === k) for (const w of x.wat) g.add(w.id);
  bk.vastSoort = 'nieuws'; // hier blijven, ook als er niets meer staat
  bkVastBewaar('vastGezien', [...g].slice(-BK_MAX_GEZIEN));
}
function bkVastWeer(){
  if (!bk.store) return;
  const nu = new Set(bkVastNieuws(bkTerugkerend()).flatMap(x => x.wat.map(w => w.id))); // alleen wat hier staat: een andere rekening houdt haar eigen
  bkVastBewaar('vastGezien', [...bkVastGezien()].filter(id => !nu.has(id)));
}
function bkVastZet(wat, waarde){
  if (!bk.store) return;
  uiPagNul('bkn'); bkVastBewaar('vastInst', Object.assign(bkVastInst(), { [wat]: Number(waarde) }));
}

// ---------- de tabbladen van het overzicht ----------
const BK_SUB = ['kort', 'uitgaven', 'vast', 'verloop'];
/** Eén overzicht in vier tabbladen; delen = {kort, uitgaven, vast, verloop} (html). Wat open stond of de focus had, blijft. */
function bkSubToon(delen, zak){
  const el = $('#bk-overzicht'), nu = BK_SUB.includes(bk.sub) ? bk.sub : 'kort';
  const naam = { kort: tc('bankzaken', 'Kort'), uitgaven: zak ? t('Kosten') : t('Uitgaven'), vast: t('Vaste lasten'), verloop: t('Verloop') };
  const uitgeklapt = new Set([...el.querySelectorAll('details[data-k]')].filter(d => d.open).map(d => d.dataset.k)), had = el.contains(document.activeElement) ? document.activeElement.id : '';
  el.innerHTML = '<div class="pctabs pc4 bk-sub" id="bk-sub" role="tablist" data-uitab aria-label="' + esc(t('Overzicht')) + '">'
    + BK_SUB.map(k => '<button role="tab" id="bk-st-' + k + '" data-tab="' + k + '" aria-controls="bk-sp-' + k + '" aria-selected="' + (k === nu) + '" tabindex="' + (k === nu ? 0 : -1) + '">' + esc(naam[k]) + '</button>').join('') + '</div>'
    + BK_SUB.map(k => '<div role="tabpanel" id="bk-sp-' + k + '" aria-labelledby="bk-st-' + k + '"' + (k === nu ? '' : ' hidden') + '>' + delen[k] + '</div>').join('');
  el.querySelectorAll('details[data-k]').forEach(d => { if (uitgeklapt.has(d.dataset.k)) d.open = true; uiHelpSync(d); });
  if (had) { const f = document.getElementById(had); if (f) f.focus({ preventScroll: true }); }
}
document.addEventListener('uitab', e => { if (e.target && e.target.id === 'bk-sub') bk.sub = e.detail; });
function bkSubNaar(k){ uiTab('#bk-sub', k, true); const b = document.getElementById('bk-st-' + k); if (b) b.focus({ preventScroll: true }); }

// ---------- alleen de boekingen van één naam ----------
/** Naar Boekingen met alleen deze tegenpartij; alles = over al je afschriften (de gekozen periode komt daarna terug). */
function bkAlleenZet(k, naam, alles){
  const p = $('#bk-periode'), was = p.value;
  bkTab('boekingen'); // wist een vorige keuze
  bk.alleen = { k, naam, was: alles && was !== 'alles' ? was : '' };
  if (alles) { p.value = 'alles'; $('#bk-eigen').hidden = true; }
  $('#bk-zoek').value = ''; $('#bk-cat').value = ''; uiPagNul('bk'); bkRender();
  const b = $('#bk-alleen button'); if (b) b.focus();
}
/** De keuze weg, en de periode van daarvoor terug (tenzij Rene intussen zelf een andere koos). */
function bkAlleenWeg(){
  const a = bk.alleen; bk.alleen = null;
  if (a && a.was && $('#bk-periode').value === 'alles') { $('#bk-periode').value = a.was; $('#bk-eigen').hidden = a.was !== 'eigen'; }
}
function bkAlleenStop(){ bkAlleenWeg(); uiPagNul('bk'); bkRender(); const z = $('#bk-zoek'); if (z) z.focus({ preventScroll: true }); }
function bkAlleenToon(){
  const el = $('#bk-alleen'); el.hidden = !bk.alleen; el.replaceChildren();
  if (!bk.alleen) return;
  const s = document.createElement('span'), b = document.createElement('button');
  s.translate = false; s.textContent = bk.alleen.naam || t('Onbekend');
  b.className = 'mini'; b.textContent = t('Toon weer alles'); b.onclick = bkAlleenStop;
  el.append(s, b);
}
