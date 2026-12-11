package de.hitzler.motorwerk.obd;

public final class Dtc {
    public final String code, kind, ecu;

    public Dtc(String code, String kind, String ecu) { this.code = code; this.kind = kind; this.ecu = ecu; }

    public static String code(int a, int b) {
        char[] sys = {'P', 'C', 'B', 'U'};
        return "" + sys[(a >> 6) & 3] + ((a >> 4) & 3) + String.format("%X%02X", a & 0x0f, b);
    }

    public String text() { return DtcDb.text(code); }
}
