// Attrappe der Bridge für Browser-Tests (wird nicht ausgeliefert)
(() => {
  const t0 = Date.now();
  const S = {s: +(localStorage.getItem('mock_s') || 0), demo: false, dev: 'AA:BB:CC:11:22:33', devName: 'OBDLink MX+ 53140', scanRun: false, scanPos: 0, dtcTime: 0, cleared: false};
  let cfg = '{"tiles":[{"id":"0D","s":"bogen"},{"id":"0C","s":"bogen"},{"id":"05","s":"bogen"},{"id":"KV","s":"zahl"},{"id":"04","s":"balken"},{"id":"42","s":"zeiger"},{"id":"11","s":"balken"},{"id":"2F","s":"bogen"}],"accent":"#e8b04b","perPage":4,"alerts":true,"autoDtc":true,"autoTrip":true}';
  const cat = [["0D","Geschwindigkeit","Tempo","km/h",0,240,0],["0C","Drehzahl","Drehzahl","U/min",0,7000,0],["04","Motorlast","Last","%",0,100,0],["11","Drosselklappe","Drossel","%",0,100,0],["05","Kühlmitteltemperatur","Kühlmittel","°C",0,130,0,112],["5C","Öltemperatur","Öl","°C",0,150,0,135],["42","Bordspannung","Spannung","V",10,16,1],["2F","Tankfüllstand","Tank","%",0,100,0],["KV","Verbrauch","Verbrauch","l/100",0,30,1],["0F","Ansauglufttemperatur","Ansaugluft","°C",-20,80,0]];
  const names = {}; for (let p = 1; p <= 0xC8; p++) if (p % 32) names[p.toString(16).toUpperCase().padStart(2, '0')] = 'Signal ' + p.toString(16).toUpperCase().padStart(2, '0');
  cat.forEach(c => { if (names[c[0]]) names[c[0]] = c[1]; });
  const trip = () => { const n = 400, o = {id: t0 - 86400000, end: t0 - 86400000 + 2040000, done: true, demo: false, dur: 2040, dist: 32.7, vmax: 124, vavg: 61, rpmMax: 4210, fuel: 2.14, kv: 6.5, brakes: 1, accels: 2, idle: 190, gps: true, points: 2040, t: [], lat: [], lon: [], v: [], rpm: [], load: [], thr: [], cool: [], lph: []};
    let la = 48.137, lo = 11.575, h = .6; for (let i = 0; i < n; i++) { const v = Math.max(0, 60 + 55 * Math.sin(i / 40) + 10 * Math.sin(i / 7)); h += .02 * Math.sin(i / 30); la += v / 3.6 * 5 * Math.cos(h) / 111320; lo += v / 3.6 * 5 * Math.sin(h) / 74000; o.t.push(i * 5.1); o.lat.push(la); o.lon.push(lo); o.v.push(Math.round(v)); o.rpm.push(900 + v * 28); o.load.push(20 + v / 3); o.thr.push(10 + v / 4); o.cool.push(Math.min(90, 30 + i)); o.lph.push(1 + v / 14); } return o; };
  window.N = {
    version: () => '1.0', deviceInfo: () => 'Android 17 (API 37) · samsung SM-S938B', updatedTo: () => '',
    perms: () => '{"bt":true,"loc":true,"bg":false,"notif":true}', requestPerms() {}, requestBgLocation() {}, openAppInfo() {}, btSettings() {},
    devices: () => JSON.stringify([{n: 'OBDLink MX+ 53140', a: 'AA:BB:CC:11:22:33'}, {n: 'Audi MMI 4821', a: '11:22:33:44:55:66'}, {n: 'Galaxy Watch5', a: '77:88:99:AA:BB:CC'}]),
    setDevice(a, n) { S.dev = a; S.devName = n; }, setCarBt() {}, setDemo(v) { S.demo = v; }, connect() { S.s = 2; }, disconnect() { S.s = 0; }, keepOn() {},
    state: () => JSON.stringify({s: S.s, msg: S.s === 2 ? 'Verbunden' : '', adapter: 'STN2255 v5.6.19', proto: 'AUTO, ISO 15765-4 (CAN 11/500)', vin: S.s === 2 ? 'WAUZZZF24MN012345' : '', demo: S.demo, dev: S.dev, devName: S.devName, carBt: '', carBtName: '', nsup: 47,
      trip: S.s === 2 ? {id: t0 - 760000, dur: 760, dist: 12.3, vmax: 104, kv: 6.4, demo: false} : null, alert: '', alertT: 0}),
    live: () => { const t = (Date.now() - t0) / 1000; return JSON.stringify({'0D': 87 + 6 * Math.sin(t), '0C': 2350 + 300 * Math.sin(t * 1.3), '05': 91, 'KV': 6.4 + Math.sin(t / 2), '04': 43 + 10 * Math.sin(t), '42': 14.1, '11': 27 + 8 * Math.sin(t), '2F': 62}); },
    catalog: () => JSON.stringify(cat.map(c => ({id: c[0], n: c[1], k: c[2], u: c[3], min: c[4], max: c[5], d: c[6], c: c[0] === 'KV', hi: c[7], sup: S.s === 2 ? c[0] !== '5C' : null}))),
    cfg: () => cfg, setCfg(j) { cfg = j; },
    command(c) { if (c === 'dtc') S.dtcTime = Date.now(); if (c === 'clear') { S.cleared = true; S.dtcTime = Date.now(); } if (c === 'scan') { S.scanDone = true; } },
    dtc: () => JSON.stringify({time: S.dtcTime, busy: false, mil: !S.cleared && !!S.dtcTime, count: 1, list: S.dtcTime && !S.cleared ? [{c: 'P0420', k: 'gespeichert', e: '7E8', t: 'Katalysator Bank 1: Wirkung zu gering'}, {c: 'P0171', k: 'vorläufig', e: '7E8', t: 'Gemisch Bank 1 zu mager'}] : [],
      ready: S.dtcTime ? [['Zündaussetzer', true], ['Kraftstoffsystem', true], ['Katalysator', false], ['Lambdasonden', true], ['Tankentlüftung', false]] : [], freeze: S.dtcTime && !S.cleared ? {code: 'P0420', vals: [['Drehzahl', '2.400 U/min'], ['Geschwindigkeit', '87 km/h'], ['Motorlast', '55 %'], ['Kühlmitteltemperatur', '89 °C']]} : {}}),
    scan: () => { const res = {}; if (S.scanDone) Object.keys(names).forEach((id, i) => { const ok = cat.some(c => c[0] === id) || (i * 7) % 5 === 0 && i < 110; res[id] = [ok ? 'ok' : (i % 41 === 0 ? 'err' : 'none'), ok ? '1A2B' : (i % 41 === 0 ? 'CAN ERROR' : ''), id === '0C' ? '2.350 U/min' : id === '05' ? '91 °C' : id === '0D' ? '87 km/h' : '']; }); return JSON.stringify({run: false, pos: 0, total: 194, time: Date.now() - 120000, vin: 'WAUZZZF24MN012345', res: S.scanDone ? res : null, names}); },
    trips: () => JSON.stringify([{id: t0 - 86400000, end: 0, done: true, dur: 2040, dist: 32.7, vmax: 124, vavg: 61, fuel: 2.14, kv: 6.5}, {id: t0 - 2 * 86400000, done: true, dur: 840, dist: 9.4, vmax: 72, vavg: 38, fuel: .71, kv: 7.6}, {id: t0 - 3 * 86400000, done: true, dur: 3900, dist: 71.2, vmax: 141, vavg: 74, fuel: 4.2, kv: 5.9, demo: true}]),
    trip: () => JSON.stringify(trip()), tripDelete() {}, tripExport() {},
    canOverlay: () => false, allowOverlay() {}, canInstall: () => true, allowInstall() {}, openUrl() {}, share() {}, installUpdate() {}
  };
})();
