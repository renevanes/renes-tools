/* ID-kopie: tijdelijke bron en vlakken alleen in het geheugen; export door de native pixelbewerker. */
let idCopyCounter=0;
const idc = {volg:0, session:'',revision:'', pages:[], page:0, busy:false, loading:false, point:null, draft:null, result:'', meta:null, modus:'schuif', sel:null, sleep:null};
function idCopyEnter(){ idc.hoogMax=0; if(!idc.session)idc.session=Date.now()+'-'+(++idCopyCounter)+'-'+Math.random().toString(36).slice(2); Android.idCopySecure(true,idc.session); if (!$('#id-date').value) $('#id-date').value = rgToday(); idCopyMerkToon(); idCopyControls(); idCopyStamHalen(); }
function idCopyReset(secure=true){
  if(secure){idc.session=Date.now()+'-'+(++idCopyCounter)+'-'+Math.random().toString(36).slice(2);Android.idCopySecure(true,idc.session);}
  Android.idCopyClear(); idc.revision=''; idc.pages=[]; idc.page=0; idc.point=null; idc.draft=null; idc.meta=null; idCopyVeldenToon();
  $('#id-image').removeAttribute('src'); const c=$('#id-layer'); c.getContext('2d').clearRect(0,0,c.width,c.height); $('#id-work').hidden=true;
  ['id-recipient','id-purpose','id-date'].forEach(id=>$('#'+id).value='');
  ['id-x','id-y','id-w','id-h'].forEach((id,i)=>$('#'+id).value=fmtNumIn([10,10,40,10][i]));
  idc.bz.leeg();idc.sel=null;idc.sleep=null;idCopyModus('schuif');idCopyStap('afschermen');idCopyKop(false);idc.toon=null;idc.merkUit=false;idCopyMerkToon();$('#id-pick').classList.remove('tonal');
  document.querySelectorAll('#s-idcopy [data-ui-edited]').forEach(e=>delete e.dataset.uiEdited);
}
function idCopyLeave(){
  idc.voorReis=null;
  idc.bron=null;idc.stamKlaar=null;$('#id-bron').hidden=true;
  idc.session='';idc.merkLaag=null;idCopyReset(false); Android.idCopySecure(false,''); idc.busy=false; idc.loading=false; idc.result='';
  ['id-recipient','id-purpose','id-date'].forEach(id=>$('#'+id).value=''); $('#id-result').hidden=true; $('#id-status').textContent='';
}
function idCopyChoose(){ if(idc.busy||idc.loading)return; bronKies({ titel: t('Foto of PDF kiezen'), soort: 'pdfbeeld', kiezer: 'idkopie', bestand: idCopyKiezer,
  // Uit Stamgegevens begint een nieuwe kopie (via Stamgegevens terug naar dit scherm): alleen als er nog niets staat
  voor: idCopyStamKan() && !idc.pages.length ? [[t('Uit Stamgegevens'), idCopyUitStam, 'user']] : [] }); }
function idCopyKiezer(){ if(idc.busy||idc.loading)return; if(!$('#id-date').value)$('#id-date').value=rgToday(); idc.busy=true; $('#id-status').textContent=t('Bestand kiezen…'); idCopyControls(); Android.idCopyPick(); }
window.onIdCopyPicked=function(r){
  if(current!=='idcopy'||r.session!==idc.session)return; idc.busy=false;
  if(r.error){$('#id-status').textContent=t(r.error);idCopyControls();return;}
  if(r.cancelled){$('#id-status').textContent='';idCopyControls();return;}
  const previous=idc.pages.length; idc.revision=r.revision;
  while(idc.pages.length<r.pages)idc.pages.push({turn:0,rects:[],velden:[],checked:false});
  idc.pages.forEach(q=>{q.veldKey='';q.herken='';q.velden=[];q.meld=null;}); // nieuwe werkbestanden: per pagina opnieuw zoeken zodra hij in beeld komt
  if(r.master&&idc.bron)idCopyStamVoorstel(previous);
  idc.pages.forEach(p=>p.checked=false); idc.page=Math.min(previous,r.pages-1); idc.result=''; $('#id-result').hidden=true; $('#id-work').hidden=false;
  idCopyKop(true);$('#id-pick').classList.add('tonal');idCopyStap('afschermen');
  idCopyLoad();
  // Voor- en achterkant uit Stamgegevens: vaak is één kant genoeg (wens van Rene, 17-12-2026)
  if(r.master&&idc.bron&&r.pages-previous===2&&idCopyWegKan())idCopyKantKiezen(previous);
};
function idCopyLoad(){
  if(!idc.revision||!idc.pages[idc.page])return;
  idc.loading=true; idc.meta=null; idc.point=null; idc.draft=null; idc.sel=null; idc.sleep=null; $('#id-image').removeAttribute('src'); idc.bz.leeg();
  const c=$('#id-layer');c.getContext('2d').clearRect(0,0,c.width,c.height);
  uiWachtTekst($('#id-status'),t('Pagina laden…'));idCopyControls();
  // Met een bewerking uit Foto bewerken (bijsnijden, rechtzetten; 82-foto-bewerken.js) via idCopyPreviewBewerkt
  const p=idc.pages[idc.page];if(p.ops&&p.opsTurn!==p.turn)p.ops=null; // intussen gedraaid
  if(typeof Android.idCopyPreviewBewerkt==='function')Android.idCopyPreviewBewerkt(idc.revision,idc.page,p.turn,p.ops?JSON.stringify(p.ops):'',++idc.volg,false);
  else Android.idCopyPreview(idc.revision,idc.page,p.turn);
}
window.onIdCopyPreview=function(r){
  if(current!=='idcopy'||r.session!==idc.session||!idc.revision)return;
  if(r.revision!==idc.revision||r.page!==idc.page||r.turn!==idc.pages[idc.page].turn)return;
  if(r.error){idc.loading=false;$('#id-status').textContent=t(r.error);idCopyControls();return;}
  idc.loading=false;idc.meta=r;$('#id-image').width=r.w;$('#id-image').height=r.h;$('#id-image').src=r.image;$('#id-layer').width=r.w;$('#id-layer').height=r.h;idCopyFit();
  $('#id-status').textContent=idc.melding||t('Voeg ook de achterkant toe als die nodig is.');idc.melding='';idCopyPaint();idCopyControls();
  setTimeout(idCopyHerkenStart,0); // na de andere luisteraars (82-foto-bewerken.js stelt eerst bijsnijden voor)
};
function idCopyWatermark(){
  const who=$('#id-recipient').value.trim(), why=$('#id-purpose').value.trim(), date=$('#id-date').value;
  return t('ID-KOPIE VOOR {ontvanger}',{ontvanger:who||'…'})+'\n'+(why||'…')+'\n'+(date?fmtDate(date):'…');
}
function idCopyWatermarkChanged(){idc.pages.forEach(p=>p.checked=false);idCopyPaint();idCopyControls();}
/* Bovenaan (wens van Rene, 17-12-2026): na het kiezen van een document blijft alleen de statusregel; Pagina toevoegen staat
 * dan bij de pagina's, de schakelaar voor schermafbeeldingen onder Afschermen (weggaan wist het werk, dus hij moet hier blijven). */
function idCopyKop(bezig){
  $('#s-idcopy').classList.toggle('id-bezig',!!bezig);const rij=$('#id-sa-rij');if(!rij)return;
  if(bezig)$('#id-meer-body').appendChild(rij);else $('#id-status').after(rij);
}
/** Een schakelaar (.tg) aan of uit: de kleur volgt de klasse on, schermlezers aria-checked. */
function idTg(el,aan){el.classList.toggle('on',!!aan);el.setAttribute('aria-checked',aan?'true':'false');}
/* Vergelijken met het origineel (wens van Rene, 17-12-2026): bij Controleren de zwarte vlakken en het watermerk even weg. Alleen het voorbeeld. */
// Wat zie je op de foto (wens van Rene, 17-12-2026: het origineel, alleen het watermerk of alleen de vlakken, bij elke stap). Alleen het voorbeeld, nooit de kopie.
const ID_TOON={kopie:{vlakken:true,merk:true},origineel:{vlakken:false,merk:false},merk:{vlakken:false,merk:true},vlakken:{vlakken:true,merk:false}};
function idCopyToonKies(k){idc.toon=k==='kopie'||!ID_TOON[k]?null:Object.assign({},ID_TOON[k]);idCopyToonKnoppen();idCopyPaint();idCopyControls();}
function idCopyToonNu(){const tn_=idc.toon||ID_TOON.kopie,aan=idCopyMerk().aan,v=tn_.vlakken!==false,m=!aan||tn_.merk!==false;return v&&m?'kopie':v?'vlakken':m&&aan?'merk':'origineel';}
function idCopyToonKnoppen(){const aan=idCopyMerk().aan,nu=idCopyToonNu();
  document.querySelectorAll('#id-toon [data-toon]').forEach(b=>{const k=b.dataset.toon;b.hidden=!aan&&(k==='merk'||k==='vlakken');b.setAttribute('aria-checked',String(k===nu));});
  $('#id-toon-uit').hidden=aan;$('#id-toon-uitleg').hidden=!idCopyVerborgen();}
function idCopyVerborgen(){const tn_=idc.toon;return !!tn_&&(tn_.vlakken===false||(tn_.merk===false&&idCopyMerk().aan));}
function idCopyToontNu(wat){return !idc.toon||idc.toon[wat]!==false;}
/* Het watermerk: aan of uit en de opmaak (wens van Rene, 17-12-2026). De keuzes zoals IdMerk.java; bewaard in store idMerk.
 * Een app zonder idCopyMerkKan zet altijd het standaard watermerk: dan geen keuzes. Uit geldt alleen voor dit document (idc.merkUit). */
const ID_MERK={kleur:['rood','zwart','grijs','blauw','wit'],plek:['midden','boven','onder','herhaald'],richting:['omhoog','horizontaal','omlaag','verticaal']};
/* Dekking (%), grootte (% van gewoon) en dikte (1 dun … 10) als getal met grenzen, zoals IdMerk.java (wens van Rene,
 * 17-12-2026: "nog dikker, nog groter, met een redelijk maximum"). Een app van 1.398 kent alleen de oude stappen: dan
 * rondt idCopyMerk af naar de dichtstbijzijnde (ID_MERK_OUD), zodat voorbeeld en kopie gelijk blijven. */
