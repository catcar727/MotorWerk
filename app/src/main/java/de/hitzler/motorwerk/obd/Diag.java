package de.hitzler.motorwerk.obd;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Diagnoseprotokoll: Mitschnitt des Adapter-Dialogs und Zähler je Signal. Läuft ohne Android. */
public final class Diag {
    private static final int HEAD = 220, TAIL = 900;
    private static final List<String> head = new ArrayList<>();
    private static final ArrayDeque<String> tail = new ArrayDeque<>();
    private static final List<String> notes = new ArrayList<>();
    /** je Signal: {ok, keine Daten, Fehler} */
    private static final Map<String, long[]> stats = new TreeMap<>();
    private static final Map<String, String> lastRaw = new TreeMap<>();
    private static long total = 0;

    private static String ts() { return new SimpleDateFormat("HH:mm:ss.SSS", Locale.GERMANY).format(new Date()); }

    /** Ablageort für das Protokoll der letzten Sitzung mit Datenverkehr (überlebt Neuverbinden und App-Neustart). */
    public static volatile java.io.File keep = null;
    private static String previous = null;

    /** Neue Sitzung. Hatte die bisherige Datenverkehr, wird sie als „vorherige Sitzung“ aufgehoben. */
    public static synchronized void reset() {
        if (!stats.isEmpty()) {   // nur Sitzungen mit echten Messwerten aufheben
            String r = "Sitzung bis " + ts() + "\n" + current();
            if (r.length() > 120000) r = r.substring(0, 120000) + "\n… gekürzt";
            previous = r;
            java.io.File f = keep;
            if (f != null) try (java.io.FileWriter w = new java.io.FileWriter(f)) { w.write(r); } catch (Exception ignored) {}
        }
        head.clear(); tail.clear(); notes.clear(); stats.clear(); lastRaw.clear(); total = 0;
    }

    /** Laufende Sitzung sichern (z. B. beim Beenden des Dienstes). */
    public static synchronized void flush() { reset(); }

    private static String previous() {
        if (previous != null) return previous;
        java.io.File f = keep;
        if (f == null || !f.exists()) return null;
        try { return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"); } catch (Exception e) { return null; }
    }

    public static synchronized void note(String s) {
        String l = ts() + "  # " + s;
        notes.add(l);
        if (notes.size() > 200) notes.remove(0);
        line(l);
    }

    private static void line(String l) {
        total++;
        if (head.size() < HEAD) { head.add(l); return; }
        tail.add(l);
        if (tail.size() > TAIL) tail.poll();
    }

    static synchronized void exchange(String cmd, String resp, long ms, String err) {
        String r = err != null ? "FEHLER: " + err : resp.replace("\r", "|").replace("\n", "|").replaceAll("\\|+", " | ").trim();
        if (r.length() > 300) r = r.substring(0, 300) + "…";
        line(ts() + "  " + cmd + "  →  " + (r.isEmpty() ? "(leer)" : r) + "   [" + ms + " ms]");
    }

    public static synchronized void count(String pid, int kind, String raw) {
        long[] s = stats.get(pid);
        if (s == null) { s = new long[3]; stats.put(pid, s); }
        s[kind]++;
        if (raw != null) lastRaw.put(pid, raw);
    }

    public static synchronized String report() {
        String cur = current(), prev = previous();
        return "===== AKTUELLE SITZUNG =====\n" + cur + (prev == null ? "" : "\n\n===== VORHERIGE SITZUNG MIT DATENVERKEHR =====\n" + prev);
    }

    private static String current() {
        StringBuilder sb = new StringBuilder();
        sb.append("== Signale (Abfragen seit dem Verbinden) ==\n");
        if (stats.isEmpty()) sb.append("(noch keine Abfrage)\n");
        for (Map.Entry<String, long[]> e : stats.entrySet()) {
            long[] s = e.getValue();
            Pid p = Pids.get(e.getKey());
            sb.append(e.getKey()).append("  ").append(p == null ? "?" : p.name)
                    .append(": ok ").append(s[0]).append(", keine Daten ").append(s[1]).append(", Fehler ").append(s[2]);
            String raw = lastRaw.get(e.getKey());
            if (raw != null) sb.append(", zuletzt ").append(raw);
            sb.append('\n');
        }
        sb.append("\n== Ereignisse ==\n");
        for (String n : notes) sb.append(n).append('\n');
        sb.append("\n== Mitschnitt: Anfang (").append(head.size()).append(" Zeilen) ==\n");
        for (String l : head) sb.append(l).append('\n');
        if (!tail.isEmpty()) {
            sb.append("\n== Mitschnitt: Ende (letzte ").append(tail.size()).append(" von ").append(total).append(" Zeilen) ==\n");
            for (String l : tail) sb.append(l).append('\n');
        }
        return sb.toString();
    }

    /** Hüllt eine Verbindung ein und schreibt jeden Befehl mit Antwort und Dauer mit. */
    public static Transport wrap(final Transport t) {
        return new Transport() {
            @Override public void open() throws IOException {
                try { t.open(); note("Verbindung offen"); } catch (IOException e) { note("Verbinden fehlgeschlagen: " + e.getMessage()); throw e; }
            }
            @Override public String exchange(String cmd, int timeoutMs) throws IOException {
                long t0 = System.currentTimeMillis();
                try {
                    String r = t.exchange(cmd, timeoutMs);
                    Diag.exchange(cmd, r, System.currentTimeMillis() - t0, null);
                    return r;
                } catch (IOException e) {
                    Diag.exchange(cmd, "", System.currentTimeMillis() - t0, e.getMessage());
                    throw e;
                }
            }
            @Override public void close() { t.close(); }
        };
    }

    private Diag() {}
}
