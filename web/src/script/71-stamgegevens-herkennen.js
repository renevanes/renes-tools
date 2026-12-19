/* ID-gegevens herkennen uit een foto: MRZ en genummerde rijbewijsvelden worden op de telefoon gelezen, de foto gaat nergens
 * heen. De foto blijft als bijlage (voor- of achterzijde) bij het document, versleuteld, en is daar te verwijderen; vanaf
 * een bewaarde foto kan opnieuw herkend worden. Het resultaat is een voorstel: Rene vinkt aan wat hij overneemt. */
const cmh={data:null,current:null,reveal:false,photoBusy:false,epoch:0,back:null,scanEpoch:0,scanBusy:false,hulp:null};
const CMH_DOC=['documentsoort','document','geldig','afgifte','afgegevenDoor','categorieen','uitgifteland'],CMH_PERSON=['naam','voornamen','geboortedatum','geslacht','nationaliteit','bsn'];
/* Document toevoegen vanuit een bestand: de soort bepaalt welke kant eerst (ID-kaart: achterkant met de strook; paspoort en rijbewijs: voorkant). */
function cmhScanPick(person,soort=''){
  if(!cmOpen()||!person||cm.mutating||cm.edit&&cm.dirty){cmNote(t('Sla je wijzigingen eerst op.'));return;}
  if(cmi.photoRequest||typeof Android.masterScanPick!=='function')return;
  cmBron(t('Foto of document kiezen'),'document',()=>{cmh.scanning=true;cmi.photoRequest=cmRequest('masterScanPick',[person,soort],()=>{},false,()=>cmiPhotoCancel());});
}
/* Een bestand kiezen voor Stamgegevens: dezelfde keuze als overal (Bron: kluis, Gemaakt, telefoon). Uit de kluis: het
 * ontgrendelen daarvan zet Stamgegevens niet op slot (masterBuiten). Ging Stamgegevens intussen dicht: niets klaar laten staan. */
/* Een kaartfoto ook uit een document: alleen als de app dat kan (de interface komt eerder op de telefoon dan een nieuwe app) */
function cmKaartSoort(){return typeof Android.masterKaartDocument==='function'?'document':'beeld';}
function cmBron(titel,soort,start){
  bronKies({titel,soort,kiezer:'stamgegevens',zonder:['factuur'],voorKluis:()=>{if(cmOpen())Android.masterBuiten(cm.token,'kluis');},
    bestand:()=>{if(!cmOpen()||cmi.photoRequest){try{Android.bronVolgende('','');}catch(e){}if(!cmOpen())toast(t('Ontgrendel de stamgegevens opnieuw'));return;}start();}});
}
function cmhPendingText(){
  $('#cmi-photo-pending-text').textContent=cmh.scanning?t('Een bestand is gekozen. Na ontgrendelen zoekt de app daarin naar de gegevens van het ID-bewijs.'):t('Een kaartfoto is gekozen. Na ontgrendelen wordt hij bij het document opgeslagen. Je vorige bewerking is bij het verlaten van de app gewist.');
}
const cmhPicked=window.onMasterPhotoPicked;window.onMasterPhotoPicked=function(r){
  // Binnen 2 minuten terug uit de kiezer en nog ontgrendeld: geen kaart "Na ontgrendelen…", de foto wordt meteen verwerkt.
  if(r&&r.request===cmi.photoRequest&&r.picked&&r.direct&&cmOpen()){cmh.photoBusy=true;cmBusy(true);cmNote(cmh.scanning?t('Bestand verwerken…'):t('Foto verwerken…'));cmhWacht(cmh.scanning?t('Document verwerken'):t('Kaartfoto verwerken'),t('Bestand lezen…'));return;}
  cmhPendingText();cmhPicked(r);
};
window.onMasterPhotoDone=function(r){
  if(!r||!r.photo||!cmi.photoRequest||r.request!==cmi.photoRequest)return;
  const scan=cmh.scanning;
  // Intussen op slot of opnieuw ontgrendeld: de foto is weg; niet blijven wachten (anders reageren de fotoknoppen niet meer).
  if(r.token!==cm.token||!cmOpen()){cmhPhotoReady();cmiPhotoCancel();if(cmOpen()){const m=scan?t('Het bestand is niet verwerkt. Kies het opnieuw.'):t('De foto is niet verwerkt. Kies hem opnieuw.');cmNote(m);if(scan)cmhFout(m);}return;}
  if(r.photo.reviewId){cmhPhotoReady();cmhKeuze(r.photo);return;}
  if(r.photo.error)cmhPhotoReady();
  cmiPhotoAfterUnlock(r.photo);if(!r.photo.error)cmListLoad(undefined,cmhPhotoReady);
};
/* Melding met alleen OK: niet herkend of niet te openen. De gekozen soort en persoon blijven staan; opnieuw kiezen kan meteen. */
function cmhFout(text){
  openModal(t('Document niet toegevoegd'),text,null,'OK',()=>{});
  $('#modal-cancel').style.display='none';dialogFocus.sync($('#modal-ok'));
}
function cmhPhotoReady(){cmh.photoBusy=false;cmBusy(false);cmhWachtDicht();}
/* Een document of de gekozen foto's verwerken duurt even: een venster met wat er gebeurt en een balk (de stappen komen van Java
 * via onVoortgang, soort kaartfoto), met Annuleren. Zolang dit open is geen balk onderin. */
