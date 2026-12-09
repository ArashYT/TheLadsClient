package com.thelads.core.v26_2.embedded.etf.features.player;

import org.jetbrains.annotations.Nullable;

public interface ETFPlayerSkinHolder {
    @Nullable ETFPlayerTexture etf$getETFPlayerTexture();

    default void etf$setETFPlayerTexture(@Nullable ETFPlayerTexture texture) {
    }
}
