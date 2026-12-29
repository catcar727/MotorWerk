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
        assertEquals(4, p.get(1).tiles.size());
        assertEquals("fokus", p.get(1).layout);
        assertEquals(5, Prefs.autoTiles(cfg).size());
    }

    /** Ohne eigene Auto-Auswahl gilt die vom Handy, vier pro Seite. */
    @Test public void fallsBackToPhoneTiles() throws Exception {
        JSONObject cfg = new JSONObject("{\"perPage\":6,\"tiles\":[{\"id\":\"0D\"},{\"id\":\"0C\"},{\"id\":\"05\"},{\"id\":\"04\"},{\"id\":\"11\"}]}");
        List<Prefs.Page> p = Prefs.autoPages(cfg);
        assertEquals(2, p.size());
        assertEquals(4, p.get(0).tiles.size());
    }
}
