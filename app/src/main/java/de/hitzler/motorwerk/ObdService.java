package de.hitzler.motorwerk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import de.hitzler.motorwerk.obd.Diag;
import de.hitzler.motorwerk.obd.Dtc;
import de.hitzler.motorwerk.obd.Elm;
import de.hitzler.motorwerk.obd.Pid;
import de.hitzler.motorwerk.obd.Pids;
import de.hitzler.motorwerk.obd.SimTransport;
import de.hitzler.motorwerk.obd.Transport;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Vordergrunddienst: hält die Verbindung zum Adapter, fragt Signale ab, zeichnet Fahrten auf. */
public class ObdService extends Service {
    public static final String ACT_STOP = "de.hitzler.motorwerk.STOP";
    private static final int NID = 7;
    /** So lange bleibt eine Fahrt offen, wenn das Auto nicht mehr antwortet (Tankstopp). */
    private static final long PAUSE_MS = 5 * 60000;
    private static volatile ObdService inst;
    private static final ConcurrentLinkedQueue<String> cmds = new ConcurrentLinkedQueue<>();

    private Thread worker;
    private volatile boolean stop = false;
    private volatile Transport transport;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Location loc;
    private volatile long locTime;
    private LocationListener locListener;
    private SimTransport sim;
    private double simLat = 48.137, simLon = 11.575, simHead = 0.6;
    private final Map<String, Long> alertAt = new HashMap<>();
    private long lastNotif = 0;
    private long lastSpeedTs = 0;
    private volatile String lastText = "Verbinde …";

    public static boolean running() { return inst != null; }

    public static void start(Context c) {
        Intent i = new Intent(c, ObdService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception e) {
            Hub.state = Hub.ERROR;
            Hub.msg = "Dienst konnte nicht starten. Bitte MotorWerk einmal öffnen.";
        }
    }

    /** Meldet den laufenden Dienst neu an, sobald die App sichtbar ist: Nach einem Autostart im Hintergrund gibt Android den Standort erst dann frei. */
    public static void refresh(Context c) {
        if (inst == null) return;
        try { c.startForegroundService(new Intent(c, ObdService.class)); } catch (Exception ignored) {}
    }

    public static void stop(Context c) {
        ObdService s = inst;
        if (s != null) s.shutdown();
        else { Hub.state = Hub.OFF; Hub.msg = ""; }
    }

    /** Aufträge an den Dienst: "dtc", "clear", "scan", "scanStop", "tripStop". */
    public static void command(String c) {
        if ("scanStop".equals(c)) { Hub.scanRun = false; return; }
        cmds.add(c);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        Diag.keep = new java.io.File(getFilesDir(), "diag-last.txt");
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("fahrt", "Verbindung & Fahrt", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel("hinweis", "Warnungen & Fehlercodes", NotificationManager.IMPORTANCE_DEFAULT));
    }

