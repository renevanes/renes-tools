/* Reisverzoek ondertekenen (wens van Rene, 16-12-2026): een toestemmingsformulier voor reizen met een minderjarige dat
 * iemand anders invulde en per mail stuurde. Tools zoekt het in Gmail (de Google-koppeling van Facturen, alleen lezen; de
 * laatste 7 dagen, instelbaar), toont het, zet je gegevens als toestemminggever, datum, plaats en je eigen bewaarde
 * handtekening erop, maakt een afgeschermde paspoortkopie (ID-kopie, alleen BSN, strook en QR standaard zwart) en zet een
 * conceptantwoord met beide bijlagen in Gmail. Versturen doet Rene zelf. Het formulier staat alleen in het geheugen van
 * Java (ReisVerzoek); de ondertekende PDF en de kopie gaan na het concept vanzelf de documentenkluis in.
 * Prefix rv. Java: ReisVerzoek, ReisBridge. Test: tests/ui/reisverzoek.test.js, ReisVerzoekTest. */
const rv = {vraag:0, mails:[], meta:null, paginas:[], page:0, previews:{}, waarden:{}, bestand:'', kopie:null, busy:false, masterSensitive:false};
const RV_DAGEN = [1, 3, 7, 14, 30, 60, 90];
// Je handtekening als toestemminggever, op beide plekken: pagina 1 bij "Handtekening(en)" boven de lijn op y 756,9 (de regel
// erboven eindigt op y 726,4), en pagina 2 boven de lijn op y 326,5 (de kop "Handtekening van de persoon/personen" eindigt op y 273).
const RV_SIG = {gever1:[{page:0,x:207,y:728,w:141,h:28},{page:1,x:59.528,y:280,w:141,h:44}], gever2:[{page:0,x:377,y:728,w:141,h:28},{page:1,x:306.508,y:280,w:141,h:44}]};
// Wat je zelf aanvult (de BSN bewust niet: die hoort er niet op, en staat ook op de kopie niet).
const RV_VELDEN = ['naam','initialen','geboortedatum','geboorteplaats','nationaliteit','document','geldig','adres','postcode','plaats','telefoon'];
const RV_ONDERWEG = ['masterdata','idcopy','facgoogle','fackopp'];

function rvKan(){ return typeof Android.reisStand==='function'&&!isPlay(); }
function rvStand(){ try{ return JSON.parse(Android.reisStand()||'{}'); }catch(e){ return {}; } }
function rvOpen(){ if(rvKan())show('reisteken'); }
function rvInst(){ const s=store.get('reisZoek',{})||{}; return {dagen:RV_DAGEN.includes(+s.dagen)?+s.dagen:7, woorden:typeof s.woorden==='string'?s.woorden.slice(0,400):'', afzenders:typeof s.afzenders==='string'?s.afzenders.slice(0,400):''}; }
function rvStandaardWoorden(){ return 'toestemming, reistoestemming, reizen met minderjarige, minderjarige'; } // taal-vast: zoekwoorden in Nederlandse mail
function rvTekstStandaard(){ return [t('Hallo,'),t('Hierbij het ondertekende toestemmingsformulier voor de reis, met een kopie van mijn paspoort (BSN afgeschermd).'),t('Met vriendelijke groet,')].join('\n\n'); }

