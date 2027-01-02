package com.thelads.core.v26_2.speed.tick;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.tick.mixin.BellAccessor;
import com.thelads.core.v26_2.speed.tick.mixin.ChestLidAccessor;
import com.thelads.core.v26_2.speed.tick.mixin.EnderChestLidAccessor;
import com.thelads.core.v26_2.speed.tick.mixin.LidStateAccessor;
import com.thelads.core.v26_2.speed.tick.mixin.ShulkerLidAccessor;
import java.util.Set;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ChestLidController;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HangingSignBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.LoggerFactory;

/**
 * On the client, chests, shulker boxes, bells and signs tick only to move a lid, swing or forget an editor. At rest that tick
 * writes back the values that are already there, so it is left out. The values are read anew each tick: nothing has to be woken.
 */
public final class IdleBlocks {
    private static final Set<String> TICKS = Set.of("lidAnimateTick", "tick", "clientTick", "updateAnimation", "getPlayerWhoMayEdit");

    /** Exactly the game's own block entities, ticked by the game's own code. */
    private static final ClassValue<Boolean> KNOWN = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (type != ChestBlockEntity.class && type != TrappedChestBlockEntity.class && type != EnderChestBlockEntity.class
                    && type != ShulkerBoxBlockEntity.class && type != BellBlockEntity.class && type != SignBlockEntity.class
                    && type != HangingSignBlockEntity.class) return false;
            String hook = null;
            for (Class<?> c = type; hook == null && c != BlockEntity.class; c = c.getSuperclass()) hook = OtherHooks.in(c, TICKS);
            if (hook == null) hook = OtherHooks.in(ChestLidController.class, Set.of("tickLid"));
            if (hook != null) {
                LoggerFactory.getLogger("TheLadsCore").info("Lads speed: tick.idleBlocks leaves {} to vanilla, hooked by {}", type.getSimpleName(), hook);
            }
            return hook == null;
        }
    };

    /** A modded block can hold a vanilla chest and tick it in its own way. */
    private static final ClassValue<Boolean> VANILLA_TICKER = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("getTicker", Level.class, BlockState.class, BlockEntityType.class)
                        .getDeclaringClass().getName().startsWith("net.minecraft.");
            } catch (ReflectiveOperationException | LinkageError e) {
                return false;
            }
        }
    };

    private static volatile Boolean free;

    private IdleBlocks() {}

    /** Whether this tick would change nothing. {@code bound} is the game's ticker object around the block entity. */
    public static boolean resting(Object bound, BlockEntity entity) {
        Level level = entity.getLevel();
        if (level == null || !level.isClientSide() || !SpeedFeature.TICK_IDLE_BLOCKS.on()) return false;
        try {
            return KNOWN.get(entity.getClass()) && still(entity) && VANILLA_TICKER.get(entity.getBlockState().getBlock().getClass()) && free(bound);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.TICK_IDLE_BLOCKS, t);
            return false;
        }
    }

    private static boolean free(Object bound) {
        Boolean known = free;
        if (known == null) {
            String hook = OtherHooks.in(bound.getClass(), Set.of("tick"));
            if (hook != null) LoggerFactory.getLogger("TheLadsCore").info("Lads speed: tick.idleBlocks left to vanilla, hooked by {}", hook);
            free = known = hook == null;
        }
        return known;
    }

    private static boolean still(BlockEntity entity) {
        return switch (entity) {
            case ChestBlockEntity chest -> closed(((ChestLidAccessor) chest).lads$speed$tick$lid());
            case EnderChestBlockEntity chest -> closed(((EnderChestLidAccessor) chest).lads$speed$tick$lid());
            case ShulkerBoxBlockEntity box -> box.getAnimationStatus() == ShulkerBoxBlockEntity.AnimationStatus.CLOSED
                    && ((ShulkerLidAccessor) box).lads$speed$tick$progress() == 0 && ((ShulkerLidAccessor) box).lads$speed$tick$progressOld() == 0;
            case BellBlockEntity bell -> !bell.shaking && bell.ticks == 0 && !((BellAccessor) bell).lads$speed$tick$resonating();
            case SignBlockEntity sign -> sign.getPlayerWhoMayEdit() == null;
            default -> false;
        };
    }

    private static boolean closed(ChestLidController controller) {
        LidStateAccessor lid = (LidStateAccessor) controller;
        return !lid.lads$speed$tick$shouldBeOpen() && lid.lads$speed$tick$openness() == 0 && lid.lads$speed$tick$oldOpenness() == 0;
    }
}
