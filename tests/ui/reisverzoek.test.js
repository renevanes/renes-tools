// Reisverzoek ondertekenen: een toestemmingsformulier dat iemand anders invulde, uit Gmail (de laatste 7 dagen,
// instelbaar), ondertekenen als toestemminggever met je eigen handtekening, een paspoortkopie (alleen BSN, strook en QR
// standaard zwart) en een conceptantwoord in Gmail met beide bijlagen. Daarna de PDF's vanzelf in de documentenkluis.
const {chromium}=require('playwright');const assert=require('node:assert/strict');const path=require('path');
(async()=>{const b=await chromium.launch(),errors=[];
for(const colorScheme of ['light','dark']){
  const p=await b.newPage({viewport:{width:390,height:844},colorScheme});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui/index.html'));await p.waitForTimeout(300);
  const foto=await p.evaluate(()=>{const c=document.createElement('canvas');c.width=80;c.height=50;c.getContext('2d').fillRect(0,0,10,10);return c.toDataURL('image/jpeg');});
  await p.evaluate(foto=>{
    const id=n=>'00000000-0000-0000-0000-00000000000'+n;
    Android._cm.records=[{id:id(1),type:'persoon',label:'Rene',revision:1,fields:{naam:'Van Es',voornamen:'Rene'}},
      {id:id(5),type:'profiel',label:'Mijn app-profiel',revision:1,fields:{persoon:id(1),delen:'nee'}},
      {id:id(2),type:'identiteit',label:'Paspoort Rene',revision:1,fields:{persoon:id(1),documentsoort:'paspoort',document:'NX99',geldig:'2034-01-01'},images:{front:foto}}];
    Android._kl.open=false;Android._kl.docs=[];
    Android._signature={version:1,ratio:.5,color:'#1a237e',paths:[[[0,0],[1,1]],[[0,1],[1,0]]]};
    Android._fa.drive={gekoppeld:true,gebruiker:'rene@gmail.com',rechtGmail:true,rechtDrive:true,rechtGmailConcept:false};
  },foto);

  // Op Formulieren, bij de reistoestemming: de rij naar het ontvangen verzoek
  await p.evaluate(()=>{fm.id='';show('pdf');});await p.getByRole('button',{name:'Formulieren invullen',exact:true}).click();
  await p.waitForFunction(()=>current==='formulieren'&&fm.id==='reistoestemming');
  assert.equal(await p.isVisible('#fm-reisteken'),true,'rij Ontvangen verzoek ondertekenen');
  await p.click('#fm-reisteken');await p.waitForFunction(()=>current==='reisteken');

  // Nog geen recht voor concepten: een melding met een knop; zoeken kan wel
  assert.match(await p.textContent('#rv-koppeling'),/concepten in Gmail/);assert.equal(await p.isVisible('#rv-koppel'),true);
  assert.equal(await p.isDisabled('#rv-zoek'),false);
  // Standaard de laatste 7 dagen; instelbaar en bewaard
  assert.equal(await p.inputValue('#rv-dagen'),'7');assert.match(await p.textContent('#rv-inst-stand'),/de laatste 7 dagen · van iedereen/);
  await p.click('#rv-inst summary');await p.selectOption('#rv-dagen','14');await p.fill('#rv-afzenders','ouder.twee@example.com');await p.dispatchEvent('#rv-afzenders','change');
  assert.deepEqual(await p.evaluate(()=>store.get('reisZoek')),{dagen:14,woorden:'',afzenders:'ouder.twee@example.com'});
  assert.match(await p.textContent('#rv-inst-stand'),/de laatste 14 dagen · alleen van gekozen afzenders/);

  // Zoeken: de mail staat erin, het onderwerp als tekst (niet als HTML)
  await p.click('#rv-zoek');await p.waitForFunction(()=>!rv.busy&&rv.mails.length===1);
  assert.deepEqual(await p.evaluate(()=>Android._reis.calls[0]),['zoek',14,'','ouder.twee@example.com']);
  assert.match(await p.textContent('#rv-zoek-stand'),/Eén mail met een PDF gevonden/);
  assert.equal(await p.textContent('#rv-lijst .strow b'),'Toestemming reis <b>zomer</b>');assert.equal(await p.locator('#rv-lijst .strow b b').count(),0);
  assert.equal(await p.getAttribute('#rv-lijst .sttxt','translate'),'no');

  // Kiezen: het formulier met een voorbeeld van pagina 2 (de handtekening), het officiële formulier
  await p.click('#rv-lijst .strow');await p.waitForFunction(()=>!rv.busy&&rv.meta&&!$('#rv-papier').hidden);
  assert.equal(await p.isVisible('#rv-werk'),true);assert.equal(await p.isVisible('#rv-ander'),false,'officieel formulier: geen waarschuwing');
  assert.equal(await p.textContent('#rv-pagina-nr'),'Pagina 2 van 2');
  assert.equal(await p.textContent('#rv-aan'),'Aan: ouder.twee@example.com');assert.equal(await p.isVisible('#rv-aan-anders'),false);
  assert.match(await p.textContent('#rv-sig-stand'),/bewaarde handtekening komt op beide lijnen/);
  assert.equal(await p.evaluate(()=>{const c=$('#rv-laag'),d=c.getContext('2d').getImageData(0,0,c.width,c.height).data;let n=0;for(let i=3;i<d.length;i+=4)if(d[i])n++;return n>50;}),true,'handtekening getekend op pagina 2');
  await p.fill('#rv-plaats','Rotterdam');assert.equal(await p.evaluate(()=>store.get('reisPlaats')),'Rotterdam','plaats onthouden');

  // Gegevens aanvullen (zonder BSN)
  await p.click('#rv-velden-kop');
  assert.equal(await p.locator('#rv-velden input').count(),11);assert.equal(await p.locator('#rv-v-bsn').count(),0,'geen BSN-veld');
  await p.fill('#rv-v-naam','Van Es');assert.match(await p.textContent('#rv-velden-kop'),/Eén veld ingevuld/);

  // Paspoortkopie: via Stamgegevens naar ID-kopie, met ontvanger en doel ingevuld en alleen BSN, strook en QR aan
  await p.click('#rv-kopie');
  await p.waitForFunction(()=>tsZichtbaar()&&ts.tool==='masterdata'&&!$('#ts-open').disabled);await p.click('#ts-open');
  await p.waitForFunction(()=>$('#sheet').classList.contains('on')&&$('#sheet-title').textContent==='Welk document?');
  await p.click('#sheet-acts >> text=Paspoort Rene');
  await p.waitForFunction(()=>current==='idcopy'&&idc.pages.length===1&&!idc.loading&&!idc.busy&&idc.pages[0].herken==='klaar');
  assert.equal(await p.inputValue('#id-recipient'),'Ouder Twee');assert.equal(await p.inputValue('#id-purpose'),'Toestemming reizen met minderjarige');
  assert.deepEqual(await p.evaluate(()=>idc.pages[0].velden.filter(v=>v.aan).map(v=>v.veld).sort()),['bsn','strook'],'alleen wat weg moet staat aan');
  assert.deepEqual(await p.evaluate(()=>idc.pages[0].velden.filter(v=>!v.aan).map(v=>v.veld).sort()),['documentnummer','handtekening','pasfoto']);
  await p.check('#id-checked');await p.click('#id-save');
  await p.waitForFunction(()=>current==='reisteken'&&rv.kopie);
  assert.equal(await p.evaluate(()=>Android._kl.docs.length),0,'nog niet in de kluis: eerst als bijlage');
  assert.match(await p.textContent('#rv-kopie-stand'),/Klaar: ID-kopie afgeschermd\.pdf/);assert.match(await p.textContent('#rv-bijlagen'),/de paspoortkopie/);
  assert.equal(await p.evaluate(()=>rv.meta&&rv.waarden.naam),'Van Es','formulier en invoer bleven staan');

  // Ondertekenen zonder recht voor concepten: de PDF wel, het concept wacht
  await p.click('#rv-klaar');await p.waitForFunction(()=>!rv.busy&&rv.bestand);
  const maak=await p.evaluate(()=>Android._reis.calls.find(c=>c[0]==='maak'));
  assert.equal(maak[3],false,'geen gegevens uit Stamgegevens: niet via MasterExport');assert.deepEqual(maak[1],[0,1],'je naam op pagina 1, handtekening, datum en plaats op pagina 2');assert.match(maak[2],/^Toestemming reizen ondertekend \d{4}-\d\d-\d\d$/);
  assert.match(await p.textContent('#rv-klaar-stand'),/Geef Tools het recht om concepten/);
  // Recht gegeven: nog een keer = alleen het concept (niet opnieuw ondertekenen)
  await p.evaluate(()=>{Android._fa.drive.rechtGmailConcept=true;});
  await p.click('#rv-klaar');await p.waitForFunction(()=>!rv.busy&&!$('#rv-gmail').hidden);
  assert.equal(await p.evaluate(()=>Android._reis.calls.filter(c=>c[0]==='maak').length),1);
  const concept=await p.evaluate(()=>Android._reis.calls.find(c=>c[0]==='concept')[1]);
  assert.deepEqual(concept.bijlagen,[maak[2]+'.pdf','ID-kopie afgeschermd.pdf']);assert.equal(concept.aan,undefined,'het adres bepaalt Java (uit de mail)');
  assert.match(concept.tekst,/^Hallo,\n\nHierbij het ondertekende toestemmingsformulier/);
  assert.match(await p.textContent('#rv-klaar-stand'),/concept in Gmail/);
  // Daarna vanzelf de kluis in: formulier en kopie
  await p.waitForFunction(()=>tsZichtbaar()&&ts.tool==='kluis'&&!$('#ts-open').disabled);await p.click('#ts-open');
  await p.waitForFunction(()=>!kc.bezig&&!kc.wacht&&!kc.rij.length&&Android._kl.docs.length===2);
  assert.deepEqual(await p.evaluate(()=>Android._kl.docs.map(d=>d.category+'|'+d.source).sort()),['Formulieren|formulier','Identiteit|idkopie']);
  if(await p.evaluate(()=>current!=='reisteken'))await p.evaluate(()=>show('reisteken'));
  await p.screenshot({path:path.join(__dirname,'shots','reisverzoek-'+colorScheme+'.png'),fullPage:true});

  // Weg van het scherm: het formulier is weg (ook in Java)
  await p.evaluate(()=>show('home'));
  assert.equal(await p.evaluate(()=>!rv.meta&&Android._reis.calls.at(-1)[0]==='sluit'&&!Android._reis.open),true);
  await p.close();
}
// Geen mail gevonden, een ander formulier, en zonder koppeling
{
  const p=await b.newPage({viewport:{width:390,height:844}});p.on('pageerror',e=>errors.push(e.message));
  await p.goto('file://'+path.join(__dirname,'ui/index.html'));await p.waitForTimeout(300);
  await p.evaluate(()=>show('reisteken'));
  assert.equal(await p.isDisabled('#rv-zoek'),true,'zonder koppeling kan zoeken niet');assert.match(await p.textContent('#rv-koppeling'),/Koppel eerst Google/);
  await p.evaluate(()=>{Android._fa.drive={gekoppeld:true,rechtGmail:true,rechtGmailConcept:true};Android._reisInit().mails=[];rvRender();});
  await p.click('#rv-zoek');await p.waitForFunction(()=>!rv.busy);
  assert.match(await p.textContent('#rv-zoek-stand'),/Geen reisverzoek gevonden in de mail van de laatste 7 dagen/);
  await p.evaluate(()=>{const r=Android._reisInit();r.mails=[{id:'abc',van:'x@example.com',aan:'y@example.org',anders:true,onderwerp:'Formulier',datum:Date.now(),bijlagen:[{i:0,naam:'ander.pdf'}]}];r.paginas=[[612,792]];});
  await p.click('#rv-zoek');await p.waitForFunction(()=>!rv.busy&&rv.mails.length);await p.click('#rv-lijst .strow');
  await p.waitForFunction(()=>!rv.busy&&rv.meta);
  assert.equal(await p.isVisible('#rv-ander'),true,'een ander formulier: waarschuwing');
  assert.equal(await p.isVisible('#rv-aan-anders'),true,'ander antwoordadres dan de afzender: waarschuwing');
  // Zonder kopie: eerst een vraag
  await p.click('#rv-klaar');await p.waitForSelector('#modal-title:visible');assert.match(await p.textContent('#modal-title'),/Zonder paspoortkopie/);
  // Toch zonder, geen recht voor het concept meer: het ondertekende formulier blijft bewaard om de kluis in te gaan
  await p.evaluate(()=>{Android._fa.drive.rechtGmailConcept=false;Android._signature={version:1,ratio:.5,color:'#1a237e',paths:[[[0,0],[1,1]]]};});
  await p.click('#modal-ok');await p.waitForFunction(()=>!rv.busy&&rv.bestand);
  assert.deepEqual(await p.evaluate(()=>store.get('reisKluis').map(i=>i.name)),[await p.evaluate(()=>rv.bestand)],'onthouden (ook als de app stopt)');
  // Weg (via ID-kopie: ook dan opgeruimd) zonder concept: alsnog de kluis in
  await p.evaluate(()=>{Android._kl.open=true;Android._kl.docs=[];show('idcopy');});await p.evaluate(()=>show('home'));
  await p.waitForFunction(()=>Android._kl.docs.length===1);assert.equal(await p.evaluate(()=>!rv.meta&&!Android._reis.open&&store.get('reisKluis').length===0),true);
  await p.close();
}
await b.close();console.log('errors',errors);if(errors.length)process.exit(1);})();
