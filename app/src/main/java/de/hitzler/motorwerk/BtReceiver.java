package de.hitzler.motorwerk;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Startet die Verbindung, sobald sich das Handy mit einem der gewählten Bluetooth-Geräte verbindet (optional). */
public class BtReceiver extends BroadcastReceiver {
    @SuppressWarnings("deprecation")
    @Override
    public void onReceive(Context c, Intent intent) {
        if (!BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) return;
        org.json.JSONArray list = Prefs.carBtList(c);
        if (list.length() == 0 || Prefs.device(c).isEmpty() || ObdService.running()) return;
        BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (d == null) return;
        for (int i = 0; i < list.length(); i++) {
            org.json.JSONObject o = list.optJSONObject(i);
            if (o != null && d.getAddress().equalsIgnoreCase(o.optString("a"))) { ObdService.start(c); return; }
        }
    }
}
