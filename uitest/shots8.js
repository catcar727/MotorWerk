const { chromium } = require('playwright'); const path = require('path');
(async () => {
  const b = await chromium.launch();
  const ctx = await b.newContext({viewport: {width: 360, height: 800}, deviceScaleFactor: 2});
  await ctx.addInitScript(() => { window.__play = true; localStorage.setItem('mw_newsSeen', '"2.1"'); localStorage.setItem('mock_s', '2'); window.__opened = []; });
  await ctx.addInitScript({path: path.join(__dirname, 'mock.js')});
  await ctx.route('https://**', r => r.abort());
  const p = await ctx.newPage(); p.setDefaultTimeout(5000); const errs = []; p.on('pageerror', e => errs.push(String(e)));
  const out = n => p.screenshot({path: path.join(__dirname, 'out', n + '.png')});
  await p.goto('file://' + path.resolve(__dirname, '../app/src/main/assets/index.html')); await p.waitForTimeout(8500);
  await p.evaluate(() => { const n = document.querySelector('#sheet [data-bg="nein"]'); if (n) n.click(); document.querySelector('#sheet').hidden = true; N.openUrl = u => window.__opened.push(u); });
  await p.click('#nav [data-v="set"]'); await p.waitForTimeout(300); await out('e1_bereiche');
  const r = {cats: await p.evaluate(() => [...document.querySelectorAll('.set.cat .l')].map(x => x.firstChild.textContent))};
  for (let i = 0; i < r.cats.length; i++) {
    await p.click(`.set.cat[data-cat="${i}"]`); await p.waitForTimeout(150);
    r['c' + i] = await p.evaluate(() => document.querySelector('.page-t.sub').textContent + ': ' + document.querySelectorAll('#settings .set').length);
    if (i === 1) { await out('e2_auto'); await p.click('[data-sp="1"]'); r.bleibt = await p.evaluate(() => [document.querySelector('.page-t.sub').textContent, cfg.auto.standPage]); }
    if (r.cats[i] === 'Updates') { await out('e3_updates'); await p.click('[data-act="playUpd"]'); r.play = await p.evaluate(() => window.__opened); }
    if (i === 0) { r.back = await p.evaluate(() => window.onBack()); r.nachBack = await p.evaluate(() => document.querySelectorAll('.set.cat').length); }
    else await p.click('[data-act="setBack"]');
  }
  await p.click('.set.cat[data-cat="2"]'); await p.evaluate(() => document.querySelector('[data-set="shiftOn"]').click()); r.schalter = await p.evaluate(() => [cfg.shift.on, document.querySelector('.page-t.sub').textContent]);
  await p.click('#nav [data-v="live"]'); await p.click('#nav [data-v="set"]'); r.neu = await p.evaluate(() => document.querySelectorAll('.set.cat').length);
  console.log(JSON.stringify(r, null, 1), 'Fehler:', JSON.stringify(errs)); await b.close();
})();
