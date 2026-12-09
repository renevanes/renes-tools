/* Facturen: leveranciers beheren (wens van Rene, 09-12-2026). Te beoordelen (nieuw uit de mail), verwijderen en blokkeren,
 * Genegeerde afzenders, "Geen factuur" bij een factuur, en zelf een leverancier uit de mail of alleen handmatig toevoegen.
 * Een geblokkeerde afzender is een leverancier uit de mail met overslaan en negeer: alleen een regel (adres, domein of naam).
 */

/** Waaraan Tools een leverancier herkent, kort (voor de lijst). */
function faHerkTekst(l){
  const h = l.herken || {}, w = [].concat(h.afzenders || [], h.domeinen || [], h.namen || []);
  const nr = (h.btw || []).length + (h.kvk || []).length + (h.iban || []).length;
  if (!w.length && !nr) return t('alleen handmatig');
  const wat = w.slice(0, 2).join(', ') + (w.length > 2 ? '…' : ''), nummers = tn(nr, '1 nummer', '{n} nummers');
  return !nr ? t('herkend aan {wat}', { wat }) : !w.length ? t('herkend aan {wat}', { wat: nummers }) : t('herkend aan {wat} en {nummers}', { wat, nummers });
}

/** Te beoordelen: nieuw gevonden in de mail; de facturen staan al in het dossier, maar gaan pas na Klopt naar de boekhouder. */
function faBeoorRender(lijst){
  const blok = $('#fa-beoor-blok'); if (!blok) return;
  blok.hidden = !lijst.length;
  if (!lijst.length) { $('#fa-beoor').innerHTML = ''; return; }
  $('#fa-beoor-h').textContent = t('Te beoordelen · {n}', { n: lijst.length });
  lijst = lijst.slice().sort((a, b) => (b.laatste || 0) - (a.laatste || 0) || faNaam(a).localeCompare(faNaam(b)));
  $('#fa-beoor').innerHTML = lijst.map(l => {
    const v = faVoorstel(l), id = esc(l.id), naam = esc(faNaam(l));
    return '<div class="srow"><button class="sbtn" data-id="' + id + '" onclick="faOpen(this.dataset.id)"><span class="vpic" aria-hidden="true">' + uiIcon('mail') + '</span>' +
      '<span class="stxt"><b translate="no">' + naam + '</b><small translate="no">' + esc(faUitTekst(l)) + '</small>' +
      (v ? '<small>' + esc(t('Hoort dit bij {naam}?', { naam: v.naam })) + '</small>' : '') + '</span></button>' +
      (l.id === FA_NIET_HERKEND ? '' : '<button class="mini" data-id="' + id + '" onclick="faKlopt(this.dataset.id)" aria-label="' + esc(t('{naam}: klopt', { naam: faNaam(l) })) + '">' + esc(t('Klopt')) + '</button>' +
      '<button class="icon-btn" data-id="' + id + '" onclick="faBlokId(this.dataset.id)" aria-label="' + esc(t('{naam} verwijderen en blokkeren', { naam: faNaam(l) })) + '">' + uiIcon('trash') + '</button>') + '</div>';
  }).join('');
}
function faBlokId(id){ faBlokVraag(faSt.leveranciers.find(x => x.id === id)); }
function faKlopt(id){
  const l = faSt.leveranciers.find(x => x.id === id); if (!l) return;
  const e = Android.facturenLevKlopt(id); if (e) { toast(e); return; }
  toast(t('✓ {naam} staat erbij', { naam: faNaam(l) })); faRender();
}

/** De keuzes voor blokkeren als sheet-regels: domein voorgesteld (bovenaan), dan losse adressen, dan namen bij een platform. */
function faBlokOpties(k, doe){
  const acts = [];
  (k.domeinen || []).forEach(d => acts.push([t('Alles van {domein}', { domein: d }), () => doe('domein', d)]));
  (k.adressen || []).forEach(a => acts.push([t('Alleen {adres}', { adres: a }), () => doe('adres', a)]));
  (k.namen || []).forEach(n => acts.push([t('Alles met de naam {naam} (factuurplatform)', { naam: n }), () => doe('naam', n)]));
  acts.push([t('Zelf een adres of domein invullen…'), () => askInput(t('Afzender negeren'), t('Een mailadres (alleen die afzender) of een domein (alles van dat bedrijf)'), '', t('Verder'), v => {
    v = String(v || '').trim().toLowerCase().replace(/^@/, ''); if (!v) { toast(t('Vul een mailadres of domein in')); return; }
    doe(v.includes('@') ? 'adres' : 'domein', v);
  })]);
  return acts;
}

