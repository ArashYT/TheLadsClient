package com.thelads.core.v1_21_1.game;

import com.thelads.core.client.DamageTilt;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.modules.OldAnimationsModule;
import com.thelads.core.modules.ToggleSprintModule;
import com.thelads.core.v1_21_1.compat.ModPresence121;
import com.thelads.core.v1_21_1.game.anim.NativeOldAnimations121;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gameplay, animation and world-render modules of the 1.21.1 adapter (the 26.3 modules ported): the one place the client
 * entrypoint calls. Mixins live in theladscore.v1_21_1.game.mixins.json.
 */
public final class Gameplay121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore-1.21.1");
    private static boolean qa;
    /** QA: the direction and strength the last hurt-camera tilt used (DamageTiltMixin). */
    public static volatile float lastTiltYaw, lastTiltStrength = 1;

    private Gameplay121() {}

    /** Called once from the client entrypoint, after the shared module list was registered. */
    public static void register() {
        qa = Boolean.getBoolean("thelads.verifyAutoWorld") || System.getProperty("thelads.qaScript") != null;
        // Modules this lane implements natively. The entrypoint's shared list registered a few of them as built in before they worked.
        ModuleSupport.registerBuiltIn(ToggleSprintModule.NAME, "Fullbright", "LegacySwing", DamageTilt.MODULE, NativeVerticalBob121.MODULE,
            OldAnimationsModule.NAME, "BetterResolution", "ResourcePacks", com.thelads.core.client.KeepUiOpen.MODULE_NAME);
        if (zoomOwnedByMod()) ModuleSupport.registerExternal("Zoom", "Just Zoom", "justzoom", true);
        else ModuleSupport.registerBuiltIn("Zoom");
        if (ModPresence121.loaded("distanthorizons") && !qaFlag("allow-dh"))
            ModuleSupport.registerBuiltInLimited("BetterResolution", "It stays off while Distant Horizons is installed (both draw the world into its own target).");
        NativeCustomFov121.register();
        PvpView121.register(); // Freelook, ViewModel, Time/Weather Changer, Fog Customizer
        GoodMcAttackSpeedReset121.register();
        com.thelads.core.v1_21_1.game.cheats.Cheats121.register();
        ClientTickEvents.END_CLIENT_TICK.register(Gameplay121::tick);
        com.thelads.core.v1_21_1.game.qa.GameProbe121.register();
        com.thelads.core.v1_21_1.game.skin.SkinLayers121.register();
        com.thelads.core.v1_21_1.game.nea.Nea121.register();
        com.thelads.core.v1_21_1.game.misc.Misc121.register();
        com.thelads.core.v1_21_1.game.survival.NativeSurvivalTweaks121.register();
        com.thelads.core.v1_21_1.game.survival.NativeStackRefill121.register();
        com.thelads.core.v1_21_1.game.pvp.PvpVisuals121.register();
        LOGGER.info("Lads gameplay modules for 1.21.1 registered (loader: {})",
            ModPresence121.forge() ? "Forge through Connector" : "Fabric");
    }

    private static void tick(Minecraft mc) {
        NativeVerticalBob121.tick();
        NativeOldAnimations121.tick(mc.player);
    }

    /** QA runs drive input themselves in windows that are never focused. */
    public static boolean qaActive() {
        return qa && gameFolderIsQa();
    }

    private static Boolean folderIsQa; // the game folder never changes: toRealPath once, not every frame (RenderScale121 asks per frame)

    private static boolean gameFolderIsQa() {
        Boolean cached = folderIsQa;
        if (cached == null) folderIsQa = cached = gameFolderIsQa0();
        return cached;
    }

    private static boolean gameFolderIsQa0() {
        try {
            String dir = FabricLoader.getInstance().getGameDir().toRealPath().toString().replace('\\', '/').toLowerCase(Locale.ROOT);
            return dir.contains("/artifacts/verification/");
        } catch (Exception e) {
            return false;
        }
    }

    /** QA only: a flag file {@code <game folder>/lads-qa/<name>} that switches a behaviour for one test run. */
    public static boolean qaFlag(String name) {
        try {
            return qaActive() && java.nio.file.Files.exists(FabricLoader.getInstance().getGameDir().resolve("lads-qa").resolve(name));
        } catch (Exception e) {
            return false;
        }
    }

    /** Another Zoom mod (JustZoom) is installed: Lads Zoom leaves the key, FOV and scroll to it. */
    public static boolean zoomOwnedByMod() {
        return ModPresence121.loaded("justzoom");
    }
}
