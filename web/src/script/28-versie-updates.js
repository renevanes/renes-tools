/* ---------- Versie & updates ---------- */
function ver(){ try { return JSON.parse(Android.version()); } catch(e){ return {}; } }
function renderInfo(){
  const v = ver();
  $('#i-ver').textContent = v.webName + ' (' + v.webCode + ')';
  $('#i-app').textContent = v.appName + ' (' + v.appCode + ')';
  // Versie van de gedeelde kern (kern/VERSION): in de interface, en in de app als die anders is (oude APK)
  $('#i-kern').textContent = v.kern && v.kern !== KERN_VERSIE ? t('{web}, in de app {app}', { web: KERN_VERSIE, app: v.kern }) : KERN_VERSIE;
  $('#i-android').textContent = v.android;
  // Publiceren en tests: alleen met een app die het kan ophalen, en niet in de Play-versie
  const gk = $('#i-gh-kaart'); if (gk) gk.hidden = isPlay() || typeof Android.githubStatus !== 'function';
  updVzRender();
  let log = CHANGELOG;
  try { const m = JSON.parse(Android.lastManifest()); if (m && m.changelog && m.versionCode >= VERSION_CODE) log = infoLog(m.changelog, CHANGELOG); } catch(e){}
  // Alleen de laatste versies; de rest met "Alle versies" (anders is dit scherm tientallen schermen lang)
  const shown = infoAllOn ? log : log.slice(0, INFO_RECENT);
  $('#log').innerHTML = (TAAL.on ? '<p class="note">' + t('(in het Nederlands)') + '</p>' : '') + shown.map(e => '<h3>' + t('Versie {n}', { n: esc(e.version) }) + ' <small>' + esc(e.date||'') + '</small></h3><ul translate="no">' + e.changes.map(c=>'<li>'+esc(c)+'</li>').join('') + '</ul>').join('');
  const all = $('#log-all');
  all.hidden = log.length <= INFO_RECENT;
  all.textContent = infoAllOn ? t('Alleen de laatste versies') : t('Alle versies ({n})', { n: log.length });
  all.setAttribute('aria-expanded', infoAllOn ? 'true' : 'false');
}
/** De updatelijst bevat alleen de laatste versies: wat daar nieuwer is dan deze interface komt bovenaan, de rest uit de interface zelf. Zuiver. */
function infoLog(nieuw, eigen){
  nieuw = Array.isArray(nieuw) ? nieuw.filter(e => e && typeof e.version === 'string' && Array.isArray(e.changes)) : [];
  if (!nieuw.length) return eigen;
  if (!Array.isArray(eigen) || !eigen.length) return nieuw;
  const i = nieuw.findIndex(e => e && e.version === eigen[0].version);
  return i < 0 ? nieuw : nieuw.slice(0, i).concat(eigen);
}
const INFO_RECENT = 3;
let infoAllOn = false;
function infoAll(){ infoAllOn = !infoAllOn; renderInfo(); if (!infoAllOn) $('#log').closest('.card').scrollIntoView({ block: 'start' }); }
/* Nieuwe app vanzelf downloaden (Updater.vanzelf): standaard aan, alleen via wifi. Niet in de Play-versie (Google Play)
   en niet met een app die het nog niet kent. */
function updVzInfo(){ return typeof Android.updVanzelf === 'function' && !isPlay() ? rdJson(Android.updVanzelf(), null) : null; }
function updVzRender(){
  const k = $('#i-vz'); if (!k) return;
  const v = updVzInfo();
  k.hidden = !v;
  if (!v) return;
  const tg = (id, on) => { const b = $(id); b.classList.toggle('on', !!on); b.setAttribute('aria-checked', on ? 'true' : 'false'); };
  tg('#i-vz-aan', v.aan !== false); tg('#i-vz-wifi', v.wifi !== false);
  $('#i-vz-wifi-rij').style.display = v.aan === false ? 'none' : '';
}
function updVz(wat){
  const v = updVzInfo(); if (!v) return;
  let aan = v.aan !== false, wifi = v.wifi !== false;
  if (wat === 'aan') aan = !aan; else wifi = !wifi;
  Android.updVanzelfZet(aan, wifi);
  updVzRender();
}
/* Bij het starten: staat er al een gedownloade nieuwe app klaar, dan meteen de balk met Installeren */
function updKlaarStart(){ try { const k = ver().apkKlaar; if (k && !updKind) { updKlaar = k; updAvailShow(); } } catch(e){} }
setTimeout(updKlaarStart, 0);
function checkUpdates(){ $('#chk-btn').textContent = 'Bezig met controleren…'; Android.checkUpdates(); }

