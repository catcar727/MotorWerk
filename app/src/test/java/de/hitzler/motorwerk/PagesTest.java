package de.hitzler.motorwerk;

import static org.junit.Assert.*;
import org.json.JSONObject;
import org.junit.Test;
import java.util.List;

public class PagesTest {
    /** Ältere Einstellungen (Liste + pro Seite) werden der Reihe nach auf Seiten verteilt. */
    @Test public void oldListIsChunked() throws Exception {
        JSONObject cfg = new JSONObject("{\"auto\":{\"perPage\":2,\"layout\":\"fokus\",\"tiles\":[{\"id\":\"0D\"},{\"id\":\"0C\"},{\"id\":\"05\"}]}}");
        List<Prefs.Page> p = Prefs.autoPages(cfg);
        assertEquals(2, p.size());
        assertEquals(2, p.get(0).tiles.size());
        assertEquals("05", p.get(1).tiles.get(0).id);
        assertEquals("fokus", p.get(1).layout);
        assertEquals(3, Prefs.autoTiles(cfg).size());
    }

    /** Freie Seiten: unterschiedlich viele Anzeigen, dieselbe Anzeige mehrfach, leere Seiten zählen nicht, höchstens vier. */
    @Test public void freePages() throws Exception {
        JSONObject cfg = new JSONObject("{\"auto\":{\"pages\":[{\"layout\":\"raster\",\"tiles\":[{\"id\":\"0D\",\"s\":\"tacho\",\"c\":\"ampel\"}]},{\"tiles\":[]},"
                + "{\"layout\":\"fokus\",\"tiles\":[{\"id\":\"0D\"},{\"id\":\"0C\"},{\"id\":\"05\"},{\"id\":\"04\"},{\"id\":\"11\"}]}]}}");
        List<Prefs.Page> p = Prefs.autoPages(cfg);
        assertEquals(2, p.size());
        assertEquals(1, p.get(0).tiles.size());
        assertEquals("ampel", p.get(0).tiles.get(0).color);
        assertEquals(5, p.get(1).tiles.size());
        assertEquals("fokus", p.get(1).layout);
        assertEquals(6, Prefs.autoTiles(cfg).size());
        // eine einzelne Anzeige ohne Platzangabe füllt die Seite
        Prefs.Tile t = p.get(0).tiles.get(0);
        assertArrayEquals(new int[]{0, 0, 4, 2}, new int[]{t.x, t.y, t.w, t.h});
    }

    /** Ältere Seiten ohne Platzangabe werden nach Anzahl aufgeteilt; „Fokus“ macht die erste Anzeige groß. */
    @Test public void oldPagesGetAGrid() throws Exception {
        JSONObject cfg = new JSONObject("{\"auto\":{\"pages\":[{\"layout\":\"fokus\",\"tiles\":[{\"id\":\"0D\"},{\"id\":\"0C\"},{\"id\":\"05\"},{\"id\":\"04\"}]},"
                + "{\"layout\":\"raster\",\"tiles\":[{\"id\":\"0D\"},{\"id\":\"0C\"},{\"id\":\"05\"},{\"id\":\"04\"}]}]}}");
        List<Prefs.Page> p = Prefs.autoPages(cfg);
        Prefs.Tile big = p.get(0).tiles.get(0), eq = p.get(1).tiles.get(3);
        assertArrayEquals(new int[]{0, 0, 2, 2}, new int[]{big.x, big.y, big.w, big.h});
        assertArrayEquals(new int[]{2, 1, 2, 1}, new int[]{eq.x, eq.y, eq.w, eq.h});
        assertTrue(Prefs.placed(p.get(0)) && Prefs.placed(p.get(1)));
    }

    /** Ein gesetzter Platz bleibt; überlappt etwas oder ragt es hinaus, wird die Seite neu aufgeteilt. */
    @Test public void gridIsKeptOrRepaired() throws Exception {
        JSONObject ok = new JSONObject("{\"auto\":{\"pages\":[{\"tiles\":[{\"id\":\"0D\",\"x\":2,\"y\":0,\"w\":2,\"h\":2},{\"id\":\"0C\",\"x\":0,\"y\":1,\"w\":1,\"h\":1}]}]}}");
        Prefs.Tile a = Prefs.autoPages(ok).get(0).tiles.get(0);
        assertArrayEquals(new int[]{2, 0, 2, 2}, new int[]{a.x, a.y, a.w, a.h});
        JSONObject bad = new JSONObject("{\"auto\":{\"pages\":[{\"tiles\":[{\"id\":\"0D\",\"x\":2,\"y\":0,\"w\":3,\"h\":2},{\"id\":\"0C\",\"x\":2,\"y\":0,\"w\":1,\"h\":1}]}]}}");
        assertTrue(Prefs.placed(Prefs.autoPages(bad).get(0)));
    }

    /** Ohne eigene Auto-Auswahl gilt die vom Handy, vier pro Seite. */
    @Test public void fallsBackToPhoneTiles() throws Exception {
        JSONObject cfg = new JSONObject("{\"perPage\":6,\"tiles\":[{\"id\":\"0D\"},{\"id\":\"0C\"},{\"id\":\"05\"},{\"id\":\"04\"},{\"id\":\"11\"}]}");
        List<Prefs.Page> p = Prefs.autoPages(cfg);
        assertEquals(2, p.size());
        assertEquals(4, p.get(0).tiles.size());
    }

    /** Quer-Seite: gespeicherte Plätze gelten, leere bleiben leer, Anzeigen ohne oder mit doppeltem Platz rücken nach. */
    @Test public void querSlots() throws Exception {
        JSONObject cfg = new JSONObject("{\"auto\":{\"pages\":[{\"layout\":\"quer\",\"tiles\":[{\"id\":\"0D\",\"q\":1},{\"id\":\"05\",\"q\":4},{\"id\":\"0C\"},{\"id\":\"04\",\"q\":4}]}]}}");
        Prefs.Tile[] s = Prefs.querSlots(Prefs.autoPages(cfg).get(0).tiles);
        assertEquals("0C", s[0].id); assertEquals("0D", s[1].id); assertEquals("04", s[2].id);
        assertNull(s[3]); assertEquals("05", s[4].id); assertNull(s[5]);
    }

    /** Kilometerstand aus einer echten Antwort des Autos (41A6 00117C75) und die Uhrzeit ohne Verbindung. */
    @Test public void kilometerstand() {
        assertEquals(114597.3, de.hitzler.motorwerk.obd.Pids.get("A6").dec.v(new int[]{0x00, 0x11, 0x7C, 0x75}), 0.001);
        double u = Hub.get("UH", 1); assertTrue(u >= 0 && u < 1440);
        assertTrue(de.hitzler.motorwerk.obd.Pids.get("UH").computed() && de.hitzler.motorwerk.obd.Pids.get("TK").computed());
    }
}
