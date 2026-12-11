package de.hitzler.motorwerk.obd;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** ELM327/STN-Dialog über beliebige Streams (Bluetooth-SPP). */
public abstract class StreamTransport implements Transport {
    protected InputStream in;
    protected OutputStream out;

    @Override
    public String exchange(String cmd, int timeoutMs) throws IOException {
        if (in == null || out == null) throw new IOException("nicht verbunden");
        // Reste verwerfen
        while (in.available() > 0) { if (in.read() < 0) break; }
        out.write((cmd + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder sb = new StringBuilder();
        long end = System.currentTimeMillis() + timeoutMs;
        byte[] buf = new byte[256];
        while (System.currentTimeMillis() < end) {
            int av = in.available();
            if (av <= 0) {
                try { Thread.sleep(4); } catch (InterruptedException e) { throw new IOException("abgebrochen"); }
                continue;
            }
            int n = in.read(buf, 0, Math.min(av, buf.length));
            if (n < 0) throw new IOException("Verbindung beendet");
            for (int i = 0; i < n; i++) {
                char c = (char) (buf[i] & 0xff);
                if (c == '>') return sb.toString();
                if (c != 0) sb.append(c);
            }
        }
        throw new IOException("Zeitüberschreitung bei " + cmd);
    }
}
