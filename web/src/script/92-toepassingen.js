/* ---------- Toepassingen: kiezen welke toepassingen aan staan (wens van Rene, 20-12-2026; modules, laag A) ----------
   De lijst komt uit de modulebladen (modules/*.json): tools/web-samenvoegen.py zet hem hieronder neer, met per module de
   schermen uit zijn HTML-bestanden. Wat uit staat, onthoudt Java (Modules, instellingenbestand modules): de achtergrond
   (taken, wekkers, meldingen) kijkt daar. Hier: geen tegel, niet zoeken, niet openen (eerst de vraag om aan te zetten).
   Basis en bibliotheken (speler, stem, documenten) staan altijd aan. Niet in de Play-versie (daar beslist PLAY_TOOLS). */
const TP_MODULES = /* MODULES */ [];
const TP_MOD = {}, TP_SCHERM = {}, TP_TOOL = {};
TP_MODULES.forEach(m => {
  TP_MOD[m.id] = m;
  if (m.soort !== 'toepassing') return;
  (m.schermen || []).forEach(s => { TP_SCHERM[s] = m.id; });
  (m.tools || []).forEach(k => { TP_TOOL[k] = m.id; });
});
var tpUit = new Set(); // var: playWeg kan al vóór dit script vragen (dan undefined = alles aan)
function tpKan(){ return !(typeof isPlay === 'function' && isPlay()) && typeof Android.modulesStaat === 'function' && typeof Android.modulesZet === 'function'; }
function tpLees(){
  tpUit = new Set();
  if (!tpKan()) return;
  try {
    const r = JSON.parse(Android.modulesStaat() || '{}');
    (Array.isArray(r.uit) ? r.uit : []).forEach(id => {
      if (TP_MOD[id] && TP_MOD[id].soort === 'toepassing') tpUit.add(id);
      else if (typeof id === 'string') try { Android.modulesZet(id, true); } catch (e) { } // geen toepassing (meer): weer aan, anders blijft Java hem overslaan
    });
  } catch (e) { }
}
/** De toepassing van een scherm of tool (alleen toepassingen; basis en bibliotheken: null). */
function tpModVan(naam){ return TP_SCHERM[naam] || TP_TOOL[naam] || null; }
/** Staat het scherm of de tool uit (in playWeg, dus overal waar de Play-versie iets weglaat)? */
function tpWeg(naam){ if (!tpUit || !tpUit.size) return false; const id = tpModVan(naam); return !!id && tpUit.has(id); }
function tpNaam(id){ const m = TP_MOD[id]; return m ? t(m.naam) : id; }
/** Toepassingen die id (via nodig, ook verder weg) gebruiken, of die id nodig heeft. */
function tpNodigVan(id, zien){
  zien = zien || new Set();
  ((TP_MOD[id] || {}).nodig || []).forEach(n => { if (TP_MOD[n] && TP_MOD[n].soort === 'toepassing' && !zien.has(n)) { zien.add(n); tpNodigVan(n, zien); } });
  return zien;
}
function tpGebruikers(id){
  return TP_MODULES.filter(m => m.soort === 'toepassing' && m.id !== id && tpNodigVan(m.id).has(id)).map(m => m.id);
}
function tpZetNu(ids, aan){
  let r = null;
  ids.forEach(id => { try { r = Android.modulesZet(id, !!aan); } catch (e) { } });
  tpLees(); tpToepassen();
  if (typeof current !== 'undefined' && current === 'toepassingen') tpRender();
  return r;
}
/** Toepassingen met iets wat blijft lopen tot je het zelf stopt (een dienst op de voorgrond). */
const TP_LOOPT = ['vpn', 'beveiliging', 'podcasts', 'radio', 'opnemen', 'slaappraat', 'locatie', 'routes'];
/** Aan of uit, met wat erbij hoort. naDan: na aanzetten (bijv. het scherm alsnog openen). */
function tpZet(id, aan, naDan){
  const m = TP_MOD[id]; if (!m || m.soort !== 'toepassing' || !tpKan()) return;
  if (aan) {
    const ook = [...tpNodigVan(id)].filter(n => tpUit.has(n));
    tpZetNu([id].concat(ook), true);
    toast(ook.length ? t('{naam} staat aan, met {ook}', { naam: tpNaam(id), ook: ook.map(tpNaam).join(', ') }) : t('{naam} staat aan', { naam: tpNaam(id) }));
    const los = document.getElementById('tp-los'); if (los) los.remove(); // de melding van tpLosUit
    if (naDan) naDan();
    return;
  }
  const ook = tpGebruikers(id).filter(n => !tpUit.has(n));
  const alle = ook.concat([id]);
  const tekst = (ook.length ? t('{ook} gebruikt {naam} en gaat ook uit.', { ook: ook.map(tpNaam).join(', '), naam: tpNaam(id) }) + ' ' : '') +
    t('Je ziet hem dan nergens meer en hij doet niets meer op de achtergrond. Je gegevens blijven bewaard: zet je hem weer aan, dan is alles er weer.') +
    (alle.includes('backup') ? ' ' + t('Let op: er worden dan geen automatische backups meer gemaakt.') : '') +
    (alle.some(x => TP_LOOPT.includes(x)) ? ' ' + t('Wat nu nog loopt (een VPN, de Servercontrole, de speler, een opname) stopt pas als je het zelf stopt.') : '');
  askConfirm(t('{naam} uitzetten?', { naam: tpNaam(id) }), tekst, t('Uitzetten'), () => {
    tpZetNu(alle, false);
    toast(t('{naam} staat uit', { naam: tpNaam(id) }));
  });
}
/** openTool (snelkoppeling, melding, widget): de tool achter de opdracht ("note:…" = notes); staat die uit, dan eerst de vraag. */
const TP_OPEN = { note: 'notes', contact: 'contacts', 'auto-rec': 'recorder', 'pdf-share': 'pdf', 'music-now': 'music', 'ai-spreek': 'ai', 'signalen-bron': 'signalen', 'klembord-link': 'klembord', 'klembord-ww': 'klembord' };
function tpOpenUit(n){
  if (typeof n !== 'string' || !tpUit || !tpUit.size) return false;
  const kop = n.split(':')[0], tool = TP_OPEN[kop] || TP_OPEN[n] || (TP_TOOL[kop] || TP_SCHERM[kop] ? kop : kop.split('-')[0]);
  if (!tpWeg(tool)) return false;
  tpAanVraag(tpModVan(tool), () => openTool(n));
  return true;
}
/** Een scherm van een toepassing die uit staat: eerst vragen of hij aan mag. */
function tpAanVraag(id, naDan){
  if (!TP_MOD[id]) return;
  askConfirm(t('{naam} staat uit', { naam: tpNaam(id) }), t('Deze toepassing staat uit (Instellingen → Toepassingen). Wil je hem aanzetten?'), t('Aanzetten'), () => tpZet(id, true, naDan),
    () => { if (naDan) tpLosUit(id, naDan); });
}
/** Losse app van een toepassing die uit staat, en Rene zet hem niet aan: er is geen startscherm om op terug te vallen, dus dat zeggen. */
function tpLosUit(id, naDan){
  if (typeof SOLO === 'undefined' || !SOLO || current !== 'home' || document.getElementById('tp-los')) return;
  const el = document.createElement('main'); el.id = 'tp-los';
  el.innerHTML = '<div class="empty">' + uiIcon('info') + '<p>' + esc(t('{naam} staat uit', { naam: tpNaam(id) })) + '</p><button class="big tonal" type="button">' + esc(t('Aanzetten')) + '</button></div>';
  el.querySelector('button').addEventListener('click', () => tpZet(id, true, naDan));
  document.body.appendChild(el);
}
/** Tegels, rijen en knoppen naar een toepassing die uit staat verbergen; de rest weer tonen. */
function tpToepassen(){
  document.querySelectorAll('.tp-weg').forEach(el => el.classList.remove('tp-weg'));
  if (tpUit.size) {
    if (typeof TILE_TOOL !== 'undefined') Object.keys(TILE_TOOL).forEach(tid => { if (tpWeg(TILE_TOOL[tid])) { const el = document.getElementById(tid); if (el) el.classList.add('tp-weg'); } });
    document.querySelectorAll('[onclick]').forEach(el => {
      if (el.closest('#s-toepassingen')) return;
      const m = el.getAttribute('onclick').match(/(?:show|jumpTo|openTool)\(['"]([a-zA-Z0-9]+)['"]/);
      if (m && tpWeg(m[1])) el.classList.add('tp-weg');
    });
  }
  if (typeof gsIndex !== 'undefined') gsIndex = null; // Overal zoeken: opnieuw opbouwen zonder wat uit staat
  if (typeof renderHome === 'function') try { renderHome(); } catch (e) { }
  if (typeof obRender === 'function') try { obRender(); } catch (e) { }
  tpSamenvatting();
}
function tpLijst(){ return TP_MODULES.filter(m => m.soort === 'toepassing' && !(typeof isPlay === 'function' && isPlay() && !m.play)); }
function tpSamenvatting(){
  const el = document.getElementById('st-sum-tp'); if (!el) return;
  const n = tpLijst().length, uit = tpUit.size;
  el.textContent = uit ? t('{aan} van {n} staan aan', { aan: n - uit, n }) : t('Alle {n} staan aan', { n });
}
/** De uitleg van een toepassing: de vaste tekst onder zijn tegel, anders die uit het moduleblad. */
function tpUitleg(m){
  const tool = (m.tools || [])[0], tid = tool && typeof TOOL_TILE !== 'undefined' ? TOOL_TILE[tool] : null;
  if (tid && TEGEL_UITLEG[tid]) return t(TEGEL_UITLEG[tid]);
  return m.uitleg ? t(m.uitleg) : '';
}
function tpRij(m){
  const aan = !tpUit.has(m.id), tool = (m.tools || [])[0], tt = tool && TOOLS[tool];
  const nodig = [...tpNodigVan(m.id)].map(tpNaam);
  const uitleg = tpUitleg(m);
  return '<div class="sw tp-rij" data-mod="' + esc(m.id) + '"><span>' + (tt ? '<span aria-hidden="true">' + esc(tt[2]) + ' </span>' : '') + esc(tpNaam(m.id)) +
    (uitleg ? '<small>' + esc(uitleg) + '</small>' : '') +
    (nodig.length ? '<small>' + esc(t('Gebruikt ook: {wat}', { wat: nodig.join(', ') })) + '</small>' : '') +
    '</span><button class="tg' + (aan ? ' on' : '') + '" type="button" role="switch" aria-checked="' + aan + '" aria-label="' + esc(tpNaam(m.id)) + '" data-mod="' + esc(m.id) + '"></button></div>';
}
function tpRender(){
  if (typeof uiLaterScherm === 'function') uiLaterScherm('toepassingen');
  const oud = document.getElementById('tp-oud'), inh = document.getElementById('tp-inhoud');
  if (!oud || !inh) return;
  oud.hidden = tpKan(); inh.hidden = !tpKan();
  if (!tpKan()) return;
  tpLees();
  const lijst = tpLijst().sort((a, b) => tpNaam(a.id).localeCompare(tpNaam(b.id)));
  const uit = lijst.filter(m => tpUit.has(m.id)).length;
  const stand = document.getElementById('tp-stand');
  if (stand) stand.textContent = uit ? tn(uit, 'Eén toepassing staat uit.', '{n} toepassingen staan uit.') : t('Alle toepassingen staan aan.');
  const box = document.getElementById('tp-lijst'), zoek = ((document.getElementById('tp-zoek') || {}).value || '').trim();
  if (zoek) {
    const nrm = s => norm2(s);
    const woorden = nrm(zoek).split(/\s+/).filter(Boolean);
    const treffers = lijst.filter(m => { const h = nrm(tpNaam(m.id) + ' ' + m.naam + ' ' + tpUitleg(m)); return woorden.every(x => h.includes(x)); });
    const d = uiPagDeel('tp', treffers, tpRender);
    box.innerHTML = d.rijen.length ? d.rijen.map(tpRij).join('') : '<p class="note">' + esc(t('Geen toepassing gevonden.')) + '</p>';
    uiPagZet('#tp-pag', d.html);
  } else {
    uiPagZet('#tp-pag', '');
    const sleutel = m => (m.tools || [])[0] || ('mod:' + m.id), perSleutel = {};
    lijst.forEach(m => { perSleutel[sleutel(m)] = m; });
    uiToolGroepen(box, lijst.map(sleutel), k => tpRij(perSleutel[k]), k => !tpUit.has(perSleutel[k].id));
  }
}
function tpEnter(){ tpRender(); }
(function(){
  tpLees();
  // Openen van een scherm van een toepassing die uit staat: eerst de vraag (ook via zoeken, een snelkoppeling of de assistent)
  const showVoor = show;
  show = function(name){
    if (tpWeg(name)) { tpAanVraag(tpModVan(name), () => show(name)); return; }
    return showVoor.apply(this, arguments);
  };
  document.addEventListener('click', e => {
    const b = e.target.closest && e.target.closest('#tp-lijst button.tg[data-mod]');
    if (!b) return;
    const id = b.dataset.mod;
    tpZet(id, tpUit.has(id));
  });
  setTimeout(tpToepassen, 0); // na het laden: tegels en rijen die pas later in de pagina staan
})();
