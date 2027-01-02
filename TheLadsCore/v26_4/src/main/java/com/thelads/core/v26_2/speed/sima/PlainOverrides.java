package com.thelads.core.v26_2.speed.sima;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.RemoveBlockGoal;
import net.minecraft.world.level.LevelReader;

/** Which classes still use the game's own method, so that a shortcut for that method holds for them. */
public final class PlainOverrides {
    private static final ClassValue<Boolean> ITEM_BY_SLOT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return inherits(type, LivingEntity.class, "getItemBySlot", EquipmentSlot.class);
        }
    };
    private static final ClassValue<Boolean> REMOVABLE_BLOCK = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return inherits(type, RemoveBlockGoal.class, "isValidTarget", LevelReader.class, BlockPos.class);
        }
    };

    private PlainOverrides() {
    }

    public static boolean itemBySlot(LivingEntity entity) {
        return ITEM_BY_SLOT.get(entity.getClass());
    }

    public static boolean removableBlock(RemoveBlockGoal goal) {
        return REMOVABLE_BLOCK.get(goal.getClass());
    }

    /** True if no class from type up to (not including) owner declares the method. False when that cannot be told. */
    static boolean inherits(Class<?> type, Class<?> owner, String name, Class<?>... parameters) {
        try {
            owner.getDeclaredMethod(name, parameters);
            for (Class<?> c = type; c != owner; c = c.getSuperclass()) {
                try {
                    c.getDeclaredMethod(name, parameters);
                    return false;
                } catch (NoSuchMethodException expected) {
                    // Inherited so far.
                }
            }
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return false;
        }
    }
}
