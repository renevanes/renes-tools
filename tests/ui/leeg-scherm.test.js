// Leeg scherm na terugkomen (MainActivity.leegKijk): de app grijpt alleen in als de pagina zelf zichtbare tekst toont,
// niet bij een lege pagina of een video/camerabeeld. Deze test draait de controle uit de Java-code op de echte pagina.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('path');
const fs=require('fs');
const src=fs.readFileSync(path.join(__dirname,'..','..','app','src','nl','rene','tools','MainActivity.java'),'utf8');
const uitJava=naam=>{
 const m=src.match(new RegExp(naam+' = ((?:"(?:[^"\\\\]|\\\\.)*"\\s*\\+?\\s*)+);'));
 assert.ok(m,naam+' gevonden');
 return m[1].split(/"\s*\+\s*"/).join('').replace(/^"|"$/g,'').replace(/\\"/g,'"').replace(/\\\\/g,'\\');
};
const js=uitJava('LEEG_TEKST_JS'),standJs=uitJava('LEEG_STAND_JS');
const VORM=/^dekking \d{1,3}%, infaden (hing|klaar), pagina (zichtbaar|verborgen)$/; // zoals leegStand in MainActivity
(async()=>{
 const browser=await chromium.launch();const errors=[];
 for(const colorScheme of ['light','dark']){
  const p=await browser.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui','index.html'));await p.waitForTimeout(300);
  const tekst=()=>p.evaluate(js);
  // Startscherm en Podcasts: er staat tekst, dus een effen scherm is fout
  assert.equal(await tekst(),true,'startscherm heeft tekst');
  await p.evaluate(()=>show('podcasts'));await p.waitForTimeout(150);
  assert.equal(await tekst(),true,'Podcasts heeft tekst');
  // De grote speler (eigen laag over alles): telt mee
  await p.evaluate(()=>{const A=Android._pc;A.subs=[Object.assign({fresh:2},A.top[0])];show('podcasts');});await p.waitForTimeout(400);
  await p.evaluate(()=>{const r=pcNew[0];pcPlayEp(r.ep,r.pod);Android.podResume();pcPoll(false);});await p.waitForTimeout(300);
  const open=await p.evaluate(()=>{plOpen();return document.getElementById('player').classList.contains('on');});
  assert.equal(open,true,'grote speler gaat open');await p.waitForTimeout(500);
  assert.equal(await tekst(),true,'grote speler heeft tekst');await p.evaluate(()=>plClose());
  // Een zichtbare video (camera, uitzending): niet ingrijpen
  await p.evaluate(()=>{const v=document.createElement('video');v.id='t-vid';v.style.cssText='width:100px;height:100px;display:block';document.querySelector('.screen.on').appendChild(v);});
  assert.equal(await tekst(),false,'met een zichtbare video niet ingrijpen');
  await p.evaluate(()=>document.getElementById('t-vid').remove());
  // Een losse app: het verborgen startscherm telt niet, het slotscherm en de melding dat een toepassing uit staat wel
  await p.evaluate(()=>{show('home');document.documentElement.classList.add('los');});
  assert.equal(await tekst(),false,'verborgen startscherm telt niet');
  await p.evaluate(()=>{const e=document.createElement('main');e.id='tp-los';e.textContent='Podcasts staat uit. Aanzetten';document.body.appendChild(e);});
  assert.equal(await tekst(),true,'melding telt');
  await p.evaluate(()=>{document.getElementById('tp-los').remove();document.getElementById('toolslot').classList.add('on');});
  assert.equal(await tekst(),true,'slotscherm telt');
  await p.evaluate(()=>{document.getElementById('toolslot').classList.remove('on');document.documentElement.classList.remove('los');show('podcasts');});
  // Een open scherm zonder tekst: niet ingrijpen
  await p.evaluate(()=>{const s=document.querySelector('.screen.on');s.dataset.oud=s.innerHTML;s.innerHTML='';});
  assert.equal(await tekst(),false,'scherm zonder tekst: niet ingrijpen');
  await p.close();
  // De WebView tekent na het eerste beeld van een schermwissel niets meer (nagebootst: de klok van animaties staat stil):
  // het scherm is dan nooit leeg, en na SCHERM_KLAAR_MS of als Android opnieuw laat tekenen helemaal zichtbaar.
  const q=await browser.newPage({viewport:{width:390,height:844},colorScheme});q.on('pageerror',e=>errors.push(e.message));
  await q.goto('file://'+path.join(__dirname,'ui','index.html'));await q.waitForTimeout(700);
  assert.match(await q.evaluate(standJs),/^dekking 100%, infaden klaar, pagina zichtbaar$/,'gewoon opgestart: niets bleef hangen');
  const cdp=await q.context().newCDPSession(q);await cdp.send('Animation.enable');await cdp.send('Animation.setPlaybackRate',{playbackRate:0});
  const dekking=()=>q.evaluate(()=>parseFloat(getComputedStyle(document.querySelector('.screen.on')).opacity));
  for(const scherm of ['podcasts','notes']){
   const begin=await q.evaluate(s=>{show(s);return new Promise(r=>requestAnimationFrame(()=>r(parseFloat(getComputedStyle(document.querySelector('.screen.on')).opacity))));},scherm);
   assert.ok(begin>=.3&&begin<1,scherm+': het eerste beeld is te zien ('+begin+')');
   const stand=await q.evaluate(standJs);assert.match(stand,VORM);
   if(scherm==='podcasts'){await q.waitForTimeout(700);assert.match(await q.evaluate(standJs),/infaden klaar/,'er kwamen beelden: niet blijven hangen');assert.equal(await dekking(),1,'na een halve tel sowieso helemaal zichtbaar');}
   else{await q.evaluate(()=>onWeergaveTerug(''));assert.equal(await dekking(),1,'opnieuw tekenen maakt het infaden af');}
   assert.match(await q.evaluate(standJs),/^dekking 100%/);
  }
  // De pagina was alleen even druk (langer dan de wachttijd): er komt daarna gewoon beeld, dus niet blijven hangen
  await q.evaluate(()=>{show('home');const t=Date.now();while(Date.now()-t<600);});await q.waitForTimeout(700);
  assert.match(await q.evaluate(standJs),/infaden klaar/);
  // Helemaal geen beelden meer (requestAnimationFrame komt niet terug): dat staat in de stand voor het logboek
  await q.evaluate(()=>{window.requestAnimationFrame=()=>0;show('podcasts');});await q.waitForTimeout(700);
  assert.match(await q.evaluate(standJs),/^dekking 100%, infaden hing, pagina zichtbaar$/);
  await q.close();
 }
 await browser.close();
 console.log('errors',errors);
 if(errors.length)process.exit(1);
})().catch(e=>{console.error(e);process.exit(1);});
