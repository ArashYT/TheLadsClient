package com.thelads.core.v26_2.speed.light;

import com.thelads.core.perf.speed.SpeedFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.lighting.SkyLightEngine;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;

/** The rules of SkyLightEngine: full light down to each column's lowest source, spreading from there. */
final class SkyRun extends LightRun {
    private static final int UP = 1, NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5;
    private static final long REMOVE = skip(15, UP), REMOVE_LOWEST = ALL_DIRECTIONS | 15, ADD = skip(15, UP);

    SkyRun(SkyLightEngine engine) {
        super(SpeedFeature.LIGHT_ENGINE_SKY, engine);
    }

    private int lowestSection() {
        return LightParts.bottomSection((SkyLightSectionStorage) storage);
    }

    @Override
    void checkNode(long block) {
        int x = BlockPos.getX(block), y = BlockPos.getY(block), z = BlockPos.getZ(block);
        Part part = part(SectionPos.blockToSection(block));
        int lowest = part.lit ? lowestSource(x, z, Integer.MAX_VALUE) : Integer.MAX_VALUE;
        if (lowest != Integer.MAX_VALUE) {
            int bottom = lowestSection();
            removeBelow(x, z, lowest, bottom);
            addAbove(x, z, lowest, bottom);
        }
        if (part.light == null) return;
        if (y >= lowest) {
            addDecrease(block, REMOVE);
            addIncrease(block, ADD);
            return;
        }
        int index = index(block), level = level(part, index);
        if (level > 0) {
            set(part, index, 0);
            addDecrease(block, ALL_DIRECTIONS | level);
        } else {
            addDecrease(block, ALL_DIRECTIONS | 1); // asks the neighbours for their light
        }
    }

    private void removeBelow(int x, int z, int lowest, int bottom) {
        if (lowest <= SectionPos.sectionToBlockCoord(bottom)) return;
        int start = lowest - 1, sectionX = SectionPos.blockToSectionCoord(x), sectionZ = SectionPos.blockToSectionCoord(z);
        for (int section = SectionPos.blockToSectionCoord(start); section >= bottom; section--) {
            Part part = part(SectionPos.asLong(sectionX, section, sectionZ));
            if (part.light == null) continue;
            int sectionBottom = SectionPos.sectionToBlockCoord(section);
            for (int y = Math.min(sectionBottom + 15, start); y >= sectionBottom; y--) {
                long block = BlockPos.asLong(x, y, z);
                int index = index(block);
                if (level(part, index) != 15) return;
                set(part, index, 0);
                addDecrease(block, y == start ? REMOVE_LOWEST : REMOVE);
            }
        }
    }

    private void addAbove(int x, int z, int lowest, int bottom) {
        int around = Math.max(Math.max(lowestSource(x - 1, z, Integer.MIN_VALUE), lowestSource(x + 1, z, Integer.MIN_VALUE)),
                Math.max(lowestSource(x, z - 1, Integer.MIN_VALUE), lowestSource(x, z + 1, Integer.MIN_VALUE)));
        int start = Math.max(lowest, SectionPos.sectionToBlockCoord(bottom));
        int sectionX = SectionPos.blockToSectionCoord(x), sectionZ = SectionPos.blockToSectionCoord(z);
        int top = LightParts.topSection((SkyLightSectionStorage) storage, SectionPos.getZeroNode(sectionX, sectionZ));
        if (top == bottom) return; // no light stored in this column
        for (int section = SectionPos.blockToSectionCoord(start); section < top; section++) {
            Part part = part(SectionPos.asLong(sectionX, section, sectionZ));
            if (part.light == null) continue;
            int sectionBottom = SectionPos.sectionToBlockCoord(section);
            for (int y = Math.max(sectionBottom, start); y <= sectionBottom + 15; y++) {
                long block = BlockPos.asLong(x, y, z);
                int index = index(block);
                if (level(part, index) == 15) return;
                set(part, index, 15);
                if (y < around || y == lowest) addIncrease(block, ADD);
            }
        }
    }

    @Override
    void decrease(long block, long entry) {
        Part part = part(SectionPos.blockToSection(block));
        int index = index(block), old = (int) (entry & 15L), emptyBelow = emptyBelow(part, index);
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
            set(to, toIndex, 0);
            addDecrease(toBlock, skip(level, d ^ 1));
            if (emptyBelow != 0) besideEmpty(part, index, to, toBlock, d, level, false, emptyBelow);
        }
    }

    @Override
    int emptyBelow(Part part, int index) {
        if (index >> 8 != 0) return 0;
        if (!crosses(index, NORTH) && !crosses(index, SOUTH) && !crosses(index, WEST) && !crosses(index, EAST)) return 0;
        if (part.emptyBelow < 0) {
            int x = SectionPos.x(part.key), y = SectionPos.y(part.key), z = SectionPos.z(part.key), bottom = lowestSection(), empty = 0;
            while (y - empty - 1 >= bottom && part(SectionPos.asLong(x, y - empty - 1, z)).light == null) empty++;
            part.emptyBelow = empty;
        }
        return part.emptyBelow;
    }

    /** Light in a section without storage is that of the section above, so beside it whole columns change at once. */
    @Override
    void besideEmpty(Part from, int fromIndex, Part to, long toBlock, int direction, int level, boolean increase, int emptyBelow) {
        if (direction < NORTH || !crosses(fromIndex, direction)) return;
        int x = BlockPos.getX(toBlock), z = BlockPos.getZ(toBlock);
        int sectionX = SectionPos.x(to.key), sectionY = SectionPos.y(to.key), sectionZ = SectionPos.z(to.key);
        for (int section = sectionY - 1; section >= sectionY - emptyBelow; section--) {
            Part part = part(SectionPos.asLong(sectionX, section, sectionZ));
            if (part.light == null) continue;
            int bottom = SectionPos.sectionToBlockCoord(section);
            for (int y = bottom + 15; y >= bottom; y--) {
                long block = BlockPos.asLong(x, y, z);
                set(part, index(block), increase ? level : 0);
                if (!increase) addDecrease(block, skip(level, direction ^ 1));
                else if (level > 1) addIncrease(block, skip(level, direction ^ 1) | FROM_EMPTY_SHAPE);
            }
        }
    }
}