    private boolean has(String perm) { return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    private Notification notif(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent end = PendingIntent.getService(this, 1, new Intent(this, ObdService.class).setAction(ACT_STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "fahrt")
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("MotorWerk")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Trennen", end).build())
                .build();
    }

    private void updateNotif(String text) {
        lastText = text;
        try { getSystemService(NotificationManager.class).notify(NID, notif(text)); } catch (Exception ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACT_STOP.equals(intent.getAction())) { shutdown(); return START_NOT_STICKY; }
        Notification n = notif(lastText);
        boolean ok = false;
        if (Build.VERSION.SDK_INT >= 29) {
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
            if (has(Manifest.permission.ACCESS_FINE_LOCATION)) {
                try { startForeground(NID, n, type | ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); ok = true; } catch (Exception ignored) {}
            }
            if (!ok) try { startForeground(NID, n, type); ok = true; } catch (Exception ignored) {}
        } else { startForeground(NID, n); ok = true; }
        if (!ok) {
            Hub.state = Hub.ERROR; Hub.msg = "Dienst konnte nicht starten. Bitte MotorWerk einmal öffnen.";
            stopSelf();
            return START_NOT_STICKY;
        }
        if (worker == null || !worker.isAlive()) {
            stop = false;
            worker = new Thread(this::run, "mw-obd");
            worker.start();
        }
        return START_NOT_STICKY;
    }

    private void shutdown() {
        stop = true;
        Transport t = transport;
        if (t != null) new Thread(t::close).start();
        if (worker != null) worker.interrupt();
        Hub.state = Hub.OFF; Hub.msg = "";
        stopLocation();
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception ignored) {}
        stopSelf();
    }

    @Override
    public void onDestroy() {
        stop = true;
        Transport t = transport;
        if (t != null) new Thread(t::close).start();
        if (worker != null) worker.interrupt();
        stopLocation();
        Diag.flush();
        inst = null;
        if (Hub.state != Hub.ERROR) Hub.state = Hub.OFF;
        super.onDestroy();
    }

    // ------------------------------------------------------------ Standort
    @SuppressLint("MissingPermission")
    private void startLocation() {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) return;
        main.post(() -> {
            try {
                if (locListener != null) return;
                LocationManager lm = getSystemService(LocationManager.class);
                locListener = new LocationListener() {
                    @Override public void onLocationChanged(Location l) { loc = l; locTime = System.currentTimeMillis(); }
                    @Override public void onStatusChanged(String p, int s, Bundle b) {}
                    @Override public void onProviderEnabled(String p) {}
                    @Override public void onProviderDisabled(String p) {}
                };
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, locListener, Looper.getMainLooper());
            } catch (Exception ignored) { locListener = null; }
        });
    }

    private void stopLocation() {
        main.post(() -> {
            try { if (locListener != null) getSystemService(LocationManager.class).removeUpdates(locListener); } catch (Exception ignored) {}
            locListener = null;
        });
    }

    // ------------------------------------------------------------ Arbeitsschleife
    private void run() {
        int fails = 0;
        long lostAt = 0;
        boolean everConnected = false;
        while (!stop) {
            boolean demo = Prefs.demo(this);
            Hub.demo = demo;
            Hub.state = Hub.CONNECTING;
            Hub.msg = demo ? "Demo-Fahrzeug startet" : "Verbinde mit " + Prefs.deviceName(this);
            updateNotif(Hub.msg);
            Trips.Live trip = null;
            try {
                if (demo) { sim = new SimTransport(); transport = sim; }
                else {
                    sim = null;
                    String addr = Prefs.device(this);
                    if (addr.isEmpty()) throw new IOException("Kein Adapter ausgewählt");
                    transport = Prefs.le(this) ? new BleTransport(this, addr) : new BtTransport(this, addr);
                }
                Diag.reset();
                retryAt.clear(); noAnswer.clear(); lastOk = 0; lastLists = "";
                Diag.note(demo ? "Demo-Fahrzeug" : "Adapter " + Prefs.deviceName(this) + (Prefs.le(this) ? " (Bluetooth LE)" : " (Bluetooth Classic)"));
                transport = Diag.wrap(transport);
                transport.open();
                Elm elm = new Elm(transport);
                elm.initAdapter();
                Hub.adapter = elm.adapter;
                // Adapter steht, aber das Auto schweigt: verbunden bleiben und auf die Zündung warten
                long waitStart = System.currentTimeMillis();
                long maxWait = everConnected ? PAUSE_MS : 10 * 60000;
                boolean told = false;
                while (!elm.findVehicle()) {
                    if (stop) throw new IOException("abgebrochen");
                    if (System.currentTimeMillis() - waitStart > maxWait) throw new Elm.NoData("Keine Antwort vom Fahrzeug. Zündung an?");
                    if (!told) { told = true; Diag.note("Adapter antwortet, Fahrzeug nicht – warte auf die Zündung (höchstens " + maxWait / 60000 + " min)"); }
                    Hub.msg = Hub.trip != null ? "Pause – die Fahrt geht weiter, sobald die Zündung an ist" : "Adapter verbunden – warte auf die Zündung";
                    updateNotif("Warte auf die Zündung …");
                    try { Thread.sleep(4000); } catch (InterruptedException e) { throw new IOException("abgebrochen"); }
                }
                if (told) Diag.note("Fahrzeug antwortet");
                Trips.Live open = Hub.trip;
                if (open != null) { open.resume(); Diag.note("Fahrt wird nach der Unterbrechung fortgesetzt"); }
                Hub.adapter = elm.adapter; Hub.protoName = elm.protoName;
                Hub.supported = readSupported(elm);
                Diag.note("Protokoll " + elm.protoName + " (Nr. " + elm.proto + "), Adapter " + elm.adapter);
                Diag.note("Gemeldete Signale (" + Hub.supported.size() + "): " + new java.util.TreeSet<>(Hub.supported));
                try { Hub.vin = elm.vin(); } catch (IOException e) { Hub.vin = ""; }
                Hub.state = Hub.CONNECTED; Hub.msg = "Verbunden";
                everConnected = true; fails = 0; lostAt = 0;
                updateNotif("Verbunden" + (demo ? " (Demo)" : ""));
                startLocation();
                cmds.clear();
                JSONObject cfg = Prefs.cfg(this);
                if (cfg.optBoolean("autoDtc", true)) { try { readDtcs(elm, true); } catch (Elm.NoData ignored) {} }
                trip = loop(elm);
            } catch (IOException e) {
                Diag.note("Abbruch: " + e.getMessage());
                // Nach einer laufenden Messung ist das meist nur „Zündung aus“: nicht als Fehler melden, sondern weiter warten
                if (!stop) { Hub.state = everConnected ? Hub.CONNECTING : Hub.ERROR; Hub.msg = String.valueOf(e.getMessage()); }
            } catch (Exception e) {
                Diag.note("Unerwarteter Fehler: " + e);
                if (!stop) { Hub.state = Hub.ERROR; Hub.msg = "Unerwarteter Fehler: " + e; }
            } finally {
                // Laufende Fahrt nicht sofort abschließen: Kommt das Auto innerhalb der Wartezeit zurück, geht sie weiter
                Trips.Live t = Hub.trip;
                if (t != null && (stop || !everConnected)) { t.finish(); Hub.trip = null; }
                Transport tr = transport;
                if (tr != null) tr.close();
                transport = null;
                Hub.clearLive();
                Hub.scanRun = false; Hub.dtcBusy = false;
            }
            if (stop) break;
            // Verbindung verloren oder nie aufgebaut: begrenzt neu versuchen, dann Dienst beenden
            fails++;
            if (lostAt == 0) lostAt = System.currentTimeMillis();
            boolean giveUp = everConnected ? System.currentTimeMillis() - lostAt > PAUSE_MS : fails >= 3;
            if (giveUp) break;
            updateNotif("Neuer Versuch …");
            try { Thread.sleep(everConnected ? 8000 : 3000); } catch (InterruptedException e) { break; }
        }
        Trips.Live last = Hub.trip;
        if (last != null) { last.finish(); Hub.trip = null; }
        if (!stop && everConnected) {
            // Normales Ende nach einer Fahrt: keine Fehlermeldung
            Hub.state = Hub.OFF;
            Hub.msg = "Zündung aus – Messung beendet";
            Diag.note("Wartezeit abgelaufen – Messung beendet");
        }
        if (!stop) {
            final String m = Hub.msg; final int st = Hub.state;
            main.post(() -> {
                try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception ignored) {}
                stopSelf();
                Hub.state = st == Hub.ERROR ? Hub.ERROR : Hub.OFF; Hub.msg = m;
            });
        }
    }

    private Set<String> readSupported(Elm elm) throws IOException {
        Set<String> s = new HashSet<>();
        for (int base = 0; base <= 0xC0; base += 0x20) {
            // Mehrere Steuergeräte antworten: alle Bitmasken vereinigen, nicht nur die erste nehmen
            boolean more = false, any = false;
            for (int[] d : elm.queryAll(1, base, 2500)) {
                if (d.length < 4) continue;
                any = true;
                for (int i = 0; i < 32; i++) if ((d[i / 8] & (0x80 >> (i % 8))) != 0) s.add(Pids.hex(base + i + 1));
                if ((d[3] & 1) != 0) more = true;
            }
            if (!any || !more) break;
        }
        return s;
    }


    private Trips.Live loop(Elm elm) throws IOException {
        Set<String> sup = Hub.supported;
        long lastSample = 0, lastCfg = 0, lastVolt = 0;
        List<String> fast = new ArrayList<>(), slow = new ArrayList<>();
        int slowIdx = 0;
        boolean autoTrip = true, alerts = true;
        boolean tripManualStop = false;
        while (!stop) {
            long now = System.currentTimeMillis();
            // Konfiguration alle 3 s neu einlesen (Kacheln können sich ändern)
            if (now - lastCfg > 3000) {
                lastCfg = now;
                JSONObject cfg = Prefs.cfg(this);
                autoTrip = cfg.optBoolean("autoTrip", true);
                alerts = cfg.optBoolean("alerts", true);
                Set<String> need = new LinkedHashSet<>(java.util.Arrays.asList("0D", "0C", "04", "11", "05"));
                boolean wantFuel = true, wantBoost = false;
                List<Prefs.Tile> shown = new ArrayList<>(Prefs.tiles(cfg));
                shown.addAll(Prefs.autoTiles(cfg));
                for (Prefs.Tile t : shown) {
                    String id = Drive.peakSource(t.id) != null ? Drive.peakSource(t.id) : t.id;
                    if (id.equals("LD")) wantBoost = true;
                    else if (!Pids.get(id).computed()) need.add(id);
                }
                if (wantFuel) { need.add("5E"); if (!sup.contains("5E") || retryAt.containsKey("5E")) need.add("10"); }
                if (wantBoost) { need.add("0B"); need.add("33"); }
                fast.clear(); slow.clear();
                for (String id : need) {
                    // Nicht nach der gemeldeten Liste filtern: jedes Signal wird probiert und pausiert nur, wenn es nicht antwortet
                    if (Hub.FAST.contains(id)) fast.add(id); else slow.add(id);
                }
                String lists = "schnell " + fast + ", langsam " + slow;
                if (!lists.equals(lastLists)) { lastLists = lists; Diag.note("Abfrageliste: " + lists); }
            }
            // Aufträge
            String c = cmds.poll();
            if (c != null) {
                switch (c) {
                    case "dtc": try { readDtcs(elm, false); } catch (Elm.NoData ignored) {} break;
                    case "clear":
                        Hub.dtcBusy = true;
                        try { elm.clearDtcs(); } finally { Hub.dtcBusy = false; }
                        if (sim != null) sim.dtcCleared = true;
                        Prefs.sp(this).edit().remove("knownDtc").apply();
                        try { readDtcs(elm, false); } catch (Elm.NoData ignored) {}
                        break;
                    case "scan": scan(elm); break;
                    case "tripStop":
                        Trips.Live t = Hub.trip;
                        if (t != null) { t.finish(); Hub.trip = null; tripManualStop = true; }
                        break;
                }
            }
            int asked = 0;
            for (String id : fast) { if (stop) break; if (due(id, now)) { poll(elm, id, alerts); asked++; } }
            for (int k = 0; k < slow.size(); k++) {
                String id = slow.get(slowIdx++ % slow.size());
                if (due(id, now)) { poll(elm, id, alerts); asked++; break; }
            }
            if (lastOk == 0) lastOk = now;
            if (now - lastOk > 60000) throw new IOException("Fahrzeug antwortet nicht mehr. Zündung aus?");
            if (asked == 0) try { Thread.sleep(400); } catch (InterruptedException e) { break; }
            if (now - lastVolt > 20000) {
                lastVolt = now;
                if (!sup.contains("42")) { double v = elm.voltage(); if (!Double.isNaN(v)) Hub.put("42", v); }
            }
            compute();
            // Fahrt
            double v = Hub.get("0D", 4000), rpm = Hub.get("0C", 4000);
            boolean active = (!Double.isNaN(rpm) && rpm > 300) || (!Double.isNaN(v) && v > 2);
            if (Hub.trip == null && autoTrip && active && !tripManualStop) { Hub.trip = new Trips.Live(Trips.dir(this), Hub.demo); Drive.resetPeaks(); }
            Drive.updatePeaks();
            if (Hub.trip != null) Hub.put("TK", Hub.trip.dist);
            Long vt = Hub.ts.get("0D");
            if (vt != null && vt != lastSpeedTs) {
                lastSpeedTs = vt;
                double s100 = Drive.speed(vt, Hub.get("0D", 4000));
                if (!Double.isNaN(s100)) {
                    Prefs.addSprint(this, s100);
                    Hub.notice(String.format(Locale.GERMANY, "0–100 km/h in %.1f s", s100));
                }
            }
            if (!active && tripManualStop && (Double.isNaN(v) || v < 1) && (Double.isNaN(rpm) || rpm < 100)) tripManualStop = false;
            Trips.Live trip = Hub.trip;
            if (trip != null && now - lastSample >= 1000) {
                double dt = lastSample == 0 ? 1 : (now - lastSample) / 1000.0;
                lastSample = now;
                double lat = Double.NaN, lon = Double.NaN;
                if (sim != null) {
                    double sv = Double.isNaN(v) ? 0 : v;
                    simHead += 0.012 * Math.sin(now / 9000.0);
                    double m = sv / 3.6 * dt;
                    simLat += m * Math.cos(simHead) / 111320.0;
                    simLon += m * Math.sin(simHead) / (111320.0 * Math.cos(Math.toRadians(simLat)));
                    lat = simLat; lon = simLon;
                } else {
                    Location l = loc;
                    if (l != null && now - locTime < 5000 && l.getAccuracy() < 60) { lat = l.getLatitude(); lon = l.getLongitude(); }
                }
                boolean end = trip.sample(v, rpm, Hub.get("04", 4000), Hub.get("11", 4000), Hub.get("05", 45000), Hub.get("KH", 4000), lat, lon);
                if (end) { trip.finish(); Hub.trip = null; }
                if (now - lastNotif > 15000) {
                    lastNotif = now;
                    updateNotif(String.format(Locale.GERMANY, "Fahrt läuft · %.1f km · %d min", trip.dist, trip.dur / 60));
                }
            } else if (trip == null && now - lastNotif > 15000) {
                lastNotif = now;
                updateNotif("Verbunden" + (Hub.demo ? " (Demo)" : ""));
            }
            if (sim == null && fast.size() + 1 < 4) try { Thread.sleep(40); } catch (InterruptedException e) { break; }
        }
        return Hub.trip;
    }

    /** Signale, die nicht antworten, pausieren 30 s statt jede Runde auszubremsen. */
    private String lastLists = "";
    private final Map<String, Long> retryAt = new HashMap<>();
    private final Map<String, Integer> noAnswer = new HashMap<>();
    private long lastOk = 0;

    private boolean due(String id, long now) {
        Long t = retryAt.get(id);
        return t == null || now >= t;
    }

    private void poll(Elm elm, String id, boolean alerts) throws IOException {
        Pid p = Pids.get(id);
        if (p == null || p.computed()) return;
        int pidNo = Integer.parseInt(id, 16);
        int[] d;
        double avg = Double.NaN;
        if (Hub.FAST.contains(id)) d = elm.queryQuick(1, pidNo, 1500);
        else {
            // Langsame Signale: Antworten mehrerer Steuergeräte mitteln, damit der Wert nicht springt
            d = null;
            double sum = 0; int n = 0;
            for (int[] x : elm.queryAll(1, pidNo, 1500)) {
                if (x.length < p.bytes) continue;
                if (d == null) d = x;
                sum += p.dec.v(x); n++;
            }
            if (n > 1 && !id.equals("A6") && !id.equals("A4")) avg = sum / n;
        }
        if (d == null || d.length < p.bytes) {
            Diag.count(id, d == null ? 1 : 2, null);
            int f = noAnswer.merge(id, 1, Integer::sum);
            if (f >= 3) {
                if (!retryAt.containsKey(id)) Diag.note("Signal " + id + " (" + p.name + ") antwortet nicht – pausiert, neuer Versuch alle 30 s");
                retryAt.put(id, System.currentTimeMillis() + 30000);
            }
            return;
        }
        if (retryAt.remove(id) != null) Diag.note("Signal " + id + " antwortet wieder");
        noAnswer.remove(id);
        lastOk = System.currentTimeMillis();
        double v = Double.isNaN(avg) ? p.dec.v(d) : avg;
        StringBuilder raw = new StringBuilder();
        for (int b : d) raw.append(String.format("%02X", b));
        Diag.count(id, 0, raw + " = " + String.format(Locale.GERMANY, "%." + p.digits + "f %s", v, p.unit));
        Hub.put(id, v);
        if (alerts) checkAlert(p, v);
    }

    private void checkAlert(Pid p, double v) {
        boolean hi = !Double.isNaN(p.warnHi) && v > p.warnHi;
        boolean lo = !Double.isNaN(p.warnLo) && v < p.warnLo;
        if (!hi && !lo) return;
        // Niedrige Bordspannung nur bei laufendem Motor melden
        if (lo && p.id.equals("42")) { double rpm = Hub.get("0C", 4000); if (Double.isNaN(rpm) || rpm < 500) return; }
        long now = System.currentTimeMillis();
        Long last = alertAt.get(p.id);
        if (last != null && now - last < 10 * 60000) return;
        alertAt.put(p.id, now);
        String txt = p.name + (hi ? " hoch: " : " niedrig: ") + String.format(Locale.GERMANY, "%." + p.digits + "f %s", v, p.unit);
        Hub.alert(txt);
        notifyUser(20 + Math.abs(p.id.hashCode() % 50), "Warnung", txt);
    }

    private void notifyUser(int id, String title, String text) {
        try {
            PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
            getSystemService(NotificationManager.class).notify(id, new Notification.Builder(this, "hinweis")
                    .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build());
        } catch (Exception ignored) {}
    }

    private void compute() {
        double v = Hub.get("0D", 4000);
        double lph = Hub.get("5E", 4000);
        if (Double.isNaN(lph)) {
            double maf = Hub.get("10", 4000);
            // Benzin: 14,7 g Luft je g Kraftstoff, 745 g je Liter (bei Diesel nur grobe Näherung)
            if (!Double.isNaN(maf)) lph = maf * 3600.0 / (14.7 * 745.0);
        }
        if (!Double.isNaN(lph)) {
            Hub.put("KH", lph);
            if (!Double.isNaN(v) && v > 5) Hub.put("KV", Math.min(99.9, lph / v * 100.0));
        }
        double map = Hub.get("0B", 4000);
        if (!Double.isNaN(map)) {
            double baro = Hub.get("33", 600000);
            Hub.put("LD", (map - (Double.isNaN(baro) ? 101 : baro)) / 100.0);
        }
    }

    // ------------------------------------------------------------ Fehlercodes
    private void readDtcs(Elm elm, boolean auto) throws IOException {
        Hub.dtcBusy = true;
        try {
            List<Dtc> all = new ArrayList<>();
            all.addAll(elm.dtcs(0x03));
            all.addAll(elm.dtcs(0x07));
            try { all.addAll(elm.dtcs(0x0A)); } catch (IOException ignored) {}
            int[] st = elm.query(1, 0x01, 2500);
            JSONArray ready = new JSONArray();
            if (st != null && st.length >= 4) {
                Hub.mil = (st[0] & 0x80) != 0;
                Hub.milCount = st[0] & 0x7f;
                boolean diesel = (st[1] & 0x08) != 0;
                String[] cont = {"Zündaussetzer", "Kraftstoffsystem", "Bauteile"};
                for (int i = 0; i < 3; i++) if ((st[1] & (1 << i)) != 0) ready.put(new JSONArray().put(cont[i]).put((st[1] & (1 << (i + 4))) == 0));
                String[] otto = {"Katalysator", "Katalysatorheizung", "Tankentlüftung", "Sekundärluft", "Klimaanlage", "Lambdasonden", "Lambdasondenheizung", "Abgasrückführung"};
                String[] dies = {"Oxidationskatalysator", "NOx-Nachbehandlung", "–", "Ladedruck", "–", "Abgassensoren", "Partikelfilter", "Abgasrückführung"};
                for (int i = 0; i < 8; i++) {
                    if ((st[2] & (1 << i)) == 0) continue;
                    String n = diesel ? dies[i] : otto[i];
                    if (n.equals("–")) continue;
                    ready.put(new JSONArray().put(n).put((st[3] & (1 << i)) == 0));
                }
            } else { Hub.mil = false; Hub.milCount = 0; }
            Hub.readiness = ready.toString();
            // Freeze-Frame
            JSONObject fz = new JSONObject();
            try {
                int[] f = elm.query(2, 0x02, 2000);
                // Antwort: Frame-Nummer, dann zwei Code-Bytes
                if (f != null && f.length >= 3 && (f[1] != 0 || f[2] != 0)) {
                    fz.put("code", Dtc.code(f[1], f[2]));
                    JSONArray vals = new JSONArray();
                    for (String id : new String[]{"0C", "0D", "04", "05"}) {
                        Pid p = Pids.get(id);
                        int[] d = elm.query(2, Integer.parseInt(id, 16), 2000);
                        if (d != null && d.length >= p.bytes + 1) {
                            int[] dd = new int[d.length - 1];
                            System.arraycopy(d, 1, dd, 0, dd.length);
                            vals.put(new JSONArray().put(p.name).put(String.format(Locale.GERMANY, "%." + p.digits + "f %s", p.dec.v(dd), p.unit)));
                        }
                    }
                    fz.put("vals", vals);
                }
            } catch (Exception ignored) {}
            Hub.freeze = fz.toString();
            Hub.dtcs = all;
            Hub.dtcTime = System.currentTimeMillis();
            // Neue Codes melden
            Set<String> known = new HashSet<>(Prefs.sp(this).getStringSet("knownDtc", new HashSet<>()));
            List<String> fresh = new ArrayList<>();
            Set<String> nowSet = new HashSet<>();
            for (Dtc d : all) { nowSet.add(d.code); if (!known.contains(d.code) && !fresh.contains(d.code)) fresh.add(d.code); }
            Prefs.sp(this).edit().putStringSet("knownDtc", nowSet).apply();
            if (auto && !fresh.isEmpty()) {
                String txt = fresh.size() == 1 ? "Neuer Fehlercode " + fresh.get(0) + ": " + de.hitzler.motorwerk.obd.DtcDb.text(fresh.get(0))
                        : fresh.size() + " neue Fehlercodes: " + String.join(", ", fresh);
                Hub.alert(txt);
                notifyUser(9, "Fehlercode", txt);
            }
        } finally { Hub.dtcBusy = false; }
    }

    // ------------------------------------------------------------ Signal-Scan
    private void scan(Elm elm) throws IOException {
        Hub.scan.clear();
        Hub.scanRun = true;
        Hub.scanPos = 0;
        List<Integer> pids = new ArrayList<>();
        for (int p = 1; p <= 0xC8; p++) if (p % 0x20 != 0) pids.add(p);
        Hub.scanTotal = pids.size();
        try {
            for (int p : pids) {
                if (stop || !Hub.scanRun) break;
                String[] r = elm.probe(p);
                String txt = "";
                if (r[0].equals("ok")) {
                    Pid pid = Pids.get(Pids.hex(p));
                    if (pid != null && r[1].length() >= pid.bytes * 2) {
                        int[] d = new int[r[1].length() / 2];
                        for (int i = 0; i < d.length; i++) d[i] = Integer.parseInt(r[1].substring(i * 2, i * 2 + 2), 16);
                        txt = String.format(Locale.GERMANY, "%." + pid.digits + "f %s", pid.dec.v(d), pid.unit).trim();
                    }
                }
                Hub.scan.put(p, new String[]{r[0], r[1], txt});
                Hub.scanPos++;
            }
            Hub.scanTime = System.currentTimeMillis();
            // Ergebnis dauerhaft ablegen
            JSONObject o = new JSONObject();
            try {
                o.put("time", Hub.scanTime); o.put("vin", Hub.vin);
                JSONObject res = new JSONObject();
                for (Map.Entry<Integer, String[]> e : Hub.scan.entrySet())
                    res.put(Pids.hex(e.getKey()), new JSONArray().put(e.getValue()[0]).put(e.getValue()[1]).put(e.getValue()[2]));
                o.put("res", res);
                Prefs.sp(this).edit().putString("scan", o.toString()).apply();
            } catch (Exception ignored) {}
        } finally { Hub.scanRun = false; }
    }
}
