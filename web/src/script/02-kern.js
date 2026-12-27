let current = 'home', poll = null, nameFor = '', lastResultShown = '';

/* Pollen stopt als de app op de achtergrond staat (bespaart accu); bij terugkomen draait alles meteen weer. */
let appPaused = false;
const _setInterval = window.setInterval.bind(window);
window.setInterval = function(fn, ms){ const a = Array.prototype.slice.call(arguments, 2); return _setInterval(function(){ if (!appPaused && !document.hidden) fn.apply(null, a); }, ms); };
/* Tools op de kern aansluiten (kern/web/script/basis.js): navigatie en balken, en wat niet mee gaat in backups
   (autoDraft, askedPerms; homeRecent: welke tools je laatst opende). */
kernWsSkip('autoDraft', 'askedPerms', 'homeRecent');
webStoreRestore(); // na de eigen uitzonderingen: die blijven bij "Alles terugzetten" staan
Object.assign(kernApp, {
  scherm: () => current, toon: naam => show(naam), ga: naam => jumpTo(naam), terug: () => goBack(),
  ouder: naam => BACK[naam] || '', balken: () => { bars.last = null; bars(); },
});
kernHaak('regio', () => { if (current === 'home' && typeof renderDash === 'function') renderDash(); });
function dark(){ return uiDark(); } // het thema van de app (kern/web/script/thema.js), niet alleen dat van de telefoon
/* Systeembalken in de kleur van de kop (boven) en de tabbalk of achtergrond (onder) */
function bars(){
  const cs = getComputedStyle(document.documentElement), v = n => cs.getPropertyValue(n).trim();
  const h = document.querySelector('.screen.on .hdr');
  let top = h && h.classList.contains('compact') ? v('--hi') : v('--bg');
  let bottom = document.body.classList.contains('tabs-on') ? v('--hi') : v('--bg');
  if (typeof plIsOpen !== 'undefined' && plIsOpen) { // speler (altijd donker) over het hele scherm
    top = '#12181B'; bottom = '#12181B';
    const key = top + bottom + 'pl'; if (key === bars.last) return; bars.last = key;
    Android.setBars(top, bottom, false); return;
  }
  if (current === 'erbook' && typeof erStyle === 'function') {
    const theme = erStyle().theme, paper0 = getComputedStyle($('#s-erbook')).getPropertyValue('--er-paper').trim();
    const paper = typeof erWarmTint === 'function' ? erWarmTint(paper0) : paper0; // "Prettig voor je ogen" kleurt de balken mee
    const light = theme === 'auto' ? !dark() : theme !== 'night';
    const key = JSON.stringify(['reader', paper, light]); if (key === bars.last) return; bars.last = key;
    Android.setBars(paper, paper, light); return;
  }
  const key = top + bottom + dark(); if (key === bars.last) return; bars.last = key;
  Android.setBars(top, bottom, !dark());
}

/* Het infaden van een schermwissel (scrin in stijl.css) loopt op de beelden van de WebView. Komen die niet (op sommige
 * telefoons na terugkomen of bij het openen), dan blijft het in het eerste beeld hangen. Daarom is het na SCHERM_KLAAR_MS
 * sowieso klaar, en ook als Android vraagt om opnieuw te tekenen (onWeergaveTerug). */
const SCHERM_KLAAR_MS = 400;
let schermKlaarT = 0, schermNr = 0, schermHing = false; // schermHing: de pagina was te zien, maar er kwam geen beeld (voor het logboek, LEEG_STAND_JS)
function schermKlaar(){
  document.querySelectorAll('.screen.on').forEach(s => { if (s.getAnimations) s.getAnimations().forEach(a => { if (a.animationName === 'scrin') a.cancel(); }); });
}
function schermKlaarStraks(){
  const zicht = () => document.visibilityState === 'visible', begin = zicht();
  const nr = ++schermNr;
  let beeld = false;
  schermHing = false; clearTimeout(schermKlaarT);
  requestAnimationFrame(() => requestAnimationFrame(() => { beeld = true; if (nr === schermNr) schermHing = false; }));
  schermKlaarT = setTimeout(() => { schermKlaar(); schermHing = !beeld && begin && zicht(); }, SCHERM_KLAAR_MS); // was de pagina alleen druk, dan komt het beeld iets later en gaat schermHing weer uit
}

