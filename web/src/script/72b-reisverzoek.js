/* Ontvangen reisverzoek (wens van Rene, 16-12-2026): een toestemmingsformulier voor reizen met een minderjarige dat de
 * andere ouder invulde en per mail stuurde. Tools zoekt het in Gmail (de Google-koppeling van Facturen, alleen lezen; de
 * laatste 7 dagen, instelbaar), houdt het vast als concept (versleuteld op de telefoon, ReisConcept), toont wat er al stond
 * (uit de velden en annotaties van de PDF, PdfPlat) zodat Rene het kan nakijken en verbeteren (het oude wit, het nieuwe
 * erop), vergelijkt het met zijn vaste gegevens, zet zijn gegevens als toestemminggever, datum, plaats (standaard zijn
 * woonplaats) en zijn eigen bewaarde handtekening erop, maakt een afgeschermde ID-kopie (paspoort, identiteitskaart of
 * rijbewijs; alleen BSN, strook en QR standaard zwart) en zet een conceptantwoord in Gmail (tekst met of zonder ID-kopie).
 * Versturen doet Rene zelf. Prefix rv. Java: ReisVerzoek, ReisConcept, ReisBridge. Test: tests/ui/reisverzoek.test.js. */
const rv = {vraag:0, mails:[], meta:null, paginas:[], page:0, previews:{}, oorspr:{}, oorsprRects:{}, waarden:{}, stam:new Set(), vast:{},
  bestand:'', kopie:null, mee:true, busy:false, masterSensitive:false, conceptId:'', klaar:false, plaatsZelf:false, plaatsStam:false, gelezen:false};
const RV_DAGEN = [1, 3, 7, 14, 30, 60, 90], RV_BEWAAR = [7, 14, 30, 60, 90];
// Je handtekening als toestemminggever, op beide plekken: pagina 1 bij "Handtekening(en)" boven de lijn op y 756,9 (de regel
// erboven eindigt op y 726,4), en pagina 2 boven de lijn op y 326,5 (de kop "Handtekening van de persoon/personen" eindigt op y 273).
const RV_SIG = {gever1:[{page:0,x:207,y:728,w:141,h:28},{page:1,x:59.528,y:280,w:141,h:44}], gever2:[{page:0,x:377,y:728,w:141,h:28},{page:1,x:306.508,y:280,w:141,h:44}]};
// Wat je uit Stamgegevens voor jezelf overneemt (de BSN bewust niet: die hoort er niet op, en staat ook op de kopie niet).
const RV_VELDEN = ['naam','initialen','geboortedatum','geboorteplaats','nationaliteit','document','geldig','adres','postcode','plaats','telefoon'];
const RV_ONDERWEG = ['masterdata','idcopy','facgoogle','fackopp'];

function rvKan(){ return typeof Android.reisStand==='function'&&!isPlay(); }
function rvStand(){ try{ return JSON.parse(Android.reisStand()||'{}'); }catch(e){ return {}; } }
function rvOpen(zoek){ if(!rvKan())return; show('reisteken'); if(zoek&&!rv.meta&&!rv.busy&&!$('#rv-zoek').disabled)rvZoek(); }
function rvInst(){ const s=store.get('reisZoek',{})||{}; return {dagen:RV_DAGEN.includes(+s.dagen)?+s.dagen:7, woorden:typeof s.woorden==='string'?s.woorden.slice(0,400):'', afzenders:typeof s.afzenders==='string'?s.afzenders.slice(0,400):'',
  plaats:typeof s.plaats==='string'?s.plaats.slice(0,80):'', bewaar:RV_BEWAAR.includes(+s.bewaar)?+s.bewaar:30}; }
function rvStandaardWoorden(){ return 'toestemming, reistoestemming, reizen met minderjarige, minderjarige'; } // taal-vast: zoekwoorden in Nederlandse mail
function rvConceptKan(){ return typeof Android.reisConceptBewaar==='function'; }

function enterReisteken(vorige){
  idc.voorReis=null; // terug zonder kopie (Stamgegevens gesloten zonder keuze)
  const i=rvInst(),sel=$('#rv-dagen'),bw=$('#rv-bewaar');
  if(!sel.options.length)RV_DAGEN.forEach(d=>sel.append(new Option(tn(d,'De laatste dag','De laatste {n} dagen'),String(d))));
  if(!bw.options.length)RV_BEWAAR.forEach(d=>bw.append(new Option(tn(d,'Eén dag','{n} dagen'),String(d))));
  sel.value=String(i.dagen);bw.value=String(i.bewaar);$('#rv-afzenders').value=i.afzenders;$('#rv-woorden').value=i.woorden;$('#rv-woorden').placeholder=rvStandaardWoorden();$('#rv-plaats-std').value=i.plaats;
  if(!RV_ONDERWEG.includes(vorige)&&vorige!=='reisteken'&&!rv.meta){$('#rv-zoek-stand').textContent='';rvKluisNu();}
  rvRender();rvConceptenRender();
}
/* Onderweg in de stappen van het verzoek (ook de schermen van Stamgegevens): het verzoek blijft open. */
function rvOnderweg(s){ return RV_ONDERWEG.includes(s)||typeof CM_SCR!=='undefined'&&CM_SCR.includes(s); }
function rvLeave(naar,vorige){ if(rvOnderweg(naar)||!rv.meta&&vorige!=='reisteken')return; // wat nog over is van een vorige keer: bij het volgende openen
  rvConceptNu();rvKluisOnthoud();rvWis();rvKluisNu(); }
/* Wat al gemaakt is en nog onder Gemaakt staat (geen concept): net als elke PDF-tool daarna vanzelf de documentenkluis in.
 * Een ID-kopie die bij een bewaard concept hoort, blijft onder Gemaakt tot het antwoord klaarstaat of het concept weg is. */
