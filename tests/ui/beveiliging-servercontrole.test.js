// Beveiligingscheck: Servercontrole (lokale VPN), servers per app, microfoon en camera, en de nieuwe bevindingen
// (spyware, servers, doorschakelen, SIM). Standaard uit, uitzetten met één tik; namen van apps en servers blijven tekst.
const { chromium } = require('playwright');
const path = require('path');
const W = +process.env.UI_WACHT || 1;
(async () => {
  const browser = await chromium.launch(), errors = [];
  for (const colorScheme of ['light', 'dark']) {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 }, colorScheme, timezoneId: 'Europe/Amsterdam' });
    page.on('pageerror', e => errors.push(colorScheme + ': ' + e.message));
    const ok = (v, m) => { console.log((v ? '✓ ' : '✗ ') + m); if (!v) errors.push(colorScheme + ': ' + m); };
    const wacht = ms => page.waitForTimeout(ms * W);
    const tekst = s => page.textContent(s);
    const calls = () => page.evaluate(() => Android._bvdInit().calls);
    await page.goto('file://' + path.join(__dirname, 'ui/index.html'));
    await wacht(250);

    ok(await page.evaluate(() => BACK.veiligdns === 'veilig' && BACK.veiligdnsapp === 'veiligdns' && BACK.veiliggebruik === 'veilig'
      && ['veiligdns', 'veiligdnsapp', 'veiliggebruik'].every(s => !!document.getElementById('s-' + s))), 'schermen en terug');
    await page.evaluate(() => { bv.eerste = true; show('veilig'); }); await wacht(150);
    ok(await page.isVisible('#bv-r-dns') && (await tekst('#bv-r-dns-s')) === 'Uit' && await page.isVisible('#bv-r-gebruik') && (await tekst('#bv-r-gebruik-s')).includes('3 keer') && (await tekst('#bv-r-gebruik-s')).includes('1 met het scherm uit'), 'rijen op het overzicht: standaard uit, en het gebruik van microfoon en camera');

    // Standaard uit; aanzetten vraagt eerst, dan de toestemming van Android
    await page.click('#bv-r-dns'); await wacht(150);
    ok(await page.evaluate(() => current === 'veiligdns') && (await page.getAttribute('#bvd-aan', 'aria-checked')) === 'false' && await page.isHidden('#bvd-oud'), 'de Servercontrole staat standaard uit');
    ok(await page.isVisible('#bvd-grens') && (await tekst('#bvd-grens')).includes('geen garantie') && await page.isVisible('#bvd-vpn') && (await tekst('#s-veiligdns')).includes('Uitzetten kan altijd met één tik') && (await tekst('#s-veiligdns')).includes('in de melding'), 'zichtbaar: hoe je hem altijd uitzet');
    await page.click('#bvd-aan'); await wacht(100);
    ok(await page.isVisible('#modal') && (await tekst('#modal-text')).includes('alleen op je telefoon'), 'aanzetten: eerst een vraag met wat het doet');
    await page.click('#modal-cancel'); await wacht(80);
    ok((await page.getAttribute('#bvd-aan', 'aria-checked')) === 'false' && (await calls()).length === 0, 'annuleren: niets veranderd');
    await page.click('#bvd-aan'); await wacht(80);
    await page.click('#modal-ok'); await wacht(300);
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["zet",true]' && (await page.getAttribute('#bvd-aan', 'aria-checked')) === 'true' && (await tekst('#bvd-stand')).includes('buitenom'), 'na de toestemming: aan, en het internet gaat er buitenom');
    ok((await tekst('#bvd-cijfers')).includes('12 vragen'), 'cijfers: hoeveel vragen gezien');

    // De apps en hun servers; een treffer staat bovenaan; namen als tekst
    await page.evaluate(() => uiOpenTo($('#bvd-apps'))); // tabblad Per app
    const apps = await page.evaluate(() => [...document.querySelectorAll('#bvd-apps .bv-app')].map(b => ({ t: b.querySelector('b').textContent, hoog: b.classList.contains('hoog'), h: b.getBoundingClientRect().height })));
    ok(apps.length === 3 && apps[0].hoog && apps[0].t.includes('<img') && apps.every(a => a.h >= 44), 'drie apps, de app met een server op een lijst bovenaan, tikvlak 44 px');
    ok(await page.evaluate(() => !window.__bvXss && !document.querySelector('#s-veiligdns img')), 'een naam met HTML staat er als tekst');
    await page.click('#bvd-apps .bv-app'); await wacht(150);
    ok(await page.evaluate(() => current === 'veiligdnsapp') && (await tekst('#bvda-titel')).includes('Eigen <b>app</b>') && (await tekst('#bvda-stand')) === 'Eén server.', 'een app: de naam als tekst en het aantal servers');
    ok((await tekst('#bvda-lijst')).includes('c2.<img') && (await tekst('#bvda-lijst')).includes('Server van bekende spyware: Spyware <b>X</b>') && await page.evaluate(() => !window.__bvXss && !document.querySelector('#s-veiligdnsapp img, #s-veiligdnsapp b b')), 'de server en de lijst waar hij op staat, als tekst');
    await page.evaluate(() => goBack()); await wacht(120);
    ok(await page.evaluate(() => current === 'veiligdns'), 'terug naar de Servercontrole');

    // Privé-DNS vast ingesteld: een waarschuwing die naar de netwerkinstellingen gaat
    await page.evaluate(() => { Android._bvdInit().privedns = 'dns.voorbeeld.example'; bvdRender(); });
    ok(await page.opScherm('#bvd-prive') && (await tekst('#bvd-prive-s')).includes('dns.voorbeeld.example'), 'Privé-DNS vast: een waarschuwing met de naam');
    await page.click('#bvd-prive');
    ok(JSON.stringify(await page.evaluate(() => Android._bvInit().calls.slice(-1)[0])) === '["open","netwerk",""]', 'de waarschuwing opent de netwerkinstellingen');
    await page.click('#bvd-vpn');
    ok(JSON.stringify(await page.evaluate(() => Android._bvInit().calls.slice(-1)[0])) === '["open","vpn",""]', 'VPN-instellingen van Android');

    // Wissen vraagt eerst
    await page.click('#bvd-wis'); await wacht(80);
    await page.click('#modal-ok'); await wacht(120);
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["wis"]' && await page.evaluate(() => !document.querySelectorAll('#bvd-apps .bv-app').length) && await page.isHidden('#bvd-wis'), 'wissen: de lijst is leeg');

    // Uitzetten: één tik, zonder vraag
    await page.click('#bvd-aan'); await wacht(120);
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["zet",false]' && (await page.getAttribute('#bvd-aan', 'aria-checked')) === 'false', 'uitzetten: één tik, zonder vraag');
    await page.evaluate(() => { const d = Android._bvdInit(); d.uitReden = 'vangnet'; bvdRender(); });
    ok((await tekst('#bvd-stand')).includes('lukte niet'), 'uitgezet door het vangnet: dat staat er');

    // Microfoon en camera
    await page.evaluate(() => { show('veilig'); show('veiliggebruik'); }); await wacht(150);
    const g = await page.evaluate(() => [...document.querySelectorAll('#bvg-lijst .bv-gebruik')].map(b => ({ t: b.textContent, op: b.classList.contains('opvallend') })));
    ok(g.length === 3 && g[0].t.includes('Camera') && g[0].t.includes('<img') && !g[0].op && g[1].t.includes('Microfoon') && g[1].t.includes('scherm uit') && g[1].op, 'nieuwste eerst; microfoon met het scherm uit valt op');
    ok(g[2].t.includes('Tools nam zelf op') && !g[2].op, 'een opname van Tools zelf valt niet op');
    ok(await page.evaluate(() => !window.__bvXss && !document.querySelector('#s-veiliggebruik img')) && await page.isVisible('#bvg-dns') && (await tekst('#bvg-stand')).includes('Servercontrole'), 'app-naam als tekst; uit = de knop naar de Servercontrole');
    await page.click('#bvg-wis'); await wacht(80); await page.click('#modal-ok'); await wacht(100);
    ok((await tekst('#bvg-lijst')).includes('Nog niets bijgehouden') && await page.isHidden('#bvg-wis'), 'overzicht gewist');

    // De nieuwe bevindingen: uitleg en actie
    await page.evaluate(() => {
      const st = Android._bvInit();
      st.bev.push({ id: 'server:nl.voorbeeld.eigenapp', soort: 'server', ernst: 'hoog', pkg: 'nl.voorbeeld.eigenapp', naam: 'Eigen app', bekend: 'Spyware X', namen: ['c2.voorbeeld.example'], titel: 'Eigen app zocht een server van bekende spyware op' },
        { id: 'doorschakel', soort: 'doorschakel', ernst: 'midden', pkg: '', naam: '', titel: 'Al je oproepen worden doorgeschakeld' },
        { id: 'sim:abc', soort: 'sim', ernst: 'midden', pkg: '', naam: '', wat: 'provider', titel: 'Er zit een andere SIM of provider in dan bij je vorige eigen scan' });
      st.gescand = true; show('veilig');
    }); await wacht(150);
    await page.evaluate(() => bvItemOpen('server:nl.voorbeeld.eigenapp')); await wacht(100);
    ok((await tekst('#bvi-uitleg')).includes('Spyware X') && (await tekst('#bvi-extra')).includes('c2.voorbeeld.example'), 'server van spyware: de lijst en de server');
    await page.evaluate(() => { goBack(); bvItemOpen('doorschakel'); }); await wacht(100);
    ok((await tekst('#bvi-advies')).includes('##002#') && (await tekst('#bvi-actie')) === 'Code *#21# klaarzetten', 'doorschakelen: de codes, en een knop die *#21# klaarzet');
    await page.click('#bvi-actie');
    ok(JSON.stringify(await page.evaluate(() => Android._bvInit().calls.slice(-1)[0])) === '["open","bel21",""]', 'de knop zet de code klaar (bellen doet Rene zelf)');
    await page.evaluate(() => { goBack(); bvItemOpen('sim:abc'); }); await wacht(100);
    ok((await tekst('#bvi-uitleg')).includes('andere provider') && (await tekst('#bvi-advies')).includes('provider'), 'SIM: wat er veranderde en wat je dan doet');

    // Een oudere app: geen rijen, en op het scherm de vraag om bij te werken
    await page.evaluate(() => { Android._bvdOud = true; show('home'); show('veilig'); }); await wacht(120);
    ok(await page.isHidden('#bv-r-dns') && await page.isHidden('#bv-r-gebruik'), 'zonder Servercontrole (oudere app of Android 9): geen rijen');
    await page.evaluate(() => show('veiligdns')); await wacht(100);
    ok(await page.isVisible('#bvd-oud') && await page.isHidden('#bvd-kaart'), 'het scherm zegt dat het niet kan');
    await page.close();
  }
  await browser.close();
  console.log('errors', JSON.stringify(errors));
  process.exit(errors.length ? 1 : 0);
})();