function cmhWacht(titel,tekst){
  if(cmhWachtBij()){$('#modal-title').textContent=titel;uiWacht($('#cmh-wacht'),tekst);return;}
  // Het gedeelde venster: Annuleren, terug en buiten tikken lopen allemaal via closeModal → opruimen. Annuleren met de hand
  // breekt het werk af; ging Stamgegevens vanzelf op slot, dan gaat het werk door (bewaard na ontgrendelen).
  openModal(titel,'',null,'OK',()=>{
    const open=cmh.wacht;cmhWachtWeg();
    if(open&&cmOpen()&&cmi.photoRequest){cmhPhotoReady();cmiPhotoCancel();cmNote(t('Geannuleerd'));}
  });
  $('#modal-ok').style.display='none';$('#cmh-keuze').hidden=true;cmh.wacht=true;
  uiWacht($('#cmh-wacht'),tekst);dialogFocus.sync($('#modal-cancel'));
}
/* Opent iets anders het gedeelde venster, dan is het wachten van Stamgegevens daar weg (kern: openModal meldt 'venster'). */
kernHaak('venster', () => { const w = $('#cmh-wacht'); if (w && !w.hidden) uiWacht(w, ''); });
function cmhWachtWeg(){cmh.wacht=false;uiWacht($('#cmh-wacht'),'');$('#modal-ok').style.display='';}
// Nam een ander venster het gedeelde venster over (openModal haalt de balk weg), dan dat venster laten staan
function cmhWachtBij(){return cmh.wacht&&!$('#cmh-wacht').hidden&&$('#modal').classList.contains('on');}
function cmhWachtDicht(){if(!cmh.wacht)return;const bij=cmhWachtBij();cmh.wacht=false;if(bij)closeModal(null);}
uiVgEigen.kaartfoto=r=>{
  if(!cmhWachtBij())return false;
  if(r.klaar)return true;
  const deel=r.totaal>0&&r.stap!=='verwerken'&&r.stap!=='omzetten'?Math.min(1,r.gedaan/r.totaal):undefined;
  uiWacht($('#cmh-wacht'),uiVgStand(r)||t('Verwerken…'),deel);return true;
};
/* Op slot terwijl een gekozen foto of document nog verwerkt wordt (scherm uit, app uit beeld): het verwerken gaat in Java
 * door en wordt na ontgrendelen bewaard. Hier alleen laten zien dat het wacht (de kaart; het slotscherm toont dezelfde tekst). */
const cmhLocked=window.onMasterLocked;window.onMasterLocked=function(generation){
  if(cmi.photoRequest&&cmh.photoBusy){
    cmhPhotoReady();
    $('#cmi-photo-pending-text').textContent=cmh.scanning?t('Het bestand wordt nog verwerkt, ook met het scherm uit. Na ontgrendelen worden de gegevens van het ID-bewijs bewaard.'):t('De kaartfoto wordt nog verwerkt, ook met het scherm uit. Na ontgrendelen wordt hij bij het document opgeslagen.');
    $('#cmi-photo-pending').hidden=false;
  }
  cmhLocked(generation);
};
const cmhCancel=cmiPhotoCancel;cmiPhotoCancel=function(){
  const keuze=$('#cmh-keuze');
  if(!keuze.hidden){keuze.hidden=true;keuze.replaceChildren();if($('#modal').classList.contains('on'))closeModal(null);}
  cmh.scanning=false;if(!cmh.photoBusy)cmBusy(false);cmhCancel();};
/* Een document met meer foto's (eerst omgezet naar losse foto's, zoals Foto's uit PDF): Rene ziet ze en kiest de foto van
 * het ID-bewijs, of twee (voor- en achterkant). Pas daarna herkent Java de gegevens, alleen op wat gekozen is. */