function show(name){
  uiLater(document.getElementById('s-' + name)); // inhoud die pas bij het eerste openen in het scherm komt
  uiKaartTabsBegin(name, current); // een lang scherm met tabbladen: van buiten op het eerste
  if (name !== current && !(typeof BACK !== 'undefined' && BACK[current] === name)) { // van buiten: lange lijsten weer op de eerste pagina
    if (name === 'signalen' && typeof sn !== 'undefined') sn.maxF = null;
    if (name === 'betalen' && typeof bt !== 'undefined') bt.maxF = null;
    if (name === 'pakketten' && typeof pa !== 'undefined') pa.maxF = null;
    if (name === 'kluis' && typeof klTeken === 'function') klTeken.sleutel = null;
    if (current !== 'melden' && !(UI_PAG_HOUD[name] || []).includes(current)) (UI_PAG_SCHERM[name] || []).forEach(uiPagNul); // pagina's van lijsten weer bij 1 (uiPagDeel); terug uit Melden of een item houdt de pagina
  }
  if (typeof kbWeg === 'function') kbWeg(name); // Klembord delen: weg van het scherm (ook naar een slotscherm) = sessie stoppen
  if (typeof tsVoor === 'function' && tsVoor(name)) return; // extra ontgrendelen: eerst het slotscherm van die tool
  if (name === 'wachtwoordkluis' && current !== 'wachtwoordkluis' && wkManager()) return; // de tegel opent meteen de wachtwoordmanager
  if (name === 'authenticator' && current !== 'authenticator' && wkManager(true)) return; // idem, met alleen de eenmalige codes
  if(typeof cmNavigation==='function')cmNavigation(name);
  // Weg uit een automatisering die nog niet bewaard is (bijv. via een melding of snelkoppeling): als concept bewaren
  if (current === 'autoed' && name !== 'autoed' && typeof aeDirty === 'function' && aeDirty()) {
    store.set('autoDraft', { rule: aeRule, isNew: aeIsNew, t: Date.now(), left: true });
    aeRule = null; aeSnap = null;
  }
  if (current === 'erbook' && name !== 'erbook') erLeave(name);
  if (typeof erBook !== 'undefined') {
    if (!ER_SCREENS.includes(name) && ER_SCREENS.includes(current) && current !== 'erbook') erLeave(name);
    document.body.classList.toggle('er-reading', name === 'erbook');
  }
  if (typeof plIsOpen !== 'undefined' && plIsOpen) plClose(); // naar een ander scherm: de speler verkleint
  document.querySelectorAll('.screen').forEach(s=>s.classList.toggle('on', s.id==='s-'+name));
  schermKlaarStraks();
  if (Android.schermNu) Android.schermNu(name); // alleen voor het logboek als de weergave vastloopt
  const current_prev = current;
  if (current_prev==='idcopy' && name!=='idcopy') idCopyLeave();
  if (name==='idcopy') idCopyEnter();
  if ((name==='idcopy' || name==='setscherm') && typeof saRender === 'function') saRender(); // Schermafbeeldingen (26c)
  if (current_prev==='pdfcmp' && name!=='pdfcmp') cmpLeave(); // de te vergelijken bestanden weg uit de cache
  if (typeof pdfScr === 'function' && pdfScr(current_prev) && !pdfScr(name) && pdfIn && pdfIn.kluis && typeof Android.pdfKluisSluit === 'function') { Android.pdfKluisSluit(); pdfIn = {}; } // kluisdocument uit de bewerker
  if (name==='pdfcmp') enterPdfCmp();
  if (current_prev === 'aisetpers' && name !== 'aisetpers' && typeof aicLeavePers === 'function') aicLeavePers(); // concept niet kwijtraken
  if ((current_prev === 'home' || current_prev === 'search') && !jumpTo.busy) gsResetTool(name);
  if (name==='home') jumpStack.length = 0;
  if (name==='search' && gsQ) setTimeout(gsInput, 0); // terug van een treffer: opnieuw zoeken (er kan iets veranderd zijn)
  if (name==='search' && !gsQ) gsBronnen(); // waarin gezocht wordt (een tool kan intussen op slot zijn gegaan)
  closeSheet();
  if (name !== current_prev && typeof sigOpen === 'function' && sigOpen()) sigClose(); // getekend voor het vorige scherm
  current = name; window.scrollTo(0,0);
  if (current_prev==='podspotify' && name!=='podspotify') pspPause();
  if (name==='podspotify') enterPodSpotify();
  if (name==='podlijst' && typeof enterPodLijst === 'function') enterPodLijst();
  if (name==='ai') enterAi(); if (name==='aiset' || (typeof AI_SUBS !== 'undefined' && AI_SUBS.includes(name))) enterAiSet(); if (name==='aichats') enterAiChats(); if (name==='aizeggen') enterAiZeggen();
  if (current_prev==='ai' && name!=='ai' && typeof aiTalkStop === 'function') aiTalkStop(); // weg uit de assistent: het gesprek stopt
  if (current_prev==='ai' && name!=='ai' && typeof aiVoiceAbort === 'function') aiVoiceAbort();
  if (current_prev==='ai' && name!=='ai' && typeof aiSpeakStop === 'function') aiSpeakStop(); // weg uit de assistent: niet doorpraten
  // Focus op de titel van het scherm; een scherm kan een zichtbare titel aanwijzen (.titelfocus) als de kleine titel in de balk nog verborgen is
  if (current_prev !== name) setTimeout(() => { const h = document.querySelector('#s-' + name + ' .titelfocus') || document.querySelector('#s-' + name + ' h1'); if (h && !document.querySelector('#modal.on, #sigdlg.on, #voice.on, #ci-ans.on, #ci-rem.on, #lockscr.on, #toolslot.on, #sheet.on, #sleepdlg.on, #player.on')) h.focus({ preventScroll: true }); }, 0);
  if (typeof PS_SCHERMEN !== 'undefined' && PS_SCHERMEN.includes(name)) enterPodSet();
  if (name==='podskip') enterPodSkip();
  if (name==='podgelijk') psGelijkRender();
  if (typeof pcNewToon !== 'undefined' && tsTool(current_prev) === 'podcasts' && tsTool(name) !== 'podcasts') pcNewToon = pcContToon = 0; // weg uit Podcasts: Luisteren weer kort
  if (name==='podcasts') enterPodcasts(); else if (name!=='podcast' && typeof pcStopPoll === 'function') pcStopPoll();
  if (name==='redial') enterRedial(); else stopPoll();
  if (WA_SCR.includes(name)) enterWa(name); else stopWaPoll();
  if (name==='chats') enterChats();
  if (name==='tracks') enterTracks(); else stopTrackPoll();
  if (name==='sms') { if (current_prev !== 'smschat' && current_prev !== 'sms') uiPagNul('sms'); enterSms(); } else stopSmsPoll(); // terug uit een gesprek houdt de pagina
  if (name==='recorder') enterRecorder(); else stopRecorderPoll();
  if (name==='sleep') enterSleep(); else if (name==='sleepnight') enterSleepNight(); else if (typeof stopSleepPoll === 'function') stopSleepPoll();
  if (name==='sleepset') enterSleepSet();
  if (current_prev==='sleepnight' && name!=='sleepnight' && typeof Android.sleepStopPlay === 'function') { Android.sleepStopPlay(); slPlaying = ''; }
  if (name==='checkin') enterCheckin(); else if (name==='checkined') enterCheckinEd(); else if (name==='checkinq') enterCheckinQ(); else if (name==='checkincmp') enterCheckinCmp();
  if (name==='gebruik') enterGebruik(); else if (name==='gebruikset' || name==='gebruikontgr') enterGebruikSet();
  if (name==='models') enterModels(); else if (name==='spraak') enterSpraak(); else if (typeof mdLeave === 'function') mdLeave();
  if (name==='car' || name==='carset') enterCar();
  if (name==='apparaten' || name==='apdev' || name==='apset') enterAp(name); else if (typeof apLeave === 'function') apLeave();
  if (name!=='gebruik' && name!=='gebruikset' && name!=='gebruikontgr' && typeof gbLeave === 'function') gbLeave();
  if (typeof pdfScr === 'function' && pdfScr(name)) enterPdf(); // het PDF-overzicht en zijn taakschermen
  if (name==='formulieren') enterFormulieren();
  if (name!=='reisteken' && typeof rvLeave==='function' && (current_prev==='reisteken' || rvOnderweg(current_prev))) rvLeave(name, current_prev); // ook via ID-kopie of Stamgegevens weg
  if (name==='reisteken' && typeof enterReisteken==='function') enterReisteken(current_prev);
  if (typeof CM_SCR !== 'undefined' && CM_SCR.includes(name)) enterMasterdata(name, current_prev); // Stamgegevens: één zone van schermen
  if (name==='spotify') enterSpotify();
  if (typeof FA_SCHERMEN !== 'undefined' && FA_SCHERMEN && FA_SCHERMEN.includes(name) && !FA_FORMS.includes(name)) enterFacturen(current_prev);
  if (name==='ereader') enterEreader(current_prev);
  if (name==='erbook') erResume();
  if (name==='ercontents') erContents();
  if (name==='erset') erSettings();
  if (name==='nieuws') enterNieuws(current_prev); else if (name==='nieuwsart') nwArtRender(); else if (name==='nieuwsset') { if (current_prev !== 'nieuwsbron' && current_prev !== 'nieuwsset') uiTab('#nws-tabs', 'bron'); enterNieuwsSet(); } else if (name==='nieuwsbron') enterNieuwsBron();
  if ((name==='agenda' || name==='agafspraak' || name==='agaset' || name==='agsync') && typeof agEnter === 'function') agEnter(name);
  if (name.startsWith('cpap') || current_prev.startsWith('cpap')) cpEnter(name, current_prev);
  if (typeof btEnter === 'function') btEnter(name, current_prev);
  if (name === 'facbon' && typeof bonTeken === 'function') bonTeken(); // (zet het formulier ook in het scherm)
  else if (typeof bonCamOpen === 'function' && bonCamOpen()) bonCamDicht(); // de camera van Bonnetjes nooit onder een ander scherm
  if (name === 'facneg' && typeof faNegRender === 'function') faNegRender();
  if (name === 'facgeen' && typeof faGeenRender === 'function') faGeenRender();
  if (typeof BV_SCHERMEN !== 'undefined' && BV_SCHERMEN.includes(name)) bvEnter(name, current_prev); // Beveiligingscheck
  if (typeof dlEnter === 'function') dlEnter(name, current_prev); // Documentlezer
  if (typeof PA_SCHERMEN !== 'undefined' && PA_SCHERMEN.includes(name)) paEnter(name, current_prev); // Pakketten
  if (typeof bsEnter === 'function') bsEnter(name, current_prev); // Bestanden (en de keuze weg als je het verlaat)
  if (typeof MC_SCHERMEN !== 'undefined' && MC_SCHERMEN.includes(name)) mcEnter(name, current_prev); // MCP-koppelingen
  if (typeof kbEnter === 'function') kbEnter(name, current_prev); // Klembord delen (de sessie stopt als je het verlaat)
  if (typeof voEnter === 'function') voEnter(name, current_prev); // Veilig openen (en alles weg als je het verlaat)
  if (typeof fobEnter === 'function') fobEnter(name, current_prev); // Foto bewerken (en de bewerker sluit als je zijn scherm verlaat)
  if (typeof SN_SCHERMEN !== 'undefined' && SN_SCHERMEN.includes(name)) snEnter(name, current_prev); else if (current_prev==='snitem' && typeof sniAiStop === 'function') sniAiStop();
  if (name==='bank') enterBank(); else if (current_prev==='bank' && typeof bkVerlaat === 'function') bkVerlaat();
  if (name==='vpn') enterVpn();
  if (name==='loc') enterLoc();
  if (name.startsWith('wc') && typeof enterWc === 'function') enterWc(name, current_prev);
  if (current_prev==='vpnedit' && name!=='vpnedit') { const tt = $('#ve-text'); if (tt) tt.value = ''; } // privésleutel niet laten staan
  if (current_prev==='vpn' && name!=='vpn' && typeof vpScanOpen === 'function' && vpScanOpen()) vpScanClose();
  if (name === 'wachtwoordkluis') {
    const beschikbaar = typeof Android.bitwardenTestOpen === 'function';
    $('#wk-bitwarden').disabled = !beschikbaar;
    $('#wk-update').hidden = beschikbaar;
    const kanImporteren = typeof Android.keepassOpen === 'function';
    $('#wk-keepass').disabled = !kanImporteren;
    $('#wk-keepass-update').hidden = kanImporteren;
    const samen = typeof Android.wachtwoordenOpen === 'function';
    $('#wk-alles-blok').hidden = !samen;
  }
  if (name === 'authenticator') {
    const kan = typeof Android.authenticatorOpen === 'function';
    $('#auth-open').hidden = !kan;
    $('#auth-update').hidden = kan;
  }
  if (name==='kluis') enterKluis(); else if (current_prev === 'kluis' && typeof Android.kluisClose === 'function') { Android.kluisClose(); if (typeof klVergeet === 'function') klVergeet(); }
  if (name==='history') enterHistory(); else stopHistoryPoll();
  if (name==='calls') enterCalls(current_prev==='home'); else stopCallsPoll();
  if (current_prev==='note' && name!=='note') leaveNote();
  if (name==='notes') enterNotes(current_prev);
  if (name==='contacts') enterContacts();
  if (name==='transcripts') enterTranscripts(); else stopTrPoll();
  if (name==='radio') enterRadio(); else stopRdPoll();
  if (name==='settings' || ST_SUBS.includes(name)) enterSettings();
  if (name==='toepassingen' && typeof tpEnter === 'function') tpEnter();
  if (name==='setregioplek' && typeof rgpRender === 'function') rgpRender();
  if (name==='setregiotz' && typeof rgzRender === 'function') rgzRender();
  if (name === 'bkset' && current_prev !== 'bkset') uiTab('#bk-tabs', 'alg'); // van buiten: het eerste tabblad
  if (BK_SCR.includes(name)) enterBackup(); else stopBkPoll();
  if (name==='herstel') enterHerstel(); else if (current_prev==='herstel' && typeof hsLeave === 'function') hsLeave();
  if (name==='homeedit') { if (current_prev !== 'homeedit') heOpen(); else enterHomeEdit(); } else if (typeof heDragCancel === 'function') heDragCancel();
  if (name==='ralarm') enterAlarm();
  if (name==='radiogids' && typeof gdEnter === 'function') gdEnter();
  if (name==='selftest') enterSelfTest();
  if (name==='music') enterMusic(); else stopMuPoll();
  if (current_prev==='txd' && name!=='txd') leaveTrd();
  if (name==='cversions') enterVersions();
  if ((name==='contact' || name==='cversion') && typeof ctRegioNa === 'function') setTimeout(() => { if (current === name) ctRegioNa(name); }, 0); // na een andere klok of datumnotatie
  if (name==='info') { if (current_prev !== 'info') infoAllOn = false; if (current_prev !== 'github' && current_prev !== 'info') uiTab('#i-tabs', 'upd'); renderInfo(); }
  if (name==='github' && typeof ghEnter === 'function') ghEnter();
  if (name==='bezig' && typeof enterBezig === 'function') enterBezig(); // melding "Tools maakt iets af" (88-bezig.js)
  if (name==='auto') enterAuto();
  if (name==='autoed') enterAutoEd();
  if (typeof uiShown === 'function') uiShown(name);
  if (typeof tsNa === 'function') tsNa();
  if (name==='home') { refreshTile(); refreshTrackTile(); refreshCallsTile(); refreshNotesTile(); rdPollOnce(); bkPollOnce(); renderDash(); refreshAutoTile(); refreshPodTile(); refreshVpnTile(); refreshLocTile(); refreshCheckinTile(); }
  if (name==='home' && typeof updTryReload === 'function') setTimeout(() => updTryReload(false), 0);
}
/** Wachtwoordkluis (wens van Rene, 14-12-2026): de tegel opent meteen de wachtwoordmanager (eigen venster, met de
 * schermvergrendeling); importeren en bronnen zitten daarin onder Importeren. Het scherm s-wachtwoordkluis blijft alleen als
 * terugval: een oudere app (geeft nog geen true terug; daar staan KeePass en Bitwarden nog niet in de manager) en de
 * losse app van een oudere app (nu opent de losse app de manager zelf, zonder interface: ModuleHaak.losVenster). De Authenticator (23-12-2026) is hetzelfde venster met alleen de codes. */
