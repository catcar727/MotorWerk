// Direkt-Fassung: Umzugshinweis erscheint nach den Neuigkeiten, verschwindet mit „Adresse geschickt“
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const b = await chromium.launch();
  const ctx = await b.newContext({viewport: {width: 390, height: 844}});
  await ctx.addInitScript({path: path.join(__dirname, 'mock.js')});
  await ctx.route('https://**', r => r.abort());
  const p = await ctx.newPage(); p.setDefaultTimeout(5000); const errs = []; p.on('pageerror', e => errs.push(String(e)));
  await p.goto('file://' + path.resolve(__dirname, '../app/src/main/assets/index.html'));
  await p.evaluate(() => localStorage.setItem('mw_newsSeen', '"1.7"')); await p.reload(); await p.waitForTimeout(3500);
  const vis = () => p.evaluate(() => [!document.querySelector('#news').hidden, !document.querySelector('#sheet').hidden, document.querySelector('#sheetTitle').textContent]);
  const r = {start: await vis()};
  await p.click('#newsClose'); await p.waitForTimeout(1800); r.nachNeuigkeiten = await vis();
  await p.screenshot({path: path.join(__dirname, 'out', 'direkt_umzug.png')});
  await p.click('#sheet .sw'); await p.waitForTimeout(200); r.geschickt = await p.evaluate(() => U.moveSent());
  await p.reload(); await p.waitForTimeout(4500); r.neustart = [...await vis(), await p.evaluate(() => [document.querySelector('#newsKicker').textContent, localStorage.getItem('mw_newsSeen')])];
  console.log(JSON.stringify({r, errs})); await b.close();
})();
