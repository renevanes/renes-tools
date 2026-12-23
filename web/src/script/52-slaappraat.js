/* ---------- Slaappraat: 's nachts zuinig luisteren, alleen bewaren wat er te horen is, daarna uitschrijven ---------- */
let slSt = {}, slPollT = null, slNightCur = null, slNightId = '', slFilterV = 'praten', slPlaying = '', slFocusClip = '';
const SL_SENS_NOTE = { '1': 'Pakt ook zacht gemompel op (en dus vaker een geluidje).', '2': 'Gewoon praten in je slaap.', '3': 'Alleen duidelijk en hardop praten.' };

/* Alleen vervangen als er echt iets anders staat: dan blijft een tik of de focus van TalkBack gewoon werken */
function slHtml(el, html){ if (el && el._h !== html) { el.innerHTML = html; el._h = html; } }
function slLoad(){ slSt = rdJson(Android.sleepState(), {}); return slSt; }
function enterSleep(){ slBkLoad(); slLoad(); slRender(); slPoll(); }
/* Gaat Slaappraat mee in Alles back-uppen (zelf aan te zetten, met of zonder geluid)? Eén keer per keer openen,
 * niet bij elke tik van het pollen: de volledige stand rekent ook de grootte uit. */
let slBk = { on: false, audio: false };
function slBkLoad(){ try { const b = typeof bkState === 'function' ? bkState(true) : {}; slBk = { on: (b.parts || {}).sleep === true, audio: !!b.sleepAudio }; } catch (e) { slBk = { on: false, audio: false }; } }
/* Een spraakmodel downloaden: bij Gesprekken uitschrijven (kaart Spraakmodel); terug komt weer hier */
function slModelDownload(){
  jumpTo('transcripts');
  setTimeout(() => { const c = $('#tx-setup'); if (c && c.offsetParent) { c.scrollIntoView({ block: 'start', behavior: 'smooth' }); c.classList.add('setflash'); setTimeout(() => c.classList.remove('setflash'), 1800); } }, 150);
}
function stopSleepPoll(){ clearTimeout(slPollT); slPollT = null; }
/* Zolang het scherm open is: elke seconde (tijdens luisteren voor de meter), anders niet */
function slPoll(){
  stopSleepPoll();
  if (current !== 'sleep' && current !== 'sleepnight') return;
  if (!slSt.phase) return;
  slPollT = setTimeout(() => { slLoad(); if (current === 'sleep') slRender(); else if (current === 'sleepnight' && slNightId) slnLoad(slNightId); slPoll(); }, 1000);
}
window.onSleep = function(o){
  o = o || {};
  if (o.played) { slPlaying = ''; if (current === 'sleepnight') slnRender(); return; }
  slLoad();
  if (current === 'sleep') slRender();
  if (current === 'sleepnight' && slNightId) slnLoad(slNightId);
};

function slTime(ms){ return ms ? fmtTime(ms, { hour: '2-digit', minute: '2-digit' }) : ''; }
/* "Nacht van do 23 op vr 24 okt" (gestart voor 12 uur 's middags: die nacht zelf) */
function slNightName(ms){
  // De dag in de app-zone; als kalenderdatum getoond (verschuift niet)
  const day = rgDayKey(ms), a = rgParts(ms).hh < 12 ? rgDayAdd(day, -1) : day, b = rgDayAdd(a, 1);
  const f = x => fmtDate(x, { weekday: 'short', day: 'numeric' });
  return t('Nacht van {van} op {op}', { van: f(a), op: f(b) + ' ' + fmtDate(b, { month: 'short' }) });
}
function slDur(ms){ const m = Math.round(ms / 60000); return m < 60 ? m + ' min' : Math.floor(m / 60) + ' u ' + (m % 60) + ' min'; }

