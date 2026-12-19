package dev.twitchpatches.extension.ads;

/** Native player hook that recovers the requested quality after a lower-rendition ad fallback. */
public interface QualityRestoreHost {
    /**
     * Reapplies the quality on the live player. {@code targetQuality} is the concrete rendition
     * the player used before the fallback, or {@code null} to use the current selection.
     *
     * @return true when the reload was applied; false while the player cannot restore yet
     */
    boolean onQualityRecovered(String targetQuality);
}
