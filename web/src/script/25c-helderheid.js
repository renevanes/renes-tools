/* Scherm 's avonds zacht (wens van Rene, 01-12-2026): de helderheid van de telefoon 's avonds één keer laag, zoals
   Zacht beginnen bij het volume (Java: Helderheid). Instellingen → Weergave, kaart #st-hh. */
let hh = {};
function hhLees(){ try { hh = JSON.parse(Android.helderheid()) || {}; } catch (e) { hh = {}; } return hh; }
function hhRender(){
  const kaart = $('#st-hh'); if (!kaart) return;
  if (typeof Android.helderheid !== 'function') { kaart.hidden = true; return; } // een oudere app kan het nog niet
  hhLees();
  kaart.hidden = !hh.kan;
  if (!hh.kan) return;
  const aan = !!hh.aan, tg = $('#st-hh-aan');
  tg.classList.toggle('on', aan); tg.setAttribute('aria-checked', aan ? 'true' : 'false');
  $('#st-hh-meer').hidden = !aan;
  $('#st-hh-mag').hidden = !aan || !!hh.mag;
  $('#st-hh-wanneer').value = hh.wanneer === 'tijden' ? 'tijden' : 'thema';
  $('#st-hh-nooit').hidden = !(hh.nooit && hh.wanneer !== 'tijden');
  $('#st-hh-tijd').style.display = hh.wanneer === 'tijden' ? 'flex' : 'none'; // .row zet display zelf: hidden helpt niet
  if (document.activeElement !== $('#st-hh-van')) $('#st-hh-van').value = hh.van || '20:00';
  if (document.activeElement !== $('#st-hh-tot')) $('#st-hh-tot').value = hh.tot || '07:00';
  if (document.activeElement !== $('#st-hh-pct')) $('#st-hh-pct').value = String(hh.pct || 5);
  hhPctTxt();
  const tr = $('#st-hh-terug'), terug = hh.terug !== false;
  tr.classList.toggle('on', terug); tr.setAttribute('aria-checked', terug ? 'true' : 'false');
  $('#st-hh-sub').textContent = hhStand();
}
function hhStand(){
  if (!hh.aan) return t('Uit');
  if (!hh.mag) return t('Toestemming nodig');
  if (hh.toegepast && hh.gezet) return t('Vanavond al zacht gezet');
  if (hh.nooit && hh.wanneer !== 'tijden') return t('Thema wisselt niet vanzelf');
  if (hh.avond) return t('Aan');
  return hh.wanneer === 'tijden' ? t('Aan, vanaf {tijd}', { tijd: hh.van || '20:00' }) : t('Aan, zodra Tools donker wordt');
}
function hhPctTxt(){
  const s = t('{pct}% van de helderheid', { pct: $('#st-hh-pct').value });
  $('#st-hh-pt').textContent = s; $('#st-hh-pct').setAttribute('aria-valuetext', s);
}
function hhZet(patch){
  Android.helderheidZet(JSON.stringify(patch));
  Object.assign(hh, patch);
  setTimeout(() => setIf('setlook', hhRender), 300); // Java bewaart meteen en past het toe op een eigen draad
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
  if (document.hidden || typeof current === 'undefined' || current !== 'setlook' || typeof Android.helderheidZet !== 'function') return;
  Android.helderheidZet('{}'); hhRender();
});
