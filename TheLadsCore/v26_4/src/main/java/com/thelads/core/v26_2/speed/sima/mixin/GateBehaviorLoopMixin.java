package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.GateBehavior;
import net.minecraft.world.entity.ai.behavior.ShufflingList;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Grouped behaviours loop over their members instead of building two streams per group and tick. Shuffling stays the game's. */
@SpeedMixin(feature = "sim.brain", rivals = {"lithium"})
@Mixin(GateBehavior.class)
public abstract class GateBehaviorLoopMixin<E extends LivingEntity> {
    @Shadow
    @Final
    private Set<MemoryModuleType<?>> exitErasedMemories;

    @Shadow
    @Final
    private GateBehavior.RunningPolicy runningPolicy;

    @Shadow
    @Final
    private ShufflingList<BehaviorControl<? super E>> behaviors;

    @Shadow
    private Behavior.Status status;

    @Shadow
    public abstract void doStop(ServerLevel level, E body, long timestamp);

    /** The members in their current order, or null if the game has to do it. */
    @Unique
    @SuppressWarnings("unchecked")
    private List<ShufflingList.WeightedEntry<BehaviorControl<? super E>>> lads$speed$sima$members() {
        return SpeedFeature.SIM_BRAIN.on() && (Object) this.behaviors instanceof ShufflingListAccessor<?> list
                ? ((ShufflingListAccessor<BehaviorControl<? super E>>) list).lads$speed$sima$entries() : null;
    }

    // Here the memories were checked, the status set and the order drawn.
    @Inject(method = "tryStart", cancellable = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/behavior/ShufflingList;stream()Ljava/util/stream/Stream;"))
    private void lads$speed$sima$startMembers(ServerLevel level, E body, long timestamp, CallbackInfoReturnable<Boolean> cir) {
        boolean one = this.runningPolicy == GateBehavior.RunningPolicy.RUN_ONE;
        if (!one && this.runningPolicy != GateBehavior.RunningPolicy.TRY_ALL) {
            return;
        }
        List<ShufflingList.WeightedEntry<BehaviorControl<? super E>>> members = this.lads$speed$sima$members();
        if (members == null) {
            return;
        }
        cir.setReturnValue(true);
        for (int i = 0; i < members.size(); i++) {
            BehaviorControl<? super E> member = members.get(i).getData();
            if (member.getStatus() == Behavior.Status.STOPPED && member.tryStart(level, body, timestamp) && one) {
                return;
            }
        }
    }

    @Inject(method = "tickOrStop", at = @At("HEAD"), cancellable = true)
    private void lads$speed$sima$tickMembers(ServerLevel level, E body, long timestamp, CallbackInfo ci) {
        List<ShufflingList.WeightedEntry<BehaviorControl<? super E>>> members = this.lads$speed$sima$members();
        if (members == null) {
            return;
        }
        ci.cancel();
        for (int i = 0; i < members.size(); i++) {
            BehaviorControl<? super E> member = members.get(i).getData();
            if (member.getStatus() == Behavior.Status.RUNNING) {
                member.tickOrStop(level, body, timestamp);
            }
        }
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).getData().getStatus() == Behavior.Status.RUNNING) {
                return;
            }
        }
        this.doStop(level, body, timestamp);
    }

    @Inject(method = "doStop", at = @At("HEAD"), cancellable = true)
    private void lads$speed$sima$stopMembers(ServerLevel level, E body, long timestamp, CallbackInfo ci) {
        List<ShufflingList.WeightedEntry<BehaviorControl<? super E>>> members = this.lads$speed$sima$members();
        if (members == null) {
            return;
        }
        ci.cancel();
        this.status = Behavior.Status.STOPPED;
        for (int i = 0; i < members.size(); i++) {
            BehaviorControl<? super E> member = members.get(i).getData();
            if (member.getStatus() == Behavior.Status.RUNNING) {
                member.doStop(level, body, timestamp);
            }
        }
        Brain<?> brain = body.getBrain();
        for (MemoryModuleType<?> memory : this.exitErasedMemories) {
            brain.eraseMemory(memory);
        }
    }
}
