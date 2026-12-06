/* ---------- Podcasts: spoelknoppen, verder na een pauze, bijwerken, meldingen, de lijst van een podcast en de slaaptimer ----------
 * Wens van Rene (06-12-2026): meer in te stellen, voor alle podcasts en per podcast. Spoelknoppen, terug na een pauze,
 * een melding bij nieuwe afleveringen en per podcast een eigen snelheid staan in podcasts/overslaan.json
 * (PodcastOverslaan.schoon, PodcastEigen); een app die ze nog niet kent laat die velden weg, dan blijven de kaarten weg.
 * Op de achtergrond bijwerken: podDlPrefs().bijwerkenUur (PodcastDownloadJob). Bijwerken bij openen, de volgorde van de
 * lijst en de standaardtijd van de slaaptimer zijn alleen interface (store podBijwerken, podLijst en sleepStd). */
const PS_SPOEL = [5, 10, 15, 20, 30, 45, 60, 90, 120];
const PS_SNEL = [0.8, 1, 1.1, 1.25, 1.5, 1.75, 2];
function psSpoelTxt(s){ return tn(+s, '{n} seconde', '{n} seconden'); }

/** {terug, vooruit} van wat nu speelt (de speler geeft het mee), anders de standaard. */
function pcSpoel(){
  const s = typeof pcSt === 'object' && pcSt ? pcSt : {};
  return { terug: +s.spoelTerug > 0 ? +s.spoelTerug : 15, vooruit: +s.spoelVooruit > 0 ? +s.spoelVooruit : 30 };
}

/* ---------- Afspelen: spoelknoppen en verder na een pauze (voor alle podcasts) ---------- */
function psEigenKan(inst){ return !!inst && 'spoelTerug' in inst; }
function psSpoelVul(sel, lijst, v, txt, std){ pkAfVul(sel, lijst, v, txt, std); }
function psEigenRender(){
  const inst = pkInst(), kan = psEigenKan(inst);
  const sp = $('#ps-spoel'), pz = $('#ps-pauze');
  if (!sp || !pz) return;
  sp.hidden = pz.hidden = !kan;
  if (kan) {
    psSpoelVul($('#ps-spoel-terug'), PS_SPOEL, +inst.spoelTerug || 15, psSpoelTxt, null);
    psSpoelVul($('#ps-spoel-vooruit'), PS_SPOEL, +inst.spoelVooruit || 30, psSpoelTxt, null);
    const terug = +inst.pauzeTerug || 0, na = inst.pauzeNa == null ? 300 : +inst.pauzeNa;
    psKies($('#ps-pauze-terug'), terug, psSpoelTxt);
    psKies($('#ps-pauze-na'), na, s => t('Minstens {duur}', { duur: pkSecTxt(s) }));
    $('#ps-pauze-na').disabled = !terug;
    $('#ps-pauze-u').textContent = psPauzeUitleg(terug, na);
  }
  psBwRender(inst);
}
/** Een vaste keuzelijst op een waarde zetten; staat die er niet in (uit een backup of de assistent), dan erbij. */
function psKies(sel, v, txt){
  if (!sel) return;
  if (![...sel.options].some(o => +o.value === +v)) {
    const o = document.createElement('option'); o.value = String(v); o.textContent = txt(v); sel.appendChild(o);
  }
  sel.value = String(v);
}
function psPauzeUitleg(terug, na){
  if (!terug) return t('Na een pauze speelt de speler verder waar je was.');
  return na ? t('Na een pauze van minstens {duur} begint de speler {terug} eerder, zodat je de draad weer oppakt.', { duur: pkSecTxt(na), terug: psSpoelTxt(terug) })
    : t('Na elke pauze begint de speler {terug} eerder, zodat je de draad weer oppakt.', { terug: psSpoelTxt(terug) });
}
function psEigenZet(o){
  const inst = pkInst(); if (!psEigenKan(inst)) return;
  Object.assign(inst, o);
  const fout = Android.podOverslaanZet(JSON.stringify(inst));
  if (fout) toast(t(fout));
  psEigenRender();
  if (typeof pcPoll === 'function') setTimeout(() => pcPoll(true), 250);
}
function psSpoelZet(){ psEigenZet({ spoelTerug: +$('#ps-spoel-terug').value || 15, spoelVooruit: +$('#ps-spoel-vooruit').value || 30 }); }
function psPauzeZet(){ psEigenZet({ pauzeTerug: +$('#ps-pauze-terug').value || 0, pauzeNa: +$('#ps-pauze-na').value || 0 }); }

