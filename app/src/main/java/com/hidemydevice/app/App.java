package com.hidemydevice.app;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.CopyOnWriteArraySet;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * Holds the {@link XposedService} connection for the module UI.
 *
 * <p>{@code libxposed:service}'s provider is Direct Boot aware, so {@link #onCreate()} and
 * {@code onServiceBind} can run before the user unlocks the device. Avoid touching
 * credential-protected storage here.
 */
public class App extends Application {
    interface ServiceListener {
        void onServiceChanged(@Nullable XposedService service);
    }

    private static volatile XposedService service;
    private static final CopyOnWriteArraySet<ServiceListener> listeners = new CopyOnWriteArraySet<>();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override
            public void onServiceBind(@NonNull XposedService svc) {
                service = svc;
                notifyListeners(svc);
            }

            @Override
            public void onServiceDied(@NonNull XposedService svc) {
                if (service == svc) {
                    service = null;
                    notifyListeners(null);
                }
            }
        });
    }

    @Nullable
    static XposedService getService() {
        return service;
    }

    static void addListener(@NonNull ServiceListener listener) {
        listeners.add(listener);
    }

    static void removeListener(@NonNull ServiceListener listener) {
        listeners.remove(listener);
    }

    private static void notifyListeners(@Nullable XposedService current) {
        mainHandler.post(() -> {
            for (ServiceListener listener : listeners) {
                listener.onServiceChanged(current);
            }
        });
    }
}
