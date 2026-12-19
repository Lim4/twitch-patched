package dev.twitchpatches.extension.ads;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public final class QualityRestoreRuntimeTest {
    private final AtomicLong clock = new AtomicLong(TimeUnit.SECONDS.toNanos(100));
    private final Deque<Runnable> scheduled = new ArrayDeque<>();
    private final List<Long> delays = new ArrayList<>();
    private final List<String> logs = new ArrayList<>();
    private final List<QualityRestoreHost> hosts = new ArrayList<>();

    @After public void tearDown() {
        scheduled.clear();
        delays.clear();
        logs.clear();
        hosts.clear();
        QualityRestoreRuntime.resetForTests();
    }

    private QualityRestoreHost keep(QualityRestoreHost host) {
        hosts.add(host);
        return host;
    }

    private void configure() {
        QualityRestoreRuntime.configureForTests(Runnable::run, clock::get,
                (task, delayMillis) -> { scheduled.addLast(task); delays.add(delayMillis); },
                logs::add);
    }

    private void drainScheduled() {
        while (!scheduled.isEmpty()) scheduled.removeFirst().run();
    }

    @Test public void deliversRecoveryToAttachedHostsWithTarget() {
        configure();
        List<String> targets = new ArrayList<>();
        QualityRestoreRuntime.attach(keep(target -> { targets.add(target); return true; }));
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(List.of("720p60"), targets);
        assertTrue(scheduled.isEmpty());
    }

    @Test public void missingHostsDoNotConsumeTheCooldown() {
        configure();
        QualityRestoreRuntime.qualityRecovered("720p60");
        AtomicInteger calls = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(target -> { calls.incrementAndGet(); return true; }));
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(1, calls.get());
    }

    @Test public void cooldownSuppressesRepeatedRestoreRequests() {
        configure();
        AtomicInteger calls = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(target -> { calls.incrementAndGet(); return true; }));
        QualityRestoreRuntime.qualityRecovered("720p60");
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(1, calls.get());
        clock.addAndGet(TimeUnit.SECONDS.toNanos(2));
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(1, calls.get());
        clock.addAndGet(TimeUnit.SECONDS.toNanos(2));
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(2, calls.get());
    }

    @Test public void cooldownIsPerHost() {
        configure();
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(target -> { first.incrementAndGet(); return true; }));
        QualityRestoreRuntime.qualityRecovered("720p60");
        QualityRestoreRuntime.attach(keep(target -> { second.incrementAndGet(); return true; }));
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(1, first.get());
        assertEquals(1, second.get());
        clock.addAndGet(TimeUnit.SECONDS.toNanos(4));
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(2, first.get());
        assertEquals(2, second.get());
    }

    @Test public void retriesUntilTheHostCanApplyTheRestore() {
        configure();
        AtomicInteger calls = new AtomicInteger();
        List<String> targets = new ArrayList<>();
        QualityRestoreRuntime.attach(keep(target -> {
            targets.add(target);
            return calls.incrementAndGet() >= 3;
        }));
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(1, calls.get());
        drainScheduled();
        assertEquals(3, calls.get());
        assertEquals(List.of(2000L, 5000L), delays);
        assertEquals(List.of("720p60", "720p60", "720p60"), targets);
        assertTrue(scheduled.isEmpty());
        assertTrue(logs.stream().anyMatch(message -> message.startsWith("Quality restore applied")));
    }

    @Test public void stopsRetryingAfterTheBoundedBudget() {
        configure();
        AtomicInteger calls = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(target -> { calls.incrementAndGet(); return false; }));
        QualityRestoreRuntime.qualityRecovered("720p60");
        drainScheduled();
        assertEquals(4, calls.get());
        assertEquals(List.of(2000L, 5000L, 10000L), delays);
        assertTrue(scheduled.isEmpty());
        assertTrue(logs.stream().anyMatch(message -> message.startsWith("Quality restore abandoned")));
    }

    @Test public void failingHostDoesNotBlockOtherHostsAndRetries() {
        configure();
        AtomicInteger calls = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(target -> { throw new IllegalStateException("released"); }));
        QualityRestoreRuntime.attach(keep(target -> { calls.incrementAndGet(); return true; }));
        QualityRestoreRuntime.qualityRecovered("720p60");
        assertEquals(1, calls.get());
        assertEquals(1, scheduled.size());
    }
}
