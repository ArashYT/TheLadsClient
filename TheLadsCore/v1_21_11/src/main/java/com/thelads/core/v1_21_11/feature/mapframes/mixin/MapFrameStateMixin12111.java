package com.thelads.core.v1_21_11.feature.mapframes.mixin;

import com.thelads.core.v1_21_11.feature.mapframes.MapFrameState12111;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemFrameRenderState.class)
abstract class MapFrameStateMixin12111 implements MapFrameState12111 {
    @Unique private boolean lads$mapFrameHidden;

    @Override public boolean lads$mapFrameHidden() { return lads$mapFrameHidden; }
    @Override public void lads$mapFrameHidden(boolean hidden) { lads$mapFrameHidden = hidden; }
}
