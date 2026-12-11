package de.hitzler.motorwerk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.core.content.FileProvider;

import de.hitzler.motorwerk.obd.Dtc;
import de.hitzler.motorwerk.obd.Pid;
import de.hitzler.motorwerk.obd.Pids;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    private WebView web;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean ready = false;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);
        s.setUserAgentString(s.getUserAgentString() + " MotorWerk/" + versionName());
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("file:")) return false;
                openUrlNow(u);
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                ready = true;
                pushInsets(v.getRootWindowInsets());
            }
        });
        web.addJavascriptInterface(new Bridge(), "N");
        web.setOnApplyWindowInsetsListener((v, ins) -> { pushInsets(ins); return ins; });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, new OnBackInvokedCallback() {
                        @Override public void onBackInvoked() { handleBack(); }
                    });
        }
    }

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    private void pushInsets(WindowInsets ins) {
        if (ins == null || !ready) return;
        float d = getResources().getDisplayMetrics().density;
        int top, bot;
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            android.graphics.Insets ime = ins.getInsets(WindowInsets.Type.ime());
            top = i.top;
            bot = Math.max(i.bottom, ime.bottom);
        } else {
            top = ins.getSystemWindowInsetTop();
            bot = ins.getSystemWindowInsetBottom();
        }
        js("document.documentElement.style.setProperty('--sat','" + Math.round(top / d) + "px');"
                + "document.documentElement.style.setProperty('--sab','" + Math.round(bot / d) + "px')");
    }

    private void js(final String code) {
        h.post(() -> { if (web != null) web.evaluateJavascript(code, null); });
    }

    private static String q(String s) { return JSONObject.quote(s == null ? "" : s); }

    private void handleBack() {
        web.evaluateJavascript("window.onBack?onBack():false", v -> { if (!"true".equals(v)) finish(); });
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() { handleBack(); }

    @Override
    protected void onResume() {
        super.onResume();
        if (ready) js("window.onResume&&onResume()");
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        js("window.onPerms&&onPerms()");
    }

    private void openUrlNow(String u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
    }

    private boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private boolean btOk() { return Build.VERSION.SDK_INT < 31 || has(Manifest.permission.BLUETOOTH_CONNECT); }

    // ------------------------------------------------------------------ Bridge
    private class Bridge {
        @JavascriptInterface public String version() { return versionName(); }

        @JavascriptInterface public String deviceInfo() {
            return "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") · " + Build.MANUFACTURER + " " + Build.MODEL;
        }

        @JavascriptInterface public String updatedTo() {
            String v = Prefs.sp(MainActivity.this).getString("updatedTo", "");
            Prefs.sp(MainActivity.this).edit().remove("updatedTo").apply();
            return v;
        }

        // ---- Berechtigungen
        @JavascriptInterface public String perms() {
            JSONObject o = new JSONObject();
            try {
                o.put("bt", btOk());
                o.put("loc", has(Manifest.permission.ACCESS_FINE_LOCATION));
                o.put("bg", Build.VERSION.SDK_INT < 29 || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION));
                o.put("notif", Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS));
            } catch (Exception ignored) {}
            return o.toString();
        }

        @JavascriptInterface public void requestPerms() {
            List<String> l = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= 31 && !has(Manifest.permission.BLUETOOTH_CONNECT)) l.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) l.add(Manifest.permission.ACCESS_FINE_LOCATION);
            if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) l.add(Manifest.permission.POST_NOTIFICATIONS);
            if (!l.isEmpty()) h.post(() -> requestPermissions(l.toArray(new String[0]), 12));
        }

        @JavascriptInterface public void requestBgLocation() {
            if (Build.VERSION.SDK_INT >= 29) h.post(() -> requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 13));
        }

        @JavascriptInterface public void openAppInfo() {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {}
        }

        @JavascriptInterface public void btSettings() {
            try { startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); } catch (Exception ignored) {}
        }

        // ---- Adapter
        @SuppressLint("MissingPermission")
        @JavascriptInterface public String devices() {
            JSONArray a = new JSONArray();
            try {
                if (!btOk()) return a.toString();
                BluetoothManager bm = getSystemService(BluetoothManager.class);
                BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
                if (ad == null) return a.toString();
                Set<BluetoothDevice> set = ad.getBondedDevices();
                if (set != null) for (BluetoothDevice d : set) {
                    JSONObject o = new JSONObject();
                    o.put("n", d.getName() == null ? d.getAddress() : d.getName());
                    o.put("a", d.getAddress());
                    a.put(o);
                }
            } catch (Exception ignored) {}
            return a.toString();
        }

        @JavascriptInterface public void setDevice(String addr, String name) {
            Prefs.sp(MainActivity.this).edit().putString("dev", addr).putString("devName", name).apply();
        }

        @JavascriptInterface public void setCarBt(String addr, String name) {
            Prefs.sp(MainActivity.this).edit().putString("carBt", addr).putString("carBtName", name).apply();
        }

        @JavascriptInterface public void setDemo(boolean on) {
            Prefs.sp(MainActivity.this).edit().putBoolean("demo", on).apply();
        }

        @JavascriptInterface public void connect() { ObdService.start(MainActivity.this); }

        @JavascriptInterface public void disconnect() { ObdService.stop(MainActivity.this); }

        @JavascriptInterface public void keepOn(boolean on) {
            h.post(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        // ---- Zustand
        @JavascriptInterface public String state() {
            JSONObject o = new JSONObject();
            try {
                o.put("s", Hub.state); o.put("msg", Hub.msg); o.put("adapter", Hub.adapter); o.put("proto", Hub.protoName);
                o.put("vin", Hub.vin); o.put("demo", Prefs.demo(MainActivity.this));
                o.put("dev", Prefs.device(MainActivity.this)); o.put("devName", Prefs.deviceName(MainActivity.this));
                o.put("carBt", Prefs.sp(MainActivity.this).getString("carBt", "")); o.put("carBtName", Prefs.sp(MainActivity.this).getString("carBtName", ""));
                o.put("nsup", Hub.supported == null ? 0 : Hub.supported.size());
                Trips.Live t = Hub.trip;
                o.put("trip", t == null ? JSONObject.NULL : t.summary(false));
                o.put("alert", Hub.lastAlert); o.put("alertT", Hub.lastAlertTime);
            } catch (Exception ignored) {}
            return o.toString();
        }

        @JavascriptInterface public String live() {
            JSONObject o = new JSONObject();
            long now = System.currentTimeMillis();
            try {
                for (Map.Entry<String, Double> e : Hub.val.entrySet()) {
                    Long t = Hub.ts.get(e.getKey());
                    if (t != null && now - t < 6000 && !e.getValue().isNaN() && !e.getValue().isInfinite()) o.put(e.getKey(), Math.round(e.getValue() * 100) / 100.0);
                }
            } catch (Exception ignored) {}
            return o.toString();
        }

        @JavascriptInterface public String catalog() {
            JSONArray a = new JSONArray();
            Set<String> sup = Hub.supported;
            try {
                for (Pid p : Pids.all()) {
                    JSONObject o = new JSONObject();
                    o.put("id", p.id); o.put("n", p.name); o.put("k", p.kurz); o.put("u", p.unit);
                    o.put("min", p.min); o.put("max", p.max); o.put("d", p.digits); o.put("c", p.computed());
                    if (!Double.isNaN(p.warnHi)) o.put("hi", p.warnHi);
                    if (!Double.isNaN(p.warnLo)) o.put("lo", p.warnLo);
                    o.put("sup", sup == null ? JSONObject.NULL : (p.computed() || sup.contains(p.id)));
                    a.put(o);
                }
            } catch (Exception ignored) {}
            return a.toString();
        }

        @JavascriptInterface public String cfg() { return Prefs.cfg(MainActivity.this).toString(); }

        @JavascriptInterface public void setCfg(String json) { Prefs.setCfg(MainActivity.this, json); }

        // ---- Fehlercodes
        @JavascriptInterface public void command(String c) { ObdService.command(c); }

        @JavascriptInterface public String dtc() {
            JSONObject o = new JSONObject();
            try {
                o.put("time", Hub.dtcTime); o.put("busy", Hub.dtcBusy); o.put("mil", Hub.mil); o.put("count", Hub.milCount);
                JSONArray a = new JSONArray();
                for (Dtc d : Hub.dtcs) a.put(new JSONObject().put("c", d.code).put("k", d.kind).put("e", d.ecu).put("t", d.text()));
                o.put("list", a);
                o.put("ready", new JSONArray(Hub.readiness));
                o.put("freeze", new JSONObject(Hub.freeze));
            } catch (Exception ignored) {}
            return o.toString();
        }

        // ---- Signal-Scan
        @JavascriptInterface public String scan() {
            JSONObject o = new JSONObject();
            try {
                o.put("run", Hub.scanRun); o.put("pos", Hub.scanPos); o.put("total", Hub.scanTotal);
                if (Hub.scanRun || !Hub.scan.isEmpty()) {
                    o.put("time", Hub.scanTime); o.put("vin", Hub.vin);
                    JSONObject res = new JSONObject();
                    for (Map.Entry<Integer, String[]> e : Hub.scan.entrySet())
                        res.put(Pids.hex(e.getKey()), new JSONArray().put(e.getValue()[0]).put(e.getValue()[1]).put(e.getValue()[2]));
                    o.put("res", res);
                } else {
                    String saved = Prefs.sp(MainActivity.this).getString("scan", "");
                    if (!saved.isEmpty()) {
                        JSONObject sv = new JSONObject(saved);
                        o.put("time", sv.optLong("time")); o.put("vin", sv.optString("vin")); o.put("res", sv.optJSONObject("res"));
                    }
                }
                JSONObject names = new JSONObject();
                for (int p = 1; p <= 0xC8; p++) if (p % 0x20 != 0) names.put(Pids.hex(p), Pids.label(p));
                o.put("names", names);
            } catch (Exception ignored) {}
            return o.toString();
        }

        // ---- Fahrten
        @JavascriptInterface public String trips() { return Trips.list(Trips.dir(MainActivity.this)).toString(); }

        @JavascriptInterface public String trip(String id) {
            try { return Trips.detail(Trips.dir(MainActivity.this), Long.parseLong(id)).toString(); } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface public void tripDelete(String id) {
            try { Trips.delete(Trips.dir(MainActivity.this), Long.parseLong(id)); } catch (Exception ignored) {}
        }

        @JavascriptInterface public void tripExport(String id) {
            try {
                File f = new File(Trips.dir(MainActivity.this), Long.parseLong(id) + ".csv");
                Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", f);
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, u)
                        .putExtra(Intent.EXTRA_SUBJECT, "MotorWerk Fahrt").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "Fahrt als CSV teilen"));
            } catch (Exception e) { js("toast(" + q("Export fehlgeschlagen") + ")"); }
        }

        // ---- Allgemein
        @JavascriptInterface public boolean canOverlay() { return Settings.canDrawOverlays(MainActivity.this); }

        @JavascriptInterface public void allowOverlay() {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {}
        }

        @JavascriptInterface public boolean canInstall() { return getPackageManager().canRequestPackageInstalls(); }

        @JavascriptInterface public void allowInstall() {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {}
        }

        @JavascriptInterface public void openUrl(String u) { openUrlNow(u); }

        @JavascriptInterface public void share(String title, String text) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_SUBJECT, title);
            i.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(i, title));
        }

        /** Lädt das Update, prüft Größe und SHA-256 und übergibt es an den Paketinstaller. */
        @JavascriptInterface public void installUpdate(final String url, final long size, final String sha256) {
            new Thread(() -> {
                try {
                    File f = new File(getCacheDir(), "update.apk");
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
                    PackageInstaller pi = getPackageManager().getPackageInstaller();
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
                        PendingIntent pend = PendingIntent.getBroadcast(MainActivity.this, id,
                                new Intent(MainActivity.this, UpdateReceiver.class),
                                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                        js("window.onUpdProgress&&onUpdProgress(101)");
                        s.commit(pend.getIntentSender());
                    }
                } catch (Exception e) {
                    js("window.onUpdError&&onUpdError(" + q(String.valueOf(e.getMessage())) + ")");
                }
            }).start();
        }
    }
}
