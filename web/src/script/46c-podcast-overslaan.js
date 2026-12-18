/* ---------- Podcasts: reclame, begin en einde overslaan (PodcastOverslaan.java) ----------
 * Reclame: hoofdstukken uit de feed (Podcasting 2.0) die reclame of sponsor heten. Begin en einde: per podcast een
 * vast aantal seconden. De speler meldt wat hij oversloeg (pcSt.skip); bij reclame en begin met Terug. */
const PK_SEC = [0, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 300];
let pkPod = null, pkGezien = 0;

function pkInst(){ return typeof Android.podOverslaan === 'function' ? rdJson(Android.podOverslaan(), {}) : null; }

/** "45 seconden", "1 minuut", "1 min 30 s"; 0 = Niet. */
function pkSecTxt(s){
  s = +s || 0;
  if (!s) return tc('duur', 'Niet');
  if (s < 60) return tn(s, '{n} seconde', '{n} seconden');
  if (s % 60 === 0) return tn(s / 60, '{n} minuut', '{n} minuten');
  return t('{m} min {s} s', { m: Math.floor(s / 60), s: s % 60 });
}

/*
 * Werkt reclame overslaan bij deze podcast? 'aan' (de nieuwste afleveringen geven hoofdstukken mee en het staat aan), 'deel'
 * (een deel ervan), 'uit' (hoofdstukken, maar uitgezet), 'geen' (geen hoofdstukken) of '' (nog onbekend: de feed is sinds
 * deze versie nog niet bijgewerkt). Het zegt alleen dat het kán: of er een hoofdstuk reclame heet, weet je pas bij het luisteren. p = een gevolgde podcast (hs/hsVan
 * uit Podcasts.updateSub) of {id, items} van de open podcast.
 */
function pkStatus(p, inst){
  if (!p) return '';
  let hs = p.hs, van = p.hsVan;
  if (Array.isArray(p.items)) {
    const l = p.items.slice(0, 10);
    if (!l.length || !l.some(e => 'ch' in e)) return '';
    hs = l.filter(e => e.ch).length; van = l.length;
  }
  if (hs == null || !van) return '';
  if (!hs) return 'geen';
  inst = inst || pkInst();
  if (!inst) return '';
  const eigen = (inst.per || {})[p.id] || {};
  if (!('reclame' in eigen ? eigen.reclame : inst.reclame !== false)) return 'uit';
  return hs < van ? 'deel' : 'aan';
}
/* De regel onder de kop van een podcast: kort wat de reclamefilter hier doet */
function pkRcRegel(){
  const el = $('#pd-rc'); if (!el) return;
  const st = pdFeed && pdPod ? pkStatus({ id: pdPod.id, items: pdFeed.items || [] }) : '';
  el.classList.toggle('aan', st === 'aan' || st === 'deel');
  const tekst = st === 'aan' ? t('Reclame overslaan werkt hier') : st === 'deel' ? t('Reclame overslaan werkt bij een deel van de afleveringen')
    : st === 'uit' ? t('Reclame overslaan staat uit') : t('Reclame overslaan kan hier niet');
  el.innerHTML = !st ? '' : uiIcon('scissors') + '<span>' + esc(tekst) + '</span>';
}

/* Instellingen van deze podcast (podskip, de schuifjes op de podcast): vanzelf downloaden (als je hem volgt), eigen
 * instellingen voor overslaan, volume en beluisterd (met een app die podOverslaan kent), en op startscherm, delen, ontvolgen. */
