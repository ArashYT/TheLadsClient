package com.thelads.core.v1_21_1.feature.clumps;

import com.thelads.core.v1_21_1.perf.StandDownMixinPlugin121;

/** The native Clumps mixins apply only while a real Clumps jar is not installed. */
public final class ClumpsMixinPlugin121 extends StandDownMixinPlugin121 {
    @Override protected String feature() { return "Clumps"; }
    @Override protected String[] originals() { return new String[] {"clumps"}; }
}
