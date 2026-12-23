// De tegel Authenticator: opent meteen het beveiligde venster (geen codes in de WebView); terugval bij een oudere app; losse
// app; niet in de Play-versie; te vinden met zoeken op 2FA.
const assert = require('assert/strict');
const path = require('path');
const { chromium } = require('playwright');

(async () => {
  const br = await chromium.launch();
  const url = 'file://' + path.join(__dirname, 'ui/index.html');
  const errors = [];
  try {
    for (const [mode, width, colorScheme] of [['normaal', 320, 'light'], ['solo', 390, 'dark'], ['play', 390, 'light']]) {
      const pg = await br.newPage({ viewport: { width, height: 844 }, colorScheme });
      pg.on('pageerror', e => errors.push(mode + ': ' + e.message));
      await pg.addInitScript(mode => {
        if (mode === 'solo') window.__testSolo = 'authenticator';
        if (mode === 'play') window.__testPlay = true;
      }, mode);
      await pg.goto(url);
      const scherm = pg.locator('#s-authenticator'), tegel = pg.locator('#tile-authenticator');
      if (mode === 'play') {
        await pg.waitForFunction(() => document.getElementById('tile-authenticator').classList.contains('play-weg'));
        await pg.evaluate(() => show('authenticator'));
        assert.equal(await pg.evaluate(() => !!window.__authenticatorOpened), false, 'niet in de Play-versie');
        assert.equal(await scherm.isVisible(), false);
        await pg.close();
        continue;
      }
      if (mode === 'normaal') {
        await pg.evaluate(() => { const p = document.getElementById('tile-authenticator').closest('.hgroup[hidden]'); if (p) homeTab(+p.id.replace('home-g-', '')); });
        await tegel.click();
        await pg.waitForFunction(() => window.__authenticatorOpened === 'nl');
        assert.equal(await scherm.isVisible(), false, 'geen tussenscherm');
        assert.equal(await pg.locator('#s-home').isVisible(), true);
        assert.equal(await pg.evaluate(() => !!window.__wachtwoordenOpened), false, 'niet ook de Wachtwoordkluis');
        // Zoeken: 2FA en herstelcodes vinden de tool.
        await pg.evaluate(() => show('search'));
        for (const q of ['2fa', 'tweestapsverificatie', 'herstelcodes', 'qr']) {
          await pg.fill('#gs-q', q);
          await pg.waitForFunction(() => [...document.querySelectorAll('#gs-res .gi[data-k="tools"] b')].some(b => /Authenticator/.test(b.textContent)), null, { timeout: 8000 });
        }
        await pg.evaluate(() => show('home'));
        // Een app zonder deze functie: het scherm zegt dat je moet bijwerken.
        await pg.evaluate(() => { delete Android.authenticatorOpen; });
        await tegel.click();
        await scherm.waitFor({ state: 'visible' });
        assert.equal(await pg.locator('#auth-update').isVisible(), true);
        assert.equal(await pg.locator('#auth-open').isVisible(), false);
        await pg.evaluate(() => goBack());
        assert.equal(await pg.locator('#s-home').isVisible(), true, 'terug naar het startscherm');
      } else {
        // Losse app: het venster gaat open, het scherm ligt eronder.
        await pg.waitForFunction(() => window.__authenticatorOpened === 'nl');
        await scherm.waitFor({ state: 'visible' });
        await pg.evaluate(() => { window.__authenticatorOpened = null; rgSave({ lang: 'en' }); });
        await pg.waitForFunction(() => document.getElementById('auth-open').textContent.trim() === 'Open codes');
        await pg.click('#auth-open');
        assert.equal(await pg.evaluate(() => window.__authenticatorOpened), 'en');
        assert.equal(await scherm.locator('input').count(), 0, 'geen codes of sleutels in de WebView');
        assert.equal(await scherm.locator('main').evaluate(el => el.scrollWidth <= el.clientWidth + 1), true);
      }
      await pg.close();
    }
  } finally { await br.close(); }
  assert.deepEqual(errors, []);
  console.log('errors []');
})().catch(err => { console.log('errors', [String(err.stack || err)]); process.exit(1); });
