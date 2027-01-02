package com.thelads.core.v26_2.speed.pacing;

/** What the exact clock adds to DeltaTracker.Timer. */
public interface ExactTimer {
    /** Puts the game's own count back; to be called before every advance, also with the feature off. */
    void lads$speed$pacing$restore();

    /** Draw this frame as of {@code gameMs} on the game's clock. The tick count stays the game's own. */
    void lads$speed$pacing$showGame(double gameMs);

    void lads$speed$pacing$showReal(double gameMs);
}
