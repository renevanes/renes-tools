// Schermafbeeldingen toestaan per gevoelig onderdeel (Instellingen → Schermafbeeldingen, ook op ID-kopie zelf), en het
// voorbeeld van ID-kopie dat niet klein wordt door het toetsenbord of een staande foto.
const {chromium}=require('playwright');const assert=require('node:assert/strict');const path=require('path');
(async()=>{const b=await chromium.launch(),errors=[];
for(const colorScheme of ['light','dark']){
  const p=await b.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui','index.html'));await p.waitForTimeout(300);
  // Overzicht: standaard overal afgeschermd
  await p.evaluate(()=>show('settings'));assert.equal(await p.textContent('#st-sum-scherm'),'Overal afgeschermd');
  await p.click('#st-scherm');assert.equal(await p.evaluate(()=>current),'setscherm');
  for(const s of ['idkopie','stamgegevens','bank'])assert.equal(await p.getAttribute('#sa-'+s,'aria-checked'),'false');
  assert.equal(await p.textContent('#sa-bank-st'),'Afgeschermd');assert.equal(await p.isVisible('#sa-oud'),false);
  await p.click('#sa-bank');assert.equal(await p.evaluate(()=>Android._sa.bank),false,'eerst een vraag');
  await p.getByRole('button',{name:'Toestaan',exact:true}).click();assert.equal(await p.evaluate(()=>Android._sa.bank),true);
  assert.equal(await p.getAttribute('#sa-bank','aria-checked'),'true');assert.equal(await p.textContent('#sa-bank-st'),'Toegestaan');
  await p.evaluate(()=>goBack());assert.equal(await p.textContent('#st-sum-scherm'),'Toegestaan bij één onderdeel');
  // Uitzetten vraagt niets
  await p.click('#st-scherm');await p.click('#sa-bank');assert.equal(await p.evaluate(()=>Android._sa.bank),false);
  // Vóór Android 13: niet te kiezen, met de reden
  await p.evaluate(()=>{Android._sa.kan=false;saRender();});
  assert.equal(await p.isDisabled('#sa-idkopie'),true);assert.equal(await p.isVisible('#sa-android'),true);
  await p.evaluate(()=>{delete Android._sa.kan;saRender();});assert.equal(await p.isDisabled('#sa-idkopie'),false);assert.equal(await p.isVisible('#sa-android'),false);
  await p.evaluate(()=>goBack());
  // Zoeken in de instellingen vindt het
  assert.ok(await p.evaluate(()=>SET_REG.some(r=>r.id==='schermafbeeldingen')));
  // ID-kopie: de schakelaar staat op het scherm zelf (weggaan wist het werk)
  await p.evaluate(()=>show('pdf'));await p.getByRole('button',{name:'ID-kopie afschermen',exact:true}).click();
  assert.equal(await p.isVisible('#id-sa-rij'),true);assert.equal(await p.getAttribute('#id-sa','aria-checked'),'false');
  await p.click('#id-sa');await p.getByRole('button',{name:'Toestaan',exact:true}).click();assert.equal(await p.evaluate(()=>Android._sa.idkopie),true);assert.match(await p.textContent('#id-sa-st'),/kunt hier een schermafbeelding/);
  await p.click('#id-sa');assert.equal(await p.evaluate(()=>Android._sa.idkopie),false);
  // Het voorbeeld: niet kleiner door het toetsenbord (een lager venster), en een staande foto minstens 60% breed
  await p.click('#id-pick');if(await p.isVisible('#sheet.on'))await p.click('#sheet-acts >> text=Bestand op de telefoon');
  await p.waitForFunction(()=>idc.pages.length===2&&!idc.loading);
  const fit=()=>p.evaluate(()=>parseInt($('#id-scroll').style.getPropertyValue('--id-fit')));
  await p.evaluate(()=>uiTab('#id-stappen','watermerk'));await p.waitForTimeout(100);const voor=await fit();
  await p.setViewportSize({width:390,height:420});await p.waitForTimeout(200);
  assert.equal(await fit(),voor,'toetsenbord open: het voorbeeld blijft even groot');
  await p.setViewportSize({width:390,height:844});
  await p.evaluate(()=>{idc.meta={...idc.meta,w:300,h:1200};idCopyFit();});
  const breed=await p.evaluate(()=>$('#id-scroll').clientWidth-10);assert.ok(await fit()>=Math.round(breed*.6),'staande foto: minstens 60% breed');
  await p.close();
}
await b.close();assert.deepEqual(errors,[]);console.log('Schermafbeeldingen en ID-kopie-voorbeeld: errors []');
})().catch(e=>{console.error(e);console.log('errors ['+e.message+']');process.exit(1);});
