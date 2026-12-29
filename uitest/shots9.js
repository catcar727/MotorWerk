const { chromium } = require('playwright'); const path = require('path');
(async () => {
  const b = await chromium.launch();
  const ctx = await b.newContext({viewport: {width: 360, height: 800}, deviceScaleFactor: 2, hasTouch: true});
  await ctx.addInitScript(() => { window.__play = true; localStorage.setItem('mw_newsSeen', '"9.9"'); localStorage.setItem('mock_s', '2'); });
  await ctx.addInitScript({path: path.join(__dirname, 'mock.js')});
  await ctx.route('https://**', r => r.abort());
  const p = await ctx.newPage(); p.setDefaultTimeout(5000); const errs = []; p.on('pageerror', e => errs.push(String(e)));
  const out = n => p.screenshot({path: path.join(__dirname, 'out', n + '.png')});
  await p.goto('file://' + path.resolve(__dirname, '../app/src/main/assets/index.html')); await p.waitForTimeout(8500);
  await p.evaluate(() => { const n = document.querySelector('#sheet [data-bg="nein"]'); if (n) n.click(); document.querySelector('#sheet').hidden = true; });
  const pages = () => p.evaluate(() => cfg.auto.pages.map(x => x.tiles.map(t => t.id).join(',')).join(' | '));
  await p.evaluate(() => { cfg.auto.pages = [['0D', '0C'], ['05', '5C', '0F'], ['04', '11'], ['42'], ['KV', '2F', 'LD', '0B']].map(l => ({layout: 'raster', tiles: l.map(id => ({id, s: 'bogen'}))})); saveCfg(); });
  await p.click('[data-tgt="auto"]'); await p.evaluate(() => document.querySelector('#arrange').click()); await p.waitForTimeout(300); await out('a1_liste');
  const r = {start: await pages()};
  // Seite 5 direkt an Platz 1
  await p.click('.arr-pg[data-pg="4"] [data-arr="p"]'); await p.waitForTimeout(150); await out('a2_platz'); await p.click('[data-arrpos="0"]'); r.seite5nach1 = await pages();
  // Anzeige 42 (jetzt Seite 5) direkt auf Seite 1 (voll): letzte von Seite 1 rückt weiter
  await p.click('.arr-it[data-pg="4"][data-i="0"] [data-arr="i"]'); await p.click('[data-arrto="0"]'); r.aufVolle = await pages();
  // Ziehen: Griff der ersten Anzeige von Seite 3 vor die erste Anzeige von Seite 1
  const drag = async (fromSel, toSel, dy = -6) => {
    const a = await p.locator(fromSel + ' .hd').boundingBox(); await p.locator(toSel).scrollIntoViewIfNeeded(); const a2 = await p.locator(fromSel + ' .hd').boundingBox(); const t = await p.locator(toSel).boundingBox();
    const x = a2.x + a2.width / 2, y = a2.y + a2.height / 2, ty = t.y + t.height / 2 + dy - t.height / 2 + 4;
    await p.locator(fromSel + ' .hd').dispatchEvent('pointerdown', {pointerId: 1, clientX: x, clientY: y, bubbles: true, isPrimary: true});
    for (let k = 1; k <= 8; k++) { await p.locator('#sheetBody').dispatchEvent('pointermove', {pointerId: 1, clientX: x, clientY: y + (ty - y) * k / 8, bubbles: true}); await p.waitForTimeout(30); }
    if (fromSel.includes('arr-it[data-pg="2"]')) await out('a3_ziehen');
    await p.locator('#sheetBody').dispatchEvent('pointerup', {pointerId: 1, clientX: x, clientY: ty, bubbles: true}); await p.waitForTimeout(200);
  };
  r.vorZiehen = await pages();
  await drag('.arr-it[data-pg="2"][data-i="0"]', '.arr-it[data-pg="0"][data-i="0"]'); r.gezogen = await pages();
  // Seite ziehen: letzte Seite vor Seite 2
  const n = await p.evaluate(() => cfg.auto.pages.length);
  await drag(`.arr-pg[data-pg="${n - 1}"]`, '.arr-pg[data-pg="1"]'); r.seiteGezogen = await pages();
  r.summe = await p.evaluate(() => cfg.auto.pages.reduce((a, x) => a + x.tiles.length, 0)); r.max = await p.evaluate(() => Math.max(...cfg.auto.pages.map(x => x.tiles.length)));
  await p.click('#sheetClose'); await p.click('[data-tgt="phone"]'); await p.evaluate(() => document.querySelector('#arrange').click()); await p.waitForTimeout(200); await out('a4_handy');
  r.handy0 = await p.evaluate(() => cfg.tiles.map(t => t.id).join(','));
  await drag('.arr-it[data-pg="0"][data-i="3"]', '.arr-it[data-pg="0"][data-i="0"]'); r.handy1 = await p.evaluate(() => cfg.tiles.map(t => t.id).join(','));
  console.log(JSON.stringify(r, null, 1), 'Fehler:', JSON.stringify(errs)); await b.close();
})();