const ID_MERK_GETAL={dekking:[10,100,5],grootte:[50,300,10],dikte:[1,10,1]};
const ID_MERK_OUD={dekking:[30,50,80],grootte:{klein:70,normaal:100,groot:140},dikte:{dun:1,normaal:3,vet:5}};
const ID_MERK_STD={aan:true,kleur:'rood',dekking:80,grootte:100,dikte:5,plek:'midden',richting:'omhoog'};
const ID_MERK_RGB={rood:[160,25,25],zwart:[0,0,0],grijs:[110,110,110],blauw:[25,60,170],wit:[255,255,255]},ID_MERK_HOEK={omhoog:-25,horizontaal:0,omlaag:25,verticaal:-90};
function idCopyMerkKan(){return typeof Android.idCopyMerkKan==='function';}
function idCopyMerkVrij(){return typeof Android.idCopyMerkVrij==='function';}
function idCopyMerkGetal(k,v){
  const [min,max]=ID_MERK_GETAL[k],oud=ID_MERK_OUD[k];if(typeof v==='string'&&!Array.isArray(oud)&&v in oud)v=oud[v];
  v=Math.round(+v);if(!Number.isFinite(v))return ID_MERK_STD[k];v=Math.max(min,Math.min(max,v));
  if(!idCopyMerkVrij()){const lijst=Array.isArray(oud)?oud:Object.values(oud);v=lijst.reduce((a,b)=>Math.abs(b-v)<Math.abs(a-v)?b:a);}
  return v;
}
function idCopyMerk(){
  if(!idCopyMerkKan())return Object.assign({},ID_MERK_STD);
  const o=store.get('idMerk',{})||{},m=Object.assign({},ID_MERK_STD);m.aan=!idc.merkUit;
  for(const k of Object.keys(ID_MERK))if(ID_MERK[k].includes(o[k]))m[k]=o[k];
  for(const k of Object.keys(ID_MERK_GETAL))m[k]=idCopyMerkGetal(k,k in o?o[k]:ID_MERK_STD[k]);
  return m;
}
/** Het watermerk voor Java: een app van 1.398 krijgt de oude woorden. */
function idCopyMerkPlan(){
  const m=idCopyMerk();if(idCopyMerkVrij())return m;
  const woord=(k)=>{const o=ID_MERK_OUD[k];return Object.keys(o).find(w=>o[w]===m[k])||Object.keys(o)[1];};
  return Object.assign({},m,{grootte:woord('grootte'),dikte:woord('dikte')});
}
function idCopyMerkTekst(k,v){return k==='dikte'?(v<=1?t('dun'):v<=3?t('gewoon'):v<=5?t('vet'):t('extra vet ({n})',{n:v})):fmtNum(v)+'%';}
// een ander watermerk = alle pagina's opnieuw bekijken (zoals idCopyWatermarkChanged)
function idCopyMerkBewaar(m){const o=Object.assign({},m);delete o.aan;store.set('idMerk',o);idc.pages.forEach(p=>p.checked=false);idCopyMerkToon();idCopyPaint();idCopyControls();}
function idCopyMerkAan(){idc.merkUit=!idc.merkUit;idCopyMerkBewaar(idCopyMerk());}
function idCopyMerkZet(){const m=idCopyMerk();for(const k of Object.keys(ID_MERK)){const v=$('#id-merk-'+k).value;if(ID_MERK[k].includes(v))m[k]=v;}for(const k of Object.keys(ID_MERK_GETAL))m[k]=idCopyMerkGetal(k,$('#id-merk-'+k).value);idCopyMerkBewaar(m);}
function idCopyMerkStandaard(){idCopyMerkBewaar(Object.assign({},ID_MERK_STD,{aan:idCopyMerk().aan}));}
function idCopyMerkToon(){
  const kan=idCopyMerkKan(),m=idCopyMerk();$('#id-merk-rij').hidden=!kan;$('#id-merk-opmaak').hidden=!kan||!m.aan;$('#id-merk-uit').hidden=m.aan;
  idTg($('#id-merk-aan'),m.aan);$('#id-merk-st').textContent=m.aan?t('Ontvanger, doel en datum over de kopie'):t('Uit: de kopie krijgt geen watermerk');
  for(const k of Object.keys(ID_MERK))$('#id-merk-'+k).value=String(m[k]);
  for(const k of Object.keys(ID_MERK_GETAL)){const el=$('#id-merk-'+k),[min,max,stap]=ID_MERK_GETAL[k];el.min=min;el.max=max;el.step=idCopyMerkVrij()?stap:1;el.value=String(m[k]);const tk=idCopyMerkTekst(k,m[k]);$('#id-merk-'+k+'-n').textContent=tk;el.setAttribute('aria-valuetext',tk);}
  ['id-recipient','id-purpose','id-date'].forEach(id=>$('#'+id).required=m.aan);idCopyToonKnoppen();
}
/** Het watermerk tekenen zoals IdCopy.stamp (zelfde grootte, plekken en richting; IdMerk.java). */
function idCopyMerkTeken(ctx,w,h,lines,m){
  const gewicht=m.dikte<=1?'300 ':m.dikte>=4?'bold ':'',basis=Math.min(w,h)*.045*m.grootte/100,hoek=ID_MERK_HOEK[m.richting],herh=m.plek==='herhaald',rand=m.dikte<=5?0:(m.dikte-5)*.02;
  ctx.font=gewicht+basis+'px sans-serif';const langste=Math.max(1,...lines.map(s=>ctx.measureText(s).width));
  const lengte=(Math.abs(hoek)>45?h:w)*(herh?.8:.9),size=Math.min(basis,basis*lengte/langste),blokB=langste*size/basis,blokH=lines.length*size*1.35;
  // met een rand (dikte 6-10) eerst ondoorzichtig op één eigen laag (bewaard, niet bij elke beweging nieuw), dan met de dekking erop:
  // overlappende randen worden zo niet donkerder, zoals de laag in IdCopy.stamp; zonder rand meteen met de dekking (hetzelfde)
  const c=ID_MERK_RGB[m.kleur],alfa=Math.round(m.dekking*2.55)/255;let x2=ctx;
  if(rand){const laag=idc.merkLaag||(idc.merkLaag=document.createElement('canvas'));if(laag.width!==w||laag.height!==h){laag.width=w;laag.height=h;}x2=laag.getContext('2d');x2.clearRect(0,0,w,h);}
  x2.save();if(!rand)x2.globalAlpha=alfa;
  x2.fillStyle=x2.strokeStyle='rgb('+c.join(',')+')';x2.font=gewicht+size+'px sans-serif';x2.textAlign='center';x2.textBaseline='alphabetic';x2.lineJoin='round';x2.lineWidth=size*rand;
  for(const [x,y] of idCopyMerkPlekken(m,w,h,blokB,blokH)){x2.save();x2.translate(x,y);x2.rotate(hoek*Math.PI/180);lines.forEach((line,i)=>{const yy=(i-(lines.length-1)/2)*size*1.35+size*.35;x2.fillText(line,0,yy);if(rand)x2.strokeText(line,0,yy);});x2.restore();}
  x2.restore();
  if(rand){ctx.save();ctx.globalAlpha=alfa;ctx.drawImage(idc.merkLaag,0,0);ctx.restore();}
}
/** Zoals IdMerk.plekken: het midden van elk tekstblok (hooguit IdMerk.MAX_HERHAALD). */
const ID_MERK_MAX=200;
function idCopyMerkPlekken(m,w,h,blokB,blokH){
  if(m.plek==='boven')return [[w/2,h*.2]];if(m.plek==='onder')return [[w/2,h*.8]];if(m.plek!=='herhaald')return [[w/2,h/2]];
  const a=ID_MERK_HOEK[m.richting]*Math.PI/180,cos=Math.cos(a),sin=Math.sin(a),su=Math.max(1,blokB*1.25),sv=Math.max(1,blokH*2.2),d=Math.hypot(w,h)/2+Math.max(blokB,blokH);
  const nu=Math.ceil(d/su),nv=Math.ceil(d/sv),uit=[];
  for(let j=-nv;j<=nv&&uit.length<ID_MERK_MAX;j++){const schuif=(j&1)===0?0:su/2;for(let i=-nu-1;i<=nu&&uit.length<ID_MERK_MAX;i++){const u=i*su+schuif,v=j*sv,x=w/2+u*cos-v*sin,y=h/2+u*sin+v*cos;if(x>=-blokB/2&&x<=w+blokB/2&&y>=-blokB/2&&y<=h+blokB/2)uit.push([x,y]);}}
  return uit;
}
function idCopyPaint(){
  const c=$('#id-layer'),ctx=c.getContext('2d');ctx.clearRect(0,0,c.width,c.height);if(!idc.meta)return;
  ctx.fillStyle='#000000';ctx.globalAlpha=1;
  const p=idc.pages[idc.page];
  {const vl=idCopyToontNu('vlakken');for(const r of (vl?idCopyVlakken(p):[]).concat(idc.draft?[idc.draft]:[]))ctx.fillRect(Math.floor(r[0]*c.width),Math.floor(r[1]*c.height),Math.ceil(r[2]*c.width)+1,Math.ceil(r[3]*c.height)+1);if(vl)idCopyPaintNamen(ctx,c,p);}
  idCopyPaintKeuze(ctx,c);ctx.fillStyle='#000000';
  const m=idCopyMerk();if(m.aan&&idCopyToontNu('merk'))idCopyMerkTeken(ctx,c.width,c.height,idCopyWatermark().split('\n'),m);
}
function idCopyControls(){
  const p=idc.pages[idc.page],blocked=idc.busy||idc.loading;
  $('#id-pick').disabled=blocked||idc.pages.length>=4;$('#id-meer').disabled=blocked||idc.pages.length>=4;
  $('#id-weg').hidden=!idCopyWegKan()||idc.pages.length<2;$('#id-weg').disabled=blocked;
  $('#id-pagmeer').disabled=blocked;$('.id-balken').classList.toggle('een',idc.pages.length<2);
  $('#id-prev').disabled=blocked||idc.page<=0;$('#id-next').disabled=blocked||idc.page>=idc.pages.length-1;
  {const pg=$('#id-page');pg.textContent=p?(idc.page+1)+'/'+idc.pages.length:'';if(p)pg.setAttribute('aria-label',t('Pagina {n} van {totaal}',{n:idc.page+1,totaal:idc.pages.length}));else pg.removeAttribute('aria-label');}
  $('#id-masks').textContent=p?tn(idCopyVlakken(p).length,'Eén afschermvlak','{n} afschermvlakken'):'';
  const zoekt=!!p&&p.herken==='bezig'; // eerst weten wat er zwart wordt, dan pas controleren
  ['id-turn','id-turn-l','id-add','id-voorstel'].forEach(id=>$('#'+id).disabled=blocked||!idc.meta);$('#id-checked').disabled=blocked||!idc.meta||zoekt||idCopyVerborgen();
  $('#id-undo').disabled=blocked||!p||!(p.terug||[]).length;$('#id-redo').disabled=blocked||!p||!(p.weer||[]).length;$('#id-checked').checked=!!(p&&p.checked);
  $('#id-klopt-naam').textContent=idc.pages.length>1?t('Pagina {n} klopt',{n:idc.page+1}):t('Deze pagina klopt');
  // gecontroleerd en er staat nog een pagina open: daarheen
  const open=idCopyOpenPagina();$('#id-verder').hidden=!p||!p.checked||open<0;$('#id-verder').disabled=blocked;
  if(open>=0)$('#id-verder').textContent=t('Naar pagina {n}',{n:open+1});
  idCopyKeuzeToon();idCopyNog();
  const fields=['id-recipient','id-purpose','id-date'];fields.forEach(id=>$('#'+id).disabled=idc.busy);
  $('#id-save').disabled=blocked||idc.pages.some(q=>q.herken==='bezig')||!idc.pages.length||!idc.pages.every(q=>q.checked)||!idc.pages.some(q=>idCopyVlakken(q).length)||(idCopyMerk().aan&&fields.some(id=>!$('#'+id).value.trim()));
}
/* Een pagina weghalen (wens van Rene, 17-12-2026: "alleen de voorzijde, niet standaard beide zijdes"). Java haalt het
 * werkbestand weg en geeft een nieuwe revisie; de andere pagina's houden hun vlakken, velden en vinkje. */
