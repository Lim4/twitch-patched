package dev.twitchpatches.extension.ads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public final class QualityRestoreRuntimeTest {
    private final AtomicLong clock = new AtomicLong(TimeUnit.SECONDS.toNanos(100));
    private final List<QualityRestoreHost> hosts = new ArrayList<>();

    @After public void tearDown() {
        hosts.clear();
        QualityRestoreRuntime.resetForTests();
    }

    private QualityRestoreHost keep(QualityRestoreHost host) {
        hosts.add(host);
        return host;
    }

    private void configure() {
        QualityRestoreRuntime.configureForTests(Runnable::run, clock::get);
    }

    @Test public void deliversRecoveryToAttachedHosts() {
        configure();
        AtomicInteger calls = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(calls::incrementAndGet));
        QualityRestoreRuntime.qualityRecovered();
        assertEquals(1, calls.get());
    }

    @Test public void missingHostsDoNotConsumeTheCooldown() {
        configure();
        QualityRestoreRuntime.qualityRecovered();
        AtomicInteger calls = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(calls::incrementAndGet));
        QualityRestoreRuntime.qualityRecovered();
        assertEquals(1, calls.get());
    }

    @Test public void cooldownSuppressesRepeatedRestoreRequests() {
        configure();
        AtomicInteger calls = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(calls::incrementAndGet));
        QualityRestoreRuntime.qualityRecovered();
        QualityRestoreRuntime.qualityRecovered();
        assertEquals(1, calls.get());
        clock.addAndGet(TimeUnit.SECONDS.toNanos(16));
        QualityRestoreRuntime.qualityRecovered();
        assertEquals(2, calls.get());
    }

    @Test public void failingHostDoesNotBlockOtherHosts() {
        configure();
        AtomicInteger calls = new AtomicInteger();
        QualityRestoreRuntime.attach(keep(() -> { throw new IllegalStateException("released"); }));
        QualityRestoreRuntime.attach(keep(calls::incrementAndGet));
        QualityRestoreRuntime.qualityRecovered();
        assertEquals(1, calls.get());
    }
}
