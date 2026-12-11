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

/* Alle leveranciers onder één tabblad (wens van Rene, 09-12-2026: "Uit je mail is gewoon een bron"): websites, leveranciers
   uit de mail en zelf toegevoegde in één lijst, met de bron in de rij. Bovenaan Te beoordelen (de eerste FA_BEOOR_STAP, dan
   Meer tonen); zodra er meer dan FA_UIT_KORT zijn een zoekveld en een keuze voor de bron. Een lange lijst staat in ingeklapte
   groepen: eerst wat niet lukt (open), dan naar de maand van de nieuwste factuur (factuurdatum, `maanden`; niet het moment
   van ophalen); alleen de bovenste open, wat Rene open- of dichtklapte blijft zo (faUitOpen) tot hij Facturen verlaat.
   Zoeken of een bron kiezen toont alles plat. De mailbronnen zelf staan eronder bij Bronnen. */
const FA_UIT_KORT = 8, FA_BEOOR_STAP = 5;
let faBeoorMax = FA_BEOOR_STAP, faUitOpen = null;
const FA_MAILBRON = { gmail: 'Gmail', outlook: 'Outlook' };
/** De naam van een mailbron zoals Rene hem kent (Gmail), anders zijn eigen naam. */
function faMailbronNaam(b){ return b ? FA_MAILBRON[(b.mail || {}).bron] || b.naam : ''; }
/** Waar een leverancier vandaan komt, kort: Website, Uit Gmail, Zelf toegevoegd. */
function faBronTekst(l){
  if (!faUit(l)) return l.soort === 'mail' ? t('Mailbron') : t('Website');
  const b = (l.bronnen || []).map(id => faSt.leveranciers.find(x => x.id === id && x.soort === 'mail')).find(Boolean);
  return l.zelf ? (b ? t('Zelf toegevoegd, uit {bron}', { bron: faMailbronNaam(b) }) : t('Zelf toegevoegd')) : b ? t('Uit {bron}', { bron: faMailbronNaam(b) }) : t('Uit je mail');
}
/** De bron van een leverancier voor de keuzelijst: web, zelf of m:<id van de mailbron>. */
function faBronVan(l, f){
  if (!faUit(l)) return f === 'web';
  if (f === 'zelf') return !!l.zelf;
  return f.startsWith('m:') && (l.bronnen || []).includes(f.slice(2));
}
function faUitZoekQ(n){
  const z = $('#fa-lev-zoek'), b = $('#fa-lev-bron'); if (!z) return '';
  $('#fa-lev-zoekrij').hidden = n <= FA_UIT_KORT && !z.value && !(b && b.value);
  return z.value.trim().toLowerCase();
}
/** Past de leverancier bij de zoekvraag: naam, afzenders, domeinen en namen waaraan hij herkend wordt. */
function faUitPast(l, q){
  if (!q) return true;
  if (/^l[0-9a-f]{6}$/.test(q) && typeof Android.meldingKenmerk === 'function') return faKenmerk(l.id).toLowerCase() === q; // kenmerk uit een melding
  const h = l.herken || {};
  return [faNaam(l), l.naam, ...(h.afzenders || []), ...(h.domeinen || []), ...(h.namen || [])].some(x => String(x || '').toLowerCase().includes(q));
}
/** Het kenmerk van een leverancier in een melding en het logboek (Probleem melden), om een antwoord van Claude terug te vinden. */
const FA_KENMERK = {};
function faKenmerk(id){ return FA_KENMERK[id] || (FA_KENMERK[id] = Android.meldingKenmerk('leverancier', id) || ''); }
/** Van buiten Facturen: zoeken en bron leeg, Te beoordelen weer kort en de groepen weer zoals bij het begin. */
function faUitOpnieuw(){ uiTab('#fa-lt', 'alle'); faBeoorMax = FA_BEOOR_STAP; faUitOpen = null; const z = $('#fa-lev-zoek'), b = $('#fa-lev-bron'); if (z) z.value = ''; if (b) b.value = ''; }
function faBeoorMeer(){
  const n = faBeoorMax; faBeoorMax += FA_BEOOR_STAP * 4; faLevRender();
  const r = document.querySelectorAll('#fa-beoor .srow .sbtn')[n]; if (r) r.focus({ preventScroll: true });
}
/** Vanaf het overzicht naar Te beoordelen. */
function faNaarBeoor(){ faNaarLev('beoor'); }
/** Naar een subtab van Leveranciers (alle, beoor, neg, bron). */
function faNaarLev(sub){ faTab('lev', true); uiTab('#fa-lt', sub, true); }
/** De maand (JJJJ-MM) van de nieuwste factuur, op factuurdatum; '' als er nog geen is. */
function faUitMaand(l){ return Object.keys(l.maanden || {}).filter(k => /^\d{4}-\d{2}$/.test(k) && l.maanden[k] > 0).sort().pop() || ''; }
function faLevFout(l){ return !faUit(l) && ['mis', 'pw'].includes(faPeriode(l).soort); }
/** De groep van een leverancier: lukt niet, of naar de maand van zijn nieuwste factuur, gerekend in de app-zone. */
function faUitGroep(l, nu){
  if (faLevFout(l)) return 'mis';
  const m = faUitMaand(l); if (!m) return 'geen';
  const p = nu || rgParts(Date.now()), d = (p.y * 12 + p.m) - (+m.slice(0, 4) * 12 + +m.slice(5, 7));
  return d <= 2 ? 'recent' : d <= 11 ? 'jaar' : 'ouder';
}
function FA_UIT_GROEPEN(){ return [['mis', t('Lukt niet')], ['recent', t('Afgelopen 3 maanden')], ['jaar', t('Afgelopen jaar')], ['ouder', t('Langer geleden')], ['geen', t('Nog geen facturen')]]; }
/** De keuzelijst Bron: alleen bronnen die er zijn. */
function faBronKeuzes(levs){
  const sel = $('#fa-lev-bron'); if (!sel) return;
  const keuzes = [['', t('Alle bronnen')]];
  if (levs.some(l => !faUit(l))) keuzes.push(['web', t('Websites')]);
  faSt.leveranciers.filter(b => b.soort === 'mail').forEach(b => { if (levs.some(l => faBronVan(l, 'm:' + b.id))) keuzes.push(['m:' + b.id, t('Uit {bron}', { bron: faMailbronNaam(b) })]); });
  if (levs.some(l => l.zelf)) keuzes.push(['zelf', t('Zelf toegevoegd')]);
  const nu = sel.value, html = keuzes.map(([v, n]) => '<option value="' + esc(v) + '">' + esc(n) + '</option>').join('');
  if (sel.dataset.h !== html) { sel.innerHTML = html; sel.dataset.h = html; }
  sel.value = keuzes.some(k => k[0] === nu) ? nu : '';
}
/** Het tabblad Leveranciers: Te beoordelen, de leveranciers (alle bronnen) en de mailbronnen. */
function faLevRender(){
  const box = $('#fa-lijst'); if (!box) return;
  const levs = faSt.leveranciers.filter(l => l.soort !== 'mail' && (!faUit(l) || !l.overslaan));
  const q = faUitZoekQ(levs.length);
  faBronKeuzes(levs);
  const f = ($('#fa-lev-bron') || {}).value || '', past = l => faUitPast(l, q) && (!f || faBronVan(l, f));
  const beoor = levs.filter(l => faUit(l) && l.nieuw && !l.zelf);
  faBeoorRender(beoor);
  const lijst = levs.filter(l => !(faUit(l) && l.nieuw && !l.zelf) && past(l));
  const totaal = levs.length - beoor.length, rij = l => faUit(l) ? faUitRij(l) : faWebRij(l);
  const geen = $('#fa-uit-geen');
  geen.hidden = !(q || f) || lijst.length;
  const ookBeoor = beoor.filter(past).length; // zoeken kijkt ook in Te beoordelen: zeg het als het daar staat
  geen.textContent = ookBeoor ? tn(ookBeoor, 'Niet bij Alle, wel 1 bij Te beoordelen.', 'Niet bij Alle, wel {n} bij Te beoordelen.')
    : q ? t('Niets gevonden voor “{q}”.', { q: $('#fa-lev-zoek').value.trim() }) : t('Geen leveranciers met deze bron.');
  const bronnen = faSt.leveranciers.filter(l => l.soort === 'mail');
  $('#fa-bronnen').hidden = !bronnen.length;
  $('#fa-bronnen').innerHTML = bronnen.map(faWebRij).join('');
  $('#fa-bronnen-leeg').innerHTML = bronnen.length ? '' : uiEmpty('mail', t('Nog geen mailbron. Koppel je mail, dan zoekt Tools daar naar facturen.'), t('Bron toevoegen'), 'faNieuw()');
  faNegLijst('#fa-lneg', '#fa-lneg-leeg');
  if (!levs.length) { box.innerHTML = uiEmpty('document', bronnen.length ? t('Nog geen leveranciers. Zodra je mailbron facturen vindt, staat hier elke afzender apart.') : t('Nog geen leveranciers. Tik op Leverancier toevoegen.')); box.hidden = false; return; }
  box.hidden = !lijst.length;
  const nu = rgParts(Date.now());
  const volg = (a, b) => faUitMaand(b).localeCompare(faUitMaand(a)) || (b.laatste || 0) - (a.laatste || 0) || faNaam(a).localeCompare(faNaam(b));
  if (q || f || totaal <= FA_UIT_KORT) {
    // kort of gefilterd: plat; wat niet lukt eerst, dan de websites zoals Rene ze zette, dan de rest
    const web = lijst.filter(l => !faUit(l)), uit = lijst.filter(faUit).sort(volg);
    box.innerHTML = web.filter(faLevFout).concat(web.filter(l => !faLevFout(l)), uit).map(rij).join('');
    return;
  }
  const delen = FA_UIT_GROEPEN().map(([k, naam]) => [k, naam, lijst.filter(l => faUitGroep(l, nu) === k).sort(volg)]).filter(g => g[2].length);
  // standaard open: wat niet lukt en de bovenste groep daarna; daarna onthoudt hij wat Rene open- of dichtklapte
  if (!faUitOpen) faUitOpen = new Set(delen.filter(g => g[0] === 'mis').concat(delen.filter(g => g[0] !== 'mis').slice(0, 1)).map(g => g[0]));
  box.innerHTML = delen.map(([k, naam, l]) => '<details class="tg-groep" data-k="' + k + '"' + (faUitOpen.has(k) ? ' open' : '') + '><summary><b>' + esc(naam) + '</b><small>' +
    esc(tn(l.length, '{n} leverancier', '{n} leveranciers')) + '</small></summary>' + l.map(rij).join('') + '</details>').join('');
  box.querySelectorAll('details.tg-groep').forEach(d => d.addEventListener('toggle', () => { if (d.open) faUitOpen.add(d.dataset.k); else faUitOpen.delete(d.dataset.k); }));
}
/** Te beoordelen: nieuw gevonden in de mail; de facturen staan al in het dossier, maar gaan pas na Klopt naar de boekhouder. */
function faBeoorRender(lijst){
  const blok = $('#fa-beoor-blok'); if (!blok) return;
  blok.hidden = !lijst.length;
  const n = $('#fa-lt-beoor-n'); n.textContent = lijst.length ? String(lijst.length) : '';
  $('#fa-lt-beoor').setAttribute('aria-label', lijst.length ? tn(lijst.length, 'Te beoordelen, 1', 'Te beoordelen, {n}') : t('Te beoordelen'));
  $('#fa-beoor-leeg').innerHTML = lijst.length ? '' : uiEmpty('check', t('Niets te beoordelen. Nieuwe leveranciers uit je mail komen hier eerst.'));
  const meer = $('#fa-beoor-meer');
  if (!lijst.length) { $('#fa-beoor').innerHTML = ''; if (meer) meer.hidden = true; return; }
  lijst = lijst.slice().sort((a, b) => (b.laatste || 0) - (a.laatste || 0) || faNaam(a).localeCompare(faNaam(b)));
  const toon = lijst.slice(0, faBeoorMax);
  if (meer) { meer.hidden = toon.length >= lijst.length; meer.textContent = t('Meer tonen ({n} nog)', { n: lijst.length - toon.length }); }
  $('#fa-beoor').innerHTML = toon.map(l => {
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
    t('Mail van {wat} slaat Tools voortaan over. Kopieën in je backup-map, op Drive en in je mail blijven staan. Terugzetten kan bij Leveranciers → Genegeerd.', { wat: w }),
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
function faNegRender(){ faNegLijst('#fa-neg', '#fa-neg-leeg'); faNegLijst('#fa-lneg', '#fa-lneg-leeg'); }
/** De genegeerde afzenders in een lijst: op het scherm Genegeerde afzenders en in de subtab Genegeerd. */
function faNegLijst(lijstSel, leegSel){
  const box = $(lijstSel); if (!box) return;
  const l = faSt.leveranciers.filter(x => faUit(x) && x.overslaan).sort((a, b) => faNaam(a).localeCompare(faNaam(b)));
  box.hidden = !l.length;
  box.innerHTML = l.map(x => '<div class="srow"><span class="stxt" style="flex:1;padding:12px 14px"><b translate="no">' + esc(faNaam(x)) + '</b><small translate="no">' + esc(faNegRegel(x)) + '</small></span>' +
    '<button class="mini" data-id="' + esc(x.id) + '" onclick="faTerugzetten(this.dataset.id)" aria-label="' + esc(t('{naam} terugzetten', { naam: faNaam(x) })) + '">' + esc(t('Terugzetten')) + '</button></div>').join('');
  $(leegSel).innerHTML = l.length ? '' : uiEmpty('mail', t('Je negeert nog geen afzenders.'));
}
function faNegNieuw(){
  askInput(t('Afzender negeren'), t('Een mailadres (alleen die afzender) of een domein (alles van dat bedrijf)'), '', t('Negeren'), v => {
    v = String(v || '').trim().toLowerCase().replace(/^@/, ''); if (!v) { toast(t('Vul een mailadres of domein in')); return; }
    const r = rdJson(Android.facturenNegeer(v.includes('@') ? 'adres' : 'domein', v, ''), { error: t('Negeren lukt niet') });
    if (r.error) { toast(r.error); return; }
    toast(t('✓ {wat} wordt voortaan genegeerd', { wat: v })); faLaad(); faNegRender(); faLevRender(); faTabsRender(); faSamenvatting();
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