function enterReisteken(vorige){
  idc.voorReis=null; // terug zonder kopie (Stamgegevens gesloten zonder keuze)
  const i=rvInst(),sel=$('#rv-dagen');
  if(!sel.options.length)RV_DAGEN.forEach(d=>sel.append(new Option(tn(d,'De laatste dag','De laatste {n} dagen'),String(d))));
  sel.value=String(i.dagen);$('#rv-afzenders').value=i.afzenders;$('#rv-woorden').value=i.woorden;$('#rv-woorden').placeholder=rvStandaardWoorden();
  if(!$('#rv-tekst').value)$('#rv-tekst').value=store.get('reisTekst','')||rvTekstStandaard();
  if(!RV_ONDERWEG.includes(vorige)&&vorige!=='reisteken'&&!rv.meta){$('#rv-zoek-stand').textContent='';rvKluisNu();}
  rvRender();
}
/* Onderweg in de stappen van het verzoek (ook de schermen van Stamgegevens): het verzoek blijft open. */
function rvOnderweg(s){ return RV_ONDERWEG.includes(s)||typeof CM_SCR!=='undefined'&&CM_SCR.includes(s); }
function rvLeave(naar,vorige){ if(rvOnderweg(naar)||!rv.meta&&vorige!=='reisteken')return; // wat nog over is van een vorige keer: bij het volgende openen
  rvKluisOnthoud(); rvWis(); rvKluisNu(); }
/* Wat al gemaakt is en nog onder Gemaakt staat (geen concept): net als elke PDF-tool daarna vanzelf de documentenkluis in. */
function rvKluisItems(){
  const items=(store.get('reisKluis',[])||[]).filter(i=>i&&typeof i.name==='string'&&i.name!==rv.bestand&&(!rv.kopie||i.name!==rv.kopie.name)).slice(0,4);
  if(rv.bestand)items.push({name:rv.bestand,category:t('Formulieren'),source:'formulier'});
  if(rv.kopie)items.push({name:rv.kopie.name,title:rv.kopie.title,category:t('Identiteit'),source:'idkopie',link:rv.kopie.link});
  return items;
}
/* Onthouden wat nog de kluis in moet (ook als de app intussen stopt): bij het volgende openen gaat het alsnog. */
function rvKluisOnthoud(){ store.set('reisKluis',rvKluisItems()); }
function rvKluisNu(){ const items=rvKluisItems();store.set('reisKluis',[]);if(!items.length||typeof kcNaMaken!=='function')return;let al=[];try{al=JSON.parse(Android.pdfOutputs()).map(o=>o.name);}catch(e){}const nog=items.filter(i=>al.includes(i.name));if(nog.length)kcNaMaken(nog); }
function rvWis(){
  rv.vraag++;rv.zoekVraag=rv.laadVraag=rv.maakVraag=rv.conceptVraag=rv.voorbeeldVraag='';rv.mails=[];rv.meta=null;rv.paginas=[];rv.page=0;rv.previews={};rv.waarden={};rv.bestand='';rv.kopie=null;rv.busy=false;rv.masterSensitive=false;
  if(typeof Android.reisSluit==='function')Android.reisSluit();
  if(rv.stamGebonden&&typeof Android.masterReleaseForm==='function')Android.masterReleaseForm();rv.stamGebonden=false;
  $('#rv-lijst').replaceChildren();$('#rv-werk').hidden=true;$('#rv-klaar-stand').textContent='';$('#rv-gmail').hidden=true;$('#rv-tekst').value='';
  const c=$('#rv-laag');c.getContext('2d').clearRect(0,0,c.width,c.height);$('#rv-voorbeeld').removeAttribute('src');$('#rv-papier').hidden=true;
}
function rvRender(){
  const s=rvStand(),i=rvInst();
  const melding=!s.gekoppeld?t('Koppel eerst Google met toegang tot Gmail (alleen lezen) en concepten maken.'):!s.gmail?t('Geef Tools toegang tot Gmail (alleen lezen) om het formulier te vinden.'):!s.concept?t('Geef Tools ook het recht om concepten in Gmail te maken, voor het antwoord.'):'';
  $('#rv-koppeling').textContent=melding;$('#rv-koppeling').hidden=!melding;$('#rv-koppel').hidden=!melding;
  $('#rv-koppel').textContent=s.gekoppeld?t('Rechten van Google aanpassen'):t('Google koppelen');
  $('#rv-zoek').disabled=rv.busy||!s.gekoppeld||!s.gmail;
  $('#rv-inst-stand').textContent=[tn(i.dagen,'de laatste dag','de laatste {n} dagen'),i.afzenders?t('alleen van gekozen afzenders'):t('van iedereen')].join(' · ');
  $('#rv-werk').hidden=!rv.meta;
  if(rv.meta)rvWerkRender();
}
function rvKoppelen(){ if(typeof soloOk==='function'&&!soloOk('facturen')){toast(t('Koppel Google in Tools zelf: Facturen → Instellingen → Koppelingen.'));return;} if(typeof faNaar==='function'){ faNaar('facgoogle'); const c=$('#fa-gd-r-concept'),g=$('#fa-gd-r-gmail'); if(c)c.checked=true; if(g)g.checked=true; const st=$('#fa-gd-setup'); if(st)st.style.display='block'; } }
function rvInstBewaar(){
  store.set('reisZoek',{dagen:+$('#rv-dagen').value||7, woorden:$('#rv-woorden').value.trim().slice(0,400), afzenders:$('#rv-afzenders').value.trim().slice(0,400)});rvRender();
}
function rvInstStandaard(){ store.set('reisZoek',{dagen:7,woorden:'',afzenders:''});$('#rv-dagen').value='7';$('#rv-woorden').value='';$('#rv-afzenders').value='';rvRender(); }

