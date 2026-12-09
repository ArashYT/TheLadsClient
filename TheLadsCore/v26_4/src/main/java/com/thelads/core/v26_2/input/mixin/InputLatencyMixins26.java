package com.thelads.core.v26_2.input.mixin;

import com.mojang.blaze3d.platform.SDLEventHandler;
import com.mojang.blaze3d.systems.RenderSystem;
import com.thelads.core.v26_2.input.InputLatency26;
import com.thelads.core.v26_2.input.LowLatencyDebugEntry26;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** InputLatency26's hooks, and the Low Latency module's debug screen entry. */
public final class InputLatencyMixins26 {
    private InputLatencyMixins26() {}

    @Mixin(RenderSystem.class)
    public static class Poll {
        @Inject(method = "pollEvents", at = @At("HEAD"), require = 0)
        private static void lads$frameStart(SDLEventHandler handler, CallbackInfo ci) {
            InputLatency26.frameStart();
        }
    }

    @Mixin(Minecraft.class)
    public static class Submit {
        @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;submit()V"), require = 0)
        private void lads$beforeSubmit(boolean advanceGameTime, CallbackInfo ci) {
            InputLatency26.beforeSubmit();
        }

        @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuSurface;present()V", shift = At.Shift.AFTER), require = 0)
        private void lads$afterPresent(boolean advanceGameTime, CallbackInfo ci) {
            InputLatency26.afterPresent();
        }
    }

    /** Registers the Low Latency debug section and shows it in every F3 profile (the entry itself is empty while the overlay option is off). */
    @Mixin(DebugScreenEntries.class)
    public abstract static class DebugEntries {
        @Shadow @Final @Mutable public static Map<DebugScreenProfile, Map<net.minecraft.resources.ResourceKey<DebugScreenEntry>, DebugScreenEntryStatus>> PROFILES;

        @Inject(method = "bootstrap", at = @At("TAIL"), require = 1)
        private static void lads$registerEntries(final net.minecraft.core.WritableRegistry<DebugScreenEntry> registry, final CallbackInfo ci) {
            net.minecraft.core.Registry.register(registry, LowLatencyDebugEntry26.ENTRY_KEY, new LowLatencyDebugEntry26());
            net.minecraft.core.Registry.register(registry, com.thelads.core.v26_2.feature.food.NativeFood.FOOD_DEBUG_KEY, com.thelads.core.v26_2.feature.food.NativeFood.debugEntry());
        }

        @Inject(method = "<clinit>", at = @At("RETURN"), require = 0)
        private static void lads$lowLatencyEntry(final CallbackInfo ci) {
            final Map<DebugScreenProfile, Map<net.minecraft.resources.ResourceKey<DebugScreenEntry>, DebugScreenEntryStatus>> profiles = new HashMap<>();
            for (Map.Entry<DebugScreenProfile, Map<net.minecraft.resources.ResourceKey<DebugScreenEntry>, DebugScreenEntryStatus>> entry : PROFILES.entrySet()) {
                final Map<net.minecraft.resources.ResourceKey<DebugScreenEntry>, DebugScreenEntryStatus> entries = new HashMap<>(entry.getValue());
                entries.put(LowLatencyDebugEntry26.ENTRY_KEY, DebugScreenEntryStatus.IN_OVERLAY);
                profiles.put(entry.getKey(), entries);
            }
            PROFILES = profiles;
        }
    }
}
