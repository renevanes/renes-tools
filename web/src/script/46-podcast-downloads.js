/* ---------- Podcasts downloaden voor offline luisteren ----------
 * Android downloadt (gaat door op de achtergrond); afspelen kiest vanzelf het bestand als het er is. */
let pcDl = [], pcDlMap = {}, pcDlT = null;
function pcDlLoad(){
  pcDl = rdJson(Android.podDlList(), []);
  pcDlMap = {}; pcDl.forEach(d => { pcDlMap[d.key] = d; });
  return pcDl;
}
function pcDlBusy(d){ return d && (d.state === 'running' || d.state === 'queued' || d.state === 'paused'); }
/* Korte tekst voor in een rij: "Offline", "↓ 45%", "Wacht op wifi" */
function pcDlTxt(d){
  if (!d) return '';
  if (d.state === 'done') return '✓ Offline';
  if (d.state === 'failed') return '⚠ ' + t(d.reason || 'Downloaden mislukt');
  if (d.state === 'paused') return '↓ ' + t(d.reason || 'Gepauzeerd');
  if (d.state === 'queued') return '↓ In de wachtrij';
  return '↓ ' + (d.total > 0 ? Math.min(99, Math.floor(d.bytes / d.total * 100)) + '%' : t('Bezig'));
}
/* Menu-keuzes voor een aflevering (in elk afleveringmenu) */
function pcDlActs(ep, pod){
  const d = pcDlMap[ep.key];
  if (!d) return [['↓ Downloaden voor offline', () => pcDlStart(ep, pod)]];
  if (d.state === 'done') return [['Download verwijderen', () => pcDlRemove(ep.key)]];
  if (d.state === 'failed') return [['↓ Opnieuw downloaden', () => { Android.podDlRemove(ep.key); pcDlStart(ep, pod); }], ['Download weghalen', () => pcDlRemove(ep.key)]];
  return [['Downloaden stoppen', () => pcDlRemove(ep.key)]];
}
function pcDlStart(ep, pod){
  const e = Android.podDlStart(JSON.stringify({ ep: pcSlimEp(ep), pod: pcSlimPod(pod) }));
  if (e) { toast(e); return; }
  const pr = rdJson(Android.podDlPrefs(), {});
  toast(pr.wifiOnly ? '↓ Downloaden (via wifi)' : '↓ Downloaden');
  pcDlRefresh();
}
function pcDlRemove(key){ Android.podDlRemove(key); pcDlRefresh(); }
/* Alles bijwerken wat downloads toont, en blijven kijken zolang er iets bezig is */
let pcDlSig = {};
function pcDlRefresh(){
  pcDlLoad();
  if (current === 'podcasts') pcRenderDl();
  if (current === 'podcast' && pdFeed) {
    // Alleen de tekst van rijen waarvan de download veranderde (de rij zelf blijft staan: tik en focus gaan niet verloren)
    pdRows.forEach((e, i) => {
      const s = pcDlTxt(pcDlMap[e.key]);
      if ((pcDlSig[e.key] || '') === s) return;
      pcDlSig[e.key] = s;
      const sm = document.querySelector('#pd-eps .pcep[data-i="' + i + '"] small'); if (sm) sm.textContent = pdRowInfo(e);
    });
  }
  if (current === 'podsetdl') psDlStand();
  if (current === 'podset') psHubRender(psNa(), rdJson(Android.podDlPrefs(), {}));
  clearTimeout(pcDlT);
  if (pcDl.some(pcDlBusy) && (current === 'podcasts' || current === 'podcast')) pcDlT = setTimeout(pcDlRefresh, 2000);
}
window.onPodDl = function(){ pcDlRefresh(); };

