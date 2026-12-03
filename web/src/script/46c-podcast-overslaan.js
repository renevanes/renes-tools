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

/* Het scherm Overslaan van één podcast (vanuit ⋯ op de podcast) */
function pkOpen(){
  if (!pdPod || !pkInst()) return;
  pkPod = { id: pdPod.id, title: pdPod.title || '' };
  show('podskip');
}
function enterPodSkip(){ pkRender(); }
function pkRender(){
  const inst = pkInst() || {}, eigen = (inst.per || {})[pkPod && pkPod.id] || {}, std = inst.reclame !== false;
  $('#pk-pod').textContent = pkPod ? pkPod.title : '';
  const r = $('#pk-reclame');
  r.options[0].textContent = std ? t('Zoals bij alle podcasts (aan)') : t('Zoals bij alle podcasts (uit)');
  r.value = 'reclame' in eigen ? (eigen.reclame ? '1' : '0') : '';
  for (const [id, v] of [['#pk-intro', eigen.intro || 0], ['#pk-outro', eigen.outro || 0]]) {
    const sel = $(id), waarden = PK_SEC.includes(v) ? PK_SEC : PK_SEC.concat([v]).sort((a, b) => a - b);
    sel.innerHTML = waarden.map(s => '<option value="' + s + '">' + esc(pkSecTxt(s)) + '</option>').join('');
    sel.value = String(v);
  }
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
  const afs = $('#pk-afsec').value, afp = $('#pk-afpct').value;
  if (afs !== '') e.afSec = +afs;
  if (afp !== '') e.afPct = +afp;
  if (Object.keys(e).length) per[pkPod.id] = e; else delete per[pkPod.id];
  inst.per = per;
  const fout = Android.podOverslaanZet(JSON.stringify(inst));
  if (fout) toast(t(fout));
  pkRender();
  if (typeof pkRcRegel === 'function') pkRcRegel();
}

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

/* Algemeen (Instellingen van Podcasts) */
function psOvRender(){
  const inst = pkInst(), kaart = $('#ps-ov');
  if (!kaart) return;
  kaart.hidden = !inst;
  if (!inst) return;
  const b = $('#ps-reclame'), on = inst.reclame !== false;
  b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false');
  const w = $('#ps-woorden');
  if (document.activeElement !== w) w.value = inst.woorden || '';
  // Bij welke podcasts het werkt (het schaartje op Luisteren), en bij hoeveel niet
  const subs = rdJson(Android.podSubs(), []), st = subs.map(s => pkStatus(s, inst));
  const aan = st.filter(x => x === 'aan' || x === 'deel').length, bekend = st.filter(Boolean).length, n = $('#ps-ov-n');
  // Nog onbekend (de feed is nog niet bijgewerkt sinds deze versie): niet meetellen als "werkt niet"
  n.textContent = !bekend ? '' : bekend < subs.length
    ? t('Werkt bij {aan} van de {n} podcasts waarvan het al bekend is; daar staat een schaartje bij op Luisteren.', { aan, n: bekend })
    : t('Werkt nu bij {aan} van de {n} podcasts die je volgt; daar staat een schaartje bij op Luisteren.', { aan, n: subs.length });
  n.hidden = !n.textContent;
  psAfRender();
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
