package de.hitzler.motorwerk.obd;

/** Ein Signal (Modus-01-PID oder berechneter Wert). */
public final class Pid {
    public interface Dec { double v(int[] d); }

    public final String id;      // "0C" oder berechnet z. B. "KV"
    public final String name;
    public final String kurz;
    public final String unit;
    public final double min, max;
    public final int digits;
    public final int bytes;      // erwartete Datenbytes, 0 = berechnet
    public final Dec dec;
    /** Warnschwellen (NaN = keine). */
    public final double warnLo, warnHi;

    Pid(String id, String name, String kurz, String unit, double min, double max, int digits, int bytes, Dec dec, double warnLo, double warnHi) {
        this.id = id; this.name = name; this.kurz = kurz; this.unit = unit; this.min = min; this.max = max;
        this.digits = digits; this.bytes = bytes; this.dec = dec; this.warnLo = warnLo; this.warnHi = warnHi;
    }

    public boolean computed() { return bytes == 0; }
}