function idCopyWegKan(){return typeof Android.idCopyWeg==='function';}
function idCopyWegVraag(){
  if(idc.busy||idc.loading||idc.pages.length<2)return;const i=idc.page;
  askConfirm(t('Pagina {n} weghalen?',{n:i+1}),t('Deze pagina gaat dan niet mee in de kopie. Je oorspronkelijke bestand blijft zoals het is.'),t('Weghalen'),()=>idCopyWeg(i));
}
function idCopyWeg(i){
  if(idc.busy||idc.loading||idc.pages.length<2||!idc.pages[i]||!idCopyWegKan())return false;
  let r;try{r=JSON.parse(Android.idCopyWeg(idc.revision,i));}catch(e){r={error:'Ongeldige pagina'};}
  if(r.error||!r.revision){toast(t(r.error||'Ongeldige pagina'));return false;}
  const oud=idc.revision;idc.revision=r.revision;idc.pages.splice(i,1);
  // de herkenning hoort bij de revisie: zet de sleutel om, zodat herkende velden blijven; een lopende zoektocht begint opnieuw
  idc.pages.forEach(q=>{if(q.herken==='bezig'){q.herken='';q.veldKey='';}else if(q.veldKey&&q.veldKey.startsWith(oud+'|'))q.veldKey=r.revision+q.veldKey.slice(oud.length);});
  if(idc.pages.length!==r.pages){idc.pages.length=Math.min(idc.pages.length,r.pages);}
  idc.page=Math.min(i,idc.pages.length-1);idc.melding=t('Pagina weggehaald.');idCopyLoad();return true;
}
/** Uit Stamgegevens kwamen voor- en achterkant: kies wat mee moet. Sluiten zonder keuze = beide houden. */
function idCopyKantKiezen(vanaf){
  const sessie=idc.session+'|'+idc.revision,n=idc.pages.length;
  openSheet(t('Welke kant gaat mee?'),t('Vaak is alleen de voorkant nodig. Je kunt later nog een pagina weghalen of toevoegen.'),[
    [t('Alleen de voorkant'),()=>idCopyKantHou(vanaf,0,sessie,n),'document'],[t('Alleen de achterkant'),()=>idCopyKantHou(vanaf,1,sessie,n),'document'],[t('Beide kanten'),()=>{},'copy']]);
}
/** Alleen voor hetzelfde werk: nog dezelfde sessie en evenveel pagina's als bij de vraag. */
function idCopyKantHou(vanaf,kant,sessie,n){
  if(idc.session+'|'+idc.revision!==sessie||idc.pages.length!==n||n<vanaf+2)return;
  // wacht tot de eerste pagina geladen is (Java en de interface tegelijk)
  if(idc.busy||idc.loading){setTimeout(()=>idCopyKantHou(vanaf,kant,sessie,n),150);return;}
  idCopyWeg(vanaf+(kant?0:1));
}
function idCopyPage(delta){if(idc.busy||idc.loading)return;idc.page=Math.max(0,Math.min(idc.pages.length-1,idc.page+delta));idCopyLoad();}
/** Een vlak (links, boven, breedte, hoogte) een kwartslag mee draaien: stap 1 = met de klok mee, -1 = tegen de klok in. */
function idCopyDraaiVlak([x,y,w,h],stap){return stap>0?[1-y-h,x,h,w]:[y,1-x-w,h,w];}
/** Een kwartslag draaien (wens van Rene, 17-12-2026: naar links en rechts). Eigen vlakken en verschoven velden draaien mee;
 * de rest zoekt de app opnieuw. Is de pagina bijgesneden of rechtgezet, dan draait die bewerking mee (de uitsnede blijft). */
function idCopyTurn(stap){
  stap=stap<0?-1:1;const p=idc.pages[idc.page];if(idc.busy||idc.loading||!idc.meta||!p)return;
  p.rects=p.rects.map(r=>idCopyDraaiVlak(r,stap));p.velden=(p.velden||[]).filter(v=>v.zelf).map(v=>Object.assign({},v,{rect:idCopyDraaiVlak(v.rect,stap)}));
  if(p.ops&&typeof fbDraaiOps==='function'){p.ops=fbSchoon(fbDraaiOps(fbKopie(p.ops),stap));p.opsTurn=p.turn;}else p.turn=(p.turn+(stap>0?1:3))%4;
  p.rechtop='zelf';if(p.auto===undefined)p.auto=false; // geen voorstel om bij te snijden onder vlakken die al liggen
  p.terug=[];p.weer=[];p.meld=null;p.veldKey='';p.herken='';p.doc=null;p.pagina=null;p.checked=false;idc.sel=null;idCopyLoad();
}
function idCopyAdd(rect){
  const p=idc.pages[idc.page];if(!p||!idc.meta||idc.busy||idc.loading)return;
  if(idCopyVlakken(p).length>=60){toast(t('Maximaal 60 vlakken per pagina'));return;}
  if(rect.some(n=>!Number.isFinite(n))||rect[0]<0||rect[1]<0||rect[2]<=0||rect[3]<=0||rect[0]+rect[2]>1.0000001||rect[1]+rect[3]>1.0000001){toast(t('Ongeldig afschermvlak'));return;}
  idCopyOnthoud(p);p.rects.push(rect);p.checked=false;idc.sel={soort:'eigen',i:p.rects.length-1};idCopyPaint();idCopyControls();
}
function idCopyManual(){idCopyAdd(['id-x','id-y','id-w','id-h'].map(id=>parseNum($('#'+id).value)/100));}
/* Ongedaan maken en opnieuw (wens van Rene, 16-12-2026): per pagina de stand van de vlakken en velden vóór elke wijziging. */
const ID_STAPPEN_MAX=50;
function idCopyStand(p){return {rects:p.rects.map(r=>r.slice()),velden:(p.velden||[]).map(v=>Object.assign({},v,{rect:v.rect.slice()})),soort:p.soort,zijde:p.zijde};}
function idCopyOnthoud(p){p.terug=(p.terug||[]).concat([idCopyStand(p)]).slice(-ID_STAPPEN_MAX);p.weer=[];}
function idCopyZetStand(p,st){p.rects=st.rects;p.velden=st.velden;p.soort=st.soort;p.zijde=st.zijde;p.checked=false;idc.sel=null;idc.sleep=null;idCopyVeldenToon();idCopyPaint();idCopyControls();}
function idCopyUndo(){if(idc.busy||idc.loading)return;const p=idc.pages[idc.page];if(!p||!(p.terug||[]).length)return;p.weer=(p.weer||[]).concat([idCopyStand(p)]);idCopyZetStand(p,p.terug.pop());}
function idCopyRedo(){if(idc.busy||idc.loading)return;const p=idc.pages[idc.page];if(!p||!(p.weer||[]).length)return;p.terug=(p.terug||[]).concat([idCopyStand(p)]);idCopyZetStand(p,p.weer.pop());}
function idCopyChecked(on){if(idc.pages[idc.page])idc.pages[idc.page].checked=on;idCopyControls();}
/* Eén vinger op de foto: standaard verschuiven (een vlak verplaatsen of groter maken, anders de vergrote foto schuiven);
 * Vlak tekenen alleen als Rene dat kiest (wens van Rene, 16-12-2026: niet meteen een zwarte balk). */