function slRender(){
  const s = slSt, set = s.set || {}, st = $('#sl-status'), btn = $('#sl-btn'), meter = $('#sl-meter');
  if (!st) return;
  if (s.phase === 'luistert' && (s.live || {}).fin) {
    // Net gestopt: de microfoon is dicht, het meteen uitschrijven stopt (kan even duren)
    slHtml(st, '<div class="sl-live"><b>Afronden</b>…</div><p class="note">' + esc(s.heard ? tn(s.heard, '{n} keer iets gehoord', '{n} keer iets gehoord') : t('Niets gehoord')) + '</p>' + slLiveHtml(s));
    btn.textContent = 'Stoppen'; btn.classList.add('ghost'); meter.style.display = 'none';
  } else if (s.phase === 'luistert') {
    slHtml(st, '<div class="sl-live"><span class="sl-dot" aria-hidden="true"></span>' + t('<b>Luistert</b> sinds {tijd}', { tijd: esc(slTime(s.since)) }) + '</div><p class="note">' +
      esc((s.heard ? tn(s.heard, '{n} keer iets gehoord', '{n} keer iets gehoord') : t('Nog niets gehoord')) + (s.stopAt ? ' · ' + t('stopt om {tijd}', { tijd: slTime(s.stopAt) }) : '')) + '</p>' + slLiveHtml(s));
    btn.textContent = 'Stoppen'; btn.classList.add('ghost');
    meter.style.display = '';
    // Meter: -70 dB (stil) … -20 dB (hard)
    const pct = v => Math.max(0, Math.min(100, (v + 70) * 2));
    $('#sl-meter-bar').style.width = pct(s.level) + '%';
    $('#sl-meter-floor').style.left = pct(s.floor) + '%';
  } else if (s.phase === 'proef') {
    const left = Math.ceil((s.probeLeft || 0) / 1000);
    // Het aftellen staat buiten de voorleesregio (anders leest TalkBack elke seconde voor); de uitkomst wel
    slHtml(st, '<span class="sr-only">Proef van 30 seconden loopt</span><div aria-hidden="true"><div class="sl-live"><span class="sl-dot"></span><b>' + t('Proef') + '</b>' + esc(t(': praat eens zoals je in je slaap zou doen · nog {n} s', { n: left })) + '</div>' +
      '<p class="note sl-probe' + (s.hearing ? ' on' : '') + '">' + t(s.hearing ? 'Hoort nu iets' : 'Stil') + ' · ' + tn(s.probeHits || 0, '{n} keer opgepikt', '{n} keer opgepikt') + '</p></div>');
    btn.textContent = 'Stoppen'; btn.classList.add('ghost');
    meter.style.display = '';
    const pct = v => Math.max(0, Math.min(100, (v + 70) * 2));
    $('#sl-meter-bar').style.width = pct(s.level) + '%';
    $('#sl-meter-floor').style.left = pct(s.floor) + '%';
  } else if (s.phase === 'uitschrijven') {
    slHtml(st, '<div class="sl-live"><b>' + t('Uitschrijven') + '</b>' + esc(t('… {klaar} van {totaal}', { klaar: s.txDone || 0, totaal: s.txTotal || 0 })) + '</div><p class="note">Op je telefoon, met het spraakmodel van Gesprekken uitschrijven. Tik je op luisteren, dan stopt dit; de rest kun je later bij de nacht uitschrijven.</p>');
    btn.textContent = 'Opnieuw beginnen met luisteren'; btn.classList.remove('ghost'); meter.style.display = 'none';
  } else {
    slHtml(st, s.message ? '<p class="note sl-msg">' + esc(s.message) + '</p>' : '');
    btn.textContent = 'Begin met luisteren'; btn.classList.remove('ghost'); meter.style.display = 'none';
  }
  $('#sl-probe').style.display = s.phase ? 'none' : '';
  // Wat er bewaard wordt en waar (zichtbaar: privacy), en of er een spraakmodel is
  const termijn = slKeepName(set.keep);
  $('#sl-note').textContent = !slBk.on ? t('Bewaart alleen wat er te horen is, op je telefoon (niet in backups); na {termijn} gaat het vanzelf weg. Slaapt er iemand naast je, zeg het dan even.', { termijn })
    : slBk.audio ? t('Bewaart alleen wat er te horen is, op je telefoon; na {termijn} gaat het hier vanzelf weg. Tekst en geluid gaan ook mee in Alles back-uppen; die kopieën blijven bewaard. Slaapt er iemand naast je, zeg het dan even.', { termijn })
    : t('Bewaart alleen wat er te horen is, op je telefoon; na {termijn} gaat het hier vanzelf weg. De tekst gaat ook mee in Alles back-uppen; die kopieën blijven bewaard. Slaapt er iemand naast je, zeg het dan even.', { termijn });
  $('#sl-model-hint').style.display = set.transcribe !== false && !s.model && !s.phase ? 'flex' : 'none';
  // Accu: gemiddeld per uur in nachten zonder lader
  const bh = (s.nights || []).map(n => slBatPerHour(n)).filter(v => v >= 0);
  $('#sl-bat').textContent = bh.length ? tn(bh.length, 'Zonder lader kostte Slaappraat gemiddeld {pct}% accu per uur ({n} nacht).', 'Zonder lader kostte Slaappraat gemiddeld {pct}% accu per uur ({n} nachten).', { pct: fmtNum(bh.reduce((a, b) => a + b, 0) / bh.length, 1) }) : '';
  $('#sl-bat').style.display = bh.length ? '' : 'none';
  $('#sl-stopbat').textContent = String(set.stopBat || 15);
  // Hoeveel ruimte Slaappraat inneemt
  const tot = s.bytes || 0;
  $('#sl-size').textContent = (s.nights || []).length ? tn(s.nights.length, 'Slaappraat gebruikt {grootte} op je telefoon ({n} nacht).', 'Slaappraat gebruikt {grootte} op je telefoon ({n} nachten).', { grootte: fmtB(tot) }) : '';
  // Nachten
  const ns = s.nights || [];
  slHtml($('#sl-nights'), ns.map((n, i) => {
    const live = n.id === s.night && s.phase, l = s.live || {}, lt = live && s.phase === 'luistert' && (l.talk || l.noise);
    const first = live && s.phase === 'luistert' ? l.text || '' : n.first;
    const sum = (live ? (s.phase === 'luistert' ? t('Bezig…') + (lt ? ' · ' + slLiveLine(l) : '') : t('Uitschrijven…')) : (n.talk ? tn(n.talk, '{n} keer gepraat', '{n} keer gepraat') : n.open ? tn(n.open, '{n} keer iets gehoord', '{n} keer iets gehoord') : t('Niets gezegd')) + (n.noise ? ' · ' + tn(n.noise, '{n} geluid', '{n} geluiden') : '') + (n.end ? ' · ' + slDur(n.end - n.start) : '')) +
      (n.bytes > 65536 ? ' · ' + fmtB(n.bytes) : '');
    return '<button class="strow" onclick="slOpen(' + i + ')"><span class="stic">' + uiIcon('moon') + '</span><span class="sttxt"><b>' + esc(slNightName(n.start)) + '</b><small>' + esc(sum) + '</small>' +
      (first ? '<small class="sl-first">"' + esc(first) + '"</small>' : '') + '</span><span class="ui-icon stchev" data-icon="chevron-right" aria-hidden="true"></span></button>';
  }).join('') || uiEmpty('moon', t('Nog geen nachten. Tik vanavond op Begin met luisteren.')));
}
function slKeepName(k){ k = +k || 14; return t(k === 7 ? '1 week' : k === 30 ? '30 dagen' : '2 weken'); }

