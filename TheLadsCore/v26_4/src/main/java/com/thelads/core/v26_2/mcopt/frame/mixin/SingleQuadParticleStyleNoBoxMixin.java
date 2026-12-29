package com.thelads.core.v26_2.mcopt.frame.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.client.ParticleCore;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * SingleQuadParticleStyleMixin without the boxing: one ModifyArg for each of the three arguments of the quad call that a style
 * changes (layer, size, color), instead of a wrap whose Operation boxes all fifteen for every particle every frame.
 */
@Mixin(SingleQuadParticle.class)
public abstract class SingleQuadParticleStyleNoBoxMixin extends Particle implements ParticleCore.Styled {
    @Unique private static final String LADS_EXTRACT = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V";
    @Unique private static final String LADS_ADD = "Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;add(Lnet/minecraft/client/particle/SingleQuadParticle$Layer;FFFFFFFFFFFFII)V";

    @Unique private float ladsSize = 1, ladsFade;
    @Unique private int ladsColor;
    @Unique private boolean ladsStyled;

    protected SingleQuadParticleStyleNoBoxMixin(ClientLevel level, double x, double y, double z) { super(level, x, y, z); }

    @Override
    public void lads$style(float size, int color, float fade) {
        ladsSize = size; ladsColor = color; ladsFade = fade;
        ladsStyled = size != 1 || color != 0 || fade > 0;
    }

    // require = 0: a modpack mod that takes over this same call leaves the hooks out instead of crashing the game.
    @ModifyArg(method = LADS_EXTRACT, at = @At(value = "INVOKE", target = LADS_ADD), index = 0, require = 0)
    private SingleQuadParticle.Layer ladsStyleLayer(SingleQuadParticle.Layer layer) {
        if (!ladsStyled || ladsFade <= 0 || !ParticleCore.styled()) return layer;
        if (layer == SingleQuadParticle.Layer.OPAQUE) return SingleQuadParticle.Layer.TRANSLUCENT;
        if (layer == SingleQuadParticle.Layer.OPAQUE_TERRAIN) return SingleQuadParticle.Layer.TRANSLUCENT_TERRAIN;
        return layer == SingleQuadParticle.Layer.OPAQUE_ITEMS ? SingleQuadParticle.Layer.TRANSLUCENT_ITEMS : layer;
    }

    @ModifyArg(method = LADS_EXTRACT, at = @At(value = "INVOKE", target = LADS_ADD), index = 8, require = 0)
    private float ladsStyleSize(float size) {
        return ladsStyled && ParticleCore.styled() ? size * ladsSize : size;
    }

    @ModifyArg(method = LADS_EXTRACT, at = @At(value = "INVOKE", target = LADS_ADD), index = 13, require = 0)
    private int ladsStyleColor(int color, @Local(argsOnly = true, ordinal = 3) float partialTick) {
        if (!ladsStyled || !ParticleCore.styled()) return color;
        if (ladsColor != 0) color = color & 0xFF000000 | ladsColor & 0xFFFFFF;
        if (ladsFade > 0) {
            int alpha = (int) ((color >>> 24) * ParticleCore.fadeAlpha(ladsFade, age + partialTick, lifetime));
            color = color & 0xFFFFFF | alpha << 24;
        }
        return color;
    }
}