function idCopyModus(m){
  idc.modus=m==='teken'?'teken':'schuif';idc.point=null;idc.draft=null;idc.sleep=null;
  $('#id-modus-teken').setAttribute('aria-pressed',idc.modus==='teken'?'true':'false');
  $('#id-layer').classList.toggle('teken',idc.modus==='teken');
  $('#id-modus-uitleg').textContent=idc.modus==='teken'?t('Sleep over wat weg moet: dat wordt een zwart vlak. Tik nog eens op het potlood om te stoppen.'):'';
  if(idc.modus==='teken'&&!idCopyToontNu('vlakken'))idCopyToonKies('kopie');else if(idc.meta)idCopyPaint();
}
/* Stappen in de volgorde waarin je werkt (wens van Rene, 17-12-2026: "veel gebruiksvriendelijker"): Afschermen (velden en
 * vlakken), Watermerk, Controleren (het voorbeeld van de kopie, per pagina afvinken, maken). Terug = een stap terug. */
const ID_STAP=['afschermen','watermerk','controleren'];
function idCopyStap(naam){uiTab('#id-stappen',naam);}
/* Wat je zelden nodig hebt (draaien, bijsnijden, opnieuw doen, een pagina toevoegen of weghalen) staat onder ⋯ (wens van Rene,
 * 18-12-2026: één rustige rij boven de foto). De knoppen in #id-pagacties blijven de bron: verborgen, uitgeschakeld of weg in
 * een losse app (soloHide) volgen vanzelf. */
function idCopyPagMenu(){
  if(idc.busy||idc.loading)return;
  const acts=[...document.querySelectorAll('#id-pagacties button')].filter(b=>!b.hidden&&!b.disabled&&!b.dataset.soloHidden).map(b=>[b.textContent,()=>{if(!b.disabled&&!b.hidden)b.click();},b.dataset.icon]);
  openSheet(t('Deze pagina'),'',acts);
}
/* De foto staat boven alle stappen (wens van Rene, 17-12-2026: per stap het voorbeeld zien); bij Watermerk kleiner. */
function idCopyStapNu(){const w=$('#id-work');if(w)w.dataset.stap=uiTabNu('#id-stappen')||'afschermen';if(w&&w.dataset.stap!=='afschermen')idc.sel=null;if(idc.meta){idCopyFit();idCopyPaint();idCopyControls();}}
function idCopyStapTerug(){const i=ID_STAP.indexOf(uiTabNu('#id-stappen'));if($('#id-work').hidden||i<=0)return false;idCopyStap(ID_STAP[i-1]);return true;}
/** De eerste pagina die nog niet gecontroleerd is (na deze, dan ervoor), anders -1. */
function idCopyOpenPagina(){const n=idc.pages.length;for(let k=1;k<n;k++){const i=(idc.page+k)%n;if(!idc.pages[i].checked)return i;}return -1;}
function idCopyVerder(){if(idc.busy||idc.loading)return;const i=idCopyOpenPagina();if(i<0)return;idc.page=i;idCopyLoad();const f=$('#id-foto');if(f&&f.scrollIntoView)f.scrollIntoView({block:'start'});}
/** Wat er nog moet voor de kopie gemaakt kan worden (op Controleren). */
function idCopyNog(){
  const el=$('#id-nog');if(!el)return;const niet=idc.pages.map((q,i)=>q.checked?0:i+1).filter(Boolean);
  const zinnen=[];if(idc.pages.length&&niet.length)zinnen.push(idc.pages.length===1?t('Vink de pagina af als hij klopt.'):tn(niet.length,'Pagina {lijst} is nog niet gecontroleerd.','Pagina\'s {lijst} zijn nog niet gecontroleerd.',{lijst:niet.join(', ')}));
  // de velden van het watermerk staan bij een andere stap: zeg waarom de knop grijs is
  if(idc.pages.length&&idCopyMerk().aan&&['id-recipient','id-purpose','id-date'].some(id=>!$('#'+id).value.trim()))zinnen.push(t('Vul bij Watermerk de ontvanger, het doel en de datum in.'));
  if(idc.pages.length&&!idc.pages.some(q=>idCopyVlakken(q).length))zinnen.push(t('Er is nog niets afgeschermd (stap Afschermen).'));
  el.textContent=zinnen.join(' ');
}
/* De hele pagina in beeld zonder vergroten (wens van Rene: verder uitzoomen, op de telefoon was niet alles te zien). */
function idCopyFit(){
  const sc=$('#id-scroll');if(!sc||!idc.meta)return;
  const w=idc.meta.w||$('#id-image').naturalWidth,h=idc.meta.h||$('#id-image').naturalHeight;if(!w||!h)return;
  // Nog niet opgemaakt (net van een ander scherm, zoals Stamgegevens): straks nog eens
  if(!sc.clientWidth){if((idc.fitPoging=(idc.fitPoging||0)+1)<=20)requestAnimationFrame(idCopyFit);return;}
  idc.fitPoging=0;
  // De hoogte van het venster zonder toetsenbord (dat maakt het venster even lager) of een kort kleiner venster
  if(idc.breedVan!==window.innerWidth){idc.breedVan=window.innerWidth;idc.hoogMax=0;} // gedraaid: opnieuw meten
  idc.hoogMax=Math.max(idc.hoogMax||0,window.innerHeight,document.documentElement.clientHeight||0);
  const stap=uiTabNu('#id-stappen'),deel=stap==='watermerk'?.28:stap==='afschermen'?.34:.6; // bij Afschermen en Watermerk blijft de foto staan (sticky): klein genoeg voor de lijst eronder
  const breed=Math.max(120,sc.clientWidth-10),hoog=Math.max(180,Math.round(idc.hoogMax*deel));
  // Nooit smaller dan 60% van de breedte (een staande foto bleef anders heel klein; vergroten en schuiven kan altijd)
  const fit=Math.min(breed,Math.max(Math.round(breed*.6),Math.round(hoog*w/h)));
  sc.style.setProperty('--id-fit',fit+'px');idc.bz.herzien();
}
window.addEventListener('resize',()=>{if(current==='idcopy'&&idc.meta)idCopyFit();});
(function(){const sc=document.getElementById('id-scroll');if(sc&&typeof ResizeObserver==='function'){let b=0,wacht=0;new ResizeObserver(()=>{const nu=sc.clientWidth;if(!nu){b=0;return;}if(Math.abs(nu-b)<20||wacht||current!=='idcopy'||!idc.meta)return;b=nu;wacht=requestAnimationFrame(()=>{wacht=0;idCopyFit();});}).observe(sc);}})(); // breder of smaller (niet een paar pixels: een schuifbalk), hooguit één keer per beeld
(function(){const l=document.getElementById('id-stappen');if(l)l.addEventListener('uitab',idCopyStapNu);})();
/* Het vlak onder de vinger (het kleinste; velden die aan staan en eigen vlakken), met wat ruimte voor een vinger. */
function idCopyItems(p){return (p.velden||[]).map((v,i)=>v.aan?{soort:'veld',i,rect:v.rect}:null).filter(Boolean).concat(p.rects.map((r,i)=>({soort:'eigen',i,rect:r})));}
function idCopyRaak(q){
  const p=idc.pages[idc.page];if(!p||!idCopyToontNu('vlakken'))return null;const b=$('#id-layer').getBoundingClientRect(),tx=14/Math.max(1,b.width),ty=14/Math.max(1,b.height);
  const in_=r=>q[0]>=r[0]-tx&&q[0]<=r[0]+r[2]+tx&&q[1]>=r[1]-ty&&q[1]<=r[1]+r[3]+ty;
  return idCopyItems(p).filter(x=>in_(x.rect)).sort((a,c)=>a.rect[2]*a.rect[3]-c.rect[2]*c.rect[3])[0]||null;
}
function idCopyKeuzeRect(){const p=idc.pages[idc.page],s=idc.sel;if(!p||!s)return null;return s.soort==='veld'?(p.velden[s.i]&&p.velden[s.i].aan?p.velden[s.i].rect:null):p.rects[s.i]||null;}
function idCopyHoek(q){
  const r=idCopyKeuzeRect();if(!r)return false;const b=$('#id-layer').getBoundingClientRect(),tx=24/Math.max(1,b.width),ty=24/Math.max(1,b.height);
  return Math.abs(q[0]-(r[0]+r[2]))<=tx&&Math.abs(q[1]-(r[1]+r[3]))<=ty;
}
function idCopyPaintKeuze(ctx,c){
  const r=idCopyKeuzeRect();if(!r)return;const s=Math.max(2,c.width/300);
  ctx.save();ctx.strokeStyle='#29B6F6';ctx.lineWidth=s*1.5;ctx.setLineDash([s*4,s*3]);ctx.strokeRect(r[0]*c.width,r[1]*c.height,r[2]*c.width,r[3]*c.height);
  const h=Math.max(10,c.width/28);ctx.setLineDash([]);ctx.fillStyle='#29B6F6';ctx.fillRect((r[0]+r[2])*c.width-h/2,(r[1]+r[3])*c.height-h/2,h,h);ctx.restore();
}
function idCopyKeuzeToon(){
  const el=$('#id-keuze');if(!el)return;const p=idc.pages[idc.page],s=idc.sel,r=idCopyKeuzeRect();el.hidden=!r;if(!r)return;
  $('#id-keuze-naam').textContent=s.soort==='veld'?idCopyVeldNaam(p,s.i):t('Eigen vlak');
  $('#id-keuze-weg').textContent=s.soort==='veld'?t('Niet afschermen'):t('Verwijderen');$('#id-keuze-weg').disabled=idc.busy||idc.loading;
}
function idCopyKeuzeWeg(){
  const p=idc.pages[idc.page],s=idc.sel;if(!p||!s||idc.busy||idc.loading)return;idCopyOnthoud(p);
  if(s.soort==='veld'){if(p.velden[s.i])p.velden[s.i].aan=false;}else p.rects.splice(s.i,1);
  idc.sel=null;p.checked=false;idCopyVeldenToon();idCopyPaint();idCopyControls();
}
// De vaste set bij een foto (kern/web/script/beeldzoom.js): vergroten met de knoppen of twee vingers; één vinger is van dit scherm
// (verschuiven of tekenen); schuiven door de vergrote foto gaat via bz.schuif als de vinger geen vlak raakt.
idc.bz=beeldZoom($('#id-scroll'),{inhoud:$('#id-paper'),balk:$('#id-zoom'),id:'id-zoom',rand:4,max:8,eenVinger:false,
  gebaar:()=>{const d=idc.sleep;if(d&&d.bewogen){const p=idc.pages[idc.page];if(p&&p.terug&&p.terug.length)idCopyZetStand(p,p.terug.pop());}idc.point=null;idc.draft=null;idc.sleep=null;idCopyPaint();}});
