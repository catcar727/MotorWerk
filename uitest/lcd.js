// Seitenart „Ziffern“ mit echten Touch-Ereignissen
const fs = require('fs'), path = require('path');
let s = fs.readFileSync(path.join(__dirname, 'touch1.js'), 'utf8'); const i = s.indexOf('  // Raster\n');
s = s.slice(0, i) + `
  const shot = n => p.screenshot({path: path.join(__dirname, 'out', n + '.png')});
  await p.evaluate(() => { cfg.auto.theme = 'terminal'; document.querySelector('[data-lay="lcd"]').click(); }); await p.waitForTimeout(200); await shot('l_leer');
  for (const [id, z] of [['0D', 0], ['0C', 1], ['05', 2], ['04', 3], ['42', 4], ['11', 5]]) { await p.evaluate(id => document.querySelector('[data-add="' + id + '"]').scrollIntoView({block: 'center'}), id); await p.waitForTimeout(60); await drag('[data-add="' + id + '"] span', '[data-qs="' + z + '"]'); }
  await eq('Ziffern: alle Plätze', '04#3 05#2 0C#1 0D#0 11#5 42#4'); await p.waitForTimeout(500); await shot('l_voll');
  await drag('[data-qs="0"]', '[data-qs="1"]'); await eq('Ziffern: tauschen', '04#3 05#2 0C#0 0D#1 11#5 42#4');
  await hold('[data-qs="5"]', '#dTrash', 'l_muell'); await eq('Ziffern: Mülleimer', '04#3 05#2 0C#0 0D#1 42#4');
  await drag('[data-qs="2"]', '[data-qs="2"]'); await shot('l_wahl'); await drag('.d-x', '.d-x'); await eq('Ziffern: Löschen-Knopf', '04#3 0C#0 0D#1 42#4');
  await p.evaluate(() => { dSel = -1; renderDash(); document.querySelector('[data-lay="raster"]').click(); PG()[curPg].tiles.forEach((t, i) => { t.s = i % 2 ? 'ziffer' : 'tacho'; }); PG()[curPg].tiles[1].w = 1; renderDash(); }); await p.waitForTimeout(500); await shot('l_raster');
  await p.evaluate(() => { PG()[curPg] = {layout: 'lcd', tiles: [{id: '0D', q: 0}, {id: '0C', q: 1}, {id: 'A6', q: 2}, {id: 'UH', q: 3}, {id: 'TK', q: 4}, {id: '05', q: 5}]}; renderDash(); updateGauges(); }); await p.waitForTimeout(400); await shot('l_km');
  await p.evaluate(() => { PG()[curPg] = {layout: 'raster', tiles: [{id: 'A6', s: 'ziffer', x: 0, y: 0, w: 2, h: 1}, {id: 'UH', s: 'ziffer', x: 2, y: 0, w: 1, h: 1}, {id: 'TK', s: 'ziffer', x: 3, y: 0, w: 1, h: 1}, {id: 'UH', s: 'bogen', x: 0, y: 1, w: 1, h: 1}, {id: 'A6', s: 'ring', x: 1, y: 1, w: 1, h: 1}]}; renderDash(); updateGauges(); }); await p.waitForTimeout(400); await shot('l_km2');
  await p.evaluate(() => { const c = catById['0D']; live['0D'] = null; updateGauges(); }); const nan = await p.evaluate(() => document.body.innerHTML.includes('NaN') || document.body.innerHTML.includes('undefined')); if (nan) bad++;
  console.log('Falsch:', bad, 'Fehler:', errs); await b.close();
})().catch(e => { console.log(String(e).slice(0, 400)); process.exit(1); });`;
fs.writeFileSync(path.join(__dirname, '_lcd.js'), s); require('./_lcd.js');
