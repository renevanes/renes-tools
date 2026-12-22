/* Fijner volume met de volumeknoppen (podcasts, radio en voorlezen; Java: FijnVolume).
   Dezelfde kaart staat bij Podcasts → Instellingen (voorvoegsel ps) en bij Spraak (sv). */
function fvInfo(){
  const d = { aan: true, fijn: 3, keuzes: [2, 3, 4], stappen: 15 };
  if (typeof Android.fijnVolume !== 'function') return null; // oudere app: geen fijn volume
  const o = rdJson(Android.fijnVolume(), {});
  const i = Object.assign(d, o, { stappen: o.stappen > 0 ? o.stappen : 15 });
  if (!(i.groot > 0)) i.groot = 1; // oudere app: een grote stap is één stap van Android
  return i;
}
/** Een grote stap (gemiddeld, vasthouden, snel drukken) in procenten van het hele volume. Zuiver. */
function fvGrootPct(i, n){ return Math.max(1, Math.round(i.groot * (n || 1) / i.stappen * 100)); }
/** Hoeveel hele stappen van Android overeenkomen met pct% (zoals FijnVolume.heleAndroidStap). Zuiver. */
function fvHeleStap(stappen, pct){
  if (!(stappen > 0) || !(pct > 0)) return 0;
  const h = Math.round(stappen * pct / 100);
  if (h < 1) return 0;
  return Math.abs(h * 100 / stappen - pct) <= Math.max(0.5, pct * 0.08) ? h : 0;
}
function fvStapKort(pct){ return pct > 0 ? fmtNum(pct) + '%' : t('Fijn stapje'); }
/** Omschrijving van een percentage-stap op deze telefoon (hele stappen van Android of fijne stappen). Zuiver. */
function fvPctUitleg(i, pct){
  const h = fvHeleStap(i.stappen, pct);
  if (h > 0) return t('{p}% ({n})', { p: fmtNum(pct), n: tn(h, '1 stap van Android', '{n} stappen van Android') });
  const tot = fvAantal(i.fijn, i.stappen), n = Math.max(1, Math.round(tot * pct / 100));
  return t('{p}% ({n})', { p: fmtNum(pct), n: tn(n, '1 fijn stapje', '{n} fijne stapjes') });
}
/** Uitleg bij de stand. Zuiver. */
function fvUitleg(i){
  if (!i.aan) return t('Uit: de gewone stappen van Android ({s}).', { s: fmtNum(i.stappen) });
  if (i.stapPct != null && typeof Android.fijnVolumeOpties === 'function') {
    const cap = i.maxPct && i.maxPct < 100 ? ' ' + t('Maximum: {p}%.', { p: fmtNum(i.maxPct) }) : '';
    const snel = i.snelPct > 0 ? t('Vasthouden of snel drukken: {p}%.', { p: fmtNum(i.snelPct) }) : t('Vasthouden en snel drukken gebruiken dezelfde stap.');
    if (i.stapPct > 0) return t('Elke druk verandert het volume met {stap}. {snel}', { stap: fvPctUitleg(i, i.stapPct), snel }) + cap;
    return t('Elke druk is één fijn stapje ({m} stappen in plaats van {s}). {snel}', { m: fmtNum(fvAantal(i.fijn, i.stappen)), s: fmtNum(i.stappen), snel }) + cap;
  }
  if (i.perDruk === 'gemiddeld') return t('Elke druk op de volumeknop is zo\'n {p}% van het volume; met de schuif in de speler kan het fijner.', { p: fmtNum(fvGrootPct(i, 1)) });
  if (i.perDruk === 'groot') return t('Elke druk op de volumeknop is zo\'n {p}% van het volume; met de schuif in de speler kan het fijner.', { p: fmtNum(fvGrootPct(i, 2)) });
  return t('De volumeknoppen hebben {m} kleinere stappen in plaats van {s}. Vasthouden of snel drukken gaat met stappen van zo\'n {p}%.', { m: fmtNum(fvAantal(i.fijn, i.stappen)), s: fmtNum(i.stappen), p: fmtNum(fvGrootPct(i, 1)) });
}
/** Hoeveel drukken van stil naar het hoogste (bij 1,25, 1,5 of 1,75 keer zo fijn naar boven afgerond, zoals FijnVolume.doel). Zuiver. */
function fvAantal(fijn, stappen){ return Math.ceil(fijn * stappen - 1e-9); }
/** De plek op de schuif voor een keuze (de dichtstbijzijnde). Zuiver. */
function fvPlek(i, fijn){ let b = 0; i.keuzes.forEach((x, n) => { if (Math.abs(x - fijn) < Math.abs(i.keuzes[b] - fijn)) b = n; }); return b; }
/** Tekst onder de schuif (wens van Rene, 15-12-2026: een schuif met tussenstapjes in plaats van een keuzelijst). */
function fvStapTxt(pre){
  const i = fvInfo(), r = $('#' + pre + '-fvstap'), uit = $('#' + pre + '-fvst'); if (!i || !r || !uit) return;
  const n = i.keuzes[Math.max(0, Math.min(i.keuzes.length - 1, +r.value))];
  const tx = t('{m} stappen ({n} keer zo fijn); gewoon is {s}', { m: fmtNum(fvAantal(n, i.stappen)), n: fmtNum(n), s: fmtNum(i.stappen) });
  uit.textContent = tx; r.setAttribute('aria-valuetext', tx);
}
function fvOptieTxt(pre){
  const i = fvInfo(); if (!i) return;
  const sp = $('#' + pre + '-fvstappct'), spt = $('#' + pre + '-fvstappct-t');
  if (sp && spt) {
    const p = +sp.value | 0;
    const tot = fvAantal(i.fijn, i.stappen), fijnPct = Math.round(1000 / tot) / 10;
    const tx = p <= 0 ? t('Eén fijn stapje (zo\'n {p}% · 1 van {m})', { p: fmtNum(fijnPct), m: fmtNum(tot) }) : fvPctUitleg(i, p);
    spt.textContent = tx; sp.setAttribute('aria-valuetext', tx);
  }
  const sn = $('#' + pre + '-fvsnelpct'), snt = $('#' + pre + '-fvsnelpct-t');
  if (sn && snt) {
    const p = +sn.value | 0;
    const tx = p <= 0 ? t('Zelfde stap als één druk') : fvPctUitleg(i, p);
    snt.textContent = tx; sn.setAttribute('aria-valuetext', tx);
  }
  const mx = $('#' + pre + '-fvmax'), mxt = $('#' + pre + '-fvmax-t');
  if (mx && mxt) {
    const p = +mx.value | 0;
    const tx = p >= 100 ? t('Geen grens (tot 100%)') : t('Hooguit {p}% van het hoogste volume', { p: fmtNum(p) });
    mxt.textContent = tx; mx.setAttribute('aria-valuetext', tx);
  }
}
function fvOptieZet(pre, veld, v){
  if (typeof Android.fijnVolumeOpties !== 'function') return;
  const o = {}; o[veld] = +v | 0;
  Android.fijnVolumeOpties(JSON.stringify(o));
  fvRender('ps'); fvRender('sv');
  if (typeof psPlVolRender === 'function') psPlVolRender();
  if (typeof plIsOpen !== 'undefined' && plIsOpen && typeof plVolRender === 'function') plVolRender(typeof plModel === 'function' ? plModel() : null);
}
function fvRender(pre){
  const kaart = $('#' + pre + '-fvk'); if (!kaart) return;
  const i = fvInfo(); kaart.hidden = !i; if (!i) return;
  const b = $('#' + pre + '-fv'); b.classList.toggle('on', !!i.aan); b.setAttribute('aria-checked', i.aan ? 'true' : 'false');
  const r = $('#' + pre + '-fvstap');
  r.max = String(i.keuzes.length - 1); r.value = String(fvPlek(i, i.fijn)); r.disabled = !i.aan;
  fvStapTxt(pre);
  const opt = $('#' + pre + '-fvopties'), dw = $('#' + pre + '-fvdrukw'), dr = $('#' + pre + '-fvdruk');
  const nieuw = i.stapPct != null && typeof Android.fijnVolumeOpties === 'function';
  if (opt) {
    opt.hidden = !nieuw;
    if (nieuw) {
      const sp = $('#' + pre + '-fvstappct'), sn = $('#' + pre + '-fvsnelpct'), sna = $('#' + pre + '-fvsnelna'), mx = $('#' + pre + '-fvmax');
      if (sp) { sp.value = String(i.stapPct || 0); sp.disabled = !i.aan; }
      if (sn) { sn.value = String(i.snelPct == null ? 7 : i.snelPct); sn.disabled = !i.aan; }
      if (sna) { sna.value = String(i.snelNa == null ? 2 : i.snelNa); sna.disabled = !i.aan || !(+sn.value); }
      if (mx) { mx.value = String(i.maxPct || 100); mx.disabled = false; } // maximumvolume geldt ook voor de schuif in de speler
      fvOptieTxt(pre);
    }
  }
  if (dw && dr) {
    dw.hidden = nieuw || !i.perDruk;
    if (!dw.hidden) {
      const o = dr.querySelector('option[value="gemiddeld"]'), g = dr.querySelector('option[value="groot"]');
      if (o) o.textContent = t('Gemiddeld: zo\'n {p}% per druk', { p: fmtNum(fvGrootPct(i, 1)) });
      if (g) g.textContent = t('Groot: zo\'n {p}% per druk', { p: fmtNum(fvGrootPct(i, 2)) });
      dr.value = i.perDruk; dr.disabled = !i.aan;
    }
  }
  $('#' + pre + '-fvu').textContent = fvUitleg(i);
}
function fvZet(pre, wat, v){
  const i = fvInfo(); if (!i) return;
  if (wat === 'aan') Android.fijnVolumeSet(!i.aan, i.fijn);
  else if (wat === 'druk') { if (typeof Android.fijnVolumeDruk === 'function') Android.fijnVolumeDruk(String(v)); }
  else { const n = i.keuzes[+v]; if (n != null) Android.fijnVolumeSet(i.aan, n); } // v = plek op de schuif
  fvRender('ps'); fvRender('sv');
  if (typeof psPlVolRender === 'function') psPlVolRender();
}

