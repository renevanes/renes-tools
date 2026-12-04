// Podcasts: als beluisterd markeren vlak voor het einde (drempel in tijd of procent; algemeen en per podcast)
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('path');
(async()=>{
 const browser=await chromium.launch();const errors=[];
 for(const colorScheme of ['light','dark']){
  const p=await browser.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui','index.html'));await p.waitForTimeout(300);
  // Instellingen van Podcasts: standaard 1 minuut en 98%
  await p.evaluate(()=>show('podsetspelen'));await p.waitForSelector('#ps-af:not([hidden])');
  assert.equal(await p.inputValue('#ps-afsec'),'60');assert.equal(await p.inputValue('#ps-afpct'),'98');
  assert.match(await p.textContent('#ps-afsec option:checked'),/1 minuut/);assert.match(await p.textContent('#ps-afpct option:checked'),/98/);
  await p.selectOption('#ps-afsec','30');await p.selectOption('#ps-afpct','100');
  assert.equal(await p.evaluate(()=>Android._ov.afSec),30);assert.equal(await p.evaluate(()=>Android._ov.afPct),100,'100 = procent uit');
  assert.equal(await p.inputValue('#ps-afsec'),'30');assert.equal(await p.textContent('#ps-afpct option:checked'),'Uit');
  // De andere instellingen voor overslaan blijven staan
  assert.equal(await p.evaluate(()=>Android._ov.reclame),true);
  // Per podcast: eerst zoals bij alle podcasts, dan een eigen drempel
  await p.evaluate(()=>{pdPod={id:'p1',title:'Testpodcast'};show('podskip');});await p.waitForSelector('#pk-afsec');
  assert.equal(await p.inputValue('#pk-afsec'),'');assert.match(await p.textContent('#pk-afsec option:checked'),/Zoals bij alle podcasts \(30 seconden\)/);
  assert.match(await p.textContent('#pk-afpct option:checked'),/Zoals bij alle podcasts \(Uit\)/);
  await p.selectOption('#pk-afsec','180');await p.selectOption('#pk-afpct','95');
  assert.deepEqual(await p.evaluate(()=>Android._ov.per.p1),{afSec:180,afPct:95});
  await p.selectOption('#pk-afsec','');await p.selectOption('#pk-afpct','');
  assert.equal(await p.evaluate(()=>Android._ov.per.p1),undefined,'terug naar de standaard: niets eigens meer');
  // Een vreemde waarde uit een backup staat er gewoon bij
  await p.evaluate(()=>{Android._ov.per.p1={afSec:75};pkRender();});assert.equal(await p.inputValue('#pk-afsec'),'75');
  // Via de assistent (register)
  const r=await p.evaluate(()=>{const s=SET_REG.find(x=>x.id==='podcast.afpct');const f=s.set('97');return [f,s.get()];});
  assert.deepEqual(r,['','97']);
  await p.close();
 }
 await browser.close();
 console.log('errors',errors);
 if(errors.length)process.exit(1);
})().catch(e=>{console.error(e);process.exit(1);});
