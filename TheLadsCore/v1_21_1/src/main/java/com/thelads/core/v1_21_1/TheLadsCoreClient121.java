package com.thelads.core.v1_21_1;

import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.client.social.SocialBridge;
import com.thelads.core.client.social.SocialState;
import com.thelads.core.client.social.ui.SocialToasts;
import com.thelads.core.config.ConfigManager;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.v1_21_1.adapter.VanillaGameBridge121;
import com.thelads.core.v1_21_1.feature.NativeDiscordPresence121;
import com.thelads.core.v1_21_1.feature.NativeFeatures121;
import com.thelads.core.v1_21_1.feature.NativeKeyBindings121;
import com.thelads.core.v1_21_1.feature.NativeKillBanner121;
import com.thelads.core.v1_21_1.feature.QaProbe121;
import com.thelads.core.v1_21_1.gui.ExternalModSettings121;
import com.thelads.core.v1_21_1.social.SocialBridge121;
import com.thelads.core.v1_21_1.social.SocialHudToast121;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TheLadsCoreClient121 implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore-1.21.1");

    @Override
    public void onInitializeClient() {
        LOGGER.info("Initializing TheLadsCore for Minecraft 1.21.1...");
        LadsGameBridge.set(new VanillaGameBridge121());
        SocialBridge.set(new SocialBridge121());
        com.thelads.core.security.AntiInjectDetector.init();
        com.thelads.core.client.hud.ServerHudElement.registerModules();
        com.thelads.core.modules.ExtraModules.registerAll(com.thelads.core.config.ModuleManager.getInstance()); // 1.14.4 optimizer modules, before the config loads
        com.thelads.core.config.ModuleSupport.registerBuiltIn("Pearl Optimizer", "Sword Optimizer", "Low Latency", "Input Optimizer", "Audio Engine");
        ConfigManager.load();
        com.thelads.core.client.util.LogPruner.pruneIfEnabled(new java.io.File("logs"));
        NativeKeyBindings121.init();
        NativeFeatures121.initialize();
        com.thelads.core.v1_21_1.render.Render121.init();
        QaProbe121.register(); // QA only: inert unless the Verification harness sets -Dthelads.verifyAutoWorld / -Dthelads.qaScript
        com.thelads.core.v1_21_1.feature.NativeAutohide121.registerQaBarScreens(); // QA only: the QA progress bar on the screens outside a world
        com.thelads.core.v1_21_1.feature.Probe193Packs121.register();
        com.thelads.core.v1_21_1.feature.SoundBreakProbe121.register(); // QA only: LADS_QA_SOUNDBREAK=1
        com.thelads.core.v1_21_1.cosmetics.anim.EmoteAnim121.register(); // emotes: key, wheel, stop rules (poses: emotes mixins); QA LADS_QA_EMOTE=1
        com.thelads.core.v1_21_1.feature.ParityProbe121.register(); // QA only: LADS_QA_PARITY=1 (SurvivalTweaks, StackRefill)
        com.thelads.core.v1_21_1.input.InputLatency121.init();
        com.thelads.core.v1_21_1.input.InputProbe121.register();

        ExternalModSettings121.register();
        com.thelads.core.v1_21_1.gui.ResourcifyBackStack121.register(); // leak fix: Mod Menu's config probe left every Mods screen on Resourcify's back stack
        com.thelads.core.v1_21_1.perf.AdvancementCleanup121.register(); // leak fix: fake players' advancement triggers kept every closed world
        com.thelads.core.v1_21_1.gui.ShaderToggleScreen121.register(); // Iris only while shaders are on (the launcher suspends it)
        com.thelads.core.v1_21_1.feature.ebe.BakedBlockEntities121.init();

        com.thelads.core.v1_21_1.feature.Menus121.register();
        com.thelads.core.v1_21_1.feature.fastquit.FastQuitProbe121.initialize();

        ModuleSupport.registerBuiltIn("Threads");
        ModuleSupport.registerBuiltIn(com.thelads.core.client.hud.ActionBar.MODULE); // OverlayGuiMixin, ActionBarHudElement
        ModuleSupport.registerBuiltInRestart("Jasione");
        ModuleSupport.registerBuiltIn(
            // HUD Modules
            "FPS", "Coordinates", "PingHUD", "Memory", "Speed",
            "Day", "Time", "XP", "Potion Effects", "Zoom", com.thelads.core.modules.ToggleSprintModule.NAME,
            "Fullbright", "TitleScreen", "CPS", "Keystrokes",
            "Biome", "ArmorHUD", "Direction", "Health", "Hunger", "Scoreboard", "TexturePacks",
            "Autohide", "BossBar", "LegacySwing", "DiscordRPC", SocialState.MODULE,
            "Clock", "Stopwatch", "ItemCounter", "ReachDisplay", "ServerAddress", "PortalCoordinates",
            "Voice Chat", "Voice Chat Group",
            // Gameplay & Visuals
            "Chat", "Crosshair Tweaks", "DynamicLights",
            "Custom FOV", "Paperdoll", "KillBanner", com.thelads.core.modules.ComboSoundsModule.NAME, com.thelads.core.client.DamageTilt.MODULE, "VerticalBobbing",
            com.thelads.core.modules.OldAnimationsModule.NAME, "Item Physics", "Nametags",
            "BetterScreenshots", "AutoReconnect", "IgnorePacketErrors", "SmoothHotbar",
            "BorderlessFullscreen", "DisableNarrator", "Raised", "FarBlockEntities",
            "SignalLoss", "Flashback Settings", "ShulkerBoxUtils",
            "TabList", "EnhancedTooltips", "EnhancedToolbars", "PingView",
            "Performance", "Exordium", "BetterResolution",
            "ScalableLux", "ModernAdvancements", "Resourcify", "Minimap",
            // In-pack modular enhancements
            "DynamicFPS", "SkinLayers", "NotEnoughAnimations", "BetterF3", "BetterStats",
            "Clumps", "AppleSkin", "Jade", "MouseTweaks",
            "ConfirmDisconnect", "NumericalEnchantments", "LogPruner", "DropConfirmation", "ScrollTweaks", "AutoPerspective", "AutoBackup"
        );
        // HudManager's parity widgets and Inventory HUD; Nick Hider through LocalSkinMixin (skins) and Nicknames (names).
        ModuleSupport.registerBuiltIn(com.thelads.core.client.hud.HudManager.PARITY_HUDS);
        ModuleSupport.registerBuiltIn(com.thelads.core.modules.NickHiderModule.NAME);
        ModuleSupport.registerUnavailable(com.thelads.core.modules.ContainerQoLModule.NAME, "Only for Minecraft 1.8.9, as PolyPatcher's "
            + "click outside to close; it is not hooked into this version's container screens.");

        com.thelads.core.v1_21_1.game.Gameplay121.register();
        com.thelads.core.v1_21_1.perf.Performance121.register();
        com.thelads.core.v1_21_1.hud.Hud121.register();
        com.thelads.core.v1_21_1.feature.Hypixel121.register();
        com.thelads.core.v1_21_1.feature.P2PQa121.register(); // QA only: inert without LADS_VERIFY_P2P
        com.thelads.core.v1_21_1.feature.ParticleCore121.register();
        com.thelads.core.v1_21_1.world.World121.register(); // Wavy Capes, TNT Timer
        com.thelads.core.v1_21_1.pvp.PvpVisuals121.register(); // Color Saturation, Motion/Menu Blur, Hide Foliage, Clear Glass
        com.thelads.core.v1_21_1.hudextras.HudExtras121.register(); // HUD widgets and vanilla HUD tweaks (parity 1.9.19)
        com.thelads.core.v1_21_1.utility.Utility121.register(); // Survival Guards, Breeding Timer, Ender Chest Peek, pack profiles, server drag
        com.thelads.core.v1_21_1.qol.Qol121.register(); // Scrollable Tooltips, Crash Catcher, Quick Reconnect, Keep Cursor, Sound Volumes, GUI Scale, Chunk Borders
        com.thelads.core.v1_21_1.net.LadsApiTransport121.init();
        com.thelads.core.v1_21_1.ladsapi.minigame.world.MinigameWorld121.register(); // minigame API: camera, fx, waypoints, telegraphs, ghosts
        com.thelads.core.v1_21_1.ladsapi.ui.LadsApiUi121.register(); // minigame API: input, lock, hud, audio, run, dialogs, profiles

        SocialHudToast121.register();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SocialBridge121.resetLoopbackState());
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.BEFORE_INIT.register((client, screen, width, height) -> {
            // A failed or cancelled server transfer leaves the old server's packs loaded: vanilla keeps them for the next server.
            if (client.level != null || client.getConnection() != null) return;
            if (screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen
                    || screen instanceof net.minecraft.client.gui.screens.TitleScreen
                    || screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen) {
                LadsGameBridge.get().clearServerResourcePacks();
            }
        });

        com.thelads.core.v1_21_1.compat.PackModGate.register();
        com.thelads.core.perf.MemoryGuard.registerDefaults();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            com.thelads.core.perf.MemoryGuard.tick(client.level);
            com.thelads.core.client.bridge.LadsGameBridge.get().tickClient();
            while (NativeKeyBindings121.FRIENDS.consumeClick()) {
                if (client.screen == null) {
                    SocialBridge.get().openFriendsScreen();
                }
            }
            while (NativeKeyBindings121.TOAST_ACCEPT.consumeClick()) {
                SocialToasts.acceptNewest();
            }
            while (NativeKeyBindings121.TOAST_DENY.consumeClick()) {
                SocialToasts.denyNewest();
            }
            com.thelads.core.client.Nicknames.tick();
            NativeFeatures121.tick();
            com.thelads.core.v1_21_1.feature.WindowTitle121.refresh(client);
            NativeDiscordPresence121.tick();
            com.thelads.core.client.cosmetics.net.CosmeticsLink.tick();
            SocialState.tick();
            NativeKillBanner121.tick();
            com.thelads.core.mods.CoreCatalogExporter.exportIfChanged();
        });

        LOGGER.info("TheLadsCore 1.21.1 initialized successfully.");
    }
}
