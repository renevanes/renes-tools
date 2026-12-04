/* ---------- Veilig openen: een link nakijken en afgeschermd bekijken ---------- */
// Java kijkt de links na op de telefoon (LinkControle), zoekt op verzoek de eindbestemming op (LinkVolgen) en opent het
// afgeschermde venster (VeiligOpenenActivity: een eigen proces zonder brug naar de app). Alles uit de link of van de
// website (adres, naam, titel) is gegevens: esc/textContent en translate="no". Er wordt niets bewaard: alles is weg zodra
// je het scherm verlaat (voWis); een late uitkomst van een vorige ronde telt niet (vo.nr).
let vo = { links: [], weg: {}, bezig: {}, nr: 0, kan: null };
function voOud(){ return typeof Android.veiligControleer !== 'function'; }
function voKan(){ if (!vo.kan) vo.kan = voOud() ? {} : (rdJson(Android.veiligKan(), {}) || {}); return vo.kan; }
function voEnter(name, prev){
  if (name === 'veiligopenen') { voRender(); voDeel(); }
  else if (prev === 'veiligopenen') voWis();
}
function voWis(){
  vo.links = []; vo.weg = {}; vo.bezig = {}; vo.nr++;
  const i = $('#vo-in'); if (i) i.value = '';
  const u = $('#vo-uit'); if (u) u.innerHTML = '';
  const s = $('#vo-stand'); if (s) s.textContent = '';
}
/* Gedeeld vanuit een andere app (Delen → Link nakijken): één keer, en meteen nakijken */
function voDeel(){
  if (voOud() || typeof Android.veiligDeelWacht !== 'function') return;
  const r = rdJson(Android.veiligDeelWacht() || '', null);
  if (!r || !r.tekst) return;
  voWis(); $('#vo-in').value = r.tekst; voControleer();
}
function voControleer(){
  if (voOud()) return;
  const tekst = $('#vo-in').value.trim();
  vo.nr++; vo.weg = {}; vo.bezig = {};
  if (!tekst) { vo.links = []; voRender(); $('#vo-stand').textContent = ''; toast(t('Plak eerst een link of tekst.')); $('#vo-in').focus(); return; }
  const r = rdJson(Android.veiligControleer(tekst), {}) || {};
  vo.links = Array.isArray(r.links) ? r.links : [];
  voRender();
  $('#vo-stand').textContent = !vo.links.length ? t('Geen link gevonden in deze tekst.') : tn(vo.links.length, 'Eén link nagekeken.', '{n} links nagekeken.');
}
function voRender(){
  const oud = voOud();
  $('#vo-oud').hidden = !oud; $('#vo-invoer').hidden = oud;
  const box = $('#vo-uit');
  if (oud) { box.innerHTML = ''; $('#vo-net').hidden = true; $('#vo-geen-venster').hidden = true; return; }
  const web = vo.links.some(l => l.ok);
  $('#vo-net').hidden = !web;
  $('#vo-geen-venster').hidden = !web || voKan().venster !== false;
  box.innerHTML = vo.links.map((l, i) => voKaart(l, i)).join('');
}
function voKort(s, n){ s = String(s || ''); return s.length > n ? s.slice(0, n) + '…' : s; }
function voErnst(e){ return e === 'hoog' ? t('Ernstig') : e === 'midden' ? t('Let op') : t('Ter info'); }
function voOordeel(o){
  return o === 'hoog' ? t('Ernstig: open deze link liever niet')
    : o === 'midden' ? t('Let op: kijk goed waar deze link heen gaat')
    : o === 'laag' ? t('Ter info: niets ernstigs gevonden') : t('Geen aanwijzingen gevonden');
}
/* Wat een bevinding is: [titel, uitleg]. b komt van LinkControle (soort, ernst en wat erbij hoort). */
const VO_SOORT = {
  onzichtbaar: () => [t('Onzichtbare tekens'), t('In de link staan tekens die je niet ziet of die de leesrichting omdraaien. Zo lijkt een link op een andere.')],
  apenstaart: b => [t('Er staat een @ in het adres'), t('Alles vóór de @ ({voor}) doet niet mee: de link gaat naar {host}. Zo lijkt een link op die van een bekende site.', { voor: b.voor || '', host: b.host || '' })],
  procent: () => [t('Gecodeerde tekens in de naam'), t('De naam van de site is met %-codes geschreven. Een gewone site doet dat niet.')],
  ipverstopt: b => [t('Verstopt IP-adres'), t('Het adres is een getal dat de browser leest als IP-adres {ip}. Zo verstopt iemand waar de link heen gaat.', { ip: b.ip || '' })],
  ipintern: b => [t('Adres op je eigen netwerk'), t('De link gaat naar {ip}: je eigen telefoon of thuisnetwerk (zoals een router). Een link uit een bericht hoort daar niet heen te gaan.', { ip: b.ip || '' })],
  ip: b => [t('Een IP-adres in plaats van een naam'), t('De link gaat naar {ip} in plaats van naar een naam. Bekende organisaties gebruiken een naam.', { ip: b.ip || '' })],
  lokaal: () => [t('Naam op een eigen netwerk'), t('Deze naam bestaat alleen op een eigen netwerk, niet op internet.')],
  http: () => [t('Niet versleuteld (http)'), t('Wat je op deze site invult, gaat onversleuteld over het netwerk. Een bank of webwinkel gebruikt altijd https.')],
  poort: b => [t('Ongebruikelijke poort ({poort})', { poort: b.poort || '' }), t('Websites gebruiken bijna altijd de standaardpoort. Een andere poort zie je vooral bij eigen of tijdelijke servers.')],
  schuin: () => [t('Schuine strepen andersom'), t('In het adres staan schuine strepen de verkeerde kant op. Een browser leest ze als gewone strepen, maar zo is de link moeilijker te lezen.')],
  vreemdeteken: () => [t('Vreemde tekens in de naam'), t('In de naam van de site staan tekens die daar normaal niet staan.')],
  alfabet: b => [t('Letters uit een ander alfabet'), t('De naam {weergave} mengt gewone letters met letters uit bijvoorbeeld het Cyrillisch die er hetzelfde uitzien. Eigenlijk heet de site {host}.', { weergave: b.weergave || '', host: b.host || '' })],
  internationaal: b => [t('Naam met bijzondere letters'), t('De naam bevat letters als é of ü ({weergave}); eigenlijk heet de site {host}. Dat kan gewoon kloppen.', { weergave: b.weergave || '', host: b.host || '' })],
  merkvoor: b => [t('Lijkt van {merk}, maar is het niet', { merk: b.merk || '' }), t('Het adres begint met {echt}, maar de site is {domein}. Het echte adres van {merk} is {echt}.', { echt: b.echt || '', domein: b.domein || '', merk: b.merk || '' })],
  lijkt: b => [t('Lijkt op de naam van {merk}', { merk: b.merk || '' }), t('{domein} lijkt op {echt}, het echte adres van {merk}, maar is het niet.', { echt: b.echt || '', domein: b.domein || '', merk: b.merk || '' })],
  merknaam: b => [t('Noemt {merk}, maar is niet van {merk}', { merk: b.merk || '' }), t('De naam {domein} bevat {merk}, maar is geen adres van {merk}. Het echte adres is {echt}.', { echt: b.echt || '', domein: b.domein || '', merk: b.merk || '' })],
  merklijkt: b => [t('Lijkt {merk} te noemen', { merk: b.merk || '' }), t('In {domein} staat iets wat lijkt op {merk} (met cijfers of andere letters). Het echte adres is {echt}.', { echt: b.echt || '', domein: b.domein || '', merk: b.merk || '' })],
  verkorter: b => [t('Verkorte link ({dienst})', { dienst: b.dienst || '' }), t('Je ziet niet waar deze link heen gaat. Met Eindbestemming opzoeken zie je dat wel.')],
  platform: b => [t('Pagina op {platform}', { platform: b.platform || '' }), t('Op {platform} kan iedereen een eigen pagina maken. Dat zegt niets over wie hem maakte.', { platform: b.platform || '' })],
  lang: b => [t('Heel lange naam'), t('De naam heeft veel delen. Zo staat de echte naam ({domein}) ver naar achteren.', { domein: b.domein || '' })],
  bestandsnaam: b => [t('Naam die op een bestand lijkt (.{tld})', { tld: b.tld || '' }), t('De extensie .{tld} lijkt op een bestandsnaam, maar dit is een website.', { tld: b.tld || '' })],
  extensie: b => [t('Extensie die vaak misbruikt wordt (.{tld})', { tld: b.tld || '' }), t('Veel misleidende sites gebruiken .{tld}, omdat die goedkoop is. Er staan ook gewone sites op.', { tld: b.tld || '' })],
  lokwoord: b => [t('Woord dat vaak in misleidende links staat ({woord})', { woord: b.woord || '' }), t('Woorden als inloggen, veilig of betaling staan vaak in links die je tot iets willen aanzetten. Een echte organisatie gebruikt haar eigen naam.')],
  app: b => [t('Downloadt een app (.{ext})', { ext: b.ext || '' }), t('Deze link downloadt een app om te installeren. Installeer apps alleen uit een app-winkel.')],
  programma: b => [t('Downloadt een programma (.{ext})', { ext: b.ext || '' }), t('Deze link downloadt een programma voor een computer.')],
  archief: b => [t('Downloadt een archief (.{ext})', { ext: b.ext || '' }), t('Deze link downloadt een bestand met andere bestanden erin.')],
  doorsturen: b => [t('Stuurt door naar {host}', { host: b.host || '' }), t('In de link staat een ander adres ({host}). Zo kan de link je naar een andere site sturen.', { host: b.host || '' })]
};
const VO_ORDE = { hoog: 0, midden: 1, laag: 2 };
const VO_KLAS = { hoog: 'vo-hoog', midden: 'vo-midden', laag: 'vo-laag', geen: 'vo-geen' };
function voBevindingen(lijst){
  const b = (Array.isArray(lijst) ? lijst : []).filter(x => VO_SOORT[x.soort]).sort((x, y) => (VO_ORDE[x.ernst] ?? 3) - (VO_ORDE[y.ernst] ?? 3));
  if (!b.length) return '';
  return '<ul class="vo-bev">' + b.map(x => {
    const [kop, uitleg] = VO_SOORT[x.soort](x), e = VO_ORDE[x.ernst] == null ? 'laag' : x.ernst;
    return '<li class="' + e + '"><small>' + esc(voErnst(e)) + '</small><b translate="no">' + esc(kop) + '</b><span translate="no">' + esc(uitleg) + '</span></li>';
  }).join('') + '</ul>';
}
/* De naam van de site: wat ervoor staat grijs, de echte naam (het domein) vet */
function voHost(l){
  const w = String(l.weergave || l.host || ''), d = String(l.domein || '');
  if (d && w.length > d.length && w.endsWith('.' + d)) return '<span class="vo-voor">' + esc(w.slice(0, w.length - d.length)) + '</span>' + esc(d);
  return esc(w);
}
function voKaart(l, i){
  if (!l || !l.ok) {
    const uitleg = l && l.reden === 'geen-web' ? t('Dit is geen website maar een opdracht voor een andere app ({schema}:). Tools opent dit niet.', { schema: voKort(l.schema, 30) })
      : t('Tools kan dit adres niet lezen.');
    return '<div class="card vo-link vo-midden"><p class="vo-oordeel">' + esc(t('Geen gewone weblink')) + '</p>'
      + '<b class="vo-host" translate="no">' + esc(voKort(l && l.invoer, 160)) + '</b><p class="vo-eigen" translate="no">' + esc(uitleg) + '</p></div>';
  }
  const off = l.officieel && (l.oordeel === 'geen' || l.oordeel === 'laag');
  const klas = off ? 'vo-officieel' : (VO_KLAS[l.oordeel] || 'vo-geen');
  let h = '<div class="card vo-link ' + klas + '" id="vo-l' + i + '">';
  h += '<p class="vo-oordeel">' + esc(voOordeel(l.oordeel)) + '</p>';
  h += '<b class="vo-host" translate="no">' + voHost(l) + '</b>';
  h += '<small class="vo-url" translate="no">' + esc(voKort(l.url, 300)) + '</small>';
  if (l.officieel) h += '<p class="vo-eigen" translate="no">' + esc(t('Dit adres is van {merk}.', { merk: l.officieel })) + '</p>';
  if (l.zonderSchema && l.schema === 'https') h += '<p class="vo-garantie">' + esc(t('Zonder http of https ervoor; Tools leest hem als https.')) + '</p>';
  h += voBevindingen(l.bevindingen);
  if (l.oordeel === 'geen' || l.oordeel === 'laag') h += '<p class="vo-garantie">' + esc(t('Dat is geen garantie. Twijfel je, ga dan zelf naar de site of app van de organisatie.')) + '</p>';
  h += '<div class="vo-knoppen">';
  if (voKan().venster !== false) h += '<button class="big tonal" type="button" onclick="voOpen(' + i + ')">' + esc(t('Veilig openen')) + '</button>';
  h += '<button class="big ghost" type="button" onclick="voVolg(' + i + ')">' + esc(t('Eindbestemming opzoeken')) + '</button>';
  h += '<button class="big ghost" type="button" onclick="voMeer(' + i + ')">' + esc(t('Meer')) + '</button>';
  h += '</div><div class="vo-weg" id="vo-weg' + i + '"' + (vo.weg[i] || vo.bezig[i] ? '' : ' hidden') + '>' + voWeg(i) + '</div></div>';
  return h;
}
function voStapSoort(s){
  return s === 'server' ? t('Doorgestuurd door de server') : s === 'pagina' ? t('Doorgestuurd door de pagina')
    : s === 'script' ? t('Doorgestuurd door een script') : t('De link zelf');
}
function voReden(r, n){
  switch (r) {
    case 'geen-web': return t('De link stuurt door naar iets wat geen website is (zoals een app). Tools gaat daar niet heen.');
    case 'intern': return t('De link stuurt door naar je eigen telefoon of thuisnetwerk. Tools gaat daar niet heen.');
    case 'onbekend': return t('Deze naam bestaat niet (meer) op internet.');
    case 'tijd': return t('De site antwoordde niet op tijd.');
    case 'certificaat': return t('Het certificaat van de site klopt niet. Tools ging niet verder.');
    case 'verbinding': return t('Er kwam geen verbinding.');
    case 'rondje': return t('De link stuurt in een rondje door.');
    case 'teveel': return t('Te veel doorverwijzingen; Tools stopte na {n}.', { n });
    default: return t('Tools kan het volgende adres niet lezen.');
  }
}
/* De weg van een link (Eindbestemming opzoeken): elke stap, de eindbestemming nagekeken, of waarom het stopte */
function voWeg(i){
  if (vo.bezig[i]) return '<p class="note wacht">' + esc(t('Bezig met opzoeken…')) + '</p>';
  const r = vo.weg[i]; if (!r) return '';
  const st = Array.isArray(r.stappen) ? r.stappen : [];
  let h = '<h3>' + esc(t('Waar de link heen gaat')) + '</h3><ol class="vo-stappen" translate="no">';
  st.forEach((s, k) => {
    const eind = k === st.length - 1 && r.eind;
    const code = s.code ? ' · ' + s.code : '';
    h += '<li' + (eind ? ' class="vo-eind"' : '') + '><small>' + esc(voStapSoort(s.soort) + code) + '</small><span>' + esc(voKort(s.url, 300)) + '</span></li>';
  });
  h += '</ol>';
  if (r.reden) h += '<p class="vo-reden">' + esc(voReden(r.reden, Math.max(0, st.length - 1))) + '</p>';
  if (r.eind) {
    const c = r.controle || {};
    if (r.code >= 400) h += '<p class="vo-reden">' + esc(t('De site antwoordt met foutcode {code}.', { code: r.code })) + '</p>';
    if (r.titel) h += '<p class="vo-eigen" translate="no">' + esc(t('Titel van de pagina: {titel}', { titel: voKort(r.titel, 200) })) + '</p>';
    if (r.type && !/html/.test(r.type)) h += '<p class="vo-eigen" translate="no">' + esc(t('Dit is geen webpagina maar een bestand ({type}).', { type: voKort(r.type, 60) })) + '</p>';
    if (c.ok) {
      h += '<p class="vo-oordeel">' + esc(t('Eindbestemming: {oordeel}', { oordeel: voOordeel(c.oordeel) })) + '</p>';
      if (c.officieel) h += '<p class="vo-eigen" translate="no">' + esc(t('Dit adres is van {merk}.', { merk: c.officieel })) + '</p>';
      h += voBevindingen(c.bevindingen);
    }
  }
  return h;
}
function voWegToon(i){
  const el = $('#vo-weg' + i); if (!el) return;
  el.hidden = !(vo.weg[i] || vo.bezig[i]);
  el.innerHTML = voWeg(i);
}
function voVolg(i){
  const l = vo.links[i]; if (!l || !l.ok || vo.bezig[i]) return;
  vo.bezig[i] = true; delete vo.weg[i];
  voWegToon(i);
  Android.veiligVolg(l.url, vo.nr + ':' + i);
}
window.onVeiligVolg = function(r){
  const m = /^(\d+):(\d+)$/.exec(String((r && r.id) || ''));
  if (!m || +m[1] !== vo.nr || !vo.links[+m[2]]) return;
  const i = +m[2];
  delete vo.bezig[i]; vo.weg[i] = r;
  voWegToon(i);
};
function voOpen(i){
  const l = vo.links[i]; if (!l || !l.ok) return;
  const gaan = () => {
    const r = rdJson(Android.veiligOpen(l.url, false), {}) || {};
    if (!r.ok) toast(r.reden === 'kan-niet' ? t('Het afgeschermde venster kan vanaf Android 9.') : t('Tools kan dit adres niet openen.'));
  };
  if (l.oordeel === 'hoog') askConfirm(t('Toch openen?'), t('Tools vond aanwijzingen dat deze link je wil misleiden. In het afgeschermde venster kan de website niet bij Tools of je gegevens, maar vul er niets in.'), t('Afgeschermd openen'), gaan);
  else gaan();
}
function voMeer(i){
  const l = vo.links[i]; if (!l || !l.ok) return;
  const acts = [[t('Openen in je browser'), () => voBrowser(i), 'external']];
  if (typeof Android.veiligKopieer === 'function') acts.push([t('Link kopiëren'), () => { Android.veiligKopieer(l.url); toast(t('Gekopieerd')); }, 'copy']);
  openSheet(t('Link'), voKort(l.weergave || l.host, 80), acts);
  $('#sheet-sub').setAttribute('translate', 'no');
}
function voBrowser(i){
  const l = vo.links[i]; if (!l || !l.ok) return;
  const adres = voKort(l.weergave || l.host, 120);
  const tekst = l.oordeel === 'hoog'
    ? t('Tools vond aanwijzingen dat deze link je wil misleiden. Je browser opent {adres} gewoon, met je cookies en ingelogde accounts.', { adres })
    : t('Je browser opent {adres} gewoon, met je cookies en ingelogde accounts. Doe dit alleen als je de link vertrouwt.', { adres });
  askConfirm(t('Openen in je browser?'), tekst, t('Openen'), () => Android.openUrl(l.url));
}