/* Volume in de speler (Instellingen van Podcasts → Geluid, kaart #ps-plvol). */
function psPlVolStand(n, max){
  const el = $('#ps-plvol-nu'); if (!el) return;
  if (!(max > 0)) { el.textContent = ''; el.hidden = true; return; }
  el.hidden = false;
  el.textContent = t('Nu: {p}% ({n} van {max})', { p: fmtNum(Math.round(n / max * 100)), n: fmtNum(n), max: fmtNum(max) });
}
function psPlVolRender(){
  const kaart = $('#ps-plvol'); if (!kaart) return;
  const heeftVol = typeof Android.telefoonVolume === 'function' && typeof Android.fijnVolume === 'function';
  kaart.hidden = !heeftVol; if (!heeftVol) return;
  const v = rdJson(Android.telefoonVolume(), {});
  psPlVolStand(v.n, v.max);
  const toon = typeof plVolToonGet === 'function' ? plVolToonGet() : 'pct';
  const knop = typeof plVolKnopGet === 'function' ? plVolKnopGet() : true;
  $('#ps-plvol-toon').value = toon;
  const b = $('#ps-plvol-knop'); b.classList.toggle('on', knop); b.setAttribute('aria-checked', knop ? 'true' : 'false');
  const i = fvInfo(), sw = $('#ps-plvol-stapw');
  const kanStap = !!(i && typeof Android.fijnVolumeOpties === 'function');
  if (sw) {
    sw.hidden = !kanStap || !knop;
    if (!sw.hidden) {
      const sp = i.spelerPct || 0;
      const wijze = sp === -1 ? 'fijn' : sp > 0 ? 'eigen' : 'zelfde';
      $('#ps-plvol-sp').value = wijze;
      $('#ps-plvol-speigen').hidden = wijze !== 'eigen';
      if (wijze === 'eigen') { $('#ps-plvol-sppct').value = String(sp); psPlVolSpTxt(); }
    }
  }
}
function psPlVolZet(wat, v){
  if (wat === 'toon') store.set('plVolToon', ['pct', 'stap', 'beide', 'uit'].includes(v) ? v : 'pct');
  else if (wat === 'knop') store.set('plVolKnop', (typeof plVolKnopGet === 'function' && plVolKnopGet()) ? '0' : '1');
  psPlVolRender();
  if (typeof plIsOpen !== 'undefined' && plIsOpen && typeof plVolRender === 'function') plVolRender(typeof plModel === 'function' ? plModel() : null);
}
function psPlVolSpWijze(w){
  if (typeof Android.fijnVolumeOpties !== 'function') return;
  const val = w === 'fijn' ? -1 : w === 'eigen' ? Math.max(1, +$('#ps-plvol-sppct').value || 5) : 0;
  Android.fijnVolumeOpties(JSON.stringify({ spelerPct: val }));
  psPlVolRender();
}
function psPlVolSpTxt(){
  const i = fvInfo(), r = $('#ps-plvol-sppct'), out = $('#ps-plvol-spt'); if (!i || !r || !out) return;
  const tx = fvPctUitleg(i, +r.value | 0);
  out.textContent = tx; r.setAttribute('aria-valuetext', tx);
}
function psPlVolSpPct(v){
  if (typeof Android.fijnVolumeOpties !== 'function') return;
  Android.fijnVolumeOpties(JSON.stringify({ spelerPct: Math.max(1, Math.min(25, +v | 0)) }));
  psPlVolRender();
}

