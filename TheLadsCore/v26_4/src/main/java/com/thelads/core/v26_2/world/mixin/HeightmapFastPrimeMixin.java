package com.thelads.core.v26_2.world.mixin;

import com.thelads.core.perf.WorldGenPerfConfig;
import com.thelads.core.v26_2.world.WorldGenGate;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import java.util.function.Predicate;

/**
 * B11 W5: Section-skipping bitmask implementation of {@link Heightmap#primeHeightmaps}.
 *
 * <p>Skips {@link LevelChunkSection#hasOnlyAir()} sections (16 Y-levels in one branch),
 * reads blocks directly from {@code section.getBlockState(x, relY, z)}, and tracks remaining
 * heightmaps per column in an {@code int} bitmask instead of shifting an {@code ObjectArrayList}.
 *
 * <p>Integrated server only. Kill switch: {@code -Dlads.wg.fastHeightmap=false}.
 */
@Mixin(Heightmap.class)
public abstract class HeightmapFastPrimeMixin {
    @Shadow @Final private Predicate<BlockState> isOpaque;

    @Shadow
    private void setHeight(int x, int z, int y) {
        throw new AssertionError();
    }

    @Inject(method = "primeHeightmaps", at = @At("HEAD"), cancellable = true)
    private static void lads$primeHeightmapsFast(
            ChunkAccess chunk,
            Set<Heightmap.Types> types,
            CallbackInfo ci) {
        if (!WorldGenPerfConfig.isFastHeightmapEnabled() || !WorldGenGate.isIntegratedServerRunning()) {
            return;
        }
        int count = types.size();
        if (count == 0 || count > 31) {
            return;
        }

        HeightmapFastPrimeMixin[] maps = new HeightmapFastPrimeMixin[count];
        @SuppressWarnings("unchecked")
        Predicate<BlockState>[] predicates = new Predicate[count];
        int idx = 0;
        for (Heightmap.Types type : types) {
            Heightmap hm = chunk.getOrCreateHeightmapUnprimed(type);
            HeightmapFastPrimeMixin access = (HeightmapFastPrimeMixin) (Object) hm;
            maps[idx] = access;
            predicates[idx] = access.isOpaque;
            idx++;
        }

        LevelChunkSection[] sections = chunk.getSections();
        int topSec = sections.length - 1;
        while (topSec >= 0 && sections[topSec].hasOnlyAir()) {
            topSec--;
        }
        if (topSec < 0) {
            ci.cancel();
            return;
        }

        int minSectionY = chunk.getMinSectionY();
        int fullMask = (1 << count) - 1;

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int mask = fullMask;
                for (int secIdx = topSec; secIdx >= 0 && mask != 0; secIdx--) {
                    LevelChunkSection section = sections[secIdx];
                    if (section.hasOnlyAir()) {
                        continue;
                    }
                    int baseY = SectionPos.sectionToBlockCoord(minSectionY + secIdx);
                    for (int relY = 15; relY >= 0; relY--) {
                        BlockState state = section.getBlockState(x, relY, z);
                        if (state.is(Blocks.AIR)) {
                            continue;
                        }
                        int rem = mask;
                        while (rem != 0) {
                            int bit = Integer.numberOfTrailingZeros(rem);
                            rem &= (rem - 1);
                            if (predicates[bit].test(state)) {
                                maps[bit].setHeight(x, z, baseY + relY + 1);
                                mask &= ~(1 << bit);
                            }
                        }
                        if (mask == 0) {
                            break;
                        }
                    }
                }
            }
        }

        ci.cancel();
    }
}
