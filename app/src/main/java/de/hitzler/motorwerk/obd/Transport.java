package de.hitzler.motorwerk.obd;

import java.io.IOException;

/** Verbindung zum Adapter: Bluetooth oder Simulation. */
public interface Transport {
    void open() throws IOException;
    /** Sendet einen Befehl und liefert die Antwort bis zum Prompt '>' (ohne Prompt). */
    String exchange(String cmd, int timeoutMs) throws IOException;
    void close();
}
