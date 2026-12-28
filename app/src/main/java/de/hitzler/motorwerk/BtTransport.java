package de.hitzler.motorwerk;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;

import de.hitzler.motorwerk.obd.Diag;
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
            int bond = d.getBondState();
            Diag.note("Bluetooth: Kopplung " + (bond == BluetoothDevice.BOND_BONDED ? "vorhanden" : bond == BluetoothDevice.BOND_BONDING ? "läuft gerade" : "FEHLT") + ", Adresse " + addr);
            try {
                sock = d.createRfcommSocketToServiceRecord(SPP);
                sock.connect();
            } catch (IOException first) {
                Diag.note("1. Versuch (gesichert) fehlgeschlagen: " + first.getMessage());
                try { if (sock != null) sock.close(); } catch (Exception ignored) {}
                try { Thread.sleep(600); } catch (InterruptedException ignored) {}
                try {
                    sock = d.createInsecureRfcommSocketToServiceRecord(SPP);
                    sock.connect();
                } catch (IOException second) {
                    Diag.note("2. Versuch (ungesichert) fehlgeschlagen: " + second.getMessage());
                    try { if (sock != null) sock.close(); } catch (Exception ignored) {}
                    // 3. Versuch: fester Kanal 1, hilft bei manchen Adaptern, wenn die Dienstsuche scheitert
                    try {
                        sock = (BluetoothSocket) d.getClass().getMethod("createRfcommSocket", int.class).invoke(d, 1);
                        sock.connect();
                        Diag.note("3. Versuch (Kanal 1) erfolgreich");
                    } catch (Exception third) {
                        Diag.note("3. Versuch (Kanal 1) fehlgeschlagen: " + (third.getCause() != null ? third.getCause().getMessage() : third.getMessage()));
                        throw second;
                    }
                }
            }
            in = sock.getInputStream();
            out = sock.getOutputStream();
        } catch (SecurityException e) {
            throw new IOException("Bluetooth-Berechtigung fehlt");
        } catch (IOException e) {
            close();
            throw new IOException("Adapter nicht erreichbar. Steckt er, ist die Zündung an, und nutzt ihn gerade keine andere App?");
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
