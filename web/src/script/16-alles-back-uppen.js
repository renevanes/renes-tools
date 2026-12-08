/* ---------- Alles back-uppen ---------- */
const BK_PARTS = { sms: 'Sms-berichten', calls: 'Oproepen', notifications: 'Meldingsgeschiedenis', contacts: 'Contacten', notes: 'Notities', launcher: 'Startscherm (skin)', transcripts: 'Uitgeschreven gesprekken', music: 'Herkende muziek', settings: 'Instellingen, automatiseringen en zenders', tooldata: 'Overige toolgegevens (Mijn auto, Facturen, Apparaten …)', routes: 'Routes (GPX)', app: 'Alle appgegevens (voor herinstallatie)' };
/* Privé: staan standaard uit; zonder versleutelen een duidelijke waarschuwing */
const BK_PRIV = { ai: 'Geheugen en gesprekken van de assistent', sleep: 'Slaappraat', checkin: 'Check-in' };
const BK_LABEL = Object.assign({}, BK_PARTS, BK_PRIV);
const BK_PRIV_ZIN = { ai: 'Het geheugen en de gesprekken van de assistent zijn privé', sleep: 'Slaappraat is privé', checkin: 'Check-in is privé (je antwoorden, notities en labels)' };
/* "… gaan/gaat dan niet meer mee": het geheugen en de gesprekken zijn meervoud */
function bkPrivNoLonger(priv){
  if (!priv.length) return '';
  if (TAAL.on) { // Engels: één zin, met "and" tussen de laatste twee
    const ns = priv.map(k => t({ ai: 'het geheugen en de gesprekken van de assistent', sleep: 'Slaappraat', checkin: 'Check-in' }[k]));
    const wie = ns.length === 1 ? ns[0] : ns.slice(0, -1).join(', ') + (priv.includes('ai') ? ', and ' : ' and ') + ns[ns.length - 1];
    return t('{wie} gaan dan niet meer mee, want die zijn privé. Wil je ze toch onversleuteld meenemen, vink ze dan opnieuw aan.', { wie: wie.replace(/^./, c => c.toUpperCase()) });
  }
  const N = { ai: 'het geheugen en de gesprekken van de assistent', sleep: 'Slaappraat', checkin: 'Check-in' }, ns = priv.map(k => N[k]), ai = priv.includes('ai');
  // Met de assistent erbij staat er al "en" in de naam: dan met komma's ("…, en Slaappraat,")
  const wie = (ns.length === 1 ? ns[0] : ai ? ns.slice(0, -1).join(', ') + ', en ' + ns[ns.length - 1] + ',' : ns.slice(0, -1).join(', ') + ' en ' + ns[ns.length - 1]).replace(/^./, c => c.toUpperCase()); // taal-vast: Nederlandse opsomming; het Engels staat hierboven
  const mv = priv.length > 1 || ai;
  return wie + (mv ? ' gaan' : ' gaat') + ' dan niet meer mee, want ' + (mv ? 'die zijn' : 'dat is') + ' privé. Wil je ' + (mv ? 'ze' : 'het') + ' toch onversleuteld meenemen, vink ' + (mv ? 'ze' : 'het') + ' dan opnieuw aan.'; // taal-vast: de Nederlandse zin; het Engels staat hierboven in t()
}
let bkPoll = null, bkBusy = false;
/* Het overzicht en zijn eigen schermen: samen één tool (zelfde gegevens, zelfde pollen) */
const BK_SCR = ['backup', 'bkparts', 'bkset', 'bkrestore', 'bkmap'];
const bkOn = () => BK_SCR.includes(current);
/* Losse onderdelen terugzetten: één rij per onderdeel (soort, naam, pictogram, waar het vandaan komt) */
const BK_RESTORE = [['contacts', 'Contacten', 'user', 'Uit een vCard-bestand (.vcf)'], ['notes', 'Notities', 'notes', 'Uit notities.json'],
  ['launcher', 'Startscherm (skin)', 'grid', 'Vervangt de indeling; de huidige wordt eerst bewaard'], ['settings', 'Instellingen, automatiseringen en zenders', 'settings', 'Voegt toe wat ontbreekt; wat er staat, blijft'],
  ['tooldata', 'Overige toolgegevens', 'folder', 'Mijn auto, Facturen, Apparaten, Toiletten … uit toolgegevens.json'],
  ['transcripts', 'Uitgeschreven gesprekken', 'transcript', 'Uit transcripties.json'], ['music', 'Herkende muziek', 'music', 'Uit herkende-nummers.json'],
  ['route', 'Route (GPX)', 'route', 'Uit een GPX-bestand in Routes/'], ['ai', 'Geheugen en gesprekken van de assistent', 'sparkle', 'Uit assistent.json'],
  ['sleep', 'Slaappraat', 'moon', 'Uit slaappraat.json (geluid uit de map Slaappraat)'], ['checkin', 'Check-in', 'smile', 'Uit checkin.json']];
