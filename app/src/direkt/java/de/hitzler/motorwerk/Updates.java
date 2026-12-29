package de.hitzler.motorwerk;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/** Selbst-Update über den Repo-Kanal. Gibt es nur in der Direkt-Fassung; in der Oberfläche als "U" erreichbar. */
class Updates {
    private final Activity act;
    private final WebView web;

    private Updates(Activity a, WebView w) { act = a; web = w; }

    static void attach(Activity a, WebView w) {
        w.addJavascriptInterface(new Updates(a, w), "U");
        Umzug.schedule(a.getApplicationContext());
    }

    private void js(String code) { web.post(() -> web.evaluateJavascript(code, null)); }

    private static String q(String s) { return JSONObject.quote(s == null ? "" : s); }

    @JavascriptInterface public String updatedTo() {
        String v = Prefs.sp(act).getString("updatedTo", "");
        Prefs.sp(act).edit().remove("updatedTo").apply();
        return v;
    }

    /** Lädt das Update nur herunter (Ordner Downloads), damit es mit einem anderen Installer eingespielt werden kann. */
    @JavascriptInterface public void downloadUpdate(final String url, final long size, final String sha256, final String fileName) {
        new Thread(() -> {
            Uri item = null;
            try {
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive");
                if (Build.VERSION.SDK_INT >= 29) {
                    cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
                    item = act.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                }
                if (item == null) throw new Exception("Ordner Downloads nicht beschreibbar");
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(30000);
                long total = c.getContentLengthLong(); if (total <= 0) total = size;
                long done = 0; int last = -1;
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                try (InputStream in = c.getInputStream(); OutputStream out = act.getContentResolver().openOutputStream(item)) {
                    byte[] buf = new byte[16384]; int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n); md.update(buf, 0, n); done += n;
                        if (total > 0) { int pc = (int) Math.min(100, done * 100 / total); if (pc != last) { last = pc; js("window.onUpdProgress&&onUpdProgress(" + pc + ")"); } }
                    }
                }
                StringBuilder hex = new StringBuilder();
                for (byte b : md.digest()) hex.append(String.format("%02x", b));
                if (size > 0 && done != size) throw new Exception("Dateigröße stimmt nicht");
                if (sha256 != null && !sha256.isEmpty() && !sha256.equalsIgnoreCase(hex.toString())) throw new Exception("Prüfsumme stimmt nicht");
                js("window.onUpdSaved&&onUpdSaved(" + q(fileName) + ")");
            } catch (Exception e) {
                try { if (item != null) act.getContentResolver().delete(item, null, null); } catch (Exception ignored) {}
                js("window.onUpdError&&onUpdError(" + q(String.valueOf(e.getMessage())) + ")");
            }
        }).start();
    }

    @JavascriptInterface public boolean canOverlay() { return Settings.canDrawOverlays(act); }

    @JavascriptInterface public void allowOverlay() {
        try { act.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + act.getPackageName()))); } catch (Exception ignored) {}
    }

    @JavascriptInterface public boolean canInstall() { return act.getPackageManager().canRequestPackageInstalls(); }

    @JavascriptInterface public void allowInstall() {
        try { act.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName()))); } catch (Exception ignored) {}
    }

    /** Lädt das Update, prüft Größe und SHA-256 und übergibt es an den Paketinstaller. */
    @JavascriptInterface public void installUpdate(final String url, final long size, final String sha256) {
        new Thread(() -> {
            try {
                File f = new File(act.getCacheDir(), "update.apk");
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setConnectTimeout(10000);
                c.setReadTimeout(30000);
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) c = (HttpURLConnection) new URL(c.getHeaderField("Location")).openConnection();
                long total = c.getContentLengthLong();
                if (total <= 0) total = size;
                long done = 0;
                int last = -1;
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        md.update(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            int pc = (int) Math.min(100, done * 100 / total);
                            if (pc != last) { last = pc; js("window.onUpdProgress&&onUpdProgress(" + pc + ")"); }
                        }
                    }
                }
                StringBuilder hex = new StringBuilder();
                for (byte b : md.digest()) hex.append(String.format("%02x", b));
                if (size > 0 && done != size) throw new Exception("Dateigröße stimmt nicht");
                if (sha256 != null && !sha256.isEmpty() && !sha256.equalsIgnoreCase(hex.toString())) throw new Exception("Prüfsumme stimmt nicht");
                PackageInstaller pi = act.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                int id = pi.createSession(sp);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("motorwerk.apk", 0, f.length())) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    PendingIntent pend = PendingIntent.getBroadcast(act, id,
                            new Intent(act, UpdateReceiver.class),
                            PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                    js("window.onUpdProgress&&onUpdProgress(101)");
                    s.commit(pend.getIntentSender());
                }
            } catch (Exception e) {
                js("window.onUpdError&&onUpdError(" + q(String.valueOf(e.getMessage())) + ")");
            }
        }).start();
    }

    // ---- Umzug zu Google Play
    @JavascriptInterface public boolean moveSent() { return Umzug.sent(act); }

    @JavascriptInterface public void setMoveSent(boolean on) { Umzug.setSent(act.getApplicationContext(), on); }

    @JavascriptInterface public String playLink() { return Umzug.PLAY_LINK; }
}
