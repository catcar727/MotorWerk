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
        val.put(id, v);
        ts.put(id, System.currentTimeMillis());
    }

    /** Wert, wenn frischer als maxAge ms, sonst NaN. */
    public static double get(String id, long maxAge) {
        Long t = ts.get(id);
        Double v = val.get(id);
        if (t == null || v == null || System.currentTimeMillis() - t > maxAge) return Double.NaN;
        return v;
    }

    /** Signale, die jede Runde abgefragt werden; alle anderen kommen reihum und bleiben länger gültig. */
    public static final Set<String> FAST = new java.util.HashSet<>(java.util.Arrays.asList(
            "0C", "0D", "04", "11", "0B", "10", "0E", "49", "5E", "45", "62", "KV", "KH", "LD"));

    /** Wie lange ein Wert als aktuell gilt (ms). */
    public static long fresh(String id) { return FAST.contains(id) ? 6000 : 45000; }

    public static void clearLive() { val.clear(); ts.clear(); }

    public static void alert(String text) {
        lastAlert = text;
        lastAlertTime = System.currentTimeMillis();
        for (AlertListener l : alertListeners) {
            try { l.onAlert(text); } catch (Exception ignored) {}
        }
    }

    private Hub() {}
}
