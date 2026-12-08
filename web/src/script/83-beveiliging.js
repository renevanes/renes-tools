/* ---------- Beveiligingscheck: apps en instellingen nalopen op meekijken, stalkerware en zwakke plekken ---------- */
// Scannen gebeurt alleen in Java en alleen op de telefoon. Namen van apps, certificaten en adressen zijn gegevens van
// buiten: altijd esc() of textContent, nooit als HTML. De brug verandert niets aan de telefoon: weghalen of uitzetten doet
// Rene zelf in de instellingen van Android, die de app alleen opent.
const BV_SCHERMEN = ['veilig', 'veiligitem', 'veiligapps', 'veilignet', 'veiligzelf', 'veiligset', 'veiligdns', 'veiligdnsapp', 'veiliggebruik'];
const BV_TOON = 100;
let bv = { staat: null, item: '', filter: 'toegang', toon: BV_TOON, net: null, eerste: false };
function bvOud(){ return typeof Android.bvStaat !== 'function'; }
function bvLaad(){ bv.staat = bvOud() ? {} : (rdJson(Android.bvStaat(), {}) || {}); return bv.staat; }
function bvUitkomst(){ return (bv.staat && bv.staat.scan) || {}; }
function bvBevindingen(){ return bvUitkomst().bevindingen || []; }
function bvApps(){ return bvUitkomst().apps || []; }
function bvVind(id){ return bvBevindingen().find(b => b.id === id); }
function bvApp(pkg){ return bvApps().find(a => a.pkg === pkg); }
function bvEnter(name, prev){
  if (name === 'veilig' || !bv.staat) bvLaad();
  if (name === 'veilig') {
    bvRender();
    // de eerste keer scant Tools meteen: het kost een paar tellen, gebruikt geen internet en verandert niets
    if (!bvOud() && !bv.eerste && !bvUitkomst().t && !bv.staat.bezig && !bv.staat.onleesbaar) { bv.eerste = true; bvScan(); }
  }
  else if (name === 'veiligitem') bviRender();
  else if (name === 'veiligapps') { if (prev !== 'veiligapps') bv.toon = BV_TOON; bvaRender(); }
  else if (name === 'veilignet') bvnLaad();
  else if (name === 'veiligzelf') bvZelfRender();
  else if (name === 'veiligset') { bvLaad(); bvsRender(); }
  else if (name === 'veiligdns') { if (prev !== 'veiligdnsapp') bvd.toon = BVD_TOON; bvdRender(); }
  else if (name === 'veiligdnsapp') bvdaRender();
  else if (name === 'veiliggebruik') bvgRender();
}
function bvOpen(wat, pkg){ if (!bvOud()) Android.bvOpen(wat, pkg || ''); }
function bvErnstNaam(e){ return e === 'hoog' ? t('Ernstig') : e === 'midden' ? t('Let op') : t('Ter info'); }

const BV_CONTROLES = {
  apps: 'Apps', lijst: 'Lijst met bekende stalkerware', slot: 'Schermvergrendeling', root: 'Sporen van root',
  ca: 'Eigen certificaten', proxy: 'Proxy', vpn: 'VPN', dns: 'Privé-DNS', adb: 'USB-foutopsporing',
  adbwifi: 'Draadloze foutopsporing', versleuteld: 'Opslagversleuteling', bootloader: 'Bootloader',
  playprotect: 'Play Protect', onbekend: 'Installatie uit onbekende bronnen', patch: 'Beveiligingsupdate',
  wifi: 'Beveiliging van wifi', ontwikkelaar: 'Opties voor ontwikkelaars', automatischeTijd: 'Automatische datum en tijd',
  schermtijd: 'Schermtime-out', scanMeldingen: 'Bewakingsmeldingen', achtergrondscan: 'Bewaking op de achtergrond',
  doorschakel: 'Doorschakelen van oproepen', sim: 'SIM en provider', server: 'Servers van apps (Servercontrole)'
};
const BV_CONTROLE_STATUS = { gecontroleerd: 'Gecontroleerd', bevinding: 'Bevinding', onbekend: 'Niet uitleesbaar', zelf: 'Zelf nakijken', nvt: 'Niet van toepassing' };
const BV_WIJZIGING = { installatie: 'opnieuw geïnstalleerd', update: 'bijgewerkt', certificaat: 'ondertekening gewijzigd', toegang: 'toegang gewijzigd', herkomst: 'herkomst gewijzigd' };

function bvControles(u){
  const velden = Object.entries(BV_CONTROLES);
  const c = u.controles || {};
  $('#bv-controles').hidden = !u.t;
  $('#bv-controlelijst').innerHTML = velden.map(([id, naam]) =>
    '<dt>' + esc(t(naam)) + '</dt><dd>' + esc(t(BV_CONTROLE_STATUS[c[id]] || 'Niet uitleesbaar')) + '</dd>').join('');
  return velden.filter(([id]) => !c[id] || c[id] === 'onbekend' || c[id] === 'zelf').length;
}