function enterPodSkip(){
  if (pdPod) pkPod = { id: pdPod.id, title: pdPod.title || '' };
  pkRender();
}
function pkRender(){
  const kan = pkInst(), inst = kan || {}, eigen = (inst.per || {})[pkPod && pkPod.id] || {}, std = inst.reclame !== false;
  $('#pk-pod').textContent = pkPod ? pkPod.title : '';
  const volgt = !!$('#pd-sub').dataset.on;
  $('#pk-dl-k').hidden = !volgt;
  if (volgt) {
    const on = pdDlOn(), b = $('#pk-dl'), pr = rdJson(Android.podDlPrefs(), {});
    b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false');
    const wat = pr.periode !== false ? t('Wat je nog niet beluisterde van {periode}', { periode: psPeriodeTxt(pr.periodeDagen) }) : t('De nieuwste 3 die je nog niet beluisterde');
    $('#pk-dl-n').textContent = pr.wifiOnly ? t('{wat}, alleen via wifi', { wat }) : wat;
  }
  $('#pk-delen').hidden = !(pdPod && pdPod.link);
  $('#pk-over').hidden = !(pdFeed && pdFeed.pod && pdFeed.pod.desc);
  $('#pk-volg').hidden = !volgt;
  ['#pk-reclame-k', '#pk-intro-k', '#pk-af-k', '#pk-help'].forEach(s => { $(s).hidden = !kan; });
  if (typeof pkEigenRender === 'function') pkEigenRender(kan, eigen);
  if (!kan) { $('#pk-gelijk-k').hidden = true; return; }
  const r = $('#pk-reclame');
  r.options[0].textContent = std ? t('Zoals bij alle podcasts (aan)') : t('Zoals bij alle podcasts (uit)');
  r.value = 'reclame' in eigen ? (eigen.reclame ? '1' : '0') : '';
  for (const [id, v] of [['#pk-intro', eigen.intro || 0], ['#pk-outro', eigen.outro || 0]]) {
    const sel = $(id), waarden = PK_SEC.includes(v) ? PK_SEC : PK_SEC.concat([v]).sort((a, b) => a - b);
    sel.innerHTML = waarden.map(s => '<option value="' + s + '">' + esc(pkSecTxt(s)) + '</option>').join('');
    sel.value = String(v);
  }
  pkGelijkVul(inst, eigen);
  pkAfVul($('#pk-afsec'), PK_AFSEC, 'afSec' in eigen ? eigen.afSec : '', pkAfSecTxt, pkAfSecTxt(pkAfStd(inst).sec));
  pkAfVul($('#pk-afpct'), PK_AFPCT, 'afPct' in eigen ? eigen.afPct : '', pkAfPctTxt, pkAfPctTxt(pkAfStd(inst).pct));
  // Geeft de feed hoofdstukken mee? Alleen dan kan reclame herkend worden
  const items = (pdFeed && pdFeed.pod && pkPod && pdFeed.pod.id === pkPod.id && pdFeed.items) || [];
  const met = items.filter(e => e.ch).length;
  // Een feed die nog van vóór deze functie bewaard is, weet het nog niet: dan niets zeggen
  $('#pk-ch').textContent = !items.length || !items.some(e => 'ch' in e) ? '' : met
    ? t('Deze podcast geeft bij {n} van de {totaal} afleveringen hoofdstukken mee: daaraan herkent de speler reclame.', { n: met, totaal: items.length })
    : t('Deze podcast geeft geen hoofdstukken mee, dus reclame herkennen lukt hier (nog) niet. Begin en einde overslaan werkt wel.');
}
function pkSave(){
  const inst = pkInst(); if (!inst || !pkPod || !pkPod.id) return;
  const per = inst.per || {}, e = {};
  const r = $('#pk-reclame').value;
  if (r) e.reclame = r === '1';
  const intro = +$('#pk-intro').value || 0, outro = +$('#pk-outro').value || 0;
  if (intro) e.intro = intro;
  if (outro) e.outro = outro;
  const gl = $('#pk-gelijk') ? $('#pk-gelijk').value : '';
  if (gl) e.gelijk = gl;
  const afs = $('#pk-afsec').value, afp = $('#pk-afpct').value;
  if (afs !== '') e.afSec = +afs;
  if (afp !== '') e.afPct = +afp;
  if (typeof pkEigenSave === 'function') pkEigenSave(e);
  if (Object.keys(e).length) per[pkPod.id] = e; else delete per[pkPod.id];
  inst.per = per;
  const fout = Android.podOverslaanZet(JSON.stringify(inst));
  if (fout) toast(t(fout));
  pkRender();
  if (typeof pkRcRegel === 'function') pkRcRegel();
}
function pkDelen(){ if (pdPod && pdPod.link) Android.podShare(pdPod.title || '', pdPod.link); }

