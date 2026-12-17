/* ---------- Melden of voorstellen (scherm s-melden, Melding.java) ----------
 * Wens van Rene (11-12-2026): vanaf elk scherm een probleem melden (dezelfde dag breder: ook een idee of suggestie, een
 * verbetering of een uitbreiding; de soort gaat mee, Melding.SOORTEN), zodat Claude het kan nazoeken, zonder schermafdrukken
 * of persoonlijke gegevens. Lang drukken op de titel van een scherm opent dit scherm, met dat scherm (en wat er open is,
 * zoals een factuur) al ingevuld. Java maakt de tekst (alleen kenmerken: geen namen, nummers of inhoud); Rene ziet eerst
 * precies wat er weggaat, en Versturen stuurt precies die tekst naar zijn eigen privé repository (map melding/).
 * Daarna toont het scherm een korte code (M-XXXXX) om in de chat met Claude te plakken. */
const pm = { stand: null, standRepo: '', standFout: '', standBezig: false, soort: 'probleem', spoor: [], scherm: '', item: null, klaar: null, bezig: false, eerst: '', wacht: 0, nr: 0 };
/* Per soort de vraag boven het tekstvak en een voorbeeld. Java: Melding.SOORTEN. */
const PM_SOORT = () => ({
  probleem: [t('Wat gaat er mis?'), t('Bijv. bij één leverancier staan ook facturen van een andere leverancier')],
  idee: [t('Wat is je idee?'), t('Bijv. een knop om een factuur meteen door te sturen')],
  verbetering: [t('Wat kan beter?'), t('Bijv. de lijst met leveranciers is lastig te doorzoeken')],
  uitbreiding: [t('Wat moet erbij?'), t('Bijv. ook facturen uit Outlook ophalen')]
});
/* Tools die gegevens (als kenmerken) meegeven; Java: Melding.tool. Nieuwe tool = ook daar. */
const PM_TOOLS = ['facturen'];
/* Waar het over gaat op een scherm: het item dat daar open is (alleen soort en id; Java maakt er een kenmerk van). */
const PM_ITEM = {
  facstuk: () => typeof fsSha !== 'undefined' && fsSha ? { soort: 'factuur', id: fsSha } : null,
  faclev: () => typeof faEdit !== 'undefined' && faEdit && !faEdit._nieuw && faEdit.id ? { soort: 'leverancier', id: faEdit.id } : null
};

/* Elk scherm dat opent, onthouden (alleen de naam), zodat de melding de weg ernaartoe kent. */
const _pmShow = show;
show = function(name){
  _pmShow(name);
  if (current && current !== 'melden' && pm.spoor[pm.spoor.length - 1] !== current) { pm.spoor.push(current); if (pm.spoor.length > 15) pm.spoor.shift(); }
  if (current === 'melden') { pmRender(); pmStandHaal(); }
};

function pmTitel(scherm){
  const h = document.querySelector('#s-' + scherm + ' .hdr h1');
  const tekst = h ? h.textContent.trim() : '';
  const tool = pmToolVan(scherm);
  const toolNaam = tool && TOOLS[tool] ? t(TOOLS[tool][0]) : '';
  return tekst && toolNaam && tekst !== toolNaam ? toolNaam + ': ' + tekst : tekst || toolNaam || scherm;
}
function pmKan(){ return typeof Android.meldingMaak === 'function'; }
function pmStaat(){ return stJson(typeof Android.meldingStaat === 'function' ? Android.meldingStaat() : '{}'); }

/** Opent Probleem melden. Zonder argument: over het scherm dat nu open is (met het item dat daar open is). */
function pmOpen(over){
  if (!pmKan()) { toast(t('Werk de app bij om iets te melden')); return; }
  pm.logZelf = false;
  pmSoortZet(over && over.soort || 'probleem');
  const scherm = over && over.scherm || (current !== 'melden' ? current : pm.scherm || 'home');
  pm.scherm = scherm;
  pm.item = over && over.item !== undefined ? over.item : (PM_ITEM[scherm] ? PM_ITEM[scherm]() : null);
  pm.eerst = scherm;
  const sg = pmSchermGeg(scherm);
  try { pm.schermGeg = sg ? sg.geef() : null; } catch (e) { pm.schermGeg = null; }
  pm.klaar = null; pm.wacht = 0; pm.bezig = false;
  if (current !== 'melden') jumpTo('melden'); else pmRender();
}

