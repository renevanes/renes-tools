/* ---------- Doorspelen als er gebeld wordt, tijdens een gesprek en naast andere apps (podcasts en radio) ----------
 * Wens van Rene (23-12-2026): elke keuze los aan of uit, altijd te bereiken (ook als er niets speelt of niet gebeld wordt).
 * Java: DoorBellen.Keuze (bellenStaat, bellenZet, bellenToch). Hier: het blad vanuit ⋯ van de speler en van Radio, de knop
 * bij Speler indelen, de kaarten op Instellingen van Podcasts → Afspelen → Bellen, en de vraag als afspelen niet mocht
 * omdat er gebeld wordt (belVraag in de toestand van de speler). */
let belNu = null; // de keuzes; alleen via belZet te veranderen, dus niet elke seconde opnieuw vragen
function belKan(){ return typeof Android.bellenStaat === 'function'; }
function belStaat(vers){ if (!belKan()) return null; if (vers || !belNu) belNu = rdJson(Android.bellenStaat(), {}); return belNu; }
/** Speelt hij door als er gebeld wordt (terwijl het belt of tijdens het gesprek)? */
function belAan(){ const s = belStaat(); return !!s && !!(s.over || s.gesprek); }
function belSamen(s){
  s = s || belStaat() || {};
  return s.over && s.gesprek ? t('Speelt door') : s.over ? t('Tot je opneemt') : s.gesprek ? t('Alleen in gesprek') : t('Pauzeert');
}
function belZet(o){
  if (!belKan()) return;
  belNu = rdJson(Android.bellenZet(JSON.stringify(o)), {});
  psBelRender();
  if (plIsOpen) plRender();
}
/** De losse schakelaars: [veld, korte naam in het blad, pictogram]. */
const BEL_TEGEL = () => [['over', t('Als het belt'), 'phone'], ['gesprek', t('Tijdens een gesprek'), 'calls'], ['start', t('Starten in gesprek'), 'play'],
  ['gelijk', t('Zelfde volume'), 'volume'], ['meld', t('Bij meldingen'), 'bell'], ['apps', t('Naast andere apps'), 'grid']];
const BEL_ALLES = { over: true, gesprek: true, start: true, gelijk: true, meld: true, apps: true };
const BEL_NIETS = { over: false, gesprek: false, start: false, meld: false, apps: false };
/** De tegel in het menu ⋯ van de speler: altijd, ook gepauzeerd of klaargezet. */
function plBellenAct(){
  if (!belKan()) return null; // een oudere app kan het nog niet
  return [t('Doorspelen bij bellen'), () => { setTimeout(belBlad, 0); }, 'phone', { aan: belAan(), stand: belSamen() }];
}
function belPct(p){ return +p >= 100 ? t('Gewoon volume') : t('{p}% van het gewone volume', { p: fmtNum(+p) }); }
function belBlad(){
  const s = belStaat(true); if (!s) return;
  const acts = [{ tegels: BEL_TEGEL().map(([k, naam, ic]) => sheetSchakel(naam, s[k], () => belZet({ [k]: !s[k] }), ic)), opnieuw: belBlad }];
  if (!s.gelijk) acts.push({ kop: t('Volume tijdens bellen') },
    [t('Als het belt'), () => setTimeout(() => belPctKies('pctOver'), 0), 'volume', { stand: fmtNum(+s.pctOver) + '%' }],
    [t('Tijdens een gesprek'), () => setTimeout(() => belPctKies('pctGesprek'), 0), 'volume', { stand: fmtNum(+s.pctGesprek) + '%' }]);
  acts.push({ kop: t('In één keer') },
    [t('Altijd doorspelen, op hetzelfde volume'), () => { belZet(BEL_ALLES); toast(t('Speelt altijd door, op hetzelfde volume')); }, 'check'],
    [t('Alles uit'), () => { belZet(BEL_NIETS); toast(t('Pauzeert als er gebeld wordt')); }, 'close']);
  if (belInstKan()) acts.push([t('Uitleg en instellingen'), () => belNaarInst(), 'settings']);
  openSheet(t('Doorspelen bij bellen'), t('Voor podcasts en radio. Elke keuze staat los aan of uit en werkt meteen, ook midden in een gesprek.'), acts);
}
function belPctKies(veld){
  const s = belStaat(); if (!s) return;
  openSheet(veld === 'pctOver' ? t('Volume als het belt') : t('Volume tijdens een gesprek'), t('Nu {wat}', { wat: belPct(s[veld]) }),
    (s.procent || []).map(p => [belPct(p), () => { belZet({ [veld]: +p }); setTimeout(belBlad, 0); }, +p === +s[veld] ? 'check' : '']));
}
/** De kaarten horen bij Podcasts: niet vanuit een losse app van een andere tool. */
function belInstKan(){ return !playWeg('podsetspelen') && (typeof soloOk !== 'function' || soloOk('podsetspelen')); }
function belNaarInst(){ if (plIsOpen) plClose(); jumpTo('podsetspelen'); uiOpenTo($('#ps-bel')); }

/* ---------- de kaarten op Instellingen van Podcasts → Afspelen → Bellen ---------- */
function psBelRender(){
  const a = $('#ps-bel'), b = $('#ps-belander'); if (!a || !b) return;
  const s = belStaat(true); // een losse app kan het intussen veranderd hebben
  a.hidden = b.hidden = !s;
  if (!s || !$('#ps-bel-over')) return; // de inhoud staat er pas na het eerste openen in (ui-later)
  BEL_TEGEL().forEach(([k]) => { const e = $('#ps-bel-' + k); e.classList.toggle('on', !!s[k]); e.setAttribute('aria-checked', s[k] ? 'true' : 'false'); });
  $('#ps-bel-pct').hidden = !!s.gelijk;
  pkAfVul($('#ps-bel-pover'), s.procent || [], s.pctOver, belPct, null);
  pkAfVul($('#ps-bel-pgesprek'), s.procent || [], s.pctGesprek, belPct, null);
}
function psBelWissel(k){ const s = belStaat(true); if (s) belZet({ [k]: !s[k] }); }
function psBelPct(){ belZet({ pctOver: +$('#ps-bel-pover').value, pctGesprek: +$('#ps-bel-pgesprek').value }); }

/* ---------- afspelen mocht niet omdat er gebeld wordt: één keer vragen of het toch moet ---------- */
const belGevraagd = { podcast: 0, radio: 0 };
function belVraagKijk(bron, st){
  const w = +(st && st.belVraag) || 0;
  if (!w || w === belGevraagd[bron] || !belKan()) return;
  if (Date.now() - w > 20000) { belGevraagd[bron] = w; return; } // van voor het openen van de app
  if (document.querySelector('#sheet.on, .modal.on') || tsZichtbaar()) return; // straks, als er niets anders open is
  belGevraagd[bron] = w;
  openSheet(t('Er wordt nu gebeld'), t('Afspelen tijdens bellen staat uit. In een gesprek op de luidspreker kan de ander het horen.'), [
    [t('Nu toch afspelen'), () => belToch(bron), 'play'],
    [t('Voortaan altijd'), () => { belZet({ start: true }); belToch(bron); }, 'check'],
    [t('Bij bellen instellen'), () => setTimeout(belBlad, 0), 'settings']]);
}
function belToch(bron){ Android.bellenToch(bron); setTimeout(plTick, 400); }
