// De QR-scanner van de Authenticator (web/authenticator-scan.html, in WachtwoordScanActivity): een QR-code met de camera en uit
// een foto, een grote code (overzetten van meer accounts), geen code, geen camera, en Engels. Er gaat niets naar buiten.
const fs = require('fs'), path = require('path');
const { chromium } = require('playwright');
const web = p => fs.readFileSync(path.join(__dirname, '../../web', p), 'utf8');
const maak = en => web('authenticator-scan.html').split('/*EN*/false').join(String(en)).split('/*JSQR*/').join(web('vendor/jsQR.js').replace(/<\//g, '<\\/'));
const errors = [];
const ok = (v, wat) => { if (!v) errors.push(wat); };
const SOM = 'otpauth://totp/Voorbeeld:ik@voorbeeld.nl?secret=JBSWY3DPEHPK3PXP&issuer=Voorbeeld';
// Zoals een export van tien accounts: een lange, volle code.
const VOL = 'otpauth-migration://offline?data=' + encodeURIComponent(Buffer.from(Array.from({ length: 420 }, (_, i) => i * 37 % 256)).toString('base64'));

(async () => {
  const br = await chromium.launch();
  try {
    const maker = await br.newPage();
    await maker.setContent('<canvas id="c"></canvas>');
    await maker.addScriptTag({ content: web('vendor/qrcode.js') });
    /** Een foto van een scherm: de code met rand op een grijs vlak. */
    const beeld = (tekst, cel, b, h) => maker.evaluate(([tekst, cel, b, h]) => {
      const c = document.getElementById('c'), x = c.getContext('2d');
      c.width = b; c.height = h;
      x.fillStyle = '#999'; x.fillRect(0, 0, b, h);
      if (tekst) {
        const q = qrcode(0, 'L'); q.addData(tekst); q.make();
        const n = q.getModuleCount(), m = (n + 8) * cel, x0 = Math.round((b - m) / 2), y0 = Math.round((h - m) / 2);
        x.fillStyle = '#fff'; x.fillRect(x0, y0, m, m); x.fillStyle = '#000';
        for (let r = 0; r < n; r++) for (let k = 0; k < n; k++) if (q.isDark(r, k)) x.fillRect(x0 + (k + 4) * cel, y0 + (r + 4) * cel, cel, cel);
      }
      return c.toDataURL('image/png');
    }, [tekst, cel, b, h]);

    for (const en of [false, true]) {
      const naam = en ? 'en' : 'nl';
      const pg = await br.newPage({ viewport: { width: 390, height: 780 } });
      pg.on('pageerror', e => errors.push(naam + ': ' + e.message));
      let buiten = 0;
      await pg.route('**/*', r => { if (r.request().url().startsWith('https://scan.renes-tools.local/')) r.fulfill({ contentType: 'text/html', body: maak(en) }); else { buiten++; r.abort(); } });
      await pg.addInitScript(() => { window.__uit = []; window.Scan = { gevonden: q => __uit.push(q), geen: () => __uit.push(null) }; });
      await pg.goto('https://scan.renes-tools.local/');
      const wacht = n => pg.waitForFunction(n => __uit.length >= n, n, { timeout: 15000 });

      // Uit een foto: gewoon, klein in een grote foto, een volle code, en een foto zonder code.
      let n = 0;
      for (const [wat, tekst, cel, b, h] of [['foto', SOM, 6, 700, 900], ['klein in een grote foto', SOM, 9, 3000, 4000], ['volle code', VOL, 8, 1200, 1500], ['geen code', '', 6, 500, 500]]) {
        await pg.evaluate(u => foto(u), await beeld(tekst, cel, b, h));
        await wacht(++n);
        ok(await pg.evaluate(() => __uit[__uit.length - 1]) === (tekst || null), naam + ': ' + wat);
      }

      // Camera: het beeld komt van een canvas; dezelfde code telt één keer, een andere code daarna weer.
      await pg.evaluate(async ([een, twee]) => {
        __uit.length = 0;
        const laad = async u => { const i = new Image(); i.src = u; await i.decode(); return i; };
        window.__beelden = [await laad(een), await laad(twee)]; window.__nu = 0;
        const c = document.createElement('canvas'), x = c.getContext('2d'); c.width = 720; c.height = 1280;
        setInterval(() => { x.fillStyle = '#777'; x.fillRect(0, 0, 720, 1280); x.drawImage(__beelden[__nu], 10, 200); }, 50);
        navigator.mediaDevices.getUserMedia = async () => c.captureStream(20);
        camera();
      }, [await beeld(SOM, 8, 700, 800), await beeld(VOL, 5, 700, 800)]);
      await wacht(1);
      ok(await pg.evaluate(() => __uit[0]) === SOM, naam + ': met de camera gelezen');
      ok(new RegExp(en ? 'Point the camera' : 'Richt de camera').test(await pg.textContent('#msg')), naam + ': uitleg onder het beeld');
      await pg.waitForTimeout(1200);
      ok(await pg.evaluate(() => __uit.length) === 1, naam + ': dezelfde code één keer');
      await pg.evaluate(() => { __nu = 1; });
      await wacht(2);
      ok(await pg.evaluate(() => __uit[1]) === VOL, naam + ': een volle code met de camera');
      await pg.evaluate(() => zeg('Deel 1 van 2', false));
      ok(await pg.textContent('#msg') === 'Deel 1 van 2', naam + ': melding van Java');
      ok(await pg.evaluate(() => document.documentElement.scrollWidth <= innerWidth), naam + ': past in de breedte');
      if (process.env.BEELD) await pg.screenshot({ path: process.env.BEELD + '/scan-' + naam + '.png' });
      await pg.evaluate(() => stop());
      ok(await pg.evaluate(() => document.getElementById('v').srcObject === null), naam + ': camera uit na stoppen');

      // Geen camera: uitleg dat een foto ook kan.
      await pg.evaluate(() => { navigator.mediaDevices.getUserMedia = () => Promise.reject(new Error('nee')); camera(); });
      await pg.waitForFunction(en => (en ? /not available/ : /niet beschikbaar/).test(document.getElementById('msg').textContent), en);
      ok(buiten === 0, naam + ': niets naar buiten');
      await pg.close();
    }
  } finally { await br.close(); }
  console.log('errors', JSON.stringify(errors));
  if (errors.length) process.exitCode = 1;
})().catch(e => { console.log('errors', [String(e.stack || e)]); process.exit(1); });