/* ---- het overzicht ---- */
function bvRender(){
  const st = bv.staat || {}, u = bvUitkomst(), oud = bvOud(), tel = u.telling || {}, stand = $('#bv-stand'), kaart = $('#bv-kaart');
  $('#bv-oud').hidden = !oud;
  $('#bv-scan').hidden = oud; kaart.hidden = oud;
  const bezig = $('#bv-bezig');
  if (st.bezig) { bezig.hidden = false; uiWachtTekst(bezig, t('Bezig met scannen…')); } else { bezig.hidden = true; uiWachtTekst(bezig, ''); }
  $('#bv-scan').disabled = !!st.bezig;
  // loopt er een scan die niet hier gestart is (de bewaking), dan komt er geen antwoord: zelf even opnieuw kijken
  clearTimeout(bv.kijk);
  if (st.bezig) bv.kijk = setTimeout(() => { if (current === 'veilig') { bvLaad(); bvRender(); } }, 2500);
  const beperkt = bvControles(u);
  kaart.classList.remove('hoog', 'midden', 'goed');
  if (st.onleesbaar) { stand.textContent = t('De uitkomst van de vorige scan is niet leesbaar. Scan opnieuw.'); $('#bv-wanneer').textContent = ''; }
  else if (!u.t) { stand.textContent = t('Je hebt nog niet gescand.'); $('#bv-wanneer').textContent = t('Een scan duurt een paar tellen en gebruikt geen internet.'); }
  else {
    const h = tel.hoog || 0, m = tel.midden || 0, l = tel.laag || 0;
    kaart.classList.add(h ? 'hoog' : (m || beperkt) ? 'midden' : 'goed');
    stand.textContent = h ? tn(h, 'Eén ernstige bevinding', '{n} ernstige bevindingen') : m ? tn(m, 'Eén punt om naar te kijken', '{n} punten om naar te kijken') : beperkt ? t('Geen verdachte bevindingen in de uitgevoerde controles') : t('Niets verdachts gevonden');
    const delen = [t('Gescand {wanneer}', { wanneer: fmtDT(u.t, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) }), tn(u.aantalApps || 0, 'één app', '{n} apps')];
    if (h && m) delen.push(tn(m, 'één punt om naar te kijken', '{n} punten om naar te kijken'));
    if (l) delen.push(t('{n} ter info', { n: l }));
    if (beperkt) delen.push(tn(beperkt, 'één controle beperkt', '{n} controles beperkt'));
    $('#bv-wanneer').textContent = delen.join(' · ');
  }
  // sinds de vorige scan
  const v = u.veranderd || {}, erbij = v.erbij || [], weg = v.weg || [], namen = a => a.slice(0, 12).map(x => x.naam || x.pkg).join(', ') + (a.length > 12 ? ' …' : '');
  const gewijzigd = v.gewijzigd || [];
  $('#bv-veranderd').hidden = !(erbij.length || weg.length || gewijzigd.length);
  $('#bv-gewijzigd').hidden = !gewijzigd.length;
  $('#bv-gewijzigd').innerHTML = gewijzigd.slice(0, 30).map(a => '<li><b translate="no">' + esc(a.naam || a.pkg) + '</b> · ' +
    esc((a.reden || []).filter(r => Object.prototype.hasOwnProperty.call(BV_WIJZIGING, r)).map(r => t(BV_WIJZIGING[r])).join(', ')) + '</li>').join('')
    + (gewijzigd.length > 30 ? '<li>' + esc(t('Nog {n} gewijzigde apps', { n: gewijzigd.length - 30 })) + '</li>' : '');
  $('#bv-erbij').hidden = !erbij.length; $('#bv-erbij').textContent = erbij.length ? t('Erbij: {apps}', { apps: namen(erbij) }) : '';
  const historie = u.historie || [];
  $('#bv-historie').hidden = !historie.length;
  $('#bv-historielijst').innerHTML = historie.map(r => '<li>' + esc(t('{wanneer}: {erbij} erbij, {weg} weg, {gewijzigd} gewijzigd', {
    wanneer: fmtDT(r.t), erbij: r.erbij || 0, weg: r.weg || 0, gewijzigd: r.gewijzigd || 0
  })) + '</li>').join('');
  $('#bv-weg').hidden = !weg.length; $('#bv-weg').textContent = weg.length ? t('Weg: {apps}', { apps: namen(weg) }) : '';
  // bevindingen
  const alle = bvBevindingen(), open = alle.filter(b => !b.vertrouwd), inorde = alle.filter(b => b.vertrouwd);
  $('#bv-bevindingen').hidden = !u.t || (!open.length && !inorde.length);
  const rij = b => '<button type="button" class="bv-item ' + esc(b.ernst) + '" data-id="' + esc(b.id) + '"><span class="bv-label">' + esc(bvErnstNaam(b.ernst)) + '</span><b translate="no">' + esc(b.titel || b.id) + '</b></button>';
  $('#bv-lijst').innerHTML = open.length ? open.map(rij).join('') : '<p class="note">' + esc(t('Niets open.')) + '</p>';
  $('#bv-inorde').hidden = !inorde.length;
  $('#bv-inorde-kop').textContent = tn(inorde.length, 'Eén bevinding in orde gemarkeerd', '{n} bevindingen in orde gemarkeerd');
  $('#bv-inorde-lijst').innerHTML = inorde.map(rij).join('');
  document.querySelectorAll('#s-veilig .bv-item').forEach(b => b.addEventListener('click', () => bvItemOpen(b.dataset.id)));
  const apps = bvApps();
  $('#bv-r-apps-s').textContent = !u.t ? t('Nog niet gescand') : t('{n} apps, waarvan {m} niet uit een winkel', { n: apps.length, m: apps.filter(a => a.buiten).length });
  bvdRijen();
}
function bvScan(){
  if (bvOud()) return;
  if (!Android.bvScan()) { toast(t('De scan loopt al.')); return; }
  bv.staat = bv.staat || {}; bv.staat.bezig = true;
  if (current === 'veiligitem') $('#bvi-scan').disabled = true; else bvRender();
}
function onBvScan(r){
  clearTimeout(bv.kijk);
  bvLaad();
  if (current === 'veilig') bvRender(); else if (current === 'veiligapps') bvaRender();
  if (current === 'veiligitem') {
    $('#bvi-scan').disabled = !!bv.staat.bezig;
    if (r && r.ok && !bvVind(bv.item)) {
      goBack();
      toast(t('Deze bevinding is bij de nieuwe scan niet teruggekomen.'));
    } else bviRender();
  }
  if (!r || !r.ok) toast(t('De scan is mislukt. Probeer het opnieuw.'));
}
function bvItemOpen(id){ if (!bvVind(id)) return; bv.item = id; show('veiligitem'); }

