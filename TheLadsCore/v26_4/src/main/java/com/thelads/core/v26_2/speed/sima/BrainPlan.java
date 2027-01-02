package com.thelads.core.v26_2.speed.sima;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.schedule.Activity;

/**
 * A mob brain's behaviours as plain arrays, in the order the brain's nested maps give them: priority, then activity,
 * then the order they were added. Never changes; a brain that gets or loses behaviours needs a new plan.
 */
public final class BrainPlan<E extends LivingEntity> {
    private static final int CHECK_EVERY = 4096;

    /** One entry per priority and activity. An activity can show up more than once. */
    public final Activity[] activities;
    /** The behaviours of each entry. */
    public final BehaviorControl<? super E>[][] behaviors;
    private int untilCheck = CHECK_EVERY;

    private BrainPlan(Activity[] activities, BehaviorControl<? super E>[][] behaviors) {
        this.activities = activities;
        this.behaviors = behaviors;
    }

    @SuppressWarnings("unchecked")
    public static <E extends LivingEntity> BrainPlan<E> of(
            Map<Integer, Map<Activity, Set<BehaviorControl<? super E>>>> byPriority) {
        List<Activity> activities = new ArrayList<>();
        List<BehaviorControl<? super E>[]> behaviors = new ArrayList<>();
        for (Map<Activity, Set<BehaviorControl<? super E>>> byActivity : byPriority.values()) {
            for (Map.Entry<Activity, Set<BehaviorControl<? super E>>> entry : byActivity.entrySet()) {
                activities.add(entry.getKey());
                behaviors.add((BehaviorControl<? super E>[]) entry.getValue().toArray(new BehaviorControl<?>[0]));
            }
        }
        return new BrainPlan<>(activities.toArray(new Activity[0]),
                (BehaviorControl<? super E>[][]) behaviors.toArray(new BehaviorControl<?>[0][]));
    }

    /** Now and then compares the plan with the maps. Throws if something changed them without telling. */
    public void check(Map<Integer, Map<Activity, Set<BehaviorControl<? super E>>>> byPriority) {
        if (--untilCheck > 0) {
            return;
        }
        untilCheck = CHECK_EVERY;
        BrainPlan<E> fresh = of(byPriority);
        if (!Arrays.equals(activities, fresh.activities)
                || !Arrays.deepEquals(behaviors, fresh.behaviors)) {
            throw new IllegalStateException("a brain's behaviours changed without its plan being told");
        }
    }
}
