/* ============ BEVEILIGINGSCHECK: SERVERCONTROLE EN MICROFOON/CAMERA ============
 * Wens van Rene (07-12-2026): ook letten op spyware die gegevens wegstuurt en op meeluisteren. De Servercontrole is een
 * VPN op de telefoon zelf (Java: DnsWacht, DnsWachtTunnel) die per app bijhoudt welke servers hij opzoekt; zolang hij aan
 * staat houdt hij ook bij wanneer microfoon en camera in gebruik zijn (alleen een overzicht, geen melding).
 * Standaard uit; uitzetten kan altijd met één tik (schakelaar, melding, tegel, Android). Alles blijft op de telefoon.
 * Namen van apps en servers zijn tekst van buiten: altijd esc()/textContent en translate="no".
 */
const bvd = { app: '', stand: null };

function bvdKan(){ return typeof Android.bvDns === 'function'; }
function bvdStand(){ bvd.stand = bvdKan() ? (rdJson(Android.bvDns(), {}) || {}) : {}; return bvd.stand; }

/* Waarom hij uit staat, in vaste woorden (uitReden van Java) */
function bvdUitWaarom(r){
  return r === 'vangnet' ? t('Uitgezet door Tools: het opzoeken van servers lukte niet. Je internet werkt weer zoals eerst.')
    : r === 'android' ? t('Uitgezet door Android of een andere VPN-app.')
    : r === 'geweigerd' ? t('Niet aangezet: Android kreeg geen toestemming voor de VPN.')
    : r === 'melding' || r === 'tegel' ? t('Uitgezet met de melding of de tegel.')
    : r === 'toepassing' ? t('Uitgezet omdat de Beveiligingscheck uit staat bij Toepassingen.')
    : t('Uit.');
}

/* De rijen op het overzicht van de Beveiligingscheck */
function bvdRijen(){
  const r = $('#bv-r-dns'), g = $('#bv-r-gebruik');
  if (!r || !g) return;
  const st = bvdStand();
  r.hidden = g.hidden = !st.kan;
  if (!st.kan) return;
  $('#bv-r-dns-s').textContent = st.draait ? tn(st.apps || 0, 'Aan: bekeek de servers van één app', 'Aan: bekeek de servers van {n} apps')
    : st.aan && st.tunnel ? t('Wacht: er staat een tunnel van de VPN-tool aan') : st.aan ? t('Aan, maar draait nu niet') : t('Uit');
  const gb = st.gebruik || [0, 0];
  $('#bv-r-gebruik-s').textContent = !gb[1] ? (st.draait ? t('Nog niets bijgehouden') : t('Alleen met de Servercontrole aan'))
    : tn(gb[1], 'Eén keer in de laatste 7 dagen, {uit} met het scherm uit', '{n} keer in de laatste 7 dagen, {uit} met het scherm uit', { uit: gb[0] });
}