function bkState(full){ try { return JSON.parse(Android.backupState(!!full)); } catch(e){ return {}; } }
function bkPickFolder(){ Android.waPickFolder(); }
/** Naar Automatisch en versleutelen, op een tabblad (alg, enc of op). */
function bkSetNaar(tab, sprong){ if (sprong) jumpTo('bkset'); else show('bkset'); uiTab('#bk-tabs', tab); }
/* ---------- backup-controle (proef-terugzetten) ---------- */
function bkCheckRender(r){
  const box = $('#bk-check'); if (!box || !r || !r.t) return;
  box.innerHTML = '<p class="note" style="margin-top:0">' + t(r.ok ? '✓ In orde · gecontroleerd {wanneer}' : '✗ Er is iets mis · gecontroleerd {wanneer}', { wanneer: esc(fmtD(r.t)) }) + '</p>' +
    (r.items || []).map(i => '<div class=bkres><b>' + esc(t(i.what)) + '</b><span class="' + (i.ok ? 'good' : 'bad') + '">' + (i.ok ? '✓ ' : '✗ ') + esc(t(i.msg)) + '</span></div>').join('');
}
function bkCheck(){ $('#bk-check-btn').disabled = true; $('#bk-check-btn').textContent = t('Bezig met controleren…'); Android.backupCheckRun(); }
window.onBackupCheck = function(r){ const b = $('#bk-check-btn'); if (b) { b.disabled = false; b.textContent = t('Nu controleren'); } bkCheckRender(r); if (bkOn()) bkSums(); toast(r.ok ? '✓ Backup is in orde' : 'Backup-controle: er is iets mis'); };
/* Tekent het overzicht én de eigen schermen (alles staat in de pagina; zo klopt de stand op de rijen altijd) */
function enterBackup(){
  try { bkCheckRender(JSON.parse(Android.backupCheckLast())); } catch(e){}
  const st = bkState(true);
  $('#bk-nodest').style.display = st.dest ? 'none' : 'block';
  $('#bk-dest').textContent = st.dest ? t('Naar: {map}', { map: st.destName || t('je backup-map') }) : '';
  $('#st-dest').textContent = st.dest ? t('Huidige map: {map}', { map: st.destName || t('gekozen') }) : t('Nog niet gekozen');
  $('#bk-dest-btn').textContent = st.dest ? t('Andere map kiezen') : t('Map kiezen');
  $('#bk-parts').innerHTML = Object.keys(BK_PARTS).map(k => '<label class=chk><input type=checkbox data-p="' + k + '"' + (bkPartOn(st, k) ? ' checked' : '') +
    ' onchange="Android.backupSetPart(this.dataset.p, this.checked); bkSums()"> ' + t(BK_PARTS[k]) + '</label>' +
    (k === 'app' ? '<div class=bk-sub><p class="note' + (st.encrypted ? '' : ' warn') + '" id=bk-app-note>' + bkAppNote(st.encrypted) + '</p></div>' : '')).join('');
  $('#bk-auto').checked = !!st.auto; $('#bk-charging').checked = st.charging !== false;
  const bkWanneer = st.next ? fmtDT(st.next, {weekday:'short', day:'numeric', month:'short', hour:'2-digit', minute:'2-digit'}) : '';
  // Mislukte de nachtelijke backup (Google Drive nog aan het laden), dan probeert hij het dezelfde nacht nog een paar keer
  $('#bk-next').textContent = !st.auto || !st.next ? '' : !(st.poging > 0) ? t('Volgende backup: {wanneer}', { wanneer: bkWanneer })
    : st.next <= Date.now() ? t('Backup mislukt; nieuwe poging zodra het kan') : t('Backup mislukt; nieuwe poging: {wanneer}', { wanneer: bkWanneer });
  bkRestoreList();
  bkRenderLast(st); bkRenderSecure(st); bkRenderHerstel(st); bkSums(st);
  if (typeof bmRender === 'function') bmRender();
  stopBkPoll(); bkPoll = setInterval(bkPollOnce, 1000);
}
/* Losse onderdelen terugzetten: ook al bij het laden, zodat zoeken ze vindt */
function bkRestoreList(){
  $('#bk-restore-list').innerHTML = BK_RESTORE.map(([k, label, icon, sub]) => '<button class="strow" data-k="' + k + '" onclick="Android.restorePick(\'' + k + '\')"><span class="stic">' + uiIcon(icon) + '</span><span class="sttxt"><b>' + esc(t(label)) + '</b><small class=bk-sumwrap>' + esc(t(sub)) + '</small></span><span class="ui-icon stchev" data-icon="chevron-right" aria-hidden="true"></span></button>').join('');
}
bkRestoreList();
function bkPartOn(st, k){ const p = st.parts || {}; return p[k] === true || (k !== 'notifications' && !(k in BK_PRIV) && p[k] !== false); }
/* De stand op de rijen van het overzicht (en bij Instellingen → Backup-map) */
function bkSetSumText(st){
  return [st.auto ? t(st.charging !== false ? 'Elke nacht, tijdens opladen' : 'Elke nacht') : t('Niet automatisch'),
    st.encBroken ? t('wachtwoord opnieuw instellen') : st.encrypted ? t('versleuteld') : t('niet versleuteld'),
    st.dest ? (st.destName || t('je backup-map')) : t('geen backup-map')].join(' · ');
}
function bkSums(st){
  st = st || bkState(true);
  // Gewone onderdelen tellen (Alle appgegevens alleen als hij ook echt meegaat: versleuteld); privé apart, met een waarschuwing als het onversleuteld gaat
  const keys = Object.keys(BK_PARTS), on = keys.filter(k => bkPartOn(st, k) && (k !== 'app' || st.encrypted)), priv = Object.keys(BK_PRIV).filter(k => bkPartOn(st, k));
  const p = $('#bk-sum-parts');
  if (p) p.innerHTML = esc(t('{n} van {totaal} onderdelen', { n: on.length, totaal: keys.length }) + ' · ' + (priv.length ? t('privé: {n} aan', { n: priv.length }) : t('privé uit'))) +
    (priv.length && !st.encrypted ? ' · <span class="bk-warn" id="bk-sum-plain">' + esc(t('onversleuteld')) + '</span>' : '');
  // Mislukte maandelijkse controle (melding of startscherm opent het overzicht): op de rij, zodat je ziet waar het staat
  let chk = {}; try { chk = JSON.parse(Android.backupCheckLast()) || {}; } catch(e){}
  const s = $('#bk-sum-set'); if (s) s.textContent = bkSetSumText(st) + (chk.t && !chk.ok ? ' · ' + t('controle: er is iets mis') : '');
  const x = $('#st-sum-backup'); if (x) x.textContent = bkSetSumText(st);
}
function bkAppNote(on){ return on ? uiIcon('lock') + ' ' + t('Alles van de app, ook wachtwoorden, VPN, kluis, opnames en privé-onderdelen, zodat je na opnieuw installeren alles terug hebt. Modellen gaan niet mee (die worden opnieuw gedownload).') : t('Gaat alleen mee in een versleutelde backup: zet Versleutelen aan bij Automatisch en versleutelen.'); }
/* Kun je na opnieuw installeren alles terugzetten? (versleuteld, backup-map, elke nacht, Alle appgegevens, gelukt)
   Compleet: één regel. Niet compleet: alleen wat ontbreekt, elk met een tik naar de plek waar je het regelt. */