function rvKluisItems(){
  const items=(store.get('reisKluis',[])||[]).filter(i=>i&&typeof i.name==='string'&&i.name!==rv.bestand&&(!rv.kopie||i.name!==rv.kopie.name)).slice(0,4);
  if(rv.bestand)items.push({name:rv.bestand,category:t('Formulieren'),source:'formulier'});
  if(rv.kopie&&!rv.conceptId)items.push({name:rv.kopie.name,title:rv.kopie.title,category:t('Identiteit'),source:'idkopie',link:rv.kopie.link});
  return items;
}
/* Onthouden wat nog de kluis in moet (ook als de app intussen stopt): bij het volgende openen gaat het alsnog. */
function rvKluisOnthoud(){ store.set('reisKluis',rvKluisItems()); }
function rvKluisNu(){ const items=rvKluisItems();store.set('reisKluis',[]);if(!items.length||typeof kcNaMaken!=='function')return;let al=[];try{al=JSON.parse(Android.pdfOutputs()).map(o=>o.name);}catch(e){}const nog=items.filter(i=>al.includes(i.name));if(nog.length)kcNaMaken(nog); }
function rvWis(){
  rv.vraag++;rv.zoekVraag=rv.laadVraag=rv.maakVraag=rv.conceptVraag=rv.voorbeeldVraag=rv.bewaarVraag='';clearTimeout(rv.bewaarTimer);
  rv.mails=[];rv.meta=null;rv.paginas=[];rv.page=0;rv.previews={};rv.oorspr={};rv.oorsprRects={};rv.waarden={};rv.stam=new Set();rv.vast={};
  rv.bestand='';rv.kopie=null;rv.mee=true;rv.tekstMet=null;rv.busy=false;rv.bekijkVraag='';rv.masterSensitive=false;rv.conceptId='';rv.klaar=false;rv.plaatsZelf=false;rv.plaatsStam=false;rv.gelezen=false;
  if(typeof Android.reisSluit==='function')Android.reisSluit();
  if(rv.stamGebonden&&typeof Android.masterReleaseForm==='function')Android.masterReleaseForm();rv.stamGebonden=false;
  $('#rv-lijst').replaceChildren();$('#rv-werk').hidden=true;$('#rv-klaar-stand').textContent='';$('#rv-gmail').hidden=true;$('#rv-tekst').value='';$('#rv-concept-stand').textContent='';$('#rv-vast-stand').textContent='';
  $('#rv-secties').replaceChildren();
  const c=$('#rv-laag');c.getContext('2d').clearRect(0,0,c.width,c.height);$('#rv-voorbeeld').removeAttribute('src');rvPapier(false);
}
function rvRender(){
  const s=rvStand(),i=rvInst();
  const melding=!s.gekoppeld?t('Koppel eerst Google met toegang tot Gmail (alleen lezen) en concepten maken.'):!s.gmail?t('Geef Tools toegang tot Gmail (alleen lezen) om het formulier te vinden.'):!s.concept?t('Geef Tools ook het recht om concepten in Gmail te maken, voor het antwoord.'):'';
  $('#rv-koppeling').textContent=melding;$('#rv-koppeling').hidden=!melding;$('#rv-koppel').hidden=!melding;
  $('#rv-koppel').textContent=s.gekoppeld?t('Rechten van Google aanpassen'):t('Google koppelen');
  $('#rv-zoek').disabled=rv.busy||!s.gekoppeld||!s.gmail;
  $('#rv-inst-stand').textContent=[tn(i.dagen,'de laatste dag','de laatste {n} dagen'),i.afzenders?t('alleen van gekozen afzenders'):t('van iedereen')].join(' · ');
  $('#rv-werk').hidden=!rv.meta;$('#rv-start').hidden=!!rv.meta; // een open verzoek: alleen de stappen, geen lange pagina
  if(rv.meta)rvWerkRender();
}
function rvKoppelen(){ if(typeof soloOk==='function'&&!soloOk('facturen')){toast(t('Koppel Google in Tools zelf: Facturen → Instellingen → Koppelingen.'));return;} if(typeof faNaar==='function'){ faNaar('facgoogle'); const c=$('#fa-gd-r-concept'),g=$('#fa-gd-r-gmail'); if(c)c.checked=true; if(g)g.checked=true; const st=$('#fa-gd-setup'); if(st)st.style.display='block'; } }
function rvInstBewaar(){
  store.set('reisZoek',{dagen:+$('#rv-dagen').value||7, woorden:$('#rv-woorden').value.trim().slice(0,400), afzenders:$('#rv-afzenders').value.trim().slice(0,400),
    plaats:$('#rv-plaats-std').value.trim().slice(0,80), bewaar:+$('#rv-bewaar').value||30});
  if(rv.meta&&!rv.plaatsZelf){$('#rv-plaats').value=rvPlaatsStandaard();rvWijzig(false);}
  rvRender();rvConceptenRender();
}
function rvInstStandaard(){ store.set('reisZoek',{dagen:7,woorden:'',afzenders:'',plaats:'',bewaar:30});$('#rv-dagen').value='7';$('#rv-bewaar').value='30';$('#rv-woorden').value='';$('#rv-afzenders').value='';$('#rv-plaats-std').value='';rvRender();rvConceptenRender(); }

