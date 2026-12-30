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
  const tiles = () => p.evaluate(() => PG()[curPg].tiles.map(t => t.id + (PG()[curPg].layout === 'quer' ? '#' + t.q : '@' + t.x + t.y + t.w + t.h)).sort().join(' '));
  const drag = async (a, b2) => { const s = await box(a), e = Array.isArray(b2) ? b2 : await box(b2); await gesture(s[0], s[1], e[0], e[1]); };
  const hold = async (a, b2, name) => { const s = await box(a), e = await box(b2); await cdp.send('Input.dispatchTouchEvent', {type: 'touchStart', touchPoints: tp(...s)}); for (let k = 1; k <= 10; k++) { await cdp.send('Input.dispatchTouchEvent', {type: 'touchMove', touchPoints: tp(s[0] + (e[0] - s[0]) * k / 10, s[1] + (e[1] - s[1]) * k / 10)}); await p.waitForTimeout(16); } await p.waitForTimeout(250); await p.screenshot({path: path.join(__dirname, 'out', name + '.png')}); await cdp.send('Input.dispatchTouchEvent', {type: 'touchEnd', touchPoints: []}); await p.waitForTimeout(250); };
  const NEU = ['schraeg', 'faecher', 'treppe', 'punkte', 'hud', 'fuell', 'skala'];
  const shot = n => p.screenshot({path: path.join(__dirname, 'out', n + '.png')});
  for (const th of ['klar', 'cockpit', 'digital', 'retro', 'abendrot']) {
    await p.evaluate(th => { cfg.auto.theme = th; const S = [['0C','schraeg',0,0,2,1],['0D','faecher',2,0,1,1],['05','punkte',3,0,1,1],['04','hud',0,1,1,1],['42','fuell',1,1,1,1],['05','skala',2,1,1,1],['0D','treppe',3,1,1,1]]; PG()[curPg].layout = 'raster'; PG()[curPg].tiles = S.map(q => ({id: q[0], s: q[1], x: q[2], y: q[3], w: q[4], h: q[5]})); dSel = -1; renderDash(); }, th);
    await p.waitForTimeout(700); await shot('s_' + th);
  }
  let bad = 0;
  // Stil per Finger wählen: Anzeige antippen, Stil öffnen, jede neue Form antippen
  await drag('.dc[data-i="1"]', '.dc[data-i="1"]'); await p.evaluate(() => document.querySelector('[data-dact="style"]').click()); await p.waitForTimeout(600); await shot('s_wahl');
  for (const n of NEU) { await p.evaluate(n => document.querySelector('[data-ts="' + n + '"]').scrollIntoView({block: 'center'}), n); await p.waitForTimeout(80); await drag('[data-ts="' + n + '"]', '[data-ts="' + n + '"]'); const g = await p.evaluate(() => PG()[curPg].tiles[1].s); if (g !== n) { bad++; console.log('FALSCH', n, g); } }
  await p.waitForTimeout(500); await shot('s_wahl2');
  await p.evaluate(() => closeSheet()); await p.evaluate(() => closeDash());
  await p.setViewportSize({width: 390, height: 844}); await p.evaluate(N2 => { tgt = 'phone'; cfg.tiles = N2.map((s, i) => ({id: ['0C','0D','05','04','42','11','5C'][i], s})); cfg.night = 'aus'; applyColors(); renderGauges(); }, NEU); await p.waitForTimeout(700); await p.screenshot({path: path.join(__dirname, 'out', 's_handy.png'), fullPage: true});
  // Randwerte: leer, voll, kein Wert
  const rand = await p.evaluate(() => { const L = {}; for (const f of [0, .5, 1, null]) { cfg.tiles.forEach(t => { const c = catById[t.id]; live[t.id] = f == null ? null : c.min + (c.max - c.min) * f; }); updateGauges(); L[f] = [...document.querySelectorAll('#live .g, .gauges .g')].map(g => g.querySelectorAll('.cel.on').length || (g.querySelector('.lvl') || {getAttribute: () => ''}).getAttribute('d')).join('|') + (document.body.innerHTML.includes('NaN') ? ' NaN!' : ''); } return L; });
  console.log(JSON.stringify(rand)); console.log('Falsch:', bad, 'Fehler:', errs); await b.close();
})().catch(e => { console.log(String(e).slice(0, 400)); process.exit(1); });
