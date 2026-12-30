/* Interface-patronen die bij Tools horen (de algemene staan in de kern: kern/web/script/patronen.js). */

/* De eigen vensters van Tools doen mee met de focus en de achtergrond van de kern (kern/web/script/dialogen.js). */
dialogFocus.lagen('#sigdlg', '#fbdlg', '#voice', '#ci-ans', '#ci-rem', '#sleepdlg', '#er-image', '#er-quick', '#er-tts-panel', '#toolslot');

// Van buiten een scherm openen (show) zet de lijsten van dat scherm weer op pagina 1; terug uit een detailscherm niet
Object.assign(UI_PAG_SCHERM, { transcripts: ['tx'], contacts: ['ct'], notes: ['notes'], sms: ['sms', 'smsz'], ereader: ['er', 'erzoek'], history: ['hi'],
  nieuws: ['nw'], radio: ['rd', 'rdg'], signalen: ['sn'], betalen: ['bt'], pakketten: ['pa'], walive: ['wl'], agenda: ['ag'], bank: ['bk', 'bku', 'bkn', 'bkv'], github: ['gh'], kluis: ['kl'],
  bestanden: ['bs'], bestandenprul: ['bsp'], bestandenruimte: ['bsrg', 'bsrd', 'bsrm', 'bsro'], veiligapps: ['bva'], veiligdns: ['bvd'], veiligdnsapp: ['bvda'] });
/* Terug uit een scherm dat niet via BACK onder de lijst hangt (een item, een andere tool): de pagina blijft */
Object.assign(UI_PAG_HOUD, { veiligapps: ['veiligitem'], bestanden: ['doclezer'] });

/* Een lange lijst van tools (Extra ontgrendelen, Losse apps; wens van Rene, 09-12-2026: geen lange lijsten): per groep
   van het startscherm een ingeklapt blok met in de kop hoeveel er aan staan. Wat Rene openklapte blijft open als de lijst
   opnieuw getekend wordt (data-k). rij(tool) = de html van één regel, aan(tool) = staat hij aan,
   openStd(tool) = de groep van zo'n tool staat de eerste keer open. */
function uiToolGroepen(box, tools, rij, aan, openStd){
  const eerst = !box.dataset.tg; box.dataset.tg = '1';
  const open = new Set([...box.querySelectorAll('details.tg-groep[open]')].map(d => d.dataset.k));
  let groepen = []; try { groepen = homeCfg().groups; } catch (e) { }
  const rest = new Set(tools), delen = [];
  groepen.forEach(g => { const l = g.tools.filter(k => rest.has(k)); l.forEach(k => rest.delete(k)); if (l.length) delen.push([g.name, l]); });
  if (rest.size) delen.push(['Overig', tools.filter(k => rest.has(k))]);
  if (eerst && openStd) delen.forEach(([naam, l]) => { if (l.some(openStd)) open.add(naam); }); // bijv. wat nodig is voor een veilige keuze: meteen zichtbaar
  // name: één groep tegelijk open (wens van Rene, 18-12-2026: geen lange pagina's); staat er bewust meer open (openStd over
  // meer groepen), dan niet: anders sluit de browser alle op één na
  const naamAttr = open.size <= 1 ? ' name="tg-' + esc(box.id || 'lijst') + '"' : '';
  box.innerHTML = delen.map(([naam, l]) => {
    const n = l.filter(aan).length;
    return '<details class="tg-groep"' + naamAttr + ' data-k="' + esc(naam) + '"' + (open.has(naam) ? ' open' : '') + '><summary><b translate="no">' + esc(t(naam)) + '</b><small>' +
      esc(n ? tn(n, '{n} staat aan', '{n} staan aan') : tn(l.length, '{n} tool', '{n} tools')) + '</small></summary>' + l.map(rij).join('') + '</details>';
  }).join('');
}

/* Kop van de voortgangsbalk per soort (uiVgWat in de kern) */
Object.assign(UI_VG_WAT, {
  ereader: () => tc('voortgang', 'Boek toevoegen'),
  kluis: () => tc('voortgang', 'Document toevoegen'),
  factuur: () => tc('voortgang', 'Factuur toevoegen'),
  bank: () => t('Afschriften inlezen'),
  betalen: () => t('Rekening lezen'),
  pdf: () => t('Bestanden toevoegen'),
  idkopie: () => t("Pagina's toevoegen"),
  handtekening: () => t('Handtekening inlezen'),
  kaartfoto: () => t('Kaartfoto verwerken'),
  foto: () => t('Foto openen'),
  lezer: () => t('Document openen'),
  terugzetten: () => t('Backup bekijken'),
  vergelijken: () => t('Documenten vergelijken'),
  bonnetje: () => t('Bonnetje lezen'),
  bonnetjes: () => t('Bonnetjes importeren'),
  bestanden: () => t('Kopiëren of verplaatsen'),
  'bestanden-ruimte': () => t('Ruimte vrijmaken')
});
