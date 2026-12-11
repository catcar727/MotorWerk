package de.hitzler.motorwerk;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;

import de.hitzler.motorwerk.obd.StreamTransport;

import java.io.IOException;
import java.util.UUID;

/** Klassisches Bluetooth (SPP) – so spricht Android mit dem OBDLink MX+ und ELM327-Adaptern. */
public class BtTransport extends StreamTransport {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final Context ctx;
    private final String addr;
    private BluetoothSocket sock;

    public BtTransport(Context ctx, String addr) { this.ctx = ctx; this.addr = addr; }

    @SuppressLint("MissingPermission")
    @Override
    public void open() throws IOException {
        BluetoothManager bm = ctx.getSystemService(BluetoothManager.class);
        BluetoothAdapter a = bm == null ? null : bm.getAdapter();
        if (a == null) throw new IOException("Dieses Gerät hat kein Bluetooth");
        if (!a.isEnabled()) throw new IOException("Bluetooth ist ausgeschaltet");
        BluetoothDevice d;
        try { d = a.getRemoteDevice(addr); } catch (Exception e) { throw new IOException("Kein Adapter ausgewählt"); }
        try {
            try { a.cancelDiscovery(); } catch (Exception ignored) {}
            try {
                sock = d.createRfcommSocketToServiceRecord(SPP);
                sock.connect();
            } catch (IOException first) {
                try { if (sock != null) sock.close(); } catch (Exception ignored) {}
                sock = d.createInsecureRfcommSocketToServiceRecord(SPP);
                sock.connect();
            }
            in = sock.getInputStream();
            out = sock.getOutputStream();
        } catch (SecurityException e) {
            throw new IOException("Bluetooth-Berechtigung fehlt");
        } catch (IOException e) {
            close();
            throw new IOException("Adapter nicht erreichbar. Steckt er, und ist die Zündung an?");
        }
    }

    @Override
    public void close() {
        try { if (in != null) in.close(); } catch (Exception ignored) {}
        try { if (out != null) out.close(); } catch (Exception ignored) {}
        try { if (sock != null) sock.close(); } catch (Exception ignored) {}
        in = null; out = null; sock = null;
    }
}