/* ---- een bevinding ---- */
// Per soort: uitleg, wat je kunt doen, en welk scherm van Android erbij hoort ('' = geen).
const BV_SOORT = {
  stalkerware: [b => (b.zeker ? t('De ondertekening van deze app komt overeen met een app op de openbare lijst van bekende stalkerware ({bekend}). Dat is een sterke aanwijzing. Een ondertekeningscertificaat kan bij meer dan één app horen.', { bekend: b.bekend })
      : t('De technische naam van deze app komt overeen met een app op de openbare lijst van bekende stalkerware ({bekend}). Alleen die naam komt overeen; dat kan toeval zijn.', { bekend: b.bekend }))
      + (b.zeker && b.pakketMatch ? ' ' + t('Ook de technische naam komt overeen.') : '') + ' ' + t('Zulke apps sturen berichten, locatie of gesprekken door naar iemand anders.'),
    () => t('Voel je je onveilig, haal hem dan niet meteen weg: degene die hem plaatste kan dat merken. Bel Veilig Thuis (0800-2000) of bij direct gevaar 112, liefst vanaf een andere telefoon. Wil je hem weg, open de app dan in de instellingen en kies Verwijderen. Verander daarna je wachtwoorden vanaf een ander apparaat.'), 'app'],
  verborgen: [() => t('Deze app heeft geen pictogram tussen je apps, maar wel toegang waarmee hij kan meekijken. Zo verstopt stalkerware zich. Het kan ook een onderdeel van een andere app zijn, bijvoorbeeld van je horloge of auto.'),
    () => t('Herken je de naam niet, open de app dan in de instellingen, kijk wat hij mag en haal hem weg. Voel je je onveilig, lees dan eerst Zelf nakijken.'), 'app'],
  eigenaar: [() => t('Deze app beheert de hele telefoon of een werkprofiel. De beheerder kan apps installeren, instellingen afdwingen en de telefoon wissen. Dat hoort bij een telefoon van je werk; op een privételefoon is het ongewoon.'),
    () => t('Is dit geen telefoon van je werk en heb je dit niet zelf ingesteld, vraag dan hulp: zo\'n beheerder haal je meestal alleen weg met een fabrieksreset.'), 'app'],
  admin: [() => t('Een apparaatbeheerder kan de telefoon vergrendelen of wissen en is lastiger te verwijderen. Bekende voorbeelden zijn Vind mijn apparaat en apps van je werk.'),
    () => t('Herken je de app niet, zet het beheer dan uit bij Apparaatbeheer-apps en haal de app daarna weg.'), 'admin'],
  a11y: [() => t('Een app met toegankelijkheid kan alles lezen wat op je scherm staat, ook berichten en wachtwoorden, en zelf tikken. Wachtwoordmanagers en hulpmiddelen gebruiken dit terecht; stalkerware ook.'),
    () => t('Gebruik je de app niet of herken je hem niet, zet de toegang dan uit bij Toegankelijkheid.'), 'a11y'],
  meldingen: [() => t('Deze app krijgt elke melding te zien, dus ook berichten en inlogcodes. Horloges, auto\'s en een meldingsgeschiedenis gebruiken dit terecht.'),
    () => t('Herken je de app niet, zet de toegang dan uit bij Meldingen lezen.'), 'meldingen'],
  toetsenbord: [() => t('Een toetsenbord ziet alles wat je typt, ook wachtwoorden.'),
    () => t('Gebruik je dit toetsenbord niet, zet het dan uit bij de toetsenborden van je telefoon.'), 'toetsenbord'],
  buiten: [b => t('Deze app is niet via een app-winkel geïnstalleerd maar los, bijvoorbeeld uit een bestand of door een andere app. Dat is niet per se verkeerd (je eigen apps komen ook zo), maar zulke apps zijn niet vooraf gecontroleerd.')
      + (b.gevoelig >= 2 ? ' ' + t('Deze app heeft bovendien toegang tot meerdere gevoelige dingen, zoals je microfoon, locatie of berichten.') : ''),
    () => t('Heb je hem zelf geïnstalleerd en vertrouw je hem, markeer hem dan als in orde. Anders: bekijk wat hij mag en haal hem weg.'), 'app'],
  slot: [() => t('Zonder pincode, patroon of vingerafdruk kan iedereen die je telefoon in handen heeft erin, en er in een paar minuten iets op zetten.'),
    () => t('Stel een schermvergrendeling in bij de beveiligingsinstellingen.'), 'beveiliging'],
  root: [() => t('Met root-toegang kan een app alles op de telefoon lezen en zich verstoppen voor een scan als deze.'),
    () => t('Heb je je telefoon niet zelf geroot, dan is dit ernstig: maak een backup van wat je nodig hebt en zet de telefoon terug naar de fabrieksinstellingen, of laat hem onderzoeken.'), ''],
  ca: [() => t('Met een eigen certificaat kan degene die het installeerde je versleutelde internetverkeer meelezen als dat via zijn netwerk of VPN loopt. Werk- en schoolnetwerken gebruiken dit soms.'),
    () => t('Herken je het certificaat niet, haal het dan weg bij Vertrouwde certificaten, tabblad Gebruiker.'), 'ca'],
  proxy: [b => t('Al je internetverkeer loopt via een tussenstation ({adres}). Wie dat beheert, ziet welke sites je bezoekt.', { adres: b.adres }),
    () => t('Heb je dit niet zelf ingesteld, haal de proxy dan weg bij de instellingen van je wifi-netwerk.'), 'netwerk'],
  adbwifi: [() => t('Met draadloze foutopsporing kan een computer in hetzelfde netwerk apps installeren en gegevens lezen. Dat is alleen nodig bij het ontwikkelen van apps.'),
    () => t('Zet het uit bij de opties voor ontwikkelaars.'), 'ontwikkelaar'],
  adb: [() => t('Met USB-foutopsporing kan een computer via de kabel apps installeren en gegevens lezen. Dat is alleen nodig bij het ontwikkelen van apps.'),
    () => t('Gebruik je het niet, zet het dan uit bij de opties voor ontwikkelaars en trek daar ook de toestemmingen voor computers in.'), 'ontwikkelaar'],
  vpn: [() => t('Een andere app dan Tools heeft nu een VPN aan. Al je internetverkeer loopt via die app, en wie hem beheert kan zien welke sites je bezoekt.'),
    () => t('Kijk bij VPN welke app het is. Herken je hem niet, zet hem dan uit en haal hem weg.'), 'vpn'],
  dns: [b => t('Je telefoon vraagt adressen van websites op bij {adres}. Dat is prima als je dat zelf instelde, bijvoorbeeld om reclame te blokkeren; wie die server beheert, ziet welke sites je bezoekt.', { adres: b.adres }),
    () => t('Heb je dit niet zelf ingesteld, zet Privé-DNS dan op Automatisch.'), 'netwerk'],
  versleuteld: [() => t('Zonder versleuteling kan iemand met je telefoon in handen de opslag uitlezen, ook zonder je pincode.'),
    () => t('Zet versleuteling aan bij de beveiligingsinstellingen.'), 'beveiliging'],
  bootloader: [() => t('Met een ontgrendelde bootloader kan iemand met de telefoon in handen andere software installeren.'),
    () => t('Heb je dat niet zelf gedaan, laat de telefoon dan nakijken of zet hem terug naar de fabrieksinstellingen.'), ''],
  playprotect: [() => t('Play Protect controleert apps op schadelijk gedrag, ook apps van buiten de Play Store.'),
    () => t('Zet het weer aan in de Play Store, bij Play Protect.'), 'playprotect'],
  onbekend: [() => t('Elke app mag nu andere apps installeren. Zo kan er ongemerkt iets bij komen.'),
    () => t('Zet Onbekende bronnen uit bij de beveiligingsinstellingen.'), 'beveiliging'],
  wifi: [b => b.wifi === 'wep' ? t('Deze wifi-verbinding gebruikt WEP. Die verouderde beveiliging is zwak.')
      : t('Deze wifi-verbinding heeft geen wifi-versleuteling. HTTPS blijft je verbinding met websites beschermen.'),
    () => t('Kies voor gevoelige taken een vertrouwd beveiligd wifinetwerk of mobiele data.'), 'wifi'],
  ontwikkelaar: [() => t('De ontwikkelaarsopties geven toegang tot instellingen voor het testen van apps. Dit betekent op zichzelf niet dat foutopsporing aan staat.'),
    () => t('Zet de opties voor ontwikkelaars uit als je ze niet gebruikt.'), 'ontwikkelaar'],
  automatischeTijd: [() => t('Een verkeerde klok kan controles van certificaten, updates en het vergelijken van scanmomenten verstoren.'),
    () => t('Zet automatische datum en tijd aan als je de klok niet bewust zelf wilt instellen.'), 'tijd'],
  schermtijd: [() => t('Een scherm dat lang aan blijft, kan langer toegankelijk blijven als je je telefoon neerlegt. Wanneer vergrendelen volgt hangt af van je aparte slotinstellingen.'),
    () => t('Kies eventueel een kortere schermtime-out en controleer wanneer je telefoon vergrendelt.'), 'scherm'],
  scanMeldingen: [b => b.reden === 'stil' ? t('Alle meldingen staan uit in Tools. Bevindingen kunnen wel in Signalen staan.')
      : b.reden === 'kanaal' ? t('Het meldingskanaal van Signalen staat uit in Android. Bevindingen kunnen wel in Signalen staan.')
      : t('Android laat Tools geen meldingen tonen. Bevindingen kunnen wel in Signalen staan.'),
    b => b.reden === 'stil' ? t('Zet meldingen weer aan bij Tools → Instellingen → Meldingen.')
      : t('Sta meldingen voor Signalen toe in Android als je bij nieuwe bevindingen een melding wilt ontvangen.'), 'scanmeldingen'],
  achtergrondscan: [() => t('Android heeft het achtergrondgebruik van Tools beperkt. Geplande scans kunnen daardoor worden uitgesteld.'),
    () => t('Controleer bij Batterij in de app-instellingen welke achtergrondtoegang Tools heeft.'), 'achtergrond'],
  spyware: [b => t('De technische naam van deze app komt overeen met een app op een lijst met bekende spyware ({bekend}) van onderzoekers zoals Amnesty International. Alleen die naam komt overeen; dat kan toeval zijn, maar het is een sterke aanwijzing.', { bekend: b.bekend }),
    () => t('Voel je je onveilig, haal hem dan niet meteen weg: degene die hem plaatste kan dat merken. Vraag hulp via een ander apparaat. Wil je hem weg, open de app dan in de instellingen en kies Verwijderen. Verander daarna je wachtwoorden vanaf een ander apparaat.'), 'app'],
  server: [b => (b.website ? t('Deze app zocht de website op van een maker van stalkerware ({bekend}). Dat gebeurt ook als je zelf zo\'n site bezoekt.', { bekend: b.bekend })
      : t('Deze app zocht een server op die op een lijst met servers van bekende spyware of stalkerware staat ({bekend}). Zulke servers ontvangen wat spyware van een telefoon doorstuurt.', { bekend: b.bekend }))
      + ' ' + t('De Servercontrole zag dit op {wanneer}.', { wanneer: b.laatst ? fmtDT(b.laatst) : t('onbekend') }),
    b => b.website ? t('Bezocht je die site zelf in je browser, markeer het dan als in orde.')
      : t('Kijk welke app het is en of je hem herkent. Voel je je onveilig, haal hem dan niet meteen weg: degene die hem plaatste kan dat merken. Vraag hulp via een ander apparaat.'), 'app'],
  doorschakel: [() => t('Je provider meldt dat al je oproepen naar een ander nummer gaan. Dan gaan gesprekken (en soms inlogcodes via een gesprek) naar dat nummer in plaats van naar jou. Niet elke provider geeft dit door.'),
    () => t('Heb je dit niet zelf ingesteld, kijk het dan na met de code *#21# en zet alle doorschakelingen uit met ##002#. Neem bij twijfel contact op met je provider.'), 'bel21'],
  sim: [b => (b.wat === 'esim' ? t('Er is een eSIM bijgekomen sinds je vorige eigen scan.') : b.wat === 'provider' ? t('Er zit een SIM van een andere provider in dan bij je vorige eigen scan.') : t('Er zit een andere SIM of een ander abonnement in dan bij je vorige eigen scan.'))
      + ' ' + t('Heb je dat zelf gedaan, dan is dit in orde. Zo niet, dan kan iemand je nummer hebben overgenomen (SIM-swap): dan krijgt die persoon je sms\'jes en inlogcodes.'),
    () => t('Herken je dit niet, bel dan meteen je provider vanaf een andere telefoon en verander de wachtwoorden van je belangrijke accounts.'), ''],
  achtergrondlocatie: [() => t('Deze app is buiten een bekende winkel geïnstalleerd en mag je locatie ook opvragen als je de app niet open hebt. Dit zegt niets over wanneer de app die toegang heeft gebruikt.'),
    () => t('Controleer bij de toestemmingen van de app of toegang tot je locatie op de achtergrond nodig is.'), 'app'],
  patch: [b => t('De laatste beveiligingsupdate is van {datum}. Lekken die daarna bekend werden, zijn op deze telefoon niet gedicht.', { datum: fmtDate(b.datum, 'lang') }),
    () => t('Kijk of er een systeemupdate klaarstaat. Krijgt de telefoon geen updates meer, wees dan extra voorzichtig met wat je installeert.'), 'update'] };
