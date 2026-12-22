/* ---------- Podcasts: weergave van Luisteren (wens van Rene, 05-12-2026) ----------
   Standaard staan de nieuwe afleveringen voorop (een lijst met Alles tonen), daaronder één regel Verder luisteren die de hele
   lijst opent en onderaan Mijn podcasts als rij. Op Instellingen van Podcasts → Weergave (s-podsetweergave) kies je de
   volgorde en wat er staat; voor Nieuwe afleveringen en Verder luisteren dezelfde keuzes (één regel die de hele lijst opent,
   of een lijst met 3 tot 30 en Alles tonen: pwToon); Mijn podcasts als rij of raster en in welke volgorde, en op welk
   tabblad Podcasts opent. Bewaard in store podWeergave (gaat mee in backups). */
function PW_BLOK(){ return [['nieuw', t('Nieuwe afleveringen'), t('De nieuwste die je nog niet hoorde'), 'bell'],
  ['verder', t('Verder luisteren'), t('Waar je in bezig was'), 'play'], ['mijn', t('Mijn podcasts'), t('Wat je volgt'), 'headphones']]; }
const PW_N = [3, 5, 10, 20, 30];
/** De weergave, opgeschoond: onbekende of ontbrekende waarden worden de standaard. */
function pwCfg(){
  const o = store.get('podWeergave', null) || {}, ids = PW_BLOK().map(x => x[0]);
  const lijst = v => (Array.isArray(v) ? v : []).filter((x, i, a) => ids.includes(x) && a.indexOf(x) === i);
  const volg = lijst(o.volg); ids.forEach(x => { if (!volg.includes(x)) volg.push(x); });
  return { volg, uit: lijst(o.uit),
    nieuw: o.nieuw === 'regel' ? 'regel' : 'lijst', nieuwN: PW_N.includes(+o.nieuwN) ? +o.nieuwN : 10,
    verder: o.verder === 'lijst' ? 'lijst' : 'regel', verderN: PW_N.includes(+o.verderN) ? +o.verderN : 3,
    mijn: o.mijn === 'raster' ? 'raster' : 'rij', mijnVolg: ['recent', 'naam', 'gevolgd'].includes(o.mijnVolg) ? o.mijnVolg : 'nieuw',
    start: ['dl', 'discover'].includes(o.start) ? o.start : 'listen' };
}
/** Eén keuze bewaren (vanaf het scherm of de assistent). */
function pwZet(k, v){ const c = pwCfg(); c[k] = v; store.set('podWeergave', c); pwNa(); }
/** Nieuwe afleveringen of Verder luisteren: 'regel', of hoeveel tegelijk in een lijst. */
function pwToon(blok, v){
  if (!['nieuw', 'verder'].includes(blok) || (v !== 'regel' && !PW_N.includes(+v))) return;
  const c = pwCfg(); if (v === 'regel') c[blok] = 'regel'; else { c[blok] = 'lijst'; c[blok + 'N'] = +v; }
  if (blok === 'nieuw') pcNewToon = 0; else pcContToon = 0;
  store.set('podWeergave', c); pwNa();
}
/** De waarde van de keuzelijst Op Luisteren tonen. */
function pwToonWaarde(blok){ const w = pwCfg(); return w[blok] === 'regel' ? 'regel' : String(w[blok + 'N']); }
function pwAan(id, aan){ const c = pwCfg(); c.uit = c.uit.filter(x => x !== id); if (!aan) c.uit.push(id); store.set('podWeergave', c); pwNa(); pwFocus('.tg[data-id="' + id + '"]'); }
function pwMove(id, dir){
  const c = pwCfg(), i = c.volg.indexOf(id), j = i + dir; if (i < 0 || j < 0 || j >= c.volg.length) return;
  c.volg.splice(i, 1); c.volg.splice(j, 0, id); store.set('podWeergave', c); pwNa(); pwFocus('.mv[data-id="' + id + '"][data-dir="' + dir + '"]');
}
function pwStandaard(){ store.set('podWeergave', {}); pcNewToon = pcContToon = 0; pwNa(); toast(t('Standaardweergave terug')); }
/** Na een wijziging: het scherm Weergave, de rij op het overzicht en Luisteren zelf. */
function pwNa(){ if (current === 'podsetweergave' || current === 'podset') psRender(); if (current === 'podcasts') pcRenderListen(); }
function pwFocus(sel){ const el = document.querySelector('#pw-volg ' + sel); if (el && !el.disabled) el.focus(); else { const r = el && el.closest('.herow'), alt = r && r.querySelector('.mv:not(:disabled), .tg'); if (alt) alt.focus(); } }
function pwOpen(){ show('podsetweergave'); }

