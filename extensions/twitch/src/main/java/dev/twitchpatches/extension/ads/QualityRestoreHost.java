package dev.twitchpatches.extension.ads;

/** Native player hook that recovers the requested quality after a lower-rendition ad fallback. */
public interface QualityRestoreHost {
    void onQualityRecovered();
}
