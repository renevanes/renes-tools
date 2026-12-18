// ID-kopie (wens van Rene, 17-12-2026): bovenaan weg na het kiezen, Voorbeeld vergelijken met het origineel,
// watermerk aan of uit met opmaak, en elk veld een eigen naam.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('path');
(async()=>{
 const browser=await chromium.launch();const errors=[];
 for(const colorScheme of ['light','dark']){
  const p=await browser.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui','index.html'));await p.waitForTimeout(300);
  await p.evaluate(()=>show('idcopy'));
  assert.equal(await p.isVisible('#id-pick'),true,'eerst kiezen');assert.equal(await p.isVisible('#id-pagmeer'),false);
  await p.click('#id-pick');await (async()=>{if(await p.isVisible('#sheet.on'))await p.click('#sheet-acts >> text=Bestand op de telefoon');})();
  await p.waitForFunction(()=>idc.pages.length===2&&!idc.loading&&idc.pages[0].herken==='klaar');
  // Bovenaan alleen nog de statusregel; Pagina toevoegen staat bij de pagina's, de schakelaar voor schermafbeeldingen bij Afschermen
  for(const sel of ['#id-pick','.id-intro'])assert.equal(await p.isVisible(sel),false,sel+' weg na het kiezen');
  // Eén rij boven de foto (wens van Rene, 18-12-2026): Pagina toevoegen, draaien en bijsnijden onder ⋯
  {const r=await p.evaluate(()=>{const b=$('.id-balken').getBoundingClientRect();return [b.height,[...document.querySelectorAll('.id-balken > *')].filter(e=>e.offsetParent).every(e=>{const q=e.getBoundingClientRect();return q.top>=b.top-1&&q.bottom<=b.bottom+1;})];});assert.ok(r[0]<=52&&r[1],'één rij: '+r);}
  await p.click('#id-pagmeer');assert.equal(await p.isVisible('#sheet-acts >> text=Pagina toevoegen'),true,'Pagina toevoegen onder ⋯');assert.equal(await p.isVisible('#sheet-acts >> text=Naar links draaien'),true);await p.evaluate(()=>closeSheet());
  assert.equal(await p.evaluate(()=>$('#id-sa-rij').parentElement.id),'id-meer-body','schermafbeeldingen onder Meer bij Afschermen');
  // De stappen in de volgorde waarin je werkt: Afschermen, Watermerk, Controleren; terug = een stap terug
  assert.deepEqual(await p.evaluate(()=>[...document.querySelectorAll('#id-stappen [role=tab]')].map(b=>b.textContent)),['1. Afschermen','2. Watermerk','3. Controleren']);
  assert.equal(await p.evaluate(()=>uiTabNu('#id-stappen')),'afschermen','begint bij Afschermen');
  await p.click('#id-naar-merk');assert.equal(await p.evaluate(()=>uiTabNu('#id-stappen')),'watermerk');
  assert.equal(await p.isVisible('#id-pagmeer'),false,'Pagina toevoegen alleen bij Afschermen');
  await p.click('#id-naar-controle');assert.equal(await p.evaluate(()=>uiTabNu('#id-stappen')),'controleren');
  await p.evaluate(()=>goBack());assert.equal(await p.evaluate(()=>current+'/'+uiTabNu('#id-stappen')),'idcopy/watermerk','terug: een stap terug');
  await p.click('#id-tab-controleren');
  assert.match(await p.textContent('#id-stap-controleren .id-stapuitleg'),/Zo wordt de kopie/);
  // Bij Controleren verandert de foto niet, ook niet als Vlak tekenen nog aan stond
  await p.evaluate(()=>idCopyModus('teken'));const vlakVoor=await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length);
  {await p.locator('#id-layer').scrollIntoViewIfNeeded();const b=await p.locator('#id-layer').boundingBox();await p.mouse.move(b.x+b.width*.1,b.y+b.height*.1);await p.mouse.down();await p.mouse.move(b.x+b.width*.5,b.y+b.height*.4,{steps:4});await p.mouse.up();}
  assert.equal(await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length),vlakVoor,'bij Controleren niets getekend');await p.evaluate(()=>idCopyModus('schuif'));
  assert.match(await p.textContent('#id-nog'),/Vul bij Watermerk de ontvanger/,'zegt waarom de knop grijs is');
  // Schakelaars tonen hun stand (fout in 1.398: aan zag eruit als uit)
  const tgOk=()=>p.evaluate(()=>[...document.querySelectorAll('#s-idcopy .tg')].every(b=>b.classList.contains('on')===(b.getAttribute('aria-checked')==='true')));
  assert.equal(await tgOk(),true,'de kleur van elke schakelaar klopt met zijn stand');
  // Vergelijken (wens van Rene, 17-12-2026): boven de foto Kopie, Origineel, alleen het watermerk of alleen de vlakken, bij elke stap
  const inkt=()=>p.evaluate(()=>{const c=$('#id-layer'),d=c.getContext('2d').getImageData(0,0,c.width,c.height).data;let n=0;for(let i=3;i<d.length;i+=4)if(d[i])n++;return n;});
  const toon=k=>p.click('#id-toon [data-toon='+k+']'),gekozen=()=>p.evaluate(()=>document.querySelector('#id-toon [aria-checked=true]').dataset.toon);
  const alles=await inkt();assert.ok(alles>0);assert.equal(await gekozen(),'kopie');
  await toon('merk');assert.equal(await gekozen(),'merk');
  const alleenMerk=await inkt();assert.ok(alleenMerk>0&&alleenMerk<alles,'alleen het watermerk');
  assert.equal(await p.locator('#id-checked').isDisabled(),true,'niet afvinken als het voorbeeld iets verbergt');assert.equal(await p.isVisible('#id-toon-uitleg'),true,'zegt hoe het weer kan');
  await toon('vlakken');const alleenVlak=await inkt();assert.ok(alleenVlak>0&&alleenVlak<alles,'alleen de vlakken');assert.notEqual(alleenVlak,alleenMerk);
  await toon('origineel');assert.equal(await inkt(),0,'het origineel');
  assert.equal(await p.evaluate(()=>idCopyVlakken(idc.pages[0]).length),2,'alleen het voorbeeld verandert, de vlakken blijven');
  await p.click('#id-tab-afschermen');assert.equal(await inkt(),0,'ook bij Afschermen het origineel');assert.equal(await gekozen(),'origineel');
  await p.click('#id-modus-teken');assert.equal(await gekozen(),'kopie','tekenen toont de vlakken weer');assert.ok(await inkt()>0);await p.click('#id-modus-teken');
  await p.click('#id-tab-controleren');await toon('kopie');assert.equal(await inkt(),alles);assert.equal(await p.locator('#id-checked').isDisabled(),false);assert.equal(await p.isVisible('#id-toon-uitleg'),false);
  // Unieke namen: twee pasfoto's = Pasfoto en Kleine pasfoto
  await p.evaluate(()=>{const q=idc.pages[0];q.soort='rijbewijs';q.velden.push({veld:'pasfoto',rect:[.7,.5,.1,.15],bron:'herkend',aan:true},{veld:'pasfoto',rect:[.05,.2,.3,.6],bron:'herkend',aan:true});idCopyVeldenToon();});
  const rij=await p.evaluate(()=>[...document.querySelectorAll('#id-velden .idveld b')].map(e=>e.textContent));
  assert.ok(rij.includes('Pasfoto')&&rij.includes('Pasfoto 2')&&!rij.some(n=>/Kleine/.test(n)),'een rijbewijs heeft geen kleine pasfoto: '+rij.join());
  await p.evaluate(()=>{idc.pages[0].soort='idkaart';idCopyVeldenToon();});
  const namen=await p.evaluate(()=>[...document.querySelectorAll('#id-velden .idveld b')].map(e=>e.textContent));
  assert.ok(namen.includes('Pasfoto')&&namen.includes('Kleine pasfoto'),namen.join());assert.equal(new Set(namen).size,namen.length,'elke naam één keer');
  assert.equal(await p.evaluate(()=>idCopyVeldNaam(idc.pages[0],idc.pages[0].velden.length-1)),'Pasfoto','de grootste is de pasfoto');
  await p.evaluate(()=>{const q=idc.pages[0];q.velden.push({veld:'bsn',rect:[.1,.1,.1,.1],bron:'geschat',aan:true});});
  assert.equal(await p.evaluate(()=>idCopyVeldNaam(idc.pages[0],idc.pages[0].velden.length-1)),'Burgerservicenummer 2');
  await p.evaluate(()=>{const q=idc.pages[0];q.velden=q.velden.filter(v=>v.veld!=='pasfoto'&&!(v.veld==='bsn'&&v.bron==='geschat'));idCopyVeldenToon();idCopyPaint();});
  // Watermerk: opmaak bewaard en mee in het plan
  await p.evaluate(()=>{idc.pages.forEach(q=>q.checked=true);idCopyControls();});
  await p.click('#id-tab-watermerk');assert.equal(await p.getAttribute('#id-merk-aan','aria-checked'),'true');assert.equal(await p.isVisible('#id-merk-opmaak'),true);
  await p.evaluate(()=>$('#id-merk-opmaak').open=true);
  await p.selectOption('#id-merk-kleur','blauw');await p.selectOption('#id-merk-plek','herhaald');await p.selectOption('#id-merk-richting','horizontaal');await p.fill('#id-merk-dekking','30');
  await p.fill('#id-merk-grootte','250');await p.fill('#id-merk-dikte','9');
  assert.deepEqual(await p.evaluate(()=>store.get('idMerk')),{kleur:'blauw',dekking:30,grootte:250,dikte:9,plek:'herhaald',richting:'horizontaal'});
  assert.deepEqual(await p.evaluate(()=>[$('#id-merk-grootte-n').textContent,$('#id-merk-dikte-n').textContent]),['250%','extra vet (9)'],'de waarde staat erbij');
  // een oude opslag (woorden) wordt een getal; een app van 1.398 krijgt de oude stappen en woorden
  assert.equal(await p.evaluate(()=>{const o=store.get('idMerk');store.set('idMerk',Object.assign({},o,{grootte:'groot',dikte:'dun'}));const m=idCopyMerk();store.set('idMerk',o);return m.grootte+'/'+m.dikte;}),'140/1');
  assert.deepEqual(await p.evaluate(()=>{const f=Android.idCopyMerkVrij;Android.idCopyMerkVrij=undefined;const m=idCopyMerkPlan();Android.idCopyMerkVrij=f;return [m.grootte,m.dikte,m.dekking];}),['groot','vet',30]);
  assert.equal(await p.evaluate(()=>idc.pages.some(q=>q.checked)),false,'ander watermerk: opnieuw controleren');
  // Uit: geen ontvanger of doel nodig, een waarschuwing, en het plan zonder tekst
  await p.click('#id-merk-aan');assert.equal(await p.getAttribute('#id-merk-aan','aria-checked'),'false');assert.equal(await tgOk(),true);
  assert.equal(await p.isVisible('#id-merk-uit'),true);assert.equal(await p.isVisible('#id-merk-opmaak'),false);
  await p.click('#id-tab-controleren');assert.equal(await p.isVisible('#id-toon [data-toon=merk]'),false,'niets om te tonen');assert.equal(await p.isVisible('#id-toon [data-toon=origineel]'),true);assert.equal(await p.isVisible('#id-toon-uit'),true,'bij Controleren staat dat het uit is');
  for(let i=0;i<2;i++){await p.evaluate(i=>{idc.page=i;idc.pages[i].checked=true;},i);}await p.evaluate(()=>{idc.page=0;idCopyLoad();});await p.waitForFunction(()=>!idc.loading);
  await p.evaluate(()=>{if(!idCopyVlakken(idc.pages[1]).length)idc.pages[1].rects.push([.1,.1,.2,.2]);idc.pages.forEach(q=>q.checked=true);idCopyControls();});
  assert.equal(await p.inputValue('#id-recipient'),'');assert.equal(await p.locator('#id-save').isDisabled(),false,'zonder watermerk geen ontvanger nodig');
  await p.click('#id-save');await p.waitForFunction(()=>!!idc.result);
  const plan=await p.evaluate(()=>Android._idc.saved);assert.equal(plan.watermark,'');assert.equal(plan.merk.aan,false);assert.equal(plan.merk.kleur,'blauw');assert.equal(plan.merk.grootte,250);assert.equal(plan.merk.dikte,9);
  // Na de kopie: bovenaan weer kiezen; het watermerk weer aan voor de volgende test
  assert.equal(await p.isVisible('#id-pick'),true);assert.equal(await p.evaluate(()=>$('#id-sa-rij').parentElement.id),'id-kop');
  assert.deepEqual(await p.evaluate(()=>[idCopyMerk().aan,idc.toon,store.get('idMerk').kleur]),[true,null,'blauw'],'volgende kopie: watermerk weer aan, de opmaak blijft');
  // Een app zonder idCopyMerkKan: geen keuzes, het standaard watermerk
  await p.evaluate(()=>{idc.merkUit=true;delete Android.idCopyMerkKan;Android.idCopyMerkKan=undefined;idCopyMerkToon();});
  assert.deepEqual(await p.evaluate(()=>[idCopyMerk().aan,$('#id-merk-rij').hidden,$('#id-merk-opmaak').hidden]),[true,true,true]);
  await p.close();
 }
 console.log('errors',errors);await browser.close();assert.deepEqual(errors,[]);
})().catch(e=>{console.error(e);process.exit(1);});