function cmhKeuze(photo){
  const ok=f=>typeof f?.src==='string'&&f.src.length<=400000&&/^data:image\/jpeg;base64,[A-Za-z0-9+/=]+$/.test(f.src);
  const fotos=Array.isArray(photo.fotos)?photo.fotos:[];
  // Uit een document voor de voor- of achterkant van een bestaand document: één foto; anders één of twee (voor en achter)
  const zijde=photo.zijde==='front'||photo.zijde==='back'?photo.zijde:'scan',max=zijde==='scan'?2:1;
  if(!cmOpen()||typeof photo.reviewId!=='string'||fotos.length<1||!fotos.every(ok)){cmiPhotoCancel();return;}
  cmi.photoRequest='';cmh.scanning=false;$('#cmi-photo-pending').hidden=true;
  const box=$('#cmh-keuze'),gekozen=[];box.replaceChildren();
  // Een hele pagina kan meer bevatten dan het ID-bewijs: zichtbaar zeggen (het gaat om een veilige keuze)
  if(fotos.some(f=>f.heel)){const w=document.createElement('p');w.className='hint';w.id='cmh-keuze-heel';w.textContent=t('Een hele pagina kan meer bevatten dan het ID-bewijs, zoals gegevens van iemand anders. Kies dan liever een losse foto.');box.append(w);}
  if(photo.info?.afgekapt===true){const w=document.createElement('p');w.className='hint';w.id='cmh-keuze-meer';w.textContent=tn(fotos.length,'Er staan meer foto’s in het document; alleen de eerste is te kiezen. Staat het ID-bewijs er niet bij, kies dan een kleiner document of een foto.','Er staan meer foto’s in het document; alleen de eerste {n} zijn te kiezen. Staat het ID-bewijs er niet bij, kies dan een kleiner document of een foto.');box.append(w);}
  const raster=document.createElement('div');raster.className='cmh-raster';box.append(raster);
  const knoppen=fotos.map((f,i)=>{
    const b=document.createElement('button');b.type='button';b.className='cmh-foto';
    const img=document.createElement('img');img.src=f.src;img.alt='';
    const naam=document.createElement('span');naam.textContent=f.heel?t('Pagina {n}',{n:f.pagina}):f.pagina>0?t('Foto {n} · pagina {p}',{n:i+1,p:f.pagina}):t('Foto {n}',{n:i+1});
    const tag=document.createElement('b');tag.className='cmh-tag';
    b.append(img,naam,tag);
    b.addEventListener('click',()=>{const k=gekozen.indexOf(i);if(k>=0)gekozen.splice(k,1);else{gekozen.push(i);if(gekozen.length>max)gekozen.shift();}teken();});
    raster.append(b);return b;
  });
  // Twee gekozen: de eerste is de voorkant, de tweede de achterkant (zichtbaar op de foto), om te wisselen met de knop
  const vast=zijde==='scan'&&typeof Android.masterPhotoSwap==='function';
  const wissel=document.createElement('button');wissel.type='button';wissel.className='mini';wissel.id='cmh-keuze-wissel';wissel.textContent=t('Voor- en achterkant wisselen');
  wissel.addEventListener('click',()=>{gekozen.reverse();teken();});if(vast)box.append(wissel);
  const teken=()=>{
    knoppen.forEach((b,i)=>{const k=gekozen.indexOf(i);b.setAttribute('aria-pressed',k>=0?'true':'false');
      b.querySelector('.cmh-tag').textContent=k<0?'':vast&&gekozen.length===2?(k===0?t('Voorkant'):t('Achterkant')):t('Gekozen');});
    wissel.hidden=!(vast&&gekozen.length===2);
  };
  const clear=()=>{box.hidden=true;box.replaceChildren();};
  if(fotos.length===1)gekozen.push(0); // één foto: al gekozen, je ziet hem en bevestigt
  const vraag=()=>askConfirm(zijde==='front'?t('Kies de foto van de voorkant'):zijde==='back'?t('Kies de foto van de achterkant'):t('Kies de foto van het ID-bewijs'),
    zijde!=='scan'?(fotos.length===1?t('In het document staat één foto. Wil je deze bewaren?'):t('In het document staan {n} foto\'s. Tik op de foto die je wilt bewaren.',{n:fotos.length}))
    :fotos.length===1?t('In het document staat één foto. Is dit het ID-bewijs? Daarna herkent de app de gegevens.')
    :vast?t('In het document staan {n} foto\'s. Tik op de foto van het ID-bewijs, of tik eerst op de voorkant en dan op de achterkant. Daarna herkent de app de gegevens.',{n:fotos.length})
    :t('In het document staan {n} foto\'s. Tik op de foto van het ID-bewijs, of op twee foto\'s voor de voor- en achterkant. Daarna herkent de app de gegevens.',{n:fotos.length}),
    t('Gebruiken'),()=>{
      if(!gekozen.length){cmNote(t('Kies eerst een foto.'));setTimeout(vraag,0);return;}
      clear();
      if(!cmOpen()){cmiPhotoCancel();return;}
      cmBusy(true);cmh.photoBusy=true;cmNote(t('Foto verwerken…'));cmhWacht(t('Gegevens herkennen'),t('Gegevens herkennen…'));
      // Zoals bij een gekozen foto: gaat de telefoon intussen op slot, dan zegt het scherm dat het daarna bewaard wordt
      cmh.scanning=zijde==='scan';cmi.photoRequest=cmRequest('masterScanChoose',[photo.reviewId,JSON.stringify(vast&&gekozen.length===2?{fotos:gekozen,vast:true}:gekozen)],out=>{
        cmhPhotoReady();cmiPhotoAfterUnlock(out);cmListLoad();if(out&&out.error)cmhFout(t(out.error));
      },false,()=>{cmhPhotoReady();cmiPhotoCancel();});
    },()=>{clear();cmiPhotoCancel();});
  box.hidden=false;teken();vraag();
}
const cmhAfterUnlock=cmiPhotoAfterUnlock;cmiPhotoAfterUnlock=function(photo){
  if(photo?.reviewId){cmhKeuze(photo);return;}
  // Een document zoeken duurt even; een fout alleen in de statusregel bovenaan valt dan niet op (ook na opnieuw ontgrendelen).
  const scanFout=cmh.scanning&&photo?.error;
  cmh.data=null;cmh.back=null;cmh.hulp=null;
  if(photo&&!photo.error&&photo.saved){
    if(photo.herkend)cmh.data={doc:photo.id,fields:cmhLanden(photo.herkend)};
    // Niets gevonden bij "Foto herkennen" (of een rijbewijs dat niet te lezen was): de hulp op het tabblad Foto's.
    // Een gewone kaartfoto (bijv. de voorkant van een ID-kaart, zonder strook) geeft geen melding.
    else if(photo.diag&&(photo.scan||photo.diag.rijbewijs))cmh.hulp={doc:photo.id,diag:photo.diag};
    // Uit "Document toevoegen" met een foto: een nieuw document; na nakijken naar het documentkaartje.
    if(photo.scan)cmh.back={id:photo.person,photoSaved:photo.photoSaved!==false,bothSides:photo.bothSides===true};
  }
  cmhAfterUnlock(photo);
  if(scanFout&&cmOpen())cmhFout(t(photo.error));
};
const cmhAfterList=cmiAfterList;cmiAfterList=function(){
  const id=cmi.reopen,b=cmh.back;
  if(id&&(cmh.data?.doc===id||b||cmh.photoBusy)){
    cmi.reopen='';cmh.back=null;
    const note=b?.bothSides?t('Voor- en achterkant zijn bewaard. Controleer de gevonden gegevens en kies wat je bewaart.'):b?(cmh.data?(b.photoSaved?t('De foto is bewaard. Controleer de gevonden gegevens en kies wat je bewaart.'):t('Gegevens uit de PDF gevonden. Controleer ze en kies wat je bewaart.')):t('De foto is bewaard, maar er zijn geen gegevens herkend. Vul zelf in of kies een scherpere foto.')):cmh.data?t('Controleer de gevonden gegevens en kies wat je bewaart.'):cmh.hulp?t('Kaartfoto opgeslagen, maar er zijn geen gegevens herkend. Hieronder staat wat je kunt proberen.'):t('Kaartfoto opgeslagen.');
    // Gevonden gegevens: nakijken in het blok Document; niets gevonden: de hulp bij Foto's; anders het documentkaartje.
    if(!cmh.data&&!cmh.hulp){if(cmh.photoBusy)cmhPhotoReady();cmKaartOpen(id,true,note);return;}
    cmEdit(id,cmh.data?'document':'fotos',null,note,cmh.photoBusy?cmhPhotoReady:null);return;
  }
  cmhAfterList();
};
/* Opnieuw herkennen vanaf de bewaarde kaartfoto's (eerst de achterzijde: daar staat de strook van een ID-kaart), zonder de
 * app te verlaten en dus zonder opnieuw te ontgrendelen. */
