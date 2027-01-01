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
  const tiles = () => p.evaluate(() => PG()[curPg].tiles.map(t => t.id + (fest(PG()[curPg].layout) ? '#' + t.q : '@' + t.x + t.y + t.w + t.h)).sort().join(' '));
  const drag = async (a, b2) => { if (a.startsWith('[data-add=')) { await p.evaluate(q => document.querySelector(q).scrollIntoView({block: 'center'}), a); await p.waitForTimeout(60); } const s = await box(a), e = Array.isArray(b2) ? b2 : await box(b2); await gesture(s[0], s[1], e[0], e[1]); };
  const hold = async (a, b2, name) => { const s = await box(a), e = await box(b2); await cdp.send('Input.dispatchTouchEvent', {type: 'touchStart', touchPoints: tp(...s)}); for (let k = 1; k <= 10; k++) { await cdp.send('Input.dispatchTouchEvent', {type: 'touchMove', touchPoints: tp(s[0] + (e[0] - s[0]) * k / 10, s[1] + (e[1] - s[1]) * k / 10)}); await p.waitForTimeout(16); } await p.waitForTimeout(250); await p.screenshot({path: path.join(__dirname, 'out', name + '.png')}); await cdp.send('Input.dispatchTouchEvent', {type: 'touchEnd', touchPoints: []}); await p.waitForTimeout(250); };
  let bad = 0; const eq = async (n, want) => { const g = await tiles(); if (g !== want) bad++; console.log(g === want ? 'ok  ' : 'FALSCH', n, '|', g, g === want ? '' : '| erwartet ' + want); };
  const g = await box('.dgrid.ed');
  // Raster
  await drag('[data-add="0D"] span', '[data-add="0D"] span'); await eq('Raster: Tipp', '0D@0022');
  await drag('[data-add="0C"] span', [g[0] + 150, g[1] + 40]); await eq('Raster: freies Feld', '0C@3111 0D@0022');
  await drag('[data-add="04"] span', [g[0] - 60, g[1]]); await eq('Raster: große macht Platz', '04@1012 0C@3111 0D@0012');
  await drag('[data-add="11"] span', '.dc[data-i="1"]'); await eq('Raster: kleine wird ersetzt', '04@1012 0D@0012 11@3111');
  await hold('.dc[data-i="0"]', '#dTrash', 't2_raster_muell'); await eq('Raster: Mülleimer', '04@1012 11@3111');
  await drag('.dc[data-i="0"]', '#dTray'); await eq('Raster: zurück in die Liste', '11@3111');
  await drag('.dc[data-i="0"]', '.dc[data-i="0"]'); await p.screenshot({path: path.join(__dirname, 'out', 't3_auswahl.png')});
  await drag('.d-x', '.d-x'); await eq('Raster: Löschen-Knopf', '');
  // Quer
  await p.evaluate(() => document.querySelector('[data-lay="quer"]').scrollIntoView()); await p.screenshot({path: path.join(__dirname, 'out', 't6.png')}); await drag('[data-lay="quer"]', '[data-lay="quer"]');
  await drag('[data-add="0D"] span', '[data-qs="1"]'); await eq('Quer: Zeile zuerst', '0D#1');
  await drag('[data-add="0C"] span', '[data-qs="0"]'); await drag('[data-add="05"] span', '[data-qs="4"]'); await eq('Quer: Band und Platz 4', '05#4 0C#0 0D#1');
  await drag('[data-qs="0"]', '[data-qs="1"]'); await eq('Quer: tauschen', '05#4 0C#1 0D#0');
  await drag('[data-qs="4"]', '[data-qs="2"]'); await eq('Quer: auf leeren Platz', '05#2 0C#1 0D#0');
  await drag('[data-add="04"] span', '[data-qs="2"]'); await eq('Quer: ersetzen', '04#2 0C#1 0D#0');
  await drag('[data-add="05"] span', '[data-add="05"] span'); await eq('Quer: Tipp', '04#2 05#3 0C#1 0D#0');
  await hold('[data-qs="3"]', '#dTrash', 't4_quer_muell'); await eq('Quer: Mülleimer', '04#2 0C#1 0D#0');
  await drag('[data-qs="2"]', '#dTray'); await eq('Quer: zurück in die Liste', '0C#1 0D#0');
  await drag('[data-qs="1"]', '[data-qs="1"]'); await p.screenshot({path: path.join(__dirname, 'out', 't5_quer_auswahl.png')});
  await drag('.d-x', '.d-x'); await eq('Quer: Löschen-Knopf', '0D#0');
  await drag('[data-qs="0"]', '.d-pg[data-dpg="0"]'); console.log('Seite 1:', await p.evaluate(() => PG()[0].tiles.length), '| Quer:', await tiles());
  await p.evaluate(() => { const g = PG()[curPg]; if (g.layout !== 'quer') { PG().push({tiles: [], layout: 'quer'}); curPg = PG().length - 1; } else g.tiles = []; renderDash(); });
  await drag('[data-add="0D"] span', '[data-qs="1"]'); await eq('Liste: steil nach unten ziehen', '0D#1');
  await p.evaluate(() => { document.querySelector('#dTray').scrollTop = 0; });
  const s0 = await p.evaluate(() => document.querySelector('#dTray').scrollTop), sb = await box('[data-add="0D"] span');
  await gesture(sb[0], sb[1], sb[0], sb[1] - 100); const s1 = await p.evaluate(() => document.querySelector('#dTray').scrollTop); if (s1 <= s0) bad++; console.log('Liste schieben', s0, s1);
  console.log('Falsch:', bad, 'Fehler:', errs); await b.close();
})().catch(e => { console.log(String(e).slice(0, 400)); process.exit(1); });
