// Leeg scherm na terugkomen (MainActivity.leegKijk): de app grijpt alleen in als de pagina zelf zichtbare tekst toont,
// niet bij een lege pagina of een video/camerabeeld. Deze test draait de controle uit de Java-code op de echte pagina.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('path');
const fs=require('fs');
const src=fs.readFileSync(path.join(__dirname,'..','..','app','src','nl','rene','tools','MainActivity.java'),'utf8');
const m=src.match(/LEEG_TEKST_JS = ((?:"(?:[^"\\]|\\.)*"\s*\+?\s*)+);/);
assert.ok(m,'LEEG_TEKST_JS gevonden');
const js=m[1].split(/"\s*\+\s*"/).join('').replace(/^"|"$/g,'').replace(/\\"/g,'"').replace(/\\\\/g,'\\');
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
  // Een open scherm zonder tekst: niet ingrijpen
  await p.evaluate(()=>{const s=document.querySelector('.screen.on');s.dataset.oud=s.innerHTML;s.innerHTML='';});
  assert.equal(await tekst(),false,'scherm zonder tekst: niet ingrijpen');
  await p.close();
 }
 await browser.close();
 console.log('errors',errors);
 if(errors.length)process.exit(1);
})().catch(e=>{console.error(e);process.exit(1);});