/** Een volumeknop of volumeverandering terwijl Tools in beeld is (Java: MainActivity.dispatchKeyEvent / FijnVolume). */
window.onFijnVolume = function(n, max, stil){
  if (!(max > 0)) return;
  const m = typeof plModel === 'function' ? plModel() : null;
  // Grote speler open op deze telefoon (niet op een Chromecast): de schuif en het niveau laten het meteen zien
  if (typeof plIsOpen !== 'undefined' && plIsOpen && !(m && m.cast) && $('#pl-volwrap').style.display !== 'none' && !$('#pl-volwrap').classList.contains('pi-weg')) { // volume uit de speler gehaald: een melding, zoals buiten de speler
    const bezig = typeof plVolBezig !== 'undefined' && Date.now() - plVolBezig < 1200;
    if (stil && bezig) return; // niet onder de vinger terugspringen terwijl Rene aan de schuif sleept
    const r = $('#pl-vol'); r.max = max; r.value = n;
    if (!stil && typeof plVolBezig !== 'undefined') plVolBezig = Date.now();
    if (typeof plVolTxt === 'function') plVolTxt(r, m);
    return;
  }
  if (typeof current !== 'undefined' && current === 'podsetvolume') psPlVolStand(n, max);
  if (!stil) toast(t('Volume {p}%', { p: fmtNum(Math.round(n / max * 100)) }));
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
  $('#ps-zacht-meer').hidden = i.wijze === 'uit';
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
  psAvondRender();
}
function psZachtZet(o){ const i = psZachtInfo(); if (!i) return; const op = i.opnieuw ? { opnieuw: i.opnieuw, pauze: i.pauze } : {}; Android.podZachtZet(JSON.stringify(Object.assign({ wijze: i.wijze, van: i.van, tot: i.tot, pct: i.pct, luidspreker: !!i.luidspreker }, op, o))); if (PS_SCHERMEN.includes(current)) psZachtRender(); }
function psZacht(){
  const i = psZachtInfo(); if (!i) return;
  const op = i.opnieuw ? { opnieuw: $('#ps-zacht-opn').value, pauze: $('#ps-zacht-pauze').value === '' ? i.pauze : +$('#ps-zacht-pauze').value } : {};
  psZachtZet(Object.assign({ wijze: $('#ps-zacht').value, pct: +$('#ps-zacht-pct').value }, op));
}
/* De avond (wens van Rene, 15-12-2026: één avond): de tijden van Zacht beginnen gelden ook voor Scherm 's avonds zacht en
   Misschien gemist (Java: PodcastZacht.avond). Kaart bovenaan Avond en slapen; op Weergave via de kaart van het scherm. */
