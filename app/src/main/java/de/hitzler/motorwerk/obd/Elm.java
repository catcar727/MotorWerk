package de.hitzler.motorwerk.obd;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** ELM327/STN-Protokoll: Initialisierung, Abfragen, Fehlercodes. Läuft ohne Android. */
public class Elm {
    private final Transport t;
    public int proto = 0;          // ELM-Protokollnummer (6–9 = CAN)
    public String adapter = "";
    public String protoName = "";
    private boolean headers = false;

    public Elm(Transport t) { this.t = t; }

    public static class NoData extends IOException { public NoData(String m) { super(m); } }

    public boolean can() { return proto >= 6 && proto <= 9; }
    private boolean ext() { return proto == 7 || proto == 9; }

    public String at(String cmd, int timeout) throws IOException {
        return clean(t.exchange(cmd, timeout));
    }

    private static String clean(String s) { return s.replace("\r", "\n").trim(); }

    public void init() throws IOException {
        initAdapter();
        if (!findVehicle()) throw new NoData("Keine Antwort vom Fahrzeug. Zündung an?");
    }

    /** Adapter zurücksetzen und einstellen (noch ohne Fahrzeug). */
    public void initAdapter() throws IOException {
        try { t.exchange("ATZ", 3000); } catch (IOException e) { t.exchange("ATZ", 3000); }
        at("ATE0", 1500);
        String id = at("ATI", 1500);
        adapter = lastLine(id);
        try { String sti = lastLine(at("STI", 800)); if (sti.startsWith("STN")) adapter = sti; } catch (IOException ignored) {}
        at("ATL0", 1000);
        at("ATS0", 1000);
        at("ATH0", 1000);
        headers = false;
        at("ATAT1", 1000);
        at("ATSP0", 1000);
    }

    /** Sucht das Fahrzeug. false = Adapter antwortet, das Auto aber nicht (Zündung aus). Kann wiederholt werden. */
    public boolean findVehicle() throws IOException {
        String r = at("0100", 15000);
        if (isError(r) || payloads(r).isEmpty()) return false;
        String p = lastLine(at("ATDPN", 1000)).replace("A", "");
        try { proto = Integer.parseInt(p.trim(), 16); } catch (Exception e) { proto = 0; }
        protoName = lastLine(at("ATDP", 1000));
        return true;
    }

    private static String lastLine(String s) {
        String[] l = s.split("\n");
        for (int i = l.length - 1; i >= 0; i--) if (!l[i].trim().isEmpty()) return l[i].trim();
        return "";
    }

    static boolean isError(String r) {
        String u = r.toUpperCase();
        return u.contains("NO DATA") || u.contains("UNABLE") || u.contains("ERROR") || u.contains("STOPPED")
                || u.contains("BUFFER FULL") || u.contains("?") || u.contains("ACT ALERT") || u.contains("LV RESET") || u.contains("NO RESPONSE");
    }

