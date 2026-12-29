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
    private final RectF oval = new RectF();

    public static int pages(JSONObject cfg) {
        int n = Prefs.autoTiles(cfg).size();
        int per = Prefs.autoPerPage(cfg);
        return Math.max(1, (n + per - 1) / per);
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
        List<Prefs.Tile> tiles = Prefs.autoTiles(cfg);
        if (tiles.isEmpty()) {
            center(c, "Keine Anzeigen gewählt", "In MotorWerk am Handy unter Live › Android Auto", left, top, right, bottom, dp);
            return;
        }
        int per = Prefs.autoPerPage(cfg);
        int pages = pages(cfg);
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
        int first = (page % pages) * per;
        int n = Math.min(per, tiles.size() - first);
        float aw = right - left, ah = bottom - top;
        if ("fokus".equals(Prefs.autoLayout(cfg)) && n >= 2 && aw > ah) {
            // Eine große Anzeige links, die übrigen rechts untereinander
            float bw = aw * (n == 2 ? 0.62f : 0.58f);
            tile(c, tiles.get(first), left, top, bw, ah, dp, acc);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1 * dp); p.setColor(DIM);
            c.drawLine(left + bw, top + ah * 0.08f, left + bw, bottom - ah * 0.08f, p);
            float rh = ah / (n - 1);
            for (int i = 1; i < n; i++) tile(c, tiles.get(first + i), left + bw, top + (i - 1) * rh, aw - bw, rh, dp, acc);
            return;
        }
        int cols, rows;
        if (n == 1) { cols = 1; rows = 1; }
        else if (n == 2) { if (aw >= ah) { cols = 2; rows = 1; } else { cols = 1; rows = 2; } }
        else if (n == 3) { if (aw / ah > 1.25f) { cols = 3; rows = 1; } else { cols = 1; rows = 3; } }
        else { if (aw / ah > 2.9f) { cols = 4; rows = 1; } else { cols = 2; rows = 2; } }
        float cw = aw / cols, ch = ah / rows;
        for (int i = 0; i < n; i++) tile(c, tiles.get(first + i), left + (i % cols) * cw, top + (i / cols) * ch, cw, ch, dp, acc);
    }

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
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(7 * dp);
        for (int i = 0; i < n; i++) {
            int col = i < n * 0.5 ? OK : i < n * 0.8 ? acc : RED;
            if (over) col = RED;
            p.setColor(i < lit && !blinkOff ? col : DIM);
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

    private void tile(Canvas c, Prefs.Tile t, float x, float y, float w, float h, float dp, int acc) {
        Pid pid = Pids.get(t.id);
        double v = Hub.get(t.id, Hub.fresh(t.id));
        boolean has = !Double.isNaN(v);
        double frac = has ? Math.max(0, Math.min(1, (v - pid.min) / (pid.max - pid.min))) : 0;
        boolean warn = has && ((!Double.isNaN(pid.warnHi) && v > pid.warnHi) || (!Double.isNaN(pid.warnLo) && v < pid.warnLo));
        int col = warn ? RED : acc;
        int vcol = warn ? RED : has ? TX : MU;
        String val = fmt(pid, v);
        float cx = x + w / 2, cy = y + h / 2;
        float s = Math.min(w, h) * 0.95f;
        float small = Math.max(13 * dp, s * 0.07f), lab = Math.max(14 * dp, s * 0.075f);
        String unitLine = pid.unit;
        p.setStrokeCap(Paint.Cap.ROUND);
        switch (t.style) {
            case "tacho": {
                // Klassisches Rundinstrument: Skala mit Zahlen, roter Bereich, Zeiger, Wert unten
                float rad = s * 0.47f, gy = cy + s * 0.02f;
                boolean k = pid.max >= 2000;
                double div = k ? 1000 : 1;
                double step = niceStep((pid.max - pid.min) / 6.0);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.BUTT);
                oval.set(cx - rad, gy - rad, cx + rad, gy + rad);
                p.setStrokeWidth(1.6f * dp); p.setColor(LINE);
                c.drawArc(oval, START, SWEEP, false, p);
                if (!Double.isNaN(pid.warnHi) && pid.warnHi < pid.max) {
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
                    float r2 = rad - (major ? s * 0.07f : s * 0.04f);
                    c.drawLine(ax(cx, rad, deg), ay(gy, rad, deg), ax(cx, r2, deg), ay(gy, r2, deg), p);
                    if (major) {
                        double shown = tv / div;
                        String ls = Math.abs(shown - Math.round(shown)) < 1e-6 ? String.valueOf(Math.round(shown)) : String.format(Locale.GERMANY, "%.1f", shown);
                        float lr = rad - s * 0.135f;
                        text(c, ls, ax(cx, lr, deg), ay(gy, lr, deg) + s * 0.022f, s * 0.062f, reg, TX2);
                    }
                }
                double deg = START + SWEEP * frac;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(3 * dp, s * 0.014f)); p.setColor(col);
                c.drawLine(ax(cx, -s * 0.06f, deg), ay(gy, -s * 0.06f, deg), ax(cx, rad * 0.82f, deg), ay(gy, rad * 0.82f, deg), p);
                p.setStyle(Paint.Style.FILL); p.setColor(TX);
                c.drawCircle(cx, gy, s * 0.028f, p);
                p.setColor(BG);
                c.drawCircle(cx, gy, s * 0.012f, p);
                text(c, val, cx, gy + rad * 0.56f, s * 0.15f, light, vcol);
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
                    p.setColor(i / 20.0 <= frac + 0.001 ? (major ? TX : TX2) : LINE);
                    c.drawLine(ax(cx, rad, ang), ay(gy, rad, ang), ax(cx, r2, ang), ay(gy, r2, ang), p);
                }
                double ang = START + SWEEP * frac;
                p.setStrokeWidth(Math.max(3 * dp, s * 0.014f));
                p.setColor(col);
                c.drawLine(cx, gy, ax(cx, rad * 0.8f, ang), ay(gy, rad * 0.8f, ang), p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(TX);
                c.drawCircle(cx, gy, s * 0.022f, p);
                text(c, val, cx, gy + rad * 0.66f, s * 0.18f, light, vcol);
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
                    p.setColor(i < lit ? (hot || warn ? RED : acc) : (hot ? 0xff3a1f1a : DIM));
                    c.drawArc(oval, START + i * each + gap / 2, each - gap, false, p);
                }
                p.setStrokeCap(Paint.Cap.ROUND);
                text(c, val, cx, gy + s * 0.075f, s * (val.length() >= 4 ? 0.21f : 0.28f), light, vcol);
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
                if (frac > 0.004) { p.setColor(col); c.drawArc(oval, -90, 360 * (float) frac, false, p); }
                text(c, pid.kurz, cx, cy - s * 0.17f, lab, med, TX2);
                text(c, val, cx, cy + s * 0.09f, s * (val.length() >= 4 ? 0.22f : 0.3f), light, vcol);
                text(c, unitLine, cx, cy + s * 0.21f, small, reg, MU);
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
                p.setTypeface(light); p.setTextSize(numSize); p.setColor(vcol);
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
                    p.setStrokeWidth(Math.max(2.4f * dp, s * 0.01f)); p.setColor(col);
                    float px = 0, py = 0;
                    for (int i = 0; i < hi.length; i++) {
                        float qx = bx + bw * (i + (90 - hi.length)) / 89f;
                        float qy = base - (hi[i] - lo) / span * (base - gTop) * 0.92f - (base - gTop) * 0.04f;
                        if (i > 0) c.drawLine(px, py, qx, qy, p);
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
                text(c, val, cx, cy + s * 0.07f, s * 0.32f, light, vcol);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(5 * dp, s * 0.035f));
                p.setColor(DIM);
                float by = cy + s * 0.21f;
                c.drawLine(bx, by, bx + bw, by, p);
                if (frac > 0.005) { p.setColor(col); c.drawLine(bx, by, bx + bw * (float) frac, by, p); }
                text(c, unitLine, cx, by + s * 0.13f, small, reg, MU);
                break;
            }
            case "zahl": {
                text(c, pid.kurz, cx, cy - s * 0.25f, lab, med, TX2);
                text(c, val, cx, cy + s * 0.14f, s * (val.length() >= 5 ? 0.34f : 0.42f), light, vcol);
                text(c, unitLine, cx, cy + s * 0.3f, small, reg, MU);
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
                if (frac > 0.004) { p.setColor(col); c.drawArc(oval, START, SWEEP * (float) frac, false, p); }
                text(c, val, cx, gy + s * 0.08f, s * (val.length() >= 4 ? 0.22f : 0.29f), light, vcol);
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