/* Volume per podcast en het hoogste volume 's avonds (wens van Rene, 17-12-2026; Java: PodcastVolume). Een oudere app: kaarten weg. */
function psVolInfo(){ return typeof Android.podVolume === 'function' ? rdJson(Android.podVolume(), null) : null; }
function psVolZet(o){ if (typeof Android.podVolumeZet === 'function') Android.podVolumeZet(JSON.stringify(o)); psVolRender(); }
/** Tekst bij het hoogste volume 's avonds (0 = geen grens). Zuiver. */
function psAvMaxTekst(pct){ return pct > 0 && pct < 100 ? t('Niet harder dan {p}% van het hoogste volume', { p: fmtNum(pct) }) : t('Geen grens'); }
function psAvMaxTxt(){ const r = $('#ps-avmax-pct'); if (!r) return; const tx = psAvMaxTekst(+r.value * 5); $('#ps-avmax-t').textContent = tx; r.setAttribute('aria-valuetext', tx); }
function psAvMax(){ psVolZet({ avondMax: +$('#ps-avmax-pct').value * 5 }); }
function psPv(){ const i = psVolInfo(); if (i) psVolZet({ aan: !i.aan }); }
function psPvVergeet(){ askConfirm(t('Alle bewaarde volumes vergeten?'), t('Elke podcast begint dan weer op het volume dat er op dat moment staat.'), t('Vergeten'), () => psVolZet({ vergeet: true })); }
function psVolRender(){
  const i = psVolInfo(), k = $('#ps-avmax'), p = $('#ps-pvk');
  if (k) { k.hidden = !i; if (i) { const r = $('#ps-avmax-pct'); if (document.activeElement !== r) r.value = String(Math.round((i.avondMax || 0) / 5)); psAvMaxTxt(); } }
  if (p) {
    p.hidden = !i; if (!i) return;
    const b = $('#ps-pv'); b.classList.toggle('on', !!i.aan); b.setAttribute('aria-checked', i.aan ? 'true' : 'false');
    $('#ps-pv-u').textContent = !i.aan ? t('Uit: het volume blijft zoals het staat als je een andere podcast kiest.')
      : (t('Pauzeer je of kies je een andere podcast, dan onthoudt Tools het volume van deze podcast. Begint hij weer, dan staat het volume daar weer op (\'s avonds niet harder dan het hoogste volume, en na zacht beginnen alleen zachter).')
        + ' ' + (i.aantal ? tn(i.aantal, 'Eén podcast heeft een eigen volume.', '{n} podcasts hebben een eigen volume.') : t('Nog geen podcast heeft een eigen volume.')));
    $('#ps-pv-weg').style.display = i.aan && i.aantal ? '' : 'none'; // .big toont zich ook met hidden
  }
}
function psAvondRender(){
  const kaart = $('#ps-avond'); if (!kaart) return;
  const i = psZachtInfo(); kaart.hidden = !i || !i.wijze; if (kaart.hidden) return;
  if (document.activeElement !== $('#ps-avond-van')) $('#ps-avond-van').value = psZachtHm(i.van);
  if (document.activeElement !== $('#ps-avond-tot')) $('#ps-avond-tot').value = psZachtHm(i.tot);
}
function psAvond(){
  const i = psZachtInfo(); if (!i) return;
  psZachtZet({ van: psZachtMin($('#ps-avond-van').value, i.van), tot: psZachtMin($('#ps-avond-tot').value, i.tot) });
  psAvondRender();
  if (typeof hhRender === 'function') setTimeout(hhRender, 300); // het scherm kijkt opnieuw (Java, eigen draad)
  if (typeof psLangRender === 'function') psLangRender();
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
  else if (m.wat === 'podvol') toast(t('Het volume van deze podcast'));
  else if (m.wat === 'terug') toast(t('Terug in de vorige aflevering. Met ⏭ ga je weer verder.'));
}
