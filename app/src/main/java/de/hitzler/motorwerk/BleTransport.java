package de.hitzler.motorwerk;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;

import de.hitzler.motorwerk.obd.Transport;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Bluetooth LE: serielle Brücke über eine Benachrichtigungs- und eine Schreib-Eigenschaft (wie bei BLE-ELM327-Adaptern). */
public class BleTransport implements Transport {
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    /** Bekannte serielle Dienste: {Dienst, Benachrichtigung, Schreiben}. */
    private static final String[][] KNOWN = {
            {"0000ffe0", "0000ffe1", "0000ffe1"},
            {"0000fff0", "0000fff1", "0000fff2"},
            {"000018f0", "00002af0", "00002af1"},
            {"6e400001", "6e400003", "6e400002"},
            {"49535343-fe7d", "49535343-1e4d", "49535343-8841"},
            {"e7810a71", "bef8d6c9", "bef8d6c9"},
    };

    private final Context ctx;
    private final String addr;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic wr, nt;
    private final LinkedBlockingQueue<byte[]> rx = new LinkedBlockingQueue<>();
    private volatile CountDownLatch connected, discovered, written, descDone, mtuDone;
    private volatile boolean up = false;
    private volatile int mtu = 23;
    /** Beschreibung der gefundenen Dienste (für den Adapter-Test). */
    public final StringBuilder info = new StringBuilder();

    public BleTransport(Context ctx, String addr) { this.ctx = ctx; this.addr = addr; }

