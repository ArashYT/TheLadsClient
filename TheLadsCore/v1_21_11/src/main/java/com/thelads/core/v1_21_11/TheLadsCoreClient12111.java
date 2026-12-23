package com.thelads.core.v1_21_11;

import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.config.ConfigManager;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.v1_21_11.adapter.VanillaGameBridge12111;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TheLadsCoreClient12111 implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore-1.21.11");

    @Override
    public void onInitializeClient() {
        LOGGER.info("Initializing TheLadsCore for Minecraft 1.21.11...");
        LadsGameBridge.set(new VanillaGameBridge12111());
        com.thelads.core.client.social.SocialBridge.set(new com.thelads.core.v1_21_11.social.SocialBridge12111());
        com.thelads.core.v1_21_11.social.SocialBridge12111.registerToasts();
        com.thelads.core.v1_21_11.rentities.RentitiesRenderer.init();
        com.thelads.core.v1_21_11.social.HostPacks12111.init();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            com.thelads.core.v1_21_11.social.SocialBridge12111.onWorldDisconnect();
        });
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.BEFORE_INIT.register((client, screen, width, height) -> {
            // A failed or cancelled server transfer leaves the old server's packs loaded: vanilla keeps them for the next server.
            if (client.level != null || client.getConnection() != null) return;
            if (screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen
                    || screen instanceof net.minecraft.client.gui.screens.TitleScreen
                    || screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen) {
                LadsGameBridge.get().clearServerResourcePacks();
            }
        });
        net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(com.thelads.core.v1_21_11.feature.NativeKeyBindings.TOAST_ACCEPT);
        net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(com.thelads.core.v1_21_11.feature.NativeKeyBindings.TOAST_DENY);
        com.thelads.core.security.AntiInjectDetector.init();
        com.thelads.core.v1_21_11.feature.paperdoll.PlayerActions.initialize();
        com.thelads.core.client.hud.ServerHudElement.registerModules(); // minigame API server HUD + run timer modules, before the config loads
        com.thelads.core.modules.ExtraModules.registerAll(com.thelads.core.config.ModuleManager.getInstance()); // 1.14.4 optimizer modules, before the config loads
        com.thelads.core.config.ModuleSupport.registerBuiltIn("Mace Optimizer", "Pearl Optimizer", "Sword Optimizer", "Low Latency", "Input Optimizer", "Audio Engine");
        com.thelads.core.config.ModuleSupport.registerUnavailable("Rentities", "Not supported on Minecraft 1.21.11: entities draw the vanilla way.");
        ConfigManager.load();
        ModuleSupport.registerBuiltIn(com.thelads.core.client.ServerListDrag.NAME);
        java.util.concurrent.CompletableFuture.runAsync(() -> com.thelads.core.client.util.LogPruner.pruneIfEnabled(new java.io.File("logs")));
        com.thelads.core.v1_21_11.render.Render12111.init();
        com.thelads.core.v1_21_11.feature.LocalSkins.initialize();
        com.thelads.core.config.ModuleSupport.registerBuiltIn("Threads");
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("extensibleenums")) {
            ModuleSupport.registerUnavailable("Jasione", "Disabled while ExtensibleEnums is installed so runtime-extended enums stay valid.");
        } else {
            ModuleSupport.registerBuiltInRestart("Jasione");
        }
        // These HUD controls are consumed by HudManager through the required native HUD mixin.
        // Other modules remain unavailable until their native behavior and options are connected.
        ModuleSupport.registerBuiltIn("FPS", "Coordinates", "PingHUD", "Memory", "Speed",
            "Day", "Time", "XP", "Potion Effects", "Zoom", com.thelads.core.modules.ToggleSprintModule.NAME,
            "Fullbright", "TitleScreen", "CPS", "Keystrokes",
            "Biome", "ArmorHUD", "Direction", "Health", "Hunger", "Scoreboard", "TexturePacks",
            "ConfirmDisconnect", "NumericalEnchantments", "LogPruner", "DropConfirmation", "ScrollTweaks", "AutoPerspective", "AutoBackup");
        // HudManager's parity widgets and Inventory HUD; Nick Hider through LocalSkinMixin (skins) and Nicknames (names).
        ModuleSupport.registerBuiltIn(com.thelads.core.client.hud.HudManager.PARITY_HUDS);
        ModuleSupport.registerBuiltIn(com.thelads.core.modules.NickHiderModule.NAME);
        ModuleSupport.registerUnavailable(com.thelads.core.modules.ContainerQoLModule.NAME, "Only for Minecraft 1.8.9, as PolyPatcher's "
            + "click outside to close; it is not hooked into this version's container screens.");
        com.thelads.core.v1_21_11.gui.ExternalModSettings.register();
        com.thelads.core.v1_21_11.gui.ShaderToggleScreen12111.register();
        com.thelads.core.v1_21_11.feature.ShaderToggleQa12111.register(); // QA only: inert without LADS_QA_SHADERTOGGLE
        com.thelads.core.v1_21_11.feature.NativeAutohide.registerQaBarScreens(); // QA only: the QA progress bar on the screens outside a world
        com.thelads.core.v1_21_11.feature.NativeQualityOfLife.register();
        com.thelads.core.v1_21_11.feature.pvp.PvpVisuals12111.register();
        com.thelads.core.v1_21_11.pvp.PvpVisuals12111.register(); // Color Saturation, Motion/Menu Blur, Hide Foliage, Clear Glass
        com.thelads.core.v1_21_11.feature.ChatTweaks12111.register(); // parity-1023 chat lane: chat and inventory tweaks, their keys
        com.thelads.core.v1_21_11.feature.NativeParticleCore.register();
        com.thelads.core.v1_21_11.feature.NativeFeatures.initialize();
        com.thelads.core.v1_21_11.feature.PvpView12111.register(); // Freelook, ViewModel, Time/Weather Changer, Fog Customizer
        com.thelads.core.v1_21_11.hudextras.HudExtras12111.register(); // HUD widgets and vanilla HUD tweaks (parity 1.9.19)
        com.thelads.core.v1_21_11.utility.Utility12111.register(); // Survival Guards, Breeding Timer, Ender Chest Peek, pack profiles, server drag
        com.thelads.core.v1_21_11.qol.Qol12111.register(); // Scrollable Tooltips, Crash Catcher, Quick Reconnect, Keep Cursor, Sound Volumes, Chunk Borders
        com.thelads.core.v1_21_11.feature.NativeChatHeads.register();
        com.thelads.core.v1_21_11.feature.NativeBetterF3.register();
        com.thelads.core.v1_21_11.feature.NativeCustomFov.register();
        com.thelads.core.v1_21_11.feature.AddServerProbe.register();
        com.thelads.core.v1_21_11.feature.Probe193Packs12111.register();
        com.thelads.core.v1_21_11.feature.Renderer134Probe.register();
        com.thelads.core.v1_21_11.feature.Version134ReplayProbe.register();
        com.thelads.core.v1_21_11.feature.flashback.NativeFlashback.initialize();
        if (Boolean.getBoolean("thelads.verifyFlashback")) com.thelads.core.v1_21_11.feature.FlashbackExportProbe.register();
        com.thelads.core.v1_21_11.feature.NativeTooltips.initializeVerification();
        com.thelads.core.v1_21_11.feature.HudInfoCapture.register();
        com.thelads.core.v1_21_11.feature.food.NativeFood.initialize();
        com.thelads.core.v1_21_11.feature.paperdoll.PaperDoll12111.register();
        com.thelads.core.v1_21_11.feature.tabtweaks.NativeTabTweaks.initialize();
        com.thelads.core.v1_21_11.feature.NativeHypixel.initialize();
        com.thelads.core.v1_21_11.feature.NativeLadsApi.initialize();
        com.thelads.core.v1_21_11.feature.Spectate12111.register(); // a server's spectator mode: camera hold, HUD, next/previous keys
        com.thelads.core.v1_21_11.ladsapi.minigame.world.MinigameWorld12111.register(); // minigame API world half: camera, fx, waypoint, telegraph, ghost
        com.thelads.core.v1_21_11.ladsapi.ui.LadsApiUi12111.register(); // minigame API input/2D half: lock, actions, dialogs, audio, profile, input, rumble
        com.thelads.core.v1_21_11.feature.QaProbe12111.register();
        com.thelads.core.v1_21_11.feature.screenshots.ScreenshotViewer.register();
        com.thelads.core.v1_21_11.feature.clumps.NativeClumps.initialize();
        com.thelads.core.v1_21_11.feature.NativeItemPhysics.initialize();
        com.thelads.core.v1_21_11.world.World12111.register(); // Wavy Capes, TNT Timer
        com.thelads.core.v1_21_11.feature.NativeDynamicLights.initialize();
        com.thelads.core.v1_21_11.feature.async.AsyncTicking.initialize();
        com.thelads.core.v1_21_11.feature.GoodMcAttackSpeedReset.register();
        com.thelads.core.v1_21_11.feature.NativeCheats.register();
        com.thelads.core.v1_21_11.cosmetics.anim.EmoteAnim12111.register(); // emotes: key, wheel, stop rules (poses: emotes mixins)
        com.thelads.core.v1_21_11.cosmetics.anim.ShowcaseEmote12111.register(); // LADS_SHOWCASE_EMOTE only: the recorded emote showcase
        com.thelads.core.v1_21_11.showcase.ShowcaseDirector12111.register(); // LADS_SHOWCASE_DIRECTOR only: scripted showcase director
        com.thelads.core.v1_21_11.embedded.EmbeddedMods.clientInit();


        com.thelads.core.v1_21_11.input.InputLatency12111.init();
        com.thelads.core.v1_21_11.input.InputProbe12111.register();
                com.thelads.core.v1_21_11.feature.fastquit.FastQuitProbe12111.initialize();
                com.thelads.core.v1_21_11.feature.ebe.BakedBlockEntities263.init();
        LOGGER.info("TheLadsCore 1.21.11 initialized successfully.");
        com.thelads.core.mods.NativeCatalogProbe.log();
        // The launcher lists Lads modules from this catalog; late registrations (Minimap) bump the revision on a later tick.
        com.thelads.core.perf.MemoryGuard.registerDefaults();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            com.thelads.core.perf.MemoryGuard.tick(client.level);
            com.thelads.core.client.bridge.LadsGameBridge.get().tickClient();
            com.thelads.core.client.Nicknames.tick();
            com.thelads.core.mods.CoreCatalogExporter.exportIfChanged();
            boolean loaded = client.isGameLoadFinished() && client.getOverlay() == null;
            if (loaded) com.thelads.core.v1_21_11.feature.EnumValuesHook.reportOnce();
            com.thelads.core.shared.LogProbe.tick(loaded, client::stop);
        });
    }
}