/* Meteen uitschrijven terwijl hij luistert: wat er al uitgeschreven is, het laatste wat je zei, en waarom het wacht */
function slDirectOn(s){ const set = s.set || {}; return set.transcribe !== false && set.direct !== false && !!s.model; }
function slLiveLine(l){ return (l.talk ? tn(l.talk, '{n} keer gepraat', '{n} keer gepraat') : t('Nog niets gezegd')) + (l.noise ? ' · ' + tn(l.noise, '{n} geluid', '{n} geluiden') : ''); }
function slLiveHtml(s){
  if (!slDirectOn(s)) return '';
  const l = s.live || {};
  if (!l.talk && !l.noise && !l.open && !l.wait) return '';
  return '<p class="note sl-livetx">' + esc(slLiveLine(l) + (l.open ? ' · ' + t('{n} nog uit te schrijven', { n: l.open }) : '') + (l.busy ? ' · ' + t('bezig…') : '')) + '</p>' +
    (l.text ? '<p class="sl-first sl-lasttx">' + esc(slTime(l.at)) + ': "' + esc(l.text) + '"</p>' : '') +
    (l.wait ? '<p class="note sl-wait">' + esc(t('Meteen uitschrijven wacht: {reden}. Wat overblijft wordt na het luisteren uitgeschreven.', { reden: t(l.wait) })) + '</p>' : '');
}

