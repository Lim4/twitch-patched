package dev.twitchpatches.extension.ads;

import org.junit.Test;
import static org.junit.Assert.*;

public final class QualityRecoveryTest {
    @Test public void cleanPlaybackWithoutFallbackNeverRequestsRestore() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(false, false, false, true, "720p60"));
        assertFalse(recovery.observe(true, false, true, true, "720p60"));
        assertFalse(recovery.degraded());
    }

    @Test public void lowerFallbackArmsRestoreAndRemembersConcreteQuality() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true, "720p60"));
        assertTrue(recovery.degraded());
        assertFalse(recovery.observe(true, true, false, true, "720p60"));
        assertTrue(recovery.degraded());
        assertEquals("720p60", recovery.takeTarget());
        assertNull(recovery.takeTarget());
    }

    @Test public void autoSelectionDoesNotBecomeAnExplicitTarget() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true, "auto"));
        assertFalse(recovery.observe(true, true, false, true, ""));
        assertFalse(recovery.observe(true, true, false, true, null));
        assertTrue(recovery.degraded());
        assertNull(recovery.takeTarget());
    }

    @Test public void autoFallbackKeepsPreviouslyRememberedQuality() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true, "1080p60"));
        assertFalse(recovery.observe(true, true, false, true, "auto"));
        assertEquals("1080p60", recovery.takeTarget());
    }

    @Test public void cleanPrimaryRequestsRestoreOnceAndDisarms() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true, "720p60"));
        assertTrue(recovery.observe(false, false, false, true, "720p60"));
        assertFalse(recovery.degraded());
        assertFalse(recovery.observe(false, false, false, true, "720p60"));
        assertEquals("720p60", recovery.takeTarget());
        assertNull(recovery.takeTarget());
    }

    @Test public void matchingBackupEndsFallbackWhileAdsContinue() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true, "720p60"));
        assertFalse(recovery.observe(true, false, false, true, "720p60"));
        assertTrue(recovery.degraded());
        assertTrue(recovery.observe(true, false, true, true, "720p60"));
        assertFalse(recovery.degraded());
        assertEquals("720p60", recovery.takeTarget());
    }

    @Test public void unresolvedAdOrMissingOutputKeepsFallbackArmed() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true, "720p60"));
        assertFalse(recovery.observe(false, false, false, false, "720p60"));
        assertTrue(recovery.degraded());
        assertFalse(recovery.observe(true, false, false, true, "720p60"));
        assertTrue(recovery.degraded());
        assertTrue(recovery.observe(false, false, false, true, "720p60"));
        assertFalse(recovery.degraded());
    }

    @Test public void resetClearsAnArmedFallbackAndItsTarget() {
        QualityRecovery recovery = new QualityRecovery();
        assertFalse(recovery.observe(true, true, false, true, "720p60"));
        recovery.reset();
        assertFalse(recovery.degraded());
        assertNull(recovery.takeTarget());
        assertFalse(recovery.observe(false, false, false, true, "720p60"));
    }

    @Test public void copiedSessionKeepsFallbackAndTarget() {
        QualityRecovery source = new QualityRecovery();
        assertFalse(source.observe(true, true, false, true, "1080p60"));
        QualityRecovery copy = new QualityRecovery();
        copy.copyFrom(source);
        assertTrue(copy.degraded());
        assertTrue(copy.observe(false, false, false, true, "720p60"));
        assertFalse(copy.degraded());
        assertEquals("1080p60", copy.takeTarget());
    }
}
