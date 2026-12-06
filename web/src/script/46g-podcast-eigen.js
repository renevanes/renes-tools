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
  return [na ? t('Na een pauze van minstens {duur} begint de speler {terug} eerder, zodat je de draad weer oppakt.', { duur: pkSecTxt(na), terug: psSpoelTxt(terug) })
    : t('Na elke pauze begint de speler {terug} eerder, zodat je de draad weer oppakt.', { terug: psSpoelTxt(terug) }), t('Niet op een Chromecast.')].join(' ');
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
    const meld = psEigenKan(inst) && psMeldErgens(inst), auto = 'auto' in pr ? !!pr.auto : pr.periode !== false;
    $('#ps-bw-u').textContent = auto || meld
      ? t(pr.wifiOnly ? 'Op de achtergrond alleen via wifi, voor {wat}.' : 'Op de achtergrond ook via mobiele data, voor {wat}.', { wat: auto && meld ? t('vanzelf downloaden en meldingen') : auto ? t('vanzelf downloaden') : t('meldingen') })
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
  if (aan) psMeldMag();
}
/** Na aanzetten: mag Tools deze melding wel geven? Anders zeggen en de vraag van Android, of de instelling van deze soort. */
function psMeldMag(){
  const n = typeof Android.notifState === 'function' ? rdJson(Android.notifState(), {}) : null;
  const k = n && (n.kinds || []).find(x => x.id === 'podcast-nieuw');
  if (!n || (!n.muted && n.allowed !== false && (!k || k.on))) { toast(t('Je krijgt een melding als een podcast die je volgt een nieuwe aflevering heeft')); return; }
  if (n.muted) { toast(t('Alle meldingen van Tools staan uit (Instellingen → Meldingen); zet ze weer aan om deze melding te krijgen')); return; }
  toast(t('Meldingen voor nieuwe afleveringen staan uit in Android; zet ze aan om ze te krijgen'));
  if (n.allowed === false) Android.notifAsk(); else Android.notifOpen('podcast-nieuw');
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
    sel.dataset.was = sel.value;
    pkAfVul($('#pk-spoel-terug'), PS_SPOEL, 'spoelTerug' in eigen ? +eigen.spoelTerug : '', psSpoelTxt, psSpoelTxt(+inst.spoelTerug || 15));
    pkAfVul($('#pk-spoel-vooruit'), PS_SPOEL, 'spoelVooruit' in eigen ? +eigen.spoelVooruit : '', psSpoelTxt, psSpoelTxt(+inst.spoelVooruit || 30));
    const m = $('#pk-meld');
    m.options[0].textContent = inst.melding ? t('Zoals bij alle podcasts (aan)') : t('Zoals bij alle podcasts (uit)');
    m.value = typeof eigen.melding === 'boolean' ? (eigen.melding ? '1' : '0') : '';
    m.dataset.was = m.value;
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
  // Niet zelf veranderd: wat nu bewaard is (de speler kan de eigen snelheid intussen bijgewerkt hebben)
  const ss = $('#pk-snel'), was = ss.value === ss.dataset.was ? ((pkInst() || {}).per || {})[pkPod.id] || {} : null;
  const sn = was ? ('snelheid' in was ? String(was.snelheid) : '') : ss.value, st = $('#pk-spoel-terug').value, sv = $('#pk-spoel-vooruit').value;
  if (sn !== '') e.snelheid = +sn;
  if (st !== '') e.spoelTerug = +st;
  if (sv !== '') e.spoelVooruit = +sv;
  const ms = $('#pk-meld'), m = ms.value;
  if (m !== '') e.melding = m === '1';
  if (m === '1' && ms.dataset.was !== '1') setTimeout(psMeldMag);
}
function pkLijstZet(v){
  const id = pkPod && pkPod.id; if (!id) return;
  pwlZetPod(id, v);
  if (pdPod && pdPod.id === id) { pdSort = pwlVolg(id); pdSortShow(); pdShown = 50; if (pdFeed) pdRender(); }
}