function idCopyPoint(e){const b=$('#id-layer').getBoundingClientRect();return [Math.max(0,Math.min(1,(e.clientX-b.left)/b.width)),Math.max(0,Math.min(1,(e.clientY-b.top)/b.height))];}
$('#id-layer').addEventListener('pointerdown',e=>{
  if(idc.busy||idc.loading||!idc.meta||idc.bz.bezig())return;
  // Bij Watermerk en Controleren is de foto alleen het voorbeeld: schuiven door een vergrote foto kan, vlakken veranderen niet
  if($('#id-work').dataset.stap!=='afschermen'){idc.bz.schuif(e);return;}
  const q=idCopyPoint(e);
  if(idc.modus==='teken'){idc.point=q;e.currentTarget.setPointerCapture(e.pointerId);e.preventDefault();return;}
  // Eerst tikken = kiezen; alleen een gekozen vlak sleep je (anders schuift de vergrote foto, ook over een groot vlak heen)
  const hoek=idCopyHoek(q),raak=hoek?idc.sel:idCopyRaak(q),zelfde=raak&&idc.sel&&raak.soort===idc.sel.soort&&raak.i===idc.sel.i;
  if(!zelfde){idc.sel=raak?{soort:raak.soort,i:raak.i}:null;idCopyPaint();idCopyKeuzeToon();idc.bz.schuif(e);return;}
  const r=idCopyKeuzeRect();if(!r)return;
  idc.sleep={q,orig:r.slice(),hoek,bewogen:false};e.currentTarget.setPointerCapture(e.pointerId);e.preventDefault();idCopyPaint();idCopyKeuzeToon();
});
$('#id-layer').addEventListener('pointermove',e=>{
  if(idc.sleep){
    const d=idc.sleep,q=idCopyPoint(e),dx=q[0]-d.q[0],dy=q[1]-d.q[1],p=idc.pages[idc.page];if(!p)return;
    if(!d.bewogen){if(Math.abs(dx)<.004&&Math.abs(dy)<.004)return;idCopyOnthoud(p);d.bewogen=true;}
    const o=d.orig,n=d.hoek?[o[0],o[1],Math.max(.01,Math.min(1-o[0],o[2]+dx)),Math.max(.01,Math.min(1-o[1],o[3]+dy))]
      :[Math.max(0,Math.min(1-o[2],o[0]+dx)),Math.max(0,Math.min(1-o[3],o[1]+dy)),o[2],o[3]];
    if(idc.sel.soort==='veld'){const v=p.velden[idc.sel.i];v.rect=n;v.zelf=true;}else p.rects[idc.sel.i]=n;
    p.checked=false;idCopyPaint();return;
  }
  if(!idc.point)return;const q=idCopyPoint(e),p=idc.point;
  idc.draft=[Math.min(p[0],q[0]),Math.min(p[1],q[1]),Math.abs(q[0]-p[0]),Math.abs(q[1]-p[1])];idCopyPaint();
});
$('#id-layer').addEventListener('pointerup',()=>{
  if(idc.sleep){const d=idc.sleep;idc.sleep=null;if(d.bewogen){idCopyVeldenToon();idCopyControls();}return;}
  const r=idc.draft;idc.point=null;idc.draft=null;if(r&&r[2]>.002&&r[3]>.002)idCopyAdd(r);else idCopyPaint();
});
$('#id-layer').addEventListener('pointercancel',()=>{idc.point=null;idc.draft=null;if(idc.sleep){const d=idc.sleep,p=idc.pages[idc.page];idc.sleep=null;if(d.bewogen&&p&&p.terug&&p.terug.length)idCopyZetStand(p,p.terug.pop());}idCopyPaint();});
function idCopySave(){if($('#id-save').disabled)return;idc.laatste={ontvanger:$('#id-recipient').value.trim(),doel:$('#id-purpose').value.trim(),datum:$('#id-date').value};idc.busy=true;uiWachtTekst($('#id-status'),t('Afgeschermde kopie maken…'));idCopyControls();Android.idCopySave(idc.revision,JSON.stringify({pages:idc.pages.map(p=>({turn:p.turn,checked:!!p.checked,rects:idCopyVlakken(p),ops:p.ops||undefined})),watermark:idCopyMerk().aan?idCopyWatermark():'',merk:idCopyMerkKan()?idCopyMerkPlan():undefined}));}
window.onIdCopySaved=function(r){
  if(current!=='idcopy'||r.session!==idc.session||r.revision!==idc.revision)return;idc.busy=false;
  if(r.error){$('#id-status').textContent=t(r.error);idCopyControls();return;}
  if(r.revision!==idc.revision)return;
  const bron=idc.bron,w=idc.laatste||{};
  if(idc.voorReis&&typeof rvKopieKlaar==='function'){ // voor een ontvangen reisverzoek: de kopie gaat mee als bijlage, daarna pas de kluis in
    idc.voorReis=null;idCopyReset();idc.bron=null;$('#id-bron').hidden=true;
    const titel=t('ID-kopie voor {ontvanger} {datum}',{ontvanger:w.ontvanger||'…',datum:w.datum||''}).trim()+'.pdf';
    rvKopieKlaar({name:r.name,title:titel,link:bron?{kind:'id',ref:bron.doc,soort:bron.soort||'',ontvanger:w.ontvanger||'',doel:w.doel||'',datum:w.datum||''}:undefined});return;
  }
  idCopyReset();idc.result=r.name;$('#id-result-name').textContent=r.name;$('#id-result').hidden=false;
  $('#id-status').textContent=t('Kopie gemaakt. Bekijk de afscherming voordat je deelt.');idCopyControls();
  // Vanzelf in de documentenkluis (49b-kluis-centraal.js), met wie hem kreeg; uit Stamgegevens ook gekoppeld aan dat ID-document
  const titel=t('ID-kopie voor {ontvanger} {datum}',{ontvanger:w.ontvanger||'…',datum:w.datum||''}).trim()+'.pdf';
  const link=bron?{kind:'id',ref:bron.doc,soort:bron.soort||'',ontvanger:w.ontvanger||'',doel:w.doel||'',datum:w.datum||''}:undefined;
  kcNaMaken([{name:r.name,title:titel,category:t('Identiteit'),source:'idkopie',link,klaar:doc=>{if(doc&&idc.result===r.name)$('#id-result-name').textContent=doc.title;}}]);
  idc.bron=null;$('#id-bron').hidden=true;
  $('#id-result-note').textContent=kcAan()?t('Het tijdelijke bronbestand is gewist. De afgeschermde kopie gaat versleuteld de documentenkluis in, met voor wie en waarvoor.'):t('Het tijdelijke bronbestand is gewist. De afgeschermde kopie staat ook bij PDF → Gemaakt.');
};
function idCopyOpen(){if(idc.result)kcOpen(idc.result);}
function idCopyExport(){if(idc.result)kcSave(idc.result);}
function idCopyShare(){if(idc.result)kcShare(idc.result);}

/* ---------- Vanuit Stamgegevens (documentkaartje van een identiteitsdocument) ----------
 * Stamgegevens leest de kaartfoto's (in Activiteiten: Kaartfoto bekeken door ID-kopie afschermen) en zet ze in Java klaar;
 * dit scherm haalt ze op (idCopyTakeMaster). De foto's gaan nooit door de interface. Daarna stelt de app vlakken voor
 * volgens de vaste indeling van dat soort document; Rene controleert en past aan, zoals altijd. */
function idCopyVanStam(bron){ idc.stamKlaar=bron; show('idcopy'); }
/* Vanaf ID-kopie zelf: een identiteitsdocument uit Stamgegevens kiezen (eerst Stamgegevens open, met het slotscherm als dat
 * aan staat). Alleen documenten met een foto; die van jezelf bovenaan. Daarna dezelfde weg als vanaf het documentkaartje. */
function idCopyStamKan(){ return !isPlay()&&typeof cmOpen==='function'&&(typeof soloOk!=='function'||soloOk('masterdata')); }
function idCopyUitStam(){ if(!idCopyStamKan())return; idc.stamKiezen=0; jumpTo('masterdata'); tsDaarna('masterdata',()=>{idc.stamKiezen=Date.now();idCopyStamWacht();}); }
function idCopyStamTerug(){ idc.stamKiezen=0; if(current==='masterdata')goBack(); }
function idCopyStamWacht(){
  const begin=idc.stamKiezen; if(!begin||current!=='masterdata'){idc.stamKiezen=0;return;}
  if(!(cmOpen()&&cm.recordsReady)){ if(Date.now()-begin<30000)setTimeout(idCopyStamWacht,200); else idc.stamKiezen=0; return; }
  idc.stamKiezen=0;
  const me=typeof cmkMe==='function'?cmkMe():'',mijn=r=>!!me&&r.person===me,naam=id=>(cm.records.find(x=>x.id===id)||{}).label||'';
  const docs=cm.records.filter(r=>r.type==='identiteit'&&(r.fotos||0)>0).sort((a,b)=>(mijn(b)-mijn(a))||String(a.label).localeCompare(String(b.label)));
  if(!docs.length){toast(t('Nog geen identiteitsdocument met een foto in Stamgegevens. Voeg eerst een foto toe.'));idCopyStamTerug();return;}
  // Sluiten zonder keuze (ook bij vergrendelen) = terug naar ID-kopie
  openSheet(t('Welk document?'),t('De foto\'s blijven in Stamgegevens; de app maakt er een afgeschermde kopie van.'),
    docs.map(r=>[r.person&&!r.label.includes(naam(r.person))&&naam(r.person)?t('{document} · {persoon}',{document:r.label,persoon:naam(r.person)}):r.label,()=>idCopyStamMaak(r),'shield']),idCopyStamTerug);
  document.querySelectorAll('#sheet-acts button').forEach(b=>b.setAttribute('translate','no')); // namen van documenten zijn gegevens
}
function idCopyStamMaak(r){
  if(!cmOpen()||cm.mutating){idCopyStamTerug();return;}
  cmRequest('masterIdCopySource',[r.id,r.revision],out=>idCopyVanStam({doc:r.id,soort:out.soort||r.soort||'',sides:out.sides||'',label:r.label}));
}
function idCopyStamHalen(){
  const bron=idc.stamKlaar; if(!bron||idc.busy||idc.loading)return;
  idc.stamKlaar=null;
  if(idc.pages.length){idCopyReset();}
  idc.bron=bron;idc.busy=true;uiWachtTekst($('#id-status'),t('Foto\'s uit Stamgegevens laden…'));
  $('#id-bron').hidden=false;$('#id-bron-naam').textContent=bron.label||t('Identiteitsdocument');
  if(idc.voorReis){$('#id-recipient').value=idc.voorReis.ontvanger||'';$('#id-purpose').value=idc.voorReis.doel||'';if(!$('#id-date').value)$('#id-date').value=rgToday();}
  idCopyControls();Android.idCopyTakeMaster();
}
/* ---------- Velden: wat moet of kan er weg, herkennen en afschermen ----------
 * Per pagina een lijst velden (p.velden: {veld, rect, bron: 'herkend' | 'geschat', aan}). Java herkent ze op de foto zelf
 * (idCopyHerken → IdVelden: burgerservicenummer, strook, documentnummer, pasfoto), de QR-code zoekt de interface (jsQR).
 * Wat niet herkend is en wel op dit soort document staat, krijgt een geschat vlak volgens de vaste indeling (ID_VOORSTEL).
 * Alles staat aan; Rene zet uit wat de ontvanger nodig heeft en controleert elke pagina, zoals altijd. */
