package de.hitzler.motorwerk;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/** Bestätigung der Installation und Neustart nach einem Update. */
public class UpdateReceiver extends BroadcastReceiver {
    @SuppressWarnings("deprecation")
    @Override
    public void onReceive(Context c, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            try {
                String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
                Prefs.sp(c).edit().putString("updatedTo", v).apply();
            } catch (Exception ignored) {}
            Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { c.startActivity(open); } catch (Exception ignored) {}
            try {
                NotificationManager nm = c.getSystemService(NotificationManager.class);
                nm.createNotificationChannel(new NotificationChannel("update", "Updates", NotificationManager.IMPORTANCE_HIGH));
                PendingIntent pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                nm.notify(2, new Notification.Builder(c, "update").setSmallIcon(R.drawable.ic_stat)
                        .setContentTitle("MotorWerk aktualisiert").setContentText("Tippen zum Öffnen")
                        .setContentIntent(pi).setAutoCancel(true).build());
            } catch (Exception ignored) {}
            return;
        }
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { c.startActivity(confirm); } catch (Exception ignored) {}
            }
        }
    }
}
