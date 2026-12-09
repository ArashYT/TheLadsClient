package com.thelads.core.v26_2.embedded.etf.mixin.mixins;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import com.thelads.core.v26_2.embedded.etf.utils.ETFRenderLayerWithTexture;

import java.util.Optional;

import net.minecraft.client.renderer.rendertype.RenderSetup;
@Pseudo
@Mixin(value = RenderType.class)
public abstract class MixinMultiPhase implements ETFRenderLayerWithTexture {

    @Shadow @Final private RenderSetup state;

    @org.spongepowered.asm.mixin.Unique private Optional<Identifier> etf$id;

    @Override
    public Optional<Identifier> etf$getId() {
        if (etf$id == null) etf$id = state.textures.values().stream().findFirst().map(it -> it.location());
        return etf$id;
    }
}