// ---------- zoeken en kiezen ----------
function rvZoek(){
  if(rv.busy||!rvKan())return;const i=rvInst();rv.busy=true;const vraag=String(++rv.vraag);rv.zoekVraag=vraag;
  uiWachtTekst($('#rv-zoek-stand'),t('Gmail doorzoeken…'));$('#rv-lijst').replaceChildren();rvRender();
  Android.reisZoek(i.dagen,i.woorden,i.afzenders,vraag);
}
window.onReisZoek=function(r){
  if(!r||r.vraag!==rv.zoekVraag)return;rv.busy=false;rv.zoekVraag='';
  if(!r.ok){$('#rv-zoek-stand').textContent=r.fout||t('Zoeken is niet gelukt.');rvRender();return;}
  rv.mails=Array.isArray(r.mails)?r.mails.slice(0,20):[];const i=rvInst();
  $('#rv-zoek-stand').textContent=rv.mails.length?tn(rv.mails.length,'Eén mail met een PDF gevonden. Kies het formulier.','{n} mails met een PDF gevonden. Kies het formulier.')
    :tn(i.dagen,'Geen reisverzoek gevonden in de mail van de laatste dag.','Geen reisverzoek gevonden in de mail van de laatste {n} dagen.');
  rvLijst();rvRender();
};
function rvLijst(){
  const box=$('#rv-lijst');box.replaceChildren();if(!rv.mails.length)return;
  const kaart=document.createElement('div');kaart.className='card stlist';
  for(const m of rv.mails)for(const b of (m.bijlagen||[]).slice(0,5)){
    const knop=document.createElement('button');knop.type='button';knop.className='strow';
    const ic=document.createElement('span');ic.className='stic';ic.innerHTML=uiIcon('document');
    const tx=document.createElement('span');tx.className='sttxt';tx.setAttribute('translate','no');
    const kop=document.createElement('b');kop.textContent=m.onderwerp||b.naam||'';
    const kl=document.createElement('small');kl.textContent=[m.van,m.datum?fmtDT(m.datum):'',b.naam].filter(Boolean).join(' · ');
    tx.append(kop,kl);const pijl=document.createElement('span');pijl.className='ui-icon stchev';pijl.dataset.icon='chevron-right';
    knop.append(ic,tx,pijl);knop.addEventListener('click',()=>rvKies(m.id,b.i));kaart.append(knop);
  }
  box.append(kaart);
}
function rvKies(id,i){
  if(rv.busy)return;rv.busy=true;const vraag=String(++rv.vraag);rv.laadVraag=vraag;
  uiWachtTekst($('#rv-zoek-stand'),t('Formulier ophalen…'));rvRender();Android.reisLaad(id,i,vraag);
}
window.onReisLaad=function(r){
  if(!r||r.vraag!==rv.laadVraag)return;rv.busy=false;rv.laadVraag='';
  if(!r.ok){$('#rv-zoek-stand').textContent=r.fout||t('Het formulier kan niet worden opgehaald.');rvRender();return;}
  if(rv.stamGebonden&&typeof Android.masterReleaseForm==='function')Android.masterReleaseForm();rv.stamGebonden=false;
  rvKluisOnthoud();rv.bestand='';rv.kopie=null;rvKluisNu();
  rv.meta={van:r.van||'',aan:r.aan||'',onderwerp:r.onderwerp||'',naam:r.naam||'',anders:!!r.antwoordAnders};rv.paginas=(r.paginas||[]).map(p=>({width:+p.width,height:+p.height}));
  rv.page=Math.min(1,rv.paginas.length-1);rv.previews={};rv.waarden={};rv.bestand='';rv.kopie=null;rv.masterSensitive=false;
  $('#rv-datum').value=rgToday();$('#rv-plaats').value=store.get('reisPlaats','')||'';$('#rv-sig').checked=true;$('#rv-wie').value='gever1';
  $('#rv-zoek-stand').textContent=t('Formulier geladen. Controleer het hieronder.');$('#rv-klaar-stand').textContent='';$('#rv-gmail').hidden=true;
  rvRender();rvVoorbeeld();$('#rv-werk').scrollIntoView({block:'start'});
};
/* Het officiële formulier (twee pagina's A4, zoals ons sjabloon)? Alleen dan staan de vakken zeker op hun plek. */
function rvOfficieel(){ const def=fmReistoestemming().pages; return rv.paginas.length===def.length&&rv.paginas.every((p,i)=>Math.abs(p.width/def[i].width-1)<.01&&Math.abs(p.height/def[i].height-1)<.01); }

