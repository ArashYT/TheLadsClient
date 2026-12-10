package com.thelads.core.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class BoolOption extends Option {
    private volatile boolean value;
    private final boolean defaultValue;
    /** Packed (epoch << 1) | bit; epoch == 0 means invalidated. */
    private volatile long cached;

    public BoolOption(String name, boolean defaultValue) {
        super(name);
        this.value = defaultValue;
        this.defaultValue = defaultValue;
    }

    @Override
    void invalidateCache() {
        this.cached = 0L;
        if ("Server Control".equals(moduleName)) {
            com.thelads.core.client.ladsapi.ServerPolicy.bumpEpoch();
        }
    }

    @Override
    public void reset() {
        this.value = defaultValue;
        invalidateCache();
    }

    public boolean get() {
        long epoch = com.thelads.core.client.ladsapi.ServerPolicy.epoch();
        long c = cached;
        if ((c >>> 1) == epoch) {
            return (c & 1L) != 0;
        }
        boolean own = this.value;
        boolean result = com.thelads.core.client.ladsapi.ServerPolicy.applyBool(getModuleName(), getName(), own);
        if (this.value == own && com.thelads.core.client.ladsapi.ServerPolicy.epoch() == epoch) {
            cached = (epoch << 1) | (result ? 1L : 0L);
        }
        return result;
    }

    public void set(boolean value) {
        this.value = value;
        invalidateCache();
    }

    public void toggle() {
        this.value = !this.value;
        invalidateCache();
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public void load(JsonElement element) {
        try {
            value = element.getAsBoolean();
            invalidateCache();
        } catch (Exception ignored) {
        }
    }

    @Override
    public com.thelads.core.client.ladsapi.ServerControl serverControl() {
        return com.thelads.core.client.ladsapi.ServerControl.FULL;
    }

    /** The player's own value, never a server rule: the settings screen edits and config saves use this. */
    public final boolean getOwn() {
        return value;
    }
}
