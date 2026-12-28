package de.hitzler.motorwerk.car;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import de.hitzler.motorwerk.Hub;
import de.hitzler.motorwerk.Prefs;
import de.hitzler.motorwerk.obd.Pid;
import de.hitzler.motorwerk.obd.Pids;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Zeichnet die Anzeigen für Android Auto direkt auf die Fläche des Autodisplays. */
public final class GaugeRenderer {
    private static final int BG = Color.BLACK, TX = Color.WHITE, TX2 = 0xffc9c9c9, MU = 0xff7d7d7d, LINE = 0xff2c2c2c, RED = 0xffe5674f;
    private static final float START = 135f, SWEEP = 270f;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface reg = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final RectF oval = new RectF();

    public static int pages(JSONObject cfg) {
        int n = Prefs.tiles(cfg).size();
        int per = perPage(cfg);
        return Math.max(1, (n + per - 1) / per);
    }

    private static int perPage(JSONObject cfg) {
        int per = cfg.optInt("perPage", 4);
        return per == 2 || per == 3 || per == 6 ? per : 4;
    }

    private static int accent(JSONObject cfg) {
        try { return Color.parseColor(cfg.optString("accent", "#e8b04b")); } catch (Exception e) { return 0xffe8b04b; }
    }

    /**
     * @param area sichtbarer Bereich (ohne Leisten des Autos); null = ganze Fläche
     * @param dp   Pixel pro dp
     */
    public void draw(Canvas c, int w, int h, Rect area, float dp, JSONObject cfg, int page) {
        c.drawColor(BG);
        Rect a = area == null || area.width() < 50 || area.height() < 50 ? new Rect(0, 0, w, h) : area;
        float pad = 10 * dp;
        float left = a.left + pad, top = a.top + pad, right = a.right - pad, bottom = a.bottom - pad;
        int acc = accent(cfg);
        long now = System.currentTimeMillis();

        // Kopfzeile: Status links, Seitenpunkte rechts
        float headH = 26 * dp;
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(reg);
        p.setTextSize(14 * dp);
        p.setTextAlign(Paint.Align.LEFT);
        boolean on = Hub.state == Hub.CONNECTED;
        String status;
        boolean alert = now - Hub.lastAlertTime < 9000 && !Hub.lastAlert.isEmpty();
        if (alert) { status = Hub.lastAlert; p.setColor(RED); }
        else {
            status = on ? (Hub.demo ? "MotorWerk · Demo" : "MotorWerk") : Hub.state == Hub.CONNECTING ? "Verbinde …" : "Nicht verbunden";
            p.setColor(on ? TX2 : MU);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(alert ? RED : on ? acc : MU);
        c.drawCircle(left + 4 * dp, top + headH / 2, 3.2f * dp, p);
        p.setColor(alert ? RED : on ? TX2 : MU);
        c.drawText(ellip(status, right - left - 150 * dp), left + 14 * dp, top + headH / 2 + 5 * dp, p);
        int pages = pages(cfg);
        if (pages > 1 && on) {
            // Seitenpunkte unten mittig – oben rechts liegt die Aktionsleiste von Android Auto
            float px = (left + right) / 2 - (pages - 1) * 7 * dp;
            for (int i = 0; i < pages; i++) {
                p.setColor(i == page % pages ? TX : LINE);
                c.drawCircle(px + i * 14 * dp, bottom - 4 * dp, 3.2f * dp, p);
            }
            bottom -= 14 * dp;
        }
        top += headH + 4 * dp;

        if (!on) {
            drawIdle(c, left, top, right, bottom, dp, acc);
            return;
        }
        List<Prefs.Tile> tiles = Prefs.tiles(cfg);
        if (tiles.isEmpty()) {
            center(c, "Keine Anzeigen gewählt", "In MotorWerk am Handy unter Live › Anzeigen bearbeiten", left, top, right, bottom, dp);
            return;
        }
        int per = perPage(cfg);
        int first = (page % pages) * per;
        int n = Math.min(per, tiles.size() - first);
        float aw = right - left, ah = bottom - top;
        int cols, rows;
        if (n <= 3) { cols = n; rows = 1; }
        else if (n == 4) { if (aw / ah > 2.6f) { cols = 4; rows = 1; } else { cols = 2; rows = 2; } }
        else { cols = 3; rows = 2; }
        if (rows == 1 && aw / ah < 0.9f) { rows = cols; cols = 1; }
        float cw = aw / cols, ch = ah / rows;
        for (int i = 0; i < n; i++) {
            Prefs.Tile t = tiles.get(first + i);
            float x = left + (i % cols) * cw, y = top + (i / cols) * ch;
            tile(c, t, x, y, cw, ch, dp, acc);
        }
    }

    private String ellip(String s, float maxW) {
        if (p.measureText(s) <= maxW) return s;
        while (s.length() > 4 && p.measureText(s + "…") > maxW) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private void center(Canvas c, String t1, String t2, float l, float t, float r, float b, float dp) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(light);
        p.setTextSize(26 * dp);
        p.setColor(TX);
        c.drawText(t1, (l + r) / 2, (t + b) / 2, p);
        p.setTypeface(reg);
        p.setTextSize(14 * dp);
        p.setColor(MU);
        c.drawText(ellip(t2, r - l), (l + r) / 2, (t + b) / 2 + 26 * dp, p);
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
        String sub = Hub.state == Hub.CONNECTING ? Hub.msg : Hub.state == Hub.ERROR ? Hub.msg : "Adapter einstecken, Zündung an – MotorWerk verbindet sich von selbst";
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(light);
        p.setTextSize(24 * dp);
        p.setColor(TX);
        c.drawText(Hub.state == Hub.CONNECTING ? "Verbinde …" : "Nicht verbunden", cx, cy + rad + 40 * dp, p);
        p.setTypeface(reg);
        p.setTextSize(14 * dp);
        p.setColor(MU);
        c.drawText(ellip(sub == null ? "" : sub, r - l), cx, cy + rad + 64 * dp, p);
    }

    private static String fmt(Pid pid, double v) {
        if (Double.isNaN(v)) return "–";
        return String.format(Locale.GERMANY, "%." + pid.digits + "f", v);
    }

    private void tile(Canvas c, Prefs.Tile t, float x, float y, float w, float h, float dp, int acc) {
        Pid pid = Pids.get(t.id);
        double v = Hub.get(t.id, Hub.fresh(t.id));
        double frac = Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, (v - pid.min) / (pid.max - pid.min)));
        boolean warn = !Double.isNaN(v) && ((!Double.isNaN(pid.warnHi) && v > pid.warnHi) || (!Double.isNaN(pid.warnLo) && v < pid.warnLo));
        int col = warn ? RED : acc;
        String val = fmt(pid, v);
        float cx = x + w / 2, cy = y + h / 2;
        float s = Math.min(w, h) * 0.86f;
        p.setStrokeCap(Paint.Cap.ROUND);
        switch (t.style) {
            case "zeiger": {
                float rad = s * 0.44f;
                float gy = cy - s * 0.02f;
                p.setStyle(Paint.Style.STROKE);
                for (int i = 0; i <= 10; i++) {
                    double ang = Math.toRadians(START + SWEEP * i / 10.0);
                    float r1 = rad, r2 = rad - (i % 5 == 0 ? s * 0.07f : s * 0.04f);
                    p.setStrokeWidth((i % 5 == 0 ? 2.2f : 1.4f) * dp);
                    p.setColor(i / 10.0 <= frac + 0.001 ? TX2 : LINE);
                    c.drawLine(cx + (float) Math.cos(ang) * r1, gy + (float) Math.sin(ang) * r1, cx + (float) Math.cos(ang) * r2, gy + (float) Math.sin(ang) * r2, p);
                }
                double ang = Math.toRadians(START + SWEEP * frac);
                p.setStrokeWidth(3 * dp);
                p.setColor(col);
                c.drawLine(cx, gy, cx + (float) Math.cos(ang) * rad * 0.78f, gy + (float) Math.sin(ang) * rad * 0.78f, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(TX);
                c.drawCircle(cx, gy, 4 * dp, p);
                text(c, val, cx, gy + rad * 0.62f, s * 0.19f, light, warn ? RED : TX);
                text(c, pid.kurz + (pid.unit.isEmpty() ? "" : " · " + pid.unit), cx, gy + rad * 0.62f + s * 0.12f, Math.max(12 * dp, s * 0.075f), reg, MU);
                break;
            }
            case "balken": {
                float bw = w * 0.74f, bx = cx - bw / 2;
                text(c, pid.kurz, cx, cy - s * 0.26f, Math.max(12 * dp, s * 0.085f), med, TX2);
                text(c, val, cx, cy + s * 0.06f, s * 0.3f, light, warn ? RED : TX);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(4 * dp, s * 0.035f));
                p.setColor(LINE);
                float by = cy + s * 0.2f;
                c.drawLine(bx, by, bx + bw, by, p);
                if (frac > 0.005) { p.setColor(col); c.drawLine(bx, by, bx + bw * (float) frac, by, p); }
                text(c, pid.unit, cx, by + s * 0.13f, Math.max(12 * dp, s * 0.075f), reg, MU);
                break;
            }
            case "zahl": {
                text(c, pid.kurz, cx, cy - s * 0.24f, Math.max(12 * dp, s * 0.085f), med, TX2);
                text(c, val, cx, cy + s * 0.12f, s * 0.38f, light, warn ? RED : TX);
                text(c, pid.unit, cx, cy + s * 0.28f, Math.max(12 * dp, s * 0.08f), reg, MU);
                break;
            }
            default: { // bogen
                float sw = Math.max(5 * dp, s * 0.06f);
                float rad = s * 0.46f - sw / 2;
                float gy = cy + s * 0.03f;
                oval.set(cx - rad, gy - rad, cx + rad, gy + rad);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(sw);
                p.setColor(LINE);
                c.drawArc(oval, START, SWEEP, false, p);
                if (frac > 0.004) { p.setColor(col); c.drawArc(oval, START, SWEEP * (float) frac, false, p); }
                text(c, val, cx, gy + s * 0.07f, s * (val.length() >= 4 ? 0.2f : 0.27f), light, warn ? RED : TX);
                text(c, pid.unit, cx, gy + s * 0.19f, Math.max(11 * dp, s * 0.07f), reg, MU);
                text(c, pid.kurz, cx, gy + rad * 0.98f, Math.max(12 * dp, s * 0.08f), med, TX2);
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