// ---------- concepten ----------
function rvConceptenLijst(){ if(!rvConceptKan())return []; try{ const l=JSON.parse(Android.reisConcepten(rvInst().bewaar)||'[]'); return Array.isArray(l)?l.slice(0,20):[]; }catch(e){ return []; } }
function rvConceptenRender(){
  const l=rvConceptenLijst(),box=$('#rv-concepten');box.replaceChildren();$('#rv-concepten-kaart').hidden=!l.length;
  $('#rv-concepten-uitleg').textContent=tn(rvInst().bewaar,'Versleuteld op deze telefoon. Een concept gaat na één dag vanzelf weg.','Versleuteld op deze telefoon. Een concept gaat na {n} dagen zonder wijziging vanzelf weg.');
  for(const c of l){
    const rij=document.createElement('div');rij.className='rv-crij';
    const knop=document.createElement('button');knop.type='button';knop.className='strow';
    const ic=document.createElement('span');ic.className='stic';ic.innerHTML=uiIcon(c.klaar?'check':'edit');
    const tx=document.createElement('span');tx.className='sttxt';tx.setAttribute('translate','no');
    const kop=document.createElement('b');kop.textContent=c.onderwerp||c.bijlage||t('Reisverzoek');
    const kl=document.createElement('small');kl.textContent=[c.van,c.t?t('bewaard {wanneer}',{wanneer:fmtDT(c.t)}):'',c.klaar?t('antwoord klaargezet'):''].filter(Boolean).join(' · ');
    tx.append(kop,kl);knop.append(ic,tx);knop.addEventListener('click',()=>rvConceptOpen(c.id));
    const weg=document.createElement('button');weg.type='button';weg.className='icon-btn';weg.setAttribute('aria-label',t('Concept verwijderen'));weg.innerHTML=uiIcon('delete');
    weg.addEventListener('click',()=>rvConceptWeg(c));
    rij.append(knop,weg);box.append(rij);
  }
}
function rvConceptOpen(id){
  if(rv.busy)return;
  const open=()=>{ if(rv.meta){rvConceptNu();rvKluisOnthoud();rvWis();rvKluisNu();} rv.busy=true;const vraag=String(++rv.vraag);rv.laadVraag=vraag;
    uiWachtTekst($('#rv-zoek-stand'),t('Concept openen…'));rvRender();Android.reisConceptOpen(id,vraag); };
  open();
}
function rvConceptWeg(c){
  askConfirm(t('Concept verwijderen?'),t('Het bewaarde verzoek en wat je invulde gaan weg van deze telefoon. De mail in Gmail blijft.'),t('Verwijderen'),()=>{
    Android.reisConceptWeg(c.id);
    // Een ID-kopie van een ander concept: niet leesbaar onder Gemaakt laten staan, maar de kluis in (zoals elk resultaat).
    if(rv.conceptId!==c.id&&c.kopie&&typeof c.kopie==='string'&&typeof kcNaMaken==='function'){let al=[];try{al=JSON.parse(Android.pdfOutputs()).map(o=>o.name);}catch(e){}if(al.includes(c.kopie))kcNaMaken([{name:c.kopie,category:t('Identiteit'),source:'idkopie'}]);}
    if(rv.conceptId===c.id){rv.conceptId='';rvKluisOnthoud();rvWis();rvKluisNu();rvRender();}
    rvConceptenRender();
  });
}
/* Bewaren gaat vanzelf: meteen na het kiezen en kort na elke wijziging. */
function rvConceptStaat(){
  const w={};for(const [k,v] of Object.entries(rv.waarden))if(!rv.stam.has(k))w[k]=v; // gegevens uit Stamgegevens niet
  return {wie:$('#rv-wie').value,datum:$('#rv-datum').value,plaats:rv.plaatsZelf&&!rv.plaatsStam?$('#rv-plaats').value.trim():'',sig:$('#rv-sig').checked,mee:rv.mee,klaar:rv.klaar,waarden:w,
    kopieNaam:rv.kopie?rv.kopie.name:'',kopieTitel:rv.kopie?rv.kopie.title||'':'',kopieLink:rv.kopie&&rv.kopie.link?rv.kopie.link:undefined};
}
function rvConceptLater(){ clearTimeout(rv.bewaarTimer);if(!rv.meta||!rvConceptKan())return;rv.bewaarTimer=setTimeout(rvConceptNu,700); }
function rvConceptNu(){
  clearTimeout(rv.bewaarTimer);if(!rv.meta||!rvConceptKan())return;
  rv.bewaarVraag=String(++rv.vraag);Android.reisConceptBewaar(JSON.stringify(rvConceptStaat()),rv.bewaarVraag);
}
window.onReisConceptBewaard=function(r){
  if(!r||r.vraag!==rv.bewaarVraag||!rv.meta)return;
  if(!r.ok){$('#rv-concept-stand').textContent=r.fout||t('Het concept kan niet worden bewaard.');return;}
  const nieuw=!rv.conceptId;rv.conceptId=r.id||rv.conceptId;$('#rv-concept-stand').textContent=t('Bewaard als concept ({tijd}). Je kunt later verder.',{tijd:fmtTime(Date.now())});
  if(nieuw&&current==='reisteken')rvConceptenRender();
};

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
/* De stappen van een open verzoek (tabbladen, wens van Rene 17-12-2026: geen lange pagina). */
function rvStap(naam){ uiTab('#rv-stappen',naam);const m=document.querySelector('#s-reisteken main');if(m)m.scrollTop=0;window.scrollTo(0,0); }
/* Terug in een open verzoek: het concept bewaren en terug naar de lijst (met de gevonden mails). */
function rvTerug(){
  if(current!=='reisteken'||!rv.meta)return false;
  if(rv.busy){toast(t('Even wachten tot dit klaar is.'));return true;} // ondertekenen of het concept in Gmail loopt nog
  const mails=rv.mails;rvConceptNu();rvKluisOnthoud();rvWis();rvKluisNu();rv.mails=mails;
  $('#rv-zoek-stand').textContent='';rvLijst();rvRender();rvConceptenRender();return true;
}
function rvKies(id,i){
  if(rv.busy)return;if(rv.meta)rvConceptNu(); // wat je net veranderde eerst bewaren
  rv.busy=true;const vraag=String(++rv.vraag);rv.laadVraag=vraag;
  uiWachtTekst($('#rv-zoek-stand'),t('Formulier ophalen…'));rvRender();Android.reisLaad(id,i,vraag);
}
window.onReisLaad=function(r){
  if(!r||r.vraag!==rv.laadVraag)return;rv.busy=false;rv.laadVraag='';
  if(!r.ok){$('#rv-zoek-stand').textContent=r.fout||t('Het formulier kan niet worden opgehaald.');rvRender();return;}
  if(rv.stamGebonden&&typeof Android.masterReleaseForm==='function')Android.masterReleaseForm();rv.stamGebonden=false;
  rvKluisOnthoud();rv.bestand='';rv.kopie=null;rvKluisNu();
  rv.meta={van:r.van||'',aan:r.aan||'',onderwerp:r.onderwerp||'',naam:r.naam||'',anders:!!r.antwoordAnders};rv.paginas=(r.paginas||[]).map(p=>({width:+p.width,height:+p.height}));
  rv.page=0;rv.previews={};rv.waarden={};rv.stam=new Set();rv.vast={};rv.bestand='';rv.kopie=null;rv.mee=true;rv.masterSensitive=false;rv.klaar=false;rv.plaatsStam=false;
  rv.conceptId=r.concept&&r.staat?r.concept:''; // een nieuw gekozen verzoek wordt meteen bewaard (rvConceptNu hieronder)
  rvHerken(Array.isArray(r.teksten)?r.teksten:[]);
  const st=r.staat||{};
  $('#rv-wie').value=st.wie==='gever2'?'gever2':st.wie==='gever1'?'gever1':rvWieRaden();
  if(st.waarden&&typeof st.waarden==='object')for(const [k,v] of Object.entries(st.waarden))if(typeof v==='string'&&rvVeld(k))rv.waarden[k]=v;
  $('#rv-datum').value=/^\d{4}-\d{2}-\d{2}$/.test(st.datum||'')?st.datum:rgToday();
  rv.plaatsZelf=!!st.plaats;$('#rv-plaats').value=st.plaats||rvPlaatsStandaard();
  $('#rv-sig').checked=st.sig!==false;rv.mee=st.mee!==false;rv.klaar=!!st.klaar;
  if(st.kopieNaam){let al=[];try{al=JSON.parse(Android.pdfOutputs()).map(o=>o.name);}catch(e){}if(al.includes(st.kopieNaam))rv.kopie={name:st.kopieNaam,title:st.kopieTitel||'',link:st.kopieLink};}
  $('#rv-zoek-stand').textContent=r.staat?t('Concept geopend. Je kunt verder waar je was.'):t('Formulier geladen en bewaard als concept. Controleer het hieronder.');
  $('#rv-klaar-stand').textContent='';$('#rv-gmail').hidden=true;$('#rv-concept-stand').textContent=r.bewaard?t('Bewaard als concept ({tijd}). Je kunt later verder.',{tijd:fmtDT(r.bewaard)}):'';
  $('#rv-lijst').replaceChildren();rvTekstZet();
  rvRender();rvVoorbeeld();if(!r.staat)rvConceptNu();rvConceptenRender();rvStap('formulier');
};
/* Het officiële formulier (twee pagina's A4, zoals ons sjabloon)? Alleen dan staan de vakken zeker op hun plek. */
function rvOfficieel(){ const def=fmReistoestemming().pages; return rv.paginas.length===def.length&&rv.paginas.every((p,i)=>Math.abs(p.width/def[i].width-1)<.01&&Math.abs(p.height/def[i].height-1)<.01); }

