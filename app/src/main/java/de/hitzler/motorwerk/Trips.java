package de.hitzler.motorwerk;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Fahrtenaufzeichnung: ein Messpunkt pro Sekunde als CSV, Zusammenfassung als JSON. */
public final class Trips {
    public static final String HEAD = "t_s,lat,lon,tempo_kmh,drehzahl,last_pct,drossel_pct,kuehlmittel_c,verbrauch_lh";

    /** Laufende Fahrt. */
    public static final class Live {
        public final long id;
        public final boolean demo;
        public double dist, fuel, vmax, rpmMax, tempMax = Double.NaN;
        public int dur, moving, idle, brakes, accels, points, gpsPoints;
        private double lastV = Double.NaN;
        private long lastEvent = 0, lastT = 0, lastSave = 0, stillSince = 0;
        private double lastLat = Double.NaN, lastLon = Double.NaN;
        private BufferedWriter w;
        private final File dir;

        Live(File dir, boolean demo) {
            this.dir = dir; this.demo = demo;
            id = System.currentTimeMillis();
            lastT = id;
            try {
                dir.mkdirs();
                w = new BufferedWriter(new FileWriter(new File(dir, id + ".csv")));
                w.write(HEAD); w.newLine();
            } catch (Exception ignored) {}
        }

        private static String f(double v, int d) { return Double.isNaN(v) ? "" : String.format(Locale.US, "%." + d + "f", v); }

        /** Einmal pro Sekunde aufrufen. Liefert true, wenn die Fahrt wegen Stillstand enden soll. */
        boolean sample(double v, double rpm, double load, double thr, double cool, double lph, double lat, double lon) {
            long now = System.currentTimeMillis();
            double dt = Math.min(5, (now - lastT) / 1000.0);
            lastT = now;
            dur = (int) ((now - id) / 1000);
            if (!Double.isNaN(v)) {
                dist += v * dt / 3600.0;
                if (v > vmax) vmax = v;
                if (v > 1) moving += Math.round(dt); else idle += Math.round(dt);
                if (!Double.isNaN(lastV) && dt > 0.3 && now - lastEvent > 3000) {
                    double a = (v - lastV) / 3.6 / dt;
                    if (a < -3.5) { brakes++; lastEvent = now; }
                    else if (a > 3.0) { accels++; lastEvent = now; }
                }
                lastV = v;
            }
            if (!Double.isNaN(rpm) && rpm > rpmMax) rpmMax = rpm;
            if (!Double.isNaN(cool) && (Double.isNaN(tempMax) || cool > tempMax)) tempMax = cool;
            if (!Double.isNaN(lph)) fuel += lph * dt / 3600.0;
            if (!Double.isNaN(lat)) { gpsPoints++; lastLat = lat; lastLon = lon; }
            points++;
            try {
                if (w != null) {
                    w.write(dur + "," + f(lat, 6) + "," + f(lon, 6) + "," + f(v, 0) + "," + f(rpm, 0) + "," + f(load, 0) + "," + f(thr, 0) + "," + f(cool, 0) + "," + f(lph, 2));
                    w.newLine();
                    if (now - lastSave > 20000) { lastSave = now; w.flush(); writeSummary(false); }
                }
            } catch (Exception ignored) {}
            boolean still = (Double.isNaN(v) || v < 1) && (Double.isNaN(rpm) || rpm < 100);
            if (!still) stillSince = 0; else if (stillSince == 0) stillSince = now;
            return stillSince != 0 && now - stillSince > 5 * 60000;
        }

        JSONObject summary(boolean done) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id); o.put("end", lastT); o.put("done", done); o.put("demo", demo);
                o.put("dur", dur); o.put("dist", Math.round(dist * 100) / 100.0);
                o.put("vmax", Math.round(vmax)); o.put("vavg", moving > 0 ? Math.round(dist / (moving / 3600.0)) : 0);
                o.put("rpmMax", Math.round(rpmMax)); o.put("fuel", Math.round(fuel * 100) / 100.0);
                o.put("kv", dist > 0.3 && fuel > 0 ? Math.round(fuel / dist * 1000) / 10.0 : JSONObject.NULL);
                o.put("brakes", brakes); o.put("accels", accels); o.put("idle", idle);
                o.put("gps", gpsPoints > 5); o.put("points", points);
                o.put("tempMax", Double.isNaN(tempMax) ? JSONObject.NULL : Math.round(tempMax));
            } catch (Exception ignored) {}
            return o;
        }

        private void writeSummary(boolean done) {
            try (FileWriter fw = new FileWriter(new File(dir, id + ".json"))) { fw.write(summary(done).toString()); } catch (Exception ignored) {}
        }

        void finish() {
            try { if (w != null) { w.flush(); w.close(); } } catch (Exception ignored) {}
            w = null;
            // Sehr kurze Fahrten verwerfen
            if (dur < 45 || (dist < 0.15 && rpmMax < 300)) {
                new File(dir, id + ".csv").delete();
                new File(dir, id + ".json").delete();
            } else writeSummary(true);
        }
    }

    public static File dir(android.content.Context c) { return new File(c.getFilesDir(), "trips"); }

    public static JSONArray list(File dir) {
        JSONArray a = new JSONArray();
        File[] fs = dir.listFiles((d, n) -> n.endsWith(".json"));
        if (fs == null) return a;
        Arrays.sort(fs, (x, y) -> y.getName().compareTo(x.getName()));
        for (File f : fs) {
            try { a.put(new JSONObject(read(f))); } catch (Exception ignored) {}
        }
        return a;
    }

    static String read(File f) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            char[] b = new char[8192]; int n;
            while ((n = r.read(b)) > 0) sb.append(b, 0, n);
        }
        return sb.toString();
    }

    /** Zusammenfassung plus ausgedünnte Messreihen (höchstens ~700 Punkte) für die Detailansicht. */
    public static JSONObject detail(File dir, long id) {
        JSONObject o;
        try { o = new JSONObject(read(new File(dir, id + ".json"))); } catch (Exception e) { o = new JSONObject(); }
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(dir, id + ".csv")))) {
            String l = r.readLine();
            while ((l = r.readLine()) != null) rows.add(l.split(",", -1));
        } catch (Exception ignored) {}
        int step = Math.max(1, rows.size() / 700);
        JSONArray t = new JSONArray(), lat = new JSONArray(), lon = new JSONArray(), v = new JSONArray(), rpm = new JSONArray(),
                load = new JSONArray(), thr = new JSONArray(), cool = new JSONArray(), lph = new JSONArray();
        try {
            for (int i = 0; i < rows.size(); i += step) {
                String[] c = rows.get(i);
                if (c.length < 9) continue;
                t.put(num(c[0])); lat.put(num(c[1])); lon.put(num(c[2])); v.put(num(c[3])); rpm.put(num(c[4]));
                load.put(num(c[5])); thr.put(num(c[6])); cool.put(num(c[7])); lph.put(num(c[8]));
            }
            o.put("t", t); o.put("lat", lat); o.put("lon", lon); o.put("v", v); o.put("rpm", rpm);
            o.put("load", load); o.put("thr", thr); o.put("cool", cool); o.put("lph", lph);
        } catch (Exception ignored) {}
        return o;
    }

    private static Object num(String s) {
        if (s == null || s.isEmpty()) return JSONObject.NULL;
        try { return Double.parseDouble(s); } catch (Exception e) { return JSONObject.NULL; }
    }

    public static void delete(File dir, long id) {
        new File(dir, id + ".csv").delete();
        new File(dir, id + ".json").delete();
    }

    private Trips() {}
}
