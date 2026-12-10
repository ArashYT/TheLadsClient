package com.thelads.core.v26_2.embedded.entityculling;

/** Render-thread-only short-TTL cache for {@link EntityCulling#exempt} stored on each Entity via {@code EntityCullableMixin}. */
public interface ExemptCache {
    int lads$exemptState();

    int lads$exemptTick();

    long lads$exemptAt();

    void lads$setExempt(int state, int tick, long now);
}
