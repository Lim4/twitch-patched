package dev.twitchpatches.extension.ads;

import org.junit.Test;
import static org.junit.Assert.*;

public final class QualityRecoveryTest {
    @Test public void cleanPlaybackWithoutFallbackNeverRequestsRestore() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(false, false, false, true));
        assertFalse(recovery.observe(true, false, true, true));
        assertFalse(recovery.degraded());
    }

    @Test public void lowerFallbackArmsRestoreWithoutRequestingIt() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true));
        assertTrue(recovery.degraded());
        assertFalse(recovery.observe(true, true, false, true));
        assertTrue(recovery.degraded());
    }

    @Test public void cleanPrimaryRequestsRestoreOnceAndDisarms() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true));
        assertTrue(recovery.observe(false, false, false, true));
        assertFalse(recovery.degraded());
        assertFalse(recovery.observe(false, false, false, true));
    }

    @Test public void matchingBackupEndsFallbackWhileAdsContinue() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true));
        assertFalse(recovery.observe(true, false, false, true));
        assertTrue(recovery.degraded());
        assertTrue(recovery.observe(true, false, true, true));
        assertFalse(recovery.degraded());
    }

    @Test public void unresolvedAdOrMissingOutputKeepsFallbackArmed() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true));
        assertFalse(recovery.observe(false, false, false, false));
        assertTrue(recovery.degraded());
        assertFalse(recovery.observe(true, false, false, true));
        assertTrue(recovery.degraded());
        assertTrue(recovery.observe(false, false, false, true));
        assertFalse(recovery.degraded());
    }

    @Test public void resetClearsAnArmedFallback() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true));
        recovery.reset();
        assertFalse(recovery.degraded());
        assertFalse(recovery.observe(false, false, false, true));
    }
}
