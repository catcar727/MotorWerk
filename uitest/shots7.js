const { chromium } = require('playwright'); const path = require('path');
(async () => {
  const b = await chromium.launch();
  const ctx = await b.newContext({viewport: {width: 360, height: 800}, deviceScaleFactor: 2});
  await ctx.addInitScript(() => { window.__play = true; localStorage.setItem('mw_newsSeen', '"9.9"'); localStorage.setItem('mock_s', '2'); });
  await ctx.addInitScript({path: path.join(__dirname, 'mock.js')});
  await ctx.route('https://**', r => r.abort());
  const p = await ctx.newPage(); p.setDefaultTimeout(5000); const errs = []; p.on('pageerror', e => errs.push(String(e)));
  const out = n => p.screenshot({path: path.join(__dirname, 'out', n + '.png')});
  await p.goto('file://' + path.resolve(__dirname, '../app/src/main/assets/index.html')); await p.waitForTimeout(8500);
  await p.evaluate(() => { const n = document.querySelector('#sheet [data-bg="nein"]'); if (n) n.click(); document.querySelector('#sheet').hidden = true; });
  const pages = () => p.evaluate(() => cfg.auto.pages.map(x => x.tiles.map(t => t.id).join(',') + (x.layout === 'fokus' ? '*' : '')).join(' | '));
  const r = {start: await pages(), old: await p.evaluate(() => [cfg.auto.tiles === undefined, cfg.auto.perPage === undefined])};
  await p.click('[data-tgt="auto"]'); await p.waitForTimeout(300); await p.evaluate(() => document.querySelector('#liveTabs').scrollIntoView()); await out('s1_seiten');
  // letzte Anzeige von Seite 2 eine Seite vor: Seite 1 ist voll
  await p.click('#gauges .g[data-pg="1"][data-i="3"]'); await p.waitForTimeout(200); await out('s2_anzeige'); await p.click('[data-tp="-1"]'); r.voll = await p.evaluate(() => document.querySelector('#toast') ? document.querySelector('#toast').textContent : ''); await p.click('#sheetClose');
  // erste Anzeige von Seite 1 auf eigene Seite
  await p.click('#gauges .g[data-pg="0"][data-i="0"]'); await p.click('[data-tp="neu"]'); r.eigene = await pages();
  // Anzeige von Seite 3 eine Seite vor (Seite 2 hat jetzt Platz? nein: Seite 1 hat 3, Seite 2 eine)
  await p.click('#gauges .g[data-pg="2"][data-i="3"]'); await p.click('[data-tp="-1"]'); r.vor = await pages();
  // am Seitenrand nach vorn
  await p.click('#gauges .g[data-pg="2"][data-i="0"]'); await p.click('[data-tm="-1"]'); r.rand = await pages();
  // Seite 2 nach vorn, Aufteilung Fokus
  await p.click('.pg-t[data-pg="1"]'); await p.waitForTimeout(200); await out('s3_seite'); await p.click('[data-pl="fokus"]'); await p.click('[data-pm="-1"]'); r.seite = await pages();
  // neue Seite mit zwei Anzeigen, eine davon doppelt
  await p.click('#newPage'); await p.waitForTimeout(200); await out('s4_wahl');
  await p.evaluate(() => { document.querySelector('#sheetBody input[data-tile="0D"]').click(); document.querySelector('#sheetBody input[data-tile="05"]').click(); });
  await p.click('#sheetClose'); r.neu = await pages();
  // leere neue Seite verschwindet wieder
  await p.click('#newPage'); await p.click('#sheetClose'); r.leer = await pages();
  // Seite löschen
  await p.click('.pg-t[data-pg="0"]'); await p.click('[data-pm="0"]'); r.weg = await pages();
  r.saved = await p.evaluate(() => JSON.parse(N.cfg()).auto.pages.length);
  await p.evaluate(() => document.querySelector('#liveTabs').scrollIntoView()); await out('s5_ende');
  console.log(JSON.stringify(r, null, 1), 'Fehler:', JSON.stringify(errs)); await b.close();
})();
