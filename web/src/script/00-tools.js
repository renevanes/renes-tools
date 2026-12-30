/* Toolregister: naam, kleur en symbool. Nieuwe schermtools kunnen standaard als losse app draaien. */
const TOOLS = {
  ereader: ['E-reader', '#2E6B3F', '📖'],
  nieuws: ['Nieuws', '#9C3D2E', '📰'], agenda: ['Agenda', '#1A73E8', '📅'], signalen: ['Signalen', '#C2410C', '📣'], walive: ['WhatsApp-assistent', '#1B7F5C', '💬'], pakketten: ['Pakketten', '#8D6E63', '📦'], bestanden: ['Bestanden', '#5D7A8C', '📁'],
  masterdata: ['Stamgegevens', '#2E6B3F', '🔐'],
  car: ['Mijn auto', '#1F6F5C', '🚗'], kluis: ['Kluis', '#4B5563', '🔒'], wachtwoordkluis: ['Wachtwoordkluis', '#12605F', '🔑'], authenticator: ['Authenticator', '#3B5BA9', '🔐'], pdf: ['PDF', '#B03A2E', '📄'],
  recorder: ['Gesprekken opnemen', '#A93226', '🎙'], sleep: ['Slaappraat', '#283593', '🌙'], checkin: ['Check-in', '#1E5AA8', '🙂'], apparaten: ['Apparaten', '#00796B', '📡'],
  gebruik: ['Gebruik', '#5E35B1', '📊'], facturen: ['Facturen', '#0B6E99', '🧾'], bank: ['Bankzaken', '#2E6B3F', '💶'], betalen: ['Betalen', '#1565C0', '🧾'],
  cpap: ['CPAP-analyse', '#006B68', '🌙'], foto: ['Foto bewerken', '#7B4F9D', '🖼'], veilig: ['Beveiligingscheck', '#8E2F2F', '🛡'], veiligopenen: ['Veilig openen', '#2F6B5A', '🔗'], klembord: ['Klembord delen', '#3D5A80', '📋'], doclezer: ['Documentlezer', '#455A64', '📑'],
  history: ['Meldingsgeschiedenis', '#B9770E', '🔔'],
  radio: ['Radio', '#D35400', '📻'], podcasts: ['Podcasts', '#6C3483', '🎧'], spotify: ['Spotify-backup', '#1DB954', '🟢'], vpn: ['VPN', '#1E8449', '🔑'], loc: ['Locatie kiezen', '#B03A2E', '📍'], wc: ['Toiletten en douches', '#00838F', '🚻'], music: ['Muziek herkennen', '#2471A3', '🎵'], ai: ['Assistent', '#5B4BB7', '✨'], notes: ['Notities', '#E67E22', '📝'],
  redial: ['Auto redial', '#1E5AA8', '🔁'], calls: ['Oproepen', '#16A085', '📞'], contacts: ['Contacten', '#2C3E50', '👤'],
  sms: ['SMS-backup', '#8E44AD', '💬'], wa: ['WhatsApp-backup', '#25A35A', '💾'], tracks: ['Mijn routes', '#C0392B', '📍'],
  transcripts: ['Gesprekken uitschrijven', '#7D3C98', '🗒'], backup: ['Alles back-uppen', '#34495E', '🗄'],
  skin: ['Telefoon-skin', '#6D28D9', '📱'], auto: ['Automatiseringen', '#0E7C86', '⚡'],
  player: ['Verder luisteren', '#6C3483', '▶'] // geen tegel: de speler (radio of podcast) gaat verder waar hij was
};
/* De vaste uitleg onder elke tegel, vóór de app er een stand in zet (een plek, een zender, aantallen): Zoeken toont
   alleen deze vaste tekst, nooit de stand (die kan van een tool op slot zijn, en is gegevens). */
const TEGEL_UITLEG = {};
if (typeof document !== 'undefined') document.querySelectorAll('.tiles .tile[id^="tile-"]').forEach(el => { const sm = el.querySelector('small'); if (sm) TEGEL_UITLEG[el.id] = sm.textContent.trim(); });
const SOLO_TOOLS = Object.keys(TOOLS).filter(k => k !== 'skin'); // de telefoon-skin heeft HomeActivity
