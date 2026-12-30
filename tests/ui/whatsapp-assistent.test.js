// WhatsApp-assistent (wens van Rene, 29-12-2026): instappen in stappen, wie wacht op antwoord, afspraken en taken, één chat
// (samenvatting, berichten), een antwoord laten uitwerken en versturen (via de melding of WhatsApp open), een chat niet
// lezen, de instellingen, en van een bericht in Signalen naar de chat. Tekst van anderen staat er alleen als tekst.
const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const errs = [];
  const ok = (c, m) => { console.log((c ? '✓ ' : '✗ ') + m); if (!c) errs.push(m); };
  const URL = 'file://' + require('path').join(__dirname, 'ui', 'index.html');
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    pg.on('pageerror', e => errs.push(e.message));
    pg.on('dialog', d => { errs.push('dialoog: ' + d.message()); d.dismiss(); });
    await pg.goto(URL); await pg.rust();
    const tekst = s => pg.textContent(s), roep = naam => pg.evaluate(n => Android._wl.calls.filter(x => x[0] === n), naam);
    ok(await pg.evaluate(() => !!TOOLS.walive && BACK.walive === 'home' && BACK.wachat === 'walive' && BACK.waliveset === 'walive' && !!document.getElementById('tile-walive')), 'tool, tegel en terug geregistreerd');

    // ---------- instappen: één stap tegelijk ----------
    await pg.evaluate(() => { Android._wlInit(); Android._wl.inst.aan = false; Android._wl.toegang = false; Android._wl.model = false; show('walive'); }); await pg.rust();
    ok(await pg.isVisible('#wl-begin') && /Zet de assistent aan/.test(await tekst('#wl-stap')), 'uit: eerst aanzetten');
    await pg.click('#wl-stapknop'); await pg.rust();
    ok((await roep('instellen')).some(x => x[1].aan === true) && (await roep('toegang')).length === 1 && /meldingen lezen/.test(await tekst('#wl-stap')), 'aanzetten vraagt meteen de meldingentoegang');
    await pg.evaluate(() => { Android._wl.toegang = true; wlKijk(); }); await pg.rust();
    ok(/Download een taalmodel/.test(await tekst('#wl-stap')), 'terug uit Android met toegang: de volgende stap komt vanzelf');
    await pg.evaluate(() => { Android._wl.model = true; wlLaad(); wlRender(); }); await pg.rust();
    ok(!(await pg.isVisible('#wl-begin')), 'alles klaar: de kaart is weg');

    // ---------- de lijst ----------
    const rijen = () => pg.$$eval('#wl-lijst .wl-item', x => x.map(e => e.textContent));
    ok((await rijen()).length === 1 && /Kees Jansen/.test((await rijen())[0]) && /tekeningen meeneemt/.test((await rijen())[0]) && /Eén chat wacht op antwoord/.test(await tekst('#wl-stand')) && /nog niet gelezen/.test(await tekst('#wl-stand')), 'wie wacht, met waarop, en wat nog niet gelezen is');
    await pg.click('#wl-filter [data-f=punten]'); await pg.rust();
    ok((await rijen()).length === 2 && /Lunch bij de haven/.test((await rijen())[0]) && /12:30/.test((await rijen())[0]) && /Taak/.test((await rijen())[1]), 'afspraken en taken, met datum eerst');
    await pg.click('#wl-filter [data-f=alle]'); await pg.rust();
    const alle = await rijen();
    ok(alle.length === 3 && /Wordt niet gelezen/.test(alle[2]) && await pg.evaluate(() => !window.__wlXss && !document.querySelector('#wl-lijst b b, #wl-lijst img') && [...document.querySelectorAll('#wl-lijst b')].every(x => x.getAttribute('translate') === 'no')), 'alle chats; namen en berichten alleen als tekst, niet gelezen achteraan');
    await pg.click('#wl-nu'); await pg.rust();
    ok((await roep('analyse')).length === 1 && await pg.evaluate(() => !wl.bezig && /Of je een ladder hebt/.test(document.querySelector('#wl-lijst').textContent)), 'nu laten lezen: daarna staat er waar ze op wachten');
    // een ronde op de achtergrond: zichtbaar bezig, en vanzelf weer weg (die roept onWalive niet)
    await pg.evaluate(() => { Android._wl.loopt = true; Android._wl.stand++; wlKijk(); });
    ok(/leest de berichten/.test(await tekst('#wl-stand')), 'achtergrond bezig: dat staat er');
    await pg.evaluate(() => { Android._wl.loopt = false; wlKijk(); });
    ok(!/leest de berichten/.test(await tekst('#wl-stand')) && await pg.evaluate(() => !wl.bezig), 'achtergrond klaar: de balk gaat vanzelf weg');
    await pg.click('#wl-nu'); await pg.rust();
    ok((await roep('analyse')).length === 1 && /al gelezen/.test(await tekst('#toast')), 'niets nieuws: dat staat er');

    // het lezen lukte niet: dat staat er, en opnieuw proberen kan
    await pg.evaluate(() => { const c = Android._wl.chats[1]; c.mislukt = true; c.berichten.push({ t: Date.now(), van: 'Els', tekst: 'Iemand?', ik: false }); wlLaad(); wlRender(); });
    ok(/het lezen lukte niet/.test((await rijen()).join()) && /nog niet gelezen/.test(await tekst('#wl-stand')), 'een mislukte analyse is te zien');
    await pg.click('#wl-nu'); await pg.rust();
    ok((await roep('analyse')).length === 2 && !/lukte niet/.test((await rijen()).join()), 'en opnieuw te proberen');

    // ---------- één chat ----------
    await pg.click('#wl-lijst .wl-item[data-id=c0000000000000001]'); await pg.rust();
    ok(await pg.evaluate(() => current === 'wachat') && await tekst('#wlc-h1') === 'Kees Jansen' && /lunchen bij de haven/.test(await tekst('#wlc-sam')) && await pg.isVisible('#wlc-vraag'), 'de chat met samenvatting en vraag');
    ok(await pg.inputValue('#wlc-tekst') === 'Ja, die neem ik mee. Tot morgen!' && /meteen via WhatsApp weg/.test(await tekst('#wlc-hoe')) && !(await roep('antwoord')).length, 'het concept staat klaar, er is niets verstuurd');
    ok(await pg.evaluate(() => document.querySelectorAll('#s-wachat .big:not(.tonal):not(.ghost)').length === 1 && [...document.querySelectorAll('#s-wachat button')].filter(x => x.offsetParent).every(x => x.getBoundingClientRect().height >= 43.5)), 'één hoofdknop, tikvlakken groot genoeg');
    // het concept verandert niet terwijl je leest; opnieuw openen geeft het nieuwe
    await pg.evaluate(() => { const s = Android._wl; s.chats[0].analyse.concept = 'IETS ANDERS'; s.stand++; wlKijk(); }); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'Ja, die neem ik mee. Tot morgen!', 'een nieuw concept vervangt niet wat je net las');
    await pg.evaluate(() => { show('walive'); wlOpen('c0000000000000001'); }); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'IETS ANDERS', 'chat opnieuw geopend: het nieuwe concept');
    // van chat naar chat terwijl je in het vak staat: de tekst van de een komt nooit bij de ander
    await pg.fill('#wlc-tekst', 'alleen voor Kees'); await pg.focus('#wlc-tekst');
    await pg.evaluate(() => wlOpen('c0000000000000002')); await pg.rust();
    ok(await pg.evaluate(() => wl.chat.id === 'c0000000000000002' && $('#wlc-tekst').value !== 'alleen voor Kees'), 'andere chat: ander antwoordvak');
    await pg.evaluate(() => wlOpen('c0000000000000001')); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'alleen voor Kees', 'terug: je eigen tekst staat er nog');
    // laten uitwerken, stoppen en versturen
    await pg.fill('#wlc-tekst', 'zeg dat het goed is');
    await pg.click('#wlc-schrijf');
    ok(await pg.evaluate(() => $('#wlc-stuur').disabled && $('#wlc-tekst').readOnly && !$('#wlc-schrijft').hidden), 'tijdens het schrijven niet te versturen');
    await pg.waitForFunction(() => !wl.schrijft); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'Prima, tot dan!' && (await roep('concept'))[0][2] === 'zeg dat het goed is' && !(await roep('antwoord')).length, 'de aanwijzing gaat mee, het antwoord staat in het vak, niets verstuurd');
    await pg.click('#wlc-schrijf'); await pg.waitForFunction(() => !wl.schrijft); await pg.rust();
    ok((await roep('concept'))[1][2] === 'zeg dat het goed is', 'nog eens: de aanwijzing van Rene geldt weer, niet de tekst van het model');
    await pg.evaluate(() => { Android._wl.traag = 5000; $('#wlc-tekst').value = 'mijn tekst'; wlcTyp(); wlcSchrijf(); wlcSchrijf(); }); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'mijn tekst' && (await roep('conceptstop')).length === 1 && !(await pg.isDisabled('#wlc-stuur')), 'stoppen: je eigen tekst staat er weer');
    await pg.evaluate(() => { Android._wl.traag = 30; Android._wl.fout = 'Dat lukte niet.'; }); await pg.click('#wlc-stuur'); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'mijn tekst' && /lukte niet/.test(await tekst('#toast')), 'versturen mislukt: de tekst blijft');
    await pg.evaluate(() => { Android._wl.fout = ''; Android._wl.direct = false; wlcRender(false); }); await pg.rust();
    ok(/WhatsApp opent met je tekst/.test(await tekst('#wlc-hoe')), 'geen melding meer: dat staat er vooraf');
    await pg.click('#wlc-stuur'); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'mijn tekst' && await pg.isVisible('#wlc-klaar'), 'via WhatsApp zelf: Tools doet niet of het verstuurd is');
    await pg.evaluate(() => { Android._wl.direct = true; wlcRender(false); }); await pg.click('#wlc-stuur'); await pg.rust();
    ok((await roep('antwoord')).slice(-1)[0].slice(1, 3).join('|') === 'c0000000000000001|mijn tekst' && /Doorgegeven aan WhatsApp/.test(await tekst('#toast')) && await pg.inputValue('#wlc-tekst') === '' && !(await pg.isVisible('#wlc-klaar')), 'verstuurd: precies de tekst uit het vak, en Kees wacht niet meer');
    // een chat zonder adres: kwam er na het begin van je antwoord iets bij, dan eerst kijken (het kan een naamgenoot zijn)
    await pg.evaluate(() => { window._bewaard = JSON.stringify(Android._wl.chats[0]); });
    await pg.evaluate(() => { const c = Android._wl.chats[0]; c.jid = ''; c.analyse.jid = ''; wlcRender(false); });
    await pg.fill('#wlc-tekst', 'voor de eerste');
    await pg.evaluate(() => { const s = Android._wl; s.chats[0].berichten.push({ t: Date.now() + 500, van: '', tekst: 'Van wie?', ik: false }); s.stand++; $('#wlc-tekst').blur(); wlKijk(); }); await pg.rust();
    const voor = await pg.evaluate(() => Android._wl.chats[0].berichten.length);
    await pg.evaluate(() => wlcStuur()); await pg.rust();
    ok(await pg.evaluate(n => Android._wl.chats[0].berichten.length === n, voor) && /kwam net iets bij/.test(await tekst('#toast')) && await pg.isVisible('#wlc-ber') && await pg.inputValue('#wlc-tekst') === 'voor de eerste', 'er kwam iets bij: niet verstuurd, de berichten staan in beeld');
    await pg.click('#wlc-tab-over'); await pg.click('#wlc-stuur'); await pg.rust();
    ok(/Doorgegeven/.test(await tekst('#toast')), 'gezien en nog eens getikt: dan wel');
    // ook een tekst van het model, en een concept dat ouder is dan het laatste bericht
    const komt = () => pg.evaluate(() => { const c = Android._wl.chats[0]; c.berichten.push({ t: Math.max(Date.now(), ...c.berichten.map(b => b.t)) + 500, van: '', tekst: 'Nog een', ik: false }); Android._wl.stand++; wlKijk(); });
    ok(await pg.inputValue('#wlc-tekst') === '', 'het vak is leeg');
    await pg.click('#wlc-schrijf'); await pg.waitForFunction(() => !wl.schrijft); await komt(); await pg.click('#wlc-stuur'); await pg.rust();
    ok(/kwam net iets bij/.test(await tekst('#toast')) && await pg.inputValue('#wlc-tekst') === 'Prima, tot dan!', 'Laat uitwerken vanuit een leeg vak: ook eerst kijken');
    await pg.evaluate(() => { const c = Android._wl.chats[0]; delete wl.tekst[c.id]; delete wl.gezien[c.id]; c.klaarTot = 0; c.analyse.wacht = true; c.analyse.concept = 'Oud concept'; c.analyse.tot = Math.max(...c.berichten.map(b => b.t)); });
    await komt(); await pg.evaluate(() => { show('walive'); wlOpen('c0000000000000001'); }); await pg.rust();
    const nu = await pg.inputValue('#wlc-tekst'); await pg.click('#wlc-stuur'); await pg.rust();
    ok(nu === 'Oud concept' && await pg.inputValue('#wlc-tekst') === nu && await pg.isVisible('#wlc-ber'), 'een concept van voor het laatste bericht: ook eerst kijken');
    await pg.click('#wlc-tab-over'); await pg.click('#wlc-stuur'); await pg.rust();
    // het concept was voor iemand zonder adres; daarna kreeg de chat het adres van een ander
    await pg.evaluate(() => { const c = Android._wl.chats[0]; delete wl.tekst[c.id]; delete wl.klaar[c.id]; delete wl.gezien[c.id]; c.analyse.concept = 'Voor de eerste'; c.analyse.wacht = true; c.klaarTot = 0;
      c.berichten = c.berichten.filter(b => !b.ik); c.analyse.tot = Math.max(...c.berichten.map(b => b.t)); c.analyse.jid = ''; c.jid = '31600000002@s.whatsapp.net'; show('walive'); wlOpen(c.id); }); await pg.rust();
    await pg.click('#wlc-stuur'); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'Voor de eerste' && await pg.isVisible('#wlc-ber'), 'de chat kreeg een ander adres dan het model las: eerst kijken');
    await pg.evaluate(() => { Android._wl.chats[0] = JSON.parse(window._bewaard); wl.tekst = {}; wl.klaar = {}; wl.gezien = {}; wlLaad(); wlcRender(true); }); await pg.rust();
    const aantal = (await roep('antwoord')).length; await pg.click('#wlc-stuur'); await pg.rust();
    ok((await roep('antwoord')).length === aantal && /Schrijf eerst/.test(await tekst('#toast')), 'een leeg antwoord gaat nergens heen');
    // afspraken en taken
    await pg.click('#wlc-punten [data-doe=agenda]'); await pg.rust();
    ok((await roep('punt')).length === 1 && await pg.evaluate(() => document.querySelectorAll('#wlc-punten .wl-punt').length === 1) && /In je agenda gezet/.test(await tekst('#toast')), 'afspraak in de agenda, daarna afgehandeld');
    const noot = await pg.evaluate(() => notesGet().length); await pg.click('#wlc-punten [data-doe=notitie]'); await pg.rust();
    ok(await pg.evaluate(n => notesGet().length === n + 1, noot) && !(await pg.isVisible('#wlc-punten')), 'taak naar Notities');
    // berichten
    await pg.click('#wlc-tab-ber'); await pg.rust();
    const ber = await pg.$$eval('#wlc-ber .wl-ber', x => x.map(e => e.textContent));
    ok(ber.length === 4 && /mijn tekst/.test(ber[0]) && /Zullen we morgen lunchen/.test(ber[3]), 'de berichten, nieuwste eerst');
    // binnengekomen terwijl het scherm open is, zonder je tekst te storen
    await pg.click('#wlc-tab-over'); await pg.fill('#wlc-tekst', 'half af');
    await pg.evaluate(() => { const s = Android._wl; s.chats[0].berichten.push({ t: Date.now() + 1000, van: 'Kees Jansen', tekst: 'Nog iets', ik: false }); s.stand++; wlKijk(); }); await pg.rust();
    ok(await pg.inputValue('#wlc-tekst') === 'half af' && /kwam er iets nieuws/.test(await tekst('#wlc-meta')), 'een nieuw bericht komt erbij; je tekst blijft staan');
    // vijandige tekst in een groep
    await pg.evaluate(() => wlOpen('c0000000000000002')); await pg.rust(); await pg.click('#wlc-tab-ber'); await pg.rust();
    ok(await tekst('#wlc-h1') === '<b>Buurt</b>' && await pg.evaluate(() => !window.__wlXss && !document.querySelector('#s-wachat img') && /onerror/.test($('#wlc-ber').textContent)), 'HTML in een naam of bericht is tekst');
    // niet lezen
    await pg.click('#wlc-menu'); await pg.rust(); await pg.click('#sheet-acts button:has-text("Deze chat niet lezen")'); await pg.click('#modal-ok'); await pg.rust();
    ok((await roep('volg'))[0].slice(1).join() === 'c0000000000000002,false' && /leest deze chat niet/.test(await tekst('#wlc-sam')) && !(await pg.isVisible('#wlc-antw')), 'een chat niet laten lezen');
    // antwoord niet nodig
    await pg.evaluate(() => { const c = Android._wl.chats[0]; c.analyse.tot = c.berichten[c.berichten.length - 1].t; wlLaad(); wlOpen('c0000000000000001'); }); await pg.rust();
    await pg.click('#wlc-klaar'); await pg.rust();
    ok((await roep('klaar')).length === 1 && !(await pg.isVisible('#wlc-klaar')), 'antwoord niet nodig: weg uit de lijst');

    // ---------- instellingen ----------
    await pg.evaluate(() => show('waliveset')); await pg.rust();
    ok(await pg.$$eval('#s-waliveset-kt-tabs [role=tab]', x => x.map(e => e.textContent).join()) === 'Lezen,Analyse,Aanvullen,Wissen' && /mag de meldingen lezen/.test(await tekst('#wls-toegang')) && !(await pg.isVisible('#wls-geef')), 'vier tabbladen, toegang staat goed');
    await pg.click('#wls-groepen'); await pg.selectOption('#wls-bewaar', '14');
    ok(await pg.evaluate(() => Android._wl.inst.groepen === false && Android._wl.inst.bewaar === 14 && Android._wl.inst.aan === true), 'groepen uit en twee weken bewaren');
    await pg.click('#s-waliveset-kt-tab-1'); await pg.selectOption('#wls-bundel', '0'); await pg.click('#wls-signalen'); await pg.rust();
    ok(await pg.evaluate(() => Android._wl.inst.bundel === 0 && Android._wl.signalen === false && $('#wls-bundel').value === '0'), 'alleen op verzoek analyseren, niet in Signalen');
    await pg.click('#s-waliveset-kt-tab-2'); await pg.click('#wls-vul');
    ok(await pg.evaluate(() => wl.vult === $('#wls-vul').disabled), 'tijdens het aanvullen kan het niet nog eens');
    await pg.waitForFunction(() => !wl.vult); await pg.rust();
    ok(!(await pg.isDisabled('#wls-vul')), 'daarna weer wel');
    ok((await roep('vul')).length === 1 && /2 chats aangevuld/.test(await tekst('#toast')), 'nu aanvullen uit de backup');
    await pg.click('#s-waliveset-kt-tab-3'); await pg.click('#wls-wis'); await pg.click('#modal-ok'); await pg.rust();
    ok((await roep('wis')).length === 1, 'alles wissen, na een vraag');
    await pg.evaluate(() => show('walive')); await pg.rust(); await pg.click('#wl-filter [data-f=alle]'); await pg.rust();
    ok((await rijen()).length === 2 && (await rijen()).every(x => /Wordt niet gelezen/.test(x)), 'welke chats niet gelezen worden is onthouden');
    await pg.evaluate(() => { Android._wl.chats = []; wlLaad(); wlRender(); });
    ok(/Nog geen berichten/.test(await tekst('#wl-lijst')), 'leeg: wat je kunt verwachten');
    await pg.evaluate(() => show('home')); await pg.rust();
    ok(await pg.evaluate(() => wl.klok === null), 'buiten de tool kijkt hij niet meer');

    // ---------- vanuit Signalen ----------
    await pg.evaluate(() => { delete Android._wl.chats; Android._snInit().items.unshift({ id: 'i00000000000000aa', bron: 's1', bronNaam: 'WhatsApp-assistent', soort: 'whatsapp', tool: 'walive', titel: 'Kees Jansen wacht op antwoord', tekst: 'Of je de tekeningen meeneemt', link: '', open: 'walive:c0000000000000001', gevonden: Date.now(), dag: '', tijd: '', status: 'nieuw', later: 0, gemeld: true }); show('signalen'); }); await pg.rust();
    await pg.click('#sn-lijst .sn-item[data-id=i00000000000000aa]'); await pg.rust(); await pg.click('#sni-web'); await pg.rust();
    ok(await pg.evaluate(() => current === 'wachat' && wl.id === 'c0000000000000001'), 'van Signalen meteen naar de chat');
    ok(await pg.evaluate(() => ['walive:../x', 'walive:c1', 'walive:'].every(o => snDoel({ open: o }) === '')), 'een ander doel opent niets');
    await pg.close();
  }
  await b.close();
  console.log('errors ' + JSON.stringify(errs));
  process.exit(errs.length ? 1 : 0);
})();
