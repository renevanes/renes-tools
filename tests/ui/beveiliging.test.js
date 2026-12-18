// Beveiligingscheck: scannen, bevindingen (ernst, uitleg, actie, in orde markeren), apps en wat ze mogen, dataverbruik,
// zelf nakijken, de lijst met bekende stalkerware, en de bewaking via Signalen. Namen van apps blijven tekst.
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
    const calls = () => page.evaluate(() => Android._bvInit().calls);
    await page.goto('file://' + path.join(__dirname, 'ui/index.html'));
    await wacht(250);

    ok(await page.evaluate(() => HOME_DEFAULT.groups.find(g => g.name === 'Slim').tools.includes('veilig') && TILE_TOOL['tile-veilig'] === 'veilig' && !!TOOLS.veilig && UI_TOOL_ICONS.veilig === 'shield'
      && BACK.veilig === 'home' && ['veiligitem', 'veiligapps', 'veilignet', 'veiligzelf', 'veiligset'].every(s => BACK[s] === 'veilig' && !!document.getElementById('s-' + s))), 'aangemeld: groep, tegel, TOOLS, pictogram, schermen en terug');
    await page.evaluate(() => { bv.eerste = true; }); // eerst de stand zonder scan bekijken
    await page.click('#tile-veilig');
    await wacht(150);
    ok(await page.evaluate(() => current === 'veilig'), 'tegel opent de Beveiligingscheck');
    ok((await tekst('#bv-priv')).includes('categorieën en aantallen') && (await tekst('#bv-priv')).includes('niet bewijzen'), 'zichtbaar: alles op de telefoon, en wat een scan niet kan');
    ok((await tekst('#bv-stand')).includes('nog niet gescand') && await page.isHidden('#bv-bevindingen') && await page.isHidden('#bv-veranderd'), 'vóór de eerste scan: nog niets');

    // Scannen: zichtbaar bezig, daarna de uitkomst
    // ruim (1,5 s), zodat de tussenstand onder belasting niet al voorbij is; daarna op de uitkomst wachten
    await page.evaluate(() => { Android._bv.traag = 1500; });
    await page.click('#bv-scan');
    await page.waitForFunction(() => !$('#bv-bezig').hidden && getComputedStyle($('#bv-bezig')).display !== 'none', null, { timeout: 1200 }).catch(() => {});
    ok(await page.isVisible('#bv-bezig') && (await tekst('#bv-bezig')).includes('Bezig met scannen') && await page.isDisabled('#bv-scan'), 'tijdens het scannen: zichtbaar bezig, knop uit');
    await page.waitForFunction(() => !$('#bv-scan').disabled, null, { timeout: 8000 }).catch(() => {}); await wacht(100);
    await page.evaluate(() => { Android._bv.traag = 300; });
    ok(await page.isHidden('#bv-bezig') && (await tekst('#bv-stand')).includes('2 ernstige bevindingen') && await page.evaluate(() => $('#bv-kaart').classList.contains('hoog')), 'na de scan: twee ernstige bevindingen op de kaart');
    ok((await tekst('#bv-wanneer')).includes('212 apps') && (await tekst('#bv-wanneer')).includes('3 punten om naar te kijken') && (await tekst('#bv-wanneer')).includes('1 ter info'), 'onder de stand: wanneer, hoeveel apps en de rest');
    ok(await page.isVisible('#bv-veranderd') && (await tekst('#bv-erbij')).includes('System Service') && await page.isHidden('#bv-weg'), 'sinds de vorige scan: wat erbij kwam');
    const rijen = await page.evaluate(() => [...document.querySelectorAll('#bv-lijst .bv-item')].map(b => ({ id: b.dataset.id, ernst: b.className, label: b.querySelector('.bv-label').textContent, t: b.querySelector('b').textContent, h: b.getBoundingClientRect().height })));
    ok(rijen.length === 6 && rijen[0].ernst.includes('hoog') && rijen[0].label === 'Ernstig' && rijen[2].label === 'Let op' && rijen[5].label === 'Ter info' && rijen.every(r => r.h >= 44), 'zes bevindingen, zwaarste eerst, elk met de ernst in woorden en een tikvlak van 44 px');
    ok(rijen[5].t.includes('<img') && await page.evaluate(() => !window.__bvXss && !document.querySelector('#s-veilig img, #s-veilig script')), 'een app-naam met HTML staat er als tekst');
    ok((await tekst('#bv-r-apps-s')).includes('6 apps') && (await tekst('#bv-r-apps-s')).includes('1 niet uit een winkel'), 'rij Apps: de stand, niet afgekapt');

    // Een bevinding: uitleg, wat je kunt doen, over de app, en het scherm van Android
    await page.click('#bv-lijst .bv-item[data-id="stalkerware:com.systemservice"]');
    await wacht(120);
    ok(await page.evaluate(() => current === 'veiligitem') && (await tekst('#bvi-ernst')) === 'Ernstig' && (await tekst('#bvi-uitleg')).includes('TheTruthSpy') && (await tekst('#bvi-uitleg')).includes('ondertekening'), 'bekende stalkerware: uitleg met de naam van de lijst, herkend aan de ondertekening');
    ok((await tekst('#bvi-advies')).includes('niet meteen weg') && (await tekst('#bvi-advies')).includes('Veilig Thuis'), 'advies: eerst je veiligheid, dan weghalen');
    const dl = await tekst('#bvi-dl');
    ok(dl.includes('com.systemservice') && dl.includes('Herkomst onbekend') && dl.includes('Toegankelijkheid') && dl.includes('Sms') && dl.includes('nee'), 'over de app: technische naam, herkomst, toegang en geen pictogram');
    await page.click('#bvi-actie');
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["open","app","com.systemservice"]' && await page.isHidden('#bvi-appknop'), 'de knop opent de app in de instellingen van Android');
    await page.evaluate(() => goBack()); await wacht(100);
    await page.click('#bv-lijst .bv-item[data-id="ca:0123456789ABCDEF"]'); await wacht(120);
    ok((await tekst('#bvi-extra')).includes('<script>') && await page.evaluate(() => !window.__bvXss && !document.querySelector('#s-veiligitem script')) && await page.isHidden('#bvi-app'), 'een certificaatnaam met HTML staat er als tekst; geen app-kaart');
    await page.click('#bvi-actie');
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["open","ca",""]', 'certificaten: het juiste scherm van Android');
    await page.evaluate(() => goBack()); await wacht(100);
    await page.click('#bv-lijst .bv-item[data-id="a11y:com.voorbeeld.wachtwoorden"]'); await wacht(120);
    ok(await page.isVisible('#bvi-appknop') && (await tekst('#bvi-actie')).includes('Open in de instellingen'), 'toegankelijkheid: het scherm van Android, en de app apart');
    await page.click('#bvi-actie'); await page.click('#bvi-appknop');
    ok(JSON.stringify((await calls()).slice(-2)) === '[["open","a11y","com.voorbeeld.wachtwoorden"],["open","app","com.voorbeeld.wachtwoorden"]]', 'beide knoppen openen wat ze zeggen');

    // In orde markeren: telt niet meer mee, staat apart, en is terug te draaien
    ok(await page.isVisible('#bvi-ok-hint') && (await tekst('#bvi-ok')) === 'Dit is in orde', 'in orde: met uitleg wat dat betekent');
    await page.click('#bvi-ok'); await wacht(150);
    ok(await page.evaluate(() => current === 'veilig') && (await tekst('#bv-wanneer')).includes('2 punten om naar te kijken') && await page.evaluate(() => document.querySelectorAll('#bv-lijst .bv-item').length === 5)
      && await page.isVisible('#bv-inorde') && (await tekst('#bv-inorde-kop')).includes('Eén bevinding in orde'), 'gemarkeerd: uit de lijst en uit de telling, apart onder In orde');
    await page.click('#bv-set'); await wacht(120);
    ok(await page.evaluate(() => current === 'veiligset') && (await tekst('#bvs-inorde')).includes('Wachtwoorden'), 'bij de instellingen staat wat in orde is');
    await page.click('#bvs-inorde .bv-item'); await wacht(120);
    ok((await tekst('#bvi-ernst')) === 'In orde gemarkeerd' && (await tekst('#bvi-ok')) === 'Toch weer meetellen' && await page.isHidden('#bvi-ok-hint'), 'een bevinding die in orde is, kan weer meetellen');
    await page.click('#bvi-ok'); await wacht(120);
    ok((await tekst('#bvi-ernst')) === 'Let op' && await page.evaluate(() => !Android._bv.vertrouwd['a11y:com.voorbeeld.wachtwoorden']), 'teruggedraaid: telt weer mee');

    // Instellingen: bewaking via Signalen, de lijst
    await page.evaluate(() => { show('veilig'); show('veiligset'); }); await wacht(120);
    ok((await page.getAttribute('#bvs-bewaking', 'aria-checked')) === 'false' && (await tekst('#bvs-bewaking-s')).startsWith('Uit') && await page.isHidden('#bvs-signalen'), 'bewaking staat uit, en dat staat er');
    await page.click('#bvs-bewaking'); await wacht(120);
    ok((await page.getAttribute('#bvs-bewaking', 'aria-checked')) === 'true' && (await tekst('#bvs-bewaking-s')).includes('elke 6 uur') && await page.isVisible('#bvs-signalen')
      && await page.evaluate(() => { const b = Android._sn.bronnen.find(x => x.soort === 'beveiliging'); return !!b && b.aan && b.belangrijk && b.melden === 'direct' && !b.wifi; }), 'bewaking aan: een bron in Signalen, belangrijk en direct');
    await page.click('#bvs-bewaking'); await wacht(120);
    ok((await page.getAttribute('#bvs-bewaking', 'aria-checked')) === 'false' && await page.evaluate(() => Android._sn.bronnen.find(x => x.soort === 'beveiliging').aan === false), 'bewaking uit: de bron blijft, maar staat uit');
    ok((await tekst('#bvs-lijst')).includes('149 bekende apps') && (await tekst('#bvs-lijst')).includes('met de app meekwam') && (await page.getAttribute('#bvs-vanzelf', 'aria-checked')) === 'true', 'de lijst: hoeveel, en dat het de meegeleverde is');
    await page.evaluate(() => { Android._bv.traag = 300; });
    await page.click('#bvs-bijwerken');
    ok((await tekst('#bvs-lijst')).includes('Bezig met ophalen') && await page.isDisabled('#bvs-bijwerken'), 'lijst bijwerken: zichtbaar bezig');
    await wacht(500);
    ok((await tekst('#bvs-lijst')).includes('Opgehaald op') && (await tekst('#toast')).includes('bijgewerkt'), 'lijst bijgewerkt: de datum staat erbij');
    await page.evaluate(() => { Android._bv.traag = 30; Android._bv.lijstFout = 'De lijst ophalen lukte niet. Probeer het later opnieuw.'; });
    await page.click('#bvs-bijwerken'); await wacht(200);
    ok((await tekst('#toast')).includes('lukte niet') && (await tekst('#bvs-lijst')).includes('Opgehaald op'), 'mislukt: de melding, en de vorige lijst blijft');
    await page.click('#bvs-vanzelf');
    ok((await page.getAttribute('#bvs-vanzelf', 'aria-checked')) === 'false' && await page.evaluate(() => Android._bv.vanzelf === false), 'vanzelf bijwerken is uit te zetten');

    // Apps en wat ze mogen
    await page.evaluate(() => { show('veilig'); show('veiligapps'); }); await wacht(120);
    const apps = async () => page.evaluate(() => [...document.querySelectorAll('#bva-lijst .bv-app')].map(b => b.querySelector('b').textContent));
    ok((await apps()).length === 5 && (await apps())[0] === 'System Service' && (await tekst('#bva-lijst')).includes('Herkomst onbekend · zonder pictogram') && (await tekst('#bva-stand')).includes('5 apps'), 'met toegang: vijf apps, de meeste toegang bovenaan');
    await page.click('#bva-filter [data-f="buiten"]');
    ok((await apps()).length === 1 && await page.evaluate(() => !window.__bvXss && !document.querySelector('#s-veiligapps img')), 'niet uit een winkel: één, de naam met HTML als tekst');
    await page.click('#bva-filter [data-f="verborgen"]');
    ok((await apps()).join() === 'System Service', 'zonder pictogram: één');
    await page.click('#bva-filter [data-f="alle"]');
    ok((await apps()).length === 6 && (await tekst('#bva-lijst')).includes('Geen gevoelige toegang'), 'alle: zes, ook zonder toegang');
    await page.click('#bva-lijst .bv-app[data-pkg="com.voorbeeld.spel"]');
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["open","app","com.voorbeeld.spel"]', 'een tik opent de app in de instellingen');
    await page.evaluate(() => { const st = Android._bvInit(); for (let i = 0; i < 250; i++) st.apps.push(Object.assign({}, st.apps[0], { pkg: 'com.veel.app' + i, naam: 'App ' + i })); bvLaad(); bvaFilter('alle'); });
    ok((await apps()).length === 15 && await page.isVisible('#bva-meer .ui-pager'), 'een lange lijst: één pagina van 15, met paginanummers');
    await page.click('#bva-meer [aria-label="Volgende pagina"]');
    ok((await apps()).length === 15 && (await tekst('#bva-meer')).includes('16–30'), 'volgende pagina: de volgende 15');
    await page.evaluate(() => { const st = Android._bvInit(); st.apps = st.apps.slice(0, 6); bvLaad(); });

    // Dataverbruik per app
    await page.evaluate(() => { show('veilig'); show('veilignet'); }); await wacht(200);
    const net = await page.evaluate(() => [...document.querySelectorAll('#bvn-lijst .bv-net')].map(b => ({ t: b.querySelector('b').textContent, s: b.querySelector('small').textContent, op: b.classList.contains('op') })));
    ok(net.length === 3 && net[0].t === 'System Service' && net[0].op && net[0].s.includes('staat bij de bevindingen') && net[0].s.includes('700') && !net[1].op && await page.isHidden('#bvn-toegang'), 'verbruik: meeste verstuurd bovenaan, een app uit de bevindingen valt op');
    ok(await page.evaluate(() => !window.__bvXss && !document.querySelector('#s-veilignet img')) && JSON.stringify((await calls()).slice(-1)[0]) === '["verbruik",7]', 'namen als tekst; standaard zeven dagen');
    await page.selectOption('#bvn-dagen', '30'); await wacht(150);
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["verbruik",30]', 'een andere periode haalt opnieuw op');
    await page.evaluate(() => { Android._bv.gebruik = false; bvnLaad(); }); await wacht(150);
    ok(await page.isVisible('#bvn-toegang') && await page.evaluate(() => !document.querySelector('#bvn-lijst .bv-net')), 'zonder toegang tot gebruik: een balk in plaats van de lijst');
    await page.click('#bvn-toegang');
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["open","gebruik",""]', 'de balk opent het scherm van Android');

    // Zelf nakijken: de codes worden alleen klaargezet, de rest opent het juiste scherm
    await page.evaluate(() => { show('veilig'); show('veiligzelf'); }); await wacht(120);
    ok(await page.evaluate(() => { const st = [...document.querySelectorAll('#s-veiligzelf details.bvz-stap')]; return st.length === 7 && st.every(d => !d.open && d.querySelector('summary .bvz-stand')); }),
      'zelf nakijken: zeven ingeklapte stappen met hun stand in de kop, geen lange lijst');
    await page.evaluate(() => document.querySelectorAll('#s-veiligzelf details.bvz-stap').forEach(d => { d.open = true; }));
    await page.click('#bvz-21'); await page.click('#bvz-002'); await page.click('#bvz-pp'); await page.click('#bvz-privacy');
    ok(JSON.stringify((await calls()).slice(-4).map(c => c[1])) === '["bel21","bel002","playprotect","privacy"]', 'doorschakelen, Play Protect en privacy: vaste schermen');
    await page.click('#bvz-google');
    ok(await page.evaluate(() => Android._lastUrl === 'https://myaccount.google.com/device-activity'), 'apparaten van je Google-account: het vaste adres');
    await page.click('#bvz-google-check');
    ok(await page.evaluate(() => Android._lastUrl === 'https://myaccount.google.com/security-checkup'), 'accountcontrole opent de officiële Google-pagina');
    await page.click('#bvz-google-links');
    ok(await page.evaluate(() => Android._lastUrl === 'https://myaccount.google.com/connections'), 'appkoppelingen openen de officiële Google-pagina');
    ok((await tekst('#bvz-veilig')).includes('Veilig Thuis') && (await tekst('#bvz-veilig')).includes('0800-2000') && await page.locator('#bvz-veilig').isVisible(), 'hulp als je je onveilig voelt staat er zichtbaar');
    await page.locator('#s-veiligzelf details.help > summary').click();
    ok((await tekst('#s-veiligzelf details.help[open]')).includes('Veilig Thuis') && (await tekst('#s-veiligzelf details.help[open]')).includes('0800-2000'), 'hulp bij vermoedelijk meekijken is vindbaar');
    await page.locator('input[data-bvz="accounts"]').check();
    ok(await page.evaluate(() => { const d = document.querySelector('input[data-bvz="accounts"]').closest('details'); return !d.open && d.classList.contains('done') && /Nagekeken|Checked/.test(d.querySelector('.bvz-stand').textContent); }),
      'een nagekeken stap klapt in en zegt Nagekeken');
    ok((await tekst('#bvz-voortgang')).includes('1 van 7') && await page.evaluate(() => !WS_SKIP.test('bvZelf') && JSON.stringify(store.get('bvZelf', {})) === '{"accounts":true}'), 'zelf nagekeken telt alleen mee in de checklist en gaat mee in de Tools-backup');
    await page.click('#bvz-trackers');
    ok(await page.evaluate(() => current === 'apparaten' && apTabNow === 'tr'), 'de trackerknop opent de bestaande Trackers-tab');
    await page.evaluate(() => goBack());
    ok(await page.evaluate(() => current === 'veiligzelf') && await page.locator('input[data-bvz="accounts"]').isChecked() && (await tekst('#bvz-voortgang')).includes('1 van 7'), 'de vinkjes blijven behouden');
    await page.click('#bvz-opnieuw');
    ok(!await page.locator('input[data-bvz="accounts"]').isChecked() && (await tekst('#bvz-voortgang')).includes('0 van 7')
      && !(await calls()).some(c => c[0] === 'vertrouw' && c[1] === 'accounts'), 'opnieuw beginnen verandert geen scanbevinding');

    // Mislukte scan, niets gevonden, en een oudere app zonder de brug
    await page.evaluate(() => { Android._bv.mislukt = true; Android._bv.traag = 30; show('veilig'); bvScan(); }); await wacht(200);
    ok((await tekst('#toast')).includes('mislukt') && (await tekst('#bv-stand')).includes('ernstige'), 'een mislukte scan: de melding, de vorige uitkomst blijft');
    await page.evaluate(() => { const st = Android._bvInit(); st.mislukt = false; st.bev = []; st.veranderd = { erbij: [], weg: [] }; bvScan(); }); await wacht(200);
    ok((await tekst('#bv-stand')) === 'Niets verdachts gevonden' && await page.evaluate(() => $('#bv-kaart').classList.contains('goed')) && await page.isHidden('#bv-bevindingen') && await page.isHidden('#bv-veranderd'), 'niets gevonden: dat staat er, zonder lege lijsten');
    // Een scan die niet hier gestart is (de bewaking): het scherm kijkt zelf opnieuw; een onbekende soort geeft geen fout
    await page.evaluate(() => { const st = Android._bvInit(); st.bezig = true; show('home'); show('veilig'); setTimeout(() => { st.bezig = false; }, 300); });
    ok(await page.isVisible('#bv-bezig'), 'een scan van de bewaking: zichtbaar bezig');
    await wacht(3200);
    ok(await page.isHidden('#bv-bezig') && !(await page.isDisabled('#bv-scan')), 'en daarna vanzelf weer klaar, zonder het scherm opnieuw te openen');
    await page.evaluate(() => { const st = Android._bvInit(); st.bev = [{ id: 'constructor:x', soort: 'constructor', ernst: 'midden', pkg: '', naam: '', titel: 'Onbekende soort' }, { id: 'stalkerware:a.b', soort: 'stalkerware', ernst: 'hoog', pkg: 'a.b', naam: 'AB', bekend: '<b>Lijstnaam</b>', zeker: false, titel: 'AB staat op de lijst' }]; bvLaad(); bvItemOpen('constructor:x'); }); await wacht(120);
    ok(await page.evaluate(() => current === 'veiligitem') && (await tekst('#bvi-titel')) === 'Onbekende soort' && await page.isHidden('#bvi-actie'), 'een soort die deze interface niet kent: de titel, zonder fout');
    await page.evaluate(() => { goBack(); bvItemOpen('stalkerware:a.b'); }); await wacht(120);
    ok((await tekst('#bvi-uitleg')).includes('technische naam') && (await tekst('#bvi-uitleg')).includes('<b>Lijstnaam</b>') && await page.evaluate(() => !document.querySelector('#bvi-uitleg b')), 'alleen op naam herkend: dat staat er; de naam van de lijst is tekst');
    await page.evaluate(() => { const st = Android._bvInit(); st.bev = []; goBack(); bvScan(); }); await wacht(200);
    // De eerste keer openen zonder uitkomst: Tools scant meteen, één keer
    await page.evaluate(() => { const st = Android._bvInit(); st.gescand = false; st.calls = []; bv.eerste = false; show('home'); show('veilig'); }); await wacht(200);
    ok((await calls()).filter(c => c[0] === 'scan').length === 1 && (await tekst('#bv-stand')) === 'Niets verdachts gevonden', 'de eerste keer scant Tools meteen');
    await page.evaluate(() => { const st = Android._bvInit(); st.gescand = false; show('home'); show('veilig'); }); await wacht(200);
    ok((await calls()).filter(c => c[0] === 'scan').length === 1 && (await tekst('#bv-stand')).includes('nog niet gescand'), 'maar niet elke keer opnieuw');
    await page.evaluate(() => {
      const st = Android._bvInit();
      st.gescand = true;
      st.bev = [{ id: 'a11y:a.b', soort: 'a11y', ernst: 'midden', naam: 'Test', titel: 'Test', versie: 'eerste' }];
      bvLaad(); bvItemOpen('a11y:a.b');
      st.bev[0].versie = 'gewijzigd';
      bvLaad(); // achtergrondantwoord kan het model bijwerken zonder dat de detailkaart opnieuw is getekend
    });
    await page.click('#bvi-ok'); await wacht(150);
    ok((await tekst('#toast')).includes('huidige bevinding') && !await page.evaluate(() => Android._bv.vertrouwd['a11y:a.b']), 'een intussen gewijzigde bevinding moet opnieuw worden beoordeeld');
    await page.evaluate(() => { Android._bv.bev = []; goBack(); });
    // Gedeeltelijke dekking, beschadigde opslag en bekend herstel
    await page.evaluate(() => { const st = Android._bvInit(); st.onleesbaar = true; show('home'); show('veilig'); }); await wacht(150);
    ok((await tekst('#bv-stand')).includes('niet leesbaar'), 'onleesbare scan wordt niet als in orde getoond');
    await page.evaluate(() => { const st = Android._bvInit(); st.controles = { apps: 'gecontroleerd', playprotect: 'onbekend' }; bvScan(); }); await wacht(200);
    ok((await tekst('#bv-stand')).includes('uitgevoerde controles') && !await page.evaluate(() => $('#bv-kaart').classList.contains('goed')), 'beperkte dekking krijgt geen groen oordeel');
    await page.locator('#bv-controles summary').click();
    ok((await tekst('#bv-controlelijst')).includes('Play Protect') && (await tekst('#bv-controlelijst')).includes('Niet uitleesbaar'), 'dekking per controle');
    await page.evaluate(() => { const st = Android._bvInit(); st.keuzesOnleesbaar = true; st.rapportRepo = 'eigen/prive'; show('veiligset'); }); await wacht(150);
    await page.click('#bvs-herstel'); await page.click('#modal-ok'); await wacht(150);
    ok(await page.isHidden('#bvs-herstel') && await page.evaluate(() => !Android._bv.keuzesOnleesbaar), 'onleesbare keuzes herstellen na bevestiging');

    // Scanrapport bevat aantallen, bestemming is zichtbaar en delen vraagt een bevestiging.
    await page.evaluate(() => uiOpenTo($('#bvr-details')));
    await page.locator('#bvr-details summary').click();
    ok((await tekst('#bvr-bestemming')).includes('eigen/prive') && (await tekst('#bvr-inhoud')).includes('"zichtbareApps": 212'), 'rapport met aantallen en zichtbare bestemming');
    await page.click('#bvr-stuur'); await page.click('#modal-cancel');
    ok(!(await calls()).some(c => c[0] === 'rapport'), 'annuleren verstuurt niets');
    await page.click('#bvr-stuur'); await page.click('#modal-ok'); await wacht(250);
    ok((await calls()).filter(c => c[0] === 'rapport').length === 1 && await page.isDisabled('#bvr-stuur'), 'dezelfde scan wordt na geslaagd versturen niet opnieuw aangeboden');
    await page.click('#bvr-auto'); await page.click('#modal-ok');
    ok((await page.getAttribute('#bvr-auto', 'aria-checked')) === 'true', 'automatisch versturen vraagt bevestiging');
    await page.click('#bvr-auto');
    ok((await page.getAttribute('#bvr-auto', 'aria-checked')) === 'false', 'automatisch versturen is direct uit te zetten');
    await page.evaluate(() => {
      const st = Android._bvInit();
      st.controles = { wifi: 'nvt', scanMeldingen: 'bevinding', ontwikkelaar: 'gecontroleerd' };
      st.bev = [
        { id: 'scanMeldingen:kanaal', soort: 'scanMeldingen', ernst: 'midden', reden: 'kanaal', titel: 'Meldingen tegengehouden' },
        { id: 'wifi:open', soort: 'wifi', ernst: 'midden', wifi: 'open', titel: 'Open wifi' }
      ];
      show('veilig');
    });
    ok((await tekst('#bv-controlelijst')).includes('Bewakingsmeldingen') && (await tekst('#bv-controlelijst')).includes('Niet van toepassing'), 'nieuwe controles en niet van toepassing zijn zichtbaar');
    await page.click('#bv-lijst .bv-item[data-id="scanMeldingen:kanaal"]');
    ok((await tekst('#bvi-uitleg')).includes('meldingskanaal van Signalen'), 'gebrek aan meldingen benoemt de oorzaak');
    await page.click('#bvi-actie');
    ok(JSON.stringify((await calls()).slice(-1)[0]) === '["open","scankanaal",""]', 'melddetail opent het juiste Android-kanaal');
    await page.evaluate(() => { goBack(); bvItemOpen('wifi:open'); });
    ok(await page.isHidden('#bvi-ok') && await page.isVisible('#bvi-dag'), 'wifi kan alleen tijdelijk in orde worden gemarkeerd');
    // Signalen: een bericht van de Beveiligingscheck opent de tool
    ok(await page.evaluate(() => snDoel({ open: 'veilig' }) === 'Beveiligingscheck' && snSoortKan('beveiliging') && !!SN_SOORTEN.beveiliging && SN_ELKE.beveiliging === 6), 'Signalen kent de bron en kan de Beveiligingscheck openen');
    await page.evaluate(() => { const b = Android.bvStaat; Android.bvStaat = undefined; show('home'); show('veilig'); Android.bvStaat = b; }); await wacht(120);
    ok(await page.isVisible('#bv-oud') && await page.isHidden('#bv-scan') && await page.isHidden('#bv-kaart'), 'een oudere app: de vraag om bij te werken, geen knop');
    await page.close();
  }
  await browser.close();
  console.log('errors', JSON.stringify(errors));
  process.exit(errors.length ? 1 : 0);
})();
