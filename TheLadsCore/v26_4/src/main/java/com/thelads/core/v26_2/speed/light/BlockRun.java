package com.thelads.core.v26_2.speed.light;

import com.thelads.core.perf.speed.SpeedFeature;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.BlockLightEngine;

/** The rules of BlockLightEngine. */
final class BlockRun extends LightRun {
    BlockRun(BlockLightEngine engine) {
        super(SpeedFeature.LIGHT_ENGINE_BLOCK, engine);
    }

    @Override
    void checkNode(long block) {
        Part part = part(SectionPos.blockToSection(block));
        if (part.light == null) return;
        int index = index(block), level = level(part, index);
        BlockState state = state(part, index, block);
        int emission = emission(part, state);
        if (emission < level) {
            set(part, index, 0);
            addDecrease(block, ALL_DIRECTIONS | level);
        } else {
            addDecrease(block, ALL_DIRECTIONS | 1); // asks the neighbours for their light
        }
        if (emission > 0) addIncrease(block, shine(emission, state));
    }

    @Override
    void decrease(long block, long entry) {
        Part part = part(SectionPos.blockToSection(block));
        int index = index(block), old = (int) (entry & 15L);
        for (int d = 0; d < 6; d++) {
            if ((entry & 16L << d) == 0) continue;
            long toBlock = toward(block, d);
            Part to = beside(part, index, d, toBlock);
            if (to.light == null) continue;
            int toIndex = beside(index, d), level = level(to, toIndex);
            if (level == 0) continue;
            if (level > old - 1) {
                addIncrease(toBlock, only(level, d ^ 1)); // light from elsewhere: shines back
                continue;
            }
            BlockState state = state(to, toIndex, toBlock);
            int emission = emission(to, state);
            set(to, toIndex, 0);
            if (emission < level) addDecrease(toBlock, skip(level, d ^ 1));
            if (emission > 0) addIncrease(toBlock, shine(emission, state));
        }
    }

    private static int emission(Part part, BlockState state) {
        return part.lit ? Math.max(0, state.getLightEmission()) : 0;
    }

    private static long shine(int emission, BlockState state) {
        return ALL_DIRECTIONS | FROM_EMISSION | (emptyShape(state) ? FROM_EMPTY_SHAPE : 0) | emission & 15;
    }
}
