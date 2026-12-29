package de.hitzler.motorwerk.obd;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Demo-Fahrzeug: beantwortet ELM-Befehle wie ein CAN-Auto (11 Bit, 500 kbit/s). */
public class SimTransport implements Transport {
    private boolean headers = false, spaces = true, open = false;
    private final long t0 = System.currentTimeMillis();
    public boolean dtcCleared = false;
    /** Verzögerung je Antwort in ms (0 für Tests). */
    public int delay = 25;
    /** false = Auto antwortet nicht (Zündung aus). */
    public boolean ignition = true;
    private static final int[] SUP = {0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x1F, 0x21, 0x2F, 0x31, 0x33, 0x42, 0x45, 0x46, 0x49, 0x4A, 0x4C, 0x5C, 0x5E};

    @Override public void open() { open = true; }
    @Override public void close() { open = false; }

    private double sec() { return (System.currentTimeMillis() - t0) / 1000.0; }

    /** Fahrprofil: Tempo in km/h über 90-s-Schleife. */
    public double speed() {
        double t = sec() % 90;
        if (t < 6) return 0;
        if (t < 20) return (t - 6) / 14 * 52;
        if (t < 40) return 52 + 4 * Math.sin(t);
        if (t < 55) return 52 + (t - 40) / 15 * 68;
        if (t < 72) return 120 + 3 * Math.sin(t * 1.3);
        if (t < 86) return 120 * (86 - t) / 14;
        return 0;
    }
    private double accel() {
        double t = sec() % 90;
        if (t >= 6 && t < 20) return 1; if (t >= 40 && t < 55) return 1.3; if (t >= 72 && t < 86) return -2.4; return 0;
    }
    public double rpm() {
        double v = speed();
        if (v < 1) return 780 + 25 * Math.sin(sec() * 2);
        double[] ratio = {125, 75, 50, 37, 30, 24};
        int g = v < 18 ? 0 : v < 35 ? 1 : v < 55 ? 2 : v < 80 ? 3 : v < 105 ? 4 : 5;
        return Math.min(6500, v * ratio[g] + 150 * accel());
    }
    private double load() { return Math.max(12, Math.min(100, 22 + speed() * 0.22 + accel() * 30)); }
    private double coolant() { return Math.min(91, 24 + sec() * 0.9); }

    private int[] data(int pid) {
        switch (pid) {
            case 0x04: return new int[]{(int) (load() * 2.55)};
            case 0x05: return new int[]{(int) coolant() + 40};
            case 0x06: return new int[]{128 + (int) (3 * Math.sin(sec()))};
            case 0x07: return new int[]{131};
            case 0x0B: return new int[]{(int) (35 + load() * 1.3)};
            case 0x0C: { int r = (int) (rpm() * 4); return new int[]{r >> 8, r & 255}; }
            case 0x0D: return new int[]{(int) Math.round(speed())};
            case 0x0E: return new int[]{(int) ((12 + 10 * Math.sin(sec() / 3) + 64) * 2)};
            case 0x0F: return new int[]{58};
            case 0x10: { int m = (int) ((2.5 + rpm() / 1000 * load() / 100 * 22) * 100); return new int[]{m >> 8, m & 255}; }
            case 0x11: return new int[]{(int) (Math.max(0, load() - 8) * 2.55)};
            case 0x1F: { int s = (int) sec(); return new int[]{(s >> 8) & 255, s & 255}; }
            case 0x21: return new int[]{0, dtcCleared ? 0 : 84};
            case 0x2F: return new int[]{(int) (62 * 2.55)};
            case 0x31: return new int[]{0x12, 0x34};
            case 0x33: return new int[]{98};
            case 0x42: { int v = (int) (14100 + 150 * Math.sin(sec() / 2)); return new int[]{v >> 8, v & 255}; }
            case 0x45: return new int[]{(int) (Math.max(0, load() - 12) * 2.55)};
            case 0x46: return new int[]{47};
            case 0x49: case 0x4A: return new int[]{(int) (Math.max(0, load() - 10) * 2.4)};
            case 0x4C: return new int[]{(int) (Math.max(0, load() - 8) * 2.55)};
            case 0x5C: return new int[]{(int) Math.min(98, 22 + sec() * 0.6) + 40};
            case 0x5E: { int f = (int) ((0.7 + rpm() / 1000 * load() / 100 * 6.2) * 20); return new int[]{f >> 8, f & 255}; }
            default: return null;
        }
    }

    private static int[] mask(int base) {
        long m = 0;
        for (int p : SUP) if (p > base && p <= base + 0x20) m |= 1L << (32 - (p - base));
        if (base < 0x40) m |= 1;
        return new int[]{(int) (m >> 24) & 255, (int) (m >> 16) & 255, (int) (m >> 8) & 255, (int) m & 255};
    }

