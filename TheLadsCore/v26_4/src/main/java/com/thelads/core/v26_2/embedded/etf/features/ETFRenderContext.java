package com.thelads.core.v26_2.embedded.etf.features;

import com.thelads.core.v26_2.embedded.etf.features.state.ETFState;

@Deprecated(forRemoval = true)
public class ETFRenderContext {

    // Skin shuffle mod needs these 3 present else it crahses on 1.21.1
    // probably still breaks something but, the crash is my priority and it seems fine
    @Deprecated(forRemoval = true)
    public static void preventRenderLayerTextureModify() {
    }

    @Deprecated(forRemoval = true)
    public static void allowRenderLayerTextureModify() {
    }

    @Deprecated(forRemoval = true)
    public static boolean isAllowedToRenderLayerTextureModify() {
        return ETFState.isAllowedToRenderLayerTextureModify();
    }
}