/* ---------- Als beluisterd markeren (PodcastAf.java) ----------
 * Stop je binnen de drempel (nog minder dan afSec seconden over, of afPct procent gehoord), dan telt de aflevering als
 * beluisterd. 0 seconden / 100% = dat deel uit. Per podcast eigen waarden in per[id].afSec/afPct. */
const PK_AFSEC = [0, 15, 30, 45, 60, 90, 120, 180, 300], PK_AFPCT = [100, 90, 95, 97, 98, 99];
function pkAfStd(inst){
  inst = inst || {};
  const sec = Number.isFinite(+inst.afSec) && inst.afSec !== undefined ? +inst.afSec : 60;
  const pct = Number.isFinite(+inst.afPct) && inst.afPct !== undefined ? +inst.afPct : 98;
  return { sec, pct };
}
function pkAfSecTxt(s){ s = +s || 0; return s ? pkSecTxt(s) : t('Uit'); }
function pkAfPctTxt(p){ p = +p || 100; return p >= 100 ? t('Uit') : fmtNum(p) + '%'; }
/** Een keuzelijst vullen; std = de tekst van de standaard (per podcast: de eerste keuze "Zoals bij alle podcasts"). */
function pkAfVul(sel, lijst, waarde, txt, std){
  if (!sel) return;
  const v = waarde === '' || waarde == null ? '' : +waarde;
  const waarden = v === '' || lijst.includes(v) ? lijst : lijst.concat([v]);
  sel.innerHTML = (std != null ? '<option value="">' + esc(t('Zoals bij alle podcasts ({wat})', { wat: std })) + '</option>' : '')
    + waarden.map(x => '<option value="' + x + '">' + esc(txt(x)) + '</option>').join('');
  sel.value = String(v);
}
function psAfRender(){
  const inst = pkInst(), kaart = $('#ps-af');
  if (!kaart) return;
  kaart.hidden = !inst;
  if (!inst) return;
  const d = pkAfStd(inst);
  pkAfVul($('#ps-afsec'), PK_AFSEC, d.sec, pkAfSecTxt, null);
  pkAfVul($('#ps-afpct'), PK_AFPCT, d.pct, pkAfPctTxt, null);
}
function psAfZet(){
  const s = +$('#ps-afsec').value, p = +$('#ps-afpct').value;
  psOvZet(i => { i.afSec = Number.isFinite(s) ? s : 60; i.afPct = Number.isFinite(p) ? p : 98; });
}

/* ---------- Volume gelijk houden (PodcastGelijk.java, wens van Rene 04-12-2026) ----------
 * Een compressor tijdens het afspelen: hard en zacht binnen een aflevering naar elkaar toe. Sterkte uit/licht/gemiddeld/
 * sterk/eigen in inst.gelijk.sterkte, de eigen waarden in inst.gelijk.eigen (allemaal in te stellen), per podcast
 * per[id].gelijk. Voorinstellingen en grenzen komen uit Java (podGelijkInfo). */
const PG_STERKTE = () => ({ uit: t('Uit'), licht: t('Licht'), gemiddeld: t('Gemiddeld'), sterk: t('Sterk'), eigen: t('Eigen instellingen') });
const PG_VELD = () => [
  ['drempel', t('Vanaf hoe hard ingrijpen'), t('Geluid harder dan dit wordt zachter gemaakt. Lager = grijpt vaker in.'), 1, 'db'],
  ['verhouding', t('Hoe sterk zachter'), t('Bij 3 : 1 wordt 3 dB boven de grens nog maar 1 dB.'), 0.5, 'ratio'],
  ['knie', t('Zachte overgang'), t('Hoe geleidelijk het ingrijpen begint rond de grens.'), 1, 'db'],
  ['aanslag', t('Reactietijd bij harder geluid'), t('Hoe snel hij zachter maakt als het harder wordt.'), 1, 'ms'],
  ['loslaten', t('Hersteltijd'), t('Hoe snel het volume terugkomt na een hard stuk. Langer = rustiger.'), 10, 'ms'],
  ['versterking', t('Alles harder na het gelijktrekken'), t('Zachte stemmen komen zo dichterbij.'), 0.5, 'db'],
  ['stilte', t('Stiltegrens'), t('Zachter dan dit telt als stilte of ruis en wordt nauwelijks harder gemaakt.'), 1, 'db'],
  ['piek', t('Piekgrens'), t('Harde pieken worden rond dit niveau afgevlakt.'), 0.5, 'db']];
