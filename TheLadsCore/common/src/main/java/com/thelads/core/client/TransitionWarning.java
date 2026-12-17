package com.thelads.core.client;

/** Warn once per transition; recovery rearms it, cooldown prevents equip/unequip spam. */
public final class TransitionWarning {
    private boolean previous;
    private long nextAllowed = Long.MIN_VALUE;
    public boolean update(boolean condition, long nowMillis, long cooldownMillis) {
        boolean fire = condition && !previous && nowMillis >= nextAllowed;
        previous = condition;
        if (fire) nextAllowed = nowMillis + cooldownMillis;
        return fire;
    }
    public void reset() { previous = false; nextAllowed = Long.MIN_VALUE; }
}