function cmhPhotoScan(grondig){
  grondig=grondig===true&&typeof Android.masterPhotoRescan==='function';
  const r=cm.edit;if(!cmOpen()||!r?.id||r.type!=='identiteit'||cm.mutating||typeof Android.masterPhotoScan!=='function')return;
  if(cm.dirty){cmNote(t('Sla je wijzigingen eerst op.'));return;}
  const sides=(r.fields.documentsoort==='rijbewijs'||!r.fields.documentsoort?['front','back']:['back','front']).filter(x=>r.images?.[x]);if(!sides.length||cmh.scanBusy)return;
  const epoch=++cmh.scanEpoch,revision=r.revision;cmh.scanBusy=true;cmNote(grondig?t('Grondig zoeken… dit kan een paar minuten duren.'):t('Gegevens herkennen…'));cmhScanButton();cmhHulpRender();
  const done=note=>{if(epoch!==cmh.scanEpoch)return;cmh.scanBusy=false;cmhScanButton();cmhHulpRender();if(note)cmNote(note);};
  let diag=null;
  const next=()=>{
    const side=sides.shift();
    if(!side){
      // Niets gevonden: wat er misging en wat je kunt doen, op het tabblad Foto's.
      cmh.hulp={doc:r.id,diag:diag||{},grondig};cmTab('fotos');done(t('Geen gegevens herkend. Hieronder staat wat je kunt proberen.'));
      setTimeout(()=>{const h=$('#cmh-hulp');if(!h.hidden)h.scrollIntoView({block:'start'});},50);return;
    }
    const call=grondig?['masterPhotoRescan',[r.id,r.revision,side,true]]:['masterPhotoScan',[r.id,r.revision,side]];
    cmRequest(call[0],call[1],out=>{
      if(epoch!==cmh.scanEpoch)return;if(cm.edit!==r){done('');return;}if(cm.dirty||r.revision!==revision){done(t('Sla je wijzigingen eerst op.'));return;}
      if(out.diag&&(!diag||(out.diag.regels||0)>(diag.regels||0)||out.diag.rijbewijs&&!diag.rijbewijs))diag=out.diag;
      if(!out.herkend){next();return;}
      cmh.hulp=null;cmh.data={doc:r.id,fields:cmhLanden(out.herkend),grondig};
      done(t('Controleer de gevonden gegevens en kies wat je bewaart.'));cmhShow();cmTab('document');
      setTimeout(()=>{const p=$('#cmh-panel');if(!p.hidden)p.scrollIntoView({block:'start'});},50);
    },false,()=>done(''));
  };
  next();
}
function cmhScanButton(){
  const r=cm.edit,b=$('#cmh-photo-scan');b.hidden=typeof Android.masterPhotoScan!=='function';b.disabled=cmh.scanBusy||!r||r.type!=='identiteit'||!r.images?.front&&!r.images?.back;
  // Tijdens herkennen geen andere foto kiezen (die zou op het lezen moeten wachten).
  for(const x of document.querySelectorAll('#cmi-photos .cmi-sides button,#cmh-mist-acts button')){
    if(cmh.scanBusy){if(!x.disabled){x.disabled=true;x.dataset.cmhBusy='1';}}
    else if(x.dataset.cmhBusy){x.disabled=false;delete x.dataset.cmhBusy;}
  }
}
/* Hulp als herkennen niet lukt: wat er gebeurde (geen tekst, wel tekst maar geen document, rijbewijs zonder leesbare velden),
 * tips die bij de foto passen, en opnieuw proberen, grondiger proberen, een andere foto of zelf invullen. */
