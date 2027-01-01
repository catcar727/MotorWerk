/* MotorWerk – Aufbau wie WetterWerk / Tourwerk / MuskelWerk */
'use strict';
const N = window.N || null;
const U = window.U || null; // Selbst-Update: nur in der Direkt-Fassung, fehlt in der Fassung aus Google Play
const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)];
const esc = t => String(t == null ? '' : t).replace(/[&<>"]/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;'}[c]));
const J = (f, d) => { try { return JSON.parse(f()); } catch (e) { return d; } };
const VER = N ? N.version() : '1.0';
const UPD_REPO = 'catcar727/MotorWerk';
const LS = {
  get(k, d) { try { const v = localStorage.getItem('mw_' + k); return v == null ? d : JSON.parse(v); } catch (e) { return d; } },
  set(k, v) { try { localStorage.setItem('mw_' + k, JSON.stringify(v)); } catch (e) {} }
};
const ui = Object.assign({autoUpdate: true, keepOn: true, autoConnect: true}, LS.get('ui', {}));
const saveUi = () => LS.set('ui', ui);
const firstRun = !LS.get('newsSeen', null);
let toastT;
function toast(t) { const e = $('#toast'); e.textContent = t; e.classList.add('show'); clearTimeout(toastT); toastT = setTimeout(() => e.classList.remove('show'), 2600); }
window.toast = toast;
$$('.vlabel').forEach(e => e.textContent = VER);
// Uhrzeit (UH) kommt als Minuten seit Mitternacht; bei Uhrzeit, Kilometerstand und Strecke gibt es keinen Balken
const uhr = v => String(Math.floor(v / 60)).padStart(2, '0') + ':' + String(Math.floor(v % 60)).padStart(2, '0');
const PLAIN = ['A6', 'TK', 'UH'];
const defStyle = id => PLAIN.includes(id) ? 'ziffer' : id === 'ZH' || id[0] === 'X' ? 'zahl' : 'bogen';
const vt = (p, v) => p.id === 'UH' ? uhr(v) : de(v, p.d);
const de = (v, d) => v == null || isNaN(v) ? '–' : Number(v).toLocaleString('de-DE', {minimumFractionDigits: d || 0, maximumFractionDigits: d || 0});
const dur = s => s >= 3600 ? Math.floor(s / 3600) + ' h ' + Math.round(s % 3600 / 60) + ' min' : Math.max(1, Math.round(s / 60)) + ' min';

/* ---------- Zustand ---------- */
let cfg = J(() => N.cfg(), {tiles: [], accent: '#e8b04b', perPage: 4, alerts: true, autoDtc: true, autoTrip: true});
let cat = [], catById = {}, st = {s: 0, msg: ''}, live = {};
const STYLES = [['bogen', 'Bogen'], ['tacho', 'Tacho'], ['zeiger', 'Zeiger'], ['segment', 'Segment'], ['ring', 'Ring'], ['balken', 'Balken'], ['zahl', 'Zahl'], ['verlauf', 'Verlauf'], ['halb', 'Halbkreis'], ['saeule', 'Säule'], ['block', 'Blöcke'],
  ['schraeg', 'Leuchtband'], ['faecher', 'Fächer'], ['treppe', 'Treppe'], ['punkte', 'Punktkreis'], ['hud', 'Klammern'], ['fuell', 'Füllstand'], ['skala', 'Laufskala'], ['ziffer', 'Ziffern']];
const ROUND = ['bogen', 'tacho', 'zeiger', 'segment', 'ring', 'faecher', 'punkte', 'hud', 'fuell'];
const TONES = [['auto', 'Automatisch'], ['akzent', 'Eine Farbe'], ['ampel', 'Grün–Gelb–Rot'], ['temp', 'Kalt–Heiß']];
const NIGHTS = ['#c8442f', '#b9772a', '#5c8f66', '#4f7fa8', '#8a8a8a'];
// Ergänzt, was ältere Einstellungen noch nicht kennen. Android Auto hat eine eigene Auswahl (höchstens 4 je Seite).
function normCfg() {
  let neu = false;
  if (!cfg.auto) { cfg.auto = {tiles: JSON.parse(JSON.stringify(cfg.tiles || [])), perPage: Math.min(4, cfg.perPage || 4), layout: 'raster', band: false, standPage: 0, drivePage: 0}; neu = true; }
  if (!cfg.auto.pages) {
    // ältere Einstellungen: eine Liste und „pro Seite“ – daraus werden einmalig feste Seiten
    const all = cfg.auto.tiles || [], per = Math.max(1, Math.min(4, cfg.auto.perPage || 4));
    cfg.auto.pages = [];
    for (let i = 0; i < all.length; i += per) cfg.auto.pages.push({tiles: all.slice(i, i + per), layout: cfg.auto.layout || 'raster'});
    delete cfg.auto.tiles; delete cfg.auto.perPage; delete cfg.auto.layout; neu = true;
  }
  cfg.auto.pages.forEach(placePage);
  if (!cfg.auto.theme) cfg.auto.theme = 'klar';
  if (!cfg.auto.tap) cfg.auto.tap = 'zoom';
  if (!cfg.shift) cfg.shift = {on: false, rpm: 3000};
  if (!cfg.nightAccent) cfg.nightAccent = NIGHTS[0];
  if (!cfg.night) cfg.night = 'auto';
  return neu;
}
let tgt = 'phone';
// Android Auto: frei zusammengestellte Seiten mit je 1 bis 4 Anzeigen. curPg = Seite, die gerade bearbeitet wird.
let curPg = 0, holdPg = -1;
const PG = () => cfg.auto.pages;
const TL = () => tgt === 'auto' ? (PG()[curPg] || (PG()[curPg] = {tiles: [], layout: 'raster'})).tiles : cfg.tiles;
const setTL = l => { if (tgt === 'auto') PG()[curPg].tiles = l; else cfg.tiles = l; };
const autoPages = () => Math.max(1, PG().filter(x => x.tiles.length).length);
const COLS = 4, ROWS = 2;
const pagePlaced = pg => { const u = {}; for (const t of pg.tiles) { if (!(t.w >= 1 && t.h >= 1 && t.x >= 0 && t.y >= 0 && t.x + t.w <= COLS && t.y + t.h <= ROWS)) return false; for (let i = t.x; i < t.x + t.w; i++) for (let j = t.y; j < t.y + t.h; j++) { if (u[i + ',' + j]) return false; u[i + ',' + j] = 1; } } return true; };
// Fehlt der Platz im Raster (ältere Einstellungen), wird die Seite nach Anzahl sinnvoll aufgeteilt – genau wie im Auto
function placePage(pg) {
  if (pg.tiles.length > COLS * ROWS) pg.tiles.length = COLS * ROWS;
  if (pagePlaced(pg)) return;
  const n = pg.tiles.length, fk = pg.layout === 'fokus';
  const r = n === 1 ? [[0, 0, 4, 2]] : n === 2 ? [[0, 0, 2, 2], [2, 0, 2, 2]] : n === 3 ? [[0, 0, 2, 2], [2, 0, 2, 1], [2, 1, 2, 1]] :
    n === 4 && fk ? [[0, 0, 2, 2], [2, 0, 2, 1], [2, 1, 1, 1], [3, 1, 1, 1]] : n === 4 ? [[0, 0, 2, 1], [2, 0, 2, 1], [0, 1, 2, 1], [2, 1, 2, 1]] : pg.tiles.map((_, i) => [i % COLS, Math.floor(i / COLS), 1, 1]);
  pg.tiles.forEach((t, i) => { [t.x, t.y, t.w, t.h] = r[i]; });
}
// passt ein Feld (x, y, w, h) auf die Seite, ohne eine andere Anzeige zu überdecken?
const fits = (pg, x, y, w, h, skip) => x >= 0 && y >= 0 && w >= 1 && h >= 1 && x + w <= COLS && y + h <= ROWS && !pg.tiles.some(t => t !== skip && x < t.x + t.w && t.x < x + w && y < t.y + t.h && t.y < y + h);
const freeCell = (pg, w, h) => { for (let y = 0; y <= ROWS - h; y++) for (let x = 0; x <= COLS - w; x++) if (fits(pg, x, y, w, h)) return [x, y]; return null; };
const THEMES = [['klar', 'Werk klar'], ['cockpit', 'Cockpit'], ['karten', 'Karten'], ['digital', 'Digital'], ['retro', 'Retro'], ['abendrot', 'Neon'], ['terminal', 'Leuchtgrün']];
// Seitenarten mit sechs festen Plätzen
const fest = l => l === 'quer' || l === 'lcd';
// leere Seiten verschwinden, außer der, die gerade gefüllt wird
function prunePages() {
  const keep = PG()[holdPg];
  cfg.auto.pages = PG().filter(x => x.tiles.length || x === keep);
  holdPg = keep ? PG().indexOf(keep) : -1;
  const n = autoPages(); cfg.auto.standPage = Math.min(cfg.auto.standPage || 0, n); cfg.auto.drivePage = Math.min(cfg.auto.drivePage || 0, n);
}
const nightOn = () => { const h = new Date().getHours(); return cfg.night === 'an' || (cfg.night === 'auto' && (h >= 20 || h < 6)); };
function applyColors() { const n = nightOn(), r = document.documentElement; r.style.setProperty('--acc', n ? cfg.nightAccent : cfg.accent); r.classList.toggle('night', n); }
const COLORS = ['#e8b04b', '#e5674f', '#e58a4f', '#d9d04e', '#7cc08a', '#4fc3b0', '#5aa9e6', '#7d8cf0', '#b584e8', '#e87fb4', '#ffffff'];
function saveCfg() { N && N.setCfg(JSON.stringify(cfg)); applyColors(); }
if (normCfg()) saveCfg();
function loadCat() { cat = J(() => N.catalog(), []); catById = {}; cat.forEach(p => catById[p.id] = p); }
function loadState() { st = J(() => N.state(), {s: 0, msg: ''}); }
const perms = () => J(() => N.perms(), {bt: true, scan: true, loc: true, notif: true, bg: true});

/* ---------- Otto ---------- */
const TIPS = [
  'Tipp auf eine Anzeige, um Stil oder Reihenfolge zu ändern.',
  'Die Anzeigen hier sind dieselben wie im Auto.',
  'Im Auto wechselst du mit einem Tipp auf den Bildschirm die Seite.',
  'Fahrten zeichne ich von selbst auf, sobald der Motor läuft.',
  'Beim Verbinden schaue ich nach neuen Fehlercodes.',
  'Unter Fahrzeug › Signale teste ich, was dein Auto wirklich antwortet.',
  'Ohne Adapter? Der Demo-Modus zeigt dir alles mit einem gedachten Auto.',
  'Wird das Kühlmittel zu heiß, melde ich mich.'
];
let lastS = -1;
function renderHero() {
  const o = $('#otto');
  o.classList.remove('happy', 'sleepy');
  const t = st.trip;
  if (st.s === 2) {
    o.classList.add('happy');
    $('#sayT').textContent = t ? 'Fahrt läuft' : 'Verbunden';
    $('#sayS').textContent = t ? de(t.dist, 1) + ' km · ' + dur(t.dur) + (t.kv ? ' · ' + de(t.kv, 1) + ' l/100' : '')
      : (st.demo ? 'Demo-Fahrzeug' : (st.devName || 'Adapter')) + (st.proto ? ' · ' + st.proto.replace('AUTO, ', '') : '');
    $('#mouth').setAttribute('d', 'M49 72q11 10 22 0');
  } else if (st.s === 1) {
    $('#sayT').textContent = 'Verbinde …';
    $('#sayS').textContent = st.msg || '';
    $('#mouth').setAttribute('d', 'M53 75q7 3 14 0');
  } else if (st.s === 3) {
    $('#sayT').textContent = 'Keine Verbindung';
    $('#sayS').textContent = st.msg || '';
    $('#mouth').setAttribute('d', 'M51 77q9-6 18 0');
  } else {
    o.classList.add('sleepy');
    $('#sayT').textContent = 'Nicht verbunden';
    $('#sayS').textContent = st.msg ? st.msg : (st.dev || st.demo ? 'Tipp oben rechts zum Verbinden.' : 'Wähle zuerst deinen Adapter.');
    $('#mouth').setAttribute('d', 'M55 75h10');
  }
  $('#conBtn').classList.toggle('off', st.s === 0 || st.s === 3);
  $('#conBtn').classList.toggle('live', st.s === 2);
}
$('#otto').addEventListener('click', () => {
  const f = $('#otto'); f.classList.remove('poke'); void f.getBoundingClientRect(); f.classList.add('poke');
  $('#bubble').textContent = TIPS[Math.floor(Math.random() * TIPS.length)];
});
function connect() {
  if (!N) return;
  const p = perms();
  if (!st.demo && !p.bt) { N.requestPerms(); return toast('Bitte Bluetooth erlauben'); }
  if (!st.demo && !st.dev) return pickDevice();
  N.connect(); st.s = 1; st.msg = ''; renderHero(); renderSetup();
}
$('#conBtn').addEventListener('click', () => {
  if (!N) return;
  if (st.s === 1 || st.s === 2) { N.disconnect(); toast('Getrennt'); } else connect();
  setTimeout(tickState, 300);
});

/* ---------- Einrichtung auf der Live-Seite ---------- */
function renderSetup() {
  const p = perms();
  if (st.s === 2 || st.s === 1) { $('#setup').innerHTML = ''; return; }
  const hasDev = !!st.dev;
  let h = '<div class="steps">';
  if (!st.demo) {
    h += `<div class="step ${p.bt && p.loc ? 'done' : ''}"><div class="no">1</div><div class="l">Berechtigungen<small>Bluetooth für den Adapter, Standort für die Route, Mitteilungen für Warnungen</small></div>${p.bt && p.loc && p.notif ? '' : '<button class="btn" data-a="perm">Erlauben</button>'}</div>`;
    h += `<div class="step ${hasDev ? 'done' : ''}"><div class="no">2</div><div class="l">${hasDev ? esc(st.devName) : 'Adapter wählen'}<small>${hasDev ? 'Dein OBD-Adapter' + (st.le ? ' · Bluetooth LE' : '') : 'Adapter vorher in den Bluetooth-Einstellungen koppeln (beim OBDLink MX+ die Taste am Adapter drücken)'}</small></div><button class="btn" data-a="dev">${hasDev ? 'Ändern' : 'Wählen'}</button></div>`;
    h += `<div class="step"><div class="no">3</div><div class="l">Verbinden<small>Adapter einstecken, Zündung an</small></div><button class="btn solid" data-a="con">Verbinden</button></div>`;
    h += `<div class="step"><div class="no">·</div><div class="l">Erst einmal ausprobieren?<small>Der Demo-Modus zeigt alles mit einem gedachten Auto</small></div><button class="btn" data-a="demo">Demo</button></div>`;
  } else {
    h += `<div class="step done"><div class="no">·</div><div class="l">Demo-Modus ist an<small>Es wird kein Adapter gebraucht</small></div><button class="btn solid" data-a="con">Starten</button></div>`;
    h += `<div class="step"><div class="no">·</div><div class="l">Echtes Auto<small>Demo-Modus beenden und Adapter verbinden</small></div><button class="btn" data-a="nodemo">Beenden</button></div>`;
  }
  $('#setup').innerHTML = h + '</div>';
}
$('#setup').addEventListener('click', e => {
  const b = e.target.closest('[data-a]'); if (!b || !N) return;
  const a = b.dataset.a;
  if (a === 'perm') N.requestPerms();
  if (a === 'dev') pickDevice();
  if (a === 'con') connect();
  if (a === 'demo') { N.setDemo(true); loadState(); connect(); }
  if (a === 'nodemo') { N.setDemo(false); loadState(); renderHero(); renderSetup(); }
});
function pickDevice() {
  const p = perms();
  if (N && !p.bt) { N.requestPerms(); return toast('Bitte zuerst Bluetooth erlauben'); }
  const devs = J(() => N.devices(), []);
  devs.sort((a, b) => (/obd|elm|vlink|vgate|scan/i.test(b.n) ? 1 : 0) - (/obd|elm|vlink|vgate|scan/i.test(a.n) ? 1 : 0) || a.n.localeCompare(b.n));
  let h = '<p>Gekoppelte Bluetooth-Geräte. Fehlt dein Adapter, kopple ihn zuerst in den Bluetooth-Einstellungen.</p>';
  h += devs.map(d => `<div class="set"><div class="l">${esc(d.n)}<small>${esc(d.a)}</small></div><button class="btn ${d.a === st.dev ? 'solid' : ''}" data-dev="${esc(d.a)}" data-n="${esc(d.n)}">${d.a === st.dev ? 'Gewählt' : 'Wählen'}</button></div>`).join('') || '<div class="empty">Kein gekoppeltes Gerät gefunden.</div>';
  h += '<button class="btn wide" data-bt="1">Bluetooth-Einstellungen öffnen</button>';
  h += '<div class="sec"><h2>Bluetooth LE</h2><p>Manche Adapter werden nicht gekoppelt, sondern direkt per Bluetooth LE gefunden. Hier kannst du sie suchen und testen.</p><button class="btn wide" data-lescan="1" style="margin-top:0">LE-Adapter suchen</button></div>';
  openSheet('Adapter wählen', h);
}
let leTimer = null;
function leSheet() {
  if (!perms().scan || !perms().bt) { N.requestPerms(); return toast('Bitte zuerst Bluetooth erlauben'); }
  if (!N.bleScan()) return toast('Suche nicht möglich – ist Bluetooth an?');
  openSheet('LE-Adapter suchen', '<div id="leList"><div class="empty">Suche läuft …</div></div>');
  clearInterval(leTimer);
  const draw = () => {
    const box = $('#leList'); if (!box || $('#sheet').hidden) return clearInterval(leTimer);
    const f = J(() => N.bleFound(), {run: false, list: []});
    const list = f.list.filter(d => d.n).sort((a, b) => b.r - a.r), anon = f.list.length - list.length;
    box.innerHTML = '<p>' + (f.run ? 'Suche läuft … Adapter einstecken, Zündung an.' : 'Suche beendet.') + '</p>' +
      (list.map(d => `<div class="set"><div class="l">${esc(d.n)}<small>${esc(d.a)} · Signal ${d.r} dBm</small></div><button class="btn small" data-letest="${esc(d.a)}" data-n="${esc(d.n)}">Testen</button><button class="btn small ${st.dev === d.a ? 'solid' : ''}" data-le="${esc(d.a)}" data-n="${esc(d.n)}">Wählen</button></div>`).join('') || (f.run ? '' : '<div class="empty">Kein benanntes Gerät gefunden.</div>')) +
      (anon ? `<p class="hint">${anon} weitere Geräte ohne Namen ausgeblendet.</p>` : '') +
      (f.run ? '' : '<button class="btn wide" data-lescan="1">Erneut suchen</button>');
    if (!f.run) clearInterval(leTimer);
  };
  draw(); leTimer = setInterval(draw, 1000);
}
let leReport = '';
window.onBleTest = (verdict, report) => {
  leReport = report;
  openSheet('Adapter-Test', `<p><b>${esc(verdict)}</b></p><pre class="rep">${esc(report)}</pre><button class="btn solid wide" data-share="1">Ergebnis teilen</button>`);
};
function pickCarBt() {
  const list = st.carBtList || [], on = new Set(list.map(d => d.a));
  const devs = J(() => N.devices(), []).filter(d => d.a !== st.dev);
  list.forEach(d => { if (!devs.some(x => x.a === d.a)) devs.push(d); });
  let h = '<p>Wähle ein oder mehrere Bluetooth-Geräte, zum Beispiel die Freisprechanlage jedes deiner Autos. Sobald sich das Handy mit einem davon verbindet, startet MotorWerk von selbst – auch ohne Android Auto.</p>';
  h += devs.map(d => `<label class="set"><div class="l">${esc(d.n)}<small>${esc(d.a)}</small></div><span class="sw"><input type="checkbox" data-carsw="${esc(d.a)}" data-n="${esc(d.n)}" ${on.has(d.a) ? 'checked' : ''}><span></span></span></label>`).join('') || '<div class="empty">Kein gekoppeltes Gerät gefunden.</div>';
  h += '<p class="hint">Der OBD-Adapter selbst eignet sich nicht als Auslöser: Er meldet sich nie von sich aus beim Handy. Damit beim Autostart auch die Route aufgezeichnet wird, braucht MotorWerk den Standortzugriff „Immer zulassen“ (Einstellungen › Berechtigungen).</p>';
  openSheet('Autostart über Bluetooth', h);
}

/* ---------- Anzeigen ---------- */
const ARC = 'M21.72 80.28A40 40 0 1 1 78.28 80.28';
const niceStep = raw => { const pw = Math.pow(10, Math.floor(Math.log10(raw))), f = raw / pw; return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10) * pw; };
const arcP = (cx, cy, r, a0, a1) => { const q = a => [(cx + Math.cos(a * Math.PI / 180) * r).toFixed(2), (cy + Math.sin(a * Math.PI / 180) * r).toFixed(2)], s = q(a0), e = q(a1); return `M${s[0]} ${s[1]}A${r} ${r} 0 ${a1 - a0 > 180 ? 1 : 0} 1 ${e[0]} ${e[1]}`; };
const hist = {}; let histAt = 0;
// Farben entlang der Skala: "temp" = kalt blau bis heiß rot, "ampel" = grün, gelb, rot; Rot beginnt an der Warnschwelle
const TEMP = [[74, 144, 226], [69, 184, 216], [108, 195, 138], [232, 194, 75], [229, 103, 79]], AMPEL = [[108, 195, 138], [108, 195, 138], [232, 194, 75], [229, 103, 79]];
const AMP_IDS = new Set(['0C', '04', '11', 'LD', 'KV', 'KH', '5E', 'XR', 'XL']);
const toneMode = (t, p) => ['akzent', 'temp', 'ampel'].includes(t.c) ? t.c : p.u === '°C' ? 'temp' : AMP_IDS.has(t.id) ? 'ampel' : 'akzent';
const hotAt = p => p.hi != null && p.hi < p.max && p.hi > p.min ? (p.hi - p.min) / (p.max - p.min) : .88;
// Stil Neon im Auto: eigener Verlauf über den ganzen Wertebereich
let RAMP = false;
const NEON = [[122, 77, 255], [255, 77, 154], [255, 162, 58]];
function tone(m, p, f) {
  if (RAMP) { const q = Math.max(0, Math.min(1, f)) * 2, i = Math.min(1, Math.floor(q)), c = NEON[i].map((x, j) => Math.round(x + (NEON[i + 1][j] - x) * (q - i))); return `rgb(${c[0]},${c[1]},${c[2]})`; }
  if (m === 'akzent') return 'var(--acc)';
  const h = hotAt(p), at = m === 'temp' ? [0, h * .5, h * .78, h * .92, h] : [0, h * .62, h * .85, h], col = m === 'temp' ? TEMP : AMPEL;
  let c = col[col.length - 1];
  if (f < h) for (let i = 1; i < at.length; i++) if (f <= at[i]) { const q = at[i] > at[i - 1] ? Math.max(0, (f - at[i - 1]) / (at[i] - at[i - 1])) : 0; c = col[i - 1].map((x, j) => Math.round(x + (col[i][j] - x) * q)); break; }
  return `rgb(${c[0]},${c[1]},${c[2]})`;
}
const scaleNum = (p, v) => { const x = p.max >= 2000 ? v / 1000 : v; return Math.abs(x - Math.round(x)) < 1e-6 ? String(Math.round(x)) : de(x, 1); };
const SHIFTS = [1500, 2000, 2500, 3000, 3500, 4000, 5000, 6000];
function gaugeSvg(t, i) {
  const p = catById[t.id]; if (!p) return '';
  const lab = esc(p.k), unit = esc(p.u);
  const m = RAMP ? 'ampel' : toneMode(t, p), tn = m !== 'akzent';
  // farbiger Bogen aus kleinen Stücken, jedes in der Farbe seiner Stelle
  const slices = (cx, cy, r, a0, sweep, n, sw, fix) => { let o = ''; for (let k = 0; k < n; k++) o += `<path class="sl${fix ? ' on fix' : ''}" data-f="${k / n}" stroke-width="${sw}" style="--c:${tone(m, p, (k + .5) / n)}" d="${arcP(cx, cy, r, a0 + sweep * k / n - .4, a0 + sweep * (k + 1) / n + .4)}"/>`; return o; };
  const bar = (x0, y0, x1, y1, sw) => { let o = ''; for (let k = 0; k < 40; k++) o += `<path class="sl" data-f="${k / 40}" stroke-width="${sw}" style="--c:${tone(m, p, (k + .5) / 40)}" d="M${(x0 + (x1 - x0) * k / 40).toFixed(2)} ${(y0 + (y1 - y0) * k / 40).toFixed(2)}L${(x0 + (x1 - x0) * (k + 1.1) / 40).toFixed(2)} ${(y0 + (y1 - y0) * (k + 1.1) / 40).toFixed(2)}"/>`; return o; };
  let inner = '', W = 100, cells = 0;
  // Leuchtfelder: jedes ein Strich in seiner Farbe; breite Felder nutzen im Raster die ganze Breite
  if (t.w && ['schraeg', 'treppe', 'skala', 'ziffer'].includes(t.s)) W = Math.round(100 * Math.max(1, Math.min(4, carAspect() * t.w / 4 / (t.h / 2))));
  const cel = (k, n, sw, d, cap) => `<path class="cel${cap ? ' rnd' : ''}" data-k="${k}" stroke-width="${sw}" style="--c:${tone(m, p, (k + .5) / n)}" d="${d}"/>`;
  const vl = (x, y, fs, fw, cls) => `<text class="val${cls ? ' ' + cls : ''}" x="${x}" y="${y}" font-size="${fs}" data-fs="${fs}" data-fw="${fw}"></text>`;
  const labU = lab.toUpperCase() + (unit ? ' · ' + unit : '');
  if (t.s === 'schraeg') {
    const n = cells = Math.max(20, Math.min(48, Math.round(24 * W / 100))), x0 = W * .07, sl = 11.7, e = (W * .86 - sl) / n;
    for (let k = 0; k < n; k++) { const q = x0 + e * (k + .5); inner += cel(k, n, (e * .62).toFixed(2), `M${(q + sl).toFixed(2)} 12L${q.toFixed(2)} 38`); }
    inner += vl(W / 2, 74, 34, W * .8) + `<text class="lab" x="${W / 2}" y="89" font-size="6.4">${labU}</text>`;
  } else if (t.s === 'ziffer') {
    const n = s7cells(p), w = s7w(n), pl = PLAIN.includes(t.id), sc = Math.min(pl ? .5 : .4, W * .82 / w), bn = cells = pl ? 0 : Math.max(14, Math.min(40, Math.round(18 * W / 100))), e = W * .82 / bn;
    inner = `<text class="lab" x="${W / 2}" y="18" font-size="6.4">${labU}</text><text class="val" style="display:none"></text>` + s7g(n, `translate(${(W / 2 - w * sc / 2).toFixed(2)} ${((pl ? 56 : 47) - 50 * sc).toFixed(2)}) scale(${sc.toFixed(3)}) `);
    for (let k = 0; k < bn; k++) inner += cel(k, bn, (e * .72).toFixed(2), `M${(W * .09 + e * (k + .5)).toFixed(2)} 76V87`);
  } else if (t.s === 'faecher') {
    cells = 26;
    for (let k = 0; k < 26; k++) { const sw = 4.3 + 11.9 * k / 25, e = 270 / 26; inner += cel(k, 26, sw.toFixed(2), arcP(50, 52, 44.6 - sw / 2, 135 + k * e + 1.1, 135 + (k + 1) * e - 1.1)); }
    inner += vl(49, 59, 24, 47) + `<text class="unit" x="50" y="69" font-size="6">${unit}</text><text class="lab" x="50" y="95" font-size="6.4">${lab.toUpperCase()}</text>`;
  } else if (t.s === 'treppe') {
    const n = cells = Math.max(12, Math.min(28, Math.round(14 * W / 100))), x0 = W * .09, e = W * .82 / n;
    for (let k = 0; k < n; k++) { const q = (x0 + e * (k + .5)).toFixed(2); inner += cel(k, n, (e * .66).toFixed(2), `M${q} 86V${(80 - 64 * k * k / (n - 1) / (n - 1)).toFixed(2)}`); }
    inner += `<text class="lab st" x="${x0}" y="17" font-size="6.4">${labU}</text>` + vl(x0, 47, 29, W * .52, 'st');
  } else if (t.s === 'punkte') {
    cells = 30;
    for (let k = 0; k < 30; k++) { const a = (135 + 270 * k / 29) * Math.PI / 180; inner += cel(k, 30, (2.3 + 2.7 * k / 29).toFixed(2), `M${(50 + Math.cos(a) * 42).toFixed(2)} ${(52 + Math.sin(a) * 42).toFixed(2)}h.01`, 1); }
    inner += vl(50, 60, 28, 59) + `<text class="unit" x="50" y="71" font-size="6">${unit}</text><text class="lab" x="50" y="95" font-size="6.4">${lab.toUpperCase()}</text>`;
  } else if (t.s === 'hud') {
    cells = 14; const e = 104 / 14;
    for (let k = 0; k < 14; k++) inner += cel(k, 14, 5.7, arcP(50, 50, 41.8, 128 + k * e + .9, 128 + (k + 1) * e - .9) + arcP(50, 50, 41.8, 52 - (k + 1) * e + .9, 52 - k * e - .9));
    inner += `<text class="lab" x="50" y="32" font-size="6.4">${lab.toUpperCase()}</text>` + vl(50, 60, 32, 63) + `<text class="unit" x="50" y="72" font-size="6">${unit}</text>`;
  } else if (t.s === 'fuell') {
    inner = `<circle class="fbg" cx="50" cy="50" r="43"/><path class="lvl"/><path class="lvt"/><circle class="frm" cx="50" cy="50" r="43"/><text class="lab" x="50" y="33" font-size="6.4">${lab.toUpperCase()}</text>` + vl(50, 60, 30, 68) + `<text class="lab" x="50" y="71" font-size="6">${unit}</text>`;
  } else if (t.s === 'skala') {
    inner = `<text class="lab" x="${W / 2}" y="17" font-size="6.4">${labU}</text>` + vl(W / 2, 50, 31, W * .8) + `<g class="tape" data-w="${W}"></g><line class="tmk" x1="${W / 2}" y1="61" x2="${W / 2}" y2="79.6"/>`;
  } else if (t.s === 'halb') {
    inner = `<path class="bg" d="${arcP(50, 62, 40, 180, 360)}" stroke-width="7"/>` + (tn ? slices(50, 62, 40, 180, 180, 36, 7) : `<path class="fg" pathLength="100" stroke-dasharray="100" stroke-dashoffset="100" d="${arcP(50, 62, 40, 180, 360)}" stroke-width="7"/>`) +
      `<line class="mk" x1="4.5" y1="62" x2="15.5" y2="62"/><text class="val" x="50" y="60" font-size="20"></text><text class="lab" x="50" y="75" font-size="5.6">${lab.toUpperCase()}${unit ? ' · ' + unit : ''}</text>` +
      `<text class="unit" x="10" y="75" font-size="5">${scaleNum(p, p.min)}</text><text class="unit" x="90" y="75" font-size="5">${scaleNum(p, p.max)}</text>`;
  } else if (t.s === 'saeule') {
    let sc = '';
    for (let k = 0; k <= 4; k++) { const y = 88 - 76 * k / 4; sc += `<line class="tk" x1="27.5" y1="${y}" x2="30" y2="${y}"/><text class="unit st" x="32" y="${y + 1.6}" font-size="4.6">${scaleNum(p, p.min + (p.max - p.min) * k / 4)}</text>`; }
    inner = `<path class="bg" d="M22 88V12" stroke-width="7"/>` + (tn ? bar(22, 88, 22, 12, 7) : `<path class="fg" pathLength="100" stroke-dasharray="100" stroke-dashoffset="100" d="M22 88V12" stroke-width="7"/>`) + sc +
      `<text class="lab" x="68" y="34" font-size="6">${lab.toUpperCase()}</text><text class="val" x="68" y="60" font-size="22"></text><text class="unit" x="68" y="71" font-size="6">${unit}</text>`;
  } else if (t.s === 'block') {
    let bl = '';
    for (let k = 0; k < 20; k++) bl += `<rect class="blk" data-k="${k}" x="${(10 + k * 4.04).toFixed(2)}" y="66" width="3.3" height="9" style="--c:${tone(m, p, (k + .5) / 20)}"/>`;
    inner = `<text class="lab" x="50" y="24" font-size="6.6">${lab.toUpperCase()}</text><text class="val" x="50" y="55" font-size="26"></text>` + bl +
      `<text class="unit st" x="10" y="84" font-size="5">${scaleNum(p, p.min)}</text><text class="unit" x="50" y="84" font-size="5.4">${p.max >= 2000 ? '×1000 ' : ''}${unit}</text><text class="unit" x="90" y="84" font-size="5" style="text-anchor:end">${scaleNum(p, p.max)}</text>`;
  } else if (t.s === 'zeiger') {
    let ticks = '';
    for (let k = 0; k <= 10; k++) {
      const a = (135 + 27 * k) * Math.PI / 180, r1 = 40, r2 = k % 5 === 0 ? 33.5 : 36.5;
      ticks += `<line class="tick" data-k="${k}"${tn ? ` style="--c:${tone(m, p, k / 10)}"` : ''} x1="${(50 + Math.cos(a) * r1).toFixed(2)}" y1="${(52 + Math.sin(a) * r1).toFixed(2)}" x2="${(50 + Math.cos(a) * r2).toFixed(2)}" y2="${(52 + Math.sin(a) * r2).toFixed(2)}" stroke-width="${k % 5 === 0 ? 1.4 : .9}"/>`;
    }
    inner = ticks + `<line class="ndl" x1="50" y1="52" x2="81" y2="52"/><circle class="hub" cx="50" cy="52" r="2.4"/>` +
      `<text class="val" x="50" y="80" font-size="15"></text><text class="unit" x="50" y="90" font-size="6.2">${lab}${unit ? ' · ' + unit : ''}</text>`;
  } else if (t.s === 'tacho') {
    const k = p.max >= 2000, div = k ? 1000 : 1, step = niceStep((p.max - p.min) / 6);
    let sc = `<path class="rim" d="${arcP(50, 52, 40, 135, 405)}"/>`;
    if (tn) sc += slices(50, 52, 38.4, 135, 270, 54, 2.2, true);
    else if (p.hi != null && p.hi < p.max) sc += `<path class="hot" d="${arcP(50, 52, 38.4, 135 + 270 * (p.hi - p.min) / (p.max - p.min), 405)}"/>`;
    for (let tv = Math.ceil(p.min / step - 1e-9) * step; tv <= p.max + 1e-9; tv += step / 2) {
      const major = Math.abs(tv / step - Math.round(tv / step)) < 1e-6, a = (135 + 270 * (tv - p.min) / (p.max - p.min)) * Math.PI / 180, r2 = major ? 34.5 : 37;
      sc += `<line class="tk${major ? ' mj' : ''}" x1="${(50 + Math.cos(a) * 40).toFixed(2)}" y1="${(52 + Math.sin(a) * 40).toFixed(2)}" x2="${(50 + Math.cos(a) * r2).toFixed(2)}" y2="${(52 + Math.sin(a) * r2).toFixed(2)}"/>`;
      if (major) { const sh = tv / div; sc += `<text class="num" x="${(50 + Math.cos(a) * 28.5).toFixed(2)}" y="${(54 + Math.sin(a) * 28.5).toFixed(2)}" font-size="5.6">${Math.abs(sh - Math.round(sh)) < 1e-6 ? Math.round(sh) : de(sh, 1)}</text>`; }
    }
    inner = sc + `<text class="unit" x="50" y="41" font-size="4.6">${k ? '×1000 ' : ''}${unit}</text><line class="ndl" x1="45" y1="52" x2="83" y2="52"/><circle class="hub" cx="50" cy="52" r="2.6"/>` +
      `<text class="val" x="50" y="78" font-size="13"></text><text class="lab" x="50" y="86.5" font-size="5.2">${lab.toUpperCase()}</text>`;
  } else if (t.s === 'segment') {
    let sg = '';
    for (let k = 0; k < 28; k++) { const hot = p.hi != null && p.min + (k + .5) / 28 * (p.max - p.min) > p.hi; sg += `<path class="seg${hot && !tn ? ' hot' : ''}" data-k="${k}"${tn ? ` style="--c:${tone(m, p, (k + .5) / 28)}"` : ''} d="${arcP(50, 53, 39, 135 + k * 270 / 28 + 1.1, 135 + (k + 1) * 270 / 28 - 1.1)}"/>`; }
    inner = sg + `<text class="val" x="50" y="60" font-size="22"></text><text class="unit" x="50" y="71" font-size="6">${unit}</text><text class="lab" x="50" y="95" font-size="6.4">${lab.toUpperCase()}</text>`;
  } else if (t.s === 'ring') {
    inner = `<circle class="bg" cx="50" cy="50" r="41" stroke-width="4.4"/>` + (tn ? slices(50, 50, 41, -90, 360, 72, 4.4) : `<circle class="fg" cx="50" cy="50" r="41" pathLength="100" stroke-dasharray="100" stroke-dashoffset="100" stroke-width="4.4" transform="rotate(-90 50 50)"/>`) +
      `<text class="lab" x="50" y="34" font-size="6">${lab.toUpperCase()}</text><text class="val" x="50" y="60" font-size="23"></text><text class="unit" x="50" y="71" font-size="6">${unit}</text>`;
  } else if (t.s === 'verlauf') {
    inner = `<text class="lab st" x="6" y="16" font-size="6.4">${lab.toUpperCase()}</text><text class="val st" x="6" y="41" font-size="24"></text><text class="unit st" x="94" y="16" font-size="6" style="text-anchor:end">${unit}</text>` +
      `<line class="grid" x1="6" y1="50" x2="94" y2="50"/><line class="grid" x1="6" y1="92" x2="94" y2="92"/><polyline class="spark" points=""/><circle class="dot" r="1.8" cx="-9" cy="-9"/>`;
  } else if (t.s === 'balken') {
    inner = `<text class="lab" x="50" y="26" font-size="6.6">${lab.toUpperCase()}</text><text class="val" x="50" y="56" font-size="26"></text>` +
      `<path class="bg" d="M12 70H88" stroke-width="3"/>` + (tn ? bar(12, 70, 88, 70, 3) : `<path class="fg" pathLength="100" stroke-dasharray="100" stroke-dashoffset="100" d="M12 70H88" stroke-width="3"/>`) +
      `<text class="unit" x="50" y="84" font-size="6.4">${unit}</text>`;
  } else if (t.s === 'zahl') {
    inner = (tn ? '<circle class="cur" cx="50" cy="15" r="1.7"/>' : '') + `<text class="lab" x="50" y="28" font-size="6.6">${lab.toUpperCase()}</text><text class="val" x="50" y="64" font-size="34"></text><text class="unit" x="50" y="80" font-size="6.8">${unit}</text>`;
  } else {
    inner = `<path class="bg" d="${ARC}" stroke-width="5"/>` + (tn ? slices(50, 52, 40, 135, 270, 54, 5) : `<path class="fg" pathLength="100" stroke-dasharray="100" stroke-dashoffset="100" d="${ARC}" stroke-width="5"/>`) +
      `<text class="val" x="50" y="60" font-size="23"></text><text class="unit" x="50" y="71" font-size="6">${unit}</text><text class="lab" x="50" y="95" font-size="6.4">${lab.toUpperCase()}</text>`;
  }
  return `<div class="g na" data-i="${i}" data-id="${t.id}" data-s="${t.s}" data-m="${m}"${cells ? ` data-n="${cells}"` : ''}><svg viewBox="0 0 ${W} 100">${inner}</svg></div>`;
}
function renderGauges() {
  const au = tgt === 'auto';
  $('#liveTabs').innerHTML = `<button class="chip ${au ? '' : 'on'}" data-tgt="phone">Handy</button><button class="chip ${au ? 'on' : ''}" data-tgt="auto">Android Auto</button>`;
  let h = '', f = '';
  if (au) {
    prunePages();
    PG().forEach((pg, pi) => { h += `<div class="pg-t">Seite ${pi + 1}<span>${pg.tiles.length} ${pg.tiles.length === 1 ? 'Anzeige' : 'Anzeigen'}</span></div>` + pageGrid(pg, pi, 'pv'); });
    f = '<button class="btn solid" id="openDash">Dashboard bearbeiten</button><div class="au-set"><p class="hint">So sieht das Auto die Seiten. Im Dashboard ziehst du Anzeigen aus der Liste auf die Seite, schiebst sie an ihren Platz und ziehst sie größer oder kleiner. Im Auto: Tipp auf eine Anzeige zeigt sie groß, Wischen blättert.</p></div>';
  } else {
    h = cfg.tiles.map(gaugeSvg).join('');
    f = '<button class="btn" id="editTiles">Anzeigen bearbeiten</button><button class="btn" id="arrange">Anordnen</button>';
  }
  $('#gauges').innerHTML = h || '<div class="empty" style="grid-column:1/-1">Noch keine Anzeigen gewählt.</div>';
  $('#liveFoot').innerHTML = f;
  if (dashOpen) renderDash();
  const b = $('#band'); b.innerHTML = '<span class="arr"></span>' + '<i></i>'.repeat(16);
  updateGauges();
}
function updateBand() {
  const b = $('#band'), rpm = live['0C'], show = cfg.shift.on && tgt === 'phone' && rpm != null;
  b.hidden = !show; if (!show) return;
  const sr = cfg.shift.rpm, frac = Math.max(0, Math.min(1, (rpm - .35 * sr) / (.65 * sr))), lit = Math.round(frac * 16);
  const hint = rpm >= sr ? 1 : (rpm < 1250 && rpm > 400 && live['04'] > 70 && live['0D'] > 20 ? -1 : 0);
  b.className = 'band' + (frac >= 1 ? ' over' : '') + (hint > 0 ? ' up' : hint < 0 ? ' down' : '');
  b.querySelectorAll('i').forEach((e, k) => e.className = k < lit ? (frac >= 1 || k >= 13 ? 'r' : k >= 8 ? 'a' : 'g') : '');
}
// Laufskala: Ausschnitt um den aktuellen Wert neu zeichnen
function drawTape(el, p, v, m) {
  const W = +el.dataset.w, r = W / 100, bw = W * .86, rg = p.max - p.min, span = Math.min(rg, rg * .4 * Math.max(1, Math.min(2.2, r * .7)));
  const at = v == null ? p.min : Math.max(p.min, Math.min(p.max, v)), step = niceStep(span / Math.max(3, Math.min(8, 3.4 * r))); let o = '';
  const fade = x => Math.max(0, Math.min(1, (bw / 2 - Math.abs(x)) / (bw * .18))).toFixed(2);
  for (let i = 0; i < 40; i++) { const tv = at + ((i + .5) / 40 - .5) * span; if (tv < p.min || tv > p.max) continue; const x = W * .07 + bw * i / 40; o += `<path class="tl" style="--c:${tone(m, p, (tv - p.min) / rg)};opacity:${fade(x + bw / 80 - W / 2)}" d="M${x.toFixed(2)} 66h${(bw / 39).toFixed(2)}"/>`; }
  for (let q = Math.ceil((at - span / 2) / step * 5); q <= Math.floor((at + span / 2) / step * 5); q++) {
    const tv = q * step / 5; if (tv < p.min - 1e-9 || tv > p.max + 1e-9) continue;
    const dx = bw * (tv - at) / span, x = (W / 2 + dx).toFixed(2), mj = q % 5 === 0;
    o += `<g style="opacity:${fade(dx)}"><line class="tk${mj ? ' mj' : ''}" x1="${x}" y1="69" x2="${x}" y2="${mj ? 79 : 74}"/>${mj ? `<text class="num" x="${x}" y="87" font-size="6">${scaleNum(p, tv)}</text>` : ''}</g>`;
  }
  el.innerHTML = o;
}
function updateGauges() {
  updateQuer();
  $$('.g[data-id]').forEach(g => {
    const p = catById[g.dataset.id], v = live[g.dataset.id];
    const has = v != null;
    const frac = has ? Math.max(0, Math.min(1, (v - p.min) / (p.max - p.min))) : 0;
    g.classList.toggle('na', !has);
    g.classList.toggle('warn', has && ((p.hi != null && v > p.hi) || (p.lo != null && v < p.lo)));
    const val = g.querySelector('.val');
    const txt = has ? vt(p, v) : '–';
    if (val.textContent !== txt) {
      val.textContent = txt;
      if (g.dataset.s === 'bogen' || !g.dataset.s || g.dataset.s === 'ring' || g.dataset.s === 'segment') val.setAttribute('font-size', txt.length > 4 ? 18 : 23);
      if (g.dataset.s === 'zahl') val.setAttribute('font-size', txt.length > 4 ? 26 : 34);
      if (g.dataset.s === 'halb') val.setAttribute('font-size', txt.length > 4 ? 16 : 20);
      if (g.dataset.s === 'saeule') val.setAttribute('font-size', txt.length > 4 ? 16 : 22);
      if (g.dataset.s === 'block') val.setAttribute('font-size', txt.length > 4 ? 22 : 26);
    }
    if (txt.length > 6 && !val.dataset.fs) val.setAttribute('font-size', Math.min(+val.getAttribute('font-size'), ({zahl: 84, block: 84, balken: 84, saeule: 52}[g.dataset.s] || 64) / (txt.length * .56)).toFixed(1));
    if (val.dataset.fs) val.setAttribute('font-size', Math.min(+val.dataset.fs, +val.dataset.fw / (txt.replace(/[.,]/g, '').length * .6 + (txt.match(/[.,]/g) || []).length * .3)).toFixed(1));
    s7set(g, p, v);
    if (g.dataset.n) { const n = +g.dataset.n, lt = has ? Math.round(frac * n) : 0; g.querySelectorAll('.cel').forEach(t => { t.classList.toggle('on', +t.dataset.k < lt); t.classList.toggle('last', +t.dataset.k === lt - 1); }); }
    const lv = g.querySelector('.lvl');
    if (lv) {
      const k = 1 - 2 * frac, hx = 43 * Math.sqrt(Math.max(0, 1 - k * k)), y = 50 + 43 * k, on = frac > .004;
      lv.setAttribute('d', on ? (frac > .996 ? 'M7 50a43 43 0 1 0 86 0a43 43 0 1 0 -86 0Z' : `M${(50 - hx).toFixed(2)} ${y.toFixed(2)}A43 43 0 ${frac > .5 ? 1 : 0} 0 ${(50 + hx).toFixed(2)} ${y.toFixed(2)}Z`) : '');
      g.querySelector('.lvt').setAttribute('d', on ? `M${(50 - hx).toFixed(2)} ${y.toFixed(2)}H${(50 + hx).toFixed(2)}` : '');
    }
    const tp = g.querySelector('.tape'); if (tp) { RAMP = !!g.closest('.th-abendrot'); drawTape(tp, p, v, g.dataset.m); RAMP = false; }
    const fg = g.querySelector('.fg'); if (fg) { fg.style.strokeDashoffset = 100 - frac * 100; fg.style.opacity = frac > .004 ? 1 : 0; }
    const nd = g.querySelector('.ndl'); if (nd) nd.style.transform = 'rotate(' + (135 + 270 * frac) + 'deg)';
    g.querySelectorAll('.tick').forEach(t => t.classList.toggle('on', has && +t.dataset.k / 10 <= frac + .001));
    RAMP = !!g.closest('.th-abendrot'); g.style.setProperty('--cur', tone(g.dataset.m, p, frac)); RAMP = false;
    g.querySelectorAll('.sl:not(.fix)').forEach(t => t.classList.toggle('on', has && +t.dataset.f < frac - .0005));
    g.querySelectorAll('.blk').forEach(t => t.classList.toggle('on', has && +t.dataset.k < Math.round(frac * 20)));
    const mk = g.querySelector('.mk'); if (mk) { mk.style.transform = 'rotate(' + 180 * frac + 'deg)'; mk.style.opacity = has ? 1 : 0; }
    const lit = has ? Math.round(frac * 28) : 0;
    g.querySelectorAll('.seg').forEach(t => t.classList.toggle('on', +t.dataset.k < lit));
    const sp = g.querySelector('.spark');
    if (sp) {
      const a = hist[g.dataset.id] || [];
      if (a.length > 1) {
        let lo = Math.min(...a), up = Math.max(...a); const ms = (p.max - p.min) * .08;
        if (up - lo < ms) { const m = (up + lo) / 2; lo = m - ms / 2; up = m + ms / 2; }
        const pts = a.map((q, i) => [6 + 88 * (i + 90 - a.length) / 89, 90 - (q - lo) / (up - lo) * 38]);
        sp.setAttribute('points', pts.map(q => q[0].toFixed(1) + ',' + q[1].toFixed(1)).join(' '));
        const d = g.querySelector('.dot'), e = pts[pts.length - 1]; d.setAttribute('cx', e[0].toFixed(1)); d.setAttribute('cy', e[1].toFixed(1));
      } else sp.setAttribute('points', '');
    }
  });
  updateBand();
}
$('#gauges').addEventListener('click', e => {
  const dg = e.target.closest('.dgrid'); if (dg) return openDash(+dg.dataset.pg);
  const g = e.target.closest('.g'); if (!g) return;
  tileSheet(+g.dataset.i);
});
$('#liveTabs').addEventListener('click', e => { const b = e.target.closest('[data-tgt]'); if (b) { tgt = b.dataset.tgt; renderGauges(); } });
function sprintList() {
  const l = J(() => N.sprints(), []);
  if (!l.length) return '<div class="empty">Noch keine Messung.</div>';
  const best = Math.min(...l.map(x => x.s));
  return l.map(x => `<div class="set"><div class="l">${de(x.s, 1)} s${x.s === best ? ' · Bestzeit' : ''}<small>${tDate(x.t)}</small></div></div>`).join('') + '<div class="chips" style="margin-top:14px"><button class="chip" data-act="sprClear">Liste leeren</button></div>';
}
function sprintSheet() {
  openSheet('0–100 km/h', '<p>Die Messung läuft von selbst: anhalten, losfahren, bei 100 km/h steht die Zeit. Gehst du vorher vom Gas, wird sie verworfen. Die Anzeige „0–100 km/h“ zeigt die laufende und die letzte Zeit – füge sie unter „Anzeigen bearbeiten“ hinzu.</p><p class="hint">Das Auto meldet das Tempo nur einige Male pro Sekunde und in ganzen km/h. Rechne mit etwa ±0,3 s. Bitte nur dort, wo es erlaubt und sicher ist.</p>' + sprintList());
}
function tileSheet(i) {
  const t = TL()[i], p = catById[t.id]; if (!p) return;
  let h = '<div class="fb-l">Stil</div><div class="dgrid stg th-' + (tgt === 'auto' ? cfg.auto.theme : 'klar') + '">';
  RAMP = tgt === 'auto' && cfg.auto.theme === 'abendrot';
  h += STYLES.map(s => `<button class="stp ${(t.s || 'bogen') === s[0] ? 'on' : ''}" data-ts="${s[0]}" data-i="${i}"><span class="dc${ROUND.includes(s[0]) ? ' rd' : ''}">${gaugeSvg({id: t.id, s: s[0], c: t.c}, i)}</span><em>${s[1]}</em></button>`).join('') + '</div>';
  RAMP = false;
  const tc = ['akzent', 'temp', 'ampel'].includes(t.c) ? t.c : 'auto';
  h += '<div class="fb-l">Farbe</div><div class="chips">' + TONES.map(s => `<button class="chip ${tc === s[0] ? 'on' : ''}" data-tc="${s[0]}" data-i="${i}">${s[1]}</button>`).join('') + '</div>';
  if (tgt !== 'auto') h += '<div class="fb-l">Reihenfolge</div><div class="chips">' +
    `<button class="chip" data-tm="-1" data-i="${i}">Nach vorn</button><button class="chip" data-tm="1" data-i="${i}">Nach hinten</button><button class="chip" data-tm="0" data-i="${i}">Entfernen</button>${tgt === 'auto' ? `<button class="chip" data-tp="-1" data-i="${i}">Auf die Seite davor</button><button class="chip" data-tp="1" data-i="${i}">Auf die Seite danach</button><button class="chip" data-tp="neu" data-i="${i}">Auf eigene Seite</button>` : ''}</div>`;
  else h += '<div class="fb-l">Anzeige</div><div class="chips"><button class="chip" data-tm="0" data-i="' + i + '">Von der Seite nehmen</button></div>';
  if (t.id[0] === 'X') h += '<div class="fb-l">Spitzenwerte</div><div class="chips"><button class="chip" data-act="peakReset">Jetzt zurücksetzen</button></div><p class="hint">Spitzenwerte gelten für die laufende Fahrt und beginnen mit jeder neuen Fahrt von vorn.</p>';
  if (t.id === 'ZH') h += '<div class="fb-l">Messungen</div><div class="chips"><button class="chip" data-act="sprShow">Letzte Zeiten ansehen</button></div>';
  if (!PLAIN.includes(t.id)) h += `<p class="hint">Bereich der Anzeige: ${de(p.min, p.d)} bis ${de(p.max, p.d)} ${esc(p.u)}${p.hi != null ? ' · Warnung über ' + de(p.hi, p.d) : ''}${p.lo != null ? ' · Warnung unter ' + de(p.lo, p.d) : ''}</p>`;
  openSheet(p.n, h); updateGauges();
}
/* ---------- Dashboard für Android Auto: Raster 4 × 2, Anzeigen ziehen, schieben, größer ziehen ---------- */
let dashOpen = false, dSel = -1, dThOpen = false;
const carAspect = () => { const a = N && N.carAspect ? +N.carAspect() : 0; return a > 1.2 && a < 4 ? a : 1.93; };
// eine Seite als Raster; cls 'pv' = Vorschau in Live, 'ed' = bearbeitbar
// Seitenart „Quer“: Platz 0 als Leuchtband über die Breite und zugleich groß in der Mitte, Plätze 1–5 in der Zeile unten
const LCDT = ['1/1/3/4', '3/1/4/6', '1/4/2/5', '1/5/2/6', '2/4/3/5', '2/5/3/6'];
const LPLACE = ['Große Ziffern', 'Blockband unten', 'Feld rechts 1', 'Feld rechts 2', 'Feld rechts 3', 'Feld rechts 4'];
const QPLACE = ['Leuchtband und großer Wert', 'Zeile unten 1', 'Zeile unten 2', 'Zeile unten 3', 'Zeile unten 4', 'Zeile unten 5'];
function qColor(t, p, f) {
  const th = cfg.auto.theme;
  if (th === 'digital') return '#e6ebf2'; if (th === 'terminal') return '#39e06a'; if (th === 'retro') return '#ff2b1c';
  RAMP = th === 'abendrot'; const c = tone(RAMP ? 'ampel' : toneMode(t, p), p, f); RAMP = false; return c;
}
// jede Anzeige einer Quer-Seite hat einen festen Platz t.q (0–5); fehlt er, rückt sie auf den ersten freien
function qSlots(pg) {
  const s = [null, null, null, null, null, null], rest = [];
  pg.tiles.forEach(t => { if (t.q >= 0 && t.q < 6 && !s[t.q]) s[t.q] = t; else rest.push(t); });
  rest.forEach(t => { const i = s.indexOf(null); if (i >= 0) { s[i] = t; t.q = i; } });
  return s;
}
const BIN = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M9.5 7V4.5h5V7M6.5 7l.9 12.5h9.2L17.5 7M10.2 10.8v5.4M13.8 10.8v5.4"/></svg>';
const delBtn = '<button class="d-x" data-dact="remove" aria-label="Löschen">' + BIN + '</button>';
// Siebensegment-Ziffern: Leersegmente (gh) und leuchtende (lt) als je ein Pfad, Höhe 100
const S7 = {0: 63, 1: 6, 2: 91, 3: 79, 4: 102, 5: 109, 6: 125, 7: 7, 8: 127, 9: 111, '-': 64, '–': 64};
const S7L = ['M12.9 5.75H37.1', 'M44.25 8.6V46.4', 'M44.25 53.6V91.4', 'M12.9 94.25H37.1', 'M5.75 53.6V91.4', 'M5.75 8.6V46.4', 'M12.9 50H37.1'];
const s7txt = (p, v) => v == null ? '–' : p.id === 'UH' ? uhr(v) : Number(v).toFixed(p.d || 0).replace('.', ',');
const s7cells = (p, tx) => Math.max(...[s7txt(p, p.max), s7txt(p, p.min), tx || ''].map(x => x.replace(/[,:]/, '').length));
const s7w = n => n * 68 - 8;
function s7path(tx, n) {
  const dg = tx.replace(/[,:]/, ''), cm = tx.indexOf(','), cl = tx.indexOf(':'), lead = n - dg.length; let o = '';
  for (let i = 0; i < n; i++) {
    const b = i < lead ? 0 : S7[dg[i - lead]] || 0;
    for (let k = 0; k < 7; k++) if (b >> k & 1) o += S7L[k].replace(/^M([\d.]+)/, (_, x) => 'M' + (+x + i * 68).toFixed(2)).replace(/H([\d.]+)/, (_, x) => 'H' + (+x + i * 68).toFixed(2));
    if (cl > 0 && i - lead === cl - 1) o += `M${i * 68 + 53.2} 32h11.5M${i * 68 + 53.2} 68h11.5`;
    if (cm > 0 && i - lead === cm - 1) o += `M${i * 68 + 53.5} 94.25h11.5`;
  }
  return o;
}
const s7g = (n, tf) => `<g class="s7" data-c="${n}" transform="${tf || ''}translate(10 0) skewX(-5.71)"><path class="gh" d="${s7path('8'.repeat(n), n)}"/><path class="lt"/></g>`;
const s7svg = p => { const n = s7cells(p), w = s7w(n); return `<svg class="s7s" viewBox="0 0 ${w} 100" style="--r:${w / 100}">${s7g(n)}</svg>`; };
function s7set(el, p, v) { const g = el.querySelector('.s7'); if (!g) return; const tx = s7txt(p, v); if (g.dataset.t !== tx) { g.dataset.t = tx; g.lastChild.setAttribute('d', s7path(tx, +g.dataset.c)); } }
// Seitenart „Ziffern“: Platz 0 groß links, 1 als Blockband unten, 2–5 als Felder rechts
function pageLcd(pg, pi, cls) {
  const ed = cls === 'ed', T = qSlots(pg), P = i => T[i] && catById[T[i].id];
  let h = `<div class="dgrid qr lc ${cls} th-${cfg.auto.theme}" data-pg="${pi}" style="aspect-ratio:${carAspect()}"><div class="q">`;
  for (let i = 0; i < 6; i++) {
    const p = P(i), ix = T[i] ? pg.tiles.indexOf(T[i]) : -1, sel = ed && ix >= 0 && ix === dSel; if (!p && !ed) continue;
    const lb = p ? `<small>${esc(p.k || p.n)}${p.u ? ' · ' + esc(p.u) : ''}</small>` : '';
    let inner = p ? lb + s7svg(p) : `<em>${i === 0 ? 'Große Ziffern' : i === 1 ? 'Blockband' : '+'}</em>`;
    if (i === 1 && p) {
      let b = '', sc = ''; const k = p.max >= 2000, st = niceStep((p.max - p.min) / 8);
      for (let z = 0; z < 42; z++) { const f = (z + .5) / 42, hot = p.hi != null && p.min + f * (p.max - p.min) > p.hi; b += `<i data-f="${f}"${hot ? ' class="hot"' : ''} style="--c:${qColor(T[1], p, f)}"></i>`; }
      for (let tv = Math.ceil(p.min / st - 1e-9) * st; tv <= p.max + 1e-9; tv += st) sc += `<span style="left:${(100 * (tv - p.min) / (p.max - p.min)).toFixed(1)}%">${scaleNum(p, tv)}</span>`;
      inner = `<div class="lc-t">${lb}${s7svg(p)}</div><div class="q-band">${b}</div><div class="lc-sc">${sc}</div>`;
    }
    h += `<div class="q-s lc${i}${i > 1 ? ' lcf' : ''}${sel ? ' sel' : ''}${p ? '' : ' leer'}" data-qs="${i}"${p ? ` data-qid="${T[i].id}" data-i="${ix}"` : ''}>${inner}${sel ? delBtn : ''}</div>`;
  }
  return h + '</div></div>';
}
function pageQuer(pg, pi, cls) {
  if (pg.layout === 'lcd') return pageLcd(pg, pi, cls);
  const ed = cls === 'ed', T = qSlots(pg), P = i => T[i] && catById[T[i].id];
  const sl = (i, inner) => `<div class="q-s q${Math.min(i, 1)}${ed && T[i] && pg.tiles.indexOf(T[i]) === dSel ? ' sel' : ''}${T[i] ? '' : ' leer'}" data-qs="${i}"${T[i] ? ` data-qid="${T[i].id}" data-i="${pg.tiles.indexOf(T[i])}"` : ''}>${inner}${ed && T[i] && pg.tiles.indexOf(T[i]) === dSel ? delBtn : ''}</div>`;
  let band = ''; const p0 = P(0);
  for (let k = 0; k < 40; k++) band += `<i data-f="${(k + .5) / 40}"${p0 ? ` style="--c:${qColor(T[0], p0, (k + .5) / 40)}"` : ''}></i>`;
  let h = `<div class="dgrid qr ${cls} th-${cfg.auto.theme}" data-pg="${pi}" style="aspect-ratio:${carAspect()}"><div class="q">`;
  h += sl(0, `<div class="q-band">${band}</div><div class="q-big">${p0 ? `<b class="q-v">–</b><small>${esc(p0.k || p0.n)}${p0.u ? ' · ' + esc(p0.u) : ''}</small>` : (ed ? '<em>Anzeige hierher ziehen</em>' : '')}</div>`);
  h += '<div class="q-row">';
  for (let i = 1; i < 6; i++) { const q = P(i); if (!q && !ed) continue; h += sl(i, q ? `<small>${esc(q.k || q.n)}${q.u ? ' · ' + esc(q.u) : ''}</small><b class="q-v">–</b>` : '<em>+</em>'); }
  return h + '</div></div></div>';
}
function updateQuer() {
  $$('.dgrid.qr .q-s[data-qid]').forEach(el => {
    const p = catById[el.dataset.qid]; if (!p) return; const v = live[el.dataset.qid], has = v != null;
    const frac = has ? Math.max(0, Math.min(1, (v - p.min) / (p.max - p.min))) : 0;
    const b = el.querySelector('.q-v'); if (b) { const tx = has ? vt(p, v) : '–'; if (b.textContent !== tx) b.textContent = tx; }
    el.classList.toggle('warn', has && ((p.hi != null && v > p.hi) || (p.lo != null && v < p.lo)));
    s7set(el, p, v);
    el.querySelectorAll('.q-band i').forEach(i => i.classList.toggle('on', has && +i.dataset.f <= frac));
  });
}
function pageGrid(pg, pi, cls) {
  if (fest(pg.layout)) return pageQuer(pg, pi, cls);
  let h = `<div class="dgrid ${cls} th-${cfg.auto.theme}" data-pg="${pi}" style="aspect-ratio:${carAspect()}">`;
  if (cls === 'ed') for (let y = 0; y < ROWS; y++) for (let x = 0; x < COLS; x++) h += `<i class="dbg" style="grid-column:${x + 1};grid-row:${y + 1}"></i>`;
  RAMP = cfg.auto.theme === 'abendrot';
  pg.tiles.forEach((t, i) => {
    const rd = ROUND.includes(t.s || 'bogen');
    h += `<div class="dc${rd ? ' rd' : ''}${cls === 'ed' && i === dSel ? ' sel' : ''}" data-i="${i}" style="grid-column:${t.x + 1}/span ${t.w};grid-row:${t.y + 1}/span ${t.h}">${gaugeSvg(t, i)}${cls === 'ed' && i === dSel ? '<b class="dh" data-drag="size"></b>' + delBtn : ''}</div>`;
  });
  RAMP = false;
  return h + (cls === 'ed' ? '<i class="dslot" hidden></i>' : '') + '</div>';
}
function openDash(pi) {
  tgt = 'auto'; if (!PG().length) PG().push({tiles: [], layout: 'raster'});
  curPg = Math.max(0, Math.min(pi || 0, PG().length - 1)); holdPg = curPg; dSel = -1; dashOpen = true;
  N && N.landscape && N.landscape(true);
  $('#dash').hidden = false; document.body.classList.add('dash-on'); renderDash();
}
function closeDash() {
  dashOpen = false; holdPg = -1; $('#dash').hidden = true; document.body.classList.remove('dash-on');
  N && N.landscape && N.landscape(false);
  prunePages(); saveCfg(); renderGauges();
}
function renderDash() {
  if (!PG()[curPg]) curPg = Math.max(0, PG().length - 1);
  if (!PG().length) { PG().push({tiles: [], layout: 'raster'}); curPg = 0; }
  const pg = PG()[curPg], used = new Set(pg.tiles.map(t => t.id)), known = st.s === 2;
  const rows = cat.slice().sort((a, b) => ((b.sup === true) - (a.sup === true)));
  const sc = $('#dTray') ? $('#dTray').scrollTop : 0;
  const t = pg.tiles[dSel], c = t && catById[t.id], sty = Object.fromEntries(STYLES);
  const sizes = [[1, 1], [2, 1], [1, 2], [2, 2], [4, 1], [4, 2]], qr = fest(pg.layout);
  const lay = `<div class="d-l">Seitenart</div><div class="d-sz"><button class="chip${qr ? '' : ' on'}" data-dact="lay" data-lay="raster">Raster</button><button class="chip${pg.layout === 'quer' ? ' on' : ''}" data-dact="lay" data-lay="quer">Quer</button><button class="chip${pg.layout === 'lcd' ? ' on' : ''}" data-dact="lay" data-lay="lcd">Ziffern</button></div>`;
  let h = `<div class="d-tray"><div class="d-h">Anzeigen</div><div class="d-list" id="dTray">` +
    rows.map(p => `<div class="d-chip${used.has(p.id) ? ' used' : ''}${known && p.sup === false ? ' off' : ''}" data-add="${p.id}" data-drag="new"><i>⠿</i><span>${esc(p.k || p.n)}</span></div>`).join('') + '</div></div>';
  h += `<div class="d-main"><div class="d-top"><b>Seite ${curPg + 1} <small>von ${PG().length}</small></b><button class="chip d-thb" data-dact="thmenu">Stil: ${Object.fromEntries(THEMES)[cfg.auto.theme] || 'Werk klar'} ▾</button>${dThOpen ? `<div class="d-thm">${THEMES.map(x => `<button class="${cfg.auto.theme === x[0] ? 'on' : ''}" data-dact="th" data-dth="${x[0]}">${x[1]}</button>`).join('')}</div>` : ''}<button class="btn solid" data-dact="done">Fertig</button></div>` +
    `<div class="d-stage" id="dStage">${pageGrid(pg, curPg, 'ed')}</div>` +
    `<div class="d-pages" id="dPages">` + PG().map((q, k) => `<div class="d-pg${k === curPg ? ' on' : ''}${q.layout === 'quer' ? ' qr' : q.layout === 'lcd' ? ' lc' : ''}" data-dpg="${k}" data-drag="page"><em>${k + 1}</em>${fest(q.layout) ? qSlots(q).map((x, z) => x ? `<u style="grid-area:${q.layout === 'lcd' ? LCDT[z] : z === 0 ? '1/1/2/6' : '2/' + z + '/3/' + (z + 1)}"></u>` : '').join('') : q.tiles.map(x => `<u style="grid-column:${x.x + 1}/span ${x.w};grid-row:${x.y + 1}/span ${x.h}"></u>`).join('')}</div>`).join('') +
    `<button class="d-add" data-dact="addPage">+</button>${PG().length > 1 ? '<button class="d-del" data-dact="delPage">Seite löschen</button>' : ''}</div></div>`;
  if (qr) h += '<div class="d-side">' + (t && c ? `<div class="d-h">${esc(c.k || c.n)}</div><div class="d-l">${(pg.layout === 'lcd' ? LPLACE : QPLACE)[t.q] || ''}</div><p>Ziehen: auf einen anderen Platz, auf eine Seite unten oder in den Mülleimer.</p><button class="chip" data-dact="remove">Löschen</button>` :
    (pg.layout === 'lcd' ? '<div class="d-h">Seite Ziffern</div><p>Große Ziffern links, ein Blockband unten, vier Felder rechts. Passt am besten zum Stil „Leuchtgrün“ oder „Retro“.</p><p>Anzeige von links auf den Platz ziehen. Zum Löschen antippen oder herausziehen.</p>' : '<div class="d-h">Seite Quer</div><p>Oben: Leuchtband, der Wert dazu steht automatisch groß darunter. Unten: bis zu fünf weitere Werte.</p><p>Anzeige von links auf den Platz ziehen. Ist er belegt, wird sie ersetzt.</p><p>Zum Löschen antippen oder herausziehen.</p>')) + lay + '</div>';
  else h += '<div class="d-side">' + (t && c ? `<div class="d-h">${esc(c.k || c.n)}</div><button class="chip" data-dact="style">${sty[t.s] || 'Bogen'} ›</button><div class="d-l">Größe</div><div class="d-sz">` +
    sizes.map(z => `<button class="chip${t.w === z[0] && t.h === z[1] ? ' on' : ''}" data-dsz="${z[0]},${z[1]}">${z[0] === 4 && z[1] === 2 ? 'Ganze Seite' : z[0] + ' × ' + z[1]}</button>`).join('') + '</div><button class="chip" data-dact="remove">Löschen</button>' :
    '<div class="d-h">So geht’s</div><p>Anzeige links antippen oder nach rechts ins Raster ziehen. Die Liste lässt sich nach oben und unten schieben.</p><p>Im Raster: antippen zum Auswählen, ziehen zum Verschieben, am Punkt größer ziehen.</p><p>Auf eine andere Seite: unten auf die Seite ziehen. Löschen: in den Mülleimer oder zurück in die Liste ziehen.</p>' + lay) + '</div>';
  $('#dash').innerHTML = h + `<div class="d-trash" id="dTrash">${BIN}<span>Löschen</span></div>`;
  if ($('#dTray')) $('#dTray').scrollTop = sc;
  updateGauges();
}
// eine Anzeige neu auf die Seite setzen: erst möglichst groß, sonst ein Feld
// eine belegte, größere Anzeige halbieren: Feld (gx, gy) bestimmt, welche Hälfte frei wird
const halve = (o, gx, gy) => {
  if (o.w > 1) { const l = Math.ceil(o.w / 2), left = gx < o.x + l; return left ? [{x: o.x, y: o.y, w: l, h: o.h}, {x: o.x + l, y: o.y, w: o.w - l, h: o.h}] : [{x: o.x + l, y: o.y, w: o.w - l, h: o.h}, {x: o.x, y: o.y, w: l, h: o.h}]; }
  if (o.h > 1) return gy < o.y + 1 ? [{x: o.x, y: o.y, w: 1, h: 1}, {x: o.x, y: o.y + 1, w: 1, h: 1}] : [{x: o.x, y: o.y + 1, w: 1, h: 1}, {x: o.x, y: o.y, w: 1, h: 1}];
  return null;
};
function dashAdd(id, at) {
  const pg = PG()[curPg], def = defStyle(id);
  if (fest(pg.layout)) {
    const s = qSlots(pg), have = pg.tiles.find(q => q.id === id); let z = at ? at.qs : s.indexOf(null);
    if (have) { if (!at) return toast('Diese Anzeige ist schon auf der Seite'); const o = s[z]; if (o && o !== have) o.q = have.q; have.q = z; }
    else {
      if (z < 0) return toast('Alle sechs Plätze sind belegt. Zieh die Anzeige auf den Platz, den sie ersetzen soll');
      if (s[z]) pg.tiles.splice(pg.tiles.indexOf(s[z]), 1);
      pg.tiles.push({id, s: def, q: z}); placePage(pg);
    }
    dSel = -1; saveCfg(); return renderDash();
  }
  let r;
  if (at) {
    r = {x: at.x, y: at.y, w: at.w, h: at.h};
    if (at.rest) Object.assign(at.over, at.rest); else if (at.over) pg.tiles.splice(pg.tiles.indexOf(at.over), 1);
  } else {
    let f = null;
    if (!pg.tiles.length) r = {x: 0, y: 0, w: 2, h: 2};
    else if (f = freeCell(pg, 2, 1)) r = {x: f[0], y: f[1], w: 2, h: 1};
    else if (f = freeCell(pg, 1, 1)) r = {x: f[0], y: f[1], w: 1, h: 1};
    else {
      const o = pg.tiles.slice().sort((a, b) => b.w * b.h - a.w * a.h)[0], hv = halve(o, o.x + o.w - 1, o.y + o.h - 1);
      if (!hv) return toast('Die Seite ist voll. Zieh die Anzeige auf die, die sie ersetzen soll');
      r = hv[0]; Object.assign(o, hv[1]);
    }
  }
  pg.tiles.push(Object.assign({id, s: def}, r)); dSel = pg.tiles.length - 1; saveCfg(); renderDash();
}
(() => {
  const el = $('#dash'); let d = null;
  const grid = () => el.querySelector('.dgrid.ed');
  const cellAt = (cx, cy) => { const b = grid().getBoundingClientRect(); return [Math.floor((cx - b.left) / (b.width / COLS)), Math.floor((cy - b.top) / (b.height / ROWS)), cx >= b.left && cx <= b.right && cy >= b.top && cy <= b.bottom]; };
  const slot = (x, y, w, h, ok) => { el.querySelectorAll('.q-s.over').forEach(q => q.classList.remove('over')); const sl = el.querySelector('.dslot'); if (!sl) return; if (x == null) { sl.hidden = true; return; } sl.hidden = false; sl.className = 'dslot' + (ok === 2 ? ' swap' : ok ? '' : ' bad'); sl.style.gridColumn = (x + 1) + '/span ' + w; sl.style.gridRow = (y + 1) + '/span ' + h; };
  // wohin würde die Bewegung führen?
  const plan = (cx, cy) => {
    const pg = PG()[curPg], [gx, gy, inside] = cellAt(cx, cy);
    if (fest(pg.layout)) {
      if (!inside) return null;
      // der Platz unter dem Finger, sonst der nächstgelegene
      let best = null, bd = 1e9;
      el.querySelectorAll('.dgrid.ed .q-s').forEach(q => { const b = q.getBoundingClientRect(), m = Math.hypot(Math.max(b.left - cx, 0, cx - b.right), Math.max(b.top - cy, 0, cy - b.bottom)); if (m < bd) { bd = m; best = q; } });
      return best ? {qs: +best.dataset.qs, el: best, ok: 1} : null;
    }
    if (d.kind === 'new') {
      if (!inside) return null;
      if (fits(pg, gx, gy, 1, 1)) return {x: gx, y: gy, w: 1, h: 1, ok: 1};
      const o = pg.tiles.find(q => gx >= q.x && gx < q.x + q.w && gy >= q.y && gy < q.y + q.h), hv = o && halve(o, gx, gy);
      return hv ? Object.assign({ok: 1, over: o, rest: hv[1]}, hv[0]) : {x: gx, y: gy, w: 1, h: 1, ok: 2, over: o};
    }
    const t = pg.tiles[d.i]; if (!t) return null;
    if (d.kind === 'size') { const w = Math.max(1, Math.min(COLS - t.x, gx - t.x + 1)), h = Math.max(1, Math.min(ROWS - t.y, gy - t.y + 1)); return {x: t.x, y: t.y, w, h, ok: fits(pg, t.x, t.y, w, h, t) ? 1 : 0}; }
    if (!inside) return null;
    const x = Math.max(0, Math.min(COLS - t.w, gx - d.ox)), y = Math.max(0, Math.min(ROWS - t.h, gy - d.oy));
    if (fits(pg, x, y, t.w, t.h, t)) return {x, y, w: t.w, h: t.h, ok: 1};
    const o = pg.tiles.find(q => q !== t && gx >= q.x && gx < q.x + q.w && gy >= q.y && gy < q.y + q.h);
    return o ? {x: o.x, y: o.y, w: o.w, h: o.h, ok: 2, swap: o} : {x, y, w: t.w, h: t.h, ok: 0};
  };
  // über dem Mülleimer (großzügig) oder zurück über der Liste links?
  const outAt = (x, y) => {
    const b = $('#dTrash').getBoundingClientRect(), t = el.querySelector('.d-tray').getBoundingClientRect();
    return (x > b.left - 26 && x < b.right + 26 && y > b.top - 26 && y < b.bottom + 26) || x < t.right;
  };
  el.addEventListener('pointerdown', e => {
    if (d || e.target.closest('[data-dact],[data-dsz]')) return; // Knöpfe bleiben Knöpfe, zweiter Finger zählt nicht
    const hd = e.target.closest('[data-drag]'), dc = e.target.closest('.dgrid.ed .dc, .dgrid.ed .q-s[data-i]');
    if (!hd && !dc) return;
    const kind = hd ? hd.dataset.drag : 'move';
    d = {kind, x0: e.clientX, y0: e.clientY, x: e.clientX, y: e.clientY, moved: false, t: e.timeStamp};
    if (kind === 'new') { d.id = hd.dataset.add; d.src = hd; }
    else if (kind === 'page') { d.pg = +hd.dataset.dpg; d.src = hd; }
    else { d.src = dc || hd.parentElement; d.i = +d.src.dataset.i; d.quer = fest(PG()[curPg].layout); const t = PG()[curPg].tiles[d.i], [gx, gy] = cellAt(e.clientX, e.clientY); d.ox = Math.max(0, Math.min(t.w - 1, gx - t.x)); d.oy = Math.max(0, Math.min(t.h - 1, gy - t.y)); }
    e.preventDefault(); try { el.setPointerCapture(e.pointerId); } catch (_) {}
  });
  el.addEventListener('pointermove', e => {
    if (!d) return;
    d.x = e.clientX; d.y = e.clientY;
    if (!d.moved && !d.scroll && Math.hypot(d.x - d.x0, d.y - d.y0) < 9) return;
    if (d.kind === 'new' && !d.moved && e.pointerType !== 'mouse') {
      // Liste links: fast senkrecht = schieben. Schräg, nach kurzem Halten oder sobald der Finger die Liste verlässt = ziehen
      const tr = $('#dTray');
      if (d.scroll) {
        if (d.x <= tr.getBoundingClientRect().right) { const y = d.s0 - (d.y - d.y0), t = e.timeStamp; d.v = (y - tr.scrollTop) / Math.max(1, t - d.t); d.t = t; tr.scrollTop = y; return; }
        d.scroll = false;
      } else if (d.x - d.x0 < 0.4 * Math.abs(d.y - d.y0) && e.timeStamp - d.t < 250) { d.scroll = true; d.s0 = tr.scrollTop; d.t = e.timeStamp; return; }
    }
    if (!d.moved) { d.moved = true; d.src.classList.add('drag'); if (d.kind === 'move') $('#dTrash').classList.add('on'); if (d.kind === 'new' || d.quer) { d.ghost = document.createElement('div'); d.ghost.className = 'd-ghost'; const gp = catById[d.kind === 'new' ? d.id : PG()[curPg].tiles[d.i].id]; d.ghost.textContent = gp.k || gp.n; el.appendChild(d.ghost); } }
    const del = d.kind === 'move' && outAt(d.x, d.y); $('#dTrash').classList.toggle('hot', !!del);
    if (d.ghost) { d.ghost.style.left = d.x + 'px'; d.ghost.style.top = d.y + 'px'; }
    else if (d.kind === 'move') d.src.style.transform = `translate(${d.x - d.x0}px,${d.y - d.y0}px) scale(.96)`;
    else if (d.kind === 'page') d.src.style.transform = `translateX(${d.x - d.x0}px)`;
    if (d.kind !== 'page') { const pl = del ? null : plan(d.x, d.y); d.pl = pl; if (pl && pl.el) { slot(null); pl.el.classList.add('over'); } else if (pl) slot(pl.x, pl.y, pl.w, pl.h, pl.ok); else slot(null); }
  });
  const end = e => {
    if (!d) return;
    const q = d; d = null;
    if (q.ghost) q.ghost.remove();
    if (q.src) { q.src.classList.remove('drag'); q.src.style.transform = ''; }
    slot(null); $('#dTrash').classList.remove('on', 'hot');
    if (e.type === 'pointercancel') return;
    if (q.scroll) { // Liste läuft kurz nach
      let v = q.v || 0; const tr = $('#dTray');
      const run = () => { v *= .94; if (d || Math.abs(v) < .03 || !tr.isConnected) return; tr.scrollTop += v * 16; requestAnimationFrame(run); };
      return void run();
    }
    const pg = PG()[curPg];
    if (!q.moved) {
      // Tipp
      if (q.kind === 'new') dashAdd(q.id);
      else if (q.kind === 'page') { curPg = q.pg; holdPg = curPg; dSel = -1; renderDash(); }
      else if (q.kind === 'move') { dSel = dSel === q.i ? -1 : q.i; renderDash(); }
      return;
    }
    if (q.kind === 'page') {
      const th = [...el.querySelectorAll('.d-pg')].filter(x => x !== q.src); let to = th.length;
      for (let k = 0; k < th.length; k++) { const b = th[k].getBoundingClientRect(); if (q.x < b.left + b.width / 2) { to = k; break; } }
      const P = PG(), cur = P[curPg], x = P.splice(q.pg, 1)[0]; P.splice(to, 0, x); curPg = P.indexOf(cur); holdPg = curPg; saveCfg(); return renderDash();
    }
    if (q.kind === 'move' && outAt(q.x, q.y)) { const x = pg.tiles.splice(q.i, 1)[0], c = catById[x.id]; dSel = -1; saveCfg(); toast((c.k || c.n) + ' gelöscht'); return renderDash(); }
    // auf eine Seite unten gezogen: Anzeige wandert dorthin
    const over = document.elementFromPoint(q.x, q.y), thumb = over && over.closest('.d-pg');
    if (thumb && q.kind === 'move' && +thumb.dataset.dpg !== curPg) {
      const t = pg.tiles[q.i], dst = PG()[+thumb.dataset.dpg];
      if (fest(dst.layout)) {
        const z = qSlots(dst).indexOf(null);
        if (z < 0) return toast('Seite ' + (+thumb.dataset.dpg + 1) + ' ist voll');
        if (dst.tiles.some(o => o.id === t.id)) return toast('Diese Anzeige ist dort schon');
        pg.tiles.splice(q.i, 1); t.q = z; delete t.x; dst.tiles.push(t); placePage(dst); dSel = -1; saveCfg(); toast('Auf Seite ' + (+thumb.dataset.dpg + 1) + ' verschoben'); return renderDash();
      }
      if (fest(pg.layout)) { t.w = 1; t.h = 1; }
      let f = freeCell(dst, t.w, t.h), w = t.w, h = t.h;
      if (!f) { f = freeCell(dst, 1, 1); w = h = 1; }
      if (!f) return toast('Seite ' + (+thumb.dataset.dpg + 1) + ' ist voll');
      delete t.q; pg.tiles.splice(q.i, 1); dst.tiles.push(Object.assign(t, {x: f[0], y: f[1], w, h})); dSel = -1; saveCfg(); toast('Auf Seite ' + (+thumb.dataset.dpg + 1) + ' verschoben'); return renderDash();
    }
    const pl = q.pl;
    if (!pl || !pl.ok) { if (pl) toast(q.kind === 'size' ? 'So groß passt sie nicht – da steht schon eine Anzeige' : 'Dort ist kein Platz'); return renderDash(); }
    if (q.kind === 'new') return dashAdd(q.id, pl);
    const t = pg.tiles[q.i];
    if (pl.qs != null) { const o = qSlots(pg)[pl.qs]; if (o && o !== t) o.q = t.q; t.q = pl.qs; dSel = -1; saveCfg(); return renderDash(); }
    if (pl.swap) { const o = pl.swap, r = [t.x, t.y, t.w, t.h]; [t.x, t.y, t.w, t.h] = [o.x, o.y, o.w, o.h]; [o.x, o.y, o.w, o.h] = r; }
    else { t.x = pl.x; t.y = pl.y; t.w = pl.w; t.h = pl.h; }
    dSel = q.i; saveCfg(); renderDash();
  };
  el.addEventListener('pointerup', end); el.addEventListener('pointercancel', end);
  el.addEventListener('click', e => {
    const b = e.target.closest('[data-dact],[data-dsz]'); if (!b) return;
    const pg = PG()[curPg], t = pg.tiles[dSel], a = b.dataset.dact;
    if (a === 'lay') {
      if (b.dataset.lay === pg.layout || (b.dataset.lay === 'raster' && !fest(pg.layout))) return;
      if (fest(b.dataset.lay) && pg.tiles.length > 6) return toast('Diese Seitenart hat sechs Plätze. Nimm zuerst Anzeigen von der Seite');
      pg.layout = b.dataset.lay; pg.tiles.forEach(q => { delete q.x; delete q.q; }); placePage(pg); dSel = -1; saveCfg(); return renderDash();
    }
    if (b.dataset.dsz && t) { const [w, h] = b.dataset.dsz.split(',').map(Number); let x = Math.min(t.x, COLS - w), y = Math.min(t.y, ROWS - h); if (!fits(pg, x, y, w, h, t)) { const sv = pg.tiles.splice(dSel, 1)[0], f = freeCell(pg, w, h); pg.tiles.splice(dSel, 0, sv); if (!f) return toast('Dafür ist auf der Seite kein Platz frei'); [x, y] = f; } Object.assign(t, {x, y, w, h}); saveCfg(); return renderDash(); }
    if (a === 'done') return closeDash();
    if (a === 'thmenu') { dThOpen = !dThOpen; return renderDash(); }
    if (a === 'th') { cfg.auto.theme = b.dataset.dth; dThOpen = false; saveCfg(); return renderDash(); }
    if (a === 'addPage') { if (PG().length >= 12) return toast('Mehr als zwölf Seiten gehen nicht'); PG().push({tiles: [], layout: 'raster'}); curPg = holdPg = PG().length - 1; dSel = -1; saveCfg(); return renderDash(); }
    if (a === 'delPage') { PG().splice(curPg, 1); curPg = Math.max(0, curPg - 1); holdPg = curPg; dSel = -1; saveCfg(); return renderDash(); }
    if (a === 'remove' && t) { pg.tiles.splice(dSel, 1); dSel = -1; saveCfg(); return renderDash(); }
    if (a === 'style' && t) return tileSheet(dSel);
  });
})();

/* ---------- Anordnen: Liste mit Ziehen und direkter Platzwahl ---------- */
let arrOpen = null; // aufgeklappte Platzwahl: {k: 'i' | 'p', pg, i}
const arrPages = () => tgt === 'auto' ? PG() : [{tiles: cfg.tiles}];
// Anzeige von (fp, fi) nach Seite tp an Stelle ti. Ist die Zielseite voll, rückt ihre letzte Anzeige auf die nächste Seite.
function moveTile(fp, fi, tp, ti) {
  const P = arrPages(), au = tgt === 'auto';
  if (!P[fp] || !P[fp].tiles[fi]) return;
  const t = P[fp].tiles.splice(fi, 1)[0];
  if (au && tp >= P.length) { P.push({tiles: [], layout: 'raster'}); tp = P.length - 1; }
  if (fp === tp && ti > fi) ti--;
  const L = P[tp].tiles;
  ti = Math.max(0, Math.min(ti, L.length));
  if (au && L.length >= 4 && ti > 3) ti = 3;
  L.splice(ti, 0, t);
  if (au) for (let k = tp; k < P.length; k++) if (!fest(P[k].layout) && P[k].tiles.length > 4) { const o = P[k].tiles.pop(); if (k + 1 >= P.length) P.push({tiles: [], layout: 'raster'}); P[k + 1].tiles.unshift(o); }
  holdPg = -1; if (au) prunePages(); saveCfg(); renderGauges();
}
function movePage(from, to) {
  const P = PG(); if (!P[from]) return;
  const x = P.splice(from, 1)[0]; P.splice(Math.max(0, Math.min(to, P.length)), 0, x);
  holdPg = -1; saveCfg(); renderGauges();
}
function arrangeSheet(keepScroll) {
  const au = tgt === 'auto', P = arrPages(), sc = $('#sheet .sheet-in').scrollTop;
  const sty = Object.fromEntries(STYLES);
  let h = '<p>' + (au ? 'Halte den Griff ⠿ und zieh eine Anzeige oder eine ganze Seite an ihren Platz. Oder tippe rechts auf „Seite“ bzw. „Platz“ und wähle das Ziel direkt. Ist eine Seite voll, rückt ihre letzte Anzeige auf die nächste.' : 'Halte den Griff ⠿ und zieh eine Anzeige an ihren Platz.') + '</p><div class="arr" id="arr">';
  P.forEach((pg, pi) => {
    if (au) {
      h += `<div class="arr-pg" data-pg="${pi}"><span class="hd" data-drag="p">⠿</span><div class="n">Seite ${pi + 1}<small>${pg.tiles.length} von 4${pg.layout === 'fokus' ? ' · Fokus' : ''}</small></div><button class="chip" data-arr="p" data-pg="${pi}">Platz ${pi + 1} ›</button></div>`;
      if (arrOpen && arrOpen.k === 'p' && arrOpen.pg === pi) h += '<div class="arr-ch"><span>Seite an Platz</span>' + P.map((_, k) => `<button class="chip ${k === pi ? 'on' : ''}" data-arrpos="${k}">${k + 1}</button>`).join('') + '</div>';
    }
    pg.tiles.forEach((t, i) => {
      const c = catById[t.id] || {n: t.id};
      h += `<div class="arr-it" data-pg="${pi}" data-i="${i}"><span class="hd" data-drag="i">⠿</span><div class="n">${esc(c.n)}<small>${sty[t.s] || 'Bogen'}</small></div>${au ? `<button class="chip" data-arr="i" data-pg="${pi}" data-i="${i}">Seite ${pi + 1} ›</button>` : ''}</div>`;
      if (arrOpen && arrOpen.k === 'i' && arrOpen.pg === pi && arrOpen.i === i) h += '<div class="arr-ch"><span>Auf Seite</span>' + P.map((_, k) => `<button class="chip ${k === pi ? 'on' : ''}" data-arrto="${k}">${k + 1}</button>`).join('') + `<button class="chip" data-arrto="${P.length}">Neue</button></div>`;
    });
  });
  h += '<div class="arr-end"></div></div><div class="arr-line" id="arrLine" hidden></div>';
  openSheet('Anordnen', h);
  if (keepScroll) $('#sheet .sheet-in').scrollTop = sc;
}
// Ziehen mit dem Finger: der Griff fängt die Berührung, eine Linie zeigt die Einfügestelle
(() => {
  let d = null, raf = 0;
  const body = $('#sheetBody'), box = () => $('#sheet .sheet-in');
  const target = y => {
    // Zeilen, vor denen eingefügt werden kann
    const rows = [...body.querySelectorAll(d.kind === 'p' ? '.arr-pg, .arr-end' : '.arr-it, .arr-pg, .arr-end')].filter(r => r !== d.row);
    for (const r of rows) { const b = r.getBoundingClientRect(); if (y < b.top + b.height / 2) return r; }
    return rows[rows.length - 1];
  };
  const place = y => {
    d.over = target(y);
    const line = $('#arrLine'), b = d.over.getBoundingClientRect(), bb = body.getBoundingClientRect();
    line.hidden = false; line.style.top = (b.top - bb.top - 1) + 'px';
  };
  const step = () => {
    if (!d) return;
    const sb = box().getBoundingClientRect();
    if (d.y < sb.top + 70) box().scrollTop -= 9; else if (d.y > sb.bottom - 70) box().scrollTop += 9;
    place(d.y); raf = requestAnimationFrame(step);
  };
  body.addEventListener('pointerdown', e => {
    const hd = e.target.closest('[data-drag]'); if (!hd) return;
    e.preventDefault();
    const row = hd.parentElement;
    d = {kind: hd.dataset.drag, row, y: e.clientY, y0: e.clientY, over: null};
    row.classList.add('drag'); hd.setPointerCapture(e.pointerId);
    raf = requestAnimationFrame(step);
  });
  body.addEventListener('pointermove', e => { if (!d) return; d.y = e.clientY; d.row.style.transform = 'translateY(' + (d.y - d.y0) + 'px)'; });
  const end = e => {
    if (!d) return;
    cancelAnimationFrame(raf);
    const {kind, row, over} = d, moved = Math.abs(d.y - d.y0) > 8; d = null;
    row.classList.remove('drag'); row.style.transform = ''; const line = $('#arrLine'); if (line) line.hidden = true;
    if (!moved || !over || e.type === 'pointercancel') return;
    const P = arrPages(), fp = +row.dataset.pg;
    if (kind === 'p') { let to = over.classList.contains('arr-end') ? P.length : +over.dataset.pg; if (to > fp) to--; if (to !== fp) movePage(fp, to); }
    else {
      const fi = +row.dataset.i; let tp, ti;
      if (over.classList.contains('arr-it')) { tp = +over.dataset.pg; ti = +over.dataset.i; }
      else if (over.classList.contains('arr-pg')) { tp = +over.dataset.pg - 1; if (tp < 0) { tp = 0; ti = 0; } else ti = P[tp].tiles.length; }
      else { tp = P.length - 1; ti = P[tp].tiles.length; }
      if (!(tp === fp && (ti === fi || ti === fi + 1))) moveTile(fp, fi, tp, ti);
    }
    arrOpen = null; arrangeSheet(true);
  };
  body.addEventListener('pointerup', end); body.addEventListener('pointercancel', end);
})();
function pageSheet(pi) {
  curPg = pi; holdPg = pi;
  const pg = PG()[pi]; if (!pg) return;
  let h = `<p>${pg.tiles.length ? pg.tiles.map(t => esc((catById[t.id] || {k: t.id}).k)).join(' · ') : 'Noch keine Anzeigen.'}</p>`;
  h += '<div class="fb-l">Anzeigen</div><div class="chips"><button class="chip" data-act="pgPick">Anzeigen dieser Seite wählen</button></div>';
  h += '<div class="fb-l">Aufteilung</div><div class="chips">' + [['raster', 'Gleich groß'], ['fokus', 'Fokus']].map(l => `<button class="chip ${pg.layout === l[0] ? 'on' : ''}" data-pl="${l[0]}">${l[1]}</button>`).join('') + '</div><p class="hint">Fokus: Die erste Anzeige der Seite wird groß, die übrigen stehen rechts daneben.</p>';
  h += '<div class="fb-l">Reihenfolge der Seiten</div><div class="chips"><button class="chip" data-pm="-1">Seite nach vorn</button><button class="chip" data-pm="1">Seite nach hinten</button><button class="chip" data-pm="0">Seite löschen</button></div>';
  openSheet('Seite ' + (pi + 1), h);
}
function editTiles() {
  const used = new Set(TL().map(t => t.id));
  const known = st.s === 2;
  const rows = cat.slice().sort((a, b) => (used.has(b.id) - used.has(a.id)) || ((b.sup === true) - (a.sup === true)));
  let h = '<p>' + (tgt === 'auto' ? 'Was soll auf Seite ' + (curPg + 1) + ' im Auto stehen? Höchstens vier Anzeigen.' : 'Diese Auswahl gilt für das Handy. Android Auto hat eine eigene Auswahl (oben umschalten).') + (known ? '' : ' Verbunden siehst du, welche Signale dein Auto liefert.') + '</p>';
  h += rows.map(p => `<label class="set"><div class="l">${esc(p.n)}<small>${p.c ? 'berechnet' : 'Signal ' + p.id}${p.u ? ' · ' + esc(p.u) : ''}${known && p.sup === false ? ' · vom Auto nicht geliefert' : ''}</small></div><span class="sw"><input type="checkbox" data-tile="${p.id}" ${used.has(p.id) ? 'checked' : ''}><span></span></span></label>`).join('');
  openSheet('Anzeigen bearbeiten', h);
}
$('#liveFoot').addEventListener('click', e => {
  if (e.target.id === 'editTiles') return editTiles();
  if (e.target.id === 'openDash') return openDash(0);
  if (e.target.id === 'arrange') { arrOpen = null; return arrangeSheet(); }
  if (e.target.id === 'newPage') { PG().push({tiles: [], layout: 'raster'}); curPg = holdPg = PG().length - 1; renderGauges(); editTiles(); }
});

/* ---------- Sheet ---------- */
function openSheet(t, html) { $('#sheetTitle').textContent = t; $('#sheetBody').innerHTML = html; $('#sheet').hidden = false; $('#sheet .sheet-in').scrollTop = 0; }
function closeSheet() { $('#sheet').hidden = true; if (holdPg >= 0 && tgt === 'auto' && !dashOpen) { holdPg = -1; if (view === 'live') renderGauges(); saveCfg(); } }
$('#sheetClose').addEventListener('click', closeSheet);
$('#sheet').addEventListener('click', e => {
  if (e.target.id === 'sheet') return closeSheet();
  const b = e.target.closest('button'); if (!b) return;
  const d = b.dataset;
  if (d.dev !== undefined) { N.setDevice(d.dev, d.n); loadState(); closeSheet(); renderHero(); renderSetup(); if (view === 'set') renderSettings(); toast(d.n + ' gewählt'); }
  if (d.bt) N.btSettings();
  if (d.lescan) leSheet();
  if (d.le !== undefined) { clearInterval(leTimer); N.setDeviceLe(d.le, d.n); loadState(); closeSheet(); renderHero(); renderSetup(); if (view === 'set') renderSettings(); toast(d.n + ' gewählt'); }
  if (d.letest !== undefined) { clearInterval(leTimer); N.bleTest(d.letest, d.n); openSheet('Adapter-Test', '<div class="empty">Test läuft … das dauert bis zu 30 Sekunden.<br>Adapter eingesteckt lassen, Zündung an.</div>'); }
  if (d.share) N.share('MotorWerk Adapter-Test', leReport);
  if (d.ts) { const sc = $('#sheet .sheet-in').scrollTop; TL()[+d.i].s = d.ts; saveCfg(); renderGauges(); tileSheet(+d.i); $('#sheet .sheet-in').scrollTop = sc; }
  if (d.tc) { if (d.tc === 'auto') delete TL()[+d.i].c; else TL()[+d.i].c = d.tc; saveCfg(); renderGauges(); tileSheet(+d.i); }
  if (d.act === 'peakReset') { N.peaksReset(); closeSheet(); toast('Spitzenwerte zurückgesetzt'); }
  if (d.act === 'sprShow') sprintSheet();
  if (d.act === 'sprClear') { N.sprintsClear(); sprintSheet(); }
  if (d.tm !== undefined) {
    const i = +d.i, m = +d.tm;
    const L = TL();
    if (m === 0) L.splice(i, 1);
    else {
      const j = i + m;
      if (j >= 0 && j < L.length) [L[i], L[j]] = [L[j], L[i]];
      else if (tgt === 'auto') {
        // am Rand der Seite: weiter auf die Nachbarseite
        const q = PG()[curPg + m];
        if (!q) return toast(m < 0 ? 'Das ist schon die erste Anzeige' : 'Das ist schon die letzte Anzeige');
        if (q.tiles.length >= 4) return toast('Seite ' + (curPg + m + 1) + ' ist voll');
        const t = L.splice(i, 1)[0]; if (m < 0) q.tiles.push(t); else q.tiles.unshift(t);
      } else return;
    }
    if (dashOpen) { dSel = -1; holdPg = curPg; } else holdPg = -1;
    saveCfg(); renderGauges(); closeSheet();
  }
  if (d.tp !== undefined) {
    // Anzeige auf eine andere Seite schieben
    const i = +d.i, L = TL();
    if (d.tp === 'neu') { if (L.length < 2) return toast('Die Anzeige steht schon allein auf ihrer Seite'); PG().splice(curPg + 1, 0, {tiles: [L.splice(i, 1)[0]], layout: 'raster'}); }
    else {
      const k = curPg + +d.tp;
      if (k < 0) return toast('Das ist schon die erste Seite');
      if (k >= PG().length) PG().push({tiles: [], layout: 'raster'});
      if (PG()[k].tiles.length >= 4) return toast('Seite ' + (k + 1) + ' ist voll');
      PG()[k].tiles.push(L.splice(i, 1)[0]);
    }
    holdPg = -1; saveCfg(); renderGauges(); closeSheet();
  }
  if (d.arr) { const o = {k: d.arr, pg: +d.pg, i: d.i === undefined ? -1 : +d.i}; arrOpen = arrOpen && arrOpen.k === o.k && arrOpen.pg === o.pg && arrOpen.i === o.i ? null : o; return arrangeSheet(true); }
  if (d.arrto !== undefined && arrOpen) { const o = arrOpen, to = +d.arrto; arrOpen = null; if (to !== o.pg) moveTile(o.pg, o.i, to, 99); return arrangeSheet(true); }
  if (d.arrpos !== undefined && arrOpen) { const o = arrOpen; arrOpen = null; if (+d.arrpos !== o.pg) movePage(o.pg, +d.arrpos); return arrangeSheet(true); }
  if (d.pl) { PG()[curPg].layout = d.pl; saveCfg(); renderGauges(); pageSheet(curPg); }
  if (d.act === 'pgPick') editTiles();
  if (d.pm !== undefined) {
    const m = +d.pm, P = PG();
    if (m === 0) P.splice(curPg, 1);
    else { const j = curPg + m; if (j < 0 || j >= P.length) return toast(m < 0 ? 'Das ist schon die erste Seite' : 'Das ist schon die letzte Seite'); [P[curPg], P[j]] = [P[j], P[curPg]]; }
    holdPg = -1; saveCfg(); renderGauges(); closeSheet();
  }
  if (d.act === 'clearYes') { N.command('clear'); closeSheet(); toast('Fehlerspeicher wird gelöscht'); setTimeout(renderCar, 1500); }
  if (d.act === 'mergeYes') {
    const id = N.tripMerge([...sel].join(','));
    closeSheet(); selMode = false; sel.clear(); renderTrips();
    if (id) { toast('Fahrten zusammengelegt'); openTrip(id); } else toast('Zusammenlegen fehlgeschlagen');
  }
  if (d.act === 'shareImg') { closeSheet(); shareTripImage(); }
  if (d.act === 'shareTxt') { closeSheet(); N.share('MotorWerk Fahrt', tripText()); }
  if (d.act === 'shareCsv') { closeSheet(); N.tripExport(String(tv.id)); }
  if (d.act === 'splitJump') { const r = $('#splitRange'); if (r) { r.value = d.t; splitInfo(); } }
  if (d.act === 'splitYes') {
    const at = +$('#splitRange').value, id = tv.id;
    if (N.tripSplit(String(id), at)) { closeSheet(); closeTrip(); renderTrips(); toast('Fahrt aufgeteilt'); }
    else toast('Aufteilen an dieser Stelle nicht möglich');
  }
  if (d.act === 'delTrip') { N.tripDelete(d.id); closeSheet(); closeTrip(); renderTrips(); toast('Fahrt gelöscht'); }
});
$('#sheet').addEventListener('change', e => {
  if (e.target.dataset.carsw) {
    const list = [...document.querySelectorAll('#sheet [data-carsw]:checked')].map(x => ({a: x.dataset.carsw, n: x.dataset.n}));
    N.setCarBtList(JSON.stringify(list)); loadState(); if (view === 'set') renderSettings();
    if (list.length && !perms().bg) toast('Tipp: Standort „Immer zulassen“ für die Route');
    return;
  }
  const id = e.target.dataset.tile; if (!id) return;
  if (e.target.checked && tgt === 'auto' && TL().length >= 4) { e.target.checked = false; return toast('Höchstens vier Anzeigen pro Seite'); }
  if (e.target.checked) TL().push({id, s: defStyle(id)}); else setTL(TL().filter(t => t.id !== id));
  saveCfg(); renderGauges();
});

/* ---------- Fahrten ---------- */
let trips = [];
const tDate = id => { const d = new Date(+id), n = new Date(); const same = d.toDateString() === n.toDateString(); return (same ? 'Heute' : d.toLocaleDateString('de-DE', {weekday: 'short', day: 'numeric', month: 'short'})) + ', ' + d.toLocaleTimeString('de-DE', {hour: '2-digit', minute: '2-digit'}); };
function renderTrips() {
  trips = J(() => N.trips(), []);
  const cur = st.trip;
  const done = trips.filter(t => !cur || t.id !== cur.id);
  const km = done.reduce((a, t) => a + (t.dist || 0), 0), fuel = done.reduce((a, t) => a + (t.fuel || 0), 0);
  $('#tripStats').innerHTML = `<div>${done.length}<small>Fahrten</small></div><div>${de(km, km < 100 ? 1 : 0)}<small>km gesamt</small></div><div>${km > 1 && fuel > 0 ? de(fuel / km * 100, 1) : '–'}<small>l/100 km im Schnitt</small></div>`;
  $('#tripNow').innerHTML = cur ? `<div class="trip now"><div class="l"><div class="n">Fahrt läuft</div><div class="p">${dur(cur.dur)} · bis ${de(cur.vmax)} km/h${cur.demo ? ' · Demo' : ''}</div></div><div class="r">${de(cur.dist, 1)}<small>km</small></div><button class="btn small" id="tripStop">Beenden</button></div>` : '';
  const ids = new Set(done.map(t => String(t.id)));
  [...sel].forEach(x => { if (!ids.has(x)) sel.delete(x); });
  if (done.length < 2) selMode = false;
  let h = '';
  if (done.length >= 2) h += selMode
    ? '<p class="hint" style="margin-top:14px">Tippe die Abschnitte an, die zusammengehören. Die Reihenfolge richtet sich nach der Uhrzeit.</p>'
    : '<div class="live-foot" style="margin-top:14px"><button class="btn" id="tripSel">Fahrten zusammenlegen</button></div>';
  h += done.length ? done.map(t => `<div class="trip${selMode && sel.has(String(t.id)) ? ' picked' : ''}" data-id="${t.id}">${selMode ? '<span class="ck"></span>' : ''}<div class="l"><div class="n">${tDate(t.id)}</div><div class="p">${dur(t.dur)} · ⌀ ${de(t.vavg)} km/h${t.kv != null ? ' · ' + de(t.kv, 1) + ' l/100' : ''}${t.parts > 1 ? ' · ' + t.parts + ' Abschnitte' : ''}${t.demo ? ' · Demo' : ''}${t.done === false ? ' · unvollständig' : ''}</div></div><div class="r">${de(t.dist, 1)}<small>km</small></div></div>`).join('')
    : (cur ? '' : '<div class="empty">Noch keine Fahrt.<br>Sobald der Adapter verbunden ist und der Motor läuft, zeichnet MotorWerk von selbst auf.</div>');
  if (selMode) {
    const pick = done.filter(t => sel.has(String(t.id)));
    const pk = pick.reduce((a, t) => a + (t.dist || 0), 0);
    h += `<div class="selbar"><button class="btn" id="selCancel">Abbrechen</button><button class="btn solid" id="selGo" ${pick.length >= 2 ? '' : 'disabled'}>${pick.length >= 2 ? pick.length + ' zusammenlegen · ' + de(pk, 1) + ' km' : 'Mindestens 2 wählen'}</button></div>`;
  }
  $('#tripList').innerHTML = h;
}
let selMode = false;
const sel = new Set();
function mergeAsk() {
  const pick = trips.filter(t => sel.has(String(t.id))).sort((a, b) => a.id - b.id);
  if (pick.length < 2) return;
  const km = pick.reduce((a, t) => a + (t.dist || 0), 0), sec = pick.reduce((a, t) => a + (t.dur || 0), 0);
  openSheet('Fahrten zusammenlegen?', `<p>Aus ${pick.length} Abschnitten wird eine Fahrt mit ${de(km, 1)} km und ${dur(sec)} Fahrzeit.</p>` +
    pick.map(t => `<div class="mon"><span>${tDate(t.id)}</span><span>${de(t.dist, 1)} km · ${dur(t.dur)}</span></div>`).join('') +
    '<p class="hint">Pausen zwischen den Abschnitten zählen nicht zur Fahrzeit. Du kannst die Fahrt später wieder aufteilen.</p><button class="btn solid wide" data-act="mergeYes">Zusammenlegen</button>');
}
$('#tripNow').addEventListener('click', e => { if (e.target.id === 'tripStop') { N.command('tripStop'); toast('Fahrt wird beendet'); setTimeout(() => { loadState(); renderTrips(); }, 1200); } });
$('#tripList').addEventListener('click', e => {
  if (e.target.id === 'tripSel') { selMode = true; sel.clear(); return renderTrips(); }
  if (e.target.id === 'selCancel') { selMode = false; sel.clear(); return renderTrips(); }
  if (e.target.id === 'selGo') return mergeAsk();
  const r = e.target.closest('.trip'); if (!r) return;
  if (selMode) { const id = r.dataset.id; if (sel.has(id)) sel.delete(id); else sel.add(id); return renderTrips(); }
  openTrip(r.dataset.id);
});

let tv = null, tvSeries = 'v';
const SERIES = [['v', 'Tempo', 'km/h', 0], ['rpm', 'Drehzahl', 'U/min', 0], ['load', 'Last', '%', 0], ['thr', 'Drossel', '%', 0], ['cool', 'Kühlmittel', '°C', 0], ['lph', 'Verbrauch', 'l/h', 1]];
function openTrip(id) {
  tv = J(() => N.trip(String(id)), null); if (!tv || !tv.id) return toast('Fahrt nicht lesbar');
  $('#tvKicker').textContent = 'Fahrt' + (tv.parts > 1 ? ' · ' + tv.parts + ' Abschnitte' : '') + (tv.demo ? ' · Demo' : '');
  let h = `<div class="tv-t">${de(tv.dist, 1)} km</div><div class="tv-s">${tDate(tv.id)} – ${new Date(tv.end).toLocaleTimeString('de-DE', {hour: '2-digit', minute: '2-digit'})}</div>`;
  h += tv.gps ? mapHtml() : '<div class="hint">Für diese Fahrt gibt es keine Route (kein Standort).</div>';
  h += `<div class="kv"><div>${dur(tv.dur)}<small>Dauer</small></div><div>${de(tv.vavg)}<small>⌀ km/h in Fahrt</small></div><div>${de(tv.vmax)}<small>max. km/h</small></div>` +
    `<div>${tv.kv != null ? de(tv.kv, 1) : '–'}<small>l/100 km</small></div><div>${de(tv.fuel, 2)}<small>Liter</small></div><div>${de(tv.rpmMax)}<small>max. U/min</small></div>` +
    (tv.tempMax != null ? `<div>${de(tv.tempMax)}<small>max. °C Kühlmittel</small></div>` : '') + (tv.ldMax != null ? `<div>${de(tv.ldMax, 2)}<small>max. bar Ladedruck</small></div>` : '') + (tv.oilMax != null ? `<div>${de(tv.oilMax)}<small>max. °C Öl</small></div>` : '') +
    `<div>${tv.brakes}<small>starkes Bremsen</small></div><div>${tv.accels}<small>starkes Beschleunigen</small></div><div>${dur(tv.idle || 0)}<small>Standzeit</small></div></div>`;
  h += '<div class="sec"><h2>Verlauf</h2><div class="chips" id="tvChips">' + SERIES.map(s => `<button class="chip ${s[0] === tvSeries ? 'on' : ''}" data-ser="${s[0]}">${s[1]}</button>`).join('') + '</div><canvas id="chart"></canvas><div class="chart-cap" id="chartCap"></div></div>';
  h += `<div class="live-foot"><button class="btn solid" id="tvShare">Teilen</button><button class="btn" id="tvSplit">Aufteilen</button><button class="btn danger" id="tvDelete">Löschen</button></div>`;
  h += '<p class="hint">Verbrauch und Liter sind aus den Motordaten berechnet und können vom Bordcomputer abweichen.</p>';
  $('#tvBody').innerHTML = h; $('#tripView').hidden = false; $('#tvBody').scrollTop = 0;
  requestAnimationFrame(() => { buildMap(); drawChart(); });
}
function closeTrip() { killMap(); $('#tripView').hidden = true; }
$('#tvClose').addEventListener('click', closeTrip);
$('#tvBody').addEventListener('click', e => {
  if (e.target.closest('#mapFull')) return mapFull();
  const ms = e.target.closest('[data-map]');
  if (ms) { ui.mapStyle = ms.dataset.map; saveUi(); setMapLayer(ui.mapStyle); $$('#mapStyles .chip').forEach(x => x.classList.toggle('on', x === ms)); return; }
  if (e.target.id === 'chart') return chartTouch(e);
  const c = e.target.closest('[data-ser]');
  if (c) { tvSeries = c.dataset.ser; $$('#tvChips .chip').forEach(x => x.classList.toggle('on', x === c)); drawChart(); }
  if (e.target.id === 'tvShare') openSheet('Fahrt teilen', '<p>Wie möchtest du die Fahrt weitergeben?</p>' +
    row('Als Bild', 'Karte mit Route und den wichtigsten Zahlen', '<button class="btn" data-act="shareImg">Teilen</button>') +
    row('Als Text', 'Kurze Zusammenfassung für den Messenger', '<button class="btn" data-act="shareTxt">Teilen</button>') +
    row('Als CSV-Datei', 'Alle Messpunkte für Excel und Co.', '<button class="btn" data-act="shareCsv">Teilen</button>'));
  if (e.target.id === 'tvSplit') splitSheet();
  if (e.target.id === 'tvDelete') openSheet('Fahrt löschen?', `<p>Die Fahrt vom ${tDate(tv.id)} wird endgültig gelöscht.</p><button class="btn solid wide" data-act="delTrip" data-id="${tv.id}">Löschen</button>`);
});
function tripText() {
  const L = ['MotorWerk – Fahrt vom ' + tDate(tv.id), de(tv.dist, 1) + ' km in ' + dur(tv.dur), '⌀ ' + de(tv.vavg) + ' km/h · max. ' + de(tv.vmax) + ' km/h'];
  if (tv.kv != null) L.push('Verbrauch ' + de(tv.kv, 1) + ' l/100 km (' + de(tv.fuel, 2) + ' l)');
  L.push('Max. Drehzahl ' + de(tv.rpmMax) + ' U/min', 'Starkes Bremsen ' + tv.brakes + ' · starkes Beschleunigen ' + tv.accels);
  return L.join('\n');
}
function shareTripImage() {
  const W = 1080, H = 1350, cv = document.createElement('canvas'); cv.width = W; cv.height = H;
  const x = cv.getContext('2d'), F = (w, px) => `${w} ${px}px Manrope, system-ui, sans-serif`;
  const acc = (getComputedStyle(document.documentElement).getPropertyValue('--acc') || '#e8b04b').trim();
  x.fillStyle = '#000'; x.fillRect(0, 0, W, H);
  x.textBaseline = 'alphabetic'; x.fillStyle = '#fff'; x.font = F(300, 40); x.fillText('MotorWerk', 70, 110);
  x.fillStyle = '#7d7d7d'; x.font = F(400, 30); x.textAlign = 'right'; x.fillText(tDate(tv.id), W - 70, 110); x.textAlign = 'left';
  x.fillStyle = '#fff'; x.font = F(200, 170); x.fillText(de(tv.dist, 1), 62, 320);
  const kw = x.measureText(de(tv.dist, 1)).width; x.fillStyle = '#c9c9c9'; x.font = F(300, 54); x.fillText('km', 62 + kw + 20, 320);
  let y = 390;
  const pts = []; (tv.lat || []).forEach((la, i) => { if (la != null && tv.lon[i] != null) pts.push([la, tv.lon[i], tv.v[i]]); });
  if (pts.length > 1) {
    const bx = 70, by = y, bw = W - 140, bh = 520, pad = 50;
    const mx = lo => (lo + 180) / 360, my = la => { const q = Math.sin(la * Math.PI / 180); return .5 - Math.log((1 + q) / (1 - q)) / (4 * Math.PI); };
    let x0 = 1, x1 = 0, y0 = 1, y1 = 0;
    pts.forEach(p => { const a = mx(p[1]), b = my(p[0]); x0 = Math.min(x0, a); x1 = Math.max(x1, a); y0 = Math.min(y0, b); y1 = Math.max(y1, b); });
    const sc = Math.min((bw - 2 * pad) / Math.max(x1 - x0, 1e-9), (bh - 2 * pad) / Math.max(y1 - y0, 1e-9));
    const X = lo => bx + bw / 2 + (mx(lo) - (x0 + x1) / 2) * sc, Y = la => by + bh / 2 + (my(la) - (y0 + y1) / 2) * sc;
    x.strokeStyle = '#1c1c1c'; x.lineWidth = 2; x.strokeRect(bx, by, bw, bh);
    x.lineCap = 'round'; x.lineJoin = 'round'; x.lineWidth = 8;
    for (let i = 1; i < pts.length; i++) { x.strokeStyle = speedCol(pts[i][2]); x.beginPath(); x.moveTo(X(pts[i - 1][1]), Y(pts[i - 1][0])); x.lineTo(X(pts[i][1]), Y(pts[i][0])); x.stroke(); }
    const dot = (p, f) => { x.fillStyle = '#000'; x.beginPath(); x.arc(X(p[1]), Y(p[0]), 16, 0, 7); x.fill(); x.fillStyle = f; x.beginPath(); x.arc(X(p[1]), Y(p[0]), 10, 0, 7); x.fill(); };
    dot(pts[0], '#fff'); dot(pts[pts.length - 1], acc);
    y += bh + 90;
  } else y += 60;
  const cells = [[dur(tv.dur), 'Dauer'], [de(tv.vavg), '⌀ km/h in Fahrt'], [de(tv.vmax), 'max. km/h'], [tv.kv != null ? de(tv.kv, 1) : '–', 'l/100 km'], [de(tv.fuel, 2), 'Liter'], [de(tv.rpmMax), 'max. U/min']];
  cells.forEach((c, i) => {
    const cx = 70 + (i % 3) * ((W - 140) / 3), cy = y + Math.floor(i / 3) * 170;
    x.fillStyle = '#fff'; x.font = F(200, 64); x.fillText(c[0], cx, cy);
    x.fillStyle = '#7d7d7d'; x.font = F(400, 28); x.fillText(c[1], cx, cy + 46);
  });
  x.fillStyle = acc; x.beginPath(); x.arc(76, H - 78, 7, 0, 7); x.fill();
  x.fillStyle = '#7d7d7d'; x.font = F(400, 26); x.fillText('aufgezeichnet mit MotorWerk', 100, H - 69);
  const d = new Date(+tv.id), nm = 'motorwerk-fahrt-' + d.getFullYear() + String(d.getMonth() + 1).padStart(2, '0') + String(d.getDate()).padStart(2, '0') + '-' + String(d.getHours()).padStart(2, '0') + String(d.getMinutes()).padStart(2, '0') + '.png';
  N.shareImage(cv.toDataURL('image/png').split(',')[1], nm, tripText());
}
/* Aufteilen: Stelle wählen, Vorschau der beiden Teile */
function splitPoints() {
  const t = tv.t || [], v = tv.v || [], out = [];
  for (let i = 1; i < t.length; i++) if (t[i] - t[i - 1] > 8 && tv.parts > 1) out.push({t: t[i], l: 'Nahtstelle ' + (out.length + 1)});
  let best = null, start = -1;
  for (let i = 0; i <= t.length; i++) {
    const still = i < t.length && v[i] != null && v[i] < 1;
    if (still && start < 0) start = i;
    if (!still && start >= 0) { const len = t[i - 1] - t[start]; if (len >= 60 && start > 2 && i < t.length - 2 && (!best || len > best.len)) best = {len, t: Math.round((t[start] + t[i - 1]) / 2)}; start = -1; }
  }
  if (best) out.push({t: best.t, l: 'Längste Standzeit (' + dur(best.len) + ')'});
  return out.slice(0, 4);
}
function splitSheet() {
  const t = tv.t || []; if (t.length < 12) return toast('Diese Fahrt ist zu kurz zum Aufteilen');
  const max = t[t.length - 1], pts = splitPoints();
  openSheet('Fahrt aufteilen', '<p>Schiebe den Regler an die Stelle, an der die Fahrt getrennt werden soll.</p>' +
    `<input type="range" id="splitRange" min="${Math.ceil(t[5])}" max="${Math.floor(t[t.length - 6])}" value="${pts.length ? pts[0].t : Math.round(max / 2)}" step="1">` +
    '<div id="splitInfo"></div>' +
    (pts.length ? '<div class="fb-l">Vorschläge</div><div class="chips">' + pts.map(p => `<button class="chip" data-act="splitJump" data-t="${p.t}">${p.l}</button>`).join('') + '</div>' : '') +
    '<p class="hint">Aus einer Fahrt werden zwei. Mit „Fahrten zusammenlegen“ lässt sich das wieder rückgängig machen.</p><button class="btn solid wide" data-act="splitYes">Hier aufteilen</button>');
  splitInfo();
}
function splitInfo() {
  const at = +$('#splitRange').value, t = tv.t, v = tv.v;
  const step = t[t.length - 1] / t.length;
  const part = (a, b) => {
    let km = 0, sec = 0;
    for (let i = 1; i < t.length; i++) {
      if (t[i] <= a || t[i] > b) continue;
      let dt = t[i] - t[i - 1];
      if (dt > step * 3 + 8) dt = step;   // Nahtstelle
      sec += dt; if (v[i] != null) km += v[i] * dt / 3600;
    }
    return [km, sec];
  };
  const A = part(-1, at), B = part(at, 1e12), tot = (A[0] + B[0]) || 1, f = (tv.dist || 0) / tot;
  $('#splitInfo').innerHTML = `<div class="mon"><span>Teil 1</span><span>ca. ${de(A[0] * f, 1)} km · ${dur(A[1])}</span></div><div class="mon"><span>Teil 2</span><span>ca. ${de(B[0] * f, 1)} km · ${dur(B[1])}</span></div>` +
    (tv.parts > 1 ? '' : `<div class="mon"><span>Trennung um</span><span>${new Date(+tv.id + at * 1000).toLocaleTimeString('de-DE', {hour: '2-digit', minute: '2-digit'})} Uhr</span></div>`);
  drawChart(at);
}
document.addEventListener('input', e => { if (e.target.id === 'splitRange') splitInfo(); });
$('#tvBody').addEventListener('touchstart', e => { if (e.target.id === 'chart') chartTouch(e); }, {passive: true});
$('#tvBody').addEventListener('touchmove', e => { if (e.target.id === 'chart') chartTouch(e); }, {passive: true});
function prep(cv) { const r = cv.getBoundingClientRect(), d = window.devicePixelRatio || 1; cv.width = r.width * d; cv.height = r.height * d; const x = cv.getContext('2d'); x.scale(d, d); return [x, r.width, r.height]; }
const speedCol = v => v == null ? '#7d7d7d' : v < 30 ? '#7cc08a' : v < 70 ? '#e8d04b' : v < 110 ? '#e8b04b' : '#e5674f';
/* ---------- Karte der Fahrt (Leaflet) ---------- */
const MAPS = {
  // Dunkel = OpenStreetMap, per CSS abgedunkelt (CARTO verlangt seit September 2026 einen Schlüssel)
  dark: ['Dunkel', 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', {maxZoom: 19, attribution: '© OpenStreetMap'}],
  osm: ['Standard', 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', {maxZoom: 19, attribution: '© OpenStreetMap'}],
  topo: ['Gelände', 'https://{s}.tile.opentopomap.org/{z}/{x}/{y}.png', {subdomains: 'abc', maxZoom: 17, attribution: '© OpenStreetMap, SRTM · © OpenTopoMap'}],
  sat: ['Satellit', 'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}', {maxZoom: 19, attribution: '© Esri, Maxar, Earthstar Geographics'}]
};
let map = null, mapLayer = null, mapPts = [], mapCursor = null, tvMark = null;
function mapHtml() {
  return '<div id="mapWrap"><div id="map"></div><button class="ring-btn small" id="mapFull" aria-label="Karte groß"><svg viewBox="0 0 24 24"><path d="M5 10V5h5M19 10V5h-5M5 14v5h5M19 14v5h-5"/></svg></button></div>' +
    '<div class="map-info" id="tvInfo">Tipp auf die Route oder fahre mit dem Finger über den Verlauf.</div>' +
    '<div class="chips" id="mapStyles">' + Object.keys(MAPS).map(k => `<button class="chip ${(ui.mapStyle || 'dark') === k ? 'on' : ''}" data-map="${k}">${MAPS[k][0]}</button>`).join('') + '</div>' +
    '<div class="legend" style="margin-top:12px"><span><i style="background:#7cc08a"></i>bis 30</span><span><i style="background:#e8d04b"></i>bis 70</span><span><i style="background:#e8b04b"></i>bis 110</span><span><i style="background:#e5674f"></i>darüber · km/h</span></div>';
}
function setMapLayer(k) {
  if (!map) return;
  if (!MAPS[k]) k = 'dark';
  if (mapLayer) map.removeLayer(mapLayer);
  mapLayer = L.tileLayer(MAPS[k][1], Object.assign({detectRetina: false}, MAPS[k][2])).addTo(map);
  mapLayer.bringToBack();
  $('#map').classList.toggle('light', k !== 'dark' && k !== 'sat');
  $('#map').classList.toggle('dunkel', k === 'dark');
}
function killMap() { if (map) { try { map.remove(); } catch (e) {} } map = null; mapLayer = null; mapCursor = null; mapPts = []; tvMark = null; }
function buildMap() {
  killMap();
  const el = $('#map'); if (!el || !tv || !window.L) return;
  (tv.lat || []).forEach((la, i) => { if (la != null && tv.lon[i] != null) mapPts.push({ll: [la, tv.lon[i]], i}); });
  if (mapPts.length < 2) return;
  const acc = (getComputedStyle(document.documentElement).getPropertyValue('--acc') || '#e8b04b').trim();
  map = L.map(el, {zoomControl: false, preferCanvas: true, zoomSnap: .25});
  map.attributionControl.setPrefix(false);
  L.control.zoom({position: 'bottomright'}).addTo(map);
  setMapLayer(ui.mapStyle || 'dark');
  const all = mapPts.map(p => p.ll);
  L.polyline(all, {color: '#000', weight: 9, opacity: .5, interactive: false}).addTo(map);
  // Abschnitte gleicher Tempofarbe zu je einer Linie bündeln
  let cur = null, col = null;
  const flush = () => { if (cur && cur.length > 1) L.polyline(cur, {color: col, weight: 4.5, lineCap: 'round', lineJoin: 'round', interactive: false}).addTo(map); };
  for (let k = 1; k < mapPts.length; k++) {
    const c = speedCol(tv.v[mapPts[k].i]);
    if (c !== col) { flush(); cur = [mapPts[k - 1].ll]; col = c; }
    cur.push(mapPts[k].ll);
  }
  flush();
  const dot = (ll, fill, r) => L.circleMarker(ll, {radius: r, color: '#000', weight: 2.5, fillColor: fill, fillOpacity: 1, interactive: false}).addTo(map);
  dot(all[0], '#fff', 6); dot(all[all.length - 1], acc, 7);
  mapCursor = L.circleMarker(all[0], {radius: 8, color: '#fff', weight: 3, fillColor: '#000', fillOpacity: 1, opacity: 0, interactive: false}).addTo(map);
  mapCursor.setStyle({fillOpacity: 0});
  map.fitBounds(L.latLngBounds(all), {padding: [28, 28]});
  map.on('click', e => {
    let best = -1, bd = 1e9;
    mapPts.forEach(p => { const q = map.latLngToContainerPoint(p.ll), d = Math.hypot(q.x - e.containerPoint.x, q.y - e.containerPoint.y); if (d < bd) { bd = d; best = p.i; } });
    if (best >= 0 && bd < 60) showAt(best);
  });
}
/* Eine Stelle der Fahrt hervorheben: Punkt auf der Karte, Strich im Verlauf, Werte als Text */
function showAt(i) {
  if (!tv || i < 0 || i >= tv.t.length) return;
  tvMark = tv.t[i];
  const f = (v, d, u) => v == null ? null : de(v, d) + ' ' + u;
  const parts = [tv.parts > 1 ? 'nach ' + dur(tv.t[i]) + ' Fahrzeit' : new Date(+tv.id + tv.t[i] * 1000).toLocaleTimeString('de-DE', {hour: '2-digit', minute: '2-digit'}) + ' Uhr',
    f(tv.v[i], 0, 'km/h'), f(tv.rpm[i], 0, 'U/min'), f(tv.load[i], 0, '% Last'), f(tv.cool[i], 0, '°C'), f(tv.lph[i], 1, 'l/h')].filter(Boolean);
  const info = $('#tvInfo'); if (info) info.innerHTML = '<b>' + parts[0] + '</b> · ' + parts.slice(1).join(' · ');
  if (map && mapCursor) {
    let p = null, bd = 1e9; mapPts.forEach(q => { const d = Math.abs(q.i - i); if (d < bd) { bd = d; p = q; } });
    if (p) { mapCursor.setLatLng(p.ll); mapCursor.setStyle({opacity: 1, fillOpacity: 1}); mapCursor.bringToFront(); if (!map.getBounds().pad(-.08).contains(p.ll)) map.panTo(p.ll, {animate: true}); }
  }
  drawChart();
}
function chartTouch(e) {
  const cv = $('#chart'); if (!cv || !tv || !tv.t.length) return;
  const pt = e.touches ? e.touches[0] : e, r = cv.getBoundingClientRect();
  const t = Math.max(0, Math.min(1, (pt.clientX - r.left) / r.width)) * tv.t[tv.t.length - 1];
  let best = 0, bd = 1e12; tv.t.forEach((x, k) => { const d = Math.abs(x - t); if (d < bd) { bd = d; best = k; } });
  showAt(best);
}
function mapFull(on) {
  const w = $('#mapWrap'); if (!w) return false;
  if (on === undefined) on = !w.classList.contains('full');
  w.classList.toggle('full', on);
  if (map) setTimeout(() => { map.invalidateSize(); if (mapPts.length > 1 && tvMark == null) map.fitBounds(L.latLngBounds(mapPts.map(p => p.ll)), {padding: [28, 28]}); }, 60);
  return true;
}
function drawChart(mark) {
  if (mark === undefined) mark = tvMark;
  const cv = $('#chart'); if (!cv || !tv) return;
  const [x, W, H] = prep(cv);
  const s = SERIES.find(q => q[0] === tvSeries), ys = tv[s[0]] || [], ts = tv.t || [];
  const vals = ys.filter(v => v != null);
  if (vals.length < 2) { $('#chartCap').innerHTML = '<span>Keine Daten für ' + s[1] + '</span>'; return; }
  const max = Math.max(...vals) || 1, min = Math.min(0, Math.min(...vals)), t1 = ts[ts.length - 1] || 1;
  const acc = getComputedStyle(document.documentElement).getPropertyValue('--acc') || '#e8b04b';
  x.strokeStyle = '#1c1c1c'; x.lineWidth = 1;
  for (let i = 0; i <= 3; i++) { const y = 6 + (H - 12) * i / 3; x.beginPath(); x.moveTo(0, y); x.lineTo(W, y); x.stroke(); }
  x.strokeStyle = acc.trim(); x.lineWidth = 1.6; x.lineJoin = 'round'; x.beginPath();
  let pen = false;
  ys.forEach((v, i) => { if (v == null) { pen = false; return; } const px = ts[i] / t1 * W, py = H - 6 - (v - min) / (max - min || 1) * (H - 12); if (pen) x.lineTo(px, py); else x.moveTo(px, py); pen = true; });
  x.stroke();
  if (mark != null) { const mx = mark / t1 * W; x.strokeStyle = '#fff'; x.lineWidth = 1.2; x.setLineDash([4, 4]); x.beginPath(); x.moveTo(mx, 0); x.lineTo(mx, H); x.stroke(); x.setLineDash([]); }
  const avg = vals.reduce((a, b) => a + b, 0) / vals.length;
  $('#chartCap').innerHTML = `<span>⌀ ${de(avg, s[3])} ${s[2]}</span><span>max. ${de(max, s[3])} ${s[2]}</span><span>${dur(t1)}</span>`;
}

/* ---------- Fahrzeug ---------- */
let carTab = 'codes', sigFilter = 'ok', mapSel = null;
$('#carTabs').addEventListener('click', e => { const c = e.target.closest('[data-t]'); if (!c) return; carTab = c.dataset.t; $$('#carTabs .chip').forEach(x => x.classList.toggle('on', x === c)); renderCar(); });
const ago = t => { if (!t) return 'noch nie'; const m = Math.round((Date.now() - t) / 60000); return m < 1 ? 'gerade eben' : m < 60 ? 'vor ' + m + ' min' : m < 1440 ? 'vor ' + Math.round(m / 60) + ' h' : new Date(t).toLocaleDateString('de-DE'); };
function renderCar() {
  if (carTab === 'codes') return renderCodes();
  if (carTab === 'sig') return renderSig();
  const sc = J(() => N.scan(), {});
  let h = '<div class="sec-t">Fahrzeug</div>';
  h += row('Fahrgestellnummer', st.vin || (st.s === 2 ? 'Vom Fahrzeug nicht geliefert' : 'Erst nach dem Verbinden sichtbar'), '');
  h += row('Protokoll', st.proto || '–', '');
  h += row('Standard-Signale', st.s === 2 ? st.nsup + ' vom Motorsteuergerät gemeldet' : '–', '');
  h += '<div class="sec-t">Adapter</div>';
  h += row(st.demo ? 'Demo-Fahrzeug' : (st.devName || 'Kein Adapter gewählt'), st.adapter || (st.dev || ''), '');
  h += '<div class="sec-t">Hilfe bei fehlenden Werten</div>';
  h += row('Diagnoseprotokoll', 'Erst verbinden und ein, zwei Minuten laufen lassen, dann teilen', '<button class="btn" id="diagBtn">Teilen</button>');
  $('#carBody').innerHTML = h;
}
function renderCodes() {
  const d = J(() => N.dtc(), {list: [], ready: [], freeze: {}});
  const on = st.s === 2;
  let h = '';
  if (!d.time) {
    h += `<div class="big">Noch nicht ausgelesen</div><div class="big-s">${on ? 'Tipp auf „Auslesen“.' : 'Verbinde den Adapter, dann lese ich den Fehlerspeicher aus.'}</div>`;
  } else if (!d.list.length) {
    h += `<div class="big">Keine Fehlercodes</div><div class="big-s">Geprüft ${ago(d.time)} · Motorkontrollleuchte ${d.mil ? 'an' : 'aus'}</div>`;
  } else {
    h += `<div class="big">${d.list.length} ${d.list.length === 1 ? 'Fehlercode' : 'Fehlercodes'}</div><div class="big-s">Geprüft ${ago(d.time)} · Motorkontrollleuchte ${d.mil ? 'an' : 'aus'}</div>`;
  }
  h += `<div class="live-foot"><button class="btn solid" id="dtcRead" ${on && !d.busy ? '' : 'disabled'}>${d.busy ? 'Lese …' : 'Auslesen'}</button>${d.list.length ? `<button class="btn danger" id="dtcClear" ${on ? '' : 'disabled'}>Fehlerspeicher löschen</button>` : ''}</div>`;
  h += d.list.map(c => `<div class="dtc"><div class="c">${esc(c.c)}<i class="${c.k === 'gespeichert' ? 's' : ''}">${esc(c.k)}</i></div><div class="t">${esc(c.t)}</div><div class="e">Steuergerät ${esc(c.e)}</div></div>`).join('');
  if (d.freeze && d.freeze.code) {
    h += `<div class="sec"><h2>Freeze-Frame <span class="muted">Zustand beim Fehler ${esc(d.freeze.code)}</span></h2>` + (d.freeze.vals || []).map(v => `<div class="mon"><span>${esc(v[0])}</span><span>${esc(v[1])}</span></div>`).join('') + '</div>';
  }
  if (d.ready && d.ready.length) {
    h += '<div class="sec"><h2>Bereitschaftsmonitore <span class="muted">für die Abgasuntersuchung</span></h2>' + d.ready.map(m => `<div class="mon"><span>${esc(m[0])}</span><span class="${m[1] ? 'ok' : ''}">${m[1] ? 'abgeschlossen' : 'noch offen'}</span></div>`).join('') + '</div>';
  }
  h += '<p class="hint">Gelesen werden die genormten Abgas-Fehlercodes (OBD-II) aus Motor und Getriebe. Herstellereigene Codes anderer Steuergeräte, etwa Airbag oder ABS, zeigt nur ein Markendiagnosegerät.</p>';
  $('#carBody').innerHTML = h;
}
function renderSig() {
  const sc = J(() => N.scan(), {res: null, names: {}});
  const on = st.s === 2, res = sc.res || {}, names = sc.names || {};
  const ids = Object.keys(names).sort();
  const cnt = {ok: 0, none: 0, err: 0}; ids.forEach(id => { if (res[id]) cnt[res[id][0]]++; });
  let h = '';
  if (sc.run) h += `<div class="big">Scan läuft</div><div class="big-s">${sc.pos} von ${sc.total} Signalen getestet</div><div class="prog"><i style="width:${sc.total ? sc.pos / sc.total * 100 : 0}%"></i></div><div class="live-foot"><button class="btn" id="scanStop">Abbrechen</button></div>`;
  else if (sc.res) h += `<div class="big">${cnt.ok} Signale antworten</div><div class="big-s">Getestet ${ago(sc.time)}${sc.vin ? ' · ' + esc(sc.vin) : ''}</div><div class="live-foot"><button class="btn" id="scanGo" ${on ? '' : 'disabled'}>Erneut scannen</button></div>`;
  else h += `<div class="big">Signalkarte</div><div class="big-s">Der Scan fragt alle genormten Signale einzeln ab und zeigt, auf welche dein Auto wirklich antwortet. Dauert etwa eine Minute${on ? '.' : ' – dafür muss der Adapter verbunden sein.'}</div><div class="live-foot"><button class="btn solid" id="scanGo" ${on ? '' : 'disabled'}>Vollständiger Scan</button></div>`;
  if (sc.res || sc.run) {
    h += '<div class="map" id="sigMap">' + ids.map(id => `<i class="${res[id] ? res[id][0] : ''}${mapSel === id ? ' sel' : ''}" data-id="${id}"></i>`).join('') + '</div>';
    h += `<div class="legend"><span><i style="background:var(--ok)"></i>antwortet ${cnt.ok}</span><span><i style="background:var(--line2)"></i>keine Antwort ${cnt.none}</span><span><i style="background:var(--red)"></i>Fehler ${cnt.err}</span></div>`;
    h += '<div class="map-info" id="mapInfo">' + mapInfo(mapSel, res, names) + '</div>';
    h += '<div class="chips row" id="sigF">' + [['ok', 'Antwortet'], ['all', 'Alle'], ['none', 'Keine Antwort']].map(f => `<button class="chip ${sigFilter === f[0] ? 'on' : ''}" data-f="${f[0]}">${f[1]}</button>`).join('') + '</div>';
    const used = new Set(cfg.tiles.map(t => t.id));
    h += ids.filter(id => res[id] && (sigFilter === 'all' || (sigFilter === 'ok' ? res[id][0] === 'ok' : res[id][0] !== 'ok'))).map(id => {
      const r = res[id], can = catById[id] && r[0] === 'ok';
      return `<div class="sig"><div class="l">${esc(names[id])}<small>Signal ${id}${r[0] === 'ok' && !r[2] ? ' · Rohwert ' + esc(r[1]) : ''}</small></div><div class="v">${r[0] === 'ok' ? esc(r[2] || '') : r[0] === 'none' ? '–' : 'Fehler'}</div>${can ? `<button class="btn small ${used.has(id) ? 'solid' : ''}" data-add="${id}">${used.has(id) ? 'Angezeigt' : 'Anzeigen'}</button>` : ''}</div>`;
    }).join('');
  }
  h += '<p class="hint">Getestet werden die genormten Signale (OBD-II, Modus 01). Herstellereigene Signale – beim Plug-in-Hybrid etwa Zellspannungen des Akkus – sind in dieser Version noch nicht dabei.</p>';
  $('#carBody').innerHTML = h;
}
function mapInfo(id, res, names) {
  if (!id) return 'Tipp auf einen Punkt oder fahre mit dem Finger über die Karte.';
  const r = res[id];
  return `<b>${esc(names[id] || id)}</b> · Signal ${id}<br>` + (!r ? 'noch nicht getestet' : r[0] === 'ok' ? 'antwortet' + (r[2] ? ': ' + esc(r[2]) : ' (Rohwert ' + esc(r[1]) + ')') : r[0] === 'none' ? 'keine Antwort' : 'Fehler: ' + esc(r[1]));
}
function mapTouch(e) {
  const t = e.touches ? e.touches[0] : e;
  const el = document.elementFromPoint(t.clientX, t.clientY);
  if (!el || !el.dataset || !el.dataset.id || !el.closest('#sigMap')) return;
  if (mapSel === el.dataset.id) return;
  mapSel = el.dataset.id;
  $$('#sigMap i').forEach(i => i.classList.toggle('sel', i === el));
  const sc = J(() => N.scan(), {res: {}, names: {}});
  $('#mapInfo').innerHTML = mapInfo(mapSel, sc.res || {}, sc.names || {});
}
$('#carBody').addEventListener('touchstart', e => { if (e.target.closest('#sigMap')) mapTouch(e); }, {passive: true});
$('#carBody').addEventListener('touchmove', e => { if (e.target.closest('#sigMap')) mapTouch(e); }, {passive: true});
$('#carBody').addEventListener('click', e => {
  if (e.target.closest('#sigMap')) return mapTouch(e);
  const id = e.target.id;
  if (id === 'dtcRead') { N.command('dtc'); e.target.disabled = true; e.target.textContent = 'Lese …'; setTimeout(renderCar, 1800); setTimeout(renderCar, 4000); }
  if (id === 'dtcClear') openSheet('Fehlerspeicher löschen?', '<p>Das löscht alle gespeicherten Abgas-Fehlercodes und schaltet die Motorkontrollleuchte aus.</p><ul class="ds"><li>Die Ursache bleibt – der Code kommt wieder, wenn der Fehler noch besteht.</li><li>Die Bereitschaftsmonitore werden zurückgesetzt. Kurz vor der Abgasuntersuchung besser nicht löschen.</li><li>Motor aus, Zündung an.</li></ul><button class="btn solid wide" data-act="clearYes">Jetzt löschen</button>');
  if (id === 'scanGo') { mapSel = null; N.command('scan'); toast('Scan gestartet'); setTimeout(renderCar, 600); }
  if (id === 'diagBtn') N.diagShare();
  if (id === 'scanStop') { N.command('scanStop'); setTimeout(renderCar, 500); }
  const f = e.target.closest('[data-f]'); if (f) { sigFilter = f.dataset.f; renderSig(); }
  const a = e.target.closest('[data-add]');
  if (a) { const pid = a.dataset.add; if (cfg.tiles.some(t => t.id === pid)) cfg.tiles = cfg.tiles.filter(t => t.id !== pid); else cfg.tiles.push({id: pid, s: 'bogen'}); saveCfg(); renderGauges(); renderSig(); }
});

/* ---------- Navigation ---------- */
let view = 'live';
function show(v) {
  if (v === 'fb') return openFeedback();
  view = v;
  $$('.view').forEach(x => x.classList.toggle('active', x.id === 'v-' + v));
  $$('#nav button').forEach(b => b.classList.toggle('on', b.dataset.v === v));
  loadState();
  if (v === 'live') { renderHero(); renderSetup(); }
  if (v === 'trips') renderTrips();
  if (v === 'car') { loadCat(); renderCar(); }
  if (v === 'set') { setCat = null; renderSettings(); }
  applyKeepOn();
}
$('#nav').addEventListener('click', e => { const b = e.target.closest('[data-v]'); if (b) show(b.dataset.v); });

/* ---------- Einstellungen ---------- */
function sw(id, on) { return `<label class="sw"><input type="checkbox" data-set="${id}" ${on ? 'checked' : ''}><span></span></label>`; }
function row(l, s, right) { return `<div class="set"><div class="l">${l}${s ? '<small>' + s + '</small>' : ''}</div>${right}</div>`; }
const okMark = '<span class="muted" style="font-size:13px">✓</span>';
function renderSettings() {
  const p = perms(), ov = U ? U.canOverlay() : false;
  let h = '';
  h += '<div class="sec-t">Verbindung</div>';
  h += row('Adapter', st.devName ? esc(st.devName) + (st.le ? ' · Bluetooth LE' : '') : 'Noch keiner gewählt', '<button class="btn" data-act="dev">Wählen</button>');
  h += row('Beim Öffnen verbinden', 'Verbindet sich von selbst, wenn du die App öffnest', sw('autoConnect', ui.autoConnect));
  const cb = st.carBtList || [];
  h += row('Autostart über Bluetooth', cb.length ? 'Startet, wenn sich das Handy verbindet mit: ' + cb.map(d => esc(d.n)).join(', ') : 'Aus – verbindet beim Öffnen der App und beim Start von Android Auto', '<button class="btn" data-act="carBt">Wählen</button>');
  h += row('Demo-Modus', 'Gedachtes Auto statt Adapter – zum Ausprobieren', sw('demo', !!st.demo));
  h += row('Bildschirm anlassen', 'Solange die Live-Seite offen und der Adapter verbunden ist', sw('keepOn', ui.keepOn));
  h += '<div class="sec-t">Android Auto</div>';
  const pgs = autoPages(), pgChips = (k, cur) => '<div class="chips">' + [0, ...Array.from({length: pgs}, (_, i) => i + 1)].map(n => `<button class="chip ${cur === n ? 'on' : ''}" data-${k}="${n}">${n ? n : 'Aus'}</button>`).join('') + '</div>';
  h += row('Anzeigen im Auto', PG().reduce((n, x) => n + x.tiles.length, 0) + ' Anzeigen auf ' + pgs + (pgs === 1 ? ' Seite' : ' Seiten') + ', jede Seite frei zusammengestellt', '<button class="btn" data-act="autoEdit">Einrichten</button>');
  h += '<div class="set col"><div class="l">Aussehen im Auto<small>Werk klar: ruhig und dünn. Cockpit: Rundinstrumente mit Tiefe. Karten: große Zahlen auf Kacheln. Digital: alles in kühlem Weiß mit rotem Marker. Leuchtgrün: alles in Grün wie eine Digitalanzeige der Achtziger. Retro: rote Leuchtbalken, gelbe Ziffern. Neon: Verlauf von Violett über Pink nach Orange</small></div><div class="chips">' + THEMES.map(n => `<button class="chip ${cfg.auto.theme === n[0] ? 'on' : ''}" data-ath="${n[0]}">${n[1]}</button>`).join('') + '</div></div>';
  h += '<div class="set col"><div class="l">Tipp auf eine Anzeige im Auto<small>Groß zeigen: die Anzeige füllt den Bildschirm, ein zweiter Tipp führt zurück. Blättern geht dann per Wischen oder über den Pfeil</small></div><div class="chips">' + [['zoom', 'Groß zeigen'], ['seite', 'Weiterblättern']].map(n => `<button class="chip ${cfg.auto.tap === n[0] ? 'on' : ''}" data-atap="${n[0]}">${n[1]}</button>`).join('') + '</div></div>';
  h += row('Leuchtband zur Drehzahl', 'Lichtleiste oben im Autobild: beginnt bei gut einem Drittel der Schaltdrehzahl, ist bei der Schaltdrehzahl voll und blinkt darüber', sw('aBand', cfg.auto.band));
  h += '<div class="set col"><div class="l">Seite im Stand<small>Wechselt von selbst dorthin, sobald das Auto steht – zum Beispiel zu den Temperaturen</small></div>' + pgChips('sp', cfg.auto.standPage) + '</div>';
  h += '<div class="set col"><div class="l">Seite bei Fahrt<small>Wechselt beim Losfahren dorthin – zum Beispiel zu Tempo und Drehzahl</small></div>' + pgChips('dp', cfg.auto.drivePage) + '</div>';
  h += row('MotorWerk im Auto einrichten', 'Warum die App im Auto fehlen kann und wie sie erscheint', '<button class="btn" data-act="aa">Anleitung</button>');
  h += '<div class="sec-t">Schalten &amp; Messen</div>';
  h += row('Schaltempfehlung', 'Pfeil nach oben ab der Schaltdrehzahl, Pfeil nach unten bei zu niedriger Drehzahl unter Last – am Handy und im Leuchtband', sw('shiftOn', cfg.shift.on));
  h += '<div class="set col"><div class="l">Schaltdrehzahl<small>Ab hier ist das Leuchtband voll</small></div><div class="chips">' + SHIFTS.map(n => `<button class="chip ${cfg.shift.rpm === n ? 'on' : ''}" data-srpm="${n}">${de(n)}</button>`).join('') + '</div></div>';
  h += row('0–100 km/h', 'Misst von selbst bei jedem Start aus dem Stand', '<button class="btn" data-act="sprint">Zeiten</button>');
  h += '<div class="sec-t">Aussehen</div>';
  h += '<div class="set"><div class="colors">' + COLORS.map(c => `<button style="background:${c}" class="${cfg.accent === c ? 'on' : ''}" data-col="${c}" aria-label="Farbe"></button>`).join('') + '</div></div>';
  h += '<div class="set col"><div class="l">Nachtfarbe<small>Gedämpfte Schrift und eigene Farbe bei Dunkelheit. Automatisch: im Auto mit dem Nachtmodus des Autos, am Handy von 20 bis 6 Uhr</small></div><div class="chips">' + [['auto', 'Automatisch'], ['an', 'Immer'], ['aus', 'Aus']].map(n => `<button class="chip ${cfg.night === n[0] ? 'on' : ''}" data-night="${n[0]}">${n[1]}</button>`).join('') + '</div>' +
    '<div class="colors" style="margin-top:12px">' + NIGHTS.map(c => `<button style="background:${c}" class="${cfg.nightAccent === c ? 'on' : ''}" data-ncol="${c}" aria-label="Nachtfarbe"></button>`).join('') + '</div></div>';
  h += '<div class="sec-t">Fahrten &amp; Warnungen</div>';
  h += row('Fahrten automatisch aufzeichnen', 'Startet mit dem Motor, endet 5 Minuten nach „Zündung aus“ oder nach 5 Minuten Stillstand', sw('autoTrip', cfg.autoTrip));
  h += row('Warnungen', 'Meldet zu heißes Kühlmittel oder Öl und auffällige Bordspannung – am Handy und im Auto', sw('alerts', cfg.alerts));
  h += row('Fehlercodes beim Verbinden prüfen', 'Meldet sich, wenn ein neuer Code auftaucht', sw('autoDtc', cfg.autoDtc));
  h += '<div class="sec-t">Berechtigungen</div>';
  h += row('Bluetooth', 'Für die Verbindung zum Adapter', p.bt ? okMark : '<button class="btn" data-act="perm">Erlauben</button>');
  h += row('Standort', 'Für die Route der Fahrten', p.loc ? okMark : '<button class="btn" data-act="perm">Erlauben</button>');
  h += row('Standort „Immer zulassen“', 'Für die Route beim Autostart über Auto-Bluetooth – und falls im Auto einmal die Route fehlt', p.bg ? okMark : '<button class="btn" data-act="bg">Erlauben</button>');
  h += row('Mitteilungen', 'Für Warnungen und neue Fehlercodes', p.notif ? okMark : '<button class="btn" data-act="perm">Erlauben</button>');
  if (U) {
    h += '<div class="sec-t">Updates</div>';
    h += row('Umzug in den Play Store', 'Neue Versionen kommen künftig über Google Play', '<button class="btn" data-act="move">Ansehen</button>');
    h += row('Bei jedem Öffnen nach Updates suchen', 'Sieht bei GitHub nach (' + UPD_REPO + ')', sw('autoUpdate', ui.autoUpdate));
    h += row('Jetzt nach Updates suchen', LS.get('updLast', ''), '<button class="btn" data-act="updCheck">Suchen</button>');
    h += row('Nach dem Update automatisch starten', ov ? 'Ist eingerichtet' : 'Braucht einmalig „Über anderen Apps einblenden“. Ohne: Meldung zum Öffnen.', ov ? okMark : '<button class="btn" data-act="relaunch">Einrichten</button>');
  }
  if (!U) {
    // Play-Fassung: Updates kommen aus Google Play – von hier aus direkt dorthin
    h += '<div class="sec-t">Updates</div>';
    h += row('Installierte Version', 'MotorWerk ' + VER, '');
    h += row('Im Play Store nachsehen', 'Öffnet MotorWerk im Play Store. Gibt es eine neue Version, steht dort „Aktualisieren“', '<button class="btn" data-act="playUpd">Play Store</button>');
    h += '<p class="hint">Neue Versionen kommen über Google Play. Meist lädt das Handy sie von selbst, sobald es im WLAN ist und lädt. Nach einer Veröffentlichung kann es etwas dauern, bis sie im Play Store erscheint.</p>';
  }
  h += '<div class="sec-t">Info &amp; Hilfe</div>';
  h += row('Neuigkeiten', 'Was sich in den letzten Versionen getan hat', '<button class="btn" data-act="news">Ansehen</button>');
  h += row('Einführung', 'Was MotorWerk alles kann', '<button class="btn" data-act="intro">Ansehen</button>');
  h += row('Diagnoseprotokoll', 'Mitschnitt des Adapter-Dialogs – hilft, wenn Werte fehlen', '<button class="btn" data-act="diag">Teilen</button>');
  h += row('Feedback', 'Lob, Fehler oder Wünsche teilen', '<button class="btn" data-act="fb">Senden</button>');
  h += row('Datenschutz', 'Kein Konto, kein Tracking, keine Datenweitergabe', '<button class="btn" data-act="priv">Lesen</button>');
  const foot = `<div class="foot">MotorWerk ${VER}<br>${N ? esc(N.deviceInfo()) : ''}</div>`;
  // In Bereiche zerlegen: erst die Übersicht, ein Tipp öffnet den Bereich
  const secs = h.split('<div class="sec-t">').slice(1).map(x => { const i = x.indexOf('</div>'); return {t: x.slice(0, i), body: x.slice(i + 6)}; });
  const cb2 = st.carBtList || [];
  const sum = {
    'Verbindung': (st.devName ? esc(st.devName) : 'Noch kein Adapter') + ' · Autostart ' + (cb2.length ? 'an' : 'aus') + (st.demo ? ' · Demo' : ''),
    'Android Auto': pgs + (pgs === 1 ? ' Seite' : ' Seiten') + ' · Leuchtband ' + (cfg.auto.band ? 'an' : 'aus') + ' · Seitenwechsel ' + (cfg.auto.standPage || cfg.auto.drivePage ? 'an' : 'aus'),
    'Schalten &amp; Messen': 'Schaltempfehlung ' + (cfg.shift.on ? 'ab ' + de(cfg.shift.rpm) + ' U/min' : 'aus') + ' · 0–100-Zeiten',
    'Aussehen': 'Akzentfarbe · Nachtfarbe ' + ({auto: 'automatisch', an: 'immer', aus: 'aus'})[cfg.night],
    'Fahrten &amp; Warnungen': 'Aufzeichnung ' + (cfg.autoTrip ? 'an' : 'aus') + ' · Warnungen ' + (cfg.alerts ? 'an' : 'aus'),
    'Berechtigungen': p.bt && p.loc && p.notif ? (p.bg ? 'Alles erlaubt' : 'Erlaubt · Standort nicht „Immer“') : 'Es fehlt noch etwas',
    'Updates': 'Version ' + VER + (U ? '' : ' · über Google Play'),
    'Info &amp; Hilfe': 'Neuigkeiten · Einführung · Diagnoseprotokoll · Datenschutz'
  };
  const cur = setCat == null ? null : secs[setCat];
  if (cur) h = '<button class="set-back" data-act="setBack">‹ Einstellungen</button><div class="page-t sub">' + cur.t + '</div>' + cur.body.replace(/^<div class="set/, '<div class="set first') + foot;
  else { setCat = null; h = secs.map((x, i) => `<button class="set cat" data-cat="${i}"><div class="l">${x.t}<small>${sum[x.t] || ''}</small></div><span class="chev">›</span></button>`).join('') + foot; }
  $('#settings').innerHTML = h;
  const ttl = $('#v-set > .page-t'); if (ttl) ttl.hidden = !!cur;
}
let setCat = null;
$('#settings').addEventListener('change', e => {
  const k = e.target.dataset.set; if (!k) return;
  const v = e.target.checked;
  if (k === 'demo') { if (st.s) N.disconnect(); N.setDemo(v); loadState(); toast(v ? 'Demo-Modus an' : 'Demo-Modus aus'); }
  else if (k in ui) { ui[k] = v; saveUi(); applyKeepOn(); }
  else if (k === 'aBand') { cfg.auto.band = v; saveCfg(); }
  else if (k === 'shiftOn') { cfg.shift.on = v; saveCfg(); }
  else { cfg[k] = v; saveCfg(); }
  renderSettings();
});
$('#settings').addEventListener('click', e => {
  const ct = e.target.closest('[data-cat]'); if (ct) { setCat = +ct.dataset.cat; renderSettings(); return window.scrollTo(0, 0); }
  const cd = e.target.closest('.chip, [data-ncol]');
  if (cd) {
    const d = cd.dataset;
    if (d.sp !== undefined) { cfg.auto.standPage = +d.sp; saveCfg(); return renderSettings(); }
    if (d.dp !== undefined) { cfg.auto.drivePage = +d.dp; saveCfg(); return renderSettings(); }
    if (d.ath) { cfg.auto.theme = d.ath; saveCfg(); return renderSettings(); }
    if (d.atap) { cfg.auto.tap = d.atap; saveCfg(); return renderSettings(); }
    if (d.srpm) { cfg.shift.rpm = +d.srpm; saveCfg(); return renderSettings(); }
    if (d.night) { cfg.night = d.night; saveCfg(); return renderSettings(); }
    if (d.ncol) { cfg.nightAccent = d.ncol; saveCfg(); return renderSettings(); }
  }
  const col = e.target.closest('[data-col]'); if (col) { cfg.accent = col.dataset.col; saveCfg(); return renderSettings(); }
  const b = e.target.closest('[data-act]'); if (!b) return;
  switch (b.dataset.act) {
    case 'dev': return pickDevice();
    case 'setBack': setCat = null; renderSettings(); return window.scrollTo(0, 0);
    case 'playUpd': return N.openUrl('https://play.google.com/store/apps/details?id=de.hitzler.motorwerk');
    case 'autoEdit': tgt = 'auto'; show('live'); renderGauges(); return openDash(0);
    case 'sprint': return sprintSheet();
    case 'carBt': return pickCarBt();
    case 'perm': return N && N.requestPerms();
    case 'bg': if (!perms().loc) { N.requestPerms(); return toast('Zuerst den normalen Standortzugriff erlauben'); } return openBg();
    case 'aa': return openSheet('MotorWerk im Auto', AA_HELP);
    case 'move': return U && openMove();
    case 'updCheck': return checkUpdate(true);
    case 'relaunch': return U && U.allowOverlay();
    case 'news': return openNews(NEWS.slice(0, 6), 'Neuigkeiten');
    case 'intro': return openNews(INTRO, 'Einführung');
    case 'diag': return N && N.diagShare();
    case 'fb': return openFeedback();
    case 'priv': return openSheet('Datenschutz', PRIVACY);
  }
});
const AA_HELP = !U ? '<ol class="how"><li>Android Auto › „Startbildschirm anpassen“ öffnen und MotorWerk anhaken.</li><li>Handy neu mit dem Auto verbinden.</li></ol><p>Fehlt MotorWerk in der Liste, muss die App einmal aus Google Play installiert werden. Android Auto zeigt sie nur dann.</p><p>Im Auto: Ein Tipp auf den Bildschirm oder auf den Pfeil wechselt die Seite, das Warndreieck zeigt die Fehlercodes. Welche Anzeigen erscheinen, legst du unter Live › Anzeigen bearbeiten fest.</p><p class="hint">MotorWerk meldet sich bei Android Auto als Navigations-App an, weil nur diese frei zeichnen dürfen.</p>' : '<p>Android Auto zeigt MotorWerk nur, wenn Android die App als „aus Google Play installiert“ führt. Der Schalter „Unbekannte Quellen“ in den Entwicklereinstellungen von Android Auto reicht für diese Art App nicht.</p><ol class="how"><li>Installiere MotorWerk mit einem Installer, der diese Markierung setzt (z. B. UnknownAuto zusammen mit Shizuku). Deine Daten bleiben dabei erhalten.</li><li>Android Auto › „Startbildschirm anpassen“ öffnen und MotorWerk anhaken.</li><li>Handy neu mit dem Auto verbinden.</li></ol><p><b>Updates:</b> Wähle im Update-Fenster „Nur herunterladen“ und installiere die Datei aus dem Ordner Downloads wieder mit demselben Installer. „Jetzt installieren“ würde die Markierung entfernen.</p><p>Im Auto: Ein Tipp auf den Bildschirm oder auf den Pfeil wechselt die Seite, das Warndreieck zeigt die Fehlercodes. Welche Anzeigen erscheinen, legst du unter Live › Anzeigen bearbeiten fest.</p><p class="hint">MotorWerk meldet sich bei Android Auto als Navigations-App an, weil nur diese frei zeichnen dürfen.</p>';
const PRIVACY = '<div class="ds"><h4>Kurz gesagt</h4><ul><li>Kein Konto, keine Werbung, kein Tracking.</li><li>Motordaten, Fehlercodes und Fahrten bleiben auf deinem Handy.</li></ul><h4>Was ins Internet geht</h4><ul>' + (U ? '<li>Update-Prüfung: eine Abfrage bei GitHub (' + UPD_REPO + ').</li><li>Umzug zu Google Play: Schickst du Chris deine Google-Adresse, trägt Chris sie in der Play Console als Tester ein. Verschickt wird sie nur, wenn du es selbst antippst.</li>' : '') + '<li>Kartenhintergrund einer Fahrt: Kartenkacheln für den Ausschnitt der Route, je nach gewähltem Stil von OpenStreetMap, OpenTopoMap oder Esri.</li><li>Feedback und CSV-Export nur, wenn du sie selbst über das Teilen-Menü verschickst.</li></ul><h4>Berechtigungen</h4><ul><li>Bluetooth: Verbindung zum Adapter.</li><li>Standort: Route der Fahrten, mit „Immer zulassen“ auch beim Autostart, wenn die App geschlossen ist.</li><li>Mitteilungen: Warnungen und Fehlercodes.</li>' + (U ? '<li>Über anderen Apps einblenden (optional): Neustart nach Updates.</li>' : '') + '</ul></div>';

/* ---------- Einführung & Neuigkeiten (Vollbild beim Öffnen) ---------- */
const ART = {
  logo: '<svg viewBox="0 0 120 120"><path d="M30.3 91.7A42 42 0 1 1 89.7 91.7" stroke-width="1.6"/><g class="float"><path d="M60 62L76.7 42" stroke-width="1.6"/><circle class="fa pulse" cx="76.7" cy="42" r="3.6"/></g></svg>',
  plug: '<svg viewBox="0 0 200 200"><path d="M52 70h96l-10 54H62z"/><path class="m" d="M72 88h8M92 88h8M112 88h8M82 106h8M102 106h8"/><path d="M100 124v26"/><g class="float"><path class="a wave" d="M84 44q16-14 32 0M74 32q26-22 52 0"/></g><circle class="fa pulse" cx="100" cy="158" r="5"/></svg>',
  gauges: '<svg viewBox="0 0 200 200"><path d="M35 92A30 30 0 1 1 77 92" /><path class="a" d="M35 92A30 30 0 0 1 56 41" stroke-width="2.2"/><path d="M123 92A30 30 0 1 1 165 92"/><path class="a" d="M123 92A30 30 0 1 1 172 62" stroke-width="2.2"/><path class="m" d="M30 132h60M110 132h60"/><path class="a" d="M30 132h34M110 132h18" stroke-width="2.2"/><path class="m" d="M44 158h32M124 158h32"/></svg>',
  car: '<svg viewBox="0 0 200 200"><rect x="24" y="52" width="152" height="88" rx="12"/><path class="m" d="M80 156h40M100 140v16"/><path d="M52 112A18 18 0 1 1 78 112"/><path class="a" d="M52 112A18 18 0 0 1 65 81" stroke-width="2"/><path d="M122 112A18 18 0 1 1 148 112"/><path class="a" d="M122 112A18 18 0 1 1 152 94" stroke-width="2"/><circle class="fa pulse" cx="38" cy="66" r="3"/></svg>',
  codes: '<svg viewBox="0 0 200 200"><path d="M100 40l66 114H34z"/><path class="a" d="M100 84v34" stroke-width="2.2"/><circle class="fa pulse" cx="100" cy="134" r="4"/><path class="m" d="M60 172h80"/></svg>',
  trip: '<svg viewBox="0 0 200 200"><path class="m" d="M40 150q30-60 60-40t60-60"/><g class="float"><path class="a" d="M40 150q30-60 60-40" stroke-width="2.2"/></g><circle class="ft" cx="40" cy="150" r="5"/><circle class="fa pulse" cx="160" cy="50" r="6"/><path class="m" d="M36 176h128"/></svg>',
  map: '<svg viewBox="0 0 200 200">' + [...Array(36)].map((_, i) => `<rect x="${44 + (i % 6) * 20}" y="${44 + Math.floor(i / 6) * 20}" width="11" height="11" rx="2.5" class="${[1, 2, 6, 7, 9, 13, 14, 15, 20, 22, 27, 28, 31].includes(i) ? 'fa' : 'fm'}${i === 14 ? ' pulse' : ''}"/>`).join('') + '</svg>',
  otto: '<svg viewBox="0 0 120 120"><g class="float"><path d="M30.3 91.7A42 42 0 1 1 89.7 91.7" stroke-width="2.2"/><circle class="fa pulse" cx="87" cy="29.8" r="4.5"/><path d="M40 58q6-8 12 0M68 58q6-8 12 0" stroke-width="1.8"/><path d="M49 72q11 10 22 0" stroke-width="1.8"/></g></svg>',
  feedback: '<svg viewBox="0 0 200 200"><path d="M46 52h108a14 14 0 0 1 14 14v52a14 14 0 0 1-14 14H96l-30 24v-24H46a14 14 0 0 1-14-14V66a14 14 0 0 1 14-14z"/><path class="m" d="M60 80h80M60 98h52"/><circle class="fa pulse" cx="150" cy="58" r="6"/></svg>'
};
const INTRO = [
  {art: 'logo', t: 'Willkommen bei MotorWerk', p: 'MotorWerk zeigt dir live, was dein Motor gerade tut – am Handy und auf dem Bildschirm von Android Auto. Dazu Fehlercodes, Fahrten und eine Karte aller Signale deines Autos.'},
  {art: 'plug', t: 'Adapter einstecken, fertig', p: 'Du brauchst einen Bluetooth-OBD-Adapter wie den OBDLink MX+. Einmal in den Bluetooth-Einstellungen koppeln, hier auswählen – danach verbindet sich MotorWerk von selbst.'},
  {art: 'gauges', t: 'Deine Anzeigen', p: 'Tempo, Drehzahl, Kühlmittel, Verbrauch, Bordspannung und viele mehr. Du bestimmst Auswahl, Reihenfolge, Stil und Farbe. Tipp auf eine Anzeige, um sie zu ändern.'},
  {art: 'car', t: 'Auf dem Autodisplay', p: 'Dieselben Anzeigen laufen in Android Auto. Ein Tipp wechselt die Seite. ' + (!U ? 'Fehlt die App im Auto, hilft die Anleitung in den Einstellungen.' : 'Damit Android Auto die App zeigt, muss sie auf besondere Weise installiert sein – die Anleitung steht in den Einstellungen.')},
  {art: 'codes', t: 'Fehlercodes mit Klartext', p: 'Gespeicherte und vorläufige Codes samt Bedeutung, Freeze-Frame und Bereitschaftsmonitoren. Beim Verbinden prüft MotorWerk selbst und meldet sich bei einem neuen Code.'},
  {art: 'trip', t: 'Jede Fahrt, von selbst', p: 'Läuft der Motor, wird aufgezeichnet: Route, Tempo, Drehzahl, Verbrauch, starkes Bremsen. Alles bleibt auf deinem Handy und lässt sich als CSV teilen.'},
  {art: 'map', t: 'Die Signalkarte', p: 'Der Scan testet alle genormten Signale einzeln. Jeder Punkt ist ein Signal: grün antwortet, grau nicht. Was antwortet, wird mit einem Tipp zur Anzeige.'},
  {art: 'otto', t: 'Das ist Otto', p: 'Otto zeigt dir, ob die Verbindung steht: wach und fröhlich, wenn Daten fließen, verschlafen ohne Adapter. Tipp ihn an für einen Hinweis.'},
  {art: 'feedback', t: 'Feedback & Updates', p: 'Unten in der Leiste: Feedback mit Vorauswahl und die Einstellungen. ' + (U ? 'Neue Versionen findet MotorWerk bei jedem Öffnen selbst.' : 'Neue Versionen kommen über Google Play.')}
];
const NEWS = [
  {v: '3.9', art: 'car', t: 'Kilometerstand, Strecke und Uhrzeit', p: 'Drei weitere Anzeigen stehen jetzt weit oben in der Liste: der Kilometerstand aus dem Auto, die Strecke der laufenden Fahrt und die Uhrzeit. Auf der Ziffern-Seite passen sie gut in die Felder rechts. Der Kilometerstand erscheint nur, wenn dein Auto ihn sendet.'},
  {v: '3.8', art: 'car', t: 'Digitalanzeige wie in den Achtzigern', p: 'Neue Seitenart „Ziffern“ für Android Auto: große Siebensegment-Ziffern mit schwach sichtbaren Leersegmenten, ein Blockband über die ganze Breite und vier Felder für weitere Werte. Dazu passt das neue Aussehen „Leuchtgrün“. Die Ziffern gibt es auch als einzelne Anzeige, am Handy und im Auto.'},
  {v: '3.7', art: 'car', t: 'Sieben neue Anzeigearten', p: 'Leuchtband, Fächer, Treppe, Punktkreis, Klammern, Füllstand und Laufskala: Jede Anzeige kann jetzt eine von 18 Formen haben, am Handy und in Android Auto. Alle passen sich dem gewählten Aussehen an, zum Beispiel Digital, Retro oder Neon. Bei der Auswahl siehst du jede Form gleich als kleines Live-Bild.'},
  {v: '3.6', art: 'car', t: 'Leuchtband mit großem Wert', p: 'Auf Quer-Seiten steht der Wert des Leuchtbands jetzt automatisch groß in der Mitte darunter, egal ob Tempo, Drehzahl oder eine andere Anzeige. Der eigene Platz dafür entfällt, dafür hat die Zeile unten jetzt fünf Plätze. Was bisher auf dem großen Platz lag, steht nun unten links. Aus der Liste kannst du Anzeigen jetzt auch schräg nach unten ziehen.'},
  {v: '3.5', art: 'car', t: 'Einfach hinein- und herausziehen', p: 'Im Dashboard ziehst du Anzeigen jetzt auch auf Quer-Seiten direkt auf den gewünschten Platz und tauschst sie durch Ziehen. Ist im Raster ein Feld belegt, macht die große Anzeige Platz, eine kleine wird ersetzt. Zum Löschen antippen und auf das Mülleimer-Symbol tippen, oder die Anzeige in den schwebenden Mülleimer oder zurück in die Liste ziehen.'},
  {v: '3.4', art: 'car', t: 'Anzeigen leichter ins Dashboard holen', p: 'Im Dashboard reagiert jetzt die ganze Zeile einer Anzeige, nicht mehr nur der kleine Griff links: antippen setzt sie auf die Seite, nach rechts ziehen legt sie auf ein bestimmtes Feld. Die Zeilen sind außerdem etwas höher.'},
  {v: '3.3', art: 'car', t: 'Neue Seitenart: Quer', p: 'Eine Seite kann jetzt ein einziges Instrument sein: oben ein schräges Leuchtband über die ganze Breite, darunter ein großer Wert und bis zu vier weitere in einer Zeile. Du stellst es im Dashboard rechts unter „Seitenart“ ein und wählst die sechs Werte selbst.'},
  {v: '3.3', art: 'car', t: 'Drei neue Stile: Digital, Retro, Neon', p: 'Für Android Auto gibt es drei weitere Aussehen. Digital zeigt alles einheitlich in kühlem Weiß auf Schwarz mit rotem Marker am Wert. Retro bringt rote Leuchtbalken und gelbe Ziffern. Neon färbt die Anzeigen von Violett über Pink nach Orange. Im Dashboard wählst du den Stil jetzt über „Stil“ oben aus einer Liste, sonst in den Einstellungen unter Android Auto.'},
  {v: '3.2', art: 'car', t: 'Stil im Dashboard wählbar', p: 'Im Dashboard stehen die drei Stile jetzt nebeneinander zum Antippen: Werk klar, Cockpit, Karten. Außerdem blendet das Dashboard die Systemleisten aus, damit oben und an den Seiten nichts mehr über den Knöpfen liegt.'},
  {v: '3.1', art: 'gauges', t: 'Signale wieder lesbar', p: 'Im Reiter Signale unter Fahrzeug überdeckte die Signalkarte alles andere. Das ist behoben: Karte, Erklärung und Liste stehen wieder untereinander.'},
  {v: '3.1', art: 'car', t: 'Leuchtband besser sichtbar', p: 'Das Leuchtband im Auto war bei niedrigen Drehzahlen kaum zu sehen. Jetzt sind auch die dunklen Lichter erkennbar, und das Band beginnt schon bei gut einem Drittel der Schaltdrehzahl. Für sparsames Fahren gibt es die Schaltdrehzahl 1.500.'},
  {v: '3.0', art: 'car', t: 'Dein Dashboard fürs Auto', p: 'Neu: ein Dashboard im Querformat, so breit wie das Autodisplay. Zieh Anzeigen aus der Liste ins Raster, schieb sie an ihren Platz und zieh sie größer oder kleiner – von einem Feld bis zur ganzen Seite. Live › Android Auto › Dashboard bearbeiten.'},
  {v: '3.0', art: 'gauges', t: 'Drei Aussehen', p: 'Werk klar, Cockpit mit Rundinstrumenten und Tiefe, oder Karten mit großen Zahlen. Umschalten im Dashboard oben oder in den Einstellungen unter Android Auto.'},
  {v: '3.0', art: 'car', t: 'Im Auto: Tippen und Wischen', p: 'Ein Tipp auf eine Anzeige zeigt sie groß, ein zweiter Tipp führt zurück. Geblättert wird per Wischen oder über den Pfeil oben. Wer lieber per Tipp blättert, stellt das in den Einstellungen um.'},
  {v: '2.2', art: 'car', t: 'Anordnen per Ziehen', p: 'Unter Live gibt es jetzt „Anordnen“: eine Liste aller Seiten und Anzeigen. Halte den Griff und zieh eine Anzeige oder eine ganze Seite an ihren Platz – oder tippe auf „Seite“ bzw. „Platz“ und wähle das Ziel direkt, zum Beispiel Seite 5 an Platz 1.'},
  {v: '2.1', art: 'gauges', t: 'Einstellungen aufgeräumt', p: 'Die Einstellungen sind jetzt in Bereiche gegliedert: Verbindung, Android Auto, Schalten & Messen, Aussehen, Fahrten & Warnungen, Berechtigungen, Updates, Info & Hilfe. Unter „Updates“ kommst du direkt zu MotorWerk im Play Store.'},
  {v: '2.1', art: 'gauges', t: 'Farbe nach Wert – auch im Auto', p: 'Temperaturen laufen jetzt von Blau (kalt) über Grün nach Rot (heiß), Drehzahl, Last und Ladedruck von Grün über Gelb nach Rot. Am Handy und in Android Auto gleich. Pro Anzeige änderbar: Anzeige antippen, „Farbe“.'},
  {v: '2.1', art: 'car', t: 'Seiten nach Maß', p: 'Jede Seite im Auto stellst du jetzt selbst zusammen: eine bis vier Anzeigen, eigene Aufteilung. Anzeigen lassen sich seitenweise vor- und zurückschieben, ganze Seiten tauschen den Platz, und dieselbe Anzeige darf auf mehreren Seiten stehen. Live › Android Auto.'},
  {v: '2.1', art: 'car', t: 'Drei neue Stile', p: 'Halbkreis, Säule (wie ein Thermometer) und Blöcke. Damit sind es elf Stile – für jede Anzeige einzeln wählbar.'},
  {v: '2.0', art: 'car', t: 'Android Auto: groß und nach deinem Geschmack', p: 'Im Auto stehen jetzt höchstens vier Anzeigen auf einer Seite – oder drei, zwei, eine einzige. Android Auto hat eine eigene Auswahl: Live › Android Auto. Mit „Fokus“ wird die erste Anzeige jeder Seite groß.'},
  {v: '2.0', art: 'gauges', t: 'Vier neue Stile', p: 'Tacho mit Skala und rotem Bereich, Segment, Ring und Verlauf – die Kurve der letzten 90 Sekunden. Tippe eine Anzeige an und wähle den Stil.'},
  {v: '2.0', art: 'trip', t: 'Leuchtband, 0–100 und Spitzenwerte', p: 'Ein Leuchtband zeigt, wann es Zeit zum Schalten ist. MotorWerk misst 0–100 km/h von selbst und merkt sich die höchsten Werte der Fahrt – als eigene Anzeigen wählbar. Dazu: Seitenwechsel im Stand und bei Fahrt, Nachtfarbe. Alles unter Einstellungen.'},
  {v: '1.9', art: 'trip', t: 'Dunkle Karte repariert', p: 'Auf der dunklen Karte deiner Fahrten stand „API KEY REQUIRED“, weil der Kartenanbieter CARTO jetzt einen Schlüssel verlangt. Die dunkle Karte kommt nun von OpenStreetMap.'},
  {v: '1.8', nur: 'direkt', art: 'car', t: 'MotorWerk zieht in den Play Store um', p: 'Das ist die letzte Version auf dem bisherigen Weg. Schick Chris deine Google-Adresse, dann bekommst du Updates künftig von selbst – und Android Auto zeigt MotorWerk ohne Umwege an.'},
  {v: '1.8', nur: 'play', art: 'car', t: 'Jetzt aus dem Play Store', p: 'Updates kommen ab jetzt von selbst über Google Play. Android Auto zeigt MotorWerk damit ohne Umweg an: einmal unter „Startbildschirm anpassen“ anhaken, fertig.'},
  {v: '1.7', art: 'trip', t: 'Neue Karte für deine Fahrten', p: 'Die Route liegt jetzt auf einer echten Karte zum Verschieben und Zoomen – dunkel, Standard, Gelände oder Satellit, auch im Vollbild. Tipp auf die Route oder fahre über den Verlauf: Karte und Diagramm zeigen dieselbe Stelle mit Tempo, Drehzahl und Uhrzeit.'},
  {v: '1.6', art: 'trip', t: 'Tankstopp trennt die Fahrt nicht mehr', p: 'Geht die Zündung aus, bleibt die Fahrt fünf Minuten offen. Fährst du in dieser Zeit weiter, läuft dieselbe Fahrt weiter – die Pause zählt nicht zur Fahrzeit. Danach endet die Messung still, ohne Fehlermeldung.'},
  {v: '1.5', art: 'plug', t: 'MotorWerk wartet auf die Zündung', p: 'Ist der Adapter erreichbar, das Auto aber noch aus, gibt MotorWerk nicht mehr nach wenigen Sekunden auf. Es bleibt bis zu zehn Minuten verbunden und legt los, sobald die Zündung an ist.'},
  {v: '1.4', art: 'gauges', t: 'Werte bleiben stehen und kommen schneller', p: 'Anzeigen, die reihum abgefragt werden, verschwinden nicht mehr zwischendurch. Die Abfrage der schnellen Werte ist deutlich flotter. Neu als Anzeige: aktueller Gang, Kraftstoffrate, Abgasmassenstrom und Motorreibmoment.'},
  {v: '1.3', art: 'codes', t: 'Protokoll merkt sich die letzte Sitzung', p: 'Das Diagnoseprotokoll enthält jetzt auch die letzte Sitzung mit Datenverkehr – selbst wenn die Verbindung danach abgebrochen ist. Bei Verbindungsproblemen stehen die genauen Bluetooth-Fehler drin, und MotorWerk probiert einen dritten Verbindungsweg.'},
  {v: '1.2', art: 'plug', t: 'Autostart mit mehreren Geräten', p: 'Unter Einstellungen › Autostart über Bluetooth kannst du jetzt mehrere Geräte wählen, etwa die Freisprechanlagen von zwei Autos. Verbindet sich das Handy mit einem davon, startet MotorWerk.'},
  {v: '1.2', art: 'trip', t: 'Fahrten zusammenlegen, aufteilen, teilen', p: 'Wurde eine Strecke in mehrere Abschnitte zerlegt? Unter Fahrten › „Fahrten zusammenlegen“ machst du wieder eine daraus. In der Fahrt selbst gibt es „Aufteilen“ und „Teilen“ – als Bild, Text oder CSV.'},
  {v: '1.2', art: 'gauges', t: 'Mehr Werte und ein Protokoll', p: 'MotorWerk fragt jetzt alle gewählten Signale direkt ab, statt sich auf die Liste eines einzelnen Steuergeräts zu verlassen. Fehlt trotzdem etwas: Einstellungen › Diagnoseprotokoll › Teilen.'},
  {v: '1.1', art: 'plug', t: 'Bluetooth LE und Adapter-Test', p: 'MotorWerk findet jetzt auch Adapter, die per Bluetooth LE verbunden werden. Der neue Adapter-Test zeigt in einer halben Minute, ob ein Adapter die Standardbefehle versteht. Unter Adapter wählen › LE-Adapter suchen.'},
  {v: '1.1', nur: 'direkt', art: 'car', t: 'Updates fürs Auto', p: 'Im Update-Fenster gibt es „Nur herunterladen“. So bleibt MotorWerk nach einem Update in Android Auto sichtbar. Die Anleitung in den Einstellungen erklärt den Weg.'},
  {v: '1.0', art: 'logo', t: 'MotorWerk ist da', p: 'Live-Anzeigen am Handy und in Android Auto, Fehlercodes mit Klartext, automatische Fahrten mit Route und die Signalkarte. Mit Demo-Modus zum Ausprobieren ohne Adapter.'}
].filter(n => !n.nur || n.nur === (U ? 'direkt' : 'play'));
const vNum = v => String(v || '0').split('.').reduce((a, x, i) => a + (+x || 0) / Math.pow(100, i), 0);
let newsIdx = 0, newsList = [];
function maybeShowNews() {
  const seen = LS.get('newsSeen', null);
  LS.set('newsSeen', VER);
  if (!seen) return openNews(INTRO, 'Willkommen · Version ' + VER, firstRunPerms);
  if (seen === VER) return;
  const list = NEWS.filter(n => vNum(n.v) > vNum(seen) && vNum(n.v) <= vNum(VER));
  if (list.length) openNews(list, 'Neu seit Version ' + seen);
}
let newsDone = null;
function openNews(list, kicker, done) {
  newsList = list; newsIdx = 0; newsDone = done || null;
  $('#newsKicker').textContent = kicker || 'Neuigkeiten';
  $('#newsTrack').innerHTML = list.map(n => `<div class="slide"><div class="art">${ART[n.art] || ''}</div><div class="tag">${n.v ? 'Version ' + n.v : 'MotorWerk'}</div><h3>${n.t}</h3><p>${n.p}</p></div>`).join('');
  $('#newsDots').innerHTML = list.map((_, i) => `<i class="${i ? '' : 'on'}"></i>`).join('');
  $('#news').hidden = false; $('#newsTrack').scrollLeft = 0; newsMark(0);
}
function newsMark(i) {
  newsIdx = i;
  $$('#newsDots i').forEach((d, k) => d.classList.toggle('on', k === i));
  $$('#newsTrack .slide').forEach((d, k) => d.classList.toggle('vis', k === i));
  $('#newsNext').textContent = i === newsList.length - 1 ? 'Los geht’s' : 'Weiter';
}
function closeNews() { $('#news').hidden = true; const f = newsDone; newsDone = null; if (f) f(); }
$('#newsTrack').addEventListener('scroll', e => { const t = e.target, i = Math.round(t.scrollLeft / t.clientWidth); if (i !== newsIdx) newsMark(i); });
$('#newsNext').addEventListener('click', () => {
  if (newsIdx >= newsList.length - 1) return closeNews();
  const t = $('#newsTrack'); t.scrollTo({left: (newsIdx + 1) * t.clientWidth, behavior: 'smooth'}); newsMark(newsIdx + 1);
});
$('#newsClose').addEventListener('click', closeNews);
/* Berechtigungen gesammelt einmalig beim ersten Start */
function firstRunPerms() { const p = perms(); if (N && (!p.bt || !p.loc || !p.notif)) N.requestPerms(); }
window.onPerms = () => { loadState(); renderHero(); renderSetup(); if (view === 'set') renderSettings(); };

/* ---------- Feedback ---------- */
const FB = {
  type: ['Lob', 'Fehler', 'Idee / Wunsch', 'Frage'],
  area: ['Verbindung', 'Live-Anzeigen', 'Android Auto', 'Fehlercodes', 'Fahrten', 'Signalkarte', 'Otto', 'Updates', 'Design', 'Sonstiges'],
  quick: ['Adapter verbindet nicht', 'Werte bleiben leer', 'LE-Adapter wird nicht gefunden', 'Verbindung bricht ab', 'Werte fehlen oder stimmen nicht', 'Android Auto zeigt die App nicht', 'Anzeige im Auto ruckelt', 'Fahrt wurde nicht aufgezeichnet', 'Route fehlt', 'Fehlercode ohne Beschreibung', 'Update klappt nicht', 'Gefällt mir sehr']
};
const fbSel = {type: 'Lob', area: new Set(), quick: new Set(), rate: 0};
function fbRender() {
  $('#fbType').innerHTML = FB.type.map(t => `<button class="chip ${fbSel.type === t ? 'on' : ''}" data-fbt="${t}">${t}</button>`).join('');
  $('#fbArea').innerHTML = FB.area.map(t => `<button class="chip ${fbSel.area.has(t) ? 'on' : ''}" data-fba="${t}">${t}</button>`).join('');
  $('#fbQuick').innerHTML = FB.quick.map(t => `<button class="chip ${fbSel.quick.has(t) ? 'on' : ''}" data-fbq="${t}">${t}</button>`).join('');
  const words = ['', 'geht so', 'okay', 'gut', 'sehr gut', 'großartig'];
  $('#fbRate').innerHTML = [1, 2, 3, 4, 5].map(i => `<button class="${i <= fbSel.rate ? 'on' : ''}" data-fbr="${i}" aria-label="${i} von 5"></button>`).join('') + `<span>${fbSel.rate ? fbSel.rate + ' / 5 · ' + words[fbSel.rate] : 'antippen'}</span>`;
}
const devInfo = () => { try { return N ? N.deviceInfo() : navigator.userAgent; } catch (e) { return ''; } };
function openFeedback() { fbRender(); $('#fbDevInfo').textContent = 'MotorWerk ' + VER + ' · ' + devInfo(); $('#fb').hidden = false; }
function closeFeedback() { $('#fb').hidden = true; }
function fbCompose() {
  const L = ['MotorWerk ' + VER + ' – Feedback', '', 'Art: ' + fbSel.type];
  if (fbSel.area.size) L.push('Bereich: ' + [...fbSel.area].join(', '));
  if (fbSel.rate) L.push('Bewertung: ' + '●'.repeat(fbSel.rate) + '○'.repeat(5 - fbSel.rate) + ' (' + fbSel.rate + '/5)');
  if (fbSel.quick.size) L.push('', ...[...fbSel.quick].map(q => '• ' + q));
  const txt = $('#fbText').value.trim(); if (txt) L.push('', txt);
  if ($('#fbDev').checked) {
    loadState();
    L.push('', '—', 'App: MotorWerk ' + VER, 'Gerät: ' + devInfo(),
      'Adapter: ' + (st.demo ? 'Demo' : (st.devName || '–')) + (st.adapter ? ' (' + st.adapter + ')' : ''),
      'Status: ' + ['getrennt', 'verbindet', 'verbunden', 'Fehler'][st.s || 0] + (st.msg ? ' · ' + st.msg : '') + (st.proto ? ' · ' + st.proto : '') + ' · ' + (st.nsup || 0) + ' Signale');
  }
  return L.join('\n');
}
$('#fb').addEventListener('click', e => {
  if (e.target.id === 'fb') return closeFeedback();
  const b = e.target.closest('[data-fbt],[data-fba],[data-fbq],[data-fbr]'); if (!b) return;
  if (b.dataset.fbt) fbSel.type = b.dataset.fbt;
  const tog = (set, v) => set.has(v) ? set.delete(v) : set.add(v);
  if (b.dataset.fba) tog(fbSel.area, b.dataset.fba);
  if (b.dataset.fbq) tog(fbSel.quick, b.dataset.fbq);
  if (b.dataset.fbr) fbSel.rate = +b.dataset.fbr === fbSel.rate ? 0 : +b.dataset.fbr;
  fbRender();
});
$('#fbClose').addEventListener('click', closeFeedback);
$('#fbSend').addEventListener('click', () => {
  const text = fbCompose();
  if (N) N.share('MotorWerk ' + VER + ' – Feedback', text);
  closeFeedback(); $('#fbText').value = ''; fbSel.area.clear(); fbSel.quick.clear(); fbSel.rate = 0;
});

/* ---------- Selbst-Update über den Repo-Kanal (latest.json) ---------- */
let updInfo = null, sessionSkip = '';
async function checkUpdate(manual) {
  if (!U || (!manual && !ui.autoUpdate)) return;
  if (!$('#upd').hidden) return;
  try {
    const res = await fetch('https://raw.githubusercontent.com/' + UPD_REPO + '/main/latest.json?t=' + Date.now(), {cache: 'no-store'});
    if (!res.ok) throw new Error('HTTP ' + res.status);
    const r = await res.json();
    const cur = +VER.split('.')[0] * 1000 + (+VER.split('.')[1] || 0);
    LS.set('updLast', 'Zuletzt geprüft: ' + new Date().toLocaleString('de-DE', {day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit'}) + ' · neueste Version ' + (r.version || '–'));
    if (view === 'set') renderSettings();
    if (!r.version || !r.url || !(+r.versionCode > cur)) { if (manual) toast('MotorWerk ist aktuell'); return; }
    if (!manual && sessionSkip === r.version) return;
    updInfo = {tag: r.version, url: r.url, size: +r.size || 0, sha: r.sha256 || '', notes: r.notes || '', date: r.date};
    openUpd();
  } catch (e) { if (manual) toast('Update-Suche fehlgeschlagen'); }
}
function openUpd() {
  const u = updInfo; if (!u) return;
  $('#updTitle').textContent = 'Update auf ' + u.tag + ' verfügbar';
  $('#updSub').textContent = 'Installiert: ' + VER + (u.size ? ' · ' + (u.size / 1048576).toFixed(2).replace('.', ',') + ' MB' : '') + (u.date ? ' · ' + new Date(u.date).toLocaleDateString('de-DE') : '');
  $('#updNotes').textContent = String(u.notes).replace(/[#*`]/g, '').trim() || 'Neue Version von MotorWerk.';
  $('#updBar').hidden = true; $('#updState').textContent = ''; $('#updGo').disabled = false; $('#updDl').disabled = false; $('#updGo').textContent = 'Jetzt installieren';
  $('#updRelaunch').hidden = !U || U.canOverlay();
  $('#upd').hidden = false;
}
function closeUpd() { $('#upd').hidden = true; if (updInfo) sessionSkip = updInfo.tag; }
$('#updClose').addEventListener('click', closeUpd);
$('#relaunchAllow').addEventListener('click', () => U && U.allowOverlay());
$('#updGo').addEventListener('click', () => {
  if (!updInfo || !U) return;
  if (!U.canInstall()) {
    LS.set('pendingUpd', Object.assign({at: Date.now()}, updInfo));
    $('#updState').textContent = 'Erlaube MotorWerk einmalig „Unbekannte Apps installieren“. Danach geht es automatisch weiter.';
    return U.allowInstall();
  }
  $('#updGo').disabled = true; $('#updGo').textContent = 'Lade herunter …';
  $('#updBar').hidden = false; $('#updFill').style.width = '0';
  U.installUpdate(updInfo.url, updInfo.size, updInfo.sha);
});
window.onUpdProgress = pc => {
  if (pc > 100) { $('#updFill').style.width = '100%'; $('#updGo').textContent = 'Installation läuft …'; $('#updState').textContent = 'Android fragt gleich nach der Bestätigung. Danach startet MotorWerk neu.'; return; }
  $('#updFill').style.width = pc + '%'; $('#updState').textContent = pc + ' %';
};
$('#updDl').addEventListener('click', () => {
  if (!updInfo || !U) return;
  $('#updGo').disabled = true; $('#updDl').disabled = true;
  $('#updBar').hidden = false; $('#updFill').style.width = '0';
  U.downloadUpdate(updInfo.url, updInfo.size, updInfo.sha, 'motorwerk-' + updInfo.tag + '-release.apk');
});
window.onUpdSaved = name => { $('#updGo').disabled = false; $('#updDl').disabled = false; $('#updFill').style.width = '100%'; $('#updState').textContent = 'Gespeichert unter Downloads: ' + name + '. Jetzt mit deinem Installer einspielen.'; };
window.onUpdError = m => { $('#updDl').disabled = false; $('#updGo').disabled = false; $('#updGo').textContent = 'Erneut versuchen'; $('#updState').textContent = 'Fehler: ' + m; };
function resumePendingUpdate() {
  const p = LS.get('pendingUpd', null); if (!p) return false;
  LS.set('pendingUpd', null);
  if (Date.now() - p.at > 10 * 60000 || !U || !U.canInstall()) return false;
  updInfo = p; openUpd(); setTimeout(() => $('#updGo').click(), 400); return true;
}

/* ---------- Standort im Hintergrund: Hinweis vor der Android-Abfrage (von Google Play verlangt) ---------- */
function openBg() {
  openSheet('Standort im Hintergrund', '<p>MotorWerk erfasst deinen <b>Standort</b>, um die <b>Route deiner Fahrten aufzuzeichnen, auch wenn die App geschlossen ist oder nicht benutzt wird</b>.</p>'
    + '<p>So startet die Aufzeichnung von selbst, sobald sich dein Handy mit dem Auto verbindet. Sie endet nach der Fahrt. Solange sie läuft, steht ein Hinweis in der Statusleiste.</p>'
    + '<p>Gespeichert wird die Route nur auf deinem Handy. Wähle auf der nächsten Seite „Immer zulassen“.</p>'
    + '<button class="btn solid wide" data-bg="ja">Weiter</button><button class="btn wide" data-bg="nein">Nein danke</button>');
}
/* Einmal von selbst, sobald der normale Standortzugriff erlaubt ist. Danach unter Einstellungen › Berechtigungen. */
function maybeBg() {
  if (U || !N || LS.get('bgAsked', false) || !cfg.autoTrip || $('#splash') || ['#news', '#upd', '#sheet', '#fb', '#tripView'].some(i => !$(i).hidden)) return;
  const p = perms(); if (!p.loc || p.bg) return;
  LS.set('bgAsked', true); openBg();
}
$('#sheet').addEventListener('click', e => {
  const b = e.target.closest('[data-bg]'); if (!b) return;
  closeSheet(); if (b.dataset.bg === 'ja') N.requestBgLocation();
});
setInterval(() => { if (!document.hidden) maybeBg(); }, 1500);

/* ---------- Umzug zu Google Play (nur Direkt-Fassung) ---------- */
const MOVE_TEXT = 'Hallo Chris,\n\nbitte schalte mich für MotorWerk im Play Store frei.\n\nMeine Google-E-Mail-Adresse (die aus dem Play Store): ';
function openMove() {
  const sent = U.moveSent();
  openSheet('MotorWerk zieht um', '<p>Neue Versionen gibt es ab jetzt nur noch über Google Play. Diese hier ist die letzte auf dem bisherigen Weg. Android Auto zeigt MotorWerk danach ohne Umwege an.</p>'
    + '<p><b>1 · Adresse schicken</b><br>Schick Chris bitte möglichst bald die E-Mail-Adresse, mit der du im Play Store angemeldet bist. Ohne sie bekommst du keine Updates mehr.</p>'
    + '<button class="btn solid wide" data-mv="send">Adresse an Chris schicken</button>'
    + row('Adresse geschickt', sent ? 'MotorWerk erinnert dich nicht mehr daran.' : 'Bis dahin erinnert dich MotorWerk alle zwei Tage.', '<label class="sw"><input type="checkbox" id="moveSent" ' + (sent ? 'checked' : '') + '><span></span></label>')
    + '<p><b>2 · Im Play Store installieren</b><br>Sobald Chris dich freigeschaltet hat: Link öffnen, Einladung annehmen und installieren. Bitte diese App vorher nicht löschen, dann bleiben deine Fahrten und Einstellungen erhalten.</p>'
    + '<button class="btn wide" data-mv="play">Link zum Play Store öffnen</button>');
}
/* Einmal je Start, bis die Adresse geschickt ist. Wartet, bis Neuigkeiten und andere Fenster zu sind. */
let moveShown = false;
function maybeMove() {
  if (!U || moveShown || U.moveSent() || $('#splash') || ['#news', '#upd', '#sheet', '#fb', '#tripView'].some(i => !$(i).hidden)) return;
  moveShown = true; openMove();
}
$('#sheet').addEventListener('click', e => {
  const b = e.target.closest('[data-mv]'); if (!b) return;
  if (b.dataset.mv === 'send') N.share('MotorWerk: Einladung für den Play Store', MOVE_TEXT);
  else N.openUrl(U.playLink());
});
$('#sheet').addEventListener('change', e => { if (e.target.id === 'moveSent') { U.setMoveSent(e.target.checked); openMove(); } });
setInterval(() => { if (!document.hidden) maybeMove(); }, 1500);

/* ---------- Laufende Aktualisierung ---------- */
function applyKeepOn() { N && N.keepOn(!!(ui.keepOn && view === 'live' && st.s === 2 && !document.hidden)); }
let lastAlertT = Date.now();
function tickState() {
  const prev = st.s, hadTrip = !!st.trip;
  loadState();
  if (st.s !== prev) {
    if (st.s === 2) { loadCat(); $('#bubble').textContent = ''; }
    if (st.s === 3 && prev !== 3) toast(st.msg || 'Keine Verbindung');
    renderSetup(); applyKeepOn();
    if (view === 'car') renderCar();
    if (view === 'set') renderSettings();
  }
  renderHero();
  if (st.alertT > lastAlertT) { lastAlertT = st.alertT; toast(st.alert); $('#bubble').textContent = st.alert; }
  if (view === 'trips' && (st.trip || hadTrip)) renderTrips();
  if (view === 'car' && carTab === 'sig') { const sc = J(() => N.scan(), {}); if (sc.run || scanWasRunning) renderSig(); scanWasRunning = !!sc.run; }
  if (view === 'car' && carTab === 'codes') { const d = J(() => N.dtc(), {}); if (d.time !== lastDtcT || d.busy !== lastDtcBusy) { lastDtcT = d.time; lastDtcBusy = d.busy; renderCodes(); } }
}
let scanWasRunning = false, lastDtcT = 0, lastDtcBusy = false;
function tickLive() {
  if (document.hidden || view !== 'live') return;
  live = st.s === 2 ? J(() => N.live(), {}) : {};
  if (Date.now() - histAt >= 1000) { histAt = Date.now(); for (const k in live) { const a = hist[k] || (hist[k] = []); a.push(live[k]); if (a.length > 90) a.shift(); } if (st.s !== 2) for (const k in hist) delete hist[k]; }
  updateGauges();
}
setInterval(() => { if (!document.hidden) tickState(); }, 1000);
setInterval(tickLive, 250);

/* ---------- Zurück-Taste ---------- */
window.onBack = () => {
  for (const id of ['#upd', '#fb', '#sheet', '#news', '#tripView']) if (!$(id).hidden) {
    if (id === '#upd') closeUpd(); else if (id === '#news') closeNews();
    else if (id === '#tripView') { const w = $('#mapWrap'); if (w && w.classList.contains('full')) mapFull(false); else closeTrip(); }
    else $(id).hidden = true;
    return true;
  }
  if (dashOpen && $('#sheet').hidden) { closeDash(); return true; }
  if (view === 'set' && setCat != null) { setCat = null; renderSettings(); return true; }
  if (view !== 'live') { show('live'); return true; }
  return false;
};
window.onResume = () => {
  sessionSkip = '';
  tickState(); renderSetup();
  if (view === 'set') renderSettings();
  if (view === 'trips') renderTrips();
  setTimeout(() => { if (!resumePendingUpdate()) checkUpdate(false); }, 800);
};

/* ---------- Start ---------- */
applyColors(); setInterval(applyColors, 60000);
loadCat(); loadState(); renderHero(); renderSetup(); renderGauges();
(() => {
  const sp = $('#splash'); if (!sp) return;
  const hide = () => { if (sp.classList.contains('out')) return; sp.classList.add('out'); setTimeout(() => { sp.remove(); maybeShowNews(); }, 300); };
  setTimeout(hide, 1250);
  sp.addEventListener('click', hide, {once: true});
})();
setTimeout(() => { if (N && ui.autoConnect && st.s === 0 && !firstRun && (st.demo || (st.dev && perms().bt))) connect(); }, 1700);
setTimeout(() => { if (!resumePendingUpdate()) checkUpdate(false); }, 2600);
setTimeout(() => { try { const v = U ? U.updatedTo() : ''; if (v) toast('MotorWerk ' + v + ' ist installiert'); } catch (e) {} }, 2300);
