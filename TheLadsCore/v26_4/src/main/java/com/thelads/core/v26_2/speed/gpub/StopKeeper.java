package com.thelads.core.v26_2.speed.gpub;

import com.thelads.core.perf.speed.gpub.StopLedger;

/** What the Vulkan command encoder can do once its mixin is applied. */
public interface StopKeeper {
    StopLedger lads$speed$gpub$ledger();

    /** Makes the stop that is owed, at this place in the command list. */
    void lads$speed$gpub$stopNow();
}