/* Voortgang van een update: in de balk op Home en bij Versie en updates (downloaden, controleren, installeren) */
let updAvail = '', updKind = '', updPhase = '', updDog = null, updDogMs = 90000;
let updReady = '', updReloadingVersion = '';
/** Versie van de nieuwe app die al gedownload is: Installeren hoeft dan alleen nog te installeren (Updater.klaar). */
let updKlaar = '';
const UPD_BUSY = ['start', 'download', 'check', 'install', 'committed']; // dan geen tweede keer starten
function updMB(b){ return fmtMB(b, 1); }
/** Tekst en percentage (-1 = onbekend) bij een stap. Zuiver. */
function updStep(r){
  const pct = r.total > 0 ? Math.min(100, Math.floor(r.done / r.total * 100)) : -1;
  const size = pct >= 0 ? ' ' + pct + '% (' + t('{a} van {b}', { a: updMB(r.done), b: updMB(r.total) }) + ')' : r.done > 0 ? ' ' + updMB(r.done) : '';
  switch (r.phase) {
    case 'start': return [updKlaar ? t('Installeren…') : t('Nieuwe versie ophalen…'), -1]; // al gedownload: niet opnieuw ophalen
    case 'download': return [t(r.kind === 'apk' ? 'Downloaden…' : 'Interface bijwerken…') + size, pct];
    case 'download2': return [t('Startscherm bijwerken…') + size, pct];
    case 'check': return ['Controleren of de download klopt…', -1];
    case 'install': return ['Klaarzetten voor installatie…', -1];
    case 'committed': return ['Installeren… de app start zo opnieuw', -1];
    case 'save': return ['Bijna klaar…', -1];
    default: return ['Bezig…', -1];
  }
}
/** Voor een schermlezer: alleen de fase (zonder procenten), ook als dezelfde tekst nog eens komt. */
function updSay(tt){ const l = $('#upd-live'); if (!l) return; l.textContent = ''; setTimeout(() => { l.textContent = tt; }, 60); }
/** Balken bijwerken: text, pct (-1 = bezig zonder percentage, null = geen balk), knop (null = verbergen). */
function updShow(text, pct, btn){
  ['', '2'].forEach(n => {
    const b = $('#upd-banner' + n); if (!b) return;
    b.classList.add('on');
    $('#upd-text' + n).textContent = text;
    const p = $('#upd-prog' + n), num = pct !== null && pct >= 0;
    p.hidden = pct === null;
    p.classList.toggle('busy', pct === -1);
    p.querySelector('i').style.width = num ? pct + '%' : '';
    if (num) { p.setAttribute('aria-valuenow', pct); p.setAttribute('aria-valuetext', text.replace(/^[^…]*…\s*/, '')); }
    else { p.removeAttribute('aria-valuenow'); p.setAttribute('aria-valuetext', 'Bezig'); }
    const k = $('#upd-btn' + n);
    k.style.display = btn === null ? 'none' : '';
    if (btn) { k.textContent = btn[0]; k.disabled = !!btn[1]; }
  });
}
function updAvailShow(){
  if (updKlaar && (!updAvail || updAvail === updKlaar)) { updAvail = updKlaar; updShow(t('Versie {n} is gedownload; tik op Installeren', { n: updKlaar }), null, ['Installeren', false]); }
  else if (updAvail) updShow(t('Nieuwe versie {n} is beschikbaar', { n: updAvail }), null, ['Installeren', false]);
  else if (updReady) updShow(t('Interface {n} staat klaar; bewaar eerst je werk', { n: updReady }), null, ['Toepassen', false]);
  else ['', '2'].forEach(n => { const b = $('#upd-banner' + n); if (b) b.classList.remove('on'); });
}
/** Klaar of mislukt: terug naar "beschikbaar" (of niets). */
function updReset(){ clearTimeout(updDog); updKind = ''; updPhase = ''; updAvailShow(); if ($('#chk-btn')) $('#chk-btn').textContent = 'Controleren op updates'; }
/** Komt er anderhalve minuut niets meer (bijv. geen antwoord van de installer), dan niet blijven hangen. */
function updWatch(){ clearTimeout(updDog); updDog = setTimeout(() => { if (updKind && updPhase !== 'confirm') updReset(); }, updDogMs); }
function installUpdate(){
  if (updReady && !updAvail && updKind !== 'apk') { updTryReload(true); return; }
  if (updKind === 'apk' && UPD_BUSY.includes(updPhase)) { toast('De update wordt al gedownload'); return; }
  updKind = 'apk'; updPhase = 'start'; updWatch();
  updShow(updKlaar ? t('Installeren…') : t('Nieuwe versie ophalen…'), -1, ['Bezig…', true]);
  updSay(updKlaar ? t('De update wordt geïnstalleerd') : t('De update wordt gedownload'));
  Android.installUpdate();
}
window.onUpdateStatus = function(r){
  if (r.state === 'play') { updReset(); return; } // Play-versie: updates via Google Play
  if (r.state === 'web') {
    if (updKind !== 'apk') { updAvail = ''; updKlaar = ''; } // een interface-update: er is geen nieuwe app (meer)
    if (updReady !== r.versionName) updReloadingVersion = '';
    updReady = r.versionName;
    if (updKind === 'apk') return; // voortgang en installatie van de APK gaan voor
    updReset();
    updSay('De nieuwe interface staat klaar. Je onopgeslagen werk blijft staan.');
    updTryReload(false); return;
  }
  if (r.state === 'busy' && r.kind === 'web') {
    if (r.manual) toast('Er wordt al op updates gecontroleerd');
    return;
  }
  if (r.state === 'progress') {
    // Een interface-update tijdens het downloaden van de app: de app gaat voor
    if (updKind === 'apk' && r.kind === 'web' && UPD_BUSY.includes(updPhase)) return;
    const [text, pct] = updStep(r), first = updKind !== r.kind || updPhase !== r.phase;
    updKind = r.kind; updPhase = r.phase; updWatch();
    updShow(text, pct, r.kind === 'apk' ? ['Bezig…', true] : null);
    if (first) updSay(text.replace(/\s(\d+%|\d+,\d MB).*$/, ''));
    if (r.kind === 'web' && $('#chk-btn')) $('#chk-btn').textContent = text;
    return;
  }
  // Uitkomst van een controle op de achtergrond terwijl de app gedownload wordt: de voortgang laten staan
  if (r.kind === 'web' && updKind === 'apk') {
    if (r.state === 'apk') { updAvail = r.versionName; if (r.klaar) updKlaar = r.versionName; }
    if ($('#chk-btn')) $('#chk-btn').textContent = 'Controleren op updates';
    if (r.state === 'uptodate' && r.manual) toast(t('Je hebt de nieuwste versie ({n}) ✓', { n: ver().webName }));
    else if (r.state === 'error' && r.manual) toast(r.error);
    return;
  }
  if (r.state === 'confirm') {
    // Android toont nu zijn eigen venster; afgebroken = opnieuw kunnen
    clearTimeout(updDog); updKind = 'apk'; updPhase = 'confirm';
    updShow('Bevestig de installatie in het venster van Android', null, ['Installeren', false]);
    updSay('Bevestig de installatie in het venster van Android');
    return;
  }
  if (r.state === 'busy') {
    updKind = 'apk'; updPhase = 'download'; updWatch();
    updShow('De update wordt al gedownload…', -1, ['Bezig…', true]);
    toast('De update wordt al gedownload');
    return;
  }
  // Installatie afgebroken of geannuleerd, maar de download is bewaard: alleen nog installeren
  if (r.state === 'error' && r.kind === 'apk' && r.klaar) {
    updAvail = r.klaar; updKlaar = r.klaar; updReset();
    // Een andere fout (bijv. geen goede updatelijst) met de download nog bewaard: die fout laten zien
    toast(r.bewaard && r.error ? r.error : t('Niet geïnstalleerd. De download blijft bewaard: tik op Installeren om het opnieuw te proberen.'));
    return;
  }
  const wasKind = updKind;
  if (r.state === 'apk') { updAvail = r.versionName; if (r.klaar) updKlaar = r.versionName; else if (updKlaar !== r.versionName) updKlaar = ''; }
  if (r.state === 'uptodate') { updAvail = ''; updKlaar = ''; } // geen nieuwe app (meer); een bewaarde download is weg
  if (r.state === 'error' && r.kind === 'apk') updKlaar = ''; // mislukt zonder bewaarde download: Installeren downloadt weer
  updReset();
  if (r.state === 'uptodate' && r.manual && r.overgeslagen) toast(t('De nieuwste versie startte niet op deze telefoon. Tools wacht op een nieuwere.'));
  else if (r.state === 'uptodate' && r.manual) toast(t('Je hebt de nieuwste versie ({n}) ✓', { n: ver().webName }));
  else if (r.state === 'needs-permission') toast('Sta "Installeren van onbekende apps" toe en tik daarna nog eens op Installeren');
  else if (r.state === 'error' && (r.manual || wasKind || r.kind === 'apk' || String(r.error).indexOf('nstall') >= 0 || String(r.error).indexOf('pdate') >= 0)) toast(r.error);
};

