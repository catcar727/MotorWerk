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
        private double durAcc = 0;
        public int pauses = 0;

        /** Nach einer Unterbrechung (Zündung kurz aus) dieselbe Fahrt fortsetzen. */
        void resume() { lastT = System.currentTimeMillis(); lastV = Double.NaN; stillSince = 0; pauses++; }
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
            durAcc += dt;
            dur = (int) Math.round(durAcc);   // nur aktive Zeit, Pausen zählen nicht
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
                double ld = Drive.peak("XL"), oil = Drive.peak("XO");
                if (!Double.isNaN(ld)) o.put("ldMax", Math.round(ld * 100) / 100.0);
                if (!Double.isNaN(oil)) o.put("oilMax", Math.round(oil));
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

    private static double d(String x) {
        if (x == null || x.isEmpty()) return Double.NaN;
        try { return Double.parseDouble(x); } catch (Exception e) { return Double.NaN; }
    }

    private static List<String[]> rows(File csv) {
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new FileReader(csv))) {
            String l = r.readLine();
            while ((l = r.readLine()) != null) { String[] c = l.split(",", -1); if (c.length >= 9) rows.add(c); }
        } catch (Exception ignored) {}
        return rows;
    }

    /** Rechnet die Zusammenfassung aus den Messpunkten neu (für zusammengelegte und aufgeteilte Fahrten). */
    static JSONObject summarize(List<String[]> rows, long id, long end, boolean demo, int parts) {
        double dist = 0, fuel = 0, vmax = 0, rpmMax = 0, tempMax = Double.NaN, lastV = Double.NaN, prevT = -1, lastEvent = -10, durS = 0, moving = 0, idle = 0;
        int brakes = 0, accels = 0, gps = 0;
        for (String[] c : rows) {
            double t = d(c[0]);
            double gap = prevT < 0 ? 1 : t - prevT;
            boolean joint = gap > 8 || gap < 0;     // Nahtstelle zwischen zusammengelegten Abschnitten
            double dt = joint ? 1 : Math.min(5, gap);
            prevT = t;
            durS += dt;
            double v = d(c[3]), rpm = d(c[4]), cool = d(c[7]), lph = d(c[8]);
            if (joint) lastV = Double.NaN;
            if (!Double.isNaN(v)) {
                dist += v * dt / 3600.0;
                if (v > vmax) vmax = v;
                if (v > 1) moving += dt; else idle += dt;
                if (!Double.isNaN(lastV) && dt > 0.3 && t - lastEvent > 3) {
                    double a = (v - lastV) / 3.6 / dt;
                    if (a < -3.5) { brakes++; lastEvent = t; } else if (a > 3.0) { accels++; lastEvent = t; }
                }
                lastV = v;
            }
            if (!Double.isNaN(rpm) && rpm > rpmMax) rpmMax = rpm;
            if (!Double.isNaN(cool) && (Double.isNaN(tempMax) || cool > tempMax)) tempMax = cool;
            if (!Double.isNaN(lph)) fuel += lph * dt / 3600.0;
            if (!c[1].isEmpty() && !c[2].isEmpty()) gps++;
        }
        JSONObject o = new JSONObject();
        try {
            o.put("id", id); o.put("end", end); o.put("done", true); o.put("demo", demo);
            o.put("dur", Math.round(durS)); o.put("dist", Math.round(dist * 100) / 100.0);
            o.put("vmax", Math.round(vmax)); o.put("vavg", moving > 0 ? Math.round(dist / (moving / 3600.0)) : 0);
            o.put("rpmMax", Math.round(rpmMax)); o.put("fuel", Math.round(fuel * 100) / 100.0);
            o.put("kv", dist > 0.3 && fuel > 0 ? Math.round(fuel / dist * 1000) / 10.0 : JSONObject.NULL);
            o.put("brakes", brakes); o.put("accels", accels); o.put("idle", Math.round(idle));
            o.put("gps", gps > 5); o.put("points", rows.size());
            o.put("tempMax", Double.isNaN(tempMax) ? JSONObject.NULL : Math.round(tempMax));
            if (parts > 1) o.put("parts", parts);
        } catch (Exception ignored) {}
        return o;
    }

    private static void write(File dir, long id, List<String[]> rows, JSONObject sum) throws Exception {
        File tmp = new File(dir, id + ".csv.tmp");
        try (BufferedWriter w = new BufferedWriter(new FileWriter(tmp))) {
            w.write(HEAD); w.newLine();
            for (String[] c : rows) { w.write(String.join(",", c)); w.newLine(); }
        }
        File csv = new File(dir, id + ".csv");
        csv.delete();
        if (!tmp.renameTo(csv)) throw new Exception("Datei ließ sich nicht schreiben");
        try (FileWriter fw = new FileWriter(new File(dir, id + ".json"))) { fw.write(sum.toString()); }
    }

    /** Legt mehrere Fahrten zeitlich sortiert zu einer zusammen. Liefert die Kennung der neuen Fahrt oder 0. */
    public static synchronized long merge(File dir, long[] ids) {
        try {
            if (ids.length < 2) return 0;
            long[] s = ids.clone();
            Arrays.sort(s);
            List<String[]> all = new ArrayList<>();
            boolean demo = true;
            long end = 0;
            int parts = 0;
            double offset = 0;
            for (long id : s) {
                List<String[]> r = rows(new File(dir, id + ".csv"));
                if (r.isEmpty()) continue;
                JSONObject o;
                try { o = new JSONObject(read(new File(dir, id + ".json"))); } catch (Exception e) { o = new JSONObject(); }
                if (!o.optBoolean("demo", false)) demo = false;
                parts += Math.max(1, o.optInt("parts", 1));
                end = Math.max(end, o.optLong("end", id));
                double first = d(r.get(0)[0]), last = first;
                for (String[] c : r) {
                    double t = d(c[0]);
                    last = t;
                    String[] n = c.clone();
                    n[0] = String.valueOf(Math.round(offset + (t - first)));
                    all.add(n);
                }
                offset += (last - first) + 10;   // 10 s Abstand markiert die Nahtstelle
            }
            if (all.isEmpty()) return 0;
            long id = s[0];
            write(dir, id, all, summarize(all, id, end, demo, parts));
            for (int i = 1; i < s.length; i++) delete(dir, s[i]);
            return id;
        } catch (Exception e) { return 0; }
    }

    /** Teilt eine Fahrt bei Sekunde at in zwei Fahrten. */
    public static synchronized boolean split(File dir, long id, double at) {
        try {
            List<String[]> r = rows(new File(dir, id + ".csv"));
            JSONObject o;
            try { o = new JSONObject(read(new File(dir, id + ".json"))); } catch (Exception e) { o = new JSONObject(); }
            List<String[]> a = new ArrayList<>(), b = new ArrayList<>();
            double bFirst = Double.NaN;
            for (String[] c : r) {
                double t = d(c[0]);
                if (t < at) a.add(c);
                else {
                    if (Double.isNaN(bFirst)) bFirst = t;
                    String[] n = c.clone();
                    n[0] = String.valueOf(Math.round(t - bFirst));
                    b.add(n);
                }
            }
            if (a.size() < 5 || b.size() < 5) return false;
            boolean demo = o.optBoolean("demo", false);
            long end = o.optLong("end", id);
            JSONObject sb = summarize(b, 0, end, demo, 1);
            long idB = Math.max(id + 1, end - sb.optLong("dur") * 1000);
            while (new File(dir, idB + ".csv").exists()) idB++;
            sb.put("id", idB);
            write(dir, idB, b, sb);
            write(dir, id, a, summarize(a, id, idB, demo, 1));
            return true;
        } catch (Exception e) { return false; }
    }

    public static void delete(File dir, long id) {
        new File(dir, id + ".csv").delete();
        new File(dir, id + ".json").delete();
    }

    private Trips() {}
}
