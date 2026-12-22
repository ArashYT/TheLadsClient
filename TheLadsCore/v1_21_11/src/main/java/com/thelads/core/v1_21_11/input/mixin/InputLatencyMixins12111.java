package com.thelads.core.v1_21_11.input.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.thelads.core.v1_21_11.input.InputLatency12111;
import com.thelads.core.v1_21_11.input.LowLatencyDebugEntry12111;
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
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** InputLatency12111's hooks, and the Low Latency module's debug screen entry. */
public final class InputLatencyMixins12111 {
    private InputLatencyMixins12111() {}

    /**
     * 1.21.11's flipFrame polls, swaps the buffers, then polls again: the pacing wait sits before that second poll, so the frame's
     * input is read after it, and the fence before the swap belongs to the frame.
     */
    @Mixin(RenderSystem.class)
    public static class Flip {
        @Inject(method = "flipFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;pollEvents()V", ordinal = 1), require = 0)
        private static void lads$frameStart(CallbackInfo ci) {
            InputLatency12111.frameStart();
        }

        @Inject(method = "flipFrame", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V", remap = false), require = 0)
        private static void lads$beforeSubmit(CallbackInfo ci) {
            InputLatency12111.beforeSubmit();
        }

        @Inject(method = "flipFrame", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V", remap = false,
            shift = At.Shift.AFTER), require = 0)
        private static void lads$afterPresent(CallbackInfo ci) {
            InputLatency12111.afterPresent();
        }
    }

    /** Registers the Low Latency debug section and shows it in every F3 profile (the entry itself is empty while the overlay option is off). */
    @Mixin(DebugScreenEntries.class)
    public abstract static class DebugEntries {
        @Shadow @Final @Mutable public static Map<DebugScreenProfile, Map<Identifier, DebugScreenEntryStatus>> PROFILES;

        @Shadow
        private static Identifier register(final Identifier identifier, final DebugScreenEntry entry) {
            return null;
        }

        @Inject(method = "<clinit>", at = @At("RETURN"), require = 0)
        private static void lads$lowLatencyEntry(final CallbackInfo ci) {
            final Identifier id = register(LowLatencyDebugEntry12111.ENTRY_ID, new LowLatencyDebugEntry12111());
            final Map<DebugScreenProfile, Map<Identifier, DebugScreenEntryStatus>> profiles = new HashMap<>();
            for (Map.Entry<DebugScreenProfile, Map<Identifier, DebugScreenEntryStatus>> entry : PROFILES.entrySet()) {
                final Map<Identifier, DebugScreenEntryStatus> entries = new HashMap<>(entry.getValue());
                entries.put(id, DebugScreenEntryStatus.IN_OVERLAY);
                profiles.put(entry.getKey(), entries);
            }
            PROFILES = profiles;
        }
    }
}
