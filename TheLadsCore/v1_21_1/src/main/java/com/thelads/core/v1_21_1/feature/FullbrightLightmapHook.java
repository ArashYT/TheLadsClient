package com.thelads.core.v1_21_1.feature;

import java.util.function.BooleanSupplier;

/** BadOptimizations lightmap cache hook (fabric.mod.json): true when fullbright changed and the lightmap must be rebuilt. */
public final class FullbrightLightmapHook implements BooleanSupplier {
    private double last = Double.NaN;

    @Override
    public boolean getAsBoolean() {
        double gamma = NativeFeatures121.fullbrightGamma();
        if (Double.compare(gamma, last) == 0) return false;
        last = gamma;
        return true;
    }
}