    private final BluetoothGattCallback cb = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            up = state == BluetoothProfile.STATE_CONNECTED;
            CountDownLatch l = connected;
            if (l != null && (up || status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED)) l.countDown();
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) { CountDownLatch l = discovered; if (l != null) l.countDown(); }
        @Override public void onMtuChanged(BluetoothGatt g, int m, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = m;
            CountDownLatch l = mtuDone; if (l != null) l.countDown();
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) { CountDownLatch l = written; if (l != null) l.countDown(); }
        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) { CountDownLatch l = descDone; if (l != null) l.countDown(); }
        @SuppressWarnings("deprecation")
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (Build.VERSION.SDK_INT < 33) { byte[] v = c.getValue(); if (v != null) rx.add(v.clone()); }
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            if (value != null) rx.add(value.clone());
        }
    };

    private static String props(int p) {
        StringBuilder s = new StringBuilder();
        if ((p & BluetoothGattCharacteristic.PROPERTY_READ) != 0) s.append("lesen ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) s.append("schreiben ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) s.append("schreiben-ohne-Antwort ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) s.append("melden ");
        if ((p & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) s.append("anzeigen ");
        return s.toString().trim();
    }

    private static boolean canWrite(BluetoothGattCharacteristic c) {
        return (c.getProperties() & (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0;
    }

    private static boolean canNotify(BluetoothGattCharacteristic c) {
        return (c.getProperties() & (BluetoothGattCharacteristic.PROPERTY_NOTIFY | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0;
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    @Override
    public void open() throws IOException {
        BluetoothManager bm = ctx.getSystemService(BluetoothManager.class);
        BluetoothAdapter a = bm == null ? null : bm.getAdapter();
        if (a == null) throw new IOException("Dieses Gerät hat kein Bluetooth");
        if (!a.isEnabled()) throw new IOException("Bluetooth ist ausgeschaltet");
        try {
            BluetoothDevice d = a.getRemoteDevice(addr);
            connected = new CountDownLatch(1);
            gatt = d.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null || !connected.await(12, TimeUnit.SECONDS) || !up)
                throw new IOException("Adapter nicht erreichbar. Steckt er, und ist die Zündung an?");
            mtuDone = new CountDownLatch(1);
            if (gatt.requestMtu(185)) mtuDone.await(2, TimeUnit.SECONDS);
            discovered = new CountDownLatch(1);
            if (!gatt.discoverServices() || !discovered.await(10, TimeUnit.SECONDS))
                throw new IOException("Dienste des Adapters ließen sich nicht lesen");
            // Dienste beschreiben und passende Eigenschaften suchen
            BluetoothGattCharacteristic anyW = null, anyN = null;
            for (BluetoothGattService s : gatt.getServices()) {
                String su = s.getUuid().toString().toLowerCase();
                info.append("Dienst ").append(su).append('\n');
                boolean generic = su.startsWith("00001800") || su.startsWith("00001801") || su.startsWith("0000180a");
                for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                    String cu = c.getUuid().toString().toLowerCase();
                    info.append("  ").append(cu).append("  [").append(props(c.getProperties())).append("]\n");
                    for (String[] k : KNOWN) {
                        if (!su.startsWith(k[0])) continue;
                        if (cu.startsWith(k[1]) && canNotify(c) && nt == null) nt = c;
                        if (cu.startsWith(k[2]) && canWrite(c) && wr == null) wr = c;
                    }
                    if (!generic) {
                        if (anyW == null && canWrite(c)) anyW = c;
                        if (anyN == null && canNotify(c)) anyN = c;
                    }
                }
            }
            boolean known = wr != null && nt != null;
            if (!known) { wr = anyW; nt = anyN; }
            if (wr == null || nt == null) throw new IOException("Adapter bietet keine serielle Verbindung an");
            info.append(known ? "Bekannter serieller Dienst gefunden.\n" : "Kein bekannter serieller Dienst – nutze die erste passende Eigenschaft.\n");
            info.append("Schreiben: ").append(wr.getUuid()).append("\nEmpfangen: ").append(nt.getUuid()).append("\nPaketgröße: ").append(mtu).append('\n');
            gatt.setCharacteristicNotification(nt, true);
            BluetoothGattDescriptor desc = nt.getDescriptor(CCCD);
            if (desc != null) {
                byte[] v = (nt.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                        ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
                descDone = new CountDownLatch(1);
                boolean ok;
                if (Build.VERSION.SDK_INT >= 33) ok = gatt.writeDescriptor(desc, v) == BluetoothGatt.GATT_SUCCESS;
                else { desc.setValue(v); ok = gatt.writeDescriptor(desc); }
                if (ok) descDone.await(4, TimeUnit.SECONDS);
            }
        } catch (SecurityException e) {
            close();
            throw new IOException("Bluetooth-Berechtigung fehlt");
        } catch (InterruptedException e) {
            close();
            throw new IOException("abgebrochen");
        } catch (IllegalArgumentException e) {
            close();
            throw new IOException("Kein Adapter ausgewählt");
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    @Override
    public String exchange(String cmd, int timeoutMs) throws IOException {
        BluetoothGatt g = gatt;
        if (g == null || wr == null || !up) throw new IOException("Verbindung beendet");
        rx.clear();
        try {
            byte[] all = (cmd + "\r").getBytes("US-ASCII");
            int chunk = Math.max(20, Math.min(mtu - 3, 180));
            boolean withResp = (wr.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
            int type = withResp ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
            for (int off = 0; off < all.length; off += chunk) {
                byte[] part = java.util.Arrays.copyOfRange(all, off, Math.min(all.length, off + chunk));
                written = new CountDownLatch(1);
                boolean ok = false;
                for (int tries = 0; tries < 5 && !ok; tries++) {
                    if (Build.VERSION.SDK_INT >= 33) ok = g.writeCharacteristic(wr, part, type) == BluetoothGatt.GATT_SUCCESS;
                    else { wr.setWriteType(type); wr.setValue(part); ok = g.writeCharacteristic(wr); }
                    if (!ok) Thread.sleep(25);
                }
                if (!ok) throw new IOException("Senden fehlgeschlagen");
                written.await(withResp ? 1500 : 60, TimeUnit.MILLISECONDS);
            }
            StringBuilder sb = new StringBuilder();
            long end = System.currentTimeMillis() + timeoutMs;
            while (true) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                if (!up) throw new IOException("Verbindung beendet");
                byte[] b = rx.poll(Math.min(left, 250), TimeUnit.MILLISECONDS);
                if (b == null) continue;
                for (byte x : b) {
                    char c = (char) (x & 0xff);
                    if (c == '>') return sb.toString();
                    if (c != 0) sb.append(c);
                }
            }
            if (sb.length() > 0) throw new IOException("Unvollständige Antwort auf " + cmd + ": " + sb.toString().trim());
            throw new IOException("Zeitüberschreitung bei " + cmd);
        } catch (InterruptedException e) {
            throw new IOException("abgebrochen");
        } catch (SecurityException e) {
            throw new IOException("Bluetooth-Berechtigung fehlt");
        }
    }

    @SuppressLint("MissingPermission")
    @Override
    public void close() {
        BluetoothGatt g = gatt;
        gatt = null; up = false;
        if (g != null) {
            try { g.disconnect(); } catch (Exception ignored) {}
            try { g.close(); } catch (Exception ignored) {}
        }
    }
}
