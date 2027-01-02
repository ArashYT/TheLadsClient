package com.thelads.core.v26_2.speed.simb;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.debug.DebugSubscriptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Tells when no block an entity moved through can do anything to it: only air and blocks with no "entity inside" code,
 * no fluid and no fall reset. Never an entity itself; it extends Entity only because the list of movements is protected.
 */
public abstract class InsideScan extends Entity {
    private static final int MOST_MOVES = 8, MOST_CELLS = 64;
    private static final double PAD = 1.0E-3;
    private static final ThreadLocal<SectionGrid> GRIDS = ThreadLocal.withInitial(SectionGrid::new);

    private static final Set<String> OWN_RULES = Set.of("makeBoundingBox", "onInsideBlock", "collidedWithFluid", "collidedWithShapeMovingFrom");

    /** Entities that changed a part of the check are left to the game. */
    private static final ClassValue<Boolean> PLAIN_ENTITY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return !declares(type, Entity.class, OWN_RULES);
        }
    };

    private static final ClassValue<Boolean> REACTS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return declares(type, BlockBehaviour.class, Set.of("entityInside"));
        }
    };

    private InsideScan(EntityType<?> type, Level level) { super(type, level); }

    private static boolean declares(Class<?> type, Class<?> base, Set<String> names) {
        try {
            for (Class<?> at = type; at != base; at = at.getSuperclass()) {
                if (at == null) return true;
                for (Method method : at.getDeclaredMethods()) {
                    if (names.contains(method.getName())) return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return true; // not readable: take it that it does
        }
    }

    /** @param movements the entity's movements of this tick */
    public static boolean nothingReacts(Entity entity, List<?> movements) {
        int moves = movements.size();
        if (moves == 0 || moves > MOST_MOVES || !PLAIN_ENTITY.get(entity.getClass())) return false;
        Level level = entity.level();
        if (level instanceof ServerLevel server
                && server.getServer().debugSubscribers().hasAnySubscriberFor(DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS)) {
            return false;
        }
        double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
        double maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        for (int i = 0; i < moves; i++) {
            Movement movement = (Movement) movements.get(i);
            Vec3 from = movement.from(), to = movement.to();
            minX = Math.min(minX, Math.min(from.x, to.x));
            minY = Math.min(minY, Math.min(from.y, to.y));
            minZ = Math.min(minZ, Math.min(from.z, to.z));
            maxX = Math.max(maxX, Math.max(from.x, to.x));
            maxY = Math.max(maxY, Math.max(from.y, to.y));
            maxZ = Math.max(maxZ, Math.max(from.z, to.z));
        }
        double half = entity.getBbWidth() / 2.0 + PAD;
        int x0 = Mth.floor(minX - half), x1 = Mth.floor(maxX + half);
        int y0 = Mth.floor(minY - PAD), y1 = Mth.floor(maxY + entity.getBbHeight() + PAD);
        int z0 = Mth.floor(minZ - half), z1 = Mth.floor(maxZ + half);
        // Also false for NaN and for coordinates past the int range.
        if (!((maxX - minX + 2 * half + 1) * (maxY - minY + 1) * (maxZ - minZ + 2 * half + 1) < 4 * MOST_CELLS)) return false;
        if ((double) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > MOST_CELLS) return false;

        SectionGrid grid = GRIDS.get();
        try {
            if (!grid.fetch(level, x0, y0, z0, x1, y1, z1) || grid.missing()) return false;
            if (grid.onlyAir()) return true;
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    for (int x = x0; x <= x1; x++) {
                        BlockState state = grid.at(x, y, z);
                        if (state != null && reacts(state)) return false;
                    }
                }
            }
            return true;
        } finally {
            grid.clear();
        }
    }

    private static boolean reacts(BlockState state) {
        Block block = state.getBlock();
        return REACTS.get(block.getClass()) || !state.getFluidState().isEmpty() || state.is(BlockTags.FALL_DAMAGE_RESETTING);
    }
}
