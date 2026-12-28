const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch();
  for (const scheme of ['light', 'dark']) {
    const pg = await b.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme });
    const errs = []; pg.on('pageerror', e => errs.push(e.message + ' ' + (e.stack||'').split('\n').slice(0,3).join(' | ')));
    await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html')); await pg.rust();
    // een notitie om te vinden
    await pg.evaluate(() => { const n = notesGet(); n.push({ id: 'n1', title: 'Boodschappen', text: '', items: [{ id: 'i1', text: 'Taart voor Piet', done: false }], updated: Date.now() }); });
    // zoeken via de knop bovenaan het startscherm
    await pg.click('#s-home .hsearch'); await pg.rust();
    await pg.rust();
    const fo = await pg.evaluate(() => document.activeElement.id);
    console.log('search tab', await pg.evaluate(() => current), 'focus', fo);
    if (fo === 'gs-q') errs.push('zoekveld kreeg vanzelf focus (toetsenbord)');
    await pg.evaluate(() => tabGo('search')); await pg.rust();
    if (await pg.evaluate(() => document.activeElement.id) === 'gs-q') errs.push('nogmaals Zoeken gaf het zoekveld focus');
    await pg.fill('#gs-q', 'p'); await pg.rust();
    console.log('1 char: results hidden', !(await pg.isVisible('#gs-res')), 'hint visible', await pg.isVisible('#gs-hint'));
    await pg.fill('#gs-q', 'piet'); await pg.waitForTimeout(80); // vast: vóór het zoeken in de telefoon (na 300 ms) staat alleen Notities er
    const meteen = await pg.$$eval('#gs-res h2', x => x.length);
    console.log('immediate', await pg.$$eval('#gs-res h2', x => x.map(e => e.innerText.replace(/\n/g, ' '))), 'hint hidden', !(await pg.isVisible('#gs-hint')));
    await pg.rust();
    console.log('groups', await pg.$$eval('#gs-res h2', x => x.map(e => e.innerText.replace(/\n/g, ' '))));
    if (!(meteen < await pg.$$eval('#gs-res h2', x => x.length))) errs.push('de eigen uitkomsten stonden er niet vóór die van de telefoon');
    console.log('marks', await pg.$$eval('#gs-res mark', x => x.length));
    await pg.screenshot({ path: __dirname + '/shots/gs-' + scheme + '.png', fullPage: true });
    // contact openen en terug
    await pg.click('#gs-res .gi[data-k="contacts"]'); await pg.rust();
    console.log('opened', await pg.evaluate(() => current));
    await pg.evaluate(() => goBack()); await pg.rust();
    console.log('back to', await pg.evaluate(() => current), 'query kept', await pg.inputValue('#gs-q'), 'results', await pg.isVisible('#gs-res'));
    // notitie openen
    await pg.click('#gs-res .gi[data-k="notes"]'); await pg.rust();
    console.log('note', await pg.evaluate(() => current), await pg.inputValue('#note-title'));
    await pg.evaluate(() => goBack()); await pg.rust();
    // "Alle 12" bij oproepen → het tabblad Oproepen in Zoeken; daar "Openen in Oproepen" → oproepen met zoekterm
    await pg.click('#gs-res .more[data-k="calls"]'); await pg.rust();
    console.log('more tab', await pg.evaluate(() => current), await pg.evaluate(() => gsTab));
    await pg.click('#gs-res .gs-open[data-k="calls"]'); await pg.rust();
    console.log('more', await pg.evaluate(() => current), await pg.inputValue('#calls-search'));
    await pg.evaluate(() => goBack()); await pg.rust();
    await pg.evaluate(() => gsTabNaar('alles')); await pg.rust();
    // gesprek openen op de juiste plek
    await pg.evaluate(() => { Android._tx.done[Android._txRecs[0].id] = true; });
    await pg.click('#gs-res .gi[data-k="tx"]'); await pg.rust();
    console.log('tx', await pg.evaluate(() => current));
    await pg.evaluate(() => goBack()); await pg.rust();
    // snel typen: oude resultaten tellen niet
    await pg.fill('#gs-q', 'xq'); await pg.rust(); await pg.fill('#gs-q', 'zzzz'); await pg.rust();
    console.log('latest query groups', await pg.$$eval('#gs-res h2', x => x.map(e => e.innerText.split('\n')[0].trim())));
    await pg.fill('#gs-q', 'ölkjh'); await pg.evaluate(() => Android.searchAll = function(q){ setTimeout(() => onSearchAll({ id: 99, q, done: true }), 50); return 99; }); await pg.fill('#gs-q', 'qwqw'); await pg.rust();
    console.log('nothing', await pg.textContent('#gs-res'));
    await pg.fill('#gs-q', ''); await pg.rust();
    console.log('cleared: hint back', await pg.isVisible('#gs-hint'), 'results hidden', !(await pg.isVisible('#gs-res')));
    await pg.evaluate(() => show('home')); await pg.evaluate(() => show('calls')); await pg.rust();
    console.log('tile open resets tool search', JSON.stringify(await pg.inputValue('#calls-search')));
    await pg.evaluate(() => goBack()); await pg.rust();
    await pg.click('#tabs button[data-t=search]'); await pg.fill('#gs-q', 'piet'); await pg.rust();
    console.log('back from search goes home', await pg.evaluate(() => goBack()), await pg.evaluate(() => current), 'tabs', await pg.isVisible('#tabs'));
    console.log('errors', errs);
  }
  await b.close();
})();
