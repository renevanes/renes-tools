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
        if (mode === 'solo') window.__testSolo = 'wachtwoordkluis';
        if (mode === 'play') window.__testPlay = true;
      }, mode);
      await pg.goto(url);
      const screen = pg.locator('#s-wachtwoordkluis');
      const source = pg.locator('#wk-bitwarden');
      if (mode === 'play') {
        await pg.waitForFunction(() => document.getElementById('tile-wachtwoordkluis').classList.contains('play-weg'));
        assert.equal(await pg.locator('#tile-wachtwoordkluis').isVisible(), false);
        await pg.evaluate(() => show('wachtwoordkluis'));
        assert.equal(await screen.isVisible(), false);
      } else {
        if (mode === 'normaal') await pg.locator('#tile-wachtwoordkluis:visible').click();
        await screen.waitFor({ state: 'visible' });
        assert.equal(await screen.locator('h1').textContent(), 'Wachtwoordkluis');
        assert.equal(await screen.locator('input').count(), 0, 'Geen kluisgegevens of sleutelvelden in de WebView');
        assert.equal(await pg.locator('#s-kluis [onclick*="bitwardenTestOpen"]').count(), 0);
        assert.equal(await pg.evaluate(() => !!window.__bitwardenTestOpened), false, 'Openen van het overzicht start geen koppeling');
        assert.equal(await screen.locator('main').evaluate(el => el.scrollWidth <= el.clientWidth + 1), true);
        await source.click();
        assert.equal(await pg.evaluate(() => window.__bitwardenTestOpened), 'nl');
        if (mode === 'normaal') {
          await pg.evaluate(() => { delete Android.bitwardenTestOpen; show('home'); });
          await pg.locator('#tile-wachtwoordkluis:visible').click();
          assert.equal(await source.isDisabled(), true);
          assert.equal(await pg.locator('#wk-update').isVisible(), true);
        }
      }
      await pg.close();
    }
  } finally { await br.close(); }
  assert.deepEqual(errors, []);
  console.log('errors []');
})().catch(err => { console.log('errors', [String(err.stack || err)]); process.exit(1); });
