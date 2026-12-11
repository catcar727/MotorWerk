package de.hitzler.motorwerk.car;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import de.hitzler.motorwerk.Hub;
import de.hitzler.motorwerk.ObdService;
import de.hitzler.motorwerk.Prefs;

public class MotorSession extends Session {
    private final Hub.AlertListener alerts = text -> {
        try {
            getCarContext().getMainExecutor().execute(() -> {
                try { CarToast.makeText(getCarContext(), text, CarToast.LENGTH_LONG).show(); } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    };

    @NonNull
    @Override
    public Screen onCreateScreen(@NonNull Intent intent) {
        Hub.alertListeners.add(alerts);
        getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onDestroy(@NonNull LifecycleOwner owner) { Hub.alertListeners.remove(alerts); }
        });
        // Beim Start von Android Auto von selbst verbinden
        try {
            boolean ready = Prefs.demo(getCarContext()) || !Prefs.device(getCarContext()).isEmpty();
            if (ready && !ObdService.running()) ObdService.start(getCarContext());
        } catch (Exception ignored) {}
        return new DashScreen(getCarContext());
    }
}