/* Recente schermen om uit te kiezen, nieuwste eerst, zonder dubbele */
function pmKeuzes(){
  const uit = [];
  for (const s of [pm.eerst, ...pm.spoor.slice().reverse()]) if (s && s !== 'melden' && document.getElementById('s-' + s) && !uit.includes(s)) uit.push(s);
  return uit.slice(0, 10);
}
/* De vaste terug-volgorde (faNaar en jumpTo passen BACK onderweg aan): daarmee hoort elk scherm bij zijn tool. */
const PM_BACK = Object.assign({}, BACK);
function pmToolVan(scherm){
  for (let n = scherm, i = 0; n && i < 12; n = PM_BACK[n], i++) if (Object.prototype.hasOwnProperty.call(TOOLS, n) && document.getElementById('s-' + n)) return n;
  return scherm === 'home' ? 'home' : '';
}
/* Schermen die zelf iets meegeven (los van hun tool), met de uitleg onder het vinkje; Java: Melding.maak (IdKopieMelding). */
const PM_SCHERM_GEG = {
  idcopy: { geef: () => typeof idCopyMeldGegevens === 'function' && idc.pages.length ? idCopyMeldGegevens() : null, uitleg: () => t('Waar de vlakken en velden liggen, als getallen: geen foto en geen tekst') }
};
function pmSchermGeg(scherm){ return Object.prototype.hasOwnProperty.call(PM_SCHERM_GEG, scherm) ? PM_SCHERM_GEG[scherm] : null; }
function pmGegevensKan(tool){ return PM_TOOLS.includes(tool) && !(typeof tsVerborgen === 'function' && tsVerborgen(tool)); }
/* Gegevens van het scherm zelf: vastgelegd bij het openen (dat scherm kan bij het verlaten alles vergeten, zoals ID-kopie). */
function pmSchermGegNu(){ return pm.scherm === pm.eerst && pmSchermGeg(pm.scherm) && pm.schermGeg ? pm.schermGeg : null; }
function pmGegKan(tool){ return pmSchermGegNu() ? !(typeof tsVerborgen === 'function' && tsVerborgen(tool)) : pmGegevensKan(tool); }

