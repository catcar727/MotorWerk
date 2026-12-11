package de.hitzler.motorwerk;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Startet die Verbindung, sobald sich das Handy mit dem Bluetooth des Autos verbindet (optional). */
public class BtReceiver extends BroadcastReceiver {
    @SuppressWarnings("deprecation")
    @Override
    public void onReceive(Context c, Intent intent) {
        if (!BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) return;
        String car = Prefs.sp(c).getString("carBt", "");
        if (car.isEmpty() || Prefs.device(c).isEmpty() || ObdService.running()) return;
        BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (d == null || !car.equalsIgnoreCase(d.getAddress())) return;
        ObdService.start(c);
    }
}