/* ---------- Na een aflevering: welke aflevering er vanzelf komt (PodcastVolgende) ----------
 * Eén keuzelijst. De stap (podNa().na: stop, hierna, podcast, nieuw) blijft zoals hij was; een app die naBinnen kent
 * heeft er "meteen de nieuwste van een andere podcast" bij (bewaard als nieuw met naBinnen "niet"), een grens voor oude
 * afleveringen en per podcast een eigen volgorde. */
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
/** De keuze in de lijst: de bewaarde stap, of "ander" (nieuw zonder eerst dezelfde podcast). */
function psNaKeuze(na, inst){ return na === 'nieuw' && psNaKan(inst) && inst.naBinnen === 'niet' ? 'ander' : na || 'podcast'; }
function psNaOpties(kan){
  const s = $('#ps-na'), sig = kan ? 'nieuw' : 'oud';
  if (s.dataset.sig === sig) return;
  s.dataset.sig = sig;
  const o = [['stop', t('Stoppen')], ['hierna', t('Verder met Hierna')], ['podcast', t('Hierna, daarna de volgende van dezelfde podcast')],
    ['nieuw', t('Hierna, de volgende van de podcast, daarna nieuwe afleveringen')]].concat(kan ? [['ander', t('Hierna, daarna meteen de nieuwste van een andere podcast')]] : []);
  s.innerHTML = o.map(([v, x]) => '<option value="' + v + '">' + esc(x) + '</option>').join('');
}
function psNaRender(n){
  const inst = pkInst(), kan = psNaKan(inst), k = psNaKeuze((n && n.na) || 'podcast', inst);
  psNaOpties(kan);
  $('#ps-na').value = k;
  $('#ps-na-verder').hidden = !kan || k === 'stop' || k === 'hierna';
  $('#ps-na-uitleg').textContent = kan ? psNaUitleg(k, inst) : psUitleg(k);
  if (kan) psKies($('#ps-na-oud'), +inst.naOudDagen || 0, psNaOudTxt);
}
/** De uitleg bij de keuze, met de grens en hoeveel podcasts een eigen volgorde hebben. */
function psNaUitleg(k, inst){
  if (k === 'stop' || k === 'hierna') return psUitleg(k);
  const z = [k === 'ander' ? t('Eerst Hierna; is die leeg, dan meteen de nieuwste aflevering die je nog niet hoorde van een andere podcast die je volgt.') : psUitleg(k)];
  if (+inst.naOudDagen > 0) z.push(t('Nooit vanzelf een aflevering ouder dan {duur}.', { duur: psNaOudTxt(+inst.naOudDagen) }));
  const eigen = Object.values(inst.per || {}).filter(p => p.binnen).length;
  if (eigen) z.push(tn(eigen, 'Eén podcast heeft hier een eigen instelling.', '{n} podcasts hebben hier een eigen instelling.'));
  return z.join(' ');
}
/** Bewaart wat bij de keuze hoort (naBinnen) en geeft de stap voor podNaSet. */
function psNaKies(k){
  const inst = pkInst();
  if (psNaKan(inst)) { const b = k === 'ander' ? 'niet' : 'nieuwer'; if (inst.naBinnen !== b) psEigenZet({ naBinnen: b }); }
  return k === 'ander' ? 'nieuw' : k;
}
function psNaZet(){ if (!psNaKan(pkInst())) return; psEigenZet({ naOudDagen: +$('#ps-na-oud').value || 0 }); psSave(); }
/** Kort voor het overzicht. */
function psNaSamen(na, inst){
  const k = psNaKeuze(na, inst);
  return k === 'stop' ? t('Stopt na elke aflevering') : k === 'hierna' ? t('Na een aflevering verder met Hierna')
    : k === 'ander' ? t('Na een aflevering verder met Hierna of een andere podcast')
    : k === 'nieuw' ? t('Na een aflevering verder met Hierna, dezelfde podcast of iets nieuws')
    : t('Na een aflevering verder met Hierna of dezelfde podcast');
}

/* Instellingen van deze podcast: welke aflevering van deze podcast er vanzelf komt */
function pkNaRender(inst, eigen){
  const kan = psNaKan(inst);
  $('#pk-na-k').hidden = !kan;
  if (!kan) return;
  const std = psNaKeuze(psNa().na, inst) === 'ander' ? 'niet' : 'nieuwer', sel = $('#pk-na-binnen');
  sel.innerHTML = '<option value="">' + esc(t('Zoals bij alle podcasts ({wat})', { wat: psNaBinnenTxt(std) })) + '</option>'
    + PS_NA_BINNEN.map(b => '<option value="' + b + '">' + esc(psNaBinnenTxt(b)) + '</option>').join('');
  sel.value = PS_NA_BINNEN.includes(eigen.binnen) ? eigen.binnen : '';
}
function pkNaSave(e){
  if ($('#pk-na-k').hidden) return;
  const b = $('#pk-na-binnen').value;
  if (b) e.binnen = b;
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
