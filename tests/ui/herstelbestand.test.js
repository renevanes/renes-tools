// Het herstelbestand van de authenticator (web/herstelbestand.html) in een echte browser, zonder app en zonder internet,
// met de vaste, verzonnen gegevens die ook WachtwoordHerstelTest (Java) opent: zo lezen beide hetzelfde formaat.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('fs'), os = require('os'), path = require('path'), crypto = require('crypto');
const WEB = path.join(__dirname, '..', '..', 'web');
(async () => {
  const vb = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'herstel', 'voorbeeld.json'), 'utf8'));
  const LEEG = '<script type="application/json" id="herstel-data">{}</script>';
  const sjabloon = fs.readFileSync(path.join(WEB, 'herstelbestand.html'), 'utf8').replace('/*QRCODE*/', () => fs.readFileSync(path.join(WEB, 'vendor', 'qrcode.js'), 'utf8'));
  assert(sjabloon.includes(LEEG));
  const met = g => sjabloon.replace(LEEG, () => LEEG.replace('{}', () => JSON.stringify(g)));
  const map = fs.mkdtempSync(path.join(os.tmpdir(), 'rt-herstel-'));
  const zet = (naam, html) => { const f = path.join(map, naam); fs.writeFileSync(f, html); return 'file://' + f; };
  const kapot = JSON.parse(JSON.stringify(vb.gegevens)); kapot.inhoud.ct = (kapot.inhoud.ct[0] === 'A' ? 'B' : 'A') + kapot.inhoud.ct.slice(1);
  const goed = zet('goed.html', met(vb.gegevens));
  const b = await chromium.launch();
  const errs = [];
  for (const colorScheme of ['light', 'dark']) for (const locale of ['nl-NL', 'en-GB']) {
    const ctx = await b.newContext({ viewport: { width: 390, height: 844 }, colorScheme, locale });
    const pg = await ctx.newPage(); pg.on('pageerror', e => errs.push(e.message));
    const buiten = []; pg.on('request', r => { if (!/^(file|data):/.test(r.url())) buiten.push(r.url()); });
    await pg.clock.install({ time: new Date(1111111085000) }); // de klok loopt door: nog 25 s in dezelfde halve minuut als 1111111109
    await pg.goto(goed);
    const nl = locale === 'nl-NL';
    assert.equal(await pg.textContent('#go'), nl ? 'Openen' : 'Open');
    const open = async code => { await pg.fill('#code', code); await pg.click('#go'); await pg.clock.runFor(100); await pg.waitForFunction(() => !document.querySelector('#go').disabled); };
    await open(vb.codes[0].replace(/.$/, x => x === 'A' ? 'B' : 'A'));
    assert.match(await pg.textContent('#msg'), nl ? /tikfout/ : /typo/);
    // Een andere, goed getypte code hoort niet bij dit bestand
    const T32 = '0123456789ABCDEFGHJKMNPQRSTVWXYZ', kaal = 'A'.repeat(23);
    await open(kaal + T32[crypto.createHash('sha256').update('rt-herstel-check:' + kaal).digest()[0] & 31]);
    assert.match(await pg.textContent('#msg'), nl ? /past niet/ : /does not match/);
    assert(await pg.isHidden('#open'));
    // Zoals iemand hem overtikt: kleine letters, spaties, o in plaats van 0
    await open(vb.codes[nl ? 1 : 4].toLowerCase().replace(/-/g, ' ').replace(/0/g, 'o').replace(/1/g, 'l'));
    assert(await pg.isVisible('#open') && await pg.isHidden('#slot'));
    assert.equal(await pg.$$eval('#lijst details', l => l.length), 5);
    const rij = t => pg.locator('#lijst details', { hasText: t }).first();
    // De codes van RFC 6238 op dit moment (1111111109): SHA-1 (6 cijfers), SHA-256 en SHA-512 (8 cijfers)
    assert.match(await rij('Voorbeeldwinkel').locator('.nu').textContent(), /^081 804/);
    assert.match(await rij('koffie').locator('.nu').textContent(), /^6808 4774/);
    assert.match(await rij('Zeldzaam 512').locator('.nu').textContent(), /^2509 1201/);
    assert.equal(await pg.$$eval('#lijst b', l => l.filter(x => x.children.length).length), 0, 'namen als tekst');
    assert(await rij('koffie').locator('b').textContent() === 'Écht: "thee" & <b>koffie</b> </script>');
    await pg.clock.runFor(27000);
    assert.match(await rij('Voorbeeldwinkel').locator('.nu').textContent(), /^050 471/, 'volgende code');
    // Uitgeklapt: sleutel, herstelcodes (gebruikte doorgestreept) en een QR-code voor een andere authenticator
    await rij('Voorbeeldwinkel').locator('summary').click();
    const m = await rij('Voorbeeldwinkel').locator('.meer').textContent();
    assert(m.includes('GEZD GNBV') && m.includes('aaaa-1111') && m.includes('bbbb-2222') && m.includes('voorbeeld.test/inloggen'));
    assert.equal(await rij('Voorbeeldwinkel').locator('.op').textContent(), 'bbbb-2222');
    await rij('Voorbeeldwinkel').getByText(nl ? 'QR-code tonen' : 'Show QR code').click();
    await pg.evaluate(fs.readFileSync(path.join(WEB, 'vendor', 'jsQR.js'), 'utf8') + ';window.jsQR = window.jsQR || self.jsQR;');
    const qr = await pg.evaluate(() => { const c = document.querySelector('.qr canvas'), v = document.createElement('canvas'); v.width = v.height = c.width + 80; const g = v.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, v.width, v.height); g.drawImage(c, 40, 40); const r = jsQR(g.getImageData(0, 0, v.width, v.height).data, v.width, v.height); return r && r.data; });
    assert.equal(qr, 'otpauth://totp/Voorbeeldwinkel:iemand%2Bwinkel%40voorbeeld.test?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&digits=6&period=30&algorithm=SHA1&issuer=Voorbeeldwinkel');
    await rij('Andere soort').locator('summary').click();
    assert((await rij('Andere soort').locator('.meer').textContent()).includes('steam://ABCDEFGH'));
    // Zoeken, taal wisselen op het slotscherm, sluiten vergeet alles
    await pg.fill('#zoek', 'zeldzaam'); assert.equal(await pg.$$eval('#lijst details', l => l.length), 1);
    await pg.fill('#zoek', 'bestaatniet'); assert(await pg.isVisible('#geen'));
    if (process.env.UI_BEELD) { await pg.fill('#zoek', ''); await pg.screenshot({ path: path.join(process.env.UI_BEELD, `herstel-${colorScheme}-${locale}.png`), fullPage: true }); }
    assert(await pg.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'past in de breedte');
    await pg.click('#dicht');
    assert(await pg.isHidden('#open') && !(await pg.textContent('#lijst')) && await pg.evaluate(() => inhoud === null));
    await pg.click('#taal'); assert.equal(await pg.textContent('#go'), nl ? 'Open' : 'Openen');
    // Vanzelf dicht na een tijd niets doen
    await open(vb.codes[2]); assert(await pg.isVisible('#open'));
    await pg.clock.runFor(16 * 60000); assert(await pg.isHidden('#open'));
    // Beschadigd, leeg en een nieuwere versie
    await pg.goto(zet('kapot.html', met(kapot))); await open(vb.codes[0]); assert.match(await pg.textContent('#msg'), nl ? /beschadigd/ : /damaged/);
    await pg.goto(zet('leeg.html', met({}))); await open(vb.codes[0]); assert.match(await pg.textContent('#msg'), nl ? /beschadigd/ : /damaged/);
    await pg.goto(zet('nieuwer.html', met({ ...vb.gegevens, v: 2 }))); await open(vb.codes[0]); assert.match(await pg.textContent('#msg'), nl ? /nieuwere/ : /newer/);
    assert.deepEqual(buiten, [], 'geen verbinding naar buiten');
    await ctx.close();
  }
  // De eigen rekenfuncties tegen die van Node, met alle lengtes rond de blokgrenzen
  const pg = await b.newPage(); await pg.goto(goed);
  for (const [alg, naam] of [['SHA1', 'sha1'], ['SHA256', 'sha256'], ['SHA512', 'sha512']]) {
    const uit = await pg.evaluate(alg => Array.from({ length: 260 }, (_, n) => { const d = Uint8Array.from({ length: n }, (_, i) => i * 31 + n & 255); return [...hmac(alg, d.slice(0, n), d)].map(x => x.toString(16).padStart(2, '0')).join(''); }), alg);
    uit.forEach((h, n) => { const d = Buffer.from(Array.from({ length: n }, (_, i) => i * 31 + n & 255)); assert.equal(h, crypto.createHmac(naam, d).update(d).digest('hex'), naam + ' ' + n); });
  }
  for (const n of [0, 1, 15, 16, 17, 100, 5000]) {
    const k = crypto.randomBytes(32), iv = crypto.randomBytes(12), aad = crypto.randomBytes(n % 40), d = crypto.randomBytes(n), c = crypto.createCipheriv('aes-256-gcm', k, iv);
    c.setAAD(aad); const ct = Buffer.concat([c.update(d), c.final(), c.getAuthTag()]);
    const uit = await pg.evaluate(a => { const [k, iv, ct, aad] = a.map(x => Uint8Array.from(x)); const g = gcmOpen(k, iv, ct, aad); ct[ct.length - 1] ^= 1; return [g && [...g], gcmOpen(k, iv, ct, aad)]; }, [k, iv, ct, aad].map(x => [...x]));
    assert(uit[0] && Buffer.from(uit[0]).equals(d) && uit[1] === null, 'gcm ' + n);
  }
  await b.close(); fs.rmSync(map, { recursive: true, force: true });
  console.log('errors', JSON.stringify(errs));
  if (errs.length) process.exit(1);
})().catch(e => { console.error(e); process.exit(1); });