/** Verwijderen en blokkeren (keuze van Rene): de leverancier en zijn facturen gaan weg, de afzender komt niet terug. */
function faBlokVraag(l){
  if (!l) return;
  const k = rdJson(Android.facturenLevBlokKeuzes(l.id, ''), { error: t('Lukt niet') });
  if (k.error) { toast(k.error); return; }
  const n = l.facturen || l.aantal || 0;
  const doe = (soort, w) => askConfirm(t('{naam} verwijderen?', { naam: faNaam(l) }),
    (n ? tn(n, 'Eén factuur gaat uit het dossier en uit de app.', '{n} facturen gaan uit het dossier en uit de app.') + ' ' : '') +
    t('Mail van {wat} slaat Tools voortaan over. Kopieën in je backup-map, op Drive en in je mail blijven staan. Terugzetten kan bij Facturen → Instellingen → Genegeerde afzenders.', { wat: w }),
    t('Verwijderen'), () => uiBezigNu(t('Verwijderen…'), () => Android.facturenLevBlokkeer(l.id, soort, w)).then(uit => {
      const r = rdJson(uit, { error: t('Verwijderen lukt niet') });
      faRender(); fdLaad();
      if (r.error) { toast(r.error); return; }
      toast(t('✓ {naam} verwijderd; {wat} wordt genegeerd', { naam: faNaam(l), wat: w }));
    }));
  openSheet(t('{naam} verwijderen en blokkeren', { naam: faNaam(l) }), t('Wat moet Tools voortaan negeren?'), faBlokOpties(k, doe));
}

/** Een leverancier die Rene zelf toevoegde: gewoon verwijderen (zonder blokkeren). */
function faZelfWeg(l){
  askConfirm(t('{naam} verwijderen?', { naam: faNaam(l) }), t('De leverancier en zijn facturen in de app gaan weg. Kopieën in je backup-map, op Drive en in je mail blijven staan.'), t('Verwijderen'), () => {
    const e = Android.facturenVerwijder(l.id); if (e) { toast(e); return; }
    toast(t('✓ Verwijderd')); faRender(); fdLaad();
  });
}

/** Bij een factuur uit de mail: geen factuur (nieuwsbrief, orderbevestiging). Deze gaat weg en de afzender wordt voortaan genegeerd. */
function faGeenFactuur(s){
  const k = rdJson(Android.facturenLevBlokKeuzes('', s.sha), { error: t('Lukt niet') });
  if (k.error) { toast(k.error); return; }
  const doe = (soort, w) => {
    const r = rdJson(Android.facturenNegeer(soort, w, s.sha), { error: t('Negeren lukt niet') });
    if (r.error) { toast(r.error); return; }
    toast(t('✓ Weggehaald; {wat} wordt voortaan genegeerd', { wat: w })); fdLaad(); faLaad(); faSamenvatting(); if (current === 'facstuk') goBack(); else if ($('#fd-lijst')) fdRender();
  };
  openSheet(t('Geen factuur'), t('Deze factuur gaat uit het dossier en uit de app. Wat moet Tools voortaan negeren?'), faBlokOpties(k, doe));
}

/* Genegeerde afzenders (Instellingen van Facturen) */
function faNegRegel(l){
  const h = l.herken || {}, a = (h.afzenders || [])[0], n = (h.namen || [])[0];
  if (!l.negeer) return t('Overgeslagen leverancier');
  return a ? (a.includes('@') ? t('Adres: {wat}', { wat: a }) : t('Domein: {wat}', { wat: a })) : n ? t('Naam bij een factuurplatform: {wat}', { wat: n }) : '';
}
function faNegRender(){
  const l = faSt.leveranciers.filter(x => faUit(x) && x.overslaan).sort((a, b) => faNaam(a).localeCompare(faNaam(b)));
  $('#fa-neg').hidden = !l.length;
  $('#fa-neg').innerHTML = l.map(x => '<div class="srow"><span class="stxt" style="flex:1;padding:12px 14px"><b translate="no">' + esc(faNaam(x)) + '</b><small translate="no">' + esc(faNegRegel(x)) + '</small></span>' +
    '<button class="mini" data-id="' + esc(x.id) + '" onclick="faTerugzetten(this.dataset.id)" aria-label="' + esc(t('{naam} terugzetten', { naam: faNaam(x) })) + '">' + esc(t('Terugzetten')) + '</button></div>').join('');
  $('#fa-neg-leeg').innerHTML = l.length ? '' : uiEmpty('mail', t('Je negeert nog geen afzenders.'));
}
function faNegNieuw(){
  askInput(t('Afzender negeren'), t('Een mailadres (alleen die afzender) of een domein (alles van dat bedrijf)'), '', t('Negeren'), v => {
    v = String(v || '').trim().toLowerCase().replace(/^@/, ''); if (!v) { toast(t('Vul een mailadres of domein in')); return; }
    const r = rdJson(Android.facturenNegeer(v.includes('@') ? 'adres' : 'domein', v, ''), { error: t('Negeren lukt niet') });
    if (r.error) { toast(r.error); return; }
    toast(t('✓ {wat} wordt voortaan genegeerd', { wat: v })); faLaad(); faNegRender(); faSamenvatting();
  });
}

/** Leverancier toevoegen: naast websites en de mailbron ook een leverancier uit de mail en een alleen voor handmatige facturen. */
function faZelfSoorten(){
  const bronnen = faSt.leveranciers.filter(x => x.soort === 'mail').map(x => x.id);
  const basis = { id: '', naam: '', soort: 'uitmail', sjabloon: 'uitmail', zelf: true, herken: {}, bronnen, map: true };
  return [
    [t('Leverancier uit je mail') + ' · ' + t('Een afzender of domein die Tools in je mail herkent'), () => flOpen(Object.assign({}, basis), true)],
    [t('Alleen handmatig') + ' · ' + t('Voor facturen die je zelf toevoegt (per post, een losse PDF)'), () => flOpen(Object.assign({}, basis, { bronnen: [] }), true)]];
}
