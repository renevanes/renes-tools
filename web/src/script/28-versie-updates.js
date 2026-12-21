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
/* De updatebalk en de knoppen (checkUpdates, installUpdate, onUpdateStatus) staan in de kern: kern/web/script/bijwerken.js.
 * Hier alleen hoe Tools ze tekent (kernApp.updBalk, updControle, updInterface, versie). */
Object.assign(kernApp, {
  versie: () => ver().webName,
  updBalk(text, pct, btn){
    ['', '2'].forEach(n => {
      const b = $('#upd-banner' + n); if (!b) return;
      if (text == null) { b.classList.remove('on'); return; }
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
  },
  updControle(tekst){ const k = $('#chk-btn'); if (k) k.textContent = tekst == null ? 'Controleren op updates' : tekst; },
  updInterface(handmatig){ updTryReload(handmatig); },
});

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