/** Luisteren: de blokken in de volgorde uit Weergave, ↻ bij het bovenste blok dat ↻ kan hebben (bij Nieuwe afleveringen als
    regel in die regel). Na elk blok dat opnieuw tekent. */
function pwPas(){
  const box = $('#pc-blokken'); if (!box) return;
  const w = pwCfg(), nu = [...box.children].map(e => e.dataset.blok);
  if (nu.join() !== w.volg.join()) w.volg.forEach(id => { const el = box.querySelector(':scope > [data-blok="' + id + '"]'); if (el) box.appendChild(el); });
  const zichtbaar = id => { const el = box.querySelector(':scope > [data-blok="' + id + '"]'); return !!el && el.style.display !== 'none'; };
  const r = $('#pc-refresh'), naar = zichtbaar('nieuw') && !(zichtbaar('mijn') && w.volg.indexOf('mijn') < w.volg.indexOf('nieuw'))
    ? $(w.nieuw === 'regel' ? '#pc-new-rfla' : '#pc-new-fla') : $('#pc-subs-fla');
  if (r && naar && r.parentNode !== naar) naar.insertBefore(r, naar.firstChild);
  const iets = pcCont.length || pcSubs.length, uit = $('#pc-listen-uit');
  uit.hidden = !iets || !w.uit.length || w.volg.some(zichtbaar);
  if (!uit.hidden) $('#pc-listen-uit-t').textContent = w.volg.every(id => w.uit.includes(id))
    ? t('Je zette alle onderdelen van Luisteren uit.') : t('Er is nu niets nieuws, en de andere onderdelen van Luisteren staan uit.');
}

/* ---------- Het scherm Weergave ---------- */
function pwRender(){
  const el = $('#pw-volg'); if (!el) return;
  const w = pwCfg(), def = PW_BLOK(), n = w.volg.length;
  el.innerHTML = w.volg.map((id, i) => { const d = def.find(x => x[0] === id), aan = !w.uit.includes(id);
    return '<div class="herow heov' + (aan ? '' : ' off') + '" data-id="' + id + '"><span class="stic">' + uiIcon(d[3]) + '</span><span class="nm">' + esc(d[1]) + '<small>' + esc(d[2]) + '</small></span>'
      + heMv(id, -1, i === 0, d[1]) + heMv(id, 1, i === n - 1, d[1]) + heSwitch(aan, t('{naam} tonen', { naam: d[1] }), ' data-id="' + id + '"') + '</div>'; }).join('');
  $('#pw-nieuw').value = pwToonWaarde('nieuw'); $('#pw-verder').value = pwToonWaarde('verder');
  $('#pw-mijn').value = w.mijn; $('#pw-mijn-volg').value = w.mijnVolg;
  $('#pw-start').value = w.start;
  [['nieuw', '#pw-nieuw-k'], ['verder', '#pw-verder-k'], ['mijn', '#pw-mijn-k']].forEach(([id, k]) => { const kaart = $(k); if (kaart) kaart.classList.toggle('pw-uit', w.uit.includes(id)); });
}
/** Kort voor de rij op Instellingen van Podcasts: wat bovenaan staat. */
function pwSamen(){
  const w = pwCfg(), def = PW_BLOK(), aan = w.volg.filter(id => !w.uit.includes(id));
  if (!aan.length) return t('Luisteren is leeg');
  const naam = id => def.find(x => x[0] === id)[1];
  const regels = ['nieuw', 'verder'].filter(id => w[id] === 'regel' && aan.includes(id));
  return [t('{naam} bovenaan', { naam: naam(aan[0]) }), regels.length === 2 ? t('Nieuwe afleveringen en Verder luisteren als één regel')
    : regels.length ? t('{naam} als één regel', { naam: naam(regels[0]) }) : ''].filter(Boolean).join(' · ');
}
(function(){
  // Op het scherm zelf: de inhoud staat er pas na het eerste openen in (ui-later)
  $('#s-podsetweergave').addEventListener('click', e => { const b = e.target.closest && e.target.closest('#pw-volg button'); if (!b || b.disabled) return;
    if (b.classList.contains('tg')) pwAan(b.dataset.id, !b.classList.contains('on')); else if (b.dataset.dir) pwMove(b.dataset.id, +b.dataset.dir); });
})();