const BV_RECHT = { mic: () => t('Microfoon'), camera: () => t('Camera'), locatie: () => t('Locatie'), locatieAltijd: () => t('Locatie op de achtergrond'), sms: () => t('Sms'), oproepen: () => t('Belgeschiedenis'), contacten: () => t('Contacten'),
  agenda: () => t('Agenda'), foto: () => t("Foto's"), video: () => t("Video's"), gekozenMedia: () => t("Geselecteerde foto's en video's"),
  audioBestanden: () => t('Audiobestanden'), gedeeldeBestanden: () => t('Gedeelde bestanden') };
const BV_VRAAGT = { overlay: () => t('boven andere apps tonen'), installeren: () => t('apps installeren'), gebruik: () => t('gebruikstoegang'), bestanden: () => t('alle bestanden') };
function bvToegang(a){
  const uit = [];
  if (a.eigenaar) uit.push(t('Beheert de telefoon'));
  if (a.admin) uit.push(t('Apparaatbeheer'));
  if (a.a11y) uit.push(t('Toegankelijkheid'));
  if (a.meldingen) uit.push(t('Meldingen lezen'));
  if (a.toets) uit.push(t('Toetsenbord'));
  (a.rechten || []).concat(a.extraRechten || []).forEach(r => { if (BV_RECHT[r]) uit.push(BV_RECHT[r]()); });
  return uit;
}
function bvWinkel(a){
  const i = a.installer || '';
  return i === 'com.android.vending' ? t('Google Play') : !i ? t('Herkomst onbekend') : /packageinstaller/.test(i) ? t('los geïnstalleerd uit een bestand') : i;
}
// alleen de soorten hierboven (de uitkomst kan uit een oudere of nieuwere app komen)
function bvSoort(b){ return b && Object.prototype.hasOwnProperty.call(BV_SOORT, b.soort) ? BV_SOORT[b.soort] : [() => '', () => t('Scan opnieuw; lees daarna de uitleg bij deze bevinding.'), '']; }
function bviRender(){
  const b = bvVind(bv.item);
  bv.getoond = b ? { id: b.id, versie: b.versie || '', vertrouwd: !!b.vertrouwd } : null;
  if (!b) { goBack(); return; }
  const s = bvSoort(b), a = b.pkg ? bvApp(b.pkg) : null;
  const ernst = $('#bvi-ernst'); ernst.textContent = b.vertrouwd ? t('In orde gemarkeerd') : bvErnstNaam(b.ernst); ernst.className = b.vertrouwd ? 'bv-ernst goed' : b.ernst === 'hoog' ? 'bv-ernst hoog' : 'bv-ernst';
  $('#bvi-titel').textContent = b.titel || '';
  $('#bvi-uitleg').textContent = s[0](b);
  $('#bvi-advies').textContent = s[1](b);
  const extra = $('#bvi-extra'), cert = b.soort === 'ca' ? b.certnaam || '' : b.soort === 'server' ? t('Servers: {namen}', { namen: (b.namen || []).join(', ') }) : '';
  extra.hidden = !cert; extra.textContent = cert;
  $('#bvi-app').hidden = !a;
  if (a) {
    const rij = (k, v) => '<dt>' + esc(k) + '</dt><dd translate="no">' + esc(v) + '</dd>', toeg = bvToegang(a), vraagt = (a.vraagt || []).filter(x => BV_VRAAGT[x]).map(x => BV_VRAAGT[x]());
    $('#bvi-dl').innerHTML = rij(t('Naam'), a.naam || a.pkg) + rij(t('Technische naam'), a.pkg) + rij(t('Geïnstalleerd via'), bvWinkel(a))
      + (a.eerst ? rij(t('Op je telefoon sinds'), fmtDate(a.eerst, 'lang')) : '') + (a.bij && a.bij !== a.eerst ? rij(t('Laatst bijgewerkt'), fmtDate(a.bij, 'lang')) : '')
      + rij(t('Pictogram tussen je apps'), a.icoon === false ? t('nee') : t('ja')) + rij(t('Heeft toegang tot'), toeg.length ? toeg.join(', ') : t('niets gevoeligs'))
      + (vraagt.length ? rij(t('Kan ook vragen om'), vraagt.join(', ')) : '');
  }
  const actie = $('#bvi-actie'); actie.hidden = !s[2] || (b.soort === 'scanMeldingen' && b.reden === 'stil') || (b.soort === 'server' && !a);
  actie.textContent = s[2] === 'app' ? t('App bekijken in de instellingen') : s[2] === 'bel21' ? t('Code *#21# klaarzetten') : t('Open in de instellingen');
  $('#bvi-appknop').hidden = !a || s[2] === 'app';
  const alleenTijdelijk = b.soort === 'wifi' && !b.vertrouwd;
  const ok = $('#bvi-ok'); ok.hidden = alleenTijdelijk; ok.textContent = b.vertrouwd ? t('Toch weer meetellen') : t('Dit is in orde');
  $('#bvi-ok-hint').hidden = !!b.vertrouwd || alleenTijdelijk;
  $('#bvi-dag').hidden = !!b.vertrouwd || typeof Android.bvHerstelKeuzes !== 'function';
  $('#bvi-scan').disabled = !!bv.staat.bezig;
}
function bviActie(){
  const b = bvVind(bv.item), s = b && bvSoort(b);
  if (!s || !s[2]) return;
  if (b.soort !== 'scanMeldingen') bvOpen(s[2], b.pkg);
  else if (b.reden !== 'stil') bvOpen(b.reden === 'kanaal' ? 'scankanaal' : s[2]);
}
function bviApp(){ const b = bvVind(bv.item); if (b && b.pkg) bvOpen('app', b.pkg); }
function bviVertrouw(keuze){
  const b = bv.getoond;
  if (!b) return;
  const aan = !b.vertrouwd;
  const actie = aan ? keuze || '1' : '0';
  const ok = typeof Android.bvVertrouwVersie === 'function' ? Android.bvVertrouwVersie(b.id, actie, b.versie || '') : Android.bvVertrouw(b.id, actie);
  if (!ok) {
    bvLaad();
    if (bvVind(b.id)) bviRender(); else goBack();
    toast(t('Opslaan lukte niet. Controleer de huidige bevinding.'));
    return;
  }
  bvLaad();
  toast(!aan ? t('Telt weer mee') : keuze === 'dag' ? t('Wordt 24 uur genegeerd') : t('Gemarkeerd als in orde'));
  if (aan) goBack(); else bviRender();
}

