package de.hitzler.motorwerk;

import de.hitzler.motorwerk.obd.Dtc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Gemeinsamer Zustand für Dienst, Handy-Oberfläche und Android Auto. */
public final class Hub {
    public static final int OFF = 0, CONNECTING = 1, CONNECTED = 2, ERROR = 3;
    public static volatile int state = OFF;
    public static volatile String msg = "";
    public static volatile String adapter = "", protoName = "", vin = "";
    public static volatile boolean demo = false;

    public static final Map<String, Double> val = new ConcurrentHashMap<>();
    public static final Map<String, Long> ts = new ConcurrentHashMap<>();
    public static volatile Set<String> supported = null;

    // Fehlercodes
    public static volatile List<Dtc> dtcs = new ArrayList<>();
    public static volatile long dtcTime = 0;
    public static volatile boolean mil = false, dtcBusy = false;
    public static volatile int milCount = 0;
    public static volatile String readiness = "[]", freeze = "{}";

    // Signal-Scan
    public static volatile boolean scanRun = false;
    public static volatile int scanPos = 0, scanTotal = 0;
    public static final Map<Integer, String[]> scan = new ConcurrentHashMap<>();
    public static volatile long scanTime = 0;

    // Fahrt
    public static volatile Trips.Live trip = null;

    public interface AlertListener { void onAlert(String text); }
    public static final List<AlertListener> alertListeners = new CopyOnWriteArrayList<>();
    public static volatile String lastAlert = "";
    public static volatile long lastAlertTime = 0;

    public static void put(String id, double v) {
        long now = System.currentTimeMillis();
        val.put(id, v);
        ts.put(id, now);
        Long h = histAt.get(id);
        if (h == null || now - h >= 1000) { histAt.put(id, now); pushHist(id, v); }
    }

    // Verlauf der letzten Werte (ein Punkt pro Sekunde) für die Verlaufsanzeige
    private static final int HIST = 90;
    private static final Map<String, float[]> hist = new ConcurrentHashMap<>();
    private static final Map<String, int[]> histN = new ConcurrentHashMap<>();
    private static final Map<String, Long> histAt = new ConcurrentHashMap<>();

    public static void pushHist(String id, double v) {
        float[] b = hist.get(id);
        int[] n = histN.get(id);
        if (b == null) { b = new float[HIST]; n = new int[1]; hist.put(id, b); histN.put(id, n); }
        synchronized (b) { b[n[0] % HIST] = (float) v; n[0]++; }
    }

    /** Verlauf in zeitlicher Reihenfolge, ältester Wert zuerst. */
    public static float[] history(String id) {
        float[] b = hist.get(id);
        int[] n = histN.get(id);
        if (b == null) return new float[0];
        synchronized (b) {
            int cnt = Math.min(n[0], HIST);
            float[] out = new float[cnt];
            for (int i = 0; i < cnt; i++) out[i] = b[(n[0] - cnt + i) % HIST];
            return out;
        }
    }

    /** Uhrzeit des Handys als Minuten seit Mitternacht. */
    public static double clock() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        return k.get(java.util.Calendar.HOUR_OF_DAY) * 60 + k.get(java.util.Calendar.MINUTE);
    }

    /** Wert, wenn frischer als maxAge ms, sonst NaN. */
    public static double get(String id, long maxAge) {
        if (id.equals("UH")) return clock();
        Long t = ts.get(id);
        Double v = val.get(id);
        if (t == null || v == null || System.currentTimeMillis() - t > maxAge) return Double.NaN;
        return v;
    }

    /** Signale, die jede Runde abgefragt werden; alle anderen kommen reihum und bleiben länger gültig. */
    public static final Set<String> FAST = new java.util.HashSet<>(java.util.Arrays.asList(
            "0C", "0D", "04", "11", "0B", "10", "0E", "49", "5E", "45", "62", "KV", "KH", "LD"));

    /** Wie lange ein Wert als aktuell gilt (ms). */
    public static long fresh(String id) {
        // Spitzenwerte (X…) und die 0–100-Zeit (ZH) bleiben stehen, bis sie zurückgesetzt werden
        if (id.length() == 2 && (id.charAt(0) == 'X' || id.equals("ZH"))) return Long.MAX_VALUE / 4;
        if (id.equals("A6")) return 600000; // Kilometerstand ändert sich langsam
        return FAST.contains(id) ? 6000 : 45000;
    }

    /** Freundlicher Hinweis (kein Warnton, keine rote Zeile), z. B. das Ergebnis einer 0–100-Messung. */
    public static void notice(String text) { alert(text); lastAlertInfo = true; }
    public static volatile boolean lastAlertInfo = false;

    /** Verwirft die Messwerte; Spitzenwerte und die 0–100-Zeit überstehen eine Pause (Tankstopp). */
    public static void clearLive() {
        for (String k : new java.util.ArrayList<>(val.keySet())) if (fresh(k) < 1000000) { val.remove(k); ts.remove(k); }
        hist.clear(); histN.clear(); histAt.clear();
    }

    public static void alert(String text) {
        lastAlert = text;
        lastAlertInfo = false;
        lastAlertTime = System.currentTimeMillis();
        for (AlertListener l : alertListeners) {
            try { l.onAlert(text); } catch (Exception ignored) {}
        }
    }

    private Hub() {}
}
