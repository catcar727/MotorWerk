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
                    + "\"accent\":\"#e8b04b\",\"perPage\":4,\"alerts\":true,\"autoDtc\":true,\"autoTrip\":true,\"night\":\"auto\"}";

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

    public static class Tile { public String id, style; }

    public static List<Tile> tiles(JSONObject cfg) {
        List<Tile> l = new ArrayList<>();
        JSONArray a = cfg.optJSONArray("tiles");
        if (a == null) return l;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Tile t = new Tile();
            t.id = o.optString("id");
            t.style = o.optString("s", "bogen");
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

    public static boolean le(Context c) { return "le".equals(sp(c).getString("devType", "spp")); }
    public static boolean demo(Context c) { return sp(c).getBoolean("demo", false); }

    private Prefs() {}
}
