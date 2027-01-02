package com.thelads.core.v26_2.speed.chunks.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.chunks.SectionPacker;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Saving a section: only the renumbering changes, vanilla packs the result (and is done with the array right there). */
@SpeedMixin(feature = "chunks.packFast", rivals = {"lithium", "moonrise", "c2me"})
@Mixin(PalettedContainer.class)
public abstract class SectionPackMixin {
    @WrapOperation(method = "pack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/PalettedContainer;reencodeContents(Lnet/minecraft/util/BitStorage;Lnet/minecraft/world/level/chunk/Palette;Lnet/minecraft/world/level/chunk/Palette;)[I"))
    private int[] lads$speed$chunks$renumber(BitStorage storage, Palette<?> from, Palette<?> to, Operation<int[]> original) {
        return SpeedFeature.CHUNKS_PACK_FAST.on() ? SectionPacker.contents(storage, from, to, original) : original.call(storage, from, to);
    }
}
