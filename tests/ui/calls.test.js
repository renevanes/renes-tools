const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch(); const pg = await b.newPage({ viewport: { width: 390, height: 844 } });
  const errs = []; pg.on('pageerror', e => errs.push(e.message)); pg.on('console', m => { if (m.type()==='error') errs.push(m.text()); });
  await pg.goto('file://' + require('path').join(__dirname, 'ui', 'index.html'));
  await pg.waitForTimeout(400);
  await pg.screenshot({ path: __dirname + '/shots/calls-home.png' });
  await pg.click('#tile-calls'); await pg.waitForTimeout(300);
  await pg.screenshot({ path: __dirname + '/shots/calls-perm.png' });
  await pg.click('#calls-perm-btn'); await pg.waitForTimeout(500);
  await pg.screenshot({ path: __dirname + '/shots/calls-list.png' });
  await pg.click('#calls-filter button[data-f=missed]'); await pg.waitForTimeout(200);
  console.log('missed rows', await pg.$$eval('#calls-list button', x => x.length));
  await pg.fill('#calls-search', 'huis'); await pg.waitForTimeout(400);
  console.log('search rows', await pg.$$eval('#calls-list button', x => x.length));
  await pg.click('#calls-filter button[data-f=all]'); await pg.fill('#calls-search', ''); await pg.waitForTimeout(400);
  await pg.evaluate(() => { Android._wa.info.dest = true; });
  await pg.click('text=Oproepen exporteren'); await pg.waitForTimeout(1800);
  console.log('result', await pg.textContent('#calls-result'));
  await pg.screenshot({ path: __dirname + '/shots/calls-done.png' });
  // eindtijd = begin + duur (ook over middernacht)
  const span = await pg.evaluate(() => [fmtCallSpan({ date: new Date(2026, 9, 12, 20, 14).getTime(), duration: 17 * 60 + 2 }), fmtCallSpan({ date: new Date(2026, 9, 12, 23, 50).getTime(), duration: 1500 }), fmtCallSpan({ date: new Date(2026, 9, 12, 9, 0).getTime(), duration: 0 })]);
  console.log('span', JSON.stringify(span));
  if (!span[0].endsWith('20:14:00–20:31:02') || !/–di 00:15:00$/.test(span[1]) || span[2].includes('–')) errs.push('eindtijd fout: ' + span);
  const withDur = await pg.$$eval('#calls-list button time', x => x.map(e => e.textContent));
  console.log('rij', withDur[0]);
  if (!withDur.some(t => t.includes('–'))) errs.push('geen eindtijd in de lijst');
  const idx = await pg.evaluate(() => callsShown.findIndex(c => c.duration > 0 && c.number));
  await pg.click('#calls-list button >> nth=' + idx);
  // wacht tot het menu echt open is (onder belasting duurde dat soms langer dan 200 ms)
  await pg.waitForFunction(() => document.querySelector('#sheet.on') && /tot (\S+ )?\d\d:/.test(document.querySelector('#sheet-sub').textContent), null, { timeout: 5000 }).catch(() => {});
  const sub = await pg.evaluate(() => document.querySelector('#sheet-sub, #sheet .sub, #sheet small') ? document.querySelector('#sheet-sub, #sheet .sub, #sheet small').textContent : document.querySelector('#sheet').textContent);
  console.log('sheet', sub);
  // een gesprek over middernacht eindigt met de dag erbij ("tot ma 00:05:12"); de testbrug kiest de tijden willekeurig
  if (!/\d\d:\d\d:\d\d tot (\S+ )?\d\d:\d\d:\d\d/.test(sub)) errs.push('geen eindtijd in het menu');
  await pg.screenshot({ path: __dirname + '/shots/calls-end.png' });
  await pg.keyboard.press('Escape'); await pg.evaluate(() => { if (typeof closeSheet === 'function') closeSheet(); }); await pg.waitForTimeout(200);
  await pg.click('#calls-list button >> nth=0'); await pg.waitForTimeout(300);
  console.log('redial num', await pg.inputValue('#num'), await pg.textContent('#pname'));
  console.log('errors', errs);
  await b.close();
})();