// ---------- wat er al stond ----------
/* De velden van het formulier die je kunt nakijken (geen keuzes of handtekeningen), per onderdeel. */
function rvSecties(){
  return fmReistoestemming().sections.map(s=>({titel:s.title,fields:s.fields.filter(f=>f.type!=='select'&&!/-handtekening$/.test(f.id)&&(FM_REIS_POS[f.id]||[]).length)})).filter(s=>s.fields.length);
}
function rvVeld(id){ for(const s of rvSecties())for(const f of s.fields)if(f.id===id)return f; return null; }
/** Tekst uit de PDF bij het vak waar hij in staat: het kleinste vak op die pagina waar het midden van de tekst in valt. */
function rvHerken(teksten){
  rv.oorspr={};rv.oorsprRects={};rv.gelezen=teksten.length>0;if(!rvOfficieel())return;
  const delen={};
  for(const x of teksten.slice(0,300)){
    if(!x||typeof x.t!=='string'||![x.p,x.x,x.y,x.w,x.h].every(Number.isFinite))continue;
    const cx=x.x+x.w/2,cy=x.y+x.h/2;let best=null,opp=Infinity;
    for(const [id,doelen] of Object.entries(FM_REIS_POS))for(const d of doelen){
      if(d.page!==x.p||d.signature||!rvVeld(id))continue;
      if(cx<d.x-2||cx>d.x+d.w+2||cy<d.y-3||cy>d.y+d.h+3)continue;
      const a=d.w*d.h;if(a<opp){opp=a;best=id;}
    }
    if(!best)continue;(delen[best]=delen[best]||[]).push(x);
  }
  for(const [id,l] of Object.entries(delen)){
    l.sort((a,b)=>a.x-b.x);const f=rvVeld(id);
    rv.oorspr[id]=l.map(x=>x.t.trim()).join(f&&f.compact?'':' ').slice(0,200);rv.oorsprRects[id]=l.map(x=>({p:x.p,x:x.x,y:x.y,w:x.w,h:x.h}));
  }
}
/* Datums: wat er stond (dag-maand-jaar) als JJJJ-MM-DD voor een datumveld; lukt dat niet, dan een gewoon tekstveld. */
function rvIso(v){ const m=/^\s*(\d{1,2})[-./ ](\d{1,2})[-./ ](\d{4})\s*$/.exec(v||'');if(!m)return /^\d{4}-\d{2}-\d{2}$/.test(v||'')?v:'';const d=+m[1],mo=+m[2];return d>=1&&d<=31&&mo>=1&&mo<=12?m[3]+'-'+String(mo).padStart(2,'0')+'-'+String(d).padStart(2,'0'):''; }
function rvDatumVeld(f){ return f.type==='date'&&(!rv.oorspr[f.id]||!!rvIso(rv.oorspr[f.id])); }
function rvOorsprInvoer(id){ const f=rvVeld(id),v=rv.oorspr[id]||'';return f&&rvDatumVeld(f)&&v?rvIso(v):v; }
function rvNorm(id,v){ const f=rvVeld(id);v=String(v||'').trim().replace(/\s+/g,' ');if(f&&f.compact)v=v.replace(/\s/g,'').toUpperCase();if(f&&f.type==='date')v=rvIso(v)||v;return v.toLowerCase(); }
function rvInvoer(id){ return Object.prototype.hasOwnProperty.call(rv.waarden,id)?rv.waarden[id]:rvOorsprInvoer(id); }
function rvGewijzigd(id){ return Object.prototype.hasOwnProperty.call(rv.waarden,id)&&rvNorm(id,rv.waarden[id])!==rvNorm(id,rv.oorspr[id]); }
/* Wie ben jij: de toestemminggever waar je woonplaats of naam al staat, anders 1. */
function rvWieRaden(){
  const ik=typeof appIdentity==='object'&&appIdentity&&appIdentity.self||{},naam=String(ik.name||'').toLowerCase();
  for(const w of ['gever1','gever2']){const n=String(rv.oorspr[`${w}-naam`]||'').toLowerCase();if(n&&naam&&naam.includes(n))return w;}
  return rv.oorspr['gever1-naam']&&!rv.oorspr['gever2-naam']?'gever2':'gever1'; // de andere ouder vulde haar eigen blok al in
}
/* Plaats ondertekening: de standaard uit de instellingen, anders je woonplaats (zoals op het formulier staat, of uit Stamgegevens). */
function rvPlaatsStandaard(){
  const wie=$('#rv-wie').value,ik=typeof appIdentity==='object'&&appIdentity&&appIdentity.self||{};
  return rvInst().plaats||String(rvInvoer(`${wie}-plaats`)||'').trim()||String(ik.plaats||'').trim();
}

