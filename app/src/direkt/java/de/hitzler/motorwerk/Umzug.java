package de.hitzler.motorwerk;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.Calendar;

/**
 * Umzug zu Google Play: erinnert alle zwei Tage um 18 Uhr daran, Chris die Google-Adresse zu schicken,
 * bis in der App „Adresse geschickt“ eingeschaltet ist. Läuft nur auf dem Handy, sendet nichts. Gibt es nur in der Direkt-Fassung.
 */
public class Umzug extends BroadcastReceiver {
    /** Einladungsseite des internen Tests, öffnet sich nur für freigeschaltete Google-Adressen. */
    static final String PLAY_LINK = "https://play.google.com/apps/internaltest/4699151487902339166";
    private static final String ACTION = "de.hitzler.motorwerk.UMZUG";
    private static final long EVERY_DAYS = 2;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("umzug", Context.MODE_PRIVATE); }

    static boolean sent(Context c) { return prefs(c).getBoolean("sent", false); }

    static void setSent(Context c, boolean on) { prefs(c).edit().putBoolean("sent", on).apply(); schedule(c); }

    /** Wecker auf das nächste 18 Uhr stellen; löschen, sobald die Adresse geschickt ist. */
    static void schedule(Context c) {
        try {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            PendingIntent pi = PendingIntent.getBroadcast(c, 8, new Intent(c, Umzug.class).setAction(ACTION),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            am.cancel(pi);
            if (sent(c)) return;
            Calendar at = Calendar.getInstance();
            at.set(Calendar.HOUR_OF_DAY, 18); at.set(Calendar.MINUTE, 0); at.set(Calendar.SECOND, 0); at.set(Calendar.MILLISECOND, 0);
            if (at.getTimeInMillis() <= System.currentTimeMillis() + 30000) at.add(Calendar.DAY_OF_YEAR, 1);
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), pi);
        } catch (Exception ignored) {}
    }

    private static long today() {
        Calendar n = Calendar.getInstance();
        return Math.floorDiv(n.getTimeInMillis() + n.get(Calendar.ZONE_OFFSET) + n.get(Calendar.DST_OFFSET), 86400000L);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (ACTION.equals(intent.getAction())) {
            long today = today(), last = prefs(c).getLong("last", 0);
            // last > today: Uhr des Handys wurde zurückgestellt
            if (!sent(c) && (today - last >= EVERY_DAYS || last > today)) {
                prefs(c).edit().putLong("last", today).apply();
                try {
                    NotificationManager nm = c.getSystemService(NotificationManager.class);
                    nm.createNotificationChannel(new NotificationChannel("umzug", "Umzug zu Google Play", NotificationManager.IMPORTANCE_DEFAULT));
                    String t = "Bitte schick Chris deine Google-E-Mail-Adresse. Ohne sie bekommst du keine Updates mehr.";
                    PendingIntent open = PendingIntent.getActivity(c, 9, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
                    nm.notify(4, new Notification.Builder(c, "umzug").setSmallIcon(R.drawable.ic_stat).setContentTitle("MotorWerk zieht um")
                            .setContentText(t).setStyle(new Notification.BigTextStyle().bigText(t)).setContentIntent(open).setAutoCancel(true).build());
                } catch (Exception ignored) {}
            }
        }
        schedule(c);
    }
}