/* ---------- Downloaden en bijwerken: bijwerken bij openen, op de achtergrond en een melding ---------- */
const PS_BW_OPEN = [0, 60, 180, 360, 720, -1];
/** Na hoeveel minuten Podcasts bij openen alles bijwerkt; -1 = nooit (alleen met ↻). Standaard 3 uur. */
function psBwOpenMin(){ const v = +store.get('podBijwerken', 180); return PS_BW_OPEN.includes(v) ? v : 180; }
function psBwRender(inst){
  if (!$('#ps-bw')) return;
  inst = inst === undefined ? pkInst() : inst;
  $('#ps-bw-open').value = String(psBwOpenMin());
  const pr = rdJson(Android.podDlPrefs(), {}), achter = 'bijwerkenUur' in pr;
  $('#ps-bw-achter-k').hidden = !achter;
  if (achter) {
    psKies($('#ps-bw-achter'), +pr.bijwerkenUur || 6, u => tn(u, 'Elk uur', 'Elke {n} uur'));
    const meld = psEigenKan(inst) && psMeldErgens(inst);
    $('#ps-bw-u').textContent = pr.periode !== false || meld
      ? t(pr.wifiOnly ? 'Op de achtergrond alleen via wifi, voor {wat}.' : 'Op de achtergrond ook via mobiele data, voor {wat}.', { wat: pr.periode !== false && meld ? t('vanzelf downloaden en meldingen') : pr.periode !== false ? t('vanzelf downloaden') : t('meldingen') })
      : t('Op de achtergrond alleen als Vanzelf downloaden of een melding aan staat.');
  }
  const kanMeld = psEigenKan(inst);
  $('#ps-meld-rij').hidden = !kanMeld;
  if (kanMeld) { const b = $('#ps-meld'), on = !!inst.melding; b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false'); }
}
function psMeldErgens(inst){ return !!inst.melding || Object.values(inst.per || {}).some(p => p && p.melding === true); }
function psBwOpen(v){ store.set('podBijwerken', PS_BW_OPEN.includes(+v) ? +v : 180); psBwRender(); }
function psBwAchter(v){
  const e = Android.podDlPeriode(JSON.stringify({ bijwerkenUur: +v }));
  if (e) toast(t(e));
  psBwRender();
}
function psMeldZet(){
  const inst = pkInst(); if (!psEigenKan(inst)) return;
  const aan = !inst.melding;
  psEigenZet({ melding: aan });
  if (aan) toast(t('Je krijgt een melding als een podcast die je volgt een nieuwe aflevering heeft'));
}
/** Kort voor de rij Downloaden en bijwerken. */
function psBwSamen(inst){
  const m = psBwOpenMin(), deel = [m < 0 ? t('Bijwerken met ↻') : !m ? t('Bijwerken bij elke keer openen') : null];
  if (psEigenKan(inst) && psMeldErgens(inst)) deel.push(t('Meldingen aan'));
  return deel.filter(Boolean).join(' · ');
}

/* ---------- Weergave: de lijst van een podcast (store podLijst) ---------- */
function pwlCfg(){
  const o = store.get('podLijst', null) || {}, per = {};
  Object.entries(o.per && typeof o.per === 'object' ? o.per : {}).forEach(([id, p]) => { if (p && (p.volg === 'new' || p.volg === 'old')) per[id] = { volg: p.volg }; });
  return { volg: o.volg === 'old' ? 'old' : 'new', verberg: o.verberg === true, per };
}
/** De volgorde voor deze podcast: een eigen keuze, anders die voor alle podcasts. */
function pwlVolg(id){ const c = pwlCfg(); return (id && c.per[id] && c.per[id].volg) || c.volg; }
function pwlZet(k, v){
  const c = pwlCfg();
  if (k === 'volg') c.volg = v === 'old' ? 'old' : 'new'; else if (k === 'verberg') c.verberg = !!v; else return;
  store.set('podLijst', c); pwlRender(); if (current === 'podset') psRender();
}
/** Een eigen volgorde voor één podcast; '' = zoals bij alle podcasts. */
function pwlZetPod(id, v){
  if (!id) return;
  const c = pwlCfg();
  if (v === 'new' || v === 'old') c.per[id] = { volg: v }; else delete c.per[id];
  store.set('podLijst', c);
}
function pwlRender(){
  if (!$('#pw-lijst-k')) return;
  const c = pwlCfg(), b = $('#pw-lijst-verberg');
  $('#pw-lijst-volg').value = c.volg;
  b.classList.toggle('on', c.verberg); b.setAttribute('aria-checked', c.verberg ? 'true' : 'false');
}
function pwlNaam(v){ return v === 'old' ? t('Oudste eerst') : t('Nieuwste eerst'); }
/** Op de podcast zelf: de knop voor de volgorde onthoudt het voor die podcast. */
function pwlOnthoud(id, v){ const c = pwlCfg(); pwlZetPod(id, v === c.volg ? '' : v); }

/* ---------- Instellingen van deze podcast: snelheid, spoelknoppen, na een aflevering, volgorde en melding ---------- */
function pkEigenRender(inst, eigen){
  const kan = psEigenKan(inst), id = pkPod && pkPod.id;
  $('#pk-spelen-k').hidden = !kan;
  const volgt = !!$('#pd-sub').dataset.on;
  $('#pk-meld-k').hidden = !kan || !volgt;
  if (kan) {
    const nu = rdJson(Android.podState(), {}), alle = nu.speedEigen ? 0 : +nu.speed || 1, sel = $('#pk-snel');
    pkAfVul(sel, PS_SNEL, 'snelheid' in eigen ? +eigen.snelheid : '', pcSpeedTxt, pcSpeedTxt(alle));
    if (!alle) sel.options[0].textContent = t('Zoals bij alle podcasts');
    pkAfVul($('#pk-spoel-terug'), PS_SPOEL, 'spoelTerug' in eigen ? +eigen.spoelTerug : '', psSpoelTxt, psSpoelTxt(+inst.spoelTerug || 15));
    pkAfVul($('#pk-spoel-vooruit'), PS_SPOEL, 'spoelVooruit' in eigen ? +eigen.spoelVooruit : '', psSpoelTxt, psSpoelTxt(+inst.spoelVooruit || 30));
    const m = $('#pk-meld');
    m.options[0].textContent = inst.melding ? t('Zoals bij alle podcasts (aan)') : t('Zoals bij alle podcasts (uit)');
    m.value = typeof eigen.melding === 'boolean' ? (eigen.melding ? '1' : '0') : '';
  }
  pkNaRender(inst, eigen);
  const c = pwlCfg(), lv = $('#pk-lijst-volg');
  lv.innerHTML = '<option value="">' + esc(t('Zoals bij alle podcasts ({wat})', { wat: pwlNaam(c.volg) })) + '</option><option value="new">' + esc(pwlNaam('new')) + '</option><option value="old">' + esc(pwlNaam('old')) + '</option>';
  lv.value = (id && c.per[id] && c.per[id].volg) || '';
}
/** pkSave: de velden van deze kaarten in e zetten (alleen als de app ze kent; anders gaan ze bij het opschonen toch weg). */
function pkEigenSave(e){
  if ($('#pk-spelen-k').hidden) return;
  pkNaSave(e);
  const sn = $('#pk-snel').value, st = $('#pk-spoel-terug').value, sv = $('#pk-spoel-vooruit').value;
  if (sn !== '') e.snelheid = +sn;
  if (st !== '') e.spoelTerug = +st;
  if (sv !== '') e.spoelVooruit = +sv;
  const m = $('#pk-meld').value;
  if (m !== '') e.melding = m === '1';
}
function pkLijstZet(v){
  const id = pkPod && pkPod.id; if (!id) return;
  pwlZetPod(id, v);
  if (pdPod && pdPod.id === id) { pdSort = pwlVolg(id); pdSortShow(); pdShown = 50; if (pdFeed) pdRender(); }
}

/* ---------- Na een aflevering: welke aflevering er vanzelf komt (PodcastVolgende) ----------
 * De stap (podNa().na: stop, hierna, podcast, nieuw) blijft zoals hij was; een app die naBinnen kent laat daarbij kiezen
 * welke aflevering van dezelfde podcast, welke andere podcast en welke grenzen. "Hierna, daarna vanzelf verder" bewaart
 * podcast (geen andere podcast) of nieuw (wel). */
const PS_NA_BINNEN = ['nieuwer', 'nieuwste', 'ouder', 'oudste', 'niet'];
function psNaKan(inst){ return !!inst && 'naBinnen' in inst; }
function psNaBinnenTxt(b){
  return b === 'nieuwste' ? t('Meteen de nieuwste die je nog niet hoorde') : b === 'ouder' ? t('De vorige, oudere aflevering')
    : b === 'oudste' ? t('Vanaf de oudste die je nog niet hoorde (voor series)') : b === 'niet' ? t('Niet verder in dezelfde podcast')
    : t('De volgende nieuwere, in volgorde van verschijnen');
}
function psNaOudTxt(d){
  return d === 7 ? t('1 week') : d === 14 ? t('2 weken') : d === 30 ? t('1 maand') : d === 90 ? t('3 maanden') : d === 365 ? t('1 jaar') : t('Geen grens');
}
/** Welke andere podcast er komt; 'stop' bij een stap zonder andere podcast. */
function psNaAndere(na, inst){ return na !== 'nieuw' ? 'stop' : inst.naAndere && inst.naAndere !== 'stop' ? inst.naAndere : 'nieuwste'; }
function psNaOpties(kan){
  const s = $('#ps-na'), sig = kan ? 'nieuw' : 'oud';
  if (s.dataset.sig === sig) return;
  s.dataset.sig = sig;
  const o = [['stop', t('Stoppen')], ['hierna', t('Verder met Hierna')]].concat(kan ? [['verder', t('Hierna, daarna vanzelf verder')]]
    : [['podcast', t('Hierna, daarna de volgende van dezelfde podcast')], ['nieuw', t('Hierna, de volgende van de podcast, daarna nieuwe afleveringen')]]);
  s.innerHTML = o.map(([v, x]) => '<option value="' + v + '">' + esc(x) + '</option>').join('');
}
function psNaRender(n){
  const inst = pkInst(), kan = psNaKan(inst), na = (n && n.na) || 'podcast', verder = na === 'podcast' || na === 'nieuw';
  psNaOpties(kan);
  $('#ps-na').value = kan && verder ? 'verder' : na;
  $('#ps-na-verder').hidden = !kan || !verder;
  $('#ps-na-uitleg').textContent = kan ? psNaUitleg(na, inst) : psUitleg(na);
  if (!kan) return;
  $('#ps-na-binnen').value = PS_NA_BINNEN.includes(inst.naBinnen) ? inst.naBinnen : 'nieuwer';
  $('#ps-na-andere').value = psNaAndere(na, inst);
  psKies($('#ps-na-oud'), +inst.naOudDagen || 0, psNaOudTxt);
  const b = $('#ps-na-offline'); b.classList.toggle('on', !!inst.naOffline); b.setAttribute('aria-checked', inst.naOffline ? 'true' : 'false');
}
/** De uitleg bij de keuze, in zinnen: wat er na Hierna komt, daarna een andere podcast, en de grenzen. */
function psNaUitleg(na, inst){
  if (na === 'stop' || na === 'hierna') return psUitleg(na);
  const b = PS_NA_BINNEN.includes(inst.naBinnen) ? inst.naBinnen : 'nieuwer', a = psNaAndere(na, inst), z = [];
  z.push(b === 'nieuwste' ? t('Eerst Hierna; is die leeg, dan de nieuwste aflevering van dezelfde podcast die je nog niet hoorde.')
    : b === 'ouder' ? t('Eerst Hierna; is die leeg, dan de vorige, oudere aflevering van dezelfde podcast.')
    : b === 'oudste' ? t('Eerst Hierna; is die leeg, dan de oudste aflevering van dezelfde podcast die je nog niet hoorde.')
    : b === 'niet' ? t('Eerst Hierna; is die leeg, dan niet verder in dezelfde podcast.')
    : t('Eerst Hierna; is die leeg, dan de volgende nieuwere aflevering van dezelfde podcast.'));
  z.push(a === 'stop' ? (b === 'nieuwer' ? t('Zijn er geen nieuwere meer, dan de oudere die je nog niet hoorde; daarna stopt hij.')
      : b === 'ouder' ? t('Zijn er geen oudere meer, dan de nieuwere; daarna stopt hij.') : t('Is er niets meer, dan stopt hij.'))
    : a === 'verder' ? t('Daarna wat je half beluisterd hebt van een andere podcast, anders de nieuwste.')
    : a === 'rij' ? t('Daarna de volgende podcast, in de volgorde waarin je ze volgt.')
    : a === 'willekeurig' ? t('Daarna een willekeurige nieuwe aflevering van een andere podcast.')
    : t('Daarna de nieuwste aflevering van een andere podcast die je volgt.'));
  if (+inst.naOudDagen > 0) z.push(t('Nooit vanzelf een aflevering ouder dan {duur}.', { duur: psNaOudTxt(+inst.naOudDagen) }));
  if (inst.naOffline) z.push(t('Zonder internet alleen wat gedownload is.'));
  const eigen = Object.values(inst.per || {}).filter(p => p.binnen || p.vanzelf === false).length;
  if (eigen) z.push(tn(eigen, 'Eén podcast heeft hier een eigen instelling.', '{n} podcasts hebben hier een eigen instelling.'));
  return z.join(' ');
}
/** De stap uit de keuzelijst: "vanzelf verder" wordt podcast of nieuw, naar de keuze voor een andere podcast. */
function psNaStap(){ const v = $('#ps-na').value; return v !== 'verder' ? v : $('#ps-na-andere').value === 'stop' ? 'podcast' : 'nieuw'; }
function psNaZet(){
  const inst = pkInst(); if (!psNaKan(inst)) return;
  const a = $('#ps-na-andere').value, z = { naBinnen: $('#ps-na-binnen').value, naOudDagen: +$('#ps-na-oud').value || 0 };
  if (a !== 'stop') z.naAndere = a;
  psEigenZet(z);
  psSave();
}
function psNaOffline(){ const inst = pkInst(); if (!psNaKan(inst)) return; psEigenZet({ naOffline: !inst.naOffline }); psSave(); }
/** Kort voor het overzicht. */
function psNaSamen(na, inst){
  if (na === 'stop') return t('Stopt na elke aflevering');
  if (na === 'hierna') return t('Na een aflevering verder met Hierna');
  if (!psNaKan(inst)) return na === 'nieuw' ? t('Na een aflevering verder met Hierna, dezelfde podcast of iets nieuws') : t('Na een aflevering verder met Hierna of dezelfde podcast');
  const a = psNaAndere(na, inst), zelf = inst.naBinnen !== 'niet';
  if (a === 'stop') return zelf ? t('Na een aflevering verder met Hierna of dezelfde podcast') : t('Na een aflevering verder met Hierna');
  if (!zelf) return t('Na een aflevering verder met Hierna of een andere podcast');
  return a === 'rij' ? t('Na een aflevering verder met Hierna, dezelfde podcast of de volgende podcast')
    : a === 'verder' ? t('Na een aflevering verder met Hierna, dezelfde podcast of wat je half beluisterd hebt')
    : a === 'willekeurig' ? t('Na een aflevering verder met Hierna, dezelfde podcast of iets willekeurigs')
    : t('Na een aflevering verder met Hierna, dezelfde podcast of iets nieuws');
}

/* Instellingen van deze podcast: welke aflevering na een aflevering van deze podcast, en of hij vanzelf komt na een andere */
function pkNaRender(inst, eigen){
  const kan = psNaKan(inst);
  $('#pk-na-k').hidden = !kan;
  if (!kan) return;
  const std = PS_NA_BINNEN.includes(inst.naBinnen) ? inst.naBinnen : 'nieuwer', sel = $('#pk-na-binnen');
  sel.innerHTML = '<option value="">' + esc(t('Zoals bij alle podcasts ({wat})', { wat: psNaBinnenTxt(std) })) + '</option>'
    + PS_NA_BINNEN.map(b => '<option value="' + b + '">' + esc(psNaBinnenTxt(b)) + '</option>').join('');
  sel.value = PS_NA_BINNEN.includes(eigen.binnen) ? eigen.binnen : '';
  const aan = eigen.vanzelf !== false, b = $('#pk-na-vanzelf');
  b.classList.toggle('on', aan); b.setAttribute('aria-checked', aan ? 'true' : 'false');
  $('#pk-na-vanzelf-u').textContent = aan ? t('Na een aflevering van een andere podcast kan de speler vanzelf met deze podcast verder.')
    : t('Deze podcast komt alleen als je hem zelf kiest of in Hierna zet.');
}
function pkNaSave(e){
  if ($('#pk-na-k').hidden) return;
  const b = $('#pk-na-binnen').value;
  if (b) e.binnen = b;
  if ($('#pk-na-vanzelf').getAttribute('aria-checked') !== 'true') e.vanzelf = false;
}
function pkNaVanzelf(){
  const b = $('#pk-na-vanzelf'), aan = b.getAttribute('aria-checked') !== 'true';
  b.classList.toggle('on', aan); b.setAttribute('aria-checked', aan ? 'true' : 'false');
  pkSave();
}

/* ---------- Avond en slapen: de slaaptimer ---------- */
/** De standaardtijd van de slaaptimer in minuten, of 0: de laatst gekozen tijd. */
function sleepStd(){ const v = +store.get('sleepStd', 0); return SL_SNEL.includes(v) ? v : 0; }
function psSltRender(){
  if (!$('#ps-slt')) return;
  $('#ps-slt-min').value = String(sleepStd() || '');
  const kan = typeof Android.sleepFade === 'function';
  $('#ps-slt-fade-k').hidden = !kan;
  if (!kan) return;
  const l = sleepFadeLijst(), nu = +Android.sleepFade();
  $('#ps-slt-fade').innerHTML = l.keuzes.map(s => '<option value="' + s + '">' + esc(sleepFadeNaam(s, l.std)) + '</option>').join('');
  $('#ps-slt-fade').value = String(nu);
}
function psSltZet(v){ store.set('sleepStd', SL_SNEL.includes(+v) ? +v : 0); psSltRender(); if (current === 'podset') psRender(); }
function psSltFade(v){ if (!Android.sleepFadeSet(+v)) toast(t('Dat kan niet')); psSltRender(); }
/** Kort voor de rij Avond en slapen. */
function psAvondSamen(){
  const deel = [];
  const zk = $('#ps-zk') && !$('#ps-zk').hidden && typeof psZachtInfo === 'function' ? psZachtInfo() : null;
  if (zk && zk.wijze === 'avond') deel.push(t("Zacht beginnen 's avonds"));
  else if (zk && zk.wijze === 'altijd') deel.push(t('Altijd zacht beginnen'));
  if ($('#ps-hh') && !$('#ps-hh').hidden && hh.aan) deel.push(t("Scherm 's avonds zacht"));
  const std = sleepStd(); if (std) deel.push(t('Slaaptimer {duur}', { duur: fmtMin(std) }));
  if ($('#ps-slp') && !$('#ps-slp').hidden && typeof slpData === 'function') {
    const d = slpData(), w = d.wijze || 'vragen', open = (d.lijst || []).filter(r => r.st === 'open').length;
    if (w !== 'uit') deel.push(w === 'vanzelf' ? t('Gemist: vanzelf weer op niet beluisterd') : t('Gemist: vragen'));
    if (open) deel.push(tn(open, 'Eén aflevering om na te kijken', '{n} afleveringen om na te kijken'));
  }
  return deel.length ? deel.join(' · ') : t('Uit');
}

/* ---------- Melding bij een nieuwe aflevering: een tik opent die podcast ---------- */
function pcNieuwOpen(id){
  const sub = rdJson(Android.podSubs(), []).find(s => s && s.id === id);
  if (sub) pdOpen(sub);
}
