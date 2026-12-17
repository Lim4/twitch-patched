package dev.twitchpatches.extension.ads;

/**
 * Tracks when ad replacement had to serve a lower rendition and asks for quality restoration
 * once the requested rendition is available again. A clean primary playlist or a matching
 * backup both end the fallback; an unresolved ad keeps it armed.
 */
final class QualityRecovery {
    private boolean degraded;

    boolean degraded() { return degraded; }

    void reset() { degraded = false; }

    boolean observe(boolean replacing, boolean lowerAccepted, boolean matchingAccepted, boolean rendered) {
        if (lowerAccepted) { degraded = true; return false; }
        if (!degraded || !rendered || (replacing && !matchingAccepted)) return false;
        degraded = false;
        return true;
    }
}