const ID_VELD=()=>({
  bsn:{naam:t('Burgerservicenummer'),moet:true},strook:{naam:t('Machineleesbare strook'),moet:true},qr:{naam:t('QR-code'),moet:true},
  pasfoto:{naam:t('Pasfoto'),moet:false},handtekening:{naam:t('Handtekening'),moet:false},documentnummer:{naam:t('Documentnummer'),moet:false},overig:{naam:t('Overige gegevens'),moet:false},anderepagina:{naam:t('Andere pagina van het paspoort'),moet:false}});
/* Vaste indeling (op de kaart of fotopagina, liggend; links, boven, breedte, hoogte als deel van het geheel). Ruim genomen:
 * liever iets te veel zwart dan te weinig. Alleen als de foto precies het document toont; daarom "plek geschat". */
const ID_VOORSTEL={
  paspoort:{front:[['pasfoto',[.02,.16,.34,.66]],['documentnummer',[.58,.06,.40,.16]],['bsn',[.34,.58,.46,.12]],['handtekening',[.34,.70,.46,.12]],['strook',[0,.79,1,.21]]]},
  idkaart:{front:[['pasfoto',[.02,.14,.36,.80]],['documentnummer',[.52,.02,.46,.18]],['handtekening',[.36,.76,.46,.20]]],back:[['bsn',[.02,.02,.66,.24]],['strook',[0,.58,1,.42]]]},
  rijbewijs:{front:[['pasfoto',[.02,.18,.32,.70]],['documentnummer',[.34,.56,.50,.14]],['handtekening',[.34,.68,.50,.12]],['overig',[.34,.80,.50,.16]]],back:[]}
};
function idCopySoort(s){s=String(s||'').toLowerCase();return /paspoort/.test(s)?'paspoort':/rijbewijs/.test(s)?'rijbewijs':/identiteitskaart|id-kaart|idkaart/.test(s)?'idkaart':'';}
/** Alle zwarte vlakken van een pagina: de velden die aan staan en wat Rene zelf tekende. */
/* Voor een ontvangen reisverzoek (72b-reisverzoek.js, keuze van Rene 16-12-2026) staat standaard alleen aan wat moet weg
 * (BSN, strook, QR) en de andere pagina van een paspoort: pasfoto, documentnummer en handtekening blijven zichtbaar, zodat
 * de kopie met het formulier te controleren is. Anders staat alles aan. Rene kan per veld nog alles aan- of uitzetten. */
function idCopyAanStandaard(veld){if(!idc.voorReis)return true;const v=ID_VELD()[veld];return veld==='anderepagina'||!v||!!v.moet;}
function idCopyVlakken(p){return p?(p.velden||[]).filter(v=>v.aan).map(v=>v.rect).concat(p.rects):[];}
function idCopyKanHerkennen(){return typeof Android.idCopyHerken==='function';}
/** Uit Stamgegevens weet de app al welk document en welke kant het is. */
function idCopyStamVoorstel(vanaf){
  const soort=idCopySoort(idc.bron&&idc.bron.soort),sides=String(idc.bron&&idc.bron.sides||'').split(',');
  // zoals de foto in Stamgegevens staat (daar al bijgesneden en gedraaid): niet vanzelf draaien of bijsnijden (wens van Rene, 17-12-2026)
  for(let k=vanaf;k<idc.pages.length;k++){const q=idc.pages[k];q.soort=soort;q.zijde=sides[k-vanaf]||'front';q.rechtop='stam';q.auto=false;}
}
function idCopyVeldKey(p){return idc.revision+'|'+p.turn+'|'+JSON.stringify(p.ops||null);}
/** Nog dezelfde stand van deze pagina? Zonder de revisie: na Pagina weghalen loopt zoeken op de andere pagina's gewoon door. */
function idCopyZelfdeStand(a,b){const z=k=>String(k||'').slice(String(k||'').indexOf('|'));return !!a&&!!b&&z(a)===z(b);}
/** Na het laden van een pagina: velden zoeken (één keer per stand van de pagina). */
function idCopyHerkenStart(){
  const p=idc.pages[idc.page];if(current!=='idcopy'||!p||!idc.meta||idc.loading||p.autoBezig)return;
  const key=idCopyVeldKey(p);if(p.veldKey===key){idCopyVeldenToon();return;}
  p.veldKey=key;p.velden=(p.velden||[]).filter(v=>v.zelf);p.pagina=null;p.meld=null;p.checked=false;p.herken='bezig';p.hvolg=idc.hvolg=(idc.hvolg||0)+1;idCopyVeldenToon();idCopyPaint();idCopyControls();
  idCopyQr(p,key,idc.meta.image);idCopyDoc(p,key,idc.meta.image);
  const volg=p.hvolg;setTimeout(()=>{if(p.hvolg===volg&&p.herken==='bezig'&&idc.pages.includes(p))idCopyHerkend(p,{velden:[],soort:'',fout:true});},90000); // geen antwoord: verder zonder
  if(idCopyKanHerkennen())Android.idCopyHerken(idc.revision,idc.page,p.turn,p.ops?JSON.stringify(p.ops):'',p.hvolg);
  else idCopyHerkend(p,{velden:[],soort:''});
}
window.onIdCopyHerkend=function(r){
  if(!r||r.session!==idc.session||r.revision!==idc.revision)return;
  const p=idc.pages[r.page];if(!p||p.hvolg!==r.volg||p.herken!=='bezig'||(r.turn!=null&&r.turn!==p.turn))return;
  idCopyHerkend(p,r.error?{velden:[],soort:'',fout:true}:r);
};
/**
 * Voor Melden (89-melden.js → IdKopieMelding.java; keuze van Rene 17-12-2026: "kijk zelf"): per pagina waar de vlakken en
 * velden liggen (delen van de pagina, afgerond), vaste veldnamen, de stand (draai, soort, zijde, herkennen) en de tellingen
 * van de tekstherkenning. Geen foto, geen gelezen tekst, geen gegevens uit Stamgegevens of het reisverzoek.
 */