/* Accuverbruik per uur van een nacht zonder lader, of -1 (zoals SleepTalk.batPerHour) */
function slBatPerHour(n){
  if (!n || n.charged || n.batStart < 0 || n.batEnd < 0 || !n.end || n.end <= n.start || n.batEnd > n.batStart) return -1;
  const h = (n.end - n.start) / 3600000; return h < 0.5 ? -1 : (n.batStart - n.batEnd) / h;
}
function slProbe(){
  const e = Android.sleepProbe();
  if (e === 'mic') { Android.permRequest('mic'); toast('Geef de app toegang tot de microfoon en tik dan opnieuw'); return; }
  if (e === 'notif') { Android.permRequest('notif'); toast('Sta meldingen toe en tik dan opnieuw'); return; }
  if (e) { toast(e); return; }
  slLoad(); slRender(); slPoll();
}
function slRemToggle(){
  const on = !!(slSt.set || {}).remindAt;
  if (!on && slSt.notifOk === false) { Android.permRequest('notif'); toast('Sta meldingen toe en tik dan opnieuw'); return; }
  slSet('remindAt', on ? '' : (($('#sl-rem') || {}).value || '22:30')); // het scherm is misschien nog niet geopend (ui-later)
  if (!on) toast(t('Elke avond een herinnering om {tijd}', { tijd: fmtHm((slSt.set || {}).remindAt || '22:30') }));
}
function slSetRem(){ const v = $('#sl-rem').value; if (v) slSet('remindAt', v); }
function slToggle(){
  if (slSt.phase === 'proef') { Android.sleepStop(); setTimeout(() => { slLoad(); slRender(); slPoll(); }, 400); return; }
  if (slSt.phase === 'luistert') { Android.sleepStop(); toast('Stoppen…'); setTimeout(() => { slLoad(); slRender(); slPoll(); }, 600); return; }
  const e = Android.sleepStart();
  if (e === 'mic') { Android.permRequest('mic'); toast('Geef de app toegang tot de microfoon en tik dan opnieuw'); return; }
  if (e === 'notif') { Android.permRequest('notif'); toast('Sta meldingen toe (je ziet dan dat hij luistert) en tik dan opnieuw'); return; }
  if (e) { toast(e); return; }
  toast('Slaappraat luistert. Welterusten!');
  setTimeout(() => { slLoad(); slRender(); slPoll(); }, 500);
}
function slSet(name, v){ const e = Android.sleepSet(name, String(v)); if (e) { toast(e); return; } slLoad(); if (current === 'sleepset') slsRender(); else slRender(); }
function slSwitch(name){ const set = slSt.set || {}; const now = name === 'transcribe' || name === 'quiet' || name === 'direct' || name === 'keepNoise' ? set[name] !== false : !!set[name]; slSet(name, !now ? 'true' : 'false'); }
function slSetStop(){ const v = $('#sl-stop').value; if (v) slSet('stopAt', v); }
function slStopToggle(){ const on = !!(slSt.set || {}).stopAt; slSet('stopAt', on ? '' : (($('#sl-stop') || {}).value || '07:30')); }

