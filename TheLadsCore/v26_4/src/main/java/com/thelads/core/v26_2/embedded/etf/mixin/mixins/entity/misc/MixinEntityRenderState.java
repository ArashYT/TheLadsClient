package com.thelads.core.v26_2.embedded.etf.mixin.mixins.entity.misc;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.jetbrains.annotations.Nullable;
import com.thelads.core.v26_2.embedded.etf.ETF;
import com.thelads.core.v26_2.embedded.etf.features.player.ETFPlayerSkinHolder;
import com.thelads.core.v26_2.embedded.etf.features.player.ETFPlayerTexture;
import com.thelads.core.v26_2.embedded.etf.features.state.ETFEntityRenderState;
import com.thelads.core.v26_2.embedded.etf.features.state.HoldsETFRenderState;
import com.thelads.core.v26_2.embedded.etf.utils.ETFEntity;

@Mixin(EntityRenderState.class)
public class MixinEntityRenderState implements HoldsETFRenderState, ETFPlayerSkinHolder {

    @Unique
    private ETFEntityRenderState etf$state = null;

    @Unique
    private ETFPlayerTexture etf$playerTexture = null;

    @Override
    public @Nullable ETFPlayerTexture etf$getETFPlayerTexture() {
        return etf$playerTexture;
    }

    @Override
    public void etf$setETFPlayerTexture(@Nullable final ETFPlayerTexture texture) {
        etf$playerTexture = texture;
    }

    @Override
    public @NotNull ETFEntityRenderState etf$getState() {
        assert this.etf$state != null; // something has gone badly wrong usage wise otherwise
        return etf$state;
    }

    @Override
    public void etf$initState(@NotNull final ETFEntity entity) {
        etf$state = ETFEntityRenderState.forEntity(entity);
        etf$state.setVanillaState((EntityRenderState) (Object) this);
    }
}
