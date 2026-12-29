// Play-Fassung (ohne Selbst-Update): Prüfung der Texte und Bilder für den Store-Eintrag (1080 x 2160)
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const b = await chromium.launch();
  const ctx = await b.newContext({viewport: {width: 360, height: 720}, deviceScaleFactor: 3});
  await ctx.addInitScript(() => { window.__play = true; });
  await ctx.addInitScript({path: path.join(__dirname, 'mock.js')});
  const net = [], errs = [];
  await ctx.route('https://**', r => { net.push(r.request().url()); r.abort(); });
  const p = await ctx.newPage(); p.setDefaultTimeout(5000); p.on('pageerror', e => errs.push(String(e)));
  const out = n => p.screenshot({path: path.join(__dirname, 'out', n + '.png')});
  const url = 'file://' + path.resolve(__dirname, '../app/src/main/assets/index.html');
  const text = () => p.evaluate(() => document.body.innerText);
  const bad = /GitHub|Nach dem Update|Shizuku|Nur herunterladen|nach Updates suchen/;
  const res = {};
  await p.goto(url); await p.waitForTimeout(2300);
  res.intro = bad.test(await p.evaluate(() => document.querySelector('#newsTrack').textContent));
  await p.evaluate(() => localStorage.setItem('mw_newsSeen', '"1.7"')); await p.reload(); await p.waitForTimeout(2300);
  res.neu = await p.evaluate(() => [...document.querySelectorAll('#newsTrack h3')].map(x => x.textContent)); await out('play_neu');
  await p.click('#newsClose'); await p.waitForTimeout(300);
  await p.waitForTimeout(1700); res.bg = await p.evaluate(() => [!document.querySelector('#sheet').hidden, document.querySelector('#sheetTitle').textContent]); await out('play_bg');
  await p.click('[data-bg="nein"]');
  if (await p.evaluate(() => st.s !== 2)) await p.click('#conBtn');
  await p.waitForTimeout(1800); await out('play_1');
  await p.click('#nav [data-v="trips"]'); await p.waitForTimeout(400); await out('play_2');
  await p.click('#nav [data-v="car"]'); await p.waitForTimeout(300); await p.click('#dtcRead'); await p.waitForTimeout(2200); await out('play_3');
  await p.click('#carTabs [data-t="sig"]'); await p.waitForTimeout(300);
  await p.evaluate(() => { N.command('scan'); renderSig(); }); await p.waitForTimeout(400);
  await p.evaluate(() => document.querySelector('#v-car').scrollTo(0, 0)); await p.waitForTimeout(200); await out('play_4');
  await p.click('#nav [data-v="set"]'); await p.waitForTimeout(300); await out('play_5');
  // Einstellungen sind in Bereiche gegliedert: jeden Bereich öffnen und den Text sammeln
  res.set = await p.evaluate(bad => { let t = ''; const n = document.querySelectorAll('.set.cat').length; for (let i = 0; i < n; i++) { setCat = i; renderSettings(); t += document.querySelector('#settings').textContent; } setCat = null; renderSettings(); return new RegExp(bad).test(t); }, bad.source);
  const catOf = {aa: 1, priv: 7};
  for (const a of ['aa', 'priv']) { await p.click('.set.cat[data-cat="' + catOf[a] + '"]'); await p.evaluate(a => document.querySelector('[data-act="' + a + '"]').click(), a); await p.waitForTimeout(300); res[a] = bad.test(await p.evaluate(() => document.querySelector('#sheet').textContent)); if (a === 'aa') await out('play_aa'); await p.click('#sheetClose'); await p.click('[data-act="setBack"]'); }
  res.upd = await p.evaluate(() => { checkUpdate(true); return document.querySelector('#upd').hidden; });
  console.log(JSON.stringify({res, net, errs}));
  await b.close();
})();