    private String fmt(int[] b, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) { if (i > 0 && spaces) sb.append(' '); sb.append(String.format("%02X", b[i])); }
        return sb.toString();
    }

    private String frame(String ecu, int[] payload) {
        StringBuilder sb = new StringBuilder();
        String sp = spaces ? " " : "";
        if (payload.length <= 7) {
            if (headers) {
                int[] f = new int[payload.length + 1];
                f[0] = payload.length; System.arraycopy(payload, 0, f, 1, payload.length);
                sb.append(ecu).append(sp).append(fmt(f, f.length));
            } else sb.append(fmt(payload, payload.length));
            return sb.append('\r').toString();
        }
        List<int[]> frames = new ArrayList<>();
        int pos = 6, seq = 1;
        int[] first = new int[8];
        first[0] = 0x10 | (payload.length >> 8); first[1] = payload.length & 255;
        System.arraycopy(payload, 0, first, 2, 6);
        frames.add(first);
        while (pos < payload.length) {
            int[] f = new int[8];
            f[0] = 0x20 | (seq++ & 15);
            int k = Math.min(7, payload.length - pos);
            System.arraycopy(payload, pos, f, 1, k);
            pos += k; frames.add(f);
        }
        if (!headers) sb.append(String.format("%03X", payload.length)).append('\r');
        for (int i = 0; i < frames.size(); i++) {
            int[] f = frames.get(i);
            if (headers) sb.append(ecu).append(sp).append(fmt(f, 8));
            else {
                int[] d = new int[i == 0 ? 6 : 7];
                System.arraycopy(f, i == 0 ? 2 : 1, d, 0, d.length);
                sb.append(i).append(':').append(sp).append(fmt(d, d.length));
            }
            sb.append('\r');
        }
        return sb.toString();
    }

    @Override
    public String exchange(String cmd, int timeoutMs) throws IOException {
        if (!open) throw new IOException("nicht verbunden");
        if (delay > 0) try { Thread.sleep(delay); } catch (InterruptedException e) { throw new IOException("abgebrochen"); }
        String c = cmd.trim().toUpperCase().replace(" ", "");
        if (c.startsWith("AT") || c.startsWith("ST")) {
            switch (c) {
                case "ATZ": headers = false; spaces = true; return "\r\rELM327 v1.4b\r\r";
                case "ATI": return "ELM327 v1.4b\r\r";
                case "STI": return "STN2255 v5.6.19 (Demo)\r\r";
                case "ATH1": headers = true; return "OK\r\r";
                case "ATH0": headers = false; return "OK\r\r";
                case "ATS0": spaces = false; return "OK\r\r";
                case "ATS1": spaces = true; return "OK\r\r";
                case "ATDPN": return "A6\r\r";
                case "ATDP": return "AUTO, ISO 15765-4 (CAN 11/500)\r\r";
                case "ATRV": return String.format(java.util.Locale.US, "%.1fV\r\r", 14.0 + 0.2 * Math.sin(sec() / 2));
                default: return c.startsWith("AT") ? "OK\r\r" : "?\r\r";
            }
        }
        if (c.length() >= 5 && c.length() % 2 == 1) c = c.substring(0, c.length() - 1); // Antwortzahl-Ziffer
        if (!ignition) return "SEARCHING...\rUNABLE TO CONNECT\r\r";
        try {
            int mode = Integer.parseInt(c.substring(0, 2), 16);
            if (mode == 0x01 && c.length() == 4) {
                int pid = Integer.parseInt(c.substring(2, 4), 16);
                int[] d;
                if (pid % 0x20 == 0) {
                    d = pid <= 0x40 ? mask(pid) : null;
                } else if (pid == 0x01) {
                    d = new int[]{dtcCleared ? 0x00 : 0x81, 0x07, 0x65, 0x04};
                } else d = data(pid);
                if (d == null) return "NO DATA\r\r";
                int[] p = new int[d.length + 2];
                p[0] = 0x41; p[1] = pid; System.arraycopy(d, 0, p, 2, d.length);
                String s = frame("7E8", p);
                if (pid == 0) s += frame("7E9", new int[]{0x41, 0x00, 0x80, 0x00, 0x00, 0x00});
                return s + "\r";
            }
            if (mode == 0x03) return frame("7E8", dtcCleared ? new int[]{0x43, 0x00} : new int[]{0x43, 0x01, 0x04, 0x20}) + frame("7E9", new int[]{0x43, 0x00}) + "\r";
            if (mode == 0x07) return frame("7E8", dtcCleared ? new int[]{0x47, 0x00} : new int[]{0x47, 0x02, 0x01, 0x71, 0x03, 0x02}) + "\r";
            if (mode == 0x0A) return frame("7E8", dtcCleared ? new int[]{0x4A, 0x00} : new int[]{0x4A, 0x01, 0x04, 0x20}) + "\r";
            if (mode == 0x04) { dtcCleared = true; return frame("7E8", new int[]{0x44}) + "\r"; }
            if (mode == 0x02 && c.length() >= 4) {
                int pid = Integer.parseInt(c.substring(2, 4), 16);
                if (dtcCleared) return "NO DATA\r\r";
                int[] d = pid == 0x02 ? new int[]{0x04, 0x20} : pid == 0x0C ? new int[]{0x25, 0x80} : pid == 0x0D ? new int[]{87}
                        : pid == 0x05 ? new int[]{129} : pid == 0x04 ? new int[]{140} : null;
                if (d == null) return "NO DATA\r\r";
                int[] p = new int[d.length + 3];
                p[0] = 0x42; p[1] = pid; p[2] = 0; System.arraycopy(d, 0, p, 3, d.length);
                return frame("7E8", p) + "\r";
            }
            if (mode == 0x09 && c.startsWith("0902")) {
                String vin = "WDEMOZZZ4MW000001";
                int[] p = new int[3 + vin.length()];
                p[0] = 0x49; p[1] = 0x02; p[2] = 0x01;
                for (int i = 0; i < vin.length(); i++) p[3 + i] = vin.charAt(i);
                return frame("7E8", p) + "\r";
            }
        } catch (Exception e) { return "?\r\r"; }
        return "NO DATA\r\r";
    }
}
