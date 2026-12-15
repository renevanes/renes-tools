/* Fijner volume met de volumeknoppen (podcasts, radio en voorlezen; Java: FijnVolume).
   Dezelfde kaart staat bij Podcasts → Instellingen (voorvoegsel ps) en bij Spraak (sv). */
function fvInfo(){
  const d = { aan: true, fijn: 3, keuzes: [2, 3, 4], stappen: 15 };
  if (typeof Android.fijnVolume !== 'function') return null; // oudere app: geen fijn volume
  const o = rdJson(Android.fijnVolume(), {});
  return Object.assign(d, o, { stappen: o.stappen > 0 ? o.stappen : 15 });
}
/** Uitleg bij de stand. Zuiver. */
function fvUitleg(i){
  if (!i.aan) return t('Uit: de gewone stappen van Android.');
  if (i.perDruk === 'gemiddeld') return t('Elke druk op de volumeknop is een hele stap van Android; met de schuif in de speler kan het fijner.');
  if (i.perDruk === 'groot') return t('Elke druk op de volumeknop is twee hele stappen van Android; met de schuif in de speler kan het fijner.');
  return t('De volumeknoppen hebben {m} kleinere stappen in plaats van {s}. Vasthouden of snel drukken gaat met hele stappen.', { m: fmtNum(fvAantal(i.fijn, i.stappen)), s: fmtNum(i.stappen) });
}
/** Hoeveel drukken van stil naar het hoogste (bij 1,5 keer zo fijn naar boven afgerond, zoals FijnVolume.doel). Zuiver. */
function fvAantal(fijn, stappen){ return Math.ceil(fijn * stappen - 1e-9); }
function fvRender(pre){
  const kaart = $('#' + pre + '-fvk'); if (!kaart) return;
  const i = fvInfo(); kaart.hidden = !i; if (!i) return;
  const b = $('#' + pre + '-fv'); b.classList.toggle('on', !!i.aan); b.setAttribute('aria-checked', i.aan ? 'true' : 'false');
  const sel = $('#' + pre + '-fvstap'), sig = i.keuzes.join() + '|' + i.stappen + '|' + rgLang().id;
  if (sel.dataset.sig !== sig){
    sel.dataset.sig = sig;
    sel.replaceChildren(...i.keuzes.map(n => { const o = document.createElement('option'); o.value = String(n); o.textContent = t('{n} keer zo fijn ({m} stappen)', { n: fmtNum(n), m: fmtNum(fvAantal(n, i.stappen)) }); return o; }));
  }
  sel.value = String(i.fijn); sel.disabled = !i.aan;
  // Hoe groot één druk is (wens van Rene, 15-12-2026: 's nachts ging harder en zachter te langzaam); een oudere app kent het niet
  const dw = $('#' + pre + '-fvdrukw'), dr = $('#' + pre + '-fvdruk');
  if (dw && dr) { dw.hidden = !i.perDruk; if (i.perDruk) { dr.value = i.perDruk; dr.disabled = !i.aan; } }
  $('#' + pre + '-fvu').textContent = fvUitleg(i);
}
function fvZet(pre, wat, v){
  const i = fvInfo(); if (!i) return;
  if (wat === 'aan') Android.fijnVolumeSet(!i.aan, i.fijn);
  else if (wat === 'druk') { if (typeof Android.fijnVolumeDruk === 'function') Android.fijnVolumeDruk(String(v)); }
  else Android.fijnVolumeSet(i.aan, +v);
  fvRender(pre);
}
/** Een volumeknop terwijl Tools in beeld is en speelt (Java: MainActivity.dispatchKeyEvent). */
window.onFijnVolume = function(n, max){
  if (!(max > 0)) return;
  // Grote speler open: de schuif laat het zien (geen melding erover)
  if (typeof plIsOpen !== 'undefined' && plIsOpen && $('#pl-volwrap').style.display !== 'none') { const r = $('#pl-vol'); r.max = max; r.value = n; if (typeof plVolTxt === 'function') plVolTxt(r); return; }
  toast(t('Volume {p}%', { p: fmtNum(Math.round(n / max * 100)) }));
};