function pmRender(){
  if (!document.getElementById('s-melden')) return;
  const kies = $('#pm-over'), keuzes = pmKeuzes();
  if (!keuzes.includes(pm.scherm)) pm.scherm = keuzes[0] || 'home';
  kies.textContent = '';
  for (const s of keuzes) { const o = document.createElement('option'); o.value = s; o.textContent = pmTitel(s); o.setAttribute('translate', 'no'); kies.appendChild(o); }
  kies.value = pm.scherm;
  const tool = pmToolVan(pm.scherm), vraag = PM_SOORT()[pm.soort] || PM_SOORT().probleem;
  $('#pm-soort').value = pm.soort;
  // Een oudere app kent de soort nog niet (die maakt er altijd een probleem van): dan geen keuze tonen
  const soortKan = typeof Android.meldingStand === 'function';
  $('#pm-soort-rij').hidden = !soortKan;
  if (!soortKan && pm.soort !== 'probleem') pmSoortZet('probleem');
  $('#pm-tekst-kop').textContent = vraag[0];
  $('#pm-tekst').placeholder = vraag[1];
  $('#pm-item').hidden = !pm.item;
  if (pm.item) {
    const k = typeof Android.meldingKenmerk === 'function' ? Android.meldingKenmerk(pm.item.soort, pm.item.id) : '';
    $('#pm-item').textContent = (pm.item.soort === 'factuur' ? t('Over deze factuur') : t('Over deze leverancier')) + (k ? ' (' + t('kenmerk {k}', { k }) + ')' : '');
  }
  const kan = pmGegKan(tool), sgNu = pmSchermGegNu();
  $('#pm-geg-rij').hidden = !kan;
  $('#pm-geg-sub').textContent = !kan ? '' : sgNu ? pmSchermGeg(pm.scherm).uitleg() : t('Hoe de gegevens in elkaar zitten, als kenmerken: geen namen, adressen, nummers of bedragen');
  const s = pmStaat();
  $('#pm-invul').hidden = !!pm.klaar;
  $('#pm-voorbeeld').hidden = !pm.klaar || !!pm.klaar.verstuurd;
  $('#pm-klaar').hidden = !(pm.klaar && pm.klaar.verstuurd);
  if (pm.klaar) {
    $('#pm-uit').textContent = pm.klaar.tekst || '';
    $('#pm-waar').textContent = s.kan === false ? t('Deze versie verstuurt niets. Kopieer de melding en plak hem in de chat met Claude.')
      : s.klaar ? t('Versturen gaat naar je eigen privé repository {repo}, map melding.', { repo: s.repo })
      : t('Nog geen bestemming: stel bij Foutrapport en statistieken → Bestemming je repository en sleutel in. Kopiëren kan wel.');
    $('#pm-stuur').disabled = !s.klaar || s.kan === false || pm.bezig;
    $('#pm-stuur').textContent = pm.bezig ? t('Versturen…') : t('Versturen');
    if (pm.klaar.verstuurd) {
      $('#pm-code').textContent = pm.klaar.code;
      const iu = $('#pm-issue');
      iu.textContent = pm.klaar.issue ? t('Er staat een issue klaar (#{nr}). Vraag Claude in de chat om melding {code} op te pakken; de stand zie je hieronder bij Eerdere meldingen.', { nr: pm.klaar.issue, code: pm.klaar.code })
        : pm.klaar.issueFout ? t('De melding is verstuurd, maar een issue maken lukte niet: {fout}. Geef je sleutel ook het recht Issues: lezen en schrijven. Claude kan de melding wel lezen met de code.', { fout: t(pm.klaar.issueFout) })
        : t('Zet deze code in de chat met Claude; die leest de melding uit je privé repository.');
    }
  }
  $('#pm-maak').disabled = pm.bezig;
  const lijst = $('#pm-lijst'), l = s.lijst || [];
  lijst.textContent = '';
  $('#pm-eerder').hidden = !l.length || !!(typeof SOLO !== 'undefined' && SOLO);
  for (const x of l) {
    const p = document.createElement('p'); p.className = 'pm-rij';
    const b = document.createElement('b'); b.textContent = x.code; b.setAttribute('translate', 'no'); p.appendChild(b);
    const st = pmStandTekst(x);
    if (st) { const e = document.createElement('span'); e.className = 'pm-stand'; e.classList.add('pm-st-' + st[0]); e.textContent = st[1]; p.appendChild(e); }
    const sm = document.createElement('small');
    sm.textContent = fmtDT(x.t) + (x.soort && x.soort !== 'probleem' ? ' · ' + pmSoortNaam(x.soort) : '') + (x.tool && TOOLS[x.tool] ? ' · ' + t(TOOLS[x.tool][0]) : '') + (x.kort ? ' · ' : '');
    if (x.kort) { const k = document.createElement('span'); k.setAttribute('translate', 'no'); k.textContent = x.kort; sm.appendChild(k); }
    p.appendChild(sm);
    if (x.issue > 0 && pmRepoOk(pm.standRepo || s.repo)) {
      const a = document.createElement('button'); a.type = 'button'; a.className = 'mini'; a.textContent = t('Issue bekijken');
      const repo = pm.standRepo || s.repo, nr = +x.issue;
      a.addEventListener('click', () => Android.openUrl('https://github.com/' + repo + '/issues/' + nr));
      p.appendChild(a);
    }
    lijst.appendChild(p);
  }
  const sf = $('#pm-stand-fout');
  if (sf) { sf.hidden = !pm.standFout; sf.textContent = pm.standFout ? t('Stand ophalen lukte niet: {fout}', { fout: t(pm.standFout) }) : ''; }
}
/* Een andere soort: de vraag erbij, en het foutlogboek standaard alleen bij een probleem. */
function pmSoortZet(soort){
  pm.soort = PM_SOORT()[soort] ? soort : 'probleem';
  const k = $('#pm-soort'); if (k) k.value = pm.soort;
  const l = $('#pm-log'); if (l && !pm.logZelf) l.checked = pm.soort === 'probleem';
}
function pmSoort(){ pmSoortZet($('#pm-soort').value); pmRender(); }
function pmOver(){ pm.scherm = $('#pm-over').value; pm.item = pm.scherm === pm.eerst && PM_ITEM[pm.scherm] ? PM_ITEM[pm.scherm]() : null; pmRender(); }