// ---------- gegevens, ondertekenen en voorbeeld ----------
function rvWie(){ rv.bestand='';if(!rv.plaatsZelf){$('#rv-plaats').value=rvPlaatsStandaard();rv.plaatsStam=false;}rvSectiesRender();rvWijzig(false); }
function rvWijzig(zelf){ if(zelf==='plaats'){rv.plaatsZelf=true;rv.plaatsStam=false;}rv.bestand='';rv.klaar=false;$('#rv-klaar-stand').textContent='';$('#rv-gmail').hidden=true;rvSigStand();rvTeken();rvKnoppen();rvConceptLater(); }
function rvWerkRender(){
  $('#rv-bron').textContent=[rv.meta.van,rv.meta.onderwerp,rv.meta.naam].filter(Boolean).join(' · ');
  $('#rv-ander').hidden=rvOfficieel();
  $('#rv-niet-gelezen').hidden=!rvOfficieel()||rv.gelezen&&Object.keys(rv.oorspr).length>0; // bij een ander formulier zegt #rv-ander het al
  $('#rv-aan').textContent=rv.meta.aan?t('Aan: {adres}',{adres:rv.meta.aan}):t('Geen adres om naar te antwoorden gevonden.');
  $('#rv-aan-anders').hidden=!rv.meta.anders; // een ander antwoordadres dan de afzender: kan iemand anders zijn
  $('#rv-vast').hidden=typeof cmPickVast!=='function'||typeof Android.masterFormProfile!=='function';
  rvSectiesRender();rvSigStand();rvKopieStand();rvBijlagen();rvKnoppen();
}
function rvSectiesRender(){
  const box=$('#rv-secties'),open=new Set([...box.querySelectorAll('details[open]')].map(d=>d.dataset.k));box.replaceChildren();
  const wie=$('#rv-wie').value;
  for(const s of rvSecties()){
    const k=s.fields[0].id.split('-')[0],eigen=k===wie,velden=s.fields.filter(f=>f.id!==`${wie}-datum`&&f.id!==`${wie}-tekenplaats`);if(!velden.length)continue;
    const d=document.createElement('details');d.className='rv-sectie';d.dataset.k=k;
    const sum=document.createElement('summary'),b=document.createElement('b'),sm=document.createElement('small');
    b.textContent=eigen?t('{titel} (jij)',{titel:s.titel}):s.titel;sm.className='rv-sectie-stand';sum.append(b,sm);d.append(sum);
    for(const f of velden){
      const rij=document.createElement('div');rij.className='rv-veld';rij.dataset.id=f.id;
      const lab=document.createElement('label');lab.className='f';lab.htmlFor='rv-v-'+f.id;lab.textContent=f.label;
      const inp=document.createElement('input');inp.className='search';inp.id='rv-v-'+f.id;inp.type=rvDatumVeld(f)?'date':f.type==='tel'?'tel':'text';
      inp.autocomplete='off';inp.maxLength=200;inp.setAttribute('translate','no');inp.value=rvInvoer(f.id);
      inp.addEventListener('input',()=>{rv.waarden[f.id]=inp.value;rv.stam.delete(f.id);rvVeldStand(f.id);rvSectieStand(d);if(f.id===`${wie}-plaats`&&!rv.plaatsZelf){$('#rv-plaats').value=rvPlaatsStandaard();}rvWijzig(false);});
      const st=document.createElement('div');st.className='rv-veld-stand';
      rij.append(lab,inp,st);d.append(rij);
    }
    box.append(d);
    for(const f of velden)rvVeldStand(f.id);rvSectieStand(d);
    d.open=open.has(k)||eigen&&!open.size||[...d.querySelectorAll('.rv-veld')].some(r=>rvGewijzigd(r.dataset.id));
  }
}
/* Onder een veld: wat er stond (met Terugzetten) en wat je vaste gegevens zeggen (met Overnemen). */
function rvVeldStand(id){
  const rij=document.querySelector('#rv-secties .rv-veld[data-id="'+CSS.escape(id)+'"]');if(!rij)return;const st=rij.querySelector('.rv-veld-stand');st.replaceChildren();
  const regel=(tekst,knop,doe)=>{const p=document.createElement('p');p.className='note';const sp=document.createElement('span');sp.setAttribute('translate','no');sp.textContent=tekst;p.append(sp);
    if(knop){const b=document.createElement('button');b.type='button';b.className='mini';b.textContent=knop;b.addEventListener('click',doe);p.append(' ',b);}st.append(p);};
  if(rvGewijzigd(id))regel(rv.oorspr[id]?t('Stond er: {oud}',{oud:rv.oorspr[id]}):t('Stond leeg (of niet te lezen)'),t('Terugzetten'),()=>rvZet(id,null));
  const v=rv.vast[id];if(v&&rvNorm(id,v)!==rvNorm(id,rvInvoer(id)))regel(t('Je vaste gegevens: {waarde}',{waarde:rvVeld(id)&&rvVeld(id).type==='date'?fmtDate(v):v}),t('Overnemen'),()=>rvZet(id,v,true));
  rij.classList.toggle('rv-anders',rvGewijzigd(id));
}
function rvSectieStand(d){
  const ids=[...d.querySelectorAll('.rv-veld')].map(r=>r.dataset.id),n=ids.filter(rvGewijzigd).length,v=ids.filter(id=>rv.vast[id]&&rvNorm(id,rv.vast[id])!==rvNorm(id,rvInvoer(id))).length;
  d.querySelector('.rv-sectie-stand').textContent=[n?tn(n,'één aangepast','{n} aangepast'):'',v?tn(v,'één verschil met je vaste gegevens','{n} verschillen met je vaste gegevens'):''].filter(Boolean).join(' · ');
}
function rvZet(id,waarde,stam){
  if(waarde==null){delete rv.waarden[id];rv.stam.delete(id);}else{rv.waarden[id]=String(waarde);if(stam)rv.stam.add(id);else rv.stam.delete(id);}
  const inp=document.getElementById('rv-v-'+id);if(inp)inp.value=rvInvoer(id);
  rvVeldStand(id);const d=inp&&inp.closest('details');if(d)rvSectieStand(d);rvWijzig(false);
}
function rvSigStand(){
  const s=sigHuidig(),aan=$('#rv-sig').checked;
  $('#rv-sig-stand').textContent=!aan?t('Je tekent zelf, op papier of in een andere app.'):sig.error||(s?t('Je bewaarde handtekening komt op beide lijnen van de toestemminggever (pagina 1 en 2).'):t('Er is nog geen handtekening bewaard.'));
  $('#rv-sig-teken').hidden=!aan;$('#rv-sig-teken').textContent=s?t('Opnieuw tekenen'):t('Handtekening tekenen');
}
function rvSigTeken(){ if(!rv.busy)sigTeken({bewaard:()=>rvWijzig(false)}); }
/* Jouw blok als toestemminggever uit Stamgegevens (een persoon). */
function rvUitStam(){
  if(rv.busy||typeof cmPick!=='function')return;const wie=$('#rv-wie').value,mapping={};
  for(const k of RV_VELDEN)mapping[k]={id:k,current:()=>rvInvoer(wie+'-'+k)};
  cmPick('formulieren',wie,mapping,fields=>{for(const [k,v] of Object.entries(fields))if(mapping[k])rvZetStam(wie+'-'+k,String(v||''));rv.masterSensitive=true;rv.stamGebonden=true;rvNaStam();});
}
function rvZetStam(id,v){ if(!rvVeld(id))return;if(rvNorm(id,v)===rvNorm(id,rv.oorspr[id])){delete rv.waarden[id];rv.stam.delete(id);return;}rv.waarden[id]=v;rv.stam.add(id); }
function rvNaStam(){ const wie=$('#rv-wie').value;if(!rv.plaatsZelf&&!rvInst().plaats&&rvInvoer(`${wie}-plaats`)){$('#rv-plaats').value=rvInvoer(`${wie}-plaats`);rv.plaatsStam=true;}rv.bestand='';rvSectiesRender();rvWijzig(false); }
/* Vergelijken met je vaste gegevens (Formulieren invullen → Vaste gegevens): jouw blok neemt de app over, de rest staat
 * als verschil onder het veld (Overnemen). Gegevens uit Stamgegevens: niet in het concept, weg bij vergrendelen. */
