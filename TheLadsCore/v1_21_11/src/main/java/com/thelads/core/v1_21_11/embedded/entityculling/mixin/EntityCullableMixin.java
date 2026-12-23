package com.thelads.core.v1_21_11.embedded.entityculling.mixin;

import com.thelads.core.v1_21_11.embedded.entityculling.Cullable;
import com.thelads.core.v1_21_11.embedded.entityculling.ExemptCache;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Entity.class)
public abstract class EntityCullableMixin implements Cullable, ExemptCache {
    @Unique private volatile int lads$hiddenVersion;
    @Unique private volatile long lads$checkedAt;
    @Unique private volatile long lads$seenAt;
    @Unique private volatile boolean lads$tracked;
    // Render-thread-only exempt cache (never read by the worker thread).
    @Unique private int lads$exemptState = -1;
    @Unique private int lads$exemptTick;
    @Unique private long lads$exemptAt;

    @Override public int lads$hiddenVersion() { return lads$hiddenVersion; }
    @Override public long lads$checkedAt() { return lads$checkedAt; }

    @Override
    public void lads$cullResult(int hiddenVersion, long checkedAt) {
        lads$checkedAt = checkedAt;
        lads$hiddenVersion = hiddenVersion;
    }

    @Override public long lads$seenAt() { return lads$seenAt; }
    @Override public void lads$seen(long now) { lads$seenAt = now; }
    @Override public boolean lads$tracked() { return lads$tracked; }
    @Override public void lads$tracked(boolean tracked) { lads$tracked = tracked; }

    @Override public int lads$exemptState() { return lads$exemptState; }
    @Override public int lads$exemptTick() { return lads$exemptTick; }
    @Override public long lads$exemptAt() { return lads$exemptAt; }

    @Override
    public void lads$setExempt(int state, int tick, long now) {
        lads$exemptState = state;
        lads$exemptTick = tick;
        lads$exemptAt = now;
    }
}