/* ---------- één nacht ---------- */
function slOpen(i){ const n = (slSt.nights || [])[i]; if (!n) return; slNightId = n.id; show('sleepnight'); }
function enterSleepNight(){ slLoad(); slnLoad(slNightId); slPoll(); }
function slnLoad(id){ slNightCur = rdJson(Android.sleepNight(id), null); slnRender(); }
function slnFilter(v){ slFilterV = v; slnRender(); }
function slnRender(){
  const n = slNightCur;
  if (!n) { slHtml($('#sln-list'), '<p class="note">Deze nacht is er niet meer.</p>'); $('#sln-sum').textContent = ''; slHtml($('#sln-tx'), ''); return; }
  $('#sln-title').textContent = slNightName(n.start).replace(/^(Nacht van|Night of) /, '');
  const clips = n.clips || [], live = (slSt.phase === 'luistert' || slSt.phase === 'uitschrijven') && slSt.night === n.id;
  const talk = clips.filter(k => k.done && k.kind === 'praten'), open = clips.filter(k => !k.done);
  const noise = clips.filter(k => k.done && k.kind === 'geluid').length;
  $('#sln-sum').textContent = slTime(n.start) + ' – ' + (n.end ? slTime(n.end) : t('nu')) + (n.reason && n.end ? ' · ' + t(n.reason) : '') + ' · ' +
    (talk.length ? tn(talk.length, '{n} keer gepraat', '{n} keer gepraat') : t('niets gezegd')) + (noise ? ' · ' + tn(noise, '{n} keer geluid', '{n} keer geluid') : '') +
    (n.batStart >= 0 && n.batEnd >= 0 && n.end ? ' · ' + t('accu {van}% → {tot}%', { van: n.batStart, tot: n.batEnd }) + (n.charged ? ' ' + t('(aan de lader)') : '') : '');
  // Nog uit te schrijven
  const canTx = open.some(k => k.audio) && !live;
  slHtml($('#sln-tx'), live ? '<p class="note">' + (slSt.phase === 'luistert' ? t(slDirectOn(slSt) ? 'Luistert nog. Wat je zegt, verschijnt hier zodra het uitgeschreven is.' : 'Luistert nog.') : t('Wordt nu uitgeschreven: {klaar} van {totaal}.', { klaar: slSt.txDone || 0, totaal: slSt.txTotal || 0 })) + '</p>'
    : canTx ? '<div class="card sl-txcard"><p class="note">' + tn(open.length, '{n} stukje is nog niet uitgeschreven.', '{n} stukjes zijn nog niet uitgeschreven.') + '</p>' +
      (slSt.model ? '<button class="mini on" onclick="slnTranscribe()">Nu uitschrijven</button>' : '<button class="mini" onclick="jumpTo(\'transcripts\')">Spraakmodel downloaden</button>') + '</div>' : '');
  document.querySelectorAll('#sln-filter button').forEach(b => { const x = b.dataset.v === slFilterV; b.classList.toggle('on', x); b.setAttribute('aria-checked', x ? 'true' : 'false'); });
  const list = slFilterV === 'alles' ? clips : clips.filter(k => !k.done || k.kind === 'praten');
  slHtml($('#sln-list'), list.map(k => {
    const kind = !k.done ? (k.audio ? 'Nog niet uitgeschreven' : k.nobk ? 'Niet uitgeschreven (geluid zat niet in de backup)' : slNotKept(k))
      : [k.kind === 'praten' ? '' : k.kind === 'onleesbaar' ? 'Kon dit stukje niet lezen' : 'Geluid (geen woorden)', !k.audio && k.why === 'plaats' ? 'Geluid weggedaan om plaats te maken (maximum van de nacht bereikt)' : ''].filter(Boolean).join(' · ');
    const play = k.audio ? '<button class="iconbtn" onclick="slnPlay(\'' + esc(k.id) + '\')" aria-label="' + esc(t(slPlaying === k.id ? 'Stoppen {tijd}' : 'Afspelen {tijd}', { tijd: slTime(k.t) })) + '">' + uiIcon(slPlaying === k.id ? 'stop' : 'play') + '</button>' : '';
    return '<div class="sl-clip' + (k.kind === 'praten' ? ' talk' : '') + '" role="listitem" data-clip="' + esc(k.id) + '"><div class="sl-ct"><b>' + esc(slTime(k.t)) + '</b><small>' + esc(Math.max(1, Math.round(k.dur)) + ' s') + '</small></div>' +
      '<div class="sl-cx">' + (k.text ? '<p>' + esc(k.text) + '</p>' : '') + (kind ? '<small>' + esc(kind) + '</small>' : '') + '</div>' + play +
      '<button class="iconbtn" onclick="slnDel(\'' + esc(k.id) + '\')" aria-label="' + esc(t('Wissen {tijd}', { tijd: slTime(k.t) })) + '">' + uiIcon('trash') + '</button></div>';
  }).join('') || '<p class="note">' + (clips.length ? 'Geen gepraat, alleen geluiden. Kies Alles om ze te zien.' : live ? 'Nog niets gehoord.' : 'Niets gehoord deze nacht.') + '</p>');
  // Vanuit Zoeken: naar het gevonden stukje
  if (/^t:/.test(slFocusClip)) { const tt = +slFocusClip.slice(2), k = clips.find(x => x.t === tt); slFocusClip = k ? k.id : ''; }
  if (slFocusClip) { const el = document.querySelector('#sln-list [data-clip="' + slFocusClip + '"]'); slFocusClip = ''; if (el) setTimeout(() => { el.scrollIntoView({ block: 'center' }); el.classList.add('gsflash'); setTimeout(() => el.classList.remove('gsflash'), 1600); }, 80); }
}
/* Waarom het geluid van een stukje niet bewaard is (zie de instellingen: Geavanceerd → Opslag) */
function slNotKept(k){
  return k.why === 'plaats' ? 'Geluid weggedaan om plaats te maken voor iets nieuws (maximum van de nacht bereikt)'
    : k.why === 'ruimte' ? 'Niet bewaard: te weinig opslag vrij op je telefoon'
    : k.why === 'opslaan' ? 'Niet bewaard: opslaan lukte niet'
    : k.why === 'max' ? 'Niet bewaard: het maximum aan geluid voor deze nacht was bereikt (zie de instellingen, onder Geavanceerd)'
    : 'Niet bewaard (maximum van de nacht bereikt)';
}
function slnPlay(clip){
  if (slPlaying === clip) { Android.sleepStopPlay(); slPlaying = ''; slnRender(); return; }
  const e = Android.sleepPlay(slNightId, clip);
  if (e) { toast(e); return; }
  slPlaying = clip; slnRender();
}
function slnDel(clip){
  const k = ((slNightCur || {}).clips || []).find(x => x.id === clip); if (!k) return;
  askConfirm(t('Dit stukje wissen?'), t('{stukje}. Het geluid en de tekst gaan weg.', { stukje: slTime(k.t) + (k.text ? ': "' + k.text.slice(0, 80) + '"' : '') }), t('Wissen'), () => {
    if (slPlaying === clip) slPlaying = '';
    Android.sleepDeleteClip(slNightId, clip); slnLoad(slNightId); toast('Gewist');
  });
}
function slnTranscribe(){
  const e = Android.sleepTranscribe(slNightId);
  if (e === 'model') { toast('Download eerst een spraakmodel bij Gesprekken uitschrijven'); return; }
  if (e === 'mic') { Android.permRequest('mic'); return; }
  if (e) { toast(e); return; }
  slLoad(); slnRender(); slPoll();
}
function slnMenu(){
  const n = slNightCur; if (!n) return;
  const talk = (n.clips || []).filter(k => k.kind === 'praten' && k.text);
  const acts = [];
  if (talk.length) acts.push(['Als notitie bewaren', () => {
    const text = talk.map(k => slTime(k.t) + ' — ' + k.text).join('\n');
    notesGet().push({ id: uid(), kind: 'note', title: t('Slaappraat: {nacht}', { nacht: slNightName(n.start).replace(/^(Nacht van|Night of) /, '') }), text, items: [], updated: Date.now() }); notesSaveNow();
    toast('Bewaard bij Notities');
  }, 'notes']);
  if (!(slSt.phase && slSt.night === n.id)) acts.push(['Deze nacht wissen', () => askConfirm(t('Deze nacht wissen?'), t('Alle stukjes van {nacht} gaan weg.', { nacht: slNightName(n.start).toLowerCase() }), t('Wissen'), () => {
    Android.sleepStopPlay(); slPlaying = ''; Android.sleepDeleteNight(n.id); toast('Nacht gewist'); goBack();
  }), 'trash']);
  openSheet(slNightName(n.start), '', acts);
}