/* Licenties: van de app en van de onderdelen van anderen (de teksten zitten ook in de app, in assets/licenties/) */
function infoLicenses(){
  const G = 'https://github.com/renevanes/renes-tools/blob/main/';
  openSheet('Licenties', 'Tools: GPL-3.0-or-later. Onderdelen van anderen staan hieronder.', [
    ['Tools — GNU GPL versie 3', () => Android.openUrl(G + 'LICENSE' /* taal-vast: bestandsnaam */)],
    ['Leaflet (kaarten) — BSD-2', () => Android.openUrl(G + 'web/vendor/LEAFLET-LICENSE')],
    ['jsQR (QR-codes lezen) — Apache-2.0', () => Android.openUrl(G + 'web/vendor/JSQR-LICENSE')],
    ['qrcode-generator (QR-codes maken) — MIT', () => Android.openUrl(G + 'web/vendor/QRCODE-LICENSE')],
    ['whisper.cpp (spraak naar tekst) — MIT', () => Android.openUrl(G + 'app/lib/arm64-v8a/LICENSE-whisper.cpp.txt')],
    ['llama.cpp (lokale AI) — MIT', () => Android.openUrl(G + 'app/lib/arm64-v8a/LICENSE-llama.cpp.txt')],
    ['musl (in whisper.cpp en llama.cpp) — MIT', () => Android.openUrl(G + 'app/lib/arm64-v8a/LICENSE-musl.txt')],
    ['Voorlezen: stemmen en bibliotheken', () => Android.openUrl(G + 'app/voorlezen/NOTICE.txt')],
    [t('Tesseract4Android (tekstherkenning) — Apache-2.0 en overige licenties'), () => Android.openUrl(G + 'app/ocr/README.md')],
    ['Toiletten en douches: OpenStreetMap-bijdragers — ODbL 1.0', () => Android.openUrl('https://www.openstreetmap.org/copyright')]
  ]);
}
