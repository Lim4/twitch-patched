package dev.twitchpatches.extension.ads;

/**
 * Tracks when ad replacement had to serve a lower rendition and asks for quality restoration
 * once the requested rendition is available again. A clean primary playlist or a matching
 * backup both end the fallback; an unresolved ad keeps it armed. The quality the player was
 * using before the fallback is kept so the native player can restore it instead of "auto".
 */
final class QualityRecovery {
    private boolean degraded;
    private String target;

    boolean degraded() { return degraded; }

    void reset() { degraded = false; target = null; }

    void copyFrom(QualityRecovery other) {
        degraded = other.degraded;
        target = other.target;
    }

    boolean observe(boolean replacing, boolean lowerAccepted, boolean matchingAccepted, boolean rendered,
            String requested) {
        if (lowerAccepted) {
            degraded = true;
            if (requested != null && !requested.isEmpty() && !"auto".equalsIgnoreCase(requested)) target = requested;
            return false;
        }
        if (!degraded || !rendered || (replacing && !matchingAccepted)) return false;
        degraded = false;
        return true;
    }

    String takeTarget() {
        String value = target;
        target = null;
        return value;
    }
}
