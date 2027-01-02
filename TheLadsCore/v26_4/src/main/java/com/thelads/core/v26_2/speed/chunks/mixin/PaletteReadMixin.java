package com.thelads.core.v26_2.speed.chunks.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.chunks.PaletteReads;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Every block state and biome read of a chunk ends here. */
@SpeedMixin(feature = "chunks.paletteReads", rivals = {"lithium", "moonrise", "c2me"})
@Mixin(PalettedContainer.class)
public abstract class PaletteReadMixin {
    @WrapOperation(method = "get(I)Ljava/lang/Object;", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/BitStorage;get(I)I"))
    private int lads$speed$chunks$readId(BitStorage storage, int index, Operation<Integer> original) {
        if (SpeedFeature.CHUNKS_PALETTE_READS.on()) {
            int id = PaletteReads.id(storage, index);
            if (id >= 0) return id;
        }
        return original.call(storage, index);
    }

    @WrapOperation(method = "get(I)Ljava/lang/Object;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/Palette;valueFor(I)Ljava/lang/Object;"))
    private Object lads$speed$chunks$readValue(Palette<?> palette, int id, Operation<Object> original) {
        return SpeedFeature.CHUNKS_PALETTE_READS.on() ? PaletteReads.value(palette, id) : original.call(palette, id);
    }
}