// ---------- gegevens, ondertekenen en voorbeeld ----------
function rvWie(){ rv.bestand='';rvWijzig(); }
function rvWijzig(){ rv.bestand='';$('#rv-klaar-stand').textContent='';$('#rv-gmail').hidden=true;const p=$('#rv-plaats').value.trim();if(p&&!rv.masterSensitive)store.set('reisPlaats',p.slice(0,80));rvSigStand();rvTeken();rvKnoppen(); }
function rvVeldDef(){ const s=fmReistoestemming().sections.flatMap(x=>x.fields);return RV_VELDEN.map(k=>s.find(f=>f.id==='gever1-'+k)).filter(Boolean); }
function rvWerkRender(){
  $('#rv-bron').textContent=[rv.meta.van,rv.meta.onderwerp,rv.meta.naam].filter(Boolean).join(' · ');
  $('#rv-ander').hidden=rvOfficieel();
  $('#rv-aan').textContent=rv.meta.aan?t('Aan: {adres}',{adres:rv.meta.aan}):t('Geen adres om naar te antwoorden gevonden.');
  $('#rv-aan-anders').hidden=!rv.meta.anders; // een ander antwoordadres dan de afzender: kan iemand anders zijn
  rvVeldenRender();rvSigStand();rvKopieStand();rvBijlagen();rvKnoppen();
}
function rvVeldenRender(){
  const box=$('#rv-velden');box.replaceChildren();
  for(const f of rvVeldDef()){
    const key=f.id.slice(7),lab=document.createElement('label');lab.className='f';lab.htmlFor='rv-v-'+key;lab.textContent=f.label;
    const inp=document.createElement('input');inp.className='search';inp.id='rv-v-'+key;inp.type=f.type==='date'?'date':f.type==='tel'?'tel':'text';
    inp.autocomplete='off';inp.setAttribute('translate','no');inp.value=rv.waarden[key]||'';inp.addEventListener('input',()=>{rv.waarden[key]=inp.value;rvWijzig();rvVeldenKop();});
    box.append(lab,inp);
  }
  rvVeldenKop();
}
function rvVeldenKop(){ const n=RV_VELDEN.filter(k=>(rv.waarden[k]||'').trim()).length;$('#rv-velden-kop').textContent=n?tn(n,'Eén veld ingevuld','{n} velden ingevuld'):t('Niets aanvullen');if(n)$('#rv-velden-blok').open=true; }
function rvSigStand(){
  const s=sigHuidig(),aan=$('#rv-sig').checked;
  $('#rv-sig-stand').textContent=!aan?t('Je tekent zelf, op papier of in een andere app.'):sig.error||(s?t('Je bewaarde handtekening komt op beide lijnen van de toestemminggever (pagina 1 en 2).'):t('Er is nog geen handtekening bewaard.'));
  $('#rv-sig-teken').hidden=!aan;$('#rv-sig-teken').textContent=s?t('Opnieuw tekenen'):t('Handtekening tekenen');
}
function rvSigTeken(){ if(!rv.busy)sigTeken({bewaard:()=>rvWijzig()}); }
function rvUitStam(){
  if(rv.busy||typeof cmPick!=='function')return;const wie=$('#rv-wie').value,mapping={};
  for(const k of RV_VELDEN)mapping[k]={id:k,current:()=>rv.waarden[k]};
  cmPick('formulieren',wie,mapping,fields=>{for(const [k,v] of Object.entries(fields))if(mapping[k])rv.waarden[k]=String(v||'');rv.masterSensitive=true;rv.stamGebonden=true;rv.bestand='';rvVeldenRender();rvWijzig();});
}
function rvPagina(d){ if(rv.busy)return;rv.page=Math.max(0,Math.min(rv.paginas.length-1,rv.page+d));rvVoorbeeld(); }
function rvVoorbeeld(){
  $('#rv-pagina-nr').textContent=t('Pagina {n} van {totaal}',{n:rv.page+1,totaal:rv.paginas.length});
  $('#rv-vorige').disabled=rv.page===0;$('#rv-volgende').disabled=rv.page>=rv.paginas.length-1;
  const klaar=rv.previews[rv.page];if(klaar){rvToon(klaar);return;}
  $('#rv-papier').hidden=true;uiWachtTekst($('#rv-voorbeeld-stand'),t('Voorbeeld laden…'));rv.voorbeeldVraag=String(++rv.vraag);
  Android.reisVoorbeeld(rv.page,rv.voorbeeldVraag);
}
window.onReisVoorbeeld=function(r){
  if(!r||r.vraag!==rv.voorbeeldVraag||r.pagina!==rv.page)return;
  if(!r.ok||!/^data:image\/jpeg;base64,/.test(r.preview||'')){$('#rv-voorbeeld-stand').textContent=r.fout||t('Het voorbeeld kan niet worden geladen.');return;}
  rv.previews[r.pagina]=r.preview;rvToon(r.preview);
};
function rvToon(src){ $('#rv-voorbeeld').src=src;$('#rv-papier').hidden=false;$('#rv-voorbeeld-stand').textContent='';rvTeken(); }
function rvTeken(){
  if(!rv.meta||$('#rv-papier').hidden)return;
  try{rvLaag($('#rv-laag'),rv.page);$('#rv-voorbeeld-stand').textContent='';}catch(e){$('#rv-voorbeeld-stand').textContent=e.message;}
}
function rvWaarde(f,key){
  let v=(key==='datum'?$('#rv-datum').value:key==='tekenplaats'?$('#rv-plaats').value:rv.waarden[key]||'').trim();
  if((f.type==='date'||key==='datum')&&/^\d{4}-\d{2}-\d{2}$/.test(v))v=v.split('-').reverse().join('-'); // het formulier vraagt dag-maand-jaar
  if(f.compact)v=v.replace(/\s/g,'').toUpperCase();
  return v;
}
/* De tekenlaag van één pagina, zoals fmTeken: alleen jouw blok als toestemminggever, datum, plaats en de handtekening. */
function rvLaag(canvas,page){
  const size=rv.paginas[page],scale=Math.min(2.5,4096/size.width,4096/size.height,Math.sqrt(5_800_000/(size.width*size.height)));
  canvas.width=Math.round(size.width*scale);canvas.height=Math.round(size.height*scale);
  const ctx=canvas.getContext('2d');ctx.scale(canvas.width/size.width,canvas.height/size.height);ctx.fillStyle='#000000';ctx.textBaseline='middle';
  const wie=$('#rv-wie').value,alle=fmReistoestemming().sections.flatMap(x=>x.fields);let iets=false;
  for(const key of RV_VELDEN.concat(['datum','tekenplaats'])){
    const f=alle.find(x=>x.id===wie+'-'+key)||{};const value=rvWaarde(f,key);if(!value)continue;
    const doelen=FM_REIS_POS[wie+'-'+key]||[],delen=doelen.filter(d=>d.part);
    if(delen.length&&value.length>Math.max(...delen.map(d=>d.part[1])))throw new Error(t('De tekst bij {veld} past niet in de PDF. Kort de invoer in.',{veld:f.label||key}));
    for(const d of doelen){
      if(d.page!==page)continue;let v=d.part?value.slice(d.part[0],d.part[1]):value;if(!v)continue;
      let font=Math.min(d.font||9,d.h-1);ctx.font=font+'px sans-serif';
      while(ctx.measureText(v).width>d.w-2&&font>6){font=Math.max(6,font-.25);ctx.font=font+'px sans-serif';}
      if(ctx.measureText(v).width>d.w-2)throw new Error(t('De tekst bij {veld} past niet in de PDF. Kort de invoer in.',{veld:f.label||key}));
      ctx.fillText(v,d.x+1,d.y+d.h/2);iets=true;
    }
  }
  for(const sg of RV_SIG[wie]){
    if(!$('#rv-sig').checked||sg.page!==page)continue;
    const s=sigLoad();if(sig.error)throw new Error(sig.error);if(!s)throw new Error(t('Er is nog geen handtekening bewaard. Teken hem eerst (Handtekening tekenen), of zet Je bewaarde handtekening plaatsen uit.'));
    sigPaint(ctx,s,sg,{onder:true});iets=true;
  }
  return iets;
}

