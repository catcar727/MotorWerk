package de.hitzler.motorwerk.car;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import de.hitzler.motorwerk.Hub;
import de.hitzler.motorwerk.obd.Dtc;

import java.util.List;

/** Fehlercodes im Auto: kurze Liste, höchstens sechs Zeilen. */
public class CodesScreen extends Screen {
    private final Handler h = new Handler(Looper.getMainLooper());
    private long shownAt = -1;
    private boolean shownBusy = false;
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (Hub.dtcTime != shownAt || Hub.dtcBusy != shownBusy) invalidate();
            h.postDelayed(this, 1000);
        }
    };

    public CodesScreen(@NonNull CarContext ctx) {
        super(ctx);
        getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onResume(@NonNull LifecycleOwner o) { h.postDelayed(watch, 1000); }
            @Override public void onPause(@NonNull LifecycleOwner o) { h.removeCallbacks(watch); }
        });
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        shownAt = Hub.dtcTime;
        shownBusy = Hub.dtcBusy;
        ItemList.Builder list = new ItemList.Builder();
        List<Dtc> dtcs = Hub.dtcs;
        if (Hub.state != Hub.CONNECTED && Hub.dtcTime == 0) {
            list.setNoItemsMessage("Nicht verbunden. Fehlercodes lassen sich erst mit Adapter auslesen.");
        } else if (Hub.dtcBusy && dtcs.isEmpty()) {
            list.setNoItemsMessage("Fehlercodes werden gelesen …");
        } else if (dtcs.isEmpty()) {
            list.setNoItemsMessage(Hub.dtcTime == 0 ? "Noch nicht ausgelesen." : "Keine Fehlercodes gespeichert.");
        } else {
            int n = 0;
            for (Dtc d : dtcs) {
                if (n++ >= 6) break;
                String t = d.text();
                if (t.length() > 110) t = t.substring(0, 108) + "…";
                list.addItem(new Row.Builder().setTitle(d.code + " · " + d.kind).addText(t).build());
            }
        }
        String title = dtcs.isEmpty() ? "Fehlercodes" : dtcs.size() + (dtcs.size() == 1 ? " Fehlercode" : " Fehlercodes") + (Hub.mil ? " · Motorkontrollleuchte an" : "");
        return new ListTemplate.Builder().setTitle(title).setHeaderAction(Action.BACK).setSingleList(list.build()).build();
    }
}
