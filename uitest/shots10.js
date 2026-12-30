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
  const pages = () => p.evaluate(() => cfg.auto.pages.map(x => x.tiles.map(t => t.id + '@' + t.x + t.y + t.w + t.h).join(' ')).join(' | '));
  const r = {migriert: await pages()};
  await p.click('[data-tgt="auto"]'); await p.waitForTimeout(300); await p.evaluate(() => document.querySelector('#liveTabs').scrollIntoView()); await out('d0_live');
  await p.evaluate(() => document.querySelector('#openDash').click());
  await p.setViewportSize({width: 800, height: 360}); await p.waitForTimeout(400); await out('d1_editor');
  const pt = async (sel, fx = .5, fy = .5) => { const q = await p.locator(sel).first().boundingBox(); return [q.x + q.width * fx, q.y + q.height * fy]; };
  const cell = async (x, y) => { const q = await p.locator('.dgrid.ed').boundingBox(); return [q.x + q.width * (x + .5) / 4, q.y + q.height * (y + .5) / 2]; };
  const drag = async (from, to, shot) => {
    await p.locator('#dash').dispatchEvent('pointerdown', {pointerId: 1, clientX: from[0], clientY: from[1], bubbles: true});
  };
  // echte Zeigerereignisse über das Element unter dem Punkt
  const dragEl = async (sel, from, to, shot) => {
    await p.evaluate(([sel, f, t]) => new Promise(res => {
      const el = document.elementFromPoint(f[0], f[1]); const ev = (ty, x, y, tg) => tg.dispatchEvent(new PointerEvent(ty, {pointerId: 1, clientX: x, clientY: y, bubbles: true, isPrimary: true, cancelable: true}));
      ev('pointerdown', f[0], f[1], el); let k = 0; const dash = document.querySelector('#dash');
      const st = () => { k++; ev('pointermove', f[0] + (t[0] - f[0]) * k / 8, f[1] + (t[1] - f[1]) * k / 8, dash); if (k < 8) setTimeout(st, 20); else { window.__up = () => ev('pointerup', t[0], t[1], dash); res(); } }; st();
    }), [sel, from, to]);
    if (shot) await out(shot);
    await p.evaluate(() => window.__up()); await p.waitForTimeout(150);
  };
  // neue Seite, Anzeigen per Tipp und per Ziehen
  await p.click('[data-dact="addPage"]');
  await dragEl('', await pt('.d-chip[data-add="0D"] i'), await cell(0, 0)); r.gezogenNeu = (await pages()).split(' | ').pop();
  await p.evaluate(() => { const c = document.querySelector('.d-chip[data-add="0C"] i'); const ev = (ty) => c.dispatchEvent(new PointerEvent(ty, {pointerId: 2, clientX: 20, clientY: 80, bubbles: true})); ev('pointerdown'); document.querySelector('#dash').dispatchEvent(new PointerEvent('pointerup', {pointerId: 2, clientX: 20, clientY: 80, bubbles: true})); });
  r.getippt = (await pages()).split(' | ').pop();
  // 0D größer ziehen auf 2×2: erst auswählen (Tipp), dann am Punkt ziehen – geht nicht, weil 0C auf 1,0 liegt? (0C liegt 2 breit ab freiem Platz)
  const tap = async xy => p.evaluate(([x, y]) => { const el = document.elementFromPoint(x, y); el.dispatchEvent(new PointerEvent('pointerdown', {pointerId: 3, clientX: x, clientY: y, bubbles: true})); document.querySelector('#dash').dispatchEvent(new PointerEvent('pointerup', {pointerId: 3, clientX: x, clientY: y, bubbles: true})); }, xy);
  await tap(await cell(0, 0)); r.sel = await p.evaluate(() => dSel);
  await dragEl('', await pt('.dh'), await cell(0, 1), 'd2_groesser'); r.hoeher = (await pages()).split(' | ').pop();
  // verschieben: 0D (jetzt 1×2 bei 0,0) nach Spalte 3
  await dragEl('', await cell(0, 0), await cell(3, 0)); r.verschoben = (await pages()).split(' | ').pop();
  // tauschen: 0D auf 0C ziehen
  const c0 = await p.evaluate(() => { const t = cfg.auto.pages[curPg].tiles[1]; return [t.x, t.y]; });
  await dragEl('', await cell(3, 1), await cell(c0[0], c0[1]), 'd3_tausch'); r.getauscht = (await pages()).split(' | ').pop();
  // Größe per Knopf: ganze Seite geht nicht (zweite Anzeige), 2×2 geht
  await p.click('[data-dsz="4,2"]'); r.ganzeSeite = (await pages()).split(' | ').pop();
  await p.click('[data-dsz="2,2"]'); r.zweiMalZwei = (await pages()).split(' | ').pop();
  // Stil wechseln über das bekannte Blatt
  await p.click('[data-dact="style"]'); await p.waitForTimeout(200); await p.click('[data-ts="tacho"]'); await p.click('[data-tc="ampel"]'); await p.click('#sheetClose'); r.stil = await p.evaluate(() => { const t = cfg.auto.pages[curPg].tiles[dSel]; return [t.s, t.c, dashOpen]; });
  // Aussehen durchschalten
  await p.tap('[data-dact="thmenu"]'); await out('d9_menue'); await p.tap('[data-dth="cockpit"]'); await out('d4_cockpit'); await p.tap('[data-dact="thmenu"]'); await p.tap('[data-dth="karten"]'); await out('d5_karten'); await p.tap('[data-dact="thmenu"]'); await p.tap('[data-dth="retro"]'); await out('d8_retro'); await p.tap('[data-dact="thmenu"]'); await p.tap('[data-dth="abendrot"]'); await out('d10_neon'); await p.tap('[data-dact="addPage"]'); await p.tap('[data-lay="quer"]'); for (const id of ['0C','0D','05','5C','42','04']) await p.tap('[data-add="'+id+'"] i'); await out('d11_quer'); await p.tap('[data-qs="3"]'); await p.tap('[data-qd="-1"]'); await out('d12_quer_tausch'); await p.tap('[data-dact="delPage"]'); await p.tap('[data-dact="thmenu"]'); await p.tap('[data-dth="karten"]'); await p.evaluate(() => { document.documentElement.style.setProperty('--sat', '30px'); document.documentElement.style.setProperty('--sal', '40px'); }); await out('d7_raender'); await p.evaluate(() => { document.documentElement.style.setProperty('--sat', '0px'); document.documentElement.style.setProperty('--sal', '0px'); }); r.theme = await p.evaluate(() => cfg.auto.theme);
  // Anzeige auf Seite 1 ziehen
  const n0 = await p.evaluate(() => cfg.auto.pages[0].tiles.length);
  await dragEl('', await cell(await p.evaluate(() => cfg.auto.pages[curPg].tiles[0].x), await p.evaluate(() => cfg.auto.pages[curPg].tiles[0].y)), await pt('.d-pg[data-dpg="0"]')); r.aufSeite1 = [n0, await p.evaluate(() => cfg.auto.pages[0].tiles.length), await p.evaluate(() => document.querySelector('#toast').textContent)];
  // Seite nach vorn ziehen
  const last = await p.evaluate(() => cfg.auto.pages.length - 1);
  await dragEl('', await pt(`.d-pg[data-dpg="${last}"]`), [(await pt('.d-pg[data-dpg="0"]'))[0] - 30, (await pt('.d-pg[data-dpg="0"]'))[1]]); r.seiteVorn = await pages();
  await p.click('[data-dact="done"]'); await p.setViewportSize({width: 360, height: 800}); await p.waitForTimeout(300);
  r.ende = await p.evaluate(() => [dashOpen, document.querySelector('#dash').hidden, document.querySelectorAll('.dgrid.pv').length, JSON.parse(N.cfg()).auto.pages.length, pagePlaced && cfg.auto.pages.every(pagePlaced)]);
  await p.evaluate(() => document.querySelector('#liveTabs').scrollIntoView()); await out('d6_live');
  console.log(JSON.stringify(r, null, 1), 'Fehler:', JSON.stringify(errs)); await b.close();
})();
