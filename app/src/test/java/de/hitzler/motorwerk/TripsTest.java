package de.hitzler.motorwerk;

import static org.junit.Assert.*;

import de.hitzler.motorwerk.obd.Diag;
import de.hitzler.motorwerk.obd.Elm;
import de.hitzler.motorwerk.obd.SimTransport;
import de.hitzler.motorwerk.obd.Transport;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.io.FileWriter;
import java.nio.file.Files;
import java.util.List;

public class TripsTest {
    /** Schreibt eine Fahrt mit konstant 60 km/h und 6 l/h über n Sekunden. */
    private void trip(File dir, long id, int n, boolean gps) throws Exception {
        try (FileWriter w = new FileWriter(new File(dir, id + ".csv"))) {
            w.write(Trips.HEAD + "\n");
            for (int i = 0; i < n; i++) w.write(i + "," + (gps ? "48.1," : ",") + (gps ? "11.5," : ",") + "60,2000,40,20,90,6.00\n");
        }
        try (FileWriter w = new FileWriter(new File(dir, id + ".json"))) {
            w.write("{\"id\":" + id + ",\"end\":" + (id + n * 1000L) + ",\"done\":true,\"demo\":false,\"dur\":" + n + ",\"dist\":" + (n / 60.0) + "}");
        }
    }

    @Test public void mergeThree() throws Exception {
        File dir = Files.createTempDirectory("mw").toFile();
        trip(dir, 3000000, 600, true); trip(dir, 1000000, 600, true); trip(dir, 2000000, 1200, false);
        long id = Trips.merge(dir, new long[]{3000000, 1000000, 2000000});
        assertEquals(1000000, id);
        assertEquals(2, dir.listFiles().length);
        JSONObject o = new JSONObject(Trips.read(new File(dir, id + ".json")));
        assertEquals(2400, o.getInt("dur"), 3);
        assertEquals(40.0, o.getDouble("dist"), 0.1);
        assertEquals(4.0, o.getDouble("fuel"), 0.02);
        assertEquals(10.0, o.getDouble("kv"), 0.1);
        assertEquals(60, o.getInt("vavg"));
        assertEquals(0, o.getInt("brakes")); assertEquals(0, o.getInt("accels"));
        assertEquals(3, o.getInt("parts"));
        assertEquals(3600000L, o.getLong("end"));
        assertTrue(o.getBoolean("gps"));
        JSONObject det = Trips.detail(dir, id);
        assertTrue(det.getJSONArray("t").length() > 100);
        assertEquals(1, Trips.list(dir).length());
    }

    @Test public void pauseDoesNotCountAndTripContinues() throws Exception {
        File dir = Files.createTempDirectory("mw").toFile();
        Trips.Live l = new Trips.Live(dir, false);
        l.sample(60, 2000, 40, 20, 90, 6, Double.NaN, Double.NaN);
        Thread.sleep(1100);
        l.sample(60, 2000, 40, 20, 90, 6, Double.NaN, Double.NaN);
        Thread.sleep(2300);          // Unterbrechung
        l.resume();
        Thread.sleep(1100);
        l.sample(60, 2000, 40, 20, 90, 6, Double.NaN, Double.NaN);
        assertEquals(1, l.pauses);
        assertTrue("dur " + l.dur, l.dur >= 2 && l.dur <= 3);   // 4,5 s vergangen, davon 2,3 s Pause
        assertEquals(0, l.accels); assertEquals(0, l.brakes);
    }

    @Test public void splitInTwo() throws Exception {
        File dir = Files.createTempDirectory("mw").toFile();
        trip(dir, 5000000, 1800, true);
        assertTrue(Trips.split(dir, 5000000, 600));
        assertEquals(2, Trips.list(dir).length());
        JSONObject a = new JSONObject(Trips.read(new File(dir, "5000000.json")));
        assertEquals(600, a.getInt("dur"), 2);
        assertEquals(10.0, a.getDouble("dist"), 0.1);
        JSONObject b = Trips.list(dir).getJSONObject(0);
        assertEquals(1200, b.getInt("dur"), 2);
        assertEquals(20.0, b.getDouble("dist"), 0.1);
        assertEquals(5000000L + 600000L, b.getLong("id"), 2000);
        assertFalse(Trips.split(dir, 5000000, 2));
        // wieder zusammenlegen ergibt die ursprüngliche Strecke
        long id = Trips.merge(dir, new long[]{a.getLong("id"), b.getLong("id")});
        assertEquals(30.0, new JSONObject(Trips.read(new File(dir, id + ".json"))).getDouble("dist"), 0.1);
    }

    @Test public void supportedUnionAndDiag() throws Exception {
        SimTransport sim = new SimTransport(); sim.delay = 0;
        Diag.reset();
        Transport t = Diag.wrap(sim);
        t.open();
        Elm e = new Elm(t);
        e.init();
        List<int[]> all = e.queryAll(1, 0x00, 1000);
        assertEquals(2, all.size());      // Motor und Getriebe antworten
        assertNull(e.query(1, 0x7C, 500));
        Diag.count("0C", 0, "1AF8 = 1726 U/min");
        String rep = Diag.report();
        assertTrue(rep, rep.contains("ATZ") && rep.contains("0100") && rep.contains("NO DATA") && rep.contains("Drehzahl: ok 1"));
        // Neuverbinden darf die Sitzung mit Datenverkehr nicht löschen
        Diag.reset();
        Diag.note("Verbinden fehlgeschlagen");
        Diag.reset();
        String rep2 = Diag.report();
        assertTrue(rep2, rep2.contains("VORHERIGE SITZUNG") && rep2.contains("Drehzahl: ok 1") && rep2.contains("ATZ"));
    }
}