function idCopyMeldGegevens(){
  const r3=a=>Array.isArray(a)?a.slice(0,4).map(x=>Math.round((+x||0)*1000)/1000):null;
  return {open:idc.page,voorReis:!!idc.voorReis,uitStam:!!idc.bron,paginas:idc.pages.slice(0,10).map(p=>{const m=p.meld||{};return {
    turn:p.turn,rechtop:p.rechtop||'',soort:p.soort||'',zijde:p.zijde||'',herken:p.herken||'',checked:!!p.checked,bewerkt:!!p.ops,
    doc:r3(p.doc),pagina:p.pagina?{rect:r3(p.pagina.rect),soort:p.pagina.soort||''}:null,tel:m.tel||null,gelezenSoort:m.gelezenSoort||'',
    gelezen:!!m.gelezen,fout:!!m.fout,draai:m.draai||0,verslag:m.verslag||null,herkend:(m.herkend||[]).slice(0,20).map(([veld,rect])=>({veld,rect:r3(rect)})),
    velden:(p.velden||[]).slice(0,30).map(v=>({veld:v.veld,bron:v.bron,aan:!!v.aan,zelf:!!v.zelf,rect:r3(v.rect)})),eigen:(p.rects||[]).slice(0,30).map(r3)};})};
}
function idCopyRechtOk(r){return Array.isArray(r)&&r.length===4&&r.every(Number.isFinite)&&r[0]>=0&&r[1]>=0&&r[2]>0&&r[3]>0&&r[0]+r[2]<=1.0000001&&r[1]+r[3]<=1.0000001;}
function idCopyHerkend(p,r){
  // De foto staat op zijn kant of op zijn kop (de pasfoto zegt het): eerst rechtop zetten en dan opnieuw zoeken. Eén keer per pagina.
  const k=+r.draai;
  if(k===1||k===2||k===3){
    const hier=p===idc.pages[idc.page]&&!idc.busy&&!idc.loading&&!(typeof fbAan==='function'&&fbAan());
    if(hier&&!p.rechtop&&!p.rects.length&&!p.velden.some(v=>v.zelf)){
      // een bewerking kan zelf al een kwartslag bevatten: de app keek naar de bewerkte pagina
      const eigen=p.ops&&p.opsTurn===p.turn?Math.round((+p.ops.draai||0)/90):0;
      p.rechtop='vanzelf';p.turn=(p.turn+k+eigen)%4;p.ops=null;p.auto=undefined;p.velden=[];p.meld=null;p.veldKey='';p.herken='';p.checked=false;idCopyLoad();return;
    }
    // niet draaien (zelf gedraaid of bewerkt, eigen vlakken, pagina niet in beeld): opnieuw zoeken, dan leest de app gewoon. Eén keer.
    if(!p.draaiOver){p.draaiOver=true;p.veldKey='';p.herken='';p.velden=p.velden.filter(v=>v.zelf);if(p===idc.pages[idc.page])idCopyHerkenStart();return;}
  }
  const kan=ID_VELD();
  // waar de pagina met de gegevens ligt (uit de strook): de foto kan meer tonen, zoals een opengeklapt paspoort
  const pg=r.pagina,pr=pg&&[+pg.x,+pg.y,+pg.w,+pg.h];p.pagina=pr&&idCopyRechtOk(pr)?{rect:pr,soort:idCopySoort(pg.soort)}:null;
  const zelfVeld=new Set(p.velden.filter(v=>v.zelf).map(v=>v.veld)); // een veld dat Rene zelf verschoof gaat voor wat de app vindt
  for(const v of (r.velden||[]).slice(0,20)){const rect=[+v.x,+v.y,+v.w,+v.h];if(Object.prototype.hasOwnProperty.call(kan,v.veld)&&idCopyRechtOk(rect)&&!zelfVeld.has(v.veld))p.velden.push({veld:v.veld,rect,bron:'herkend',aan:idCopyAanStandaard(v.veld)});}
  if(!p.soort)p.soort=idCopySoort(r.soort);
  // welke kant volgens de app (een kaart met strook is de achterkant); wat Rene of Stamgegevens zegt gaat voor
  p.zijdeApp=(r.zijde==='back'||r.zijde==='front')&&idCopySoort(r.soort)===p.soort&&(ID_VOORSTEL[p.soort]||{})[r.zijde]?r.zijde:'';
  // voor Melden (idCopyMeldGegevens): wat de app vond, vóór Rene iets verschoof; alleen plekken, vaste namen en tellingen
  p.meld={verslag:r.verslag&&typeof r.verslag==='object'?r.verslag:null,tel:r.tel&&typeof r.tel==='object'?r.tel:null,gelezenSoort:idCopySoort(r.soort),gelezen:!!r.gelezen,fout:!!r.fout,draai:k||0,herkend:p.velden.filter(v=>v.bron==='herkend').map(v=>[v.veld,v.rect.slice()])};
  p.herken=r.fout?'fout':'klaar';p.terug=[];p.weer=[];idCopyGeschat(p);p.checked=false;
  if(p===idc.pages[idc.page]){idc.sel=null;idc.sleep=null;idCopyVeldenToon();idCopyPaint();idCopyControls();}
}
/** Wat op dit soort document staat en niet herkend is: een geschat vlak volgens de vaste indeling. */
function idCopyGeschat(p){
  p.velden=p.velden.filter(v=>v.bron!=='geschat'||v.zelf);if(!p.soort)return; // een vlak dat Rene zelf verschoof blijft
  const heeft=v=>p.velden.some(x=>x.veld===v);
  // een herkend veld vervangt het geschatte vlak alleen als het er grotendeels in ligt: anders blijft het geschatte staan (liever te veel zwart)
  const gedekt=(veld,g)=>p.velden.some(x=>{if(x.veld!==veld||x.bron!=='herkend')return false;const r=x.rect,bx=Math.max(0,Math.min(r[0]+r[2],g[0]+g[2])-Math.max(r[0],g[0])),by=Math.max(0,Math.min(r[1]+r[3],g[1]+g[3])-Math.max(r[1],g[1]));return bx*by>=r[2]*r[3]*.5;});
  // welke kant: uit Stamgegevens bekend, anders een achterkant als er een strook of QR-code staat en geen pasfoto
  const zijde=p.zijde||p.zijdeApp||(p.soort==='idkaart'&&(heeft('strook')||heeft('qr'))&&!heeft('pasfoto')?'back':'front');
  // de vaste indeling geldt voor de pagina met de gegevens; ligt die ergens in de foto, dan de vlakken daarheen
  let pg=p.pagina&&p.pagina.soort===p.soort&&(ID_VOORSTEL[p.soort]||{})[zijde]&&ID_VOORSTEL[p.soort][zijde].some(x=>x[0]==='strook')?p.pagina.rect:null;
  // Geen strook gevonden: dan de rand van het document op de foto (wens van Rene, 16-12-2026: de vlakken lagen naast de velden).
  // Een opengeklapt paspoort staat rechtop (hoger dan breed): de pagina met de gegevens is dan de onderste helft.
  let open=false;
  if(!pg&&p.doc){const d=p.doc,staand=d[3]*p.docH>d[2]*p.docW*1.05;if(p.soort==='paspoort'&&staand){pg=[d[0],d[1]+d[3]/2,d[2],d[3]/2];open=true;}else pg=d.slice();}
  const al=v=>p.velden.some(x=>x.veld===v&&x.zelf);
  const naar=r=>{if(!pg)return r.slice();const x=Math.min(1,pg[0]+r[0]*pg[2]),y=Math.min(1,pg[1]+r[1]*pg[3]);return [x,y,Math.min(1-x,r[2]*pg[2]),Math.min(1-y,r[3]*pg[3])];};
  // Raakt de gevonden pasfoto het geschatte vlak, dan is het één pasfoto: het gevonden vlak groeit tot beide (wens van Rene,
  // 17-12-2026: een rijbewijs kreeg ook een "Kleine pasfoto"). rect0 = wat de app vond, zodat opnieuw schatten niet blijft groeien.
  const raakt=(a,b)=>Math.min(a[0]+a[2],b[0]+b[2])>Math.max(a[0],b[0])&&Math.min(a[1]+a[3],b[1]+b[3])>Math.max(a[1],b[1]);
  for(const v of p.velden)if(v.rect0&&!v.zelf){v.rect=v.rect0;delete v.rect0;}
  for(const [veld,rect] of (ID_VOORSTEL[p.soort]||{})[zijde]||[]){
    const g=naar(rect);if(!idCopyRechtOk(g)||gedekt(veld,g)||al(veld))continue;
    const h=veld==='pasfoto'&&p.velden.find(x=>x.veld==='pasfoto'&&x.bron==='herkend'&&!x.zelf&&raakt(x.rect,g));
    if(h){const r=h.rect,x0=Math.min(r[0],g[0]),y0=Math.min(r[1],g[1]);if(!h.rect0)h.rect0=r;h.rect=[x0,y0,Math.max(r[0]+r[2],g[0]+g[2])-x0,Math.max(r[1]+r[3],g[1]+g[3])-y0];continue;}
    p.velden.push({veld,rect:g,bron:'geschat',aan:idCopyAanStandaard(veld)});
  }
  // een opengeklapt paspoort: boven de pagina met de gegevens ligt nog een pagina; de ontvanger heeft die zelden nodig
  if(pg&&p.soort==='paspoort'&&(open?pg[1]>.02:pg[1]>=ID_OPEN*pg[3])&&!al('anderepagina'))p.velden.push({veld:'anderepagina',rect:[0,0,1,pg[1]],bron:'geschat',aan:idCopyAanStandaard('anderepagina')});
}
/** Is er boven de pagina met de gegevens ruimte voor dit deel van nog zo'n pagina, dan telt een paspoort als opengeklapt. */
const ID_OPEN=.75;
/** De rand van het document op de foto (zoals Foto bewerken het zoekt), als deel van de foto; voor de geschatte vlakken. */
function idCopyDoc(p,key,src){
  p.doc=null;if(typeof fbDocHoeken!=='function')return;
  const img=new Image();img.onload=()=>{
    if(!idCopyZelfdeStand(p.veldKey,key))return;const sc=Math.min(1,240/Math.max(img.naturalWidth,img.naturalHeight)),w=Math.max(8,Math.round(img.naturalWidth*sc)),h=Math.max(8,Math.round(img.naturalHeight*sc));
    const c=document.createElement('canvas');c.width=w;c.height=h;const x=c.getContext('2d');x.drawImage(img,0,0,w,h);
    let q=null;try{q=fbDocHoeken(x.getImageData(0,0,w,h).data,w,h);}catch(e){q=null;}c.width=1;c.height=1;if(!q)return;
    const xs=q.map(a=>a[0]/w),ys=q.map(a=>a[1]/h),x0=Math.max(0,Math.min(...xs)),y0=Math.max(0,Math.min(...ys)),rect=[x0,y0,Math.min(1,Math.max(...xs))-x0,Math.min(1,Math.max(...ys))-y0];
    if(!idCopyRechtOk(rect)||rect[2]*rect[3]>.92||rect[2]*rect[3]<.15)return; // niets te zien, of de foto is het document al
    p.doc=rect;p.docW=img.naturalWidth;p.docH=img.naturalHeight;
    if(p.herken==='klaar'&&!(p.terug||[]).length&&!(p.pagina&&p.pagina.soort===p.soort)){idCopyGeschat(p);p.checked=false;if(p===idc.pages[idc.page]){idc.sel=null;idc.sleep=null;idCopyVeldenToon();idCopyPaint();idCopyControls();}}
  };img.src=src;
}
/** QR-code op de pagina (op een nieuwe identiteitskaart staat het burgerservicenummer erin). */
function idCopyQr(p,key,src){
  const zoek=()=>{const img=new Image();img.onload=()=>{
    if(!idCopyZelfdeStand(p.veldKey,key)||!window.jsQR)return;
    const c=document.createElement('canvas');c.width=img.naturalWidth;c.height=img.naturalHeight;const x=c.getContext('2d');x.drawImage(img,0,0);
    let code=null;try{code=jsQR(x.getImageData(0,0,c.width,c.height).data,c.width,c.height);}catch(e){code=null;}
    c.width=1;c.height=1;if(!code||!code.location)return;
    const l=code.location,xs=[l.topLeftCorner,l.topRightCorner,l.bottomRightCorner,l.bottomLeftCorner].map(q=>q.x/img.naturalWidth),ys=[l.topLeftCorner,l.topRightCorner,l.bottomRightCorner,l.bottomLeftCorner].map(q=>q.y/img.naturalHeight);
    const m=.02,x0=Math.max(0,Math.min(...xs)-m),y0=Math.max(0,Math.min(...ys)-m),x1=Math.min(1,Math.max(...xs)+m),y1=Math.min(1,Math.max(...ys)+m),rect=[x0,y0,x1-x0,y1-y0];
    if(!idCopyRechtOk(rect)||p.velden.some(v=>v.veld==='qr'&&v.bron==='herkend'))return;
    if(p.herken==='klaar')idCopyOnthoud(p); // ongedaan te maken als Rene al iets veranderde
    p.velden=p.velden.filter(v=>v.veld!=='qr');p.velden.push({veld:'qr',rect,bron:'herkend',aan:true});p.checked=false;
    if(p.herken==='klaar'&&!(p.terug||[]).length)idCopyGeschat(p);
    if(p===idc.pages[idc.page]){idc.sel=null;idc.sleep=null;idCopyVeldenToon();idCopyPaint();idCopyControls();}
  };img.src=src;};
  if(window.jsQR)zoek();else{const s=document.createElement('script');s.src='vendor/jsQR.js';s.onload=zoek;s.onerror=()=>{};document.head.appendChild(s);}
}
/** Elk veld een eigen naam (wens van Rene, 17-12-2026: twee keer Pasfoto). Twee pasfoto's: de grootste is de pasfoto, de
 * kleinere de kleine pasfoto (een rijbewijs of ID-kaart heeft er twee); verder een nummer erachter. */
