package com.thelads.core.client;

/** Per-tick quota for decorative particles near the player (used by Particle Core). */
public final class ParticleBudget {
    private long tick = Long.MIN_VALUE;
    private int used;
    public boolean allow(long currentTick, double distanceSquared, double radius, int limit) {
        if (tick != currentTick) { tick = currentTick; used = 0; }
        if (distanceSquared > radius * radius) return false;
        return used++ < limit;
    }
    public void reset() { tick = Long.MIN_VALUE; used = 0; }
}
