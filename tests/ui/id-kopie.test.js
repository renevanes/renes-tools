const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('path');
(async()=>{
 const browser=await chromium.launch();const errors=[];
 for(const colorScheme of ['light','dark'])for(const play of [false,true]){
  const p=await browser.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.addInitScript(play=>window.__testPlay=play,play);
  await p.goto('file://'+path.join(__dirname,'ui','index.html'));await p.waitForTimeout(300);
  await p.evaluate(()=>show('pdf'));await p.getByRole('button',{name:'ID-kopie afschermen',exact:true}).click();
  assert.equal(await p.evaluate(()=>current),'idcopy');assert.equal(await p.evaluate(()=>Android._idc.secure),true);
  await p.click('#id-pick');await (async()=>{if(await p.isVisible('#sheet.on'))await p.click('#sheet-acts >> text=Bestand op de telefoon');})();await p.waitForFunction(()=>idc.pages.length===2&&!idc.loading);
  assert.equal(await p.locator('#id-save').isDisabled(),true);
  assert.equal(await p.evaluate(()=>uiCanReload()),false,'actieve bron blokkeert automatische herlading');
  const ratio=await p.locator('#id-image').evaluate(e=>e.getBoundingClientRect().width/e.getBoundingClientRect().height);assert.ok(Math.abs(ratio-1.6)<.02,'verhouding bron blijft behouden');
  await p.fill('#id-recipient','Testontvanger');await p.fill('#id-purpose','Eenmalige controle');
  // Velden herkend (testbrug: burgerservicenummer en strook): benoemd in de lijst, zwart in het voorbeeld, uit te zetten
  await p.waitForFunction(()=>idc.pages[0].herken==='klaar');
  assert.deepEqual(await p.evaluate(()=>[...document.querySelectorAll('#id-velden .idveld b')].map(e=>e.textContent)),['Burgerservicenummer','Machineleesbare strook']);
  assert.match(await p.textContent('#id-velden-status'),/2 velden herkend en zwart gemaakt/);assert.match(await p.textContent('#id-velden .idveld small'),/Moet weg · herkend/);
  assert.match(await p.textContent('#s-idcopy'),/Moet weg.*burgerservicenummer.*Kan weg.*pasfoto/s);
  assert.equal(await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length),2);assert.match(await p.textContent('#id-masks'),/2 afschermvlakken/);
  // Stappen: Afschermen, Watermerk, Controleren; terug gaat eerst een stap terug
  assert.equal(await p.evaluate(()=>uiTabNu('#id-stappen')),'watermerk','het watermerk heeft een eigen stap');
  await p.evaluate(()=>goBack());assert.equal(await p.evaluate(()=>current+'/'+uiTabNu('#id-stappen')),'idcopy/afschermen','terug: naar Afschermen, niet weg');
  assert.equal(await p.evaluate(()=>$('#s-idcopy .id-intro').offsetParent),null,'uitleg weg tijdens het werk (meer ruimte voor de foto)');
  // De foto staat bij elke stap (wens van Rene); Aanwijzen kiest het vlak op de foto
  await p.click('#id-velden .idveld-regel:has(input[data-veld=bsn]) .idveld-wijs');
  assert.deepEqual(await p.evaluate(()=>[idc.sel&&idc.pages[0].velden[idc.sel.i].veld,$('#id-keuze').hidden]),['bsn',false],'Aanwijzen: het vlak is gekozen');
  await p.click('#id-tab-controleren');assert.equal(await p.isVisible('#id-layer'),true,'foto ook bij Controleren');
  assert.deepEqual(await p.evaluate(()=>[$('#id-modus-teken').offsetParent,$('#id-pagmeer').offsetParent,idc.sel]),[null,null,null],'bij Controleren geen gereedschap');
  await p.click('#id-tab-afschermen');
  await p.locator('#id-velden input[data-veld=strook]').uncheck();
  assert.equal(await p.locator('#id-velden .idveld-regel:has(input[data-veld=strook]) .idveld-wijs').isDisabled(),true,'uit: niets aan te wijzen');assert.equal(await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length),1,'veld uitgezet: niet meer afgeschermd');
  await p.locator('#id-velden input[data-veld=strook]').check();
  assert.equal(await p.locator('#id-velden .idveld-regel:has(input[data-veld=strook]) .idveld-wijs').isDisabled(),false,'weer aan: aan te wijzen');
  // Ongedaan maken en opnieuw
  assert.equal(await p.locator('#id-undo').isDisabled(),false);
  await p.click('#id-undo');assert.equal(await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length),1,'ongedaan: de strook weer uit');
  await p.click('#id-undo');assert.equal(await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length),2);assert.equal(await p.locator('#id-undo').isDisabled(),true);
  await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Opnieuw doen');assert.equal(await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length),1,'opnieuw');await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Opnieuw doen');assert.equal(await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length),2);
  // Verschuiven (standaard): een zwart vlak oppakken en naar de goede plek slepen, geen nieuw vlak
  assert.equal(await p.getAttribute('#id-modus-teken','aria-pressed'),'false');
  await p.locator('#id-layer').scrollIntoViewIfNeeded();
  const vb=await p.locator('#id-layer').boundingBox(),bsn=await p.evaluate(()=>idc.pages[0].velden.find(v=>v.veld==='bsn').rect.slice());
  const cx=vb.x+(bsn[0]+bsn[2]/2)*vb.width,cy=vb.y+(bsn[1]+bsn[3]/2)*vb.height;
  await p.mouse.click(cx,cy);assert.equal(await p.evaluate(()=>idc.pages[0].velden.find(v=>v.veld==='bsn').rect.join()),bsn.join(),'eerst tikken = kiezen, niets verschoven');
  await p.mouse.move(cx,cy);await p.mouse.down();await p.mouse.move(cx-vb.width*.05,cy+vb.height*.05,{steps:5});await p.mouse.up();
  const na=await p.evaluate(()=>idc.pages[0].velden.find(v=>v.veld==='bsn').rect);
  assert.ok(Math.abs(na[0]-(bsn[0]-.05))<.01&&Math.abs(na[1]-(bsn[1]+.05))<.01&&Math.abs(na[2]-bsn[2])<1e-9,'vlak verschoven, even groot');
  assert.equal(await p.evaluate(()=>idc.pages[0].rects.length),0,'verschuiven tekent niets');assert.match(await p.textContent('#id-keuze'),/Burgerservicenummer/);
  await p.click('#id-undo');assert.deepEqual(await p.evaluate(()=>idc.pages[0].velden.find(v=>v.veld==='bsn').rect),bsn,'verschuiven is ongedaan te maken');
  await p.click('#id-modus-teken');
  // De vaste set bij een foto: vergroten met de knoppen (de schuif is weg)
  await p.click('#id-zoom-plus');assert.equal(await p.evaluate(()=>$('#id-scroll').classList.contains('zoom')&&$('#id-scroll').scrollWidth>$('#id-scroll').clientWidth+20),true,'voorbeeld vergroot');
  await p.click('#id-zoom-n');assert.equal(await p.evaluate(()=>$('#id-scroll').classList.contains('zoom')),false);
  await p.locator('#id-layer').scrollIntoViewIfNeeded();
  const box=await p.locator('#id-layer').boundingBox();await p.mouse.move(box.x+box.width*.1,box.y+box.height*.2);await p.mouse.down();await p.mouse.move(box.x+box.width*.6,box.y+box.height*.4,{steps:4});await p.mouse.up();
  assert.equal(await p.evaluate(()=>idc.pages[0].rects.length),1);
  await p.check('#id-checked');assert.equal(await p.locator('#id-save').isDisabled(),true,'achterkant moet ook worden bekeken');
  assert.equal(await p.textContent('#id-verder'),'Naar pagina 2','na afvinken: naar de pagina die nog open staat');assert.match(await p.textContent('#id-nog'),/Pagina 2 is nog niet gecontroleerd/);
  await p.click('#id-verder');await p.waitForFunction(()=>idc.page===1&&!idc.loading);await p.click('#id-prev');await p.waitForFunction(()=>idc.page===0&&!idc.loading);
  await p.click('#id-next');await p.waitForFunction(()=>idc.page===1&&!idc.loading);
  await p.click('#id-tab-afschermen');await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Naar rechts draaien');await p.waitForFunction(()=>idc.pages[1].turn===1&&!idc.loading);
  await p.locator('#id-stap-afschermen details.id-meer-opties').evaluate(e=>e.open=true);await p.fill('#id-x','20');await p.fill('#id-y','25');await p.fill('#id-w','30');await p.fill('#id-h','20');await p.click('#id-add');
  assert.deepEqual(await p.evaluate(()=>idc.pages[1].rects[0]),[.2,.25,.3,.2]);
  await p.check('#id-checked');assert.equal(await p.locator('#id-save').isDisabled(),false);
  await p.fill('#id-purpose','Nieuwe bestemming');assert.equal(await p.locator('#id-checked').isChecked(),false);assert.equal(await p.evaluate(()=>idc.pages[0].checked),false,'watermerk wijzigen trekt alle bevestigingen in');
  await p.check('#id-checked');await p.click('#id-prev');await p.waitForFunction(()=>idc.page===0&&!idc.loading);await p.check('#id-checked');
  const session=await p.evaluate(()=>idc.session);
  await p.click('#id-save');await p.waitForFunction(()=>!!idc.result);
  const result=await p.evaluate(()=>({plan:Android._idc.saved,pages:idc.pages.length,revision:idc.revision,src:$('#id-image').getAttribute('src')}));
  assert.equal(result.pages,0);assert.equal(result.revision,'');assert.equal(result.src,null);assert.equal(result.plan.pages.length,2);assert.equal(result.plan.pages[0].rects.length,3,'herkende velden en het eigen vlak samen bewaard');assert.equal(result.plan.pages[0].velden,undefined);assert.equal(result.plan.pages[1].turn,1);assert.match(result.plan.watermark,/Testontvanger/);
  await p.evaluate(session=>onIdCopyPicked({session,revision:'late',pages:4}),session);assert.equal(await p.evaluate(()=>idc.pages.length),0,'oude callback na export genegeerd');
  await p.evaluate(()=>show('pdf'));assert.equal(await p.evaluate(()=>Android._idc.secure),false);assert.equal(await p.inputValue('#id-recipient'),'');assert.equal(await p.inputValue('#id-x'),'10');assert.equal(await p.locator('#s-idcopy [data-ui-edited]').count(),0,'gewiste invoer blokkeert bijwerken niet');assert.equal(await p.evaluate(()=>{show('home');return uiCanReload();}),true,'na wissen kan de interface bijwerken');
  await p.evaluate(()=>show('idcopy'));await p.evaluate(session=>onIdCopyPicked({session,revision:'stale',pages:1}),session);assert.equal(await p.evaluate(()=>idc.pages.length),0,'oude callback na heropenen genegeerd');
  // Niets herkend en geen soort bekend: de app zegt wat er mist en biedt het soort document aan; herkennen mislukt = hetzelfde
  await p.evaluate(()=>{Android._idc.velden=[];window.__testIdPages=1;});
  await p.click('#id-pick');await (async()=>{if(await p.isVisible('#sheet.on'))await p.click('#sheet-acts >> text=Bestand op de telefoon');})();await p.waitForFunction(()=>idc.pages.length===1&&idc.pages[0].herken==='klaar');
  assert.match(await p.textContent('#id-velden-status'),/Geen velden herkend/);assert.equal(await p.locator('#id-velden .idveld-mist').count(),2,'burgerservicenummer en strook: niet gevonden, zelf kijken');
  await p.click('#id-voorstel');await p.locator('#sheet-acts').getByRole('button',{name:'ID-kaart, achterkant',exact:true}).click();
  assert.deepEqual(await p.evaluate(()=>idc.pages[0].velden.map(v=>v.veld+':'+v.bron)),['bsn:geschat','strook:geschat']);assert.equal(await p.locator('#id-velden .idveld-mist').count(),0);
  // Draaien zoekt opnieuw; een antwoord van voor het draaien telt niet meer
  await p.evaluate(()=>{Android._idc.velden=(page,turn)=>turn?[{veld:'pasfoto',x:.1,y:.1,w:.2,h:.3},{veld:'onbekend',x:0,y:0,w:1,h:1},{veld:'bsn',x:.9,y:.9,w:.5,h:.5}]:[];Android._idc.soort='';});
  await p.evaluate(()=>{idc.pages[0].velden=[];idCopyTurn();});await p.waitForFunction(()=>idc.pages[0].turn===1&&idc.pages[0].herken==='klaar'&&!idc.loading);
  assert.deepEqual(await p.evaluate(()=>idc.pages[0].velden.filter(v=>v.bron==='herkend').map(v=>v.veld)),['pasfoto'],'alleen bekende velden met een geldig vlak');
  // Een opengeklapt paspoort dat op zijn kant gefotografeerd is: vanzelf rechtop (één keer), daarna de vaste indeling op de
  // pagina met de gegevens (de onderste helft) en de bovenste pagina als eigen veld
  await p.evaluate(()=>show('pdf'));await p.evaluate(()=>show('idcopy'));
  await p.evaluate(()=>{const s=Android._idc;s.herkend=[];s.draaiGemeld={};s.draai=(page,turn)=>turn===0?1:0;s.velden=[{veld:'strook',x:0,y:.88,w:1,h:.12}];s.soort='paspoort';s.pagina={x:0,y:.5,w:1,h:.5,soort:'paspoort'};window.__testIdPages=1;});
  await p.click('#id-pick');await (async()=>{if(await p.isVisible('#sheet.on'))await p.click('#sheet-acts >> text=Bestand op de telefoon');})();await p.waitForFunction(()=>idc.pages.length===1&&idc.pages[0].herken==='klaar'&&!idc.loading);
  assert.equal(await p.evaluate(()=>idc.pages[0].turn),1,'een kwartslag gedraaid');assert.deepEqual(await p.evaluate(()=>Android._idc.herkend.map(h=>h.turn)),[0,1],'na het draaien opnieuw gezocht, één keer');
  assert.match(await p.textContent('#id-velden .idveld-recht'),/vanzelf rechtop gezet/);assert.match(await p.textContent('#id-velden .idveld-open'),/opengeklapt paspoort/);
  const pv=await p.evaluate(()=>idc.pages[0].velden.map(v=>({veld:v.veld,bron:v.bron,rect:v.rect})));
  assert.deepEqual(pv.map(v=>v.veld+':'+v.bron).sort(),['anderepagina:geschat','bsn:geschat','documentnummer:geschat','handtekening:geschat','pasfoto:geschat','strook:herkend']);
  assert.ok(pv.filter(v=>v.bron==='geschat'&&v.veld!=='anderepagina').every(v=>v.rect[1]>=.5&&v.rect[1]+v.rect[3]<=1.0001),'de geschatte vlakken liggen op de pagina met de gegevens');
  assert.deepEqual(pv.find(v=>v.veld==='anderepagina').rect,[0,0,1,.5]);assert.match(await p.textContent('#id-velden'),/Andere pagina van het paspoort/);
  // Zelf draaien daarna: de app draait niet nog eens terug
  await p.evaluate(()=>{Android._idc.draai=()=>3;Android._idc.draaiGemeld={};Android._idc.herkend=[];idc.pages[0].velden=[];idCopyTurn();});await p.waitForFunction(()=>idc.pages[0].herken==='klaar'&&!idc.loading);
  assert.equal(await p.evaluate(()=>idc.pages[0].turn),2,'na zelf draaien blijft de pagina zo');assert.equal(await p.locator('#id-velden .idveld-recht').count(),0);
  assert.deepEqual(await p.evaluate(()=>Android._idc.herkend.map(h=>h.turn)),[2,2],'niet gedraaid: opnieuw gevraagd, dan leest de app gewoon');
  assert.ok(await p.evaluate(()=>idc.pages[0].velden.some(v=>v.veld==='strook'&&v.bron==='herkend')),'de strook is ook dan herkend');
  // Een bewerking met een eigen kwartslag telt mee bij het rechtop zetten
  await p.evaluate(()=>{const q=idc.pages[0];Android._idc.draai=()=>0;q.turn=0;q.rechtop='';q.draaiOver=false;q.ops={v:1,draai:90};q.opsTurn=0;q.herken='bezig';idCopyHerkend(q,{draai:1,velden:[]});});
  await p.waitForFunction(()=>idc.pages[0].herken==='klaar'&&!idc.loading&&idc.pages[0].rechtop==='vanzelf');
  assert.equal(await p.evaluate(()=>idc.pages[0].turn),2,'kwartslag van de bewerking plus die van de herkenning');
  await p.evaluate(()=>{delete Android._idc.draai;delete Android._idc.pagina;});
  // Melden vanaf de foto: de plekken van de vlakken gaan mee (alleen getallen en vaste namen, geen foto of tekst),
  // ook al vergeet ID-kopie alles zodra het scherm Melden opent
  await p.evaluate(()=>{const q=idc.pages[0];q.rects=[[.1,.2,.3,.4]];q.velden[0].zelf=true;});
  if(!play){ // Melden zit niet in de Play-versie
  await p.click('#s-idcopy .nav-meld');
  await p.waitForFunction(()=>current==='melden');
  assert.equal(await p.evaluate(()=>idc.pages.length),0,'ID-kopie is na het verlaten alles kwijt');
  assert.ok(await p.isVisible('#pm-geg-rij'),'vinkje voor de gegevens van ID-kopie');assert.match(await p.textContent('#pm-geg-sub'),/geen foto en geen tekst/);
  await p.fill('#pm-tekst','Velden worden niet goed herkend');await p.click('#pm-maak');await p.waitForFunction(()=>Android._melding.laatst&&Android._melding.laatst.tekst==='Velden worden niet goed herkend');
  const mi=await p.evaluate(()=>Android._melding.laatst);
  assert.ok(mi.gegevens&&mi.scherm==='idcopy'&&mi.schermGegevens,'de plekken gaan mee');
  const mp=mi.schermGegevens.paginas[0];
  assert.equal(mp.turn,2);assert.ok(mp.velden.length&&mp.velden.every(v=>typeof v.veld==='string'&&v.rect.every(Number.isFinite)),'velden met getallen');
  assert.ok(mp.velden[0].zelf,'verschoven velden zijn te zien');assert.deepEqual(mp.eigen,[[.1,.2,.3,.4]],'eigen vlakken');
  assert.equal(mp.tel.strookregels,2,'tellingen van de tekstherkenning');assert.ok(mp.herkend.some(h=>h.veld==='strook'),'wat de app zelf vond');
  assert.equal(mp.verslag&&mp.verslag.strook.formaat,'TD3','het stappenverslag gaat mee');
  assert.ok(!/data:|base64|image|Jansen/.test(JSON.stringify(mi.schermGegevens)),'geen foto of tekst');
  // Uitvinken: niets van ID-kopie mee
  await p.evaluate(()=>pmAanpassen());await p.uncheck('#pm-geg');await p.click('#pm-maak');
  await p.waitForFunction(()=>Android._melding.laatst&&!Android._melding.laatst.gegevens);assert.equal(await p.evaluate(()=>Android._melding.laatst.schermGegevens),null);
  }
  await p.evaluate(()=>show('pdf'));
  await p.close();
 }
 console.log('errors',errors);await browser.close();assert.deepEqual(errors,[]);
})().catch(e=>{console.error(e);process.exit(1);});
