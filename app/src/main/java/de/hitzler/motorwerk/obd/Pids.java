package de.hitzler.motorwerk.obd;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Katalog der Standard-Signale (SAE J1979, Modus 01) plus berechnete Werte. */
public final class Pids {
    private static final Map<String, Pid> MAP = new LinkedHashMap<>();
    private static final double N = Double.NaN;

    private static void a(String id, String name, String kurz, String unit, double min, double max, int digits, int bytes, Pid.Dec d) {
        MAP.put(id, new Pid(id, name, kurz, unit, min, max, digits, bytes, d, N, N));
    }
    private static void w(String id, String name, String kurz, String unit, double min, double max, int digits, int bytes, Pid.Dec d, double lo, double hi) {
        MAP.put(id, new Pid(id, name, kurz, unit, min, max, digits, bytes, d, lo, hi));
    }
    private static double ab(int[] d) { return d[0] * 256.0 + d[1]; }

    static {
        a("0D", "Geschwindigkeit", "Tempo", "km/h", 0, 240, 0, 1, d -> d[0]);
        a("0C", "Drehzahl", "Drehzahl", "U/min", 0, 7000, 0, 2, d -> ab(d) / 4.0);
        a("04", "Motorlast", "Last", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("11", "Drosselklappe", "Drossel", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        w("05", "Kühlmitteltemperatur", "Kühlmittel", "°C", 0, 130, 0, 1, d -> d[0] - 40.0, N, 112);
        w("5C", "Öltemperatur", "Öl", "°C", 0, 150, 0, 1, d -> d[0] - 40.0, N, 135);
        w("42", "Bordspannung", "Spannung", "V", 10, 16, 1, 2, d -> ab(d) / 1000.0, 11.6, 15.3);
        a("2F", "Tankfüllstand", "Tank", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("A6", "Kilometerstand", "km-Stand", "km", 0, 500000, 0, 4, d -> (d[0] * 16777216.0 + d[1] * 65536.0 + d[2] * 256.0 + d[3]) / 10.0);
        a("TK", "Strecke dieser Fahrt", "Strecke", "km", 0, 999, 1, 0, null);
        a("UH", "Uhrzeit", "Uhrzeit", "", 0, 1439, 0, 0, null); // Minuten seit Mitternacht
        a("46", "Außentemperatur", "Außen", "°C", -30, 50, 0, 1, d -> d[0] - 40.0);
        a("KV", "Verbrauch", "Verbrauch", "l/100", 0, 30, 1, 0, null);
        a("KH", "Verbrauch pro Stunde", "Verbrauch", "l/h", 0, 40, 1, 0, null);
        a("LD", "Ladedruck", "Ladedruck", "bar", -1, 2, 2, 0, null);
        a("ZH", "0–100 km/h", "0–100", "s", 0, 20, 1, 0, null);
        a("XV", "Höchstes Tempo der Fahrt", "Max. Tempo", "km/h", 0, 260, 0, 0, null);
        a("XR", "Höchste Drehzahl der Fahrt", "Max. Drehzahl", "U/min", 0, 8000, 0, 0, null);
        a("XT", "Höchste Kühlmitteltemperatur der Fahrt", "Max. Kühlmittel", "°C", -40, 130, 0, 0, null);
        a("XO", "Höchste Öltemperatur der Fahrt", "Max. Öl", "°C", -40, 160, 0, 0, null);
        a("XL", "Höchster Ladedruck der Fahrt", "Max. Ladedruck", "bar", -1, 2, 2, 0, null);
        a("0B", "Saugrohrdruck", "Saugrohr", "kPa", 0, 255, 0, 1, d -> d[0]);
        a("0F", "Ansauglufttemperatur", "Ansaugluft", "°C", -20, 80, 0, 1, d -> d[0] - 40.0);
        a("10", "Luftmasse", "Luftmasse", "g/s", 0, 300, 1, 2, d -> ab(d) / 100.0);
        a("0E", "Zündwinkel", "Zündung", "°", -20, 60, 1, 1, d -> d[0] / 2.0 - 64.0);
        a("06", "Kurzzeit-Gemischkorrektur Bank 1", "STFT 1", "%", -30, 30, 1, 1, d -> (d[0] - 128) * 100.0 / 128.0);
        a("07", "Langzeit-Gemischkorrektur Bank 1", "LTFT 1", "%", -30, 30, 1, 1, d -> (d[0] - 128) * 100.0 / 128.0);
        a("08", "Kurzzeit-Gemischkorrektur Bank 2", "STFT 2", "%", -30, 30, 1, 1, d -> (d[0] - 128) * 100.0 / 128.0);
        a("09", "Langzeit-Gemischkorrektur Bank 2", "LTFT 2", "%", -30, 30, 1, 1, d -> (d[0] - 128) * 100.0 / 128.0);
        a("0A", "Kraftstoffdruck", "Kraftstoffdruck", "kPa", 0, 765, 0, 1, d -> d[0] * 3.0);
        a("1F", "Laufzeit seit Motorstart", "Laufzeit", "s", 0, 7200, 0, 2, d -> ab(d));
        a("21", "Strecke mit Motorkontrollleuchte", "MIL-Strecke", "km", 0, 1000, 0, 2, d -> ab(d));
        a("22", "Kraftstoffdruck (relativ)", "Kraftstoffdruck", "kPa", 0, 5200, 0, 2, d -> ab(d) * 0.079);
        a("23", "Raildruck", "Raildruck", "bar", 0, 2500, 0, 2, d -> ab(d) * 10.0 / 100.0);
        a("2C", "AGR-Sollwert", "AGR", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("2D", "AGR-Abweichung", "AGR-Abw.", "%", -100, 100, 1, 1, d -> (d[0] - 128) * 100.0 / 128.0);
        a("2E", "Tankentlüftung", "Entlüftung", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("30", "Warmlaufphasen seit Löschen", "Warmläufe", "", 0, 255, 0, 1, d -> d[0]);
        a("31", "Strecke seit Fehler löschen", "Seit Löschen", "km", 0, 65535, 0, 2, d -> ab(d));
        a("33", "Luftdruck", "Luftdruck", "kPa", 80, 110, 0, 1, d -> d[0]);
        a("3C", "Katalysatortemperatur B1 S1", "Kat B1S1", "°C", 0, 1000, 0, 2, d -> ab(d) / 10.0 - 40.0);
        a("3D", "Katalysatortemperatur B2 S1", "Kat B2S1", "°C", 0, 1000, 0, 2, d -> ab(d) / 10.0 - 40.0);
        a("3E", "Katalysatortemperatur B1 S2", "Kat B1S2", "°C", 0, 1000, 0, 2, d -> ab(d) / 10.0 - 40.0);
        a("43", "Absolute Last", "Abs. Last", "%", 0, 200, 0, 2, d -> ab(d) * 100.0 / 255.0);
        a("44", "Lambda-Sollwert", "Lambda", "λ", 0.5, 1.5, 2, 2, d -> ab(d) * 2.0 / 65536.0);
        a("45", "Relative Drosselklappe", "Drossel rel.", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("47", "Drosselklappe B", "Drossel B", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("49", "Gaspedal D", "Gaspedal", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("4A", "Gaspedal E", "Gaspedal E", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("4C", "Drosselklappen-Sollwert", "Drossel Soll", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("4D", "Laufzeit mit Motorkontrollleuchte", "MIL-Zeit", "min", 0, 65535, 0, 2, d -> ab(d));
        a("4E", "Zeit seit Fehler löschen", "Seit Löschen", "min", 0, 65535, 0, 2, d -> ab(d));
        a("52", "Ethanolanteil", "Ethanol", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("59", "Raildruck (absolut)", "Raildruck", "bar", 0, 2500, 0, 2, d -> ab(d) * 10.0 / 100.0);
        a("5A", "Relatives Gaspedal", "Gaspedal rel.", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("5B", "Hybridakku Restkapazität", "Hybridakku", "%", 0, 100, 0, 1, d -> d[0] * 100.0 / 255.0);
        a("5D", "Einspritzzeitpunkt", "Einspritzung", "°", -210, 302, 1, 2, d -> ab(d) / 128.0 - 210.0);
        a("5E", "Kraftstoffdurchfluss", "Durchfluss", "l/h", 0, 60, 1, 2, d -> ab(d) / 20.0);
        a("61", "Drehmoment Fahrerwunsch", "Wunschmoment", "%", -25, 125, 0, 1, d -> d[0] - 125.0);
        a("62", "Drehmoment Ist", "Istmoment", "%", -25, 125, 0, 1, d -> d[0] - 125.0);
        a("63", "Referenzdrehmoment", "Ref.-Moment", "Nm", 0, 1000, 0, 2, d -> ab(d));
        a("8E", "Motorreibmoment", "Reibmoment", "%", -25, 125, 0, 1, d -> d[0] - 125.0);
        a("9D", "Kraftstoffrate Motor", "Kraftstoffrate", "g/s", 0, 30, 2, 2, d -> ab(d) / 50.0);
        a("9E", "Abgasmassenstrom", "Abgasstrom", "kg/h", 0, 800, 0, 2, d -> ab(d) / 5.0);
        a("A4", "Aktueller Gang", "Gang", "", 0, 10, 0, 2, d -> (d[1] >> 4) & 0x0f);
    }

    /** Reine Zahlen ohne sinnvollen Bereich: dort keinen Balken zeichnen. */
    public static boolean plain(String id) { return id.equals("A6") || id.equals("TK") || id.equals("UH"); }

    public static Pid get(String id) { return MAP.get(id); }
    public static List<Pid> all() { return new ArrayList<>(MAP.values()); }

    /** Kurzbezeichnung auch für PIDs ohne Dekodierung (für die Signalkarte). */
    public static String label(int pid) {
        Pid p = MAP.get(hex(pid));
        if (p != null) return p.name;
        switch (pid) {
            case 0x01: return "Monitorstatus / Motorkontrollleuchte";
            case 0x02: return "Fehlercode des Freeze-Frames";
            case 0x03: return "Status Kraftstoffsystem";
            case 0x12: return "Sekundärluft-Status";
            case 0x13: case 0x1D: return "Vorhandene Lambdasonden";
            case 0x1C: return "OBD-Norm des Fahrzeugs";
            case 0x1E: return "Nebenabtrieb-Status";
            case 0x32: return "Tankdruck (Verdunstungssystem)";
            case 0x41: return "Monitorstatus dieser Fahrt";
            case 0x51: return "Kraftstoffart";
            case 0x53: return "Tankdruck absolut";
            case 0x5F: return "Abgasnorm";
            case 0x64: return "Drehmoment-Kennfeld";
            case 0x65: return "Zusatz-Ein-/Ausgänge";
            case 0x66: return "Luftmassenmesser (erweitert)";
            case 0x67: return "Kühlmitteltemperatur (erweitert)";
            case 0x68: return "Ansauglufttemperatur (erweitert)";
            case 0x69: return "AGR (erweitert)";
            case 0x6B: return "Abgasrückführungstemperatur";
            case 0x6C: return "Drosselklappensteller";
            case 0x6D: return "Kraftstoffdruckregelung";
            case 0x6E: return "Einspritzdruckregelung";
            case 0x6F: return "Turbolader-Eingangsdruck";
            case 0x70: return "Ladedruckregelung";
            case 0x71: return "Turbolader-Geometrie (VGT)";
            case 0x72: return "Wastegate";
            case 0x73: return "Abgasdruck";
            case 0x74: return "Turbolader-Drehzahl";
            case 0x75: case 0x76: return "Turbolader-Temperatur";
            case 0x77: return "Ladeluftkühler-Temperatur";
            case 0x78: case 0x79: return "Abgastemperatur";
            case 0x7A: case 0x7B: return "Partikelfilter Differenzdruck";
            case 0x7C: return "Partikelfilter-Temperatur";
            case 0x7F: return "Motorlaufzeit gesamt";
            case 0x83: return "NOx-Sensor";
            case 0x8D: return "Drosselklappe G";
            case 0x8E: return "Motorreibmoment";
            case 0x9A: return "Hybrid-/E-Fahrzeug-Systemdaten";
            case 0x9D: return "Kraftstoffrate Motor";
            case 0x9E: return "Abgasmassenstrom";
            case 0xA2: return "Kraftstoffrate Zylinder";
            case 0xA4: return "Getriebe: aktueller Gang";
            default:
                if (pid >= 0x14 && pid <= 0x1B) return "Lambdasonde " + (pid - 0x13) + " (Spannung)";
                if (pid >= 0x24 && pid <= 0x2B) return "Lambdasonde " + (pid - 0x23) + " (Breitband, Spannung)";
                if (pid >= 0x34 && pid <= 0x3B) return "Lambdasonde " + (pid - 0x33) + " (Breitband, Strom)";
                return "Signal " + hex(pid);
        }
    }

    public static String hex(int pid) { return String.format("%02X", pid); }
}
