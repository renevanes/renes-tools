// ID-kopie: één pagina kiezen (wens van Rene, 17-12-2026: "alleen de voorzijde, niet standaard beide zijdes").
// Uit Stamgegevens met voor- en achterkant vraagt de app welke kant meegaat; een pagina is ook later weg te halen.
const {chromium}=require('playwright');const assert=require('node:assert/strict');const path=require('path');
(async()=>{const b=await chromium.launch(),errors=[];
for(const colorScheme of ['light','dark']){
  const p=await b.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui/index.html'));await p.waitForTimeout(300);
  const foto=await p.evaluate(()=>{const c=document.createElement('canvas');c.width=80;c.height=50;c.getContext('2d').fillRect(0,0,10,10);return c.toDataURL('image/jpeg');});
  await p.evaluate(foto=>{const id=n=>'00000000-0000-0000-0000-00000000000'+n;
    Android._cm.records=[{id:id(1),type:'persoon',label:'Rene',revision:1,fields:{naam:'Van Es',voornamen:'Rene'}},
      {id:id(5),type:'profiel',label:'Mijn app-profiel',revision:1,fields:{persoon:id(1),delen:'nee'}},
      {id:id(2),type:'identiteit',label:'ID-kaart Rene',revision:1,fields:{persoon:id(1),documentsoort:'identiteitskaart',document:'IX9',geldig:'2034-01-01'},images:{front:foto,back:foto}}];
    show('idcopy');},foto);
  await p.waitForFunction(()=>current==='idcopy');
  await p.click('#id-pick');await p.click('#sheet-acts >> text=Uit Stamgegevens');
  await p.waitForFunction(()=>tsZichtbaar()&&!$('#ts-open').disabled);await p.click('#ts-open');
  await p.waitForFunction(()=>$('#sheet').classList.contains('on')&&$('#sheet-title').textContent==='Welk document?');
  await p.click('#sheet-acts >> text=ID-kaart Rene');
  await p.waitForFunction(()=>$('#sheet').classList.contains('on')&&$('#sheet-title').textContent==='Welke kant gaat mee?');
  assert.deepEqual(await p.$$eval('#sheet-acts button',x=>x.map(e=>e.textContent)),['Alleen de voorkant','Alleen de achterkant','Beide kanten']);
  await p.click('#sheet-acts >> text=Alleen de voorkant');
  await p.waitForFunction(()=>idc.pages.length===1&&!idc.loading&&!idc.busy);
  assert.deepEqual(await p.evaluate(()=>Android._idc.weg),[1],'de achterkant is weggehaald');
  assert.equal(await p.evaluate(()=>$('#id-weg').hidden),true,'één pagina: niets meer weg te halen');
  assert.equal(await p.textContent('#id-page'),'1/1');
  // Uit Stamgegevens: de foto blijft staan zoals daar (niet vanzelf draaien of bijsnijden)
  assert.deepEqual(await p.evaluate(()=>{const q=idc.pages[0];return [q.rechtop,q.auto,q.ops||null,q.turn];}),['stam',false,null,0]);
  // Draaien naar links en rechts: eigen vlakken draaien mee
  await p.evaluate(()=>{idc.pages[0].rects=[[.1,.2,.3,.1]];idCopyPaint();});
  await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Naar links draaien');await p.waitForFunction(()=>idc.pages[0].turn===3&&!idc.loading);
  assert.deepEqual(await p.evaluate(()=>idc.pages[0].rects[0].map(n=>Math.round(n*100)/100)),[.2,.6,.1,.3],'het vlak draait mee naar links');
  await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Naar rechts draaien');await p.waitForFunction(()=>idc.pages[0].turn===0&&!idc.loading);
  assert.deepEqual(await p.evaluate(()=>idc.pages[0].rects[0].map(n=>Math.round(n*100)/100)),[.1,.2,.3,.1],'en weer terug');
  await p.evaluate(()=>{idc.pages[0].rects=[];idCopyPaint();});
  // Bewerken en zien tegelijk: bij Afschermen blijft de foto bovenaan staan
  assert.equal(await p.evaluate(()=>getComputedStyle($('#id-foto')).position),'sticky');
  await p.setViewportSize({width:390,height:480});assert.equal(await p.evaluate(()=>getComputedStyle($('#id-foto')).position),'static','toetsenbord open (lager venster): niet bovenaan vast');await p.setViewportSize({width:390,height:844});
  // Een veld dat Rene zelf verschoof draait mee en blijft na opnieuw zoeken
  await p.evaluate(()=>{const q=idc.pages[0];q.velden=[{veld:'bsn',rect:[.1,.2,.3,.1],bron:'herkend',aan:true,zelf:true}];idCopyVeldenToon();idCopyPaint();});
  await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Naar rechts draaien');await p.waitForFunction(()=>idc.pages[0].turn===1&&!idc.loading&&idc.pages[0].herken==='klaar');
  assert.deepEqual(await p.evaluate(()=>idc.pages[0].velden.filter(v=>v.veld==='bsn').map(v=>[v.zelf,v.rect.map(n=>Math.round(n*100)/100)])),[[true,[.7,.1,.1,.3]]],'zelf verschoven veld draait mee, geen tweede BSN');
  await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Naar links draaien');await p.waitForFunction(()=>idc.pages[0].turn===0&&!idc.loading&&idc.pages[0].herken==='klaar');
  await p.evaluate(()=>{const q=idc.pages[0];q.velden=q.velden.filter(v=>!v.zelf);idCopyVeldenToon();idCopyPaint();});
  // Een rijbewijs: de gevonden pasfoto en het geschatte vlak samen één pasfoto (geen "Kleine pasfoto")
  const pasfotos=await p.evaluate(()=>{const q={soort:'rijbewijs',zijde:'front',velden:[{veld:'pasfoto',rect:[.25,.3,.2,.3],bron:'herkend',aan:true}],rects:[]};
    idCopyGeschat(q);idCopyGeschat(q);return q.velden.filter(v=>v.veld==='pasfoto').map(v=>v.rect.map(n=>Math.round(n*100)/100));});
  assert.deepEqual(pasfotos,[[.02,.18,.43,.7]],'één pasfoto, ook na opnieuw schatten');
  // Een tweede pagina erbij en weer weg met de prullenbak
  await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Pagina toevoegen');if(await p.isVisible('#sheet.on'))await p.click('#sheet-acts >> text=Bestand op de telefoon');
  await p.waitForFunction(()=>idc.pages.length>1&&!idc.loading&&!idc.busy);
  const n=await p.evaluate(()=>idc.pages.length);
  await p.evaluate(()=>{idc.pages[0].checked=true;});
  await p.evaluate(()=>{idc.page=idc.pages.length-1;idCopyLoad();});await p.waitForFunction(()=>!idc.loading);
  assert.equal(await p.evaluate(()=>$('#id-weg').hidden),false);
  await (async(q,x)=>{await q.click('#id-pagmeer');await q.click('#sheet-acts >> text='+x);})(p,'Pagina weghalen');await p.getByRole('button',{name:'Weghalen',exact:true}).click();
  await p.waitForFunction(n=>idc.pages.length===n-1&&!idc.loading,n);
  assert.equal(await p.evaluate(()=>idc.pages[0].checked),true,'de andere pagina blijft nagekeken');
  assert.equal(await p.evaluate(()=>idc.revision===Android._idc.revision),true,'nieuwe versie van het werk');
  // Alleen bij Afschermen
  await p.click('#id-tab-watermerk');assert.equal(await p.isVisible('#id-pagmeer'),false,'het menu van de pagina alleen bij Afschermen');
  await p.close();
}
await b.close();console.log('errors',errors);if(errors.length)process.exit(1);})().catch(e=>{console.error(e);process.exit(1);});
