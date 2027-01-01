package de.hitzler.motorwerk.car;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import de.hitzler.motorwerk.Drive;
import de.hitzler.motorwerk.Hub;
import de.hitzler.motorwerk.Prefs;
import de.hitzler.motorwerk.obd.Pid;
import de.hitzler.motorwerk.obd.Pids;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Zeichnet die Anzeigen für Android Auto direkt auf die Fläche des Autodisplays. */
public final class GaugeRenderer {
    private static final int BG = Color.BLACK, RED = 0xffe5674f, OK = 0xff7cc08a;
    private int TX = Color.WHITE, TX2 = 0xffc9c9c9, MU = 0xff7d7d7d, LINE = 0xff2c2c2c, DIM = 0xff1c1c1c;
    private static final float START = 135f, SWEEP = 270f;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface reg = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final RectF oval = new RectF();

    public static int pages(JSONObject cfg) {
        return Math.max(1, Prefs.autoPages(cfg).size());
    }

    private static int accent(JSONObject cfg, boolean night) {
        try { return Color.parseColor(night ? cfg.optString("nightAccent", "#c8442f") : cfg.optString("accent", "#e8b04b")); }
        catch (Exception e) { return night ? 0xffc8442f : 0xffe8b04b; }
    }

    public void draw(Canvas c, int w, int h, Rect area, float dp, JSONObject cfg, int page) { draw(c, w, h, area, dp, cfg, page, false); }