function rvUitVast(){
  if(rv.busy||typeof cmPickVast!=='function')return;
  cmPickVast((values,relations)=>{
    const wie=$('#rv-wie').value,naam=s=>String(s||'').trim().toLowerCase();rv.vast={};
    // welke toestemminggever in je vaste gegevens ben jij: dezelfde naam als op het formulier, anders dezelfde plek
    const kies=['gever1','gever2'].filter(g=>values[`${g}-naam`]);
    const ik=kies.find(g=>naam(values[`${g}-naam`])&&naam(values[`${g}-naam`])===naam(rv.oorspr[`${wie}-naam`]))||(kies.includes(wie)?wie:kies[0]);
    const ander=ik&&(ik==='gever1'?'gever2':'gever1'),anderDoel=wie==='gever1'?'gever2':'gever1';
    for(const [k,v] of Object.entries(values||{})){
      if(typeof v!=='string'||!v)continue;let doel=k;
      if(ik&&k.startsWith(ik+'-'))doel=wie+k.slice(ik.length);else if(ander&&k.startsWith(ander+'-'))doel=anderDoel+k.slice(ander.length);
      if(!rvVeld(doel)||/-(datum|tekenplaats)$/.test(doel))continue;
      if(doel.startsWith(wie+'-')){if(!/-bsn$/.test(doel))rvZetStam(doel,v);}else rv.vast[doel]=v;
    }
    for(const [rol,code] of Object.entries(relations||{})){const v=typeof CMI_RELATIONS!=='undefined'&&CMI_RELATIONS[code];if(v&&rvVeld(rol+'-relatie'))rv.vast[rol+'-relatie']=v.toLowerCase();} // taal-vast: waarde voor het Nederlandse overheidsformulier
    rv.masterSensitive=true;rv.stamGebonden=true;
    const n=Object.keys(rv.vast).filter(id=>rvNorm(id,rv.vast[id])!==rvNorm(id,rvInvoer(id))).length;
    $('#rv-vast-stand').textContent=n?tn(n,'Eén verschil met je vaste gegevens. Kijk het na onder het veld.','{n} verschillen met je vaste gegevens. Kijk ze na onder de velden.'):t('Alles wat er staat klopt met je vaste gegevens.');
    rvNaStam();
  });
}
function rvPagina(d){ if(rv.busy)return;rv.page=Math.max(0,Math.min(rv.paginas.length-1,rv.page+d));rvVoorbeeld(); }
function rvVoorbeeld(){
  $('#rv-pagina-nr').textContent=t('Pagina {n} van {totaal}',{n:rv.page+1,totaal:rv.paginas.length});
  $('#rv-vorige').disabled=rv.page===0;$('#rv-volgende').disabled=rv.page>=rv.paginas.length-1;
  const klaar=rv.previews[rv.page];if(klaar){rvToon(klaar);return;}
  rvPapier(false);uiWachtTekst($('#rv-voorbeeld-stand'),t('Voorbeeld laden…'));rv.voorbeeldVraag=String(++rv.vraag);
  Android.reisVoorbeeld(rv.page,rv.voorbeeldVraag);
}
window.onReisVoorbeeld=function(r){
  if(!r||r.vraag!==rv.voorbeeldVraag||r.pagina!==rv.page)return;
  if(!r.ok||!/^data:image\/jpeg;base64,/.test(r.preview||'')){$('#rv-voorbeeld-stand').textContent=r.fout||t('Het voorbeeld kan niet worden geladen.');return;}
  rv.previews[r.pagina]=r.preview;rvToon(r.preview);
};
function rvToon(src){ $('#rv-voorbeeld').src=src;rvPapier(true);$('#rv-voorbeeld-stand').textContent='';rvTeken(); }
/* Het voorbeeld met vergroten (het gedeelde beeldZoom) en Volledig scherm (de viewer van Tools: zoomen, zoeken, bladeren). */
function rvPapier(aan){
  $('#rv-papier').hidden=!aan;$('#rv-beeld').hidden=!aan;
  if(!aan){if(rv.bz)rv.bz.leeg();return;}
  if(!rv.bz)rv.bz=beeldZoom($('#rv-kijk'),{inhoud:$('#rv-papier'),balk:$('#rv-zoom'),id:'rv-zoom',max:8,
    knoppen:typeof Android.reisBekijk==='function'?[{id:'rv-vol',tekst:t('Volledig scherm'),icoon:'fullscreen',actie:()=>rvBekijk()}]:[]});
  requestAnimationFrame(()=>rv.bz&&rv.bz.herzien());
}
function rvTeken(){
  if(!rv.meta||$('#rv-papier').hidden)return;
  try{rvLaag($('#rv-laag'),rv.page);$('#rv-voorbeeld-stand').textContent='';}catch(e){$('#rv-voorbeeld-stand').textContent=e.message;}
}
/* Wat er op de PDF komt, als tekst zoals het formulier hem vraagt. */
function rvAlsTekst(f,v){
  v=String(v||'').trim();
  if(f.type==='date'&&/^\d{4}-\d{2}-\d{2}$/.test(v))v=v.split('-').reverse().join('-'); // het formulier vraagt dag-maand-jaar
  if(f.compact)v=v.replace(/\s/g,'').toUpperCase();
  return v;
}
/* Wat er verandert: wat je aanpaste, en je datum en plaats van ondertekening (tenzij die er al precies zo staan). */
function rvVeranderingen(){
  const wie=$('#rv-wie').value,uit=[];
  for(const id of Object.keys(rv.waarden))if(rvGewijzigd(id))uit.push([id,rv.waarden[id]]);
  for(const [k,v] of [['datum',$('#rv-datum').value],['tekenplaats',$('#rv-plaats').value]]){const id=wie+'-'+k;if(v.trim()&&rvVeld(id)&&rvNorm(id,v)!==rvNorm(id,rv.oorspr[id]))uit.push([id,v]);}
  return uit;
}
/* De tekenlaag van één pagina: per aangepast veld eerst het vak (en de oude tekst) wit, dan de nieuwe tekst; daarna je handtekening. */
function rvLaag(canvas,page){
  const size=rv.paginas[page],scale=Math.min(2.5,4096/size.width,4096/size.height,Math.sqrt(5_800_000/(size.width*size.height)));
  canvas.width=Math.round(size.width*scale);canvas.height=Math.round(size.height*scale);
  const ctx=canvas.getContext('2d');ctx.scale(canvas.width/size.width,canvas.height/size.height);ctx.textBaseline='middle';
  const wie=$('#rv-wie').value;let iets=false;
  for(const [id,ruw] of rvVeranderingen()){
    const f=rvVeld(id);if(!f)continue;const value=rvAlsTekst(f,ruw);
    const doelen=FM_REIS_POS[id]||[],delen=doelen.filter(d=>d.part);
    if(delen.length&&value.length>Math.max(...delen.map(d=>d.part[1])))throw new Error(t('De tekst bij {veld} past niet in de PDF. Kort de invoer in.',{veld:f.label}));
    for(const d of doelen){
      if(d.page!==page)continue;
      ctx.fillStyle='#ffffff';ctx.fillRect(d.x+.5,d.y+.5,d.w-1,d.h-1);
      // de oude tekst kan iets buiten het vak staan: dat stuk (dicht bij het vak) ook wit
      for(const o of rv.oorsprRects[id]||[]){if(o.p!==page)continue;const x0=Math.max(o.x,d.x-2),y0=Math.max(o.y,d.y-3),x1=Math.min(o.x+o.w,d.x+d.w+2),y1=Math.min(o.y+o.h,d.y+d.h+3);if(x1>x0&&y1>y0)ctx.fillRect(x0,y0,x1-x0,y1-y0);}
      iets=true;
      let v=d.part?value.slice(d.part[0],d.part[1]):value;if(!v)continue;
      ctx.fillStyle='#000000';let font=Math.min(d.font||9,d.h-1);ctx.font=font+'px sans-serif';
      while(ctx.measureText(v).width>d.w-2&&font>6){font=Math.max(6,font-.25);ctx.font=font+'px sans-serif';}
      if(ctx.measureText(v).width>d.w-2)throw new Error(t('De tekst bij {veld} past niet in de PDF. Kort de invoer in.',{veld:f.label}));
      ctx.fillText(v,d.x+1,d.y+d.h/2);
    }
  }
  for(const sg of RV_SIG[wie]){
    if(!$('#rv-sig').checked||sg.page!==page)continue;
    const s=sigLoad();if(sig.error)throw new Error(sig.error);if(!s)throw new Error(t('Er is nog geen handtekening bewaard. Teken hem eerst (Handtekening tekenen), of zet Je bewaarde handtekening plaatsen uit.'));
    sigPaint(ctx,s,sg,{onder:true});iets=true;
  }
  return iets;
}

