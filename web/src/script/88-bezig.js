/* Scherm Bezig op de achtergrond (s-bezig): een tik op de melding "Tools maakt iets af" (DoorwerkDienst) opent het.
   Java (Doorwerken.json via Android.doorwerken) geeft alleen vaste soorten en tijden: wat loopt en wat de afgelopen
   half uur klaar is. Zolang het scherm open is, kijkt het elke seconde opnieuw. */
const bz = { t: 0, sleutel: '' };

/* Bij welke tool een soort hoort (het begin van de soort) en wat er gebeurt (een woord in de soort). */
const BZ_TOOL = [
  ['kluis', 'kluis'], ['vergelijken', 'pdf'], ['id-copy', 'pdf'], ['idkopie', 'pdf'], ['pdf', 'pdf'], ['sig-image', 'pdf'], ['handtekening', 'pdf'], ['rotate', 'pdf'], ['reis', 'pdf'],
  ['facturen', 'facturen'], ['factuur', 'facturen'], ['bonnetje', 'facturen'], ['bonnetjes', 'facturen'], ['bank', 'bank'], ['betalen', 'betalen'], ['master', 'masterdata'], ['kaartfoto', 'masterdata'],
  ['herstelbestand', 'authenticator'], ['herstel', 'herstel'], ['restore', 'backup'], ['archive', 'backup'], ['allbackup', 'backup'], ['backupmap', 'backup'], ['oude-backups', 'backup'], ['terugzetten', 'backup'],
  ['spotify', 'spotify'], ['nieuws', 'nieuws'], ['signalen', 'signalen'], ['pakketten', 'pakketten'], ['bestanden', 'bestanden'], ['toiletten', 'wc'], ['agenda', 'agenda'],
  ['beveiliging', 'veilig'], ['doclezer', 'doclezer'], ['lezer', 'doclezer'], ['foto', 'foto'], ['ereader', 'ereader'], ['vpn', 'vpn'], ['sms', 'sms'],
  ['calls', 'calls'], ['history', 'history'], ['recording', 'recorder'], ['car', 'car'], ['checkin', 'checkin'], ['myair', 'cpap'], ['update', 'info']
];
function bzTool(soort){
  const s = String(soort || '');
  const r = BZ_TOOL.find(([p]) => s === p || s.startsWith(p + '-'));
  return r ? r[1] : '';
}
function bzWat(soort){
  const s = String(soort || '');
  // De soorten van Voortgang (bestand toevoegen) hebben al een naam: dezelfde als de balk onderin
  if (['ereader', 'kluis', 'factuur', 'bank', 'betalen', 'pdf', 'idkopie', 'handtekening', 'kaartfoto', 'foto', 'lezer', 'terugzetten', 'vergelijken'].includes(s) && typeof uiVgWat === 'function') return uiVgWat(s);
  if (s === 'bonnetje' || s === 'bonnetjes' || s === 'bestanden' || s === 'bestanden-ruimte') return uiVgWat(s);
  if (s === 'bestanden-kluis') return t('Document maken of bewaren');
  if (s === 'bonnetje-lezen') return t('Bonnetje lezen');
  if (s === 'bonnetje-bewaren') return t('Bonnetje bewaren');
  if (s === 'bonnetje-openen') return t('Bonnetje openen…');
  if (s === 'kluis-scan') return t('Brief scannen');
  if (s === 'reis-laden') return t('Formulier ophalen…');
  if (s === 'reis-maken') return t('Ondertekend formulier maken…');
  if (s === 'reis-bekijken') return t('Volledig scherm openen…');
  if (s === 'reis-concept') return t('Concept in Gmail klaarzetten…');
  if (s === 'herstelbestand') return t('Herstelbestand bijwerken');
  if (s === 'doclezer') return t('Bestand verwerken');
  if (s === 'doclezer-pdf') return t('Omzetten naar PDF');
  if (s === 'opml' || s === 'opml-maak') return t('Abonnementen overzetten');
  if (s.startsWith('update')) return t('Nieuwe versie downloaden');
  if (/restore|terugzetten|herstel-apply|unpack/.test(s)) return t('Backup terugzetten');
  if (/backup|archive|backupmap/.test(s)) return t('Backup maken');
  if (/export|csv|-maak$/.test(s)) return t('Exporteren');
  if (/scan|lijst|rapport/.test(s)) return t('Nakijken');
  if (/vergelijken/.test(s)) return t('Documenten vergelijken');
  if (/herken|indelen/.test(s)) return t('Herkennen');
  if (/import|toevoegen|add|pick|kiezen|open|foto$|bestand|preview|item/.test(s)) return t('Bestand verwerken');
  if (/save|bewaren|opslaan|naar-kluis|versie|edit|bewerken|form|split|images|fotos|text|rotate/.test(s)) return t('Document maken of bewaren');
  if (/share|delen|print|elders/.test(s)) return t('Klaarzetten om te delen');
  if (/sync|bijwerken|ouder|nu$|pakketten/.test(s)) return t('Bijwerken');
  if (/aanleveren/.test(s)) return t('Aanleveren');
  if (/weg/.test(s)) return t('Opruimen');
  return t('Bezig');
}
function bzNaam(tool){ return tool && TOOLS[tool] ? t(TOOLS[tool][0]) : tool === 'herstel' ? t('Herstellen') : tool === 'info' ? t('Versie en updates') : t('Tools'); }
function bzDuur(ms){
  const s = Math.max(0, Math.round(ms / 1000));
  if (s < 60) return tn(s, 'één seconde', '{n} seconden');
  const m = Math.floor(s / 60);
  if (m < 60) return tn(m, 'één minuut', '{n} minuten');
  return t('{u} u {m} min', { u: fmtNum(Math.floor(m / 60)), m: fmtNum(m % 60) });
}
function bzStand(w, nu, klaar){
  return klaar ? t('Klaar om {tijd}, duurde {duur}', { tijd: fmtTime(w.klaar), duur: bzDuur(w.klaar - w.sinds) }) : t('Bezig sinds {tijd} ({duur})', { tijd: fmtTime(w.sinds), duur: bzDuur(nu - w.sinds) });
}
function bzDicht(tool){ return !!tool && typeof tsVerborgen === 'function' && tsVerborgen(tool); }
function bzRij(w, nu, klaar){
  const tool = bzTool(w.soort), kan = tool && (tool === 'herstel' || tool === 'info' || (TOOLS[tool] && document.getElementById('s-' + tool))) && !(SOLO && SOLO !== tool);
  const stand = bzStand(w, nu, klaar);
  // Een tool op slot (Extra ontgrendelen): niet zeggen welke tool of wat (tsVerborgen)
  const kop = bzDicht(tool) ? t('Een tool op slot') : bzNaam(tool) + ': ' + bzWat(w.soort);
  const ic = klaar ? 'check' : 'clock';
  const binnen = '<span class="stic">' + uiIcon(ic) + '</span><span class="sttxt"><b>' + esc(kop) + '</b><small class="bz-stand">' + esc(stand) + '</small></span>';
  return kan ? '<button class="strow" data-tool="' + esc(tool) + '">' + binnen + '<span class="ui-icon stchev" data-icon="chevron-right"></span></button>'
    : '<div class="strow">' + binnen + '</div>';
}
function bzRender(){
  if (typeof Android.doorwerken !== 'function') { $('#bz-oud').hidden = false; $('#bz-loopt-kaart').hidden = true; $('#bz-klaar-kaart').hidden = true; return; }
  const d = rdJson(Android.doorwerken(), {}), nu = +d.nu || Date.now(), loopt = Array.isArray(d.loopt) ? d.loopt : [], klaar = Array.isArray(d.klaar) ? d.klaar : [];
  $('#bz-oud').hidden = true; $('#bz-loopt-kaart').hidden = false;
  // Alleen opnieuw opbouwen als de lijst verandert (anders gaan focus en een tik verloren); de duur gaat apart
  const sleutel = JSON.stringify([loopt, klaar, Object.keys(TOOLS).filter(bzDicht)]);
  if (sleutel !== bz.sleutel) {
    bz.sleutel = sleutel;
    uiHtml($('#bz-loopt'), loopt.length ? loopt.map(w => bzRij(w, nu, false)).join('') : uiEmpty('check', t('Er loopt nu niets op de achtergrond.')));
    $('#bz-klaar-kaart').hidden = !klaar.length;
    uiHtml($('#bz-klaar'), klaar.map(w => bzRij(w, nu, true)).join(''));
    $('#bz-aantal').textContent = loopt.length ? tn(loopt.length, 'Er loopt nu één ding.', 'Er lopen nu {n} dingen.') : t('Er loopt nu niets op de achtergrond.');
  } else {
    document.querySelectorAll('#bz-loopt .bz-stand').forEach((el, i) => { if (loopt[i]) el.textContent = bzStand(loopt[i], nu, false); });
  }
}
function bzNaar(tool){ if (tool === 'herstel' || tool === 'info') show(tool); else if (typeof openTool === 'function') openTool(tool); }
function enterBezig(){
  bz.sleutel = '';
  bzRender();
  clearInterval(bz.t);
  bz.t = setInterval(() => { if (document.hidden) return; if (current !== 'bezig') { clearInterval(bz.t); bz.t = 0; return; } bzRender(); }, 1000);
}
document.addEventListener('click', e => {
  const b = e.target.closest && e.target.closest('#s-bezig .strow[data-tool]');
  if (b) bzNaar(b.dataset.tool);
});
