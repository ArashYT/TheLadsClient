package com.thelads.core.v1_21_1.perf.borderless;

import com.thelads.core.v1_21_1.perf.StandDownMixinPlugin121;

/** BorderlessFullscreen's window mixin applies only while the Borderless Window jar is not installed. */
public final class BorderlessMixinPlugin extends StandDownMixinPlugin121 {
    @Override protected String feature() { return "BorderlessFullscreen"; }
    @Override protected String[] originals() { return new String[] {"borderlesswindow"}; }
}