let pgInfoCache = null;
function pgInfo(){
  if (!pgInfoCache && typeof Android.podGelijkInfo === 'function') pgInfoCache = rdJson(Android.podGelijkInfo(), null);
  return pgInfoCache;
}
/** De waarden die nu gelden voor een sterkte (eigen = de eigen waarden). */
function pgWaarden(inst, sterkte){
  const info = pgInfo() || {}, g = (inst && inst.gelijk) || {};
  if (sterkte === 'eigen') return Object.assign({}, (info.voor || {}).gemiddeld, g.eigen || {});
  return (info.voor || {})[sterkte] || null;
}
/** Zoals PodcastGelijk.uit: hoe hard een blijvend geluid eruit komt (alleen voor de uitleg). */
function pgUit(w, i){
  if (!w) return i;
  const info = pgInfo() || {}, sv = info.stilteVerhouding || 4, pv = info.piekVerhouding || 20;
  let o = i >= w.drempel ? w.drempel + (i - w.drempel) / Math.max(1, w.verhouding) : i < w.stilte ? w.stilte - (w.stilte - i) * sv : i;
  o += w.versterking;
  return o > w.piek ? w.piek + (o - w.piek) / pv : o;
}
function pgDb(v){ return t('{n} dB', { n: fmtNum(Math.round(v * 10) / 10) }); }
function pgVeldTxt(soort, v){
  if (soort === 'ratio') return t('{n} : 1', { n: fmtNum(v) });
  if (soort === 'ms') return v >= 1000 ? t('{n} s', { n: fmtNum(Math.round(v / 100) / 10) }) : t('{n} ms', { n: fmtNum(Math.round(v)) });
  return pgDb(v);
}
function psGelijkRender(){
  const inst = pkInst(), kaart = $('#ps-gelijk'), info = pgInfo();
  if (!kaart) return;
  kaart.hidden = !inst || !info;
  if (!inst || !info) return;
  const g = inst.gelijk || {}, st = g.sterkte || 'gemiddeld';
  $('#ps-gelijk-st').value = st;
  $('#ps-gelijk-st').disabled = !info.kan;
  $('#ps-gelijk-meer').style.display = info.kan ? '' : 'none';
  const w = pgWaarden(inst, st), u = $('#ps-gelijk-u');
  const nu = $('#pg-nu'); if (nu) nu.textContent = t('Sterkte nu: {s}', { s: PG_STERKTE()[st] || st });
  if (!info.kan) u.textContent = t('Dit kan op deze telefoon niet (het heeft Android 9 of nieuwer nodig, met het geluidseffect van Android).');
  else if (!w) u.textContent = t('Uit: het geluid blijft zoals het is.');
  else {
    const hard = pgUit(w, -10) + 10, zacht = pgUit(w, -40) + 40;
    u.textContent = t('Een harde reclame wordt {h} zachter, een zachte stem {z} harder.', { h: pgDb(Math.max(0, -hard)), z: pgDb(Math.max(0, zacht)) });
  }
  const box = $('#ps-gelijk-velden'), ew = pgWaarden(inst, st === 'eigen' || st === 'uit' ? 'eigen' : st) || {};
  if (!box.children.length) {
    box.innerHTML = PG_VELD().map(([k, naam, uitleg, stap]) => {
      const gr = (info.grenzen || {})[k] || [0, 1];
      return '<div class="pg-veld"><label class="f" for="ps-gl-' + k + '">' + esc(naam) + '</label> <output id="ps-gl-' + k + '-v" for="ps-gl-' + k + '"></output>'
        + '<input type="range" id="ps-gl-' + k + '" data-k="' + k + '" min="' + gr[0] + '" max="' + gr[1] + '" step="' + stap + '" style="width:100%">'
        + '<p class="hint">' + esc(uitleg) + '</p></div>';
    }).join('');
    box.querySelectorAll('input[type=range]').forEach(r => {
      r.addEventListener('input', () => psGelijkVeldTxt(r.dataset.k));
      r.addEventListener('change', () => psGelijkVeld(r.dataset.k, +r.value));
    });
  }
  for (const [k] of PG_VELD()) { const r = $('#ps-gl-' + k); if (r && ew[k] != null) { r.value = ew[k]; psGelijkVeldTxt(k); } }
}
function psGelijkVeldTxt(k){
  const v = PG_VELD().find(x => x[0] === k), r = $('#ps-gl-' + k), o = $('#ps-gl-' + k + '-v');
  if (v && r && o) o.textContent = pgVeldTxt(v[4], +r.value);
}
function psGelijkSterkte(){
  const st = $('#ps-gelijk-st').value;
  psOvZet(i => { i.gelijk = Object.assign({}, i.gelijk || {}, { sterkte: st }); });
}
/** Een waarde verschoven: vanaf nu eigen instellingen (de rest zoals de sterkte die gold). */
function psGelijkVeld(k, v){
  psOvZet(i => {
    const g = i.gelijk || {}, st = g.sterkte || 'gemiddeld';
    const basis = st === 'eigen' || st === 'uit' ? pgWaarden(i, 'eigen') : pgWaarden(i, st);
    i.gelijk = { sterkte: 'eigen', eigen: Object.assign({}, basis, { [k]: v }) };
  });
}
function psGelijkTerug(){
  const info = pgInfo(); if (!info) return;
  psOvZet(i => { i.gelijk = { sterkte: 'eigen', eigen: Object.assign({}, (info.voor || {}).gemiddeld) }; });
}
/** Per podcast: de keuzelijst op Instellingen van deze podcast (leeg = zoals bij alle podcasts). */
function pkGelijkVul(inst, eigen){
  const sel = $('#pk-gelijk'), k = $('#pk-gelijk-k'); if (!sel || !k) return;
  const info = pgInfo();
  k.hidden = !info || !info.kan;
  const namen = PG_STERKTE(), std = (inst.gelijk || {}).sterkte || 'gemiddeld';
  sel.innerHTML = '<option value="">' + esc(t('Zoals bij alle podcasts ({wat})', { wat: namen[std] || std })) + '</option>'
    + Object.keys(namen).map(x => '<option value="' + x + '">' + esc(x === 'eigen' ? t('Eigen instellingen (van alle podcasts)') : namen[x]) + '</option>').join('');
  sel.value = eigen.gelijk || '';
}
/** In de grote speler (⋯): hoe het nu staat, en snel een andere sterkte voor deze podcast. */
function pgSpelerAct(st){
  const info = pgInfo();
  if (!st || !st.pod || !st.pod.id || !info || !info.kan || st.cast) return null;
  const g = st.gelijk || {}, namen = PG_STERKTE();
  const stand = g.stand === 'fout' ? t('lukt niet op deze telefoon') : g.stand === 'oud' ? t('kan pas vanaf Android 9') : (namen[g.sterkte] || namen.uit);
  return [t('Volume gelijk houden'), () => setTimeout(() => pgSpelerKies(st.pod), 0), 'volume', { stand }];
}
function pgSpelerKies(pod){
  const namen = PG_STERKTE(), inst = pkInst() || {}, std = (inst.gelijk || {}).sterkte || 'gemiddeld';
  const zet = v => {
    const i = pkInst(); if (!i) return;
    const per = i.per || {}, e = Object.assign({}, per[pod.id] || {});
    if (v) e.gelijk = v; else delete e.gelijk;
    if (Object.keys(e).length) per[pod.id] = e; else delete per[pod.id];
    i.per = per;
    const f = Android.podOverslaanZet(JSON.stringify(i));
    toast(f ? t(f) : t('Volume gelijk houden bij deze podcast: {s}', { s: v ? namen[v] : t('zoals bij alle podcasts') }));
  };
  const acts = [[t('Zoals bij alle podcasts ({wat})', { wat: namen[std] || std }), () => zet('')]]
    .concat(['uit', 'licht', 'gemiddeld', 'sterk', 'eigen'].map(x => [namen[x], () => zet(x)]))
    .concat([[t('Alle instellingen'), () => { plClose(); jumpTo('podsetvolume'); uiOpenTo($('#ps-gelijk')); }]]);
  openSheet(t('Volume gelijk houden'), pod.title || '', acts);
}

