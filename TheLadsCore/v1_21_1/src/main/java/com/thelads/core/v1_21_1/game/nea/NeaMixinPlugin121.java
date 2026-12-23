package com.thelads.core.v1_21_1.game.nea;

import com.thelads.core.v1_21_1.perf.StandDownMixinPlugin121;

/** The native Not Enough Animations mixins apply only while neither the real mod nor VividMotion (its own poses) is installed. */
public final class NeaMixinPlugin121 extends StandDownMixinPlugin121 {
    @Override protected String feature() { return "NotEnoughAnimations"; }
    @Override protected String[] originals() { return new String[] {"notenoughanimations", "vividmotion"}; }
}
