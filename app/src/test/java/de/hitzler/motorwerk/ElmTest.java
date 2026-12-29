package de.hitzler.motorwerk;

import static org.junit.Assert.*;

import de.hitzler.motorwerk.obd.*;

import org.junit.Test;

import java.util.List;

public class ElmTest {
    private Elm elm() throws Exception {
        SimTransport t = new SimTransport();
        t.delay = 0;
        t.open();
        Elm e = new Elm(t);
        e.init();
        return e;
    }

    @Test public void initAndProtocol() throws Exception {
        Elm e = elm();
        assertEquals(6, e.proto);
        assertTrue(e.can());
        assertTrue(e.adapter, e.adapter.startsWith("STN"));
    }

    @Test public void decodeRpmSpeedTemp() throws Exception {
        Elm e = elm();
        int[] d = e.query(1, 0x0C, 1000);
        assertNotNull(d);
        double rpm = Pids.get("0C").dec.v(d);
        assertTrue("rpm " + rpm, rpm > 600 && rpm < 7000);
        d = e.query(1, 0x05, 1000);
        double c = Pids.get("05").dec.v(d);
        assertTrue("coolant " + c, c >= 20 && c <= 95);
        d = e.query(1, 0x42, 1000);
        double v = Pids.get("42").dec.v(d);
        assertTrue("volt " + v, v > 13 && v < 15);
        assertNull(e.query(1, 0x7C, 1000));
    }

    @Test public void knownFormulas() {
        assertEquals(1726.0, Pids.get("0C").dec.v(new int[]{0x1A, 0xF8}), 0.01);
        assertEquals(83.0, Pids.get("05").dec.v(new int[]{123}), 0.01);
        assertEquals(100.0, Pids.get("04").dec.v(new int[]{255}), 0.01);
        assertEquals(14.1, Pids.get("42").dec.v(new int[]{0x37, 0x14}), 0.01);
        assertEquals(0.0, Pids.get("06").dec.v(new int[]{128}), 0.01);
        assertEquals(12345.6, Pids.get("A6").dec.v(new int[]{0x00, 0x01, 0xE2, 0x40}), 0.01);
    }

    @Test public void dtcs() throws Exception {
        Elm e = elm();
        List<Dtc> s = e.dtcs(0x03);
        assertEquals(1, s.size());
        assertEquals("P0420", s.get(0).code);
        assertEquals("7E8", s.get(0).ecu);
        List<Dtc> p = e.dtcs(0x07);
        assertEquals(2, p.size());
        assertEquals("P0171", p.get(0).code);
        assertEquals("P0302", p.get(1).code);
        assertTrue(DtcDb.known("P0420"));
        assertTrue(e.clearDtcs());
        assertEquals(0, e.dtcs(0x03).size());
        // nach dem Lesen mit Headern funktionieren normale Abfragen weiter
        assertNotNull(e.query(1, 0x0D, 1000));
    }

    @Test public void dtcCodes() {
        assertEquals("P0133", Dtc.code(0x01, 0x33));
        assertEquals("C0300", Dtc.code(0x43, 0x00));
        assertEquals("B1234", Dtc.code(0x92, 0x34));
        assertEquals("U0100", Dtc.code(0xC1, 0x00));
        assertEquals("P0A80", Dtc.code(0x0A, 0x80));
    }

    @Test public void vinMultiFrame() throws Exception {
        assertEquals("WDEMOZZZ4MW000001", elm().vin());
    }

    @Test public void freezeFrame() throws Exception {
        int[] f = elm().query(2, 0x02, 1000);
        assertNotNull(f);
        assertEquals("P0420", Dtc.code(f[1], f[2]));
    }

    @Test public void quickQuery() throws Exception {
        Elm e = elm();
        int[] d = e.queryQuick(1, 0x0C, 1000);
        assertNotNull(d);
        assertEquals(2, d.length);
        assertNull(e.queryQuick(1, 0x7C, 1000));
        assertEquals(1.0, Pids.get("A4").dec.v(new int[]{0x01, 0x10, 0x00, 0x00}), 0.01);
        assertEquals(0.0, Pids.get("8E").dec.v(new int[]{0x7D}), 0.01);
    }

    @Test public void waitsForIgnition() throws Exception {
        SimTransport t = new SimTransport(); t.delay = 0; t.ignition = false; t.open();
        Elm e = new Elm(t);
        e.initAdapter();
        assertTrue(e.adapter.startsWith("STN"));
        assertFalse(e.findVehicle());
        assertFalse(e.findVehicle());
        t.ignition = true;
        assertTrue(e.findVehicle());
        assertEquals(6, e.proto);
        assertNotNull(e.query(1, 0x0C, 1000));
    }

    @Test public void probe() throws Exception {
        Elm e = elm();
        assertEquals("ok", e.probe(0x0C)[0]);
        assertEquals("none", e.probe(0x7C)[0]);
    }
}