function bkRenderHerstel(st){
  const h = st.herstel; if (!h || !$('#bk-herstel')) return;
  const when = h.last ? ' · ' + t('laatste complete backup {wanneer}', { wanneer: esc(fmtD(h.last)) }) : '';
  $('#bk-herstel-st').innerHTML = h.ok ? '<span class=permok>' + t('✓ Compleet voor herinstallatie') + '</span>' + when : '<span class="bad">' + t('Nog niet compleet voor herinstallatie') + '</span>' + when;
  const rows = [['Backup-map', h.dest, "bkSetNaar('alg')"], ['Versleutelen', h.enc, "bkSetNaar('enc')"], ['Alle appgegevens', h.part, "show('bkparts')"], ['Elke nacht vanzelf', h.auto, "bkSetNaar('alg')"], ['Complete backup gemaakt', !!h.last, '']];
  const blk = h.blocked || '', terug = /zet eerst je gegevens terug/.test(blk);
  uiHtml($('#bk-herstel-list'),
    (blk ? '<p class="note warn" id=bk-blocked>' + t('Backups staan stil. {reden}.', { reden: esc(t(blk)) }) + '</p>' +
      '<button class="big tonal" id=bk-blocked-btn onclick="' + (terug ? 'herstelStart()' : 'bkEncSet()') + '">' + t(terug ? 'Gegevens terugzetten' : 'Wachtwoord instellen') + '</button>' +
      (/wachtwoord van je backup/.test(blk) ? '<button class="big ghost" style="margin-top:8px" id=bk-plain-btn onclick="bkPlainOk()">' + t('Zonder versleutelen verder') + '</button>' : '') : '') +
    (h.ok ? '' : rows.filter(r => !r[1]).map(r => r[2] ? '<button class="bkres bkfix" onclick="' + r[2] + '"><b>' + t(r[0]) + '</b><span class=bad>' + t('✗ ontbreekt') + '</span>' + uiIcon('chevron-right') + '</button>'
      : '<div class=bkres><b>' + t(r[0]) + '</b><span class=bad>' + t('✗ ontbreekt') + '</span><span class=bk-sp aria-hidden=true></span></div>').join('')) +
    (h.stopped ? '<p class="note warn" id=bk-herstel-stopped>' + t('De laatste nachtelijke backup werd door Android gestopt voordat alle appgegevens erin zaten. Maak hem één keer met Nu alles back-uppen en laat de app open tot hij klaar is.') + '</p>' : '') +
    // Grootte: elke nacht een volledig archief erbij. Opruimen staat standaard aan; alleen als Rene het uitzette deze uitleg.
    (h.part && h.enc && !h.rotate ? '<p class=note id=bk-herstel-size>' + (h.appBytes ? t('Elke nacht komt er een volledige backup bij (de appgegevens waren de laatste keer ongeveer {grootte}). Oude backups worden niet vanzelf weggehaald, dus je backup-map groeit elke nacht.', { grootte: fmtB(h.appBytes) }) : t('Elke nacht komt er een volledige backup bij. Oude backups worden niet vanzelf weggehaald, dus je backup-map groeit elke nacht.')) +
      '</p><button class="big ghost" id=bk-herstel-rotate onclick="bkRotateOn()">' + t('Oude backups vanzelf opruimen') + '</button>' : ''));
}
/* Na terugzetten zonder backup-sleutel: bewust kiezen voor gewone, leesbare backups */
function bkPlainOk(){
  askConfirm('Zonder versleutelen verder?', 'Backups worden dan weer gewone, leesbare bestanden in je backup-map (sms, oproepen, contacten, notities …), te lezen door iedereen die bij die map kan. Alle appgegevens (met wachtwoorden en sleutels) en de privé-onderdelen gaan dan niet mee. Je kunt later altijd weer een wachtwoord instellen.', 'Zonder versleutelen',
    () => { Android.herstelPlainOk(); toast('Backups gaan verder zonder versleutelen'); enterBackup(); });
}
function bkRotateOn(){ Android.backupSetRotate(true); toast(t('Na elke gelukte backup worden oude backups opgeruimd. {regel}.', { regel: bkKeepTekst(bkKeep(bkState(true))) })); enterBackup(); }
function stopBkPoll(){ if (bkPoll) { clearInterval(bkPoll); bkPoll = null; } }
/* Tijdens een backup: wat Java niet tegenhoudt (wachtwoord, versleutelen uit, opruimen, map) even niet, met een regel waarom */
function bkBusyUi(){
  const b = $('#bk-set-busy'); if (b) b.hidden = !bkBusy;
  ['#bk-enc-off', '#bk-rotate-btn', '#bk-dest-btn'].forEach(id => { const e = $(id); if (e) e.disabled = bkBusy; });
  const e = $('#bk-enc-btn'); if (e) e.disabled = bkBusy || (typeof bkEncBusy !== 'undefined' && bkEncBusy);
}
let bkHasDest = false;
/* st mag de lichte stand zijn (backupState(false): busy, current, encrypted, last); de map staat alleen in de volledige */
function bkRenderLast(st){
  const l = st.last;
  bkBusy = !!st.busy;
  if ('dest' in st) bkHasDest = !!st.dest;
  $('#bk-run').disabled = bkBusy || !bkHasDest;
  bkBusyUi();
  $('#bk-run').textContent = bkBusy ? t('Bezig: {wat}', { wat: t(BK_LABEL[st.current] || '…') }) : t('Nu alles back-uppen');
  bkGrootteRegel(l);
  if (!l || !l.t) { $('#bk-last').textContent = t('Nog niet gemaakt'); uiHtml($('#bk-parts-res'), ''); return; }
  $('#bk-last').textContent = (l.auto ? t('Automatisch') + ', ' : '') + fmtDT(l.t, {weekday:'long', day:'numeric', month:'long', hour:'2-digit', minute:'2-digit'});
  // Wat misging staat zichtbaar; wat lukte, staat ingeklapt (per onderdeel het aantal)
  const keys = Object.keys(BK_LABEL).filter(k => l[k]), bad = keys.filter(k => !l[k].ok), good = keys.filter(k => l[k].ok);
  const row = k => { const r = l[k]; return '<div class=bkres><b>' + esc(t(BK_LABEL[k])) + '</b>' + (r.ok ? '<span class=good>✓ ' + (r.msg ? esc(r.msg) : fmtNum(r.count)) + bkGrootte(r) + '</span>' : '<span class=bad>✗ ' + esc(r.msg || t('mislukt')) + '</span>') + '</div>'; };
  const extra = (l.archive ? '<div class=bkres><b>' + uiIcon('lock') + ' ' + t('Versleuteld') + '</b><span class=good translate="no">' + esc(l.archive) + '</span></div>' : '') +
    bkBlokRegels(l.blok) +
    (l.rotated ? '<div class=bkres><b>' + t('Opgeruimd') + '</b><span>' + t('{n} oude bestanden ({grootte})', { n: l.rotated.count, grootte: fmtB(l.rotated.bytes) }) + '</span></div>' : '');
  uiHtml($('#bk-parts-res'), bad.map(row).join('') + (l.all ? '<div class=bkres><span class=bad>' + esc(l.all.msg || '') + '</span></div>' : '') +
    (good.length || extra ? uiHelp(bad.length ? tn(good.length, '{n} onderdeel gelukt', '{n} onderdelen gelukt') : tn(good.length, '✓ {n} onderdeel gelukt', '✓ Alle {n} onderdelen gelukt'), good.map(row).join('') + extra, true, 'bk-res') : ''));
}
/* Altijd zichtbaar (niet ingeklapt): hoeveel gegevens de laatste versleutelde backup bevat en hoeveel ruimte hij erbij nam */
function bkGrootteRegel(l){
  const el = $('#bk-grootte');
  if (!el) return;
  const delen = l && l.t ? Object.keys(BK_LABEL).filter(k => l[k] && l[k].ok && typeof l[k].b === 'number') : [];
  if (!delen.length) {
    // Versleuteld, maar nog zonder grootte: die komt pas bij de volgende backup met deze versie van de app
    el.hidden = !(l && l.t && l.archive);
    el.textContent = t('Grootte: zichtbaar na de volgende backup met deze versie van de app');
    return;
  }
  const totaal = delen.reduce((s, k) => s + Math.max(0, l[k].b), 0), nieuw = delen.reduce((s, k) => s + Math.max(0, l[k].o || 0), 0);
  const mis = Object.keys(BK_LABEL).filter(k => l[k] && l[k].ok === false).length;
  el.hidden = false;
  el.textContent = (l.blok && l.blok.hergebruiktBytes
    ? t('Grootte: {totaal} aan gegevens; deze backup nam {nieuw} extra ruimte in ({grootte} aan grote bestanden stond er al)', { totaal: fmtB(totaal), nieuw: fmtB(nieuw), grootte: fmtB(l.blok.hergebruiktBytes) })
    : t('Grootte: {totaal} aan gegevens; deze backup nam {nieuw} ruimte in', { totaal: fmtB(totaal), nieuw: fmtB(nieuw) }))
    + (mis ? ' ' + tn(mis, 'Zonder het onderdeel dat mislukte.', 'Zonder de {n} onderdelen die mislukten.') : '');
}
/* Grootte van een onderdeel in de versleutelde backup: alles samen, en wat er deze keer echt bij kwam (b, o in bytes) */
function bkGrootte(r){
  if (!r || typeof r.b !== 'number' || r.b <= 0) return '';
  return ' · ' + (typeof r.o === 'number' ? t('{grootte} ({nieuw} nieuw)', { grootte: fmtB(r.b), nieuw: fmtB(Math.max(0, r.o)) }) : fmtB(r.b));
}
/* Grote bestanden (Versleuteld/Grote bestanden): nieuw bewaard, al aanwezig, opgeruimd, gecontroleerd */
function bkBlokRegels(g){
  if (!g) return '';
  const rij = (kop, tekst, cls) => '<div class=bkres><b>' + esc(kop) + '</b><span' + (cls ? ' class=' + cls : '') + '>' + esc(tekst) + '</span></div>';
  let h = rij(t('Grote bestanden'), t('{n} nieuw ({grootte}), {m} al bewaard ({grootte2})', { n: fmtNum(g.nieuw || 0), grootte: fmtB(g.nieuwBytes || 0), m: fmtNum(g.hergebruikt || 0), grootte2: fmtB(g.hergebruiktBytes || 0) }));
  if (typeof g.archief === 'number') h += rij(t('Archief zelf'), fmtB(g.archief));
  if (g.fout) h += rij(t('Grote bestanden'), typeof g.fouten === 'number' && g.fouten < 3
    ? tn(g.fouten, 'Eén groot bestand kon deze keer niet apart; het staat in het archief zelf', '{n} grote bestanden konden deze keer niet apart; ze staan in het archief zelf')
    : t('Apart bewaren lukte deze keer niet; ze staan in het archief zelf'), 'bad');
  if (g.opgeruimd && g.opgeruimd.count) h += rij(t('Ongebruikt opgeruimd'), t('{n} grote bestanden ({grootte})', { n: fmtNum(g.opgeruimd.count), grootte: fmtB(g.opgeruimd.bytes || 0) }));
  else if (g.opgeruimd && g.opgeruimd.later) h += rij(t('Ongebruikt opgeruimd'), bkLater(g.opgeruimd.later));
  if (g.controle && g.controle.kapot) h += rij(t('Controle'), tn(g.controle.kapot, 'Eén groot bestand was beschadigd; de volgende backup bewaart het opnieuw', '{n} grote bestanden waren beschadigd; de volgende backup bewaart ze opnieuw'), 'bad');
  else if (g.controle && g.controle.count) h += rij(t('Controle'), tn(g.controle.count, '✓ Eén groot bestand nagelezen', '✓ {n} grote bestanden nagelezen'), 'good');
  return h;
}
function bkPollOnce(){ let st = bkState(); if (st.busy !== bkBusy && bkOn()) { st = bkState(true); bkRenderLast(st); bkRenderHerstel(st); bkSums(st); } else if (st.busy) bkRenderLast(st); const tt = $('#tile-backup-sub'); if (tt) tt.textContent = st.busy ? t('Bezig met back-uppen…') : (st.last && st.last.t ? t('Laatst: {wat}', { wat: fmtD(st.last.t) }) : t('Alles in één keer bewaren')); }
function bkRun(){ const e = Android.backupStart($('#bk-wa').checked); if (e) toast(e); setTimeout(bkPollOnce, 200); }
window.onBackupDone = function(r){
  const failed = Object.keys(r || {}).filter(k => r[k] && r[k].ok === false).length;
  toast(failed ? tn(failed, 'Backup klaar, {n} onderdeel mislukt', 'Backup klaar, {n} onderdelen mislukt') : t('✓ Alles is back-upt'));
  if (bkOn()) { const st = bkState(true); bkRenderLast(st); bkRenderHerstel(st); bkSums(st); } bkPollOnce();
};
function bkCount(v, one, more){ v = v || 0; return fmtNum(v) + ' ' + t(v === 1 ? one : more); }
function bkPrivRender(st){
  const box = $('#bk-private'); if (!box || !st) return;
  const p = st.parts || {}, x = st.extra || {}, on = k => p[k] === true;
  const aiInfo = (x.aiMem || x.aiChats) ? bkCount(x.aiMem, 'herinnering', 'herinneringen') + ', ' + bkCount(x.aiChats, 'gesprek', 'gesprekken') + ' · ' + fmtB(x.aiBytes || 0) : 'Nog niets bewaard';
  const slInfo = x.nights ? bkCount(x.nights, 'nacht', 'nachten') + ' · ' + t('tekst {grootte}', { grootte: fmtB(x.sleepText || 0) }) + (x.sleepAudio ? ' · ' + t('geluid {grootte}', { grootte: fmtB(x.sleepAudio) }) : '') : t('Nog geen nachten');
  const ciInfo = x.ciQ || x.ciA ? bkCount(x.ciQ, 'vraag', 'vragen') + ', ' + bkCount(x.ciA, 'antwoord', 'antwoorden') + (x.ciR ? ', ' + bkCount(x.ciR, 'opmerking', 'opmerkingen') : '') + ' · ' + fmtB(x.ciBytes || 0) : 'Nog niets ingevuld';
  const ciWarn = x.ciRBroken ? '<p class="note warn" id="bk-ci-rbroken">De opmerkingen van Check-in waren niet te lezen en staan apart op je telefoon. Vragen en antwoorden gaan gewoon mee; opmerkingen pas weer als je een nieuwe schrijft.</p>' : '';
  box.innerHTML =
    '<label class=chk><input type=checkbox data-p="ai"' + (on('ai') ? ' checked' : '') + ' onchange="bkPrivSet(this)"> ' + BK_PRIV.ai + '</label>' +
    '<div class=bk-sub><p class=note>' + esc(aiInfo) + '</p></div>' +
    '<label class=chk><input type=checkbox data-p="sleep"' + (on('sleep') ? ' checked' : '') + ' onchange="bkPrivSet(this)"> Slaappraat (tekst; geluid optioneel)</label>' +
    '<div class=bk-sub><p class=note>' + esc(slInfo) + '</p>' + (on('sleep') ?
      '<label class=chk><input type=radio name=bk-slaud id=bk-slaud-0' + (!st.sleepAudio ? ' checked' : '') + ' onchange="bkSleepAudio(false)"> Alleen de tekst</label>' +
      '<label class=chk><input type=radio name=bk-slaud id=bk-slaud-1' + (st.sleepAudio ? ' checked' : '') + ' onchange="bkSleepAudio(true)"> ' + t('Met geluid') + (x.sleepAudio ? ' (+' + fmtB(x.sleepAudio) + ')' : '') + '</label>' +
      (st.sleepAudio && x.sleepAudio ? '<p class=note>' + t('Elke backup wordt zo {grootte} groter.', { grootte: fmtB(x.sleepAudio) }) + '</p>' : '') : '') + '</div>' +
    '<label class=chk><input type=checkbox data-p="checkin"' + (on('checkin') ? ' checked' : '') + ' onchange="bkPrivSet(this)"> Check-in (vragen, antwoorden, notities, labels en opmerkingen)</label>' +
    '<div class=bk-sub><p class=note>' + esc(ciInfo) + '</p>' + ciWarn + '</div>' +
    (on('ai') || on('sleep') || on('checkin') ? (st.encrypted ? '<p class=note id=bk-priv-enc>' + uiIcon('lock') + ' Gaat versleuteld mee, in het archief van Alles back-uppen.</p>'
      : '<p class="note warn" id=bk-priv-warn>Let op: versleutelen staat uit. Dit komt als leesbaar bestand in je backup-map, te lezen door iedereen die bij die map kan (bijv. via OneDrive). Zet Versleutelen aan om het te beschermen.</p><button class="big tonal" id=bk-priv-enc-btn onclick="bkSetNaar(\'enc\', true)">' + t('Naar Versleutelen') + '</button>') : '');
}
function bkPrivSet(el){
  const k = el.dataset.p;
  if (el.checked && !bkState(false).encrypted) {
    el.checked = false; // pas aan na bevestigen
    askConfirm(t('Onversleuteld meenemen?'), t('{wat}. Versleutelen staat uit, dus dit komt als leesbaar bestand in je backup-map. Beter: zet eerst Versleutelen aan (bij Automatisch en versleutelen).', { wat: t(BK_PRIV_ZIN[k]) }), t('Toch meenemen'),
      () => { Android.backupSetPart('plain:' + k, true); Android.backupSetPart(k, true); bkPrivRender(bkState(true)); bkSums(); }); // toestemming alleen hier
    return;
  }
  Android.backupSetPart(k, el.checked); bkPrivRender(bkState(true)); bkSums();
}
function bkSleepAudio(on){ Android.backupSetPart('sleepAudio', on); bkPrivRender(bkState(true)); }
function bkSaveAuto(){ Android.backupSetAuto($('#bk-auto').checked, $('#bk-charging').checked); enterBackup(); }
window.onRestorePreview = function(d){
  if (d.error) { toast(d.error); return; }
  if (d.kind === 'launcher') {
    askConfirm('Startscherm terugzetten?', t('De indeling van de skin ({wat}) vervangt de huidige. Widgets kunnen niet mee terug; die plaats je opnieuw. De huidige indeling wordt bewaard.', { wat: tn(d.pages, '{n} pagina', '{n} pagina\'s') + ', ' + t('{n} apps en mappen', { n: d.total }) + (d.hasLook ? ', ' + t('look') : '') }), 'Terugzetten', () => {
      restoreWhat = 'onderdelen van het startscherm'; restoreKind = 'launcher';
      const e = Android.restoreApply(); if (e) { Android.restoreCancel(); toast(t(e)); } else uiBezig(t('Bezig met terugzetten…'), 'onRestoreDone');
    }, () => Android.restoreCancel());
    return;
  }
  if (d.kind === 'route') {
    const st = d.stats || {};
    askConfirm('Route toevoegen?', t('"{titel}": {km} km, {n} punten.', { titel: d.title, km: fmtKm(st.distance || 0), n: d.points }), 'Toevoegen', () => {
      restoreWhat = 'route'; restoreKind = 'route';
      const e = Android.restoreApply(); if (e) { Android.restoreCancel(); toast(t(e)); }
    }, () => Android.restoreCancel());
    return;
  }
  if (d.kind === 'ai') {
    if (!d.fresh) { Android.restoreCancel(); toast(t(d.memFull || d.chatFull ? 'Alles uit deze backup staat er al of past niet meer' : 'Alles uit deze backup staat er al')); return; }
    const mem = t('Geheugen: {n} nieuw', { n: d.memFresh }) + (d.memDup ? ', ' + t('{n} staan er al', { n: d.memDup }) : '') + (d.memFull ? ', ' + t('{n} passen niet meer (het geheugen is vol)', { n: d.memFull }) : '') + '.';
    const chats = t('Gesprekken: {n} nieuw', { n: d.chatFresh }) + (d.chatDup ? ', ' + t('{n} staan er al', { n: d.chatDup }) : '') + (d.chatFull ? ', ' + t('{n} passen niet (hooguit 100)', { n: d.chatFull }) : '') + '.';
    askConfirm('Assistent terugzetten?', mem + '\n' + chats + '\n\n' + t('Er wordt niets overschreven of verwijderd.') + ((d.sample || []).length ? '\n\n' + d.sample.join('\n') : ''), 'Toevoegen', () => {
      restoreWhat = 'herinneringen en gesprekken'; restoreKind = 'ai';
      const e = Android.restoreApply(); if (e) { Android.restoreCancel(); toast(t(e)); } else uiBezig(t('Bezig met toevoegen…'), 'onRestoreDone');
    }, () => Android.restoreCancel());
    return;
  }
  if (d.kind === 'checkin') {
    if (!d.fresh) { Android.restoreCancel(); toast('Alles uit deze backup staat er al'); return; }
    askConfirm('Check-in terugzetten?', t('Vragen: {n} nieuw', { n: d.qFresh }) + (d.qDup ? ', ' + t('{n} staan er al', { n: d.qDup }) : '') + '.\n' + t('Antwoorden: {n} nieuw', { n: d.aFresh }) + (d.aDup ? ', ' + t('{n} staan er al', { n: d.aDup }) : '') + '.' +
      (d.rTotal ? '\n' + t('Opmerkingen: {n} nieuw', { n: d.rFresh }) + (d.rDup ? ', ' + t('{n} staan er al', { n: d.rDup }) : '') + (d.rFull ? ', ' + t('{n} passen niet meer (hooguit 5000)', { n: d.rFull }) : '') + '.' : '') +
      (d.bad ? '\n' + t('{n} niet leesbaar (overgeslagen).', { n: d.bad }) : '') + '\n\n' + t('Er wordt niets overschreven of verwijderd. Teruggezette vragen staan eerst uit: zet ze aan als je weer meldingen wilt.') +
      ((d.sample || []).length ? '\n\n' + d.sample.join('\n') : ''), 'Toevoegen', () => {
      restoreWhat = d.rTotal ? 'vragen, antwoorden en opmerkingen' : 'vragen en antwoorden'; restoreKind = 'checkin';
      const e = Android.restoreApply(); if (e) { Android.restoreCancel(); toast(t(e)); } else uiBezig(t('Bezig met toevoegen…'), 'onRestoreDone');
    }, () => Android.restoreCancel());
    return;
  }
  if (d.kind === 'sleep') {
    const skip = [d.dup ? t('{n} al op deze telefoon', { n: d.dup }) : '', d.running ? t('de nacht die nu loopt blijft zoals hij is') : '',
      d.old ? t('{n} ouder dan je bewaartermijn van {dagen} dagen (kies bij Slaappraat 30 dagen om die ook terug te zetten)', { n: d.old, dagen: d.keep }) : ''].filter(Boolean);
    if (!d.fresh) { Android.restoreCancel(); toast(t('Geen nachten toe te voegen') + (skip.length ? ': ' + skip.join('; ') : '')); return; }
    const snd = d.audio ? tn(d.audio, 'Met geluid: {n} stukje ({grootte}).', 'Met geluid: {n} stukjes ({grootte}).', { grootte: fmtB(d.audioBytes || 0) })
      : d.noSpace ? t('Te weinig ruimte op de telefoon voor het geluid: alleen de tekst.')
      : d.withAudio ? (d.fromArchive ? t('Het geluid kon niet uit de versleutelde backup gehaald worden: alleen de tekst.') : t('Het geluid is niet gevonden (het hoort in de map Slaappraat van je backup-map): alleen de tekst.'))
      : t('Alleen de tekst (deze backup is zonder geluid gemaakt).');
    askConfirm(tn(d.fresh, '{n} nacht toevoegen?', '{n} nachten toevoegen?'), (d.sample || []).map(x => fmtD(x)).join(', ') + (d.fresh > (d.sample || []).length ? ', …' : '') + '\n\n' + snd +
      (skip.length ? '\n' + t('Niet toegevoegd: {wat}.', { wat: skip.join('; ') }) : '') + '\n\n' + t('Bestaande nachten worden nooit overschreven.'), 'Toevoegen', () => {
      restoreWhat = 'nachten'; restoreKind = 'sleep';
      const e = Android.restoreApply(); if (e) { Android.restoreCancel(); toast(t(e)); } else uiBezig(t('Bezig met toevoegen…'), 'onRestoreDone');
    }, () => Android.restoreCancel()); // niet doen: ontsleuteld geluid meteen uit de cache
    return;
  }
  const what = { contacts: 'contacten', notes: 'notities', settings: 'instellingen', transcripts: 'uitgeschreven gesprekken', music: 'herkende nummers', tooldata: 'instellingen en bestanden van tools' }[d.kind] || 'onderdelen';
  if (d.kind === 'settings' && d.fresh) {
    const parts = [d.rules ? tn(d.rules, '{n} automatisering', '{n} automatiseringen') : '', d.favs ? tn(d.favs, '{n} zender', '{n} zenders') : '', d.alarm ? t('radiowekker') : '', d.plan ? t('geplande Auto redial') : '', d.reminders ? tn(d.reminders, '{n} herinnering', '{n} herinneringen') : ''].filter(Boolean);
    askConfirm('Instellingen terugzetten?', (parts.length ? t('Toegevoegd wordt wat hier nog ontbreekt: {wat}.', { wat: parts.join(', ') }) : t('Toegevoegd wordt wat hier nog ontbreekt.')) + ' ' + t('Bestaande instellingen blijven zoals ze zijn.'), 'Terugzetten', () => {
      restoreWhat = 'instellingen'; restoreKind = 'settings';
      const e = Android.restoreApply(); if (e) { Android.restoreCancel(); toast(t(e)); } else uiBezig(t('Bezig met terugzetten…'), 'onRestoreDone');
    }, () => Android.restoreCancel());
    return;
  }
  if (!d.fresh) { Android.restoreCancel(); toast(t('Alle {n} {wat} staan er al; er is niets toe te voegen', { n: d.total, wat: t(what) })); return; }
  askConfirm(t('{n} {wat} toevoegen?', { n: d.fresh, wat: t(what) }), t('In het bestand: {n}. Al aanwezig (worden overgeslagen): {dubbel}.', { n: d.total, dubbel: d.dup }) + '\n\n' +
    (d.sample || []).map(x => d.kind === 'tooldata' ? t(x) : x).join(', ') + (d.fresh > (d.sample || []).length ? ', …' : ''), 'Toevoegen', () => {
    if (d.kind === 'notes' && typeof notesSaveNow === 'function') notesSaveNow(); // eerst eventuele laatste wijziging bewaren
    restoreWhat = what; restoreKind = d.kind;
    const e = Android.restoreApply();
    if (e) { Android.restoreCancel(); toast(t(e)); } else uiBezig(t('Bezig met toevoegen…'), 'onRestoreDone');
  }, () => Android.restoreCancel());
};
let restoreWhat = '', restoreKind = '';
window.onRestoreDone = function(r){
  if (r.startsWith('ok:')) {
    const n = +r.slice(3);
    toast(restoreKind === 'route' && r === 'ok:0' ? t('Deze route staat er al') : t('✓ {n} {wat} toegevoegd', { n, wat: t(restoreKind === 'sleep' && n === 1 ? 'nacht' : restoreWhat) }));
    if (restoreKind === 'ai' && typeof aiLoad === 'function') try { aiLoad(); } catch(e){}
    if (restoreKind === 'sleep' && current === 'sleep' && typeof enterSleep === 'function') enterSleep();
    if ((restoreKind === 'ai' || restoreKind === 'sleep' || restoreKind === 'checkin') && bkOn()) { bkPrivRender(bkState(true)); bkSums(); }
    if (restoreKind === 'checkin' && typeof ciAfter === 'function') ciAfter();
    if (restoreKind === 'notes') { notes = null; notesBroken = false; refreshNotesTile(); }
    if (restoreKind === 'route' && current === 'tracks') enterTracks();
    if (restoreKind === 'settings') { webStoreRestore(); if (typeof rgReload === 'function') rgReload(); if (typeof renderHome === 'function') try { renderHome(); } catch(e){} }
  } else toast(r);
};

