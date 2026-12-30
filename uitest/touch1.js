// echte Touch-Ereignisse (CDP): Tipp auf den Namen, Ziehen vom Namen ins Raster, Liste schieben
const { chromium } = require('playwright'); const path = require('path');
(async () => {
  const b = await chromium.launch();
  const ctx = await b.newContext({viewport: {width: 800, height: 360}, deviceScaleFactor: 2, hasTouch: true, isMobile: true});
  await ctx.addInitScript(() => { window.__play = true; localStorage.setItem('mw_newsSeen', '"9.9"'); localStorage.setItem('mock_s', '2'); });
  await ctx.addInitScript({path: path.join(__dirname, 'mock.js')});
  await ctx.route('https://**', r => r.abort());
  const p = await ctx.newPage(); const errs = []; p.on('pageerror', e => errs.push(String(e)));
  await p.goto('file://' + path.resolve(__dirname, '../app/src/main/assets/index.html')); await p.waitForTimeout(8500);
  await p.evaluate(() => { const n = document.querySelector('#sheet [data-bg="nein"]'); if (n) n.click(); document.querySelector('#sheet').hidden = true; openDash(0); });
  await p.waitForTimeout(400);
  await p.evaluate(() => document.querySelector('[data-dact="addPage"]').click()); await p.waitForTimeout(200);
  const cdp = await ctx.newCDPSession(p);
  const tp = (x, y) => [{x, y, id: 1}];
  const gesture = async (x0, y0, x1, y1) => {
    await cdp.send('Input.dispatchTouchEvent', {type: 'touchStart', touchPoints: tp(x0, y0)});
    for (let k = 1; k <= 12; k++) { await cdp.send('Input.dispatchTouchEvent', {type: 'touchMove', touchPoints: tp(x0 + (x1 - x0) * k / 12, y0 + (y1 - y0) * k / 12)}); await p.waitForTimeout(16); }
    await cdp.send('Input.dispatchTouchEvent', {type: 'touchEnd', touchPoints: []}); await p.waitForTimeout(250);
  };
  const box = async sel => p.evaluate(s => { const r = document.querySelector(s).getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2]; }, sel);
  const tiles = () => p.evaluate(() => PG()[curPg].tiles.map(t => t.id + '@' + t.x + t.y + t.w + t.h).join(' '));
  const r = {};
  let [x, y] = await box('[data-add="0D"] span'); await gesture(x, y, x, y); r.tippName = await tiles();
  [x, y] = await box('[data-add="0C"] span'); const g = await box('.dgrid.ed'); await gesture(x, y, g[0] + 150, g[1] + 40); r.ziehenName = await tiles();
  [x, y] = await box('[data-add="04"] i'); await gesture(x, y, g[0] + 150, g[1] - 40); r.ziehenGriff = await tiles();
  const s0 = await p.evaluate(() => document.querySelector('#dTray').scrollTop);
  [x, y] = await box('[data-add="11"] span'); await gesture(x, y, x, y - 120); r.liste = [s0, await p.evaluate(() => document.querySelector('#dTray').scrollTop)]; r.nachSchieben = await tiles();
  await p.screenshot({path: path.join(__dirname, 'out', 't1.png')});
  console.log(JSON.stringify(r), 'Fehler:', errs); await b.close();
})();
