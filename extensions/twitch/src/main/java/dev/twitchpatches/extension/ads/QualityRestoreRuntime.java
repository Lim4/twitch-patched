package dev.twitchpatches.extension.ads;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Delivers quality restoration events to live native player owners on the main thread. */
public final class QualityRestoreRuntime {
    private static final long COOLDOWN_NANOS = TimeUnit.SECONDS.toNanos(3);
    private static final long[] RETRY_DELAYS_MILLIS = {2000, 5000, 10000};
    private static final Object LOCK = new Object();
    private static final WeakHashMap<QualityRestoreHost, HostState> hosts = new WeakHashMap<>();
    private static LongSupplier clock = System::nanoTime;
    private static Executor main;
    private static Scheduler scheduler;
    private static Handler mainThread;
    private static Logger logger = message -> Log.i("TwitchPatchesAds", message);

    private QualityRestoreRuntime() {}

    public static void attach(QualityRestoreHost host) {
        if (host == null) return;
        synchronized (LOCK) { hosts.putIfAbsent(host, new HostState()); }
    }

    public static void qualityRecovered(String targetQuality) {
        List<QualityRestoreHost> targets = new ArrayList<>();
        synchronized (LOCK) {
            long now = clock.getAsLong();
            for (Map.Entry<QualityRestoreHost, HostState> entry : hosts.entrySet()) {
                if (now - entry.getValue().lastAttempt >= COOLDOWN_NANOS) targets.add(entry.getKey());
            }
        }
        for (QualityRestoreHost host : targets) attempt(host, targetQuality, 0);
    }

    private static void attempt(QualityRestoreHost host, String targetQuality, int retry) {
        synchronized (LOCK) {
            HostState state = hosts.get(host);
            if (state == null) return;
            state.lastAttempt = clock.getAsLong();
        }
        executor().execute(() -> {
            boolean applied;
            try {
                applied = host.onQualityRecovered(targetQuality);
            } catch (RuntimeException exception) {
                applied = false;
            }
            if (applied) {
                logger.log("Quality restore applied; target=" + label(targetQuality));
                return;
            }
            if (retry >= RETRY_DELAYS_MILLIS.length) {
                logger.log("Quality restore abandoned; target=" + label(targetQuality));
                return;
            }
            long delay = RETRY_DELAYS_MILLIS[retry];
            logger.log("Quality restore deferred; retry in " + delay + " ms; target=" + label(targetQuality));
            scheduler().schedule(() -> attempt(host, targetQuality, retry + 1), delay);
        });
    }

    private static String label(String target) {
        return target == null || target.isEmpty() ? "current" : target;
    }

    private static Executor executor() {
        synchronized (LOCK) {
            if (main != null) return main;
            if (mainThread == null) mainThread = new Handler(Looper.getMainLooper());
            return mainThread::post;
        }
    }

    private static Scheduler scheduler() {
        synchronized (LOCK) {
            if (scheduler != null) return scheduler;
            if (mainThread == null) mainThread = new Handler(Looper.getMainLooper());
            return new HandlerScheduler(mainThread);
        }
    }

    interface Scheduler { void schedule(Runnable task, long delayMillis); }

    interface Logger { void log(String message); }

    private static final class HandlerScheduler implements Scheduler {
        private final Handler handler;
        HandlerScheduler(Handler handler) { this.handler = handler; }
        @Override public void schedule(Runnable task, long delayMillis) { handler.postDelayed(task, delayMillis); }
    }

    private static final class HostState { long lastAttempt; }

    static void configureForTests(Executor executor, LongSupplier timeSource, Scheduler testScheduler,
            Logger testLogger) {
        synchronized (LOCK) {
            main = executor;
            mainThread = null;
            scheduler = testScheduler;
            logger = testLogger == null ? message -> {} : testLogger;
            clock = timeSource;
            hosts.clear();
        }
    }

    static void resetForTests() {
        synchronized (LOCK) {
            main = null;
            mainThread = null;
            scheduler = null;
            logger = message -> Log.i("TwitchPatchesAds", message);
            clock = System::nanoTime;
            hosts.clear();
        }
    }
}