/* Hoofdscherm: lijst "Gedownload" en de instellingen */
let pcDlListSig = '';
function pcDlLine(d){ return [(d.pod || {}).title, pcDlTxt(d), d.state === 'done' && d.bytes ? fmtB(d.bytes) : ''].filter(Boolean).join(' · '); }
function pcDlBar(d){ return pcDlBusy(d) && d.total > 0; }
function pcRenderDl(){
  const wrap = $('#pc-dl-wrap'); if (!wrap) return;
  wrap.style.display = pcDl.length ? 'block' : 'none';
  $('#pc-dl-empty').style.display = pcDl.length ? 'none' : '';
  $('#pc-tab-dl-n').textContent = pcDl.length ? String(pcDl.length) : '';
  $('#pc-tab-dl').setAttribute('aria-label', t('Downloads') + (pcDl.length ? ', ' + pcDl.length : ''));
  const done = pcDl.filter(d => d.state === 'done'), bytes = done.reduce((a, d) => a + (+d.bytes || 0), 0);
  $('#pc-dl-sum').textContent = done.length ? tn(done.length, '{n} aflevering', '{n} afleveringen') + ' · ' + fmtB(bytes) : t(pcDl.some(pcDlBusy) ? 'Bezig met downloaden' : 'Downloaden mislukt');
  // Zelfde rijen als net (alleen voortgang anders): tekst en balk bijwerken, de lijst niet opnieuw opbouwen
  const sig = pcDl.map(d => d.key + ':' + pcDlBar(d)).join('|');
  const rows = $('#pc-dl').children;
  if (sig === pcDlListSig && rows.length === pcDl.length) {
    pcDl.forEach((d, i) => {
      const sm = rows[i].querySelector('small'); if (sm) sm.textContent = pcDlLine(d);
      const bar = rows[i].querySelector('.pcprog i'); if (bar) bar.style.width = Math.min(100, d.bytes / d.total * 100).toFixed(1) + '%';
    });
    return;
  }
  pcDlListSig = sig;
  $('#pc-dl').innerHTML = pcDl.map((d, i) => {
    const e = d.ep || {}, p = d.pod || {};
    return '<div class="pcep"><button class="pcepb" onclick="pcDlTik(' + i + ')">' + pcArt(e.image || p.image) +
      '<span class="pctxt"><b>' + esc(e.title || 'Aflevering') + '</b><small>' + esc(pcDlLine(d)) + '</small>' +
      (pcDlBar(d) ? '<span class="pcprog"><i style="width:' + Math.min(100, d.bytes / d.total * 100).toFixed(1) + '%"></i></span>' : '') + '</span></button>' +
      '<button class="pcmore" onclick="pcDlMenu(' + i + ')" aria-label="' + t('Meer over {titel}', { titel: esc(e.title || t('aflevering')) }) + '">⋯</button></div>';
  }).join('');
}
function pcDlTik(i){ const d = pcDl[i]; if (d) pcTik(d.ep, d.pod, () => pcPlayEp(d.ep, d.pod, false)); }
function pcDlMenu(i){
  const d = pcDl[i]; if (!d) return;
  const acts = [['Afspelen', () => pcPlayEp(d.ep, d.pod, false)]];
  if (d.pod && d.pod.feed) acts.push(['Naar de podcast', () => pdOpen(d.pod)]);
  openSheet(d.ep.title || 'Aflevering', [d.pod && d.pod.title, pcDlTxt(d)].filter(Boolean).join(' · '), acts.concat(pcDlActs(d.ep, d.pod)));
}
function pcDlSettings(){ jumpTo('podsetdl'); } // Instellingen van Podcasts → Downloaden; terug gaat naar waar je was
function pcDlClearAsk(){ askConfirm('Alle downloads verwijderen?', 'De afleveringen blijven gewoon te beluisteren via internet. Wat vanzelf gedownload was, wordt niet opnieuw gedownload; nieuwe afleveringen wel.', 'Verwijderen', () => { Android.podDlClear(); pcDlRefresh(); toast('Downloads verwijderd'); }); }

