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
  let desc = ep.desc;
  if (!desc && typeof Android.podEpDesc === 'function' && pod && pod.id && ep.key) desc = String(Android.podEpDesc(pod.id, ep.key) || '');
  pcSetArt($('#pe-art'), ep.image || (pod && pod.image));
  $('#pe-title').textContent = ep.title || t('Aflevering');
  const dur = ep.dur ? fmtMin(ep.dur / 60) : '', dat = ep.date ? pcDate(ep.date) : '';
  $('#pe-meta').textContent = [(pod && pod.title) || '', dat, dur].filter(Boolean).join(' \u00b7 ');
  $('#pe-play').style.display = pePlayFn ? '' : 'none';
  pcEpDesc($('#pe-desc'), desc);
  const h = $('#pe-h1'); if (h) h.focus({ preventScroll: true });
}
function pcEpPlay(){ const f = pePlayFn; if (f) f(); }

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
