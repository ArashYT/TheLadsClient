package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.BrainPlan;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import net.minecraft.world.entity.schedule.Activity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A mob's brain walks its behaviours and memories from arrays instead of three nested maps, three times per mob and
 * tick. Same order, same checks at the same moment.
 */
@SpeedMixin(feature = "sim.brain", rivals = {"lithium"})
@Mixin(Brain.class)
public class BrainPlanMixin<E extends LivingEntity> {
    @Shadow
    @Final
    private Map<MemoryModuleType<?>, MemorySlot<?>> memories;

    @Shadow
    @Final
    private Map<Integer, Map<Activity, Set<BehaviorControl<? super E>>>> availableBehaviorsByPriority;

    @Shadow
    @Final
    private Set<Activity> activeActivities;

    @Unique
    private BrainPlan<E> lads$speed$sima$plan;

    /** All memories. The brain only ever gains memories, so the same number means the same ones. */
    @Unique
    private MemorySlot<?>[] lads$speed$sima$slots;

    @Inject(method = {"addActivity(Lnet/minecraft/world/entity/schedule/Activity;Lcom/google/common/collect/ImmutableList;Ljava/util/Set;Ljava/util/Set;)V",
            "removeAllBehaviors"}, at = {@At("HEAD"), @At("RETURN")})
    private void lads$speed$sima$behavioursChange(CallbackInfo ci) {
        this.lads$speed$sima$plan = null;
    }

    /** The plan, or null if the game has to walk its maps itself. */
    @Unique
    private BrainPlan<E> lads$speed$sima$currentPlan() {
        if (!SpeedFeature.SIM_BRAIN.on()) {
            return null;
        }
        try {
            BrainPlan<E> plan = this.lads$speed$sima$plan;
            if (plan == null) {
                plan = BrainPlan.of(this.availableBehaviorsByPriority);
                this.lads$speed$sima$plan = plan;
            } else {
                plan.check(this.availableBehaviorsByPriority);
            }
            return plan;
        } catch (RuntimeException e) {
            this.lads$speed$sima$plan = null;
            SpeedFeature.fail(SpeedFeature.SIM_BRAIN, e);
            return null;
        }
    }

    @Inject(method = "startEachNonRunningBehavior", at = @At("HEAD"), cancellable = true)
    private void lads$speed$sima$startFromPlan(ServerLevel level, E body, CallbackInfo ci) {
        BrainPlan<E> plan = this.lads$speed$sima$currentPlan();
        if (plan == null) {
            return;
        }
        ci.cancel();
        long time = level.getGameTime();
        for (int i = 0; i < plan.activities.length; i++) {
            // Asked per entry, not once: a behaviour that starts can switch the activity.
            if (!this.activeActivities.contains(plan.activities[i])) {
                continue;
            }
            for (BehaviorControl<? super E> behavior : plan.behaviors[i]) {
                if (behavior.getStatus() == Behavior.Status.STOPPED) {
                    behavior.tryStart(level, body, time);
                }
            }
        }
    }

    @Inject(method = "getRunningBehaviors", at = @At("HEAD"), cancellable = true)
    private void lads$speed$sima$runningFromPlan(CallbackInfoReturnable<List<BehaviorControl<? super E>>> cir) {
        BrainPlan<E> plan = this.lads$speed$sima$currentPlan();
        if (plan == null) {
            return;
        }
        List<BehaviorControl<? super E>> running = new ObjectArrayList<>();
        for (BehaviorControl<? super E>[] behaviors : plan.behaviors) {
            for (BehaviorControl<? super E> behavior : behaviors) {
                if (behavior.getStatus() == Behavior.Status.RUNNING) {
                    running.add(behavior);
                }
            }
        }
        cir.setReturnValue(running);
    }

    @Inject(method = "forgetOutdatedMemories", at = @At("HEAD"), cancellable = true)
    private void lads$speed$sima$ageSlots(CallbackInfo ci) {
        if (!SpeedFeature.SIM_BRAIN.on()) {
            return;
        }
        MemorySlot<?>[] slots = this.lads$speed$sima$slots;
        if (slots == null || slots.length != this.memories.size()) {
            slots = this.memories.values().toArray(new MemorySlot<?>[0]);
            this.lads$speed$sima$slots = slots;
        }
        for (MemorySlot<?> slot : slots) {
            slot.tick();
        }
        ci.cancel();
    }
}