/* Eén podcast: nieuwe afleveringen vanzelf downloaden (knop naast Volgen, en op Instellingen van deze podcast) */
function pdDlOn(){ const s = rdJson(Android.podSubs(), []).find(x => pdPod && x.id === pdPod.id); return psDoetMee(s, rdJson(Android.podDlPrefs(), {})); }
/** Doet een gevolgde podcast mee met vanzelf downloaden? Bij "alle podcasts" tenzij uitgezet, anders als aangezet (zoals PodcastDownloads.doetMee). */
function psDoetMee(s, pr){ if (!s) return false; return pr.periode !== false && pr.periodeWelke !== 'gekozen' ? !s.dlUit : !!s.dl; }
function pdDlRow(subscribed){
  const b = $('#pd-dl'); if (!b) return;
  b.hidden = !subscribed;
  const on = !!subscribed && pdDlOn();
  b.setAttribute('aria-checked', on ? 'true' : 'false');
  b.innerHTML = uiIcon(on ? 'check' : 'download') + '<span class="lang">' + t('Vanzelf downloaden') + '</span><span class="kort">' + t('Downloaden') + '</span>';
}
function pdDlToggle(){ pdDlZet($('#pd-dl').getAttribute('aria-checked') !== 'true'); }
function pdDlZet(on){
  if (!pdPod) return;
  const e = Android.podAutoDl(pdPod.id, on);
  if (e) { toast(e); return; }
  pdDlRow(true);
  if (current === 'podskip' && typeof pkRender === 'function') pkRender();
  const pr = rdJson(Android.podDlPrefs(), {});
  if (!on) { toast(t('Niet meer vanzelf downloaden')); return; }
  if (pr.periode !== false) toast(t(pr.wifiOnly ? '↓ Wat je nog niet beluisterde van {periode}, wordt gedownload (via wifi)' : '↓ Wat je nog niet beluisterde van {periode}, wordt gedownload', { periode: psPeriodeTxt(pr.periodeDagen) }));
  else toast(t(pr.wifiOnly ? '↓ De nieuwste 3 die je nog niet beluisterde, worden gedownload (via wifi)' : '↓ De nieuwste 3 die je nog niet beluisterde, worden gedownload'));
}

/* ---------- Instellingen van Podcasts: een overzicht (podset) met een scherm per onderwerp ----------
 * Weergave, Afspelen, Reclame overslaan, Volume, Misschien gemist, Downloaden en Abonnementen. Alle velden (#ps-…) staan op die
 * schermen; psRender werkt ze allemaal bij, wat er ook open is. Nieuw scherm = hier, in BACK (02-kern.js), playWeg en
 * DETAIL van ui-patronen. */
const PS_SCHERMEN = ['podset', 'podsetweergave', 'podsetspelen', 'podsetreclame', 'podsetvolume', 'podsetgemist', 'podsetdl', 'podsetabo'];
/** Uitleg bij de keuze "na een aflevering". */
function psUitleg(na){
  return na === 'stop' ? t('De speler stopt na elke aflevering.')
    : na === 'hierna' ? t('De speler gaat verder met Hierna; is die leeg, dan stopt hij.')
    : na === 'nieuw' ? t('Eerst Hierna, dan de volgende van dezelfde podcast, en daarna de nieuwste aflevering die je nog niet hoorde van wat je volgt.')
    : t('Eerst Hierna; is die leeg, dan de volgende aflevering van dezelfde podcast.');
}
function psNa(){ return typeof Android.podNa === 'function' ? rdJson(Android.podNa(), {}) : {}; }
function enterPodSet(){ pcDlLoad(); psRender(); }
function psRender(){
  const n = psNa(), pr = rdJson(Android.podDlPrefs(), {}), na = n.na || 'podcast';
  $('#ps-na').value = na;
  $('#ps-na-uitleg').textContent = psUitleg(na);
  const tg = (id, on) => { const b = $(id); b.classList.toggle('on', !!on); b.setAttribute('aria-checked', on ? 'true' : 'false'); };
  tg('#ps-naslaap', n.naSlaap !== false); tg('#ps-wifi', !!pr.wifiOnly); tg('#ps-autodel', !!pr.autoDelete);
  $('#ps-next').textContent = psNextTxt(n);
  fvRender('ps');
  if (typeof psZachtRender === 'function') psZachtRender();
  psOvRender();
  psPeriodeRender(pr);
  psSlpRender();
  if (typeof pcTikRender === 'function') pcTikRender();
  psDlStand();
  psAboRender();
  if (typeof pwRender === 'function') pwRender();
  if (current === 'podset') psHubRender(n, pr);
}
/** Abonnementen: hoeveel je volgt; uit Spotify overnemen niet in de Play-versie, exporteren pas als je iets volgt. */
function psAboTxt(n){ return n ? tn(n, 'Je volgt één podcast', 'Je volgt {n} podcasts') : t('Je volgt nog geen podcasts'); }
function psAboRender(){
  const n = rdJson(Android.podSubs(), []).length, at = +Android.podRefreshedAt() || 0;
  $('#psa-stand').textContent = [psAboTxt(n), n && at ? t('bijgewerkt {wanneer}', { wanneer: fmtDT(at, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) }) : ''].filter(Boolean).join(' · ');
  $('#psa-spotify').hidden = $('#psa-help-spotify').hidden = isPlay();
  $('#psa-export-k').hidden = !n;
}
/** De rijen van het overzicht: per onderwerp kort hoe het staat. Een rij gaat weg als de app (of deze telefoon) daar
 *  niets van kan; dat volgt de kaarten op dat scherm, die psRender net bijwerkte. */
