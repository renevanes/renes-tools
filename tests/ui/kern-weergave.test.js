// Weergave van de kern in een andere app (kern/LEESMIJ.md, "Weergave"; keuze van Rene, 21-12-2026: de techniek delen,
// elke app haar eigen look). Bouwt een kale proef-app zoals kern/OVERSTAPPEN.md stap 5 zegt (kern/hulp/web.py --deel kop
// in de <head>, --deel vooraf, de vensters en --deel scripts in de <body>) en kijkt of de vensters werken zonder iets van Tools, of de
// standaardrollen licht en donker kleuren, of een eigen palet en een eigen look winnen, en of Zwart en het thema vóór de
// eerste weergave werken.
const { chromium } = require('playwright');
const fs = require('fs'), os = require('os'), path = require('path'), { execFileSync } = require('child_process');
const ROOT = path.join(__dirname, '..', '..');
(async () => {
  const errs = [];
  const ok = (c, m) => { if (!c) errs.push('mislukt: ' + m); else console.log('✓ ' + m); };
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'kern-weergave-'));
  const contract = path.join(tmp, 'contract.js');
  fs.writeFileSync(contract, "kernApp.scherm = () => 'proef';\n");
  const web = (...a) => execFileSync('python3', [path.join(ROOT, 'kern', 'hulp', 'web.py'), ...a], { encoding: 'utf8' });
  const kop = web('--contract', contract, '--deel', 'kop'), scripts = web('--contract', contract, '--deel', 'scripts');
  const vooraf = web('--contract', contract, '--deel', 'vooraf');
  const vensters = web('--vensters', '--naam', 'Proef');
  ok(!/RENES-TOOLS|#s-home|\.hgroups|\.plbar/.test(kop), 'de opmaak van de kern bevat niets van Tools');
  ok(web('--contract', contract) === kop + vooraf + scripts, 'zonder --deel: kop, vooraf en scripts samen');
  const pagina = (eigen) => '<!doctype html><html><head><meta charset="utf-8">' + kop + (eigen ? '<style>' + eigen + '</style>' : '') +
    '</head><body>' + vooraf +
    // wat er na vooraf, vóór de andere scripts, voor --primary geldt (de eerste weergave)
    '<script>window.voorafPrimary = getComputedStyle(document.documentElement).getPropertyValue("--primary").trim();</script><main><button class="big" id="knop">Knop</button></main>' + vensters + scripts + '</body></html>';
  const kaal = path.join(tmp, 'kaal.html'), eigen = path.join(tmp, 'eigen.html');
  fs.writeFileSync(kaal, pagina(''));
  fs.writeFileSync(eigen, pagina(':root{--primary:#7A1FA2;--on-primary:#FFFFFF}@media (prefers-color-scheme: dark){:root{--primary:#E1B3F5;--on-primary:#3A0050}}.big{border-radius:4px}'));

  const b = await chromium.launch();
  const open = async (bestand, kleur) => {
    const ctx = await b.newContext({ viewport: { width: 390, height: 844 }, colorScheme: kleur, reducedMotion: 'reduce' });
    const pg = await ctx.newPage();
    pg.on('pageerror', e => errs.push(kleur + ' ' + path.basename(bestand) + ': ' + e.message));
    await pg.goto('file://' + bestand); await pg.waitForTimeout(300);
    return pg;
  };
  const kleurVan = (pg, sel, prop) => pg.evaluate(([s, p]) => getComputedStyle(document.querySelector(s))[p], [sel, prop]);

  // 1. Kaal: de vensters werken en staan waar ze horen, met de standaardrollen
  let pg = await open(kaal, 'light');
  const menu = await pg.evaluate(() => {
    openSheet('Menu', 'Uitleg', [['Eén', () => {}, 'info'], ['Twee', () => {}, 'trash']]);
    const s = getComputedStyle($('#sheet')), r = $('.sheet-box').getBoundingClientRect();
    return { pos: s.position, display: s.display, onder: Math.round(r.bottom), knoppen: document.querySelectorAll('#sheet-acts button').length };
  });
  ok(menu.pos === 'fixed' && menu.display === 'flex' && menu.onder === 844 && menu.knoppen >= 2, 'menu onderin, vast, met de keuzes: ' + JSON.stringify(menu));
  const vraag = await pg.evaluate(() => {
    $('#sheet').classList.remove('on');
    askConfirm('Titel', 'Een vraag', 'Ja');
    const s = getComputedStyle($('#modal')), r = $('.modal-box').getBoundingClientRect();
    return { pos: s.position, display: s.display, midden: Math.abs((r.top + r.bottom) / 2 - 422) < 40 };
  });
  ok(vraag.pos === 'fixed' && vraag.display === 'flex' && vraag.midden, 'vraag in het midden: ' + JSON.stringify(vraag));
  const melding = await pg.evaluate(() => { toast('Klaar'); const s = getComputedStyle($('#toast')); return { pos: s.position, bg: s.backgroundColor }; });
  ok(melding.pos === 'fixed' && melding.bg === 'rgb(46, 48, 54)', 'melding vast onderin in de kleur van --inv: ' + JSON.stringify(melding));
  ok(await kleurVan(pg, '#knop', 'backgroundColor') === 'rgb(24, 93, 82)', 'knop in --primary (standaard, licht)');
  ok(await kleurVan(pg, '#knop', 'borderTopLeftRadius') === '28px', 'knop met de standaardvorm van de kern (niet de look van Tools)');
  ok(await pg.evaluate(() => typeof thCss === 'function' && typeof thApply === 'function'), 'thema vóór de eerste weergave hoort bij de kern');
  // Gekozen Donker zet de regels voor donker vast, ook met een lichte telefoon
  ok(await pg.evaluate(() => { store.set('theme', { mode: 'dark', amoled: false }); thApply(); return getComputedStyle(document.body).getPropertyValue('--bg').trim(); }) === '#111619', 'Donker gekozen: de donkere rollen');
  ok(await pg.evaluate(() => { store.set('theme', { mode: 'dark', amoled: true }); thApply(); return [document.documentElement.classList.contains('th-zwart'), getComputedStyle(document.body).getPropertyValue('--bg').trim()]; }).then(r => r[0] && r[1] === '#000000'), 'Zwart: html.th-zwart en een zwarte achtergrond');
  // Bij opnieuw laden zet vooraf.html het thema al vóór de eerste weergave (themeNow uit de vorige keer)
  await pg.reload(); await pg.waitForTimeout(50);
  ok(await pg.evaluate(() => window.thPre === true), 'vooraf: donker al vóór de eerste weergave');
  await pg.context().close();

  // 2. Donkere telefoon, Systeem: de standaardrollen voor donker
  pg = await open(kaal, 'dark');
  ok(await kleurVan(pg, '#knop', 'backgroundColor') === 'rgb(140, 214, 195)', 'knop in --primary (standaard, donker)');
  await pg.context().close();

  // 3. Een eigen palet en een eigen look na het blok winnen, licht en donker
  pg = await open(eigen, 'light');
  ok(await kleurVan(pg, '#knop', 'backgroundColor') === 'rgb(122, 31, 162)', 'eigen palet (licht) wint');
  ok(await kleurVan(pg, '#knop', 'borderTopLeftRadius') === '4px', 'eigen look wint');
  const menuKleur = await pg.evaluate(() => { openSheet('Menu', '', [{ tegels: [['Aan', () => {}, 'info', { aan: true }]] }]); return getComputedStyle(document.querySelector('#sheet-acts .sheet-tegel[aria-pressed=true]')).backgroundColor; });
  ok(menuKleur === 'rgb(122, 31, 162)', 'de vensters volgen het eigen palet: ' + menuKleur);
  await pg.context().close();
  pg = await open(eigen, 'dark');
  ok(await kleurVan(pg, '#knop', 'backgroundColor') === 'rgb(225, 179, 245)', 'eigen palet (donker) wint');
  await pg.context().close();
  // vooraf zet ook de eigen opmaak voor donker vast: Licht gekozen op een donkere telefoon = meteen het lichte eigen palet
  pg = await open(eigen, 'dark');
  await pg.evaluate(() => { store.set('theme', { mode: 'light', amoled: false }); thApply(); });
  await pg.reload(); await pg.waitForTimeout(50);
  const pre = await pg.evaluate(() => [window.thPre, window.voorafPrimary]);
  ok(pre[0] === false && pre[1].toUpperCase() === '#7A1FA2', 'vooraf: het eigen palet al licht vóór de eerste weergave: ' + JSON.stringify(pre));
  await pg.context().close();

  await b.close();
  fs.rmSync(tmp, { recursive: true, force: true });
  console.log('errors', errs);
})();