    static boolean isHex(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F'))) return false;
        }
        return true;
    }

    /** Nutzdaten je Nachricht (Header aus). Mehrteilige Antworten werden zusammengesetzt. */
    static List<String> payloads(String resp) {
        List<String> out = new ArrayList<>();
        StringBuilder multi = null;
        int multiLen = -1;
        for (String raw : resp.split("\n")) {
            String l = raw.trim().replace(" ", "").toUpperCase();
            if (l.isEmpty() || l.startsWith("SEARCHING") || l.startsWith("BUSINIT")) continue;
            int c = l.indexOf(':');
            if (c == 1) {
                if (multi == null) multi = new StringBuilder();
                String part = l.substring(2);
                if (isHex(part)) multi.append(part);
                continue;
            }
            if (!isHex(l)) continue;
            if (l.length() == 3) { try { multiLen = Integer.parseInt(l, 16); } catch (Exception ignored) {} continue; }
            if (l.length() % 2 == 0) out.add(l);
        }
        if (multi != null) {
            String m = multi.toString();
            if (multiLen > 0 && m.length() > multiLen * 2) m = m.substring(0, multiLen * 2);
            out.add(0, m);
        }
        return out;
    }

    static int[] bytes(String hex) {
        int[] b = new int[hex.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    /** Abfrage Modus/PID, liefert die Datenbytes der ersten passenden Antwort oder null bei "keine Daten". */
    /** Schnellabfrage: Die angehängte 1 lässt den Adapter nach der ersten Antwort zurückkehren, statt auf weitere Steuergeräte zu warten. */
    private boolean quickOk = true;

    public int[] queryQuick(int mode, int pid, int timeout) throws IOException {
        if (!quickOk || !can()) return query(mode, pid, timeout);
        setHeaders(false);
        String r = at(String.format("%02X%02X1", mode, pid), timeout);
        String want = String.format("%02X%02X", mode + 0x40, pid);
        for (String p : payloads(r)) if (p.startsWith(want)) return bytes(p.substring(4));
        if (r.contains("?")) { quickOk = false; Diag.note("Adapter kennt die Schnellabfrage nicht – normale Abfrage"); return query(mode, pid, timeout); }
        String u = r.toUpperCase();
        if (u.contains("UNABLE") || u.contains("CAN ERROR") || u.contains("BUS ERROR") || u.contains("LV RESET"))
            throw new IOException("Fahrzeug antwortet nicht mehr (" + lastLine(r) + ")");
        return null;
    }

    public int[] query(int mode, int pid, int timeout) throws IOException {
        setHeaders(false);
        String cmd = String.format("%02X%02X", mode, pid) + (mode == 2 ? "00" : "");
        String r = at(cmd, timeout);
        String want = String.format("%02X%02X", mode + 0x40, pid);
        for (String p : payloads(r)) {
            if (p.startsWith(want)) return bytes(p.substring(4));
        }
        String u = r.toUpperCase();
        if (u.contains("UNABLE") || u.contains("CAN ERROR") || u.contains("BUS ERROR") || u.contains("LV RESET"))
            throw new IOException("Fahrzeug antwortet nicht mehr (" + lastLine(r) + ")");
        return null;
    }

    /** Datenbytes aller Steuergeräte, die auf Modus/PID antworten (für die Liste der unterstützten Signale). */
    public List<int[]> queryAll(int mode, int pid, int timeout) throws IOException {
        setHeaders(false);
        String r = at(String.format("%02X%02X", mode, pid), timeout);
        String want = String.format("%02X%02X", mode + 0x40, pid);
        List<int[]> out = new ArrayList<>();
        for (String p : payloads(r)) if (p.startsWith(want)) out.add(bytes(p.substring(4)));
        return out;
    }

    /** Wie query, liefert zusätzlich den Rohtext (für die Signalkarte). */
    public String[] probe(int pid) throws IOException {
        setHeaders(false);
        String cmd = String.format("01%02X", pid);
        String r = at(cmd, 1500);
        String want = String.format("41%02X", pid);
        for (String p : payloads(r)) if (p.startsWith(want)) return new String[]{"ok", p.substring(4)};
        String u = r.toUpperCase();
        if (u.contains("NO DATA")) return new String[]{"none", ""};
        if (u.contains("UNABLE") || u.contains("LV RESET")) throw new IOException("Fahrzeug antwortet nicht mehr");
        return new String[]{"err", lastLine(r)};
    }

    private void setHeaders(boolean on) throws IOException {
        if (headers == on) return;
        at(on ? "ATH1" : "ATH0", 1000);
        headers = on;
    }

    /** Nutzdaten je Steuergerät (Header an), ISO-TP zusammengesetzt. */
    Map<String, List<int[]>> byEcu(String resp) {
        Map<String, List<int[]>> out = new LinkedHashMap<>();
        Map<String, int[]> pend = new LinkedHashMap<>();
        Map<String, Integer> fill = new LinkedHashMap<>();
        int hl = ext() ? 8 : 3;
        for (String raw : resp.split("\n")) {
            String l = raw.trim().replace(" ", "").toUpperCase();
            if (!isHex(l)) continue;
            if (can()) {
                if (l.length() < hl + 4) continue;
                String ecu = l.substring(0, hl);
                String rest = l.substring(hl);
                if (rest.length() % 2 != 0) continue;
                int[] b = bytes(rest);
                int type = b[0] >> 4;
                if (type == 0) {
                    int n = Math.min(b[0] & 0x0f, b.length - 1);
                    int[] d = new int[n];
                    System.arraycopy(b, 1, d, 0, n);
                    out.computeIfAbsent(ecu, k -> new ArrayList<>()).add(d);
                } else if (type == 1 && b.length >= 2) {
                    int n = ((b[0] & 0x0f) << 8) | b[1];
                    int[] d = new int[n];
                    int k = Math.min(n, b.length - 2);
                    System.arraycopy(b, 2, d, 0, k);
                    pend.put(ecu, d);
                    fill.put(ecu, k);
                } else if (type == 2 && pend.containsKey(ecu)) {
                    int[] d = pend.get(ecu);
                    int f = fill.get(ecu);
                    int k = Math.min(d.length - f, b.length - 1);
                    if (k > 0) System.arraycopy(b, 1, d, f, k);
                    fill.put(ecu, f + Math.max(k, 0));
                }
            } else {
                if (l.length() < 10 || l.length() % 2 != 0) continue;
                int[] b = bytes(l);
                String ecu = String.format("%02X", b[2]);
                int[] d = new int[b.length - 4];
                System.arraycopy(b, 3, d, 0, d.length);
                out.computeIfAbsent(ecu, k -> new ArrayList<>()).add(d);
            }
        }
        for (Map.Entry<String, int[]> e : pend.entrySet())
            out.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());
        return out;
    }

    /** Fehlercodes: mode 0x03 gespeichert, 0x07 vorläufig, 0x0A dauerhaft. */
    public List<Dtc> dtcs(int mode) throws IOException {
        List<Dtc> list = new ArrayList<>();
        setHeaders(true);
        String r;
        try { r = at(String.format("%02X", mode), 6000); } finally { setHeaders(false); }
        int resp = mode + 0x40;
        String kind = mode == 0x03 ? "gespeichert" : mode == 0x07 ? "vorläufig" : "dauerhaft";
        for (Map.Entry<String, List<int[]>> e : byEcu(r).entrySet()) {
            for (int[] d : e.getValue()) {
                if (d.length < 1 || d[0] != resp) continue;
                int start = can() ? 2 : 1;
                for (int i = start; i + 1 < d.length; i += 2) {
                    if (d[i] == 0 && d[i + 1] == 0) continue;
                    String code = Dtc.code(d[i], d[i + 1]);
                    boolean dup = false;
                    for (Dtc x : list) if (x.code.equals(code) && x.ecu.equals(e.getKey())) dup = true;
                    if (!dup) list.add(new Dtc(code, kind, e.getKey()));
                }
            }
        }
        return list;
    }

    public boolean clearDtcs() throws IOException {
        setHeaders(false);
        String r = at("04", 6000);
        return r.toUpperCase().replace(" ", "").contains("44");
    }

    /** Adapterspannung (Klemme 30 am OBD-Stecker). */
    public double voltage() throws IOException {
        String r = lastLine(at("ATRV", 1000)).toUpperCase().replace("V", "").trim();
        try { return Double.parseDouble(r); } catch (Exception e) { return Double.NaN; }
    }

    public String vin() throws IOException {
        setHeaders(false);
        String r = at("0902", 5000);
        for (String p : payloads(r)) {
            int i = p.indexOf("4902");
            if (i < 0) continue;
            String h = p.substring(i + 4);
            if (can() && h.length() >= 2) h = h.substring(2); // Anzahl-Byte
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k + 1 < h.length(); k += 2) {
                int c = Integer.parseInt(h.substring(k, k + 2), 16);
                if (c >= 0x30 && c <= 0x5A) sb.append((char) c);
            }
            if (sb.length() >= 11) return sb.toString();
        }
        return "";
    }
}
