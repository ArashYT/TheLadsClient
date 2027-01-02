package com.thelads.core.modules;

import com.google.gson.JsonElement;
import com.thelads.core.config.BoolOption;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.config.Option;
import com.thelads.core.perf.AntimatterGuard;
import com.thelads.core.perf.ChatAsync;
import com.thelads.core.perf.ChunkPriority;
import com.thelads.core.perf.FlushBatching;
import com.thelads.core.perf.FontWidthCache;
import com.thelads.core.perf.MemoryGuard;
import com.thelads.core.perf.Perf189Settings;
import com.thelads.core.perf.speed.Speed;
import java.util.Set;
import java.util.function.Consumer;

public class PerformanceManagerModule extends Module {
    public static final String NAME = "Performance";
    public static final String TEXT_WIDTH_CACHING = "Global Text Width Caching", PARALLAX_FIX = "Camera Parallax Fix (1.8.9)",
        ASYNC_CHAT = "Async Chat", CHUNK_PRIORITY = "Smart Chunk Priority", SPEED = Speed.OPTION;
    /** Options only some game versions act on; "Reduce Background FPS" has no effect anywhere (DynamicFPS does that job). */
    private static final Set<String> VERSION_BOUND = Set.of("Reduce Background FPS", TEXT_WIDTH_CACHING, PARALLAX_FIX, ASYNC_CHAT, CHUNK_PRIORITY);
    private static volatile Set<String> supported = Set.of();

    /** Lads' own tweaks, always on with their settings page; {@code options} are the version-bound options this game version acts on. */
    public static void register(String... options) {
        supported = Set.of(options);
        ModuleSupport.registerSettingsOnly(NAME);
    }

    /** Options that do nothing on this game version are not shown. */
    public boolean hidden(Option option) {
        return VERSION_BOUND.contains(option.getName()) && !supported.contains(option.getName()) || Speed.hidden(option, supported.contains(SPEED));
    }

    /** A BoolOption whose value is mirrored into a static flag on every change and load. */
    private static final class Mirrored extends BoolOption {
        private final Consumer<Boolean> sink;

        Mirrored(String name, boolean def, Consumer<Boolean> sink) {
            super(name, def);
            this.sink = sink;
            sink.accept(def);
        }

        @Override public void set(boolean value) { super.set(value); sink.accept(get()); }
        @Override public void toggle() { super.toggle(); sink.accept(get()); }
        @Override public void reset() { super.reset(); sink.accept(get()); }
        @Override public void load(JsonElement element) { super.load(element); sink.accept(get()); }
    }

    public PerformanceManagerModule() {
        super(NAME, "Tweak memory allocation, GC pacing, and rendering hints.");
        addOption(new Mirrored("Aggressive Memory Cleaner", false, v -> MemoryGuard.aggressiveCleaner = v));
        addOption(new Mirrored("Memory Guard", true, v -> MemoryGuard.enabled = v));
        addOption(new Mirrored("Packet Flush Batching", true, v -> FlushBatching.enabled = v));
        if (AntimatterGuard.modPresent()) addOption(new Mirrored(AntimatterGuard.OPTION, true, v -> AntimatterGuard.enabled = v));
        addOption(new BoolOption("Reduce Background FPS", true));
        addOption(new BoolOption(TEXT_WIDTH_CACHING, true) {
            @Override
            public void set(boolean value) {
                super.set(value);
                FontWidthCache.enabled = value;
            }

            @Override
            public void toggle() {
                super.toggle();
                FontWidthCache.enabled = get();
            }

            @Override
            public void reset() {
                super.reset();
                FontWidthCache.enabled = get();
            }

            @Override
            public void load(JsonElement element) {
                super.load(element);
                FontWidthCache.enabled = get();
            }
        });
        addOption(new BoolOption(PARALLAX_FIX, false) {
            @Override
            public void set(boolean value) {
                super.set(value);
                Perf189Settings.cameraParallaxFix = value;
            }

            @Override
            public void toggle() {
                super.toggle();
                Perf189Settings.cameraParallaxFix = get();
            }

            @Override
            public void reset() {
                super.reset();
                Perf189Settings.cameraParallaxFix = get();
            }

            @Override
            public void load(JsonElement element) {
                super.load(element);
                Perf189Settings.cameraParallaxFix = get();
            }
        });
        addOption(new BoolOption(ASYNC_CHAT, true) {
            @Override
            public void set(boolean value) {
                super.set(value);
                ChatAsync.enabled = value;
            }

            @Override
            public void toggle() {
                super.toggle();
                ChatAsync.enabled = get();
            }

            @Override
            public void reset() {
                super.reset();
                ChatAsync.enabled = get();
            }

            @Override
            public void load(JsonElement element) {
                super.load(element);
                ChatAsync.enabled = get();
            }
        });
        addOption(new BoolOption(CHUNK_PRIORITY, true) {
            @Override
            public void set(boolean value) {
                super.set(value);
                ChunkPriority.enabled = value;
            }

            @Override
            public void toggle() {
                super.toggle();
                ChunkPriority.enabled = get();
            }

            @Override
            public void reset() {
                super.reset();
                ChunkPriority.enabled = get();
            }

            @Override
            public void load(JsonElement element) {
                super.load(element);
                ChunkPriority.enabled = get();
            }
        });
        for (Option option : Speed.options()) addOption(option);
    }
}
