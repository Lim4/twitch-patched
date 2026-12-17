package dev.twitchpatches.extension.ads;

import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Delivers quality restoration events to live native player owners on the main thread. */
public final class QualityRestoreRuntime {
    private static final long COOLDOWN_NANOS = TimeUnit.SECONDS.toNanos(15);
    private static final Object LOCK = new Object();
    private static final WeakHashMap<Object, Boolean> hosts = new WeakHashMap<>();
    private static LongSupplier clock = System::nanoTime;
    private static Executor main;
    private static Executor mainThread;
    private static boolean requested;
    private static long lastRequest;

    private QualityRestoreRuntime() {}

    public static void attach(QualityRestoreHost host) {
        if (host == null) return;
        synchronized (LOCK) { hosts.put(host, Boolean.TRUE); }
    }

    public static void qualityRecovered() {
        List<QualityRestoreHost> targets = new ArrayList<>();
        synchronized (LOCK) {
            long now = clock.getAsLong();
            if (requested && now - lastRequest < COOLDOWN_NANOS) return;
            for (Object host : hosts.keySet()) {
                if (host instanceof QualityRestoreHost) targets.add((QualityRestoreHost) host);
            }
            if (targets.isEmpty()) return;
            requested = true;
            lastRequest = now;
        }
        final List<QualityRestoreHost> selected = targets;
        executor().execute(() -> {
            for (QualityRestoreHost host : selected) {
                try { host.onQualityRecovered(); }
                catch (RuntimeException ignored) { /* owner raced its release; the next fallback retries */ }
            }
        });
    }

    private static Executor executor() {
        synchronized (LOCK) {
            if (main != null) return main;
            if (mainThread == null) {
                Handler handler = new Handler(Looper.getMainLooper());
                mainThread = handler::post;
            }
            return mainThread;
        }
    }

    static void configureForTests(Executor executor, LongSupplier timeSource) {
        synchronized (LOCK) {
            main = executor;
            mainThread = null;
            clock = timeSource;
            hosts.clear();
            requested = false;
            lastRequest = 0;
        }
    }

    static void resetForTests() {
        synchronized (LOCK) {
            main = null;
            mainThread = null;
            clock = System::nanoTime;
            hosts.clear();
            requested = false;
            lastRequest = 0;
        }
    }
}