function wkManager(auth){
  if (typeof (auth ? Android.authenticatorOpen : Android.wachtwoordenOpen) !== 'function') return false;
  const r = auth ? Android.authenticatorOpen(taalId() === 'en') : Android.wachtwoordenOpen(taalId() === 'en');
  return r === true && !(typeof SOLO !== 'undefined' && SOLO);
}
function authOpen(){ if (typeof Android.authenticatorOpen === 'function') Android.authenticatorOpen(taalId() === 'en'); }
const BACK = {authenticator:'home', bezig:'home', klembord:'home', klembordset:'klembord', bestanden:'home', bestandenprul:'bestanden', bestandenruimte:'bestanden', bestandenset:'bestanden', melden:'home', veiligopenen:'home', pakketten:'home', pakket:'pakketten', pakketset:'pakketten', doclezer:'home', veilig:'home', veiligitem:'veilig', veiligapps:'veilig', veilignet:'veilig', veiligzelf:'veilig', veiligset:'veilig', veiligdns:'veilig', veiligdnsapp:'veiligdns', veiliggebruik:'veilig', foto:'home', cpap:'home', cpapnacht:'cpap', ereader:'home', erbook:'ereader', ercontents:'erbook', erset:'erbook', nieuws:'home', nieuwsart:'nieuws', nieuwsset:'nieuws', nieuwsbron:'nieuwsset', agenda:'home', agafspraak:'agenda', agaset:'agenda', agsync:'agaset', signalen:'home', snitem:'signalen', snset:'signalen', snbron:'snset', masterdata:'home', cmedit:'masterdata', cmlog:'masterdata', cmwis:'masterdata', cmlijst:'masterdata', cmkaart:'masterdata', cmai:'masterdata',idcopy:'pdf', formulieren:'pdf', reisteken:'formulieren', pdfedit:'pdf', pdfimg:'pdf', pdfsplit:'pdf', pdffoto:'pdf', pdftext:'pdf', pdfmade:'pdf', pdfcmp:'pdf', bank:'home', betalen:'home', betaling:'betalen', betalenset:'betalen', facturen:'home', faclev:'facturen', facoverz:'facturen', facset:'facturen', facneg:'facset', facgeen:'facset', facopslag:'facset', fackopp:'facset', faclok:'facopslag', facgoogle:'fackopp', facec:'fackopp', facsmtp:'fackopp', facdos:'facturen', facstuk:'facdos', facaanl:'facturen', facontv:'facaanl', facbon:'facturen', models:'aiset', aisetmodel:'aiset', aisetmem:'aiset', aisetdata:'aiset', aisetanswer:'aiset', aisetpers:'aiset', aisetvoice:'aiset', aisetsearch:'aiset', aisetperf:'aiset', aisetpriv:'aiset', setnotif:'settings', setlook:'settings', setregio:'settings', setregioplek:'setregio', setregiotz:'setregio', setskin:'settings', setlock:'settings', setsolo:'settings', toepassingen:'settings', setslot:'settings', setscherm:'settings', setperm:'settings', setmusic:'settings', setkopp:'settings', mcp:'setkopp', mcpserver:'mcp', mcptool:'mcpserver', spraak:'settings', setcrash:'settings', setcrashdoel:'setcrash', setcrashlog:'setcrash', setcrashstat:'setcrash', setcrashdiag:'setcrash', setcrashrap:'setcrash', setcrashweg:'setcrash', github:'info', ai:'home', aiset:'ai', aichats:'ai', aizeggen:'ai', search:'home', redial:'home', wa:'home', wasel:'wa', waauto:'wa', warestore:'wa', info:'home', chats:'wa', chat:'chats', tracks:'home', track:'tracks', sms:'home', smschat:'sms', calls:'home', history:'home', recorder:'home', sleep:'home', sleepnight:'sleep', sleepset:'sleep', checkin:'home', checkined:'checkin', checkinq:'checkin', checkincmp:'checkin', gebruik:'home', gebruikset:'gebruik', gebruikontgr:'gebruikset', apparaten:'home', apdev:'apparaten', apset:'apparaten', car:'home', carset:'car', kluis:'home', wachtwoordkluis:'home', pdf:'home', podcasts:'home', podcast:'podcasts', podspotify:'podcasts', podlijst:'podcasts', podep:'podcasts', podset:'podcasts', podsetspelen:'podset', podsetreclame:'podset', podsetvolume:'podset', podsetavond:'podset', podsetdl:'podset', podsetabo:'podset', podsetweergave:'podset', podskip:'podcast', podgelijk:'podsetvolume', spotify:'home', vpn:'home', vpnedit:'vpn', loc:'home', wc:'home', wcplek:'wc', wcbewerk:'wcplek', wcdeel:'wcplek', wcset:'wc', wcbronnen:'wcset', wcbron:'wcbronnen', wceigen:'wcset', wcgedeeld:'wcset', notes:'home', note:'notes', contacts:'home', contact:'contacts', cversions:'contacts', cversion:'cversions', transcripts:'home', txd:'transcripts', radio:'home', music:'home', settings:'home', backup:'home', bkparts:'backup', bkset:'backup', bkrestore:'backup', bkmap:'backup', herstel:'home', homeedit:'home', ralarm:'radio', radiogids:'radio', selftest:'settings', auto:'home', autoed:'auto'};
/* Wat er bovenop het scherm ligt, één laag. 'lock' = de app mag sluiten. Zelfde volgorde voor de pijl en voor Start. */
function navSluit(){
  if (typeof sp !== 'undefined' && sp.settings && typeof spSettingsClose === 'function') { spSettingsClose(); return 'laag'; }
  if ($('#lockscr').classList.contains('on')) return 'lock';
  if (typeof tsTerug === 'function' && tsTerug()) return 'laag'; // een tool op slot: weg uit die tool (wat eronder ligt, is nog niet ontgrendeld)
  if (typeof cm !== 'undefined' && cm.picker) { cmClosePicker(); return 'laag'; }
  if (typeof fmq !== 'undefined' && fmq.open) { fmqClose(); return 'laag'; }
  if ($('#modal').classList.contains('on')) { closeModal(null); return 'laag'; }
  if ($('#sigdlg').classList.contains('on')) { sigClose(); return 'laag'; }
  if (typeof fbAan === 'function' && fbAan()) { fbAnnuleer(); return 'laag'; }
  if (typeof gbBack === 'function' && gbBack()) return 'laag';
  if (typeof aiTalkBack === 'function' && aiTalkBack()) return 'laag'; // eerst het gesprek met de assistent stoppen
  if ($('#voice') && $('#voice').classList.contains('on')) { voiceClose(); return 'laag'; }
  if ($('#ci-ans') && $('#ci-ans').classList.contains('on')) { ciAnsClose(); return 'laag'; }
  if ($('#ci-rem') && $('#ci-rem').classList.contains('on')) { ciRemClose(); return 'laag'; }
  if ($('#sleepdlg').classList.contains('on')) { sleepClose(); return 'laag'; }
  if ($('#vp-scan') && $('#vp-scan').classList.contains('on')) { vpScanClose(); return 'laag'; }
  if (typeof kbCamOpen === 'function' && kbCamOpen()) { kbCamDicht(); return 'laag'; }
  if (typeof ksCamOpen === 'function' && ksCamOpen()) { ksCamDicht(); return 'laag'; }
  if (typeof bonCamOpen === 'function' && bonCamOpen()) { bonCamDicht(); return 'laag'; }
  if ($('#sheet').classList.contains('on')) { closeSheet(); return 'laag'; }
  if ($('#er-image').classList.contains('on')) { erImageClose(); return 'laag'; }
  if (typeof erPanelBack === 'function' && erPanelBack()) return 'laag'; // e-reader: eerst het paneel (leesweergave, voorlezen)
  if (current === 'erbook' && typeof erLinks !== 'undefined' && erLinks.length && typeof erLinkBack === 'function' && erLinkBack()) return 'laag';
  if (typeof piTerug === 'function' && piTerug()) return 'laag'; // speler indelen: klaar
  if (typeof plIsOpen !== 'undefined' && plIsOpen) { plClose(); return 'laag'; }
  return '';
}
/* Het begin van deze app: het startscherm van Tools, of het eerste scherm van een losse app. */
function navThuisVan(name){
  if (typeof SOLO !== 'undefined' && SOLO) {
    let n = name;
    for (let i = 0; i < 16 && n; i++) {
      if (typeof soloRoot === 'function' && soloRoot(n)) return n;
      const p = BACK[n];
      if (!p || (typeof soloOk === 'function' && !soloOk(p))) break;
      n = p;
    }
    if (typeof soloRoot === 'function' && n && soloRoot(n)) return n;
    return (typeof SOLO_ROOT === 'string' && SOLO_ROOT) || SOLO;
  }
  return 'home';
}
/* Eén stap terug, zoals de pijl (een sprong telt, en een losse app slaat een scherm van een andere tool over). */
function navStap(name){
  if (typeof jumpStack !== 'undefined' && jumpStack.length && jumpStack[jumpStack.length - 1].to === name) return jumpStack[jumpStack.length - 1].from;
  let d = BACK[name] || (name === 'home' ? '' : 'home');
  if (d && typeof soloOk === 'function' && !soloOk(d)) d = navThuisVan(name);
  return d;
}
function navTab(name){
  if (typeof SOLO !== 'undefined' && SOLO) return false;
  const tabs = (typeof TABS !== 'undefined' && TABS) || ['home', 'search', 'ai', 'backup', 'settings'];
  return tabs.includes(name) && (typeof TAB_BEGIN === 'undefined' || TAB_BEGIN.includes(name));
}
/* Start tonen als één stap terug nog niet het begin van deze app is. */
function navThuisZicht(name){
  name = name || current;
  if (!name || navTab(name)) return false;
  if (typeof SOLO !== 'undefined' && SOLO && typeof soloRoot === 'function' && soloRoot(name)) return false;
  const thuis = navThuisVan(name);
  if (!thuis || thuis === name) return false;
  return navStap(name) !== thuis;
}
function navGa(){
  const dest = navThuisVan(current);
  jumpStack.length = 0;
  if (dest && dest !== current) show(dest);
}
/* Meteen naar het begin. Een laag gaat eerst dicht; niet-bewaarde wijzigingen vragen we, net als bij de pijl. */
function navHome(){
  const s = navSluit();
  if (s === 'lock') return false;
  if (s) return true;
  if (current === 'autoed' && typeof aeDirty === 'function' && aeDirty()) {
    askChoice('Wijzigingen opslaan?', 'Je hebt deze automatisering aangepast.', 'Opslaan', 'Weggooien', () => aeSave(() => navGa()), () => { aeRule = null; aeSnap = null; store.set('autoDraft', null); navGa(); });
    return true;
  }
  if (current === 'cmedit' && typeof cm !== 'undefined') {
    if (cm.mutating) return true;
    const weg = () => { cm.dirty = false; cm.editorEpoch++; navGa(); };
    if (cm.dirty) { askConfirm('Bewerking sluiten?', 'Niet-bewaarde wijzigingen gaan verloren.', 'Sluiten', weg); return true; }
    weg();
    return true;
  }
  if (current === 'checkined' && typeof cedDirty === 'function' && cedDirty()) {
    askChoice('Wijzigingen bewaren?', 'Je hebt deze vraag aangepast.', 'Bewaren', 'Weggooien', () => { cedNaar = navGa; cedSave(); }, () => { cedQ = null; cedSnap = ''; navGa(); });
    return true;
  }
  if (current === 'formulieren' && typeof fm !== 'undefined' && fm.view === 'stap') {
    if (fm.busy) return true;
    if (typeof fmConceptVanzelf === 'function') fmConceptVanzelf();
  }
  if (current === 'herstel' && typeof hsBack === 'function' && !(jumpStack.length && jumpStack[jumpStack.length - 1].to === 'herstel')) {
    const welkom = $('#hs-welkom');
    try { if (welkom && welkom.style.display !== 'none' && hsState().pending && hsBack()) return true; } catch (e) {}
  }
  navGa();
  return true;
}
window.goBack = function(){
  // Eerst wat bovenop ligt: slotscherm (dan de app verlaten), dialoog, menu
  const s = navSluit();
  if (s === 'lock') return false;
  if (s) return true;
  if (current === 'kluis' && typeof klKaartTerug === 'function' && klKaartTerug()) return true; // kluis: eerst de documentkaart dicht, dan een map omhoog
  if (current === 'autoed' && typeof aeDirty === 'function' && aeDirty()) {
    askChoice('Wijzigingen opslaan?', 'Je hebt deze automatisering aangepast.', 'Opslaan', 'Weggooien', () => aeSave(), () => { aeRule = null; aeSnap = null; store.set('autoDraft', null); show('auto'); });
    return true;
  }
  if (current === 'reisteken' && typeof rvTerug === 'function' && rvTerug()) return true; // Ontvangen reisverzoek: eerst terug naar de lijst
  if (current === 'idcopy' && typeof idCopyStapTerug === 'function' && idCopyStapTerug()) return true; // ID-kopie: eerst een stap terug (Controleren → Watermerk → Afschermen)
  if (current === 'doclezer' && typeof dlVolTerug === 'function' && dlVolTerug()) return true; // Documentlezer: eerst uit volledig scherm
  if (current === 'bestandenruimte' && typeof bsrTerug === 'function' && bsrTerug()) return true; // Ruimte vrijmaken: eerst de keuze weg, dan uit de map
  if (current === 'bestanden' && typeof bsTerug === 'function' && bsTerug()) return true; // Bestanden: eerst de keuze weg, dan een map omhoog
  if (current === 'doclezer' && typeof dlTerug === 'function' && dlTerug()) return true; // Documentlezer: eerst uit een bestand uit een zip of e-mail
  if (current === 'cmedit' && typeof cmEditBack === 'function' && cmEditBack()) return true; // eerst vragen bij niet-bewaarde wijzigingen
  if (typeof cmBack === 'function' && cmBack()) return true; // Stamgegevens: lijsten en visitekaartjes een stap terug
  if (current === 'checkined' && typeof cedDirty === 'function' && cedDirty()) {
    askChoice('Wijzigingen bewaren?', 'Je hebt deze vraag aangepast.', 'Bewaren', 'Weggooien', () => cedSave(), () => cedCancel());
    return true;
  }
  // Na een sprong: terug naar waar je vandaan kwam, maar alleen vanaf het scherm waar je naartoe sprong
  // (ben je binnen de tool verder gegaan, dan eerst gewoon terug binnen de tool).
  if (current === 'formulieren' && typeof fmTerugNaarStart === 'function' && fmTerugNaarStart()) return true;
  if (jumpStack.length && jumpStack[jumpStack.length - 1].to === current) { show(jumpStack.pop().from); return true; }
  if (current === 'herstel' && typeof hsBack === 'function' && hsBack()) return true;
  if (current !== 'home') {
    let dest = BACK[current] || 'home';
    if (typeof soloOk === 'function' && !soloOk(dest)) dest = navThuisVan(current);
    if (dest && dest !== current) show(dest);
    return true;
  }
  return false;
};
/* Sprongen tussen tools (oproep → contact → oproepen): terug gaat naar waar je vandaan kwam. */
const jumpStack = [];
function jumpTo(name, open){ const from = current; jumpTo.busy = true; try { if (open) open(); else show(name); } finally { jumpTo.busy = false; } if (current !== from) jumpStack.push({ from, to: current }); }
window.openTool = function(n){
  if (typeof tpOpenUit === 'function' && tpOpenUit(n)) return; // een toepassing die uit staat: eerst de vraag om hem aan te zetten
  if (n === 'share') { noteFromShare(); return; }
  if (n === 'skin') { Android.homeOpen(); return; }
  if (n === 'auto-rec') { autoRecBack(); return; }
  if (n === 'player') { if (SOLO === 'player') show('radio'); rdPollOnce(true); pcPoll(false); if (plModel()) plOpen(); else show('radio'); return; }
  if (n === 'auto') { store.set('autoDraft', null); if (current !== 'autoed') show('auto'); return; }
  if (n === 'ai-spreek') { aiOpdracht(); return; } // Opdracht geven: de assistent met de microfoon aan (61b-opdracht-geven.js)
  if (n === 'music-now') { show('music'); if (!$('#lockscr').classList.contains('on')) setTimeout(() => { const st = rdJson(Android.musicState(), {}); if (current === 'music' && !$('#lockscr').classList.contains('on') && st.state !== 'recording' && st.state !== 'sending') muToggle(); }, 400); return; }
  if (typeof n === 'string' && n.startsWith('note:')) { show('notes'); openNote(n.slice(5)); return; }
  if (typeof n === 'string' && n.startsWith('checkin')) { ciOpenFrom(n); return; }
  if (n === 'pdf-share') { pdfShared(); return; }
  if (n === 'pakketten') { show('pakketten'); if (typeof paDeel === 'function') tsDaarna('pakketten', () => paDeel()); return; } // Delen → Pakket volgen
  if (n === 'veiligdns') { show('veilig'); tsDaarna('veilig', () => show('veiligdns')); return; } // melding van de Servercontrole
  if (n === 'klembord-ww') { show('klembord'); if (typeof kbKlaarToon === 'function') tsDaarna('klembord', () => kbKlaarToon()); return; } // Naar de browser sturen uit de wachtwoordmanager
  if (n === 'klembord-link') { show('klembord'); if (typeof kbLink === 'function') tsDaarna('klembord', () => kbLink()); return; } // de QR-code van de pagina met de gewone camera
  if (n === 'veiligopenen') { show('veiligopenen'); if (typeof voDeel === 'function') tsDaarna('veiligopenen', () => voDeel()); return; } // Delen → Veilig openen
  if (n === 'doclezer') { show('doclezer'); if (typeof dlLaad === 'function') tsDaarna('doclezer', () => dlLaad()); return; } // Openen met → Documentlezer
  // Een e-boek uit de losse app Documentlezer (Openen met): de e-reader met dat boek
  if (typeof n === 'string' && n.startsWith('ereader:') && /^[\w-]{1,64}$/.test(n.slice(8))) { show('ereader'); tsDaarna('ereader', () => { if (typeof erOpen === 'function') erOpen(n.slice(8)); }); return; }
  // E-reader (ook de voorleesmelding) terwijl er een boek wordt voorgelezen: naar dat boek
  if (n === 'ereader' && typeof spSync === 'function') spSync(); // koude start vanuit de melding: eerst de lopende sessie kennen
  if (n === 'ereader' && typeof erSpeakNow === 'function' && erSpeakNow()) { erSpeakOpen(); return; }
  if (typeof n === 'string' && n.startsWith('facturen-meekijken:')) { show('facturen'); tsDaarna('facturen', () => setTimeout(() => askConfirm('Inloggen nodig', 'De app kon niet vanzelf inloggen. Kijk mee om zelf in te loggen; daarna gaat de app verder.', 'Meekijken', () => faNu(n.slice(19), true)), 400)); return; }
  if (n === 'bkmap') { show('backup'); jumpTo('bkmap'); return; }
  if (n === 'bezig') { show('bezig'); return; } // melding "Tools maakt iets af": wat Tools nu afmaakt (88-bezig.js)
  // Melding van Signalen: naar dat bericht, of naar de bron die niet meer werkt (na het slot van de tool, als dat aan staat)
  if (n === 'agenda-sync') { show('agenda'); tsDaarna('agenda', () => { show('agaset'); show('agsync'); }); return; } // melding van Agenda synchroniseren
  if (typeof n === 'string' && n.startsWith('signalen:')) { show('signalen'); tsDaarna('signalen', () => { snLaad(); if (snItem(n.slice(9))) snOpen(n.slice(9)); }); return; }
  // Melding van Podcasts: een nieuwe aflevering van een podcast die je volgt (46g-podcast-eigen.js)
  if (typeof n === 'string' && n.startsWith('podcast-nieuw:')) { show('podcasts'); tsDaarna('podcasts', () => { if (typeof pcNieuwOpen === 'function') pcNieuwOpen(n.slice(14)); }); return; }
  if (typeof n === 'string' && n.startsWith('signalen-bron:')) { show('signalen'); tsDaarna('signalen', () => { snLaad(); show('snset'); snBronOpen(n.slice(14)); }); return; }
  // Nieuwe tools openen vanzelf via het register; systeembestemmingen blijven expliciet.
  if ((Object.prototype.hasOwnProperty.call(TOOLS, n) || ['settings', 'herstel', 'selftest', 'models'].includes(n)) && document.getElementById('s-' + n)) show(n);
};
window.onResumeApp = function(){ appPaused = false; if (current === 'doclezer' && typeof dlNaTerug === 'function') dlNaTerug(); if (typeof applyTheme === 'function') applyTheme(); if (typeof plTick === 'function') { plTick(); plZachtVooraf(); } if (current==='car' || current==='carset') enterCar(); if (current==='kluis') klRender(); if (typeof pdfScr === 'function' && pdfScr(current)) pdfResume(); if (current==='podcasts') pcPoll(true); if (current==='podspotify') enterPodSpotify(); if (current==='podlijst') enterPodLijst(); if (current==='spotify') spRender(); if (typeof FA_SCHERMEN !== 'undefined' && FA_SCHERMEN && FA_SCHERMEN.includes(current) && !FA_FORMS.includes(current)) faRender(); if (current==='bank') enterBank(); if (current==='nieuws') nwResume(); if (current==='vpn') vpRender(); if (current==='loc') lcRender(); if (typeof wcResume === 'function') wcResume(); uncache('smsInfo'); uncache('waInfo'); if (current==='sms') enterSms(); if (current==='recorder') loadRecorder(); if (current==='sleep') enterSleep(); if (current==='sleepnight') enterSleepNight(); if (current==='sleepset') enterSleepSet(); if (current==='checkin') enterCheckin(); if (current==='checkinq') ciqLoad(); if (current==='checkincmp') cicRender(); if (current==='gebruik') enterGebruik(); if (current==='gebruikset' || current==='gebruikontgr') enterGebruikSet(); if (current==='home') refreshCheckinTile(); if (current==='history') loadHistory(); if (current==='redial'){ renderPerms(); pollOnce(); } if (WA_SCR.includes(current)) renderWa(current === 'wa' || current === 'wasel'); if (current==='chats') { waInfoC = waInfo(); renderReadable(); } if (current==='tracks') enterTracks(); if (current==='contacts') enterContacts(); if (current==='transcripts') enterTranscripts(); if (stOn()) enterSettings(); if (current==='home') renderDash(); if (current==='auto') enterAuto(); if ((!SOLO || SOLO === 'auto') && (current==='autoed' || store.get('autoDraft', null))) autoDraftBack(); if (current==='models') mdResumed(); else if (current==='spraak' && typeof enterSpraak === 'function') enterSpraak(); if (current==='selftest' && sfRecheck) { sfRecheck = false; if (!$('#sf-run').disabled) sfRun(); } if (current==='contact') { Android.contactsSnapshot(); ctRenderDetail(); } refreshTile(); refreshWaTile(); refreshTrackTile(); };