/* De tabbladen die op dat scherm gekozen zijn (alleen namen) */
function pmTabs(scherm){
  const uit = [], sc = document.getElementById('s-' + scherm);
  if (!sc) return uit;
  sc.querySelectorAll('[role="tablist"]').forEach((l, i) => {
    const sel = l.querySelector('[role="tab"][aria-selected="true"]') || l.querySelector('[role="tab"].on');
    if (sel) uit.push((l.id || 'tabs' + (i + 1)) + '=' + (sel.dataset.tab || sel.id || ''));
  });
  return uit;
}

function pmMaak(){
  const tekst = $('#pm-tekst').value.trim();
  if (tekst.length < 3) { toast(t('Schrijf eerst op wat je wilt doorgeven')); $('#pm-tekst').focus(); return; }
  const tool = pmToolVan(pm.scherm), spoor = pm.spoor.slice(-8);
  const geg = pmGegKan(tool) && $('#pm-geg').checked, sgNu = geg ? pmSchermGegNu() : null;
  pm.bezig = true; pm.wacht = ++pm.nr; pmRender();
  uiBezig(t('Melding maken…'), 'onMeldingKlaar');
  Android.meldingMaak(JSON.stringify({ vraag: pm.wacht, soort: pm.soort, tekst, tool, scherm: pm.scherm, spoor, tabs: pmTabs(pm.scherm), item: geg ? pm.item : null, gegevens: geg, schermGegevens: sgNu, logboek: $('#pm-log').checked }));
}
window.onMeldingKlaar = function(r){
  r = typeof r === 'string' ? stJson(r) : r || {};
  if (!pm.wacht || (r.vraag != null && r.vraag !== pm.wacht)) { if (r.code && typeof Android.meldingVergeet === 'function') Android.meldingVergeet(r.code); return; } // intussen opnieuw begonnen
  pm.wacht = 0; pm.bezig = false;
  if (!r.code) { toast(t('Melding maken lukte niet')); pmRender(); return; }
  pm.klaar = { code: r.code, tekst: r.tekst, tool: pmToolVan(pm.scherm) };
  pmRender();
  const h = $('#pm-voorbeeld h2'); if (h && current === 'melden') h.focus && h.focus();
};
function pmStuur(){
  if (!pm.klaar || pm.bezig) return;
  pm.bezig = true; pmRender();
  Android.meldingStuur(pm.klaar.code, pm.klaar.tool || '', $('#pm-tekst').value.trim());
}
window.onMeldingVerstuurd = function(r){
  pm.bezig = false;
  r = typeof r === 'string' ? stJson(r) : r || {};
  if (r.fout) { toast(t(r.fout)); pmRender(); return; }
  if (pm.klaar && r.code === pm.klaar.code) { pm.klaar.verstuurd = true; pm.klaar.issue = r.issue || 0; pm.klaar.issueFout = r.issueFout || ''; pm.schermGeg = null; $('#pm-tekst').value = ''; }
  pmRender();
  toast(r.issueFout ? t('Verstuurd, maar geen issue gemaakt') : t('Verstuurd ✓'));
  pmStandHaal();
};
function pmKopieer(){ if (pm.klaar) Android.meldingKopieer(pm.klaar.code); }
function pmCodeKopieer(){ if (pm.klaar) { Android.aiCopy(pm.klaar.code); toast(t('Code gekopieerd')); } }
function pmAanpassen(){ pm.wacht = 0; pm.bezig = false; if (pm.klaar && typeof Android.meldingVergeet === 'function') Android.meldingVergeet(pm.klaar.code); pm.klaar = null; pmRender(); }
function pmNieuw(){ pm.wacht = 0; pm.bezig = false; pm.klaar = null; $('#pm-tekst').value = ''; pm.logZelf = false; pmSoortZet('probleem'); pmRender(); }
/* De stand van de issues (Claude zet labels: bezig, vraag, klaar, versie-X.Y). Alleen met een app die meldingStand kent. */
function pmRepoOk(r){ return /^[A-Za-z0-9][A-Za-z0-9-]{0,38}\/[A-Za-z0-9._-]{1,100}$/.test(r || ''); }
function pmStandHaal(){
  if (pm.standBezig || typeof Android.meldingStand !== 'function' || (typeof SOLO !== 'undefined' && SOLO)) return;
  const s = pmStaat();
  if (!s.klaar || !(s.lijst || []).some(x => x.issue > 0)) return;
  pm.standBezig = true; Android.meldingStand();
}
window.onMeldingStand = function(r){
  pm.standBezig = false;
  r = typeof r === 'string' ? stJson(r) : r || {};
  pm.standFout = r.fout || '';
  if (r.standen) { pm.stand = r.standen; pm.standRepo = r.repo || ''; }
  if (current === 'melden') pmRender();
};
function pmStandTekst(x){
  if (!(x.issue > 0)) return null;
  const st = pm.stand && pm.stand[String(x.issue)];
  if (!st) return ['wacht', t('Issue #{nr}', { nr: x.issue })];
  if (st.stand === 'klaar') return ['klaar', st.versie ? t('Klaar in versie {v}', { v: st.versie }) : t('Klaar')];
  if (st.stand === 'bezig') return ['bezig', t('Claude is ermee bezig')];
  if (st.stand === 'vraag') return ['vraag', t('Claude heeft een vraag in de chat')];
  if (st.stand === 'dicht') return ['dicht', t('Gesloten')];
  return ['wacht', t('Wacht op Claude')];
}
function pmSoortNaam(s){ return { idee: t('idee'), verbetering: t('verbetering'), uitbreiding: t('uitbreiding') }[s] || t('probleem'); }

