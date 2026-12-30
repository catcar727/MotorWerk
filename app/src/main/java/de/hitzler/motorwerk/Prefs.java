package de.hitzler.motorwerk;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Einstellungen, die Handy und Android Auto gemeinsam nutzen. */
public final class Prefs {
    public static final String DEFAULT_CFG =
            "{\"tiles\":[{\"id\":\"0D\",\"s\":\"bogen\"},{\"id\":\"0C\",\"s\":\"bogen\"},{\"id\":\"05\",\"s\":\"bogen\"},{\"id\":\"KV\",\"s\":\"zahl\"},"
                    + "{\"id\":\"04\",\"s\":\"balken\"},{\"id\":\"42\",\"s\":\"zeiger\"},{\"id\":\"11\",\"s\":\"balken\"},{\"id\":\"2F\",\"s\":\"bogen\"}],"
                    + "\"accent\":\"#e8b04b\",\"perPage\":4,\"alerts\":true,\"autoDtc\":true,\"autoTrip\":true,\"night\":\"auto\",\"nightAccent\":\"#c8442f\",\"shift\":{\"on\":false,\"rpm\":3000}}";

    public static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("motorwerk", Context.MODE_PRIVATE);
    }

    public static JSONObject cfg(Context c) {
        try {
            JSONObject def = new JSONObject(DEFAULT_CFG);
            JSONObject o = new JSONObject(sp(c).getString("cfg", "{}"));
            java.util.Iterator<String> it = def.keys();
            while (it.hasNext()) { String k = it.next(); if (!o.has(k)) o.put(k, def.get(k)); }
            return o;
        } catch (Exception e) {
            try { return new JSONObject(DEFAULT_CFG); } catch (Exception x) { return new JSONObject(); }
        }
    }

    public static void setCfg(Context c, String json) {
        try { new JSONObject(json); sp(c).edit().putString("cfg", json).apply(); } catch (Exception ignored) {}
    }

    public static class Tile { public String id, style, color; /** Platz im Raster der Seite (4 Spalten, 2 Zeilen); w = 0: noch nicht gesetzt. */ public int x, y, w, h; /** Platz auf einer Quer-Seite (0 Leuchtband mit großem Wert, 1–5 Zeile unten); -1: noch keiner. */ public int q = -1; }

    public static List<Tile> tiles(JSONObject cfg) { return tiles(cfg.optJSONArray("tiles")); }

    /** Eine Seite im Autobild: 1 bis 4 Anzeigen und ihre Aufteilung ("raster" oder "fokus"). */
    public static class Page { public List<Tile> tiles = new ArrayList<>(); public String layout = "raster"; }

    /**
     * Die Seiten für Android Auto. Neu: frei zusammengestellt in auto.pages. Ältere Einstellungen kennen nur
     * eine Liste und „Anzeigen pro Seite“ – daraus werden die Seiten der Reihe nach gefüllt.
     */
    public static List<Page> autoPages(JSONObject cfg) {
        List<Page> out = new ArrayList<>();
        JSONObject a = cfg.optJSONObject("auto");
        JSONArray pg = a == null ? null : a.optJSONArray("pages");
        if (pg != null) {
            for (int i = 0; i < pg.length(); i++) {
                JSONObject o = pg.optJSONObject(i);
                if (o == null) continue;
                Page p = new Page();
                List<Tile> t = tiles(o.optJSONArray("tiles"));
                p.tiles = t.size() > COLS * ROWS ? new ArrayList<>(t.subList(0, COLS * ROWS)) : t;
                p.layout = o.optString("layout", "raster");
                place(p);
                if (!p.tiles.isEmpty()) out.add(p);
            }
            return out;
        }
        JSONArray t = a == null ? null : a.optJSONArray("tiles");
        List<Tile> all = t == null ? tiles(cfg) : tiles(t);
        int per = autoPerPage(cfg);
        for (int i = 0; i < all.size(); i += per) {
            Page p = new Page();
            p.tiles = new ArrayList<>(all.subList(i, Math.min(all.size(), i + per)));
            p.layout = autoLayout(cfg);
            place(p);
            out.add(p);
        }
        return out;
    }

    public static final int COLS = 4, ROWS = 2;

    /** Die sechs Plätze einer Quer-Seite; leere Plätze sind null. Anzeigen ohne Platz rücken auf den ersten freien. */
    public static Tile[] querSlots(List<Tile> tiles) {
        Tile[] s = new Tile[6];
        List<Tile> rest = new ArrayList<>();
        for (Tile t : tiles) { if (t.q >= 0 && t.q < 6 && s[t.q] == null) s[t.q] = t; else rest.add(t); }
        for (Tile t : rest) for (int i = 0; i < 6; i++) if (s[i] == null) { s[i] = t; break; }
        return s;
    }

    /** Stimmt der Platz jeder Anzeige (im Raster, ohne Überlappung)? */
    static boolean placed(Page p) {
        boolean[][] used = new boolean[COLS][ROWS];
        for (Tile t : p.tiles) {
            if (t.w < 1 || t.h < 1 || t.x < 0 || t.y < 0 || t.x + t.w > COLS || t.y + t.h > ROWS) return false;
            for (int i = t.x; i < t.x + t.w; i++) for (int j = t.y; j < t.y + t.h; j++) { if (used[i][j]) return false; used[i][j] = true; }
        }
        return true;
    }

    /** Fehlt der Platz (ältere Einstellungen) oder passt er nicht, wird die Seite nach Anzahl sinnvoll aufgeteilt. */
    static void place(Page p) {
        if (placed(p)) return;
        int n = p.tiles.size();
        boolean fokus = "fokus".equals(p.layout);
        int[][] r;
        if (n == 1) r = new int[][]{{0, 0, 4, 2}};
        else if (n == 2) r = new int[][]{{0, 0, 2, 2}, {2, 0, 2, 2}};
        else if (n == 3) r = new int[][]{{0, 0, 2, 2}, {2, 0, 2, 1}, {2, 1, 2, 1}};
        else if (n == 4 && fokus) r = new int[][]{{0, 0, 2, 2}, {2, 0, 2, 1}, {2, 1, 1, 1}, {3, 1, 1, 1}};
        else if (n == 4) r = new int[][]{{0, 0, 2, 1}, {2, 0, 2, 1}, {0, 1, 2, 1}, {2, 1, 2, 1}};
        else { r = new int[n][]; for (int i = 0; i < n; i++) r[i] = new int[]{i % COLS, i / COLS, 1, 1}; }
        for (int i = 0; i < n; i++) { Tile t = p.tiles.get(i); t.x = r[i][0]; t.y = r[i][1]; t.w = r[i][2]; t.h = r[i][3]; }
    }

    /** Aussehen im Auto: "klar", "cockpit" oder "karten". */
    public static String autoTheme(JSONObject cfg) { return auto(cfg).optString("theme", "klar"); }
    /** Tipp auf eine Anzeige im Auto: "zoom" (groß zeigen) oder "seite" (weiterblättern). */
    public static String autoTap(JSONObject cfg) { return auto(cfg).optString("tap", "zoom"); }

    /** Alle Anzeigen aller Auto-Seiten (für die Abfrage der Signale). */
    public static List<Tile> autoTiles(JSONObject cfg) {
        List<Tile> all = new ArrayList<>();
        for (Page p : autoPages(cfg)) all.addAll(p.tiles);
        return all;
    }

    /** Anzeigen pro Seite im Auto: 1 bis 4. */
    public static int autoPerPage(JSONObject cfg) {
        JSONObject a = cfg.optJSONObject("auto");
        int per = a != null && a.has("perPage") ? a.optInt("perPage", 4) : cfg.optInt("perPage", 4);
        return Math.max(1, Math.min(4, per));
    }

    /** "raster" (gleich große Felder) oder "fokus" (eine große Anzeige, die übrigen daneben). */
    public static String autoLayout(JSONObject cfg) {
        JSONObject a = cfg.optJSONObject("auto");
        return a == null ? "raster" : a.optString("layout", "raster");
    }

    private static JSONObject auto(JSONObject cfg) { JSONObject a = cfg.optJSONObject("auto"); return a == null ? new JSONObject() : a; }

    /** Leuchtband zur Drehzahl oben im Autobild. */
    public static boolean autoBand(JSONObject cfg) { return auto(cfg).optBoolean("band", false); }
    /** Seite (1 …), auf die im Stand bzw. bei Fahrt gewechselt wird; 0 = kein Wechsel. */
    public static int autoStandPage(JSONObject cfg) { return auto(cfg).optInt("standPage", 0); }
    public static int autoDrivePage(JSONObject cfg) { return auto(cfg).optInt("drivePage", 0); }

    public static boolean shiftOn(JSONObject cfg) { JSONObject s = cfg.optJSONObject("shift"); return s != null && s.optBoolean("on", false); }
    public static double shiftRpm(JSONObject cfg) { JSONObject s = cfg.optJSONObject("shift"); return s == null ? 3000 : Math.max(1200, s.optDouble("rpm", 3000)); }

    /** "auto" (wie das Auto es meldet), "an" oder "aus". */
    public static String night(JSONObject cfg) { return cfg.optString("night", "auto"); }

    private static List<Tile> tiles(JSONArray a) {
        List<Tile> l = new ArrayList<>();
        if (a == null) return l;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Tile t = new Tile();
            t.id = o.optString("id");
            t.style = o.optString("s", "bogen");
            t.color = o.optString("c", "auto");
            t.x = o.optInt("x", 0); t.y = o.optInt("y", 0); t.w = o.optInt("w", 0); t.h = o.optInt("h", 0); t.q = o.optInt("q", -1);
            if (de.hitzler.motorwerk.obd.Pids.get(t.id) != null) l.add(t);
        }
        return l;
    }

    public static String device(Context c) { return sp(c).getString("dev", ""); }
    public static String deviceName(Context c) { return sp(c).getString("devName", ""); }
    /** Bluetooth-Geräte, deren Verbindung MotorWerk startet: [{a: Adresse, n: Name}]. */
    public static JSONArray carBtList(Context c) {
        try {
            String j = sp(c).getString("carBtList", null);
            if (j != null) return new JSONArray(j);
            String old = sp(c).getString("carBt", "");
            JSONArray a = new JSONArray();
            if (!old.isEmpty()) a.put(new JSONObject().put("a", old).put("n", sp(c).getString("carBtName", old)));
            return a;
        } catch (Exception e) { return new JSONArray(); }
    }

    /** Die letzten 0–100-Messungen, neueste zuerst: [{t: Zeitpunkt, s: Sekunden}]. */
    public static JSONArray sprints(Context c) {
        try { return new JSONArray(sp(c).getString("sprints", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    public static void addSprint(Context c, double s) {
        try {
            JSONArray old = sprints(c), neu = new JSONArray();
            neu.put(new JSONObject().put("t", System.currentTimeMillis()).put("s", Math.round(s * 10) / 10.0));
            for (int i = 0; i < old.length() && i < 19; i++) neu.put(old.get(i));
            sp(c).edit().putString("sprints", neu.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static void clearSprints(Context c) { sp(c).edit().remove("sprints").apply(); }

    public static float carAspect(Context c) { return sp(c).getFloat("carAspect", 0f); }
    public static void setCarAspect(Context c, float a) { if (Math.abs(carAspect(c) - a) > 0.01f) sp(c).edit().putFloat("carAspect", a).apply(); }

    public static boolean le(Context c) { return "le".equals(sp(c).getString("devType", "spp")); }
    public static boolean demo(Context c) { return sp(c).getBoolean("demo", false); }

    private Prefs() {}
}
