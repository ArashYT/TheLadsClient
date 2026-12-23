package com.thelads.core.v1_21_11.feature.mapframes;

import com.thelads.core.perf.MapFrameOpacityCache;
import com.thelads.core.perf.MapFrames;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;

/**
 * Frame-side cache of "is this map frame's own model invisible": solid block behind it and a map
 * frame with the same facing on all four sides. Refreshed every 20 ticks, staggered per entity ID,
 * with per-{@link MapId} opacity cached in {@link MapFrameOpacityCache}.
 */
public interface MapFrameCache12111 {
    long UNINITIALIZED_STAMP = Long.MIN_VALUE / 2;

    long lads$mapStamp();
    boolean lads$mapHidden();
    void lads$mapSet(long stamp, boolean hidden);

    static boolean hidden(ItemFrame frame) {
        if (!MapFrames.enabled() || !(frame instanceof MapFrameCache12111 cache)) return false;
        Level level = frame.level();
        long now = level.getGameTime();
        long prev = cache.lads$mapStamp();
        long age = now - prev;
        if (prev == UNINITIALIZED_STAMP) {
            // Stagger initial stamp across the 20-tick window so large map walls don't burst AABB queries on one tick.
            long staggered = now - Math.floorMod(frame.getId(), 20);
            cache.lads$mapSet(staggered, test(frame, level));
        } else if (age < 0 || age >= 20) {
            cache.lads$mapSet(now, test(frame, level));
        }
        return cache.lads$mapHidden();
    }

    private static boolean hasMap(ItemFrame frame) {
        ItemStack stack = frame.getItem();
        return !stack.isEmpty() && frame.getFramedMapId(stack) != null;
    }

    /** True when the map data is known and no pixel is see-through (colour id 0 shows the frame model behind it). */
    private static boolean opaque(ItemFrame frame, Level level) {
        MapId mapId = frame.getFramedMapId(frame.getItem());
        if (mapId == null) return false;
        MapItemSavedData data = level.getMapData(mapId);
        if (data == null) return false;
        return MapFrameOpacityCache.isOpaque(mapId.id(), data.colors);
    }

    private static boolean test(ItemFrame frame, Level level) {
        if (!hasMap(frame) || !opaque(frame, level)) return false;
        Direction facing = frame.getDirection();
        BlockPos pos = frame.getPos(), behind = pos.relative(facing.getOpposite());
        if (!level.getBlockState(behind).isSolidRender()) return false;
        for (Direction side : Direction.values()) {
            if (side.getAxis() == facing.getAxis()) continue;
            if (level.getEntitiesOfClass(ItemFrame.class, new AABB(pos.relative(side)),
                other -> other.getDirection() == facing && hasMap(other)).isEmpty()) return false;
        }
        MapFrames.hidFrame();
        return true;
    }
}
