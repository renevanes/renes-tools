/* In een gewone browser (voorbeeld/test) bestaat de Android-brug niet: dan een test-brug. */
if (!window.Android) window.Android = (function(){
  let st = {running:false, phase:'idle'}, t0 = 0, timer = null;
  // Twee ritten (gisteren en eergisteren), altijd in deze maand: aan het begin van de maand dichter bij elkaar
  const TB_TRIP = (() => { const n = Date.now(), m = new Date(n); m.setDate(1); m.setHours(0, 0, 0, 0);
    return n - 2 * 864e5 >= m.getTime() ? [n - 864e5, n - 2 * 864e5] : [m.getTime() + (n - m.getTime()) * 2 / 3, m.getTime() + (n - m.getTime()) / 3]; })();
  const tick = () => {
    const el = Date.now() - t0, per = st.interval*1000 + 6000, a = Math.floor(el/per)+1, inCall = (el%per) < 6000;
    if (st.maxAttempts && a > st.maxAttempts) { st = {...st, running:false, phase:'done', result:'maxed', message:'Niet opgenomen na '+st.maxAttempts+' pogingen'}; clearInterval(timer); return; }
    st.attempt = a; st.phase = inCall ? 'incall' : 'waiting'; st.message = inCall ? 'Gaat over…' : 'Niet opgenomen';
    st.nextAt = t0 + (a-1)*per + per; st.now = Date.now();
  };
  return {
    _cpNachten: [],
    cpapList(){ return JSON.stringify({ nights: this._cpNachten }); },
    cpapImport(){
      const bron = this._cpImport;
      if (!Array.isArray(bron)) return setTimeout(() => onCpapImport(bron || { cancelled: true }), 0);
      let added = 0, existing = 0;
      for (const nacht of bron) {
        if (this._cpNachten.some(n => n.day === nacht.day)) existing++;
        else { this._cpNachten.push({ ...nacht }); added++; }
      }
      setTimeout(() => onCpapImport({ added, existing }), 0);
    },
    cpapSave(data, verwacht){
      const nacht = JSON.parse(data);
      const i = this._cpNachten.findIndex(n => n.day === nacht.day);
      if (!verwacht && i !== -1) return 'date';
      if (verwacht && JSON.stringify(this._cpNachten[i]) !== verwacht) return 'changed';
      if (verwacht) this._cpNachten[i] = nacht;
      else this._cpNachten.push(nacht);
      return '';
    },
    cpapDelete(dag, verwacht){
      const i = this._cpNachten.findIndex(n => n.day === dag);
      if (JSON.stringify(this._cpNachten[i]) !== verwacht) return 'changed';
      this._cpNachten.splice(i, 1);
      return '';
    },
    _erBooks: [], _erTexts: {},
    ereaderList(){ return JSON.stringify({ books: this._erBooks }); },
    ereaderChapter(id, chapter){ const texts = this._erTexts[id]; return JSON.stringify(texts && texts[chapter] != null ? { text: texts[chapter] } : { error: "Boek openen lukt niet" }); },
    ereaderDetails(id){ const b=this._erBooks.find(x=>x.id===id); if(!b)return JSON.stringify({error:'Boek openen lukt niet'}); const texts=this._erTexts[id]||[]; b.lengths=texts.map(x=>x.length); b.words=texts.join(' ').split(/\s+/).length; b.annotations=b.annotations||[]; return JSON.stringify(b); },
    ereaderImagesCancel(){ this._erImageGeneration=(this._erImageGeneration||0)+1; },
    ereaderImage(id,asset,request){ const generation=this._erImageGeneration,r=(this._erImages||{})[id+'-'+asset]||{error:t('Deze afbeelding kan niet worden weergegeven')};setTimeout(()=>{if(generation===this._erImageGeneration)onEreaderImage(Object.assign({},r,{id,asset,request}));},this._erImageMs||50); },
    ereaderCover(id){ return (this._erCovers||{})[id]||''; },
    ereaderReadPosition(id,chapter,offset,anchor){ const b=this._erBooks.find(x=>x.id===id); if(b)Object.assign(b,{chapter,offset,anchor,last:Date.now()}); return ''; },
    ereaderUpdate(id,json){ const b=this._erBooks.find(x=>x.id===id); if(!b)return JSON.stringify({error:'Boek openen lukt niet'}); Object.assign(b,JSON.parse(json)); return this.ereaderDetails(id); },
    ereaderAnnotation(id,json){ const b=this._erBooks.find(x=>x.id===id),p=JSON.parse(json); if(!b)return JSON.stringify({error:'Boek openen lukt niet'}); b.annotations=(b.annotations||[]).filter(x=>x.id!==p.id); if(!p.remove){ const text=(this._erTexts[id]||[])[p.chapter]||'';b.annotations.push(Object.assign({},p,{id:p.id||'mark-'+Date.now()+'-'+Math.random(),text:text.slice(p.start,Math.min(p.end||p.start+150,p.start+500)),note:p.note||''})); } return this.ereaderDetails(id); },
    ereaderSearchCancel(){ this._erSearchGeneration=(this._erSearchGeneration||0)+1; },
    ereaderSearch(id,query,request){ const g=this._erSearchGeneration=(this._erSearchGeneration||0)+1,hits=[]; (this._erTexts[id]||[]).forEach((text,chapter)=>{for(let i=0;i<=text.length-query.length&&hits.length<101;i++){ if(text.slice(i,i+query.length).toLowerCase()===query.toLowerCase()){hits.push({chapter,start:i,end:i+query.length,excerpt:text.slice(Math.max(0,i-65),i+query.length+100)});i+=query.length-1;} }});setTimeout(()=>{if(g===this._erSearchGeneration)onEreaderSearch({id,request,hits});},this._erSearchMs||80); },
    ereaderDelete(id){ this._erBooks = this._erBooks.filter(x => x.id !== id); delete this._erTexts[id]; return ""; },
    ereaderPick(){
      // Met _vgMs: de stappen van Voortgang.java (lezen 4 MB, verwerken, 12 delen opslaan), daarna het boek en "klaar".
      const r = this._erPick || { cancelled: true };
      if (r.cancelled || !this._vgMs) { setTimeout(() => onEreaderImport(r), 100); return; }
      this._vgSpeel('ereader', 1, [['lezen', 0, 4194304], ['lezen', 2097152, 4194304], ['lezen', 4194304, 4194304], ['verwerken', 0, 0], ['opslaan', 3, 12], ['opslaan', 12, 12]], () => onEreaderImport(r));
    },
    _vgSpeel(soort, bestanden, stappen, eind){
      let i = 0; const ms = this._vgMs || 20;
      const volgende = () => {
        if (i < stappen.length) { const [stap, gedaan, totaal, bestand] = stappen[i++]; onVoortgang({ soort, stap, gedaan, totaal, bestand: bestand || 1, bestanden }); setTimeout(volgende, ms); }
        else { eind(); onVoortgang({ soort, klaar: true, bestand: 1, bestanden }); }
      };
      setTimeout(volgende, ms);
    },
    /* E-reader: het venster tijdens het lezen (volle scherm, scherm aan, helderheid, volumeknoppen). */
    _erWin: {}, _erWinLog: [], _talkback: false,
    ereaderWindow(json){ this._erWin = JSON.parse(json || '{}'); this._erWinLog.push(this._erWin); return JSON.stringify({ talkback: !!this._talkback }); },
    /* Nieuws: dezelfde bekende bronnen als Nieuws.java; mislukt = { bron: fout }, erbij = artikelen die bij bijwerken binnenkomen. */
    _nw: null,
    _nwInit(){
      if (this._nw) return this._nw;
      const nu = Date.now(), m = 60000, u = 60 * m, d = 24 * u;
      const bronnen = [['nos', 'NOS Nieuws', 'https://feeds.nos.nl/nosnieuwsalgemeen', true], ['rijnmond', 'Rijnmond', 'https://www.rijnmond.nl/rss/index.xml', true],
        ['nos-sport', 'NOS Sport', 'https://feeds.nos.nl/nossportalgemeen'], ['nu', 'NU.nl', 'https://www.nu.nl/rss/Algemeen'], ['rtl', 'RTL Nieuws', 'https://www.rtl.nl/rss.xml'],
        ['nrc', 'NRC', 'https://www.nrc.nl/rss/'], ['volkskrant', 'de Volkskrant', 'https://www.volkskrant.nl/voorpagina/rss.xml'], ['ad', 'AD', 'https://www.ad.nl/home/rss.xml'],
        ['tweakers', 'Tweakers Nieuws', 'https://tweakers.net/feeds/mixed.xml'], ['bbc', 'BBC News', 'https://feeds.bbci.co.uk/news/rss.xml'], ['guardian', 'The Guardian', 'https://www.theguardian.com/world/rss'],
        ['aireport', 'AI Report', 'https://www.aireport.nl/sitemap.xml', true]]
        .map(([id, naam, url, aan]) => this._nwStd({ id, naam, url, aan: !!aan, eigen: false, standaardNaam: naam, standaardUrl: url }));
      let n = 0;
      const art = (bron, titel, wanneer, blokken, extra) => Object.assign({ id: 'n' + (0xa000 + ++n).toString(16).padStart(16, '0'), bron, titel,
        link: (bron === 'nos' ? 'https://nos.nl/l/' : 'https://www.rijnmond.nl/nieuws/') + (2638600 + n), datum: nu - wanneer, blokken: blokken.map(b => typeof b === 'string' ? { t: b } : b) }, extra || {});
      const lang = 'Het plan moet reizigers met een laag inkomen helpen. Volgens het ministerie gaan vooral mensen die elke dag met de trein of bus naar hun werk reizen erop vooruit. De korting gaat in op 1 maart en geldt voor alle vervoerders.';
      const artikelen = [
        art('nos', 'Kabinet presenteert plan voor goedkoper openbaar vervoer', 8 * m, [lang, { t: 'Wat verandert er?', k: 1 }, 'Reizigers krijgen 20 procent korting buiten de spits. Kinderen tot twaalf jaar reizen gratis met een volwassene.', 'Reizigersorganisaties zijn tevreden, maar vinden dat de korting ook in de spits moet gelden. "Juist dan reizen de meeste mensen," zegt een woordvoerder.', { t: 'Hoe gaat het verder?', k: 1 }, 'De Tweede Kamer bespreekt het plan volgende maand. Een meerderheid lijkt voor.', 'Het kabinet trekt er de komende vier jaar 300 miljoen euro voor uit. Een deel komt uit de vliegtaks, de rest uit de begroting van Infrastructuur en Waterstaat.'], { auteur: 'Redactie Binnenland' }),
        art('rijnmond', 'Erasmusbrug vanavond afgesloten voor onderhoud', 22 * m, ['De Erasmusbrug is vanavond van 22.00 uur tot 05.00 uur dicht voor auto\'s, fietsers en voetgangers. Er wordt gewerkt aan de verlichting.']),
        art('nos', 'Storm zorgt voor vertraging op Schiphol', 50 * m, ['Door harde wind zijn tientallen vluchten vertraagd. Reizigers wordt aangeraden de vluchtinformatie te controleren voordat ze naar het vliegveld gaan.'], { ingekort: true }),
        art('rijnmond', 'Nieuwe tramlijn naar Rotterdam-Zuid in gebruik', 3 * u, ['Vanaf vandaag rijdt er een nieuwe tram tussen Rotterdam Centraal en Zuidplein. De lijn rijdt overdag elke acht minuten.']),
        art('nos', 'Meer jongeren kiezen voor een technische opleiding', 5 * u, ['Het aantal aanmeldingen voor technische opleidingen is dit jaar met 12 procent gestegen, blijkt uit cijfers van de onderwijskoepels.']),
        art('nos', 'Musea trekken recordaantal bezoekers', d + 2 * u, ['Nederlandse musea ontvingen dit jaar meer bezoekers dan ooit. Vooral kleine musea in de provincie deden het goed.']),
        art('rijnmond', 'Markthal viert jubileum met een feest voor de buurt', d + 4 * u, ['Met muziek, proeverijen en rondleidingen viert de Markthal dit weekend haar jubileum.']),
        art('nos', 'Waterschappen waarschuwen voor hoog water in de rivieren', 2 * d, ['Door de regen van de afgelopen dagen stijgt het water in de grote rivieren. Uiterwaarden kunnen onderlopen.']),
        art('rijnmond', 'Fietspad langs de Maas wordt breder', 3 * d, ['Het fietspad langs de Maasboulevard wordt volgend jaar een meter breder. Fietsers krijgen zo meer ruimte.'])];
      const stand = {}; bronnen.forEach(b => { if (b.aan) stand[b.id] = { t: nu - 5 * m, poging: nu - 5 * m }; });
      this._nw = { bronnen, artikelen, stand, gelezen: new Set([artikelen[5].id]), bewaard: [], calls: [], mislukt: {}, erbij: [], wacht: 200,
        oud: [], sitemap: { aireport: [] } }; // oud = het archief (Nieuws.oudBestand), sitemap = wat Ouder laden daar nog kan halen
      return this._nw;
    },
    /* De instellingen zoals Nieuws.bronnen ze geeft: standaard, en daarna wat de test of nieuwsInstellen erboven zet. */
    _nwStd(b){
      const site = b.id === 'tweakers' ? 'tweakers.net' : b.id === 'aireport' ? 'aireport.nl' : new URL(b.url).hostname.replace(/^www\./, '').replace(/^(feeds?|rss)\.(?=[^.]+\.)/, '');
      const inlog = b.id === 'aireport';
      return Object.assign(b, { alleen: b.id === 'tweakers' ? 'tweakers.net/nieuws/' : b.id === 'aireport' ? 'aireport.nl/artikel/' : '', pagina: b.id === 'tweakers', cookiekeuze: b.id === 'tweakers', inlog,
        inlogStart: inlog ? 'https://www.aireport.nl/' : 'https://' + site + '/', inlogSites: inlog ? 'aireport.nl *.aireport.nl *.beehiiv.com' : site + ' *.' + site,
        lezen: inlog ? 'app' : 'browser', derden: inlog, aangepast: false });
    },
    _nwKort(a){ const o = Object.assign({}, a), p = (a.blokken || []).find(b => !b.k); o.sam = p && p.t !== a.titel ? p.t.slice(0, 240) : ''; o.lang = (a.blokken || []).reduce((n, b) => n + b.t.length, 0); delete o.blokken; return o; },
    nieuwsLijst(){
      const s = this._nwInit();
      if (s.lijstFout) return JSON.stringify({ error: s.lijstFout });
      const aan = new Set(s.bronnen.filter(b => b.aan).map(b => b.id));
      const bronnen = s.bronnen.map(b => Object.assign({}, b, s.stand[b.id] || {},
        { aantal: aan.has(b.id) ? s.artikelen.filter(a => a.bron === b.id).length : 0 }));
      const artikelen = s.artikelen.filter(a => aan.has(a.bron)).sort((x, y) => y.datum - x.datum).map(a => this._nwKort(a));
      return JSON.stringify({ bronnen, artikelen, bewaard: s.bewaard.map(a => this._nwKort(a)), gelezen: [...s.gelezen], bezig: !!s.bezig });
    },
    nieuwsOuder(bron, al, n){
      const s = this._nwInit(), aan = new Set(s.bronnen.filter(b => b.aan && (!bron || b.id === bron)).map(b => b.id)), heb = new Set(JSON.parse(al || '[]'));
      s.calls.push(['ouder', bron, heb.size]);
      const l = s.oud.filter(a => aan.has(a.bron) && !heb.has(a.id)).sort((x, y) => y.datum - x.datum);
      const halen = Object.keys(s.sitemap).some(id => aan.has(id) && s.sitemap[id].length);
      return JSON.stringify({ artikelen: l.slice(0, n).map(a => this._nwKort(a)), meer: l.length > n, halen });
    },
    nieuwsOuderHalen(bron){
      const s = this._nwInit(); s.calls.push(['ouderHalen', bron]);
      setTimeout(() => {
        let erbij = 0;
        Object.keys(s.sitemap).forEach(id => { if (bron && bron !== id) return; const deel = s.sitemap[id].splice(0, 20); erbij += deel.length; s.oud.push(...deel); });
        onNieuwsOuder({ erbij });
      }, s.wacht);
    },
    nieuwsArtikel(id){
      const s = this._nwInit(), b = s.bewaard.find(a => a.id === id), a = b || s.artikelen.find(x => x.id === id) || s.oud.find(x => x.id === id);
      if (!a) return JSON.stringify({ error: 'Dit artikel is niet meer beschikbaar' });
      return JSON.stringify(Object.assign({ bronnaam: (s.bronnen.find(x => x.id === a.bron) || {}).naam }, a, { isBewaard: !!b, gelezen: s.gelezen.has(id) }));
    },
    nieuwsVerversen(alles, beelden){
      const s = this._nwInit(); s.calls.push(['verversen', !!alles]); s.beelden = !!beelden; s.bezig = true;
      setTimeout(() => {
        const nu = Date.now(); let ok = 0, totaal = 0;
        s.bronnen.filter(b => b.aan).forEach(b => {
          totaal++;
          if (s.mislukt[b.id]) { s.stand[b.id] = Object.assign({}, s.stand[b.id], { poging: nu, fout: s.mislukt[b.id] }); return; }
          const was = s.stand[b.id] || {};
          ok++; s.stand[b.id] = Object.assign({ t: nu, poging: nu }, b.id === 'tweakers' && s.beelden
            ? (s.beeldFout ? { beeldStand: 'fout', beeldReden: s.beeldFout } : { beeldStand: s.cookie ? 'ok' : 'cookiekeuze' })
            : b.id === 'tweakers' && was.beeldStand ? { beeldStand: was.beeldStand, beeldReden: was.beeldReden } : {});
        });
        const nieuw = s.erbij.splice(0).map(a => s.artikelen.push(a)).length;
        s.bezig = false; onNieuws({ ok, totaal, nieuw });
      }, s.wacht);
    },
    nieuwsToevoegen(adres){
      const s = this._nwInit(); s.calls.push(['toevoegen', adres]);
      setTimeout(() => {
        const v = String(adres || '').trim().toLowerCase(), kaal = v.replace(/^[a-z]+:\/\//, '').replace(/^www\./, '').replace(/\/+$/, '');
        if (!v.includes('.')) { onNieuwsBron({ error: 'Dit is geen geldig webadres' }); return; }
        if (kaal.includes('geenfeed')) { onNieuwsBron({ error: 'Op deze site staat geen nieuwsfeed of sitemap. Zoek op de site naar RSS en vul dat adres in.' }); return; }
        const bekend = { 'nu.nl': 'nu', 'tweakers.net': 'tweakers', 'nos.nl': 'nos', 'rijnmond.nl': 'rijnmond' }[kaal];
        if (bekend) { const b = s.bronnen.find(x => x.id === bekend); b.aan = true; onNieuwsBron({ bron: Object.assign({}, b, { al: true }) }); return; }
        const url = 'https://' + kaal, host = kaal.split('/')[0];
        if (s.bronnen.some(b => b.url === url)) { const b = s.bronnen.find(x => x.url === url); b.aan = true; onNieuwsBron({ bron: Object.assign({}, b, { al: true }) }); return; }
        const id = 'e' + [...url].reduce((h, c) => (h * 31 + c.charCodeAt(0)) >>> 0, 7).toString(16), nu = Date.now();
        const b = this._nwStd({ id, naam: host, url, aan: true, eigen: true });
        s.bronnen.push(b); s.stand[id] = { t: nu, poging: nu };
        s.artikelen.push({ id: 'n' + id.slice(1).padStart(16, '0'), bron: id, titel: 'Eerste artikel van ' + host, link: url + '/artikel', datum: nu - 60000, blokken: [{ t: 'Een kort stukje tekst uit de feed.' }] });
        onNieuwsBron({ bron: Object.assign({}, b) });
      }, 150);
    },
    nieuwsBron(id, aan){ const b = this._nwInit().bronnen.find(x => x.id === id); if (!b) return 'Deze bron bestaat niet meer'; b.aan = !!aan; return ''; },
    nieuwsVerwijder(id){
      const s = this._nwInit(), b = s.bronnen.find(x => x.id === id && x.eigen);
      if (!b) return 'Deze bron bestaat niet meer';
      s.bronnen = s.bronnen.filter(x => x !== b); s.artikelen = s.artikelen.filter(a => a.bron !== id); delete s.stand[id]; return '';
    },
    nieuwsGelezen(ids, aan){ const s = this._nwInit(); JSON.parse(ids).forEach(id => { if (aan) s.gelezen.add(id); else s.gelezen.delete(id); }); return ''; },
    nieuwsBewaar(id, aan){
      const s = this._nwInit(), al = s.bewaard.some(a => a.id === id);
      if (aan && !al) {
        const a = s.artikelen.find(x => x.id === id); if (!a) return 'Dit artikel is niet meer beschikbaar';
        s.bewaard.unshift(Object.assign({ bronnaam: (s.bronnen.find(x => x.id === a.bron) || {}).naam }, a, { bewaard: Date.now() }));
      }
      if (!aan) s.bewaard = s.bewaard.filter(a => a.id !== id);
      return '';
    },
    nieuwsDeel(titel, link){ this._nwInit().gedeeld = [titel, link]; },
    /* Instellingen van een bron (zoals Nieuws.instellen): adressen met "geenfeed" lukken niet, "*.com" als site ook niet. */
    nieuwsInstellen(id, json){
      const s = this._nwInit(), w = JSON.parse(json || '{}'); s.calls.push(['instellen', id, json]);
      setTimeout(() => {
        const b = s.bronnen.find(x => x.id === id);
        if (!b) { onNieuwsInstellen({ error: 'Deze bron bestaat niet meer' }); return; }
        if (w.url && w.url !== b.url && /geenfeed/.test(w.url)) { onNieuwsInstellen({ error: 'Op deze site staat geen nieuwsfeed of sitemap. Zoek op de site naar RSS en vul dat adres in.' }); return; }
        if ('inlogSites' in w && /(^|\s)\*\.com(\s|$)|^\s*$/.test(w.inlogSites)) { onNieuwsInstellen({ error: 'Geen geldige site: *.com' }); return; }
        const andereUrl = !!w.url && w.url.trim() !== b.url;
        if (w.standaard) { const n = b.eigen ? { naam: b.naam, url: b.url } : { naam: b.standaardNaam, url: b.standaardUrl }; this._nwStd(Object.assign(b, n)); }
        ['naam', 'url', 'alleen', 'pagina', 'inlog', 'inlogStart', 'inlogSites', 'lezen', 'derden'].forEach(k => { if (k in w) b[k] = typeof b[k] === 'string' ? String(w[k]).trim() : w[k]; });
        if ('inlog' in w && !('lezen' in w)) b.lezen = w.inlog ? 'app' : 'browser';
        if (!w.standaard) b.aangepast = true;
        if (andereUrl) { delete s.stand[id]; s.artikelen = s.artikelen.filter(a => a.bron !== id); }
        onNieuwsInstellen({ bron: Object.assign({}, b) });
      }, 120);
    },
    _nwKoek: {},
    nieuwsInloggen(id){ const s = this._nwInit(), b = s.bronnen.find(x => x.id === id); s.calls.push(['inloggen', id]); if (!b || !b.inlog) return 'Zet eerst Inloggen bij de website aan'; if (s.stand[id]) delete s.stand[id].uitgelogd; return ''; },
    nieuwsLees(id, link){ const s = this._nwInit(), b = s.bronnen.find(x => x.id === id); s.calls.push(['lezen', id, link]);
      return b && b.inlog && b.lezen === 'app' && /^https:\/\/(www\.)?aireport\.nl\//.test(link) ? '' : 'extern'; },
    nieuwsUitloggen(id){ this._nwInit().calls.push(['uitloggen', id]); this._nwKoek[id] = 0; return ''; },
    nieuwsInlogStand(id){ return JSON.stringify({ koekjes: this._nwKoek[id] || 0 }); },
    /* Het venster voor de cookiekeuze: de test zet _nw.cookie zelf en roept onResumeApp aan, zoals na het sluiten. */
    nieuwsCookies(id){ const s = this._nwInit(); s.calls.push(['cookies', id]); return id === 'tweakers' ? '' : 'Bijwerken lukt niet'; },
    version(){ return JSON.stringify({appName:VERSION_NAME,appCode:VERSION_CODE,nativeLevel:1,webName:VERSION_NAME,webCode:VERSION_CODE,kern:KERN_VERSIE,android:'test',sdk:0,play:!!window.__testPlay,playTools:['notes','pdf','radio','podcasts','masterdata'],apkKlaar:this._apkKlaar||''}); },
    lastManifest:()=>'null',
    _updVz: { aan: true, wifi: true, zet: 0 },
    updVanzelf(){ return JSON.stringify({ aan: this._updVz.aan, wifi: this._updVz.wifi }); },
    updVanzelfZet(aan, wifi){ this._updVz.aan = !!aan; this._updVz.wifi = !!wifi; this._updVz.zet++; },
    // Zoals Updater.check: staat er een gedownloade nieuwe app klaar, dan is er een nieuwe app ("apk", klaar)
    checkUpdates(){ setTimeout(()=>onUpdateStatus(this._apkKlaar ? {state:'apk',kind:'web',manual:true,versionName:this._apkKlaar,klaar:true} : {state:'uptodate',kind:'web',manual:true,versionName:VERSION_NAME}),400); },
    reloadUi(){ if (window.prepareUiReload && window.prepareUiReload()) { this._uiReloads = (this._uiReloads || 0) + 1; document.body.inert = false; } },
    installUpdate(){
      // Downloaden met voortgang (5 MB in 10 stappen), controleren, klaarzetten en dan vraagt Android om te bevestigen
      if (this._upd) { onUpdateStatus({ state: 'busy', kind: 'apk' }); return; }
      // Staat de app al gedownload klaar (Updater.klaar), dan niet opnieuw downloaden; afgebroken = de download blijft bewaard
      this._upd = true; const T = 5242880, steps = [], al = !!this._apkKlaar;
      steps.push({ state: 'progress', kind: 'apk', phase: 'start', done: 0, total: 0 });
      if (!al) for (let i = 0; i <= 10; i++) steps.push({ state: 'progress', kind: 'apk', phase: 'download', done: Math.round(T * i / 10), total: T });
      steps.push({ state: 'progress', kind: 'apk', phase: 'check', done: 0, total: 0 }, { state: 'progress', kind: 'apk', phase: 'install', done: 0, total: 0 },
        { state: 'progress', kind: 'apk', phase: 'committed', done: 0, total: 0 }, this._updFail ? { state: 'error', kind: 'apk', error: 'Installatie geannuleerd', klaar: '9.9' } : this._updSilent ? null : { state: 'confirm', kind: 'apk' });
      this._apkKlaar = '9.9'; this._updDownloads = (this._updDownloads || 0) + (al ? 0 : 1);
      (this._updLog = []);
      steps.forEach((s, i) => setTimeout(() => { if (s) { this._updLog.push(s); onUpdateStatus(s); } if (i === steps.length - 1) this._upd = false; }, (this._updMs || 60) * (i + 1)));
    }, permissions:()=>JSON.stringify({call:true,phoneState:true,callLog:true,notifications:true}),
    requestPermissions(){}, openAppSettings(){}, pickContact(){ onContactPicked({number:'010 123 4567', name:'Huisarts'}); },
    setBars(t, b, l){ this._bars = [t, b, l]; }, themeColors(){ return this._theme ? JSON.stringify(this._theme) : ''; }, themeSet(j){ this._themeCfg = j; }, _hh: { aan: false, pct: 5, terug: true, kan: true, mag: false, toegepast: false, gezet: false, avond: false, volgende: 0 }, helderheid(){ const z = typeof this.podZacht === 'function' ? JSON.parse(this.podZacht()) : { van: 1200, tot: 420 }, hm = m => String(Math.floor(m / 60)).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0'); return JSON.stringify(Object.assign({}, this._hh, { van: hm(z.van), tot: hm(z.tot), gedeeld: true })); }, helderheidZet(j){ const o = JSON.parse(j), min = v => { const m = /^(\d{1,2}):(\d{2})$/.exec(String(v || '')); return m && +m[1] < 24 && +m[2] < 60 ? +m[1] * 60 + +m[2] : -1; }; ['aan', 'pct', 'terug'].forEach(k => { if (k in o) this._hh[k] = o[k]; }); if (typeof this.podZacht === 'function') this.podZacht(); if (this._pc.zacht) ['van', 'tot'].forEach(k => { if (k in o && min(o[k]) >= 0) this._pc.zacht[k] = min(o[k]); }); this._hhZet = (this._hhZet || 0) + 1; }, helderheidToestemming(){ this._hhVraag = (this._hhVraag || 0) + 1; }, helderheidProef(){ if (!this._hh.mag) return false; this._hhProef = (this._hhProef || 0) + 1; return true; }, regioSet(j){ this._regioCfg = j; }, regioTzOk(id){ if (this._tzNo && this._tzNo.includes(id)) return false; if (this._tzYes && this._tzYes.includes(id)) return true; try { const r = new Intl.DateTimeFormat('en-US', { timeZone: id }).resolvedOptions().timeZone; return r === id || (r.toLowerCase() !== id.toLowerCase() && /^[A-Z][A-Za-z_-]*(\/[A-Z][A-Za-z_-]*)*$/.test(id)); } catch (e) { return !!(this._tzYes && this._tzYes.includes(id)); } }, /* zoals Regio.tzOk: hoofdletters tellen */ regioSpots(){ return this._regioSpots || '{}'; }, regioSpotsSet(j){ this._regioSpots = j; return true; }, themeLocation(){ return this._themeLoc || ''; }, themeDark(){ return !!this._themeDark; }, vibrate(){}, toast(m){ toast(m); }, pendingOpen:()=>window.__testOpen||'',
    redialStart(n,name,a,i){ st={running:true,number:n,name,attempt:1,maxAttempts:a,interval:i,phase:'dialing',message:'Bellen…'}; t0=Date.now(); timer=setInterval(tick,300); return ''; },
    redialStart2(n,name,a,i,rmin,rmax){ const r=this.redialStart(n,name,a,rmin?rmin:i); st.randomMin=rmin; st.randomMax=rmax; return r; },
    redialStop(){ clearInterval(timer); st={...st,running:false,phase:'done',result:'stopped',message:'Gestopt'}; },
    redialNow(){}, redialStatus:()=>JSON.stringify({...st, now:Date.now()}),
    _recorder:{busy:false,recording:false,silent:false,silenced:false,callAccess:false,amplitude:0,autoEnabled:false,automatic:false,mic:false,notifications:false,phone:false,rows:[],message:'',elapsed:0},
    recorderState(){const r=this._recorder;return JSON.stringify({...r,autoReady:r.mic&&r.phone&&r.notifications&&r.callAccess,dest:this._wa.info.dest,total:r.rows.length});},
    recorderCallAccessSettings(){this._recorder.accessSettingsOpened=true;},
    recorderRequestPermissions(){this._recorder.mic=true;this._recorder.notifications=true;this._recorder.phone=true;},
    recorderSetAuto(on){const r=this._recorder;if(on&&(!r.mic||!r.phone||!r.notifications))return 'Geef eerst microfoon- en telefoontoegang en schakel meldingen in';if(on&&!r.callAccess)return 'Schakel eerst de hulp bij gespreksopname in om de microfoon tijdens bellen te kunnen gebruiken';r.autoEnabled=on;if(!on&&r.automatic&&r.busy){this.recorderStop();r.automatic=false;}return '';},
    recorderStart(){if(!this._recorder.mic||!this._recorder.notifications){window.onRecorderMessage('Geef eerst toestemming');return;}this._recorder.busy=true;this._recorder.recording=true;this._recorder.silent=false;this._recorder.silenced=false;this._recorder.automatic=false;this._recorder.message='';},
    recorderStop(){const r=this._recorder;r.busy=false;r.recording=false;r.automatic=false;r.message='Opname opgeslagen.';r.rows.unshift({id:'opname-1791244800000-0123456789abcdef0123456789abcdef.m4a',date:Date.now(),size:12000,duration:3000});},
    recorderPlay(id){this._recorder.playing=id;return '';},recorderStopPlayback(){this._recorder.playing=null;},
    recorderShare(id){this._recorder.shared=id;},
    recorderDelete(id){this._recorder.rows=this._recorder.rows.filter(r=>r.id!==id);return '';},
    recorderExport(id){if(!this._wa.info.dest)return 'Kies eerst een backup-map';this._recorder.exported=id;setTimeout(()=>window.onRecorderMessage('✓ Opname geëxporteerd naar Gespreksopnames'),50);return '';},
    _historyEnabled:false, _historyAllowed:false,
    _historyRows:[{time:Date.now(), package:'com.whatsapp', app:'WhatsApp', title:'Familie', text:'Tot vanavond!'}, {time:Date.now()-60000, package:'com.example.mail', app:'Mail', title:'Afspraak', text:'Je afspraak is bevestigd.'}],
    historySetEnabled(on){this._historyEnabled=on;},
    historyApps(){ const m = {}; for (const r of this._historyRows) { m[r.package] = m[r.package] || {package: r.package, app: r.app, count: 0}; m[r.package].count++; } return JSON.stringify(Object.values(m).sort((a, b) => b.count - a.count)); },
    historyListBy(q, pkg, limit){ const all = this._historyRows.filter(r => (!pkg || r.package === pkg) && (r.app+' '+r.package+' '+r.title+' '+r.text).toLowerCase().includes((q||'').toLowerCase())); const rows = all.slice(0, limit); return JSON.stringify({rows, count: all.length, total: this._historyRows.length, enabled: this._historyEnabled, allowed: this._historyAllowed, connected: this._historyAllowed, dest: this._wa.info.dest}); },
    historyRequestPermission(){this._historyAllowed=true;},
    historyClear(){this._historyRows=[];return '';},
    historyExport(){if(!this._wa.info.dest)return 'Kies eerst een backup-map';setTimeout(()=>window.onHistoryExport(this._historyRows.length ? '✓ '+this._historyRows.length+' meldingen geëxporteerd naar Meldingen backup' : 'Nog geen meldingen om te exporteren'),50);return '';},
    _wa:{info:{filesAccess:false,sources:[{name:'WhatsApp',path:'/storage/emulated/0/Android/media/com.whatsapp/WhatsApp'}],dest:false,destName:null,auto:false,autoCharging:true,autoMode:'all',sel:'chats,images,voice,documents',nextAuto:0,lastOk:0,history:[]}, st:{running:false,phase:'idle'}, t:null},
    waInfo(){ return JSON.stringify(this._wa.info); },
    waRequestFilesAccess(){ this._wa.info.filesAccess=true; setTimeout(()=>onWaChanged(),100); },
    waPickFolder(){ Object.assign(this._wa.info,{dest:true,destName:'USB-stick Rene'}); setTimeout(()=>onWaChanged(),100); },
    waScanSizes(){ setTimeout(()=>onWaSizes({chats:{bytes:48e6,files:9},images:{bytes:3.1e9,files:8200},video:{bytes:5.6e9,files:610},voice:{bytes:420e6,files:3100},audio:{bytes:90e6,files:80},documents:{bytes:800e6,files:450},stickers:{bytes:60e6,files:900},other:{bytes:20e6,files:120},statuses:{bytes:150e6,files:40}}),300); },
    waSaveSettings(a,c,m,sel){ Object.assign(this._wa.info,{auto:a,autoCharging:c,autoMode:m,sel,nextAuto:a?Date.now()+3600e3*14:0}); },
    waStart(mode,cats){ const w=this._wa; w.st={running:true,mode,phase:'copy',filesTotal:2400,filesDone:0,bytesTotal:2.4e9,bytesDone:0,current:'IMG-20260930-WA0001.jpg'};
      w.t=setInterval(()=>{ w.st.filesDone+=60; w.st.bytesDone+=6e7; if(w.st.filesDone>=2400){ clearInterval(w.t); w.st={running:false,phase:'done',mode,result:'ok',message:'2400 bestanden gekopieerd',bytesDone:2.4e9,finishedAt:Date.now()}; w.info.history.unshift(w.st); } },200); return ''; },
    waRestore(){ return this.waStart('restore'); },
    waCancel(){ const w=this._wa; clearInterval(w.t); w.st={running:false,phase:'done',mode:w.st.mode,result:'cancelled',message:'Gestopt',finishedAt:Date.now()}; },
    waStatus(){ return JSON.stringify(this._wa.st); },
    _wr:{hasKey:false,auto:true,contacts:false,chats:[],msgs:{}},
    _mkDemo(){ const r=this._wr; const names=['Huisarts','Familie De Boer','Jos','Pietje Puk','Sportclub']; r.chats=[]; r.msgs={};
      for(let i=0;i<5;i++){ const id=i+1,n=40+i*20,grp=i===1||i===4; const ms=[]; let t=Date.now()-n*36e5;
        for(let k=0;k<n;k++){ const me=k%2===0; t+=Math.random()*72e5;
          let o={id:k+1,me,t:Math.round(t),type:0,text:'Voorbeeldbericht '+(k+1)+' in '+names[i],label:'',sender:me?'Ik':(grp?['Jos','Anne','Kees'][k%3]:names[i]),media:'',mime:'',fileName:''};
          if(k%13===4){o.type=1;o.label='📷 Foto';o.text='';o.media='Media/WhatsApp Images/x.jpg';o.mime='image/jpeg';}
          if(k%17===3){o.type=2;o.label='🎤 Spraakbericht';o.text='';o.media='Media/WhatsApp Voice Notes/x.opus';}
          ms.push(o); }
        r.msgs[id]=ms; const last=ms[ms.length-1];
        r.chats.push({id,name:names[i],group:grp,n,last:last.t,lastText:last.text||last.label}); }
      r.chats.sort((a,b)=>b.last-a.last); },
    waReadInfo(){ const r=this._wr; return JSON.stringify({hasKey:r.hasKey,auto:r.auto,hasDb:r.hasKey,dbFrom:r.hasKey?Date.now()-72e5:0,dest:this._wa.info.dest,contacts:r.contacts}); },
    waSetKey(hex){ setTimeout(()=>{ const h=(hex||'').replace(/[^0-9a-f]/gi,''); if(h.length!==64){ onWaKeyResult({ok:false,error:'De sleutel moet 64 tekens hebben; je hebt er '+h.length}); return; } this._wr.hasKey=true; this._mkDemo(); onWaKeyResult({ok:true,chats:this._wr.chats.length}); },500); },
    waForgetKey(){ this._wr.hasKey=false; this._wr.chats=[]; },
    waSetReadableAuto(on){ this._wr.auto=on; },
    waMakeReadable(){ const w=this._wa; w.st={running:true,mode:'readable',phase:'export',filesTotal:5,filesDone:0}; let i=0;
      w.t=setInterval(()=>{ w.st.filesDone=++i; if(i>=5){ clearInterval(w.t); w.st={running:false,phase:'done',mode:'readable',result:'ok',message:'5 chats leesbaar gemaakt',finishedAt:Date.now()}; } },300); return ''; },
    waChats(){ return JSON.stringify({chats:this._wr.chats,from:Date.now()-72e5}); },
    waMessages(id,before,limit){ const all=this._wr.msgs[id]||[]; const b=+before; const f=all.filter(m=>b<=0||m.t<b); return JSON.stringify(f.slice(Math.max(0,f.length-limit))); },
    waSearch(q){ const out=[]; const ql=q.toLowerCase(); for(const c of this._wr.chats){ for(const m of this._wr.msgs[c.id]){ if(m.text&&m.text.toLowerCase().includes(ql)){ out.push({...m,chat:c.id,chatName:c.name}); } } } return JSON.stringify(out.slice(0,200)); },
    waRequestContacts(){ this._wr.contacts=true; setTimeout(()=>onWaChanged(),100); },
    _tr:{perm:false,gps:true,running:false,paused:false,list:[],t:null,start:0,dist:0,pts:0,just:null},
    trackHasPermission(){ return this._tr.perm; },
    trackRequestPermission(){ this._tr.perm=true; setTimeout(()=>onTrackPerm(),200); },
    trackGpsOn(){ return this._tr.gps; },
    trackOpenLocationSettings(){ this._tr.gps=true; },
    trackStart(){ const t=this._tr; if(!t.perm) return 'Geef eerst toestemming voor je locatie'; t.running=true;t.paused=false;t.start=Date.now();t.dist=0;t.pts=0;t.path='';
      let lon=4.47917; const lat=51.9225;
      t.t=setInterval(()=>{ if(t.paused)return; lon+=0.00008; t.dist+=6*2; t.pts++; t.lat=lat; t.lon=lon; t.acc=5+Math.random()*4; t.ele=5+Math.sin(t.pts/15)*3;
        t.pathpts=(t.pathpts||[]); t.pathpts.push([lon,lat+Math.sin(t.pts/20)*0.0006]); },2000); return ''; },
    trackPause(){ this._tr.paused=true; }, trackResume(){ this._tr.paused=false; },
    trackStop(){ const t=this._tr; clearInterval(t.t); t.running=false; t.just={points:t.pts,stats:{distance:t.dist,movingMs:t.pts*2000,totalMs:Date.now()-t.start,avgSpeed:6,maxSpeed:7.2,eleGain:42,eleLoss:40}}; },
    trackStatus(){ const t=this._tr; let path=''; if(t.pathpts&&t.pathpts.length>1){ const xs=t.pathpts.map(p=>p[0]),ys=t.pathpts.map(p=>p[1]);const mnx=Math.min(...xs),mxx=Math.max(...xs),mny=Math.min(...ys),mxy=Math.max(...ys);const sx=280/((mxx-mnx)||1e-9),sy=140/((mxy-mny)||1e-9),s=Math.min(sx,sy); path=t.pathpts.map((p,i)=>(i?'L':'M')+(10+(p[0]-mnx)*s).toFixed(1)+' '+(150-(p[1]-mny)*s).toFixed(1)).join(' '); }
      return JSON.stringify({running:t.running,paused:t.paused,startT:t.start,distance:t.dist,maxSpeed:7.2,movingMs:t.pts*2000,points:t.pts,now:Date.now(),lat:t.lat,lon:t.lon,acc:t.acc,ele:t.ele,error:'',path}); },
    trackJustStopped(){ return this._tr.just?JSON.stringify(this._tr.just):''; },
    trackLivePoints(){ const t=this._tr; return JSON.stringify((t.pathpts||[]).map(p=>[Math.round(p[1]*1e6)/1e6, Math.round(p[0]*1e6)/1e6])); },
    openUrl(u){ this._lastUrl = u; toast('Zou openen: '+u.slice(0,40)); },
    _sms:{perm:false,contacts:false,convs:null,st:{running:false},done:false},
    _smsDemo(){ const names=['Bank','Moeder','Pakketdienst','+31 6 12345678','Tandarts']; const convs=[]; const msgs={};
      for(let i=0;i<5;i++){ const th=i+1,n=8+i*5; const l=[]; let t=Date.now()-n*36e5;
        for(let k=0;k<n;k++){ t+=Math.random()*54e5; l.push({id:k+1,me:k%3===0,t:Math.round(t),text:'Voorbeeld-sms '+(k+1)+' met '+names[i],type:k%3===0?2:1}); }
        msgs[th]=l; const last=l[l.length-1]; convs.push({thread:th,name:names[i],count:n,last:last.t,lastText:last.text}); }
      convs.sort((a,b)=>b.last-a.last); this._sms.convs=convs; this._sms.msgs=msgs; },
    smsHasPermission(){ return this._sms.perm; },
    smsRequestPermission(){ this._sms.perm=true; this._smsDemo(); setTimeout(()=>onSmsChanged(),150); },
    smsRequestContacts(){ this._sms.contacts=true; setTimeout(()=>onSmsChanged(),100); },
    smsInfo(){ const s=this._sms; return JSON.stringify({perm:s.perm,dest:this._wa.info.dest,destName:this._wa.info.destName,contacts:s.contacts,lastExport:s.done?Date.now()-3600e3:0,lastCount:s.done?31:0,total:s.perm?31:0}); },
    smsConversations(){ const s=this._sms; return JSON.stringify({conversations:s.convs||[],total:31}); },
    smsMessages(th){ return JSON.stringify((this._sms.msgs[th]||[])); },
    smsSearch(q){ const out=[]; const ql=q.toLowerCase(); const s=this._sms; for(const c of s.convs){ for(const m of s.msgs[c.thread]){ if(m.text.toLowerCase().includes(ql)) out.push({...m,name:c.name,thread:c.thread}); } } return JSON.stringify(out.slice(0,200)); },
    smsExport(){ const s=this._sms; if(!s.perm) return 'Geef eerst toegang tot sms'; if(!this._wa.info.dest) return 'Kies eerst een backup-map (Instellingen)';
      s.st={running:true,done:0,total:31}; let i=0; s.t=setInterval(()=>{ i+=8; s.st={running:true,done:Math.min(i,31),total:31}; if(i>=31){ clearInterval(s.t); s.done=true; s.st={running:false,ok:true,count:31}; } },250); return ''; },
    smsStatus(){ return JSON.stringify(this._sms.st); },
    _calls:{perm:false,contacts:false,st:{running:false},done:false,list:null},
    _callsDemo(){ const ppl=[['Moeder','06 11122233','k1',1,true],['Huisarts','010 123 4567','k3',3,false],['','+31 20 765 4321'],['Jos de Vries','010 999 8888','k2',2,false]]; const kinds=[['in','Inkomend'],['out','Uitgaand'],['missed','Gemist']]; const l=[]; let t=Date.now();
      for(let i=0;i<42;i++){ t-=Math.random()*9e6; const p=ppl[i%4], k=kinds[(i*7)%3]; l.push({name:p[0]||p[1],number:p[1],date:Math.round(t),duration:k[0]==='missed'?0:Math.round(Math.random()*900),kind:k[0],label:k[1],ck:p[2],cid:p[3],fav:p[4]}); } this._calls.list=l; },
    callsHasPermission(){ return this._calls.perm; },
    callsRequestPermission(){ this._calls.perm=true; this._calls.contacts=true; this._callsDemo(); setTimeout(()=>onCallsChanged(),150); },
    callsInfo(){ const s=this._calls; return JSON.stringify({perm:s.perm,dest:this._wa.info.dest,contacts:s.contacts,lastExport:s.done?Date.now()-3600e3:0,lastCount:s.done?42:0,total:s.perm?42:0}); },
    callsList(j){ const f=JSON.parse(j||'{}'); const all=this._calls.list||[]; const ql=(f.q||'').toLowerCase(); const nk=n=>(n||'').replace(/\D/g,'').slice(-9);
      const nums=(f.numbers||[]).map(nk);
      const c=all.filter(x=>(!f.kind||f.kind==='all'||x.kind===f.kind)&&(!ql||x.name.toLowerCase().includes(ql)||x.number.includes(ql))&&(!f.from||x.date>=f.from)&&(!f.to||x.date<f.to)
        &&(f.minDur==null||x.duration>=f.minDur)&&(f.maxDur==null||x.duration<=f.maxDur)&&(!f.who||f.who==='all'||(f.who==='contacts'?!!x.ck:f.who==='unknown'?!x.ck:!!x.fav))&&(!nums.length||nums.includes(nk(x.number))));
      const sum=k=>c.filter(x=>x.kind===k); const active=Object.keys(f).some(k=>k==='kind'?f.kind!=='all':k==='who'?f.who!=='all':k==='q'?!!f.q:true);
      return JSON.stringify({calls:c,total:all.length,count:c.length,people:new Set(c.map(x=>nk(x.number))).size,filtered:active,in:sum('in').length,out:sum('out').length,missed:sum('missed').length,
        secIn:sum('in').reduce((a,x)=>a+x.duration,0),secOut:sum('out').reduce((a,x)=>a+x.duration,0),first:c.length?c[c.length-1].date:0,last:c.length?c[0].date:0,contacts:true}); },
    contactsAddNumber(n){ toast('(contacten-app: nieuw contact met '+n+')'); },
    callsExport(j){ const s=this._calls; if(!s.perm) return 'Geef eerst toegang tot de oproepgeschiedenis'; if(!this._wa.info.dest) return 'Kies eerst een backup-map (Instellingen)';
      s.st={running:true,done:0,total:126}; let i=0; s.t=setInterval(()=>{ i+=30; s.st={running:true,done:Math.min(i,126),total:126}; if(i>=126){ clearInterval(s.t); s.done=true; s.st={running:false,ok:true,count:42}; } },250); return ''; },
    callsStatus(){ return JSON.stringify(this._calls.st); },
    _notes:'[{"id":"a1","title":"Boodschappen","text":"","updated":1759480000000,"items":[{"id":"i1","text":"Melk","done":false},{"id":"i2","text":"Brood","done":true},{"id":"i3","text":"Kaas","done":false}]}]',
    _ct:{perm:false,write:false,v:0,list:[
      {k:'k1',n:'Moeder',id:1,u:Date.now()-864e5,f:{Naam:'Moeder',Telefoon:'06 11122233 (mobiel)',Verjaardag:'1956-03-02',Favoriet:'ja'}},
      {k:'k2',n:'Jos de Vries',id:2,u:Date.now()-5*864e5,f:{Naam:'Jos de Vries',Telefoon:'010 999 8888 (werk)','E-mail':'jos@example.nl',Bedrijf:'Voorbeeld BV',Functie:'Ontwikkelaar'}},
      {k:'k3',n:'Huisarts',id:3,u:Date.now()-40*864e5,f:{Naam:'Huisarts',Telefoon:'010 123 4567',Adres:'Coolsingel 1, Rotterdam'}}],
      versions:[{v:2,t:Date.now()-864e5,count:3,added:0,removed:1,changed:1,first:false,full:true,changes:[
        {kind:'~',k:'k1',n:'Moeder',d:[['Telefoon','06 11122200 (mobiel)','06 11122233 (mobiel)'],['Verjaardag','--03-02','1956-03-02']]},
        {kind:'-',k:'k9',n:'Oude buurman',d:[['Naam','Oude buurman',''],['Telefoon','0612000000 (mobiel)','']]}]},
        {v:1,t:Date.now()-30*864e5,count:3,added:3,removed:0,changed:0,first:true,full:true,changes:[]}]},
    contactsInfo(){ const c=this._ct; return JSON.stringify({perm:c.perm,write:c.write,dest:this._wa.info.dest,lastCheck:Date.now()}); },
    contactsRequestPermission(){ this._ct.perm=true; this._ct.write=true; setTimeout(()=>onContactsChanged(),120); },
    contactsSnapshot(){ return JSON.stringify({v:0}); },
    contactsList(q){ const ql=(q||'').toLowerCase(); const c=this._ct.list.filter(x=>!ql||x.n.toLowerCase().includes(ql)||(x.f.Telefoon||'').replace(/\D/g,'').includes(ql.replace(/\D/g,'')||'#'));
      return JSON.stringify({contacts:c.map(x=>({k:x.k,id:x.id,n:x.n,u:x.u,sub:(x.f.Telefoon||x.f['E-mail']||'').split('\n')[0],fav:!!x.f.Favoriet})),total:this._ct.list.length,version:2,versionT:Date.now()-864e5}); },
    contactsDetail(k,id){ const x=this._ct.list.find(y=>y.k===k); if(!x) return '{"error":"Contact niet gevonden"}'; const h=[]; for(const v of this._ct.versions) for(const c of v.changes) if(c.k===k) h.push({v:v.v,t:v.t,kind:c.kind,d:c.d}); return JSON.stringify({k:x.k,n:x.n,u:x.u,id:x.id,f:x.f,history:h}); },
    contactsVersions(){ return JSON.stringify({versions:this._ct.versions.map(v=>({v:v.v,t:v.t,count:v.count,added:v.added,removed:v.removed,changed:v.changed,first:v.first,full:v.full}))}); },
    contactsVersion(v){ const x=this._ct.versions.find(y=>y.v==v); return x?JSON.stringify(x):'{"error":"Versie niet gevonden"}'; },
    contactsRestore(v,k){ return 'ok:Oude buurman'; },
    contactsExport(v){ if(!this._wa.info.dest) return 'Kies eerst een backup-map (Instellingen)'; return 'ok:'+this._ct.list.length; },
    contactsEdit(k,id){ toast(k?'(contacten-app: bewerken '+k+')':'(contacten-app: nieuw contact)'); },
    _tx:{files:false,calls:false,model:'',models:{base:false,small:false,parakeet:false,turbo:false},_info:{parakeet:'Weinig fouten en toch snel; herkent de taal zelf. Vraagt ruim 1 GB werkgeheugen.',turbo:'Weinig fouten, maar traag: ongeveer 4 keer zo lang als Nauwkeurig. Inspreken gebruikt daarom een sneller model als dat er is.'},st:{running:false},done:{},lang:'nl',playing:false,pos:0},
    txInfo(){ const t=this._tx; return JSON.stringify({supported:true,files:t.files,calls:t.calls,dest:this._wa.info.dest,folder:'',lang:t.lang,model:t.model,busy:t.st.running,
      models:[{id:'base',label:'Snel (57 MB)',installed:t.models.base},{id:'small',label:'Nauwkeurig (181 MB)',installed:t.models.small},{id:'parakeet',label:'Parakeet (672 MB)',info:t._info.parakeet,installed:t.models.parakeet},{id:'turbo',label:'Whisper Turbo (574 MB)',info:t._info.turbo,installed:t.models.turbo}].filter(m=>!t.oud||!m.info)}); },
    txRequestFiles(){ this._tx.files=true; setTimeout(()=>onTrChanged(),100); },
    txRequestCalls(){ this._tx.calls=true; setTimeout(()=>onTrChanged(),100); },
    txPickFolder(){}, txClearFolder(){}, txSetModel(id){ this._tx.model=id; }, txSetLang(l){ this._tx.lang=l; },
    txDownload(id){ const t=this._tx; t.dl=id; let p=0; t.st={running:true,phase:'download',pct:0}; const h=setInterval(()=>{ p+=25; t.st={running:true,phase:'download',pct:Math.min(p,100)}; if(p>=100){ clearInterval(h); t.models[id]=true; t.model=id; t.st={running:false,done:0,failed:0,stopped:false}; } },200); return ''; },
    txDeleteModel(id){ this._tx.models[id]=false; if(this._tx.half) delete this._tx.half[id]; if(this._tx.model===id) this._tx.model=''; },
    _txRecs:[{id:'a1',file:'Moeder_0611122233_20261003101500.m4a',path:'/rec/a.m4a',mtime:Date.now()-3*36e5,duration:312000,name:'Moeder',number:'06 11122233',kind:'in'},
      {id:'b2',file:'Huisarts_0101234567_20261002091000.m4a',path:'/rec/b.m4a',mtime:Date.now()-27*36e5,duration:95000,name:'Huisarts',number:'010 123 4567',kind:'out'}],
    txList(){ const t=this._tx; return JSON.stringify({recordings:this._txRecs.map(r=>Object.assign({},r,t.done[r.id]?{done:true,preview:'Hoi mam, ik bel even over zaterdag…'}:{done:false}))}); },
    txStart(paths){ const t=this._tx; if(!t.model) return 'Download eerst een spraakmodel'; const ids=this._txRecs.filter(r=>JSON.parse(paths).includes(r.path)).map(r=>r.id); let p=0;
      t.st={running:true,phase:'transcribe',pct:0,file:'opname.m4a',left:ids.length-1}; const h=setInterval(()=>{ p+=20; t.st={running:true,phase:'transcribe',pct:Math.min(p,100),file:'opname.m4a',left:0}; if(p>=100){ clearInterval(h); ids.forEach(i=>t.done[i]=true); t.st={running:false,done:ids.length,failed:0,stopped:false}; } },200); return ''; },
    txCancel(){ this._tx.st={running:false,done:0,failed:0,stopped:true}; },
    txStatus(){ return JSON.stringify(this._tx.st); },
    txGet(id){ const r=this._txRecs.find(x=>x.id===id); if(!r||!this._tx.done[id]) return '{"error":"Transcript niet gevonden"}';
      return JSON.stringify(Object.assign({},r,{callDate:r.mtime-r.duration,model:'base',segments:[{from:0,to:4000,text:'Hoi mam, ik bel even over zaterdag.'},{from:4000,to:9000,text:'Kom je om twee uur of liever later?'},{from:9000,to:15000,text:'Twee uur is prima, dan neem ik taart mee.'}]})); },
    txSearch(q){ const out=[]; for(const r of this._txRecs) if(this._tx.done[r.id] && 'kom je om twee uur of liever later?'.includes(q.toLowerCase())) out.push({id:r.id,name:r.name,mtime:r.mtime,from:4000,text:'Kom je om twee uur of liever later?'}); return JSON.stringify({results:out}); },
    txExport(id){ if(!this._wa.info.dest) return 'Kies eerst een backup-map (Instellingen)'; return 'ok:'+(id?1:Object.keys(this._tx.done).length); },
    txDelete(id){ delete this._tx.done[id]; },
    txPlay(id,ms){ this._tx.playing=true; this._tx.pos=+ms; return ''; }, txPause(){ this._tx.playing=false; },
    txPlayState(){ const t=this._tx; if(t.playing) t.pos+=400; return JSON.stringify({playing:t.playing,pos:t.pos}); }, txStop(){ this._tx.playing=false; this._tx.pos=0; },
    _rd:{favs:[],st:{status:'stopped',title:''},list:[
      {id:'a1',name:'NPO Radio 1',url:'https://icecast.omroep.nl/radio1-bb-mp3',logo:'',tags:'news,talk',codec:'MP3',bitrate:192},
      {id:'a2',name:'NPO Radio 2',url:'https://icecast.omroep.nl/radio2-bb-mp3',logo:'',tags:'pop,hits',codec:'MP3',bitrate:192},
      {id:'a3',name:'Qmusic',url:'https://example.org/qmusic',logo:'',tags:'pop,top 40',codec:'AAC',bitrate:96},
      {id:'a4',name:'Radio 538',url:'https://example.org/538',logo:'',tags:'dance,hits',codec:'AAC',bitrate:64},
      {id:'a5',name:'Sky Radio',url:'https://example.org/sky',logo:'',tags:'easy listening',codec:'MP3',bitrate:128}]},
    radioLoad(q){ const l=this._rd.list.filter(s=>!q||s.name.toLowerCase().includes(q.toLowerCase())); setTimeout(()=>onRadioStations({q:q||'',stations:l}),150); },
    radioCache(){ return '[]'; },
    radioFavorites(){ return JSON.stringify(this._rd.favs); },
    _gd: { buffer: 60, vragen: [] },
    radioGids(naam){ const soort = /^bnr(nieuwsradio)?$/i.test(String(naam || '').replace(/[^a-z0-9]/gi, '')) ? 'bnr' : '';
      return JSON.stringify({ soort, naam: soort ? 'BNR Nieuwsradio' : '', omny: !!soort, gids: true, buffer: this._gd.buffer, keuzes: [30, 60, 120, 180] }); },
    radioBufferZet(m){ if (![30, 60, 120, 180].includes(m)) return false; this._gd.buffer = m; return true; },
    radioGidsOmny(soort, prog, vraag){ this._gd.vragen.push(prog || ''); setTimeout(() => onRadioGidsOmny(soort !== 'bnr' ? { vraag, error: 'Voor deze zender zijn geen uitzendingen' } : !prog ? { vraag, programma: '', programmas: [
        { id: '55089e94-39d9-4a6f-89ce-ace6008225d3', naam: "BNR's Big Five" }, { id: 'd3634df2-278d-4663-895a-acdb00ef5b3d', naam: 'The Friday Move' }, { id: '5545a5c7-1fba-4b30-83b6-ace500d94314', naam: 'Zakendoen' }] }
      : { vraag, programma: prog, items: Array.from({ length: 18 }, (_, i) => ({ id: 'c' + i, titel: 'Uitzending ' + (i + 1), start: Date.now() - (i + 1) * 864e5, dur: 3300 + i, audio: 'https://traffic.omny.fm/d/clips/voorbeeld/' + i + '.mp3' })) }), 120); },
    radioGidsDag(naam, url, vraag){ this.radioGidsDatum(naam, url, 0, vraag); },
    radioGidsDagen(){ return JSON.stringify(Array.from({ length: 8 }, (_, i) => new Date(Math.floor(Date.now() / 3600e3) * 3600e3 - i * 864e5).toISOString().slice(0, 10))); },
    /* Zoals Java: terug = dagen vóór vandaag (0–7); een eerdere dag is dezelfde dag, zoveel dagen eerder (_gd.datums telt de vragen) */
    radioGidsDatum(naam, url, terug, vraag){ this._gd.dag = (this._gd.dag || 0) + 1; (this._gd.datums = this._gd.datums || []).push(terug);
      const n = String(naam || '').toLowerCase().replace(/[^a-z0-9]/g, ''), uur = 3600e3, h = Math.floor(Date.now() / uur) * uur - terug * 864e5;
      if (terug < 0 || terug > 7 || this._gd.fout) { setTimeout(() => onRadioGidsDag({ vraag, terug, error: 'Zo ver terug kan de gids niet' }), 60); return; }
      const blok = (namen, pad) => namen.map((x, i) => Object.assign({ van: h + (i - 4) * uur, tot: h + (i - 3) * uur, naam: x, tekst: 'Over ' + x }, pad ? { pad: '/uitzendingen/p/019d6710-1818-737e-8c77-ea290b6cd79' + i + '/dag' + terug, wie: 'Iemand' } : {}));
      const datum = new Date(h).toISOString().slice(0, 10);
      const r = n.startsWith('bnr') ? { vraag, terug, datum, bron: 'oorboekje', slug: 'BNR-Nieuwsradio', items: blok(['Ochtend', 'Zakendoen', 'Beurs', 'Big Five', 'Het Nu', 'Straks een', 'Straks twee']) }
        : n.startsWith('nporadio1') ? { vraag, terug, datum, bron: 'npo', soort: 'npo1', items: blok(['Nacht', 'Vroeg', 'Ochtend', 'Middag', 'Nu op 1', 'Later'], true) } : { vraag, terug, geen: true };
      setTimeout(() => onRadioGidsDag(r), 60); },
    radioGidsUitzending(soort, pad, vraag){ this._gd.uitz = pad; setTimeout(() => onRadioGidsUitzending(soort === 'npo1' ? { vraag, titel: 'Uitzending', audio: 'https://audio.voorbeeld.nl/' + pad.split('/')[3] + '.mp3', start: Date.now() - 4 * 3600e3, dur: 3600 } : { vraag, error: 'Deze uitzending is niet terug te luisteren' }), 60); },
    radioToggleFav(j){ const s=JSON.parse(j); const i=this._rd.favs.findIndex(f=>f.id===s.id); if(i>=0){ this._rd.favs.splice(i,1); return false; } this._rd.favs.push(s); return true; },
    _car: {addr: '', trips: false, defType: 'prive', log: [{t: Date.now() - 7200e3, lat: 51.92, lon: 4.48, acc: 12}], tripList: [{id: 't1', start: TB_TRIP[0], end: TB_TRIP[0] + 1800e3, m: 23400, type: 'zakelijk', note: 'Klant', route: '1__Rit.trk'}, {id: 't2', start: TB_TRIP[1], end: TB_TRIP[1] + 900e3, m: 8100, type: 'prive', note: '', route: ''}], locOk: true, bgLoc: false, btOk: true, battery: false, dest: true},
    carState(){ return JSON.stringify(this._car); }, carSet(a, n, t, d){ Object.assign(this._car, {addr: a, name: n, trips: t, defType: d}); },
    carParkNow(){ this._car.park = {t: Date.now(), how: 'hand', lat: 51.92, lon: 4.48, acc: 8}; setTimeout(() => onCarChanged('ok'), 50); }, carLeft(){ delete this._car.park; },
    carTripSet(id, type, note){ const t = this._car.tripList.find(x => x.id === id); if (t) { if (type != null) t.type = type; if (note != null) t.note = note; } return ''; },
    carTripDelete(id){ this._car.tripList = this._car.tripList.filter(x => x.id !== id); return ''; }, carExport(m){ setTimeout(() => onCarExport('ok:2'), 50); },
    carTripStart(){ this._car.tripActive = true; }, carTripStop(){ this._car.tripActive = false; },
    _kl: {open: false, docs: [{id: 'k1abcdef', name: 'Paspoort.pdf', mime: 'application/pdf', size: 820000, t: Date.now() - 864e5}]},
    /* Zoals Java: open meteen (vóór het antwoord) na het slotscherm (_tslot.net; _kl.vragen telt die) of met extra
     * ontgrendelen uit; anders onKluis('vraag') en vraagt het slotscherm */
    kluisUnlock(){ const k = this._kl; if (!k.open) { if (this._tsNeem('kluis')) k.vragen = (k.vragen || 0) + 1; else if (this._tslot.aan.includes('kluis')) { setTimeout(() => onKluis('vraag'), 0); return; } }
      k.open = true; setTimeout(() => onKluis(true), 0); },
    /* Zoeken in de tekst: _kl.tekst = {id: tekst}; documenten zonder tekst tellen als "nog niet gelezen" */
    kluisZoek(q){ if (!this._kl.open) { setTimeout(() => onKluisZoek('{"locked":true}'), 10); return; } const T = this._kl.tekst || {}, w = String(q).toLowerCase().split(/\s+/).filter(Boolean), hits = {}; let zonder = 0;
      for (const d of this._kl.docs) { const t = T[d.id]; if (t == null) { zonder++; continue; } const l = t.toLowerCase(); if (w.length && w.every(x => l.includes(x))) { const i = l.indexOf(w[0]); hits[d.id] = (i > 30 ? '… ' : '') + t.slice(Math.max(0, i - 30), i + 60); } }
      (this._klZoek = this._klZoek || []).push(q); setTimeout(() => onKluisZoek(JSON.stringify({ q, hits, zonder })), 20); },
    kluisTekstStand(id){ if (!this._kl.open) return ''; return (this._kl.tekstStand || {})[id] || ''; },
    kluisTekstOpnieuw(id){ if (!this._kl.open) return; (this._kl.opnieuw = this._kl.opnieuw || []).push(id); if (this._kl.tekstStand) delete this._kl.tekstStand[id]; this.kluisTekstBijwerken(); },
    bitwardenTestOpen(en){ window.__bitwardenTestOpened = en ? 'en' : 'nl'; },
    keepassOpen(en){ window.__keepassOpened = en ? 'en' : 'nl'; },
    authenticatorOpen(en){ if (window.__testPlay) return false; window.__authenticatorOpened = en ? 'en' : 'nl'; return true; },
    wachtwoordenOpen(en){ if (window.__testPlay) return false; window.__wachtwoordenOpened = en ? 'en' : 'nl'; return true; },
    kluisTekstBijwerken(){ if (!this._kl.open) return; this._klTekstStart = (this._klTekstStart || 0) + 1; const n = window.__testKluisLezen || 0; if (n) { setTimeout(() => onKluisTekst(JSON.stringify({ klaar: 0, totaal: n, bezig: true })), 10); setTimeout(() => onKluisTekst(JSON.stringify({ klaar: n, totaal: n, bezig: false })), 400); } },
    kluisList(){ return this._kl.open ? JSON.stringify({docs: this._kl.docs, left: 300000}) : '{"locked":true}'; },
    kluisAdd(){ this._kl.docs.push({id: 'k2abcdef', name: 'Polis <b>.pdf', mime: 'application/pdf', size: 1000, t: Date.now()}); setTimeout(() => onKluisChanged('ok'), 30); },
    /* Brief scannen: de pagina's in _kl.scan (zoals KluisScan in het geheugen); bewaren maakt een PDF-document met herkomst scan */
    kluisScanCamera(){ setTimeout(() => onKluisScanCamera(!!this._kl.open && !!window.__testCamera), 30); }, kluisScanCameraDone(){ this._kl.camDicht = (this._kl.camDicht || 0) + 1; },
    kluisScanWis(){ this._kl.scan = []; },
    kluisScanPagina(u){ if (!this._kl.open) return 'De kluis is weer op slot'; if (!/^data:image\/jpeg;base64,/.test(u || '')) return 'Deze foto is niet te lezen'; (this._kl.scan = this._kl.scan || []).push(u.length); return ''; },
    kluisScanBewaar(naam, map){ const n = (this._kl.scan || []).length; this._kl.scan = []; setTimeout(() => { if (!this._kl.open || !n) { onKluisScan({ error: this._kl.open ? 'Nog geen pagina\'s' : 'De kluis is weer op slot' }); return; }
      const id = 'ks' + Date.now().toString(36).slice(-8); this._kl.docs.push({ id, name: /\.pdf$/i.test(naam) ? naam : naam + '.pdf', mime: 'application/pdf', size: 90000 * n, t: Date.now(), category: map || '', source: 'scan' });
      this._kl.gescand = { naam, map, paginas: n }; onKluisScan({ id, name: naam + '.pdf' }); }, 40); },
    kluisMapHernoem(oud, nieuw){ if (!this._kl.open) return JSON.stringify({ error: 'De kluis is op slot' }); if (this._kl.error) return JSON.stringify({ error: this._kl.error }); const pad = v => String(v || '').split('/').map(x => x.trim()).filter(Boolean).join('/'), o = pad(oud), n = pad(nieuw);
      if (n.startsWith(o + '/')) return JSON.stringify({ error: 'Een map kan niet in zichzelf' }); const mee = this._kl.docs.filter(d => { const p = pad(d.category); return p === o || p.startsWith(o + '/'); });
      if (mee.some(d => (n + pad(d.category).slice(o.length)).length > 60)) return JSON.stringify({ error: 'Die naam is te lang voor de mappen die erin zitten' });
      mee.forEach(d => { d.category = n + pad(d.category).slice(o.length); }); this._kl.mapHernoemd = (this._kl.mapHernoemd || 0) + 1; return JSON.stringify({ n: mee.length }); },
    kluisDelete(id){ this._kl.docs = this._kl.docs.filter(d => d.id !== id); return ''; }, kluisRename(id, n){ const d = this._kl.docs.find(x => x.id === id); if (d) d.name = n; return ''; }, kluisClose(){ this._kl.open = false; },
    /* Documentenkluis als centrale opslag: _kl.docs krijgt versions (oudste eerst), link en source zoals Kluis.java */
    kluisStore(json){const items=JSON.parse(json).items;setTimeout(()=>{if(this._kl.storeError){onKluisStored({error:this._kl.storeError});return;}const stored=[],failed=[];for(const it of items){if(!this._kl.open){failed.push({name:it.name,error:'De kluis is weer op slot'});continue;}const f=this._pdf.outs.find(o=>o.name===it.name);if(!f){failed.push({name:it.name,error:'Bestand niet gevonden'});continue;}let d;if(it.versionOf){d=this._kl.docs.find(x=>x.id===it.versionOf);if(!d){failed.push({name:it.name,error:'Document niet gevonden'});continue;}d.versions=(d.versions||[]).concat([{blob:'v'+Date.now().toString(36)+(d.versions||[]).length,t:d.t,size:d.size,name:d.name,note:d.vnote||''}]);d.size=f.size;d.t=Date.now();d.vnote=it.note||'';}else{d={id:'doc'+Date.now().toString(36)+Math.random().toString(36).slice(2,6),name:it.title||it.name,mime:/\.jpg$/.test(it.name)?'image/jpeg':'application/pdf',size:f.size,t:Date.now(),category:it.category||''};if(it.source)d.source=it.source;if(it.link)d.link=it.link;this._kl.docs.push(d);}this._pdf.outs=this._pdf.outs.filter(o=>o.name!==it.name);stored.push({name:it.name,id:d.id,title:d.name,version:!!it.versionOf});}this._kl.stored=(this._kl.stored||[]).concat(items);onKluisStored({stored,failed});},40);},
    kluisOpen(id,version){this._kl.opened={id,version};},
    pdfKluisSluit(){if(this._pdf.info&&this._pdf.info.kluis){this._pdf.info={};}this._pdf.kluisDicht=(this._pdf.kluisDicht||0)+1;},
    kluisEdit(id){const open=this._kl.open;setTimeout(()=>{const d=this._kl.docs.find(x=>x.id===id);if(!open||!d){onKluisEdit({error:'De kluis is weer op slot'});return;}this._pdf.edited=null;const r={kind:'pdf',to:'edit',kluis:id,name:d.name.replace(/\.pdf$/,''),pages:2,revision:'rev-k'+Date.now(),lossless:true};this._pdf.info={name:r.name,pages:2,revision:r.revision,lossless:true,kluis:id};onKluisEdit(r);},30);},
    kluisShare(id,version){this._kl.shared={id,version};},
    kluisSaveAs(id,version){this._kl.savedAs={id,version};},
    kluisRestore(id,n){setTimeout(()=>{const d=this._kl.docs.find(x=>x.id===id);if(!this._kl.open||!d||!d.versions||!d.versions[n-1]){onKluisVersie({error:'Deze versie bestaat niet meer'});return;}d.versions.push({blob:'v'+Date.now().toString(36),t:d.t,size:d.size,name:d.name,note:d.vnote||''});d.t=Date.now();d.vnote='Versie '+n+' teruggezet';onKluisVersie({ok:true});},30);},
    kluisLinked(kind,ref){if(!this._kl.open)return '{"locked":true}';return JSON.stringify({docs:this._kl.docs.filter(d=>d.link&&d.link.kind===kind&&d.link.ref===ref)});},
    kluisOrganize(id,json){if(!this._kl.open)return 'De kluis is op slot';if(this._kl.error)return this._kl.error;const d=this._kl.docs.find(d=>d.id===id);if(!d)return 'Document niet gevonden';const p=JSON.parse(json);if((p.category||'').length>60||(p.note||'').length>1000)return 'Documentgegevens zijn te lang';if(p.props){const r=p.props,dat=v=>!v||/^\d{4}-\d{2}-\d{2}$/.test(v);if(!dat(r.datum)||!dat(r.verloopt))return 'Ongeldige datum';if(r.bedrag&&!/^-?\d{1,9}(\.\d{1,2})?$/.test(r.bedrag))return 'Ongeldig bedrag';const schoon={};for(const k of ['soort','partij','datum','verloopt','bedrag'])if(r[k])schoon[k]=r[k];{const g=new Set(),l=(r.labels||[]).map(x=>String(x).trim()).filter(x=>{const k=x.toLowerCase();if(!x||g.has(k))return false;g.add(k);return true;}).slice(0,12);if(l.length)schoon.labels=l;}p.props=schoon;if(!Object.keys(schoon).length){delete p.props;delete d.props;}}Object.assign(d,p);return '';},
    pdfSignatureLoad(){return JSON.stringify(this._signatureReadError?{error:this._signatureReadError}:{signature:this._signature||null});},
    pdfSignatureSave(json){if(this._signatureError)return this._signatureError;const s=JSON.parse(json);if(!sigValid(s))return 'Ongeldige handtekening';this._signature=JSON.parse(JSON.stringify(s));return '';},
    pdfSignatureDelete(){if(this._signatureError)return this._signatureError;this._signature=null;return '';},
    // Nabootsing van een gekozen foto van een handtekening: Android._sigFoto = 'annuleer', 'fout', 'leeg' (wit papier) of een eigen data-URL.
    pdfSignaturePick(token){(this._sigPicks=this._sigPicks||[]).push(token);setTimeout(()=>{
      const m=this._sigFoto;if(m==='annuleer'){onSignatureImage({cancelled:true});return;}if(m==='fout'){onSignatureImage({error:'Deze afbeelding kan niet worden geopend'});return;}
      if(typeof m==='string'&&m.startsWith('data:')){onSignatureImage({image:m});return;}
      const c=document.createElement('canvas');c.width=640;c.height=360;const x=c.getContext('2d'),g=x.createLinearGradient(0,0,640,0);g.addColorStop(0,'#f4f1e8');g.addColorStop(1,'#c9c4b8');x.fillStyle=g;x.fillRect(0,0,640,360);
      if(m!=='leeg'){x.strokeStyle=x.fillStyle='#1d2235';x.lineWidth=7;x.lineCap=x.lineJoin='round';x.beginPath();x.moveTo(70,240);x.bezierCurveTo(130,60,190,300,250,170);x.bezierCurveTo(310,60,380,280,450,180);x.lineTo(570,200);x.stroke();x.beginPath();x.arc(330,100,6,0,7);x.fill();}
      const image=c.toDataURL('image/jpeg',.92),ms=this._vgMs||20,stappen=[['lezen',0,image.length],['lezen',image.length,image.length],['verwerken',0,0]];
      // Zoals Voortgang.java: lezen, verwerken, klaar, daarna het antwoord
      const volgende=()=>{const s=stappen.shift();if(s){onVoortgang({soort:'handtekening',stap:s[0],gedaan:s[1],totaal:s[2],bestand:1,bestanden:1});setTimeout(volgende,ms);return;}
        onVoortgang({soort:'handtekening',klaar:true,bestand:1,bestanden:1});onSignatureImage({image});};
      volgende();},20);},
    _pdf: {imgs: [], outs: [], info: {}, pending: ''},
    pdfPickImages(){ const P = this._pdf; P.imgs.push({i: 0, w: 300, h: 400, thumb: 'data:image/jpeg;base64,AAAA'}, {i: 1, w: 400, h: 300, thumb: 'data:image/jpeg;base64,BBBB'}); setTimeout(() => onPdf({kind: 'images', count: 2, warn: ''}), 30); },
    pdfPickPdf(){ this._pdf.info = {name: 'Contract', pages: 8, lossless: true, revision:'pdf-' + Date.now()}; setTimeout(() => onPdf({kind: 'pdf', ...this._pdf.info}), 30); },
    pdfPickDoc(){ this._pdf.outs.unshift({name: 'Afspraak.pdf', size: 12000}); setTimeout(() => onPdf({kind: 'done', made: ['Afspraak.pdf']}), 30); },
    pdfImages(){ return JSON.stringify(this._pdf.imgs.map((m, i) => ({...m, i}))); }, pdfImageMove(i, t){ const a = this._pdf.imgs; if (t >= 0 && t < a.length) a.splice(t, 0, a.splice(i, 1)[0]); }, pdfImageRemove(i){ this._pdf.imgs.splice(i, 1); }, pdfImagesClear(){ this._pdf.imgs = []; },
    pdfMakeFromImages(a4, n){ this._pdf.lastA4 = a4; const name = (n || 'Plaatjes') + '.pdf'; this._pdf.imgs = []; this._pdf.outs.unshift({name, size: 50000}); setTimeout(() => onPdf({kind: 'done', made: [name]}), 30); },
    pdfInfo(){ return JSON.stringify(this._pdf.info); }, pdfThumb(i){ return 'data:image/jpeg;base64,CCCC'; },
    pdfEditPreview(revision,page){const c=document.createElement('canvas');c.width=300;c.height=400;const ctx=c.getContext('2d');ctx.fillStyle='white';ctx.fillRect(0,0,300,400);ctx.fillStyle='black';ctx.font='16px sans-serif';ctx.fillText('Contract · pagina '+(page+1),20,35);setTimeout(()=>onPdfEditPreview(this._pdf.previewError?{revision,page,error:this._pdf.previewError}:{revision,page,width:600,height:800,preview:c.toDataURL('image/jpeg')}),30);},
    pdfEditSave(revision,layers,name){this._pdf.edits={revision,layers:JSON.parse(layers),name};setTimeout(()=>{if(this._pdf.editError){onPdf({error:this._pdf.editError});return;}const n=(name||'Contract bewerkt')+'.pdf';this._pdf.outs.unshift({name:n,size:14000});onPdf({kind:'edited',revision,made:[n]});},60);},
    pdfFormPreview(id,page,request){const c=document.createElement('canvas');c.width=595;c.height=842;const x=c.getContext('2d');x.fillStyle='white';x.fillRect(0,0,c.width,c.height);setTimeout(()=>onPdfFormPreview(this._pdf.formPreviewError?{id,page,request,error:this._pdf.formPreviewError}:{id,page,request,width:595.276,height:841.89,preview:c.toDataURL('image/jpeg')}),30);},
    _formConcept:{}, _formConceptSaves:0,
    pdfFormConceptSave(id,json){ if(this._pdf.conceptError) return JSON.stringify({error:this._pdf.conceptError}); const o=JSON.parse(json); const t=Date.now(); this._formConcept[id]=Object.assign({format:'renes-tools-formulier-concept',version:1,id,t},o); this._formConceptSaves++; return JSON.stringify({t}); },
    pdfFormConceptLoad(id){ return JSON.stringify(this._formConcept[id]||{}); },
    pdfFormConceptDelete(id){ delete this._formConcept[id]; },
    pdfFormMake(id,layers,name,request){this._pdf.form={id,layers:JSON.parse(layers),name,request};setTimeout(()=>{if(this._pdf.formError){onPdfFormMade({id,request,error:this._pdf.formError});return;}const n=name+'.pdf';this._pdf.outs.unshift({name:n,size:24000});onPdfFormMade({id,request,name:n});},60);},
    // Zoals PdfTools.fotos: _pdf.fotoFout = foutmelding; _pdf.fotos = [{heel, pagina}] (standaard twee foto's op pagina 1 en een hele pagina 2)
    pdfFotos(){ const p = this._pdf; p.fotosGevraagd = (p.fotosGevraagd || 0) + 1; setTimeout(() => {
      if (p.fotoFout) { onPdf({error: p.fotoFout}); return; }
      const c = document.createElement('canvas'); c.width = 40; c.height = 30; const x = c.getContext('2d'); x.fillStyle = '#48c'; x.fillRect(0, 0, 40, 30);
      const lijst = (p.fotos || [{pagina: 1}, {pagina: 1}, {pagina: 2, heel: true}]).map((f, i) => ({name: p.info.name + ' foto ' + (i + 1) + '.jpg', src: c.toDataURL('image/jpeg'), pagina: f.pagina, heel: !!f.heel, breed: 1200, hoog: 800}));
      lijst.forEach(f => p.outs.unshift({name: f.name, size: 120000}));
      onPdf({kind: 'done', made: lijst.map(f => f.name), fotos: lijst, paginas: p.info.pages, afgekapt: false});
    }, 30); },
    pdfSplit(mode, r){ this._pdf.split = [mode, r]; const made = mode === 'each' ? ['Contract p1.pdf', 'Contract p2.pdf'] : ['Contract p' + r + '.pdf']; made.forEach(n => this._pdf.outs.unshift({name: n, size: 9000})); setTimeout(() => onPdf({kind: 'done', made, lossless: true}), 30); },
    pdfFromText(t, x){ this._pdf.text = [t, x]; this._pdf.outs.unshift({name: (t || 'Tekst') + '.pdf', size: 3000}); setTimeout(() => onPdf({kind: 'done', made: [(t || 'Tekst') + '.pdf']}), 30); },
    /* Documenten vergelijken (PdfCompare): A en B, tekst-, beeld- en paginaverschillen */
    _cmp:{slots:[null,null],gen:0},
    _cmpSet(slot,info){this._cmp.slots[slot]=info;this._cmp.gen++;const o={slot};['a','b'].forEach((k,i)=>{if(this._cmp.slots[i])o[k]=this._cmp.slots[i];});setTimeout(()=>onCmp(o),30);},
    cmpPick(slot){this._cmp.picked=slot;this._cmpSet(slot,{name:slot?'Contract nieuw':'Contract oud',pages:window.__testCmpPages||2,pdf:true,kluis:'',version:0});},
    cmpKluis(slot,id,version){const d=this._kl.docs.find(x=>x.id===id);if(!this._kl.open||!d){setTimeout(()=>onCmp({error:'De kluis is op slot'}),30);return;}this._cmpSet(slot,{name:d.name+(version?' · versie '+version:''),pages:2,pdf:true,kluis:id,version});},
    cmpMade(slot,name){const f=this._pdf.outs.find(o=>o.name===name);if(!f){setTimeout(()=>onCmp({error:'Bestand niet gevonden'}),30);return;}this._cmpSet(slot,{name:name.replace(/\.pdf$/,''),pages:1,pdf:true,kluis:'',version:0});},
    cmpInfo(){const o={};['a','b'].forEach((k,i)=>{if(this._cmp.slots[i])o[k]=this._cmp.slots[i];});return JSON.stringify(o);},
    cmpSwap(){this._cmp.slots.reverse();this._cmp.gen++;},
    cmpClear(){this._cmp.slots=[null,null];this._cmp.gen++;this._cmp.cleared=(this._cmp.cleared||0)+1;},
    cmpText(){setTimeout(()=>{if(!this._cmp.slots[0]||!this._cmp.slots[1]){onCmpText({error:'Kies eerst twee documenten'});return;}onCmpText(this._cmp.text||{ops:[[0,'Huurovereenkomst\nDe huur bedraagt '],[-1,'800 '],[1,'850 '],[0,'euro per maand.\n'],[0,'Regel 1\nRegel 2\nRegel 3\nRegel 4\nRegel 5\nRegel 6\nRegel 7\nRegel 8\n'],[1,'Nieuw: <b>huisdieren</b> toegestaan.\n']],weg:1,erbij:4,same:20,ocr:false,pagesA:2,pagesB:2,limited:false});},60);},
    cmpScan(){setTimeout(()=>{if(!this._cmp.slots[0]||!this._cmp.slots[1]){onCmpScan({error:'Kies eerst twee documenten'});return;}const a=this._cmp.slots[0].pages,b=this._cmp.slots[1].pages;onCmpScan({pages:Array.from({length:Math.min(a,b)},(_,i)=>({i,score:i===1?37:0})),a,b});},60);},
    cmpPage(i,mode){const c=document.createElement('canvas');c.width=500;c.height=700;const x=c.getContext('2d');x.fillStyle='#fff';x.fillRect(0,0,500,700);x.fillStyle=mode==='verschil'?'#d32f2f':'#222';x.fillRect(40,40,200,30);this._cmp.page={i,mode};setTimeout(()=>onCmpPage({i,mode,w:500,h:700,score:mode==='verschil'?37:undefined,image:c.toDataURL('image/jpeg')}),30);},
    /* Reisverzoek ondertekenen (ReisBridge): Gmail via de Google-koppeling van Facturen (this._fa.drive). _reis.mails = wat
     * Gmail vindt, _reis.paginas = maten van de bijlage (standaard het officiële formulier), _reis.calls = aanroepen. */
    _reisInit(){ return this._reis || (this._reis = { calls: [], open: false, fout: {}, paginas: [[595.276, 841.89], [595.276, 841.89]],
      mails: [{ id: '18c0a1b2c3d4e5f6', van: 'Ouder Twee <ouder.twee@example.com>', aan: 'ouder.twee@example.com', onderwerp: 'Toestemming reis <b>zomer</b>', datum: Date.now() - 86400000,
        bijlagen: [{ i: 0, naam: 'toestemming-reizen.pdf', grootte: 180000 }],
        // wat de andere ouder in de PDF invulde (PdfPlat): punten vanaf linksboven
        teksten: [{ p: 0, x: 208, y: 178.5, w: 200, h: 11, t: 'Jansen' }, { p: 0, x: 208, y: 192.5, w: 200, h: 11, t: 'Sanne' },
          { p: 0, x: 208, y: 206.5, w: 55, h: 11, t: '12-03-2016' }, { p: 0, x: 208, y: 537.5, w: 150, h: 11, t: 'Ouder' },
          { p: 0, x: 208, y: 687.5, w: 150, h: 11, t: 'Rotterdam' }, { p: 0, x: 378, y: 537.5, w: 150, h: 11, t: 'Twee' }] }], concepten: {} }); },
    reisStand(){ const r = this._reisInit(), d = (this._fa || {}).drive || {}; return JSON.stringify({ kan: true, gekoppeld: !!d.gekoppeld, gmail: !!d.rechtGmail, concept: !!d.rechtGmailConcept, open: r.open }); },
    reisZoek(dagen, woorden, afzenders, vraag){ const r = this._reisInit(); r.calls.push(['zoek', dagen, woorden, afzenders]);
      setTimeout(() => onReisZoek(r.fout.zoek ? { ok: false, fout: r.fout.zoek, vraag } : { ok: true, vraag, mails: r.mails.map(m => ({ id: m.id, van: m.van, onderwerp: m.onderwerp, datum: m.datum, bijlagen: m.bijlagen })) }), 40); },
    reisLaad(id, index, vraag){ const r = this._reisInit(); r.calls.push(['laad', id, index]); const m = r.mails.find(x => x.id === id);
      if (r.concepten[id + '-' + index]) { this.reisConceptOpen(id + '-' + index, vraag); return; } // zoals Java: een bewaard concept gaat voor
      setTimeout(() => { if (r.fout.laad || !m) { onReisLaad({ ok: false, fout: r.fout.laad || 'Deze mail is niet te lezen', vraag }); return; } r.open = true; r.mail = m;
        r.conceptId = id + '-' + index;
        onReisLaad({ ok: true, vraag, id, van: m.van, aan: m.aan, antwoordAnders: !!m.anders, onderwerp: m.onderwerp, naam: m.bijlagen[index].naam, concept: r.conceptId,
          teksten: m.teksten || [], paginas: r.paginas.map(([width, height]) => ({ width, height })) }); }, 40); },
    reisConceptBewaar(staat, vraag){ const r = this._reisInit(); r.calls.push(['conceptBewaar']); const st = JSON.parse(staat), mail = r.open && r.mail, id = r.conceptId; // zoals Java: het open formulier van nu
      setTimeout(() => { if (!mail) { onReisConceptBewaard({ ok: false, fout: 'Kies eerst het formulier uit je mail', vraag }); return; }
        if (!r.concepten[id] && Object.keys(r.concepten).length >= 10) { onReisConceptBewaard({ ok: false, fout: 'Er staan al 10 concepten. Verwijder er eerst een.', vraag }); return; }
        r.concepten[id] = { mail, staat: st, t: Date.now() }; onReisConceptBewaard({ ok: true, id, vraag }); }, 20); },
    reisConcepten(dagen){ const r = this._reisInit(); r.calls.push(['concepten', dagen]); return JSON.stringify(Object.entries(r.concepten).sort((a, b) => b[1].t - a[1].t)
      .map(([id, c]) => ({ id, van: c.mail.van, onderwerp: c.mail.onderwerp, bijlage: (c.mail.bijlagen[+id.split('-').pop()] || c.mail.bijlagen[0]).naam, t: c.t, klaar: !!c.staat.klaar, kopie: c.staat.kopieNaam || '' }))); },
    reisConceptOpen(id, vraag){ const r = this._reisInit(); r.calls.push(['conceptOpen', id]); const c = r.concepten[id];
      setTimeout(() => { if (!c) { onReisLaad({ ok: false, fout: 'Dit concept bestaat niet meer', vraag }); return; } r.open = true; r.mail = c.mail; r.conceptId = id;
        onReisLaad({ ok: true, vraag, id: c.mail.id, van: c.mail.van, aan: c.mail.aan, onderwerp: c.mail.onderwerp, naam: (c.mail.bijlagen[+id.split('-').pop()] || c.mail.bijlagen[0]).naam, concept: id, teksten: c.mail.teksten || [],
          staat: c.staat, bewaard: c.t, paginas: r.paginas.map(([width, height]) => ({ width, height })) }); }, 30); },
    reisConceptWeg(id){ const r = this._reisInit(); r.calls.push(['conceptWeg', id]); delete r.concepten[id]; },
    reisVoorbeeld(pagina, vraag){ const r = this._reisInit(); r.calls.push(['voorbeeld', pagina]); const c = document.createElement('canvas'); c.width = 300; c.height = 424;
      const x = c.getContext('2d'); x.fillStyle = 'white'; x.fillRect(0, 0, 300, 424); x.fillStyle = 'black'; x.font = '14px sans-serif'; x.fillText('Toestemming · pagina ' + (pagina + 1), 20, 30);
      setTimeout(() => onReisVoorbeeld(r.open ? { ok: true, pagina, vraag, preview: c.toDataURL('image/jpeg'), width: 600, height: 848 } : { ok: false, pagina, vraag, fout: 'Kies eerst het formulier uit je mail' }), 30); },
    reisMaak(lagen, naam, stam, vraag){ const r = this._reisInit(); const l = JSON.parse(lagen); r.calls.push(['maak', l.map(x => x.page), naam, stam]); r.lagen = l;
      setTimeout(() => { if (r.fout.maak) { onReisGemaakt({ ok: false, fout: r.fout.maak, vraag }); return; } const name = naam + '.pdf';
        this._pdf.outs = this._pdf.outs.filter(o => o.name !== name); this._pdf.outs.unshift({ name, size: 150000 }); onReisGemaakt({ ok: true, name, vraag }); }, 40); },
    reisBekijk(lagen, naam, stam, vraag){ const r = this._reisInit(); const l = JSON.parse(lagen); r.calls.push(['bekijk', l.map(x => x.page), naam, stam]);
      setTimeout(() => onReisBekijk(r.fout.bekijk ? { ok: false, fout: r.fout.bekijk, vraag } : r.open ? { ok: true, vraag } : { ok: false, fout: 'Kies eerst het formulier uit je mail', vraag }), 30); },
    reisConcept(json, vraag){ const r = this._reisInit(); const j = JSON.parse(json); r.calls.push(['concept', j]);
      setTimeout(() => onReisConcept(r.fout.concept ? { ok: false, fout: r.fout.concept, vraag } : { ok: true, id: 'r-123', vraag }), 40); },
    reisSluit(){ const r = this._reisInit(); r.calls.push(['sluit']); r.open = false; r.mail = null; },
    pdfOutputs(){ return JSON.stringify(this._pdf.outs); }, pdfPending(){ const p = this._pdf.pending; this._pdf.pending = ''; return p; },
    // Bron (Bron.java): klaarzetten voor de volgende bestandskiezer; de tests lezen _bron (wat er klaargezet werd)
    bronVolgende(json, kiezer){ if (!json) { this._bronLeeg = (this._bronLeeg || 0) + 1; return ''; } let it; try { it = JSON.parse(json); } catch(e){ return 'Onbekend bestand'; } if (!Array.isArray(it) || !it.length) return 'Kies een bestand'; if (!['pdfbeeld','pdf','pdfdoc','pdfview','idkopie','vergelijken','kluis','factuur','boek','betalen','stamgegevens','handtekening'].includes(kiezer)) return 'Onbekend bestand'; if (it.some(x => x.bron === 'kluis') && !(this._kl && this._kl.open)) return 'De kluis is op slot'; (this._bron = this._bron || []).push(it); this._bronKiezer = kiezer; return ''; },
    pdfOpen(n){ this._pdf.opened = n; }, pdfViewPick(){ this._pdf.viewPick = (this._pdf.viewPick || 0) + 1; }, pdfDefaultState(){ return JSON.stringify(this._pdf.def || {state: 'none', app: '', count: 2}); }, pdfMakeDefault(){ this._pdf.madeDefault = (this._pdf.madeDefault || 0) + 1; }, pdfShare(j){ this._pdf.shared = JSON.parse(j); }, pdfSave(n){ this._pdf.saved = n; }, pdfSaveAll(j){ setTimeout(() => onPdf({kind: 'savedAll', count: JSON.parse(j).length}), 30); }, pdfDelete(n){ this._pdf.outs = this._pdf.outs.filter(o => o.name !== n); },
    voiceStart(){ if (this._voiceErr) return this._voiceErr; this._vt = Date.now(); return ''; }, voiceStop(){ setTimeout(() => onVoiceNote(this._voiceResult || {text: 'Melk, brood en kaas'}), 50); }, voiceCancel(){}, voiceElapsed(){ return Date.now() - (this._vt || Date.now()); },
    radioSaveClip(s){ this._clip = s; setTimeout(() => onRadioClip(''), 50); },
    musicSaveFromRadio(a, t, s){ this._saved = [a, t, s]; return ''; },
    radioMoveFav(){}, radioMoveFavTo(a, b){ const f = this._rd.favs || []; if (a >= 0 && a < f.length && b >= 0 && b < f.length) f.splice(b, 0, f.splice(a, 1)[0]); },
    radioPlay(j){ if (this._cast && this._cast.active) { const st = JSON.parse(j); Object.assign(this._cast, { src: 'radio', title: st.name, key: st.url, station: st, ep: undefined, pos: 0, dur: 0, playing: true, status: 'playing' }); return; } this._take('radio'); const r=this._rd; r.st={status:'connecting',station:JSON.parse(j),title:'',info:{},recent:[]}; const playing=r.st; setTimeout(()=>{ if(r.st!==playing)return; r.st.status='playing'; if(this._ts) r.st.shift={behind:6,back:600,clip:1500}; r.st.title='Doe Maar - De Bom'; r.st.info={name:'NPO Radio 2',desc:'Gouden Uur met Gijs Staverman',genre:'Pop',site:'https://www.nporadio2.nl',br:'192',title:'Doe Maar - De Bom',artist:'Doe Maar',song:'De Bom'}; r.st.recent=[{t:Date.now(),title:'Doe Maar - De Bom'},{t:Date.now()-24e4,title:'Golden Earring - Radar Love'}]; },600); },
    radioPause(){ this._rd.st.status='paused'; }, radioResume(){ if(this._rd.st.station) { this._take('radio'); this._rd.st.status='playing'; } },
    radioStop(){ this._rd.st={status:'stopped',title:'',last:this._rd.st.station}; },
    // Doorspelen bij bellen (DoorBellen.Keuze): altijd in te stellen, ook als er niets speelt
    _bel: { over: false, gesprek: false, start: false, meld: false, apps: false, gelijk: true, pctOver: 30, pctGesprek: 30 },
    bellenStaat(){ return JSON.stringify(Object.assign({}, this._bel, { procent: [100, 70, 50, 30, 20, 10] })); },
    bellenZet(j){ const o = JSON.parse(j); Object.keys(this._bel).forEach(k => { if (typeof o[k] === typeof this._bel[k] && (typeof o[k] === 'boolean' || [100, 70, 50, 30, 20, 10].includes(o[k]))) this._bel[k] = o[k]; }); return this.bellenStaat(); },
    bellenToch(bron){ if (bron === 'radio') { this._rd.st.belVraag = 0; this.radioResume(); } else { this._pc.st.belVraag = 0; this.podResume(); } },
    radioSleep(m){ this._rd.st.sleepAt=m?Date.now()+m*6e4:0; },
    radioState(){ return JSON.stringify(this._rd.st); },
    // ----- podcasts (test) -----
    _pc: { subs: [], prog: {}, recent: [], st: { status: 'stopped' }, speed: 1, refreshed: 0, calls: [],
      top: [{ id: 'p1', feed: 'https://feeds.example.org/vandaag', title: 'Nieuws van Vandaag', author: 'Omroep X', image: 'https://img.example.org/1.jpg', genre: 'Nieuws' },
            { id: 'p2', feed: 'https://feeds.example.org/tech', title: 'Tech in 20 minuten', author: 'Rene & Co', image: '', genre: 'Technologie' }] },
    // Sleutel zoals in de app (e + 16 hex), zonder botsingen: twee keer FNV-1a over podcast-id en nummer
    _pcKey(s){ let a = 0x811c9dc5, b = 0x9747b28c; for (const ch of s) { const c = ch.charCodeAt(0); a = Math.imul(a ^ c, 16777619) >>> 0; b = Math.imul(b ^ c, 2246822519) >>> 0; }
      return 'e' + a.toString(16).padStart(8, '0') + b.toString(16).padStart(8, '0'); },
    _pcFeed(feed){ const known = this._pc.top.concat(this._pc.subs).find(p => p.feed === feed && p.id && p.title); // anders: de vaste testpodcast
      const n = known ? known.title : feed.endsWith('tech') ? 'Tech in 20 minuten' : 'Nieuws van Vandaag', id = known ? known.id : feed.endsWith('tech') ? 'p2' : 'p1';
      const items = Array.from({ length: 64 }, (_, i) => ({ key: this._pcKey(id + ':' + i), guid: 'g' + i, title: 'Aflevering ' + (64 - i) + (i === 0 ? ' <b>nieuw</b>' : ''), url: 'https://cdn.example.org/' + id + '/' + i + '.mp3',
        type: 'audio/mpeg', date: (this._pc.t0 = this._pc.t0 || Date.now()) - i * 864e5 - 36e5, dur: 1200 + i * 60, image: '', desc: 'Over aflevering ' + (64 - i) + '.\nMet een tweede regel.', ch: id === 'p1' && i % 2 === 0 ? 'https://cdn.example.org/' + id + '/' + i + '.chapters.json' : '' }));
      items.forEach(e => { const p = this._pc.prog[e.key]; if (p) { e.pos = p.p; e.done = p.done; e.pd = p.d; } });
      return { feedUrl: feed, pod: { id, feed, title: n, author: 'Omroep X', image: '', desc: 'Elke dag het belangrijkste nieuws.', link: 'https://example.org' }, items, subscribed: this._pc.subs.some(x => x.feed === feed) }; },
    podSearch(q){ this._pc.calls.push(['search', q]); setTimeout(() => onPodSearch(q === 'fout' ? { q, error: 'Geen internetverbinding' } : { q, results: this._pc.top.filter(p => p.title.toLowerCase().includes(q.toLowerCase())) }), 120); },
    podTop(){ setTimeout(() => onPodTop({ results: this._pc.top }), 80); },
    podOpen(feed, force){ this._pc.calls.push(['open', feed, force]); setTimeout(() => onPodFeed(this._pcFeed(feed)), 120); },
    podSubscribe(j){ const p = JSON.parse(j); if (!/^https?:/.test(p.feed || '')) return 'Ongeldig feed-adres'; if (!this._pc.subs.some(x => x.feed === p.feed)) this._pc.subs.push(Object.assign({ fresh: 2 }, p)); return ''; },
    podUnsubscribe(id){ this._pc.subs = this._pc.subs.filter(x => x.id !== id); },
    podSubs(){ return JSON.stringify(this._pc.subs.map(s => { if (s.hsOnbekend) return s; const l = this._pcFeed(s.feed).items.slice(0, 10); return Object.assign({ hs: l.filter(e => e.ch).length, hsVan: l.length }, s); })); },
    /* OPML (OpmlWerk): aantallen terug; __testOpml bepaalt de uitkomst van importeren, 'weg' = de kiezer weggetikt */
    _opml: [],
    opmlExport(soort){ if (!['podcasts','nieuws'].includes(soort)) return; this._opml.push('export:' + soort); const n = soort === 'podcasts' ? this._pc.subs.length : 3;
      setTimeout(() => onOpml(JSON.stringify(n ? { soort, actie: 'export', nieuw: n, al: 0, mislukt: 0 } : { soort, actie: 'export', nieuw: 0, al: 0, mislukt: 0, error: 'Er is nog niets om te exporteren' })), 30); },
    opmlImport(soort){ if (!['podcasts','nieuws'].includes(soort)) return; this._opml.push('import:' + soort); const u = window.__testOpml || { nieuw: 2, al: 1, mislukt: 0 };
      if (u !== 'weg') setTimeout(() => onOpmlBezig(soort), 5);
      const uit = u === 'weg' ? { soort, actie: 'import', nieuw: 0, al: 0, mislukt: 0, geannuleerd: true } : Object.assign({ soort, actie: 'import', nieuw: 0, al: 0, mislukt: 0, over: 0 }, u);
      // Podcasts: eerst het aantal (onOpmlVoorbeeld), toevoegen pas na opmlToevoegen(…, true)
      if (soort === 'podcasts' && u !== 'weg' && !u.error && u.nieuw > 0) { this._opmlWacht = uit; setTimeout(() => onOpmlVoorbeeld(JSON.stringify({ soort, actie: 'voorbeeld', nieuw: u.nieuw + (u.mislukt || 0) + (u.over || 0), al: u.al || 0 })), 20); return; }
      setTimeout(() => onOpml(JSON.stringify(uit)), window.__testOpmlWacht || 30); },
    _opmlWacht: null,
    opmlToevoegen(soort, ja){ if (soort !== 'podcasts') return; const uit = this._opmlWacht; this._opmlWacht = null; this._opml.push((ja ? 'ja:' : 'nee:') + soort); if (!ja) return;
      if (!uit) { setTimeout(() => onOpml(JSON.stringify({ soort, actie: 'import', nieuw: 0, al: 0, mislukt: 0, error: 'Dat lukte niet. Probeer het nog een keer.' })), 10); return; }
      setTimeout(() => onOpmlBezig(soort), 5); setTimeout(() => onOpml(JSON.stringify(uit)), window.__testOpmlWacht || 30); },
    // Zoals Podcasts.latest: nog niet beluisterd, uit alles wat je volgt, nieuwste eerst; isNew = de eerste "fresh" van een podcast
    // (zonder beschrijving: die haalt podEpDesc; niets ouder dan 60 dagen; weggehaald of uit Verder luisteren gehaald blijft weg)
    podLatest(n){ this._pc.calls.push(['latest', n]); const out = [], hid = this._pc.hidden || [], old = Date.now() - 60 * 864e5;
      this._pc.subs.forEach(s => { const f = this._pcFeed(s.feed); f.items.slice(0, 30).filter(e => !e.done && e.date >= old && !hid.includes(e.key)).forEach((e, i) => { const x = Object.assign({}, e, { isNew: i < (+s.fresh || 0) }); delete x.desc;
        out.push({ ep: x, pod: { id: f.pod.id, feed: s.feed, title: s.title || f.pod.title, author: f.pod.author, image: s.image || '', link: f.pod.link } }); }); });
      return JSON.stringify(out.map((r, i) => [r, i]).sort((a, b) => (b[0].ep.date - a[0].ep.date) || a[1] - b[1]).map(x => x[0]).slice(0, n)); },
    // Lokale AI (assistent en slim zoeken): nagebootst, zonder model
    // Slaappraat zoals SleepBridge: nachten met stukjes, luisteren en uitschrijven worden nagebootst
    _sl: { phase: '', night: '', since: 0, stopAt: 0, heard: 0, level: -60, floor: -64, txDone: 0, txTotal: 0, message: '', mic: true, notif: true, model: 'Snel (57 MB)',
      set: { sens: 2, stopAt: '07:30', transcribe: true, direct: true, keepNoise: true, keep: 14, remindAt: '', quiet: true,
        directWhen: 'accu', directBat: 40, stopBat: 15, maxAudio: 8, minFree: 500, whenFull: 'geluid', clipMax: 60, hang: 1500, pre: 2, format: 'aac', txModel: '' },
      // Zoals SleepTalk: de vaste keuzes onder Geavanceerd (Slaappraat-instellingen) en de standaard, voor reset
      _slOk: { directWhen: ['altijd', 'lader', 'accu'], whenFull: ['stop', 'geluid', 'oudste'], format: ['aac', 'wav'], txModel: ['', 'base', 'small', 'parakeet', 'turbo'], directBat: [20, 30, 40, 50, 60, 80], stopBat: [5, 10, 15, 20, 30],
        maxAudio: [1, 2, 4, 8, 0], minFree: [250, 500, 1000, 2000], clipMax: [30, 60, 120, 300], hang: [1000, 1500, 2000, 3000], pre: [1, 2, 3, 5] },
      _slDef: { directWhen: 'accu', directBat: 40, stopBat: 15, maxAudio: 8, minFree: 500, whenFull: 'geluid', clipMax: 60, hang: 1500, pre: 2, format: 'aac', txModel: '' },
      models: [{ id: 'base', label: 'Snel (57 MB)', ok: true }, { id: 'small', label: 'Nauwkeurig (181 MB)', ok: false }, { id: 'parakeet', label: 'Parakeet (672 MB)', ok: false }, { id: 'turbo', label: 'Whisper Turbo (574 MB)', ok: false }], nights: [], directWait: '', played: '', hearing: false, probeHits: 0, probeLeft: 0, notifOk: true },
    // Grootte zoals de map van een nacht: ±4 kB per seconde bewaard geluid (AAC), plus night.json
    _slBytes(n){ return 2000 + n.clips.filter(k => k.audio).reduce((a, k) => a + k.dur * 4000, 0); },
    _slSum(n){ const c = n.clips; return { bytes: this._slBytes(n), id: n.id, start: n.start, end: n.end, reason: n.reason || '', talk: c.filter(k => k.done && k.kind === 'praten').length, noise: c.filter(k => k.done && k.kind === 'geluid').length, open: c.filter(k => !k.done).length, first: (c.find(k => k.done && k.kind === 'praten') || {}).text || '', batStart: n.batStart == null ? -1 : n.batStart, batEnd: n.batEnd == null ? -1 : n.batEnd, charged: !!n.charged }; },
    // Zoals SleepService.refreshLive: tellers van de nacht die nu loopt (meteen uitschrijven)
    _slLive(){ const S = this._sl, n = S.phase === 'luistert' && S.nights.find(x => x.id === S.night), c = n ? n.clips : [], talk = c.filter(k => k.done && k.kind === 'praten'), last = talk.slice().sort((a, b) => b.t - a.t)[0] || {};
      return { talk: talk.length, noise: c.filter(k => k.done && k.kind === 'geluid').length, open: c.filter(k => !k.done && k.audio).length, text: last.text || '', at: last.t || 0, wait: n ? S.directWait || '' : '', busy: false, fin: !!S.fin }; },
    // Eén stukje uitschrijven zoals SleepTalk.transcribeClip (praten / geluid; geluid zonder woorden verliest zijn geluid)
    _slTx(k){ const S = this._sl; k.done = true; k.text = k._text || ''; k.kind = k.text ? 'praten' : 'geluid'; if (k.kind === 'geluid' && !S.set.keepNoise) k.audio = false; },
    sleepState(){ const S = this._sl; return JSON.stringify({ phase: S.phase, night: S.night, since: S.since, stopAt: S.stopAt, heard: S.heard, level: S.level, floor: S.floor, txDone: S.txDone, txTotal: S.txTotal, message: S.message, hearing: S.hearing, probeHits: S.probeHits, probeLeft: S.probeLeft, notifOk: S.notifOk, live: this._slLive(),
      mic: S.mic, notif: S.notif, model: S.model, models: S.models, set: S.set, bytes: S.nights.reduce((a, n) => a + this._slBytes(n), 0), nights: S.nights.slice().sort((a, b) => b.start - a.start).map(n => this._slSum(n)) }); },
    sleepStart(){ const S = this._sl; if (!S.mic) return 'mic'; if (!S.notif) return 'notif'; if (S.phase === 'luistert') return '';
      S.phase = 'luistert'; S.since = Date.now(); S.heard = 0; S.night = String(S.since); S.stopAt = S.set.stopAt ? S.since + 8 * 3600e3 : 0;
      S.nights.push({ id: S.night, start: S.since, end: 0, clips: [], batStart: S.bat == null ? -1 : S.bat, charged: !!S.plugged }); return ''; },
    sleepProbe(){ const S = this._sl; if (!S.mic) return 'mic'; if (!S.notif) return 'notif'; if (S.phase) return 'Slaappraat is al bezig'; S.phase = 'proef'; S.probeHits = 0; S.probeLeft = 30000; S.message = ''; return ''; },
    _slProbeEnd(){ const S = this._sl; S.phase = ''; S.message = S.probeHits ? 'Proef klaar: ' + S.probeHits + ' keer iets opgepikt. Zo pakt hij het vannacht ook op.' : 'Proef klaar: niets opgepikt.'; },
    // Na het luisteren alleen uitschrijven wat er nog over is (S.txLast = hoeveel); met S.txMs duurt dat even
    sleepStop(){ const S = this._sl; if (S.phase === 'proef') { this._slProbeEnd(); return; } if (S.phase !== 'luistert') return; const n = S.nights.find(x => x.id === S.night); if (n) { n.end = Date.now() + (S.nightMs || 0); n.reason = 'Gestopt'; n.batEnd = S.batEnd == null ? -1 : S.batEnd; } S.phase = '';
      const rest = n ? n.clips.filter(k => !k.done && k.audio) : [];
      S.txLast = 0;
      if (!S.set.transcribe || !S.model || !rest.length) return;
      if (!S.txMs) { rest.forEach(k => this._slTx(k)); S.txLast = rest.length; return; }
      S.phase = 'uitschrijven'; S.txDone = 0; S.txTotal = rest.length;
      setTimeout(() => { rest.forEach(k => { if (!k.done) this._slTx(k); }); S.txLast = rest.length; if (S.phase === 'uitschrijven' && S.night === n.id) S.phase = ''; }, S.txMs); },
    // Iets gehoord; met meteen uitschrijven (en geen reden om te wachten) is het meteen uitgeschreven. o: extra velden (bijv. { audio: false, full: true, why: 'max' })
    _slHear(text, dur, o){ const S = this._sl, n = S.nights.find(x => x.id === S.night); if (!n) return; const t = Date.now() + n.clips.length * 60e3; const k = Object.assign({ id: 'c' + t, t, dur: dur || 4, audio: true, done: false, _text: text || '' }, o || {}); n.clips.push(k); S.heard++;
      if (S.phase === 'luistert' && S.set.transcribe && S.set.direct && S.model && !S.directWait && k.audio) this._slTx(k); },
    sleepNight(id){ const n = this._sl.nights.find(x => x.id === id); return n ? JSON.stringify(n) : ''; },
    sleepDeleteNight(id){ const S = this._sl; if (id === S.night && S.phase) return; S.nights = S.nights.filter(n => n.id !== id); },
    sleepDeleteClip(id, clip){ const n = this._sl.nights.find(x => x.id === id); if (n) n.clips = n.clips.filter(k => k.id !== clip); },
    sleepSet(name, v){ const S = this._sl.set; if (name === 'sens') { if (!/^[123]$/.test(v)) return 'Ongeldig'; S.sens = +v; } else if (name === 'stopAt') { if (!/^(([01]\d|2[0-3]):[0-5]\d)?$/.test(v)) return 'Ongeldige tijd'; S.stopAt = v; }
      else if (name === 'transcribe' || name === 'keepNoise' || name === 'quiet' || name === 'direct') S[name] = v === 'true'; else if (name === 'keep') { if (!/^(7|14|30)$/.test(v)) return 'Ongeldig'; S.keep = +v; }
      else if (name === 'remindAt') { if (!/^(([01]\d|2[0-3]):[0-5]\d)?$/.test(v)) return 'Ongeldige tijd'; S.remindAt = v; }
      else if (name === 'reset') Object.assign(S, this._sl._slDef);
      else if (this._sl._slOk[name]) { const ok = this._sl._slOk[name], x = typeof ok[0] === 'number' ? (/^(0|[1-9]\d{0,3})$/.test(v) ? +v : NaN) : v; if (!ok.includes(x)) return 'Ongeldig'; S[name] = x; }
      else return 'Ongeldig'; return ''; },
    sleepTranscribe(id){ const S = this._sl, n = S.nights.find(x => x.id === id); if (!n) return 'Onbekende nacht'; if (S.phase) return 'Dat kan pas als Slaappraat klaar is met luisteren en uitschrijven'; if (!S.model) return 'model';
      S.phase = 'uitschrijven'; S.night = id; S.txDone = 0; S.txTotal = n.clips.filter(k => !k.done && k.audio).length;
      setTimeout(() => { n.clips.forEach(k => { if (!k.done && k.audio) { k.done = true; k.text = k._text || ''; k.kind = k.text ? 'praten' : 'geluid'; if (k.kind === 'geluid' && !S.set.keepNoise) k.audio = false; } }); S.phase = ''; }, S.txMs || 300); return ''; },
    sleepPlay(id, clip){ const n = this._sl.nights.find(x => x.id === id), k = n && n.clips.find(x => x.id === clip); if (!k || !k.audio) return 'Het geluid van dit stukje is er niet meer'; this._sl.played = clip; return ''; },
    sleepStopPlay(){ this._sl.played = ''; },
    // Check-in zoals CheckinBridge/CheckinStore/Checkin (periodes in de tijd van de browser); _ciNotify/_ciNotifAnswer bootsen de melding na
    _ci: { qs: [], ans: [], rem: [], seeded: false, next: 1, notifOk: true, muted: false, calOk: false, posted: {}, done: {}, previews: [], days: {}, model: 'Snel (57 MB)' },
    _ciKey(d){ return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); },
    _ciDow(d){ return (d.getDay() + 6) % 7 + 1; },
    _ciMin(t){ const m = /^(\d\d):(\d\d)$/.exec(t || ''); return m ? +m[1] * 60 + +m[2] : -1; },
    _ciWeek(d){ const t = new Date(d.getFullYear(), d.getMonth(), d.getDate() + 4 - this._ciDow(d), 12), y = t.getFullYear(), j = new Date(y, 0, 1, 12); return y + '-W' + String(Math.floor(Math.round((t - j) / 864e5) / 7) + 1).padStart(2, '0'); },
    _ciApplies(q, d){ const dow = this._ciDow(d);
      switch (q.rhythm) { case 'daily': return true; case 'workdays': return dow <= 5; case 'weekdays': case 'multi': return (q.days || []).includes(dow); case 'weekly': return dow === (q.wday || 5);
        case 'monthly': { const last = new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate(); return d.getDate() === Math.min(q.dom || 1, last); } } return false; },
    _ciQuiet(q, d){ return (q.quietWeekend && this._ciDow(d) >= 6) || (!!q.pauseUntil && this._ciKey(d) <= q.pauseUntil); },
    _ciSlots(q, from, to){
      const out = [], ts = (q.rhythm === 'multi' ? q.times.slice().sort() : q.times.slice(0, 1)).map(t => this._ciMin(t)), u0 = this._ciMin(q.until || '23:59'), u = u0 < 0 ? 1439 : u0;
      const d = new Date(from); d.setHours(0, 0, 0, 0); d.setDate(d.getDate() - 1);
      for (let g = 0; g < 4000 && d.getTime() < to; g++, d.setDate(d.getDate() + 1)) {
        if (!this._ciApplies(q, d)) continue;
        ts.forEach((m, i) => { const at = new Date(d.getFullYear(), d.getMonth(), d.getDate(), Math.floor(m / 60), m % 60).getTime(); if (at < from || at >= to) return;
          let end = u > m ? new Date(d.getFullYear(), d.getMonth(), d.getDate(), Math.floor(u / 60), u % 60).getTime() : new Date(d.getFullYear(), d.getMonth(), d.getDate() + 1, Math.floor(u / 60), u % 60).getTime();
          if (q.rhythm === 'multi' && i + 1 < ts.length) end = Math.min(end, new Date(d.getFullYear(), d.getMonth(), d.getDate(), Math.floor(ts[i + 1] / 60), ts[i + 1] % 60).getTime());
          const key = q.rhythm === 'weekly' ? this._ciWeek(d) : q.rhythm === 'monthly' ? this._ciKey(d).slice(0, 7) : q.rhythm === 'multi' ? this._ciKey(d) + 'T' + String(Math.floor(m / 60)).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0') : this._ciKey(d);
          out.push({ at, end, key, quiet: this._ciQuiet(q, d) }); });
      }
      return out; },
    _ciCurrent(q, now){ let open = null, today = null; const tk = this._ciKey(new Date(now));
      this._ciSlots(q, now - 40 * 864e5, now + 2 * 864e5).forEach(s => { if (s.at <= now && now < s.end) open = s; if (!today && s.at > now && this._ciKey(new Date(s.at)) === tk) today = s; }); return open || today; },
    _ciNext(q, after){ const s = this._ciSlots(q, after + 1, after + 400 * 864e5).find(x => !x.quiet && x.at > after); return s ? s.at : 0; },
    _ciFind(q, key){ const day = /^\d{4}-W\d{2}$/.test(key) ? ciWeekStart(key) : ciDate(/^\d{4}-\d{2}$/.test(key) ? key + '-01' : key); if (!day) return null;
      return this._ciSlots(q, day.getTime() - 2 * 864e5, day.getTime() + 33 * 864e5).find(s => s.key === key) || null; },
    _ciStatus(q, s, answered, now){ if (answered) return 'answered'; if (s.quiet) return 'quiet'; if (q.created && s.end <= q.created) return 'before'; if (now < s.at) return 'upcoming'; if (now < s.end) return 'open'; return 'missed'; },
    _ciBy(qid){ const m = {}; this._ci.ans.filter(a => a.q === qid).forEach(a => (m[a.p] = m[a.p] || []).push(a)); return m; },
    _ciSlotJson(q, s, by, now){ const a = by[s.key] || []; return { key: s.key, at: s.at, end: s.end, quiet: s.quiet, status: this._ciStatus(q, s, a.length > 0, now), answers: a.slice() }; },
    _ciStreak(q, by, now){ const st = this._ciSlots(q, now - 400 * 864e5, now + 864e5).reverse().map(s => this._ciStatus(q, s, (by[s.key] || []).length > 0, now)); let n = 0, started = false;
      for (const s of st) { if (s === 'answered') { n++; started = true; continue; } if (s === 'quiet') continue; if (!started && (s === 'upcoming' || s === 'open')) continue; break; } return n; },
    _ciSeed(){ const C = this._ci; if (C.seeded) return false; C.seeded = true; if (C.qs.length) return true; const now = Date.now();
      const t = (id, text, emoji, color, scale, rhythm, time, labels, voice) => ({ id, n: C.next++, text, emoji, color, scale, options: cedDefaults(scale), rhythm, days: [1, 2, 3, 4, 5, 6, 7], wday: 5, dom: 1, times: [time], until: '23:59', quietWeekend: false, pauseUntil: '',
        on: false, archived: false, tpl: true, perPeriod: 'one', editable: true, backfill: true, note: true, voice, labels: true, labelList: labels, created: now, updated: now });
      C.qs.push(t('voel', 'Hoe voel je je?', '🙂', 'blue', 'smileys5', 'daily', '21:00', ['slecht geslapen', 'moe', 'druk', 'ontspannen', 'gesport'], true), t('werk', 'Hoe was je werk?', '💼', 'green', 'buttons3', 'workdays', '17:30', ['druk', 'rustig', 'veel overleg', 'thuisgewerkt'], false)); return true; },
    /* Check-in als CSV: {n} = antwoorden en opmerkingen; niets = een melding */
    _ciCsv: 0,
    checkinExport(){ this._ciCsv++; this._ciSeed(); const n = this._ci.ans.length + this._ci.rem.length;
      setTimeout(() => onCheckinExport(JSON.stringify(n ? { n } : { error: 'Er is nog niets om te exporteren' })), 30); },
    checkinState(){ const C = this._ci, now = Date.now(), first = this._ciSeed();
      const qs = C.qs.map(q0 => { const q = JSON.parse(JSON.stringify(q0)), by = this._ciBy(q.id); q.total = C.ans.filter(a => a.q === q.id).length;
        if (!q.archived) { const s = this._ciCurrent(q, now); if (s) q.cur = this._ciSlotJson(q, s, by, now); q.next = this._ciNext(q, now); q.streak = this._ciStreak(q, by, now);
          q.missed7 = this._ciSlots(q, now - 7 * 864e5, now).filter(x => this._ciStatus(q, x, (by[x.key] || []).length > 0, now) === 'missed').length; }
        return q; });
      return JSON.stringify({ questions: qs, first, now, notifOk: C.notifOk, muted: C.muted, calOk: C.calOk, model: C.model }); },
    checkinSave(j){ const C = this._ci, x = JSON.parse(j), now = Date.now();
      if (!String(x.text || '').trim()) return JSON.stringify({ error: 'Vul de vraag in' });
      if (!['buttons2', 'buttons3', 'smileys5', 'score10', 'yesno', 'custom'].includes(x.scale)) return JSON.stringify({ error: 'Kies een soort antwoord' });
      const o = x.options || []; if (o.length < 2 || (x.scale === 'custom' && o.length > 7)) return JSON.stringify({ error: 'Kies 2 tot 7 antwoorden' });
      if (new Set(o.map(v => +v.value)).size !== o.length || o.some(v => isNaN(+v.value))) return JSON.stringify({ error: 'Geef elk antwoord een eigen waarde' });
      if ((x.rhythm === 'weekdays' || x.rhythm === 'multi') && !(x.days || []).length) return JSON.stringify({ error: 'Kies minstens één dag' });
      if (!(x.times || []).length) return JSON.stringify({ error: 'Kies een tijd' });
      const old = x.id ? C.qs.find(q => q.id === x.id) : null; if (x.id && !old) return JSON.stringify({ error: 'Deze vraag bestaat niet meer' });
      const q = Object.assign({}, x, { text: x.text.trim(), times: x.rhythm === 'multi' ? x.times.slice().sort() : x.times.slice(0, 1), labelList: (x.labelList || []).slice(0, 16), tpl: !!(old && old.tpl && !x.on), updated: now });
      ['cur', 'next', 'streak', 'total', 'missed7'].forEach(k => delete q[k]);
      if (old) { q.n = old.n; q.created = old.created; C.qs[C.qs.indexOf(old)] = q; } else { q.id = 'q' + now.toString(36) + C.next; q.n = C.next++; q.created = now; C.qs.push(q); }
      // Zoals CheckinNotify.changed: de periode die nu loopt telt als gemeld; een melding die er staat opnieuw tonen of weg
      const cur = this._ciCurrent(q, now); if (cur && cur.at <= now) C.done[q.id] = cur.key;
      if (C.posted[q.id] && !(q.on && !q.archived)) delete C.posted[q.id]; else if (C.posted[q.id]) C.posted[q.id].reposted = (C.posted[q.id].reposted || 0) + 1;
      C.saved = (C.saved || 0) + 1; return JSON.stringify({ id: q.id }); },
    checkinDelete(id){ const C = this._ci; C.qs = C.qs.filter(q => q.id !== id); C.ans = C.ans.filter(a => a.q !== id); C.rem = C.rem.filter(r => r.q !== id); delete C.posted[id]; return ''; },
    checkinMove(id, dir){ const qs = this._ci.qs, i = qs.findIndex(q => q.id === id), j = i + (dir < 0 ? -1 : 1); if (i < 0 || j < 0 || j >= qs.length) return; [qs[i], qs[j]] = [qs[j], qs[i]]; },
    checkinDuplicate(id){ const q = this._ci.qs.find(x => x.id === id); if (!q) return JSON.stringify({ error: 'Deze vraag bestaat niet meer' }); const c = JSON.parse(JSON.stringify(q)); delete c.id; c.text += ' (kopie)'; c.on = false; c.tpl = false; return this.checkinSave(JSON.stringify(c)); },
    checkinAnswer(j){ const C = this._ci, r = JSON.parse(j), now = Date.now(), q = C.qs.find(x => x.id === r.q), err = e => JSON.stringify({ error: e });
      if (!q) return err('Deze vraag bestaat niet meer'); if (q.archived) return err('Deze vraag is gearchiveerd');
      const note = q.note || q.voice ? String(r.note || '').slice(0, 2000) : '', labels = q.labels ? (r.labels || []).filter(l => (q.labelList || []).includes(l)) : [];
      if (r.id) { const a = C.ans.find(x => x.id === r.id); if (!a || a.q !== q.id) return err('Dit antwoord bestaat niet meer');
        if (q.editable === false && now - a.t > 15 * 60000) return err('Wijzigen staat uit bij deze vraag');
        if ('o' in r) { const o = q.options[r.o]; if (!o) return err('Onbekend antwoord'); Object.assign(a, { o: r.o, v: +o.value, l: o.label, e: o.emoji }); }
        if ('note' in r) a.note = note; if ('labels' in r) a.labels = labels; if (r.voice) a.voice = true; a.edited = now;
        return JSON.stringify({ ok: true, id: a.id, key: a.p, late: !!a.late }); }
      const o = q.options[r.o]; if (!o) return err('Onbekend antwoord');
      const s = r.p ? this._ciFind(q, r.p) : this._ciCurrent(q, now); if (!s) return err(r.p ? 'Deze periode hoort niet bij de vraag' : 'Er staat nu geen vraag open');
      if (s.at > now && this._ciKey(new Date(s.at)) !== this._ciKey(new Date(now))) return err('Deze periode is nog niet begonnen');
      const late = now >= s.end; if (late && q.backfill === false) return err('Achteraf invullen staat uit bij deze vraag');
      const have = C.ans.filter(a => a.q === q.id && a.p === s.key);
      if (q.perPeriod !== 'many' && have.length) { if (q.editable === false) return err('Al ingevuld (wijzigen staat uit bij deze vraag)');
        if (!r.replace) { const h = have[have.length - 1]; return JSON.stringify({ need: 'replace', old: ((h.e || '') + ' ' + (h.l || '')).trim() }); }
        C.ans = C.ans.filter(a => !(a.q === q.id && a.p === s.key)); }
      const a = { id: 'a' + now.toString(36) + C.ans.length + Math.floor(Math.random() * 1e4), q: q.id, p: s.key, t: now, o: r.o, v: +o.value, l: o.label, e: o.emoji, note, labels, late, src: r.src === 'notif' ? 'notif' : 'app' };
      if (r.voice && note) a.voice = true; C.ans.push(a); if (C.posted[q.id] && C.posted[q.id].key === s.key) delete C.posted[q.id];
      return JSON.stringify({ ok: true, id: a.id, key: s.key, late }); },
    checkinDeleteAnswer(id){ const C = this._ci, a = C.ans.find(x => x.id === id); if (!a) return 'Dit antwoord bestaat niet meer'; const q = C.qs.find(x => x.id === a.q);
      if (q && q.editable === false && Date.now() - a.t > 15 * 60000) return 'Wijzigen staat uit bij deze vraag'; C.ans = C.ans.filter(x => x.id !== id); return ''; },
    // Opmerkingen zoals CheckinStore.remark/remarkApply: los van het antwoord, ook bij gearchiveerd, nooit in de toekomst
    checkinRemark(j){ const C = this._ci, r = JSON.parse(j), now = Date.now(), err = e => JSON.stringify({ error: e }), text = String(r.text || '').replace(/[\u0000-\u0009\u000b-\u001f\u007f]/g, '').trim().slice(0, 2000); // MAX_REMARK
      if (r.id) { const x = C.rem.find(y => y.id === r.id); if (!x) return err('Deze opmerking bestaat niet meer'); if (!C.qs.some(q => q.id === x.q)) return err('Deze vraag bestaat niet meer');
        if (!text) return err('Schrijf iets, of kies Wissen'); x.text = text; x.edited = now; if (r.voice) x.voice = true; return JSON.stringify({ ok: true, id: x.id, key: x.p }); }
      const q = C.qs.find(x => x.id === r.q); if (!q) return err('Deze vraag bestaat niet meer');
      const key = String(r.p || ''); if (!/^(\d{4}-\d{2}-\d{2}(T\d{2}:\d{2})?|\d{4}-\d{2}|\d{4}-W\d{2})$/.test(key)) return err('Ongeldige periode');
      if (ciKeyDay(key) > this._ciKey(new Date(now))) return err('Deze periode is nog niet begonnen');
      const slot = this._ciFind(q, key), answered = C.ans.some(a => a.q === q.id && a.p === key);
      if (!slot && !answered && !C.rem.some(x => x.q === q.id && x.p === key)) return err('Deze periode hoort niet bij de vraag');
      if (key.length === 16 && slot && slot.at > now && !answered) return err('Dit moment is nog niet geweest');
      if (!text) return err('Schrijf eerst je opmerking'); if (C.rem.length >= 5000) return err('Er zijn te veel opmerkingen bewaard');
      let rid; do { rid = 'r' + now.toString(36) + Math.floor(Math.random() * 46656).toString(36); } while (C.rem.some(y => y.id === rid));
      const x = { id: rid, q: q.id, p: key, t: now, text }; if (r.voice) x.voice = true; C.rem.push(x);
      return JSON.stringify({ ok: true, id: x.id, key }); },
    checkinDeleteRemark(id){ const C = this._ci; if (!C.rem.some(r => r.id === id)) return 'Deze opmerking bestaat niet meer'; C.rem = C.rem.filter(r => r.id !== id); return ''; },
    checkinHistory(id, from, to){ const C = this._ci, q = C.qs.find(x => x.id === id), now = Date.now(); if (!q) return JSON.stringify({ error: 'Deze vraag bestaat niet meer' });
      const a = ciDate(from).setHours(0, 0, 0, 0), b = ciDate(to).setHours(0, 0, 0, 0), by = this._ciBy(id), rem = C.rem.filter(r => r.q === id).sort((x, y) => x.t - y.t);
      const slots = this._ciSlots(q, a, b).map(s => Object.assign(this._ciSlotJson(q, s, by, now), { remarks: rem.filter(r => r.p === s.key) })), keys = new Set(slots.map(s => s.key));
      const extra = C.ans.filter(x => x.q === id && !keys.has(x.p) && ciKeyDay(x.p) >= from && ciKeyDay(x.p) < to);
      const remarksExtra = rem.filter(x => !keys.has(x.p) && ciKeyDay(x.p) >= from && ciKeyDay(x.p) < to);
      const vals = slots.flatMap(s => s.answers.map(x => x.v)).concat(extra.map(x => x.v)), counts = q.options.map(o => vals.filter(v => v === +o.value).length);
      const sum = { counts, answered: slots.filter(s => s.status === 'answered').length, missed: slots.filter(s => s.status === 'missed').length, n: vals.length, streak: this._ciStreak(q, by, now),
        remarks: slots.reduce((n, s) => n + s.remarks.length, 0) + remarksExtra.length };
      if (vals.length) sum.avg = Math.round(vals.reduce((x, y) => x + y, 0) / vals.length * 100) / 100;
      return JSON.stringify({ q, slots, extra, remarksExtra, summary: sum }); },
    checkinDays(from, to){ const C = this._ci, days = {}; Object.keys(C.days).forEach(d => { if (d >= from && d < to) { const x = Object.assign({}, C.days[d]); if (!C.calOk) delete x.cal; days[d] = x; } }); return JSON.stringify({ cal: C.calOk, days }); },
    checkinPreview(id){ const C = this._ci, q = C.qs.find(x => x.id === id); if (!q) return 'Deze vraag bestaat niet meer'; if (!C.notifOk) return 'notif'; const s = this._ciCurrent(q, Date.now()); if (!s) return 'Er is nu geen periode om te beantwoorden'; C.previews.push(id); C.posted[id] = { key: s.key }; return ''; },
    /* De wekker: een melding voor de periode die nu open staat (één per moment). Geeft de knoppen (alleen bij 2 of 3 antwoorden). */
    _ciNotify(id){ const C = this._ci, q = C.qs.find(x => x.id === id); if (!q || !q.on || q.archived) return null; const s = this._ciCurrent(q, Date.now()); if (!s || s.at > Date.now()) return null;
      if (C.done[id] === s.key) return null; C.done[id] = s.key; // één melding per moment
      if (C.ans.some(a => a.q === id && a.p === s.key)) return null; C.posted[id] = { key: s.key }; return q.options.length <= 3 ? q.options.map(o => ((o.emoji || '') + ' ' + o.label).trim()) : []; },
    /* Een knop in de melding (AlarmReceiver): bewaren zonder de app te openen */
    _ciNotifAnswer(id, i){ const C = this._ci, p = C.posted[id]; if (!p) return 'geen melding'; const r = JSON.parse(this.checkinAnswer(JSON.stringify({ q: id, p: p.key, o: i, src: 'notif' }))); delete C.posted[id]; C.confirm = r.ok ? '✓ Bewaard' : (r.error || 'Was al ingevuld'); setTimeout(() => onCheckin({}), 20); return C.confirm; },
    // Apparaten (ApparatenBridge): Bluetooth, wifi, eigen netwerk, trackers, bekend en geschiedenis
    _ap: { set: { bg: false, every: 30, trackers: true, hist: true, keep: 30, away: false, home: false, homeSsid: '' },
      perms: { bt: true, wifi: true, loc: true, fine: true, bg: true, notif: true, btOn: true, btHw: true, locOn: true, sdk: 34 },
      known: {}, nets: {}, bt: null, scanning: false, find: null, findGone: false, wifiWait: 0, lanBusy: false, lanDone: false, noWifi: false, trackers: {}, hist: true, asked: [], opened: [], wiped: null },
    _apDevs(){ return [
      { key: 'a:F4:12:9A:00:11:22', addr: 'F4:12:9A:00:11:22', name: 'Galaxy Buds2 Pro', type: 'oortjes', maker: 'Samsung', rssi: -58, avg: -58, dist: 0.9, ago: 1, bonded: true, ble: true, classic: false, rotating: false, n: 1, stable: true, near: true },
      { key: 'n:jbl flip 5|87', addr: '5C:11:22:33:44:55', name: 'JBL Flip 5', type: 'speaker', maker: 'Harman (JBL)', rssi: -71, avg: -71, dist: 4.2, ago: 2, bonded: false, ble: true, classic: true, rotating: true, n: 1, stable: true, near: true },
      { key: 'g:76|apple', addr: '4A:22:33:44:55:66', name: '', type: 'apple', maker: 'Apple', rssi: -80, avg: -80, dist: 12, ago: 1, bonded: false, ble: true, classic: false, rotating: true, n: 6, stable: false, near: true },
      { key: 'a:C2:7E:01:02:03:04', addr: 'C2:7E:01:02:03:04', name: '', type: 'tracker', maker: 'Apple', rssi: -66, avg: -66, dist: 2.5, ago: 1, bonded: false, ble: true, classic: false, rotating: false, n: 1, stable: true, near: true,
        tracker: { kind: 'airtag', label: 'AirTag', sep: true, warn: true } } ]; },
    _apKnow(d){ const k = this._ap.known[d.key]; return Object.assign({}, d, { nick: k ? k.nick : '', known: !!k }); },
    apState(){ let rh = false; try { rh = !!(JSON.parse(this._regioSpots || '{}') || {}).home; } catch (e) { } return JSON.stringify({ set: Object.assign({}, this._ap.set, { homeRegio: !this._ap.set.home && rh }), perms: this._ap.perms, muted: false }); },
    apSet(j){ const o = JSON.parse(j); Object.keys(o).forEach(k => { if (['bg', 'every', 'trackers', 'hist', 'keep', 'away'].includes(k)) this._ap.set[k] = o[k]; }); return ''; },
    apBtStart(classic){ const P = this._ap.perms; if (!P.bt) return 'perm'; if (!P.btOn) return 'uit'; this._ap.scanning = true; this._ap.bt = this._apDevs(); setTimeout(() => { this._ap.scanning = false; }, 400); return ''; },
    apBt(){ return JSON.stringify({ devices: (this._ap.bt || []).map(d => this._apKnow(d)), scanning: this._ap.scanning, err: '',
      paired: this._ap.bt ? [this._apKnow({ key: 'a:00:1B:66:AA:BB:CC', addr: '00:1B:66:AA:BB:CC', name: 'Momentum 4', type: 'koptelefoon', bonded: true, near: false })] : [] }); },
    apStop(){ this._ap.scanning = false; this._ap.find = null; this._ap.lanBusy = false; },
    apFind(key){ if (!this._ap.perms.bt) return 'perm'; this._ap.find = { key, i: 0 }; return ''; },
    apFindState(key){ const f = this._ap.find; if (!f || f.key !== key) return JSON.stringify({ found: false, scanning: false });
      f.i++; if (this._ap.findGone) return JSON.stringify({ found: f.i > 1, ago: 9000, scanning: true });
      const avg = Math.min(-45, -82 + f.i * 3), meter = Math.round(Math.max(0, Math.min(100, (avg + 100) * 100 / 65)));
      return JSON.stringify({ found: true, rssi: avg, avg, meter, trend: f.i > 1 ? 1 : 0, dist: Math.round(Math.pow(10, (-59 - avg) / 22) * 10) / 10, ago: 300, scanning: true }); },
    apFindStop(){ this._ap.find = null; },
    apWifiScan(){ const A = this._ap; if (!A.perms.wifi) return JSON.stringify({ error: 'perm' }); if (A.wifiWait) return JSON.stringify({ started: false, wait: A.wifiWait }); A.wifiWait = 95; return JSON.stringify({ started: true }); },
    apWifi(){ if (!this._ap.perms.wifi) return JSON.stringify({ error: 'perm' });
      const n = (ssid, bssid, rssi, freq, ch, band, width, sec, extra) => Object.assign({ ssid, bssid, rssi, freq, ch, band, width, sec, unsafe: sec === 'open' || sec === 'wep', connected: false, maker: '', local: false, age: 4 }, extra || {});
      return JSON.stringify({ networks: [n('Thuis', '3c:a6:2f:11:22:33', -45, 2437, 6, '2,4 GHz', 20, 'wpa2', { connected: true, maker: 'AVM (FRITZ!Box)' }), n('Thuis', '3c:a6:2f:11:22:34', -52, 5180, 36, '5 GHz', 80, 'wpa3', { maker: 'AVM (FRITZ!Box)' }),
        n('Ziggo-Gast', '26:11:22:33:44:55', -68, 2412, 1, '2,4 GHz', 20, 'open', { local: true }), n('Buren', 'a0:40:a0:01:02:03', -74, 2412, 1, '2,4 GHz', 40, 'wpa2', { maker: 'Netgear' }), n('Oud', '00:11:22:33:44:55', -86, 2462, 11, '2,4 GHz', 20, 'wep'), n('', '12:34:56:78:9a:bc', -80, 5500, 100, '5 GHz', 40, 'wpa2')],
        crowd: { '2,4 GHz': { 1: 1.6, 2: 1.3, 3: 1.1, 4: 0.9, 5: 0.8, 6: 0.9, 7: 0.6, 8: 0.4, 9: 0.3, 10: 0.15, 11: 0.07, 12: 0.04, 13: 0.03 }, '5 GHz': { 36: 0.8, 100: 0.33 } }, best24: 11, newest: 4, wifiOn: true }); },
    apLanStart(ok){ const A = this._ap, cur = A.ssid || 'Thuis'; if (A.noWifi) return 'wifi'; if (!ok && !A.nets[cur] && A.set.homeSsid !== cur) return 'vraag'; if (A.lanBusy) return 'bezig'; A.lanBusy = true; setTimeout(() => { if (!A.lanBusy) return; A.lanBusy = false; A.lanDone = true; A.nets[cur] = true; }, 700); return ''; }, // net als Java: pas onthouden als de ronde klaar is
    apLanStop(){ this._ap.lanBusy = false; },
    apLan(){ const A = this._ap, done = A.lanDone || A.lanBusy, k = key => A.known[key];
      const d = (key, ip, name, kind, extra) => Object.assign({ key, ip, name, model: '', maker: '', kind, services: [], ports: [], gateway: false, self: false, mac: '', nieuw: false, first: Date.now() - 86400000 * 20, nick: k(key) ? k(key).nick : '', known: !!k(key), stable: !key.startsWith('l:i:') }, extra || {});
      const list = !done ? [] : [d('l:me', '192.168.1.37', 'Deze telefoon', 'telefoon', { self: true }), d('l:gw', '192.168.1.1', 'FRITZ!Box 7590', 'router', { gateway: true, maker: 'AVM', model: 'FRITZ!Box 7590', ports: [{ p: 80, label: 'Webpagina' }, { p: 53, label: 'DNS' }] }),
        d('l:m:woonkamer', '192.168.1.20', 'Woonkamer', 'tv', { maker: 'Google', model: 'Chromecast', services: ['Chromecast'], ports: [{ p: 8009, label: 'Chromecast' }] }),
        d('l:u:printer-1', '192.168.1.30', 'HP ENVY 6000', 'printer', { maker: 'HP', services: ['Printer'], ports: [{ p: 631, label: 'Printer (IPP)' }, { p: 9100, label: 'Printer' }] }),
        d('l:b:nas-zolder', '192.168.1.40', 'NAS-ZOLDER', 'nas', { nieuw: !k('l:b:nas-zolder'), first: Date.now() - 3600000, ports: [{ p: 445, label: 'Gedeelde map' }, { p: 5000, label: 'NAS-beheer' }] }),
        d('l:i:192.168.1.77', '192.168.1.77', '', 'apparaat', {})];
      return JSON.stringify({ devices: list, busy: A.lanBusy, phase: A.lanBusy ? 'Adressen langsgaan' : '', done: A.lanBusy ? 120 : 0, total: A.lanBusy ? 253 : 0, error: '', net: A.noWifi ? '' : 'Thuis', at: A.lanDone ? Date.now() : 0, wifi: !A.noWifi, own: A.noWifi ? '' : '192.168.1.37/24',
        cur: A.noWifi ? '' : (A.ssid || 'Thuis'), trusted: !A.noWifi && (!!A.nets[A.ssid || 'Thuis'] || A.set.homeSsid === (A.ssid || 'Thuis')) }); },
    _apTrackerDemo(){ const t = Date.now(); this._ap.trackers['C2:7E:01:02:03:04'] = { id: 'C2:7E:01:02:03:04', key: 'a:C2:7E:01:02:03:04', kind: 'airtag', label: 'AirTag', first: t - 50 * 60000, last: t - 60000, places: 3, minutes: 42, follows: true, warned: t - 5 * 60000, status: '', rssi: -66 }; },
    apTrackers(){ return JSON.stringify({ list: Object.values(this._ap.trackers), bg: this._ap.set.bg, on: this._ap.set.trackers, perm: this._ap.perms.notif }); },
    apTrackerSet(id, st){ const t = this._ap.trackers[id] || (this._ap.trackers[id] = { id, key: 'a:' + id, kind: '', label: 'Tracker', first: Date.now(), last: Date.now(), places: 0, minutes: 0, follows: false });
      t.status = st; if (st) { t.follows = false; t.places = 0; } if (st === 'mine') this._ap.known['a:' + id] = { nick: 'Mijn tracker', type: 'tracker', name: '' }; },
    apKnown(key, nick, type, name){ if (!/^(a|n|l):/.test(key || '')) return 'Dit apparaat is niet terug te herkennen (het wisselt van adres en heeft geen naam)'; if (!nick) delete this._ap.known[key]; else this._ap.known[key] = { nick, type, name }; return ''; },
    apHistory(){ const A = this._ap, t = Date.now();
      const mine = Object.keys(A.known).map(k => ({ key: k, nick: A.known[k].nick, name: A.known[k].name, type: A.known[k].type, last: k === 'a:F4:12:9A:00:11:22' ? t - 2 * 3600000 : 0, place: k === 'a:F4:12:9A:00:11:22' ? '51.92,4.48' : '', days: 3, known: true }));
      const home = A.hist && !A.set.away ? [{ key: 'n:sonos move|1447', name: 'Sonos Move', type: 'speaker', maker: 'Sonos', first: t - 20 * 86400000, last: t - 3600000, place: 'thuis', homeDays: 18, awayDays: 0, days: 18 }] : [];
      const away = A.hist ? [{ key: 'n:fietscomputer|135', name: 'Fietscomputer', type: 'sport', maker: 'Garmin', first: t - 9 * 86400000, last: t - 86400000, place: '51.90,4.46', homeDays: 0, awayDays: 6, days: 6 }] : [];
      return JSON.stringify({ mine, home, away, count: A.hist ? 14 : 0, keep: A.set.keep }); },
    apHome(clear){ if (clear) { this._ap.set.home = false; this._ap.set.homeSsid = ''; return ''; } if (!this._ap.perms.loc) return 'perm'; this._ap.set.home = true; this._ap.set.homeSsid = 'Thuis'; return ''; },
    apWipe(all){ this._ap.wiped = all; this._ap.trackers = {}; this._ap.hist = false; this._ap.lanDone = false; if (all) { this._ap.known = {}; this._ap.set.home = false; this._ap.set.homeSsid = ''; } return ''; },
    apPerm(k){ const A = this._ap, P = A.perms; A.asked.push(k); if (k === 'nearby') { P.bt = true; P.wifi = true; P.loc = true; P.fine = true; } if (k === 'bgloc') P.bg = true; if (k === 'notif') P.notif = true; setTimeout(() => onApChanged(), 50); },
    apOpenSettings(w){ this._ap.opened.push(w); if (w === 'bt') this._ap.perms.btOn = true; if (w === 'loc') this._ap.perms.locOn = true; setTimeout(() => onApChanged(), 50); },
    _ai: { st: { klein: { state: 'none' }, groot: { state: 'none' }, klein35: { state: 'none' }, groot35: { state: 'none' }, zoek: { state: 'none' } }, chat: 'klein', wifiOnly: true, notes: true, chats: [], ram: 8e9, calls: [], seq: 0,
      mem: [], learnFacts: ['Woont in Rotterdam.'],
      src: { notes: true, tx: true, sms: false, wa: false, calls: false, contacts: false, sleep: false, checkin: false, gebruik: false, apparaten: false, agenda: false }, perm: { notes: true, tx: true, sms: true, wa: false, calls: true, contacts: false, sleep: true, checkin: true, gebruik: true, apparaten: true, agenda: true },
      // [id, naam, beschrijving, grootte, vervangt, waarom, aangeraden geheugen] zoals LocalAi.MODELS
      models: [['klein', 'Klein en snel', 'Qwen3 1.7B · werkt op de meeste telefoons', 1282439584], ['groot', 'Groter en slimmer', 'Qwen3 4B · beter Nederlands, trager', 2497280256, '', '', 7.5e9],
        ['klein35', 'Klein en snel (Qwen3.5)', 'Qwen3.5 2B · werkt op de meeste telefoons', 1396198496, 'klein', 'Nieuwer en beter in Nederlands, iets groter (1,4 GB)'],
        ['groot35', 'Groter en slimmer (Qwen3.5)', 'Qwen3.5 4B · beter Nederlands, trager, 8 GB geheugen aangeraden', 3013027808, 'groot', 'Nieuwer en slimmer, groter (3,0 GB)', 7.5e9],
        ['zoek', 'Slim zoeken', 'Qwen3-Embedding 0.6B · zoeken op betekenis', 639150592]],
      reply: 'Hallo! Ik ben je **assistent**.\n- Eén\n- Twee' },
    _aiReady(id){ return this._ai.st[id].state === 'ready'; },
    // Zoals LocalAi.chatModel: het gekozen model, of anders het eerste taalmodel dat klaar is
    _aiChat(){ const A = this._ai; if (this._aiReady(A.chat)) return A.chat; const m = A.models.find(x => x[0] !== 'zoek' && this._aiReady(x[0])); return m ? m[0] : A.chat; },
    aiState(){ const A = this._ai; return JSON.stringify({ supported: true, engine: true, ram: A.ram, chat: this._aiChat(), wifiOnly: A.wifiOnly, notes: A.notes, voiceSend: A.voiceSend === true, speakVoice: !!A.speakVoice, talkSpeak: A.talkSpeak !== false, talkAuto: A.talkAuto !== false, talkBarge: A.talkBarge !== false, delen: A.delen !== false, cfg: Object.assign({}, this._aiCfgDef, A.cfg), memCount: A.mem.length, loaded: '', busy: !!A.busy, src: Object.assign({}, A.src), perm: Object.assign({}, A.perm),
      models: A.models.map(m => Object.assign({ id: m[0], label: m[1], desc: m[2], size: m[3], embed: m[0] === 'zoek', ctx: m[0] === 'groot' ? 3072 : m[0] === 'zoek' ? 1024 : 4096 }, m[4] ? { replaces: m[4], news: m[5] || '' } : {}, m[6] ? { ram: m[6] } : {}, A.st[m[0]] || { state: 'none' })), orphans: A.orphans || 0,
      index: this._aiReady('zoek') ? { items: 3, chunks: 7, at: Date.now() - 6e4, stale: false } : undefined }); },
    aiDownload(id){ const A = this._ai, m = A.st[id]; if (!m) return 'Onbekend model'; A.calls.push(['dl', id]);
      Object.assign(m, { state: 'running', bytes: 0, total: 1e9 }); setTimeout(() => { m.bytes = 5e8; }, 200);
      setTimeout(() => { Object.assign(m, { state: 'verifying', pct: 40 }); }, 450); setTimeout(() => { A.st[id] = { state: 'ready' }; onAiModels(''); }, 700); return ''; },
    aiDelete(id){ this._ai.st[id] = { state: 'none' }; }, aiUse(id){ this._ai.chat = id; }, aiPref(n, on){ const A = this._ai; if (/^src_/.test(n)) { const k = n.slice(4); if (!(k in A.src)) return; A.src[k] = on; A.calls.push(['src', k, on]); if (this._aiReady('zoek')) { setTimeout(() => onAiIndex({ busy: true, done: 1, total: 3 }), 40); setTimeout(() => onAiIndex({ items: 4, chunks: 9, at: Date.now(), quiet: true }), A.idxMs || 150); } return; } if (['wifiOnly', 'notes', 'voiceSend', 'speakVoice', 'talkSpeak', 'talkAuto', 'talkBarge', 'delen'].includes(n)) A[n] = on; },
    // Modellen beheren: zoals Models.json (taalmodellen, zoekmodel en de spraakmodellen)
    _md: { free: 20e9, online: true, metered: false, last: {}, leftovers: 0, txBusy: false, tts: { state: '', engine: '' }, ttsNext: { state: 'ok', engine: 'Spraakservices van Google' }, calls: [] },
    ttsCheck(){ const D = this._md; D.calls.push('ttsCheck'); D.tts = { state: 'checking', engine: '' }; setTimeout(() => { D.tts = Object.assign({}, D.ttsNext); onAiModels(''); }, 120); },
    ttsSettings(){ this._md.calls.push('ttsSettings'); }, ttsInstall(){ this._md.calls.push('ttsInstall'); }, aiResume(){ this._md.calls.push('aiResume'); },
    modelsState(){ const A = this._ai, D = this._md, T = this._tx, chat = this._aiChat();
      const ai0 = JSON.parse(this.aiState()).models;
      const ai = ai0.map(m => Object.assign(m, { key: 'ai:' + m.id, kind: m.embed ? 'zoek' : 'ai', last: D.last['ai:' + m.id] || 0, inUse: m.state === 'ready' && (m.embed || m.id === chat), version: m.desc.split(' · ')[0] },
        (ai0.find(x => x.replaces === m.id) || {}).id ? { newer: ai0.find(x => x.replaces === m.id).id } : {}));
      const sp = [['base', 'Spraakmodel Snel', 59707625, 'Whisper base, OpenAI 2022'], ['small', 'Spraakmodel Nauwkeurig', 190085487, 'Whisper small, OpenAI 2022'],
        ['parakeet', 'Spraakmodel Parakeet', 671607391, 'Parakeet TDT 0.6B v3, NVIDIA 2025 (CC BY 4.0)'], ['turbo', 'Spraakmodel Whisper Turbo', 574041195, 'Whisper large-v3-turbo, OpenAI 2024']].map(([id, label, size, version]) => {
        const ready = !!T.models[id], half = ready ? 0 : (T.half || {})[id] || 0, run = !ready && T.st.running && T.st.phase === 'download' && T.dl === id;
        return { id, key: 'spraak:' + id, kind: 'spraak', label, desc: 'Spraak naar tekst · ' + (id === 'parakeet' ? 'Parakeet' : 'whisper ' + id), version, info: t(T._info[id] || ''), ram: T._info[id] ? 5e9 : 0, size, last: D.last['spraak:' + id] || 0, state: ready ? 'ready' : run ? (T.wacht ? 'paused' : 'running') : half ? 'paused' : 'none', ...(run && T.wacht ? { reason: t(T.wacht), waiting: true } : {}), inUse: ready && T.model === id, bytes: run ? size * (T.st.pct || 0) / 100 : half, total: size }; });
      const all = ai.concat(sp), used = all.filter(m => m.state === 'ready').reduce((a, m) => a + m.size, 0);
      return JSON.stringify({ free: D.free, online: D.online, metered: D.metered, wifiOnly: A.wifiOnly, supported: true, txBusy: D.txBusy, models: all, used, leftovers: (A.orphans || 0) + (D.leftovers || 0), ram: A.ram, tts: D.tts, speech:JSON.parse(this.speechModels()), engines: { ai: 'llama.cpp v1.2.0', zoek: 'llama.cpp v1.2.0', spraak: 'whisper.cpp 1.9.6, Parakeet: sherpa-onnx 1.13.8' } }); },
    modelsClean(){ const n = (this._ai.orphans || 0) + (this._md.leftovers || 0); this._ai.orphans = 0; this._md.leftovers = 0; return String(n); },
    aiIndexStop(){ this._ai.calls.push(['indexStop']); },
    aiIndexAuto(){ this._ai.calls.push(['indexAuto']); },
    // Zoals AiBridge: bezig tot het antwoord (of het stoppen) helemaal klaar is; een tweede vraag intussen wordt geweigerd
    aiChat(j){ const A = this._ai, r = JSON.parse(j); A.asked = (A.asked || 0) + 1; if (A.busy) { A.refused = (A.refused || 0) + 1; return 'De assistent is nog bezig'; } A.last = r; A.busy = true;
      const words = A.reply.split(/(?<= )/); let i = 0;
      // Geheugen zoals LocalAi: "onthoud …" meteen, anders na het antwoord kijken wat er te leren valt
      const cfg = Object.assign({}, this._aiCfgDef, A.cfg), q = r.messages[r.messages.length - 1].content, memOn = cfg.mem !== 'uit';
      const turn = ++A.seq;
      if (A.learningNow) A.learnStop = true; // een nieuwe vraag stopt het leren (zoals LocalAi.chat)
      const rem = /^\s*onthoud\b[\s,]*(?::|dat\b)\s*(.+)$/i.exec(q), fg = rem ? null : /^\s*vergeet\b[\s,]*(?::|dat\b)\s*(.+)$/i.exec(q);
      if (rem && memOn) { const res = JSON.parse(this.aiMemAdd(rem[1], 'gevraagd', r.chat, r.title)); onAiMemory({ saved: [res], explicit: true, pre: true, turn }); }
      if (fg && memOn) { const w = fg[1].toLowerCase(), m = A.mem.find(x => w.split(/\s+/).filter(v => v.length > 3).some(v => x.text.toLowerCase().includes(v)));
        if (m) A.mem = A.mem.filter(x => x !== m); onAiMemory(Object.assign({ forgot: m ? m.text : '', pre: true, turn }, m ? { forgotItem: m } : {})); }
      const used = memOn ? A.mem.length : 0, learn = memOn && !rem && !fg && cfg.learn !== 'uit' && /\b(ik|mijn)\b/i.test(q) && !(r.notes && this._aiReady('zoek')) && !r.messages.some(m => m.oth);
      // Acties zoals LocalAi/AiActions: de regel [[herinnering: JJJJ-MM-DD UU:MM | tekst]] eruit, en als voorstel mee
      const act = this._aiAct(A.reply, r.noAct || r.messages.some(m => m.att)), wantAct = act.wanted(q), lrn = learn && !wantAct && !r.noLearn;
      if (wantAct || r.settings) onAiActWanted();
      const set = this._aiSet(A.reply, r.settings); // instellingen zoals LocalAi/AiSettings
      const tick = () => { if (i < words.length) { onAiToken(words[i++]); A.timer = setTimeout(tick, A.tokMs || 60); } else { A.timer = null; A.busy = false; onAiDone(Object.assign({ done: true, n: words.length, turn }, used ? { mem: used } : {}, lrn ? { learning: true } : {}, wantAct && act.clean != null ? { clean: act.clean } : {}, act.action && wantAct ? { action: act.action } : {}, set.clean != null ? { clean: set.clean } : {}, set.list.length ? { settings: set.list } : {}));
        if (lrn) { A.learningNow = true; setTimeout(() => onAiMemory({ thinking: true, turn }), 20); setTimeout(() => {
          A.learningNow = false;
          if (A.learnStop) { A.learnStop = false; onAiMemory({ none: true, stopped: true, turn }); return; }
          if (cfg.learn === 'vanzelf') onAiMemory({ saved: A.learnFacts.map(f => JSON.parse(this.aiMemAdd(f, 'geleerd', r.chat, r.title))), turn }); else onAiMemory({ ask: A.learnFacts.slice(), turn }); }, A.learnMs || 150); } } };
      if (r.notes && this._aiReady('zoek')) { onAiStatus('Zoeken in je gegevens…'); onAiSources([{ kind: 'notes', id: (notesGet()[0] || {}).id || 'x', title: 'Garage', snip: 'APK in maart', score: 0.61 }].concat(this._ai.src.sms ? [{ kind: 'sms', id: '7', title: 'Jos', snip: '[1 okt] Jos: de garage belt morgen', score: 0.5 }] : [])); }
      A.timer = setTimeout(() => { onAiStatus(''); tick(); }, 120); return ''; },
    // Zoals AiSettings: de regels [[instelling: id = waarde]] eruit; alleen meegestuurde instellingen met een bekende waarde
    _aiSet(reply, offer){
      const out = { list: [] }; if (!Array.isArray(offer)) return out;
      const re = /`*\[\[\s*instelling\s*:\s*([^\]\n]*)\]\]`*/gi; let m;
      while ((m = re.exec(reply))) { const p = m[1].split('='), id = (p[0] || '').trim().toLowerCase(), v = (p[1] || '').trim().toLowerCase(), e = offer.find(x => x.id === id);
        const val = e && !e.safe && (e.type === 'tijd' ? (/^\d{1,2}[:.]\d{2}$/.test(v) ? v.replace('.', ':').padStart(5, '0') : null) : ((e.vals || []).find(x => x[0].toLowerCase() === v || String(x[1]).toLowerCase() === v) || [])[0]);
        if (val != null && val !== e.cur) out.list.push({ id, value: val }); }
      if (re.test(reply) || out.list.length || /\[\[\s*instelling/i.test(reply)) out.clean = reply.replace(/`*\[\[\s*instelling\s*:[^\]\n]*\]\]`*/gi, '').replace(/\n{3,}/g, '\n\n').trim();
      return out;
    },
    _aiAct(reply, noAct){
      const out = { wanted: q => !noAct && /herinner|notitie|noteer|agenda|remind/i.test(q) && !/^\s*(onthoud|vergeet)\b/i.test(q) };
      const mt = /`*\[\[\s*(herinnering|notitie|agenda)\s*:\s*([^\]\n]*)\]\]`*/i.exec(reply);
      if (!mt) return out;
      out.clean = reply.replace(mt[0], '').replace(/\n{3,}/g, '\n\n').trim();
      const type = mt[1].toLowerCase(), f = mt[2].split('|').map(x => x.trim());
      if (type === 'notitie') { out.action = { type, title: f.length > 1 ? f[0] : f[0].slice(0, 60), text: f.length > 1 ? f.slice(1).join(' | ') : '', need: '', src: 'model' }; return out; }
      const d = /^(\d{4})-(\d\d)-(\d\d)(?:\s+(\d\d):(\d\d))?$/.exec(f[0] || ''), day = d ? new Date(+d[1], d[2] - 1, +d[3]).getTime() : 0;
      const at = d && d[4] ? new Date(+d[1], d[2] - 1, +d[3], +d[4], +d[5]).getTime() : 0, ok = at > Date.now() + 30000;
      out.action = { type, title: f[1] || '', text: '', src: 'model', need: ok ? '' : day && !at && type === 'agenda' ? '' : day && !at ? 'tijd' : 'datum' };
      if (ok) { out.action.at = at; out.action.day = day; } else if (day && !at) { out.action.day = day; if (type === 'agenda') out.action.allDay = true; }
      return out;
    },
    _speech:{voice:'tts-nl-ronnie',speed:1,background:false,supported:true,active:null,said:[],ms:500,voices:[{id:'tts-nl-ronnie',label:'Ronnie · Nederlands',language:'nl',state:'ready',size:21158108,bytes:0},{id:'tts-en-ljspeech',label:'LJ Speech · Engels',language:'en',state:'none',size:21090429,bytes:0},{id:'tts-nl-dii',label:'Dii · Nederlands',language:'nl',state:'none',size:67203791,bytes:0,quality:'best',nc:true},{id:'tts-nl-miro',label:'Miro · Nederlands',language:'nl',state:'none',size:67169101,bytes:0,quality:'best',nc:true},{id:'tts-nl-pim',label:'Pim · Nederlands',language:'nl',state:'none',size:67240538,bytes:0,quality:'goed'}]},
    speechModels(){const s=this._speech,rk=v=>v.quality==='best'?2:v.quality==='goed'?1:0,lang={};for(const l of ['nl','en']){const ok=s.voices.filter(v=>v.language===l&&v.state==='ready'),p=ok.find(v=>v.id===(s.langPref||{})[l]);const b=p||ok.sort((a,b)=>rk(b)-rk(a))[0];if(b)lang[l]=b.id;}
      return JSON.stringify({...s,active:undefined,said:undefined,langPref:undefined,lang,voices:s.voices.map(v=>({quality:'compact',...v,timer:undefined,label:t(v.label),selected:v.state==='ready'&&v.id===s.voice})),engine:'sherpa-onnx 1.13.8 · Piper VITS'});},
    speechConfigure(voice,speed,background){if(!Number.isFinite(speed)||speed<.6||speed>1.8||voice&&!this._speech.voices.some(v=>v.id===voice))return 'Kies een stem en een snelheid tussen 0,6 en 1,8';if(voice){this._speech.voice=voice;const lv=this._speech.voices.find(v=>v.id===voice);this._speech.langPref={...(this._speech.langPref||{}),[lv.language]:voice};}this._speech.speed=speed;this._speech.background=background;return '';},
    speechDownload(id){const v=this._speech.voices.find(v=>v.id===id);if(!v)return 'Onbekende stem';v.state='running';v.bytes=0;v.timer=setTimeout(()=>{v.state='ready';v.bytes=v.size;if(!this._speech.voice)this._speech.voice=id;onAiModels('');},this._speech.downloadMs||150);return '';},
    speechDownloadStop(id){const v=this._speech.voices.find(v=>v.id===id);if(v){clearTimeout(v.timer);v.state='paused';}},
    speechDelete(id){const v=this._speech.voices.find(v=>v.id===id);if(v){clearTimeout(v.timer);v.state='none';v.bytes=0;}if(this._speech.voice===id)this._speech.voice='';this.speechStop(this._speech.active?.request);},
    _speechEvent(state){const s=this._speech,a=s.active;if(!a)return;if(['done','stopped','error'].includes(state))s.active=null;else a.state=state;const {segs,seg,...ev}=a;onSpeech({...ev,state});if(a.source==='ai'){if(state==='playing'&&!a.begun){a.begun=true;onAiSpeak({state:'start',id:a.request});}else if(['done','stopped','error'].includes(state)){if(this._tts.cur===a.request)this._tts.cur='';onAiSpeak({state:state==='stopped'?'stop':state,id:a.request});}}},
    speechStart(text,request,source,markdown){const s=this._speech;this.speechStop(s.active?.request);s.said.push({text,request,source,markdown,voice:s.voice});s.active={request,source,state:'loading'};this._speechEvent('loading');const duration=s.ms;s.timer=setTimeout(()=>{if(s.active?.request!==request)return;this._speechEvent('playing');s.timer=setTimeout(()=>{if(s.active?.request===request)this._speechEvent('done');},duration);},20);},
    /* Boeken zin voor zin (ReadAloud.segments, in JS als erSegments): 'playing' met [offset, end) van de zin; verder met _speechTick() (de test bepaalt het tempo). */
    _speechSegs(text,from){return erSegments(text,from,220);}, // dezelfde zinnen als ReadAloud.segments (74c-ereader-lezen.js)
    _speechAt(chapter,offset){const a=this._speech.active,text=(this._erTexts[a.book]||[])[chapter]||'';a.chapter=chapter;a.segs=this._speechSegs(text,offset);a.seg=0;const x=a.segs[0]||[offset,offset];a.offset=x[0];a.end=x[1];},
    _speechEmit(state,extra){const a=this._speech.active;if(!a)return;onSpeech({request:a.request,source:a.source,state,book:a.book,chapter:a.chapter,offset:a.offset,end:a.end,...(extra||{})});},
    speechBook(book,chapter,offset,request){const s=this._speech;this.speechStop(s.active?.request);const text=(JSON.parse(this.ereaderChapter(book,chapter)).text||'');s.said.push({text:text.slice(offset),request,source:'reader',book,chapter,offset,voice:s.voice});
      s.active={request,source:'reader',state:'loading',book,chapter,offset,end:offset};this._speechEvent('loading');
      if(!s.voice){setTimeout(()=>{if(s.active?.request===request){s.active.error='Kies eerst een stem bij Spraak';s.active.code='voice_missing';this._speechEvent('error');}},20);return;}
      this._speechAt(chapter,offset);s.timer=setTimeout(()=>{if(s.active?.request===request)this._speechEvent('playing');},20);},
    _speechTick(){const s=this._speech,a=s.active;if(!a||a.source!=='reader'||a.state!=='playing')return;
      const len=((this._erTexts[a.book]||[])[a.chapter]||'').length;this.ereaderReadPosition(a.book,a.chapter,len?a.end/len:0,a.end);this._speechEmit('progress',{offset:a.end});
      if(a.seg+1<a.segs.length){a.seg++;[a.offset,a.end]=a.segs[a.seg];this._speechEvent('playing');return;}
      const b=this._erBooks.find(x=>x.id===a.book)||{};let next=-1;for(let c=a.chapter+1;c<(b.chapters||[]).length;c++)if(!b.linear||b.linear[c]!==false){next=c;break;}
      if(next<0){this._speechEvent('done');return;}
      this._speechAt(next,0);this.ereaderReadPosition(a.book,next,0,0);this._speechEmit('chapter',{offset:0,end:0});if(s.active===a)this._speechEvent('playing');},
    speechPause(request,paused){const s=this._speech;if(s.active?.request!==request)return;clearTimeout(s.timer);this._speechEvent(paused?'paused':'playing');if(!paused&&s.active.source!=='reader')s.timer=setTimeout(()=>{if(s.active?.request===request)this._speechEvent('done');},s.ms);},
    speechNotifAsk(){this._speech.notifAsked=(this._speech.notifAsked||0)+1;return false;},
    speechStop(request){const s=this._speech;if(!s.active||request!==s.active.request)return;clearTimeout(s.timer);this._speechEvent('stopped');},
    speechState(){const a=this._speech.active;if(!a)return JSON.stringify({active:false});const {segs,seg,...ev}=a;return JSON.stringify({active:true,...ev});},
    // Voorlezen zoals AiSpeech: start, klaar (na _tts.ms), stoppen; of een fout (_tts.err)
    _tts: { said: [], stops: 0, ms: 400, cur: '' },
    aiSpeak(text,id){if(text.length>30000){setTimeout(()=>onAiSpeak({state:'error',id,error:'Deze tekst is te lang om in één keer voor te lezen'}),0);return;}const t=this._tts;t.said.push(text);if(t.err){setTimeout(()=>onAiSpeak({state:'error',id,error:t.err}),20);return;}t.cur=id;const sp=this._speech;
      // Zoals SystemSpeech: zonder lokale stem de stem van Android die zonder internet werkt (of geen: voice_missing)
      if(!(sp.voice&&sp.voices.some(v=>v.id===sp.voice&&v.state==='ready'))){t.system=(t.system||0)+1;if(t.noSystem){t.cur='';setTimeout(()=>onAiSpeak({state:'error',id,system:true,code:'voice_missing',error:'Je telefoon heeft geen voorleesstem die zonder internet werkt. Download een lokale stem bij Instellingen → Spraak.'}),20);return;}
        t.sysTimer=setTimeout(()=>{if(t.cur!==id)return;onAiSpeak({state:'start',id,system:true});t.sysTimer=setTimeout(()=>{if(t.cur===id){t.cur='';onAiSpeak({state:'done',id,system:true});}},t.ms);},20);return;}
      const before=sp.ms;sp.ms=t.ms;this.speechStart(text,id,'ai',true);sp.ms=before;},
    aiSpeakStop(){const t=this._tts;t.stops++;clearTimeout(t.sysTimer);if(t.cur&&this._speech.active?.request!==t.cur){const id=t.cur;t.cur='';onAiSpeak({state:'stop',id,system:true});}if(this._speech.active?.source==='ai')this.speechStop(this._speech.active.request);},
    aiCalendarAdd(j){ if (this._calErr) return this._calErr; this._cal = JSON.parse(j); return ''; },
    _agInit(){
      if (this._ag) return this._ag;
      const nu = typeof rgToday === 'function' ? rgToday() : '2026-11-11', plus = n => typeof rgDayAdd === 'function' ? rgDayAdd(nu, n) : nu;
      // jarig: verjaardagen uit Contacten (Birthdays), standaard leeg; een test zet ze met _agJarig
      this._ag = { view: 'week', standaard: '', uit: [], perm: false, schrijf: false, _n: 2, jarigAan: true, contactPerm: true, jarig: [],
        kalenders: [
          { id: '1', naam: 'Agenda', account: 'rene@gmail.com', google: true, schrijf: true, kleur: '#1A73E8' },
          { id: '2', naam: 'Werk', account: 'Werk', google: false, schrijf: true, kleur: '#0B8043' },
          { id: '3', naam: 'Feestdagen', account: 'rene@gmail.com', google: true, schrijf: false, kleur: '#F4511E' }
        ],
        items: [
          { id: 'aoud', titel: 'Tandarts', plek: 'Rotterdam', notitie: 'controle', dag: '2024-03-12', eind: '2024-03-12', van: '14:00', tot: '14:30', heleDag: false, herhaal: '', totDag: '', kalender: '', ext: 0, naam: '', kleur: '' },
          { id: 'amorgen', titel: 'Overleg', plek: '', notitie: '', dag: plus(1), eind: plus(1), van: '11:00', tot: '11:30', heleDag: false, herhaal: '', totDag: '', kalender: '', ext: 0, naam: '', kleur: '' }
        ],
        extern: [{ id: 'x50_' + plus(1), titel: 'Stand-up', plek: '', notitie: '', dag: plus(1), eind: plus(1), van: '09:00', tot: '09:15', heleDag: false, herhaal: '', totDag: '', kalender: '1', naam: 'Agenda', kleur: '#1A73E8', ext: 50 }] };
      return this._ag;
    },
    _agJarig(lijst){ const st = this._agInit(), nu = rgToday();
      st.jarig = (lijst || []).map(j => { const d = rgDayAdd(nu, j.over || 0); return { naam: j.naam, lookup: j.lookup || '', jaar: j.jaar || 0, maand: +d.slice(5, 7), dag: +d.slice(8, 10) }; }); },
    agendaStaat(){ const st = this._agInit(), uit = new Set(st.uit || []);
      return JSON.stringify({ perm: !!st.perm, schrijf: !!st.schrijf, view: st.view || 'week', standaard: st.standaard || '', ai: !!(this._ai.src && this._ai.src.agenda), aantal: (st.items || []).length,
        kalenders: st.perm ? st.kalenders.map(k => Object.assign({}, k, { aan: !uit.has(String(k.id)) })) : [], sync: this._agsKort(),
        jarig: { aan: st.jarigAan !== false, perm: !!st.contactPerm, kleur: '#D81B60' } }); },
    // ----- Agenda synchroniseren: zoals AgendaSync, eenvoudig nagebootst -----
    _agsInit(){ const st = this._agInit();
      if (!st.sync) st.sync = { cfg: { richting: 'uit', kal: '', kalAccHash: '', kalNaam: '', elke: 60, open: true, laden: false, googleNu: true, terug: 30, vooruit: -1, wissen: 'naar', conflict: 'vragen', rem: 10, meld: 'fouten' },
        laatst: 0, log: [], conflicten: [], rem: 0, fout: '', weg: [], rondes: 0 };
      return st.sync; },
    _agsKort(){ const y = this._agsInit(), c = y.cfg, aan = c.richting !== 'uit';
      return { aan, richting: c.richting, kal: c.kal, kalNaam: c.kalNaam, naar: c.richting === 'naar' || c.richting === 'beide', wisGoogle: (c.richting === 'naar' || c.richting === 'beide') && (c.wissen === 'naar' || c.wissen === 'beide'),
        elke: c.elke, open: c.open, laatst: y.laatst, bezig: false, conflicten: y.conflicten.length, rem: y.rem, fout: y.fout,
        remActie: (c.richting === 'van' || c.richting === 'beide') && (c.wissen === 'van' || c.wissen === 'beide') ? 'wis' : c.richting === 'naar' ? 'opnieuw' : 'los' }; },
    agendaSyncStaat(){ const st = this._agInit(), y = this._agsInit(), c = y.cfg;
      return JSON.stringify({ cfg: Object.assign({}, c), kort: this._agsKort(), perm: !!st.perm, schrijf: !!st.schrijf,
        kalenders: st.perm ? st.kalenders.map(k => ({ id: k.id, naam: k.naam, account: k.account, google: k.google, schrijf: k.schrijf })) : [],
        kalOk: !!st.kalenders.find(k => String(k.id) === String(c.kal)), log: y.log.slice(),
        conflicten: y.conflicten.map(k => { const it = (st.items || []).find(x => x.id === k.id), ev = it && (st.extern || []).find(x => x.ext === it.ext); return { id: k.id, sinds: k.sinds, tools: it || {}, google: ev || null }; }).filter(k => k.tools.id),
        teVersturen: (st.items || []).filter(it => !it.kalender && !it.lokaal).length, weg: y.weg.length, elkeKeuzes: [0, 15, 30, 60, 180, 360, 720, 1440] }); },
    agendaSyncZet(j){ const st = this._agInit(), y = this._agsInit(), inn = JSON.parse(j || '{}');
      const mag = { richting: ['uit', 'naar', 'van', 'beide'], wissen: ['naar', 'van', 'beide', 'nooit'], conflict: ['vragen', 'tools', 'google'], meld: ['fouten', 'altijd', 'nooit'] };
      Object.keys(inn).forEach(k => { if (!(k in y.cfg) || k === 'kalAccHash' || k === 'kalNaam') return; if (mag[k] && !mag[k].includes(inn[k])) return; y.cfg[k] = inn[k]; });
      if ('kal' in inn) { const k = st.kalenders.find(x => String(x.id) === String(inn.kal)); y.cfg.kal = k ? String(k.id) : ''; y.cfg.kalAccHash = k ? 'h' + k.account.length : ''; y.cfg.kalNaam = k ? k.naam : ''; y.conflicten = []; y.rem = 0; }
      if (y.cfg.richting === 'uit') { y.conflicten = []; y.rem = 0; }
      if (inn.bestaandLokaal) (st.items || []).forEach(it => { if (!it.kalender) it.lokaal = true; });
      (this._agsZetten = this._agsZetten || []).push(inn);
      return this.agendaSyncStaat(); },
    agendaSyncNu(waarom, rem){ const st = this._agInit(), y = this._agsInit(), c = y.cfg;
      if (this._agsBezig) return false;
      this._agsBezig = true;
      setTimeout(() => { this._agsBezig = false;
        const n = { naarNieuw: 0, naarBij: 0, vanNieuw: 0, vanBij: 0, wegTools: 0, wegGoogle: 0, los: 0, conflict: 0, mislukt: 0, rem: 0 };
        let fout = '';
        if (c.richting === 'uit') { window.onAgendaSync({ ok: false, uit: true, waarom }); return; }
        const k = st.kalenders.find(x => String(x.id) === String(c.kal));
        if (!st.perm) fout = 'Geen toestemming om de agenda van je telefoon te lezen of te wijzigen.';
        else if (!k) fout = 'De gekozen agenda staat niet meer op je telefoon. Kies hem opnieuw.';
        if (!fout) {
          const naar = c.richting === 'naar' || c.richting === 'beide', van = c.richting === 'van' || c.richting === 'beide';
          if (naar) (st.items || []).forEach(it => { if (it.kalender || it.lokaal) return; it.kalender = k.id; it.ext = 7000 + (st._n = (st._n || 0) + 1); it.naam = k.naam; it.kleur = k.kleur;
            st.extern.push(Object.assign({}, it, { id: 'x' + it.ext + '_' + it.dag })); n.naarNieuw++; });
          if (van) (st.extern || []).forEach(ev => { if (String(ev.kalender) !== String(k.id) || (st.items || []).some(it => it.ext === ev.ext) || y.weg.includes(ev.ext)) return;
            st.items.push(Object.assign({}, ev, { id: 'a' + Date.now().toString(16) + (st._n = (st._n || 0) + 1) })); n.vanNieuw++; });
          if (this._agsConflict) { const it = (st.items || []).find(x => x.id === this._agsConflict); if (it) { y.conflicten = [{ id: it.id, sinds: Date.now() }]; n.conflict = 1; } this._agsConflict = null; }
          if (this._agsWeg && !rem) { y.rem = this._agsWeg; n.rem = this._agsWeg; }
          else if (this._agsWeg && rem === 'wis') { const a = this._agsKort().remActie; n[a === 'wis' ? 'wegTools' : a === 'opnieuw' ? 'naarNieuw' : 'los'] = this._agsWeg; y.rem = 0; this._agsWeg = 0; }
          else if (this._agsWeg && rem === 'los') { n.los = this._agsWeg; y.rem = 0; this._agsWeg = 0; }
          y.laatst = Date.now();
        }
        y.fout = fout; y.rondes++;
        y.log.unshift(Object.assign({ tijd: Date.now(), waarom: waarom === 'open' ? 'open' : 'hand', duur: 12 }, n, fout ? { fout } : {}));
        y.log = y.log.slice(0, 20);
        const veranderd = n.naarNieuw + n.vanNieuw + n.wegTools + n.los > 0;
        const d = [];
        if (n.naarNieuw) d.push(n.naarNieuw + ' naar Google'); if (n.vanNieuw) d.push(n.vanNieuw + ' uit Google'); if (n.conflict) d.push(n.conflict + ' conflict');
        if (n.rem) d.push(n.rem + ' wachten op je ok om te verwijderen');
        window.onAgendaSync({ ok: !fout, bezig: false, waarom: waarom === 'open' ? 'open' : 'hand', fout, uit: false, samenvatting: d.join(' · ') || 'Niets veranderd', veranderd, conflicten: n.conflict, rem: n.rem });
      }, 30);
      return true; },
    agendaSyncKies(id, keuze){ const st = this._agInit(), y = this._agsInit(), it = (st.items || []).find(x => x.id === id);
      y.conflicten = y.conflicten.filter(k => k.id !== id);
      if (!it) return JSON.stringify({ ok: false, fout: 'Die afspraak staat er niet.' });
      const ev = (st.extern || []).find(x => x.ext === it.ext);
      if (keuze === 'beide') st.items.push(Object.assign({}, it, { id: 'a' + Date.now().toString(16) + (st._n = (st._n || 0) + 1), kalender: '', ext: 0, naam: '', lokaal: true }));
      if (keuze !== 'tools' && ev) ['titel', 'plek', 'notitie', 'dag', 'eind', 'van', 'tot', 'heleDag'].forEach(k => { it[k] = ev[k]; });
      if (keuze === 'tools' && ev) ['titel', 'plek', 'notitie', 'dag', 'eind', 'van', 'tot', 'heleDag'].forEach(k => { ev[k] = it[k]; });
      (this._agsKeuzes = this._agsKeuzes || []).push(keuze);
      return JSON.stringify({ ok: true }); },
    agendaToon(view, anker, weekStart){ const st = this._agInit(); return JSON.stringify(agSpiegelToon(Object.assign({}, st, { extern: st.perm ? st.extern : [] }), view, anker, weekStart)); },
    agendaZoek(q, van, tot){ const st = this._agInit(); return JSON.stringify(agSpiegelZoek(Object.assign({}, st, { extern: st.perm ? st.extern : [] }), q, van, tot)); },
    agendaHaal(id){ const st = this._agInit(), s = String(id || '');
      if (s.charAt(0) === 'v') { const m = /_(\d{4})(\d{2})(\d{2})$/.exec(s), d = m ? m[1] + '-' + m[2] + '-' + m[3] : '';
        const j = d ? agSpiegelJarig(st, d, d, []).find(x => x.id === s) : null;
        return j ? JSON.stringify({ ok: true, item: j }) : JSON.stringify({ ok: false, fout: 'Die afspraak staat er niet.' }); }
      const it = s.charAt(0) === 'x' ? (st.extern || []).find(x => x.id === s) : (st.items || []).find(x => x.id === s);
      return it ? JSON.stringify({ ok: true, item: it }) : JSON.stringify({ ok: false, fout: 'Die afspraak staat er niet.' }); },
    agendaBewaar(j){ return JSON.stringify(agSpiegelBewaar(this._agInit(), JSON.parse(j || '{}'))); },
    agendaWis(id){ const st = this._agInit(), it = (st.items || []).find(x => x.id === id);
      if (!it) return JSON.stringify({ ok: false, fout: 'Die afspraak staat er niet.' });
      if (it.ext > 0 && !st.schrijf) return JSON.stringify({ ok: false, fout: 'Geen toestemming om de agenda van je telefoon te wijzigen.' });
      st.items = st.items.filter(x => x.id !== id);
      const ks = this._agsKort(), houd = ks.aan && it.ext > 0 && String(it.kalender) === String(ks.kal) && !ks.wisGoogle;
      if (houd) this._agsInit().weg.push(it.ext);
      else if (it.ext > 0) st.extern = (st.extern || []).filter(x => x.ext !== it.ext);
      return JSON.stringify({ ok: true, id, inGoogle: houd }); },
    agendaZet(j){ const st = this._agInit(), inn = JSON.parse(j || '{}');
      if (inn.view) st.view = ['dag', 'week', 'maand', 'lijst'].includes(inn.view) ? inn.view : 'week';
      if ('standaard' in inn) st.standaard = /^[1-9]\d{0,17}$/.test(String(inn.standaard || '')) ? String(inn.standaard) : '';
      if ('verjaardagen' in inn) st.jarigAan = inn.verjaardagen !== false;
      if (inn.uit) st.uit = (inn.uit || []).map(String).filter(id => /^[1-9]\d{0,17}$/.test(id)).slice(0, 40);
      return this.agendaStaat(); },
    agendaSync(){ const st = this._agInit();
      if (!st.perm) return JSON.stringify({ ok: false, fout: 'Geen toestemming om de agenda van je telefoon te wijzigen.' });
      let bij = 0, los = 0;
      (st.items || []).forEach(it => {
        if (!(it.ext > 0)) return;
        const ev = (st.extern || []).find(x => x.ext === it.ext);
        if (!ev) { it.ext = 0; it.kalender = ''; it.naam = ''; los++; return; }
        ['titel', 'plek', 'notitie', 'dag', 'eind', 'van', 'tot', 'heleDag', 'herhaal', 'totDag', 'kalender', 'naam', 'kleur'].forEach(k => { if (ev[k] != null) it[k] = ev[k]; });
        bij++;
      });
      return JSON.stringify({ ok: true, bijgewerkt: bij, los, mislukt: 0 }); },
    // ----- Signalen: één bron (A Seal), drie berichten en een nagebootste pagina voor Proef en Nu nakijken -----
    _snInit(){
      if (this._sn) return this._sn;
      const nu = Date.now(), dag = n => rgDayAdd(rgToday(), n);
      this._sn = { perm: true, gedempt: false, bezig: false, traag: 60,
        inst: { stilAan: true, stilVan: '22:00', stilTot: '07:30', overzicht: '18:00' },
        bronnen: [{ id: 's00000001', soort: 'web', naam: 'A Seal: vrijlatingen', url: 'https://www.aseal.nl/nieuws', woorden: ['vrijlating'], alleen: 'https://www.aseal.nl/nieuws/', elke: 6, wifi: true, melden: 'direct', belangrijk: false, aan: true,
          lastOk: nu - 3600000, lastTry: nu - 3600000, fout: '', fouten: 0, links: 24, klaar: true }],
        items: [
          { id: 'i0000000000000001', bron: 's00000001', bronNaam: 'A Seal: vrijlatingen', titel: 'Vrijlating zeehond op zaterdag', tekst: 'Zaterdag laten we een zeehond vrij op het strand. Om 14.00 uur bij de strandopgang.', link: 'https://www.aseal.nl/nieuws/vrijlating-zeehond/', gevonden: nu - 7200000, dag: dag(5), tijd: '14:00', status: 'nieuw', later: 0, gemeld: true },
          { id: 'i0000000000000002', bron: 's00000001', bronNaam: 'A Seal: vrijlatingen', titel: '<img src=x onerror="window.__snXss=1">Vrijlating <b>pup</b>', tekst: '<script>window.__snXss=1<\/script>Tekst zonder datum.', link: 'https://www.aseal.nl/nieuws/pup/', gevonden: nu - 86400000, dag: '', tijd: '', status: 'gelezen', later: 0, gemeld: true },
          { id: 'i0000000000000003', bron: 's00000001', bronNaam: 'A Seal: vrijlatingen', titel: 'Vrijlating vorige maand', tekst: 'Oud bericht.', link: 'https://www.aseal.nl/nieuws/oud/', gevonden: nu - 30 * 86400000, dag: dag(-25), tijd: '', status: 'klaar', later: 0, gemeld: true }],
        pagina: [['https://www.aseal.nl/nieuws/vrijlating-zeehond/', 'Vrijlating zeehond op zaterdag 14 november 2026'], ['https://www.aseal.nl/nieuws/openingstijden/', 'Openingstijden wintertijd'], ['https://www.aseal.nl/nieuws/pup/', 'Vrijlating pup']],
        nieuw: [], ai: null };
      return this._sn;
    },
    signalenStaat(){ const st = this._snInit(), nu = Date.now();
      return JSON.stringify({ bronnen: st.bronnen.map(b => Object.assign({}, b, b.aan !== false ? { volgende: Math.max(nu, (b.lastOk || 0) + b.elke * 3600000) } : {})), inst: st.inst, items: st.items, onleesbaar: false, bezig: st.bezig, perm: st.perm, gedempt: st.gedempt,
        sjablonen: [{ sjabloon: 'aseal', naam: 'A Seal: vrijlatingen', url: 'https://www.aseal.nl/nieuws', woorden: ['vrijlating', 'vrijgelaten'], alleen: 'https://www.aseal.nl/nieuws/' }], elke: [1, 3, 6, 12, 24, 168],
        soorten: ['web', 'agenda', 'nieuws', 'facturen', 'notities', 'taken', 'github', 'beveiliging', 'pakketten', 'verjaardagen', 'whatsapp'] }); },
    signalenKort(){ const nu = Date.now(), open = this._snInit().items.filter(x => x.status !== 'klaar' && !(x.later > nu));
      return JSON.stringify({ nieuw: open.filter(x => (x.status || 'nieuw') === 'nieuw').length, open: open.length }); },
    signalenBron(j){ const st = this._snInit(), b = JSON.parse(j || '{}'), soort = ['agenda', 'nieuws', 'facturen', 'notities', 'taken', 'github', 'beveiliging', 'verjaardagen'].includes(b.soort) ? b.soort : 'web', web = soort === 'web';
      let url = web ? String(b.url || '').trim() : ''; if (url && !url.includes('://')) url = 'https://' + url;
      if (web && !/^https:\/\/[a-z0-9.-]+\.[a-z]{2,}(\/|$)/i.test(url)) return JSON.stringify({ ok: false, fout: t('Vul een https-adres van een website in.') });
      const woorden = web || soort === 'nieuws' ? (b.woorden || []).slice(0, 20) : [];
      if (soort === 'nieuws' && !woorden.length) return JSON.stringify({ ok: false, fout: t('Vul minstens één trefwoord in: anders komt al het nieuws in Signalen.') });
      const std = { agenda: 1, verjaardagen: 1, nieuws: 3, notities: 24 }[soort] || 6, namen = { verjaardagen: 'Verjaardagen', agenda: 'Agenda', nieuws: 'Nieuws', facturen: 'Facturen', notities: 'Notities', taken: 'Taken van Tools', beveiliging: 'Beveiligingscheck' };
      const net = { id: b.id || '', soort, naam: String(b.naam || '').trim() || (web ? url.replace(/^https:\/\/(www\.)?/, '').split('/')[0] : namen[soort]), url, woorden, alleen: web ? b.alleen || '' : '',
        elke: [1, 3, 6, 12, 24, 168].includes(b.elke) ? b.elke : std, wifi: (web || soort === 'nieuws') && b.wifi !== false, melden: ['overzicht', 'inbox'].includes(b.melden) ? b.melden : 'direct', belangrijk: !!b.belangrijk, aan: b.aan !== false };
      if (soort === 'agenda') net.vooraf = [1, 3, 12, 24, 48].includes(b.vooraf) ? b.vooraf : 24;
      if (soort === 'notities') net.dagen = [3, 7, 14, 30].includes(b.dagen) ? b.dagen : 7;
      if (soort === 'verjaardagen') { net.elke = 1; net.dagenVooraf = [0, 1, 3, 7].includes(b.dagenVooraf) ? b.dagenVooraf : 1; }
      const i = st.bronnen.findIndex(x => x.id && x.id === net.id);
      if (i < 0) {
        if (!web && st.bronnen.some(x => x.soort === soort)) return JSON.stringify({ ok: false, fout: t('Die bron staat er al. Je kunt hem aanpassen.') });
        net.id = 's' + (10000000 + st.bronnen.length + 1).toString(16).padStart(8, '0'); st.bronnen.push(net); }
      else { const oud = st.bronnen[i], zelfde = oud.url === net.url && oud.alleen === net.alleen && JSON.stringify(oud.woorden) === JSON.stringify(net.woorden);
        st.bronnen[i] = zelfde ? Object.assign({}, oud, net) : net; }
      return JSON.stringify({ ok: true, id: net.id }); },
    signalenBronWis(id){ const st = this._snInit(); st.bronnen = st.bronnen.filter(b => b.id !== id); return JSON.stringify({ ok: true }); },
    signalenInst(j){ const st = this._snInit(), i = JSON.parse(j || '{}'), hm = v => /^([01]\d|2[0-3]):[0-5]\d$/.test(v || '');
      st.inst = { stilAan: i.stilAan !== false, stilVan: hm(i.stilVan) ? i.stilVan : '22:00', stilTot: hm(i.stilTot) ? i.stilTot : '07:30', overzicht: hm(i.overzicht) ? i.overzicht : '18:00' };
      return JSON.stringify({ ok: true }); },
    signalenScan(id){ const st = this._snInit();
      if (st.bezig) return false;
      st.bezig = true; st.scans = (st.scans || []).concat(id || '');
      setTimeout(() => { const nu = Date.now(), erbij = st.nieuw.splice(0);
        st.bronnen.forEach(b => { if ((!id && b.aan !== false) || b.id === id) { b.lastOk = b.lastTry = nu; b.klaar = true; b.fout = ''; b.links = st.pagina.length; } });
        st.items = erbij.concat(st.items); st.bezig = false;
        if (typeof window.onSignalen === 'function') window.onSignalen({ ok: true, nieuw: erbij.length, bronnen: 1, fouten: 0 }); }, st.traag);
      return true; },
    signalenProef(j){ const st = this._snInit(), b = JSON.parse(j || '{}'), vouw = s => String(s || '').normalize('NFD').replace(/\p{M}+/gu, '').toLowerCase();
      setTimeout(() => { if (typeof window.onSignalenProef !== 'function') return;
        if (b.soort && b.soort !== 'web') { const g = b.soort === 'agenda' ? [{ titel: 'Overleg', link: '', dag: rgDayAdd(rgToday(), 1) }] : b.soort === 'verjaardagen' ? [{ titel: 'Vandaag jarig: Kees', link: '', dag: rgToday() }] : []; window.onSignalenProef({ ok: true, links: g.length, gevonden: g, intern: true }); return; }
        if (/kapot/.test(b.url || '')) { window.onSignalenProef({ ok: false, fout: t('De website antwoordt met {code}', { code: 404 }) }); return; }
        const g = st.pagina.filter(l => !(b.woorden || []).length || b.woorden.some(w => vouw(l[1] + ' ' + l[0]).includes(vouw(w)))).map(l => ({ titel: l[1], link: l[0], dag: /14 november 2026/.test(l[1]) ? '2026-11-14' : '' }));
        window.onSignalenProef({ ok: true, links: st.pagina.length, gevonden: g }); }, st.traag); },
    signalenItem(id, actie, arg){ const st = this._snInit(), it = st.items.find(x => x.id === id);
      if (!it) return false;
      if (actie === 'wis') st.items = st.items.filter(x => x.id !== id);
      else if (actie === 'gelezen') { if (it.status === 'nieuw') it.status = 'gelezen'; }
      else if (actie === 'klaar') { it.status = 'klaar'; it.later = 0; }
      else if (actie === 'open') it.status = 'gelezen';
      else if (actie === 'later') { const ms = +arg; if (!(ms > Date.now())) return false; it.later = ms; it.gemeld = false; it.status = 'gelezen'; }
      else if (actie === 'dag') it.inAgenda = true;
      else return false;
      return true; },
    signalenAi(id){ const st = this._snInit(), it = st.items.find(x => x.id === id);
      if (!it) return t('Dat bericht staat er niet meer.');
      if (st.aiBezet) return 'De assistent is nog bezig';
      st.ai = setTimeout(() => { st.ai = null; if (typeof window.onSignalenAiToken === 'function') window.onSignalenAiToken('Een zeehond wordt vrijgelaten, '); if (typeof window.onSignalenAiToken === 'function') window.onSignalenAiToken('zaterdag om 14.00 uur op het strand.'); if (typeof window.onSignalenAiDone === 'function') window.onSignalenAiDone({}); }, st.traag);
      return ''; },
    // ---------- Betalen ----------
    _btInit(){
      if (this._bt) return this._bt;
      this._bt = { inst: { bank: 'rabobank', eigen: [], naKlaar: 'vragen' }, uitkomst: '', calls: [], herken: null, traag: 60,
        banken: [{ id: 'rabobank', naam: 'Rabobank', kan: true, appNaam: 'Rabo App', uitleg: 'Je logt zelf in met de Rabo App.' }, { id: 'ing', naam: 'ING', kan: false, appNaam: '', uitleg: '' }],
        hosts: ['ideal.nl', 'betaalverzoek.rabobank.nl', 'tikkie.me'],
        lijst: [{ id: 'b000000000001', naam: 'Waterbedrijf Test', iban: 'NL91ABNA0417164300', bedrag: '45,10', kenmerk: '', omschrijving: 'Factuur 2026-118', vervaldatum: rgDayAdd(rgToday(), 5),
          link: '', status: 'open', bron: 'hand', sha: '', gemaakt: Date.now() - 86400000, gewijzigd: Date.now() - 86400000, betaaldOp: 0 }] };
      return this._bt;
    },
    _btIban(v){
      const n = String(v || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
      if (!/^[A-Z]{2}\d{2}[A-Z0-9]{10,30}$/.test(n)) return '';
      const r = (n.slice(4) + n.slice(0, 4)).replace(/[A-Z]/g, c => c.charCodeAt(0) - 55);
      let m = 0; for (const c of r) m = (m * 10 + +c) % 97;
      return m === 1 ? n : '';
    },
    _btBedrag(v){
      let s = String(v || '').replace(/[€\s]/g, '');
      s = s.replace(',', '.');
      if (!/^\d+(\.\d{1,2})?$/.test(s) || !(+s > 0) || +s >= 1000000) return null;
      return (Math.round(+s * 100) / 100).toFixed(2).replace('.', ',');
    },
    _btLink(u){
      const m = /^https:\/\/([a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,24})([\/?#][^\s"<>\\]*)?$/i.exec(String(u || '').trim());
      return m && String(u).trim().length <= 600 ? 'https://' + m[1].toLowerCase() + (m[2] || '') : null;
    },
    _btBekend(host){ return this._btInit().hosts.some(h => host === h || host.endsWith('.' + h)); },
    betalenStaat(){ const st = this._btInit();
      const compleet = b => !!(b.naam && this._btIban(b.iban) && this._btBedrag(b.bedrag));
      const nieuw = b => !!b.iban && !st.lijst.some(x => x.id !== b.id && x.iban === b.iban && x.status === 'betaald' && x.bevestigd);
      // zoals BetalenControle: officiële lijst (een stukje), bank uit het IBAN, eerdere betalingen
      const lijst = [{ naam: 'CJIB', namen: ['cjib'], bron: 'https://cjib.nl/en/account-numbers', iban: ['NL56INGB0705005100'] }, { naam: 'Belastingdienst', namen: ['belastingdienst'], bron: 'https://www.belastingdienst.nl/', iban: ['NL86INGB0002445588'] }];
      const banken = { ABNA: 'ABN AMRO', INGB: 'ING', RABO: 'Rabobank' };
      const controle = b => { if (!this._btIban(b.iban)) return {};
        const c = { land: b.iban.slice(0, 2), buitenland: !b.iban.startsWith('NL'), bank: b.iban.startsWith('NL') ? banken[b.iban.slice(4, 8)] || '' : '' };
        const k = lijst.find(o => o.iban.includes(b.iban)), tekst = ' ' + ((b.naam || '') + ' ' + (b.genoemd || '')).toLowerCase() + ' ';
        if (k) Object.assign(c, { bekend: k.naam, bron: k.bron, naam: k.naam });
        else { const g = lijst.find(o => o.namen.some(n => tekst.includes(' ' + n + ' '))); if (g) Object.assign(c, { verdacht: g.naam, bron: g.bron }); }
        const eerder = st.lijst.filter(x => x.id !== b.id && x.iban === b.iban && x.status === 'betaald' && x.bevestigd);
        c.eerder = eerder.length; if (eerder.length) c.eerderNaam = eerder[eerder.length - 1].naam;
        return c; };
      return JSON.stringify({ betalingen: st.lijst.map(b => Object.assign({}, b, { compleet: compleet(b), nieuw: nieuw(b), controle: controle(b) })), inst: st.inst, banken: st.banken, onleesbaar: false, lopend: false, bezig: false }); },
    betalenBewaar(j){ const st = this._btInit(); let i; try { i = JSON.parse(j || '{}'); } catch (e) { return JSON.stringify({ ok: false, fout: 'Opslaan lukte niet.' }); }
      const fout = m => JSON.stringify({ ok: false, fout: m }), netjes = (v, n) => String(v || '').replace(/[\u0000-\u001f]+/g, ' ').replace(/\s{2,}/g, ' ').trim().slice(0, n);
      const b = { id: /^b[0-9a-f]{12}$/.test(i.id || '') ? i.id : 'b' + Math.random().toString(16).slice(2).padEnd(12, '0').slice(0, 12), naam: netjes(i.naam, 70) };
      const ruwIban = String(i.iban || '').replace(/[^A-Za-z0-9]/g, '');
      if (ruwIban && !this._btIban(ruwIban)) return fout('Dit IBAN klopt niet. Kijk het na op de rekening.');
      b.iban = this._btIban(ruwIban);
      if (b.iban && st.inst.eigen.includes(b.iban)) return fout('Dit is je eigen rekeningnummer. Vul het IBAN van de ontvanger in.');
      const ruw = String(i.bedrag || '').trim();
      if (ruw && this._btBedrag(ruw) === null) return fout('Vul het bedrag in als 123,45.');
      b.bedrag = ruw ? this._btBedrag(ruw) : '';
      b.kenmerk = String(i.kenmerk || '').replace(/\s/g, '').toUpperCase();
      if (b.kenmerk && !/^[A-Z0-9]{1,35}$/.test(b.kenmerk)) return fout('Een betalingskenmerk heeft alleen cijfers en letters.');
      b.omschrijving = netjes(i.omschrijving, 140);
      b.vervaldatum = /^20\d{2}-\d{2}-\d{2}$/.test(i.vervaldatum || '') ? i.vervaldatum : '';
      b.link = '';
      if (i.link) { const l = this._btLink(i.link); if (!l) return fout('Deze betaallink is geen veilig adres (https).'); b.link = l; b.linkHost = new URL(l).hostname; b.linkBekend = this._btBekend(b.linkHost); }
      b.status = ['open', 'klaargezet', 'betaald'].includes(i.status) ? i.status : 'open';
      b.bron = ['foto', 'bestand', 'dossier', 'hand'].includes(i.bron) ? i.bron : 'hand'; b.sha = ''; b.genoemd = /^[\p{L} ]{1,40}$/u.test(i.genoemd || '') ? i.genoemd : ''; b.doc = /^[a-z0-9]{6,24}$/.test(i.doc || '') ? i.doc : (was0 => was0 && was0.doc || '')(st.lijst.find(x => x.id === i.id)); b.naamVan = ['lijst', 'eerder'].includes(i.naamVan) ? i.naamVan : ''; b.naamGelezen = b.naamVan ? netjes(i.naamGelezen, 70) : '';
      const was = st.lijst.find(x => x.id === b.id), nu = Date.now();
      b.gemaakt = was ? was.gemaakt : nu; b.gewijzigd = nu; b.betaaldOp = b.status === 'betaald' ? (was && was.betaaldOp) || nu : 0; b.bevestigd = !!(was && was.bevestigd && b.status === 'betaald' && b.iban === was.iban);
      if (was) st.lijst[st.lijst.indexOf(was)] = b; else st.lijst.push(b);
      st.calls.push(['bewaar', b.id]);
      return JSON.stringify({ ok: true, id: b.id }); },
    betalenStatus(id, soort){ const st = this._btInit(), b = st.lijst.find(x => x.id === id), status = soort === 'betaald_vanzelf' ? 'betaald' : soort;
      if (b && ['open', 'klaargezet', 'betaald'].includes(status)) { b.status = status; b.gewijzigd = Date.now(); b.betaaldOp = status === 'betaald' ? Date.now() : 0; b.bevestigd = soort === 'betaald'; }
      return JSON.stringify({ ok: true }); },
    betalenWis(id){ const st = this._btInit(); st.lijst = st.lijst.filter(x => x.id !== id); st.calls.push(['wis', id]); return JSON.stringify({ ok: true }); },
    betalenStukNaarKluis(token, id){ const st = this._btInit(); st.calls.push(['stuk', token, id]);
      setTimeout(() => { const b = st.lijst.find(x => x.id === id); if (!this._kl.open || !b) { window.onBetalenStuk({ ok: false, fout: 'De kluis is op slot' }); return; }
        b.doc = 'stuk' + id.slice(1, 9); this._kl.docs.push({ id: b.doc, name: 'Rekening ' + b.naam + '.jpg', mime: 'image/jpeg', category: 'Betalen', size: 1000, t: Date.now() }); window.onBetalenStuk({ ok: true, id, doc: b.doc }); }, 30); },
    betalenStukWeg(token){ this._btInit().calls.push(['stukWeg', token]); },
    betalenInst(j){ const st = this._btInit(), i = JSON.parse(j || '{}'), eigen = [];
      for (const e of (i.eigen || [])) { const n = this._btIban(e); if (!n) return JSON.stringify({ ok: false, fout: 'Een van je eigen rekeningnummers klopt niet.' }); eigen.push(n); }
      st.inst = { bank: /^[a-z0-9-]{2,30}$/.test(i.bank || '') ? i.bank : 'rabobank', eigen, naKlaar: ['vragen', 'betaald', 'niets'].includes(i.naKlaar) ? i.naKlaar : 'vragen', stuk: i.stuk !== false };
      return JSON.stringify({ ok: true }); },
    betalenQr(inhoud){ const s = String(inhoud || '').trim(), r = s.replace(/\r/g, '').split('\n');
      if (r.length >= 7 && r[0] === 'BCD' && r[3] === 'SCT' && this._btIban(r[6])) {
        const o = { soort: 'epc', iban: this._btIban(r[6]) }, m = /^EUR(\d+)(?:\.(\d{1,2}))?$/.exec((r[7] || '').trim());
        if (r[5]) o.naam = r[5].trim().slice(0, 70);
        if (m) o.bedrag = +m[1] + ',' + (m[2] || '00').padEnd(2, '0');
        if (r[9]) o.kenmerk = r[9].replace(/\s/g, '').toUpperCase(); else if (r[10]) o.omschrijving = r[10].trim().slice(0, 140);
        if (this._btInit().inst.eigen.includes(o.iban)) o.eigen = true;
        return JSON.stringify(o);
      }
      const l = this._btLink(s);
      if (!l) return 'null';
      const host = new URL(l).hostname;
      return JSON.stringify({ soort: 'link', link: l, host, bekend: this._btBekend(host) }); },
    betalenCamera(){ setTimeout(() => onBetalenCamera(!!window.__testCamera), 50); }, betalenCameraDone(){ this._btInit().calls.push(['cameraDicht']); },
    _btHerkend(bron){ const st = this._btInit();
      return Object.assign({ naam: 'Energie Voorbeeld B.V.', iban: 'NL91ABNA0417164300', ibans: ['NL91ABNA0417164300', 'NL39RABO0300065264'], bedrag: '123,45', kenmerk: '', omschrijving: 'Factuur F2026-0042', vervaldatum: rgDayAdd(rgToday(), 14), nummer: 'F2026-0042', tekst: true }, st.herken || {}, { bron }, st.metStuk && st.inst.stuk !== false ? { stuk: 'tok' + Date.now().toString(16) } : {}); }, // metStuk: zoals Java, de rekening wacht op de kluis
    betalenFoto(d){ const st = this._btInit(); st.calls.push(['foto', String(d || '').slice(0, 23)]); setTimeout(() => onBetalenHerkend(st.fout ? { error: st.fout } : this._btHerkend('foto')), st.traag); },
    _fo:{calls:[],traag:30},
    /** Een testfoto: een lichtblauwe pas, wat scheef, op een donkere tafel (of fo.scene). */
    _foBeeld(){if(this._fo.scene)return this._fo.scene();const c=document.createElement('canvas');c.width=800;c.height=600;const x=c.getContext('2d');x.fillStyle='#3b2f2a';x.fillRect(0,0,800,600);x.save();x.translate(400,300);x.rotate(0.12);x.fillStyle='#bcd9f2';x.fillRect(-250,-158,500,316);x.fillStyle='#1d3557';x.font='28px sans-serif';x.fillText('IDENTITEITSKAART',-200,-100);x.fillRect(-220,-60,130,170);x.restore();return c;},
    fotoKies(){this._fo.calls.push(['kies']);setTimeout(()=>{if(this._fo.antwoord){onFotoGekozen(this._fo.antwoord);return;}const c=this._foBeeld();onFotoGekozen({sessie:'fs-'+(this._fo.calls.length),w:c.width,h:c.height,naam:'Testfoto',image:c.toDataURL('image/jpeg',0.9)});},this._fo.traag);},
    fotoBewaar(sessie,ops,naam){this._fo.calls.push(['bewaar',sessie,JSON.parse(ops),naam]);setTimeout(()=>onFotoBewaard(this._fo.bewaarFout?{error:this._fo.bewaarFout}:{name:naam+'.jpg',w:1000,h:630}),this._fo.traag);},
    fotoWis(){this._fo.calls.push(['wis']);},
    // ----- Documentlezer -----
    _dlz:{calls:[],traag:30,stapel:[],wacht:''},
    _dlDocs(){ const png='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';
      return {
        'Verslag.docx':{soort:'docx',grootte:23456,model:{titel:'Jaarverslag',soort:'docx',afgekapt:false,blokken:[
          {s:'kop',n:1,t:['Jaarverslag']},{s:'p',t:['Dit is het ',{x:'jaarverslag',b:1},' van de ',{x:'vereniging',i:1},'. Kijk ook op ',{x:'de website',a:'https://example.org/'},'.']},
          {s:'kop',n:2,t:['Leden']},{s:'li',n:0,o:true,t:['Eerste punt']},{s:'li',n:0,o:true,t:['Tweede punt']},{s:'li',n:1,o:false,t:['Onderpunt']},
          {s:'tabel',kop:true,rijen:[[['Naam'],['Aantal']],[['Leden'],['42']],[['Vrijwilligers'],['7']]]},
          {s:'beeld',src:png,alt:'Logo'},{s:'beeld',src:'https://example.org/spoor.png',alt:'Van internet'},
          {s:'p',t:[{x:'gevaarlijk',a:'javascript:alert(1)'},' <img src=x onerror=alert(1)> ']},{s:'pre',x:'regel 1\nregel 2'},{s:'hr'},{s:'p',t:['Het jaarverslag eindigt hier.']}]}},
        'Nieuwsbrief.docx':{soort:'docx',grootte:8000000,model:{titel:'Nieuwsbrief.docx',soort:'docx',afgekapt:false,pagina:true,basis:11,breedte:451,blokken:[
          {s:'kop',n:1,t:[{x:'Nieuwsbrief 3',z:28,c:'2F5496',b:1}],j:'c',na:8},{s:'p',t:['Beste ',{x:'ouders',c:'C00000',z:14},{x:'geel',h:'FFFF00'},{x:'boos',c:'red;background:url(x)',z:'9e9'}],il:36,fi:-18,vb:12,bg:'EEEEEE'},
          {s:'wit',na:8},{s:'beeld',src:png,alt:'',w:225,j:'c'},{s:'tabel',kop:false,rijen:[[['Wit op blauw']]],bg:[['1F4E79']]}]}},
        'Map.zip':{soort:'zip',grootte:5000,items:['Verslag.docx','Boek.epub','Film.mp4'],model:{titel:'',soort:'zip',afgekapt:false,blokken:[
          {s:'bestand',naam:'Verslag.docx',grootte:23456,i:0},{s:'bestand',naam:'Boek.epub',grootte:9000,i:1},{s:'bestand',naam:'Film.mp4',grootte:900000,i:2}]}},
        'Boek.epub':{soort:'epub',grootte:9000,model:{titel:'',soort:'epub',afgekapt:false,blokken:[]}},
        'Film.mp4':{soort:'media',grootte:900000,model:{titel:'',soort:'media',afgekapt:false,blokken:[{s:'media',mime:'video/mp4'}]}},
        'Brief.eml':{soort:'eml',grootte:3000,items:['Verslag.docx'],model:{titel:'Uitnodiging',soort:'eml',afgekapt:false,blokken:[
          {s:'meta',k:'Van',v:'Secretaris <secr@example.org>'},{s:'meta',k:'Onderwerp',v:'Uitnodiging'},{s:'p',t:['Beste leden, bijgaand het verslag.']},{s:'bestand',naam:'Verslag.docx',grootte:23456,i:0}]}}
      }; },
    _dlOpen(naam, erbij){ const d=this._dlDocs()[naam]; if(!d) return {error:'Dit soort bestand kan de Documentlezer niet openen'}; if(!erbij){ this._dlz.stapel=[]; this._dlz.houden=false; } this._dlz.stapel.push(Object.assign({naam},d)); return {ok:true}; },
    docLezerKies(){ this._dlz.calls.push(['kies']); setTimeout(()=>onDocLezer(this._dlz.antwoord||this._dlOpen(this._dlz.kies||'Verslag.docx',false)),this._dlz.traag); },
    docLezerWacht(){ const w=this._dlz.wacht; this._dlz.wacht=''; return w||''; },
    docLezer(){ const st=this._dlz.stapel, n=st[st.length-1]; if(!n) return ''; return JSON.stringify({naam:n.naam,diepte:st.length,grootte:n.grootte,houden:!!this._dlz.houden,model:n.model}); },
    docLezerHouden(aan){ this._dlz.houden=!!aan&&this._dlz.stapel.length>0; return this._dlz.houden; },
    docLezerItem(i){ this._dlz.calls.push(['item',i]); const st=this._dlz.stapel, n=st[st.length-1]; setTimeout(()=>onDocLezer(n&&n.items&&n.items[i]?this._dlOpen(n.items[i],true):{error:'Dit bestand staat niet in het archief'}),this._dlz.traag); },
    docLezerTerug(){ if(this._dlz.stapel.length<=1) return false; this._dlz.stapel.pop(); return true; },
    docLezerBoven(){ const st=this._dlz.stapel, n=st[st.length-1]; return n ? JSON.stringify({naam:n.naam, diepte:st.length, grootte:n.grootte}) : ''; },
    docLezerNaarEreader(id){ this._dlz.calls.push(['naarEreader',id]); },
    docLezerSluit(){ this._dlz.calls.push(['sluit']); this._dlz.stapel=[]; this._dlz.houden=false; },
    docLezerElders(){ const st=this._dlz.stapel, n=st[st.length-1]; this._dlz.calls.push(['elders',n&&n.soort]); setTimeout(()=>onDocLezerElders(n&&n.soort==='epub'?{ereader:'b1'}:{ok:true}),this._dlz.traag); },
    docLezerNaarKluis(){ const st=this._dlz.stapel, n=st[st.length-1]; this._dlz.calls.push(['kluis',n&&n.naam]); setTimeout(()=>onDocLezerKluis(this._dlz.kluisFout?{error:this._dlz.kluisFout}:{id:'kdl0000001'}),this._dlz.traag); },
    docLezerPdf(){ const st=this._dlz.stapel, n=st[st.length-1]; this._dlz.calls.push(['pdf',n&&n.naam]); setTimeout(()=>onDocLezerPdf({name:'Jaarverslag.pdf'}),this._dlz.traag); },
    // ----- Pakketten -----
    // Bestanden: een kleine opslag in het geheugen (plek '0' intern, '1' SD-kaart), met prullenbak
    _bs:{calls:[],traag:30,toegang:true,prul:true,dagen:30,bak:[],fs:null,nr:0,kluisFout:''},
    _bsInit(){
      if (this._bs.fs) return this._bs.fs;
      const nu = Date.now(), dag = 86400000;
      const f = (s, t) => ({ d: false, s, t: t || nu - dag }), m = (kids, t) => ({ d: true, t: t || nu - 2 * dag, kids: kids || {} });
      this._bs.fs = {
        '0': m({ Download: m({ 'Factuur.pdf': f(120000), 'Verslag.docx': f(48000, nu - 3 * dag), 'foto.jpg': f(2400000), 'liedje.mp3': f(5100000), 'setup.apk': f(9000000), '<img src=x onerror=alert(1)>.txt': f(12) }),
          Documents: m({ 'Notities.txt': f(300) }), DCIM: m({ Camera: m({ 'IMG_0001.jpg': f(3000000), 'IMG_0002.jpg': f(3100000, nu - 2 * dag), 'IMG_0003.png': f(900000, nu - 3 * dag), 'video.mp4': f(9e6) }) }), Pictures: m(), Music: m(), Movies: m(), '.verborgen': m({ 'geheim.txt': f(5) }) }),
        '1': m({ Muziek: m({ 'nummer.flac': f(30000000) }) })
      };
      return this._bs.fs;
    },
    _bsNode(plek, pad){
      const fs = this._bsInit(), r = fs[plek]; if (!r) throw new Error('Deze plek bestaat niet meer');
      const delen = String(pad || '').split('/').filter(Boolean);
      if (delen.some(x => x === '..' || x === '.')) throw new Error('Onbekend bestand');
      let n = r; for (const x of delen) { if (!n.d || !n.kids[x]) return null; n = n.kids[x]; }
      return n;
    },
    _bsOuder(plek, pad){ const d = String(pad || '').split('/').filter(Boolean), naam = d.pop(); return { map: this._bsNode(plek, d.join('/')), naam }; },
    _bsFout(e){ return JSON.stringify({ ok: false, fout: (e && e.message) || 'Dat lukte niet' }); },
    _bsGrootte(n){ return n.d ? Object.values(n.kids).reduce((a, k) => a + this._bsGrootte(k), 0) : n.s; },
    _bsVrij(map, naam){ if (!map.kids[naam]) return naam; const i = naam.lastIndexOf('.'), b = i > 0 ? naam.slice(0, i) : naam, e = i > 0 ? naam.slice(i) : ''; for (let k = 2; ; k++) if (!map.kids[b + ' (' + k + ')' + e]) return b + ' (' + k + ')' + e; },
    _bsNaam(n){ const s = String(n || '').trim(); if (!s) throw new Error('Vul een naam in'); if (s === '.' || s === '..' || /[\/\\\x00-\x1f]/.test(s) || s.toLowerCase() === '.tools-prullenbak') throw new Error('Deze naam kan niet'); return s; },
    _bsMet(n){ const e = (String(n).split('.').pop() || '').toLowerCase(); return e === 'pdf' ? 'pdf' : ['jpg','jpeg','png','webp','gif','heic'].includes(e) ? 'beeld' : ['docx','doc','txt','xlsx','zip','eml','csv','json','html','epub','md'].includes(e) ? 'lezer' : ['mp3','flac','mp4','m4a','ogg','wav','webm','mkv'].includes(e) ? 'media' : 'elders'; },
    bestanden(){ this._bsInit(); this._bs.calls.push(['overzicht']);
      return JSON.stringify({ ok: true, toegang: this._bs.toegang, plekken: [{ id: '0', naam: 'Interne opslag', soort: 'intern', vrij: 21e9, totaal: 128e9 }, { id: '1', naam: 'SD-kaart', soort: 'extern', vrij: 3e9, totaal: 32e9 }],
        snel: this._bs.toegang ? [['Download', 'download'], ['Documents', 'document'], ['DCIM', 'camera'], ['Pictures', 'image'], ['Music', 'music'], ['Movies', 'play']].map(([pad, icoon]) => ({ plek: '0', pad, icoon })) : [],
        prullenbak: this._bs.toegang ? this._bs.bak.reduce((a, b) => a + (b.samen || 1), 0) : 0, inst: { prullenbak: this._bs.prul, dagen: this._bs.dagen } }); },
    _bestandenLijst(plek, pad){ try { if (!this._bs.toegang) throw new Error('Tools heeft nog geen toegang tot je bestanden'); const n = this._bsNode(plek, pad); if (!n || !n.d) throw new Error('Deze map bestaat niet meer');
      return JSON.stringify({ ok: true, plek, pad: String(pad || '').split('/').filter(Boolean).join('/'), meer: false, items: Object.keys(n.kids).map(k => { const x = n.kids[k]; return x.d ? { n: k, d: true, t: x.t } : { n: k, d: false, s: x.s, t: x.t }; }) }); } catch (e) { return this._bsFout(e); } },
    _bestandenInfo(plek, pad){ try { const n = this._bsNode(plek, pad); if (!n) throw new Error('Dit bestand bestaat niet meer'); const tel = x => x.d ? Object.values(x.kids).reduce((a, k) => a + tel(k), 0) : 1;
      return JSON.stringify({ ok: true, d: n.d, s: this._bsGrootte(n), n: tel(n), afgekapt: false, t: n.t }); } catch (e) { return this._bsFout(e); } },
    bestandenLijstLos(plek, pad, nr){ const r = Object.assign(JSON.parse(this._bestandenLijst(plek, pad)), { nr }); setTimeout(() => onBestandenLijst(r), this._bs.lijstTraag || 0); },
    bestandenInfoLos(plek, pad, nr){ const r = Object.assign(JSON.parse(this._bestandenInfo(plek, pad)), { nr }); setTimeout(() => onBestandenInfo(r), 0); },
    bestandenToegang(){ this._bs.calls.push(['toegang']); },
    bestandenOpen(plek, pad){ try { const n = this._bsNode(plek, pad); if (!n || n.d) throw new Error('Dit bestand bestaat niet meer'); const met = this._bsMet(pad); this._bs.calls.push(['open', pad, met]);
      if (met === 'lezer') { const naam = String(pad).split('/').pop(); setTimeout(() => onDocLezer(this._dlOpen(naam, false)), this._bs.traag); }
      return JSON.stringify({ ok: true, met }); } catch (e) { return this._bsFout(e); } },
    bestandenOpenReeks(plek, map, namen, at){ try { const l = JSON.parse(namen); if (!l[at]) throw new Error('Onbekend bestand'); const pad = (map ? map + '/' : '') + l[at];
      const n = this._bsNode(plek, pad); if (!n || n.d) throw new Error('Dit bestand bestaat niet meer'); this._bs.calls.push(['reeks', map, l, at]); return JSON.stringify({ ok: true, met: 'beeld', n: l.length }); } catch (e) { return this._bsFout(e); } },
    bestandenZoek(plek, pad, vraag, overal, verborgen, nr){ this._bs.calls.push(['zoek', plek, pad, vraag, !!overal, nr]);
      const woorden = String(vraag || '').toLowerCase().split(/\s+/).filter(Boolean), uit = [];
      const loop = (pl, node, waar) => { Object.keys(node.kids).forEach(k => { const x = node.kids[k]; if (!verborgen && k.startsWith('.')) return;
        if (woorden.length && woorden.every(w => k.toLowerCase().includes(w))) uit.push(Object.assign({ plek: pl, n: k, p: waar, d: x.d, t: x.t }, x.d ? {} : { s: x.s }));
        if (x.d) loop(pl, x, waar ? waar + '/' + k : k); }); };
      try { const fs = this._bsInit(); if (!this._bs.toegang) throw new Error('Tools heeft nog geen toegang tot je bestanden');
        if (overal) Object.keys(fs).forEach(pl => loop(pl, fs[pl], '')); else { const n = this._bsNode(plek, pad); if (n && n.d) loop(plek, n, String(pad || '')); }
        setTimeout(() => onBestandenZoek({ nr, ok: true, items: uit, afgekapt: false }), this._bs.traag);
      } catch (e) { setTimeout(() => onBestandenZoek(Object.assign(JSON.parse(this._bsFout(e)), { nr })), this._bs.traag); } },
    bestandenZoekStop(){ this._bs.calls.push(['zoekstop']); },
    bestandenElders(plek, pad){ try { if (!this._bsNode(plek, pad)) throw new Error('Dit bestand bestaat niet meer'); this._bs.calls.push(['elders', pad]); return '{"ok":true}'; } catch (e) { return this._bsFout(e); } },
    bestandenDeel(plek, paden){ try { const l = JSON.parse(paden); l.forEach(p => { const n = this._bsNode(plek, p); if (!n || n.d) throw new Error('Dit bestand bestaat niet meer'); }); this._bs.calls.push(['deel', l]); return '{"ok":true}'; } catch (e) { return this._bsFout(e); } },
    bestandenNaarKluis(plek, pad){ this._bs.calls.push(['kluis', pad]); setTimeout(() => onBestandenKluis(this._bs.kluisFout ? { ok: false, fout: this._bs.kluisFout } : { ok: true, id: 'kbs0000001' }), this._bs.traag); },
    bestandenNieuweMap(plek, pad, naam){ try { const m = this._bsNode(plek, pad), n = this._bsNaam(naam); if (!m || !m.d) throw new Error('Deze map bestaat niet meer'); if (m.kids[n]) throw new Error('Er staat hier al iets met deze naam');
      m.kids[n] = { d: true, t: Date.now(), kids: {} }; this._bs.calls.push(['map', pad, n]); return JSON.stringify({ ok: true, pad: (pad ? pad + '/' : '') + n }); } catch (e) { return this._bsFout(e); } },
    bestandenHernoem(plek, pad, naam){ try { const o = this._bsOuder(plek, pad), n = this._bsNaam(naam); if (!o.map || !o.map.kids[o.naam]) throw new Error('Dit bestand bestaat niet meer'); if (n !== o.naam && o.map.kids[n]) throw new Error('Er staat hier al iets met deze naam');
      const x = o.map.kids[o.naam]; delete o.map.kids[o.naam]; o.map.kids[n] = x; this._bs.calls.push(['hernoem', pad, n]); return JSON.stringify({ ok: true, pad: n }); } catch (e) { return this._bsFout(e); } },
    bestandenWerk(json){ let w; try { w = JSON.parse(json); if (!['kopieer', 'verplaats', 'weg'].includes(w.actie)) throw new Error('Dat lukte niet'); } catch (e) { return this._bsFout(e); }
      if (this._bs.bezig) return this._bsFout(new Error('Er loopt al iets; wacht even'));
      this._bs.bezig = true; this._bs.calls.push(['werk', w]);
      setTimeout(() => { this._bs.bezig = false; let n = 0, mis = 0, fout = '';
        try {
          const doel = w.actie === 'weg' ? null : this._bsNode(w.naarPlek, w.naar);
          for (const p of w.paden || []) {
            const o = this._bsOuder(w.plek, p); if (!o.map || !o.map.kids[o.naam]) continue; const x = o.map.kids[o.naam];
            if (w.actie === 'weg') { delete o.map.kids[o.naam]; if (this._bs.prul) this._bs.bak.push({ plek: w.plek, plekNaam: w.plek === '0' ? 'Interne opslag' : 'SD-kaart', id: 'b' + (++this._bs.nr), naam: o.naam, pad: p, t: Date.now(), d: x.d, s: this._bsGrootte(x), weg: Date.now() + this._bs.dagen * 864e5, x }); n++; continue; }
            if (w.actie === 'verplaats' && (w.naar + '/').startsWith(p + '/') && w.plek === w.naarPlek) { mis++; fout = 'Een map kan niet in zichzelf'; continue; }
            if (w.actie === 'verplaats' && o.map === doel) { n++; continue; }
            const naam = this._bsVrij(doel, o.naam); doel.kids[naam] = w.actie === 'kopieer' ? JSON.parse(JSON.stringify(x)) : x; if (w.actie === 'verplaats') delete o.map.kids[o.naam]; n++;
          }
        } catch (e) { mis++; fout = e.message; }
        onBestanden({ ok: mis === 0, actie: w.actie, n, mis, fout: mis ? fout || 'Niet alles is gelukt' : '', prullenbak: w.actie === 'weg' && this._bs.prul });
      }, this._bs.traag);
      return ''; },
    bestandenPrullenbak(){ return JSON.stringify({ ok: true, dagen: this._bs.dagen, items: this._bs.toegang ? this._bs.bak.map(b => { const o = Object.assign({}, b); delete o.x; o.weg = b.t + this._bs.dagen * 864e5; return o; }) : [] }); },
    bestandenTerugLos(json){ if (this._bs.bezig) return this._bsFout(new Error('Er loopt al iets; wacht even')); this._bs.calls.push(['teruglos']); setTimeout(() => onBestanden(Object.assign({ actie: 'terug' }, JSON.parse(this.bestandenTerug(json)))), this._bs.traag); return ''; },
    bestandenTerug(json){ let n = 0, mis = 0; JSON.parse(json).forEach(k => { const i = this._bs.bak.findIndex(b => b.plek === k.plek && b.id === k.id); if (i < 0) { mis++; return; }
      const b = this._bs.bak.splice(i, 1)[0]; if (b.samen) { b.x.forEach(w => { const q = this._bsOuder(w.plek, w.pad); if (q.map) q.map.kids[this._bsVrij(q.map, q.naam)] = w.x; }); n++; return; }
      const o = this._bsOuder(b.plek, b.pad); if (!o.map) { mis++; return; } o.map.kids[this._bsVrij(o.map, o.naam)] = b.x; n++; });
      this._bs.calls.push(['terug', n]); return JSON.stringify({ ok: mis === 0, n, mis }); },
    bestandenDefinitief(json){ if (this._bs.bezig) return this._bsFout(new Error('Er loopt al iets; wacht even')); this._bs.bezig = true;
      setTimeout(() => { this._bs.bezig = false; let n;
        if (json === 'alles') { n = this._bs.bak.length; this._bs.bak = []; } else { const l = JSON.parse(json), voor = this._bs.bak.length; this._bs.bak = this._bs.bak.filter(b => !l.some(k => k.plek === b.plek && k.id === b.id)); n = voor - this._bs.bak.length; }
        this._bs.calls.push(['definitief', n]); onBestanden({ ok: true, actie: 'definitief', n }); }, this._bs.traag); return ''; },
    bestandenInst(json){ const o = JSON.parse(json); if ('prullenbak' in o) this._bs.prul = !!o.prullenbak; if ('dagen' in o) this._bs.dagen = [1, 7, 14, 30, 60, 90].includes(+o.dagen) ? +o.dagen : 30; this._bs.calls.push(['inst', o]); return JSON.stringify({ ok: true, prullenbak: this._bs.prul, dagen: this._bs.dagen }); },
    // Ruimte vrijmaken: één ronde langs _bs.fs, "dezelfde inhoud" = zelfde grootte en hetzelfde veld h (of niets)
    _bsrMnd:[1,3,6,12,24], _bsrDag:[30,91,182,365,730],
    _bsrLoop(verborgen){ const uit = [], fs = this._bsInit(); Object.keys(fs).forEach(plek => { const loop = (m, p) => Object.keys(m.kids).forEach(k => { const x = m.kids[k]; if (!verborgen && k.startsWith('.')) return;
      if (x.d) { if (!/^Android\/(data|obb)$/.test((p ? p + '/' : '') + k)) loop(x, p ? p + '/' + k : k); } else uit.push({ i: uit.length, plek, n: k, p, d: false, s: x.s, t: x.t, h: x.h || '', weg: false }); }); loop(fs[plek], ''); }); return uit; },
    _bsrIt(x){ return { i: x.i, plek: x.plek, n: x.n, p: x.p, d: false, s: x.s, t: x.t }; },
    _bsrOudMap(p){ const d = p.split('/'); if (d[0] === 'Download') return [d[0], 'download']; const w = d.indexOf('WhatsApp'); return w >= 0 && d[w + 1] === 'Media' && d.length > w + 2 ? [d.slice(0, w + 3).join('/'), 'berichten'] : null; },
    _bsrStand(){ const z = this._bsr, prulS = this._bs.bak.reduce((a, b) => a + (b.s || 0), 0); if (!z.l) return { ok: true, bezig: !!z.bezig };
      const l = z.l.filter(x => !x.weg), min = z.min * 1000, dub = [];
      z.groepen.forEach((ids, g) => { const st = ids.map(i => z.l[i]).filter(x => !x.weg).sort((a, b) => a.t - b.t); if (st.length > 1 && st[0].s >= min) dub.push({ g, s: st[0].s, n: st.length, stukken: st.map(x => this._bsrIt(x)) }); });
      dub.sort((a, b) => b.s * (b.n - 1) - a.s * (a.n - 1));
      const oud = z.oud.map((o, g) => ({ g, plek: o.plek, map: o.map, soort: o.soort, per: this._bsrDag.map(d => { const k = o.ids.map(i => z.l[i]).filter(x => !x.weg && x.t <= z.t - d * 864e5); return [k.length, k.reduce((a, x) => a + x.s, 0)]; }) })).filter(o => o.per[0][0]);
      return { ok: true, bezig: !!z.bezig, nr: z.nr, tools: z.tools, prul: this._bs.bak.length > 0, prulS, ronde: { t: z.t, groot: l.slice().sort((a, b) => b.s - a.s).slice(0, 100).map(x => this._bsrIt(x)), dubbel: dub.slice(0, 300), dubbelN: dub.length, dubbelS: dub.reduce((a, g) => a + g.s * (g.n - 1), 0),
        oud, maanden: this._bsrMnd, bestanden: z.l.length, bytes: z.l.reduce((a, x) => a + x.s, 0), afgekapt: !!z.gestopt, gestopt: !!z.gestopt, dubbelAfgekapt: false } }; },
    bestandenRuimteStand(){ this._bs.calls.push(['ruimtestand']); setTimeout(() => onBestandenRuimte(this._bsrStand()), 5); },
    bestandenRuimte(json){ const o = JSON.parse(json), z = this._bsr; if (z.bezig) return this._bsFout(new Error('Er loopt al iets; wacht even')); if (!this._bs.toegang) return this._bsFout(new Error('Tools heeft nog geen toegang tot je bestanden'));
      z.bezig = true; z.stop = false; this._bs.calls.push(['ruimte', o]); const vg = x => uiVoortgang(Object.assign({ soort: 'bestanden-ruimte', nr: 1, van: 1 }, x)), tr = this._bs.traag;
      setTimeout(() => vg({ stap: 'zoeken', gedaan: 512, totaal: 0 }), tr / 3); setTimeout(() => { if (!z.stop) vg({ stap: 'vergelijken', gedaan: 4e6, totaal: 8e6 }); }, tr * 2 / 3);
      setTimeout(() => { vg({ klaar: true }); z.bezig = false; z.gestopt = z.stop; z.min = o.minKb; z.nr = (z.nr || 0) + 1; z.t = Date.now(); z.l = this._bsrLoop(o.verborgen);
        const m = {}, od = {}; z.l.forEach(x => { if (x.h) (m[x.s + '|' + x.h] = m[x.s + '|' + x.h] || []).push(x.i); const g = x.t <= z.t - 30 * 864e5 && this._bsrOudMap(x.p); if (g) { const k = x.plek + '|' + g[0]; (od[k] = od[k] || { plek: x.plek, map: g[0], soort: g[1], ids: [] }).ids.push(x.i); } });
        z.groepen = Object.values(m).filter(a => a.length > 1); z.oud = Object.values(od); onBestandenRuimte(this._bsrStand()); }, tr);
      return ''; },
    bestandenRuimteStop(){ this._bsr.stop = true; this._bs.calls.push(['ruimtestop']); },
    bestandenRuimteOud(nr, g, mnd){ const z = this._bsr; if (nr !== z.nr || !z.oud[g]) return this._bsFout(new Error('Zoek eerst opnieuw')); const d = this._bsrDag[Math.max(0, this._bsrMnd.indexOf(mnd))];
      const l = z.oud[g].ids.map(i => z.l[i]).filter(x => !x.weg && x.t <= z.t - d * 864e5).sort((a, b) => b.s - a.s); return JSON.stringify({ ok: true, items: l.map(x => this._bsrIt(x)), n: l.length, s: l.reduce((a, x) => a + x.s, 0) }); },
    bestandenRuimteWeg(json){ const o = JSON.parse(json), z = this._bsr; if (o.nr !== z.nr) return this._bsFout(new Error('Zoek eerst opnieuw')); if (o.prul !== this._bs.prul) return this._bsFout(new Error('Dat lukte niet')); if (this._bs.bezig) return this._bsFout(new Error('Er loopt al iets; wacht even'));
      this._bs.bezig = true; this._bs.calls.push(['ruimteweg', o]);
      setTimeout(() => { this._bs.bezig = false; let n = 0, s = 0, anders = 0; const ids = o.dubbel ? [].concat(...o.dubbel.map(k => z.groepen[k.g].includes(k.houd) && !z.l[k.houd].weg ? z.groepen[k.g].filter(i => i !== k.houd) : [])) : o.stukken, weg = [];
        ids.map(i => z.l[i]).filter(x => x && !x.weg).forEach(x => { const pad = (x.p ? x.p + '/' : '') + x.n, q = this._bsOuder(x.plek, pad), f = q.map && q.map.kids[q.naam]; if (!f || f.s !== x.s || f.t !== x.t) { anders++; return; } delete q.map.kids[q.naam]; x.weg = true; n++; s += x.s; weg.push({ plek: x.plek, pad, naam: x.n, s: x.s, x: f }); });
        const bak = b => this._bs.bak.push(Object.assign({ plekNaam: b.plek === '0' ? 'Interne opslag' : 'SD-kaart', id: 'b' + (++this._bs.nr), t: Date.now(), d: false }, b));
        if (this._bs.prul) { if (weg.length >= 40) bak({ plek: weg[0].plek, naam: '', pad: '', s, samen: weg.length, x: weg }); else weg.forEach(bak); }
        onBestandenRuimteWeg({ ok: true, prullenbak: this._bs.prul, n, s, mis: 0, anders, fout: '', stand: this._bsrStand() }); }, this._bs.traag); return ''; },
    _bsr:{ tools: [{ k: 'modellen', s: 3.2e9 }, { k: 'podcasts', s: 8.4e8 }, { k: 'cache', s: 9e7 }, { k: 'kluis', s: 5e7 }, { k: 'backup', s: 2.1e9 }] },
    // ----- WhatsApp-assistent (93-whatsapp-assistent.js): verzonnen gesprekken -----
    _wl:{calls:[],traag:30,toegang:true,model:true,direct:true,stand:1,fout:'',signalen:true,backup:true,leesbaar:true,concept:'Prima, tot dan!',schrijf:0},
    _wlInit(){
      if (this._wl.chats) return this._wl;
      const nu = Date.now(), u = 3600000, b = (t, van, tekst, ik) => ({ t: nu - t * u, van: ik ? '' : van, tekst, ik: !!ik });
      this._wl.inst = { aan: true, groepen: true, bundel: 5, laden: false, bewaar: 7 };
      this._wl.aangevuldAt = nu - 9 * u;
      this._wl.chats = [
        { id: 'c0000000000000001', jid: '31600000001@s.whatsapp.net', naam: 'Kees Jansen', groep: false, volgt: true, berichten: [b(5, '', 'Zullen we morgen lunchen?'), b(4, '', 'Leuk, waar?', true), b(1, '', 'Bij de haven om 12:30. Neem jij de tekeningen mee?')], klaarTot: 0,
          analyse: { jid: '31600000001@s.whatsapp.net', tot: nu - u, op: nu - u / 2, samenvatting: 'Kees wil morgen lunchen bij de haven.', wacht: true, vraag: 'Of je de tekeningen meeneemt', concept: 'Ja, die neem ik mee. Tot morgen!' },
          punten: [{ id: 'p0000000000000001', soort: 'afspraak', wat: 'Lunch bij de haven', dag: rgDayAdd(rgToday(), 1), tijd: '12:30', t: nu - u, st: 'open' }, { id: 'p0000000000000002', soort: 'taak', wat: 'Tekeningen meenemen', dag: '', tijd: '', t: nu - u, st: 'open' }] },
        { id: 'c0000000000000002', naam: '<b>Buurt</b>', groep: true, volgt: true, berichten: [b(3, 'Els', '<img src=x onerror="window.__wlXss=1">Wie heeft er een ladder?')], klaarTot: 0, punten: [] },
        { id: 'c0000000000000003', naam: 'Sportclub', groep: true, volgt: false, berichten: [], klaarTot: 0, punten: [] }];
      return this._wl;
    },
    _wlWacht(c){ const a = c.analyse || {}, ik = Math.max(0, ...c.berichten.filter(x => x.ik).map(x => x.t)); return !!a.wacht && c.volgt && ik <= a.tot && c.klaarTot < a.tot; },
    _wlDoen(c){ const l = Math.max(0, ...c.berichten.filter(x => !x.ik).map(x => x.t)); return c.volgt && l > ((c.analyse || {}).tot || 0); },
    walive(){ const s = this._wlInit(); s.calls.push(['lees']);
      return JSON.stringify({ ok: true, inst: s.inst, toegang: s.toegang, verbonden: s.toegang, model: s.model, bezig: !!s.loopt, signalen: s.signalen, backup: s.backup, leesbaar: s.leesbaar, aangevuldAt: s.aangevuldAt, stand: s.stand,
        chats: s.chats.map(c => { const l = c.berichten[c.berichten.length - 1], a = c.analyse || {}; return { id: c.id, naam: c.naam, groep: c.groep, volgt: c.volgt, t: l ? l.t : 0, laatst: l ? l.tekst.slice(0, 160) : '', laatstIk: !!(l && l.ik), wacht: this._wlWacht(c), vraag: a.vraag || '', samenvatting: a.samenvatting || '', teDoen: this._wlDoen(c) && !c.mislukt, mislukt: !!c.mislukt, punten: c.punten.filter(p => p.st === 'open') }; }) }); },
    waliveStand(){ return String(this._wl.stand); },
    waliveChat(id){ const s = this._wlInit(), c = s.chats.find(x => x.id === id); return c ? JSON.stringify(Object.assign({}, c, { ok: true, wacht: this._wlWacht(c), teDoen: this._wlDoen(c) && !c.mislukt, mislukt: !!c.mislukt, direct: s.direct })) : '{"ok":false}'; },
    waliveInstellen(json){ const s = this._wlInit(), o = JSON.parse(json); s.calls.push(['instellen', o]); if (s.fout) return JSON.stringify({ ok: false, fout: s.fout });
      if ('signalen' in o) { s.signalen = o.signalen; delete o.signalen; } Object.assign(s.inst, o); return '{"ok":true}'; },
    waliveToegang(){ this._wl.calls.push(['toegang']); },
    waliveAnalyse(id){ const s = this._wlInit(); if (s.loopt) return false; s.loopt = true; s.calls.push(['analyse', id]);
      setTimeout(() => { let n = 0; s.chats.forEach(c => { if ((id && c.id !== id) || (!id && !this._wlDoen(c)) || !c.berichten.length) return; n++; c.mislukt = false;
          const l = c.berichten[c.berichten.length - 1]; c.analyse = { jid: c.jid || '', tot: l.t, op: Date.now(), samenvatting: 'Els zoekt een ladder.', wacht: !l.ik, vraag: 'Of je een ladder hebt', concept: 'Ik heb er een.' }; });
        s.loopt = false; s.stand++; window.onWalive({ ok: true, id, gedaan: n, fouten: 0, over: 0 }); }, s.traag); return true; },
    waliveVul(){ const s = this._wlInit(); s.calls.push(['vul']); if (!s.leesbaar) return JSON.stringify({ ok: false, fout: t('Er zijn nog geen leesbare chats. Zet dat aan bij WhatsApp.') }); setTimeout(() => { s.aangevuldAt = Date.now(); window.onWalive({ ok: true, aangevuld: 2 }); }, s.traag); return '{"ok":true}'; },
    waliveAntwoord(id, tekst, gezien){ const s = this._wlInit(), c = s.chats.find(x => x.id === id); s.calls.push(['antwoord', id, tekst]); if (s.fout) return JSON.stringify({ ok: false, fout: s.fout });
      const pin = String(gezien).split('|'); if (c.jid ? pin.length !== 2 || pin[1] !== c.jid : !(Math.max(0, ...c.berichten.filter(x => !x.ik).map(x => x.t)) <= (parseInt(pin[0], 10) || 0))) return JSON.stringify({ ok: false, nieuw: true, fout: t('Er kwam net iets bij. Kijk eerst of je antwoord nog klopt.') });
      if (!s.direct) return '{"ok":true,"hoe":"open"}'; c.berichten.push({ t: Date.now(), van: '', tekst, ik: true }); return '{"ok":true,"hoe":"melding"}'; },
    waliveOpen(id){ this._wl.calls.push(['open', id]); return '{"ok":true}'; },
    waliveConcept(id, aanwijzing){ const s = this._wlInit(); s.calls.push(['concept', id, aanwijzing]); if (!s.model) return t('Download eerst een taalmodel (Instellingen → Taalmodel)');
      const nr = ++s.schrijf; setTimeout(() => { if (nr === s.schrijf) window.onWaliveToken(id, s.concept); }, s.traag); setTimeout(() => { if (nr === s.schrijf) window.onWaliveKlaar(id, ''); }, s.traag * 2); return ''; },
    waliveConceptStop(){ this._wl.schrijf++; this._wl.calls.push(['conceptstop']); },
    waliveKlaar(id){ const c = this._wlInit().chats.find(x => x.id === id); this._wl.calls.push(['klaar', id]); c.klaarTot = (c.analyse || {}).tot || Date.now(); return '{"ok":true}'; },
    walivePunt(id, punt, klaar){ const c = this._wlInit().chats.find(x => x.id === id), p = c && c.punten.find(x => x.id === punt); this._wl.calls.push(['punt', punt, klaar]); if (!p) return JSON.stringify({ ok: false, fout: t('Dat staat er niet meer.') }); p.st = klaar ? 'klaar' : 'open'; return '{"ok":true}'; },
    waliveVolg(id, aan){ const c = this._wlInit().chats.find(x => x.id === id); this._wl.calls.push(['volg', id, aan]); c.volgt = aan; if (!aan) { c.berichten = []; c.punten = []; delete c.analyse; } return '{"ok":true}'; },
    waliveWis(){ const s = this._wlInit(); s.chats = s.chats.filter(c => !c.volgt); this._wl.calls.push(['wis']); return '{"ok":true}'; },
    _pa:{calls:[],traag:30,deel:'',gmail:true,fout:''},
    _paInit(){
      if (this._pa.d) return this._pa.d;
      const nu = Date.now(), uur = 3600000, dag = 86400000;
      const z = (id, v, code, naam, stand, x) => Object.assign({ id, vervoerder: v, code, postcode: '', land: 'NL', naam, bron: 'hand', toegevoegd: nu - 2 * dag, gecontroleerd: nu - uur / 2, fout: '', fouten: 0, archief: false, stand }, x || {});
      this._pa.d = { versie: 1, instellingen: { postcode: '', stamgegevens: true, stamPostcode: '', meldingen: true, mail: false, bewaarDagen: 14 }, mail: { laatst: 0, fout: '', fouten: 0 }, zendingen: [
        z('p1', 'dhl', 'JVGL09999999990000000001', 'Schoenen', { fase: 'bezorger', tekst: 'De bezorger is onderweg', vast: false, bezorgd: 0, eta: { van: nu + uur, tot: nu + 3 * uur },
          gebeurtenissen: [{ t: nu - uur, tekst: 'De bezorger is onderweg', plek: 'Rotterdam', vast: false }, { t: nu - dag, tekst: 'Wordt gesorteerd', plek: 'Waalwijk', vast: true }, { t: nu - 2 * dag, tekst: '<img src=x onerror=alert(1)>', plek: '', vast: false }] }),
        z('p2', 'postnl', '3SABCD0000000001', '', null, { postcode: '' }),
        z('p3', 'dpd', '09999999999999', '<b>Boek</b>', { fase: 'bezorgd', tekst: 'Bezorgd', vast: true, bezorgd: nu - dag, gebeurtenissen: [{ t: nu - dag, tekst: 'Bezorgd', plek: '', vast: true }] })
      ] };
      return this._pa.d;
    },
    _paUit(){ const d = JSON.parse(JSON.stringify(this._paInit())), pcNodig = v => v === 'postnl' || v === 'gls';
      d.zendingen.forEach(o => { o.web = 'https://www.example.org/volg/' + o.code; o.postcodeNodig = pcNodig(o.vervoerder) && !o.postcode && !d.instellingen.postcode && !(d.instellingen.stamgegevens && d.instellingen.stamPostcode); o.volgt = !o.archief && !(o.stand && o.stand.fase === 'bezorgd') && !o.postcodeNodig; });
      d.signalen = d.instellingen.meldingen; d.signalenBron = this._pa.bron !== false; d.gmail = this._pa.gmail; return d; },
    pakketten(){ this._pa.calls.push(['lees']); return JSON.stringify(this._paUit()); },
    pakketHerken(tekst){ const s = String(tekst || ''), uit = [], pc = (/\b([1-9]\d{3}) ?([A-Z]{2})\b/.exec(s) || []).slice(1).join('');
      const zet = (v, c) => { if (!uit.some(x => x.code === c)) uit.push({ vervoerder: v, code: c, postcode: pc, land: 'NL' }); };
      (s.toUpperCase().match(/\bJVGL\d{6,}\b/g) || []).forEach(c => zet('dhl', c));
      (s.toUpperCase().match(/\b3S[A-Z]{4}\d{6,11}\b/g) || []).forEach(c => zet('postnl', c));
      if (/dpd/i.test(s)) (s.match(/\b0\d{13}\b/g) || []).forEach(c => zet('dpd', c));
      if (!uit.length && s.trim().length <= 60 && /^[A-Za-z0-9]{6,40}$/.test(s.trim())) zet('', s.trim().toUpperCase());
      return JSON.stringify(uit); },
    pakketDeelWacht(){ const t = this._pa.deel; this._pa.deel = ''; return t ? JSON.stringify({ tekst: t.slice(0, 20000), gevonden: JSON.parse(this.pakketHerken(t)) }) : ''; },
    pakketToevoegen(json){ const d = this._paInit(), o = JSON.parse(json); this._pa.calls.push(['toevoegen', o]);
      if (this._pa.fout) return JSON.stringify({ ok: false, fout: this._pa.fout });
      const al = d.zendingen.find(z => z.vervoerder === o.vervoerder && z.code === o.code); if (al) return JSON.stringify({ ok: true, id: al.id, al: true });
      const id = 'n' + d.zendingen.length; d.zendingen.push({ id, vervoerder: o.vervoerder, code: o.code, postcode: o.postcode || '', land: 'NL', naam: o.naam || '', bron: o.bron, toegevoegd: Date.now(), gecontroleerd: 0, fout: '', fouten: 0, archief: false, stand: null });
      setTimeout(() => { const z = d.zendingen.find(x => x.id === id); if (z) { z.gecontroleerd = Date.now(); z.stand = { fase: 'voorgemeld', tekst: 'Aangemeld', vast: true, bezorgd: 0, gebeurtenissen: [] }; } onPakketten({ ok: true, bekeken: 1, fouten: 0, momenten: 0 }); }, this._pa.traag);
      return JSON.stringify({ ok: true, id, al: false }); },
    pakketBijwerken(id){ this._pa.calls.push(['bijwerken', id]); setTimeout(() => onPakketten({ ok: true, bekeken: 1, fouten: 0, momenten: 0 }), this._pa.traag); },
    pakketWijzig(json){ const d = this._paInit(), o = JSON.parse(json), z = d.zendingen.find(x => x.id === o.id); this._pa.calls.push(['wijzig', o]);
      if (!z) return JSON.stringify({ ok: false, fout: 'Dit pakket staat er niet meer.' });
      if ('postcode' in o && o.postcode && !/^[1-9]\d{3} ?[A-Za-z]{2}$/.test(o.postcode.trim())) return JSON.stringify({ ok: false, fout: 'Dit is geen postcode.' });
      const was = z.postcode + '|' + z.vervoerder;
      ['naam', 'vervoerder', 'archief'].forEach(k => { if (k in o) z[k] = o[k]; }); if ('postcode' in o) z.postcode = o.postcode.replace(/\s/g, '').toUpperCase();
      const kijk = was !== z.postcode + '|' + z.vervoerder && !z.archief;
      if (kijk) setTimeout(() => onPakketten({ ok: true, bekeken: 1, fouten: 0, momenten: 0 }), this._pa.traag);
      return JSON.stringify({ ok: true, nakijken: kijk }); },
    pakketWeg(id){ const d = this._paInit(); this._pa.calls.push(['weg', id]); d.zendingen = d.zendingen.filter(z => z.id !== id); return '{"ok":true}'; },
    pakketInstellen(json){ const d = this._paInit(), o = JSON.parse(json); this._pa.calls.push(['instellen', o]);
      if ('postcode' in o && o.postcode && !/^[1-9]\d{3} ?[A-Za-z]{2}$/.test(o.postcode.trim())) return JSON.stringify({ ok: false, fout: 'Dit is geen postcode.' });
      Object.keys(o).forEach(k => { if (k !== 'stamPostcode') d.instellingen[k] = k === 'postcode' ? o.postcode.replace(/\s/g, '').toUpperCase() : o[k]; });
      if (d.instellingen.stamgegevens === false) d.instellingen.stamPostcode = '';
      return JSON.stringify({ ok: true, instellingen: d.instellingen }); },
    pakketMail(){ this._pa.calls.push(['mail']); setTimeout(() => { this._paInit().mail.laatst = Date.now(); onPakketMail({ ok: true, nieuw: 1, bekeken: 3 }); }, this._pa.traag); },
    pakketKopieer(id){ const z = this._paInit().zendingen.find(x => x.id === id); if (!z) return false; this._copied = z.code; return true; },
    // MCP-koppelingen: AI Report vraagt om inloggen (de browser komt meteen terug), een eigen koppeling niet
    _mcp: null,
    _mcInit(){
      if (!this._mcp) this._mcp = { servers: [{ id: 'aireport', naam: 'AI Report', url: 'https://mcp.aireport.nl/mcp', site: 'aireport.nl', nieuws: 'aireport', uitleg: 'Zoek in alle artikelen van AI Report. Daarvoor heb je een Premium-lidmaatschap nodig.', eigen: false },
          { id: 'internet', naam: 'Internet', url: 'https://mcp.exa.ai/mcp', site: 'exa.ai', nieuws: '', uitleg: 'Zoeken op internet via Exa, een zoekdienst in Amerika. Werkt zonder account, met een limiet op het gratis gebruik.', eigen: false, vrij: true }],
        soort: {}, cache: {}, uit: {}, zoek: {}, calls: [], traag: 60, browser: true, fout: '', items: null, tekst: '', gestopt: false };
      return this._mcp;
    },
    _mcTools(){ return [
      { naam: 'search_articles', titel: 'Artikelen zoeken', uitleg: 'Zoekt in alle artikelen van AI Report.', lezen: true, velden: [{ naam: 'query', soort: 'string', verplicht: true, titel: 'query', uitleg: 'Zoekterm' }, { naam: 'limit', soort: 'integer', verplicht: false, titel: 'limit', uitleg: '' }] },
      { naam: 'get_article', titel: 'Artikel lezen', uitleg: 'Geeft de hele tekst van een artikel.', lezen: true, velden: [{ naam: 'slug', soort: 'string', verplicht: true, titel: 'slug', uitleg: '' }] },
      { naam: 'bewaar_artikel', titel: 'Artikel bewaren', uitleg: 'Zet een artikel bij je bewaarde artikelen.', lezen: false, velden: [{ naam: 'slug', soort: 'string', verplicht: true, titel: 'slug', uitleg: '' }, { naam: 'map', soort: 'string', verplicht: false, titel: 'map', uitleg: '', keuzes: ['Later', 'Werk'] }] }]; },
    _mcStand(s){
      const st = this._mcInit(), k = st.cache[s.id] || {};
      return Object.assign({}, s, { host: s.url.replace(/^https:\/\//, '').replace(/[/:].*$/, ''), soort: st.soort[s.id] || '', verbonden: !!k.t, tools: k.t ? this._mcTools().length : 0, t: k.t || 0, fout: k.fout || '', ft: 0, serverNaam: k.t ? s.naam + ' MCP' : '' });
    },
    mcpLijst(){ const st = this._mcInit(); return JSON.stringify({ ok: true, servers: st.servers.map(s => this._mcStand(s)), max: 10 }); },
    mcpServer(id){
      const st = this._mcInit(), s = st.servers.find(x => x.id === id);
      if (!s) return JSON.stringify({ ok: false, fout: 'Deze koppeling bestaat niet meer' });
      const o = this._mcStand(s), uit = st.uit[id] || [];
      if (o.verbonden) o.tools = this._mcTools().map(x => Object.assign({}, x, { aan: !uit.includes(x.naam) }));
      else o.tools = [];
      const kan = o.verbonden ? ['search_articles'] : [];
      return JSON.stringify(Object.assign(o, { ok: true, zoek: st.zoek[id] || '', zoekAuto: kan.length && !uit.includes('search_articles') ? 'search_articles' : '', zoekKan: kan, serverUitleg: o.verbonden ? 'Artikelen van AI Report' : '' }));
    },
    mcpToevoegen(url, naam){
      const st = this._mcInit(); st.calls.push(['toevoegen', url, naam]);
      if (!/^https:\/\/[a-z0-9.-]+(:\d+)?(\/|$)/i.test(url || '')) return JSON.stringify({ ok: false, fout: 'Alleen een https-adres kan' });
      if (st.servers.some(s => s.url === url)) return JSON.stringify({ ok: false, fout: 'Deze koppeling staat er al' });
      const id = 'e' + (st.servers.length + 1000).toString(16) + '0000000';
      st.servers.push({ id: id.slice(0, 11), naam: naam || url.replace(/^https:\/\//, '').replace(/[/:].*$/, ''), url, site: '', nieuws: '', uitleg: '', eigen: true });
      return JSON.stringify({ ok: true, id: id.slice(0, 11) });
    },
    mcpWeg(id){ const st = this._mcInit(), s = st.servers.find(x => x.id === id); st.calls.push(['weg', id]); if (!s || !s.eigen) return JSON.stringify({ ok: false, fout: 'Deze koppeling kan niet weg' }); st.servers = st.servers.filter(x => x !== s); delete st.soort[id]; delete st.cache[id]; return '{"ok":true}'; },
    mcpVerbind(id){
      const st = this._mcInit(), s = st.servers.find(x => x.id === id); st.calls.push(['verbind', id]); st.gestopt = false;
      if (!s) return;
      const klaar = ingelogd => setTimeout(() => {
        if (st.gestopt) return;
        if (st.fout) { (st.cache[id] = st.cache[id] || {}).fout = st.fout; window.onMcp && window.onMcp({ id, ok: false, fout: st.fout }); return; }
        if (ingelogd) st.soort[id] = 'oauth';
        st.cache[id] = { t: Date.now() };
        window.onMcp && window.onMcp(Object.assign({ id, ok: true, tools: this._mcTools().length }, ingelogd ? { ingelogd: true } : {}));
      }, st.traag);
      if (!s.eigen && !s.vrij && !st.soort[id]) {
        setTimeout(() => { if (st.gestopt) return; window.onMcp && window.onMcp({ id, stap: 'browser' }); if (st.browser) klaar(true); }, st.traag);
        return;
      }
      klaar(false);
    },
    mcpInlogStop(){ const st = this._mcInit(); st.calls.push(['stop']); st.gestopt = true; },
    mcpSleutel(id, sleutel){ const st = this._mcInit(); st.calls.push(['sleutel', id]); if (!String(sleutel || '').trim()) return 'Vul eerst een sleutel in.'; st.soort[id] = 'sleutel'; this.mcpVerbind(id); return ''; },
    mcpUitloggen(id){ const st = this._mcInit(); st.calls.push(['uitloggen', id]); delete st.soort[id]; delete st.cache[id]; },
    mcpToolZet(id, tool, aan){ const st = this._mcInit(), u = st.uit[id] = (st.uit[id] || []).filter(x => x !== tool); if (!aan) u.push(tool); st.calls.push(['toolzet', id, tool, !!aan]); return '{"ok":true}'; },
    mcpZoekZet(id, tool){ const st = this._mcInit(); if (tool) st.zoek[id] = tool; else delete st.zoek[id]; st.calls.push(['zoekzet', id, tool]); return '{"ok":true}'; },
    _mcItems(){ return this._mcInit().items || [
      { titel: 'AI-agents in de praktijk', url: 'https://www.aireport.nl/artikel/ai-agents-in-de-praktijk', datum: '2026-11-20', tekst: 'Steeds meer bedrijven zetten AI-agents in voor klantenservice en planning.', soort: 'article' },
      { titel: 'Zo kies je een taalmodel', url: 'https://www.aireport.nl/artikel/taalmodel-kiezen', datum: '2026-10-02', tekst: 'Een vergelijking van open en gesloten modellen.', soort: 'article' }]; },
    mcpZoek(id, vraag, nr){
      const st = this._mcInit(); st.calls.push(['zoek', id, vraag]);
      setTimeout(() => {
        const net = st.servers.some(s => s.id === id && s.vrij), k = net ? st.cache[id] = { t: Date.now() } : st.cache[id];
        const r = net && st.zoekFout ? { ok: false, fout: st.zoekFout } : !k || !k.t ? { ok: false, fout: 'Log eerst in bij deze koppeling', inloggen: true } : { ok: true, tool: st.zoek[id] || 'search_articles', items: this._mcItems(), tekst: st.tekst };
        window.onMcpZoek && window.onMcpZoek(Object.assign(r, { vraag: nr, id }));
      }, st.traag);
    },
    mcpRoep(id, tool, args, nr, bevestigd){
      const st = this._mcInit(), x = this._mcTools().find(t => t.naam === tool); st.calls.push(['roep', id, tool, JSON.parse(args || '{}'), !!bevestigd]);
      setTimeout(() => {
        let r;
        if (!x) r = { ok: false, fout: 'Deze tool is er niet meer' };
        else if (!x.lezen && !bevestigd) r = { ok: false, fout: 'Deze tool kan iets veranderen: bevestig hem eerst' };
        else r = x.lezen ? { ok: true, items: this._mcItems(), tekst: '' } : { ok: true, items: [], tekst: 'Bewaard in ' + (JSON.parse(args || '{}').map || 'Later') + '.' };
        window.onMcpRoep && window.onMcpRoep(Object.assign(r, { vraag: nr, id, tool }));
      }, st.traag);
    },
    betalenKies(){ const st = this._btInit(); st.calls.push(['kies']); setTimeout(() => onBetalenHerkend(st.fout !== undefined ? { error: st.fout } : this._btHerkend('bestand')), st.traag); },
    betalenKopieer(t){ this._copied = t; },
    betalenKlaarzetten(id){ const st = this._btInit(); st.calls.push(['klaarzetten', id]); if (st.weiger) return st.weiger; st.uitkomst = JSON.stringify({ id, stand: 'ingevuld', bank: 'Rabobank' }); return ''; },
    betalenUitkomst(){ const st = this._btInit(), u = st.uitkomst; st.uitkomst = ''; return u; },
    // Veilig openen: een eenvoudige nabootsing van LinkControle en LinkVolgen (de echte controles staan in LinkControleTest)
    _vo:{calls:[],traag:30,deel:'',venster:true,volg:null},
    _voLink(s){
      const m = /^([a-z][a-z0-9+.-]*):/i.exec(s), schema = m ? m[1].toLowerCase() : '';
      if (schema && schema !== 'http' && schema !== 'https') return { ok: false, invoer: s, reden: 'geen-web', schema };
      const url = schema ? s : 'https://' + s, host = (/^[a-z]+:\/\/([^/?#:]+)/i.exec(url) || [])[1] || '';
      if (!host) return { ok: false, invoer: s, reden: 'ongeldig' };
      const h = host.toLowerCase(), domein = h.split('.').slice(-2).join('.'), b = [];
      let officieel = '';
      if (domein === 'rabobank.nl') officieel = 'Rabobank';
      else if (h.includes('rabobank')) b.push({ soort: 'merknaam', ernst: 'hoog', merk: 'Rabobank', echt: 'rabobank.nl', domein });
      if (h === 'bit.ly') b.push({ soort: 'verkorter', ernst: 'midden', dienst: 'bit.ly' });
      if (/^http:/i.test(url)) b.push({ soort: 'http', ernst: 'midden' });
      if (/\.apk$/i.test(url)) b.push({ soort: 'app', ernst: 'hoog', ext: 'apk' });
      const ernst = ['laag', 'midden', 'hoog'], max = Math.max(-1, ...b.map(x => ernst.indexOf(x.ernst)));
      const r = { ok: true, invoer: s, url, schema: schema || 'https', host: h, weergave: h, domein, pad: '', zonderSchema: !schema, oordeel: max < 0 ? 'geen' : ernst[max], bevindingen: b };
      if (officieel) r.officieel = officieel;
      return r;
    },
    veiligControleer(tekst){ this._vo.calls.push(['controleer', tekst]);
      const s = String(tekst || '').trim();
      let gev = s.match(/(?:\bhttps?:\/\/|\bwww\.|\b[a-z0-9-]+\.(?:nl|com|ly|example)\b)[^\s<>"']*/gi) || [];
      if (!gev.length && s && !/\s/.test(s)) gev = [s];
      return JSON.stringify({ links: gev.slice(0, 10).map(s => this._voLink(s.replace(/[.,;:!?)]+$/, ''))) }); },
    veiligVolg(url, id){ this._vo.calls.push(['volg', url, id]);
      const r = this._vo.volg ? Object.assign({}, this._vo.volg) : { ok: true, stappen: [{ url, soort: 'start', code: 301 }, { url: 'https://example.com/eind', soort: 'server', code: 200 }], eind: 'https://example.com/eind', code: 200, titel: 'Voorbeeldpagina', type: 'text/html', controle: this._voLink('https://example.com/eind') };
      r.id = id; setTimeout(() => window.onVeiligVolg && window.onVeiligVolg(r), this._vo.traag); },
    veiligOpen(url, js){ this._vo.calls.push(['open', url, js]); return JSON.stringify(this._vo.venster ? { ok: true } : { ok: false, reden: 'kan-niet' }); },
    veiligKopieer(url){ this._copied = url; },
    veiligDeelWacht(){ const t = this._vo.deel; this._vo.deel = ''; return t ? JSON.stringify({ tekst: t.slice(0, 20000) }) : ''; },
    betalenOpenLink(id){ const st = this._btInit(), b = st.lijst.find(x => x.id === id); if (!b || !b.link) return 'Deze betaling heeft geen betaallink'; st.calls.push(['link', b.link]); return ''; },
    signalenAiStop(){ const st = this._snInit(); if (st.ai) { clearTimeout(st.ai); st.ai = null; st.aiGestopt = true; } },
    // ----- Klembord delen (de echte versleuteling met WebCrypto, zoals Java en de pagina) -----
    _kb: null,
    _kbInit(){ if (!this._kb) this._kb = { s: null, cam: true, klembord: '', posts: [], calls: [] }; return this._kb; },
    _kbB64(b){ let x = ''; new Uint8Array(b).forEach(c => { x += String.fromCharCode(c); }); return btoa(x).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); },
    _kbUnB64(t){ if (!/^[A-Za-z0-9_-]*$/.test(t)) return null; const x = atob(t.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((t.length + 3) % 4)); return Uint8Array.from(x, c => c.charCodeAt(0)); },
    klembordStaat(){
      const s = this._kbInit().s, r = { ok: true, pagina: 'https://renevanes.github.io/renes-tools/klembord/', dienst: 'ntfy.sh' };
      if (!s) return JSON.stringify(Object.assign(r, { actief: false }));
      return JSON.stringify(Object.assign(r, { actief: true, modus: s.modus, dienst: s.dienst, verbonden: s.verbonden, dienstOk: s.dienstOk, over: Math.max(0, s.tot - Date.now()), controle: s.controle, wis: s.wis, paginas: s.paginas.size, ontvangen: s.ontvangen, verstuurd: s.verstuurd }));
    },
    klembordStart(tekst, opties){
      const k = this._kbInit(); k.calls.push(['start', tekst, opties]);
      const t0 = String(tekst || '').trim(), h = t0.indexOf('#'), f = h >= 0 ? t0.slice(h + 1) : '';
      if (!/^\d+[nd]~/.test(f)) return JSON.stringify({ ok: false, fout: 'geen-code' });
      if (t0.slice(0, h) !== 'https://renevanes.github.io/renes-tools/klembord/') return JSON.stringify({ ok: false, fout: 'andere-pagina' });
      if (!/^1[nd]~/.test(f)) return JSON.stringify({ ok: false, fout: 'versie' });
      const d = f.split('~'), rauw = this._kbUnB64(d[1] || '');
      if (!rauw || rauw.length !== 32) return JSON.stringify({ ok: false, fout: 'ongeldig' });
      const DR = /^(?=.{4,100}$)[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*\.[a-z]([a-z0-9-]{0,61}[a-z0-9])?(:[0-9]{1,5})?$/;
      if (d[0] === '1n' && !(d.length === 2 || (d.length === 3 && DR.test(d[2]) && !(/:(\d+)$/.test(d[2]) && (+d[2].split(':')[1] < 1 || +d[2].split(':')[1] > 65535))))) return JSON.stringify({ ok: false, fout: 'ongeldig' });
      const o = JSON.parse(opties || '{}'), min = [5, 10, 15, 30, 60].includes(o.min) ? o.min : 10;
      if (d[0] === '1d' && d.length < 6) return JSON.stringify({ ok: false, fout: 'ongeldig' });
      this.klembordStop(false);
      const s = { modus: d[0].slice(1), rauw, dienst: d[0] === '1n' && d[2] ? d[2] : 'ntfy.sh', tot: Date.now() + min * 60000, wis: [0, 30, 60, 120, 300].includes(o.wis) ? o.wis : 60, verbonden: false, dienstOk: false,
        ontvangen: [], verstuurd: [], open: new Map(), klaar: new Set(), paginas: new Set(), controle: '' };
      crypto.subtle.digest('SHA-256', new TextEncoder().encode('rt-klembord-controle:' + this._kbB64(rauw))).then(x => { const b = new Uint8Array(x); s.controle = String(((b[0] << 8) | b[1]) % 10000).padStart(4, '0'); });
      s.sleutel = crypto.subtle.importKey('raw', rauw, 'AES-GCM', false, ['encrypt', 'decrypt']);
      s.onderwerp = crypto.subtle.digest('SHA-256', new TextEncoder().encode('rt-klembord:' + this._kbB64(rauw))).then(x => this._kbB64(new Uint8Array(x).slice(0, 18)));
      k.s = s;
      if (s.modus === 'n') {
        setTimeout(() => { if (k.s === s) { s.dienstOk = true; window.onKlembord && window.onKlembord({ soort: 'staat' }); this._kbEnv(s, 'hallo'); } }, 20);
        return JSON.stringify({ ok: true, modus: 'n' });
      }
      if (d.length < 6) return JSON.stringify({ ok: false, fout: 'ongeldig' });
      const kandidaten = d.slice(5).map(c => { const x = c.split(','); return { t: x[0], a: x[1], p: +x[2] }; });
      return JSON.stringify({ ok: true, modus: 'd', aanbod: { ufrag: d[2], pwd: d[3], fp: d[4], kandidaten } });
    },
    async _kbVerstuur(s, env){
      const iv = crypto.getRandomValues(new Uint8Array(12)), key = await s.sleutel;
      const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData: new TextEncoder().encode('rt-klembord-1') }, key, new TextEncoder().encode(JSON.stringify(env))));
      const all = new Uint8Array(12 + ct.length); all.set(iv); all.set(ct, 12);
      const data = this._kbB64(all), n = Math.max(1, Math.ceil(data.length / 3000)), st = [];
      if (n > 40) return -1;
      for (let i = 0; i < n; i++) st.push('rk1.' + env.id + '.' + i + '.' + n + '.' + data.slice(i * 3000, (i + 1) * 3000));
      if (s.modus === 'd') { window.onKlembordUit && window.onKlembordUit({ stukken: st }); return; }
      const ow = await s.onderwerp;
      for (const x of st) { this._kbInit().posts.push(x); if (window.__kbPost) await window.__kbPost(ow, x, s.dienst); }
    },
    _kbEnv(s, soort, extra){ const env = Object.assign({ v: 1, van: 'tools', soort, id: this._kbB64(crypto.getRandomValues(new Uint8Array(9))), t: Date.now() }, extra || {}); this._kbVerstuur(s, env); return env; },
    async _kbIn(stuk){
      const k = this._kbInit(), s = k.s; if (!s) return;
      const d = String(stuk).split('.');
      if (d.length !== 5 || d[0] !== 'rk1') return;
      const i = +d[2], n = +d[3]; if (s.klaar.has(d[1])) return;
      let o = s.open.get(d[1]); if (!o) { o = { delen: new Array(n), binnen: 0 }; s.open.set(d[1], o); }
      if (o.delen[i] != null) return; o.delen[i] = d[4]; if (++o.binnen < n) return;
      s.open.delete(d[1]); s.klaar.add(d[1]);
      const b = this._kbUnB64(o.delen.join('')); let plat;
      try { plat = new TextDecoder().decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: b.slice(0, 12), additionalData: new TextEncoder().encode('rt-klembord-1') }, await s.sleutel, b.slice(12))); } catch (e) { k.fout = (k.fout || 0) + 1; return; }
      if (k.s !== s) return;
      const env = JSON.parse(plat); if (env.v !== 1 || env.van === 'tools') return;
      if (env.id !== d[1]) { k.herhaald = (k.herhaald || 0) + 1; return; }
      if (typeof env.pid !== 'string' || !env.pid || env.pid.length > 24) { k.zonderPid = (k.zonderPid || 0) + 1; return; }
      if (!s.paginas.has(env.pid)) { if (s.paginas.size >= 8) return; s.paginas.add(env.pid); if (s.paginas.size === 2) window.onKlembord && window.onKlembord({ soort: 'tweede' }); }
      const meld = e => { window.onKlembord && window.onKlembord(e); };
      if (env.soort === 'hallo') { const eerst = !s.verbonden; s.verbonden = true; if (!env.antwoord) this._kbEnv(s, 'hallo', { antwoord: true }); if (eerst) meld({ soort: 'verbonden' }); }
      else if (env.soort === 'tekst') { s.ontvangen.unshift({ id: env.id, tekst: env.tekst, gevoelig: !!env.gevoelig, t: Date.now() }); s.verbonden = true; this._kbEnv(s, 'ontvangen', { ref: env.id }); meld({ soort: 'nieuw', id: env.id, gevoelig: !!env.gevoelig }); }
      else if (env.soort === 'ontvangen') { s.verstuurd.forEach(v => { if (v.id === env.ref) v.status = 'afgeleverd'; }); meld({ soort: 'staat' }); }
      else if (env.soort === 'weg') { this.klembordStop(false); meld({ soort: 'weg' }); }
    },
    klembordIn(stuk){ const s = this._kbInit().s; if (s && s.modus === 'd') this._kbIn(stuk); },
    klembordVerbonden(open){ const s = this._kbInit().s; if (!s || s.modus !== 'd') return; if (open) this._kbEnv(s, 'hallo'); else if (s.verbonden) { s.verbonden = false; window.onKlembord && window.onKlembord({ soort: 'verbroken' }); } },
    klembordStuur(tekst, gevoelig){
      const s = this._kbInit().s;
      if (!s) return JSON.stringify({ ok: false, fout: 'geen-sessie' });
      if (!tekst) return JSON.stringify({ ok: false, fout: 'leeg' });
      if (tekst.length > 20000 || Math.ceil((JSON.stringify({ tekst }).length + 200) * 4 / 3 / 3000) > 40) return JSON.stringify({ ok: false, fout: 'te-lang' });
      const env = this._kbEnv(s, 'tekst', { tekst, gevoelig: !!gevoelig });
      s.verstuurd.unshift({ id: env.id, gevoelig: !!gevoelig, lengte: tekst.length, status: 'onderweg', t: Date.now() });
      return JSON.stringify({ ok: true, id: env.id });
    },
    // Uit de wachtwoordmanager (GevoeligDoorgeven): _kbInit().klaar = { soort, titel, tekst, tot }
    klembordKlaar(){ const k = this._kbInit(), x = k.klaar; if (!x || Date.now() > x.tot) { k.klaar = null; return ''; } return JSON.stringify({ soort: x.soort, titel: x.titel, over: x.tot - Date.now() }); },
    klembordKlaarStuur(){
      const k = this._kbInit(), s = k.s;
      if (!s) return JSON.stringify({ ok: false, fout: 'geen-sessie' });
      if (!s.verbonden) return JSON.stringify({ ok: false, fout: 'niet-verbonden' });
      const x = k.klaar; k.klaar = null;
      if (!x || Date.now() > x.tot) return JSON.stringify({ ok: false, fout: 'verlopen' });
      k.calls.push(['klaarStuur', x.soort]);
      return this.klembordStuur(x.tekst, true);
    },
    klembordKlaarWis(){ const k = this._kbInit(); k.calls.push(['klaarWis']); k.klaar = null; },
    klembordKopieer(id){ const s = this._kbInit().s; const it = s && s.ontvangen.find(x => x.id === id); if (!it) return false; this._copied = it.tekst; this._kbInit().gevoeligGekopieerd = it.gevoelig; return true; },
    klembordPlak(){ return this._kbInit().klembord || ''; },
    klembordStop(zeg){ const k = this._kbInit(), s = k.s; if (!s) return; if (zeg !== false) this._kbEnv(s, 'weg'); k.s = null; },
    klembordCamera(){ const k = this._kbInit(); k.calls.push(['camera']); setTimeout(() => window.onKlembordCamera && window.onKlembordCamera(k.cam), 10); },
    klembordCameraDone(){ this._kbInit().calls.push(['cameraDone']); },
    klembordAdresKopieer(){ this._copied = 'https://renevanes.github.io/renes-tools/klembord/'; },
    klembordLinkWacht(){ const k = this._kbInit(), c = k.link; k.link = ''; return c ? JSON.stringify(/#1[nd]~[A-Za-z0-9_-]{43}/.test(c) ? { code: c, controle: k.linkControle || '1234' } : { code: c, fout: 'ongeldig' }) : ''; },
    klembordLinkStand(){ const k = this._kbInit(); return JSON.stringify({ stand: k.linkStand === undefined ? 0 : k.linkStand }); },
    klembordLinkInstellen(){ const k = this._kbInit(); k.calls.push(['linkInstellen']); k.linkStand = 1; },

    // ----- Beveiligingscheck -----
    _bvInit(){
      if (this._bv) return this._bv;
      const nu = Date.now(), dag = 86400000;
      const app = (pkg, naam, x) => Object.assign({ pkg, naam, systeem: false, installer: 'com.android.vending', icoon: true, aan: true, eerst: nu - 200 * dag, bij: nu - 20 * dag, rechten: [], vraagt: [], buiten: false }, x);
      const apps = [
        app('com.voorbeeld.chat', 'Chat', { rechten: ['mic', 'camera', 'contacten'] }),
        app('com.systemservice', 'System Service', { installer: '', icoon: false, buiten: false, a11y: true, rechten: ['sms', 'locatie', 'mic'], eerst: nu - 9 * dag, bij: nu - 9 * dag }),
        app('com.voorbeeld.wachtwoorden', 'Wachtwoorden', { a11y: true }),
        app('nl.voorbeeld.eigenapp', '<img src=x onerror="window.__bvXss=1">Eigen <b>app</b>', { installer: 'com.google.android.packageinstaller', buiten: true, rechten: ['locatie'], vraagt: ['overlay'] }),
        app('com.voorbeeld.horloge', 'Horloge', { meldingen: true, rechten: ['contacten'] }),
        app('com.voorbeeld.spel', 'Spel', {})];
      const bev = [
        { id: 'stalkerware:com.systemservice', soort: 'stalkerware', ernst: 'hoog', pkg: 'com.systemservice', naam: 'System Service', bekend: 'TheTruthSpy', zeker: true, titel: 'System Service staat op de lijst met bekende stalkerware' },
        { id: 'ca:0123456789ABCDEF', soort: 'ca', ernst: 'hoog', pkg: '', naam: '', certnaam: 'CN=<script>window.__bvXss=1<\/script>Proxy CA,O=Onbekend', titel: 'Er is een eigen certificaat geïnstalleerd' },
        { id: 'a11y:com.voorbeeld.wachtwoorden', soort: 'a11y', ernst: 'midden', pkg: 'com.voorbeeld.wachtwoorden', naam: 'Wachtwoorden', buiten: false, titel: 'Wachtwoorden kan je scherm lezen en bedienen' },
        { id: 'meldingen:com.voorbeeld.horloge', soort: 'meldingen', ernst: 'midden', pkg: 'com.voorbeeld.horloge', naam: 'Horloge', buiten: false, titel: 'Horloge leest al je meldingen' },
        { id: 'adb', soort: 'adb', ernst: 'midden', pkg: '', naam: '', titel: 'USB-foutopsporing staat aan' },
        { id: 'buiten:nl.voorbeeld.eigenapp', soort: 'buiten', ernst: 'laag', pkg: 'nl.voorbeeld.eigenapp', naam: '<img src=x onerror="window.__bvXss=1">Eigen <b>app</b>', gevoelig: 1, titel: '<img src=x onerror="window.__bvXss=1">Eigen <b>app</b> komt niet uit een app-winkel' }];
      this._bv = { nu, apps, bev, vertrouwd: {}, gescand: false, bezig: false, traag: 60, rapportRepo: '', rapportAuto: false, rapportLaatste: 0, mislukt: false, calls: [], vanzelf: true, lijstVan: 0, lijstBezig: false, lijstFout: '', gebruik: true,
        veranderd: { erbij: [{ pkg: 'com.systemservice', naam: 'System Service' }], weg: [] },
        net: [{ pkg: 'com.systemservice', naam: 'System Service', systeem: false, tx: 734003200, rx: 1048576 }, { pkg: 'com.voorbeeld.chat', naam: 'Chat', systeem: false, tx: 52428800, rx: 209715200 },
          { pkg: 'nl.voorbeeld.eigenapp', naam: '<img src=x onerror="window.__bvXss=1">Eigen <b>app</b>', systeem: false, tx: 1024, rx: 2048 }] };
      return this._bv;
    },
    _bvScanUit(){ const st = this._bvInit(), bev = st.bev.map(b => Object.assign({}, b, st.vertrouwd[b.id] ? { vertrouwd: true } : {})), open = bev.filter(b => !b.vertrouwd), n = e => open.filter(b => b.ernst === e).length;
      return { t: st.nu, bevindingen: bev, telling: { hoog: n('hoog'), midden: n('midden'), laag: n('laag'), vertrouwd: bev.length - open.length }, ergste: n('hoog') ? 'hoog' : n('midden') ? 'midden' : n('laag') ? 'laag' : '',
        apps: st.apps, toestel: { patch: '2026-10-01', slot: true, adb: true }, veranderd: st.veranderd, aantalApps: 212, lijstAantal: 654, controles: st.controles || Object.fromEntries(Object.keys(BV_CONTROLES).map(k => [k, 'gecontroleerd'])) }; },
    bvStaat(){ const st = this._bvInit(), sn = this._snInit(), bron = sn.bronnen.find(b => b.soort === 'beveiliging');
      return JSON.stringify(Object.assign({ onleesbaar: !!st.onleesbaar, keuzesOnleesbaar: !!st.keuzesOnleesbaar, rapport: { repo: st.rapportRepo, kan: !!st.rapportRepo, auto: st.rapportAuto, laatsteScan: st.rapportLaatste, laatste: st.rapportLaatste }, scan: st.gescand && !st.onleesbaar ? this._bvScanUit() : {}, lijst: { aantal: 149, pakketten: 654, van: st.lijstVan, vanzelf: st.vanzelf, bezig: st.lijstBezig, servers: 320, spionVan: st.lijstVan, spionServers: st.lijstVan ? 2007 : 0, spionApps: st.lijstVan ? 12 : 0, spionBronnen: st.lijstVan ? 17 : 0 }, bezig: st.bezig, gebruik: st.gebruik, sdk: 36 },
        bron ? { bewaking: { id: bron.id, aan: bron.aan !== false, elke: bron.elke } } : {})); },
    bvScan(){ const st = this._bvInit();
      if (st.bezig) return false;
      st.bezig = true; st.calls.push(['scan']);
      setTimeout(() => { st.bezig = false; if (!st.mislukt) { st.gescand = true; st.onleesbaar = false; st.nu = Date.now(); } if (typeof window.onBvScan === 'function') window.onBvScan({ ok: !st.mislukt }); }, st.traag);
      return true; },
    bvVertrouwVersie(id, aan, versie){
      const st = this._bvInit(), b = st.bev.find(x => x.id === id);
      if (st.keuzesOnleesbaar || (aan !== '0' && (!b || (b.versie || '') !== versie))) return false;
      if (aan !== '0') st.vertrouwd[id] = Date.now(); else delete st.vertrouwd[id];
      st.calls.push(['vertrouw', id, aan]); return true;
    },
    bvHerstelKeuzes(){ const st = this._bvInit(); if (!st.keuzesOnleesbaar) return false; st.keuzesOnleesbaar = false; st.vertrouwd = {}; return true; },
    bvRapport(){ const st = this._bvInit(); if (!st.gescand || st.onleesbaar) return '{}';
      return JSON.stringify({ t: st.nu, rapport: JSON.stringify({ schema: 1, zichtbareApps: 212, telling: this._bvScanUit().telling }, null, 2) }); },
    bvRapportAuto(aan, repo){ const st = this._bvInit(); if (aan && (!repo || repo !== st.rapportRepo)) return false; st.rapportAuto = aan; return true; },
    bvRapportStuur(tijd, repo, bewijs){ const st = this._bvInit(); st.calls.push(['rapport', tijd, repo]);
      setTimeout(() => { if (!repo || repo !== st.rapportRepo || tijd !== st.nu) { onBvRapport('Versturen lukte niet'); return; }
        st.rapportLaatste = tijd; onBvRapport(''); }, st.traag); },
    bvLijstBijwerken(){ const st = this._bvInit();
      if (st.lijstBezig) return false;
      st.lijstBezig = true; st.calls.push(['lijst']);
      setTimeout(() => { st.lijstBezig = false; if (!st.lijstFout) st.lijstVan = Date.now(); if (typeof window.onBvLijst === 'function') window.onBvLijst({ ok: !st.lijstFout, fout: st.lijstFout }); }, st.traag);
      return true; },
    bvLijstVanzelf(aan){ this._bvInit().vanzelf = !!aan; },
    bvVerbruik(dagen){ const st = this._bvInit(); st.calls.push(['verbruik', dagen]);
      setTimeout(() => { if (typeof window.onBvVerbruik === 'function') window.onBvVerbruik(st.gebruik ? { toegang: true, dagen, mobiel: true, apps: st.net } : { toegang: false, dagen }); }, 20); },
    bvOpen(wat, pkg){ this._bvInit().calls.push(['open', wat, pkg || '']); },
    // Servercontrole (lokale VPN) en microfoon/camera; namen van apps en servers zijn tekst van buiten
    _bvdInit(){
      if (this._bvd) return this._bvd;
      const nu = Date.now(), min = 60000;
      this._bvd = { aan: false, draait: false, consent: false, uitReden: '', vragen: 0, fouten: 0, sinds: 0, privedns: '', calls: [],
        apps: {
          'com.voorbeeld.chat': [['api.chat-voorbeeld.example', 40, nu - 50 * min, nu - 2 * min], ['cdn.chat-voorbeeld.example', 12, nu - 40 * min, nu - 5 * min]],
          'nl.voorbeeld.eigenapp': [['c2.<img src=x onerror="window.__bvXss=1">.example', 3, nu - 30 * min, nu - 10 * min, 'Spyware <b>X</b>', 'server']],
          'android': [['time.android.example', 5, nu - 60 * min, nu - min]] },
        namen: { 'com.voorbeeld.chat': 'Chat', 'nl.voorbeeld.eigenapp': '<img src=x onerror="window.__bvXss=1">Eigen <b>app</b>', 'android': 'Android zelf' },
        gebruik: [
          { s: 'mic', van: nu - 5 * 60 * min, tot: nu - 5 * 60 * min + 20 * min, scherm: false, gesprek: false, tools: true, app: '' },
          { s: 'mic', van: nu - 3 * 60 * min, tot: nu - 3 * 60 * min + 2 * min, scherm: false, gesprek: false, app: '' },
          { s: 'camera', van: nu - 30 * min, tot: nu - 29 * min, scherm: true, gesprek: false, app: 'com.voorbeeld.chat', appNaam: '<img src=x onerror="window.__bvXss=1">Chat' }] };
      return this._bvd;
    },
    bvDns(){ const d = this._bvdInit(), apps = Object.keys(d.apps);
      return JSON.stringify({ kan: !this._bvdUit, aan: d.aan, draait: d.draait, tunnel: false, status: d.draait ? 'connected' : 'off', vragen: d.vragen, fouten: d.fouten, laatsteOk: d.sinds, sinds: d.sinds,
        uitReden: d.uitReden, uitT: 0, apps: apps.length, namen: apps.reduce((n, k) => n + d.apps[k].length, 0), privedns: d.privedns,
        gebruik: [d.gebruik.filter(g => !g.scherm && !g.gesprek && !g.tools).length, d.gebruik.length] }); },
    bvDnsZet(aan){ const d = this._bvdInit(); d.calls.push(['zet', aan]);
      if (!aan) { d.aan = false; d.draait = false; d.uitReden = 'app'; return ''; }
      d.aan = true;
      if (!d.consent) { d.consent = true; setTimeout(() => { d.draait = true; d.sinds = Date.now(); d.vragen = 12; if (typeof window.onVpnChanged === 'function') window.onVpnChanged(''); }, 50); return 'consent'; }
      d.draait = true; d.sinds = Date.now(); return ''; },
    bvDnsApps(){ const d = this._bvdInit();
      return JSON.stringify(Object.keys(d.apps).map(pkg => { const r = d.apps[pkg];
        return { pkg, naam: d.namen[pkg] || pkg, namen: r.length, vragen: r.reduce((n, x) => n + x[1], 0), laatst: Math.max.apply(null, r.map(x => x[3])), treffer: r.some(x => x[4]) }; })
        .sort((a, b) => (b.treffer - a.treffer) || (b.laatst - a.laatst))); },
    bvDnsApp(pkg){ const d = this._bvdInit(), r = d.apps[pkg];
      if (!r) return '{}';
      return JSON.stringify({ pkg, naam: d.namen[pkg] || pkg, namen: r.map(x => Object.assign({ n: x[0], aantal: x[1], eerst: x[2], laatst: x[3] }, x[4] ? { bron: x[4], soort: x[5] } : {})) }); },
    bvDnsWis(){ const d = this._bvdInit(); d.apps = {}; d.calls.push(['wis']); },
    bvGebruik(){ const d = this._bvdInit();
      return JSON.stringify({ lijst: d.gebruik.slice().reverse(), telling: [d.gebruik.filter(g => !g.scherm && !g.gesprek && !g.tools).length, d.gebruik.length], loopt: d.draait, toegang: true }); },
    bvGebruikWis(){ const d = this._bvdInit(); d.gebruik = []; d.calls.push(['gebruikwis']); },
    bvBewaking(aan){ const sn = this._snInit(), bron = sn.bronnen.find(b => b.soort === 'beveiliging');
      if (!bron && !aan) return JSON.stringify({ ok: true });
      if (bron) { bron.aan = !!aan; return JSON.stringify({ ok: true }); }
      return this.signalenBron(JSON.stringify({ soort: 'beveiliging', melden: 'direct', belangrijk: true, aan: true })); },
    aiCancel(){ const A = this._ai; if (A.timer) { clearTimeout(A.timer); A.timer = null; setTimeout(() => { A.busy = false; onAiDone({ done: true, cancelled: true }); }, 20); } },
    aiCopy(t){ this._copied = t; }, aiShare(t){ this._shared = t; },
    _aiCfgDef: { style: 'normaal', creative: 'normaal', lang: 'app', history: '24', power: 'normaal', idle: '4', mem: 'aan', learn: 'vragen', talkSilence: '1300', about: '', instr: '' },
    aiCleanOld(){ const n = this._ai.orphans || 0; this._ai.orphans = 0; return String(n); },
    aiMemList(){ return JSON.stringify(this._ai.mem.slice().sort((a, b) => b.u - a.u)); },
    aiMemAdd(text, src, chat, title){ const A = this._ai, t = String(text || '').trim(); if (!t) return JSON.stringify({ error: 'Er staat niets om te onthouden' });
      const x = t.charAt(0).toUpperCase() + t.slice(1), d = A.mem.find(m => m.text.toLowerCase().replace(/[.!]$/, '') === x.toLowerCase().replace(/[.!]$/, ''));
      if (d) { d.u = Date.now() + (++A.seq); return JSON.stringify({ id: d.id, text: d.text, dup: true }); }
      const m = { id: 'm' + (++A.seq), text: x, src: src || '', chat: chat || '', title: title || '', t: Date.now(), u: Date.now() + A.seq }; A.mem.push(m); return JSON.stringify({ id: m.id, text: m.text }); },
    aiMemEdit(id, text){ const m = this._ai.mem.find(x => x.id === id); if (!m) return 'Niet gevonden'; if (!String(text).trim()) return 'Er staat niets'; m.text = String(text).trim(); m.u = Date.now() + (++this._ai.seq); return ''; },
    aiMemDelete(id){ this._ai.mem = id === '*' ? [] : this._ai.mem.filter(m => m.id !== id); },
    aiConfigSet(n, v){ const A = this._ai, ok = { style: ['normaal', 'kort', 'uitgebreid'], creative: ['normaal', 'precies', 'creatief'], lang: ['app', 'nl', 'en', 'auto'], history: ['24', '8', '48'], power: ['normaal', 'zuinig', 'max'], idle: ['4', '1', '15'], mem: ['aan', 'uit'], learn: ['vragen', 'vanzelf', 'uit'], talkSilence: ['1300', '1000', '1600', '2200'] };
      if (n === 'about' || n === 'instr') { A.cfg = Object.assign({}, this._aiCfgDef, A.cfg, { [n]: String(v).slice(0, 1000).trim() }); return ''; }
      if (!ok[n] || !ok[n].includes(v)) return 'Ongeldige instelling'; A.cfg = Object.assign({}, this._aiCfgDef, A.cfg, { [n]: v }); return ''; },
    aiConfigReset(){ this._ai.cfg = null; },
    aiVoiceStart(){ if (this._voiceErr) return this._voiceErr; if (this._tx && !this._tx.models.base && !this._tx.models.small) return 'model'; this._vt = Date.now(); this._aiRec = true; this._tk = null; return ''; },
    aiVoiceStop(){ this._aiRec = false; setTimeout(() => onAiVoice(this._voiceResult || { text: 'Wat is de hoofdstad van Frankrijk?' }), 80); },
    aiVoiceCancel(){ this._aiRec = false; this._aiVoiceCancelled = true; },
    aiVoiceState(){ return this._aiVoiceState || (this._aiRec ? 'recording' : 'idle'); },
    // Live zoals VoiceNote.liveJson: niveau en (na even praten) de tussentekst _voicePartial
    aiVoiceLive(){ const r = !!this._aiRec, ms = r ? Date.now() - (this._vt || Date.now()) : 0; const o = { state: this.aiVoiceState(), ms, live: r, lv: r ? [Math.round((0.2 + 0.6 * Math.abs(Math.sin(ms / 300))) * 100) / 100] : [], partial: r && this._voicePartial && ms > 250 ? this._voicePartial : '' };
      // Gesprek (aiTalkListen) zoals AiTalk.End: na _tkEndMs (of als de test _tkEnd zet) uitgesproken (1) of niets gehoord (2)
      if (r && this._tk) { o.end = this._tkEnd || (this._tkEndMs && ms > this._tkEndMs ? 1 : 0); o.speech = o.end === 1; }
      return JSON.stringify(o); },
    // ----- Gesprek (handsfree) zoals AiBridge/AiTalk -----
    aiTalkListen(ms){ const c = this._tkConflict; if (c) return c; if (this._voiceErr) return this._voiceErr; if (this._tx && !this._tx.models.base && !this._tx.models.small) return 'model'; this._tkCalls = (this._tkCalls || []).concat([['listen', ms]]); this._vt = Date.now(); this._aiRec = true; this._tk = { ms }; this._tkEnd = 0; if (this._barge) this._barge.on = false; return ''; },
    aiTalkPoll(){ return JSON.stringify({ call: !!this._tkCall, conflict: this._tkCall ? 'Je bent aan het bellen' : (this._tkConflict || '') }); },
    aiTalkScreen(on){ this._tkScreen = !!on; },
    aiBargeStart(){ if (this._bargeErr) return this._bargeErr; this._barge = { on: true, hit: false, lv: 0.3 }; this._bargeStarts = (this._bargeStarts || 0) + 1; return ''; },
    aiBargeStop(){ if (this._barge) this._barge.on = false; },
    aiBarge(){ return JSON.stringify(this._barge || { on: false, hit: false }); },
    // ----- Je eigen gegevens zoals AiData (vereenvoudigd): bron, uit/losse app, en een paar vaste antwoorden -----
    _aiData: { gebruik: 'Vandaag was je schermtijd **2 uur en 14 min**, en je ontgrendelde je telefoon 37 keer. Het meest: WhatsApp (48 min), Chrome (31 min) en YouTube (22 min).',
      sleep: 'Nacht van do 29 okt (23:10–07:30): je zei 2 keer iets:\n- 02:14 "Waar is de fiets?"\n- 04:40 "Nee, morgen."',
      checkin: 'Zo gaat het volgens je Check-in (afgelopen 7 dagen):\n- 🙂 Hoe voel je je?: gemiddeld 4,1 (van 1 tot 5) over 7 antwoorden; de week ervoor 2: beter',
      apparaten: 'Je **Mijn Jabra** is het laatst gezien gisteren om 18:05, buiten huis (rond 51,92 N, 4,48 O, ±1 km).' },
    aiData(q){ const s = String(q || '').toLowerCase(), A = this._ai, L = { gebruik: 'Gebruik', sleep: 'Slaappraat', checkin: 'Check-in', apparaten: 'Apparaten', agenda: 'Agenda' };
      const topic = /slaappraat|vannacht|in mijn slaap|gesnurkt/.test(s) ? 'sleep' : /check-?in|stemming/.test(s) ? 'checkin' : /schermtijd|ontgrendel|op mijn telefoon/.test(s) ? 'gebruik' : /oortje|apparaten|in de buurt|bluetooth/.test(s) ? 'apparaten' : (typeof agGaatOver === 'function' && agGaatOver(s) ? 'agenda' : '');
      if (!topic) return ''; const o = { topic, label: L[topic] };
      // Een duidelijke feitenvraag (zoals AiData.answer); anders het taalmodel met de feiten
      const fact = !/waarom|hoe kan ik|minder|advies|uitleg|instellen|instelling/.test(s) && ({ gebruik: /hoeveel|hoe vaak|hoe lang|welke app|mislukt/, sleep: /wat zei|gezegd|gepraat|nachten|gesnurkt/, checkin: /ingevuld|laatst|gaat het|trend|gemiddeld/, apparaten: /waar (?:was|is)|in de buurt/, agenda: /wat|wanneer|welke|hoeveel|zoek|toon|laat|staat|stond|heb|had|planning/ })[topic].test(s);
      if (window.__testSolo) return fact ? JSON.stringify(Object.assign(o, { solo: true })) : '';
      if (!A.src[topic]) return fact ? JSON.stringify(Object.assign(o, { off: true })) : '';
      A.calls.push(['data', topic]);
      if (topic === 'agenda') { const text = typeof agSpiegelAntwoord === 'function' ? agSpiegelAntwoord(this._agInit(), q) : ''; return JSON.stringify(fact && text ? Object.assign(o, { text, title: 'Agenda' }) : o); }
      return JSON.stringify(fact ? Object.assign(o, { text: this._aiData[topic], title: L[topic] + (topic === 'gebruik' ? ' vandaag' : '') }) : o); },
    // ----- Afspraak, herinnering of notitie zoals AiActions.fromQuestion (alleen de zinnen van de tests) -----
    aiEigenQ(q){ const s = String(q || ''); return /^\s*(?:onthoud|remember|vergeet|forget)\b/i.test(s) || /\b(?:herinner|noteer|notitie|agenda|afspraak|remind)/i.test(s) && !/^\s*(?:wat|welke|hoe|wie|waar|wanneer|what|how|which)\b/i.test(s); },
    aiActQ(q){ if (this._actQ !== undefined) return this._actQ; const s = String(q || '').trim().replace(/[?.!]+$/, ''); let m;
      const morgen = () => rgDayAdd(rgToday(), 1), J = o => JSON.stringify(Object.assign({ text: '', need: '', src: 'vraag' }, o));
      if ((m = /^(?:maak|plan) (?:een )?afspraak morgen om (\d{1,2})(?::(\d{2}))? uur(?: ((?:met|bij) .+))?$/i.exec(s))) {
        const hm = String(m[1]).padStart(2, '0') + ':' + (m[2] || '00');
        return J({ type: 'agenda', title: m[3] ? 'Afspraak ' + m[3] : 'Afspraak', at: rgFromLocal(morgen(), hm), day: rgFromLocal(morgen(), '00:00') }); }
      if ((m = /^maak (?:een )?afspraak morgen(?: (?:voor|met omschrijving) (.+))?$/i.exec(s))) return J({ type: 'agenda', title: m[1] ? m[1].charAt(0).toUpperCase() + m[1].slice(1) : 'Afspraak', day: rgFromLocal(morgen(), '00:00'), allDay: true });
      if (/^maak (?:een )?afspraak$/i.test(s)) return J({ type: 'agenda', title: 'Afspraak', need: 'datum' });
      return ''; },
    // ----- Opdracht geven: snel bereikbaar (Opdracht.java) -----
    aiOpdrachtStaat(){ return JSON.stringify(Object.assign({ assistent: false }, this._opdr || {})); },
    aiOpdrachtPin(){ this._opdrPin = (this._opdrPin || 0) + 1; return ''; },
    aiOpdrachtTegel(){ this._opdrTegel = (this._opdrTegel || 0) + 1; setTimeout(() => onAiTegel('2'), 50); return ''; },
    aiOpdrachtWidget(){ this._opdrWidget = (this._opdrWidget || 0) + 1; return ''; },
    aiAssistentKiezen(){ this._assistKies = (this._assistKies || 0) + 1; return ''; },
    // ----- Opdrachten zoals AiCommands (alleen de zinnen van de tests) -----
    aiCmd(q){ const s = String(q || '').trim().replace(/[?.!]+$/, ''), l = s.toLowerCase(); let m; const J = o => JSON.stringify(o);
      if (/^(?:wat|hoe|waarom|hoeveel)\b/.test(l)) return '';
      if (/\btimer\b/.test(l)) { m = /(\d+)\s*minuten?/.exec(l); return J(m ? { type: 'timer', secs: +m[1] * 60 } : { type: 'timer', need: 'duur' }); }
      if ((m = /^(?:zet een wekker|wek me)(?: morgen)? om (\d{1,2})(?::(\d\d))?(?: uur)?( met de radio)?$/.exec(l))) return J(Object.assign({ type: 'wekker', min: +m[1] * 60 + (+m[2] || 0) }, m[3] ? { radio: true } : {}, /morgen/.test(l) ? { day: 'morgen' } : {}));
      if (/^zet de radio uit$/.test(l)) return J({ type: 'radio', stop: true });
      if ((m = /^(?:speel|zet) (?:de )?radio ?(.*?)(?: aan)?$/.exec(l))) return J({ type: 'radio', q: m[1] });
      if ((m = /^speel de podcast (.+)$/i.exec(s))) return J({ type: 'podcast', q: m[1] });
      if (/^(?:start|zet) slaappraat(?: aan)?$/.test(l)) return J({ type: 'slaap' });
      if (/^(?:stop|zet) slaappraat(?: uit)?$/.test(l)) return J({ type: 'slaap', stop: true });
      const T = { apparaten: 'apparaten', gebruik: 'gebruik', slaappraat: 'sleep', notities: 'notes', radio: 'radio', podcasts: 'podcasts', podcast: 'podcasts', instellingen: 'settings', radiowekker: 'ralarm', startscherm: 'home', agenda: 'agenda', kalender: 'agenda', 'mijn agenda': 'agenda' }; // zoals AiCommands.TOOLS
      if ((m = /^open (.+)$/.exec(l)) && T[m[1]]) return J({ type: 'open', tool: T[m[1]] });
      if ((m = /^stuur een sms naar ([^:]+?)(?::| dat) (.+)$/i.exec(s))) { const nr = /^[0-9 +-]{6,}$/.test(m[1]) ? m[1].replace(/[ -]/g, '') : ''; return J(Object.assign({ type: 'sms', text: / dat /.test(s) ? m[2].charAt(0).toUpperCase() + m[2].slice(1) : m[2] }, nr ? { number: nr } : { to: m[1] })); }
      if ((m = /^bel (?:met |naar )?(.+)$/i.exec(s)) && !/^(?:me|mij)\b/i.test(m[1])) { const to = m[1].replace(/^(?:de|het) /i, ''), nr = /^[0-9 +-]{6,}$/.test(to) ? to.replace(/[ -]/g, '') : ''; return J(nr ? { type: 'bel', number: nr } : { type: 'bel', to: to.charAt(0).toUpperCase() + to.slice(1) }); }
      // Met alleen een naam ("app Jos dat …", "vertel Jos dat …"): alleen als die in je contacten staat (zoals AiCommands.Known)
      if ((m = /^(?:app|vertel) (\S+) dat (.+)$/i.exec(s)) && this._aiContacts.some(c => c.name.toLowerCase().split(' ').includes(m[1].toLowerCase()))) return J({ type: /^app/i.test(s) ? 'wa' : 'sms', to: m[1].charAt(0).toUpperCase() + m[1].slice(1), text: m[2].charAt(0).toUpperCase() + m[2].slice(1) });
      return ''; },
    _aiContacts: [{ name: 'Jos de Vries', number: '0612345678', label: 'mobiel' }, { name: 'Jos de Vries', number: '0101234567', label: 'thuis' }, { name: 'Marieke', number: '0687654321', label: 'mobiel' }],
    // Zoals AiBridge.aiContact: eerst wie de assistent uit Stamgegevens kent ("mama", "mijn dochter") met het gekoppelde contact, dan op naam
    _aiKnown(name){ let app = {}; try { app = JSON.parse(this.appIdentity()) || {}; } catch (_) { } const plain = s => String(s || '').toLowerCase().normalize('NFD').replace(/\p{M}+/gu, '').trim(), q = plain(name).replace(/^(?:mijn|m'n|onze|ons|de|het) /, ''), people = app.people || [];
      let hit = people.filter(p => q && [plain(p.name), plain(p.callname), plain(p.name).split(' ')[0]].includes(q)); if (hit.length) return hit;
      for (const c of ({ mama: ['moeder', 'ouder'], papa: ['vader', 'ouder'], dochter: ['dochter', 'kind'], zoon: ['zoon', 'kind'], vrouw: ['partner'], man: ['partner'], partner: ['partner'], ouders: ['ouder vader moeder'] })[q] || [q]) { const codes = c.split(' '); hit = people.filter(p => (p.relations || []).some(r => codes.includes(r))); if (hit.length) break; }
      return hit; },
    _aiNamed(q){ q = String(q || '').toLowerCase(); return this._aiContacts.filter(c => c.name.toLowerCase().split(' ').some(w => w === q) || c.name.toLowerCase() === q); },
    aiContact(name){ if (window.__testSolo) return '[]'; if (this._aiContactPerm === false) return '{"perm":false}';
      let weet = {}; try { weet = (JSON.parse(this.appIdentity()) || {}).weet || {}; } catch (_) { }
      const known = (weet.aiContact === false ? [] : this._aiKnown(name)).flatMap(p => { const c = p.contact && (this._cm.contacts || {})[p.contact], tel = c && c.fields && c.fields.telefoon; return tel ? [{ name: p.callname || p.name, number: tel.replace(/[ -]/g, ''), label: '' }] : p.contact ? [] : this._aiNamed(p.name).map(x => ({ name: p.callname || p.name, number: x.number, label: '' })); });
      return JSON.stringify(known.length ? known : this._aiNamed(name)); },
    aiDo(j){ const o = JSON.parse(j); if (window.__testSolo && !['timer', 'wekker', 'klok'].includes(o.type)) return 'Dat kan niet in een losse app'; this._aiDone = (this._aiDone || []).concat([o]); return this._aiDoErr || ''; },
    aiVoiceInfo(){ const t = this._tx; const m = t.models.small ? 'small' : t.models.base ? 'base' : ''; return JSON.stringify({ supported: true, model: m, label: m ? 'Snel (57 MB)' : '', busy: !!t.st.running, send: this._ai.voiceSend === true }); },
    aiChats(){ return JSON.stringify(this._ai.chats.map(c => ({ id: c.id, title: c.title, t: c.t, n: c.msgs.length }))); },
    aiChatGet(id){ const c = this._ai.chats.find(x => x.id === id); return c ? JSON.stringify(c) : ''; },
    aiChatSave(j){ const c = JSON.parse(j); c.id = c.id || 'c' + (++this._ai.seq); c.t = Date.now(); this._ai.chats = [c].concat(this._ai.chats.filter(x => x.id !== c.id)); return c.id; },
    aiChatDelete(id){ this._ai.chats = id === '*' ? [] : this._ai.chats.filter(x => x.id !== id); },
    aiSearch(q){ const id = ++this._ai.seq; this._ai.calls.push(['search', q]); setTimeout(() => onAiSearch({ id, q, items: [{ kind: 'notes', id: (notesGet()[0] || {}).id || 'x', title: 'Auto naar de garage', snip: 'APK-keuring in maart, banden wisselen', t: Date.now(), score: 0.58 }, { kind: 'tx', id: 't1', title: 'Jos', snip: 'we spraken over de garage', from: 12000, score: 0.44 }].concat(this._ai.src.sms ? [{ kind: 'sms', id: '7', title: 'Jos', snip: '[1 okt] Jos: de garage belt morgen', score: 0.4 }] : [], this._ai.src.contacts ? [{ kind: 'contacts', id: 'k1|5', title: 'Garage Jansen', snip: 'Contact: Garage Jansen', score: 0.35 }] : []), updating: !!this._ai.updating }), 80); return id; },
    aiIndex(force){ this._ai.calls.push(['index', force]); setTimeout(() => onAiIndex({ busy: true, done: 2, total: 4 }), 50); setTimeout(() => onAiIndex({ items: 3, chunks: 7, at: Date.now() }), this._ai.idxMs || 200); },
    _dl: { list: [], prefs: { wifiOnly: true, autoDelete: true, periode: true, periodeWelke: 'alle', periodeDagen: 14, bewaarDagen: 14, maxMb: 2000, bijwerkenUur: 6 } },
    podDlPeriode(j){ const o = JSON.parse(j), p = this._dl.prefs, kies = (v, mag, std) => mag.includes(+v) ? +v : std;
      if ('periode' in o) p.periode = !!o.periode; if ('periodeWelke' in o) p.periodeWelke = o.periodeWelke === 'gekozen' ? 'gekozen' : 'alle';
      if ('periodeDagen' in o) p.periodeDagen = kies(o.periodeDagen, [3, 7, 14, 21, 30], 14); if ('bewaarDagen' in o) p.bewaarDagen = kies(o.bewaarDagen, [0, 7, 14, 21, 30], 14);
      if ('maxMb' in o) p.maxMb = kies(o.maxMb, [0, 1000, 2000, 5000, 10000], 2000); if ('bijwerkenUur' in o) p.bijwerkenUur = kies(o.bijwerkenUur, [1, 3, 6, 12, 24], 6); this._dl.periodeCalls = (this._dl.periodeCalls || 0) + 1; return ''; },
    podDlStart(j){ const o = JSON.parse(j); if (this._dl.list.some(d => d.key === o.ep.key)) return ''; this._dl.list.unshift({ key: o.ep.key, ep: o.ep, pod: o.pod, t: Date.now(), state: 'running', bytes: 0, total: 40e6 });
      const d = this._dl.list[0]; setTimeout(() => { d.bytes = 2e7; }, 300); setTimeout(() => { d.state = 'done'; d.bytes = d.total; }, 900); return ''; },
    podDlRemove(k){ this._dl.list = this._dl.list.filter(d => d.key !== k); }, podDlClear(){ this._dl.list = []; },
    podDlList(){ return JSON.stringify(this._dl.list); }, podDlPrefs(){ return JSON.stringify(Object.assign({ auto: this._dl.prefs.periode !== false }, this._dl.prefs)); }, podDlPref(n, on){ this._dl.prefs[n] = on; },
    podAutoDl(id, on){ const s = this._pc.subs.find(x => x.id === id); if (!s) return 'Volg de podcast eerst'; s.dl = on; if (on) delete s.dlUit; else s.dlUit = true; return ''; }, podSeen(id){ this._pc.subs.forEach(x => { if (x.id === id) x.fresh = 0; }); },
    podRefresh(){ this._pc.refreshed = Date.now(); setTimeout(() => onPodRefreshed({ fresh: 0 }), 100); }, podRefreshedAt(){ return this._pc.refreshed; },
    podContinue(){ return JSON.stringify(this._pc.recent.filter(r => !(this._pc.prog[r.ep.key] || {}).done).map(r => Object.assign({}, r, { ep: Object.assign({}, r.ep, { pos: (this._pc.prog[r.ep.key] || {}).p || 0, pd: (this._pc.prog[r.ep.key] || {}).d || 0 }) }))); },
    podForget(k){ this._pc.recent = this._pc.recent.filter(r => r.ep.key !== k); this.podLatestHide(k); },
    podLatestHide(k){ this._pc.hidden = (this._pc.hidden || []).filter(x => x !== k).concat([k]); },
    podEpDesc(id, k){ this._pc.calls.push(['desc', id, k]); if (this._pc.heel && this._pc.heel[k]) return this._pc.heel[k]; /* de hele beschrijving (Java: apart bewaard) */ const p = this._pc.top.concat(this._pc.subs).find(x => x.id === id); if (!p) return '';
      const e = this._pcFeed(p.feed).items.find(x => x.key === k); return e ? e.desc : ''; },
    podMarkPlayed(k, d){ this._pc.prog[k] = { p: 0, d: 0, done: d }; if (d && this._dl.prefs.autoDelete) this._dl.list = this._dl.list.filter(x => x.key !== k); },
    _pcSave(){ const st = this._pc.st; if (st.ep) this._pc.prog[st.ep.key] = { p: this._pcPos(), d: st.dur, done: false }; },
    _pcPos(){ const st = this._pc.st; return st.status === 'playing' ? Math.min(st.dur, st.pos + (Date.now() - st.at) * this._pc.speed) : st.pos; },
    podPlay(j){ const o = JSON.parse(j); if (!/^https?:/.test(o.ep.url || '')) return 'Deze aflevering heeft geen geldig adres';
      if (this._cast && this._cast.active) { Object.assign(this._cast, { src: 'podcast', title: o.ep.title, key: o.ep.key, ep: o.ep, pod: o.pod, pos: o.plek || 0, dur: (o.ep.dur || 0) * 1000, playing: true, status: 'playing' }); return ''; } this._take('podcast'); this._pcSave(); this._pc.q = (this._pc.q || []).filter(r => r.ep.key !== o.ep.key);
      const saved = this._pc.prog[o.ep.key], from = o.at != null ? o.at : o.plek != null ? o.plek : o.fromStart || !saved || saved.done ? 0 : saved.p;
      if (!o.nav) this._pc.terug = null;
      const meld = o.at != null ? { wat: 'terug', t: Date.now() } : this._pc.st.meld, st0 = this._pc.st;
      this._pc.st = { status: 'connecting', meld, ep: o.ep, pod: o.pod, pos: from, dur: (o.ep.dur || 0) * 1000, at: Date.now(), sleepAt: this._pc.st.sleepAt || 0, sleepEnd: !!this._pc.st.sleepEnd,
        sleepHerhaal: !!this._pc.st.sleepHerhaal };
      // Herhalen hoort bij een aflevering of de lus (PodcastHerhaal): iets anders gekozen = uit; de avondmodus geeft zijn keuze
      const oud = st0 && st0.ep && st0.ep.key; if (oud !== o.ep.key && !this._pcHerBij(o.ep.key) && (!o.doorVanzelf || this._pcHerBij(oud))) this._pc.her = null;
      if (oud !== o.ep.key && !o.doorVanzelf) this._avmHer(o.ep, o.pod);
      this._pc.recent = [{ ep: o.ep, pod: o.pod, t: Date.now() }].concat(this._pc.recent.filter(r => r.ep.key !== o.ep.key));
      this._pcWachtNeem();
      setTimeout(() => { if (this._pc.st.status === 'connecting') { this._pc.st.status = 'playing'; this._pc.st.at = Date.now(); } }, 150); return ''; },
    podPause(){ const st = this._pc.st; st.pos = this._pcPos(); st.status = 'paused'; this._pcSave(); },
    // Zoals PodcastBridge.podHerhaal / podSleepHerhaal (Herhalen hoort bij één aflevering; met de slaaptimer: tot hij afloopt)
    // Zoals PodcastBridge.podHerhaalZet en PodcastHerhaal: steeds, keer (nog n), lus (de nieuwste n van de podcast)
    podHerhaalZet(j){ return this._pcHerZet(j); },
    _pcHerZet(j){ if (this._cast && this._cast.active) return 'Herhalen kan niet op een Chromecast'; const o = JSON.parse(j), st = this._pc.st;
      const w = ['steeds', 'keer', 'lus'].includes(o.wijze) ? o.wijze : '';
      if (!w) { this._pc.her = null; return ''; }
      const ep = o.ep || st.ep, pod = o.ep ? o.pod : st.pod; if (!ep || !ep.key) return 'Kies eerst een aflevering';
      const n = w === 'keer' ? Math.max(1, Math.min(3, +o.n || 1)) : w === 'lus' ? Math.max(2, Math.min(3, +o.n || 2)) : 0;
      if (w === 'lus') { const lus = this._pcLus(pod, n); if (lus.length < 2) return 'Van deze podcast zijn te weinig afleveringen bekend'; this._pc.her = { wijze: w, n: lus.length, key: ep.key, lus }; }
      else this._pc.her = { wijze: w, n, key: ep.key };
      return ''; },
    // Zoals PodcastHerhaal.lus: de nieuwste n van de podcast, oudste eerst
    _pcLus(pod, n){ const items = pod && pod.feed ? this._pcFeed(pod.feed).items : []; const l = [];
      items.forEach(e => { if (e.key && /^https?:/.test(e.url || '') && !l.some(x => x.key === e.key)) l.push(e); });
      l.sort((a, b) => (b.date || 0) - (a.date || 0)); return l.slice(0, n).reverse().map(e => ({ ep: e, pod: pod || {} })); },
    _pcHerBij(key){ const h = this._pc.her; if (!h || !key) return false; if (h.wijze === 'lus') return h.key === key || h.lus.some(r => r.ep.key === key); return h.key === key && (h.wijze !== 'keer' || h.n > 0); },
    _pcHerJson(){ const h = this._pc.her || { wijze: '', n: 0 }; const o = { wijze: h.wijze, n: h.n }; if (h.key) o.key = h.key; if (h.lus) o.lus = h.lus.map(r => r.ep.key); return o; },
    // Zoals PodcastService.onEnded met Herhalen: dezelfde (of de volgende uit de lus) opnieuw (niet bij "einde van deze aflevering")
    _pcAf(){ const st = this._pc.st; if (!st.ep) return; const h = this._pc.her;
      let volg = null;
      if (!st.sleepEnd) {
        if (this._pcHerBij(st.ep.key)) { if (h.wijze === 'lus') { const i = h.lus.findIndex(r => r.ep.key === st.ep.key); /* -1: waar hij begon, dan de eerste */ volg = h.lus[(i + 1) % h.lus.length]; } else { if (h.wijze === 'keer') h.n--; volg = { ep: st.ep, pod: st.pod }; } }
        else { if (h && h.wijze === 'keer' && h.key === st.ep.key) this._pc.her = null; if (st.sleepHerhaal && st.sleepAt > 0) volg = { ep: st.ep, pod: st.pod }; }
      }
      if (volg) { if (volg.ep.key === st.ep.key) { st.pos = 0; st.at = Date.now(); st.status = 'playing'; } else this.podPlay(JSON.stringify({ ep: volg.ep, pod: volg.pod, plek: 0, doorVanzelf: true })); return; }
      st.pos = st.dur; st.status = st.sleepEnd ? 'stopped' : 'ended'; if (st.sleepEnd) st.sleepEnd = false; },
    // Zoals Avondmodus.java (alleen de toestand; volume en scherm doet Android)
    avondmodus(){ const a = this._avm || (this._avm = { aan: false, tot: 0, herhaal: '', n: 0 }); return JSON.stringify(Object.assign({ kan: true, scherm: this._avmScherm !== false }, a)); },
    avondmodusZet(aan){ const a = JSON.parse(this.avondmodus()); this._avm = Object.assign(a, { aan: !!aan, tot: aan ? Date.now() + 12 * 3600e3 : 0 }); delete this._avm.kan; delete this._avm.scherm;
      if (aan && this._pc.st.ep && /playing|paused|connecting/.test(this._pc.st.status || '')) this._avmHer(this._pc.st.ep, this._pc.st.pod); },
    avondHerhaalZet(w, n){ JSON.parse(this.avondmodus()); this._avm.herhaal = ['steeds', 'keer', 'lus'].includes(w) ? w : ''; this._avm.n = this._avm.herhaal === 'keer' ? Math.max(1, Math.min(3, +n || 1)) : this._avm.herhaal === 'lus' ? Math.max(2, Math.min(3, +n || 2)) : 0; },
    _avmHer(ep, pod){ const a = this._avm; if (!a || !a.aan || !a.herhaal || this._pcHerBij(ep.key)) return; const keep = this._pc.st; this._pc.st = Object.assign({}, keep, { ep, pod }); this._pcHerZet(JSON.stringify({ wijze: a.herhaal, n: a.n })); this._pc.st = keep; },
    podSleepHerhaal(aan){ if (this._cast && this._cast.active) return 'Herhalen kan niet op een Chromecast'; const st = this._pc.st; st.sleepHerhaal = !!aan && !st.sleepEnd; return ''; },
    podResume(){ const st = this._pc.st; if (st.ep) { this._take('podcast'); if (st.status === 'idle') this._pcWachtNeem(); st.status = 'playing'; st.at = Date.now(); } },
    podStop(){ this._pcSave(); this._pc.wacht = 0; this._pc.her = null; this._pc.st = { status: 'stopped' }; },
    // Zoals LOS in PodcastService (melding weggeveegd, Stoppen in de melding, Android stopt de speler): de speler is weg,
    // maar podState geeft de laatste aflevering terug als gepauzeerd ("idle"), zodat ▶ verder gaat waar je was
    _pcLos(){ const st = this._pc.st; if (!st.ep) return; st.pos = this._pcPos(); st.status = 'idle'; this._pcSave(); this._pc.her = null;
      this._pc.st = { status: 'idle', ep: st.ep, pod: st.pod, pos: st.pos, dur: st.dur }; },
    podSeek(ms){ const st = this._pc.st; st.pos = ms; st.at = Date.now(); this._pc.lastSeek = ms; },
    podSkip(s){ const st = this._pc.st;
      // Terugspoelen aan het begin: het einde van wat hiervoor speelde (zoals PodcastTerug)
      if (s < 0 && st.ep && this._pcPos() <= 3000) { const r = this._pcStap(-1); if (r && r.ep.dur >= 30) { this._pc.lastSkip = s; this.podPlay(JSON.stringify({ ep: r.ep, pod: r.pod, nav: true, at: r.ep.dur * 1000 + s * 1000 - 5000 })); return; } }
      st.pos = Math.max(0, this._pcPos() + s * 1000); st.at = Date.now(); this._pc.lastSkip = s; },
    // Zoals PodcastEigen.zetSnelheid: heeft de podcast die speelt een eigen snelheid, dan verandert die
    podSpeed(v){ this._pc.st.pos = this._pcPos(); this._pc.st.at = Date.now(); const p = this._ovPer(); if (p && 'snelheid' in p) p.snelheid = Math.round(+v * 100) / 100; else this._pc.global = +v; this._pc.speed = +v; },
    _ovPer(){ const st = this._pc.st, id = st.pod && st.pod.id; return id && this._ov.per ? this._ov.per[id] : null; },
    _pcEigen(){ const p = this._ovPer() || {}, ov = this._ov;
      return { speed: 'snelheid' in p ? +p.snelheid : this._pc.global ?? this._pc.speed, speedEigen: 'snelheid' in p, spoelTerug: p.spoelTerug || ov.spoelTerug || 15, spoelVooruit: p.spoelVooruit || ov.spoelVooruit || 30 }; },
    // Zoals PodcastBridge: draait de speler nog niet (niets gespeeld, of losgelaten: idle), dan wacht de timer tot er iets speelt
    _pcWeg(){ const st = this._pc.st; return !st.ep || st.status === 'idle' || st.status === 'stopped'; },
    _pcWachtNeem(){ const w = this._pc.wacht || 0, st = this._pc.st; this._pc.wacht = 0; if (w) { st.sleepEnd = w === -1; st.sleepAt = w > 0 ? Date.now() + w * 6e4 : 0; } },
    podSleep(m){ const st = this._pc.st; this._pc.lastSleep = m; if (m <= 0) st.sleepHerhaal = false; if (this._pcWeg()) { this._pc.wacht = Math.max(-1, Math.min(1440, m)); return ''; } this._pc.wacht = 0; st.sleepEnd = m === -1; st.sleepAt = m > 0 ? Date.now() + m * 6e4 : 0; return ''; },
    podSleepAdd(m){ const st = this._pc.st; if (this._pcWeg()) { this._pc.wacht = Math.min(1440, Math.max(0, this._pc.wacht || 0) + Math.max(1, Math.min(240, m))); return ''; } st.sleepAt = Math.max(st.sleepAt || 0, Date.now()) + m * 6e4; st.sleepEnd = false; return ''; },
    podState(){ const st = this._pc.st, pos = this._pcPos(), e = this._pcEigen(); if (e.speed !== this._pc.speed) { st.pos = pos; st.at = Date.now(); this._pc.speed = e.speed; } return JSON.stringify(Object.assign({}, st, { pos, sleepWacht: this._pc.wacht || 0, herhaal: this._pcHerBij(st.ep && st.ep.key), herhaalKeuze: this._pcHerJson() }, e)); },
    podShare(t, l){ this._pc.shared = [t, l]; },
    /* Overslaan (PodcastOverslaan): instellingen, en Terug na een overgeslagen stuk */
    _ov: { reclame: true, woorden: '', per: {} },
    podOverslaan(){ return JSON.stringify({ versie: 1, reclame: this._ov.reclame !== false, woorden: this._ov.woorden || '', afSec: this._ov.afSec ?? 60, afPct: this._ov.afPct ?? 98, gelijk: this._ov.gelijk || this._gelijkSchoon(null),
      spoelTerug: this._ov.spoelTerug || 15, spoelVooruit: this._ov.spoelVooruit || 30, pauzeTerug: this._ov.pauzeTerug || 0, pauzeNa: this._ov.pauzeNa ?? 300, melding: !!this._ov.melding,
      naBinnen: this._ov.naBinnen === 'niet' ? 'niet' : 'nieuwer', naOudDagen: this._ov.naOudDagen || 0, per: this._ov.per || {} }); },
    _NA_BINNEN: ['nieuwer', 'nieuwste', 'ouder', 'oudste', 'niet'], _NA_OUD: [0, 7, 14, 30, 90, 365],
    _spoel(v, std){ v = Math.round(+v); return v >= 1 && v <= 300 ? v : std; },
    podOverslaanZet(j){ const o = JSON.parse(j), per = {};
      Object.entries(o.per || {}).forEach(([id, p]) => { if (!/^[A-Za-z0-9_-]{1,80}$/.test(id) || !p) return; const q = {};
        if (typeof p.reclame === 'boolean') q.reclame = p.reclame; ['intro', 'outro'].forEach(k => { const v = Math.max(0, Math.min(600, +p[k] || 0)); if (v) q[k] = v; });
        if ('afSec' in p && p.afSec !== null) q.afSec = this._afSec(p.afSec); if ('afPct' in p && p.afPct !== null) q.afPct = this._afPct(p.afPct);
        if (this._GL_ST.includes(p.gelijk)) q.gelijk = p.gelijk;
        if ('spoelTerug' in p) q.spoelTerug = this._spoel(p.spoelTerug, 15); if ('spoelVooruit' in p) q.spoelVooruit = this._spoel(p.spoelVooruit, 30);
        if (+p.snelheid >= 0.5 && +p.snelheid <= 3) q.snelheid = Math.round(+p.snelheid * 100) / 100; if (typeof p.melding === 'boolean') q.melding = p.melding;
        if (this._NA_BINNEN.includes(p.binnen)) q.binnen = p.binnen;
        if (Object.keys(q).length) per[id] = q; });
      this._ov = { reclame: o.reclame !== false, woorden: String(o.woorden || '').slice(0, 300), afSec: this._afSec(o.afSec ?? 60), afPct: this._afPct(o.afPct ?? 98), gelijk: this._gelijkSchoon(o.gelijk),
        spoelTerug: this._spoel(o.spoelTerug, 15), spoelVooruit: this._spoel(o.spoelVooruit, 30), pauzeTerug: Math.max(0, Math.min(60, Math.round(+o.pauzeTerug || 0))),
        pauzeNa: Math.max(0, Math.min(86400, Math.round(o.pauzeNa == null ? 300 : +o.pauzeNa || 0))), melding: o.melding === true,
        naBinnen: o.naBinnen === 'niet' ? 'niet' : 'nieuwer', naOudDagen: this._NA_OUD.includes(+o.naOudDagen) ? +o.naOudDagen : 0, per }; this._ovZet = (this._ovZet || 0) + 1; return ''; },
    /* Volume gelijk houden: zoals PodcastGelijk (voorinstellingen, grenzen, schoon) */
    _GL_ST: ['uit', 'licht', 'gemiddeld', 'sterk', 'eigen'],
    _GL_VOOR: { licht: { drempel: -24, verhouding: 2, knie: 6, aanslag: 20, loslaten: 1500, versterking: 4, stilte: -55, piek: -3 },
      gemiddeld: { drempel: -30, verhouding: 3, knie: 6, aanslag: 15, loslaten: 1200, versterking: 8, stilte: -50, piek: -3 },
      sterk: { drempel: -36, verhouding: 5, knie: 8, aanslag: 20, loslaten: 900, versterking: 12, stilte: -48, piek: -2 } },
    _GL_GR: { drempel: [-60, -6], verhouding: [1, 20], knie: [0, 24], aanslag: [1, 500], loslaten: [20, 5000], versterking: [0, 18], stilte: [-90, -20], piek: [-12, 0] },
    _gelijkSchoon(g){ g = g || {}; const e = g.eigen || {}, uit = {};
      for (const [k, [lo, hi]] of Object.entries(this._GL_GR)) { let v = k in e ? +e[k] : this._GL_VOOR.gemiddeld[k]; if (!Number.isFinite(v)) v = lo; uit[k] = Math.max(lo, Math.min(hi, Math.round(v * 10) / 10)); }
      return { sterkte: this._GL_ST.includes(g.sterkte) ? g.sterkte : 'gemiddeld', eigen: uit }; },
    _glKan: true,
    podGelijkInfo(){ return JSON.stringify({ voor: this._GL_VOOR, grenzen: this._GL_GR, kan: this._glKan, stilteVerhouding: 4, piekVerhouding: 20 }); },
    /* Zoals PodcastAf.sec en pct: 0–600 seconden; 80–99 procent, of 100 = uit */
    _afSec(v){ return Math.max(0, Math.min(600, Math.round(+v || 0))); },
    _afPct(v){ v = Math.round(+v || 0); return v >= 100 || v <= 0 ? 100 : Math.max(80, v); },
    // Afgespeeld met de slaaptimer (PodcastSlaap); tests vullen _slp.lijst met {key, ep, pod, van, d, t, sessie, st, auto, gezien}
    _slp: { wijze: 'vragen', plek: 'wakker', lijst: [], lang: { aan: true, drempel: 120 } },
    podSlaap(){ const z = typeof this.podZacht === 'function' ? JSON.parse(this.podZacht()) : { van: 1200, tot: 420 }; return JSON.stringify(Object.assign({}, this._slp, { lang: Object.assign({}, this._slp.lang, { van: z.van, tot: z.tot, gedeeld: true }) })); }, // de avond van Zacht beginnen
    podLangZet(j){ const o = JSON.parse(j), l = this._slp.lang, ok = [60, 90, 120, 180, 240];
      if ('aan' in o) l.aan = !!o.aan; if ('drempel' in o) l.drempel = ok.includes(+o.drempel) ? +o.drempel : 120;
    },
    podSlaapZet(w, p){ this._slp.wijze = ['vanzelf', 'uit'].includes(w) ? w : 'vragen'; this._slp.plek = p === 'begin' ? 'begin' : 'wakker';
      if (this._slp.wijze === 'uit') this.podSlaapOordeel(JSON.stringify(this._slp.lijst.filter(r => r.st === 'open').map(r => r.key)), 'gehoord'); },
    podSlaapOordeel(j, st){ const keys = JSON.parse(j); let n = 0; if (!['terug', 'gehoord', 'gezien'].includes(st)) return 0;
      this._slp.lijst.forEach(r => { if (!keys.includes(r.key)) return; n++; if (st === 'gezien') { r.gezien = true; return; }
        const p = this._pc.prog[r.key], nuDone = !p || p.done;
        if (st === 'terug' && nuDone) this._pc.prog[r.key] = { p: this._slp.plek === 'begin' ? 0 : r.van, d: r.d, done: false };
        if (st === 'gehoord' && !nuDone && r.st === 'terug') this._pc.prog[r.key] = { p: 0, d: r.d, done: true };
        r.st = st; r.auto = false; r.gezien = true; }); return n; },
    podOverslaanTerug(key, van){ const st = this._pc.st; if (!st.ep || st.ep.key !== key) return; this._pc.terug = van; st.pos = van; st.at = Date.now(); delete st.skip; },
    /* De ene speler: wie begint, neemt het over */
    _src: '', playerSrc(){ return this._src; },
    _take(src){ this._src = src;
      if (src === 'podcast' && this._rd.st.status && this._rd.st.status !== 'stopped') this._rd.st = { status: 'stopped', title: '', last: this._rd.st.station };
      if (src === 'radio' && this._pc.st.ep) { if (this._pc.st.status === 'playing') { this._pc.st.pos = this._pcPos(); this._pc.st.status = 'paused'; this._pcSave(); } this._pc.st.sleepAt = 0; this._pc.st.sleepEnd = false; this._pc.her = null; this._pc.st.sleepHerhaal = false; } },
    playerArt(u){ this._artAsked = (this._artAsked || []).concat([u]); setTimeout(() => onPlayerArt({ url: u, color: '#7a2a1e' }), 30); },
    artLokaal(){ return this._artLokaal ? '1' : ''; },
    sleepFade(){ return this._fade == null ? 20 : this._fade; },
    sleepFadeKeuzes(){ return JSON.stringify({ keuzes: [0, 15, 20, 30, 60, 120, 180], standaard: 20 }); },
    sleepFadeSet(s){ if (![0, 15, 20, 30, 60, 120, 180].includes(+s)) return false; this._fade = +s; return true; },
    _fv: { aan: true, fijn: 3, stapPct: 0, snelPct: 7, snelNa: 2, spelerPct: 0, maxPct: 100 },
    fijnVolume(){ const st = this._fvStappen || 15; return JSON.stringify({ aan: this._fv.aan, fijn: this._fv.fijn, keuzes: [1.25, 1.5, 1.75, 2, 2.5, 3, 4], stappen: st, groot: Math.max(1, Math.round(st / 15)), perDruk: this._fvDruk || 'klein', drukken: ['klein', 'gemiddeld', 'groot'], stapPct: this._fv.stapPct || 0, snelPct: this._fv.snelPct == null ? 7 : this._fv.snelPct, snelNa: this._fv.snelNa == null ? 2 : this._fv.snelNa, spelerPct: this._fv.spelerPct || 0, maxPct: this._fv.maxPct || 100 }); },
    fijnVolumeDruk(w){ this._fvDruk = ['gemiddeld', 'groot'].includes(w) ? w : 'klein'; this._fv.stapPct = this._fvDruk === 'groot' ? 13 : this._fvDruk === 'gemiddeld' ? 7 : 0; if (this._fvDruk === 'groot') this._fv.snelPct = 13; },
    fijnVolumeOpties(json){
      const o = JSON.parse(json || '{}');
      if (o.stapPct != null) { const p = Math.max(0, Math.min(25, +o.stapPct | 0)); this._fv.stapPct = p; this._fvDruk = p <= 0 ? 'klein' : p <= 9 ? 'gemiddeld' : 'groot'; }
      if (o.snelPct != null) this._fv.snelPct = Math.max(0, Math.min(25, +o.snelPct | 0));
      if (o.snelNa != null) this._fv.snelNa = Math.max(0, Math.min(3, +o.snelNa | 0));
      if (o.spelerPct != null) this._fv.spelerPct = +o.spelerPct === -1 ? -1 : +o.spelerPct <= 0 ? 0 : Math.min(25, +o.spelerPct | 0);
      if (o.maxPct != null) this._fv.maxPct = +o.maxPct <= 0 || +o.maxPct >= 100 ? 100 : Math.max(20, +o.maxPct | 0);
    },
    _tv: 30,
    _fvRaster(f){ for (let d = 1; d <= 4; d++) { const r = f * d; if (Math.abs(r - Math.round(r)) < 1e-6) return Math.round(r); } return 3; }, // zoals FijnVolume.raster
    _fvDrukEenh(f){ for (let d = 1; d <= 4; d++) { const r = f * d; if (Math.abs(r - Math.round(r)) < 1e-6) return d; } return 1; },
    telefoonVolume(){ const st = this._fvStappen || 15, max = this._fv.aan ? st * this._fvRaster(this._fv.fijn) : st; return JSON.stringify({ n: Math.min(this._tv, max), max, fijn: this._fv.aan, maxPct: this._fv.maxPct || 100 }); },
    telefoonVolumeZet(n, schaal, klaar){ const st = this._fvStappen || 15, max = this._fv.aan ? st * this._fvRaster(this._fv.fijn) : st; n = +n | 0; if (schaal > 0 && schaal !== max) n = Math.round(n * max / schaal); const cap = (this._fv.maxPct || 100) < 100 ? Math.max(1, Math.round(max * this._fv.maxPct / 100)) : max; if (n > cap && n > this._tv) n = Math.max(this._tv, cap); this._tv = Math.max(0, Math.min(max, n)); this._tvKlaar = !!klaar; },
    telefoonVolumeStap(dir){
      const d = dir > 0 ? 1 : dir < 0 ? -1 : 0; if (!d) return;
      const st = this._fvStappen || 15, k = this._fv.aan ? this._fvRaster(this._fv.fijn) : 1, dr = this._fv.aan ? this._fvDrukEenh(this._fv.fijn) : 1, max = st * k;
      const pct = this._fv.spelerPct === -1 ? 0 : this._fv.spelerPct > 0 ? this._fv.spelerPct : (this._fv.stapPct || 0);
      let v;
      if (pct <= 0) v = this._tv + d * dr;
      else {
        const h = Math.round(st * pct / 100), echt = h * 100 / st;
        if (h >= 1 && Math.abs(echt - pct) <= Math.max(0.5, pct * 0.08)) {
          v = this._tv;
          for (let i = 0; i < h; i++) v = d > 0 ? (k > 1 ? (Math.floor(v / k) + 1) * k : v + 1) : (k > 1 ? Math.max(0, Math.floor((v - 1) / k) * k) : v - 1);
        } else { const e = Math.max(dr, Math.round(max * pct / 100)); v = this._tv + d * e; }
      }
      v = Math.max(0, Math.min(max, v));
      const cap = (this._fv.maxPct || 100) < 100 ? Math.max(1, Math.round(max * this._fv.maxPct / 100)) : max;
      if (d > 0 && v > cap) v = Math.max(this._tv, cap);
      this._tv = v;
      if (typeof onFijnVolume === 'function') onFijnVolume(this._tv, max, 1);
    },
    spelerOpenZet(open){ this._spelerOpen = !!open; },
    fijnVolumeSet(aan, fijn){ this._fv = Object.assign({}, this._fv, { aan: !!aan, fijn: [1.25, 1.5, 1.75, 2, 2.5, 3, 4].includes(+fijn) ? +fijn : 3 }); },
    playerNext(src){ return this._step(1, src); }, playerPrev(src){ return this._step(-1, src); },
    _step(d, src){
      if ((src || this._src) === 'radio') { const f = this._rd.favs; if (!f.length) return 'Zet zenders bij je favorieten (☆) om te wisselen';
        const cur = this._rd.st.station || this._rd.st.last || {}; let i = f.findIndex(s => s.url === cur.url); if (i < 0 && d < 0) i = 0; i = ((i + d) % f.length + f.length) % f.length; this.radioPlay(JSON.stringify(f[i])); this._lastStep = d; return ''; }
      const st = this._pc.st; this._lastStep = d;
      if (d < 0) { const r = this._pcStap(-1); if (!r) { if (st.ep) this.podSeek(0); return st.ep ? '' : 'Er speelde nog niets'; } return this.podPlay(JSON.stringify({ ep: r.ep, pod: r.pod, nav: true })); }
      const v = this._pcStap(1); if (v) return this.podPlay(JSON.stringify({ ep: v.ep, pod: v.pod, nav: true }));
      const q = this._pc.q || []; if (!q.length) return 'Geen volgende aflevering. Zet er een in Hierna via ⋯ bij een aflevering.';
      const n = q.shift(); this.podPlay(JSON.stringify(n)); return ''; },
    /* Terug en vooruit door wat er speelde (zoals PodcastTerug en Player.stap) */
    _pcStap(d){ const P = this._pc, cur = P.st.ep ? P.st.ep.key : '', keys = P.recent.map(r => r.ep.key); let s = P.terug;
      if (!(s && s.rij[s.i] === cur)) { if (d > 0) return null; s = { rij: [cur].concat(keys.filter(k => k !== cur)), i: 0 }; }
      for (let j = s.i + (d < 0 ? 1 : -1); j >= 0 && j < s.rij.length; j += d < 0 ? 1 : -1) if (keys.includes(s.rij[j])) { P.terug = { rij: s.rij, i: j }; return P.recent.find(r => r.ep.key === s.rij[j]); }
      return null; },
    podEerder(){ const P = this._pc, cur = P.st.ep ? P.st.ep.key : ''; return JSON.stringify(P.recent.filter(r => r.ep.key !== cur).slice(0, 15).map(r => Object.assign({}, r, { done: !!(P.prog[r.ep.key] && P.prog[r.ep.key].done) }))); },
    /* Zacht beginnen (zoals PodcastZacht) */
    podZacht(){ const P = this._pc; P.zacht = P.zacht || { wijze: 'avond', van: 1200, tot: 420, pct: 7, luidspreker: false, opnieuw: 'beurt', pauze: 30 }; return JSON.stringify(Object.assign({ min: 1, max: 40, pauzes: [0, 5, 15, 30, 60, 120, 240], nuPct: P.nuPct == null ? 20 : P.nuPct }, P.zacht)); },
    podZachtVooraf(){ const P = this._pc; P.vooraf = (P.vooraf || 0) + 1; const z = !!P.zachtVooraf && !(P.voorafT > Date.now() - 900000); if (z) { this._tv = 1; P.voorafT = Date.now(); } setTimeout(() => window.onPodZachtVooraf && window.onPodZachtVooraf(z), 0); },
    _pv: { aan: false, avondMax: 0, aantal: 0, nuAvond: false },
    podVolume(){ const P = this._pv; return JSON.stringify(Object.assign({ min: 5, max: 100, stap: 5, grensNu: P.nuAvond && P.avondMax > 0 && P.avondMax < 100 ? P.avondMax : 0 }, P)); },
    podVolumeZet(j){ const o = JSON.parse(j), P = this._pv; if ('aan' in o) P.aan = !!o.aan; if ('avondMax' in o) { const v = +o.avondMax; P.avondMax = v >= 5 && v <= 100 ? Math.floor(v / 5) * 5 : 0; } if (o.vergeet) P.aantal = 0; },
    podZachtZet(j){ const o = JSON.parse(j), z = JSON.parse(this.podZacht()), ok = (v, std, a, b) => Number.isInteger(v) && v >= a && v <= b ? v : std;
      this._pc.zacht = { wijze: ['avond', 'altijd', 'uit'].includes(o.wijze) ? o.wijze : 'avond', van: ok(o.van, z.van, 0, 1439), tot: ok(o.tot, z.tot, 0, 1439), pct: ok(o.pct, z.pct, 1, 40), luidspreker: !!o.luidspreker,
        opnieuw: ['eigen', 'avond', 'beurt'].includes(o.opnieuw) ? o.opnieuw : 'beurt', pauze: [0, 5, 15, 30, 60, 120, 240].includes(o.pauze) ? o.pauze : 30 }; },
    podQueue(){ return JSON.stringify(this._pc.q || []); },
    // Na een aflevering (zoals PodcastNa, PodcastVolgende en Podcasts.nextFor met take = false)
    podNa(){ const P = this._pc, st = P.st, na = ['stop', 'hierna', 'podcast', 'nieuw'].includes(P.na) ? P.na : 'podcast', slaap = P.naSlaap !== false;
      const rank = m => ['stop', 'hierna', 'podcast', 'nieuw'].indexOf(m);
      const nu = st.sleepEnd ? 'stop' : st.sleepAt > 0 && slaap && rank(na) < 2 ? 'podcast' : na, o = { na, naSlaap: slaap, nu };
      if (st.ep && nu !== 'stop') {
        const q = (P.q || []).find(r => r.ep.key !== st.ep.key);
        if (q) o.next = Object.assign({ via: 'hierna' }, q);
        else if (nu !== 'hierna') { const r = this._pcVolgende(st, nu, st.sleepAt > 0 && slaap && nu !== 'nieuw'); if (r) o.next = r; }
      }
      return JSON.stringify(o); },
    _pcVolgende(st, nu, doorTimer){ const ov = JSON.parse(this.podOverslaan()), per = ov.per || {}, cur = st.ep.key, podId = (st.pod && st.pod.id) || '', nieuw = nu === 'nieuw';
      let binnen = nieuw && ov.naBinnen === 'niet' ? 'niet' : 'nieuwer';
      if (per[podId] && per[podId].binnen) binnen = per[podId].binnen;
      if (doorTimer && binnen === 'niet') binnen = 'nieuwer';
      const nuMs = Date.now(), mag = e => e && e.key !== cur && !e.done && !(ov.naOudDagen > 0 && e.date > 0 && nuMs - e.date > ov.naOudDagen * 864e5);
      if (st.pod && st.pod.feed && binnen !== 'niet') { const f = this._pcFeed(st.pod.feed), it = f.items, at = it.findIndex(e => e.key === cur), n = it.length;
        const zoek = (van, d) => { for (let i = van; i >= 0 && i < n; i += d) if (i !== at && mag(it[i])) return it[i]; return null; };
        let hit = null;
        if (binnen === 'nieuwste') { hit = zoek(0, 1); if (hit && nieuw && at >= 0 && it.indexOf(hit) > at) hit = null; }
        else if (binnen === 'oudste') hit = zoek(n - 1, -1);
        else if (at >= 0) { const d = binnen === 'ouder' ? 1 : -1; hit = zoek(at + d, d) || (!nieuw ? zoek(at - d, -d) : null); }
        if (hit) return { ep: hit, pod: f.pod, via: 'podcast' }; }
      if (!nieuw) return null;
      const behalve = binnen === 'niet' ? podId : '', r = JSON.parse(this.podLatest(100)).find(x => x.pod.id && x.pod.id !== behalve && mag(x.ep));
      return r ? Object.assign({}, r, { via: 'nieuw' }) : null; },
    podNaSet(na, slaap){ this._pc.na = ['stop', 'hierna', 'podcast', 'nieuw'].includes(na) ? na : 'podcast'; this._pc.naSlaap = !!slaap; },
    podQueueAdd(j, next){ const o = JSON.parse(j); if (this._pc.st.ep && this._pc.st.ep.key === o.ep.key && this._pc.st.status !== 'ended') return 'Deze aflevering speelt al';
      const q = (this._pc.q || []).filter(r => r.ep.key !== o.ep.key); if (next) q.unshift(o); else q.push(o); this._pc.q = q; return ''; },
    podQueueRemove(k){ this._pc.q = (this._pc.q || []).filter(r => r.ep.key !== k); },
    podQueueMove(k, b){ const q = this._pc.q || []; const a = q.findIndex(r => r.ep.key === k); if (a >= 0) q.splice(Math.max(0, Math.min(q.length - 1, b)), 0, q.splice(a, 1)[0]); },
    podQueueClear(){ this._pc.q = []; },
    podQueuePlay(k){ const r = (this._pc.q || []).find(x => x.ep.key === k); if (!r) return 'Staat niet meer in Hierna'; return this.podPlay(JSON.stringify(r)); },
    _float: { on: false, allowed: false }, floatState(){ return JSON.stringify(this._float); },
    floatSet(on){ this._float.on = on; if (on && !this._float.allowed) { this._float.allowed = true; return 'perm'; } return ''; },
    /* Chromecast (nagebootst) */
    _cast: { active: false }, _castDevs: [{ id: 'cc1', name: 'Woonkamer', model: 'Chromecast' }],
    castScan(){ setTimeout(() => onCastDevices({ devices: this._castDevs }), 120); },
    castStart(id){ const d = this._castDevs.find(x => x.id === id); if (!d) return 'Dit apparaat is niet (meer) gevonden; zoek opnieuw';
      const pod = this._src !== 'radio' && this._pc.st.ep, st = this._rd.st.station || this._rd.st.last;
      if (pod) { this._pc.st.pos = this._pcPos(); this._pcSave(); }
      this._cast = { active: true, id: Date.now(), device: d.name, status: 'playing', playing: true, src: pod ? 'podcast' : 'radio', title: pod ? this._pc.st.ep.title : (st || {}).name,
        sub: 'Op ' + d.name, art: '', key: pod ? this._pc.st.ep.key : (st || {}).url, pos: pod ? this._pc.st.pos : 0, dur: pod ? this._pc.st.dur : 0, volume: 0.5, rate: 1,
        ep: pod ? this._pc.st.ep : undefined, pod: pod ? this._pc.st.pod : undefined, station: pod ? undefined : st };
      if (pod) this._pc.st = { status: 'stopped' }; else this._rd.st = { status: 'stopped', title: '', last: st };
      return ''; },
    castState(){ return JSON.stringify(this._cast); },
    castStop(local){ const c = this._cast; this._cast = { active: false }; this._castStopped = local ? 'local' : 'stop';
      if (local && c.ep) this.podPlay(JSON.stringify({ ep: c.ep, pod: c.pod })); else if (local && c.station) this.radioPlay(JSON.stringify(c.station)); },
    castForget(){ if (!this._cast.active) this._cast = { active: false }; }, castVolume(v){ this._cast.volume = +v; },
    playerPlayPause(){ const c = this._cast; if (c.active) { c.playing = !c.playing; c.status = c.playing ? 'playing' : 'paused'; } },
    outputSwitcher(){ this._switcher = (this._switcher || 0) + 1; return ''; },
    /* Facturen ophalen (nagebootst): één run duurt ±1,2 s; _faFout = foutmelding, _faInlog = inloggen nodig */
    _fa: { lev: [], toestand: {}, ec: { url: '', gebruiker: '', adres: '', heeftWachtwoord: false }, pw: {}, bezig: '', voortgang: '', pdf: {}, calls: [] },
    _faSjablonen: [
      { sjabloon: 'kpn-zakelijk', naam: 'KPN Zakelijk', omschrijving: 'MijnKPN Zakelijk: facturen van je zakelijke abonnementen', startUrl: 'https://mijnkpnzakelijk.kpn.com', facturenUrl: '', menu: 'facturen|factuur', knoppen: 'download|\\bpdf\\b|\\.pdf', max: 12, schema: 'maand', dag: 5, tijd: '08:00', code: { bron: 'sms', afzender: 'KPN', patroon: '' }, tip: 'KPN stuurt na je wachtwoord een code per sms of mail.' },
      { sjabloon: 'ziggo-zakelijk', naam: 'Ziggo Zakelijk', omschrijving: 'Mijn Ziggo Zakelijk: facturen van je zakelijke internet, telefonie en tv', startUrl: 'https://www.ziggo.nl/mijn-ziggo/welkom/', domeinen: 'vodafone.nl, vodafoneziggo.nl', facturenUrl: '', menu: 'facturen|factuur|factuur en betalen|invoices', knoppen: 'download|\\bpdf\\b|\\.pdf|bekijk factuur', max: 12, schema: 'maand', dag: 5, tijd: '08:00', code: { bron: 'sms', afzender: 'Ziggo', patroon: '' }, tip: 'Ziggo stuurt bij elke keer inloggen een code van 6 cijfers per sms.' },
      { sjabloon: 'gmail', soort: 'mail', naam: 'Facturen in Gmail', omschrijving: 'Zoekt facturen (PDF-bijlagen) in je Gmail; alleen lezen', startUrl: '', schema: 'dag', dag: 5, tijd: '07:00', mail: { bron: 'gmail', woorden: 'factuur, invoice, rekening, nota', afzenders: '', negeer: '', extra: '', dagen: 90, max: 50 }, tip: 'Koppel eerst Google met toegang tot Gmail. Elke leverancier die Tools in je mail vindt, krijgt een eigen rij en een eigen map.' },
      { sjabloon: 'anders', naam: '', omschrijving: 'Een andere website met facturen: vul zelf de inlogpagina in', startUrl: '', facturenUrl: '', menu: 'facturen|factuur|invoices|documenten', knoppen: 'download|\\bpdf\\b|\\.pdf', max: 12, schema: 'maand', dag: 5, tijd: '08:00', code: { bron: 'geen', afzender: '', patroon: '' }, tip: 'Kijk de eerste keer mee.' }],
    facturenState(){ const f = this._fa, laatste = {}; Object.values(f.dos || {}).forEach(s => { laatste[s.leverancier] = Math.max(laatste[s.leverancier] || 0, s.opgehaald || 0); });
      return JSON.stringify({ leveranciers: f.lev.map(l => ({ ...l, toestand: f.toestand[l.id] || {}, heeftWachtwoord: !!f.pw[l.id], aantal: (f.pdf[l.id] || []).length, ...(laatste[l.id] ? { laatste: laatste[l.id] } : {}),
        maanden: f.maanden && f.maanden[l.id] || {}, vorige: l.schema === 'uit' ? 0 : (this._faVorige || Date.now() - 2 * 864e5), volgende: l.schema === 'uit' ? 0 : faVolgende(l, Date.now()) })),
      indelen: !!f.indelen, herkennen: f.herkennen || { nummers: [], adressen: [] }, pdfTekst: !this._faGeenTekst,
      bezig: f.bezig, voortgang: f.voortgang, zichtbaar: false, ec: f.ec, smtp: f.smtp || { host: '', poort: 587, beveiliging: 'starttls', gebruiker: '', van: '', naam: '', heeftWachtwoord: false },
      ontvangers: (f.ontv || []).length, dossier: Object.keys(f.dos || {}).length, lokaal: f.lokaal || '', drive: f.drive || { gekoppeld: false, gebruiker: '', clientId: '', heeftGeheim: false }, map: !!this._wa.info.dest, sms: !!this._sms.perm, sjablonen: this._faSjablonen }); },
    facturenBezig(){ const f = this._fa; return JSON.stringify({ bezig: f.bezig || '', voortgang: f.voortgang || '', zichtbaar: false, indelen: !!f.indelen }); },
    facturenBewaar(json){ const o = JSON.parse(json), f = this._fa; f.calls.push(['bewaar', JSON.parse(json)]);
      if (!o.naam) return JSON.stringify({ error: 'Geef de leverancier een naam' });
      if (o.soort !== 'mail' && o.soort !== 'uitmail' && !/^https:\/\//i.test(o.startUrl || '')) return JSON.stringify({ error: 'De inlogpagina moet beginnen met https://' });
      if (o.herken) { const h = {}; Object.entries(o.herken).forEach(([k, v]) => { const a = (Array.isArray(v) ? v : String(v || '').split(/[,;\n]+/)).map(x => x.trim()).filter(Boolean)
        .map(x => /^(btw|kvk|iban)$/.test(k) ? x.replace(/[\s.\-]/g, '').toUpperCase() : x.toLowerCase()); if (a.length) h[k] = a; }); o.herken = h; }
      if (o.herken && (o.herken.kvk || []).some(x => !/^\d{8}$/.test(x))) return JSON.stringify({ error: 'Een KvK-nummer heeft 8 cijfers' });
      const pw = o.wachtwoord; delete o.wachtwoord;
      let id = o.id; if (!id) { id = o.naam.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, ''); let n = 2, b = id; while (f.lev.some(l => l.id === id)) id = b + '-' + n++; }
      o.id = id; o.submap = o.submap || o.naam; const i = f.lev.findIndex(l => l.id === id); if (i >= 0) f.lev[i] = o; else f.lev.push(o);
      if (pw) f.pw[id] = true; return JSON.stringify({ id }); },
    facturenVerwijder(id){ const f = this._fa; if (f.bezig === id) return 'Even wachten: deze leverancier wordt nu opgehaald'; f.lev = f.lev.filter(l => l.id !== id); delete f.pdf[id]; return ''; },
    facturenNu(id, meekijken){ const f = this._fa; if (f.bezig) return 'Er worden al facturen opgehaald'; f.calls.push(['nu', id, !!meekijken]); if (meekijken) { this._faMeekijken = id; return ''; }
      let l = f.lev.find(x => x.id === id);
      if (l && l.soort === 'uitmail') { id = (l.bronnen || [])[0] || ''; l = f.lev.find(x => x.id === id); if (!l) return 'Deze leverancier komt uit je mail; zoek opnieuw in de mail (Facturen)'; }
      if (l && l.soort === 'mail' && !this._faFout) return this._faMailNu(id, l);
      f.bezig = id; f.voortgang = 'Inloggen…';
      setTimeout(() => { f.voortgang = 'Factuur 1 van 2 ophalen…'; }, 500);
      setTimeout(() => { f.bezig = ''; const now = Date.now();
        const r = this._faFout ? { id, naam: l.naam, ok: false, msg: this._faFout, inlogNodig: !!this._faInlog } : { id, naam: l.naam, ok: true, nieuw: 2, gevonden: 2, namen: ['KPN Zakelijk Factuur 2026-09.pdf', 'KPN Zakelijk Factuur 2026-10.pdf'], fouten: [], msg: '2 nieuwe facturen' };
        const oud = f.toestand[id] || {};
        f.toestand[id] = { ...oud, lastTry: now, ok: r.ok, msg: r.msg, inlogNodig: !!r.inlogNodig, ...(r.ok ? { lastOk: now, nieuw: 2 } : {}), log: [{ t: now, ok: r.ok, msg: r.msg, nieuw: r.ok ? 2 : 0, namen: r.namen || [], auto: false }].concat(oud.log || []) };
        if (r.ok) { f.maanden = f.maanden || {}; const m = faMaandSleutel(now); f.maanden[id] = { ...(f.maanden[id] || {}), [m]: ((f.maanden[id] || {})[m] || 0) + 2 }; }
        if (r.ok) f.pdf[id] = [{ naam: 'KPN Zakelijk Factuur 2026-10.pdf', t: now, grootte: 81234 }, { naam: 'KPN Zakelijk Factuur 2026-09.pdf', t: now - 1000, grootte: 80122 }];
        if (r.ok) { f.dos = f.dos || {}; f.pdf[id].forEach((p, i) => { const sha = (id + p.naam).replace(/[^a-z0-9]/gi, '').toLowerCase().padEnd(64, '0').slice(0, 64);
          if (!f.dos[sha]) f.dos[sha] = { sha, naam: p.naam, origineel: p.naam, grootte: p.grootte, leverancier: id, leverancierNaam: l.naam, opgehaald: now - i * 1000, bron: { soort: l.soort || 'website', site: 'kpn.com' },
            plekken: { app: { pad: '/data/user/0/nl.rene.tools/files/facturen/pdf/' + id + '/' + p.naam, t: now } }, verzonden: {}, meta: { nummer: '80012345' + i, datum: i ? '2026-09-05' : '2026-10-05', bedrag: i ? '45,10' : '48,37', btw: '', vervaldatum: i ? '2026-09-19' : '2099-10-19', bron: 'herkend' } }; }); }
        onFacturenKlaar(r); }, 1200); return ''; },
    /* Zoeken in de mail (nagebootst): _faVondsten = de mails die "gevonden" worden; elke afzender wordt een eigen leverancier */
    _faVondsten: [
      { afzender: 'Eneco <factuur@eneco.nl>', adres: 'factuur@eneco.nl', domein: 'eneco.nl', naam: 'Eneco', soort: 'domein', pdf: 'Eneco jaarnota 2026.pdf', bedrag: '112,40', kvk: '24365554' },
      { afzender: 'Bakkerij Jansen via Moneybird <noreply@moneybird.com>', adres: 'noreply@moneybird.com', domein: 'moneybird.com', naam: 'Bakkerij Jansen', soort: 'platform', pdf: 'Factuur 2026-0042.pdf', bedrag: '23,50' },
      { afzender: 'KPN <noreply@kpn.com>', adres: 'noreply@kpn.com', domein: 'kpn.com', naam: 'KPN', soort: 'domein', pdf: 'KPN factuur oktober.pdf', bedrag: '48,37' }],
    _faHoort(l, v){ const h = l.herken || {}; return (h.afzenders || []).some(a => a === v.adres || (!a.includes('@') && (v.adres.endsWith('@' + a) || v.adres.endsWith('.' + a))))
        || (v.soort === 'domein' && (h.domeinen || []).includes(v.domein)) || (v.soort !== 'domein' && (h.namen || []).includes(v.naam.toLowerCase())) || (v.kvk && (h.kvk || []).includes(v.kvk)); },
    _faMailNu(id, bron){ const f = this._fa; f.bezig = id; f.voortgang = 'Zoeken in je mail…';
      setTimeout(() => { f.bezig = ''; const now = Date.now(), namen = [], nieuwe = []; let n = 0, over = 0; f.dos = f.dos || {}; f.maanden = f.maanden || {};
        this._faVondsten.forEach((v, i) => { const sha = ('m' + v.pdf).replace(/[^a-z0-9]/gi, '').toLowerCase().padEnd(64, '0').slice(0, 64);
          if (f.dos[sha] || (f.overgeslagen || {})[sha]) return;
          let doel = f.lev.find(l => (l.soort === 'uitmail' || l.herken) && this._faHoort(l, v));
          if (!doel) { const sid = v.naam.toLowerCase().replace(/[^a-z0-9]+/g, '-'), web = f.lev.find(l => l.soort !== 'mail' && l.soort !== 'uitmail' && ((l.startUrl || '').match(/^https:\/\/([^/]+)/) || ['', ''])[1].endsWith(v.domein));
            doel = { id: f.lev.some(l => l.id === sid) ? sid + '-2' : sid, naam: v.naam, soort: 'uitmail', sjabloon: 'uitmail', nieuw: true, voorstel: web ? web.id : '', bronnen: [id], schema: 'uit', submap: v.naam, map: !!bron.map, lokaal: !!bron.lokaal,
              herken: v.soort === 'platform' ? { namen: [v.naam.toLowerCase()] } : { domeinen: [v.domein], ...(v.kvk ? { kvk: [v.kvk] } : {}) } };
            f.lev.push(doel); nieuwe.push(v.naam); }
          if (doel.overslaan) { (f.overgeslagen = f.overgeslagen || {})[sha] = doel.id; over++; return; }
          const p = { naam: v.pdf, t: now - i * 1000, grootte: 40000 + i }; (f.pdf[doel.id] = f.pdf[doel.id] || []).unshift(p); namen.push(v.pdf); n++;
          const m = faMaandSleutel(now); f.maanden[doel.id] = { ...(f.maanden[doel.id] || {}), [m]: ((f.maanden[doel.id] || {})[m] || 0) + 1 };
          f.dos[sha] = { sha, naam: v.pdf, origineel: v.pdf, grootte: p.grootte, leverancier: doel.id, leverancierNaam: doel.naam, via: id, opgehaald: now - i * 1000,
            bron: { soort: 'mail', afzender: v.afzender, onderwerp: 'Je factuur', mailId: 'mail' + i, datum: now - i * 864e5 },
            kenmerken: { adres: v.adres, domein: v.domein, naam: v.naam, soort: v.soort, ...(v.soort === 'platform' ? { platform: true } : {}), btw: [], kvk: v.kvk ? [v.kvk] : [], iban: [] },
            plekken: { app: { pad: '/data/user/0/nl.rene.tools/files/facturen/pdf/' + doel.id + '/' + v.pdf, t: now } }, verzonden: {}, meta: { nummer: '2026-00' + (40 + i), datum: '2026-10-0' + (i + 1), bedrag: v.bedrag, btw: '', bron: 'herkend' } }; });
        const r = { id, naam: bron.naam, ok: true, nieuw: n, gevonden: n + over, namen, fouten: [], nieuweLeveranciers: nieuwe, overgeslagen: over, msg: n === 1 ? '1 nieuwe factuur' : n + ' nieuwe facturen' };
        const oud = f.toestand[id] || {}; f.toestand[id] = { ...oud, lastTry: now, ok: true, msg: r.msg, lastOk: now, nieuw: n, log: [{ t: now, ok: true, msg: r.msg, nieuw: n, namen, auto: false }].concat(oud.log || []) };
        onFacturenKlaar(r); }, 600); return ''; },
    facturenLevKlopt(id){ const l = this._fa.lev.find(x => x.id === id); if (!l) return 'Leverancier niet gevonden'; if (l.soort !== 'uitmail') return 'Dit kan alleen bij een leverancier uit je mail';
      l.nieuw = false; l.voorstel = ''; this._fa.calls.push(['klopt', id]); return ''; },
    facturenLevSamen(van, naar){ const f = this._fa, v = f.lev.find(x => x.id === van), w = f.lev.find(x => x.id === naar);
      if (f.bezig) return JSON.stringify({ error: 'Er worden nu facturen opgehaald; probeer het straks nog een keer' });
      if (!v || !w || w.soort === 'mail') return JSON.stringify({ error: 'Leverancier niet gevonden' }); if (v.soort !== 'uitmail') return JSON.stringify({ error: 'Dit kan alleen bij een leverancier uit je mail' });
      if (van === naar) return JSON.stringify({ error: 'Kies een andere leverancier' });
      const h = { ...(w.herken || {}) }; Object.entries(v.herken || {}).forEach(([k, a]) => { h[k] = [...new Set([...(h[k] || []), ...a])]; }); w.herken = h;
      if (w.soort === 'uitmail') { w.bronnen = [...new Set([...(w.bronnen || []), ...(v.bronnen || [])])]; if (w.voorstel === van) w.voorstel = ''; }
      let n = 0; Object.values(f.dos || {}).forEach(s => { if (s.leverancier === van) { s.leverancier = naar; s.leverancierNaam = w.naam; n++; } });
      f.pdf[naar] = (f.pdf[naar] || []).concat(f.pdf[van] || []); delete f.pdf[van];
      if (f.maanden && f.maanden[van]) { const m = f.maanden[naar] = f.maanden[naar] || {}; Object.entries(f.maanden[van]).forEach(([k, x]) => { m[k] = (m[k] || 0) + x; }); delete f.maanden[van]; }
      (f.ontv || []).forEach(o => { if ((o.leveranciers || []).includes(van)) o.leveranciers = [...new Set(o.leveranciers.map(x => x === van ? naar : x))]; });
      f.lev = f.lev.filter(x => x.id !== van); f.lev.forEach(x => { if (x.voorstel === van) x.voorstel = x.id === naar ? '' : naar; });
      f.calls.push(['samen', van, naar]); return JSON.stringify({ aantal: n }); },
    facturenLevOverslaan(id, aan, ook){ const f = this._fa, l = f.lev.find(x => x.id === id); if (!l) return JSON.stringify({ error: 'Leverancier niet gevonden' });
      if (l.soort !== 'uitmail') return JSON.stringify({ error: 'Dit kan alleen bij een leverancier uit je mail' });
      l.overslaan = !!aan; l.nieuw = false; let weg = 0; if (aan && ook) { Object.keys(f.dos || {}).forEach(k => { if (f.dos[k].leverancier === id) { delete f.dos[k]; weg++; } }); delete f.pdf[id]; }
      f.calls.push(['overslaan', id, !!aan, !!ook]);
      if (aan) return JSON.stringify({ weg });
      let terug = 0; Object.keys(f.overgeslagen || {}).forEach(k => { if (f.overgeslagen[k] === id) { delete f.overgeslagen[k]; terug++; } });
      if (l.negeer) f.lev = f.lev.filter(x => x.id !== id); return JSON.stringify({ terug }); },
    _faPlatforms: ['moneybird.com', 'stripe.com'], _faFreemail: ['gmail.com', 'hotmail.com', 'outlook.com'],
    facturenLevBlokKeuzes(id, sha){ const f = this._fa, dom = new Set(), adr = new Set(), nm = new Set();
      let kms = []; if (sha) { const s = (f.dos || {})[sha]; if (!s) return JSON.stringify({ error: 'Factuur niet gevonden in het dossier' }); kms = [s.kenmerken]; }
      else { const l = f.lev.find(x => x.id === id); if (!l) return JSON.stringify({ error: 'Leverancier niet gevonden' }); const h = l.herken || {};
        (h.afzenders || []).forEach(x => (x.includes('@') ? adr : dom).add(x)); (h.domeinen || []).forEach(x => dom.add(x)); (h.namen || []).forEach(x => nm.add(x));
        kms = Object.values(f.dos || {}).filter(s => s.leverancier === id).map(s => s.kenmerken); }
      kms.filter(Boolean).forEach(km => { if (km.soort === 'eigen') return; const n = (km.naam || '').toLowerCase();
        if (km.platform) { if (n) nm.add(n); return; } if (km.adres) adr.add(km.adres); if (km.soort === 'domein' && km.domein) dom.add(km.domein); });
      return JSON.stringify({ domeinen: [...dom].filter(d => !this._faPlatforms.includes(d) && !this._faFreemail.includes(d)).slice(0, 5), adressen: [...adr].slice(0, 8), namen: [...nm].slice(0, 5) }); },
    _faRegel(soort, w){ w = String(w || '').trim().toLowerCase(); if (!w) return { error: 'Vul een mailadres of domein in' };
      if (soort === 'naam') return { namen: [w] };
      if (soort !== 'adres' && soort !== 'domein') return { error: 'Kies wat je wilt blokkeren' };
      if ((soort === 'adres') !== w.includes('@')) return { error: soort === 'adres' ? 'Vul een mailadres in' : 'Vul een domein in, zoals winkel.nl' };
      if (soort === 'domein' && !/^[a-z0-9-]+(\.[a-z0-9-]+)+$/.test(w)) return { error: 'Geen geldig mailadres of domein: ' + w };
      if (soort === 'domein' && (this._faPlatforms.includes(w) || this._faFreemail.includes(w))) return { error: 'Dit domein gebruiken veel afzenders (gratis mail of een factuurplatform): kies een los adres of de naam' };
      return { afzenders: [w] }; },
    _faRegelElders(behalve, r){ const w = (r.afzenders || r.namen)[0]; this._fa.lev.forEach(l => { if (l.id === behalve || !l.herken) return;
      ['afzenders', 'namen'].forEach(k => { if (l.herken[k]) l.herken[k] = l.herken[k].filter(x => x !== w); }); }); },
    facturenLevBlokkeer(id, soort, waarde){ const f = this._fa, l = f.lev.find(x => x.id === id); if (!l) return JSON.stringify({ error: 'Leverancier niet gevonden' });
      if (l.soort !== 'uitmail') return JSON.stringify({ error: 'Dit kan alleen bij een leverancier uit je mail' });
      if (id === 'niet-herkend') return JSON.stringify({ error: 'Niet herkend kun je niet blokkeren: zet de facturen bij een leverancier of verwijder ze' });
      if (l.zelf) return JSON.stringify({ error: 'Een leverancier die je zelf toevoegde, verwijder je zonder blokkeren' });
      const r = this._faRegel(soort, waarde); if (r.error) return JSON.stringify(r);
      Object.assign(l, { herken: r, overslaan: true, negeer: true, nieuw: false, voorstel: '', zelf: false }); this._faRegelElders(id, r);
      let weg = 0; Object.keys(f.dos || {}).forEach(k => { if (f.dos[k].leverancier === id) { delete f.dos[k]; weg++; } }); delete f.pdf[id];
      f.calls.push(['blokkeer', id, soort, waarde]); return JSON.stringify({ weg }); },
    facturenNegeer(soort, waarde, sha){ const f = this._fa, r = this._faRegel(soort, waarde); if (r.error) return JSON.stringify(r);
      if (sha && !(f.dos || {})[sha]) return JSON.stringify({ error: 'Factuur niet gevonden in het dossier' });
      const w = (r.afzenders || r.namen)[0]; let l = f.lev.find(x => x.soort === 'uitmail' && x.overslaan && (((x.herken || {}).afzenders || [])[0] === w || ((x.herken || {}).namen || [])[0] === w));
      this._faRegelElders(l ? l.id : '', r);
      if (!l) { let id = w.replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, ''), b = id, n = 2; while (f.lev.some(x => x.id === id)) id = b + '-' + n++;
        l = { id, naam: w, soort: 'uitmail', sjabloon: 'uitmail', herken: r, overslaan: true, negeer: true, bronnen: f.lev.filter(x => x.soort === 'mail').map(x => x.id), schema: 'uit', submap: w }; f.lev.push(l); }
      if (sha) { const s = f.dos[sha]; delete f.dos[sha]; const p = f.pdf[s.leverancier]; if (p) f.pdf[s.leverancier] = p.filter(x => x.naam !== s.naam); }
      f.calls.push(['negeer', soort, waarde, sha || '']); return JSON.stringify({ id: l.id }); },
    facturenDossierLeverancier(sha, levId, onthoud){ const f = this._fa, s = (f.dos || {})[sha], w = f.lev.find(x => x.id === levId);
      if (!s) return JSON.stringify({ error: 'Factuur niet gevonden in het dossier' }); if (!s.via) return JSON.stringify({ error: 'Alleen facturen uit je mail kunnen naar een andere leverancier' });
      if (!w || w.soort === 'mail') return JSON.stringify({ error: 'Leverancier niet gevonden' });
      const van = s.leverancier; s.leverancier = levId; s.leverancierNaam = w.naam; const i = (f.pdf[van] || []).findIndex(p => p.naam === s.naam); if (i >= 0) (f.pdf[levId] = f.pdf[levId] || []).push(...f.pdf[van].splice(i, 1));
      if (onthoud && s.kenmerken && levId !== 'niet-herkend' && s.kenmerken.soort !== 'eigen' && !(s.kenmerken.soort === 'platform' && !s.kenmerken.naam)) { const km = s.kenmerken, k = km.soort === 'platform' ? 'namen' : 'afzenders', x = km.soort === 'platform' ? km.naam.toLowerCase() : km.adres;
        f.lev.forEach(l => { if (l.herken && l.herken[k]) l.herken[k] = l.herken[k].filter(y => y !== x); }); w.herken = { ...(w.herken || {}), [k]: [...new Set([...((w.herken || {})[k] || []), x])] }; if (w.soort === 'uitmail') w.nieuw = false; }
      f.calls.push(['dosLev', sha, levId, !!onthoud]); return JSON.stringify({ aantal: 1 }); },
    facturenHerkennen(json){ const o = JSON.parse(json), lijst = x => (Array.isArray(x) ? x : String(x || '').split(/[,;\n]+/)).map(y => y.trim()).filter(Boolean);
      const nummers = lijst(o.nummers).map(x => x.replace(/[\s.\-]/g, '').toUpperCase()), adressen = lijst(o.adressen).map(x => x.toLowerCase());
      const fout = nummers.find(x => !/^(\d{8}|[A-Z]{2}\d{2}[A-Z0-9]{10,30}|NL\d{9}B\d{2})$/.test(x)); if (fout) return 'Geen KvK-, btw- of IBAN-nummer: ' + fout;
      const fa = adressen.find(x => !/^[^@\s<>]+@[^@\s<>]+\.[a-z]{2,}$/.test(x)); if (fa) return 'Geen mailadres: ' + fa;
      this._fa.herkennen = { nummers, adressen }; this._fa.calls.push(['herkennen', { nummers, adressen }]); return ''; },
    facturenOpnieuw(id){ const f = this._fa; f.calls.push(['opnieuw', id]); if (!f.lev.some(l => l.id === id)) return 'Leverancier niet gevonden'; if (f.bezig) return 'Er worden al facturen opgehaald; probeer het straks nog een keer'; f.toestand[id] = { ...(f.toestand[id] || {}), lastOk: 0 }; return ''; },
    facturenStop(){ this._fa.calls.push(['stop']); },
    facturenKiesMap(){ this._fa.calls.push(['kiesmap']); setTimeout(() => { this._fa.lokaal = 'Documents/Facturen'; onFacturenMap(''); }, 150); },
    facturenMapLos(){ this._fa.lokaal = ''; },
    facturenDriveKoppel(id, geheim, rechten){ const f = this._fa; f.calls.push(['drive', id, geheim, rechten]); if (!rechten) return 'Kies waarvoor Tools Google mag gebruiken (Drive en/of Gmail)'; if (!/googleusercontent\.com$/.test(id)) return 'Dat lijkt geen Client ID van Google (eindigt op .apps.googleusercontent.com)';
      setTimeout(() => { f.drive = { gekoppeld: true, gebruiker: 'rene@gmail.com', clientId: id, heeftGeheim: true, rechtDrive: rechten.includes('drive'), rechtGmail: /\bgmail\b/.test(rechten), rechtGmailSend: rechten.includes('gmailsend'), rechtGmailConcept: rechten.includes('gmailconcept') }; onFacturenDrive({ naam: 'rene@gmail.com' }); }, 200); return ''; },
    facturenGoogleToestel(rechten){ const f = this._fa; f.calls.push(['toestel', rechten]); if (!rechten) return 'Kies waarvoor Tools Google mag gebruiken (Drive en/of Gmail)';
      setTimeout(() => { f.drive = { gekoppeld: true, viaToestel: true, gebruiker: 'rene@gmail.com', clientId: '', heeftGeheim: false, rechtDrive: rechten.includes('drive'), rechtGmail: /\bgmail\b/.test(rechten), rechtGmailSend: rechten.includes('gmailsend'), rechtGmailConcept: rechten.includes('gmailconcept') }; onFacturenDrive({ naam: 'rene@gmail.com' }); }, 200); return ''; },
    facturenAppSleutel(){ return JSON.stringify({ pakket: 'nl.rene.tools', sha1: 'AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01' }); },
    facturenDriveLos(){ const f = this._fa; f.drive = { ...(f.drive || {}), gekoppeld: false, gebruiker: '', rechtDrive: false, rechtGmail: false }; },
    facturenLijst(id){ return JSON.stringify(this._fa.pdf[id] || []); },
    facturenOpen(id, naam){ this._fa.calls.push(['open', id, naam]); },
    facturenEc(json){ const o = JSON.parse(json), f = this._fa; if (!o.url && !o.gebruiker) { f.ec = { url: '', gebruiker: '', adres: '', heeftWachtwoord: false }; return ''; }
      if (!/^https:\/\//i.test(o.url)) return 'Het adres van Eigen Cloud moet beginnen met https://'; if (!o.gebruiker) return 'Vul je gebruikersnaam of mailadres in';
      f.ec = { url: o.url.replace(/\/+$/, ''), gebruiker: o.gebruiker, adres: o.adres || '', heeftWachtwoord: f.ec.heeftWachtwoord || !!o.wachtwoord }; return ''; },
    /* Dossier en aanleveren (nagebootst); _foFout = foutmelding bij versturen */
    facturenDossier(){ const f = this._fa; return JSON.stringify({ items: Object.values(f.dos || {}).sort((a, b) => b.opgehaald - a.opgehaald), ontvangers: (f.ontv || []).map(o => ({ id: o.id, naam: o.naam })), pdfTekst: this._faGeenTekst ? false : true, teLezen: this._faGeenTekst ? 0 : Object.values(f.dos || {}).filter(s => s.leverancier !== 'bonnetjes' && ((s.meta || {}).versie || 0) < 5 && !this._faAlleZelf(s.meta)).length, bezigMetLezen: false }); },
    facturenDossierToevoegen(id, naam){ const f = this._fa; f.calls.push(['toevoegen', id, naam]); setTimeout(() => { f.dos = f.dos || {}; const l = f.lev.find(x => x.id === id);
      const sha = ('hand' + Object.keys(f.dos).length).padEnd(64, '0'); f.dos[sha] = { sha, naam: 'Factuur per post.pdf', origineel: 'Factuur per post.pdf', grootte: 1000, leverancier: l ? l.id : 'handmatig', leverancierNaam: l ? l.naam : naam,
        opgehaald: Date.now(), bron: { soort: l ? l.soort || 'website' : 'hand', toegevoegd: true }, plekken: { app: { pad: '/x', t: Date.now() } }, verzonden: {}, meta: { nummer: 'P-1', datum: '2026-11-01', bedrag: '12,50', bron: 'herkend', versie: 3 } };
      onFacturenToegevoegd({ sha }); }, 120); },
    facturenDossierGeenFactuur(sha){ const f = this._fa; if (!(f.dos || {})[sha]) return 'Factuur niet gevonden in het dossier'; f.calls.push(['geenFactuur', sha]); delete f.dos[sha]; return ''; },
    facturenGeenFactuur(){ return JSON.stringify({ lijst: (this._fa.geen || []).map(x => ({ sha: x.sha, afzender: x.afzender || '', onderwerp: x.onderwerp || '', bijlage: x.bijlage || '', maildatum: x.maildatum || 0, t: x.t || 0 })) }); },
    facturenGeenFactuurKeuze(sha, toch){ const f = this._fa, l = f.geen || []; if (!l.some(x => x.sha === sha)) return 'Niet meer in de lijst'; f.calls.push([toch ? 'tochFactuur' : 'geenWeg', sha]); f.geen = l.filter(x => x.sha !== sha); return ''; },
    facturenDossierWeg(sha, opnieuw){ const f = this._fa; if (!(f.dos || {})[sha]) return 'Factuur niet gevonden in het dossier'; f.calls.push(['weg', sha, !!opnieuw]); delete f.dos[sha]; return ''; },
    facturenDossierAllesWeg(){ const f = this._fa; setTimeout(() => { if (f.bezig) { onFacturenAllesWeg({ error: 'Er worden nu facturen opgehaald; probeer het straks nog een keer' }); return; }
      const n = Object.keys(f.dos || {}).length; f.calls.push(['allesWeg']);
      if (f.wegMislukt) { onFacturenAllesWeg({ weg: 0, mislukt: f.wegMislukt, nietGevonden: 0, leeg: false }); return; }
      f.dos = {}; f.pdf = {}; onFacturenAllesWeg({ aantal: n, weg: n, mislukt: 0, nietGevonden: 0, leeg: true }); }, 120); },
    facturenDossierReset(){ const f = this._fa; if (f.bezig) return JSON.stringify({ error: 'Er worden nu facturen opgehaald; probeer het straks nog een keer' }); const n = Object.keys(f.dos || {}).length; f.dos = {}; f.pdf = {}; f.calls.push(['reset']); return JSON.stringify({ aantal: n }); },
    facturenDossierTekst(sha){ const s = (this._fa.dos || {})[sha]; return JSON.stringify(s ? { tekst: 'Factuurnummer ' + ((s.meta || {}).nummer || '') + '\nTotaal te betalen € ' + ((s.meta || {}).bedrag || '') } : { error: 'De factuur staat niet (meer) in de app' }); },
    facturenDossierHerken(){ const f = this._fa; f.calls.push(['herken']); setTimeout(() => { let n = 0; Object.values(f.dos || {}).forEach(s => { if (s.leverancier === 'bonnetjes' || this._faAlleZelf(s.meta)) return; const m = s.meta || {}, z = this._faZelf(m); if (!m.bedrag && s._pdf) { const nw = { ...m, versie: 5 }; Object.keys(s._pdf).forEach(k => { if (!z.includes(k)) nw[k] = s._pdf[k]; }); nw.bron = 'herkend'; s.meta = nw; n++; } else s.meta = { ...m, versie: 5 }; }); onFacturenHerkend({ aantal: n, pdfTekst: true }); }, 150); },
    _faZelf(m){ m = m || {}; return m.zelf || (m.bron === 'zelf' ? ['nummer', 'datum', 'bedrag', 'btw', 'vervaldatum'].filter(k => m[k]) : []); },
    _faAlleZelf(m){ const z = this._faZelf(m); return ['nummer', 'datum', 'bedrag', 'btw', 'vervaldatum'].every(k => z.includes(k)); },
    facturenDossierControleer(){ const f = this._fa; f.calls.push(['controleer']); setTimeout(() => { let n = 0; Object.values(f.dos || {}).forEach(s => { if (s.leverancier === 'bonnetjes') return; const m = s.meta || {}, z = m.zelf || (m.bron === 'zelf' ? ['nummer', 'datum', 'bedrag', 'btw', 'vervaldatum'].filter(k => m[k]) : []), p = s._pdf || {}, nw = { ...m, versie: 5 }; let ander = false; ['nummer', 'datum', 'bedrag', 'btw', 'vervaldatum'].forEach(k => { if (z.includes(k)) return; if ((p[k] || '') !== (m[k] || '')) ander = true; if (p[k]) nw[k] = p[k]; else delete nw[k]; }); if (ander) n++; s.meta = nw; }); onFacturenHerkend({ aantal: n, pdfTekst: true, alles: true }); }, 150); },
    facturenDossierMeta(sha, json){ const s = (this._fa.dos || {})[sha], m = JSON.parse(json); if (!s) return 'Factuur niet gevonden in het dossier';
      if ([m.datum, m.vervaldatum, m.betaald].some(d => d && !/^\d{4}-\d{2}-\d{2}$/.test(d))) return 'Datum als JJJJ-MM-DD, bijv. 2026-10-05'; if (m.bedrag && !/^-?\d+([.,]\d{1,2})?$/.test(m.bedrag.replace(/\./g, ''))) return 'Bedrag als 123,45';
      ['bedrag', 'btw', 'btw21', 'btw9'].forEach(k => { if (m[k]) { const v = fdGetal(m[k]); if (v !== '') m[k] = v.toFixed(2).replace('.', ','); } }); // zoals FacturenDossier.bedrag: als 1234,56 bewaren
      if (m.leverancierNaam) s.leverancierNaam = m.leverancierNaam; delete m.leverancierNaam;
      const o = s.meta || {}, oz = o.zelf || (o.bron === 'zelf' ? ['nummer', 'datum', 'bedrag', 'btw', 'vervaldatum'].filter(k => o[k]) : []), V = ['nummer', 'datum', 'bedrag', 'btw', 'vervaldatum'];
      const zelf = V.filter(k => s.leverancier === 'bonnetjes' || oz.includes(k) || (o[k] || '') !== (m[k] || '')), herk = V.some(k => m[k] && !zelf.includes(k));
      s.meta = { ...m, zelf, ...(o.versie ? { versie: o.versie } : {}), bron: herk ? 'herkend' : V.some(k => m[k]) || zelf.length ? 'zelf' : '' }; this._fa.calls.push(['meta', sha, m]); return ''; },
    _bon: { paginas: [], weg: [], beelden: {}, herkend: null, importUit: null, camDicht: 0, lees: [], bewaar: [] },
    facturenBonCamera(){ setTimeout(() => onFacturenBonCamera(!!window.__testCamera), 30); },
    facturenBonCameraDone(){ this._bon.camDicht++; },
    facturenBonWis(){ this._bon.paginas = []; },
    facturenBonPagina(u){ if (!/^data:image\/jpeg;base64,/.test(u || '')) return 'Deze foto is niet te lezen'; if (this._bon.paginas.length >= 8) return "Te veel foto's voor één bonnetje"; this._bon.paginas.push(u.length); return ''; },
    facturenBonImport(){ setTimeout(() => onFacturenBonImport(this._bon.importUit || { error: '' }), 50); },
    facturenBonBeeld(token, nr){ setTimeout(() => onFacturenBonBeeld({ nr, beeld: this._bon.beelden[token] || '' }), 40); },
    facturenBonWeg(token){ this._bon.weg.push(token); },
    facturenBonLees(token, nr){ this._bon.lees.push([token, this._bon.paginas.length]); setTimeout(() => onFacturenBonGelezen({ nr, tekst: true, ...(this._bon.herkend || {}) }), 60); },
    facturenBonOntvangers(){ return JSON.stringify((this._fa.ontv || []).map(o => ({ id: o.id, naam: o.naam, bonnen: o.bonnen || 'direct', actief: o.actief !== false }))); },
    facturenBonBewaar(token, json, nr){ const g = JSON.parse(json), f = this._fa; this._bon.bewaar.push([token, g, this._bon.paginas.length]);
      setTimeout(() => {
        if (!g.winkel) { onFacturenBon({ nr, error: 'Vul de winkel of het restaurant in' }); return; }
        if (!token && !this._bon.paginas.length) { onFacturenBon({ nr, error: 'Maak eerst een foto van het bonnetje' }); return; }
        const sha = 'bon' + Math.random().toString(16).slice(2, 10) + '0'.repeat(56), som = ['btw21', 'btw9'].reduce((x, k) => x + (parseFloat(String(g[k] || '0').replace(',', '.')) || 0), 0);
        const direct = (f.ontv || []).filter(o => o.actief !== false && (o.bonnen || 'direct') === 'direct'), verzonden = {};
        direct.forEach(o => { verzonden[o.id] = { ok: true, t: Date.now(), naam: o.naam, aan: o.aan }; });
        f.dos = f.dos || {};
        f.dos[sha] = { sha, naam: 'Bon ' + g.datum + ' ' + g.winkel + '.pdf', leverancier: 'bonnetjes', leverancierNaam: g.winkel, soort: 'bon', opgehaald: Date.now(), grootte: 120000, bron: { soort: 'bon' },
          plekken: { app: { kluis: 'k' + sha.slice(0, 8), t: Date.now() } }, verzonden,
          meta: { datum: g.datum, bedrag: String(g.totaal).replace('.', ','), btw: som ? som.toFixed(2).replace('.', ',') : '', btw21: g.btw21 || '', btw9: g.btw9 || '', betaalwijze: g.betaalwijze, categorie: g.categorie, notitie: g.notitie, bron: 'zelf' } };
        if (token) this._bon.weg.push(token); else this._bon.paginas = [];
        onFacturenBon({ nr, sha, aantal: direct.length, namen: direct.map(o => o.naam), fouten: [] });
      }, 80); },
    facturenDossierOpnieuw(sha, ontv){ const s = (this._fa.dos || {})[sha]; if (!s) return 'Factuur niet gevonden in het dossier'; s.verzonden[ontv] = { ok: false, opnieuw: true, t: Date.now() }; return ''; },
    facturenDossierCsv(){ this._fa.calls.push(['csv']); setTimeout(() => onFacturenCsv(this._fa.lokaal || this._wa.info.dest ? { waar: 'de map op je telefoon (dossier.csv)' } : { error: 'Kies eerst een map op je telefoon of een backup-map' }), 150); },
    _foOpen(o){ const over = new Set(this._fa.lev.filter(l => l.soort === 'uitmail' && l.overslaan).map(l => l.id));
      return Object.values(this._fa.dos || {}).filter(s => s.leverancier === 'bonnetjes' ? (o.bonnen || 'direct') !== 'nee' && (s.verzonden[o.id] ? !s.verzonden[o.id].ok : s.opgehaald >= o.vanaf) : (o.leveranciers.includes(s.leverancier) || ((!o.leveranciers.length || (s.via && o.leveranciers.includes(s.via))) && !over.has(s.leverancier))) && (s.verzonden[o.id] ? !s.verzonden[o.id].ok : s.opgehaald >= o.vanaf)); },
    _foMist(o){ const f = this._fa; return o.via === 'smtp' ? (f.smtp && f.smtp.host ? '' : 'Stel eerst je mailserver in (Facturen → Instellingen → Koppelingen → Mailserver)') : o.via === 'gmail' ? ((f.drive || {}).rechtGmailSend ? '' : 'Geef Tools het recht om met Gmail te versturen (Facturen → Instellingen → Koppelingen → Google)') : (f.ec.url && f.ec.heeftWachtwoord ? '' : 'Koppel eerst Eigen Cloud (Facturen → Instellingen → Koppelingen)'); },
    facturenOntvangers(){ const f = this._fa;
      return JSON.stringify({ lijst: (f.ontv || []).map(o => ({ ...o, toestand: (f.otoe || {})[o.id] || {}, open: this._foOpen(o).length, volgende: o.schema === 'uit' || o.schema === 'direct' ? 0 : faVolgende(o, Date.now()), mist: this._foMist(o) })),
        kanalen: [{ id: 'email', naam: 'E-mail' }], via: [{ id: 'eigencloud', naam: 'Eigen Cloud', mist: this._foMist({ via: 'eigencloud' }), van: f.ec.adres || f.ec.gebruiker || '' }, { id: 'smtp', naam: 'Eigen mailserver (SMTP)', mist: this._foMist({ via: 'smtp' }), van: (f.smtp || {}).van || '' }, { id: 'gmail', naam: 'Gmail', mist: this._foMist({ via: 'gmail' }), van: (f.drive || {}).gebruiker || '' }],
        log: f.alog || [], bezig: !!f.obezig, voortgang: f.obezig ? 'Versturen…' : '' }); },
    facturenOntvangerBewaar(json){ const o = JSON.parse(json), f = this._fa; f.calls.push(['ontv', JSON.parse(json)]); f.ontv = f.ontv || [];
      if (!o.naam) return JSON.stringify({ error: 'Geef de ontvanger een naam (bijv. de naam van je boekhouder)' });
      const adr = s => String(s || '').split(/[,;\s]+/).filter(Boolean); const fout = adr(o.aan).concat(adr(o.cc)).find(a => !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(a));
      if (!adr(o.aan).length) return JSON.stringify({ error: 'Vul het mailadres van je accountant of boekhouder in' }); if (fout) return JSON.stringify({ error: 'Het adres klopt niet: ' + fout });
      let id = o.id; const oud = f.ontv.find(x => x.id === id);
      if (!oud) { id = o.naam.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, ''); let n = 2, b = id; while (f.ontv.some(x => x.id === id)) id = b + '-' + n++; }
      const n = { ...o, id, vanaf: o.ookOud ? 0 : oud ? oud.vanaf : Date.now() }; delete n.ookOud;
      if (oud) f.ontv[f.ontv.indexOf(oud)] = n; else f.ontv.push(n); return JSON.stringify({ id }); },
    facturenOntvangerWeg(id){ const f = this._fa; f.ontv = (f.ontv || []).filter(o => o.id !== id); return ''; },
    facturenAanleveren(id, proef){ const f = this._fa; if (f.obezig) return 'Er wordt al aangeleverd; even wachten'; const o = (f.ontv || []).find(x => x.id === id); if (!o) return 'Ontvanger niet gevonden';
      f.calls.push(['aanlever', id, !!proef]); f.obezig = true;
      setTimeout(() => { f.obezig = false; const now = Date.now(), mist = this._foMist(o), open = this._foOpen(o); f.otoe = f.otoe || {}; f.alog = f.alog || [];
        let r;
        if (mist) r = { id, naam: o.naam, ok: false, msg: mist, koppelNodig: true };
        else if (this._foFout && !proef) { r = { id, naam: o.naam, ok: false, msg: 'niet alles gelukt: ' + this._foFout }; open.forEach(s => s.verzonden[id] = { ok: false, t: now, naam: o.naam, fout: this._foFout }); }
        else if (proef) r = { id, naam: o.naam, ok: true, msg: 'Proef verstuurd naar ' + (this._foMist({ via: 'eigencloud' }) ? 'jou' : f.ec.adres || f.ec.gebruiker) };
        else if (!open.length) r = { id, naam: o.naam, ok: true, msg: 'Niets aan te leveren: alles is al verstuurd', aantal: 0 };
        else { open.forEach(s => s.verzonden[id] = { ok: true, t: now, naam: o.naam, aan: o.aan, kanaal: 'email', via: o.via }); r = { id, naam: o.naam, ok: true, aantal: open.length, msg: open.length + (open.length === 1 ? ' factuur' : ' facturen') + ' aangeleverd aan ' + o.naam }; }
        f.alog.unshift({ t: now, ontvanger: id, naam: o.naam, ok: r.ok, msg: r.msg, aantal: r.aantal || 0, proef: !!proef, auto: false, namen: r.aantal ? open.map(s => s.naam) : [] });
        if (!proef) f.otoe[id] = { lastTry: now, ok: r.ok, msg: r.msg, ...(r.ok ? { lastOk: now } : {}) };
        onFacturenAanlever(r); }, 300); return ''; },
    facturenSmtp(json){ const o = JSON.parse(json), f = this._fa; if (!o.host && !o.van) { f.smtp = null; return ''; }
      if (!/^[A-Za-z0-9.-]+$/.test(o.host || '')) return 'Vul de naam van de mailserver in, bijv. smtp.voorbeeld.nl'; if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(o.van || '')) return 'Vul je eigen mailadres in (de afzender)';
      f.smtp = { host: o.host, poort: o.poort, beveiliging: o.beveiliging, gebruiker: o.gebruiker, van: o.van, naam: o.naam, heeftWachtwoord: (f.smtp || {}).heeftWachtwoord || !!o.wachtwoord }; return ''; },
    facturenSmtpTest(){ setTimeout(() => onFacturenSmtpTest((this._fa.smtp || {}).heeftWachtwoord ? { ok: true } : { error: 'Inloggen bij de mailserver lukt niet: controleer gebruikersnaam en wachtwoord' }), 150); },
    facturenEcTest(){ setTimeout(() => onFacturenEcTest(this._fa.ec.heeftWachtwoord ? { ok: true } : { error: 'Koppel eerst Eigen Cloud (bovenaan in Facturen)' }), 200); },
    /* Spotify-backup (nagebootst) */
    _sp: { linked: false, clientId: '', user: '', auto: 'day', lastAt: 0, versions: [], log: '' },
    spotifyState(){ const s = this._sp; const own = (this._spNow || []).filter(p => p.own); return JSON.stringify({ libRelink: !!this._spRelink, linked: s.linked, clientId: s.clientId, user: s.user, auto: s.auto, busy: !!s.busy, progress: s.busy ? 'Playlist 1 van 3: Roadtrip' : '',
      lastAt: s.lastAt, lastFailAt: s.lastFailAt || 0, lastMsg: s.lastMsg || '', own: own.length, followed: (this._spNow || []).length - own.length, tracks: own.reduce((a, p) => a + p.n, 0), versions: s.versions.length, hasBackup: !!this._spNow, folder: true, folderErr: s.folderErr || '' }); },
    spotifyLink(id){ this._sp.clientId = id; setTimeout(() => { this._sp.linked = true; this._sp.user = 'Rene'; onSpotifyLinked({ name: 'Rene' }); }, 200); return ''; },
    spotifyUnlink(){ this._sp.linked = false; }, spotifyAuto(m){ this._sp.auto = m; },
    _spPodcastShows: [{id:'AAAAAAAAAAAAAAAAAAAAAA',title:'Nieuws van Vandaag',author:'Omroep X'},{id:'BBBBBBBBBBBBBBBBBBBBBB',title:'Tech in 20 minuten',author:'Rene & Co'}],
    spotifyPodcastShows(backup,request){this._spPodcastSource=backup?'backup':'live';setTimeout(()=>onSpotifyPodcasts(!backup&&!this._sp.linked?{request,error:'Koppel Spotify om je gevolgde podcasts op te halen',relink:true}:this._spPodcastError?{request,error:this._spPodcastError}:{request,shows:this._spPodcastShows,source:backup?'backup':'live',at:Date.now()- (backup?864e5:0)}),80);},
    spotifyPodcastSearch(id,q,request){this._pc.calls.push(['spotify-search',id,q,Date.now()]);setTimeout(()=>onSpotifyPodcastSearch(this._spPodcastSearchError?{id,request,error:this._spPodcastSearchError}:{id,request,results:this._spPodcastResults&&Object.prototype.hasOwnProperty.call(this._spPodcastResults,id)?this._spPodcastResults[id]:this._pc.top.filter(p=>p.title.toLowerCase().includes(q.toLowerCase()))}),this._spPodcastSearchDelay||100);},
    spotifyBackup(plain){ this._spPlain = plain; this._sp.busy = true; setTimeout(() => { this._sp.busy = false; const first = !this._spNow;
      this._spNow = [{ id: 'p1', name: 'Roadtrip', snap: 's2', own: true, n: 3, url: 'https://open.spotify.com/playlist/p1' }, { id: 'p2', name: 'Avondeten', snap: 't1', own: true, n: 2, coll: true }, { id: 'f1', name: 'Top 50 NL', own: false, n: 50, owner: 'Spotify', url: 'https://open.spotify.com/playlist/f1' }];
      this._sp.lastAt = Date.now(); this._sp.log = 'vandaag\n  Roadtrip: +1 (Radar Love – Golden Earring)\n'; onSpotifyDone({ own: 2, followed: 1, tracks: 5, changed: true, lines: first ? ['Nieuw: Roadtrip (3)'] : [], folder: 'ok' }); }, 300); },
    spotifyPlaylists(){ return JSON.stringify(this._spNow || []); },
    spotifyGone(){ return JSON.stringify(this._spNow ? [{ id: 'g1', name: 'Oude zomer', snap: 'g', own: true, n: 4, t: Date.now() - 864e6 }] : []); },
    spotifyVersions(id){ return JSON.stringify(id === 'p1' ? [{ t: Date.now(), snap: 's2', n: 3, name: 'Roadtrip', plus: 1, min: 0, ok: true }, { t: Date.now() - 864e5, snap: 's1', n: 2, name: 'Roadtrip', ok: true }] : [{ t: Date.now(), snap: 'x', n: 2, name: 'x', ok: true }]); },
    spotifyTracks(id, snap){ return JSON.stringify({ total: 2, items: [{ u: 'spotify:track:a', n: 'Radar Love', a: 'Golden Earring' }, { u: 'spotify:local:x', n: 'Eigen opname', a: '', l: true }] }); },
    spotifyRestore(id, snap, mode){ this._spRestored = [id, snap, mode]; setTimeout(() => onSpotifyRestored({ id: 'new1', added: 1, skipped: 1, name: 'Roadtrip', url: 'https://open.spotify.com/playlist/new1' }), 100); },
    // Locatie kiezen
    _lc: { on: false, allowed: false, dev: false, perm: true, jitter: true, places: [], recent: [], name: '', lat: null, lng: null },
    locState(){ const l = this._lc; const o = Object.assign({}, l); if (l.lat == null) { delete o.lat; delete o.lng; } return JSON.stringify(o); },
    locStart(lat, lng, name){ const l = this._lc; if (!l.perm) return 'perm'; if (!l.allowed) return 'mock'; Object.assign(l, { on: true, lat, lng, name: name || '' }); l.recent = [{ lat, lng, name: name || '' }].concat(l.recent.filter(p => p.lat !== lat || p.lng !== lng)).slice(0, 8); setTimeout(() => onLocChanged(), 50); return ''; },
    locStop(){ this._lc.on = false; setTimeout(() => onLocChanged(), 50); }, locJitter(on){ this._lc.jitter = on; },
    locSave(n, lat, lng){ if (!String(n || '').trim()) return 'Geef de plek een naam'; this._lc.places.push({ name: n.trim(), lat, lng }); return ''; }, locDelete(i){ this._lc.places.splice(i, 1); },
    locDevSettings(){ this._lc.dev = true; this._lc.allowed = true; }, locAboutPhone(){ this._lc.dev = true; },
    locSearch(q){ setTimeout(() => onLocSearch(/nergens/.test(q) ? { q, results: [] } : { q, results: [{ name: 'Coolsingel 40, 3011 AD Rotterdam', lat: 51.9225, lng: 4.4792 }, { name: 'Coolsingel, Rotterdam', lat: 51.9205, lng: 4.4782 }] }), 80); },
    // VPN
    _vp: { tun: [], on: false, status: 'off', id: '', active: '', auto: { wifi: false, home: true, mobile: false, trusted: [] }, ssid: 'Thuisnetwerk', consent: false, rx: 0, tx: 0, err: '' },
    vpnState(){ const v = this._vp; return JSON.stringify({ on: v.on, status: v.status, id: v.on ? v.id : '', name: v.on ? (v.tun.find(t => t.id === v.id) || {}).name : '', error: v.err, since: Date.now(), reason: v.on ? 'app' : '', active: v.active || (v.tun[0] || {}).id || '', consent: v.consent, rx: v.rx, tx: v.tx, handshake: v.on && v.status === 'connected' ? Date.now() - 4000 : 0, endpoint: v.on ? '203.0.113.5:51820' : '', activeId: v.on ? (v.via || v.id) : undefined, activeName: v.on ? (v.tun.find(t => t.id === (v.via || v.id)) || {}).name : undefined, kind: v.on ? ((v.tun.find(t => t.id === (v.via || v.id)) || {}).type === 'ovpn' ? 'OpenVPN' : 'WireGuard') : undefined, alwaysOn: v.on ? false : undefined, lockdown: false, auto: v.auto, ssid: v.ssid, wifi: true, locOk: true, bgLocOk: !!this._vpBg }); },
    vpnTunnels(){ return JSON.stringify(this._vp.tun.map(t => { const c = Object.assign({}, t); delete c.conf; delete c.pass; return c; })); },
    vpnConfig(id){ const t = this._vp.tun.find(x => x.id === id); return JSON.stringify(t ? { text: t.conf, user: t.user || '', hasPass: !!t.pass } : { error: 'Deze tunnel bestaat niet meer' }); },
    vpnSetFallback(id, j){ const t = this._vp.tun.find(x => x.id === id); if (t) t.fallback = JSON.parse(j).filter(x => x !== id); },
    vpnCheck(text){
      if (/^\s*client\b/m.test(text)) {
        const rm = /^\s*remote\s+(\S+)\s*(\d*)\s*(\S*)/m.exec(text); if (!rm) return JSON.stringify({ error: "Er staat geen 'remote' (server) in" });
        if (!/<ca>/.test(text)) return JSON.stringify({ error: 'Het CA-certificaat (<ca>) ontbreekt; zonder kan de server niet gecontroleerd worden' });
        const tcp = /tcp/.test(rm[3] || '') || /^proto tcp/m.test(text), port = rm[2] || '1194';
        return JSON.stringify({ ok: true, summary: { type: 'ovpn', endpoint: rm[1] + ':' + port, summary: rm[1] + ':' + port + (tcp ? ' TCP' : ' UDP'), auth: /auth-user-pass/.test(text), tcp, warnings: [], addr: [], dns: [], allowed: [] } });
      }
      if (!/\[Interface\]/i.test(text)) return JSON.stringify({ error: 'PrivateKey ontbreekt bij [Interface]' });
      if (!/PrivateKey\s*=\s*\S{43}=/.test(text)) return JSON.stringify({ error: 'PrivateKey is geen geldige sleutel' });
      const ep = /Endpoint\s*=\s*(\S+:\d+)/.exec(text); if (!ep) return JSON.stringify({ error: 'Endpoint (adres van de server) ontbreekt' });
      if (!/PublicKey\s*=\s*\S{43}=/.test(text)) return JSON.stringify({ error: 'PublicKey ontbreekt' });
      const al = (/AllowedIPs\s*=\s*(.+)/.exec(text) || [, ''])[1].split(',').map(x => x.trim()).filter(Boolean), dns = (/DNS\s*=\s*(.+)/.exec(text) || [, ''])[1].split(',').map(x => x.trim()).filter(Boolean);
      return JSON.stringify({ ok: true, summary: { endpoint: ep[1], full: al.some(x => /\/0$/.test(x)), allowed: al, dns: dns, addr: ['10.0.0.2/32'], pub: 'cHViLWtleS1tb2NrLWFhYWFhYWFhYWFhYWFhYWFhYWE=' } });
    },
    vpnSave(id, name, text, user, pass){
      const c = JSON.parse(this.vpnCheck(text)); if (c.error) return JSON.stringify(c);
      const v = this._vp, nid = id || 't' + (v.tun.length + 1), prev = v.tun.find(x => x.id === nid) || {};
      if (c.summary.auth && !(user || prev.user) ) return JSON.stringify({ error: 'Vul je gebruikersnaam en wachtwoord van de VPN in' });
      if (c.summary.auth && !(pass || prev.pass)) return JSON.stringify({ error: 'Vul je gebruikersnaam en wachtwoord van de VPN in' });
      const t = Object.assign({ id: nid, name: name || c.summary.endpoint.split(':')[0], conf: text, type: c.summary.type || 'wg', fallback: prev.fallback || [] }, c.summary);
      if (c.summary.auth) { t.user = user || prev.user; t.pass = pass || prev.pass; }
      const i = v.tun.findIndex(x => x.id === nid); if (i >= 0) v.tun[i] = t; else { if (id) return JSON.stringify({ error: 'Deze tunnel bestaat niet meer' }); v.tun.push(t); }
      if (!v.active) v.active = nid; this._vpSaved = text; return JSON.stringify({ id: nid, restart: false });
    },
    vpnDelete(id){ const v = this._vp; v.tun = v.tun.filter(t => t.id !== id); if (v.id === id) { v.on = false; v.status = 'off'; } if (v.active === id) v.active = (v.tun[0] || {}).id || ''; },
    vpnSetActive(id){ this._vp.active = id; },
    vpnNewKey(){ return JSON.stringify({ priv: 'cHJpdi1rZXktbW9jay1hYWFhYWFhYWFhYWFhYWFhYWE=', pub: 'cHViLWtleS1tb2NrLWFhYWFhYWFhYWFhYWFhYWFhYWE=' }); },
    vpnPubOf(p){ return /^\S{43}=$/.test(p) ? 'cHViLWtleS1tb2NrLWFhYWFhYWFhYWFhYWFhYWFhYWE=' : ''; },
    vpnStart(id){ const v = this._vp; if (!v.tun.length) return 'Stel eerst een tunnel in'; v.via = this._vpBlocked && (v.tun.find(x => x.id === (id || v.active)) || {}).fallback ? (v.tun.find(x => x.id === (id || v.active)).fallback[0] || '') : '';
      if (!v.consent) { v.consent = true; setTimeout(() => { this.vpnStart(id); onVpnChanged(''); }, 300); return 'consent'; }
      v.on = true; v.id = id || v.active; v.status = 'connecting'; setTimeout(() => { v.status = 'connected'; v.rx = 123456; v.tx = 45678; }, 300); return ''; },
    vpnStop(){ const v = this._vp; v.on = false; v.status = 'off'; },
    vpnAuto(j){ this._vp.auto = JSON.parse(j); },
    vpnTrustCurrent(){ const a = this._vp.auto; if (!a.trusted.includes(this._vp.ssid)) a.trusted.push(this._vp.ssid); return this._vp.ssid; },
    vpnSystemSettings(){ this._vpSys = true; }, vpnAddTile(){ setTimeout(() => onVpnTile('2'), 50); return ''; }, vpnPinToggle(){ this._pinned = 'vpn-toggle'; return ''; },
    vpnPickFile(){ setTimeout(() => onVpnImported({ name: 'mullvad-nl', text: '[Interface]\nPrivateKey = cHJpdi1rZXktbW9jay1hYWFhYWFhYWFhYWFhYWFhYWE=\nAddress = 10.64.1.2/32\nDNS = 10.64.0.1\n\n[Peer]\nPublicKey = c2VydmVyLWtleS1tb2NrLWFhYWFhYWFhYWFhYWFhYWE=\nAllowedIPs = 0.0.0.0/0, ::/0\nEndpoint = nl-ams-wg-001.relays.mullvad.net:51820\n' }), 50); },
    vpnPickImage(){ setTimeout(() => onVpnImage({ error: 'Afbeelding niet te lezen' }), 50); },
    vpnCamera(){ setTimeout(() => onVpnCamera(false), 50); }, vpnCameraDone(){}, vpnCopy(t){ this._copied = t; },
    spotifyLib(){ if (!this._spNow) return JSON.stringify({ kinds: [], relink: !!this._spRelink });
      return JSON.stringify({ relink: !!this._spRelink, kinds: [{ kind: 'tracks', name: 'Nummers die je leuk vindt', n: 812, gone: 2, restore: true }, { kind: 'artists', name: 'Artiesten die je volgt', n: 64, gone: 0, restore: true },
        { kind: 'albums', name: 'Bewaarde albums', n: 31, gone: 0, restore: true }, { kind: 'shows', name: 'Podcasts die je volgt', n: 9, gone: 0, restore: true }, { kind: 'episodes', name: 'Bewaarde afleveringen', n: 0, gone: 0, restore: true },
        { kind: 'audiobooks', name: 'Luisterboeken', n: -1, gone: 0, restore: true }, { kind: 'top-artists-short', name: 'Top-artiesten (4 weken)', n: 50, gone: 0, restore: false }, { kind: 'recent', name: 'Laatst geluisterd', n: 150, gone: 0, restore: false }] }); },
    spotifyLibList(kind, gone){ return JSON.stringify(gone ? { total: 2, items: [{ u: 'spotify:track:x1', n: 'Radar Love', a: 'Golden Earring' }, { u: 'spotify:track:x2', n: 'Ik wil je', a: 'De Kast' }] } : { total: 2, items: [{ u: 'spotify:track:y', n: 'Zoutelande', a: 'BLØF', p: '2026-10-13T08:00:00Z' }, { u: 'spotify:artist:z', n: 'Racoon', a: '' }] }); },
    spotifyLibRestore(kind, mode){ this._spLibRestored = [kind, mode]; setTimeout(() => onSpotifyLibRestored({ kind, name: 'Nummers die je leuk vindt', done: mode === 'gone' ? 2 : 812, skipped: 0 }), 100); },
    spotifyLog(){ return this._sp.log; }, spotifyImport(){ setTimeout(() => onSpotifyImported({ count: 3 }), 100); }, spotifyCopyRedirect(){ this._spCopied = true; },
    radioShiftTo(b){ const st = this._rd.st; if (st.shift) st.shift.behind = Math.max(6, b); this._shiftTo = b; },
    _mu:{token:'',st:{state:'idle'},hist:[],used:0,mic:false},
    musicHasMic(){ return this._mu.mic; }, musicRequestMic(){ this._mu.mic=true; setTimeout(()=>onMusicChanged(),100); },
    musicSetToken(t){ this._mu.token=t; }, musicTokenHint(){ return this._mu.token?'abc…xyz':''; },
    _muRun(src){ const m=this._mu; m.st={state:src?'sending':'recording',at:Date.now()}; setTimeout(()=>{ if(m.st.state==='idle') return; m.st={state:'sending',at:Date.now()}; setTimeout(()=>{ if(m.st.state==='idle') return; m.used++;
      const r={t:Date.now(),source:src||'mic',title:'Bohemian Rhapsody',artist:'Queen',album:'A Night at the Opera',date:'1975-10-31',art:'',spotify:'https://open.spotify.com/track/x',apple:'',link:'https://lis.tn/x'}; m.hist.unshift(r); m.st={state:'done',at:Date.now(),result:r}; },500); },700); return ''; },
    musicStart(){ if(!this._mu.token) return 'Vul eerst je AudD-sleutel in'; return this._muRun(null); },
    musicStartRadio(){ if(this._rd.st.status!=='playing') return 'Er speelt geen radio'; if(!this._mu.token) return 'Vul eerst je AudD-sleutel in'; return this._muRun('radio:'+this._rd.st.station.name); },
    musicCancel(){ this._mu.st={state:'idle',at:Date.now()}; },
    musicState(){ const m=this._mu; return JSON.stringify(Object.assign({used:m.used,hasToken:!!m.token},m.st)); },
    musicHistory(){ return JSON.stringify(this._mu.hist); }, musicDelete(t){ this._mu.hist=this._mu.hist.filter(r=>String(r.t)!==t); },
    shortcutPin(t,l){ return ''; },
    soloTool(){ return window.__testSolo || ''; }, soloList(){ return JSON.stringify(this._solo || []); },
    // Toepassingen (Modules): welke uit staan; _modulesUit zetten de tests zelf
    modulesStaat(){ return JSON.stringify({ uit: [...(this._modulesUit || [])].sort(), kan: true }); },
    modulesZet(id, aan){ if (!/^[a-z][a-z0-9]{0,31}$/.test(String(id))) return this.modulesStaat(); const s = new Set(this._modulesUit || []); if (aan) s.delete(id); else s.add(id); this._modulesUit = [...s]; return this.modulesStaat(); },
    soloSet(t, on){ const s = new Set(this._solo || []); if (on) s.add(t); else s.delete(t); this._solo = [...s]; },
    soloPin(t, l, c, g){ this._soloPinned = [t, l, c, g]; return (this._solo || []).includes(t) ? '' : 'Zet deze losse app eerst aan bij Instellingen'; }, shortcutPinStation(j){ return ''; }, shortcutsDynamic(j){ this._dyn=j; },
    shortcutPinPodcast(j){ this._pinned='pod|'+JSON.parse(j).feed; return ''; }, shortcutPinPlayer(){ this._pinned='player'; return ''; },
    _st:{lock:false,timeout:60000,crashes:0},
    settingsInfo(){ const t=this._st; return JSON.stringify({dest:this._wa.info.dest,destName:'USB-stick',audd:this._mu.token?'abc…xyz':'',crashes:t.crashes,lock:JSON.parse(this.lockState()),
      perms:[{id:'phone',name:'Bellen',used:'Auto redial',ok:true},{id:'mic',name:'Microfoon',used:'Muziek herkennen',ok:this._mu.mic},{id:'camera',name:'Camera',used:'QR-code scannen (VPN), foto van een rekening (Betalen), foto bij ontgrendelen (Gebruik)',ok:!this._gb||this._gb.camera!==false},{id:'files',name:'Alle bestanden',used:'WhatsApp-backup, Gesprekken',ok:false}]}); },
    permRequest(id){ if(id==='mic') { this._mu.mic=true; if (this._sl) this._sl.mic = true; } if (id==='notif' && this._sl) this._sl.notif = true; if (id==='notif' && this._ci) this._ci.notifOk = true; if (id==='calendar' && this._ci) this._ci.calOk = true; if (id==='camera' && this._gb) this._gb.camera = true; if (id==='agendasync') { const a = this._agInit(); a.perm = true; a.schrijf = true; } const ap = { contacts: 'contacts', contactsread: 'contacts', calllog: 'calls', sms: 'sms' }; if (ap[id] && this._ai) this._ai.perm[ap[id]] = true; (this._permAsked = this._permAsked || []).push(id); setTimeout(()=>onSettingsChanged(''),100); },
    crashShare(){ toast('(delen foutrapport)'); }, notesVersion(){ return this._nv || 1; }, historyStamp(){ return [this._historyRows.length, this._historyEnabled, this._historyAllowed].join(':'); }, overnight(){ return this._seen ? '{}' : JSON.stringify({since: Date.now() - 8 * 36e5, backup: {t: Date.now() - 4 * 36e5, failed: 0}, missed: [{who: 'Tandarts', t: Date.now() - 2 * 36e5}], auto: [{t: Date.now() - 36e5, name: 'Parkeren', what: 'Gestart vanuit de melding'}]}); }, overnightSeen(){ this._seen = true; },
    backupCheckLast(){ return this._chk || '{}'; }, backupCheckRun(){ this._chk = JSON.stringify({t: Date.now(), ok: true, items: [{what: 'Backup-map', ok: true, msg: 'Backup'}, {what: 'Proef-terugzetten', ok: true, msg: '✓ Notities leesbaar (12).'}], summary: 'ok'}); setTimeout(() => onBackupCheck(JSON.parse(this._chk)), 50); },
    webStoreSave(j){ this._webStore = j; }, webStorePending(){ return ''; },
    _idc:{count:0,revision:'',secure:false,saved:null,cleared:0},
    _sa:{idkopie:false,stamgegevens:false,bank:false},
    schermNu(naam){this._scherm=naam;},
    schermafdruk(){return JSON.stringify(this._sa);},
    schermafdrukZet(soort,aan){if(!(soort in this._sa))return false;this._sa[soort]=!!aan;return true;},
    idCopySecure(on,session){this._idc.secure=on;this._idc.session=session;},
    idCopyClear(){this._idc.count=0;this._idc.revision='';this._idc.cleared++;},
    idCopyPick(){const s=this._idc,session=s.session;s.count+=window.__testIdPages||2;s.revision='id-'+Date.now();setTimeout(()=>onIdCopyPicked({session,revision:s.revision,pages:s.count}),30);},
    idCopyTakeMaster(){const s=this._idc,session=s.session,n=this._idcMaster||0;this._idcMaster=0;setTimeout(()=>{if(!n){onIdCopyPicked({session,error:"De foto's uit Stamgegevens zijn niet meer beschikbaar; probeer opnieuw"});return;}s.count+=n;s.revision='id-'+Date.now();s.master=true;onIdCopyPicked({session,revision:s.revision,pages:s.count,master:true});},30);},
    idCopyPreviewBewerkt(revision,page,turn,ops,volg,bron){const session=this._idc.session;const basis=this._idcBeeld(page,turn);this._idc.bewerkt=(this._idc.bewerkt||[]).concat([{page,turn,ops,bron:!!bron}]);
      const klaar=c=>setTimeout(()=>onIdCopyPreview({session,revision,page,turn,volg,bron:!!bron,w:c.width,h:c.height,image:c.toDataURL('image/jpeg')}),30);
      if(!bron&&ops&&this._idc.fout){setTimeout(()=>onIdCopyPreview({session,revision,page,turn,volg,bron:false,error:this._idc.fout}),30);return;}
      if(!bron&&ops)fbRender(basis,JSON.parse(ops),1200).then(klaar,()=>setTimeout(()=>onIdCopyPreview({session,revision,page,turn,volg,bron:false,error:'Ongeldige bewerking'}),30));else klaar(basis);},
    _idcBeeld(page,turn){if(this._idc.scene)return this._idc.scene(page,turn);const c=document.createElement('canvas');c.width=turn%2?400:640;c.height=turn%2?640:400;const x=c.getContext('2d');x.fillStyle='#f9eebf';x.fillRect(0,0,c.width,c.height);x.fillStyle='#122633';x.font='30px sans-serif';x.fillText('Testdocument '+(page+1),30,70);x.fillText('123456789',70,180);return c;},
    // Velden herkennen: standaard een burgerservicenummer en de strook; een test zet _idc.velden (lijst of functie per pagina) en _idc.soort
    idCopyHerken(revision,page,turn,ops,volg){const s=this._idc,session=s.session;s.herkend=(s.herkend||[]).concat([{page,turn,ops}]);
      const v=typeof s.velden==='function'?s.velden(page,turn):s.velden||[{veld:'bsn',x:.4,y:.6,w:.2,h:.06},{veld:'strook',x:0,y:.8,w:1,h:.2}];
      setTimeout(()=>onIdCopyHerkend(s.herkenFout?{session,revision,page,turn,volg,error:s.herkenFout}:Object.assign({session,revision,page,turn,volg,velden:v,soort:s.soort||'',gelezen:true,tel:{woorden:24,regels:7,strookregels:2,strooktekens:44,opschrift:1,cijferwoorden:2,woordhoogte:21,gezichten:1,ms:1800,breed:1200,hoog:800},verslag:s.verslag||{strook:{gevonden:true,formaat:'TD3',controle:4,bruikbaar:true,kwart:0,vlak:[.03,.82,.94,.12]},gezicht:{aantal:1,kwart:0},stand:{kwart:0,bron:'beide'},soort:{waarde:'paspoort',bron:'strook'},vorm:'pagina',zijde:'front',ms:{strook:600,gezicht:200,tekst:1800}}},typeof s.draai==='function'&&s.draai(page,turn)&&!(s.draaiGemeld=s.draaiGemeld||{})[page]&&(s.draaiGemeld[page]=true)?{draai:s.draai(page,turn),velden:[],gelezen:false}:{},s.pagina?{pagina:typeof s.pagina==='function'?s.pagina(page,turn):s.pagina}:{})),40);},
    idCopyWeg(revision,page){const s=this._idc;if(revision!==s.revision||page<0||page>=s.count||s.count<2)return JSON.stringify({error:'Ongeldige pagina'});s.count--;s.revision='id-'+Date.now()+'-w';(s.weg=s.weg||[]).push(page);return JSON.stringify({revision:s.revision,pages:s.count});},
    idCopySave(revision,plan){const session=this._idc.session;this._idc.saved=JSON.parse(plan);setTimeout(()=>{this._pdf.outs=this._pdf.outs.filter(o=>o.name!=='ID-kopie afgeschermd.pdf');this._pdf.outs.unshift({name:'ID-kopie afgeschermd.pdf',size:120000});onIdCopySaved({session,revision,name:'ID-kopie afgeschermd.pdf'});},30);},
    notifMute(on){ this._notifMuted = !!on; },
    notifState(){ return JSON.stringify({muted: !!this._notifMuted, allowed: !this._notifOff, perm: !this._notifOff, kinds: [{id: 'reminders', name: 'Herinneringen', desc: 'Herinneringen die je bij een notitie zet', on: true, level: 4}, {id: 'radio', name: 'Radio', desc: 'Bediening van de radio', on: false, level: 0}]}); },
    notifOpen(id){ this._notifOpen = id; }, notifAsk(){ this._notifOff = false; this._notifAsk = true; },
    uiReady(){ this._uiReady = true; }, crashCopy(){ this._copied = true; toast('Foutrapport gekopieerd'); }, freshInstall(){ return true; }, crashClear(){ this._st.crashes=0; }, _stat: { on: true, repo: '', token: false, since: Date.now() - 3 * 864e5, lastSent: 0, lastResult: '', tags: { BACKUP: 2, PODCAST: 1 }, sent: 0 },
    _diag: { items: [], auto: false, sent: [], n: 0 },
    diagnoseStaat(){ const d = this._diag, s = this._stat; return JSON.stringify({ items: d.items.map(i => ({ id: i.id, tool: i.tool, titel: i.titel, tijd: i.tijd, tekens: this._diagInhoud(i).length, verstuurd: i.verstuurd || 0, dicht: this._diagDicht(i.id) })), auto: d.auto, kan: true, repo: s.repo, klaar: !!(s.repo && s.token), verstuurd: d.sent }); },
    _diagInhoud(i){ return 'Diagnose Tools test\nTool: ' + i.tool + '\nWat: ' + i.titel + '\n\n' + i.tekst; },
    /* Zoals Diagnose.dicht: de tool van het stuk staat op slot (Extra ontgrendelen) en het is niet net vrijgegeven */
    _diagDicht(id){ const i = this._diag.items.find(x => x.id === id); if (!i) return false; const st = JSON.parse(this.toolSlotState()); return st.secure && st.aan.includes(i.tool) && this._diag.vrij !== id; },
    diagnoseVrij(id){ const i = this._diag.items.find(x => x.id === id); if (!i) return false; const st = JSON.parse(this.toolSlotState()); if (st.secure && st.aan.includes(i.tool) && !this._tsNeem(i.tool)) return false; this._diag.vrij = id; return true; },
    diagnoseTekst(id){ const i = this._diag.items.find(x => x.id === id); return i && !this._diagDicht(id) ? this._diagInhoud(i) : ''; },
    _bezig: { loopt: [], klaar: [] }, // scherm Bezig: tests zetten hier {soort, sinds[, klaar]}
    doorwerken(){ return JSON.stringify({ nu: Date.now(), loopt: this._bezig.loopt, klaar: this._bezig.klaar }); },
    diagnoseLeg(tool, titel, tekst){ if (!this._fout.diagLeg) return; const d = this._diag, id = 'd' + (++d.n); d.items.unshift({ id, tool: String(tool), titel: String(titel), tekst: String(tekst), tijd: Date.now() }); d.items.length = Math.min(d.items.length, 12); if (d.auto && this._stat.repo && this._stat.token) this._diagWeg(id); },
    _diagWeg(id){ const d = this._diag, i = d.items.find(x => x.id === id); if (!i || i.verstuurd) return; i.verstuurd = Date.now(); d.sent.unshift({ t: i.verstuurd, tool: i.tool, n: this.diagnoseTekst(id).length }); },
    diagnoseWis(){ this._diag.items = []; },
    diagnoseAuto(on){ this._diag.auto = !!on; },
    diagnoseKopieer(id){ if (!this._diagDicht(id)) this._diag.gekopieerd = id; },
    _melding: { n: 0, klaar: {}, lijst: [], laatst: null },
    meldingStaat(){ const s = this._stat; return JSON.stringify({ klaar: !!(s.repo && s.token), kan: true, repo: s.repo, lijst: this._melding.lijst }); },
    meldingMaak(json){ const m = this._melding, inn = JSON.parse(json), code = 'M-' + 'ABCDE'.slice(0, 4) + (++m.n); m.laatst = inn;
      const sk = { idee: 'Idee of suggestie', verbetering: 'Wat beter kan', uitbreiding: 'Wat erbij moet' }[inn.soort], tekst = 'Melding ' + code + '\nSoort: ' + (sk ? inn.soort : 'probleem') + '\n\n' + (sk || 'Wat er misgaat') + ' (Rene):\n' + inn.tekst + '\n\nTool: ' + inn.tool + '\nScherm: ' + inn.scherm + '\nWeg ernaartoe: ' + (inn.spoor || []).join(' → ') + (inn.tabs && inn.tabs.length ? '\nTabbladen: ' + inn.tabs.join(', ') : '')
        + (inn.gegevens ? '\n\n== Gegevens van de tool (alleen kenmerken) ==\n' + (inn.item ? 'Gaat over: ' + inn.item.soort + ' ' + (inn.item.soort === 'factuur' ? 'Fa1b2c3' : 'L4d5e6f') + '\n' : '') + 'Leveranciers: L4d5e6f soort=uitmail facturen=3\n' : '') + (inn.logboek ? '\n== Foutlogboek ==\n' : '');
      m.klaar[code] = tekst; m.soort = Object.assign(m.soort || {}, { [code]: sk ? inn.soort : 'probleem' }); setTimeout(() => window.onMeldingKlaar(JSON.stringify({ code, tekst, vraag: inn.vraag })), 30); },
    meldingStuur(code, tool, kort){ const s = this._stat, m = this._melding; setTimeout(() => { if (!(s.repo && s.token)) { window.onMeldingVerstuurd(JSON.stringify({ code, fout: 'Stel eerst de repository en de sleutel in' })); return; } if (!m.klaar[code]) { window.onMeldingVerstuurd(JSON.stringify({ code, fout: 'Deze melding is er niet meer' })); return; } m.verstuurd = m.klaar[code]; delete m.klaar[code]; const nr = m.issueFout ? 0 : (m.issues = (m.issues || 0) + 1); m.lijst.unshift(Object.assign({ code, t: Date.now(), tool, kort: String(kort).slice(0, 80), soort: (m.soort || {})[code] || 'probleem' }, nr ? { issue: nr } : {})); this._diag.sent.unshift({ t: Date.now(), tool: 'melding', n: m.verstuurd.length }); window.onMeldingVerstuurd(JSON.stringify(Object.assign({ code, fout: '' }, nr ? { issue: nr } : { issueFout: m.issueFout }))); }, 30); },
    /* Zoals MeldingIssue.lees: _melding.standen = {nr: {stand, versie}} (Claude zet de labels) */
    meldingStand(){ const m = this._melding; m.standGevraagd = (m.standGevraagd || 0) + 1; setTimeout(() => window.onMeldingStand(JSON.stringify(m.standFout ? { fout: m.standFout } : { standen: m.standen || {}, repo: this._stat.repo })), 30); },
    meldingKopieer(code){ this._melding.gekopieerd = this._melding.klaar[code] || ''; },
    meldingVergeet(code){ delete this._melding.klaar[code]; },
    meldingKenmerk(soort, id){ return soort === 'leverancier' ? 'L' + ('000000' + (Math.abs([...String(id)].reduce((h, c) => (h * 31 + c.charCodeAt(0)) | 0, 7)) % 0xffffff).toString(16)).slice(-6) : soort === 'factuur' ? 'Fa1b2c3' : ''; },
    diagnoseStuur(id){ const s = this._stat; setTimeout(() => { if (this._diagDicht(id)) { window.onDiagnose('Ontgrendel eerst de tool van deze diagnose'); return; } if (!(s.repo && s.token)) { window.onDiagnose('Stel eerst de repository en de sleutel in'); return; } this._diagWeg(id); window.onDiagnose(''); }, 30); },
    _log: { aan: true, laatst: 0, resultaat: '', voorbeeld: 'Logboek Tools test\n\n2026-11-24 10:00:00 [JS] vtest (1)\nfout @x.js:1\n\n', verstuurd: 0 },
    logboekStaat(){ const l = this._log, s = this._stat; return JSON.stringify({ aan: l.aan, klaar: !!(s.repo && s.token), kan: true, laatst: l.laatst, resultaat: l.resultaat }); },
    logboekAan(on){ this._log.aan = !!on; },
    logboekVoorbeeld(){ return this._log.voorbeeld; },
    logboekNu(){ const l = this._log, s = this._stat; setTimeout(() => { if (!(s.repo && s.token)) { window.onLogboek('Stel eerst de repository en de sleutel in'); return; } if (!l.voorbeeld) { window.onLogboek('Niets nieuws om te versturen'); return; } l.verstuurd++; l.laatst = Date.now(); l.resultaat = 'ok'; this._diag.sent.unshift({ t: l.laatst, tool: 'logboek', n: l.voorbeeld.length }); l.voorbeeld = ''; window.onLogboek(''); }, 30); },
    /* Keuzes van Foutrapport en statistieken (FoutInstellingen): alleen bekende waarden, zoals Java */
    _fout: { elke: 7, wifi: false, tempo: 'snel', diagLeg: true, diagBewaar: 60, getest: 0 },
    foutInstellingen(){ return JSON.stringify(this._fout); },
    foutZet(k, v){ const ok = { elke: ['1', '7', '30'], wifi: ['true', 'false'], tempo: ['snel', 'uur', 'dag'], diagLeg: ['true', 'false'], diagBewaar: ['15', '60', '240'] }[k];
      if (!ok || !ok.includes(String(v))) return 'Onbekende keuze'; const f = this._fout; f[k] = k === 'elke' || k === 'diagBewaar' ? +v : k === 'wifi' || k === 'diagLeg' ? v === 'true' : String(v);
      if (k === 'diagLeg' && v === 'false') this._diag.items = []; return ''; },
    statTest(){ const s = this._stat, f = this._fout; setTimeout(() => { if (!(s.repo && s.token)) { window.onStatTest('Stel eerst de repository en de sleutel in'); return; } if (s.testFout) { window.onStatTest(s.testFout); return; }
      f.getest++; this._diag.sent.unshift({ t: Date.now(), tool: 'verbinding', n: 60 }); window.onStatTest(''); }, 150); },
    statState(){ const s = this._stat; return JSON.stringify({ on: s.on, repo: s.repo, token: s.token, since: s.since, lastSent: s.lastSent, lastResult: s.lastResult }); },
    statOn(on){ this._stat.on = !!on; if (!on) this._stat.tags = {}; },
    statDest(repo, token){ const s = this._stat; if (repo !== s.repo || token) this._diag.auto = false; if (!repo && !token) { s.repo = ''; s.token = false; return ''; }
      if (!/^[A-Za-z0-9][A-Za-z0-9-]{0,38}\/[A-Za-z0-9._-]{1,100}$/.test(repo)) return 'Vul de repository in als eigenaar/naam, bijv. renevanes/renes-tools-statistiek';
      if (token && !/^github_pat_[A-Za-z0-9_]{20,250}$/.test(token)) return 'Gebruik een fine-grained sleutel (begint met github_pat_) die alleen in deze repository mag schrijven';
      if (!token && !s.token) return 'Vul ook de sleutel in';
      s.repo = repo; if (token) s.token = true; return ''; },
    statPreview(){ const s = this._stat; return JSON.stringify({ schema: 1, installatie: 'a1b2c3d4', app: VERSION_NAME, android: 36, toestel: 'Test Telefoon', achtergrondBeperkt: false, logregels: s.tags, vastlopers: [] }, null, 2); },
    statSend(){ const s = this._stat; setTimeout(() => { s.sent++; s.lastSent = Date.now(); s.lastResult = 'ok'; s.tags = {}; window.onStatSent && window.onStatSent(''); }, 50); }, crashNew(){ return false; }, logJs(m){ this._jsErr=m; },
    lockState(){ const t=this._st; return JSON.stringify({on:t.lock,locked:!!t.locked,timeout:t.timeout,secure:t.secure!==false,code:!!t.code,decoy:!!t.decoy&&!!t.code,bio:!!t.code&&!!t.codeBio&&t.secure!==false,codeBio:!!t.codeBio,wait:0}); },
    lockTryCode(c){ const t=this._st; t.tries=(t.tries||[]).concat([c]); let r; if (c===t.code) { t.locked=false; setTimeout(()=>onUnlocked(),20); r=''; } else if (t.decoy) { t.neutral=true; r='neutral'; } else r='Verkeerde code'; setTimeout(()=>onLockResult(r),30); },
    lockBio(){ this._st.bioAsked=true; },
    lockCodeSet(c, old){ this._st.code=c; setTimeout(()=>onSettingsChanged(''),50); }, lockCodeClear(old){ this._st.code=null; this._st.decoy=false; setTimeout(()=>onSettingsChanged(''),50); },
    lockDecoySet(on){ this._st.decoy=on; }, lockCodeBio(on){ this._st.codeBio=on; setTimeout(()=>onSettingsChanged(''),30); },
    lockSetCode(on, c){ if (c!==this._st.code) { setTimeout(()=>onSettingsChanged('De app-code klopt niet'),50); return; } this._st.lock=on; setTimeout(()=>onSettingsChanged(''),50); },
    lockUnlock(){ setTimeout(()=>{ this._st.locked=false; onUnlocked(); },200); },
    lockSet(on){ this._st.lock=on; setTimeout(()=>onSettingsChanged(''),100); }, lockTimeout(v){ this._st.timeout=+v; },
    /* Extra ontgrendelen per tool; _tslot.nee = de volgende vraag mislukt (tests), _tslot.vragen = wat er gevraagd is.
     * Kluis, Bankzaken en Stamgegevens staan standaard aan (ToolSlot.EIGEN); __testEigenUit zet ze uit. */
    _tslot:{aan:[...new Set(['bank','kluis','masterdata'].filter(k=>!(window.__testEigenUit||[]).includes(k)).concat(window.__testToolSlot||[]))],nee:'',vragen:[],scherm:false},
    toolSlotState(){ const s=this._tslot, los=window.__testSolo||''; /* ToolSlot.voorVenster: losse app van backup of auto met het app-slot aan */
      const aan=s.aan.concat(window.__testAppSlot&&['auto','backup'].includes(los)&&!s.aan.includes(los)?[los]:[]); return JSON.stringify({aan:aan.sort(),secure:this._st.secure!==false}); },
    _tsVraag(tool, soort, ja){ const s=this._tslot; s.vragen.push(soort+':'+tool); const fout=s.nee; s.nee=''; setTimeout(()=>{ if(!fout) ja(); onToolSlot(fout?{tool,soort,ok:false,msg:fout}:{tool,soort,ok:true}); },120); },
    toolSlotSet(tool, on, naam){ const s=this._tslot; if(!TOOLS[tool]||tool==='skin'){ setTimeout(()=>onToolSlot({tool,soort:on?'aan':'uit',ok:false,msg:'Onbekende tool'}),20); return; }
      if(on){ if(this._st.secure===false){ setTimeout(()=>onToolSlot({tool,soort:'aan',ok:false,msg:'Stel eerst een schermvergrendeling in op je telefoon (pincode, patroon of vingerafdruk)'}),20); return; }
        if(!s.aan.includes(tool)) s.aan.push(tool); setTimeout(()=>onToolSlot({tool,soort:'aan',ok:true}),20); return; }
      if(!s.aan.includes(tool)||this._st.secure===false){ s.aan=s.aan.filter(x=>x!==tool); setTimeout(()=>onToolSlot({tool,soort:'uit',ok:true}),20); return; }
      this._tsVraag(tool,'uit',()=>{ s.aan=s.aan.filter(x=>x!==tool); }); },
    toolSlotUnlock(tool, naam){ const s=this._tslot; if(!TOOLS[tool]) return; s.naam=naam; this._tsVraag(tool,'open',()=>{ s.net=tool; s.netOp=Date.now(); }); },
    /* Net ontgrendeld op het slotscherm (MainActivity.toolSlotNeem): één keer, voor die tool, hooguit een minuut */
    _tsNeem(tool){ const s=this._tslot; if(!s.net||s.net!==tool||Date.now()-s.netOp>60000) return false; s.net=''; return true; },
    toolSlotScherm(on){ this._tslot.scherm=!!on; },
    _sec:{on:false,since:0,rotate:true,keep:7,space:null,blokken:true,oud:null},
    backupSetBlokken(on){ this._sec.blokken=!!on; },
    backupOudeOpruimen(dry){ setTimeout(()=>{ const o=this._sec.oud||{count:0,bytes:0}; const r=Object.assign({dry,keep:'backup-2026-11-23_0330.rtb'},o.count?{van:'backup-2026-03-31_0330.rtb',tot:'backup-2026-11-22_0330.rtb'}:{},o); if(!dry){ this._sec.oudWeg=o.count; this._sec.oud={count:0,bytes:0}; } onOudeBackups(r); },100); },
    backupSetPassword(pw){ setTimeout(()=>{ this._sec.on=true; this._sec.since=Date.now(); this._sec.pw=pw; onSecure(''); },200); },
    backupEncryptOff(){ this._sec.on=false; this._bk.parts.ai=false; this._bk.parts.sleep=false; this._bk.parts.checkin=false; this._bk.plain={}; }, backupSetRotate(on){ this._sec.rotate=on; }, backupSetKeep(n){ this._sec.keep=[0,3,7,14,30].includes(n)?n:7; },
    backupRotate(dry){ setTimeout(()=>{ if(!dry) this._sec.rotated=true; onRotate({count:6,bytes:48e6,dry}); },100); },
    /* Publiceren en tests: de stand op GitHub (zoals GithubStatus.samenvatten); _gh.fout = een fout, _gh.vragen telt */
    _gh: { fout: '', vragen: 0 },
    githubStatus(vers){ this._gh.vragen++; setTimeout(() => {
      if (this._gh.fout) { onGithub({ error: this._gh.fout }); return; }
      const nu = Date.now(), W = 'https://github.com/renevanes/renes-tools/', run = (id, naam, soort, tak, titel, min) => ({ id, naam, titel, tak, main: tak === 'main', soort, nr: id % 1000, start: nu - min * 60000, eind: nu - (min - 3) * 60000, url: W + 'actions/runs/' + id, aanleiding: 'push' });
      const runs = [run(9105, 'Bouwen en testen', 'bezig', 'claude/iets', 'Iets nieuws', 2), run(9104, 'Publiceren', 'mislukt', 'main', 'Backups kleiner', 30), run(9103, 'Telefoontest', 'gelukt', 'main', 'Backups kleiner', 31),
        run(9102, 'Bouwen en testen', 'gelukt', 'main', 'Backups kleiner', 40), run(9101, 'Publiceren', 'gelukt', 'main', 'Versie 1.245', 300)];
      for (let i = 0; i < 14; i++) runs.push(run(9000 - i, 'Bouwen en testen', i % 3 ? 'gelukt' : 'overgeslagen', 'claude/oud-' + i, 'Ouder werk ' + i, 400 + i * 30));
      const taken = [{ naam: 'Publiceren', stand: runs[1], laatste: runs[1] }, { naam: 'Bouwen en testen', stand: runs[3], laatste: runs[0] }, { naam: 'Telefoontest', stand: runs[2], laatste: runs[2] }];
      onGithub({ t: nu, runs, taken, sinds: runs[runs.length - 1].start, samen: { bezig: 1, mislukt: 1, gelukt: 2 }, prs: 1, puntenOk: true, repo: W,
        punten: [{ nr: 32, titel: 'Facturen in de kluis', labels: ['openstaand'], url: W + 'issues/32', t: nu - 864e5 }, { nr: 40, titel: '<b>Voorstel</b>', labels: ['voorstel'], url: 'https://elders.example/x', t: nu }] });
    }, 120); },
    backupSpace(){ setTimeout(()=>{ this._sec.space={t:Date.now(),total:5.4e9,dirs:[{name:'WhatsApp backup',bytes:4.9e9,files:8123},{name:'SMS backup',bytes:3.1e8,files:41},{name:'Versleuteld',bytes:9.77e8,files:821,delen:{backups:{n:3,bytes:9e6},oud:{n:4,bytes:7.8e8},groot:{n:812,bytes:1.88e8},rest:{n:2,bytes:4e4}}}]}; onSpace(this._sec.space); },200); },
    archivePick(){ setTimeout(()=>onArchivePicked(),100); },
    archiveOpen(pw){ setTimeout(()=>onArchive(!pw ? {needPw:true} : pw!=='goedwachtwoord' ? {error:'Verkeerd wachtwoord'} : {name:'backup-2026-10-04_0330.rtb',bytes:1.2e7,files:[{n:'SMS backup/sms-2026-10-04.xml',s:1e6}],contacts:'Contacten backup/contacten-2026-10-04.vcf',notes:'Notities/notities.json',ai:'Assistent/assistent.json',sleep:'Slaappraat/slaappraat.json',checkin:'Check-in/checkin.json'}),150); },
    archiveRestore(k,e){ this._arcRestore=k+'|'+e; this._restoreKind=k; setTimeout(()=>onRestorePreview(k==='sleep'?{kind:k,total:4,fresh:2,dup:0,old:0,running:1,bad:0,keep:14,clips:9,audio:7,audioBytes:12e6,withAudio:true,fromArchive:true,sample:[Date.now()-864e5,Date.now()-2*864e5]}
      :k==='ai'?{kind:k,memTotal:5,memFresh:0,memDup:2,memFull:3,chatTotal:4,chatFresh:4,chatDup:0,chatFull:0,total:9,fresh:4,sample:[]}:k==='checkin'?{kind:k,qTotal:2,qFresh:1,qDup:1,aTotal:40,aFresh:12,aDup:28,bad:0,total:42,fresh:13,sample:['🏃 Heb je bewogen?']}:{kind:k,total:320,fresh:2,dup:318,sample:['Oom Kees','Tandarts']}),100); },
    archiveUnpack(){ setTimeout(()=>onArchiveUnpacked('ok:57'),150); }, archiveClose(){ this._arcClosed=true; },
    _bk:{busy:false,current:'',auto:null,charging:true,parts:{},last:null,sleepAudio:false,extra:{aiMem:12,aiChats:8,aiBytes:46000,nights:5,sleepText:21000,sleepAudio:84e6,ciQ:2,ciA:57,ciR:3,ciBytes:9000}},
    /* Elke nacht: zelf gekozen blijft; nooit gekozen = alleen met versleutelen en een backup-map (zoals AllBackup.auto) */
    _bkAuto(){ const b=this._bk; return b.auto==null ? (!!this._sec.on && !!this._wa.info.dest) : !!b.auto; },
    // Zoals AllBackup.stateJson: zonder full alleen busy, current, encrypted en last (licht, voor het pollen)
    backupState(f){ const b=this._bk, auto=this._bkAuto(); if(!f) return JSON.stringify(Object.assign({busy:b.busy,current:b.current,encrypted:this._sec.on}, b.last?{last:b.last}:{})); return JSON.stringify({busy:b.busy,current:b.current,auto,charging:b.charging,dest:this._wa.info.dest,destName:'USB-stick',next:auto?(b.next!=null?b.next:Date.now()+5*36e5):0,poging:b.poging||0,parts:Object.assign({ai:false,sleep:false,checkin:false},b.parts),sleepAudio:b.sleepAudio,extra:b.extra,last:b.last,encrypted:this._sec.on,encSince:this._sec.since,rotate:this._sec.rotate,keep:this._sec.keep,space:this._sec.space,blokken:this._sec.blokken!==false,oud:this._sec.oud,herstel:this._herstelReady()}); },
    /* Klaar voor herinstallatie (zoals Herstel.ready) */
    _herstelReady(){ const b=this._bk, h=this._hs, dest=!!this._wa.info.dest, enc=!!this._sec.on, auto=this._bkAuto(), part=b.parts.app!==false, last=b.appLast||0, miss=[];
      const blocked=h.state==='nieuw'?'Nog niet: zet eerst je gegevens terug (of kies Overslaan)':h.needPw&&!enc?'Stel eerst het wachtwoord van je backup opnieuw in (Versleutelen): na het terugzetten gaan backups alleen versleuteld verder':'';
      if(blocked) miss.push(blocked);
      if(!dest) miss.push('Kies een backup-map'); if(!enc) miss.push('Zet Versleutelen aan (wachtwoord)'); if(!part) miss.push('Vink Alle appgegevens aan'); if(!auto) miss.push('Zet Elke nacht alles back-uppen aan'); if(!last) miss.push('Nog geen complete backup gemaakt');
      return {ok:!miss.length,missing:miss,last,lastName:last?'backup-2026-10-28_0331.rtb':'',enc,dest,auto,part,blocked,rotate:!!this._sec.rotate,appBytes:b.appBytes||0,stopped:!!b.appStopped}; },
    /* Gegevens terugzetten na herinstallatie (nagebootst) */
    _hs:{state:window.__testHerstel||'bestaand',after:false,hasData:false,pwd:'goedwachtwoord',old:false,plain:{},
      archives:[{name:'backup-2026-10-28_0331_deels.rtb',size:9e8,t:Date.now()-36e5,deels:true},{name:'backup-2026-10-27_0330.rtb',size:2.4e9,t:Date.now()-864e5,deels:false,app:true},{name:'backup-2026-10-26_0330.rtb',size:2.3e9,t:Date.now()-2*864e5,deels:false}],
      items:[{id:'sms',name:'Sms',used:'SMS backup',ok:false},{id:'contacts',name:'Contacten',used:'Namen bij nummers, de Contacten-tool',ok:true},{id:'history',name:'Meldingentoegang',used:'Meldingsgeschiedenis',ok:false},{id:'a11y',name:'Toegankelijkheid',used:'Automatiseringen die tikken in andere apps',ok:false},{id:'bio',name:'Vingerafdruk bij de app-code',used:'Zet hem weer aan bij Instellingen → App-slot',ok:false},{id:'widgets',name:'Widgets',used:'Widgets op het startscherm van de telefoon moet je opnieuw plaatsen',ok:true,info:true}],
      models:{names:['Klein en snel','Zoekmodel','Spraakmodel Snel (57 MB)'],bytes:1.7e9,wait:'Wacht op wifi (of zet Alleen via wifi uit)',err:''}},
    herstelState(){ const h=this._hs; return JSON.stringify({state:h.state,pending:h.state==='nieuw',after:!!h.after,dest:!!this._wa.info.dest,hasData:!!h.hasData,blocked:this._herstelReady().blocked}); },
    herstelSkip(){ if(this._hs.state==='nieuw') this._hs.state='overgeslagen'; this._hs.skipped=true; },
    herstelPickFolder(){ Object.assign(this._wa.info,{dest:true,destName:'USB-stick Rene'}); setTimeout(()=>onHerstelFolder(''),80); },
    herstelScan(){ const h=this._hs; setTimeout(()=>onHerstelScan(h.scanError?{error:h.scanError}:{dest:true,destName:'USB-stick Rene',archives:h.archives,recommended:(h.archives.find(a=>!a.deels)||h.archives[0]||{}).name,plain:h.plain}),80); },
    /* Backup-map controleren en opruimen, zoals BackupMap */
    _bm:{running:false,auto:true,last:null,runs:[]},
    backupMapState(){ const m=this._bm; return JSON.stringify({running:m.running,current:m.running?'WhatsApp backup/Media':'',auto:m.auto,dest:!!this._wa.info.dest,version:1,done:!!(m.last&&m.last.repair),last:m.last}); },
    backupMapAuto(on){ this._bm.auto=on; }, backupMapStop(){ this._bm.stopped=true; },
    backupMapRun(rep){ const m=this._bm; m.runs.push(rep); m.running=true; setTimeout(()=>{ m.running=false; if(m.error){ onBackupMap({error:m.error}); return; }
      m.last=rep?{t:Date.now(),repair:true,dirs:412,files:9310,dupDirs:3,dupFiles:12,temps:2,merged:3,removed:10,renamed:2,cleaned:2,errors:0,problems:17,items:[{path:'Notities',what:'Dubbele map',done:true}],unknown:['Oude foto\'s']}
        :{t:Date.now(),repair:false,dirs:412,files:9310,dupDirs:3,dupFiles:12,temps:2,merged:0,removed:0,renamed:0,cleaned:0,errors:0,problems:17,items:[{path:'Notities',what:'Dubbele map',done:false},{path:'Instellingen/instellingen.json',what:'Dubbel bestand',done:false}],unknown:['Oude foto\'s']};
      onBackupMap(m.last); },150); },
    /* Alles uit de backup-map (gewone onderdelen), zoals HerstelLos */
    _los:{parts:[{kind:'settings',total:41,fresh:23,t:Date.now()-864e5,file:'instellingen.json'},{kind:'notes',total:12,fresh:12,file:'notities.json'},{kind:'contacts',total:0,fresh:0,needPerm:true,file:'contacten-2026-11-06.vcf'},{kind:'route',total:14,fresh:14,file:'14 bestanden'},{kind:'music',total:30,fresh:0,file:'herkende-nummers.json'}],
      info:[{kind:'sms',msg:"Sms'jes terugzetten kan alleen de standaard-sms-app; de backup blijft leesbaar in je map"}]},
    herstelLosScan(){ const l=this._los; l.scans=(l.scans||0)+1; setTimeout(()=>onHerstelLosScan(l.scanError?{error:l.scanError}:{dest:true,destName:'USB-stick Rene',parts:l.parts,info:l.info,fresh:l.parts.reduce((n,p)=>n+(p.fresh||0),0),contactsPerm:!l.parts.some(p=>p.needPerm)}),80); },
    herstelLosApply(){ const l=this._los; l.applied=(l.applied||0)+1; setTimeout(()=>{ if(l.applyError) return onHerstelLosDone({error:l.applyError}); l.parts.forEach((p,i)=>onHerstelLosStep(p.kind+','+i+','+l.parts.length)); onHerstelLosStep(','+l.parts.length+','+l.parts.length);
      const parts=l.parts.map(p=>p.needPerm?{kind:p.kind,ok:false,count:0,msg:'Geef eerst toestemming voor contacten; daarna nog een keer'}:{kind:p.kind,ok:true,count:p.fresh}); if(this._hs.state==='nieuw'&&parts.every(p=>p.ok)) this._hs.state='klaar';
      onHerstelLosDone({parts,ok:parts.every(p=>p.ok)}); },120); },
    herstelOpen(n,pw){ const h=this._hs; h.opened=n; h.tries=(h.tries||[]).concat([pw]); setTimeout(()=>{
      if(!pw) return onHerstelOpened({needPw:true}); if(pw!==h.pwd) return onHerstelOpened({error:'Verkeerd wachtwoord',wrongPw:true}); if(h.old) return onHerstelOpened({old:true,name:n});
      onHerstelProgress('1200000000,2400000000,1'); onHerstelProgress('600000000,2400000000,2'); setTimeout(()=>onHerstelOpened({ok:true,name:n,app:'1.105',t:Date.now()-864e5,files:1532,kluis:4,bytes:2.3e9,history:true,warn:h.state!=='nieuw'||!!h.hasData,missing:h.missing||[]}),80); },120); },
    herstelOldArchive(n,pw){ this._hs.oldOpened=n; this.archiveOpen(pw); },
    herstelApply(){ const h=this._hs; if(h.busy){ setTimeout(()=>onHerstelDone(h.busy),50); return; } h.applied=h.opened; setTimeout(()=>{ onHerstelDone(h.applyError||''); if(!h.applyError){ h.state='klaar'; h.after=true; } },120); },
    herstelCancel(){ this._hs.cancelled=(this._hs.cancelled||0)+1; },
    herstelPlainOk(){ this._hs.needPw=false; this._hs.plainOk=true; this._bk.parts.ai=false; this._bk.parts.sleep=false; this._bk.parts.checkin=false; },
    herstelChecklist(){ const h=this._hs; return JSON.stringify(h.after?{items:h.items,models:h.models,t:Date.now()}:{items:[]}); },
    herstelChecklistDone(){ this._hs.after=false; this._hs.done=true; },
    herstelFix(id){ const h=this._hs; (h.fixed=h.fixed||[]).push(id); const it=h.items.find(i=>i.id===id); if(it) it.ok=true; setTimeout(()=>onSettingsChanged(''),50); },
    backupSetPart(p,on){ const b=this._bk; b.plain=b.plain||{}; if(p==='sleepAudio') b.sleepAudio=on; else if(p.startsWith('plain:')) b.plain[p.slice(6)]=on; else { b.parts[p]=on; if(!on) b.plain[p]=false; } }, backupSetAuto(a,c){ this._bk.auto=a; this._bk.charging=c; },
    backupStart(wa){ const b=this._bk; if(!this._wa.info.dest) return 'Kies eerst een backup-map'; b.busy=true; const ks=['sms','calls','contacts','notes','transcripts','music']; let i=0;
      const t=setInterval(()=>{ b.current=ks[i++]; if(i>ks.length){ clearInterval(t); b.busy=false; b.current='';
        b.last={t:Date.now(),auto:false,sms:{ok:true,count:1234},calls:{ok:true,count:842},contacts:{ok:true,count:311},notes:{ok:true,count:4},transcripts:{ok:true,count:0,msg:'Niets te bewaren'},music:{ok:false,count:0,msg:'Geen toestemming'}}; if(this._sec.on) b.last.archive='backup-2026-10-04_1342.rtb'; if(this._sec.rotate) b.last.rotated={count:2,bytes:31e6};
        onBackupDone(b.last); } },b.stap||150); return ''; },
    restorePick(k){ this._restoreKind = k; const P = {contacts:{kind:k,total:320,fresh:9,dup:311,sample:['Oom Kees','Tandarts']}, settings:{kind:k,total:12,fresh:5,dup:7,rules:2,favs:3,alarm:true,plan:false,reminders:0,sample:['Parkeren starten']}, route:{kind:k,total:1,fresh:1,dup:0,title:'Rondje Plas',points:420,stats:{distance:5230},sample:['Rondje Plas']},
        ai:{kind:'ai',memTotal:14,memFresh:3,memDup:11,memFull:0,chatTotal:9,chatFresh:2,chatDup:7,chatFull:0,total:23,fresh:5,sample:['Woont in <b>Rotterdam</b>.','Sport op dinsdag.']},
        sleep:{kind:'sleep',total:6,fresh:3,dup:1,old:2,running:0,bad:0,keep:14,clips:17,audio:0,audioBytes:0,withAudio:true,sample:[Date.now()-864e5,Date.now()-2*864e5,Date.now()-3*864e5]},
        checkin:{kind:'checkin',qTotal:3,qFresh:1,qDup:2,aTotal:120,aFresh:30,aDup:90,rTotal:6,rFresh:4,rDup:2,bad:1,total:129,fresh:35,sample:['🏃 Heb je bewogen?']}};
      setTimeout(()=>onRestorePreview(P[k] || {kind:k,total:5,fresh:1,dup:4,sample:['Vakantie']}),100); },
    restoreCancel(){ this._restoreCancelled=(this._restoreCancelled||0)+1; this._restoreKind=null; },
    restoreApply(){ const k=this._restoreKind; this._restoreApplied=k; setTimeout(()=>onRestoreDone(k==='sleep'?'ok:3':k==='ai'?'ok:5':k==='checkin'?'ok:35':'ok:9'),100); return ''; },
    _al:{on:false,hour:7,minute:0,days:31,station:null,nextAt:0},
    alarmState(){ return JSON.stringify(Object.assign({exact:true},this._al)); },
    alarmSet(on,h,m,d,st){ const a=this._al; Object.assign(a,{on,hour:h,minute:m,days:d}); if(st) a.station=JSON.parse(st); if(on&&!a.station) return 'Kies een zender'; a.nextAt=on?(typeof rgNextAt==='function'?rgNextAt(String(h).padStart(2,'0')+':'+String(m).padStart(2,'0'),Date.now(),wd=>!d||!!(d&(1<<((wd+6)%7)))):Date.now()+8*36e5):0; return ''; }, // zoals RadioAlarm.next: wandklok in de app-zone
    alarmTest(){ return this._al.station?'':'Kies eerst een zender'; }, alarmExactSettings(){},
    _rem:{}, _rems:[], noteReminders(){ const o = {...this._rem}; this._rems.forEach(r => { if (!o[r.note] || o[r.note] > r.t) o[r.note] = r.t; }); return JSON.stringify(o); },
    noteRemindAdd(note,title,time,rep){ if (this._remFail) return ''; const id = note + '~' + (this._rems.length + 2); this._rems.push({id, note, t: +time, rep}); return id; },
    noteRemindList(note){ return JSON.stringify(this._rems.filter(r => r.note === note).map(r => ({id: r.id, t: r.t, rep: r.rep})).sort((a, b) => a.t - b.t)); },
    noteRemindDel(id){ this._rems = this._rems.filter(r => r.id !== id); }, noteRemindClear(note){ this._rems = this._rems.filter(r => r.note !== note); delete this._rem[note]; }, noteRemindRetitle(){},
    noteShare(t,x){ this._shared=x; }, pendingShare(){ const s=this._ps||''; this._ps=''; return s; },
    _sf:{last:'{}'},
    selfTestRun(){ setTimeout(()=>{ const items=[{id:'whisper',name:'Gesprekken uitschrijven (Whisper)',status:'ok',detail:'Het programma draait (snelle versie). Model: Snel (57 MB).'},
      {id:'dest',name:'Backup-map',status:'fail',detail:'Schrijven lukt niet. Kies de map opnieuw.',fix:'dest'},{id:'battery',name:'Batterijbeperking',status:'warn',detail:'Android kan de nachtelijke backup stoppen.',fix:'battery'},
      {id:'audd',name:'Muziek herkennen (AudD)',status:'skip',detail:'Geen sleutel ingesteld.',fix:'audd'}]; this._sf.last=JSON.stringify({t:Date.now(),items}); onSelfTest(items); },300); return ''; },
    selfTestLast(){ return this._sf.last; }, batterySettings(){ this._bat=true; if(this._au) this._au.perms.battery=true; }, notificationSettings(){},
    searchAll(q){ const id=++this._gsId; const ql=q.toLowerCase(); setTimeout(()=>{ const r={id,q};
      if('jansen piet'.includes(ql)||ql==='pie'){ r.contacts={total:2,items:[{k:'k1',id:'1',n:'Piet Jansen',sub:'06 12345678'},{k:'k2',id:'2',n:'Pieter de Vries',sub:'010 1234567'}]};
        r.calls={total:12,items:[{name:'Piet Jansen',number:'0612345678',date:Date.now()-36e5,kind:'in',label:'Inkomend',ck:'k1',cid:1}]}; }
      if(ql.length>=2){ r.sms={total:7,items:[{thread:3,name:'Moeder',t:Date.now()-864e5,text:'Neem jij morgen de taart mee voor '+q+'? Dan regel ik de rest.'}]};
        r.wa={total:1,items:[{chat:5,chatName:'Familie',sender:'Jos',t:Date.now()-2*864e5,text:'Wie neemt '+q+' mee naar het feest?'}]};
        r.tx={total:2,items:[{id:this._txRecs[0].id,name:'Tandarts',mtime:Date.now()-5*864e5,from:42000,text:'Ja, dan zie ik u dinsdag om tien uur, '+q+'.'}]}; }
      // Veel treffers (Zoeken: tabblad met pagina's): 60 sms'jes, de nieuwste eerst
      if(ql.includes('veel')) r.sms={total:60,items:Array.from({length:60},(_, i)=>({thread:100+i,name:'Afzender '+(i+1),t:Date.now()-i*36e5,text:'Bericht '+(i+1)+' over '+q}))};
      // Slaappraat: wat je zei (zoals SleepTalk.search)
      const sl=[]; (this._sl ? this._sl.nights : []).slice().sort((a,b)=>b.start-a.start).forEach(n=>n.clips.slice().reverse().forEach(k=>{ if(k.done&&k.kind==='praten'&&(k.text||'').toLowerCase().includes(ql)) sl.push({night:n.id,clip:k.id,t:k.t,text:k.text}); }));
      if(sl.length) r.sleep={total:sl.length,items:sl.slice(0,5)};
      // Check-in: notities en labels bij de antwoorden, en de opmerkingen (zoals CheckinStore.search)
      const ciA=(this._ci?this._ci.ans:[]).filter(a=>((a.note||'')+' '+(a.labels||[]).join(', ')).toLowerCase().includes(ql)), ciR=(this._ci?this._ci.rem:[]).filter(r=>r.text.toLowerCase().includes(ql));
      const ci=ciA.concat(ciR).sort((a,b)=>b.t-a.t).filter(a=>this._ci.qs.some(x=>x.id===a.q)).map(a=>{ const q=this._ci.qs.find(x=>x.id===a.q)||{}; return {q:a.q,p:a.p,t:a.t,title:((q.emoji||'')+' '+(q.text||'')).trim(),text:'text' in a?'Opmerking: '+a.text:((a.e||'')+' '+(a.l||'')).trim()+((a.labels||[]).length?' · '+a.labels.join(', '):'')+(a.note?' · '+a.note:'')}; });
      if(ci.length) r.checkin={total:ci.length,items:ci.slice(0,5)};
      r.done=true; onSearchAll(r); },150); return id; }, _gsId:0,
    _rp:null, _txa:{on:false},
    redialPlanSet(j){ const p=JSON.parse(j); if(p.number.replace(/\D/g,'').length<3) return 'Vul een geldig telefoonnummer in'; this._rp=p; return ''; },
    redialPlanClear(){ this._rp=null; },
    redialPlanState(){ const p=this._rp; return JSON.stringify({on:!!p,plan:p,exact:true,next:p?Date.now()+18*36e5:0,last:''}); },
    txAutoSet(on){ this._txa.on=on; }, txAutoState(){ return JSON.stringify({battery:false,blocked:false,on:this._txa.on,next:this._txa.on?Date.now()+10*36e5:0,last:0,found:0,failed:this._txa.on?2:0,model:true}); }, txAutoRetryFailed(){ this._txa.retried=true; },
    _zoom:0, textZoomGet(){ return this._zoom; }, textZoomActual(){ return this._zoom || 100; }, textZoomSet(z){ this._zoom=z; document.body.style.zoom = (z || 100) / 100; },
    _ts:true, radioTimeshift(){ return this._ts; }, radioSetTimeshift(on){ this._ts=on; },
    radioShift(w){ const st=this._rd.st; if(!st.shift) return; st.shift.behind = w==='live' ? 6 : Math.max(6, st.shift.behind + (w==='rew' ? 30 : -30)); },
    _home:false, homeIsDefault(){ return this._home; }, homeMakeDefault(){ this._home=true; setTimeout(()=>onHomeRole(),50); }, homeSettings(){ this._hs=true; }, homeOpen(){ this._ho=true; },
    _pins:{app:[],skin:[]}, notePins(w){ return JSON.stringify(this._pins[w] || []); },
    notePinSet(w,id,on){ const l=(this._pins[w]||[]).filter(x=>x!==id); if(on) l.push(id); this._pins[w]=l; },
    shortcutPinNote(id,t){ this._pinned=id+'|'+t; return ''; },
    notesLoad(){ return this._notes; },
    notesSaveIf(j, v){ if ((this._nv || 1) !== v) return JSON.stringify({conflict: true}); this._notes=j; this._nv=(this._nv||1)+1; return JSON.stringify({ok: true, ver: this._nv}); },
    notesExport(){ if(!this._wa.info.dest) return 'Kies eerst een backup-map (Instellingen)'; return 'ok:'+JSON.parse(this._notes).length; },
    trackSave(title){ const t=this._tr; const id=Date.now()+'__'+(title||'Route').replace(/ /g,'_')+'.trk'; t.list.unshift({id,title:title||'Route',t:t.start,stats:t.just.stats,path:'M10 120 L80 40 L160 90 L240 30 L290 70'}); t.just=null; return ''; },
    trackDiscard(){ this._tr.just=null; },
    trackList(){ return JSON.stringify(this._tr.list); },
    trackDetail(id,w,h){ const r=this._tr.list.find(x=>x.id===id); if(!r) return JSON.stringify({error:'niet gevonden'});
      const line=[]; let la=51.9225, lo=4.47917; for(let i=0;i<40;i++){ la+=0.0006*Math.sin(i/6); lo+=0.0008; line.push([Math.round(la*1e6)/1e6, Math.round(lo*1e6)/1e6]); }
      return JSON.stringify({...r,path:'M12 180 L90 50 L180 110 L260 40 L308 90',line,ele:[[0,5],[500,12],[1000,8],[1500,18],[2000,6]]}); },
    trackRename(id,title){ const r=this._tr.list.find(x=>x.id===id); if(r)r.title=title; return ''; },
    trackDelete(id){ this._tr.list=this._tr.list.filter(x=>x.id!==id); return ''; },
    trackExportBackup(id){ return this._wa.info.dest?'':'Kies eerst een backup-map (Instellingen)'; },
    trackShare(id){ return ''; },
    // Automatiseringen
    _au:{rules:[],log:[],last:{},perms:{a11y:false,a11yRunning:false,loc:false,fine:false,bgloc:false,bt:false,notif:true,battery:false,sdk:34},rec:null,tested:null},
    autoState(){ return JSON.stringify(this._au); },
    autoSave(j){ const r=JSON.parse(j); if(!r.name) return 'Geef de automatisering een naam'; const a=this._au.rules, i=a.findIndex(x=>x.id===r.id); if(i>=0)a[i]=r; else a.push(r); return ''; },
    autoDelete(id){ this._au.rules=this._au.rules.filter(r=>r.id!==id); },
    autoSetOn(id,on){ const r=this._au.rules.find(x=>x.id===id); if(r) r.on=on; },
    autoBt(){ return this._au.perms.bt ? JSON.stringify({devices:[{a:'00:11:22:33:44:55',n:'VW Golf',car:true},{a:'AA:BB:CC:DD:EE:FF',n:'Galaxy Buds',car:false}]}) : '{"error":"perm"}'; },
    autoApps(){ return JSON.stringify([{p:'net.easypark.android',n:'EasyPark',park:true},{p:'com.google.android.apps.maps',n:'Maps'},{p:'com.whatsapp',n:'WhatsApp'}]); },
    autoTest(id){ this._au.tested=id; const r=this._au.rules.find(x=>x.id===id); this._au.log.unshift({t:Date.now(),id,name:r?r.name:'',what:'Test: gevraagd met een melding'}); this._au.last[id]=Date.now(); return ''; },
    autoHere(){ setTimeout(()=>onAutoHere(this._au.perms.loc?{lat:51.92250,lng:4.47917,acc:12}:{error:'perm'}),150); },
    autoRecord(p){ if(!this._au.perms.a11yRunning) return 'Zet eerst de toegankelijkheid voor Tools aan'; this._au.rec={pkg:p,steps:[{t:'tap',text:'Start parkeren',id:'net.easypark.android:id/start'},{t:'tap',text:'Bevestigen'}]}; setTimeout(()=>openTool('auto-rec'),200); return ''; },
    autoRecTake(){ const r=this._au.rec; this._au.rec=null; return JSON.stringify(r); },
    autoA11ySettings(){ Object.assign(this._au.perms,{a11y:true,a11yRunning:true}); },
    autoPerm(k){ const P=this._au.perms; if(k==='loc'){P.loc=true;P.fine=true;} if(k==='bgloc'){ if(!P.loc){P.loc=true;P.fine=true;} else P.bgloc=true; } if(k==='bt')P.bt=true; if(k==='notif')P.notif=true; setTimeout(()=>onAutoChanged(),50); },
    // Gebruik: schermtijd, ontgrendelingen, functies, meldingen, foto's
    _gb:{ access:true, admin:false, a11y:true, notifOn:true, overlay:true, sdk:34, lastShot:'',
      photos:[{id:'shot-1-ontgrendeld.jpg',t:Date.now()-36e5,reason:'ontgrendeld'}],
      set:{collect:true,keep:365,detail:60,photoFail:false,punlock:'uit',photoAfter:3,photoKeep:30} },
    gebruikState(){ const g=this._gb; const works=g.overlay&&g.camera!==false; const caps={camera:g.camera!==false,overlay:g.overlay,front:true,works:works,why:works?'Android laat kort het camera-stipje zien. Test met Proefopname.':(!g.overlay?'Zet "Boven andere apps tonen" aan.':'Geef de app cameratoestemming.')};
      return JSON.stringify({access:g.access,admin:g.admin,a11y:g.a11y,notifOn:g.notifOn,overlay:g.overlay,sdk:g.sdk,set:g.set,photoCaps:caps,photos:g.photos.length,lastShot:g.lastShot}); },
    gebruikSave(j){ try{ Object.assign(this._gb.set, JSON.parse(j)); }catch(e){} return JSON.stringify(this._gb.set); },
    gebruikOverview(p){
      const chart = p==='week' ? [36e5,72e5,18e5,54e5,90e5,21e5,66e5]
        : p==='maand' ? Array.from({length:30},(_,i)=>(i%3?3e6:6e6))
        : p==='jaar' ? Array.from({length:52},(_,i)=>(i%2?2e7:3e7))
        : Array.from({length:24},(_,i)=> i===9?12e5 : i===13?18e5 : i===21?24e5 : (i>=8&&i<=22?3e5:0));
      let total=0; chart.forEach(v=>total+=v);
      const longP = p==='maand'||p==='jaar';
      const apps=longP?[]:[{pkg:'com.whatsapp',name:'WhatsApp',icon:'',ms:42e5,opens:14},{pkg:'com.android.chrome',name:'Chrome',icon:'',ms:27e5,opens:6},{pkg:'nl.rene.tools',name:'Tools',icon:'',ms:9e5,opens:3}];
      return JSON.stringify({total,period:p,chart,apps,unlocks:longP?120:7}); },
    gebruikUnlocks(from,to){ const n=Date.now(); return JSON.stringify({blocks:[
      {t:n-36e5,how:'pincode',fails:2,end:n-35e5,photo:'shot-1-ontgrendeld.jpg',apps:[{pkg:'com.evil',name:'<img src=x onerror=alert(1)>',icon:'',start:n-36e5,dur:12e5},{pkg:'com.android.chrome',name:'Chrome',icon:'',start:n-24e5,dur:6e5}]},
      {t:n-54e5,how:'onbekend',fails:0,end:n-53e5,apps:[{pkg:'nl.rene.tools',name:'Tools',icon:'',start:n-54e5,dur:2e5}]},
      {t:n-72e5,how:'anders',fails:0,end:n-71e5,apps:[{pkg:'nl.rene.tools',name:'Tools',icon:'',start:n-72e5,dur:3e5}]},
      {t:n-9e6,how:'mislukt',fails:3,end:n-9e6,apps:[]} ]}); },
    gebruikFunctions(from,to){ const n=Date.now(); return JSON.stringify({events:[
      {t:n-5e5,kind:'camera',pkg:'com.whatsapp',name:'WhatsApp'},{t:n-9e5,kind:'mic',name:'Assistent'},{t:n-12e5,kind:'wifi'},{t:n-15e5,kind:'bt'},{t:n-18e5,kind:'loc',name:'Maps'},{t:n-21e5,kind:'data'} ]}); },
    gebruikNotifs(from,to){ const n=Date.now(); return JSON.stringify({notifOn:this._gb.notifOn,total:23,
      apps:[{pkg:'com.whatsapp',name:'WhatsApp',icon:'',n:14},{pkg:'com.google.android.gm',name:'Gmail',icon:'',n:9}],
      charge:[{t:n-2e6,on:true},{t:n-1e6,on:false}],reboots:[{t:n-5e7}]}); },
    gebruikOpenAccess(){ this._gb.access=true; },
    gebruikOpenOverlay(){ this._gb.overlay=true; },
    gebruikAdmin(on){ this._gb.admin=!!on; setTimeout(()=>{ if(typeof onGebruik==='function') onGebruik(); },50); },
    gebruikTestShot(){ const g=this._gb; if(g.camera===false){ g.lastShot='mislukt: geen cameratoestemming'; return; } g.lastShot='bezig'; setTimeout(()=>{ g.lastShot='ok|'+Date.now(); g.photos.unshift({id:'shot-'+Date.now()+'-proef.jpg',t:Date.now(),reason:'proef'}); }, 300); },
    gebruikPhotos(){ return JSON.stringify({photos:this._gb.photos,keep:this._gb.set.photoKeep}); },
    gebruikPhoto(id){ return 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=='; },
    gebruikClearPhotos(){ this._gb.photos=[]; },
    gebruikClearAll(){ this._gb.photos=[]; this._gb.lastShot=''; },
    // ---------- Bankzaken (testbrug: versleuteling en bank nagebootst) ----------
    _cm:{open:false,token:'',generation:0,records:[],events:[],grants:new Map(),form:false,id:false},
    masterState(){return JSON.stringify({open:this._cm.open,left:290000,data:!!this._cm.records.length,secure:true});},
    masterView(on,view){this._cm.view=on?view:'';const generation=++this._cm.generation;if(on)setTimeout(()=>onMasterPrivacy({view,generation}),5);},
    masterSafeFrame(view,generation){this._cm.frame={view,generation};},
    // Gekozen kaartfoto verwerken (na ontgrendelen, of meteen als de kiezer binnen de tijd terugkwam).
    _cmPhoto(){const m=this._cm;let photo;const job=m.photo;
    // Zoals MasterPhotos: een document (_cm.scanFotos = [{pagina, heel}], ook één foto) eerst tonen om te kiezen
    // Ook voor de voor- of achterkant van een bestaand document (_cm.kaartFotos): dan kiest Rene één foto
    const docFotos=job&&(job.side==='scan'?m.scanFotos:m.kaartFotos)||[];
    if(job&&docFotos.length>0&&!job.confirmed&&!m.scanError){
      m.photo=null;m.keuzeReview=job;job.reviewId=crypto.randomUUID();
      job.fotos=docFotos.map((f,i)=>{const c=document.createElement('canvas');c.width=80;c.height=48;const x=c.getContext('2d');x.fillStyle=['blue','green','red','gray'][i%4];x.fillRect(0,0,80,48);return {src:c.toDataURL('image/jpeg'),pagina:f.pagina||1,heel:!!f.heel};});
      return {reviewId:job.reviewId,fotos:job.fotos,info:{fotos:job.fotos.length},zijde:job.side};
    }if(job&&job.side==='scan'&&m.scanError){m.photo=null;return {error:m.scanError};}if(job&&job.side==='scan'){m.photo=null;const who=m.records.find(r=>r.id===job.id&&r.type==='persoon');if(!who)photo={error:'Kies een gekoppelde persoon'};else{const soort=m.herkend?.document?.documentsoort||job.soort||'',side=m.herkend?(m.herkend.soort==='TD1'?'back':'front'):['identiteitskaart','verblijfsdocument'].includes(soort)?'back':'front',word={paspoort:'Paspoort',identiteitskaart:'Identiteitskaart',verblijfsdocument:'Verblijfsdocument',rijbewijs:'Rijbewijs'}[soort]||'Document';const fields={persoon:job.id};if(soort)fields.documentsoort=soort;const doc={id:crypto.randomUUID(),type:'identiteit',label:t('{soort} {naam}',{soort:t(word),naam:who.label}),revision:1,fields,...(job.both?{images:job.images}:{images:{[side]:job.image}})};m.records.push(doc);this._cmEvent('create','masterdata',doc,[...Object.keys(fields),'label']);this._cmEvent('photo_add','masterdata',doc,[side]);photo={id:doc.id,revision:doc.revision,saved:true,scan:true,person:job.id,side,photoSaved:true,bothSides:job.both,diag:this._cmDiag(false),...(m.herkend?{herkend:m.herkend}:{})};}}else if(job){m.photo=null;const r=m.records.find(r=>r.id===job.id);if(!r||r.revision!==job.revision)photo={error:'Deze gegevens zijn intussen gewijzigd; laad ze opnieuw'};else{r.images={...r.images,[job.side]:job.image};r.revision++;this._cmEvent('photo_add','masterdata',r,[job.side]);photo={id:r.id,revision:r.revision,saved:true,diag:this._cmDiag(false),...(m.herkend?{herkend:m.herkend}:{})};}}return photo;},
    /* Extra ontgrendelen uit: zonder vraag open; _cm.lang = de telefoon is te lang geleden ontgrendeld (dan {vraag:true}) */
    /* Zoals Java: open na het slotscherm (_tslot.net; telt in _cm.vragen) of met extra ontgrendelen uit (telt in _cm.vanzelf;
     * _cm.lang = de telefoon is te lang geleden ontgrendeld: {vraag:'tijd'}); anders {vraag:'slot'} */
    // Zoals MasterStore.photoSwap: voor- en achterkant omwisselen
    masterPhotoSwap(token,id,revision,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(!r||r.type!=='identiteit')throw Error('Kaartfoto’s horen bij een identiteitsdocument');if(r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');const i=r.images||{};if(!i.front&&!i.back)throw Error('Voeg eerst een foto van het document toe');r.images={};if(i.back)r.images.front=i.back;if(i.front)r.images.back=i.front;r.revision++;this._cm.swaps=(this._cm.swaps||0)+1;this._cmEvent('photo_swap','masterdata',r,Object.keys(r.images));return {id,revision:r.revision};});},
    masterBuiten(token,kind){(this._cm.buiten=this._cm.buiten||[]).push([token,kind]);},
    masterTijd(wat,totaal,ontgrendelen,lijst,tekenen){(this._cm.tijden=this._cm.tijden||[]).push([wat,totaal,ontgrendelen,lijst,tekenen]);},
    masterOpen(request){const m=this._cm;if(!m.view){setTimeout(()=>onMasterReply({request}),10);return;}const net=this._tsNeem('masterdata');
      if(!net&&this._tslot.aan.includes('masterdata')){setTimeout(()=>onMasterReply({request,vraag:'slot'}),10);return;}
      if(!net&&m.lang){setTimeout(()=>onMasterReply({request,vraag:'tijd'}),10);return;}
      if(m.openFout){setTimeout(()=>onMasterReply({request,error:m.openFout}),10);return;} // bijv. de sleutel is weg
      if(net)m.vragen=(m.vragen||0)+1;else m.vanzelf=(m.vanzelf||0)+1;this._cmOpen(request);},
    _cmOpen(request){const m=this._cm;setTimeout(()=>{m.open=true;m.token='session-'+Date.now();this._cmEvent('unlock','masterdata');if(!window.__testPlay)try{this._cmAboutMove('vanzelf');}catch(e){}this._cmContextRefresh();const photo=this._cmPhoto();onMasterReply({request,token:m.token,opened:true,photo});},30);},
    masterLock(){this.masterPhotoCancel();this._cm.open=false;this._cm.grants.clear();const generation=++this._cm.generation;setTimeout(()=>onMasterLocked(generation),0);},
    masterTouch(token){this._cm.touched=token;},
    _cmEvent(action,source,record,fields,role){const m=this._cm;m.events.push({seq:m.events.length+1,t:Date.now(),action,source,role:role||'',id:record?.id||'',revision:record?.revision||0,label:record?.label||'',fields:fields||[]});},
    _cmReply(token,request,fn){setTimeout(()=>{if(!this._cm.open||token!==this._cm.token){onMasterReply({token,request,error:'Ontgrendel de stamgegevens opnieuw',locked:true});return;}try{onMasterReply({...fn(),token,request});}catch(e){onMasterReply({error:e.message,token,request});}},this._cm.replyDelay||10);},
    _cmProjection(r,source,role){if(source==='masterdata')return {...r.fields};if(r.type==='persoon'&&r.fields.contact){const l=this._cmLive(r.fields.contact);if(l.gevonden)r={...r,fields:{...r.fields,...(l.telefoon?{telefoon:l.telefoon}:{}),...(l.email?{email:l.email}:{})}};}if(role==='vast')return r.type==='formulier'?{formulier:r.fields.formulier}:{};if(r.type==='formulier'&&source!=='idcopy')return {};if(source==='idcopy')return {ontvanger:[r.fields.voornamen,r.fields.naam].filter(Boolean).join(' ')||r.label};if(role==='reis')return r.type==='reis'?{...r.fields}:{};if(r.type==='reis')return {};let out={};let keys=r.type==='identiteit'?['document','geldig']:r.type==='persoon'?['naam','voornamen','initialen','geboortedatum','geboorteplaats','nationaliteit','bsn','adres','postcode','plaats','telefoon']:r.type==='adres'?['adres','postcode','plaats','land']:['adres','postcode','plaats','land','telefoon'];for(const k of keys)if(r.fields[k])out[k]=r.fields[k];if(r.type==='organisatie')out[role==='bestemming'?'accommodatie':'instelling']=r.fields.naam;if(r.type==='adres'&&role==='bestemming'&&r.label&&r.label!==cmAutoLabel('adres',r.fields)&&r.label!==(r.fields.adres||'').trim()&&r.label!=='Adres')out.accommodatie=r.label;return out;},
    // Zoals MasterStore.listed: in Stamgegevens zelf extra overzichtsgegevens (nooit nummers, foto's of de contactsleutel).
    _cmListed(r,source,known){const {fields:f,images,...rest}=r,out={...rest,person:f.persoon||''};if(source!=='masterdata')return out;if(r.type==='relatie')Object.assign(out,{van:f.vanPersoon||'',naar:f.naarPersoon||'',relatie:f.relatie||'',status:f.status||''});if(r.type==='identiteit')Object.assign(out,{soort:f.documentsoort||'',geldig:f.geldig||'',fotos:Object.keys(images||{}).length});if(r.type==='persoon')Object.assign(out,{bekend:known.has(r.id),delen:f.delen||'',contact:!!f.contact,roepnaam:f.roepnaam||'',tekst:!!f.context,woonadres:f.woonadres||''});if(r.type==='reis')Object.assign(out,{van:f.van||'',tot:f.tot||''});if(r.type==='formulier'){const refs={};for(const [k,v] of Object.entries(f))if(v&&cmRefType('formulier',k))refs[k]=v;Object.assign(out,{formulier:f.formulier||'',alleen:f.alleen||'',refs});}if(r.type==='profiel'){for(const k of ['delen','aiStatus','aiGeboorte','aiDocumenten','aiWoonplaats','aiContact'])out[k]=f[k]||'';out.tekst=!!f.context;}return out;},
    masterList(token,source,role,request){this._cmReply(token,request,()=>{this._cmEvent('list',source,null,null,role);const known=this._cmKnown();return {records:this._cm.records.filter(r=>source==='masterdata'||source==='idcopy'&&['persoon','organisatie'].includes(r.type)||source==='formulieren'&&Object.keys(this._cmProjection(r,source,role)).length).map(r=>this._cmListed(r,source,known))};});},
    masterRead(token,id,source,role,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(!r)throw Error('Deze stamgegevens bestaan niet meer');const fields=this._cmProjection(r,source,role);this._cmEvent('view',source,r,Object.keys(fields),role);return {record:{id:r.id,type:r.type,label:r.label,revision:r.revision,person:r.fields.persoon||'',fields,...(source==='masterdata'&&r.images?{images:{front:!!r.images.front,back:!!r.images.back}}:{}),...(source==='masterdata'&&r.type==='persoon'&&r.fields.contact?{live:this._cmLive(r.fields.contact)}:{})}};});},
    masterSave(token,json,request){this._cmReply(token,request,()=>{const r=JSON.parse(json);if(this._cm.saveFail===r.type)throw Error('Opslaan lukt niet');if(!r.label.trim())throw Error('Vul een naam voor het overzicht in');const old=this._cm.records.find(x=>x.id===r.id);if(old&&r.revision!==old.revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');for(const k of ['persoon','vanPersoon','naarPersoon'])if(r.fields[k]&&!this._cm.records.some(p=>p.id===r.fields[k]&&p.type==='persoon'))throw Error('Kies een gekoppelde persoon');if(r.type==='formulier'){if(r.fields.formulier!=='reistoestemming')throw Error('Kies voor welk formulier deze vaste gegevens zijn');for(const [k,v] of Object.entries(r.fields)){const type=cmRefType('formulier',k);if(!type||!v)continue;const target=this._cm.records.find(x=>x.id===v);if(!target||target.type!==type)throw Error('Een gekozen stamgegeven heeft niet de juiste soort');if(type==='identiteit'&&target.fields.persoon!==r.fields[k.slice(0,-8)])throw Error('Kies een reisdocument dat bij de gekozen persoon hoort');}this._cmFormRequired(r.fields);const f=r.fields;if(['begeleider1','begeleider2','gever1','gever2'].some(k=>f[k]&&f[k]===f.kind))throw Error('Het kind kan niet ook begeleider of toestemminggever zijn');if(f.begeleider2&&f.begeleider2===f.begeleider1)throw Error('Kies twee verschillende begeleiders');if(f.gever2&&f.gever2===f.gever1)throw Error('Kies twee verschillende toestemmingsgevers');if(['gever1','gever2'].some(g=>f[g]&&[f.begeleider1,f.begeleider2].includes(f[g])))throw Error('Een toestemminggever reist niet mee; kies een andere begeleider');if(f.handtekening&&!['nee','begeleider1','begeleider2'].includes(f.handtekening))throw Error('Kies bij welke begeleider je handtekening komt');if(f.handtekening&&f.handtekening!=='nee'){if(f.alleen==='ja')throw Error('Het kind reist alleen: kies bij je handtekening Nergens');if(!this._cmFormSigner(f))throw Error('Kies voor je handtekening een begeleider die meereist');this._cmOwnSignature(f);}}if(r.fields.geslacht&&!['M','V','X'].includes(r.fields.geslacht))throw Error('Kies Man, Vrouw of X');if(r.type==='profiel'&&!old&&this._cm.records.some(p=>p.type==='profiel'))throw Error('Er mag maar één eigen app-profiel zijn');if(r.type==='relatie'&&r.fields.vanPersoon===r.fields.naarPersoon)throw Error('Een relatie hoort bij twee verschillende personen');if(r.type==='relatie'&&r.fields.status&&!(cmiStatusChoices(r.fields.relatie)||[]).some(c=>c[0]&&c[0]===r.fields.status))throw Error('Kies een status die bij deze relatie past');if(r.type==='persoon')this._cmWoon(r.fields);if(old?.images)r.images=old.images;else delete r.images;r.id=r.id||crypto.randomUUID();r.revision=(r.revision||0)+1;this._cm.records=this._cm.records.filter(x=>x.id!==r.id);this._cm.records.push(r);this._cmEvent(old?'update':'create','masterdata',r,Object.keys(r.fields));if(old&&r.type==='adres')for(const p of this._cm.records)if(p.type==='persoon'&&p.fields.woonadres===r.id){this._cmKopieer(r.fields,p.fields);p.revision++;}this._cmContextRefresh();return {record:r};});},
    // Zoals MasterStore.woonadres: een persoon woont op een adres uit Adressen (gelijke adressen worden één adres).
    _cmKopieer(a,p){for(const k of ['adres','postcode','plaats','land']){if(a[k])p[k]=a[k];else delete p[k];}},
    _cmSchoon(s){return String(s||'').toLowerCase().replace(/[^\p{L}\p{N}]+/gu,'_').replace(/_/g,(m,i,t)=>/\d/.test(t[i-1]||'')&&/\d/.test(t[i+1]||'')?'_':'');},
    _cmSleutel(f){const st=this._cmSchoon(f.adres),pl=this._cmSchoon(f.plaats),pc=String(f.postcode||'').replace(/\s+/g,'').toUpperCase();return st?st+'|'+(pc||'p:'+pl):pc?'|'+pc:pl?'|p:'+pl:'';},
    _cmWoon(f){if(f.woonadres){const a=this._cm.records.find(x=>x.id===f.woonadres);if(!a||a.type!=='adres')throw Error('Kies het adres opnieuw');this._cmKopieer(a.fields,f);return;}if(!String(f.adres||'').trim()&&!String(f.postcode||'').trim()&&!String(f.plaats||'').trim())return;const k=this._cmSleutel(f);let a=k&&this._cm.records.find(x=>x.type==='adres'&&this._cmSleutel(x.fields)===k);if(!a){const af={};this._cmKopieer(f,af);a={id:crypto.randomUUID(),type:'adres',label:(af.adres?[af.adres,af.plaats].filter(Boolean).join(', '):af.plaats||af.postcode||'Adres').slice(0,120),fields:af,revision:1};this._cm.records.push(a);this._cmEvent('create','masterdata',a,Object.keys(af));}f.woonadres=a.id;this._cmKopieer(a.fields,f);},
    masterScanSave(token,json,request){this._cmReply(token,request,()=>{
      const input=JSON.parse(json),all=this._cm.records,doc=all.find(r=>r.id===input.documentId),person=all.find(r=>r.id===input.personId);
      if(!doc||!person||doc.type!=='identiteit'||person.type!=='persoon'||doc.fields.persoon!==person.id)throw Error('Kies een gekoppelde persoon');
      if(doc.revision!==input.documentRevision||person.revision!==input.personRevision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');
      const updates=[];
      for(const [old,patch,allowed] of [[doc,input.document,['documentsoort','document','geldig','uitgifteland','afgifte','afgegevenDoor','categorieen']],[person,input.persoon,['naam','voornamen','geboortedatum','geslacht','nationaliteit','bsn']]]){
        const r=structuredClone(old);for(const [key,value] of Object.entries(patch)){if(!allowed.includes(key)||typeof value!=='string')throw Error('Ongeldige stamgegevens');r.fields[key]=value;}
        if(old===doc&&input.label!==undefined)r.label=input.label;
        if(!r.label.trim())throw Error('Vul een naam voor het overzicht in');
        if(old===doc||Object.keys(patch).length){r.revision++;updates.push(r);}
      }
      this._cm.records=all.map(r=>updates.find(u=>u.id===r.id)||r);
      for(const r of updates)this._cmEvent('update','masterdata',r,Object.keys(r.id===doc.id?input.document:input.persoon));
      this._cmContextRefresh();return {ok:true};
    });},
    masterDelete(token,id,revision,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');if(this._cm.records.some(x=>['persoon','vanPersoon','naarPersoon'].some(k=>x.fields[k]===id)))throw Error('Verwijder of ontkoppel eerst gekoppelde documenten, relaties of het app-profiel');if(this._cm.records.some(x=>x.type==='persoon'&&x.fields.woonadres===id))throw Error('Op dit adres woont nog iemand; kies bij die persoon eerst een ander adres');if(this._cm.records.some(x=>x.type==='formulier'&&Object.entries(x.fields).some(([k,v])=>cmRefType('formulier',k)&&v===id)))throw Error('Dit stamgegeven wordt gebruikt in vaste formuliergegevens; pas die eerst aan');this._cm.records=this._cm.records.filter(x=>x!==r);this._cmEvent('delete','masterdata',r);this._cmContextRefresh();return {ok:true};});},
    _cmBetween(r,from,to){const f=r.fields;if(f.vanPersoon===from&&f.naarPersoon===to)return f.relatie;if(f.naarPersoon!==from||f.vanPersoon!==to)return '';const inverse={kind:'ouder',zoon:'ouder',dochter:'ouder',ouder:'kind',vader:'kind',moeder:'kind',partner:'partner',expartner:'expartner',broerzus:'broerzus',broer:'broerzus',zus:'broerzus',grootouder:'kleinkind',opa:'kleinkind',oma:'kleinkind',kleinkind:'grootouder',kleinzoon:'grootouder',kleindochter:'grootouder',oomtante:'neefnicht',schoonouder:'schoonkind',schoonkind:'schoonouder',zwagerschoonzus:'zwagerschoonzus',familie:'familie',vriend:'vriend',collega:'collega',buur:'buur',huisgenoot:'huisgenoot',voogd:'pupil',pupil:'voogd',pleegouder:'pleegkind',pleegkind:'pleegouder',stiefouder:'stiefkind',stiefkind:'stiefouder'};return inverse[f.relatie]||'';},
    // Zoals MasterIdentity.known: Bekend bij de assistent staat bij de persoon; zonder keuze zoals vroeger via een gedeelde relatie met jezelf.
    _cmKnown(){const all=this._cm.records,me=all.find(r=>r.type==='profiel')?.fields.persoon||'',out=new Set();for(const x of all.filter(r=>r.type==='persoon'&&r.id!==me)){const c=x.fields.delen||'';if(c==='ja'){out.add(x.id);continue;}if(c||!me)continue;if(all.some(r=>r.type==='relatie'&&r.fields.delen==='ja'&&this._cmBetween(r,me,x.id)))out.add(x.id);}return out;},
    // Zoals MasterIdentity.app: vinkjes van Wat weet de assistent? (leeg = aan, behalve de woonplaats).
    _cmContextRefresh(){const all=this._cm.records,p=all.find(r=>r.type==='profiel'),me=all.find(r=>r.type==='persoon'&&r.id===p?.fields.persoon),name=r=>[r.fields.voornamen,r.fields.naam].filter(Boolean).join(' ')||r.label,call=r=>r.fields.roepnaam||name(r),brief=r=>({id:r.id,name:name(r),callname:call(r),context:r.fields.context||''}),ai=k=>{const v=p?.fields[k]||'';return v?v==='ja':k!=='aiWoonplaats';};
      const extra=(o,x)=>{const f=x.fields;if(ai('aiGeboorte')&&f.geboortedatum)o.geboortedatum=f.geboortedatum;if(ai('aiWoonplaats')&&f.plaats)o.plaats=f.plaats;if(ai('aiContact')&&f.contact)o.contact=f.contact;if(ai('aiDocumenten')){const d=all.filter(r=>r.type==='identiteit'&&r.fields.persoon===x.id).slice(0,10).map(r=>({soort:r.fields.documentsoort||'document',...(r.fields.geldig?{geldig:r.fields.geldig}:{})}));if(d.length)o.documents=d;}return o;};
      let data={};if(p?.fields.delen==='ja'&&me){const weet={},known=this._cmKnown();for(const k of ['aiStatus','aiGeboorte','aiDocumenten','aiWoonplaats','aiContact'])weet[k]=ai(k);data={self:extra(brief(me),me),context:p.fields.context||'',people:[],weet};
        // Zoals MasterIdentity.shared: een relatie met vroeger "nee" alleen als je de anderen erin zelf aanzette
        const deel=r=>r.fields.delen!=='nee'||[r.fields.vanPersoon,r.fields.naarPersoon].every(id=>id===me.id||all.find(x=>x.id===id)?.fields.delen==='ja');
        for(const person of all.filter(r=>r.type==='persoon'&&known.has(r.id))){const rel=all.filter(r=>r.type==='relatie'&&deel(r)).map(r=>({role:this._cmBetween(r,me.id,person.id),detail:r.fields.toelichting,status:r.fields.status})).filter(r=>r.role);const o={...brief(person),relations:[...new Set(rel.map(r=>r.role))],detail:rel.map(r=>r.detail).filter(Boolean).join('; ')},st=[...new Set(rel.map(r=>r.status).filter(Boolean))];if(ai('aiStatus')&&st.length)o.status=st;data.people.push(extra(o,person));}
        const links=all.filter(r=>r.type==='relatie'&&deel(r)&&known.has(r.fields.vanPersoon)&&known.has(r.fields.naarPersoon)).map(r=>{const a=all.find(x=>x.id===r.fields.vanPersoon),b=all.find(x=>x.id===r.fields.naarPersoon);return {naam:call(b),relatie:r.fields.relatie,van:call(a),...(ai('aiStatus')&&r.fields.status?{status:r.fields.status}:{})};});if(links.length)data.links=links;}
      this._cm.shared=data;if(typeof onAppIdentity==='function')onAppIdentity();},
    // Contacten zoals MasterContacts: _cm.contacts[opzoeksleutel] = {weergave, fields}; _cm.contactPerm false = geen toegang.
    _cmLive(key){const m=this._cm,c=(m.contacts||{})[key];if(m.contactPerm===false)return {toegang:false,gevonden:false};if(!c)return {toegang:true,gevonden:false};const f=c.fields||{};return {toegang:true,gevonden:true,weergave:c.weergave||'',...(f.telefoon?{telefoon:f.telefoon}:{}),...(f.email?{email:f.email}:{}),...(f.telefoons?{telefoons:f.telefoons}:{})};},
    masterContactPick(token,request){const m=this._cm;(m.contactPicks=m.contactPicks||[]).push(request);setTimeout(()=>{if(!m.open||token!==m.token){onMasterContactPicked({request,token,error:'Ontgrendel de stamgegevens opnieuw'});return;}if(m.contactPerm===false){onMasterContactPicked({request,token,denied:true,error:'Geen toegang tot Contacten. Je kunt die geven bij Android-instellingen → Apps → Tools → Rechten.'});return;}if(m.contactCancel){onMasterContactPicked({request,token,cancel:true});return;}const key=m.contactPick||Object.keys(m.contacts||{})[0],c=(m.contacts||{})[key];if(!c){onMasterContactPicked({request,token,error:'Dit contact kan niet worden gekoppeld'});return;}onMasterContactPicked({request,token,contact:{contact:key,fields:{...c.fields,...(c.weergave?{weergave:c.weergave}:{})}}});},m.contactDelay||20);},
    masterContactAction(token,id,what,request){this._cmReply(token,request,()=>{if(!['bel','bericht','contact'].includes(what))throw Error('Ongeldige stamgegevens');const r=this._cm.records.find(r=>r.id===id);if(!r||r.type!=='persoon')throw Error('Kies een gekoppelde persoon');this._cmEvent('contact_use','masterdata',r,[what==='contact'?'contact':'telefoon']);const key=r.fields.contact||'';if(what==='contact'){if(!key)throw Error('Deze persoon is niet aan een contact gekoppeld');(this._cm.intents=this._cm.intents||[]).push({what,key});return {ok:true};}const number=this._cmDialable(key&&this._cmLive(key).telefoon||r.fields.telefoon||'');if(!number)throw Error('Geen telefoonnummer bekend');(this._cm.intents=this._cm.intents||[]).push({what,number});return {ok:true};});},
    // Zoals MasterStore.aboutMove: tekst over jezelf naar Over mij (assistent) of weg.
    _cmAboutMove(mode){const m=this._cm,all=m.records,p=all.find(r=>r.type==='profiel');if(!p)return {moved:false};const me=all.find(r=>r.id===p.fields.persoon),holders=[me,p].filter(r=>r&&(r.fields.context||'').trim());if(!holders.length)return {moved:false};if(mode==='vanzelf'&&p.fields.delen!=='ja')return {moved:false,wacht:true};if(mode!=='wis'){const A=this._ai,now=((A.cfg||{}).about||'').trim();let joined=now;for(const t of [...new Set(holders.map(r=>r.fields.context.trim()))])if(!now.includes(t))joined+=(joined?'\n':'')+t;if(joined.length>1000)return {moved:false,wacht:true,teLang:true};A.cfg=Object.assign({},this._aiCfgDef,A.cfg,{about:joined});}for(const r of holders){delete r.fields.context;r.revision++;this._cmEvent(mode==='wis'?'about_clear':'about_move','masterdata',r,['context']);}return {moved:true};},
    // Zoals MasterContacts.dialable: cijfers met hooguit een + vooraan, nooit een code met * of #
    _cmDialable(s){s=s==null?'':String(s);if(/[*#]/.test(s))return '';const t=s.trim().replace(/^[^0-9+]+/,'').replaceAll('(0)','');let d=t.replace(/[^0-9]/g,'');if(t.startsWith('00')&&d.length>2)d='+'+d.slice(2);else if(t.startsWith('+')&&d)d='+'+d;const n=d.replace('+','').length;return n<3||n>15?'':d;},
    masterAboutMove(token,mode,request){this._cmReply(token,request,()=>{if(!['verplaats','wis'].includes(mode))throw Error('Ongeldige stamgegevens');if(mode!=='wis'&&window.__testPlay)throw Error('Deze functie zit niet in de Play-versie');const r=this._cmAboutMove(mode);if(r.moved)this._cmContextRefresh();return r;});},
    appIdentity(){return JSON.stringify(this._cm.shared||{});},
    masterFormRelation(token,child,companion,role,request){this._cmReply(token,request,()=>{const codes=[...new Set(this._cm.records.filter(r=>r.type==='relatie').map(r=>this._cmBetween(r,child,companion)).filter(Boolean))];return {relation:codes.length===1?codes[0]:''};});},
    masterPhotoPick(token,id,revision,side,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(!r||r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');setTimeout(()=>{const canvas=document.createElement('canvas');canvas.width=100;canvas.height=60;canvas.getContext('2d').fillRect(0,0,100,60);this._cm.photo={id,revision,side,image:canvas.toDataURL('image/jpeg')};if(this._cm.slowPick){this._cm.open=false;onMasterLocked(++this._cm.generation);onMasterPhotoPicked({request,picked:true});}else{onMasterPhotoPicked({request,picked:true,direct:true});setTimeout(()=>{const token=this._cm.token;if(this._cm.lateLock){this._cm.open=false;onMasterLocked(++this._cm.generation);return;}/* zoals Java: het verwerken loopt door; na ontgrendelen bewaart masterOpen het (_cmPhoto) */const photo=this._cmPhoto();if(photo)onMasterPhotoDone({request,token,photo});},this._cm.photoDelay||20);}},15);return {picking:true};});},
    masterIdCopySource(token,id,revision,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(!r||r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');if(r.type!=='identiteit')throw Error('Kaartfoto’s horen bij een identiteitsdocument');const sides=['front','back'].filter(x=>r.images?.[x]);if(!sides.length)throw Error('Voeg eerst een foto van het document toe');this._cmEvent('photo_view','idcopy',r,sides);this._idcMaster=sides.length;return {pages:sides.length,soort:r.fields.documentsoort||'',sides:sides.join(',')};});},
    masterPhotoBewerk(token,id,revision,side,ops,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(!r||r.type!=='identiteit')throw Error('Kaartfoto’s horen bij een identiteitsdocument');if(r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');if(!r.images?.[side])throw Error('Voeg eerst een foto van het document toe');const o=JSON.parse(ops);if(o.vlakken&&o.vlakken.length)throw Error('Ongeldige bewerking');this._cm.bewerkt=(this._cm.bewerkt||[]).concat([{id,side,ops:o}]);this._cm.oud=this._cm.oud||[];this._cm.oud.push({n:this._cm.oud.length+1,id,side,t:Date.now(),image:r.images[side]});r.revision++;this._cmEvent('photo_edit','masterdata',r,[side]);return {id,revision:r.revision,side};});},
    masterPhotoVersies(token,id,request){this._cmReply(token,request,()=>{const l=(this._cm.oud||[]).filter(v=>v.id===id).reverse(),k=side=>l.filter(v=>v.side===side).map(v=>({n:v.n,t:v.t}));return {id,front:k('front'),back:k('back')};});},
    masterPhotoVersie(token,id,side,n,request){this._cmReply(token,request,()=>{const v=(this._cm.oud||[]).find(v=>v.id===id&&v.side===side&&v.n===n);if(!v)throw Error('Deze versie bestaat niet meer');const r=this._cm.records.find(r=>r.id===id);this._cmEvent('photo_view','masterdata',r,[side]);return {id,side,n,image:v.image};});},
    masterPhotoTerug(token,id,revision,side,n,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(!r||r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');const i=(this._cm.oud||[]).findIndex(v=>v.id===id&&v.side===side&&v.n===n);if(i<0)throw Error('Deze versie bestaat niet meer');const v=this._cm.oud.splice(i,1)[0];this._cm.oud.push({n:Math.max(0,...this._cm.oud.map(x=>x.n),v.n)+1,id,side,t:Date.now(),image:r.images[side]});r.images[side]=v.image;r.revision++;this._cm.terug=(this._cm.terug||0)+1;this._cmEvent('photo_restore','masterdata',r,[side]);return {id,revision:r.revision,side};});},
    masterPhotoRead(token,id,revision,side,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(!r||r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');this._cmEvent('photo_view','masterdata',r,[side]);return {id,revision,side,image:r.images?.[side]||''};});},
    masterPhotoDelete(token,id,revision,side,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(!r||r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');delete r.images[side];r.revision++;this._cmEvent('photo_delete','masterdata',r,[side]);return {id,revision:r.revision};});},
    masterPhotoCancel(){this._cm.photo=null;this._cm.keuzeReview=null;},
    masterPhotoScan(token,id,revision,side,request){this.masterPhotoRescan(token,id,revision,side,false,request);},
    // Grondig: _cm.herkendGrondig (als gezet) in plaats van _cm.herkend; diag uit _cm.diag (alleen ja/nee en aantallen, zoals Java).
    // Zoals MasterBridge: herkennen meldt Voortgang "kaartfoto" (tot hooguit 30 of 75 s), klaar vóór het antwoord.
    masterPhotoRescan(token,id,revision,side,grondig,request){const vg={soort:'kaartfoto',bestand:1,bestanden:1};onVoortgang({...vg,stap:'herkennen',gedaan:0,totaal:grondig?75000:30000});this._cmReply(token,request,()=>{onVoortgang({...vg,klaar:true});const m=this._cm,r=m.records.find(r=>r.id===id);if(!r||r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');if(r.type!=='identiteit')throw Error('Kaartfoto’s horen bij een identiteitsdocument');this._cmEvent('photo_scan','masterdata',r,[side]);(m.scans=m.scans||[]).push([side,!!grondig]);const found=grondig&&m.herkendGrondig!==undefined?m.herkendGrondig:m.herkend;return {id,side,diag:this._cmDiag(grondig),...(r.images?.[side]&&found?{herkend:found}:{})};});},
    _cmDiag(grondig){return {regels:0,rijbewijs:false,onderregel:false,donker:false,glans:false,onscherp:false,tijd:false,...(this._cm.diag||{}),grondig:!!grondig};},
    // Nabootsing van herkennen uit een foto: de test zet Android._cm.herkend (wat MrzOcr zou vinden).
    // Zoals MasterPhotos.saveReview: één of twee gekozen foto's (nummers); twee = voor- en achterkant op één document
    masterScanChoose(token,id,gekozen,request){this._cmReply(token,request,()=>{
      const m=this._cm,job=m.keuzeReview;
      if(!job||id!==job.reviewId)throw Error('Kies het bestand opnieuw.');
      let k=JSON.parse(gekozen);m.vast=false;if(k&&!Array.isArray(k)&&typeof k==='object'){m.vast=k.vast===true;k=k.fotos;}if(job.side!=='scan'&&Array.isArray(k)&&k.length>1)throw Error('Kies één foto');if(!Array.isArray(k)||k.length<1||k.length>2||new Set(k).size!==k.length||k.some(n=>!(n>=0&&n<job.fotos.length)))throw Error("Kies één of twee foto's");
      m.keuzeReview=null;m.gekozen=k;job.confirmed=true;job.both=k.length===2;
      job.image=job.fotos[k[0]].src;job.images=job.both?{front:job.fotos[k[0]].src,back:job.fotos[k[1]].src}:null;
      m.photo=job;return this._cmPhoto();
    });},
    masterScanPick(token,person,soort,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===person);if(!r||r.type!=='persoon')throw Error('Kies een gekoppelde persoon');if(!['','paspoort','identiteitskaart','rijbewijs','verblijfsdocument'].includes(soort))throw Error('Kies wat voor document het is');(this._cm.scanSoorten=this._cm.scanSoorten||[]).push(soort);this._cmEvent('scan','masterdata',r);setTimeout(()=>{const canvas=document.createElement('canvas');canvas.width=100;canvas.height=60;canvas.getContext('2d').fillRect(0,0,100,60);this._cm.photo={id:person,revision:0,side:'scan',soort,image:canvas.toDataURL('image/jpeg')};if(this._cm.slowPick){this._cm.open=false;onMasterLocked(++this._cm.generation);onMasterPhotoPicked({request,picked:true});}else{onMasterPhotoPicked({request,picked:true,direct:true});setTimeout(()=>{const token=this._cm.token;if(this._cm.lateLock){this._cm.open=false;onMasterLocked(++this._cm.generation);return;}/* zoals Java: het verwerken loopt door; na ontgrendelen bewaart masterOpen het (_cmPhoto) */const photo=this._cmPhoto();if(photo)onMasterPhotoDone({request,token,photo});},this._cm.photoDelay||20);}},15);return {picking:true};});},
    masterUse(token,id,revision,source,role,json,consent,request){this._cmReply(token,request,()=>{const r=this._cm.records.find(r=>r.id===id);if(r.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');const keys=JSON.parse(json),available=this._cmProjection(r,source,role),fields={};for(const k of keys){if(!Object.hasOwn(available,k))throw Error('Dit veld mag niet worden overgenomen');if(CM_SECRET.has(k)&&!consent)throw Error('Bevestig het overnemen van identiteitsgegevens');fields[k]=available[k];}this._cmEvent('use',source,r,keys,role);const grant=crypto.randomUUID();this._cm.grants.set(grant,source);return {record:r,fields,source,role,grant};});},
    // Nabootsing van MasterFormProfile.resolve: vaste gegevens opnieuw opbouwen uit de actuele stamgegevens.
    _cmOwnSignature(f){const me=this._cm.records.find(x=>x.type==='profiel')?.fields.persoon||'',role=this._cmFormSigner(f);if(role&&me&&f[role]!==me)throw Error('Je bewaarde handtekening is van jou: kies bij Vaste gegevens → Ondertekenen de begeleider die jij bent');},
    _cmFormSigner(f){const role=f.handtekening||'';return /^begeleider[12]$/.test(role)&&f.alleen!=='ja'&&f[role]?role:'';},
    _cmFormRequired(f){if(!f.kind)throw Error('Kies in de vaste gegevens het kind dat reist');if(!f.gever1)throw Error('Kies in de vaste gegevens wie toestemming geeft');if(f.alleen!=='ja'&&!f.begeleider1)throw Error('Kies in de vaste gegevens wie meereist, of kies dat het kind alleen reist');},
    masterFormProfile(token,id,revision,consent,request){this._cmReply(token,request,()=>{const all=this._cm.records,p=all.find(r=>r.id===id);if(!p||p.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');const f=p.fields,alone=f.alleen==='ja',bsn=f.bsnInvullen==='ja';this._cmFormRequired(f);const get=(x,type)=>{const r=all.find(r=>r.id===x);if(!r)throw Error('Deze stamgegevens bestaan niet meer');if(r.type!==type)throw Error(type==='persoon'?'Kies een gekoppelde persoon':'Een gekozen stamgegeven heeft niet de juiste soort');return r;};const values={alleen:alone?'ja':'nee',tweedeBegeleider:!alone&&f.begeleider2?'ja':'nee',tweedeGever:f.gever2?'ja':'nee'},relations={};let omitted=false;const place=f.tekenplaats||'',signer=this._cmFormSigner(f);this._cmOwnSignature(f);if(signer)values[signer+'-handtekening']='ja';this._cmEvent('use','formulieren',p,['formulier',...(place&&!alone?['tekenplaats']:[]),...(signer?['handtekening']:[])],'vast');for(const role of ['kind','begeleider1','begeleider2','gever1','gever2']){if(alone&&role.startsWith('begeleider')||!f[role])continue;const person=get(f[role],'persoon');const proj=this._cmProjection(person,'formulieren',role);if(role==='kind')delete proj.initialen;else delete proj.voornamen;if(!role.startsWith('gever'))for(const k of ['adres','postcode','plaats','telefoon'])delete proj[k];if(proj.bsn&&!(bsn&&consent)){delete proj.bsn;if(bsn)omitted=true;}if(role!=='kind'&&!proj.initialen&&person.fields.voornamen)proj.initialen=person.fields.voornamen.trim().split(/\s+/).filter(x=>/^\p{L}/u.test(x)).map(x=>[...x][0].toUpperCase()+'.').join('');if(!proj.initialen)delete proj.initialen;for(const [k,v] of Object.entries(proj))values[role+'-'+k]=v;this._cmEvent('use','formulieren',person,Object.keys(proj),role);const doc=f[role+'Document'];if(doc){if(!consent)omitted=true;else{const d=get(doc,'identiteit');if(d.fields.persoon!==f[role])throw Error('Kies een reisdocument dat bij de gekozen persoon hoort');for(const k of ['document','geldig'])if(d.fields[k])values[role+'-'+k]=d.fields[k];this._cmEvent('use','formulieren',d,['document','geldig'],role);}}const org=role.startsWith('gever')&&f[role+'Instelling']&&get(f[role+'Instelling'],'organisatie');if(org&&org.fields.naam){values[role+'-instelling']=org.fields.naam;this._cmEvent('use','formulieren',org,['instelling'],role);}if(role.startsWith('begeleider')){if(place)values[role+'-tekenplaats']=place;let code=f[role+'Relatie']||'';if(!code){const matches=all.filter(r=>r.type==='relatie'&&this._cmBetween(r,f.kind,f[role]));matches.forEach(r=>this._cmEvent('relation_use','formulieren',r,['relatie'],role));const codes=[...new Set(matches.map(r=>this._cmBetween(r,f.kind,f[role])))];if(codes.length===1)code=codes[0];}if(code)relations[role]=code;}}const grant=crypto.randomUUID();this._cm.grants.set(grant,'formulieren');return {values,relations,omitted,record:{id:p.id,label:p.label,type:p.type,revision:p.revision},grant};});},
    // Nabootsing van MasterFormProfile.expiry: documenten die vóór of binnen zes maanden na de laatste reisdag verlopen.
    masterFormExpiry(token,id,revision,van,tot,consent,request){this._cmReply(token,request,()=>{const all=this._cm.records,p=all.find(r=>r.id===id);if(!p||p.revision!==revision)throw Error('Deze gegevens zijn intussen gewijzigd; laad ze opnieuw');if(p.type!=='formulier')throw Error('Kies vaste formuliergegevens');const iso=/^\d{4}-\d{2}-\d{2}$/;if(!iso.test(tot||'')||!iso.test(van||''))throw Error('Vul een geldige datum in');const f=p.fields,[y,m,d]=tot.split('-').map(Number),e=new Date(Date.UTC(y,m-1+6,1)),last=new Date(Date.UTC(e.getUTCFullYear(),e.getUTCMonth()+1,0)).getUTCDate(),limit=e.getUTCFullYear()+'-'+String(e.getUTCMonth()+1).padStart(2,'0')+'-'+String(Math.min(d,last)).padStart(2,'0'),warnings=[];for(const role of ['kind','begeleider1','begeleider2','gever1','gever2']){if(f.alleen==='ja'&&role.startsWith('begeleider')||!f[role]||!f[role+'Document'])continue;const doc=all.find(r=>r.id===f[role+'Document']);if(!doc||doc.type!=='identiteit'||doc.fields.persoon!==f[role])continue;this._cmEvent('expiry_check','formulieren',doc,['geldig'],role);const g=doc.fields.geldig;if(!g)continue;const niveau=role.startsWith('gever')?(g<van?'verlopen':''):g<tot?'voor':g<limit?'kort':'';if(niveau)warnings.push({role,label:doc.label,niveau,...(consent?{geldig:g}:{})});}return {warnings};});},
    masterApplied(token,grant){const m=this._cm,source=m.grants.get(grant);m.grants.delete(grant);if(!m.open||token!==m.token||!source)return false;m[source==='idcopy'?'id':'form']=true;return true;},
    masterReleaseForm(){this._cm.form=false;},
    pdfFormAi(token,json,request){if(this._pdf.formAiError)return this._pdf.formAiError;const input=JSON.parse(json);this._pdf.formAi={token,input,request};setTimeout(()=>{if(this._pdf.formAiCancelled===request)return;const rows=this._pdf.formAiRows||input.fields.flatMap(f=>{for(const s of input.sources)for(const b of f.sources)if(s.role===b.role&&s.fields[b.key])return [{id:f.id,value:s.fields[b.key],source:s.label,sourceType:'record'}];return [];});onPdfFormAi({token,request,fields:rows});},this._pdf.formAiDelay||60);return '';},
    pdfFormAiCancel(request){this._pdf.formAiCancelled=request;},
    masterAudit(token,before,request){this._cmReply(token,request,()=>{if(!before)this._cmEvent('audit','masterdata');const end=before?before-1:this._cm.events.length,start=Math.max(1,end-99);return {events:this._cm.events.filter(e=>e.seq>=start&&e.seq<=end),before:start,more:start>1};});},
    masterReset(confirmation,request){setTimeout(()=>{if(confirmation!=='WISSEN'){onMasterReply({request,error:'Wissen geannuleerd'});return;}this._cm.records=[];this._cm.events=[];this._cm.open=false;this.masterPhotoCancel();this._cmContextRefresh();onMasterReset();onMasterReply({request,reset:true});},30);},
    _bank: { open: false, data: null, saves: 0, calls: [], ai: [], secure: false, uitkomst: '', aiKlaar: true, ontgrendelFout: '' },
    _bankVoorbeeld(){
      const tx = [], acc = 'NL20INGB0001234567', spaar = 'NL55INGB0009876543';
      let n = 0;
      const add = (d, a, cp, ds, ci, extra) => tx.push(Object.assign({ id: 'id' + (n++), acc, d, a, cp, ci: ci || '', ds: ds || '', ty: '', src: 'ING', in: 1 }, extra || {}));
      for (const m of ['2026-08', '2026-09', '2026-10']) {
        add(m + '-01', -125000, 'Woonstichting Rotterdam', 'Huur ' + m, 'NL11WONI0000000001');
        add(m + '-03', -1399, 'Netflix International B.V.', 'Netflix maand', '');
        add(m + '-05', -2345, 'ALBERT HEIJN 1234', 'Pasvolgnr 008', '');
        add(m + '-12', -6710, 'Jumbo Rotterdam', '', '');
        add(m + '-15', -8950, 'Vattenfall Klantenservice', 'Termijnbedrag', '');
        add(m + '-20', -20000, 'Mijn spaarrekening', 'Sparen', spaar);
        add(m + '-25', 310000, 'Werkgever B.V.', 'Salaris', 'NL39RABO0300065264');
        add(m + '-26', -4500, 'Restaurant De Kade', '', '');
      }
      add('2026-10-28', -4999, '<img src=x onerror=alert(1)>', 'Bestelling <b>vet</b>', '');
      add('2026-10-29', -3200, 'Kapper Knip', 'Knipbeurt', '');
      add('2026-10-30', 2500, 'bol.com', 'Retour', '');
      tx.forEach((t, i) => { t.b = 500000 + i * 100; });
      return { v: 1, tx, imports: [{ t: 1, bank: 'ING', format: 'CSV', nieuw: tx.length, dubbel: 0, overgeslagen: 0, van: '2026-08-01', tot: '2026-10-30', rekeningen: [acc] }] };
    },
    bankState(){ const b = this._bank; return JSON.stringify({ open: b.open, left: b.open ? 290000 : 0, data: !!b.data, sleutel: !!b.data || b.open, kwijt: false, ontgrendeling: true, hardware: true, slot: true,
      ai: { kan: true, klaar: b.aiKlaar, model: 'Klein en snel' } }); },
    /* Zoals Java: open na het slotscherm (_tslot.net; calls 'unlock') of met extra ontgrendelen uit (calls 'vanzelf';
     * _bank.lang = de telefoon is te lang geleden ontgrendeld: 'tijd'; zonder gegevens nog geen sleutel: 'vraag'); anders 'vraag' */
    bankOpen(){ const b = this._bank; if (b.open) { setTimeout(() => onBank(true), 0); return; } const net = this._tsNeem('bank');
      if (!net && this._tslot.aan.includes('bank')) { b.calls.push(['vraag']); setTimeout(() => onBank('vraag'), 0); return; }
      b.calls.push([net ? 'unlock' : 'vanzelf']);
      setTimeout(() => { if (!net && b.lang) { onBank('tijd'); return; } if (!net && !b.data) { onBank('vraag'); return; } if (b.ontgrendelFout) { onBank(b.ontgrendelFout); return; } b.open = true; onBank(true); }, 40); },
    bankLoad(){ const b = this._bank; if (!b.open) return '{"locked":true}'; return JSON.stringify({ left: 290000, store: b.data }); },
    bankSave(json){ const b = this._bank; if (!b.open) return 'Bankzaken is op slot'; const o = JSON.parse(json);
      if (b.data && (o.rev || 0) !== (b.data.rev || 0)) return 'Er is intussen iets geïmporteerd; het scherm is bijgewerkt. Doe je laatste wijziging nog eens.';
      o.rev = (o.rev || 0) + 1; b.data = o; b.saves++; return ''; },
    bankTouch(){ return this._bank.open ? '290000' : '0'; },
    bankLock(){ this._bank.open = false; this._bank.calls.push(['lock']); },
    bankLockHand(){ this._bank.open = false; this._bank.calls.push(['lock', 'hand']); },
    bankWipe(){ const b = this._bank; if (!b.open) return 'Ontgrendel Bankzaken eerst'; b.data = null; b.open = false; b.calls.push(['wipe']); return ''; },
    bankSecure(on){ this._bank.secure = !!on; },
    bankImport(wis){ const b = this._bank; b.calls.push(['import', !!wis]); setTimeout(() => {
      const nieuw = !b.data; if (nieuw) b.data = this._bankVoorbeeld(); b.data.rev = (b.data.rev || 0) + 1;
      onBankImport(({ bestanden: [{ naam: 'NL20INGB_aug-okt.csv', ok: true, sum: { bank: 'ING', nieuw: nieuw ? b.data.tx.length : 0, dubbel: nieuw ? 0 : b.data.tx.length, overgeslagen: 0, van: '2026-08-01', tot: '2026-10-30' }, gewist: !!wis }, { naam: 'foto.jpg', ok: false, fout: 'Dit bestand herken ik niet' }], ok: 1, gewist: wis ? 1 : 0 })); }, 80); },
    bankBanken(){ return JSON.stringify([{ id: 'rabobank', naam: 'Rabobank', robot: true, uitleg: 'Rabo App → Rekeningen → Transacties downloaden', appNaam: 'Rabo App' },
      { id: 'ing', naam: 'ING', robot: false, uitleg: 'Mijn ING → Af- en bijschrijvingen downloaden', appNaam: '' }, { id: 'anders', naam: 'Een andere bank', robot: false, uitleg: 'CAMT.053, MT940 of CSV', appNaam: '' }]); },
    bankKoppel(id, van){ const b = this._bank; if (!b.open) return 'Bankzaken is op slot'; b.calls.push(['koppel', id, van]); return ''; },
    bankKoppelUitkomst(){ const u = this._bank.uitkomst; this._bank.uitkomst = ''; return u; },
    bankAi(json){ const b = this._bank; if (!b.open) return 'Bankzaken is op slot'; const r = JSON.parse(json); b.ai.push(r);
      const ant = r.mode === 'categorie' ? '1: Persoonlijke verzorging\n2: Uit eten & drinken\n3: Iets wat niet bestaat' : r.mode === 'samenvatting' ? 'Je gaf deze periode € 1.500 uit. Tip: kijk naar je \u003cscript>abonnementen\u003c/script>.' : 'Je gaf het meeste uit aan Wonen.';
      setTimeout(() => { onBankAiStatus('Model laden…'); }, 20);
      setTimeout(() => { onBankAiStatus(''); onBankAiToken(ant.slice(0, 10)); }, 60);
      setTimeout(() => { onBankAiToken(ant.slice(10)); onBankAiDone({}); }, 120);
      return ''; },
    bankAiCancel(){ this._bank.calls.push(['aiStop']); },
    // Toiletten en douches: bronnen, scannen, zoeken dichtbij, de eigen laag en OpenStreetMap-notities
    _wc: { ingesteld: false, calls: [], zone: false, scanFout: '', ophaalFout: '', t: 0,
      sjablonen: /* TOILETTEN_SJABLONEN */ [],
      bronnen: null, toestand: {}, cache: {},
      data: {
        'osm-nl': [['n101', 51.92310, 4.48700, 'toilet', 1 | 8 | 32, 'Toilet Binnenrotte', 'Mo-Su 08:00-20:00'], ['n102', 51.92000, 4.47600, 'toilet', 1 | 8 | 512, '', ''],
          ['n103', 51.92450, 4.47200, 'tank', 1 | 4 | 256, 'Shell Weena', '24/7'], ['n104', 51.91800, 4.48500, 'douche', 2 | 16, 'Douches Zwembad', ''],
          ['w105', 51.92440, 4.46900, 'station', 1 | 16 | 32 | 128, 'Rotterdam Centraal', '24/7'], ['n106', 52.07900, 4.31100, 'toilet', 1 | 8, 'Toilet Plein', '']],
        'den-haag-openbaar': [['g1', 52.07901, 4.31102, 'toilet', 1 | 8 | 32, 'Plein, Den Haag', 'ma-zo 7-23'], ['g2', 52.08000, 4.30000, 'toilet', 1 | 16, 'Kerkplein', '']] },
      eigen: { wijzig: {}, afgewezen: {}, toegevoegd: {} }, eigenKapot: false, gedeeld: {} },
    _wcBronnen(){ const W = this._wc; return W.bronnen || W.sjablonen.filter(s => s.standaard).map(s => Object.assign({}, s, { id: s.sjabloon })); },
    _wcM(la1, lo1, la2, lo2){ const r = Math.PI / 180, a = Math.sin((la2 - la1) * r / 2) ** 2 + Math.cos(la1 * r) * Math.cos(la2 * r) * Math.sin((lo2 - lo1) * r / 2) ** 2; return 2 * 6371000 * Math.asin(Math.min(1, Math.sqrt(a))); },
    _wcIndex(){
      const W = this._wc, pt = [], op = {}, groep = (s, f) => (f & 1) ? 't' : 'd';
      for (const b of this._wcBronnen()) { if (b.aan === false || !W.cache[b.id]) continue;
        for (const [e, la, lo, s, f, n, u] of W.cache[b.id]) { const k = b.id + ':' + e;
          const q = pt.find(p => !p.e && !p.b.includes(b.id) && groep(p.s, p.f) === groep(s, f) && this._wcM(la, lo, p.la, p.lo) <= 25);
          if (q) { q.keys.push(k); q.b.push(b.id); q.f |= f & (1 | 2 | 32 | 128 | 1024); if (!(f & 4)) q.f &= ~4; if (!q.n) q.n = n; if (!q.u) q.u = u; op[k] = q; continue; }
          const p = { k, la, lo, s, f, n, u, b: [b.id], keys: [k], notitie: '' }; pt.push(p); op[k] = p; } }
      const af = [];
      for (const [k, a] of Object.entries(W.eigen.afgewezen)) { const p = op[k]; if (p) p.af = true; af.push(Object.assign({}, a, { k, gevonden: !!p })); }
      for (const [k, w] of Object.entries(W.eigen.wijzig)) { let p = op[k];
        if (!p) { p = { k, la: w.la, lo: w.lo, s: w.s, f: w.v.f, n: '', u: '', b: [k.split(':')[0]], keys: [k], weg: true }; pt.push(p); op[k] = p; }
        const nu = { s: p.s, f: p.f, n: p.n, u: p.u };
        if (!p.weg && (nu.s !== w.was.s || (nu.f & ~4) !== (w.was.f & ~4) || nu.n !== w.was.n || nu.u !== w.was.u)) p.bronNu = nu;
        p.uitBron = p.weg ? w.was : nu; Object.assign(p, { s: w.v.s, f: w.v.f, n: w.v.n, u: w.v.u, notitie: w.v.notitie || '', e: 'aangepast' }); }
      for (const [k, t] of Object.entries(W.eigen.toegevoegd)) {
        const b = pt.find(p => !p.e && !p.af && groep(p.s, p.f) === groep(t.s, t.f) && this._wcM(t.la, t.lo, p.la, p.lo) <= 25);
        const p = { k, la: t.la, lo: t.lo, s: t.s, f: t.f, n: t.n, u: t.u, notitie: t.notitie || '', b: [], keys: [k], e: 'toegevoegd', ib: b ? b.k : '' }; pt.push(p); op[k] = p; }
      return { pt, op, af };
    },
    _wcKort(p, d){ const o = { k: p.k, la: p.la, lo: p.lo, s: p.s, f: p.f, n: p.n, u: p.u, b: p.b.slice() }; if (d >= 0) o.d = Math.round(d);
      if (p.e) o.e = p.e; if (p.bronNu) o.nu = true; if (p.ib) o.ib = p.ib; if (p.weg) o.weg = true; if (p.af) o.af = true; return o; },
    _wcAantal(){ const e = this._wc.eigen; return { aangepast: Object.keys(e.wijzig).length, afgewezen: Object.keys(e.afgewezen).length, toegevoegd: Object.keys(e.toegevoegd).length, leesbaar: !this._wc.eigenKapot }; },
    wcState(){ const W = this._wc; let laatste = 0;
      const bronnen = this._wcBronnen().map(b => { const t = W.toestand[b.id] || {}; laatste = Math.max(laatste, t.lastOk || 0);
        return Object.assign({}, b, { toestand: t, volgende: b.aan === false || b.schema === 'uit' ? 0 : Date.now() + 3 * 864e5 }); });
      return JSON.stringify({ ingesteld: W.ingesteld, bezig: !!W.bezig, bronnen, laatste, sjablonen: W.sjablonen, eigen: this._wcAantal(),
        gedeeld: { aantal: Object.keys(W.gedeeld).length, open: Object.values(W.gedeeld).filter(g => g.status === 'open').length }, gegevens: Object.keys(W.cache).length > 0 }); },
    wcNear(lat, lon, filters){ this._wc.calls.push(['near', lat, lon]); const f = JSON.parse(filters || '{}'), ix = this._wcIndex();
      const l = ix.pt.filter(p => !p.af && (f.meestal || !(p.f & 4)) && (!f.toilet || (p.f & 1)) && (!f.douche || (p.f & 2)) && (!f.gratis || (p.f & 8)) && (!f.rolstoel || (p.f & 32)))
        .map(p => [p, this._wcM(lat, lon, p.la, p.lo)]).filter(([, d]) => d <= 50000).sort((a, b) => a[1] - b[1]).slice(0, f.max || 25);
      return JSON.stringify({ plekken: l.map(([p, d]) => this._wcKort(p, d)), totaal: ix.pt.length }); },
    wcPlek(k){ const W = this._wc, ix = this._wcIndex(), p = ix.op[k]; if (!p) return JSON.stringify({ error: 'Deze plek staat er niet meer' });
      const per = {}; this._wcBronnen().forEach(b => per[b.id] = b); let osm = '';
      const bronnen = p.keys.filter(x => !x.startsWith('eigen:')).map(x => { const id = x.split(':')[0], e = x.slice(id.length + 1), b = per[id] || {};
        if (b.soort === 'tools' && !osm) osm = 'https://www.openstreetmap.org/' + ({ n: 'node', w: 'way', r: 'relation' }[e[0]]) + '/' + e.slice(1);
        return { id, e, naam: b.naam || '', licentie: b.licentie || '', info: b.info || '' }; });
      const o = Object.assign(this._wcKort(p, -1), { notitie: p.notitie || '', bronnen, osm, gedeeld: ['afwijzing', 'wijziging', 'toevoeging'].filter(w => W.gedeeld[k + '|' + w]).map(w => Object.assign({}, W.gedeeld[k + '|' + w], { sleutel: k + '|' + w, url: 'https://www.openstreetmap.org/note/' + W.gedeeld[k + '|' + w].id })) });
      if (p.uitBron) o.uitBron = p.uitBron; if (p.bronNu) o.bronNu = p.bronNu; if (W.eigen.afgewezen[k]) o.afwijzing = W.eigen.afgewezen[k];
      return JSON.stringify(o); },
    wcBronBewaar(json){ const W = this._wc, b = JSON.parse(json);
      if (!String(b.naam || '').trim()) return JSON.stringify({ error: 'Geef de bron een naam' });
      if (!/^https:\/\/[^\s/?#@]+/i.test(b.url || '')) return JSON.stringify({ error: 'Het adres moet beginnen met https://' });
      if (!String(b.licentie || '').trim()) return JSON.stringify({ error: 'Vul de licentie of bronvermelding in (staat bij de gegevens)' });
      const l = this._wcBronnen().slice(); if (!b.id) { const v = b.sjabloon && b.sjabloon !== 'eigen' ? b.sjabloon : 'bron'; b.id = l.some(x => x.id === v) ? v + '-' + (++W.t) : v; }
      const i = l.findIndex(x => x.id === b.id); const n = Object.assign({ schema: 'week', weekdag: 2, dag: 1, tijd: '04:00', opnieuw: 6, wifi: true, aan: true, plek: 'toilet', velden: {}, regels: [] }, i >= 0 ? l[i] : {}, b);
      if (i >= 0) l[i] = n; else l.push(n); W.bronnen = l; W.ingesteld = true; W.calls.push(['bewaar', n.id]); return JSON.stringify(n); },
    wcBronWeg(id){ const W = this._wc; if (W.bezig) return JSON.stringify({ error: 'Even wachten: er loopt een scan' }); W.bronnen = this._wcBronnen().filter(b => b.id !== id); delete W.toestand[id]; delete W.cache[id]; W.ingesteld = true; W.calls.push(['weg', id]); return ''; },
    wcScan(id){ const W = this._wc; if (W.bezig) return 'Er loopt al een scan'; W.bezig = true; W.calls.push(['scan', id || '']);
      if (!W.ingesteld) { W.bronnen = this._wcBronnen(); W.ingesteld = true; }
      setTimeout(() => { const res = [];
        for (const b of this._wcBronnen()) { if (id ? b.id !== id : b.aan === false) continue;
          const t = W.toestand[b.id] = Object.assign({ log: [] }, W.toestand[b.id], { lastTry: Date.now() });
          if (W.scanFout) { t.fout = W.scanFout; res.push({ id: b.id, ok: false, fout: W.scanFout }); t.log.unshift({ t: Date.now(), ok: false, fout: W.scanFout }); continue; }
          const oud = W.cache[b.id] || [], nieuw = W.data[b.id] || [];
          const r = { id: b.id, ok: true, aantal: nieuw.length, nieuw: nieuw.filter(p => !oud.some(o => o[0] === p[0])).length, gewijzigd: 0, weg: oud.filter(o => !nieuw.some(p => p[0] === o[0])).length };
          W.cache[b.id] = nieuw.map(p => p.slice()); Object.assign(t, { lastOk: Date.now(), fout: '', aantal: r.aantal, nieuw: r.nieuw, gewijzigd: 0, weg: r.weg, datum: '2026-11-03' });
          t.log.unshift({ t: Date.now(), ok: true, aantal: r.aantal, nieuw: r.nieuw, gewijzigd: 0, weg: r.weg }); t.log = t.log.slice(0, 10); res.push(r); }
        W.bezig = false; onWcScan({ id: id || '', resultaat: res }); }, W.scanMs || 120); return ''; },
    wcBewaar(json){ const W = this._wc, i = JSON.parse(json); if (W.eigenKapot) return JSON.stringify({ error: 'Je eigen wijzigingen zijn niet leesbaar; er is niets overschreven' });
      let f = (i.f || 1) & ~4; if (!(f & 3)) f |= i.s === 'douche' ? 2 : 1; if (f & 8) f &= ~16; if (f & 32) f &= ~64;
      const v = { s: i.s || 'toilet', f, n: String(i.n || '').slice(0, 80), u: String(i.u || '').slice(0, 200), notitie: String(i.notitie || '').slice(0, 300) };
      let k = i.k || ''; W.calls.push(['bewaarPlek', k, v]);
      if (!k || k.startsWith('eigen:')) { if (!k) k = 'eigen:' + (++W.t).toString(16).padStart(12, '0'); const oud = W.eigen.toegevoegd[k] || {};
        W.eigen.toegevoegd[k] = Object.assign(v, { la: i.la != null ? i.la : oud.la, lo: i.lo != null ? i.lo : oud.lo, t: Date.now() }); return JSON.stringify({ k }); }
      const p = this._wcIndex().op[k]; if (!p) return JSON.stringify({ error: 'Deze plek staat niet meer in de bron' });
      const was = (!i.houden && W.eigen.wijzig[k] && W.eigen.wijzig[k].was) || p.uitBron || { s: p.s, f: p.f, n: p.n, u: p.u };
      if ((was.f & 4) && !i.zeker && (v.f & 1)) v.f |= 4;
      if (v.s === was.s && v.f === was.f && v.n === was.n && v.u === was.u && !v.notitie) { delete W.eigen.wijzig[k]; return JSON.stringify({ k }); }
      W.eigen.wijzig[k] = { la: p.la, lo: p.lo, s: was.s, t: Date.now(), v, was }; delete W.eigen.afgewezen[k]; return JSON.stringify({ k }); },
    wcAfwijzen(k, reden, tekst){ const W = this._wc, p = this._wcIndex().op[k]; if (!['weg', 'dicht', 'prive', 'klanten', 'anders'].includes(reden)) return JSON.stringify({ error: 'Kies een reden' });
      if (!p) return JSON.stringify({ error: 'Deze plek staat niet meer in de bron' }); W.calls.push(['afwijzen', k, reden]);
      W.eigen.afgewezen[k] = { la: p.la, lo: p.lo, s: p.s, n: p.n, reden, tekst: String(tekst || '').slice(0, 300), t: Date.now() }; return ''; },
    wcTerug(k, wat){ const o = this._wc.eigen[wat]; this._wc.calls.push(['terug', k, wat]); if (!o || !o[k]) return JSON.stringify({ error: 'Niets veranderd: dit stond er al niet meer' }); delete o[k]; return ''; },
    wcEigen(){ const W = this._wc; if (W.eigenKapot) return JSON.stringify({ error: 'Je eigen wijzigingen zijn niet leesbaar; er is niets overschreven' }); const ix = this._wcIndex();
      return JSON.stringify({ aangepast: ix.pt.filter(p => p.e === 'aangepast').map(p => Object.assign(this._wcKort(p, -1), { t: W.eigen.wijzig[p.k].t })),
        toegevoegd: ix.pt.filter(p => p.e === 'toegevoegd').map(p => Object.assign(this._wcKort(p, -1), { t: W.eigen.toegevoegd[p.k].t })), afgewezen: ix.af,
        gedeeld: Object.entries(W.gedeeld).map(([s, g]) => Object.assign({}, g, { sleutel: s, url: 'https://www.openstreetmap.org/note/' + g.id })) }); },
    _wcNotitie(k, wat, opm){ const W = this._wc, ix = this._wcIndex(), p = ix.op[k]; if (!p && wat !== 'afwijzing') return { error: 'Deze plek staat er niet meer' };
      const r = this._wcNotitie2(k, wat, String(opm || '').trim(), p); if (!r.error && W.gedeeld[k + '|' + r.wat] && W.gedeeld[k + '|' + r.wat].status === 'open') return { error: 'Dit staat al open bij OpenStreetMap' }; return r; },
    _wcNotitie2(k, wat, opm, p){ const W = this._wc, slot = (opm ? 'Opmerking: ' + opm + '\n' : '') + '\nDoorgegeven met de app Tools (https://github.com/renevanes/renes-tools).';
      const osm = p && p.keys.some(x => x.startsWith('osm-nl:')) ? 'https://www.openstreetmap.org/node/' + p.keys.find(x => x.startsWith('osm-nl:')).slice(8) : '';
      if (wat === 'afwijzing') { const a = W.eigen.afgewezen[k]; if (!a) return { error: 'Wijs de plek eerst af' }; if (!osm) return { error: 'Deze plek staat niet in OpenStreetMap' };
        return { tekst: 'Deze plek klopt niet meer: ' + ({ weg: 'het toilet bestaat niet meer', dicht: 'het toilet is gesloten', prive: 'niet openbaar', klanten: 'alleen voor klanten', anders: 'anders' })[a.reden] + '.\n' + 'Object: ' + osm + '\n' + slot, la: a.la, lo: a.lo, wat, osm, voorstel: a.tekst || '' }; }
      if (wat === 'wijziging' && p.e !== 'aangepast') return { error: 'Pas de plek eerst aan' };
      if (wat === 'toevoeging' && p.e !== 'toegevoegd') return { error: 'Alleen je eigen plekken' };
      if (wat === 'wijziging' && !osm) wat = 'toevoeging';
      const b = p.uitBron || {}, leeg = wat === 'wijziging' && !opm && p.s === b.s && p.f === b.f && (p.n || '') === (b.n || '') && (p.u || '') === (b.u || '');
      return { tekst: (wat === 'wijziging' ? 'Klopt niet meer: ' + (p.n || 'toilet') + '\nNu: ' : 'Hier is een toilet dat nog niet op de kaart staat.\n') + (p.n ? 'Naam: ' + p.n + '\n' : '') + (osm ? 'Object: ' + osm + '\n' : '') + slot, la: p.la, lo: p.lo, wat, osm, voorstel: '', leeg }; },
    wcNotitie(k, wat, opm){ return JSON.stringify(this._wcNotitie(k, wat, opm)); },
    wcDoorgeven(k, wat, opm, getoond){ const W = this._wc, n = this._wcNotitie(k, wat, opm); if (n.error) return JSON.stringify(n);
      if (n.tekst !== getoond) return JSON.stringify({ error: 'De tekst is intussen veranderd: bekijk hem opnieuw' });
      if (n.leeg) return JSON.stringify({ error: 'Er is niets om door te geven: schrijf in de opmerking wat er niet klopt' }); W.calls.push(['doorgeven', k, n.wat, n.tekst]);
      setTimeout(() => { if (W.zone) { W.klembord = n.tekst; onWcGedeeld({ zone: true, url: 'https://www.openstreetmap.org/note/new#map=19/' + n.la + '/' + n.lo, k }); return; }
        const id = 4000000 + (++W.t); W.gedeeld[k + '|' + n.wat] = { k, wat: n.wat, id, t: Date.now(), status: 'open', gecontroleerd: Date.now(), la: n.la, lo: n.lo };
        onWcGedeeld({ ok: true, id, url: 'https://www.openstreetmap.org/note/' + id, k }); }, 80); return ''; },
    wcVergeet(sleutel){ delete this._wc.gedeeld[sleutel]; return ''; }
  };
})();