// ---------- paspoortkopie ----------
function rvKopie(){
  if(rv.busy||typeof idCopyUitStam!=='function'||!idCopyStamKan())return;
  idc.voorReis={ontvanger:rvNaam(rv.meta.van)||t('de andere ouder'),doel:t('Toestemming reizen met minderjarige')};idCopyUitStam();
}
function rvNaam(van){ const s=String(van||'').replace(/<[^>]*>/g,'').replace(/"/g,'').trim();return s.length<=60?s:s.slice(0,60); }
function rvKopieKlaar(k){ rv.kopie=k;rvKluisOnthoud();$('#rv-klaar-stand').textContent='';$('#rv-gmail').hidden=true;show('reisteken');rvKopieStand();rvBijlagen();rvKnoppen();toast(t('De paspoortkopie gaat mee als bijlage.')); }
function rvKopieStand(){ $('#rv-kopie-stand').textContent=rv.kopie?t('Klaar: {naam}',{naam:rv.kopie.name}):t('Nog geen kopie.');$('#rv-kopie').textContent=rv.kopie?t('Opnieuw maken'):t('Paspoortkopie maken');$('#rv-kopie').hidden=!idCopyStamKan(); }
function rvBijlagen(){ $('#rv-bijlagen').textContent=t('Bijlagen: {lijst}',{lijst:[t('het ondertekende formulier'),rv.kopie?t('de paspoortkopie'):''].filter(Boolean).join(t(' en '))}); }
function rvKnoppen(){ const s=rvStand();$('#rv-klaar').disabled=rv.busy||!rv.meta||!rv.meta.aan;$('#rv-klaar').textContent=s.concept===false?t('Ondertekenen (concept: eerst het recht geven)'):t('Ondertekenen en concept klaarzetten');$('#rv-stam').disabled=rv.busy;$('#rv-kopie').disabled=rv.busy; }
function rvTekstBewaar(){ const v=$('#rv-tekst').value;store.set('reisTekst',v.trim()===rvTekstStandaard().trim()?'':v.slice(0,5000)); }

// ---------- ondertekenen en concept ----------
function rvKlaarzetten(){
  if(rv.busy||!rv.meta)return;
  if(!rv.kopie)return askConfirm(t('Zonder paspoortkopie?'),t('Op het formulier staat dat een kopie van je paspoort of identiteitskaart erbij moet. Je kunt hem nu eerst maken.'),t('Toch zonder'),()=>rvMaak());
  rvMaak();
}
function rvMaak(){
  if(rv.bestand)return rvConcept();
  rv.busy=true;rvKnoppen();uiWachtTekst($('#rv-klaar-stand'),t('Ondertekend formulier maken…'));const vraag=rv.maakVraag=String(++rv.vraag);
  requestAnimationFrame(()=>setTimeout(()=>{
    if(rv.maakVraag!==vraag)return;
    try{
      const lagen=[];rv.paginas.forEach((_,page)=>{const c=document.createElement('canvas');if(rvLaag(c,page))lagen.push({page,png:c.toDataURL('image/png')});});
      if(!lagen.length)throw new Error(t('Er staat nog niets om op het formulier te zetten.'));
      Android.reisMaak(JSON.stringify(lagen),t('Toestemming reizen ondertekend {datum}',{datum:$('#rv-datum').value||rgToday()}),!!rv.masterSensitive,vraag);
    }catch(e){rv.busy=false;rv.maakVraag='';$('#rv-klaar-stand').textContent=e.message;rvKnoppen();}
  },30));
}
window.onReisGemaakt=function(r){
  if(!r||r.vraag!==rv.maakVraag)return;rv.maakVraag='';rv.busy=false;
  if(!r.ok||!r.name){$('#rv-klaar-stand').textContent=r.fout||t('De PDF kan niet worden gemaakt.');rvKnoppen();return;}
  rv.bestand=r.name;rvKluisOnthoud();rvConcept();
};
function rvConcept(){
  if(rvStand().concept===false){$('#rv-klaar-stand').textContent=t('Het formulier is ondertekend ({naam}, onder PDF → Gemaakt). Geef Tools het recht om concepten in Gmail te maken en tik dan nog eens.',{naam:rv.bestand});$('#rv-koppel').hidden=false;rvKnoppen();return;}
  rv.busy=true;rvKnoppen();uiWachtTekst($('#rv-klaar-stand'),t('Concept in Gmail klaarzetten…'));const vraag=rv.conceptVraag=String(++rv.vraag);
  Android.reisConcept(JSON.stringify({tekst:$('#rv-tekst').value,bijlagen:[rv.bestand].concat(rv.kopie?[rv.kopie.name]:[])}),vraag);
}
window.onReisConcept=function(r){
  if(!r||r.vraag!==rv.conceptVraag)return;rv.conceptVraag='';rv.busy=false;
  if(!r.ok){$('#rv-klaar-stand').textContent=r.fout||t('Het concept kan niet worden klaargezet.');rvKnoppen();return;}
  $('#rv-klaar-stand').textContent=t('Het antwoord staat als concept in Gmail, met de bijlagen. Controleer het en verstuur het zelf.');$('#rv-gmail').hidden=false;
  // Daarna vanzelf versleuteld de documentenkluis in (49b-kluis-centraal.js)
  rvKluisOnthoud();rv.bestand='';rv.kopie=null;rvKluisNu();
  rvKopieStand();rvBijlagen();rvKnoppen();
};
