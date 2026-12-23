package com.thelads.core.config;

import java.util.ArrayList;
import java.util.List;

public class Module {
    public enum Category { ALL, NEW, HUD, SERVER, MECHANIC, HYPIXEL }
    
    private final String name;
    private final String description;
    private volatile boolean enabled;
    /** Packed (epoch << 1) | bit; epoch == 0 means invalidated. */
    private volatile long enabledCache;
    /** Packed (epoch << 1) | bit; epoch == 0 means invalidated. */
    private volatile long blockedCache;
    private boolean favorite;
    private long lastModified;
    private long lastOpenedTime;
    private final List<Option> options = new ArrayList<>();
    /** getOption runs per HUD element, chat line and tile entity every frame: a hash lookup, rebuilt when options were added. */
    private volatile java.util.Map<String, Option> byName; // read from render/tick/worker threads; volatile publishes the built map
    private int indexed = -1;
    private Category category = Category.ALL;
    /** Set by {@link #alwaysOn()}: setEnabled can no longer switch it off (config, profile, reset and keybind all go through setEnabled). */
    private boolean alwaysOn;
    /** Left out by the {@link PackProfile}: stays off whatever a config, profile, keybind or server says. */
    private boolean locked;

    public Module(String name, String description) {
        this.name = name;
        this.description = description;
        this.enabled = false;
    }

    public Category getCategory() { return category; }
    public void setCategory(Category category) { this.category = category; }

    /** Adds a customizable option and returns it (for keeping a reference). */
    public <T extends Option> T addOption(T option) {
        option.moduleName = name;
        option.invalidateCache();
        options.add(option);
        return option;
    }

    public List<Option> getOptions() {
        return options;
    }

    public Option getOption(String name) {
        java.util.Map<String, Option> map = byName;
        if (map == null || indexed != options.size()) {
            map = new java.util.HashMap<>();
            for (Option o : options) map.putIfAbsent(o.getName(), o); // the first of equal names, as a scan finds it
            indexed = options.size();
            byName = map;
        }
        return map.get(name);
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isBlockedByServer() {
        long epoch = com.thelads.core.client.HypixelSafetyManager.currentEpoch();
        long c = blockedCache;
        if ((c >>> 1) == epoch) {
            return (c & 1L) != 0;
        }
        boolean result = com.thelads.core.client.HypixelSafetyManager.isDisallowed(this.name);
        if (com.thelads.core.client.HypixelSafetyManager.currentEpoch() == epoch) {
            blockedCache = (epoch << 1) | (result ? 1L : 0L);
        }
        return result;
    }

    public boolean isEnabled() {
        long epoch = com.thelads.core.client.HypixelSafetyManager.currentEpoch();
        long c = enabledCache;
        if ((c >>> 1) == epoch) {
            return (c & 1L) != 0;
        }
        boolean own = this.enabled;
        boolean result = computeEnabled(own);
        if (this.enabled == own && com.thelads.core.client.HypixelSafetyManager.currentEpoch() == epoch) {
            enabledCache = (epoch << 1) | (result ? 1L : 0L);
        }
        return result;
    }

    private boolean computeEnabled(boolean own) {
        if (locked || isBlockedByServer()) {
            return false;
        }
        com.thelads.core.client.ladsapi.ServerPolicy policy = com.thelads.core.client.ladsapi.ServerPolicy.active();
        if (policy != null) {
            com.thelads.core.client.ladsapi.ModuleState state = policy.module(this.name);
            if (state == com.thelads.core.client.ladsapi.ModuleState.ON && !policy.refusesChanges()) {
                return true;
            }
        }
        return own;
    }

    /** The player's own on/off, whatever the server rules say right now: what configs save. */
    public boolean isEnabledSetting() {
        return enabled;
    }

    /** Makes this module permanently on and switches it on. Server rules (isBlockedByServer, LadsAPI) still turn it off in isEnabled(). */
    public <T extends Module> T alwaysOn() {
        alwaysOn = true;
        setEnabled(true);
        @SuppressWarnings("unchecked") T self = (T) this;
        return self;
    }

    /** Switches the module off for good, without running its hooks: it has never been on in this game. */
    void lock() {
        locked = true;
        enabled = false;
        enabledCache = 0L;
    }

    public boolean isAlwaysOn() {
        return alwaysOn;
    }

    public void setEnabled(boolean enabled) {
        if (alwaysOn) enabled = true;
        if (locked) enabled = false;
        if (this.enabled != enabled) {
            this.enabled = enabled;
            this.enabledCache = 0L;
            this.lastModified = System.currentTimeMillis();
            if (enabled) {
                onEnable();
            } else {
                onDisable();
            }
        }
    }

    public void onEnable() {
    }

    public void onDisable() {
    }

    public void toggle() {
        setEnabled(!this.enabled);
    }

    public boolean isFavorite() {
        return favorite;
    }

    public void setFavorite(boolean favorite) {
        this.favorite = favorite;
    }

    public long getLastModified() {
        return lastModified;
    }

    public void setLastModified(long lastModified) {
        this.lastModified = lastModified;
    }

    public long getLastOpenedTime() {
        return lastOpenedTime;
    }

    public void setLastOpenedTime(long lastOpenedTime) {
        this.lastOpenedTime = lastOpenedTime;
    }

    /** Mark this module as just changed (for "last modified" sorting). */
    public void touch() {
        this.lastModified = System.currentTimeMillis();
    }
}