function bvdRender(){
  const st = bvdStand(), oud = !st.kan, knop = $('#bvd-aan');
  $('#bvd-oud').hidden = !oud;
  $('#bvd-kaart').hidden = oud;
  if (oud) { $('#bvd-apps').innerHTML = ''; $('#bvd-leeg').textContent = ''; $('#bvd-wis').hidden = true; uiPagZet('#bvd-meer', ''); return; }
  knop.setAttribute('aria-checked', st.aan ? 'true' : 'false'); knop.classList.toggle('on', !!st.aan);
  $('#bvd-stand').textContent = st.draait ? (st.status === 'connected' ? t('Aan. Je internet gaat er gewoon buitenom.') : t('Aanzetten…'))
    : st.aan && st.tunnel ? t('Wacht tot de tunnel van de VPN-tool uit gaat; daarna gaat hij vanzelf weer aan.')
    : st.aan ? t('Aan, maar hij draait nu niet. Zet hem uit en weer aan, of herstart de telefoon.')
    : bvdUitWaarom(st.uitReden);
  $('#bvd-cijfers').textContent = st.draait ? t('{vragen} vragen gezien sinds {wanneer}, {fouten} niet gelukt.', { vragen: fmtNum(st.vragen || 0), wanneer: fmtTime(st.sinds || Date.now()), fouten: fmtNum(st.fouten || 0) }) : '';
  const prive = $('#bvd-prive');
  prive.hidden = !st.draait || !st.privedns;
  if (st.privedns) $('#bvd-prive-s').textContent = t('Privé-DNS staat op {naam}. Dan ziet de Servercontrole niets. Zet Privé-DNS op Automatisch of Uit. Tik om de netwerkinstellingen te openen.', { naam: st.privedns });
  const apps = rdJson(Android.bvDnsApps(), []) || [];
  $('#bvd-leeg').textContent = apps.length ? '' : st.draait ? t('Nog niets gezien. Gebruik je telefoon even gewoon; daarna staan hier de apps.') : t('Zet de Servercontrole aan om te zien welke servers apps opzoeken.');
  const pag = uiPagDeel('bvd', apps, bvdRender), toon = pag.rijen;
  $('#bvd-apps').innerHTML = toon.map((a, i) => '<button type="button" class="' + (a.treffer ? 'bv-app bv-item hoog' : 'bv-app') + '" data-i="' + i + '">'
    + (a.treffer ? '<span class="bv-label">' + esc(t('Op een lijst')) + '</span>' : '')
    + '<b translate="no">' + esc(a.naam || a.pkg) + '</b><small>' + esc(tn(a.namen || 0, 'Eén server', '{n} servers') + ' · ' + t('laatst {wanneer}', { wanneer: fmtDT(a.laatst) })) + '</small></button>').join('');
  document.querySelectorAll('#bvd-apps .bv-app').forEach(b => b.addEventListener('click', () => { const a = toon[+b.dataset.i]; if (a) { bvd.app = a.pkg; show('veiligdnsapp'); } }));
  uiPagZet('#bvd-meer', pag.html);
  $('#bvd-wis').hidden = !apps.length;
}

function bvdZet(knop){
  const aan = knop.getAttribute('aria-checked') !== 'true';
  if (!aan) {
    Android.bvDnsZet(false);
    toast(t('Servercontrole uit'));
    bvdRender(); return;
  }
  askConfirm(t('Servercontrole aanzetten?'), t('Tools zet een VPN aan die alleen op je telefoon bestaat. Hij ziet welke servers apps opzoeken; je internetverkeer gaat er buitenom. Een andere VPN kan dan niet tegelijk aan. Uitzetten kan altijd met één tik in de melding.'), t('Aanzetten'), () => {
    const r = Android.bvDnsZet(true);
    if (r === 'consent') toast(t('Geef Android toestemming voor de VPN'));
    else if (r) toast(r);
    else toast(t('Servercontrole aan'));
    setTimeout(() => { if (current === 'veiligdns') bvdRender(); }, 800);
    bvdRender();
  });
}

function bvdWis(){
  askConfirm(t('Bijgehouden servers wissen?'), t('De lijst met servers per app gaat weg. De Servercontrole blijft zoals hij staat.'), t('Wissen'), () => { Android.bvDnsWis(); bvdRender(); toast(t('Gewist')); });
}

