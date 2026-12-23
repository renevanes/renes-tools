/* ---------- Mijn auto: parkeerplek, parkeerlogboek, ritten ---------- */
let carSt = {}, carMap = null, carMarker = null, carMonth = '';
const carMonthOf = ms => rgMonthKey(ms); // maand in de app-zone (zoals de export, Car.exportMonth)
const carFmtKm = m => fmtDist(m, 1); // "12,5 km" of in mijlen (Regio en taal); de export voor de belasting blijft in km
function carLoad(){ try { carSt = JSON.parse(Android.carState()) || {}; } catch(e){ carSt = {}; } }
function enterCar(){ carLoad(); carRender(); }
window.onCarChanged = function(r){ if (r === 'noloc') toast('Je locatie was niet te bepalen; plek bewaard zonder kaart'); else toast('Plek bewaard'); if (current === 'car') enterCar(); };
window.onCarExport = function(r){ toast(r.startsWith('ok:') ? t('✓ {n} ritten geëxporteerd naar Ritten/', { n: r.slice(3) }) : t(r)); };
function carRender(){
  const p = carSt.park;
  const st = $('#car-park-state');
  if (p) {
    st.textContent = t(p.how === 'hand' ? 'Bewaard op' : 'Geparkeerd op') + ' ' + fmtDT(p.t, { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' }) +
      (p.lat == null ? ' ' + t('(zonder locatie)') : p.acc > 50 ? ' · ' + t('ongeveer (± {n} m)', { n: p.acc }) : '');
  } else st.textContent = carSt.addr ? 'Nog geen plek bewaard. Zodra je de auto uitzet, verschijnt hier waar hij staat.' : 'Tik op "Hier staat hij", of kies de Bluetooth van je auto bij de instellingen (rechtsboven).';
  // Eén gevulde hoofdknop: "Hier staat hij" zolang er geen plek is, daarna "Navigeer terug" (dan is Hier staat hij omlijnd)
  const nav = !!(p && p.lat != null);
  $('#car-nav').style.display = nav ? 'flex' : 'none';
  $('#car-nav').classList.toggle('tonal', !nav);
  $('#car-here').classList.toggle('ghost', nav);
  $('#car-left').style.display = p ? 'block' : 'none';
  carShowMap(p);
  // ritten
  const trips = carSt.tripList || [];
  const months = [...new Set(trips.map(trip => carMonthOf(trip.start)))];
  if (!carMonth || !months.includes(carMonth)) carMonth = months[0] || carMonthOf(Date.now());
  $('#car-months').innerHTML = months.slice(0, 12).map(m => '<button class="chip' + (m === carMonth ? ' on' : '') + '" data-m="' + m + '" onclick="carMonth=this.dataset.m;carRender()">' +
    esc(fmtDate(m + '-15', { month: 'short', year: 'numeric' })) + '</button>').join('');
  const inMonth = trips.filter(trip => carMonthOf(trip.start) === carMonth);
  const zak = inMonth.filter(trip => trip.type === 'zakelijk').reduce((a, trip) => a + trip.m, 0), pri = inMonth.filter(trip => trip.type !== 'zakelijk').reduce((a, trip) => a + trip.m, 0);
  $('#car-trip-state').textContent = carSt.tripActive ? '● Rit wordt opgenomen…' : inMonth.length ? t('{n} ritten · zakelijk {zakelijk} · privé {prive}', { n: inMonth.length, zakelijk: carFmtKm(zak), prive: carFmtKm(pri) }) :
    (carSt.trips ? 'Nog geen ritten deze maand.' : 'Zet "Ritten vanzelf opnemen" aan, of neem een rit met de hand op.');
  $('#car-trips').innerHTML = inMonth.map(trip => '<button class="trip" data-id="' + esc(trip.id) + '" onclick="carTripMenu(this.dataset.id)"><span><b>' +
    esc(fmtDT(trip.start, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })) + '</b><small>' +
    carFmtKm(trip.m) + ' · ' + Math.round((trip.end - trip.start) / 60000) + ' min' + (trip.note ? ' · ' + esc(trip.note) : '') + '</small></span><span class="ttype' + (trip.type === 'zakelijk' ? ' zak' : '') + '">' +
    (trip.type === 'zakelijk' ? 'Zakelijk' : 'Privé') + '</span></button>').join('');
  $('#car-trip-btn').textContent = carSt.tripActive ? 'Rit stoppen en opslaan' : 'Rit nu opnemen';
  $('#car-export').disabled = !inMonth.length;
  // logboek
  const log = carSt.log || [];
  $('#car-log').innerHTML = log.length ? log.slice(0, 30).map(l => '<div class="clog"><span>' + esc(fmtDT(l.t, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })) +
    (l.end ? ' – ' + esc(fmtTime(l.end, { hour: '2-digit', minute: '2-digit' })) : ' · ' + t('staat er nog')) + '</span>' +
    (l.lat != null ? '<button class="mini" data-u="geo:' + l.lat + ',' + l.lon + '?q=' + l.lat + ',' + l.lon + '" onclick="Android.openUrl(this.dataset.u)">Kaart</button>' : '') + '</div>').join('') :
    '<p class="note" style="margin:0">Nog niets geparkeerd.</p>';
  // instellingen
  let devs = []; try { const d = JSON.parse(Android.autoBt()); devs = d.devices || []; carSt.btErr = d.error; } catch(e){}
  const sel = $('#car-dev');
  sel.innerHTML = '<option value="">' + t('— Geen —') + '</option>' + devs.sort((a, b) => (b.car ? 1 : 0) - (a.car ? 1 : 0)).map(d => '<option translate="no" value="' + esc(d.a) + '" data-n="' + esc(d.n) + '"' + (d.a === carSt.addr ? ' selected' : '') + '>' + esc(d.n) + (d.car ? ' 🚗' : '') + '</option>').join('');
  if (carSt.addr && !devs.some(d => d.a === carSt.addr)) sel.insertAdjacentHTML('beforeend', '<option translate="no" value="' + esc(carSt.addr) + '" data-n="' + esc(carSt.name || '') + '" selected>' + esc(carSt.name || carSt.addr) + '</option>');
  $('#car-trips-on').classList.toggle('on', !!carSt.trips);
  $('#car-def').value = carSt.defType || 'prive';
  const perm = $('#car-perm'); const need = [];
  if (carSt.btErr === 'perm' || !carSt.btOk) need.push(['Bluetooth-apparaten zien', "Android.autoPerm('bt')"]);
  if (!carSt.locOk) need.push(['Locatie', "Android.autoPerm('loc')"]);
  else if (!carSt.bgLoc && carSt.addr) need.push(['Locatie ook op de achtergrond (anders geen plek als de app dicht is)', "Android.autoPerm('bgloc')"]);
  if (carSt.trips && !carSt.battery) need.push(['Batterij-uitzondering (anders kan een rit niet vanzelf starten)', 'Android.batterySettings()']);
  perm.style.display = need.length ? 'block' : 'none';
  $('#car-perm-hint').style.display = need.length && (carSt.addr || carSt.trips) ? 'flex' : 'none';
  $('#car-trips-on').setAttribute('aria-checked', carSt.trips ? 'true' : 'false');
  perm.innerHTML = need.map(n => '<div style="margin:4px 0">⚠️ ' + esc(t(n[0])) + ' · <a href="#" onclick="' + n[1] + ';return false">' + t('Toestaan') + '</a></div>').join('');
}
function carShowMap(p){
  const el = $('#car-map');
  if (!p || p.lat == null || typeof L === 'undefined') { el.style.display = 'none'; return; }
  el.style.display = 'block';
  try {
    if (!carMap) {
      carMap = L.map('car-map', { attributionControl: true, zoomControl: true });
      L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '© OpenStreetMap' }).addTo(carMap);
      carMap.attributionControl.setPrefix(false);
    }
    const ll = [p.lat, p.lon];
    if (carMarker) carMarker.setLatLng(ll); else carMarker = L.marker(ll).addTo(carMap);
    carMap.setView(ll, 17); setTimeout(() => carMap.invalidateSize(), 50);
  } catch(e){ el.style.display = 'none'; }
}
function carNavigate(){ const p = carSt.park; if (!p || p.lat == null) return; Android.openUrl('https://www.google.com/maps/dir/?api=1&travelmode=walking&destination=' + p.lat + ',' + p.lon); }
function carParkNow(){ uiBezig(t('Locatie bepalen…'), 'onCarChanged'); Android.carParkNow(); }
function carLeft(){ Android.carLeft(); enterCar(); }
function carSave(){
  const sel = $('#car-dev'), opt = sel.options[sel.selectedIndex];
  Android.carSet(sel.value, opt && sel.value ? (opt.dataset.n || '') : '' /* de naam uit de gegevens, niet uit het (misschien vertaalde) scherm */, $('#car-trips-on').classList.contains('on'), $('#car-def').value);
  enterCar();
}
function carTripToggle(){ if (carSt.tripActive) Android.carTripStop(); else Android.carTripStart(); setTimeout(enterCar, 600); }
function carExport(){ if (!plainOk('Het rittenoverzicht', carExport)) return; if (!carSt.dest) { toast('Kies eerst een backup-map (Instellingen)'); return; } uiBezig(t('Ritten exporteren…'), 'onCarExport'); Android.carExport(carMonth); }
function carTripMenu(id){
  const tt = (carSt.tripList || []).find(x => x.id === id); if (!tt) return;
  // Zakelijk als tegel bovenaan (het menu blijft open met de nieuwe stand), daaronder de keuzes met een pictogram
  const zak = tt.type === 'zakelijk';
  openSheet(fmtDT(tt.start, { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' }), carFmtKm(tt.m), [
    { tegels: [sheetSchakel(t('Zakelijk'), zak, () => { Android.carTripSet(id, zak ? 'prive' : 'zakelijk', null); enterCar(); }, 'wallet', zak ? t('Ja') : t('Privé'))], opnieuw: () => carTripMenu(id) },
    ['Omschrijving…', () => askInput('Omschrijving', 'Bijv. klant of reden van de rit.', tt.note || '', 'Opslaan', v => { Android.carTripSet(id, null, v.trim()); enterCar(); }), 'edit'],
    ['Route bekijken', () => { if (tt.route && typeof openTrack === 'function') jumpTo('track', () => openTrack(tt.route)); else toast('Route niet gevonden'); }, 'route'],
    ['Rit verwijderen', () => askConfirm('Rit verwijderen?', 'De route zelf blijft in Mijn routes.', 'Verwijderen', () => { Android.carTripDelete(id); enterCar(); }), 'trash']]);
}
