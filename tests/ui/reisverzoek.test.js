// Ontvangen reisverzoek: een toestemmingsformulier dat de andere ouder invulde, uit Gmail (de laatste 7 dagen, instelbaar),
// vastgehouden als concept, wat er stond nakijken en verbeteren, vergelijken met vaste gegevens, ondertekenen als
// toestemminggever (plaats standaard je woonplaats), een ID-kopie (alleen BSN, strook en QR standaard zwart) en een
// conceptantwoord in Gmail (tekst met of zonder ID-kopie). Daarna de PDF's vanzelf in de documentenkluis.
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
      {id:id(2),type:'identiteit',label:'Paspoort Rene',revision:1,fields:{persoon:id(1),documentsoort:'paspoort',document:'NX99',geldig:'2034-01-01'},images:{front:foto}},
      {id:id(3),type:'persoon',label:'Sanne',revision:1,fields:{naam:'Jansen',voornamen:'Sanne Eva',geboortedatum:'2016-03-12'}},
      {id:id(4),type:'persoon',label:'Ouder Twee',revision:1,fields:{naam:'Twee',voornamen:'Ouder'}},
      {id:id(6),type:'formulier',label:'Reis Sanne',revision:1,fields:{formulier:'reistoestemming',kind:id(3),gever1:id(1),gever2:id(4),alleen:'ja'}}];
    Android._kl.open=false;Android._kl.docs=[];
    Android._signature={version:1,ratio:.5,color:'#1a237e',paths:[[[0,0],[1,1]],[[0,1],[1,0]]]};
    Android._fa.drive={gekoppeld:true,gebruiker:'rene@gmail.com',rechtGmail:true,rechtDrive:true,rechtGmailConcept:false};
  },foto);

  // Op Formulieren, bij de reistoestemming: de rij naar het ontvangen verzoek
  await p.evaluate(()=>{fm.id='';show('pdf');});await p.getByRole('button',{name:'Formulieren invullen',exact:true}).click();
  await p.waitForFunction(()=>current==='formulieren'&&fm.id==='reistoestemming');
  // Eerst kiezen: zelf aanvragen of ontvangen (tabbladen); zelf aanvragen heeft vaste gegevens, je reizen en zelf invullen
  assert.equal(await p.isVisible('#fm-richting'),true,'keuze zelf aanvragen of ontvangen');assert.equal(await p.isVisible('#fmq-start'),true);
  assert.equal(await p.isVisible('#fm-ontvangen'),false,'ontvangen staat op een eigen tabblad');assert.equal(await p.isVisible('#pff-zelf'),true,'zelf invullen hoort bij aanvragen');
  await p.click('#fm-t-ontvangen');assert.equal(await p.isVisible('#fm-ontvangen'),true);assert.equal(await p.isVisible('#fmq-start'),false);
  assert.equal(await p.isVisible('#fm-ontv-vast'),true,'vaste gegevens ook bij ontvangen');
  assert.equal(await p.textContent('#fm-ontvangen-stand'),'Nog geen bewaarde concepten','nog geen concepten');
  await p.click('#fm-ontv-concepten');await p.waitForFunction(()=>current==='reisteken');
  assert.equal(await p.textContent('#s-reisteken h1'),'Ontvangen reisverzoek');assert.equal(await p.isVisible('#rv-concepten-kaart'),false);

  // Nog geen recht voor concepten: een melding met een knop; zoeken kan wel
  assert.match(await p.textContent('#rv-koppeling'),/concepten in Gmail/);assert.equal(await p.isVisible('#rv-koppel'),true);
  assert.equal(await p.isDisabled('#rv-zoek'),false);
  // Standaard de laatste 7 dagen; instelbaar en bewaard
  assert.equal(await p.inputValue('#rv-dagen'),'7');assert.match(await p.textContent('#rv-inst-stand'),/de laatste 7 dagen · van iedereen/);
  await p.click('#rv-inst summary');await p.selectOption('#rv-dagen','14');await p.fill('#rv-afzenders','ouder.twee@example.com');await p.dispatchEvent('#rv-afzenders','change');
  assert.deepEqual(await p.evaluate(()=>store.get('reisZoek')),{dagen:14,woorden:'',afzenders:'ouder.twee@example.com',plaats:'',bewaar:30});
  assert.equal(await p.inputValue('#rv-bewaar'),'30','concepten standaard 30 dagen bewaren');
  assert.match(await p.textContent('#rv-inst-stand'),/de laatste 14 dagen · alleen van gekozen afzenders/);

  // Zoeken: de mail staat erin, het onderwerp als tekst (niet als HTML)
  await p.click('#rv-zoek');await p.waitForFunction(()=>!rv.busy&&rv.mails.length===1);
  assert.deepEqual(await p.evaluate(()=>Android._reis.calls.find(c=>c[0]==='zoek')),['zoek',14,'','ouder.twee@example.com']);
  assert.match(await p.textContent('#rv-zoek-stand'),/Eén mail met een PDF gevonden/);
  assert.equal(await p.textContent('#rv-lijst .strow b'),'Toestemming reis <b>zomer</b>');assert.equal(await p.locator('#rv-lijst .strow b b').count(),0);
  assert.equal(await p.getAttribute('#rv-lijst .sttxt','translate'),'no');

  // Kiezen: het formulier, meteen bewaard als concept; wat de andere ouder invulde staat in de velden
  await p.click('#rv-lijst .strow');await p.waitForFunction(()=>!rv.busy&&rv.meta&&!$('#rv-papier').hidden&&rv.conceptId);
  assert.equal(await p.isVisible('#rv-werk'),true);assert.equal(await p.isVisible('#rv-ander'),false,'officieel formulier: geen waarschuwing');
  assert.equal(await p.textContent('#rv-pagina-nr'),'Pagina 1 van 2');
  assert.equal(await p.textContent('#rv-aan'),'Aan: ouder.twee@example.com');assert.equal(await p.isVisible('#rv-aan-anders'),false);
  assert.equal(await p.evaluate(()=>Object.keys(Android._reis.concepten).length),1,'vastgehouden als concept');assert.match(await p.textContent('#rv-concept-stand'),/Bewaard als concept/);
  assert.equal(await p.isVisible('#rv-concepten-kaart'),false,'een open verzoek: alleen de stappen');assert.equal(await p.isVisible('#rv-zoek'),false);assert.equal(await p.locator('#rv-concepten .strow').count(),1);
  assert.equal(await p.isVisible('#rv-p-formulier'),true,'begint bij het formulier');assert.equal(await p.isVisible('#rv-p-versturen'),false,'stappen als tabbladen');
  assert.deepEqual(await p.evaluate(()=>({...rv.oorspr})),{'kind-naam':'Jansen','kind-voornamen':'Sanne','kind-geboortedatum':'12-03-2016','gever1-naam':'Ouder','gever1-plaats':'Rotterdam','gever2-naam':'Twee'});
  assert.equal(await p.isVisible('#rv-niet-gelezen'),false);
  // Het voorbeeld vergroten (beeldZoom) en Volledig scherm in de viewer van Tools
  assert.equal(await p.isVisible('#rv-zoom-plus'),true);await p.click('#rv-zoom-plus');
  assert.equal(await p.evaluate(()=>rv.bz.zoom>1&&$('#rv-kijk').classList.contains('zoom')),true);
  assert.equal(await p.evaluate(()=>{const a=$('#rv-voorbeeld').getBoundingClientRect(),b=$('#rv-laag').getBoundingClientRect();return Math.abs(a.width-b.width)<2&&Math.abs(a.height-b.height)<2;}),true,'de laag ligt precies over de pagina');
  await p.click('#rv-zoom-n');assert.equal(await p.evaluate(()=>rv.bz.zoom),1);
  await p.click('#rv-vol');await p.waitForFunction(()=>Android._reis.calls.some(c=>c[0]==='bekijk')&&!rv.bekijkVraag);
  assert.deepEqual(await p.evaluate(()=>Android._reis.calls.find(c=>c[0]==='bekijk').slice(2)),['Toestemming reizen',false]);
  assert.equal(await p.textContent('#rv-voorbeeld-stand'),'');
  await p.click('#rv-t-gegevens');  await p.click('#rv-secties details[data-k="kind"] summary');
  assert.equal(await p.inputValue('[id="rv-v-kind-naam"]'),'Jansen');assert.equal(await p.inputValue('[id="rv-v-kind-geboortedatum"]'),'2016-03-12','datum als datumveld');
  assert.equal(await p.getAttribute('[id="rv-v-kind-naam"]','translate'),'no');
  // Plaats ondertekening: standaard je woonplaats (zoals op het formulier bij jou staat)
  assert.equal(await p.inputValue('#rv-plaats'),'Rotterdam');
  assert.match(await p.textContent('#rv-sig-stand'),/bewaarde handtekening komt op beide lijnen/);
  // Verbeteren: het oude vak wit, het nieuwe erop; Terugzetten haalt het weer weg
  await p.fill('[id="rv-v-kind-naam"]','Jansen-de Vries');
  assert.match(await p.textContent('.rv-veld[data-id="kind-naam"] .rv-veld-stand'),/Stond er: Jansen/);
  assert.match(await p.textContent('#rv-secties details[data-k="kind"] .rv-sectie-stand'),/één aangepast/);
  const pix=await p.evaluate(()=>{const c=$('#rv-laag'),k=c.width/595.276,d=c.getContext('2d').getImageData(Math.round(400*k),Math.round(181*k),1,1).data;return [...d];});
  assert.deepEqual(pix,[255,255,255,255],'het vak is wit gemaakt');
  await p.locator('.rv-veld[data-id="kind-naam"] button',{hasText:'Terugzetten'}).click();
  assert.equal(await p.inputValue('[id="rv-v-kind-naam"]'),'Jansen');assert.equal(await p.evaluate(()=>'kind-naam' in rv.waarden),false);
  await p.fill('[id="rv-v-kind-voornamen"]','Sanne Eva');
  // Vaste gegevens: jouw blok gaat erin, de rest staat als verschil onder het veld
  await p.click('#rv-vast');await p.waitForFunction(()=>tsZichtbaar()&&ts.tool==='masterdata'&&!$('#ts-open').disabled);await p.click('#ts-open');
  await p.waitForFunction(()=>cm.picker&&cm.picker.vast&&cmOpen()&&document.querySelectorAll('#cm-pick-list button').length);
  await p.click('#cm-pick-list button');await p.click('#cm-apply');await p.waitForFunction(()=>!cm.picker&&rv.masterSensitive);
  assert.equal(await p.evaluate(()=>rv.waarden['gever1-naam']),'Van Es','jouw naam in jouw blok');
  assert.equal(await p.evaluate(()=>rv.stam.has('gever1-naam')&&!('gever1-naam' in rvConceptStaat().waarden)),true,'gegevens uit Stamgegevens niet in het concept');
  assert.equal(await p.evaluate(()=>rv.vast['kind-voornamen']),'Sanne Eva');
  assert.equal(await p.evaluate(()=>rv.vast['kind-geboortedatum']),'2016-03-12');
  assert.match(await p.textContent('#rv-vast-stand'),/klopt|verschil/);
  assert.equal(await p.evaluate(()=>rvConceptStaat().waarden['kind-voornamen']),'Sanne Eva','eigen verbetering wel in het concept');

  // Weg en terug: het concept staat in de lijst en gaat verder waar je was
  await p.evaluate(()=>show('home'));await p.waitForFunction(()=>!rv.meta&&!Android._reis.open);
  await p.evaluate(()=>show('reisteken'));assert.equal(await p.locator('#rv-concepten .strow').count(),1);
  await p.click('#rv-concepten .strow');await p.waitForFunction(()=>!rv.busy&&rv.meta&&rv.conceptId);
  assert.equal(await p.evaluate(()=>rv.waarden['kind-voornamen']),'Sanne Eva');assert.equal(await p.evaluate(()=>'gever1-naam' in rv.waarden),false);
  assert.match(await p.textContent('#rv-zoek-stand'),/Concept geopend/);
  // Hetzelfde verzoek opnieuw uit de mail kiezen: het concept gaat voor (niet leeg overschreven)
  await p.evaluate(()=>show('home'));await p.waitForFunction(()=>!rv.meta&&!Android._reis.open);await p.evaluate(()=>show('reisteken'));
  await p.click('#rv-zoek');await p.waitForFunction(()=>!rv.busy&&rv.mails.length);await p.click('#rv-lijst .strow');
  await p.waitForFunction(()=>!rv.busy&&rv.meta&&rv.conceptId);
  assert.equal(await p.evaluate(()=>rv.waarden['kind-voornamen']),'Sanne Eva','opnieuw kiezen houdt de verbetering');
  assert.equal(await p.evaluate(()=>Android._reis.concepten[rv.conceptId].staat.waarden['kind-voornamen']),'Sanne Eva');
  // De tekst van het antwoord: zonder ID-kopie
  // De tekst van het antwoord volgt ID-kopie meesturen, ook als de kopie er nog niet is (standaard aan)
  assert.equal(await p.opScherm('#rv-mee'),true,'de keuze staat er al vóór de kopie');
  assert.match(await p.textContent('#rv-tekst-kop'),/met ID-kopie/);assert.match(await p.inputValue('#rv-tekst'),/identiteitsbewijs/);
  assert.match(await p.textContent('#rv-mee-stand'),/Maak eerst de ID-kopie/);assert.doesNotMatch(await p.textContent('#rv-bijlagen'),/ID-kopie/,'zonder kopie geen bijlage');
  await p.click('#rv-mee');assert.match(await p.textContent('#rv-tekst-kop'),/zonder ID-kopie/);assert.doesNotMatch(await p.inputValue('#rv-tekst'),/identiteitsbewijs/);
  assert.match(await p.textContent('#rv-mee-stand'),/zonder ID-kopie/);
  // Een eigen tekst blijft bij zijn keuze; wisselen zet de andere neer
  await p.fill('#rv-tekst','Hoi, alleen het formulier.');await p.click('#rv-mee');assert.match(await p.inputValue('#rv-tekst'),/identiteitsbewijs/);
  await p.click('#rv-mee');assert.equal(await p.inputValue('#rv-tekst'),'Hoi, alleen het formulier.');
  assert.equal(await p.evaluate(()=>store.get('reisTekst2').zonder),'Hoi, alleen het formulier.');
  await p.click('#rv-mee');assert.equal(await p.evaluate(()=>rv.mee),true);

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
  assert.match(await p.textContent('#rv-kopie-stand'),/Klaar: ID-kopie/);assert.match(await p.textContent('#rv-bijlagen'),/de ID-kopie/);
  assert.equal(await p.evaluate(()=>rv.meta&&rv.waarden['kind-voornamen']),'Sanne Eva','formulier en invoer bleven staan');
  assert.match(await p.textContent('#rv-tekst-kop'),/met ID-kopie/);assert.match(await p.inputValue('#rv-tekst'),/identiteitsbewijs/);
  // Niet meesturen: de tekst en de bijlagen volgen; weer aan
  await p.click('#rv-mee');assert.doesNotMatch(await p.inputValue('#rv-tekst'),/identiteitsbewijs/);assert.doesNotMatch(await p.textContent('#rv-bijlagen'),/ID-kopie/);
  await p.click('#rv-mee');assert.match(await p.inputValue('#rv-tekst'),/identiteitsbewijs/);
  await p.waitForFunction(()=>{const c=Object.values(Android._reis.concepten)[0];return c&&c.staat.kopieNaam;});

  // Ondertekenen zonder recht voor concepten: de PDF wel, het concept wacht
  await p.click('#rv-klaar');await p.waitForFunction(()=>!rv.busy&&rv.bestand);
  const maak=await p.evaluate(()=>Android._reis.calls.find(c=>c[0]==='maak'));
  assert.equal(maak[3],false,'geen gegevens uit Stamgegevens (weer geopend): niet via MasterExport');assert.deepEqual(maak[1],[0,1],'verbetering op pagina 1, handtekening, datum en plaats op pagina 2');assert.match(maak[2],/^Toestemming reizen ondertekend \d{4}-\d\d-\d\d$/);
  assert.match(await p.textContent('#rv-klaar-stand'),/Geef Tools het recht om concepten/);
  // Recht gegeven: nog een keer = alleen het concept (niet opnieuw ondertekenen)
  await p.evaluate(()=>{Android._fa.drive.rechtGmailConcept=true;});
  await p.click('#rv-klaar');await p.waitForFunction(()=>!rv.busy&&!$('#rv-gmail').hidden);
  assert.equal(await p.evaluate(()=>Android._reis.calls.filter(c=>c[0]==='maak').length),1);
  const concept=await p.evaluate(()=>Android._reis.calls.find(c=>c[0]==='concept')[1]);
  assert.deepEqual(concept.bijlagen,[maak[2]+'.pdf','ID-kopie afgeschermd.pdf']);assert.equal(concept.aan,undefined,'het adres bepaalt Java (uit de mail)');
  assert.match(concept.tekst,/^Hallo,\n\nHierbij het ondertekende toestemmingsformulier voor de reis, met een kopie van mijn identiteitsbewijs/);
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
  assert.equal(await p.opScherm('#rv-aan-anders'),true,'ander antwoordadres dan de afzender: waarschuwing');
  // Terug in een open verzoek: concept bewaard, terug naar de lijst (de gevonden mail staat er nog); nog eens terug = weg
  await p.evaluate(()=>goBack());await p.waitForFunction(()=>!rv.meta);
  assert.equal(await p.evaluate(()=>current),'reisteken');assert.equal(await p.isVisible('#rv-zoek'),true);assert.equal(await p.locator('#rv-lijst .strow').count(),1);
  await p.click('#rv-lijst .strow');await p.waitForFunction(()=>!rv.busy&&rv.meta);assert.equal(await p.isVisible('#rv-p-formulier'),true);
  // Zonder kopie: eerst een vraag
  assert.equal(await p.isVisible('#rv-niet-gelezen'),false,'bij een ander formulier zegt de waarschuwing het al (niet ook nog "niet gelezen")');
  await p.click('#rv-klaar');await p.waitForSelector('#modal-title:visible');assert.match(await p.textContent('#modal-title'),/Zonder ID-kopie/);
  // Toch zonder, geen recht voor het concept meer: het ondertekende formulier blijft bewaard om de kluis in te gaan
  await p.evaluate(()=>{Android._fa.drive.rechtGmailConcept=false;Android._signature={version:1,ratio:.5,color:'#1a237e',paths:[[[0,0],[1,1]]]};});
  await p.click('#modal-ok');await p.waitForFunction(()=>!rv.busy&&rv.bestand);
  assert.deepEqual(await p.evaluate(()=>store.get('reisKluis').map(i=>i.name)),[await p.evaluate(()=>rv.bestand)],'onthouden (ook als de app stopt)');
  // Weg (via ID-kopie: ook dan opgeruimd): het formulier alsnog de kluis in
  await p.evaluate(()=>{Android._kl.open=true;Android._kl.docs=[];show('idcopy');});await p.evaluate(()=>show('home'));
  await p.waitForFunction(()=>Android._kl.docs.length===1);assert.equal(await p.evaluate(()=>!rv.meta&&!Android._reis.open&&store.get('reisKluis').length===0),true);
  await p.close();
}
await b.close();console.log('errors',errors);if(errors.length)process.exit(1);})();