function cmhHulpRender(){
  const box=$('#cmh-hulp'),r=cm.edit,h=cmh.hulp;
  if(!h||!r||r.id!==h.doc||r.type!=='identiteit'){box.hidden=true;return;}
  const d=h.diag||{},tips=[];
  $('#cmh-hulp-kop').textContent=t('Herkennen lukte niet');
  $('#cmh-hulp-tekst').textContent=d.ocr===false?t('De tekstherkenning kon niet starten. Probeer het opnieuw; helpt dat niet, start de app dan opnieuw.'):!d.regels?t('Er is geen leesbare tekst op de foto gevonden.'):d.rijbewijs?t('Het rijbewijs is herkend, maar het nummer en de datums konden niet gelezen worden.'):t('Er is wel tekst gelezen, maar geen rijbewijs, ID-kaart of paspoort herkend.');
  if(d.onscherp)tips.push(t('De foto lijkt onscherp: houd de telefoon stil en tik op de kaart om scherp te stellen.'));
  if(d.donker)tips.push(t('De foto is donker: zorg voor meer licht, zonder flits.'));
  if(d.glans)tips.push(t('Er lijkt schittering op de kaart: fotografeer zonder flits en kantel de kaart een beetje.'));
  if(d.rijbewijs&&!d.onderregel)tips.push(t('Staat er op je rijbewijs een regel die begint met D1NLD? Zorg dat die helemaal op de foto staat: daarin staat het nummer met een controlecijfer.'));
  if(!d.regels||!d.rijbewijs&&r.fields.documentsoort==='rijbewijs')tips.push(t('Kies de voorkant van het rijbewijs, recht van boven gefotografeerd.'));
  if(d.tijd)tips.push(t('Het zoeken duurde te lang en is gestopt. Een kleinere, scherpe foto van alleen de kaart gaat sneller.'));
  if(!h.grondig&&typeof Android.masterPhotoRescan==='function')tips.push(t('Probeer Grondiger proberen: dat bewerkt de foto op meer manieren.'));
  $('#cmh-hulp-tips').replaceChildren(...tips.map(x=>cmEl('li',x)));
  const busy=cmh.scanBusy||cm.mutating;
  for(const id of ['#cmh-hulp-opnieuw','#cmh-hulp-grondig','#cmh-hulp-foto'])$(id).disabled=busy;
  $('#cmh-hulp-grondig').hidden=typeof Android.masterPhotoRescan!=='function';
  box.hidden=false;
}
/* Welke velden van een rijbewijs (gelezen uit de tekst) niet gevonden zijn: kort onder de voorstellen, met dezelfde knoppen. */
const CMH_RIJBEWIJS=['document','geldig','afgifte','naam','voornamen','geboortedatum'];
function cmhMist(){
  const d=cmh.data,el=$('#cmh-mist'),acts=$('#cmh-mist-acts');
  const now={...(cmh.current?.fields||{}),...(cm.edit?.fields||{})};
  const mist=d&&d.fields.bron==='tekst'?CMH_RIJBEWIJS.filter(k=>!(d.fields.document||{})[k]&&!(d.fields.persoon||{})[k]&&!now[k]):[];
  el.hidden=acts.hidden=!mist.length;
  el.textContent=mist.length?t('Niet gevonden: {velden}. Probeer het grondiger of met een andere foto, of vul ze zelf in.',{velden:mist.map(k=>t(CM_FIELDS[k]||k).toLowerCase()).join(', ')}):'';
  acts.querySelector('button').hidden=!!d?.grondig||typeof Android.masterPhotoRescan!=='function';
}
/* Een nieuwe foto voor de zijde waar de gegevens staan (rijbewijs en onbekend: voorkant; ID-kaart: achterkant). */
function cmhOtherPhoto(){
  const r=cm.edit;if(!r||r.type!=='identiteit')return;
  const soort=r.fields.documentsoort;cmiPhotoPick(soort&&soort!=='rijbewijs'&&soort!=='paspoort'?'back':'front');
}
function cmhSelf(){cmh.hulp=null;cmhHulpRender();cmTab('document');setTimeout(()=>{const f=$('#cm-field-document');if(f)f.focus();},50);}
const cmhPhotoButtons=cmiEditor;cmiEditor=function(){cmhPhotoButtons();cmhScanButton();};
/* Voorstellen tonen bij het document waar de herkenning bij hoort (nieuw uit een foto, of de zojuist bewaarde kaartfoto). */
const cmhEditor=cmEditor;cmEditor=function(tab){
  cmhEditor(tab);
  const r=cm.edit;
  const d=cmh.data;$('#cmh-panel').hidden=true;$('#cmh-list').replaceChildren();cmhReviewState();
  if(d&&r&&r.type==='identiteit'&&r.id===d.doc)cmhShow();
  cmhHulpRender();
};
function cmhPersonId(){return cm.edit?.fields?.persoon||'';}
function cmhShow(){
  const epoch=++cmh.epoch,person=cmhPersonId(),record=cm.edit;cmh.current=null;cmh.reveal=false;
  const draw=()=>{if(epoch!==cmh.epoch||cm.edit!==record)return;if(cm.dirty){cmhDismiss();cmNote(t('Sla je wijzigingen eerst op.'));return;}cmhRender();};
  if(!person){draw();return;}
  cmRequest('masterRead',[person,'masterdata',''],r=>{if(epoch!==cmh.epoch)return;cmh.current=r.record;draw();},false,()=>draw());
}
/* Herkende landen en nationaliteiten zoals in de keuzelijst: de strook geeft bij een minder bekend land de code (SYR, XXA). */
function cmhLanden(fields){
  const norm=(o,key,soort)=>{const v=o?.[key];if(!v)return;if(soort==='nationaliteit'&&/^XXA$/i.test(v)){o[key]=LN_STAATLOOS;return;}const r=lnVind(v),w=lnWaarde(r,soort);if(w)o[key]=w;};
  norm(fields?.document,'uitgifteland','land');norm(fields?.persoon,'nationaliteit','nationaliteit');return fields;
}
function cmhValue(key,value){
  if(!value)return '';
  if(CMI_LAND.has(key))return lnToon(key==='nationaliteit'?key:'land',value);
  if(['geboortedatum','geldig','afgifte'].includes(key))return fmtDate(value);
  if(key==='geslacht'||key==='documentsoort'){const c=(cmiChoices(key)||[]).find(x=>x[0]===value);return c?c[1]:value;}
  if((key==='document'||key==='bsn')&&!cmh.reveal)return '•••••'+value.slice(-3);
  return value;
}
function cmhRender(){
  const d=cmh.data,box=$('#cmh-list');box.replaceChildren();if(!d)return;
  const person=cmh.current,groups=[[t('Document'),CMH_DOC,d.fields.document||{},cm.edit.fields],[person?t('Persoon: {naam}',{naam:person.label}):t('Persoon'),person?CMH_PERSON:[],d.fields.persoon||{},person?person.fields:{}]];
  for(const [title,keys,found,now] of groups){
    const rows=keys.filter(k=>found[k]);if(!rows.length)continue;
    box.append(cmData(cmEl('h4',title)));
    for(const key of rows){
      const label=cmEl('label',undefined,'chk cmh-row'),input=cmEl('input');input.type='checkbox';input.dataset.key=key;input.dataset.group=keys===CMH_DOC?'doc':'person';
      // Bij een nieuw document telt de standaardsoort als leeg; een met de tweede keus verbeterd veld staat uit.
      const dflt=keys===CMH_DOC&&!cm.edit.id&&(cmiDefaults('identiteit')[key]||'')===now[key],old=dflt?'':now[key]||'';
      // Een nationaliteit die er al tussen staat (dubbele nationaliteit) is hetzelfde; een andere wordt toegevoegd, nooit vervangen
      // (een Marokkaans paspoort van iemand die ook Nederlands is). Niet vanzelf aangevinkt als er al een nationaliteit staat.
      const same=old===found[key]||key==='nationaliteit'&&cmiNatParts(old).includes(found[key]),erbij=key==='nationaliteit'&&!!old&&!same;
      if(erbij)input.dataset.erbij=old;
      const twijfel=(d.fields.twijfel||[]).includes(key);input.checked=key!=='bsn'&&!twijfel&&(!old||same);if(same){input.disabled=true;input.dataset.same='true';}
      const text=cmEl('span');text.append(cmEl('b',t(CM_FIELDS[key]||key)),document.createTextNode(' '),cmData(cmEl('span',cmhValue(key,found[key]))));
      if(erbij)text.append(cmEl('small',t('komt erbij; nu: {waarde}',{waarde:cmhValue(key,old)})));else if(old&&!same)text.append(cmEl('small',t('nu: {waarde}',{waarde:cmhValue(key,old)})));else if(same)text.append(cmEl('small',t('staat er al')));
      if(twijfel)text.append(cmEl('small',t('niet zeker gelezen: vergelijk met het document'),'cmi-warn'));
      cmData(text);label.append(input,text);box.append(label);
    }
  }
  $('#cmh-source').textContent=d.fields.bron==='tekst'?t('Rijbewijs gelezen uit de gedrukte tekst. Er zijn geen controlecijfers: controleer elk gekozen veld.'):d.fields.afwijkend===true?t('De strook is in een afwijkende letter gelezen. De controlecijfers kloppen, maar kijk namen en landen extra goed na.'):d.fields.zeker===false?t('Niet alle controlecijfers kloppen: kijk de gegevens extra goed na.'):t('Namen in de strook kunnen zonder accenten zijn geschreven.');
  const numbers=$('#cmh-numbers');numbers.textContent=cmh.reveal?t('Nummers verbergen'):t('Nummers tonen');numbers.setAttribute('aria-pressed',String(cmh.reveal));
  $('#cmh-panel').hidden=!box.querySelector('input');cmhMist();cmhReviewState();
}
function cmhToggleNumbers(){
  if(!cmOpen()||cm.mutating||!cmh.data)return;
  const choices=new Map([...document.querySelectorAll('#cmh-list input')].map(i=>[i.dataset.key,i.checked]));
  cmh.reveal=!cmh.reveal;cmhRender();for(const i of document.querySelectorAll('#cmh-list input'))if(choices.has(i.dataset.key))i.checked=choices.get(i.dataset.key);cmTouch();
}
function cmhReviewState(){
  const on=!!cmh.data&&!$('#cmh-panel').hidden;
  $('#cm-editor').classList.toggle('cmh-review',on);
  $('#cm-save').textContent=on?t('Bewaar gekozen gegevens'):t('Opslaan');
}
function cmhApply(){
  const r=cm.edit,d=cmh.data,person=cmh.current;
  if(!cmOpen()||cm.mutating||r?.type!=='identiteit'||!r.id||!d||d.doc!==r.id)return;
  if(!person||person.id!==r.fields.persoon){cmNote(t('Laad het document opnieuw om de gekoppelde persoon te controleren.'));return;}
  const doc={},per={};
  for(const i of document.querySelectorAll('#cmh-list input:checked:not(:disabled)')){const k=i.dataset.key;if(i.dataset.group==='doc')doc[k]=d.fields.document[k];else per[k]=i.dataset.erbij?cmiNatParts(i.dataset.erbij+', '+d.fields.persoon[k]).join(', '):d.fields.persoon[k];}
  if(!Object.keys(doc).length&&!Object.keys(per).length){cmNote(t('Vink eerst aan welke gegevens je wilt bewaren.'));return;}
  const auto=soort=>t('{soort} {naam}',{soort:cmiDocSoort({soort}),naam:person.label});
  const label=doc.documentsoort&&r.label===auto(r.fields.documentsoort||'')?auto(doc.documentsoort):r.label;
  const input={documentId:r.id,documentRevision:r.revision,personId:person.id,personRevision:person.revision,document:doc,persoon:per,label};
  cmBusy(true);cmRequest('masterScanSave',[JSON.stringify(input)],out=>{
    cmBusy(false);cm.edit=null;cm.dirty=false;cmClearEdited();cmAfterEdit(true);cmNote(out.contextError?t(out.contextError):t('Gekozen document- en persoonsgegevens opgeslagen.'));appIdentityRefresh();
  });
}
const cmhSave=cmSave;cmSave=function(){if(cmh.data&&cm.edit?.id===cmh.data.doc&&!$('#cmh-panel').hidden)cmhApply();else cmhSave();};
function cmhDismiss(){if(cm.mutating)return;cmh.data=null;cmh.epoch++;$('#cmh-panel').hidden=true;$('#cmh-list').replaceChildren();cmhReviewState();}
const cmhAfterEdit=cmAfterEdit;cmAfterEdit=function(saved,savedId){cmh.data=null;cmh.hulp=null;cmh.epoch++;$('#cmh-panel').hidden=true;$('#cmh-list').replaceChildren();cmhReviewState();cmhAfterEdit(saved,savedId);};
const cmhClear=cmClearCentral;cmClearCentral=function(){cmh.data=null;cmh.hulp=null;$('#cmh-hulp').hidden=true;cmh.current=null;cmh.reveal=false;cmh.photoBusy=false;cmh.back=null;cmh.epoch++;cmh.scanEpoch++;cmh.scanBusy=false;$('#cmh-list').replaceChildren();$('#cmh-panel').hidden=true;cmhReviewState();cmhClear();};
// Herkennen kan even duren na het ontgrendelen: zeg dat.
const cmhUnlock=cmUnlock;cmUnlock=function(){cmhUnlock();if(cmi.photoRequest&&cm.unlocking&&!$('#cmi-photo-pending').hidden)cmNote(t('Bezig met verwerken; daarna wordt het bewaard. Dat kan even duren.'));};
/* Zelf vergrendelen of Stamgegevens verlaten breekt het verwerken af (Java: cancel); dan ook geen kaart "wordt nog verwerkt". */
const cmhHandLock=cmLock;cmLock=function(){if(cmi.photoRequest){cmhPhotoReady();cmiPhotoCancel();}cmhHandLock();};
const cmhLeave=cmLeave;cmLeave=function(){if(cmi.photoRequest){cmhPhotoReady();cmiPhotoCancel();}cmhLeave();};
