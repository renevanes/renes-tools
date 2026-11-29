/* Een aflevering lezen op een eigen scherm (s-podep): de beschrijving (shownotes) met klikbare links, zodat een
   lange titel en de inhoud goed te lezen zijn. Titel en beschrijving zijn gegevens van buiten: esc()/textContent,
   translate="no", en links alleen via Android.openUrl (https/http). */
let peEp = null, pePod = null, pePlayFn = null;

/* ep: {title, image, dur, date, desc, key}. pod: {title, image, id}. onPlay: afspelen, of null (dan geen knop). */
function pcEpOpen(ep, pod, onPlay){
  if (!ep) return;
  peEp = ep; pePod = pod || {}; pePlayFn = onPlay || null;
  jumpTo('podep', () => pcEpFill());
}
/* Vanuit de grote speler: eerst de speler sluiten, dan het leesscherm (anders ligt de speler eroverheen). */
function plReadEp(){
  const st = typeof pcSt !== 'undefined' ? pcSt : null;
  if (!st || !st.ep) return;
  const ep = Object.assign({}, st.ep), pod = st.pod || {};
  plClose();
  pcEpOpen(ep, pod, () => pcPlayEp(ep, pod, false));
}
function pcEpFill(){
  const ep = peEp, pod = pePod; if (!ep) return;
  show('podep');
  const desc = pcEpHeel(ep, pod);
  pcSetArt($('#pe-art'), ep.image || (pod && pod.image));
  $('#pe-title').textContent = ep.title || t('Aflevering');
  const dur = ep.dur ? fmtMin(ep.dur / 60) : '', dat = ep.date ? pcDate(ep.date) : '';
  $('#pe-meta').textContent = [(pod && pod.title) || '', dat, dur].filter(Boolean).join(' \u00b7 ');
  pcEpKnop();
  pcEpDesc($('#pe-desc'), desc);
  const h = $('#pe-h1'); if (h) h.focus({ preventScroll: true });
}
/* De hele beschrijving: de lijst heeft alleen het begin bij zich (Java bewaart de hele tekst apart, podEpDesc) */
function pcEpHeel(ep, pod){
  let desc = String((ep && ep.desc) || '');
  if (ep && ep.key && pod && pod.id && typeof Android.podEpDesc === 'function') {
    const heel = String(Android.podEpDesc(pod.id, ep.key) || '');
    if (heel.length > desc.length) desc = heel;
  }
  return desc;
}
/* De knop: Afspelen, Verder luisteren, of als deze aflevering al speelt: naar de speler */
function pcEpSpeelt(){ return !!(peEp && typeof pcSt !== 'undefined' && pcSt.ep && pcSt.ep.key === peEp.key && ['playing', 'connecting', 'paused'].includes(pcSt.status)); }
function pcEpKnop(){
  const b = $('#pe-play'); if (!b) return;
  b.style.display = pePlayFn ? '' : 'none';
  if (!pePlayFn || !peEp) return;
  const speelt = pcEpSpeelt(), verder = +peEp.pos > 0 && !peEp.done;
  b.textContent = speelt ? t('Naar de speler') : verder ? t('Verder luisteren') : t('Afspelen');
  b.dataset.icon = speelt ? 'headphones' : 'play';
}
function pcEpPlay(){
  if (pcEpSpeelt() && typeof plOpen === 'function') { plOpen(); return; }
  const f = pePlayFn; if (f) f();
  setTimeout(pcEpKnop, 350);
}

/* Tikken op een aflevering (wens van Rene, 29-11-2026): 'lezen' (standaard: eerst titel en beschrijving lezen, afspelen
   met de knop ernaast of op het leesscherm) of 'spelen' (meteen afspelen). Instelling podTik in store (gaat mee in de backup). */
function pcTikLees(){ return store.get('podTik', 'lezen') !== 'spelen'; }
function pcTikZet(v){
  store.set('podTik', v === 'spelen' ? 'spelen' : 'lezen');
  pcTikRender();
  // De lijsten opnieuw tekenen: de afspeelknop staat er dan anders in
  try { if (typeof pcRenderCont === 'function') { pcRenderCont(); pcRenderNew(); } } catch (e) { }
  try { if (typeof pdFeed !== 'undefined' && pdFeed && typeof pdRender === 'function') pdRender(); } catch (e) { }
  try { if (typeof pcDlListSig !== 'undefined') { pcDlListSig = ''; if (typeof pcDlRefresh === 'function') pcDlRefresh(); } } catch (e) { }
  try { if (typeof plQueueSig !== 'undefined') plQueueSig = ''; } catch (e) { }
}
function pcTikRender(){
  const s = $('#ps-tik'), u = $('#ps-tik-uitleg'), lees = pcTikLees();
  if (s) s.value = lees ? 'lezen' : 'spelen';
  if (u) u.textContent = lees ? t('Afspelen kan met het rondje ▶ naast de aflevering, of op het leesscherm.') : t('De beschrijving lees je via ⋯ → Beschrijving.');
}
function pcTik(ep, pod, play){ if (pcTikLees()) pcEpOpen(ep, pod, play); else play(); }
/* Het afspeelrondje aan het eind van een rij. Zo afspelen: in de knop van de rij. Zo lezen: een eigen knop.
   Staat als laatste in de knop van de rij; bij lezen sluit het die knop eerst en opent het zijn eigen knop,
   die door het afsluiten van de rij weer dicht gaat. naam = de toegankelijke naam (bijv. Afspelen: titel). */
function pcPlayDeel(icoon, onplay, naam){
  const ic = '<span class="pcplayi" aria-hidden="true">' + uiIcon(icoon) + '</span>';
  if (!pcTikLees()) return ic;
  return '</button><button class="pcplayb" onclick="' + onplay + '" aria-label="' + esc(naam) + '">' + ic;
}
/* Als tikken leest: TalkBack zegt eerst "Lezen:", daarna wat er in de rij staat (titel, podcast, datum, duur) */
function pcLeesSr(){ return typeof pcTikLees === 'function' && pcTikLees() ? '<span class="sr-only">' + esc(t('Lezen:')) + ' </span>' : ''; }

/* De beschrijving tonen met klikbare links. Tekst via textContent (nooit als HTML); een link alleen https(s). */
function pcEpDesc(el, text){
  if (!el) return;
  el.textContent = '';
  const s = String(text || '').trim();
  if (!s){ el.textContent = t('Geen beschrijving.'); return; }
  const re = /https?:\/\/[^\s<>()]+[^\s<>().,!?;:'"\u201d\u2019]/g;
  let last = 0, m;
  while ((m = re.exec(s))){
    if (m.index > last) el.appendChild(document.createTextNode(s.slice(last, m.index)));
    const a = document.createElement('a');
    a.href = '#'; a.className = 'pe-link'; a.textContent = m[0]; a.dataset.u = m[0];
    a.addEventListener('click', peLinkClick);
    el.appendChild(a);
    last = m.index + m[0].length;
  }
  if (last < s.length) el.appendChild(document.createTextNode(s.slice(last)));
}
function peLinkClick(e){
  e.preventDefault();
  const u = e.currentTarget.dataset.u || '';
  if (/^https?:\/\//i.test(u)) Android.openUrl(u);
}
