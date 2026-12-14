// Podcasts: volume gelijk houden (compressor) — sterkte, alle eigen instellingen, per podcast en in de speler
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('path');
(async()=>{
 const browser=await chromium.launch();const errors=[];
 for(const colorScheme of ['light','dark']){
  const p=await browser.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui','index.html'));await p.waitForTimeout(300);
  // Instellingen van Podcasts: standaard gemiddeld, met uitleg wat het doet
  await p.evaluate(()=>show('podsetvolume'));await p.waitForSelector('#ps-gelijk:not([hidden])');
  assert.equal(await p.inputValue('#ps-gelijk-st'),'gemiddeld');
  assert.match(await p.textContent('#ps-gelijk-u'),/harde reclame wordt .*dB zachter, een zachte stem .*dB harder/);
  // Alle waarden zijn in te stellen: een eigen scherm met acht schuifjes, met de waarden van gemiddeld
  await p.click('#ps-gelijk-meer');await p.waitForSelector('#s-podgelijk.on, #s-podgelijk.active, #ps-gl-drempel');
  assert.match(await p.textContent('#pg-nu'),/Gemiddeld/);
  assert.equal(await p.locator('#ps-gelijk-velden input[type=range]').count(),8);
  assert.equal(await p.inputValue('#ps-gl-drempel'),'-30');
  assert.match(await p.textContent('#ps-gl-loslaten-v'),/1,2 s/);
  assert.match(await p.textContent('#ps-gelijk-velden'),/nauwelijks harder/);
  // Een schuifje verschuiven = eigen instellingen, de rest blijft zoals gemiddeld
  await p.evaluate(()=>{const r=document.querySelector('#ps-gl-versterking');r.value='12';r.dispatchEvent(new Event('input'));r.dispatchEvent(new Event('change'));});
  const g=await p.evaluate(()=>Android._ov.gelijk);
  assert.equal(g.sterkte,'eigen');assert.equal(g.eigen.versterking,12);assert.equal(g.eigen.drempel,-30);assert.equal(g.eigen.loslaten,1200);
  assert.equal(await p.inputValue('#ps-gelijk-st'),'eigen');
  // Buiten de grenzen kan niet
  await p.evaluate(()=>{const r=document.querySelector('#ps-gl-piek');r.value='9';r.dispatchEvent(new Event('change'));});
  assert.equal(await p.evaluate(()=>Android._ov.gelijk.eigen.piek),0);
  // Terug naar Instellingen van Podcasts → Geluid; andere sterkte kiezen: de eigen waarden blijven bewaard
  await p.evaluate(()=>goBack());await p.waitForSelector('#ps-gelijk-st',{state:'visible'});
  assert.equal(await p.evaluate(()=>current),'podsetvolume','terug naar Geluid');
  assert.equal(await p.inputValue('#ps-gelijk-st'),'eigen');
  await p.selectOption('#ps-gelijk-st','sterk');
  assert.equal(await p.evaluate(()=>Android._ov.gelijk.sterkte),'sterk');
  assert.equal(await p.evaluate(()=>Android._ov.gelijk.eigen.versterking),12);
  assert.equal(await p.inputValue('#ps-gl-drempel'),'-36','schuifjes tonen de waarden van sterk');
  // Terug naar gemiddeld voor de eigen instellingen
  await p.click('#ps-gelijk-meer');await p.click('#ps-gelijk-terug');
  await p.evaluate(()=>goBack());await p.waitForSelector('#ps-gelijk-st',{state:'visible'});
  assert.equal(await p.evaluate(()=>Android._ov.gelijk.eigen.versterking),8);
  // Uit
  await p.selectOption('#ps-gelijk-st','uit');
  assert.match(await p.textContent('#ps-gelijk-u'),/Uit/);
  // Andere instellingen van Overslaan blijven staan
  assert.equal(await p.evaluate(()=>Android._ov.reclame),true);
  // Via de assistent (register)
  assert.deepEqual(await p.evaluate(()=>{const s=SET_REG.find(x=>x.id==='podcast.gelijk');const f=s.set('licht');return [f,s.get()];}),['','licht']);
  // Per podcast
  await p.evaluate(()=>{pdPod={id:'p1',title:'Testpodcast'};show('podskip');});await p.waitForSelector('#pk-gelijk-k:not([hidden])');
  assert.equal(await p.inputValue('#pk-gelijk'),'');
  assert.match(await p.textContent('#pk-gelijk option:checked'),/Zoals bij alle podcasts \(Licht\)/);
  await p.selectOption('#pk-gelijk','uit');
  assert.deepEqual(await p.evaluate(()=>Android._ov.per.p1),{gelijk:'uit'});
  await p.selectOption('#pk-gelijk','');
  assert.equal(await p.evaluate(()=>Android._ov.per.p1),undefined);
  // In de grote speler: de stand en snel kiezen voor deze podcast
  const act=await p.evaluate(()=>{const a=pgSpelerAct({pod:{id:'p1',title:'Testpodcast'},gelijk:{stand:'aan',sterkte:'licht'}});return a&&[a[0],a[2],a[3].stand];});
  assert.deepEqual(act,['Volume gelijk houden','volume','Licht']);
  assert.match(await p.evaluate(()=>pgSpelerAct({pod:{id:'p1'},gelijk:{stand:'fout'}})[3].stand),/lukt niet/);
  assert.equal(await p.evaluate(()=>pgSpelerAct({pod:{id:'p1'},cast:'TV',gelijk:{}})),null,'op een Chromecast niet');
  await p.evaluate(()=>pgSpelerKies({id:'p2',title:'Andere podcast'}));
  await p.waitForTimeout(200);
  await p.locator('#sheet-acts button',{hasText:/^Sterk$/}).click();
  assert.deepEqual(await p.evaluate(()=>Android._ov.per.p2),{gelijk:'sterk'});
  // Alle instellingen: naar Instellingen van Podcasts → Geluid, en terug naar waar je was
  await p.evaluate(()=>{show('podcasts');pgSpelerKies({id:'p2',title:'Andere podcast'});});await p.waitForTimeout(200);
  await p.locator('#sheet-acts button',{hasText:'Alle instellingen'}).click();await p.waitForSelector('#s-podsetvolume.on');
  assert.equal(await p.isVisible('#ps-gelijk-st'),true);
  await p.evaluate(()=>goBack());assert.equal(await p.evaluate(()=>current),'podcasts','terug naar Podcasts');
  // Een telefoon zonder het effect: keuze uit, geen alle instellingen, niet per podcast en niet in de speler
  await p.evaluate(()=>{pgInfoCache=null;Android._glKan=false;show('podsetvolume');psOvRender();});
  assert.equal(await p.isDisabled('#ps-gelijk-st'),true);assert.equal(await p.isHidden('#ps-gelijk-meer'),true);
  assert.match(await p.textContent('#ps-gelijk-u'),/kan op deze telefoon niet/);
  assert.equal(await p.evaluate(()=>pgSpelerAct({pod:{id:'p1'},gelijk:{}})),null);
  // Een oudere app zonder podGelijkInfo: alles weg
  await p.evaluate(()=>{pgInfoCache=null;delete Android.podGelijkInfo;show('podsetvolume');psOvRender();});
  assert.equal(await p.isHidden('#ps-gelijk'),true);
  await p.close();
 }
 await browser.close();
 console.log('errors',errors);
 if(errors.length)process.exit(1);
})().catch(e=>{console.error(e);process.exit(1);});
