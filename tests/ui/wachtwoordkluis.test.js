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
      const keepass = pg.locator('#wk-keepass');
      if (mode === 'play') {
        await pg.waitForFunction(() => document.getElementById('tile-wachtwoordkluis').classList.contains('play-weg'));
        assert.equal(await pg.locator('#tile-wachtwoordkluis').isVisible(), false);
        await pg.evaluate(() => show('wachtwoordkluis'));
        assert.equal(await pg.evaluate(() => !!window.__wachtwoordenOpened), false, 'Play-versie opent de manager niet');
        assert.equal(await screen.isVisible(), false);
      } else {
        if (mode === 'normaal') {
          // De tegel opent meteen de wachtwoordmanager (eigen venster); het scherm in de interface komt niet.
          await pg.evaluate(() => { const p = document.getElementById('tile-wachtwoordkluis').closest('.hgroup[hidden]'); if (p) homeTab(+p.id.replace('home-g-', '')); });
          await pg.locator('#tile-wachtwoordkluis:visible').click();
          await pg.waitForFunction(() => window.__wachtwoordenOpened === 'nl');
          assert.equal(await screen.isVisible(), false, 'geen tussenscherm');
          assert.equal(await pg.locator('#s-home').isVisible(), true, 'startscherm blijft onder de manager');
          // Een app die nog niets teruggeeft: terugval op het scherm met de bronnen.
          await pg.evaluate(() => { window.__wachtwoordenOpened = null; Android.wachtwoordenOpen = en => { window.__wachtwoordenOpened = en ? 'en' : 'nl'; }; });
          await pg.locator('#tile-wachtwoordkluis:visible').click();
        }
        if (mode === 'solo') {
          // Losse app: de manager gaat open en het scherm met de bronnen ligt eronder.
          await pg.waitForFunction(() => window.__wachtwoordenOpened === 'nl');
          await pg.evaluate(() => rgSave({ lang: 'en' }));
        }
        await screen.waitFor({ state: 'visible' });
        await pg.evaluate(() => { window.__wachtwoordenOpened = null; });
        const en = mode === 'solo';
        await pg.waitForFunction(en => document.querySelector('#wk-help summary').textContent.trim()
          === (en ? 'Set up Bitwarden' : 'Bitwarden instellen'), en);
        const help = pg.locator('#wk-help');
        const steps = help.locator('ol');
        assert.equal(await steps.isVisible(), false);
        await help.locator('summary').click();
        assert.equal(await steps.isVisible(), true);
        assert.equal(await steps.locator('li').count(), 3);
        assert.match(await steps.textContent(), /client_id.*client_secret/);
        assert.match(await steps.textContent(), en ? /master password/ : /hoofdwachtwoord/);
        assert.doesNotMatch(await screen.textContent(), en ? /test vault/ : /testkluis/);
        assert.match(await steps.textContent(), en ? /Settings → Security → Keys/ : /Instellingen → Beveiliging → Sleutels/);
        assert.equal(await pg.evaluate(() => !!window.__bitwardenTestOpened), false, 'Leeshulp vraagt geen ontgrendeling');
        assert.equal(await screen.locator('main').evaluate(el => el.scrollWidth <= el.clientWidth + 1), true);
        await help.locator('summary').click();
        assert.equal(await steps.isVisible(), false);
        assert.equal(await screen.locator('input').count(), 0, 'Geen kluisgegevens of sleutelvelden in de WebView');
        assert.equal(await pg.locator('#s-kluis [onclick*="bitwardenTestOpen"]').count(), 0);
        assert.equal(await pg.evaluate(() => !!window.__bitwardenTestOpened), false, 'Openen van het overzicht start geen koppeling');
        assert.equal(await screen.locator('main').evaluate(el => el.scrollWidth <= el.clientWidth + 1), true);
        assert.equal(await pg.evaluate(() => !!window.__keepassOpened), false, 'Openen van overzicht leest geen KeePass-bestand');
        await keepass.click();
        assert.equal(await pg.evaluate(() => window.__keepassOpened), en ? 'en' : 'nl');
        assert.equal(await pg.evaluate(() => !!window.__bitwardenTestOpened), false, 'KeePass en Bitwarden zijn aparte bronnen');
        await source.click();
        assert.equal(await pg.evaluate(() => window.__bitwardenTestOpened), en ? 'en' : 'nl');
        const alles = pg.locator('#wk-alles');
        assert.equal(await alles.isVisible(), true);
        assert.equal((await alles.textContent()).trim(), en ? 'Open passwords' : 'Wachtwoorden openen');
        assert.equal(await screen.locator('.big:not(.tonal):not(.ghost)').count(), 1, 'Eén hoofdknop');
        assert.equal(await pg.evaluate(() => !!window.__wachtwoordenOpened), false);
        await alles.click();
        assert.equal(await pg.evaluate(() => window.__wachtwoordenOpened), en ? 'en' : 'nl');
        if (mode === 'normaal') {
          await pg.evaluate(() => { delete Android.bitwardenTestOpen; delete Android.keepassOpen; delete Android.wachtwoordenOpen; show('home'); });
          await pg.locator('#tile-wachtwoordkluis:visible').click();
          assert.equal(await source.isDisabled(), true);
          assert.equal(await pg.locator('#wk-update').isVisible(), true);
          assert.equal(await keepass.isDisabled(), true);
          assert.equal(await pg.locator('#wk-keepass-update').isVisible(), true);
          assert.equal(await pg.locator('#wk-alles').isVisible(), false);
        }
      }
      await pg.close();
    }
  } finally { await br.close(); }
  assert.deepEqual(errors, []);
  console.log('errors []');
})().catch(err => { console.log('errors', [String(err.stack || err)]); process.exit(1); });
