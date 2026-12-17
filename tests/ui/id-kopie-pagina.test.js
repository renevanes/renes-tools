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
  assert.equal(await p.isVisible('#id-weg'),false,'één pagina: niets meer weg te halen');
  assert.equal(await p.textContent('#id-page'),'1/1');
  // Een tweede pagina erbij en weer weg met de prullenbak
  await p.click('#id-meer');if(await p.isVisible('#sheet.on'))await p.click('#sheet-acts >> text=Bestand op de telefoon');
  await p.waitForFunction(()=>idc.pages.length>1&&!idc.loading&&!idc.busy);
  const n=await p.evaluate(()=>idc.pages.length);
  await p.evaluate(()=>{idc.pages[0].checked=true;});
  await p.evaluate(()=>{idc.page=idc.pages.length-1;idCopyLoad();});await p.waitForFunction(()=>!idc.loading);
  assert.equal(await p.isVisible('#id-weg'),true);
  await p.click('#id-weg');await p.getByRole('button',{name:'Weghalen',exact:true}).click();
  await p.waitForFunction(n=>idc.pages.length===n-1&&!idc.loading,n);
  assert.equal(await p.evaluate(()=>idc.pages[0].checked),true,'de andere pagina blijft nagekeken');
  assert.equal(await p.evaluate(()=>idc.revision===Android._idc.revision),true,'nieuwe versie van het werk');
  // Alleen bij Afschermen
  await p.click('#id-tab-watermerk');assert.equal(await p.isVisible('#id-weg'),false);
  await p.close();
}
await b.close();console.log('errors',errors);if(errors.length)process.exit(1);})().catch(e=>{console.error(e);process.exit(1);});
