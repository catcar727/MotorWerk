package de.hitzler.motorwerk.car;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.car.app.AppManager;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.SurfaceCallback;
import androidx.car.app.SurfaceContainer;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.CarIcon;
import androidx.car.app.model.Template;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.core.graphics.drawable.IconCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import de.hitzler.motorwerk.Hub;
import de.hitzler.motorwerk.ObdService;
import de.hitzler.motorwerk.Prefs;
import de.hitzler.motorwerk.R;

import org.json.JSONObject;

/** Hauptbild im Auto: frei gezeichnete Anzeigen, Seitenwechsel per Tipp. */
public class DashScreen extends Screen implements SurfaceCallback {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final GaugeRenderer renderer = new GaugeRenderer();
    private Surface surface;
    private int sw, sh, dpi = 160;
    private Rect visible, stable;
    private int page = 0;
    private boolean resumed = false;
    private JSONObject cfg;
    private long cfgAt = 0;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            render();
            if (resumed) h.postDelayed(this, 200);
        }
    };

    public DashScreen(@NonNull CarContext ctx) {
        super(ctx);
        getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onCreate(@NonNull LifecycleOwner owner) {
                try { getCarContext().getCarService(AppManager.class).setSurfaceCallback(DashScreen.this); } catch (Exception ignored) {}
            }
            @Override public void onResume(@NonNull LifecycleOwner owner) {
                resumed = true;
                h.removeCallbacks(tick);
                h.post(tick);
            }
            @Override public void onPause(@NonNull LifecycleOwner owner) {
                resumed = false;
                h.removeCallbacks(tick);
            }
            @Override public void onDestroy(@NonNull LifecycleOwner owner) {
                h.removeCallbacks(tick);
                try { getCarContext().getCarService(AppManager.class).setSurfaceCallback(null); } catch (Exception ignored) {}
            }
        });
    }

    private JSONObject cfg() {
        long now = System.currentTimeMillis();
        if (cfg == null || now - cfgAt > 3000) { cfg = Prefs.cfg(getCarContext()); cfgAt = now; }
        return cfg;
    }

    // Automatischer Seitenwechsel: eine Seite für den Stand, eine für die Fahrt
    private int motion = 0; // 0 unbekannt, 1 steht, 2 fährt
    private long stillSince = 0;

    private void autoPage(JSONObject cf) {
        int stand = Prefs.autoStandPage(cf), drive = Prefs.autoDrivePage(cf);
        if (stand <= 0 && drive <= 0) return;
        double v = Hub.get("0D", 4000);
        if (Double.isNaN(v)) return;
        long now = System.currentTimeMillis();
        int pages = GaugeRenderer.pages(cf);
        if (v >= 8) {
            stillSince = 0;
            if (motion != 2) { motion = 2; if (drive > 0) renderer.zoom = -1; if (drive > 0) page = Math.min(drive, pages) - 1; }
        } else if (v < 0.5) {
            if (stillSince == 0) stillSince = now;
            if (motion != 1 && now - stillSince > 4000) { motion = 1; if (stand > 0) renderer.zoom = -1; if (stand > 0) page = Math.min(stand, pages) - 1; }
        } else stillSince = 0;
    }

    private void nextPage() {
        renderer.zoom = -1;
        page = (page + 1) % GaugeRenderer.pages(cfg());
        render();
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        Action next = new Action.Builder()
                .setIcon(new CarIcon.Builder(IconCompat.createWithResource(getCarContext(), R.drawable.ic_next)).build())
                .setOnClickListener(this::nextPage).build();
        Action codes = new Action.Builder()
                .setIcon(new CarIcon.Builder(IconCompat.createWithResource(getCarContext(), R.drawable.ic_codes)).build())
                .setOnClickListener(() -> {
                    if (Hub.state == Hub.CONNECTED) ObdService.command("dtc");
                    getScreenManager().push(new CodesScreen(getCarContext()));
                }).build();
        return new NavigationTemplate.Builder()
                .setActionStrip(new ActionStrip.Builder().addAction(next).addAction(codes).build())
                .build();
    }

    private void render() {
        Surface s = surface;
        if (s == null || !s.isValid()) return;
        Canvas c = null;
        try {
            c = s.lockCanvas(null);
            if (c == null) return;
            Rect area = stable != null ? stable : visible;
            if (area != null && area.height() > 50 && area.width() > 50) Prefs.setCarAspect(getCarContext(), area.width() / (float) area.height());
            JSONObject cf = cfg();
            autoPage(cf);
            String nm = Prefs.night(cf);
            boolean night = "an".equals(nm) || ("auto".equals(nm) && getCarContext().isDarkMode());
            renderer.draw(c, sw, sh, area, dpi / 160f, cf, page, night);
        } catch (Exception ignored) {
        } finally {
            if (c != null) try { s.unlockCanvasAndPost(c); } catch (Exception ignored) {}
        }
    }

    // ---- SurfaceCallback
    @Override
    public void onSurfaceAvailable(@NonNull SurfaceContainer container) {
        surface = container.getSurface();
        sw = container.getWidth();
        sh = container.getHeight();
        dpi = container.getDpi() > 0 ? container.getDpi() : 160;
        render();
    }

    @Override public void onVisibleAreaChanged(@NonNull Rect r) { visible = new Rect(r); render(); }

    @Override public void onStableAreaChanged(@NonNull Rect r) { stable = new Rect(r); render(); }

    @Override public void onSurfaceDestroyed(@NonNull SurfaceContainer container) { surface = null; }

    /** Tipp: je nach Einstellung die Anzeige groß zeigen (zweiter Tipp: zurück) oder weiterblättern. */
    @Override public void onClick(float x, float y) {
        if (Hub.state != Hub.CONNECTED || !"zoom".equals(Prefs.autoTap(cfg()))) { nextPage(); return; }
        if (renderer.zoom >= 0) renderer.zoom = -1;
        else { int i = renderer.hit(x, y); if (i >= 0) renderer.zoom = i; else { nextPage(); return; } }
        render();
    }

    /** Wischen nach links oder rechts blättert (wo das Auto Wischgesten weitergibt). */
    @Override public void onFling(float velocityX, float velocityY) {
        if (Math.abs(velocityX) < Math.abs(velocityY) * 1.2f || Math.abs(velocityX) < 200) return;
        int pages = GaugeRenderer.pages(cfg());
        renderer.zoom = -1;
        page = ((page + (velocityX < 0 ? 1 : -1)) % pages + pages) % pages;
        render();
    }
}