function psHubRender(n, pr){
  const zet = (id, tekst) => { const e = $(id); if (e) e.textContent = tekst; };
  const verborgen = id => { const e = $(id); return !e || e.hidden; };
  const na = (n && n.na) || 'podcast';
  if (typeof pwSamen === 'function') zet('#ps-sum-weergave', pwSamen());
  zet('#ps-sum-spelen', [na === 'stop' ? t('Stopt na elke aflevering') : na === 'hierna' ? t('Na een aflevering verder met Hierna')
    : na === 'nieuw' ? t('Na een aflevering verder met Hierna, dezelfde podcast of iets nieuws') : t('Na een aflevering verder met Hierna of dezelfde podcast'),
    typeof pcTikLees !== 'function' ? '' : pcTikLees() ? t('Tikken opent de speler') : t('Tikken speelt meteen af')].filter(Boolean).join(' · '));

  const inst = typeof pkInst === 'function' ? pkInst() : null;
  $('#ps-r-reclame').hidden = verborgen('#ps-ov');
  if (inst) {
    const tel = psOvTelNu || psOvTel(inst);
    zet('#ps-sum-reclame', inst.reclame === false ? t('Uit') : !tel.bekend ? t('Aan')
      : tel.bekend < tel.subs ? t('Aan · werkt bij {aan} van de {n} podcasts waarvan het bekend is', { aan: tel.aan, n: tel.bekend })
      : t('Aan · werkt bij {aan} van de {n} podcasts', { aan: tel.aan, n: tel.subs }));
  }

  const vol = [], info = typeof pgInfo === 'function' ? pgInfo() : null;
  if (!verborgen('#ps-gelijk') && info && info.kan) {
    const st = ((inst && inst.gelijk) || {}).sterkte || 'gemiddeld';
    vol.push(t('Volume gelijk houden: {stand}', { stand: PG_STERKTE()[st] || st }));
  }
  const zk = verborgen('#ps-zk') ? null : psZachtInfo();
  if (zk && zk.wijze === 'avond') vol.push(t("Zacht beginnen 's avonds"));
  else if (zk && zk.wijze === 'altijd') vol.push(t('Altijd zacht beginnen'));
  const fv = verborgen('#ps-fvk') ? null : fvInfo();
  if (fv && fv.aan) vol.push(t('Fijner volume'));
  $('#ps-r-volume').hidden = verborgen('#ps-gelijk') && verborgen('#ps-zk') && verborgen('#ps-fvk');
  zet('#ps-sum-volume', vol.length ? vol.join(' · ') : t('Uit'));

  $('#ps-r-gemist').hidden = verborgen('#ps-slp');
  if (!verborgen('#ps-slp')) {
    const d = slpData(), w = d.wijze || 'vragen', open = (d.lijst || []).filter(r => r.st === 'open').length;
    zet('#ps-sum-gemist', [w === 'uit' ? t('Uit') : w === 'vanzelf' ? t('Vanzelf weer op niet beluisterd') : t('Vragen of je ze gehoord hebt'),
      open ? tn(open, 'Eén aflevering om na te kijken', '{n} afleveringen om na te kijken') : ''].filter(Boolean).join(' · '));
  }

  const done = pcDl.filter(d => d.state === 'done');
  zet('#ps-sum-dl', [pr.periode !== false ? t('Vanzelf downloaden: {periode}', { periode: psPeriodeTxt(pr.periodeDagen) }) : t('Vanzelf downloaden uit'),
    pr.wifiOnly ? t('Alleen via wifi') : t('Ook via mobiele data'),
    done.length ? tn(done.length, 'Eén aflevering op je telefoon', '{n} afleveringen op je telefoon') : ''].filter(Boolean).join(' · '));
  zet('#ps-sum-abo', psAboTxt(rdJson(Android.podSubs(), []).length));
  $('#ps-hub-hint').hidden = verborgen('#ps-ov');
}
/** Op Downloaden: wat er nu op de telefoon staat. */
function psDlStand(){
  const el = $('#ps-dl-stand'); if (!el) return;
  const done = pcDl.filter(d => d.state === 'done'), bytes = done.reduce((a, d) => a + (+d.bytes || 0), 0);
  el.textContent = done.length ? t('Op je telefoon: {n} · {grootte}', { n: tn(done.length, '{n} aflevering', '{n} afleveringen'), grootte: fmtB(bytes) }) : t('Nog niets gedownload');
}
/* Vanzelf downloaden over een periode (PodcastDownloads.periodeQueue) en weer verwijderen (opruimen) */
function psPeriodeTxt(d){
  d = +d || 14;
  return d === 7 ? t('de afgelopen week') : d === 30 ? t('de afgelopen maand') : d % 7 === 0 ? t('de afgelopen {n} weken', { n: d / 7 }) : t('de afgelopen {n} dagen', { n: d });
}
function psPeriodeRender(pr){
  pr = pr || rdJson(Android.podDlPrefs(), {});
  const on = pr.periode !== false, b = $('#ps-periode');
  b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false');
  $('#ps-periode-k').hidden = !on;
  $('#ps-welke').value = pr.periodeWelke === 'gekozen' ? 'gekozen' : 'alle';
  $('#ps-dagen').value = String(pr.periodeDagen || 14);
  $('#ps-bewaar').value = String(pr.bewaarDagen == null ? 14 : pr.bewaarDagen);
  $('#ps-maxmb').value = String(pr.maxMb == null ? 2000 : pr.maxMb);
  const subs = rdJson(Android.podSubs(), []), n = subs.filter(s => psDoetMee(s, pr)).length;
  $('#ps-periode-u').textContent = !on ? '' : !subs.length ? t('Je volgt nog geen podcasts.')
    : !n ? t('Nog geen podcast doet mee: zet Vanzelf downloaden aan bij een podcast.')
    : t(pr.wifiOnly ? '{podcasts}: wat je nog niet beluisterde van {periode}, de nieuwste eerst, alleen via wifi.' : '{podcasts}: wat je nog niet beluisterde van {periode}, de nieuwste eerst, ook via mobiele data.',
      { podcasts: tn(n, 'Eén podcast doet mee', '{n} podcasts doen mee'), periode: psPeriodeTxt(pr.periodeDagen) });
}
function psPeriodeZet(o){
  const e = Android.podDlPeriode(JSON.stringify(o));
  if (e) toast(t(e));
  psPeriodeRender();
  if (typeof pdDlRow === 'function' && pdPod) pdDlRow(!!rdJson(Android.podSubs(), []).find(x => x.id === pdPod.id));
}
function psPeriodeAan(){ psPeriodeZet({ periode: rdJson(Android.podDlPrefs(), {}).periode === false }); }
function psPeriode(){
  psPeriodeZet({ periodeWelke: $('#ps-welke').value, periodeDagen: +$('#ps-dagen').value, bewaarDagen: +$('#ps-bewaar').value, maxMb: +$('#ps-maxmb').value });
}
/** "Daarna: <titel> (<podcast>)" of waarom er niets komt. Zuiver. */
function psNextTxt(n){
  if (!n || !n.nu) return '';
  const e = n.next && n.next.ep, p = n.next && n.next.pod;
  if (e) return t('Na deze aflevering: {titel}', { titel: e.title + (p && p.title ? ' · ' + p.title : '') });
  return n.nu === 'stop' ? t('Na deze aflevering stopt de speler.') : '';
}
function psSave(){ const n = psNa(); Android.podNaSet($('#ps-na').value, n.naSlaap !== false); psRender(); if (typeof plQueueSig !== 'undefined') { plQueueSig = ''; if (typeof plRender === 'function') plRender(); } }
function psSlaap(){ const n = psNa(); Android.podNaSet(n.na || 'podcast', n.naSlaap === false); psRender(); }
function psDl(k){ const pr = rdJson(Android.podDlPrefs(), {}); Android.podDlPref(k, !pr[k]); psRender(); }
