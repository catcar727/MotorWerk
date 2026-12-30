package de.hitzler.motorwerk;

import static org.junit.Assert.*;
import org.junit.Before;
import org.junit.Test;

public class DriveTest {
    @Before public void reset() { Hub.val.clear(); Hub.ts.clear(); Drive.resetSprint(); }

    /** Gleichmäßig 0 → 120 km/h mit 12,5 km/h je Sekunde: 100 km/h nach 8,0 s. */
    @Test public void sprintTime() {
        long t = 1000000; double got = Double.NaN;
        for (int i = 0; i < 10; i++) { Drive.speed(t, 0); t += 200; }
        long start = t - 200; // letzter Wert im Stand
        for (int ms = 200; ms <= 10000; ms += 200) {
            double r = Drive.speed(start + ms, Math.floor(12.5 * ms / 1000.0));
            if (!Double.isNaN(r)) got = r;
        }
        assertEquals(8.0, got, 0.25);
        assertEquals(Drive.DONE, Drive.sprintState);
        assertEquals(got, Hub.get("ZH", 1000), 0.001);
    }

    @Test public void sprintAbortsWhenLiftingOff() {
        long t = 5000;
        Drive.speed(t, 0);
        Drive.speed(t += 300, 12); Drive.speed(t += 300, 40); Drive.speed(t += 300, 60);
        assertEquals(Drive.RUN, Drive.sprintState);
        Drive.speed(t += 300, 50);
        assertEquals(Drive.WAIT, Drive.sprintState);
        assertTrue(Double.isNaN(Drive.speed(t += 300, 110))); // ohne neuen Stand keine Wertung
        assertTrue(Double.isNaN(Hub.get("ZH", 1000)));
    }

    @Test public void rollingStartDoesNotCount() {
        long t = 5000;
        assertTrue(Double.isNaN(Drive.speed(t, 60)));
        assertTrue(Double.isNaN(Drive.speed(t + 500, 105)));
    }

    @Test public void peaksKeepHighestAndSurviveClearLive() {
        Hub.put("0C", 3000); Drive.updatePeaks();
        Hub.put("0C", 5200); Drive.updatePeaks();
        Hub.put("0C", 1800); Drive.updatePeaks();
        assertEquals(5200, Drive.peak("XR"), 0.01);
        Hub.clearLive();
        assertEquals(5200, Drive.peak("XR"), 0.01);
        assertTrue(Double.isNaN(Hub.get("0C", 10000)));
        Drive.resetPeaks();
        assertTrue(Double.isNaN(Drive.peak("XR")));
    }

    @Test public void shiftHints() {
        assertEquals(1, Drive.shiftHint(3100, 40, 80, 3000));
        assertEquals(0, Drive.shiftHint(2200, 40, 80, 3000));
        assertEquals(-1, Drive.shiftHint(1100, 85, 50, 3000));
        assertEquals(0, Drive.shiftHint(800, 20, 0, 3000));
        assertEquals(0.0, Drive.bandFrac(1000, 3000), 0.001);
        assertEquals(0.5, Drive.bandFrac(2025, 3000), 0.001);
        assertEquals(1.0, Drive.bandFrac(3200, 3000), 0.001);
    }
}
