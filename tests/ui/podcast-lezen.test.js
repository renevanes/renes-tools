// Podcasts: een aflevering lezen op een eigen scherm (lange titel + beschrijving met links), de hele titel in de speler,
// en de Hierna-uitleg weg (alleen 'Daarna vanzelf')
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('path');
const LANG='Waarom de trein de laatste tijd veel vaker te laat komt dan vroeger, en wat de spoorbeheerder eraan doet';
(async()=>{
 const browser=await chromium.launch();const errors=[];
 for(const colorScheme of ['light','dark']){
  const p=await browser.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui','index.html'));await p.waitForTimeout(300);
  const ep={key:'e00000000000000a1',title:LANG,url:'https://voorbeeld.test/a1.mp3',dur:1800,date:Date.now()-2*864e5,
    desc:'In deze aflevering: de cijfers. Meer op https://voorbeeld.test/bron en https://voorbeeld.test/cijfers?a=1. Tot slot.'};
  const pod={id:'p1',title:'De Dag',feed:'https://voorbeeld.test/feed'};
  // Via het menu van een aflevering op de podcastpagina
  await p.evaluate(([e,pd])=>{window.__ep=e;window.__pod=pd;pdPod=pcSlimPod(pd);pdEpMenuFor(e);},[ep,pod]);
  await p.waitForSelector('#sheet.on');
  await p.click('#sheet-acts button:has-text("Beschrijving")');await p.waitForTimeout(150);
  assert.equal(await p.evaluate(()=>current),'podep','Beschrijving opent het leesscherm');
  assert.equal(await p.textContent('#pe-title'),LANG);
  // De hele lange titel staat er (niet afgekapt op 2 regels)
  const clamp=await p.evaluate(()=>{const el=$('#pe-title');return getComputedStyle(el).webkitLineClamp;});
  assert.ok(clamp==='none'||clamp==='',' titel niet afgekapt: '+clamp);
  // Links zijn klikbaar en gaan via Android.openUrl; gewone tekst blijft tekst
  const links=await p.evaluate(()=>[...document.querySelectorAll('#pe-desc .pe-link')].map(a=>a.dataset.u));
  assert.deepEqual(links,['https://voorbeeld.test/bron','https://voorbeeld.test/cijfers?a=1']);
  await p.click('#pe-desc .pe-link >> nth=0');await p.waitForTimeout(80);
  assert.equal(await p.evaluate(()=>Android._lastUrl),'https://voorbeeld.test/bron','link opent via openUrl');
  assert.ok(/In deze aflevering/.test(await p.textContent('#pe-desc')),'de tekst staat er ook');
  // Afspelen vanaf het leesscherm
  await p.click('#pe-play');await p.waitForTimeout(100);
  assert.equal(await p.evaluate(()=>Android._pc.st.ep&&Android._pc.st.ep.key),'e00000000000000a1','Afspelen werkt');
  // Terug
  await p.evaluate(()=>{show('podcast');});

  // In de grote speler: de hele titel (geen line-clamp), en 'Groter lezen' opent het leesscherm
  await p.evaluate(([e,pd])=>{Android.podPlay(JSON.stringify({ep:e,pod:pd}));Android._pc.st.status='playing';Android._pc.st.at=Date.now();pcPoll(true);},[ep,pod]);
  await p.evaluate(()=>plOpen());await p.waitForSelector('#pl-title');
  assert.equal(await p.textContent('#pl-title'),LANG);
  assert.equal(await p.evaluate(()=>getComputedStyle($('#pl-title')).webkitLineClamp),'none','speler: titel niet afgekapt');
  await p.evaluate(()=>{$('#pl-about').open=true;});
  const plinks=await p.evaluate(()=>[...document.querySelectorAll('#pl-desc .pe-link')].length);
  assert.ok(plinks===2,'speler: beschrijving met links');
  await p.click('#pl-readmore');await p.waitForTimeout(120);
  assert.equal(await p.evaluate(()=>current),'podep','Groter lezen opent het leesscherm');
  assert.equal(await p.evaluate(()=>plIsOpen),false,'de speler is dan gesloten');
  await p.evaluate(()=>goBack());await p.waitForTimeout(80);

  // Hierna-uitleg weg: leeg Hierna toont geen uitleg, wel 'Daarna vanzelf'
  await p.evaluate(()=>{Android._pc.q=[];Android._pc.na='stop';plQueueSig='';plOpen();plRender();});
  await p.waitForTimeout(100);
  assert.ok(!/Kies bij een aflevering/.test(await p.textContent('#pl-queue')),'geen Hierna-uitleg meer');
  assert.ok(/stopt de speler/.test(await p.textContent('#pl-queue')),'wel de regel over wat er daarna gebeurt');
  await p.close();
 }
 console.log('errors',errors);await browser.close();assert.deepEqual(errors,[]);
})().catch(e=>{console.error(e);process.exit(1);});