/* ---- apps en wat ze mogen ---- */
function bvaFilter(f){ bv.filter = f; bv.toon = BV_TOON; bvaRender(); }
function bvaZoek(){ bv.toon = BV_TOON; bvaRender(); }
function bvaMeer(){ bv.toon += BV_TOON; bvaRender(); }
function bvaRender(){
  document.querySelectorAll('#bva-filter button').forEach(b => { const on = b.dataset.f === bv.filter; b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false'); });
  const u = bvUitkomst(), f = bv.filter;
  const zoek = $('#bva-zoek').value.trim().toLocaleLowerCase();
  const apps = bvApps().filter(a => {
    if (zoek && !String(a.naam || '').toLocaleLowerCase().includes(zoek) && !String(a.pkg || '').toLocaleLowerCase().includes(zoek)) return false;
    switch (f) {
      case 'alle': return true;
      case 'buiten': return a.buiten;
      case 'onbekend': return !a.installer;
      case 'verborgen': return a.icoon === false;
      case 'locatie': return (a.rechten || []).includes('locatieAltijd');
      case 'bijzonder': return a.a11y || a.admin || a.eigenaar || a.meldingen || a.toets;
      default: return bvToegang(a).length > 0;
    }
  })
    .sort((x, y) => (bvToegang(y).length - bvToegang(x).length) || String(x.naam || '').localeCompare(String(y.naam || '')));
  $('#bva-stand').textContent = !u.t ? t('Scan eerst, dan staan je apps hier.') : tn(apps.length, 'Eén app', '{n} apps');
  $('#bva-lijst').innerHTML = !u.t ? '' : !apps.length ? uiEmpty('check', t('Geen apps in deze lijst.')) : apps.slice(0, bv.toon).map(a => {
    const toeg = bvToegang(a), bij = [];
    if (!a.installer) bij.push(t('Herkomst onbekend'));
    else if (a.buiten) bij.push(t('niet uit een winkel'));
    if (a.icoon === false) bij.push(t('zonder pictogram'));
    return '<button type="button" class="bv-app" data-pkg="' + esc(a.pkg) + '"><b translate="no">' + esc(a.naam || a.pkg) + '</b>'
      + '<small>' + esc(toeg.length ? toeg.join(', ') : t('Geen gevoelige toegang')) + '</small>' + (bij.length ? '<small class="bv-bij">' + esc(bij.join(' · ')) + '</small>' : '') + '</button>';
  }).join('');
  $('#bva-meer').hidden = !u.t || apps.length <= bv.toon;
  document.querySelectorAll('#bva-lijst .bv-app').forEach(b => b.addEventListener('click', () => bvOpen('app', b.dataset.pkg)));
}

/* ---- dataverbruik per app ---- */
function bvnToegang(){ bvOpen('gebruik'); }
function bvnLaad(){
  if (bvOud()) return;
  const stand = $('#bvn-stand');
  $('#bvn-lijst').innerHTML = '';
  uiWachtTekst(stand, t('Bezig met ophalen…'));
  Android.bvVerbruik(parseInt($('#bvn-dagen').value, 10) || 7);
}
function onBvVerbruik(r){
  if (current !== 'veilignet' || (r && r.dagen && r.dagen !== parseInt($('#bvn-dagen').value, 10))) return;
  bv.net = r || {};
  const stand = $('#bvn-stand'), apps = bv.net.apps || [];
  uiWachtTekst(stand, ''); // klaar met wachten
  $('#bvn-toegang').hidden = bv.net.toegang !== false;
  if (bv.net.fout) { stand.textContent = t('Het dataverbruik kon niet gelezen worden.'); return; }
  if (bv.net.toegang === false) { stand.textContent = ''; return; }
  const melding = bv.net.wifi === false ? t('Alleen mobiel: het verbruik via wifi kon niet gelezen worden.')
    : bv.net.mobiel === false ? t('Alleen wifi: het verbruik via mobiel kon niet gelezen worden.') : '';
  stand.textContent = [melding, !apps.length ? t('Geen verbruik in de beschikbare gegevens.') : t('Meeste verstuurd bovenaan.')].filter(Boolean).join(' ');
  const verdacht = new Set(bvBevindingen().filter(b => !b.vertrouwd && b.pkg && b.ernst !== 'laag').map(b => b.pkg));
  $('#bvn-lijst').innerHTML = apps.map(a => '<div class="' + (verdacht.has(a.pkg) ? 'bv-net op' : 'bv-net') + '"><b translate="no">' + esc(a.naam || a.pkg) + '</b>'
    + '<small>' + esc(t('Verstuurd {tx} · ontvangen {rx}', { tx: fmtSize(a.tx || 0), rx: fmtSize(a.rx || 0) })) + (verdacht.has(a.pkg) ? ' · ' + esc(t('staat bij de bevindingen')) : '') + '</small>'
      + ('wifiTx' in a || 'mobielTx' in a ? '<small>' + esc([
        bv.net.wifi !== false ? t('Wifi {tx} verstuurd · {rx} ontvangen', { tx: fmtSize(a.wifiTx || 0), rx: fmtSize(a.wifiRx || 0) }) : '',
        bv.net.mobiel !== false ? t('Mobiel {tx} verstuurd · {rx} ontvangen', { tx: fmtSize(a.mobielTx || 0), rx: fmtSize(a.mobielRx || 0) }) : ''
      ].filter(Boolean).join(' · ')) + '</small>' : '') + '</div>').join('');
}

/* ---- zelf nakijken ---- */
function bvGoogle(soort){
  if (typeof Android.openUrl !== 'function') return;
  if (soort === 'check') Android.openUrl('https://myaccount.google.com/security-checkup');
  else if (soort === 'koppelingen') Android.openUrl('https://myaccount.google.com/connections');
  else Android.openUrl('https://myaccount.google.com/device-activity');
}

function bvZelfVoortgang(){
  const lijst = [...document.querySelectorAll('#s-veiligzelf input[data-bvz]')];
  const n = lijst.filter(v => v.checked).length;
  $('#bvz-voortgang').textContent = t('{n} van {totaal} stappen nagekeken', { n, totaal: lijst.length });
  $('#bvz-opnieuw').hidden = n === 0;
  // elke stap is een kaart die inklapt: de kop zegt of hij al nagekeken is
  lijst.forEach(v => {
    const stap = v.closest('details.bvz-stap'); if (!stap) return;
    stap.classList.toggle('done', v.checked);
    const st = stap.querySelector('.bvz-stand'); if (st) st.textContent = v.checked ? t('Nagekeken') : t('Nog te doen');
  });
}
function bvZelfRender(){
  const bewaard = store.get('bvZelf', {}) || {};
  document.querySelectorAll('#s-veiligzelf input[data-bvz]').forEach(v => { v.checked = bewaard[v.dataset.bvz] === true; });
  $('#bvz-installeren').hidden = (bv.staat.sdk || 0) < 26 || typeof Android.bvRapport !== 'function';
  $('#bvz-trackers').hidden = typeof apTab !== 'function' || (typeof soloOk === 'function' && !soloOk('apparaten'));
  bvZelfVoortgang();
}
function bvZelfBewaar(v){
  // nagekeken = de stap klapt in, zodat de volgende in beeld komt
  if (v && v.checked) { const stap = v.closest('details.bvz-stap'); if (stap) { stap.open = false; stap.querySelector('summary').focus({ preventScroll: true }); } }
  const bewaard = {};
  document.querySelectorAll('#s-veiligzelf input[data-bvz]:checked').forEach(v => { bewaard[v.dataset.bvz] = true; });
  store.set('bvZelf', bewaard);
  bvZelfVoortgang();
}
function bvZelfOpnieuw(){
  store.set('bvZelf', {});
  bvZelfRender();
}
function bvZelfTrackers(){
  if (typeof apTab !== 'function' || (typeof soloOk === 'function' && !soloOk('apparaten'))) return;
  jumpTo('apparaten');
  tsDaarna('apparaten', () => { if (current === 'apparaten') apTab('tr'); });
}

/* ---- instellingen ---- */
function bvNaarSignalen(){ openTool('signalen'); } // eigen hulpfunctie: als losse app gaat dit niet naar een andere tool
function bvsRender(){
  const st = bv.staat || {}, bw = st.bewaking, l = st.lijst || {}, knop = $('#bvs-bewaking'), aan = !!(bw && bw.aan);
  knop.setAttribute('aria-checked', aan ? 'true' : 'false'); knop.classList.toggle('on', aan);
  $('#bvs-bewaking-s').textContent = aan ? tn(bw.elke || 6, 'Aan: Tools scant elk uur en meldt via Signalen wat er nieuw gevonden is.', 'Aan: Tools scant elke {n} uur en meldt via Signalen wat er nieuw gevonden is.')
    : t('Uit: je ziet nieuwe bevindingen pas als je zelf scant.');
  const laatst = bvUitkomst().bewakingT || 0;
  $('#bvs-laatste-bewaking').textContent = !aan ? '' : laatst ? t('Laatste achtergrondscan: {wanneer}', { wanneer: fmtDT(laatst) })
    + (Date.now() - laatst > (bw.elke || 6) * 3600000 * 2 ? ' ' + t('De achtergrondscan loopt achter. Android kan controles uitstellen.') : '')
    : t('Nog geen geslaagde achtergrondscan. Android kan controles uitstellen.');
  $('#bvs-signalen').hidden = !aan || (typeof soloOk === 'function' && !soloOk('signalen'));
  const lijst = $('#bvs-lijst');
  if (l.bezig) uiWachtTekst(lijst, t('Bezig met ophalen…'));
  else { uiWachtTekst(lijst, ''); lijst.textContent = t('{n} bekende apps op de lijst.', { n: l.aantal || 0 }) + ' ' + (l.van ? t('Opgehaald op {wanneer}.', { wanneer: fmtDate(l.van, 'lang') }) : t('Dit is de lijst die met de app meekwam.')) + (l.revisie ? ' ' + t('Revisie {code}', { code: l.revisie.slice(0, 12) }) : ''); }
  $('#bvs-spion').textContent = !l.spionVan ? t('De lijsten met spyware zijn nog niet opgehaald. Ze komen mee met Nu bijwerken of de wekelijkse update.')
    : t('{servers} servers en {apps} apps van bekende spyware uit {n} onderzoeken. Opgehaald op {wanneer}.', { servers: fmtNum(l.spionServers || 0), apps: fmtNum(l.spionApps || 0), n: l.spionBronnen || 0, wanneer: fmtDate(l.spionVan, 'lang') });
  const vz = $('#bvs-vanzelf'); vz.setAttribute('aria-checked', l.vanzelf === false ? 'false' : 'true'); vz.classList.toggle('on', l.vanzelf !== false);
  $('#bvs-bijwerken').disabled = !!l.bezig;
  $('#bvs-herstel').hidden = !st.keuzesOnleesbaar || typeof Android.bvHerstelKeuzes !== 'function';
  bvrRender();
  const inorde = bvBevindingen().filter(b => b.vertrouwd);
  $('#bvs-inorde').innerHTML = !inorde.length ? '<p class="note">' + esc(t('Je hebt nog niets als in orde gemarkeerd.')) + '</p>'
    : inorde.map(b => '<button type="button" class="bv-item goed" data-id="' + esc(b.id) + '"><b translate="no">' + esc(b.titel || b.id) + '</b><small>' + esc(t('Tik om te bekijken of weer mee te tellen.')) + '</small></button>').join('');
  document.querySelectorAll('#bvs-inorde .bv-item').forEach(b => b.addEventListener('click', () => bvItemOpen(b.dataset.id)));
}
function bvsBewaking(knop){
  const aan = knop.getAttribute('aria-checked') !== 'true', r = rdJson(Android.bvBewaking(aan), {});
  if (!r || !r.ok) { toast((r && r.fout) || t('Opslaan lukte niet.')); return; }
  bvLaad(); bvsRender();
  toast(aan ? t('Bewaking aan: nieuwe bevindingen komen in Signalen') : t('Bewaking uit'));
}
function bvsVanzelf(knop){
  const aan = knop.getAttribute('aria-checked') !== 'true';
  Android.bvLijstVanzelf(aan);
  bvLaad(); bvsRender();
}
function bvsBijwerken(){
  if (!Android.bvLijstBijwerken()) { toast(t('De lijst wordt al opgehaald.')); return; }
  bv.staat = bv.staat || {}; bv.staat.lijst = Object.assign({}, bv.staat.lijst, { bezig: true }); bvsRender();
}
function onBvLijst(r){
  bvLaad();
  if (current === 'veiligset') bvsRender();
  toast(r && r.ok ? t('De lijst is bijgewerkt. Scan opnieuw om hem te gebruiken.') : (r && r.fout) || t('De lijst ophalen lukte niet. Probeer het later opnieuw.'));
}


function bvsHerstel(){
  askConfirm(t('Keuzes herstellen?'), t('De beschadigde lijst met keuzes wordt leeggemaakt. Bevindingen tellen daarna weer mee.'), t('Herstellen'), () => {
    if (!Android.bvHerstelKeuzes()) { toast(t('Opslaan lukte niet.')); return; }
    bvLaad(); bvsRender();
  });
}

function bvrRender(){
  const kaart = $('#bvr-kaart');
  kaart.hidden = typeof Android.bvRapport !== 'function';
  if (kaart.hidden) return;
  const r = bv.staat.rapport || {};
  $('#bvr-bestemming').textContent = r.kan ? t('Bestemming: {repo}, map beveiligingscheck. Het rapport bevat aantallen en categorieën.', { repo: r.repo })
    : t('Stel eerst de privé-repository en sleutel in bij Foutrapport en statistieken.');
  const verzonden = !!bvUitkomst().t && r.laatsteScan === bvUitkomst().t;
  $('#bvr-stuur').disabled = !!bv.rapportBezig || !r.kan || !bvUitkomst().t || verzonden;
  const auto = $('#bvr-auto');
  auto.disabled = !r.kan;
  auto.classList.toggle('on', !!r.auto);
  auto.setAttribute('aria-checked', r.auto ? 'true' : 'false');
  $('#bvr-laatste').textContent = r.fout ? t('Laatste verzending mislukt: {reden}', { reden: r.fout })
    : r.laatste ? t('Laatste rapport verstuurd: {wanneer}', { wanneer: fmtDT(r.laatste) }) : '';
  bvrVoorbeeld();
}
function bvrVoorbeeld(){
  if (!$('#bvr-details').open || typeof Android.bvRapport !== 'function') return;
  const r = rdJson(Android.bvRapport(), {});
  $('#bvr-inhoud').textContent = r.t ? r.rapport : t('Scan eerst om een rapport te maken.');
}
function bvrStuur(){
  const doel = (bv.staat.rapport || {}).repo;
  const r = rdJson(Android.bvRapport(), {});
  if (!r.t || !doel) return;
  $('#bvr-inhoud').textContent = r.rapport;
  askConfirm(t('Scanrapport versturen?'), t('De aantallen en categorieën van de scan van {wanneer} gaan naar {repo}.', { wanneer: fmtDT(r.t), repo: doel }), t('Versturen'), () => {
    bv.rapportBezig = true;
    bvrRender();
    Android.bvRapportStuur(r.t, doel, r.bewijs || "");
  });
}
function onBvRapport(fout){
  bv.rapportBezig = false;
  bvLaad();
  if (current === 'veiligset') bvrRender();
  toast(fout || t('Scanrapport verstuurd'));
}
function bvrAuto(knop){
  const aan = knop.getAttribute('aria-checked') !== 'true', doel = (bv.staat.rapport || {}).repo || '';
  const bewaar = () => {
    if (!Android.bvRapportAuto(aan, doel)) { toast(t('Opslaan lukte niet.')); return; }
    bvLaad(); bvrRender();
  };
  if (!aan) bewaar();
  else askConfirm(t('Dagelijkse scanrapporten aanzetten?'), t('Tools stuurt de nieuwste scan hooguit dagelijks naar {repo}, met alleen aantallen en categorieën. Je kunt dit hier uitzetten.', { repo: doel }), t('Aanzetten'), bewaar);
}