/* Lang drukken op de titel van een scherm = Melden of voorstellen over dat scherm */
(function(){
  let tik = null, x0 = 0, y0 = 0;
  const weg = () => { if (tik) { clearTimeout(tik); tik = null; } };
  document.addEventListener('pointerdown', e => {
    const h = e.target && e.target.closest && e.target.closest('.screen.on .hdr h1');
    if (!h || h.closest('#s-melden')) return;
    x0 = e.clientX; y0 = e.clientY; weg();
    tik = setTimeout(() => { tik = null; if (navigator.vibrate) try { navigator.vibrate(20); } catch (er) { } pmOpen(); }, 600);
  }, true);
  document.addEventListener('pointermove', e => { if (tik && Math.hypot(e.clientX - x0, e.clientY - y0) > 10) weg(); }, true);
  for (const s of ['pointerup', 'pointercancel', 'scroll']) document.addEventListener(s, weg, true);
  document.addEventListener('contextmenu', e => {
    const h = e.target && e.target.closest && e.target.closest('.hdr h1'); if (!h) return;
    e.preventDefault(); // het lang-drukmenu van de WebView: meteen melden (de timer kan door pointercancel wegvallen)
    if (tik && h.closest('.screen.on') && !h.closest('#s-melden')) { weg(); pmOpen(); }
  }, true);
})();

/* Een vaste knop in de kop van elk scherm (wens van Rene, 11-12-2026), helemaal rechts. */
function pmKnoppen(){
  document.querySelectorAll('section.screen > .hdr').forEach(h => {
    const row = h.querySelector('.hrow') || h;
    if (row.querySelector('.nav-meld') || h.closest('#s-melden')) return;
    const b = document.createElement('button');
    b.type = 'button'; b.className = 'icon-btn nav-meld';
    b.setAttribute('aria-label', t('Melden of voorstellen'));
    b.innerHTML = uiIcon('message');
    b.addEventListener('click', () => pmOpen());
    b.hidden = !pmKan();
    row.appendChild(b);
  });
}
pmKnoppen();