/* ---------- instellingen (schuifjes in de kop): bovenaan wat je vaak kiest, de opname-afstelling onder Geavanceerd ---------- */
const SL_MBH = { aac: 14.4, wav: 115 }; // MB per uur geluid (AAC 32 kbit/s, WAV 16 kHz mono)
function slWhenShort(set){
  const w = set.directWhen || 'accu';
  return w === 'lader' ? t('alleen aan de lader.') : w === 'altijd' ? t('ook zonder lader (tot hij stopt bij {pct}% accu).', { pct: set.stopBat || 15 }) : t('aan de lader altijd, zonder lader vanaf {pct}% accu.', { pct: set.directBat || 40 });
}
/* Een keuze zetten: keuzelijst (select) of knopjes (radiogroup) */
function slChips(id, v){
  const el = document.getElementById(id); if (!el) return;
  if (el.tagName === 'SELECT') { el.value = String(v); return; }
  el.querySelectorAll('button').forEach(b => { const x = b.dataset.v === String(v); b.classList.toggle('on', x); b.setAttribute('aria-checked', x ? 'true' : 'false'); });
}
function slTg(id, on){ const b = $('#' + id); b.classList.toggle('on', on); b.setAttribute('aria-checked', on ? 'true' : 'false'); }
function enterSleepSet(){ slBkLoad(); slLoad(); slsRender(); }
/* Nachten korter bewaren wist de oudere nachten: eerst vragen */
function slKeepSet(v){
  const cur = +((slSt.set || {}).keep || 14);
  if (+v >= cur) { slSet('keep', v); return; }
  askConfirm(t('Nachten korter bewaren?'), t(+v === 7 ? 'Nachten ouder dan een week worden dan gewist.' : 'Nachten ouder dan 2 weken worden dan gewist.'), t('Korter bewaren'), () => slSet('keep', v), () => slsRender());
}
function slsRender(){
  const s = slSt, set = s.set || {}, w = set.directWhen || 'accu';
  if (!$('#sls-when')) return;
  // Wanneer: herinnering en vanzelf stoppen
  const ro = !!set.remindAt, rt = $('#sl-rem');
  if (document.activeElement !== rt) rt.value = set.remindAt || '22:30';
  $('#sl-remrow').style.display = ro ? '' : 'none';
  slTg('sl-rem-on', ro);
  $('#sl-rem-n').textContent = ro ? t('Elke avond rond {tijd} een melding om Slaappraat aan te zetten', { tijd: fmtHm(set.remindAt) }) : t('Een melding om Slaappraat aan te zetten');
  const on = !!set.stopAt, tt = $('#sl-stop');
  if (document.activeElement !== tt) tt.value = set.stopAt || '07:30';
  tt.disabled = !on; $('#sl-stoprow').style.display = on ? '' : 'none';
  slTg('sl-stop-on', on);
  $('#sl-stop-n').textContent = on ? t("'s Ochtends om deze tijd") : t('Uit: luistert tot je stopt (hooguit 13 uur)');
  // Wat er bewaard wordt
  slChips('sl-sens', set.sens || 2); slChips('sl-keep', set.keep || 14);
  $('#sl-sens-n').textContent = t(SL_SENS_NOTE[String(set.sens || 2)] || '');
  $('#sl-keep-n').textContent = slBk.on ? t('Daarna worden ze hier vanzelf gewist; wat al in Alles back-uppen zit, blijft daar bewaard.') : t('Daarna worden ze vanzelf gewist. Ze blijven op je telefoon, niet in backups.');
  const noise = set.keepNoise !== false;
  slTg('sl-noise', noise);
  $('#sl-noise-n').textContent = noise ? t('Aan: ook het geluid van snurken en andere geluiden blijft bewaard') : t('Uit: van wat geen praten blijkt, blijft alleen het tijdstip bewaard');
  // Uitschrijven
  slTg('sl-tx', set.transcribe !== false);
  $('#sl-model-dl').style.display = s.model ? 'none' : '';
  $('#sl-tx-n').textContent = s.model ? t('Op je telefoon, met {model}: je leest wat je zei', { model: t(s.model) }) : t('Er is nog geen spraakmodel: download het bij Gesprekken uitschrijven');
  const dOn = set.direct !== false;
  slTg('sl-direct', dOn);
  $('#sl-directrow').style.display = set.transcribe !== false && s.model ? '' : 'none';
  $('#sl-direct-n').textContent = dOn ? t('Aan: al tijdens de nacht, dus je ziet meteen wat je zei. Kost accu en kan de telefoon wat warm maken; {wanneer} Wat overblijft gebeurt na het luisteren.', { wanneer: slWhenShort(set) })
    : t('Uit: pas na het luisteren uitschrijven.');
  // Melding (onopvallend is de standaard)
  const quiet = set.quiet !== false;
  slTg('sl-quiet', quiet);
  $('#sl-quietrow').style.display = quiet ? '' : 'none';
  $('#sl-quiet-n').textContent = quiet ? t("Aan: de melding is stil, niet op het vergrendelscherm en zonder tijdteller; 's ochtends geen melding (kijk hier wat er gehoord is)")
    : t("Uit: een gewone, stille melding met tijdteller en stopknop, en 's ochtends een melding als er iets gehoord is");
  // Geavanceerd: kort de stand op de kop
  const fh = set.maxAudio == null ? 8 : set.maxAudio;
  $('#sls-adv-n').textContent = [fh ? t('Hooguit {n} uur geluid per nacht', { n: fh }) : t('Onbeperkt geluid per nacht'), set.format === 'wav' ? 'WAV' : 'AAC', t('stopt bij {pct}% accu', { pct: set.stopBat || 15 })].join(' · ');
  slChips('sls-when', w); slChips('sls-dbat', set.directBat || 40); slChips('sls-model', set.txModel || '');
  slChips('sls-max', set.maxAudio == null ? 8 : set.maxAudio); slChips('sls-full', set.whenFull || 'geluid'); slChips('sls-free', set.minFree || 500);
  slChips('sls-fmt', set.format || 'aac'); slChips('sls-clip', set.clipMax || 60); slChips('sls-hang', set.hang || 1500); slChips('sls-pre', set.pre || 2); slChips('sls-stop', set.stopBat || 15);
  $('#sls-dbatrow').style.display = w === 'accu' ? '' : 'none';
  $('#sls-when-n').textContent = (w === 'lader' ? t('Alleen als de telefoon aan de lader ligt; anders na het luisteren.')
    : w === 'altijd' ? t('Ook zonder lader en met weinig accu, tot Slaappraat stopt bij {n}%. Kost het meeste accu.', { n: set.stopBat || 15 })
    : t('Aan de lader altijd; zonder lader alleen vanaf de accu hieronder en niet met batterijbesparing aan.')) +
    ' ' + t('Nooit tijdens een gesprek of als de telefoon warm is.') + (set.direct === false || set.transcribe === false ? ' ' + t('(Meteen uitschrijven staat nu uit.)') : '');
  const ms = s.models || [], want = ms.find(m => m.id === set.txModel);
  // Een model dat deze app-versie nog niet kent, niet aanbieden
  document.querySelectorAll('#sls-model option').forEach(o => { o.hidden = o.disabled = !!o.value && ms.length > 0 && !ms.some(m => m.id === o.value); });
  $('#sls-model-n').textContent = !s.model ? t('Er is nog geen spraakmodel: download het bij Gesprekken uitschrijven.')
    : (want && !want.ok ? t('{model} is nog niet gedownload (bij Gesprekken uitschrijven); nu: {nu}.', { model: t(want.label).replace(/ \(.*/, ''), nu: t(s.model) }) : t('Nu: {nu}.', { nu: t(s.model) })) + ' ' + (set.txModel === 'parakeet' ? t('Parakeet is snel en maakt weinig fouten, maar vraagt ruim 1 GB werkgeheugen en schrijft pas na het luisteren uit. Tijdens het luisteren neemt Nauwkeurig of Snel het over, als je die hebt.')
      : set.txModel === 'turbo' ? t('Whisper Turbo maakt weinig fouten, maar is erg traag en kost veel accu.')
      : t('Nauwkeurig schrijft beter uit, maar is ±3 keer zo langzaam en kost meer accu.'));
  const fmt = set.format === 'wav' ? 'wav' : 'aac', h = set.maxAudio == null ? 8 : set.maxAudio;
  $('#sls-max-n').textContent = (h ? t('{n} uur {soort} is hooguit ±{mb} MB per nacht.', { n: h, soort: fmt.toUpperCase(), mb: Math.round(h * SL_MBH[fmt]) }) : t('Onbeperkt: alleen de vrije ruimte hieronder telt ({soort} is ±{mb} MB per uur).', { soort: fmt.toUpperCase(), mb: fmtNum(SL_MBH[fmt]) })) +
    ' ' + t('Alleen geluid dat nog bewaard is telt mee.');
  const f = set.whenFull || 'geluid';
  $('#sls-full-n').textContent = f === 'oudste' ? 'Het nieuwste gaat altijd voor: het geluid van de oudste stukjes gaat weg, ook van gepraat en ook als het nog niet uitgeschreven is (uitgeschreven tekst blijft).'
    : f === 'stop' ? 'Er gaat niets weg; van nieuwe stukjes wordt dan alleen het tijdstip bewaard.'
    : 'Pas als het echt vol is: iets nieuws dat op praten lijkt, neemt de plaats in van het oudste geluid dat al uitgeschreven is en geen woorden had. Gepraat en wat nog niet uitgeschreven is, gaan nooit weg; is er zulk geluid niet meer, dan wordt van nieuwe stukjes alleen het tijdstip bewaard.';
  $('#sls-fmt-n').textContent = fmt === 'wav' ? '±115 MB per uur geluid (8 keer zo groot als AAC): alleen als je het onbewerkte geluid wilt.' : '±14 MB per uur geluid; goed genoeg om terug te luisteren en uit te schrijven.';
  const ns = s.nights || [];
  $('#sls-size').textContent = tn(ns.length, 'Nu: {grootte} in {n} nacht', 'Nu: {grootte} in {n} nachten', { grootte: fmtB(s.bytes || 0) }) + (ns.length ? ' ' + t('(grootste nacht {grootte})', { grootte: fmtB(Math.max(...ns.map(n => n.bytes || 0))) }) : '') + '. ' + t('Oude nachten gaan vanzelf weg na {termijn}.', { termijn: slKeepName(set.keep) });
}
function slsReset(){
  askConfirm(t('Geavanceerd terug naar standaard?'), t('Alles onder Geavanceerd gaat terug naar hoe het standaard staat. Je nachten en de instellingen daarboven blijven.'), t('Terugzetten'), () => { slSet('reset', ''); toast(t('Terug naar standaard')); });
}
