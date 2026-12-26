// Toepassingen (Instellingen → Toepassingen): kiezen welke toepassingen aan staan. Uit = geen tegel, niet zoeken, niet in
// de onderbalk, niet openen zonder eerst de vraag om hem aan te zetten; wat een toepassing gebruikt gaat mee aan, wat hem
// gebruikt gaat mee uit. De lijst komt uit de modulebladen (tools/web-samenvoegen.py).
const {chromium}=require('playwright');const assert=require('node:assert/strict');const path=require('path');
(async()=>{const b=await chromium.launch(),errors=[];
for(const colorScheme of ['light','dark']){
  const p=await b.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui','index.html'));await p.waitForTimeout(300);
  // De lijst uit de modulebladen: alleen toepassingen, met hun schermen
  const info=await p.evaluate(()=>({n:TP_MODULES.length,pod:TP_MOD.podcasts,basis:TP_MOD.basis&&TP_MOD.basis.soort,scherm:TP_SCHERM.podsetavond,mcp:TP_SCHERM.mcpserver,speler:TP_TOOL.player||null}));
  assert.ok(info.n>40,'alle modulebladen');assert.equal(info.basis,'basis');assert.equal(info.scherm,'podcasts');assert.equal(info.mcp,'mcp');
  assert.equal(info.speler,null,'een bibliotheek staat altijd aan');assert.ok(info.pod.schermen.includes('podcasts'));
  // Instellingen: de rij met de stand
  await p.evaluate(()=>show('settings'));assert.match(await p.textContent('#st-sum-tp'),/^Alle \d+ staan aan$/);
  await p.click('#st-tp');assert.equal(await p.evaluate(()=>current),'toepassingen');
  assert.equal(await p.textContent('#tp-stand'),'Alle toepassingen staan aan.');
  // In groepen (geen lange lijst); zoeken toont plat
  assert.ok(await p.locator('#tp-lijst details.tg-groep').count()>1);
  await p.fill('#tp-zoek','podcasts');await p.waitForTimeout(50);
  const rij=p.locator('#tp-lijst .tp-rij[data-mod="podcasts"]');assert.equal(await rij.count(),1);
  assert.equal(await p.getAttribute('#tp-lijst button.tg[data-mod="podcasts"]','aria-checked'),'true');
  // Podcasts uitzetten: Spotify-backup gebruikt Podcasts en gaat mee uit, na een vraag
  await p.click('#tp-lijst button.tg[data-mod="podcasts"]');
  assert.match(await p.textContent('#modal'),/Spotify-backup gebruikt Podcasts/);
  assert.deepEqual(await p.evaluate(()=>Android._modulesUit||[]),[],'eerst de vraag');
  await p.getByRole('button',{name:'Uitzetten',exact:true}).click();
  assert.deepEqual(await p.evaluate(()=>[...Android._modulesUit].sort()),['podcasts','spotify']);
  assert.equal(await p.getAttribute('#tp-lijst button.tg[data-mod="podcasts"]','aria-checked'),'false');
  assert.equal(await p.textContent('#tp-stand'),'2 toepassingen staan uit.');
  // Weg: tegel, onderbalk, zoeken, playWeg; openen vraagt eerst
  assert.equal(await p.evaluate(()=>playWeg('podcasts')&&playWeg('podsetavond')&&!playWeg('radio')&&!playWeg('player')),true);
  await p.evaluate(()=>show('home'));
  assert.equal(await p.evaluate(()=>{const el=document.getElementById(TOOL_TILE.podcasts);return !el||el.offsetParent===null;}),true,'geen tegel');
  assert.equal(await p.evaluate(()=>obItems().includes('podcasts')),false);
  const zoek=await p.evaluate(()=>{gsIndex=null;gsBuildIndex();return gsIndex.some(x=>x.scr==='podcasts'||x.scr==='podset');});assert.equal(zoek,false,'niet in zoeken');
  await p.evaluate(()=>show('podcasts'));assert.equal(await p.evaluate(()=>current),'home','niet geopend');
  assert.match(await p.textContent('#modal'),/Podcasts staat uit/);
  await p.getByRole('button',{name:'Aanzetten',exact:true}).click();
  assert.equal(await p.evaluate(()=>current),'podcasts','na aanzetten alsnog open');
  assert.deepEqual(await p.evaluate(()=>[...Android._modulesUit]),['spotify'],'Spotify blijft uit');
  // Spotify aanzetten zet wat hij nodig heeft ook aan
  await p.evaluate(()=>{Android.modulesZet('podcasts',false);tpLees();tpZet('spotify',true);});
  assert.deepEqual(await p.evaluate(()=>[...Android._modulesUit]),[]);
  // Openen via een snelkoppeling of melding (openTool): eerst de vraag, daarna alsnog
  await p.evaluate(()=>{Android.modulesZet('notities',false);tpLees();show('home');openTool('note:abc');});
  await p.evaluate(()=>closeModal(null));assert.equal(await p.locator('#tp-los').count(),0,'alleen in een losse app');await p.evaluate(()=>openTool('note:abc'));
  assert.equal(await p.evaluate(()=>current),'home');assert.match(await p.textContent('#modal'),/Notities staat uit/);
  await p.getByRole('button',{name:'Aanzetten',exact:true}).click();assert.equal(await p.evaluate(()=>current),'notes');
  // Een id dat geen toepassing (meer) is, zet de interface in Java weer aan
  await p.evaluate(()=>{Android._modulesUit=['basis','bestaatniet'];tpLees();});
  assert.deepEqual(await p.evaluate(()=>Android._modulesUit),[]);
  // Backup uitzetten zegt dat er geen automatische backups meer komen
  await p.evaluate(()=>tpZet('backup',false));assert.match(await p.textContent('#modal'),/geen automatische backups/);
  await p.evaluate(()=>closeModal(null));
  // Een oudere app zonder de brugfuncties: een melding, geen schakelaars
  await p.evaluate(()=>{window._mz=Android.modulesZet;delete Android.modulesZet;show('toepassingen');});
  assert.equal(await p.isVisible('#tp-oud'),true);assert.equal(await p.isVisible('#tp-lijst'),false);
  await p.evaluate(()=>{Android.modulesZet=window._mz;tpRender();});assert.equal(await p.isVisible('#tp-oud'),false);
  await p.close();
  // De losse app van een toepassing die uit staat: nooit het startscherm; niet aanzetten = zeggen dat hij uit staat, met Aanzetten
  const q=await b.newPage({viewport:{width:390,height:844},colorScheme});q.on('pageerror',e=>errors.push(e.message));
  await q.addInitScript(()=>{window.__testSolo='podcasts';let a;Object.defineProperty(window,'Android',{configurable:true,get:()=>a,set:v=>{a=v;a._modulesUit=['podcasts'];}});});
  await q.goto('file://'+path.join(__dirname,'ui','index.html'));await q.waitForTimeout(300);
  assert.match(await q.textContent('#modal'),/Podcasts staat uit/);await q.evaluate(()=>closeModal(null));
  assert.equal(await q.isVisible('#s-home'),false,'geen startscherm');assert.equal(await q.isVisible('#tp-los'),true);
  assert.match(await q.textContent('#tp-los'),/Podcasts staat uit/);
  await q.screenshot({path:path.join(__dirname,'shots','losse-app-uit-'+colorScheme+'.png')});
  
  // Nog eens openen in hetzelfde venster (Openen met) en daar aanzetten: de melding blijft niet onder de tool staan
  await q.evaluate(()=>openTool('podcasts'));await q.getByRole('dialog').getByRole('button',{name:'Aanzetten',exact:true}).click();
  assert.equal(await q.evaluate(()=>current),'podcasts');assert.equal(await q.locator('#tp-los').count(),0,'melding weg');
  await q.reload();await q.waitForTimeout(300);await q.evaluate(()=>closeModal(null));
  await q.click('#tp-los button');assert.equal(await q.evaluate(()=>current),'podcasts');assert.equal(await q.locator('#tp-los').count(),0);assert.equal(await q.isVisible('#s-podcasts'),true);
  await q.close();
}
await b.close();console.log('errors',JSON.stringify(errors));if(errors.length)process.exit(1);})().catch(e=>{console.error(e);process.exit(1);});
