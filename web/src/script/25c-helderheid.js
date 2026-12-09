/* Scherm 's avonds zacht (wens van Rene, 01-12-2026): de helderheid van de telefoon 's avonds laag (en opnieuw na een half uur scherm uit), zoals
   Zacht beginnen bij het volume (Java: Helderheid). Eén instelling op twee plekken (wens van Rene, 06-12-2026):
   Instellingen → Weergave (kaart #st-hh) en Podcasts → Instellingen → Avond en slapen (kaart #ps-hh). */
let hh = {};
const HH_PLEK = ['st', 'ps'], HH_SCHERM = ['setlook', 'podsetavond'];
function hhLees(){ try { hh = JSON.parse(Android.helderheid()) || {}; } catch (e) { hh = {}; } return hh; }
function hhRender(){
  if (!HH_PLEK.some(p => $('#' + p + '-hh'))) return;
  const kan = typeof Android.helderheid === 'function'; // een oudere app kan het nog niet
  if (kan) hhLees();
  HH_PLEK.forEach(p => hhKaart(p, kan && !!hh.kan));
}
function hhKaart(p, kan){
  const kaart = $('#' + p + '-hh'); if (!kaart) return;
  kaart.hidden = !kan;
  if (!kan) return;
  const el = id => $('#' + p + '-hh-' + id);
  const aan = !!hh.aan, tg = el('aan');
  tg.classList.toggle('on', aan); tg.setAttribute('aria-checked', aan ? 'true' : 'false');
  el('meer').hidden = !aan;
  el('mag').hidden = !aan || !!hh.mag;
  el('wanneer').value = hh.wanneer === 'tijden' ? 'tijden' : 'thema';
  el('nooit').hidden = !(hh.nooit && hh.wanneer !== 'tijden');
  el('tijd').style.display = hh.wanneer === 'tijden' ? 'flex' : 'none'; // .row zet display zelf: hidden helpt niet
  if (document.activeElement !== el('van')) el('van').value = hh.van || '20:00';
  if (document.activeElement !== el('tot')) el('tot').value = hh.tot || '07:00';
  if (document.activeElement !== el('pct')) el('pct').value = String(hh.pct || 5);
  hhPctTxt(p);
  const tr = el('terug'), terug = hh.terug !== false;
  tr.classList.toggle('on', terug); tr.setAttribute('aria-checked', terug ? 'true' : 'false');
  el('sub').textContent = hhStand();
}
function hhStand(){
  if (!hh.aan) return t('Uit');
  if (!hh.mag) return t('Toestemming nodig');
  if (hh.toegepast && hh.gezet) return t('Vanavond al zacht gezet');
  if (hh.nooit && hh.wanneer !== 'tijden') return t('Thema wisselt niet vanzelf');
  if (hh.avond) return t('Aan');
  return hh.wanneer === 'tijden' ? t('Aan, vanaf {tijd}', { tijd: hh.van || '20:00' }) : t('Aan, zodra Tools donker wordt');
}
function hhPctTxt(p){
  p = p || 'st';
  const sl = $('#' + p + '-hh-pct'); if (!sl) return;
  const s = t('{pct}% van de helderheid', { pct: sl.value });
  $('#' + p + '-hh-pt').textContent = s; sl.setAttribute('aria-valuetext', s);
}
function hhZet(patch){
  Android.helderheidZet(JSON.stringify(patch));
  Object.assign(hh, patch);
  setTimeout(() => setIf(HH_SCHERM, hhRender), 300); // Java bewaart meteen en past het toe op een eigen draad
}
function hhAan(){
  const aan = !hh.aan;
  hhZet({ aan });
  if (aan && !hh.mag) toast(t('Geef Tools eerst toestemming om de helderheid te wijzigen'));
}
function hhProef(){
  if (!hh.mag) { toast(t('Geef Tools eerst toestemming om de helderheid te wijzigen')); return; }
  if (Android.helderheidProef()) toast(t('Zo zacht wordt het, een paar tellen'));
}
// Terug van de instellingen van Android (toestemming gegeven): meteen opnieuw kijken, dan geldt het ook al vanavond
document.addEventListener('visibilitychange', () => {
  if (document.hidden || typeof current === 'undefined' || !HH_SCHERM.includes(current) || typeof Android.helderheidZet !== 'function') return;
  Android.helderheidZet('{}'); hhRender();
});
