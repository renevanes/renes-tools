/* ---------- Schermafbeeldingen (wens van Rene, 17-12-2026: "sta screenshot maken toe, configureerbaar") ----------
 * Op ID-kopie afschermen, Stamgegevens en Bankzaken staat Tools standaard geen schermafbeeldingen toe (FLAG_SECURE).
 * Per onderdeel aan te zetten (Java: Schermafdruk, MainActivity.applySecure); "recente apps" blijft altijd afgeschermd.
 * Instellingen → Schermafbeeldingen, en voor ID-kopie ook op het scherm zelf (weggaan zou het werk daar wissen). */
const SA_SOORTEN = ['idkopie', 'stamgegevens', 'bank'];
function saLees(){ try { return JSON.parse(Android.schermafdruk()) || {}; } catch (e) { return {}; } }
function saStandTekst(aan){ return aan ? t('Toegestaan') : t('Afgeschermd'); }
function saSamenvatting(){
  const s = saLees(), n = SA_SOORTEN.filter(x => s[x]).length;
  return n ? tn(n, 'Toegestaan bij één onderdeel', 'Toegestaan bij {n} onderdelen') : t('Overal afgeschermd');
}
function saKnop(b, aan){ if (!b) return; b.classList.toggle('on', !!aan); b.setAttribute('aria-checked', aan ? 'true' : 'false'); }
function saRender(){
  const s = saLees();
  SA_SOORTEN.forEach(x => { saKnop($('#sa-' + x), s[x]); const st = $('#sa-' + x + '-st'); if (st) st.textContent = saStandTekst(s[x]); });
  const bankRij = $('#sa-bank') && $('#sa-bank').closest('.sw'); if (bankRij) bankRij.hidden = typeof isPlay === 'function' && isPlay(); // geen Bankzaken in de Play-versie
  const rij = $('#id-sa-rij'); if (rij) { saKnop($('#id-sa'), s.idkopie); $('#id-sa-st').textContent = s.idkopie ? t('Je kunt hier een schermafbeelding maken.') : t('Android blokkeert schermafbeeldingen op dit scherm.'); }
  if (typeof stSum === 'function') stSum('scherm', saSamenvatting());
}
function saZet(soort, b){
  const aan = !(b && b.classList.contains('on'));
  if (aan) { askConfirm(t('Schermafbeeldingen toestaan?'), t('Dan kun jij, maar ook een app die je scherm opneemt of deelt, vastleggen wat hier staat. Een schermafbeelding komt in je galerij en kan in een backup van je foto\'s terechtkomen.'), t('Toestaan'), () => saZetNu(soort, true)); return; }
  saZetNu(soort, false);
}
function saZetNu(soort, aan){
  if (!Android.schermafdrukZet(soort, aan)) { toast(t('Dat lukte niet.')); return; }
  Android.vibrate(10);
  saRender();
  toast(aan ? t('Schermafbeeldingen toegestaan') : t('Schermafbeeldingen weer afgeschermd'));
}