/* Zacht beginnen (Java: PodcastZacht): een luisterbeurt in de avond begint op een zacht volume. Kaart op Instellingen van Podcasts. */
function psZachtInfo(){ return typeof Android.podZacht === 'function' ? rdJson(Android.podZacht(), null) : null; } // oudere app: de kaart blijft weg
function psZachtHm(m){ return String(Math.floor(m / 60)).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0'); }
function psZachtMin(v, std){ const m = /^(\d{1,2}):(\d{2})$/.exec(String(v || '')); return m && +m[1] < 24 && +m[2] < 60 ? +m[1] * 60 + +m[2] : std; }
/** Uitleg bij de stand. Zuiver. */
function psZachtUitleg(i){
  if (i.wijze === 'uit') return t('Uit: de speler begint op het volume van je telefoon.');
  const waar = i.luidspreker ? ' ' + t('Alleen op de luidspreker van de telefoon.') : '';
  const pz = psZachtPauzeNaam(i.pauze == null ? 30 : i.pauze), dag = i.wijze === 'altijd', direct = i.pauze === 0;
  const opn = i.opnieuw === 'avond' ? ' ' + (dag ? t('Daarna blijft het volume van jou tot de volgende dag.') : t('Daarna blijft het volume van jou tot de volgende avond.'))
    : i.opnieuw === 'eigen' ? ' ' + (dag ? t('Zette je het die dag zelf harder, dan blijft dat zo.') : t('Zette je het die avond zelf harder, dan blijft dat zo.')) : '';
  if (direct && dag) return t('Elke keer dat je weer afspeelt, begint het zacht.') + opn + waar;
  if (direct) return t('Speel je tussen {van} en {tot} weer af, dan begint het elke keer zacht.', { van: fmtHm(psZachtHm(i.van)), tot: fmtHm(psZachtHm(i.tot)) }) + opn + waar;
  if (dag) return t('Elke keer dat je begint met luisteren (na {pauze} of langer niets) begint het zacht.', { pauze: pz }) + opn + waar;
  return t('Begin je tussen {van} en {tot} met luisteren (na {pauze} of langer niets), dan begint het zacht.', { van: fmtHm(psZachtHm(i.van)), tot: fmtHm(psZachtHm(i.tot)), pauze: pz }) + opn + waar;
}
function psZachtPauzeNaam(m){ return m <= 0 ? t('Direct') : m < 60 ? tn(m, 'één minuut', '{n} minuten') : tn(m / 60, 'een uur', '{n} uur'); }
function psZachtTxt(){ $('#ps-zacht-pt').textContent = t('{p}% van het hoogste volume', { p: fmtNum(+$('#ps-zacht-pct').value) }); }
function psZachtRender(){
  const kaart = $('#ps-zk'); if (!kaart) return;
  const i = psZachtInfo(); kaart.hidden = !i || !i.wijze; if (kaart.hidden) return;
  $('#ps-zacht').value = i.wijze;
  $('#ps-zacht-meer').hidden = i.wijze === 'uit'; $('#ps-zacht-tijd').style.display = i.wijze === 'avond' ? '' : 'none';
  $('#ps-zacht-van').value = psZachtHm(i.van); $('#ps-zacht-tot').value = psZachtHm(i.tot);
  const r = $('#ps-zacht-pct'); r.min = i.min || 1; r.max = i.max || 40; r.value = i.pct; psZachtTxt();
  const nu = $('#ps-zacht-nu'), kan = i.nuPct >= (i.min || 1) && i.nuPct <= (i.max || 40) && i.nuPct !== i.pct;
  nu.style.display = kan ? '' : 'none'; if (kan) nu.textContent = t('Het volume van nu gebruiken ({p}%)', { p: fmtNum(i.nuPct) });
  const op = $('#ps-zacht-op'); op.hidden = !i.opnieuw; // oudere app: deze keuzes blijven weg
  if (i.opnieuw) {
    $('#ps-zacht-opn').value = i.opnieuw;
    $('#ps-zacht-opn option[value="eigen"]').textContent = i.wijze === 'altijd' ? t('Niet als je het die dag zelf harder zette') : t('Niet als je het zelf harder zette');
    $('#ps-zacht-opn option[value="avond"]').textContent = i.wijze === 'altijd' ? t('Eén keer per dag') : t('Eén keer per avond');
    const ps = $('#ps-zacht-pauze'), l = Array.isArray(i.pauzes) && i.pauzes.length ? i.pauzes : [0, 5, 15, 30, 60, 120, 240];
    ps.innerHTML = l.map(m => '<option value="' + (+m) + '">' + esc(psZachtPauzeNaam(+m)) + '</option>').join('');
    ps.value = String(i.pauze);
  }
  const ls = $('#ps-zacht-ls'); ls.classList.toggle('on', !!i.luidspreker); ls.setAttribute('aria-checked', i.luidspreker ? 'true' : 'false');
  $('#ps-zacht-u').textContent = psZachtUitleg(i);
}
function psZachtZet(o){ const i = psZachtInfo(); if (!i) return; const op = i.opnieuw ? { opnieuw: i.opnieuw, pauze: i.pauze } : {}; Android.podZachtZet(JSON.stringify(Object.assign({ wijze: i.wijze, van: i.van, tot: i.tot, pct: i.pct, luidspreker: !!i.luidspreker }, op, o))); if (PS_SCHERMEN.includes(current)) psZachtRender(); }
function psZacht(){
  const i = psZachtInfo(); if (!i) return;
  const op = i.opnieuw ? { opnieuw: $('#ps-zacht-opn').value, pauze: $('#ps-zacht-pauze').value === '' ? i.pauze : +$('#ps-zacht-pauze').value } : {};
  psZachtZet(Object.assign({ wijze: $('#ps-zacht').value, van: psZachtMin($('#ps-zacht-van').value, i.van), tot: psZachtMin($('#ps-zacht-tot').value, i.tot), pct: +$('#ps-zacht-pct').value }, op));
}
function psZachtNu(){ const i = psZachtInfo(); if (i && i.nuPct > 0) psZachtZet({ pct: i.nuPct }); }
function psZachtLs(){ const i = psZachtInfo(); if (i) psZachtZet({ luidspreker: !i.luidspreker }); }
/** Korte melding van de speler (Java: PodcastService.melding): zacht begonnen, of terug in de vorige aflevering. Eén keer per melding. */
let pcMeldT = 0;
function pcMeldKort(st){
  const m = st && st.meld; if (!m || !(m.t > pcMeldT)) return;
  const eerste = !pcMeldT; pcMeldT = m.t;
  if (eerste && Date.now() - m.t > 15000) return; // van voor het openen van de app
  if (m.wat === 'zacht') toast(t('Zacht begonnen. Harder kan met de volumeknoppen.'));
  else if (m.wat === 'terug') toast(t('Terug in de vorige aflevering. Met ⏭ ga je weer verder.'));
}
