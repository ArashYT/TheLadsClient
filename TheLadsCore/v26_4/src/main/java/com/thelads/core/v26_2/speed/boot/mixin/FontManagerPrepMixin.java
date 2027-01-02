package com.thelads.core.v26_2.speed.boot.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.font.GlyphProvider;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.FontPrep;
import it.unimi.dsi.fastutil.ints.IntConsumer;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.gui.font.FontOption;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Method by vancevoj (Antimatter), rebuilt for Lads. See {@link FontPrep}: the font selection is made while the fonts load. */
@SpeedMixin(feature = "boot.fontPrep")
@Mixin(FontManager.class)
abstract class FontManagerPrepMixin {
    @Shadow
    private static Set<FontOption> getFontOptions(Options options) {
        throw new AssertionError();
    }

    @Inject(method = "prepare", at = @At("HEAD"))
    private void lads$speed$boot$begin(CallbackInfoReturnable<CompletableFuture<?>> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (!SpeedFeature.BOOT_FONT_PREP.on() || mc == null || mc.options == null) return;
        try {
            FontPrep.begin(getFontOptions(mc.options));
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.BOOT_FONT_PREP, t);
        }
    }

    /** The last step of a font's loading, on a loading thread: the game's round over all glyphs, if it has an effect, then ours. */
    @WrapOperation(method = "finalizeProviderLoading", at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/ints/IntSet;forEach(Lit/unimi/dsi/fastutil/ints/IntConsumer;)V"))
    private void lads$speed$boot$select(IntSet glyphs, IntConsumer warmUp, Operation<Void> own, @Local(argsOnly = true) List<GlyphProvider.Conditional> list) {
        if (!SpeedFeature.BOOT_FONT_PREP.on()) {
            own.call(glyphs, warmUp);
            return;
        }
        if (!FontPrep.plain(list)) own.call(glyphs, warmUp);
        FontPrep.prepare(list);
    }

    @Inject(method = "apply", at = @At("RETURN"))
    private void lads$speed$boot$end(CallbackInfo ci) {
        FontPrep.end();
    }
}
