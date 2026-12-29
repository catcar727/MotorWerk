package de.hitzler.motorwerk;

/** Auswertungen während der Fahrt: Spitzenwerte, 0–100-Messung, Schaltempfehlung. Ohne Android lauffähig. */
public final class Drive {
    // ---------------------------------------------------------------- Spitzenwerte
    /** Anzeige-Kennung des Spitzenwerts → Kennung des Signals, aus dem er stammt. */
    public static final String[][] PEAKS = {{"XV", "0D"}, {"XR", "0C"}, {"XT", "05"}, {"XO", "5C"}, {"XL", "LD"}};

    public static String peakSource(String id) {
        for (String[] p : PEAKS) if (p[0].equals(id)) return p[1];
        return null;
    }

    public static void resetPeaks() {
        for (String[] p : PEAKS) { Hub.val.remove(p[0]); Hub.ts.remove(p[0]); }
    }

    public static void updatePeaks() {
        for (String[] p : PEAKS) {
            double v = Hub.get(p[1], Hub.fresh(p[1]));
            if (Double.isNaN(v)) continue;
            double old = Hub.get(p[0], Long.MAX_VALUE / 4);
            if (Double.isNaN(old) || v > old) Hub.put(p[0], v);
        }
    }

    public static double peak(String id) { return Hub.get(id, Long.MAX_VALUE / 4); }

    // ---------------------------------------------------------------- 0–100
    public static final int WAIT = 0, READY = 1, RUN = 2, DONE = 3;
    public static volatile int sprintState = WAIT;
    public static volatile double sprintLast = Double.NaN;
    private static long zeroAt, t0, prevT;
    private static double prevV, maxV;

    public static void resetSprint() { sprintState = WAIT; sprintLast = Double.NaN; Hub.val.remove("ZH"); Hub.ts.remove("ZH"); }

    /**
     * Mit jedem neuen Tempo-Wert aufrufen.
     * @return die Zeit in Sekunden, wenn gerade eine Messung fertig wurde, sonst NaN
     */
    public static double speed(long t, double v) {
        if (Double.isNaN(v)) return Double.NaN;
        if (v < 0.5) {
            zeroAt = t;
            if (sprintState != READY) {
                if (sprintState == RUN) { if (Double.isNaN(sprintLast)) { Hub.val.remove("ZH"); Hub.ts.remove("ZH"); } else Hub.put("ZH", sprintLast); }
                sprintState = READY;
            }
            return Double.NaN;
        }
        if (sprintState == READY) {
            // Losgefahren irgendwann zwischen dem letzten Wert im Stand und diesem
            t0 = (zeroAt + t) / 2; prevT = t; prevV = v; maxV = v; sprintState = RUN;
        }
        if (sprintState != RUN) return Double.NaN;
        if (v >= 100) {
            double hit = v > prevV ? prevT + (t - prevT) * (100 - prevV) / (v - prevV) : t;
            double s = (hit - t0) / 1000.0;
            sprintLast = s; sprintState = DONE;
            Hub.put("ZH", s);
            return s;
        }
        if (v < maxV - 6 || t - t0 > 45000) {
            // abgebrochen: vom Gas gegangen oder zu gemütlich
            sprintState = WAIT;
            if (Double.isNaN(sprintLast)) { Hub.val.remove("ZH"); Hub.ts.remove("ZH"); } else Hub.put("ZH", sprintLast);
            return Double.NaN;
        }
        maxV = Math.max(maxV, v); prevT = t; prevV = v;
        Hub.put("ZH", (t - t0) / 1000.0);
        return Double.NaN;
    }

    // ---------------------------------------------------------------- Schalten
    /** 1 = hochschalten, -1 = runterschalten, 0 = nichts. */
    public static int shiftHint(double rpm, double load, double v, double shiftRpm) {
        if (Double.isNaN(rpm) || rpm < 400) return 0;
        if (rpm >= shiftRpm) return 1;
        if (rpm < 1250 && !Double.isNaN(load) && load > 70 && !Double.isNaN(v) && v > 20) return -1;
        return 0;
    }

    /** Anteil des Leuchtbands, der leuchtet (0..1); das Band beginnt bei 55 % der Schaltdrehzahl. */
    public static double bandFrac(double rpm, double shiftRpm) {
        if (Double.isNaN(rpm)) return 0;
        return Math.max(0, Math.min(1, (rpm - 0.55 * shiftRpm) / (0.45 * shiftRpm)));
    }

    private Drive() {}
}