function bvdaRender(){
  const r = bvd.app ? (rdJson(Android.bvDnsApp(bvd.app), {}) || {}) : {};
  if (!r.pkg) { goBack(); return; }
  $('#bvda-titel').textContent = r.naam || r.pkg;
  const namen = r.namen || [];
  $('#bvda-stand').textContent = tn(namen.length, 'Eén server.', '{n} servers.');
  if (bvdaRender.app !== r.pkg) { bvdaRender.app = r.pkg; uiPagNul('bvda'); }
  const pag = uiPagDeel('bvda', namen.slice(0, 400), bvdaRender); // één pagina tegelijk (wens van Rene, 18-12-2026)
  uiPagZet(bvdaPag(), pag.html);
  $('#bvda-lijst').innerHTML = pag.rijen.map(n => '<li' + (n.bron ? ' class="hoog"' : '') + '><b>' + esc(n.n) + '</b><small>'
    + esc((n.bron ? (n.soort === 'website' ? t('Website van een maker van stalkerware: {bron}', { bron: n.bron }) : t('Server van bekende spyware: {bron}', { bron: n.bron })) + ' · ' : '')
      + tn(n.aantal || 0, 'Eén keer', '{n} keer') + ' · ' + t('laatst {wanneer}', { wanneer: fmtDT(n.laatst) })) + '</small></li>').join('');
}
function bvdaPag(){ let el = $('#bvda-pag'); if (!el) { el = document.createElement('div'); el.id = 'bvda-pag'; $('#bvda-lijst').after(el); } return el; }

/* ---- microfoon en camera ---- */
function bvgRender(){
  const r = typeof Android.bvGebruik === 'function' ? (rdJson(Android.bvGebruik(), {}) || {}) : {}, lijst = r.lijst || [], st = bvdStand();
  $('#bvg-stand').textContent = !st.kan ? t('Dit werkt vanaf Android 10, met de nieuwste versie van Tools.')
    : !r.loopt ? t('Tools houdt dit alleen bij zolang de Servercontrole aan staat.')
    : !r.toegang ? t('Geef Tools Toegang tot gebruik (bij Dataverbruik per app) om ook de app te zien die toen in beeld was.') : '';
  $('#bvg-dns').hidden = !st.kan || !!r.loopt;
  $('#bvg-wis').hidden = !lijst.length;
  let dag = '';
  $('#bvg-lijst').innerHTML = !lijst.length ? '<p class="note">' + esc(t('Nog niets bijgehouden.')) + '</p>' : lijst.map(g => {
    const d = rgDayKey(g.van), kop = d !== dag ? '<h2>' + esc(fmtDate(g.van, 'lang')) + '</h2>' : '';
    dag = d;
    const opvallend = !g.scherm && !g.gesprek && !g.tools;
    const wat = g.s === 'camera' ? t('Camera') : t('Microfoon');
    const tijd = g.tot ? t('{van}–{tot}', { van: fmtTime(g.van), tot: fmtTime(g.tot) }) : t('{van} – nu', { van: fmtTime(g.van) });
    const bij = [g.scherm ? t('scherm aan') : t('scherm uit')];
    if (g.gesprek) bij.push(t('tijdens een gesprek'));
    if (g.tools) bij.push(t('Tools nam zelf op'));
    if (g.onzeker) bij.push(t('einde onzeker'));
    // de naam van de app is gegevens: de hele regel is al vertaald met t() en blijft verder zoals hij is
    return kop + '<div class="bv-gebruik' + (opvallend ? ' opvallend' : '') + '"><b>' + esc(t('{wat} · {tijd}', { wat, tijd })) + '</b><small>' + esc(bij.join(' · ')) + '</small>'
      + (g.appNaam ? '<small translate="no">' + esc(t('In beeld: {app}', { app: g.appNaam })) + '</small>' : '') + '</div>';
  }).join('');
}
function bvgWis(){
  askConfirm(t('Overzicht wissen?'), t('Het overzicht van microfoon en camera gaat weg.'), t('Wissen'), () => { Android.bvGebruikWis(); bvgRender(); toast(t('Gewist')); });
}

/* De VPN ging aan of uit (ook na de toestemming van Android): het scherm bijwerken */
(function(){
  const vorige = window.onVpnChanged;
  window.onVpnChanged = function(msg){
    if (typeof vorige === 'function') vorige(msg);
    if (current === 'veiligdns') bvdRender();
    if (current === 'veilig') bvdRijen();
  };
})();
