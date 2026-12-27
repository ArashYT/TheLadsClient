package com.thelads.core.v1_21_1.compat;

import com.thelads.core.config.PackProfile;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Sunflower MC: Animated Hearts drops to plain sprites (no fire, shine or drops) as soon as any mod touches the heart HUD, and
 * Farmer's Delight does for its comfort overlay, so the pack switches that check off.
 */
public final class AnimatedHeartsPack121 implements ClientModInitializer {
    @Override public void onInitializeClient() {
        if (!PackProfile.active() || !FabricLoader.getInstance().isModLoaded("animatedhearts")) return;
        try {
            var seen = Class.forName("com.animatedhearts.compat.hearts.ExternalHeartHudCompat").getDeclaredField("nativeHeartsPresent");
            seen.setAccessible(true);
            seen.set(null, Boolean.FALSE); // "already looked, found none": it never scans
        } catch (ReflectiveOperationException e) {
            System.out.println("[Lads] skipped: Animated Hearts keeps its plain-sprite mode (" + e + ")");
        }
    }
}