    /**
     * @param area sichtbarer Bereich (ohne Leisten des Autos); null = ganze Fläche
     * @param dp   Pixel pro dp
     */
    public void draw(Canvas c, int w, int h, Rect area, float dp, JSONObject cfg, int page, boolean night) {
        // Nachts gedämpft: kein reines Weiß, eigene Akzentfarbe
        TX = night ? 0xffb4b4b4 : Color.WHITE; TX2 = night ? 0xff8c8c8c : 0xffc9c9c9; MU = night ? 0xff626262 : 0xff7d7d7d;
        LINE = night ? 0xff262626 : 0xff2c2c2c; DIM = night ? 0xff181818 : 0xff1c1c1c;
        nightNow = night;
        c.drawColor(BG);
        Rect a = area == null || area.width() < 50 || area.height() < 50 ? new Rect(0, 0, w, h) : area;
        float pad = 6 * dp;
        float left = a.left + pad, top = a.top + pad, right = a.right - pad, bottom = a.bottom - pad;
        int acc = accent(cfg, night);
        long now = System.currentTimeMillis();
        boolean on = Hub.state == Hub.CONNECTED;

        if (!on) {
            drawIdle(c, left, top, right, bottom, dp, acc);
            return;
        }
        // Warnung als Zeile oben; sonst gehört die ganze Fläche den Anzeigen
        if (now - Hub.lastAlertTime < 9000 && !Hub.lastAlert.isEmpty()) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Hub.lastAlertInfo ? acc : RED);
            c.drawCircle(left + 8 * dp, top + 14 * dp, 4 * dp, p);
            p.setTypeface(med);
            p.setTextSize(17 * dp);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(ellip(Hub.lastAlert, right - left - 170 * dp), left + 20 * dp, top + 20 * dp, p);
            top += 32 * dp;
        } else if (Prefs.autoBand(cfg)) {
            band(c, left, top, right - 176 * dp, dp, acc, Prefs.shiftRpm(cfg), Prefs.shiftOn(cfg));
            top += 30 * dp;
        }
        List<Prefs.Page> pgs = Prefs.autoPages(cfg);
        if (pgs.isEmpty()) {
            center(c, "Keine Anzeigen gewählt", "In MotorWerk am Handy unter Live › Android Auto", left, top, right, bottom, dp);
            return;
        }
        int pages = pgs.size();
        if (pages > 1) {
            // Seitenpunkte unten mittig – oben rechts liegt die Aktionsleiste von Android Auto
            float px = (left + right) / 2 - (pages - 1) * 7 * dp;
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < pages; i++) {
                p.setColor(i == page % pages ? TX : LINE);
                c.drawCircle(px + i * 14 * dp, bottom - 3 * dp, 3.2f * dp, p);
            }
            bottom -= 12 * dp;
        }
        if (Hub.demo) {
            p.setStyle(Paint.Style.FILL); p.setTypeface(reg); p.setTextSize(12 * dp); p.setTextAlign(Paint.Align.LEFT); p.setColor(MU);
            c.drawText("Demo", left + 2 * dp, a.bottom - pad - 1 * dp, p);
        }
        Prefs.Page pg = pgs.get(page % pages);
        List<Prefs.Tile> tiles = pg.tiles;
        String theme = Prefs.autoTheme(cfg);
        setTheme(theme, night);
        float aw = right - left, ah = bottom - top;
        // Geometrie merken, damit ein Tipp der Anzeige darunter zugeordnet werden kann
        gl = left; gt = top; gw = aw / Prefs.COLS; gh = ah / Prefs.ROWS; lastTiles = tiles;
        if (("mitte".equals(pg.layout) && tiles.size() >= 2) || (("quer".equals(pg.layout) || "lcd".equals(pg.layout)) && !tiles.isEmpty())) {
            // ganze Seite als ein Instrument
            lastTiles = null; zoom = -1;
            if ("lcd".equals(pg.layout)) pageLcd(c, tiles, left, top, aw, ah, dp, acc, Prefs.shiftRpm(cfg));
            else if ("mitte".equals(pg.layout)) pageMitte(c, tiles, left, top, aw, ah, dp, acc, Prefs.shiftRpm(cfg));
            else pageQuer(c, tiles, left, top, aw, ah, dp, acc, Prefs.shiftRpm(cfg));
            return;
        }
        if (zoom >= tiles.size()) zoom = -1;
        if (zoom >= 0) {
            // eine Anzeige groß, die anderen ruhen
            plate(c, theme, tiles.get(zoom), left, top, aw, ah, dp);
            tile(c, tiles.get(zoom), left, top, aw, ah, dp, acc);
            return;
        }
        for (Prefs.Tile t : tiles) {
            float x = left + t.x * gw, y = top + t.y * gh, tw = t.w * gw, th = t.h * gh;
            plate(c, theme, t, x, y, tw, th, dp);
            tile(c, t, x, y, tw, th, dp, acc);
        }
    }

    // ---------------------------------------------------------------- Ganze Seite
    private double val(Prefs.Tile t) { return Hub.get(t.id, Hub.fresh(t.id)); }
    private double frac(Pid pid, double v) { return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, (v - pid.min) / (pid.max - pid.min))); }
    private String md(Prefs.Tile t, Pid pid) { return uni != 0 ? "akzent" : force != null ? force : mode(t, pid); }
    private boolean warn(Pid pid, double v) { return !Double.isNaN(v) && ((!Double.isNaN(pid.warnHi) && v > pid.warnHi) || (!Double.isNaN(pid.warnLo) && v < pid.warnLo)); }

    /** Nebenwert: Name, große Zahl, Einheit und ein feiner Balken. */
    private void side(Canvas c, Prefs.Tile t, float cx, float cy, float w, float size, float dp, int acc) {
        Pid pid = Pids.get(t.id); double v = val(t); boolean wr = warn(pid, v);
        text(c, pid.kurz, cx, cy - size * 0.78f, Math.max(13 * dp, size * 0.26f), med, TX2);
        text(c, fmt(pid, v), cx, cy + size * 0.22f, size, valTf, wr ? RED : Double.isNaN(v) ? MU : TX);
        text(c, pid.unit, cx, cy + size * 0.58f, Math.max(12 * dp, size * 0.22f), reg, MU);
        float by = cy + size * 0.84f, sw = Math.max(4 * dp, size * 0.07f);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(sw); p.setColor(DIM);
        c.drawLine(cx - w / 2, by, cx + w / 2, by, p);
        double f = frac(pid, v);
        if (f > 0.005) {
            if (wr) { p.setColor(RED); c.drawLine(cx - w / 2, by, cx - w / 2 + w * (float) f, by, p); }
            else barTone(c, cx - w / 2, by, cx + w / 2, by, sw, f, md(t, pid), pid, uni != 0 ? uni : acc);
        }
    }

    /** Mitte: erster Wert groß im Kreis, zweiter als breiter Bogen darum, bis zu vier Nebenwerte an den Seiten. */
    private void pageMitte(Canvas c, List<Prefs.Tile> tiles, float l, float t, float w, float h, float dp, int acc, double shiftRpm) {
        int a = uni != 0 ? uni : acc;
        float cx = l + w / 2, cy = t + h * 0.53f, rad = Math.min(h * 0.44f, w * 0.25f), sw = rad * 0.13f;
        Prefs.Tile t0 = tiles.get(0), t1 = tiles.get(1);
        Pid p0 = Pids.get(t0.id), p1 = Pids.get(t1.id);
        double v0 = val(t0), v1 = val(t1), f1 = frac(p1, v1);
        // Bogen
        oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw); p.setColor(DIM);
        c.drawArc(oval, START, SWEEP, false, p);
        boolean k = p1.max >= 2000; double step = niceStep((p1.max - p1.min) / 7.0);
        for (double tv = Math.ceil(p1.min / step - 1e-9) * step; tv <= p1.max + 1e-9; tv += step) {
            double deg = START + SWEEP * (tv - p1.min) / (p1.max - p1.min);
            float lr = rad - sw * 1.55f;
            text(c, num(k ? tv / 1000 : tv), ax(cx, lr, deg), ay(cy, lr, deg) + rad * 0.035f, rad * 0.1f, reg, TX2);
        }
        if (f1 > 0.004) {
            if (warn(p1, v1)) { p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw); p.setColor(RED); c.drawArc(oval, START, SWEEP * (float) f1, false, p); }
            else arcTone(c, cx, cy, rad, sw, START, SWEEP, f1, md(t1, p1), p1, a, false);
        }
        // Schaltpunkt als kleine Marke außen (nur bei der Drehzahl)
        if ("0C".equals(t1.id) && shiftRpm > p1.min && shiftRpm < p1.max) {
            double deg = START + SWEEP * (shiftRpm - p1.min) / (p1.max - p1.min);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(3 * dp); p.setColor(TX);
            c.drawLine(ax(cx, rad + sw * 0.7f, deg), ay(cy, rad + sw * 0.7f, deg), ax(cx, rad + sw * 1.25f, deg), ay(cy, rad + sw * 1.25f, deg), p);
        }
        // innerer Kreis mit dem Hauptwert
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(LINE);
        c.drawCircle(cx, cy, rad * 0.6f, p);
        String s0 = fmt(p0, v0);
        text(c, s0, cx, cy + rad * 0.14f, rad * (s0.length() >= 4 ? 0.36f : 0.5f), valTf, warn(p0, v0) ? RED : Double.isNaN(v0) ? MU : TX);
        text(c, p0.unit, cx, cy + rad * 0.34f, rad * 0.1f, reg, MU);
        text(c, fmt(p1, v1) + " " + p1.unit, cx, cy + rad * 0.86f, rad * 0.13f, med, TX2);
        // Nebenwerte
        float colW = (w / 2 - rad * 1.3f), size = Math.min(h * 0.15f, colW * 0.3f);
        for (int i = 2; i < Math.min(6, tiles.size()); i++) {
            boolean leftSide = i % 2 == 0; boolean up = i < 4;
            float sx = leftSide ? l + colW / 2 : l + w - colW / 2;
            side(c, tiles.get(i), sx, t + h * (up ? 0.27f : 0.72f), colW * 0.62f, size, dp, acc);
        }
        // feine Linien vom Instrument zu den Seiten
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(1.2f * dp); p.setColor(LINE);
        c.drawLine(l + colW * 0.12f, t + h * 0.5f, l + colW * 0.88f, t + h * 0.5f, p);
        c.drawLine(l + w - colW * 0.88f, t + h * 0.5f, l + w - colW * 0.12f, t + h * 0.5f, p);
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    // ---------------------------------------------------------------- Siebensegment-Ziffern
    /** Segmente a b c d e f g als Bits 0 bis 6. */
    private static int segBits(char ch) {
        switch (ch) {
            case '0': return 0x3f; case '1': return 0x06; case '2': return 0x5b; case '3': return 0x4f; case '4': return 0x66;
            case '5': return 0x6d; case '6': return 0x7d; case '7': return 0x07; case '8': return 0x7f; case '9': return 0x6f;
            case '-': case '–': return 0x40; default: return 0;
        }
    }
    /** So viele Ziffernfelder braucht der Wertebereich (Komma zählt nicht). */
    static int segCells(Pid pid, String v) {
        int a = digitsOf(fmt(pid, pid.max)).length(), b = digitsOf(fmt(pid, pid.min)).length();
        return Math.max(Math.max(a, b), digitsOf(v).length());
    }
    private static String digitsOf(String v) { return v.replace(",", "").replace(":", ""); }
    /** Breite im Verhältnis zur Höhe. */
    static float segRatio(int cells) { return cells * 0.68f - 0.18f + 0.1f; }

    /** Ziffern mit Leersegmenten: rechtsbündig in cells Feldern, x = linke Kante. */
    private void seg(Canvas c, String v, int cells, float x, float top, float hh, int on, int ghost) {
        float dw = hh * 0.5f, pitch = hh * 0.68f, th = hh * 0.115f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(th);
        String dig = digitsOf(v); int comma = v.indexOf(','), colon = v.indexOf(':');
        int lead = cells - dig.length();
        for (int i = 0; i < cells; i++) {
            int bits = i < lead ? 0 : segBits(dig.charAt(i - lead));
            float dx = x + i * pitch;
            for (int k = 0; k < 7; k++) { p.setColor((bits >> k & 1) == 1 ? on : ghost); segLine(c, k, dx, top, dw, hh, th); }
            if (colon > 0 && i - lead == colon - 1) for (int k = 0; k < 2; k++) {
                float cy = top + hh * (k == 0 ? 0.32f : 0.68f), cx = dx + dw + hh * 0.032f + (top + hh - cy) * 0.1f; p.setColor(on); c.drawLine(cx, cy, cx + th, cy, p);
            }
            if (comma > 0 && i - lead == comma - 1) { p.setColor(on); float cy = top + hh - th / 2, cx = dx + dw + hh * 0.035f; c.drawLine(cx, cy, cx + th, cy, p); }
        }
        p.setStrokeCap(Paint.Cap.ROUND);
    }
    private void segLine(Canvas c, int k, float x, float top, float dw, float hh, float th) {
        float g = th * 0.62f, l = x + th / 2, r = x + dw - th / 2, t = top + th / 2, b = top + hh - th / 2, m = top + hh / 2;
        float x0, y0, x1, y1;
        switch (k) {
            case 0: x0 = l + g; x1 = r - g; y0 = y1 = t; break;
            case 1: x0 = x1 = r; y0 = t + g * 0.4f; y1 = m - g * 0.5f; break;
            case 2: x0 = x1 = r; y0 = m + g * 0.5f; y1 = b - g * 0.4f; break;
            case 3: x0 = l + g; x1 = r - g; y0 = y1 = b; break;
            case 4: x0 = x1 = l; y0 = m + g * 0.5f; y1 = b - g * 0.4f; break;
            case 5: x0 = x1 = l; y0 = t + g * 0.4f; y1 = m - g * 0.5f; break;
            default: x0 = l + g; x1 = r - g; y0 = y1 = m;
        }
        float bot = top + hh; // leicht nach rechts geneigt
        c.drawLine(x0 + (bot - y0) * 0.1f, y0, x1 + (bot - y1) * 0.1f, y1, p);
    }
    private int ghost() { return mix(BG, TX, 0.11); }

    /** Ziffern-Seite: Platz 0 groß links, Platz 1 als Blockband unten über die ganze Breite, Plätze 2–5 als Felder rechts. */
    private void pageLcd(Canvas c, List<Prefs.Tile> tiles, float l, float t, float w, float h, float dp, int acc, double shiftRpm) {
        int a = uni != 0 ? uni : acc;
        Prefs.Tile[] s = Prefs.querSlots(tiles);
        float bl = l + w * 0.03f, br = l + w * 0.97f;
        for (int i = 0; i < 6; i++) {
            if (i == 1 || s[i] == null) continue;
            Pid pi = Pids.get(s[i].id); double v = val(s[i]); String txt = fmt(pi, v); int n = segCells(pi, txt);
            int on = warn(pi, v) ? RED : Double.isNaN(v) ? MU : TX;
            float px, py, pw, ph, maxH;
            if (i == 0) { px = bl; py = t + h * 0.04f; pw = w * 0.57f; ph = h * 0.58f; maxH = h * 0.41f; }
            else { int q = i - 2; pw = w * 0.172f; ph = h * 0.28f; px = br - pw * (2 - q % 2) - (q % 2 == 0 ? w * 0.011f : 0); py = t + h * (q < 2 ? 0.04f : 0.34f); maxH = h * 0.135f; }
            p.setStyle(Paint.Style.FILL); p.setColor(mix(BG, TX, 0.045)); rr(c, px, py, px + pw, py + ph, 6 * dp);
            float ls = i == 0 ? h * 0.05f : h * 0.04f;
            String lb = pi.kurz + (pi.unit.isEmpty() ? "" : " · " + pi.unit);
            text(c, lb, px + pw / 2, py + ls * 1.45f, fit(lb, med, ls, pw * 0.92f), med, TX2);
            float r = segRatio(n), hh = Math.min(maxH, pw * 0.88f / r), room = ph - ls * 1.9f;
            seg(c, txt, n, px + (pw - hh * r) / 2, py + ls * 1.9f + (room - hh) * 0.42f, hh, on, ghost());
        }
        if (s[1] == null) return;
        Pid p1 = Pids.get(s[1].id); double v1 = val(s[1]), f1 = frac(p1, v1); String m1 = md(s[1], p1); boolean w1 = warn(p1, v1);
        float y0 = t + h * 0.74f, y1 = t + h * 0.885f; int n = 42; float each = (br - bl) / n;
        String txt = fmt(p1, v1); int cells = segCells(p1, txt); float hh = h * 0.07f;
        // Beschriftung links, Zahl rechts über dem Band
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT); p.setTypeface(med); p.setTextSize(h * 0.045f); p.setColor(TX2);
        c.drawText(p1.kurz + (p1.unit.isEmpty() ? "" : " · " + p1.unit), bl, t + h * 0.713f, p); p.setTextAlign(Paint.Align.CENTER);
        seg(c, txt, cells, br - hh * segRatio(cells), t + h * 0.65f, hh, w1 ? RED : Double.isNaN(v1) ? MU : TX, ghost());
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(each * 0.74f);
        int lit = Double.isNaN(v1) ? 0 : (int) Math.round(f1 * n);
        for (int i = 0; i < n; i++) {
            double f = (i + 0.5) / n; boolean hot = !Double.isNaN(p1.warnHi) && p1.min + f * (p1.max - p1.min) > p1.warnHi;
            p.setColor(i < lit ? (w1 || hot ? RED : mark != 0 && i == lit - 1 ? nt(mark) : nt(tc(m1, p1, f, a))) : hot ? mix(BG, RED, 0.28) : DIM);
            float x = bl + each * (i + 0.5f); c.drawLine(x, y0, x, y1, p);
        }
        boolean k = p1.max >= 2000; double step = niceStep((p1.max - p1.min) / 8.0);
        for (double tv = Math.ceil(p1.min / step - 1e-9) * step; tv <= p1.max + 1e-9; tv += step) {
            float x = bl + (br - bl) * (float) ((tv - p1.min) / (p1.max - p1.min));
            text(c, num(k ? tv / 1000 : tv), Math.max(bl + h * 0.015f, Math.min(br - h * 0.015f, x)), t + h * 0.95f, h * 0.045f, reg, MU);
        }
        if ("0C".equals(s[1].id) && shiftRpm > p1.min && shiftRpm < p1.max) {
            float x = bl + (br - bl) * (float) ((shiftRpm - p1.min) / (p1.max - p1.min));
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * dp); p.setColor(TX); c.drawLine(x, y0 - h * 0.025f, x, y0 - h * 0.004f, p);
        }
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Quer: Platz 0 als schräges Leuchtband über die ganze Breite und zugleich groß darunter, bis zu fünf weitere in einer Zeile. */
    private void pageQuer(Canvas c, List<Prefs.Tile> tiles, float l, float t, float w, float h, float dp, int acc, double shiftRpm) {
        int a = uni != 0 ? uni : acc;
        Prefs.Tile[] s = Prefs.querSlots(tiles);
        Prefs.Tile t0 = s[0];
        float bl = l + w * 0.04f, br = l + w * 0.96f, by0 = t + h * 0.1f, by1 = t + h * 0.27f, slant = (by1 - by0) * 0.45f;
        if (t0 != null) {
        Pid p0 = Pids.get(t0.id); double v0 = val(t0), f0 = frac(p0, v0);
        int n = 48; float each = (br - bl - slant) / n;
        String m0 = md(t0, p0); boolean w0 = warn(p0, v0);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(each * 0.66f);
        for (int i = 0; i < n; i++) {
            double f = (i + 0.5) / n; float x = bl + each * (i + 0.5f);
            boolean on = f <= f0 && !Double.isNaN(v0);
            boolean last = on && (i + 1.5) / n > f0;
            p.setColor(on ? (w0 ? RED : last && mark != 0 ? nt(mark) : nt(tc(m0, p0, f, a))) : DIM);
            c.drawLine(x + slant, by0, x, by1, p);
        }
        boolean k = p0.max >= 2000; double step = niceStep((p0.max - p0.min) / 8.0);
        for (double tv = Math.ceil(p0.min / step - 1e-9) * step; tv <= p0.max + 1e-9; tv += step) {
            float x = bl + (br - bl - slant) * (float) ((tv - p0.min) / (p0.max - p0.min));
            text(c, num(k ? tv / 1000 : tv), x, by1 + h * 0.065f, h * 0.045f, reg, MU);
        }
        if ("0C".equals(t0.id) && shiftRpm > p0.min && shiftRpm < p0.max) {
            float x = bl + (br - bl - slant) * (float) ((shiftRpm - p0.min) / (p0.max - p0.min)) + slant;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * dp); p.setColor(TX);
            c.drawLine(x, by0 - h * 0.035f, x, by0 - h * 0.008f, p);
        }
        // derselbe Wert groß in der Mitte
        text(c, fmt(p0, v0), l + w / 2, t + h * 0.665f, h * 0.33f, valTf, w0 ? RED : Double.isNaN(v0) ? MU : TX);
        text(c, p0.kurz + (p0.unit.isEmpty() ? "" : " · " + p0.unit), l + w / 2, t + h * 0.74f, h * 0.048f, med, TX2);
        }
        // Zeile unten: nur belegte Plätze, gleichmäßig verteilt
        List<Prefs.Tile> row = new java.util.ArrayList<>();
        for (int i = 1; i < 6; i++) if (s[i] != null) row.add(s[i]);
        int cnt = row.size();
        if (cnt > 0) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(LINE);
        c.drawLine(bl, t + h * 0.79f, br, t + h * 0.79f, p);
        for (int i = 0; i < cnt; i++) {
            Prefs.Tile ti = row.get(i); Pid pi = Pids.get(ti.id); double vi = val(ti);
            float cw = (br - bl) / cnt, x = bl + cw * (i + 0.5f);
            text(c, pi.kurz + (pi.unit.isEmpty() ? "" : " · " + pi.unit), x, t + h * 0.865f, h * (cnt > 4 ? 0.036f : 0.042f), med, TX2);
            text(c, fmt(pi, vi), x, t + h * 0.965f, fit(fmt(pi, vi), valTf, h * 0.095f, cw * 0.9f), valTf, warn(pi, vi) ? RED : Double.isNaN(vi) ? MU : TX);
            if (i > 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(LINE); c.drawLine(bl + cw * i, t + h * 0.83f, bl + cw * i, t + h * 0.97f, p); }
        }
        }
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    // ---------------------------------------------------------------- Tipp und Großansicht
    private float gl, gt, gw = 1, gh = 1;
    private List<Prefs.Tile> lastTiles;
    /** Index der groß gezeigten Anzeige, -1 = normale Seite. */
    public int zoom = -1;

    /** Welche Anzeige der aktuellen Seite liegt an dieser Stelle? -1 = keine. */
    public int hit(float px, float py) {
        if (lastTiles == null) return -1;
        int cx = (int) Math.floor((px - gl) / gw), cy = (int) Math.floor((py - gt) / gh);
        for (int i = 0; i < lastTiles.size(); i++) {
            Prefs.Tile t = lastTiles.get(i);
            if (cx >= t.x && cx < t.x + t.w && cy >= t.y && cy < t.y + t.h) return i;
        }
        return -1;
    }

    // ---------------------------------------------------------------- Aussehen
    private Typeface valTf;
    private boolean glow;
    /** Einfarbige Stile: feste Wertfarbe (0 = Farben je Anzeige) und Farbe des Markers am Wert (0 = keiner). */
    private int uni, mark;
    /** Erzwungene Farbregel (null = wie eingestellt). */
    private String force;
    /** Eigener Farbverlauf über den Wertebereich (null = keiner) und Hintergrund der Anzeigen. */
    private int[] ramp;
    private int pFill, pLine; private float pRad;

    private int tc(String mode, Pid pid, double f, int acc) {
        if (ramp == null) return tone(mode, pid, f, acc);
        double q = Math.max(0, Math.min(1, f)) * (ramp.length - 1); int i = (int) Math.min(ramp.length - 2, Math.floor(q));
        return mix(ramp[i], ramp[i + 1], q - i);
    }
    private final Typeface mono = Typeface.create("monospace", Typeface.BOLD);

    private void tones(boolean night, int tx, int tx2, int mu, int dim, int line) {
        TX = night ? mix(0xff000000, tx, 0.72) : tx; TX2 = night ? mix(0xff000000, tx2, 0.72) : tx2; MU = night ? mix(0xff000000, mu, 0.8) : mu;
        DIM = night ? mix(0xff000000, dim, 0.85) : dim; LINE = night ? mix(0xff000000, line, 0.85) : line;
    }

    private void setTheme(String theme, boolean night) {
        valTf = light; glow = false; uni = 0; mark = 0; force = null; ramp = null; pFill = 0; pLine = 0; pRad = 0;
        if ("digital".equals(theme)) {
            // rein digital: kühles Weiß auf Schwarz, feine Linien, roter Marker am Wert
            uni = 0xffe6ebf2; mark = 0xffe0322f;
            tones(night, 0xffffffff, 0xffaab2be, 0xff7b8490, 0xff20242b, 0xff2e333b);
        } else if ("bernstein".equals(theme)) {
            // warme Instrumentenbeleuchtung: alles in Orange, weicher Schein
            uni = 0xffff7a1a; mark = 0xfffff1dc; glow = true; valTf = reg;
            tones(night, 0xffffc48a, 0xffd9853f, 0xff9a5a28, 0xff2b1708, 0xff40230f);
        } else if ("retro".equals(theme)) {
            // Leuchtanzeigen der Achtziger: rote Balken, gelbe Ziffern in fester Breite
            uni = 0xffff2b1c; mark = 0xffffd633; valTf = mono;
            tones(night, 0xffffd633, 0xffd4452f, 0xff93301f, 0xff2c0b07, 0xff53160f);
        } else if ("polar".equals(theme)) {
            uni = 0xff6fc3ff; mark = 0xffffffff; pLine = 0xff1d3a52; pRad = 16;
            tones(night, 0xffffffff, 0xff9fc4e0, 0xff5f7f98, 0xff10222f, 0xff1d3a52);
        } else if ("terminal".equals(theme)) {
            uni = 0xff39e06a; mark = 0xffe2ffe8; valTf = mono; pFill = 0xff020a04; pLine = 0xff0f3d1a; pRad = 2;
            tones(night, 0xff7dff9c, 0xff2fae55, 0xff1f7a3b, 0xff08240f, 0xff0f3d1a);
        } else if ("hell".equals(theme)) {
            uni = 0xff1b6fe0; mark = 0xffe0322f; valTf = med; pFill = night ? 0xff8f9297 : 0xffeef0f3; pRad = 14;
            TX = 0xff14161a; TX2 = 0xff3d434c; MU = 0xff6a727d; DIM = night ? 0xff7b7e83 : 0xffd3d7dd; LINE = night ? 0xff6f7277 : 0xffc2c7cf;
        } else if ("abendrot".equals(theme)) {
            ramp = new int[]{0xff7a4dff, 0xffff4d9a, 0xffffa23a}; force = "ampel"; valTf = reg; pFill = 0xff0d0914; pRad = 18;
            tones(night, 0xffffffff, 0xffd9c4e8, 0xff8f7aa3, 0xff241a33, 0xff35264a);
        } else if ("edel".equals(theme)) {
            uni = 0xffd8b25a; mark = 0xfffff6dc; pLine = 0xff3a3018; pRad = 22;
            tones(night, 0xfff4ead2, 0xffc9b98f, 0xff8c7d58, 0xff231d10, 0xff3a3018);
        } else if ("renn".equals(theme)) {
            // Rennsport: kräftige Ampelfarben, fette Ziffern, Kachel mit Farbkante
            force = "ampel"; valTf = bold;
            tones(night, 0xffffffff, 0xffd0d3d8, 0xff8a8f97, 0xff2a2d33, 0xff3a3e46);
        } else if ("cockpit".equals(theme)) {
            valTf = med; glow = true;
            TX2 = night ? 0xff808894 : 0xffb8c2d0; MU = night ? 0xff5d646e : 0xff8a94a3; DIM = night ? 0xff1c2128 : 0xff262d37; LINE = night ? 0xff2a3038 : 0xff39404a;
        } else if ("karten".equals(theme)) {
            valTf = bold;
            DIM = night ? 0xff22252a : 0xff2c3037; LINE = night ? 0xff2c3037 : 0xff3a3f47;
        }
    }

    private static boolean round(String style) {
        switch (style) { case "bogen": case "tacho": case "zeiger": case "segment": case "ring": case "faecher": case "punkte": case "fuell": case "hud": return true; }
        return false;
    }

    /** Hintergrund einer Anzeige je nach Aussehen: Cockpit = Instrument mit Tiefe, Karten = Kachel. */
    private void plate(Canvas c, String theme, Prefs.Tile t, float x, float y, float w, float h, float dp) {
        if (pFill != 0 || pLine != 0) {
            if (pFill != 0) { p.setStyle(Paint.Style.FILL); p.setColor(pFill); rr(c, x + 5 * dp, y + 5 * dp, x + w - 5 * dp, y + h - 5 * dp, pRad * dp); }
            if (pLine != 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(pLine); rr(c, x + 5 * dp, y + 5 * dp, x + w - 5 * dp, y + h - 5 * dp, pRad * dp); }
        } else if ("retro".equals(theme)) {
            p.setStyle(Paint.Style.FILL); p.setColor(0xff070202); rr(c, x + 6 * dp, y + 6 * dp, x + w - 6 * dp, y + h - 6 * dp, 3 * dp);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * dp); p.setColor(LINE); rr(c, x + 6 * dp, y + 6 * dp, x + w - 6 * dp, y + h - 6 * dp, 3 * dp);
        } else if ("renn".equals(theme)) {
            p.setStyle(Paint.Style.FILL); p.setColor(nightNow ? 0xff0d0e10 : 0xff121317); rr(c, x + 5 * dp, y + 5 * dp, x + w - 5 * dp, y + h - 5 * dp, 8 * dp);
            p.setColor(nt(0xffe0322f)); rr(c, x + 13 * dp, y + 5 * dp, x + w - 13 * dp, y + 9 * dp, 1 * dp);
        } else if ("bernstein".equals(theme)) {
            if (round(t.style == null ? "bogen" : t.style)) {
                float s = Math.min(w, h) * 0.95f;
                p.setStyle(Paint.Style.FILL); p.setColor(0xff0b0603); c.drawCircle(x + w / 2, y + h / 2 + s * 0.02f, s * 0.515f, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(LINE); c.drawCircle(x + w / 2, y + h / 2 + s * 0.02f, s * 0.515f, p);
            }
        } else if ("digital".equals(theme)) {
            // flaches Feld mit feiner Linie oben und unten, in der Mitte heller
            float l = x + 6 * dp, r = x + w - 6 * dp, tp = y + 6 * dp, bt = y + h - 6 * dp;
            p.setStyle(Paint.Style.FILL); p.setColor(0xff06080b); rr(c, l, tp, r, bt, 5 * dp);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(1.2f * dp);
            for (int k = 0; k < 2; k++) {
                float ly = k == 0 ? tp : bt;
                p.setColor(LINE); c.drawLine(l + 4 * dp, ly, r - 4 * dp, ly, p);
                p.setColor(nightNow ? 0xff5a6069 : 0xff8f98a5); c.drawLine(l + (r - l) * 0.3f, ly, l + (r - l) * 0.7f, ly, p);
            }
            p.setStrokeCap(Paint.Cap.ROUND);
        } else if ("karten".equals(theme)) {
            p.setStyle(Paint.Style.FILL); p.setColor(nightNow ? 0xff0f1114 : 0xff15171b);
            rr(c, x + 5 * dp, y + 5 * dp, x + w - 5 * dp, y + h - 5 * dp, 20 * dp);
        } else if ("cockpit".equals(theme)) {
            float cx = x + w / 2, cy = y + h / 2, s = Math.min(w, h) * 0.95f;
            p.setStyle(Paint.Style.FILL);
            if (round(t.style == null ? "bogen" : t.style)) {
                float gy = cy + ("bogen".equals(t.style) || "segment".equals(t.style) ? s * 0.03f : "tacho".equals(t.style) ? s * 0.02f : "zeiger".equals(t.style) ? -s * 0.01f : 0);
                int[] col = {0xff05070a, 0xff090c11, 0xff0e1218, 0xff141a22, 0xff19202a};
                float[] rad = {0.515f, 0.47f, 0.38f, 0.27f, 0.15f};
                for (int i = 0; i < col.length; i++) { p.setColor(col[i]); c.drawCircle(cx, gy, s * rad[i], p); }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(0xff262d37);
                c.drawCircle(cx, gy, s * 0.515f, p);
            } else {
                p.setColor(0xff0a0d12);
                rr(c, x + 5 * dp, y + 5 * dp, x + w - 5 * dp, y + h - 5 * dp, 20 * dp);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(0xff232a34);
                rr(c, x + 5 * dp, y + 5 * dp, x + w - 5 * dp, y + h - 5 * dp, 20 * dp);
            }
        }
    }

    private final RectF rrBox = new RectF();
    private void rr(Canvas c, float l, float t, float r, float b, float rad) { rrBox.set(l, t, r, b); c.drawRoundRect(rrBox, rad, rad, p); }

    /** Leuchtband zur Drehzahl: füllt sich bis zur Schaltdrehzahl, blinkt darüber; davor der Schalthinweis. */
    private void band(Canvas c, float l, float t, float r, float dp, int acc, double shiftRpm, boolean hints) {
        double rpm = Hub.get("0C", 4000);
        double frac = Drive.bandFrac(rpm, shiftRpm);
        int hint = Drive.shiftHint(rpm, Hub.get("04", 4000), Hub.get("0D", 4000), shiftRpm);
        float y = t + 12 * dp;
        float x0 = l + (hints ? 44 * dp : 0);
        if (hints && hint != 0) {
            // Pfeil nach oben bzw. unten
            float ax = l + 16 * dp, d = hint > 0 ? -1 : 1;
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(3.4f * dp); p.setColor(hint > 0 ? RED : acc);
            c.drawLine(ax, y - d * 9 * dp, ax, y + d * 9 * dp, p);
            c.drawLine(ax, y + d * 9 * dp, ax - 8 * dp, y + d * 1 * dp, p);
            c.drawLine(ax, y + d * 9 * dp, ax + 8 * dp, y + d * 1 * dp, p);
        }
        int n = 16;
        float gap = 5 * dp, sw = (r - x0 - gap * (n - 1)) / n;
        int lit = (int) Math.round(frac * n);
        boolean over = frac >= 1, blinkOff = over && (System.currentTimeMillis() / 200) % 2 == 0;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(9 * dp);
        for (int i = 0; i < n; i++) {
            int col = i < n * 0.5 ? OK : i < n * 0.8 ? acc : RED;
            if (over) col = RED;
            p.setColor(i < lit && !blinkOff ? col : (nightNow ? 0xff2e3035 : 0xff3d4047));
            float sx = x0 + i * (sw + gap);
            c.drawLine(sx + 3.5f * dp, y, sx + sw - 3.5f * dp, y, p);
        }
    }

    private String ellip(String s, float maxW) {
        if (p.measureText(s) <= maxW) return s;
        while (s.length() > 4 && p.measureText(s + "…") > maxW) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private void center(Canvas c, String t1, String t2, float l, float t, float r, float b, float dp) {
        text(c, t1, (l + r) / 2, (t + b) / 2, 26 * dp, light, TX);
        p.setTextSize(14 * dp);
        text(c, ellip(t2, r - l), (l + r) / 2, (t + b) / 2 + 26 * dp, 14 * dp, reg, MU);
    }

    private void drawIdle(Canvas c, float l, float t, float r, float b, float dp, int acc) {
        float cx = (l + r) / 2, cy = (t + b) / 2 - 56 * dp, rad = Math.min(46 * dp, (b - t) * 0.22f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(3 * dp);
        p.setColor(TX);
        oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
        c.drawArc(oval, START, SWEEP, false, p);
        double ang = Math.toRadians(-50);
        float nx = cx + (float) Math.cos(ang) * rad * 0.62f, ny = cy + (float) Math.sin(ang) * rad * 0.62f;
        c.drawLine(cx, cy, nx, ny, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(acc);
        c.drawCircle(nx, ny, 4.5f * dp, p);
        boolean busy = Hub.state == Hub.CONNECTING;
        String sub = busy || Hub.state == Hub.ERROR || !Hub.msg.isEmpty() ? Hub.msg : "Adapter einstecken, Zündung an – MotorWerk verbindet sich von selbst";
        text(c, busy ? "Verbinde …" : "Nicht verbunden", cx, cy + rad + 40 * dp, 24 * dp, light, TX);
        p.setTextSize(14 * dp);
        text(c, ellip(sub == null ? "" : sub, r - l), cx, cy + rad + 64 * dp, 14 * dp, reg, MU);
    }

    private static String fmt(Pid pid, double v) {
        if (Double.isNaN(v)) return "–";
        if (pid.id.equals("UH")) return String.format(Locale.GERMANY, "%02d:%02d", (int) v / 60, (int) v % 60);
        return String.format(Locale.GERMANY, "%." + pid.digits + "f", v);
    }

    /** „Schöne“ Schrittweite für Skalen: 1, 2, 2,5 oder 5 mal Zehnerpotenz. */
    static double niceStep(double raw) {
        double pow = Math.pow(10, Math.floor(Math.log10(raw)));
        double f = raw / pow;
        return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10) * pow;
    }

    private float ax(float cx, float r, double deg) { return cx + (float) Math.cos(Math.toRadians(deg)) * r; }
    private float ay(float cy, float r, double deg) { return cy + (float) Math.sin(Math.toRadians(deg)) * r; }

    // ---------------------------------------------------------------- Farben
    private static final int[] TEMP = {0xff4a90e2, 0xff45b8d8, 0xff6cc38a, 0xffe8c24b, 0xffe5674f};
    private static final int[] AMPEL = {0xff6cc38a, 0xff6cc38a, 0xffe8c24b, 0xffe5674f};
    private boolean nightNow;

    /** Farbmodus einer Anzeige: "akzent" (eine Farbe), "temp" (kalt blau bis heiß rot), "ampel" (grün, gelb, rot). */
    public static String mode(Prefs.Tile t, Pid pid) {
        String c = t.color == null ? "auto" : t.color;
        if (c.equals("akzent") || c.equals("temp") || c.equals("ampel")) return c;
        if ("°C".equals(pid.unit)) return "temp";
        switch (pid.id) { case "0C": case "04": case "11": case "LD": case "KV": case "KH": case "5E": case "XR": case "XL": return "ampel"; }
        return "akzent";
    }

    /** Anteil der Skala, ab dem Rot beginnt: die Warnschwelle, sonst 88 %. */
    static double hot(Pid pid) {
        if (!Double.isNaN(pid.warnHi) && pid.warnHi < pid.max && pid.warnHi > pid.min) return (pid.warnHi - pid.min) / (pid.max - pid.min);
        return 0.88;
    }

    /** Farbe an der Stelle f (0..1) der Skala. */
    public static int tone(String mode, Pid pid, double f, int acc) {
        if (mode.equals("akzent")) return acc;
        double h = hot(pid);
        double[] at = mode.equals("temp") ? new double[]{0, h * 0.5, h * 0.78, h * 0.92, h} : new double[]{0, h * 0.62, h * 0.85, h};
        int[] col = mode.equals("temp") ? TEMP : AMPEL;
        if (f >= h) return col[col.length - 1];
        for (int i = 1; i < at.length; i++) {
            if (f <= at[i]) {
                double q = at[i] > at[i - 1] ? (f - at[i - 1]) / (at[i] - at[i - 1]) : 0;
                return mix(col[i - 1], col[i], Math.max(0, q));
            }
        }
        return col[col.length - 1];
    }

    static int mix(int a, int b, double q) {
        int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * q);
        int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * q);
        int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * q);
        return 0xff000000 | (r << 16) | (g << 8) | bl;
    }

    private int nt(int c) { return nightNow ? mix(0xff000000, c, 0.72) : c; }

    /** Farbiger Bogen von 0 bis frac, in kleinen Stücken, jedes in der Farbe seiner Stelle. */
    private void arcTone(Canvas c, float cx, float cy, float rad, float sw, float start, float sweep, double frac, String mode, Pid pid, int acc, boolean round) {
        int n = Math.max(12, Math.round(sweep / 5f));
        oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
        if (glow && round && frac > 0.004) {
            // weicher Schein: derselbe Bogen breiter und durchscheinend
            for (int g = 0; g < 2; g++) {
                p.setStrokeWidth(sw * (g == 0 ? 2.6f : 1.7f));
                p.setColor((nt(tc(mode, pid, frac, acc)) & 0x00ffffff) | (g == 0 ? 0x22000000 : 0x38000000));
                c.drawArc(oval, start, sweep * (float) frac, false, p);
            }
        }
        p.setStrokeWidth(sw);
        for (int k = 0; k < n; k++) {
            double f0 = (double) k / n, f1 = Math.min(frac, (double) (k + 1) / n);
            if (f1 <= f0) break;
            p.setColor(nt(tc(mode, pid, (f0 + f1) / 2, acc)));
            c.drawArc(oval, start + sweep * (float) f0 - 0.3f, sweep * (float) (f1 - f0) + 0.6f, false, p);
        }
        if (mark != 0) {
            if (frac > 0.004) { // Marker quer zum Bogen
                double d = start + sweep * frac;
                p.setStrokeWidth(Math.max(3f, sw * 0.42f)); p.setColor(nt(mark));
                c.drawLine(ax(cx, rad - sw * 1.3f, d), ay(cy, rad - sw * 1.3f, d), ax(cx, rad + sw * 1.3f, d), ay(cy, rad + sw * 1.3f, d), p);
            }
        } else if (round && frac > 0.004) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(nt(tc(mode, pid, 0, acc)));
            c.drawCircle(ax(cx, rad, start), ay(cy, rad, start), sw / 2, p);
            p.setColor(nt(tc(mode, pid, frac, acc)));
            c.drawCircle(ax(cx, rad, start + sweep * frac), ay(cy, rad, start + sweep * frac), sw / 2, p);
        }
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Farbiger gerader Balken von (x0,y0) nach (x1,y1), gefüllt bis frac. */
    private void barTone(Canvas c, float x0, float y0, float x1, float y1, float sw, double frac, String mode, Pid pid, int acc) {
        int n = 40;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
        for (int k = 0; k < n; k++) {
            double f0 = (double) k / n, f1 = Math.min(frac, (double) (k + 1) / n);
            if (f1 <= f0) break;
            p.setColor(nt(tc(mode, pid, (f0 + f1) / 2, acc)));
            c.drawLine(x0 + (x1 - x0) * (float) f0, y0 + (y1 - y0) * (float) f0, x0 + (x1 - x0) * (float) f1, y0 + (y1 - y0) * (float) f1, p);
        }
        if (mark != 0) {
            if (frac > 0.004) {
                float mx = x0 + (x1 - x0) * (float) frac, my = y0 + (y1 - y0) * (float) frac, len = (float) Math.hypot(x1 - x0, y1 - y0);
                float nx = -(y1 - y0) / len * sw * 1.1f, ny = (x1 - x0) / len * sw * 1.1f;
                p.setStrokeWidth(Math.max(3f, sw * 0.42f)); p.setColor(nt(mark));
                c.drawLine(mx - nx, my - ny, mx + nx, my + ny, p);
            }
        } else if (frac > 0.004) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(nt(tc(mode, pid, 0, acc))); c.drawCircle(x0, y0, sw / 2, p);
            p.setColor(nt(tc(mode, pid, frac, acc))); c.drawCircle(x0 + (x1 - x0) * (float) frac, y0 + (y1 - y0) * (float) frac, sw / 2, p);
        }
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    private static String num(double v) { return Math.abs(v - Math.round(v)) < 1e-6 ? String.valueOf(Math.round(v)) : String.format(Locale.GERMANY, "%.1f", v); }

    /** Schriftgröße, bei der der Text höchstens maxW breit wird. */
    private float fit(String v, Typeface tf, float size, float maxW) {
        p.setTypeface(tf); p.setTextSize(size);
        float m = p.measureText(v);
        return m > maxW ? size * maxW / m : size;
    }
    /** Farbe des Leuchtfelds i von n; das letzte leuchtende trägt bei einfarbigen Stilen die Markerfarbe. */
    private int cell(int i, int n, int lit, boolean warn, String mode, Pid pid, int acc) {
        if (i >= lit) return DIM;
        return warn ? RED : mark != 0 && i == lit - 1 ? nt(mark) : nt(tc(mode, pid, (i + 0.5) / n, acc));
    }

    private void tile(Canvas c, Prefs.Tile t, float x, float y, float w, float h, float dp, int acc) {
        Pid pid = Pids.get(t.id);
        double v = Hub.get(t.id, Hub.fresh(t.id));
        boolean has = !Double.isNaN(v);
        double frac = has ? Math.max(0, Math.min(1, (v - pid.min) / (pid.max - pid.min))) : 0;
        boolean warn = has && ((!Double.isNaN(pid.warnHi) && v > pid.warnHi) || (!Double.isNaN(pid.warnLo) && v < pid.warnLo));
        String mode = mode(t, pid);
        if (uni != 0) { mode = "akzent"; acc = uni; } // einfarbiger Stil; Warnung bleibt rot
        else if (force != null) mode = force;
        boolean tn = mark != 0 || !mode.equals("akzent");
        int ncol = warn ? RED : mark != 0 ? nt(mark) : nt(tc(mode, pid, frac, acc)); // Zeiger
        int col = warn ? RED : nt(tc(mode, pid, frac, acc));
        int vcol = warn ? RED : has ? TX : MU;
        String val = fmt(pid, v);
        float cx = x + w / 2, cy = y + h / 2;
        float s = Math.min(w, h) * 0.95f;
        float small = Math.max(13 * dp, s * 0.07f), lab = Math.max(14 * dp, s * 0.075f);
        String unitLine = pid.unit;
        p.setStrokeCap(Paint.Cap.ROUND);
        switch (t.style) {
            case "tacho": {
                // Klassisches Rundinstrument: Skala mit Zahlen, farbiges Band, Zeiger, Wert unten
                float rad = s * 0.47f, gy = cy + s * 0.02f;
                boolean k = pid.max >= 2000;
                double div = k ? 1000 : 1;
                double step = niceStep((pid.max - pid.min) / 6.0);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.BUTT);
                oval.set(cx - rad, gy - rad, cx + rad, gy + rad);
                p.setStrokeWidth(1.6f * dp); p.setColor(LINE);
                c.drawArc(oval, START, SWEEP, false, p);
                if (tn && uni == 0) {
                    arcTone(c, cx, gy, rad - s * 0.022f, s * 0.032f, START, SWEEP, 1, mode, pid, acc, false);
                } else if (!Double.isNaN(pid.warnHi) && pid.warnHi < pid.max) {
                    float f0 = (float) ((pid.warnHi - pid.min) / (pid.max - pid.min));
                    float rr = rad - s * 0.022f;
                    oval.set(cx - rr, gy - rr, cx + rr, gy + rr);
                    p.setStrokeWidth(s * 0.035f); p.setColor(RED);
                    c.drawArc(oval, START + SWEEP * f0, SWEEP * (1 - f0), false, p);
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                double firstTick = Math.ceil(pid.min / step - 1e-9) * step;
                for (double tv = firstTick; tv <= pid.max + 1e-9; tv += step / 2) {
                    double f = (tv - pid.min) / (pid.max - pid.min);
                    boolean major = Math.abs(tv / step - Math.round(tv / step)) < 1e-6;
                    double deg = START + SWEEP * f;
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth((major ? 2.4f : 1.4f) * dp);
                    p.setColor(major ? TX2 : MU);
                    float r1 = rad - s * 0.045f, r2 = rad - (major ? s * 0.095f : s * 0.068f);
                    c.drawLine(ax(cx, r1, deg), ay(gy, r1, deg), ax(cx, r2, deg), ay(gy, r2, deg), p);
                    if (major) {
                        float lr = rad - s * 0.155f;
                        text(c, num(tv / div), ax(cx, lr, deg), ay(gy, lr, deg) + s * 0.022f, s * 0.06f, reg, TX2);
                    }
                }
                double deg = START + SWEEP * frac;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(3 * dp, s * 0.014f)); p.setColor(ncol);
                c.drawLine(ax(cx, -s * 0.06f, deg), ay(gy, -s * 0.06f, deg), ax(cx, rad * 0.8f, deg), ay(gy, rad * 0.8f, deg), p);
                p.setStyle(Paint.Style.FILL); p.setColor(TX);
                c.drawCircle(cx, gy, s * 0.028f, p);
                p.setColor(BG);
                c.drawCircle(cx, gy, s * 0.012f, p);
                text(c, val, cx, gy + rad * 0.56f, s * 0.15f, valTf, vcol);
                text(c, pid.kurz, cx, gy + rad * 0.56f + s * 0.085f, Math.max(12 * dp, s * 0.06f), med, TX2);
                text(c, (k ? "×1000 " : "") + unitLine, cx, gy - rad * 0.3f, Math.max(11 * dp, s * 0.052f), reg, MU);
                break;
            }
            case "zeiger": {
                float rad = s * 0.46f;
                float gy = cy - s * 0.01f;
                p.setStyle(Paint.Style.STROKE);
                for (int i = 0; i <= 20; i++) {
                    double ang = START + SWEEP * i / 20.0;
                    boolean major = i % 5 == 0;
                    float r2 = rad - (major ? s * 0.075f : s * 0.04f);
                    p.setStrokeWidth((major ? 2.4f : 1.4f) * dp);
                    boolean on = i / 20.0 <= frac + 0.001;
                    p.setColor(on ? (tn ? nt(tc(mode, pid, i / 20.0, acc)) : major ? TX : TX2) : LINE);
                    c.drawLine(ax(cx, rad, ang), ay(gy, rad, ang), ax(cx, r2, ang), ay(gy, r2, ang), p);
                }
                double ang = START + SWEEP * frac;
                p.setStrokeWidth(Math.max(3 * dp, s * 0.014f));
                p.setColor(ncol);
                c.drawLine(cx, gy, ax(cx, rad * 0.8f, ang), ay(gy, rad * 0.8f, ang), p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(TX);
                c.drawCircle(cx, gy, s * 0.022f, p);
                text(c, val, cx, gy + rad * 0.66f, s * 0.18f, valTf, vcol);
                text(c, pid.kurz + (unitLine.isEmpty() ? "" : " · " + unitLine), cx, gy + rad * 0.66f + s * 0.1f, small, reg, MU);
                break;
            }
            case "segment": {
                // Leuchtband aus einzelnen Segmenten
                float sw = s * 0.085f, rad = s * 0.47f - sw / 2, gy = cy + s * 0.03f;
                int segs = 28;
                float gap = 2.2f, each = SWEEP / segs;
                oval.set(cx - rad, gy - rad, cx + rad, gy + rad);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.BUTT);
                p.setStrokeWidth(sw);
                int lit = has ? (int) Math.round(frac * segs) : 0;
                for (int i = 0; i < segs; i++) {
                    boolean hot = !Double.isNaN(pid.warnHi) && pid.min + (i + 0.5) / segs * (pid.max - pid.min) > pid.warnHi;
                    int on = tn ? nt(tc(mode, pid, (i + 0.5) / segs, acc)) : (hot || warn ? RED : acc);
                    p.setColor(i < lit ? (mark != 0 && i == lit - 1 ? nt(mark) : on) : (hot ? 0xff3a1f1a : DIM));
                    c.drawArc(oval, START + i * each + gap / 2, each - gap, false, p);
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                text(c, val, cx, gy + s * 0.075f, s * (val.length() >= 4 ? 0.21f : 0.28f), valTf, vcol);
                text(c, unitLine, cx, gy + s * 0.18f, small, reg, MU);
                text(c, pid.kurz, cx, gy + rad * 0.98f, lab, med, TX2);
                break;
            }
            case "ring": {
                // Geschlossener Ring, füllt sich im Uhrzeigersinn von oben
                float sw = Math.max(6 * dp, s * 0.05f), rad = s * 0.47f - sw / 2;
                oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(sw);
                p.setColor(DIM);
                c.drawArc(oval, 0, 360, false, p);
                if (frac > 0.004) {
                    if (tn && !warn) arcTone(c, cx, cy, rad, sw, -90, 360, frac, mode, pid, acc, true);
                    else { p.setColor(col); c.drawArc(oval, -90, 360 * (float) frac, false, p); }
                }
                text(c, pid.kurz, cx, cy - s * 0.17f, lab, med, TX2);
                text(c, val, cx, cy + s * 0.09f, s * (val.length() >= 4 ? 0.22f : 0.3f), valTf, vcol);
                text(c, unitLine, cx, cy + s * 0.21f, small, reg, MU);
                break;
            }
            case "halb": {
                // Halbkreis: breiter Bogen oben, große Zahl darunter, Skalenenden beschriftet
                float sw = Math.max(8 * dp, s * 0.075f);
                float rad = Math.min(w * 0.42f, h * 0.6f) - sw / 2, gy = cy + rad * 0.42f;
                oval.set(cx - rad, gy - rad, cx + rad, gy + rad);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setColor(DIM);
                c.drawArc(oval, 180, 180, false, p);
                if (frac > 0.004) {
                    if (tn && !warn) arcTone(c, cx, gy, rad, sw, 180, 180, frac, mode, pid, acc, true);
                    else { p.setColor(col); c.drawArc(oval, 180, 180 * (float) frac, false, p); }
                }
                // Marke an der aktuellen Stelle
                double deg = 180 + 180 * frac;
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * dp); p.setColor(TX);
                if (has && mark == 0) c.drawLine(ax(cx, rad - sw * 0.75f, deg), ay(gy, rad - sw * 0.75f, deg), ax(cx, rad + sw * 0.75f, deg), ay(gy, rad + sw * 0.75f, deg), p);
                text(c, val, cx, gy - rad * 0.08f, rad * (val.length() >= 4 ? 0.44f : 0.54f), valTf, vcol);
                text(c, pid.kurz + (unitLine.isEmpty() ? "" : " · " + unitLine), cx, gy + small * 1.5f, lab, med, TX2);
                text(c, num(pid.max >= 2000 ? pid.min / 1000 : pid.min), cx - rad, gy + small * 1.5f, small, reg, MU);
                text(c, num(pid.max >= 2000 ? pid.max / 1000 : pid.max), cx + rad, gy + small * 1.5f, small, reg, MU);
                break;
            }
            case "saeule": {
                // Säule wie ein Thermometer: links die Säule mit Skala, rechts Wert und Name
                float bh = h * 0.74f, top = cy - bh / 2, bot = cy + bh / 2;
                float sw = Math.max(10 * dp, Math.min(w, h) * 0.085f);
                float bx = x + w * 0.5f - Math.min(w * 0.3f, s * 0.42f);
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(sw); p.setColor(DIM);
                c.drawLine(bx, bot, bx, top, p);
                if (frac > 0.004) {
                    if (tn && !warn) barTone(c, bx, bot, bx, top, sw, frac, mode, pid, acc);
                    else { p.setColor(col); c.drawLine(bx, bot, bx, bot - bh * (float) frac, p); }
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = 0; i <= 4; i++) {
                    float ty = bot - bh * i / 4f;
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(MU);
                    c.drawLine(bx + sw * 0.8f, ty, bx + sw * 1.25f, ty, p);
                    double tv = pid.min + (pid.max - pid.min) * i / 4.0;
                    p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT); p.setTypeface(reg); p.setTextSize(Math.max(11 * dp, s * 0.055f)); p.setColor(MU);
                    c.drawText(num(pid.max >= 2000 ? tv / 1000 : tv), bx + sw * 1.5f, ty + s * 0.02f, p);
                }
                float tx = bx + sw * 1.5f + (x + w - bx - sw * 1.5f) * 0.56f;
                text(c, pid.kurz, tx, cy - s * 0.2f, lab, med, TX2);
                text(c, val, tx, cy + s * 0.1f, fit(val, valTf, s * (val.length() >= 4 ? 0.24f : 0.32f), (x + w - tx) * 1.7f), valTf, vcol);
                text(c, unitLine, tx, cy + s * 0.23f, small, reg, MU);
                break;
            }
            case "block": {
                // Digital: große Zahl, darunter eine Reihe Leuchtblöcke
                int n = 20;
                float bw = w * 0.8f, bx = cx - bw / 2, gap = bw * 0.012f, each = (bw - gap * (n - 1)) / n;
                float by = cy + s * 0.2f, bhh = Math.max(12 * dp, s * 0.11f);
                text(c, pid.kurz, cx, cy - s * 0.3f, lab, med, TX2);
                text(c, val, cx, cy + s * 0.06f, fit(val, valTf, s * (val.length() >= 5 ? 0.3f : 0.36f), w * 0.84f), valTf, vcol);
                int lit = has ? (int) Math.round(frac * n) : 0;
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(each);
                for (int i = 0; i < n; i++) {
                    float sx = bx + i * (each + gap) + each / 2;
                    p.setColor(i < lit ? (warn ? RED : nt(tc(mode, pid, (i + 0.5) / n, acc))) : DIM);
                    c.drawLine(sx, by, sx, by + bhh, p);
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStyle(Paint.Style.FILL); p.setTypeface(reg); p.setTextSize(small); p.setColor(MU);
                p.setTextAlign(Paint.Align.LEFT); c.drawText(num(pid.max >= 2000 ? pid.min / 1000 : pid.min), bx, by + bhh + small * 1.25f, p);
                p.setTextAlign(Paint.Align.RIGHT); c.drawText(num(pid.max >= 2000 ? pid.max / 1000 : pid.max), bx + bw, by + bhh + small * 1.25f, p);
                text(c, (pid.max >= 2000 ? "×1000 " : "") + unitLine, cx, by + bhh + small * 1.25f, small, reg, MU);
                break;
            }
            case "verlauf": {
                // Zahl oben, darunter die Kurve der letzten 90 Sekunden
                float bx = x + w * 0.09f, bw = w * 0.82f;
                float topY = y + h * 0.1f, base = y + h * 0.9f;
                float numSize = Math.min(h * 0.26f, w * 0.2f);
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(med); p.setTextSize(lab); p.setColor(TX2);
                c.drawText(pid.kurz, bx, topY + lab, p);
                p.setTypeface(valTf); p.setTextSize(numSize); p.setColor(vcol);
                c.drawText(val, bx, topY + lab + numSize * 0.98f, p);
                float vw = p.measureText(val);
                p.setTypeface(reg); p.setTextSize(small); p.setColor(MU);
                c.drawText(unitLine, bx + vw + 8 * dp, topY + lab + numSize * 0.98f, p);
                float gTop = topY + lab + numSize * 1.2f;
                float[] hi = Hub.history(t.id);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1 * dp); p.setColor(DIM);
                c.drawLine(bx, base, bx + bw, base, p);
                c.drawLine(bx, gTop, bx + bw, gTop, p);
                if (hi.length >= 2 && base - gTop > 12 * dp) {
                    float lo = Float.MAX_VALUE, up = -Float.MAX_VALUE;
                    for (float q : hi) { lo = Math.min(lo, q); up = Math.max(up, q); }
                    float minSpan = (float) ((pid.max - pid.min) * 0.08);
                    if (up - lo < minSpan) { float m = (up + lo) / 2; lo = m - minSpan / 2; up = m + minSpan / 2; }
                    float span = up - lo;
                    p.setStrokeWidth(Math.max(2.4f * dp, s * 0.01f));
                    float px = 0, py = 0;
                    for (int i = 0; i < hi.length; i++) {
                        float qx = bx + bw * (i + (90 - hi.length)) / 89f;
                        float qy = base - (hi[i] - lo) / span * (base - gTop) * 0.92f - (base - gTop) * 0.04f;
                        if (i > 0) {
                            // jedes Stück in der Farbe seines Werts
                            double ff = Math.max(0, Math.min(1, (hi[i] - pid.min) / (pid.max - pid.min)));
                            p.setColor(warn ? RED : nt(tc(mode, pid, ff, acc)));
                            c.drawLine(px, py, qx, qy, p);
                        }
                        px = qx; py = qy;
                    }
                    p.setStyle(Paint.Style.FILL); p.setColor(TX);
                    c.drawCircle(px, py, Math.max(4 * dp, s * 0.014f), p);
                }
                p.setTextAlign(Paint.Align.CENTER);
                break;
            }
            case "balken": {
                float bw = w * 0.76f, bx = cx - bw / 2;
                text(c, pid.kurz, cx, cy - s * 0.27f, lab, med, TX2);
                text(c, val, cx, cy + s * 0.07f, fit(val, valTf, s * 0.32f, w * 0.84f), valTf, vcol);
                float bsw = Math.max(5 * dp, s * 0.035f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(bsw);
                p.setColor(DIM);
                float by = cy + s * 0.21f;
                c.drawLine(bx, by, bx + bw, by, p);
                if (frac > 0.005) {
                    if (tn && !warn) barTone(c, bx, by, bx + bw, by, bsw, frac, mode, pid, acc);
                    else { p.setColor(col); c.drawLine(bx, by, bx + bw * (float) frac, by, p); }
                }
                text(c, unitLine, cx, by + s * 0.13f, small, reg, MU);
                break;
            }
            case "zahl": {
                text(c, pid.kurz, cx, cy - s * 0.25f, lab, med, TX2);
                text(c, val, cx, cy + s * 0.14f, fit(val, valTf, s * (val.length() >= 5 ? 0.34f : 0.42f), w * 0.84f), valTf, vcol);
                text(c, unitLine, cx, cy + s * 0.3f, small, reg, MU);
                if (tn && has && mark == 0) {
                    // kleiner Farbpunkt: zeigt auf einen Blick, in welchem Bereich der Wert liegt
                    p.setStyle(Paint.Style.FILL); p.setColor(col);
                    c.drawCircle(cx, cy - s * 0.25f - lab * 1.5f, Math.max(4 * dp, s * 0.018f), p);
                }
                break;
            }
            case "schraeg": {
                // Leuchtband aus schrägen Streifen über die ganze Breite, Zahl darunter
                float bl = x + w * 0.07f, br = x + w * 0.93f, y0 = y + h * 0.12f, y1 = y + h * 0.38f, sl = (y1 - y0) * 0.45f;
                int n = Math.max(20, Math.min(48, Math.round(24 * w / h)));
                float each = (br - bl - sl) / n;
                int lit = has ? (int) Math.round(frac * n) : 0;
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(each * 0.62f);
                for (int i = 0; i < n; i++) {
                    float qx = bl + each * (i + 0.5f);
                    p.setColor(cell(i, n, lit, warn, mode, pid, acc));
                    c.drawLine(qx + sl, y0, qx, y1, p);
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                text(c, val, cx, y + h * 0.745f, fit(val, valTf, Math.min(h * 0.38f, w * 0.38f), w * 0.8f), valTf, vcol);
                text(c, pid.kurz + (unitLine.isEmpty() ? "" : " · " + unitLine), cx, y + h * 0.89f, lab, med, TX2);
                break;
            }
            case "ziffer": {
                // Siebensegment-Ziffern mit Leersegmenten, darunter Leuchtblöcke
                int n = segCells(pid, val), bn = Math.max(14, Math.min(40, Math.round(18 * w / h)));
                boolean plain = Pids.plain(t.id); // Kilometerstand, Uhrzeit: nur Ziffern
                float r = segRatio(n), hh = Math.min(h * (plain ? 0.5f : 0.4f), w * 0.82f / r), bw = w * 0.82f, bx = cx - bw / 2, each = bw / bn;
                text(c, pid.kurz + (unitLine.isEmpty() ? "" : " · " + unitLine), cx, y + h * 0.18f, lab, med, TX2);
                seg(c, val, n, cx - hh * r / 2, y + h * (plain ? 0.56f : 0.47f) - hh / 2, hh, vcol, ghost());
                int lit = has ? (int) Math.round(frac * bn) : 0;
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(each * 0.72f);
                if (!plain) for (int i = 0; i < bn; i++) { float qx = bx + each * (i + 0.5f); p.setColor(cell(i, bn, lit, warn, mode, pid, acc)); c.drawLine(qx, y + h * 0.76f, qx, y + h * 0.87f, p); }
                p.setStrokeCap(Paint.Cap.ROUND);
                break;
            }
            case "faecher": {
                // Fächer: Felder werden mit dem Wert immer breiter
                float rad = s * 0.47f, gy = cy + s * 0.03f; int n = 26; float each = SWEEP / n;
                int lit = has ? (int) Math.round(frac * n) : 0;
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
                for (int i = 0; i < n; i++) {
                    float sw = s * (0.045f + 0.125f * i / (n - 1)), r = rad - sw / 2;
                    oval.set(cx - r, gy - r, cx + r, gy + r);
                    p.setStrokeWidth(sw); p.setColor(cell(i, n, lit, warn, mode, pid, acc));
                    c.drawArc(oval, START + i * each + 1.1f, each - 2.2f, false, p);
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                text(c, val, cx - s * 0.015f, gy + s * 0.075f, fit(val, valTf, s * 0.26f, s * 0.5f), valTf, vcol);
                text(c, unitLine, cx, gy + s * 0.175f, small, reg, MU);
                text(c, pid.kurz, cx, gy + rad * 0.98f, lab, med, TX2);
                break;
            }
            case "treppe": {
                // Treppe: Balken steigen nach rechts an, Zahl oben links
                float bl = x + w * 0.09f, br = x + w * 0.91f, base = y + h * 0.86f;
                int n = Math.max(12, Math.min(28, Math.round(14 * w / h)));
                float each = (br - bl) / n; int lit = has ? (int) Math.round(frac * n) : 0;
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(each * 0.66f);
                for (int i = 0; i < n; i++) {
                    float qx = bl + each * (i + 0.5f), bh = h * (0.06f + 0.64f * i * i / ((n - 1f) * (n - 1f)));
                    p.setColor(cell(i, n, lit, warn, mode, pid, acc));
                    c.drawLine(qx, base, qx, base - bh, p);
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                float vs = fit(val, valTf, h * 0.32f, w * 0.52f);
                p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(med); p.setTextSize(lab); p.setColor(TX2);
                c.drawText(pid.kurz + (unitLine.isEmpty() ? "" : " · " + unitLine), bl, y + h * 0.17f, p);
                p.setTypeface(valTf); p.setTextSize(vs); p.setColor(vcol);
                c.drawText(val, bl, y + h * 0.21f + vs * 0.92f, p);
                p.setTextAlign(Paint.Align.CENTER);
                break;
            }
            case "punkte": {
                // Punktkreis: Leuchtpunkte, die zum Ende hin größer werden
                float rad = s * 0.44f, gy = cy + s * 0.03f; int n = 30;
                int lit = has ? (int) Math.round(frac * n) : 0;
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < n; i++) {
                    double deg = START + SWEEP * i / (n - 1.0);
                    p.setColor(cell(i, n, lit, warn, mode, pid, acc));
                    c.drawCircle(ax(cx, rad, deg), ay(gy, rad, deg), s * (0.012f + 0.014f * i / (n - 1)), p);
                }
                text(c, val, cx, gy + s * 0.08f, fit(val, valTf, s * 0.3f, s * 0.62f), valTf, vcol);
                text(c, unitLine, cx, gy + s * 0.2f, small, reg, MU);
                text(c, pid.kurz, cx, gy + s * 0.45f, lab, med, TX2);
                break;
            }
            case "hud": {
                // Zwei Klammern links und rechts, die gemeinsam nach oben wachsen
                float sw = s * 0.06f, rad = s * 0.47f - sw / 2; int n = 14; float each = 104f / n;
                int lit = has ? (int) Math.round(frac * n) : 0;
                oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
                for (int i = 0; i < n; i++) {
                    p.setColor(cell(i, n, lit, warn, mode, pid, acc));
                    c.drawArc(oval, 128 + i * each + 0.9f, each - 1.8f, false, p);
                    c.drawArc(oval, 52 - (i + 1) * each + 0.9f, each - 1.8f, false, p);
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                text(c, pid.kurz, cx, cy - s * 0.19f, lab, med, TX2);
                text(c, val, cx, cy + s * 0.105f, fit(val, valTf, s * 0.34f, s * 0.66f), valTf, vcol);
                text(c, unitLine, cx, cy + s * 0.23f, small, reg, MU);
                break;
            }
            case "fuell": {
                // Füllstand: Kreis läuft von unten voll
                float rad = s * 0.45f;
                p.setStyle(Paint.Style.FILL); p.setColor(mix(BG, DIM, 0.55)); c.drawCircle(cx, cy, rad, p);
                if (frac > 0.004) {
                    double k = 1 - 2 * frac, a = Math.toDegrees(Math.asin(k));
                    oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
                    p.setColor(mix(BG, col, 0.45)); c.drawArc(oval, (float) a, (float) (180 - 2 * a), false, p);
                    float hx = rad * (float) Math.cos(Math.toRadians(a)), ly = cy + rad * (float) k;
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(2.4f * dp, s * 0.012f)); p.setColor(ncol);
                    if (hx > 2) c.drawLine(cx - hx, ly, cx + hx, ly, p);
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(2 * dp, s * 0.012f)); p.setColor(has ? col : LINE);
                c.drawCircle(cx, cy, rad, p);
                text(c, pid.kurz, cx, cy - s * 0.18f, lab, med, TX2);
                text(c, val, cx, cy + s * 0.1f, fit(val, valTf, s * 0.32f, s * 0.72f), valTf, vcol);
                text(c, unitLine, cx, cy + s * 0.22f, small, reg, TX2);
                break;
            }
            case "skala": {
                // Laufskala: Die Skala wandert unter einer festen Marke durch
                float bw = w * 0.86f, bl = cx - bw / 2, ty = y + h * 0.66f, th = h * 0.13f;
                double span = (pid.max - pid.min) * 0.4 * Math.max(1, Math.min(2.2, w / h * 0.7)); span = Math.min(span, pid.max - pid.min);
                double at = has ? Math.max(pid.min, Math.min(pid.max, v)) : pid.min;
                boolean k = pid.max >= 2000; double step = niceStep(span / Math.max(3, Math.min(8, 3.4 * w / h)));
                text(c, pid.kurz + (unitLine.isEmpty() ? "" : " · " + unitLine), cx, y + h * 0.17f, lab, med, TX2);
                text(c, val, cx, y + h * 0.5f, fit(val, valTf, h * 0.33f, w * 0.8f), valTf, vcol);
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
                int n = 60;
                for (int i = 0; i < n; i++) {
                    double tv = at + ((i + 0.5) / n - 0.5) * span; if (tv < pid.min || tv > pid.max) continue;
                    double edge = Math.min(1, Math.min(i + 0.5, n - i - 0.5) / (n * 0.18));
                    p.setStrokeWidth(Math.max(3 * dp, h * 0.022f)); p.setColor(mix(BG, warn ? RED : nt(tc(mode, pid, (tv - pid.min) / (pid.max - pid.min), acc)), edge));
                    c.drawLine(bl + bw * i / n, ty, bl + bw * (i + 1.05f) / n, ty, p);
                }
                for (long q = (long) Math.ceil((at - span / 2) / step * 5); q <= Math.floor((at + span / 2) / step * 5); q++) {
                    double tv = q * step / 5; if (tv < pid.min - 1e-9 || tv > pid.max + 1e-9) continue;
                    float qx = cx + bw * (float) ((tv - at) / span); boolean mj = q % 5 == 0;
                    double edge = Math.max(0, Math.min(1, (bw / 2 - Math.abs(qx - cx)) / (bw * 0.18)));
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((mj ? 2.4f : 1.4f) * dp); p.setColor(mix(BG, mj ? TX2 : MU, edge));
                    c.drawLine(qx, ty + h * 0.03f, qx, ty + (mj ? th : th * 0.6f), p);
                    if (mj) text(c, num(k ? tv / 1000 : tv), qx, ty + th + small * 1.15f, small, reg, mix(BG, TX2, edge));
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(3 * dp, s * 0.016f)); p.setColor(warn ? RED : mark != 0 ? nt(mark) : TX);
                c.drawLine(cx, ty - h * 0.05f, cx, ty + th * 1.05f, p);
                p.setStrokeCap(Paint.Cap.ROUND);
                break;
            }
            default: { // bogen
                float sw = Math.max(6 * dp, s * 0.06f);
                float rad = s * 0.47f - sw / 2;
                float gy = cy + s * 0.03f;
                oval.set(cx - rad, gy - rad, cx + rad, gy + rad);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(sw);
                p.setColor(DIM);
                c.drawArc(oval, START, SWEEP, false, p);
                if (frac > 0.004) {
                    if (tn && !warn) arcTone(c, cx, gy, rad, sw, START, SWEEP, frac, mode, pid, acc, true);
                    else { p.setColor(col); c.drawArc(oval, START, SWEEP * (float) frac, false, p); }
                }
                text(c, val, cx, gy + s * 0.08f, s * (val.length() >= 4 ? 0.22f : 0.29f), valTf, vcol);
                text(c, unitLine, cx, gy + s * 0.2f, small, reg, MU);
                text(c, pid.kurz, cx, gy + rad * 0.98f, lab, med, TX2);
            }
        }
    }

    private void text(Canvas c, String s, float x, float y, float size, Typeface tf, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(tf);
        p.setTextSize(size);
        p.setColor(color);
        c.drawText(s, x, y, p);
    }
}