// ---------- ID-kopie ----------
function rvKopie(){
  if(rv.busy||typeof idCopyUitStam!=='function'||!idCopyStamKan())return;
  idc.voorReis={ontvanger:rvNaam(rv.meta.van)||t('de andere ouder'),doel:t('Toestemming reizen met minderjarige')};idCopyUitStam();
}
function rvNaam(van){ const s=String(van||'').replace(/<[^>]*>/g,'').replace(/"/g,'').trim();return s.length<=60?s:s.slice(0,60); }
function rvKopieKlaar(k){ rvTekstBewaar();rv.kopie=k;rv.mee=true;rvKluisOnthoud();$('#rv-klaar-stand').textContent='';$('#rv-gmail').hidden=true;show('reisteken');rvKopieStand();rvTekstZet();rvBijlagen();rvKnoppen();rvConceptNu();toast(t('De ID-kopie gaat mee als bijlage.')); }
function rvKopieStand(){
  $('#rv-kopie-stand').textContent=rv.kopie?t('Klaar: {naam}',{naam:rv.kopie.title||rv.kopie.name}):t('Nog geen ID-kopie.');
  $('#rv-kopie').textContent=rv.kopie?t('Opnieuw maken'):t('ID-kopie maken');$('#rv-kopie').hidden=!idCopyStamKan();
  $('#rv-mee').checked=rv.mee;
  $('#rv-mee-stand').textContent=rv.mee?(rv.kopie?t('De ID-kopie gaat mee als bijlage.'):t('Maak eerst de ID-kopie; anders vraagt Tools of het zonder mag.')):t('Het antwoord gaat zonder ID-kopie.');
}
/* De keuze meesturen bepaalt de tekst (ook zonder kopie); de bijlage gaat alleen mee als de kopie er is. */
function rvMetKopie(){ return !!rv.kopie&&rv.mee; }
function rvMee(){ rvTekstBewaar();rv.mee=$('#rv-mee').checked;rv.klaar=false;rvKopieStand();rvTekstZet();rvBijlagen();rvConceptLater(); }
function rvBijlagen(){ $('#rv-bijlagen').textContent=t('Bijlagen: {lijst}',{lijst:[t('het ondertekende formulier'),rvMetKopie()?t('de ID-kopie'):''].filter(Boolean).join(t(' en '))}); }
function rvKnoppen(){ const s=rvStand();$('#rv-klaar').disabled=rv.busy||!rv.meta||!rv.meta.aan;$('#rv-klaar').textContent=s.concept===false?t('Ondertekenen (concept: eerst het recht geven)'):t('Ondertekenen en concept klaarzetten');$('#rv-stam').disabled=rv.busy;$('#rv-vast').disabled=rv.busy;$('#rv-kopie').disabled=rv.busy; }

// ---------- tekst van het antwoord: met en zonder ID-kopie ----------
function rvTekstStandaard(met){ return [t('Hallo,'),met?t('Hierbij het ondertekende toestemmingsformulier voor de reis, met een kopie van mijn identiteitsbewijs (BSN afgeschermd).'):t('Hierbij het ondertekende toestemmingsformulier voor de reis.'),t('Met vriendelijke groet,')].join('\n\n'); }
function rvTeksten(){ const s=store.get('reisTekst2',{})||{};return {met:typeof s.met==='string'?s.met.slice(0,5000):'',zonder:typeof s.zonder==='string'?s.zonder.slice(0,5000):''}; }
function rvTekstZet(){ const met=rv.mee,s=rvTeksten();$('#rv-tekst').value=(met?s.met:s.zonder)||rvTekstStandaard(met);rv.tekstMet=met;$('#rv-tekst-kop').textContent=met?t('Tekst (met ID-kopie)'):t('Tekst (zonder ID-kopie)'); }
function rvTekstBewaar(){ if(!rv.meta||typeof rv.tekstMet!=='boolean')return;const met=rv.tekstMet,v=$('#rv-tekst').value,s=rvTeksten();s[met?'met':'zonder']=v.trim()===rvTekstStandaard(met).trim()?'':v.slice(0,5000);store.set('reisTekst2',s); }
function rvTekstStandaardZet(){ const met=rv.mee,s=rvTeksten();s[met?'met':'zonder']='';store.set('reisTekst2',s);rvTekstZet(); }

// ---------- ondertekenen en concept ----------
function rvKlaarzetten(){
  if(rv.busy||!rv.meta)return;
  if(rv.mee&&!rv.kopie)return askConfirm(t('Zonder ID-kopie?'),t('Op het formulier staat dat een kopie van je paspoort of identiteitskaart erbij moet. Je kunt hem nu eerst maken.'),t('Toch zonder'),()=>{rvTekstBewaar();rv.mee=false;rvKopieStand();rvTekstZet();rvBijlagen();rvConceptLater();rvMaak();});
  rvMaak();
}
function rvLagen(){ const lagen=[];rv.paginas.forEach((_,page)=>{const c=document.createElement('canvas');if(rvLaag(c,page))lagen.push({page,png:c.toDataURL('image/png')});});return lagen; }
/* Volledig scherm: het formulier zoals het wordt (met handtekening en verbeteringen) in de viewer van Tools. */
function rvBekijk(){
  if(rv.busy||!rv.meta||typeof Android.reisBekijk!=='function')return;
  const vraag=rv.bekijkVraag=String(++rv.vraag);uiWachtTekst($('#rv-voorbeeld-stand'),t('Volledig scherm openen…'));
  requestAnimationFrame(()=>setTimeout(()=>{
    if(rv.bekijkVraag!==vraag)return;
    try{Android.reisBekijk(JSON.stringify(rvLagen()),t('Toestemming reizen'),!!rv.masterSensitive,vraag);}
    catch(e){rv.bekijkVraag='';$('#rv-voorbeeld-stand').textContent=e.message;}
  },30));
}
window.onReisBekijk=function(r){
  if(!r||r.vraag!==rv.bekijkVraag)return;rv.bekijkVraag='';
  $('#rv-voorbeeld-stand').textContent=r.ok?'':(r.fout||t('Openen lukt niet'));
};
function rvMaak(){
  if(rv.bestand)return rvConcept();
  rv.busy=true;rvKnoppen();uiWachtTekst($('#rv-klaar-stand'),t('Ondertekend formulier maken…'));const vraag=rv.maakVraag=String(++rv.vraag);
  requestAnimationFrame(()=>setTimeout(()=>{
    if(rv.maakVraag!==vraag)return;
    try{
      const lagen=rvLagen();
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
  Android.reisConcept(JSON.stringify({tekst:$('#rv-tekst').value,bijlagen:[rv.bestand].concat(rvMetKopie()?[rv.kopie.name]:[])}),vraag);
}
window.onReisConcept=function(r){
  if(!r||r.vraag!==rv.conceptVraag)return;rv.conceptVraag='';rv.busy=false;
  if(!r.ok){$('#rv-klaar-stand').textContent=r.fout||t('Het concept kan niet worden klaargezet.');rvKnoppen();return;}
  $('#rv-klaar-stand').textContent=t('Het antwoord staat als concept in Gmail, met de bijlagen. Controleer het en verstuur het zelf.');$('#rv-gmail').hidden=false;
  // Daarna vanzelf versleuteld de documentenkluis in (49b-kluis-centraal.js), ook de ID-kopie; het concept onthoudt dat het klaar is
  const id=rv.conceptId;rv.conceptId='';rvKluisOnthoud();rv.conceptId=id;rv.bestand='';rv.kopie=null;rvKluisNu();rv.klaar=true;rvConceptNu();
  rvKopieStand();rvBijlagen();rvKnoppen();
};