/* Algemeen (Instellingen van Podcasts) */
/** Bij welke podcasts reclame overslaan werkt (het schaartje op Luisteren). Nog onbekend (de feed is nog niet bijgewerkt
 *  sinds deze versie) telt niet als "werkt niet". Het overzicht gebruikt dezelfde telling (psOvTelNu). */
let psOvTelNu = null;
function psOvTel(inst){
  const subs = rdJson(Android.podSubs(), []), st = subs.map(s => pkStatus(s, inst));
  psOvTelNu = { aan: st.filter(x => x === 'aan' || x === 'deel').length, bekend: st.filter(Boolean).length, subs: subs.length };
  return psOvTelNu;
}
function psOvRender(){
  const inst = pkInst(), kaart = $('#ps-ov');
  if (!kaart) return;
  kaart.hidden = !inst;
  if (!inst) return;
  const b = $('#ps-reclame'), on = inst.reclame !== false;
  b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false');
  const w = $('#ps-woorden');
  if (document.activeElement !== w) w.value = inst.woorden || '';
  const { aan, bekend, subs } = psOvTel(inst), n = $('#ps-ov-n');
  n.textContent = !bekend ? '' : bekend < subs
    ? t('Werkt bij {aan} van de {n} podcasts waarvan het al bekend is; daar staat een schaartje bij op Luisteren.', { aan, n: bekend })
    : t('Werkt nu bij {aan} van de {n} podcasts die je volgt; daar staat een schaartje bij op Luisteren.', { aan, n: subs });
  n.hidden = !n.textContent;
  psAfRender();
  psGelijkRender();
}
function psOvZet(wijzig){
  const inst = pkInst(); if (!inst) return;
  wijzig(inst);
  const fout = Android.podOverslaanZet(JSON.stringify(inst));
  if (fout) toast(t(fout));
  psOvRender();
}
function psReclame(){ psOvZet(i => { i.reclame = i.reclame === false; }); }
function psWoorden(){ const v = $('#ps-woorden').value; psOvZet(i => { i.woorden = String(v || '').slice(0, 300); }); }

/* De melding als de speler iets oversloeg (vanuit pcPoll). Alleen nieuwe, en niet van lang geleden (de app was weg). */
function pkMeld(st){
  const sk = st && st.skip;
  if (!sk || !(+sk.t > pkGezien)) return;
  pkGezien = +sk.t;
  if (Date.now() - sk.t > 15000) return;
  const duur = pkSecTxt(Math.max(1, Math.round((sk.tot - sk.van) / 1000)));
  const tekst = sk.waarom === 'intro' ? t('Begin overgeslagen ({duur})', { duur })
    : sk.waarom === 'outro' ? t('Einde overgeslagen ({duur})', { duur })
    : t('Reclame overgeslagen ({duur})', { duur });
  // Terug alleen bij wat nu speelt (na het einde speelt er al iets anders)
  if (sk.waarom !== 'outro' && st.ep && st.ep.key === sk.key) undoToast(tekst, () => Android.podOverslaanTerug(sk.key, +sk.van || 0), tc('overslaan', 'Terug'));
  else toast(tekst);
}
