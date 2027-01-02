package com.thelads.core.v26_2.speed.memb.mixin;

import com.mojang.blaze3d.font.UnbakedGlyph;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.memb.PackedGlyphs;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.lang.invoke.VarHandle;
import net.minecraft.client.gui.font.CodepointMap;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The large fallback font keeps its letters packed, see {@link PackedGlyphs}. */
@SpeedMixin(feature = "mem.glyphs", rivals = {"modernfix", "caxton"})
@Mixin(UnihexProvider.class)
public abstract class UnihexProviderMixin {
    @Shadow @Final @Mutable private CodepointMap<?> glyphs;
    @Unique private PackedGlyphs lads$speed$memb$packed;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void lads$speed$memb$pack(CallbackInfo ci) {
        if (!SpeedFeature.MEM_GLYPHS.on()) return;
        try {
            if ((Object) glyphs instanceof CodepointMapAccessor map) {
                PackedGlyphs packed = PackedGlyphs.of(map.lads$speed$memb$blocks(), map.lads$speed$memb$emptyBlock());
                if (packed != null) {
                    lads$speed$memb$packed = packed;
                    glyphs = null;
                }
            }
        } catch (RuntimeException e) {
            SpeedFeature.fail(SpeedFeature.MEM_GLYPHS, e); // the game's table is still there
        }
        VarHandle.releaseFence(); // built on a loading thread, read on the render thread
    }

    @Inject(method = "getGlyph", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$speed$memb$glyph(int codepoint, CallbackInfoReturnable<UnbakedGlyph> cir) {
        if (lads$speed$memb$packed != null) cir.setReturnValue(lads$speed$memb$packed.get(codepoint));
    }

    @Inject(method = "getSupportedGlyphs", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$speed$memb$supported(CallbackInfoReturnable<IntSet> cir) {
        if (lads$speed$memb$packed != null) cir.setReturnValue(lads$speed$memb$packed.codepoints());
    }
}
