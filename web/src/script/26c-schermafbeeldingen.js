/* ---------- Schermafbeeldingen (wens van Rene, 17-12-2026: "sta screenshot maken toe, configureerbaar") ----------
 * Op ID-kopie afschermen, Stamgegevens en Bankzaken staat Tools standaard geen schermafbeeldingen toe (FLAG_SECURE).
 * Per onderdeel aan te zetten (Java: Schermafdruk, MainActivity.applySecure); "recente apps" blijft altijd afgeschermd.
 * Instellingen → Schermafbeeldingen, en voor ID-kopie ook op het scherm zelf (weggaan zou het werk daar wissen). */
const SA_SOORTEN = ['idkopie', 'stamgegevens', 'bank'];
function saKan(){ return typeof Android.schermafdruk === 'function'; }
function saLees(){ if (!saKan()) return {}; try { return JSON.parse(Android.schermafdruk()) || {}; } catch (e) { return {}; } }
function saStandTekst(aan){ return aan ? t('Toegestaan') : t('Afgeschermd'); }
function saSamenvatting(){
  if (!saKan()) return '';
  const s = saLees(), n = SA_SOORTEN.filter(x => s[x]).length;
  return n ? tn(n, 'Toegestaan bij één onderdeel', 'Toegestaan bij {n} onderdelen') : t('Overal afgeschermd');
}
/* Pas vanaf Android 13: daarvoor zou toestaan ook "recente apps" leesbaar maken (Schermafdruk.kan). */
function saMogelijk(s){ return saKan() && (s || saLees()).kan !== false; }
function saKnop(b, aan, kan){ if (!b) return; b.classList.toggle('on', !!aan); b.setAttribute('aria-checked', aan ? 'true' : 'false'); b.disabled = !kan; }
function saRender(){
  const s = saLees(), kan = saMogelijk(s);
  SA_SOORTEN.forEach(x => { saKnop($('#sa-' + x), s[x], kan); const st = $('#sa-' + x + '-st'); if (st) st.textContent = kan ? saStandTekst(s[x]) : ''; });
  const bankRij = $('#sa-bank') && $('#sa-bank').closest('.sw'); if (bankRij) bankRij.hidden = typeof isPlay === 'function' && isPlay(); // geen Bankzaken in de Play-versie
  const oud = $('#sa-oud'); if (oud) oud.hidden = saKan();
  const oudAndroid = $('#sa-android'); if (oudAndroid) oudAndroid.hidden = !saKan() || kan;
  const rij = $('#id-sa-rij'); if (rij) { rij.hidden = !kan; saKnop($('#id-sa'), s.idkopie, kan); $('#id-sa-st').textContent = s.idkopie ? t('Je kunt hier een schermafbeelding maken.') : t('Android blokkeert schermafbeeldingen op dit scherm.'); }
  if (typeof stSum === 'function') stSum('scherm', saSamenvatting());
}
function saZet(soort, b){
  if (!saMogelijk()) return;
  const aan = !(b && b.classList.contains('on'));
  if (aan) { askConfirm(t('Schermafbeeldingen toestaan?'), t('Dan kun jij, maar ook een app die je scherm opneemt of deelt, vastleggen wat hier staat. Een schermafbeelding komt in je galerij en kan in een backup van je foto\'s terechtkomen.'), t('Toestaan'), () => saZetNu(soort, true)); return; }
  saZetNu(soort, false);
}
function saZetNu(soort, aan){
  if (!Android.schermafdrukZet(soort, aan)) { toast(t('Dat lukte niet.')); return; }
  if (typeof Android.vibrate === 'function') Android.vibrate(10);
  saRender();
  toast(aan ? t('Schermafbeeldingen toegestaan') : t('Schermafbeeldingen weer afgeschermd'));
}