function idCopyVeldNaam(p,i){
  const kan=ID_VELD(),v=p&&p.velden[i];if(!v)return '';const zelfde=p.velden.filter(x=>x.veld===v.veld);if(zelfde.length<2)return kan[v.veld].naam;
  const op=zelfde.slice().sort((a,b)=>b.rect[2]*b.rect[3]-a.rect[2]*a.rect[3]||a.rect[1]-b.rect[1]||a.rect[0]-b.rect[0]),n=op.indexOf(v)+1;
  // alleen een identiteitskaart en een paspoort hebben een kleine tweede pasfoto; bij een ander document gewoon een nummer
  if(v.veld==='pasfoto'&&n===1)return kan.pasfoto.naam;
  if(v.veld==='pasfoto'&&(p.soort==='idkaart'||p.soort==='paspoort'))return zelfde.length===2?t('Kleine pasfoto'):t('Kleine pasfoto {n}',{n:n-1});
  return t('{veld} {n}',{veld:kan[v.veld].naam,n});
}
/** De naam van het veld in het zwarte vlak (alleen in het voorbeeld). */
function idCopyPaintNamen(ctx,c,p){
  const kan=ID_VELD();ctx.save();ctx.fillStyle='#ffffff';ctx.textAlign='center';ctx.textBaseline='middle';
  for(const v of (p.velden||[]).filter(v=>v.aan)){
    const w=v.rect[2]*c.width,h=v.rect[3]*c.height,naam=idCopyVeldNaam(p,p.velden.indexOf(v));let size=Math.min(h*.5,c.width*.035);ctx.font='bold '+size+'px sans-serif';
    const breed=ctx.measureText(naam).width;if(breed>w*.92)size*=w*.92/breed;if(size<7)continue;
    ctx.font='bold '+size+'px sans-serif';ctx.fillText(naam,v.rect[0]*c.width+w/2,v.rect[1]*c.height+h/2);
  }
  ctx.restore();
}
/* Kort (wens van Rene, 17-12-2026: gebruiksvriendelijker); de uitleg van moet en kan weg staat in "Wat moet weg?". */
function idCopyVeldTekst(v,moet){
  if(v.bron==='herkend')return moet?t('Moet weg · herkend'):t('Kan weg · herkend');
  return moet?t('Moet weg · plek geschat, controleer'):t('Kan weg · plek geschat, controleer');
}
/** De lijst velden van deze pagina, met per veld een schakelaar. */
function idCopyVeldenToon(){
  const el=$('#id-velden'),st=$('#id-velden-status'),p=idc.pages[idc.page];if(!el)return;
  el.textContent='';
  if(!p){st.textContent='';return;}
  if(p.herken==='bezig'){uiWachtTekst(st,t('Velden zoeken op deze pagina…'));return;}
  const kan=ID_VELD(),blok=idc.busy||idc.loading;
  p.velden.forEach((v,i)=>{
    const rij=document.createElement('label');rij.className='chk idveld';
    const sw=document.createElement('input');sw.type='checkbox';sw.className='switch';sw.setAttribute('role','switch');sw.checked=!!v.aan;sw.disabled=blok;sw.dataset.veld=v.veld;sw.onchange=()=>{idCopyVeld(i,sw.checked);wijs.disabled=!sw.checked||idc.busy||idc.loading;};
    const tekst=document.createElement('span'),b=document.createElement('b'),k=document.createElement('small');b.textContent=idCopyVeldNaam(p,i);k.textContent=idCopyVeldTekst(v,kan[v.veld].moet);
    tekst.append(b,k);rij.append(sw,tekst);
    const wijs=document.createElement('button');wijs.type='button';wijs.className='mini idveld-wijs';wijs.textContent=t('Aanwijzen');wijs.disabled=blok||!v.aan;
    wijs.setAttribute('aria-label',t('{veld} aanwijzen op de foto',{veld:idCopyVeldNaam(p,i)}));wijs.onclick=e=>{e.preventDefault();idCopyWijs(i);};
    const regel=document.createElement('div');regel.className='idveld-regel';regel.append(rij,wijs);el.append(regel);
  });
  // wat weg moet en hier niet gevonden is: zeg het, zodat Rene zelf kijkt
  const mist=[['bsn',t('Burgerservicenummer niet gevonden. Staat het er wel, kies dan Vlak tekenen en sleep erover.')],['strook',t('Machineleesbare strook niet gevonden. Staat hij er wel (onderaan), kies dan Vlak tekenen en sleep erover.')]];
  for(const [veld,zin] of mist)if(!p.velden.some(v=>v.veld===veld)){const n=document.createElement('p');n.className='note idveld-mist';n.dataset.veld=veld;n.textContent=zin;el.append(n);}
  if(p.rechtop==='vanzelf'){const n=document.createElement('p');n.className='note idveld-recht';n.textContent=t('De pagina is vanzelf rechtop gezet. Klopt dat niet, tik dan op Draaien.');el.prepend(n);}
  if(p.velden.some(v=>v.veld==='anderepagina')){const n=document.createElement('p');n.className='note idveld-open';n.textContent=t('Dit lijkt een opengeklapt paspoort: twee pagina\'s. De bovenste pagina is afgeschermd; zet dat uit als de ontvanger hem nodig heeft.');el.prepend(n);}
  const herkend=p.velden.filter(v=>v.bron==='herkend').length,geschat=p.velden.length-herkend;
  st.textContent=!p.velden.length?(idCopyKanHerkennen()?t('Geen velden herkend. Kies het soort document voor een voorstel, of sleep zelf vlakken over wat weg moet.'):t('Kies het soort document voor een voorstel, of sleep zelf vlakken over wat weg moet.'))
    :geschat?t('{n} herkend, {m} geschat: controleer vooral de geschatte vlakken.',{n:herkend,m:geschat})
    :tn(herkend,'Eén veld herkend en zwart gemaakt.','{n} velden herkend en zwart gemaakt.');
}
/** Een veld uit de lijst op de foto kiezen, zodat Rene het meteen kan verschuiven. */
function idCopyWijs(i){
  const p=idc.pages[idc.page];if(!p||!p.velden[i]||!p.velden[i].aan||idc.busy||idc.loading)return;
  idCopyModus('schuif');if(!idCopyToontNu('vlakken'))idc.toon=null,idCopyToonKnoppen();idc.sel={soort:'veld',i};idCopyPaint();idCopyKeuzeToon();idCopyControls();const f=$('#id-foto');if(f&&f.scrollIntoView)f.scrollIntoView({block:'start',behavior:'smooth'});
  // vergroot: het vlak in beeld schuiven
  const sc=$('#id-scroll'),pa=$('#id-paper'),r=p.velden[i].rect;if(sc&&pa&&idc.bz.zoom>1.001){sc.scrollLeft=Math.max(0,(r[0]+r[2]/2)*pa.offsetWidth-sc.clientWidth/2);sc.scrollTop=Math.max(0,(r[1]+r[3]/2)*pa.offsetHeight-sc.clientHeight/2);}
  const weg=$('#id-keuze-weg');if(weg)weg.focus({preventScroll:true});
}
function idCopyVeld(i,aan){
  const p=idc.pages[idc.page];if(!p||!p.velden[i]||idc.busy||idc.loading){idCopyVeldenToon();return;}
  idCopyOnthoud(p);p.velden[i].aan=!!aan;p.checked=false;idc.sel=null;idCopyPaint();idCopyControls();
}
/** Het soort document zelf kiezen: geschatte vlakken voor wat niet herkend is. */
function idCopyVoorstelKiezen(){
  if(idc.busy||idc.loading||!idc.meta)return;
  const zet=(soort,zijde)=>{const p=idc.pages[idc.page];idCopyOnthoud(p);if(p.soort!==soort||p.zijde!==zijde)p.velden=p.velden.filter(v=>!(v.zelf&&v.bron==='geschat'));p.soort=soort;p.zijde=zijde;idCopyGeschat(p);p.checked=false;idCopyVeldenToon();idCopyPaint();idCopyControls();$('#id-status').textContent=t('Voorstel geplaatst. Controleer of de vlakken precies goed liggen.');};
  openSheet(t('Soort document'),t('Ligt de foto recht en zie je alleen het document? Dan passen de geschatte vlakken het best.'),[
    [t('Paspoort (fotopagina)'),()=>zet('paspoort','front')],[t('ID-kaart, voorkant'),()=>zet('idkaart','front')],[t('ID-kaart, achterkant'),()=>zet('idkaart','back')],[t('Rijbewijs, voorkant'),()=>zet('rijbewijs','front')]]);
}

window.onIdCopyCleanup=function(r){if(r.error)toast(t(r.error));};

function idCopyHasWork(){return idc.busy||idc.loading||idc.pages.length>0;}
window.addEventListener('pagehide',()=>{if(idc.session)idCopyLeave();});
