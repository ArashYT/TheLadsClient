package com.thelads.core.v1_21_11.feature;

import com.thelads.core.config.BoolOption;
import com.thelads.core.config.DropdownOption;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.config.SliderOption;
import com.thelads.core.modules.CrosshairModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Features owned by Lads, with no upstream mod configuration or runtime dependency. */
public final class NativeQualityOfLife {
    private static boolean narratorWasDisabled;
    /** True while the chat draws with the Chat module's Text Shadow off (ChatTextShadowMixin). */
    public static boolean chatWithoutShadow;
    private NativeQualityOfLife() {}

    public static void register() {
        ModuleSupport.registerBuiltIn("Autohide", "LegacySwing", "BossBar", "DisableNarrator", "Chat", "BorderlessFullscreen",
            "SmoothHotbar", "Raised", com.thelads.core.client.DamageTilt.MODULE, "EnhancedTooltips",
            "Nametags", "SignalLoss", "DynamicFPS", "VerticalBobbing", "FarBlockEntities", "KillBanner", com.thelads.core.modules.ComboSoundsModule.NAME, "ShulkerBoxUtils", "DiscordRPC", com.thelads.core.client.social.SocialState.MODULE, "BetterResolution",
            com.thelads.core.modules.OldAnimationsModule.NAME, "ResourcePacks", com.thelads.core.client.KeepUiOpen.MODULE_NAME);
        // A loaded Custom Crosshair Mod or Durability Tooltip jar keeps its module (ExternalModSettings registered it as installed).
        if (!com.thelads.core.v1_21_11.feature.crosshair.NativeCrosshair.externalPresent()) ModuleSupport.registerBuiltIn("Crosshair Tweaks");
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("durabilitytooltip")) ModuleSupport.registerBuiltIn("EnhancedToolbars");
        NativeAutohide.register();
        Raised12111.register();
        ModuleSupport.registerBuiltIn(com.thelads.core.modules.MouseTweaksModule.NAME); // NativeMouseTweaks
        ModuleSupport.registerBuiltIn(com.thelads.core.client.hud.ActionBar.MODULE); // NativeHudMixin, ActionBarHudElement
        // 1.21.11: Jade is not embedded (the pack ships the Jade jar): the button opens its own settings, JadeGate12111 obeys the switch.
        ((com.thelads.core.config.ActionOption)module("Jade").getOption("Settings and addons")).setAction(()->{
            var mc=Minecraft.getInstance();com.thelads.core.v1_21_11.gui.ExternalModSettings.open("jade",mc.screen);
        });
        for (String voice : new String[] {"Voice Chat", "Voice Chat Group"})
            if (VoiceChatIntegration.loaded()) ModuleSupport.registerBuiltIn(voice);
            else ModuleSupport.registerUnavailable(voice, "Simple Voice Chat is not installed in this game.");
        // The Entity Culling switch is the 1.8.9 Core's own culling; 26.x culls hidden entities by itself, with no switch.
        // 1.21.11: not possible because vanilla InterpolationHandler already smooths linearly; there is nothing to restore.
        ModuleSupport.registerUnavailable("Smooth Movement", "Minecraft 1.21.11 already moves other entities this smoothly.");
        ModuleSupport.registerUnavailable("EntityCulling", "Only for Minecraft 1.8.9: this version already skips drawing hidden entities by itself.");
        NativeHudInfo.register();
        NativeConnectionStatus.register();
        NativeReconnect.register();
        ConnectionTweaks.register();
        com.thelads.core.v1_21_11.feature.crosshair.NativeCrosshair.register();
        com.thelads.core.v1_21_11.feature.survivaltweaks.NativeSurvivalTweaks.register();
        NativeStackRefill.register();
    }

    public static void tick() {
        NativeHudInfo.tick();
        NativeStackRefill.tick();
        com.thelads.core.v1_21_11.feature.cartcam.MinecartCameraRotation.onEndClientTick(Minecraft.getInstance());
        NativeNarrator.tick();
        MinimapIntegration.tick();
        Raised12111.titleProbe();
        com.thelads.core.v1_21_11.feature.paperdoll.PaperDoll12111.tick(Minecraft.getInstance());
        boolean disabled = enabled("DisableNarrator");
        if (disabled && !narratorWasDisabled) Minecraft.getInstance().getNarrator().clear();
        narratorWasDisabled = disabled;
        NativeKillBanner.tick();
        rawInput();
        ShulkerContents.tick();
        NativeDiscordPresence.tick();
        com.thelads.core.client.cosmetics.net.CosmeticsLink.tick();
        com.thelads.core.client.social.SocialState.tick();
        while (NativeKeyBindings.TOAST_ACCEPT.consumeClick()) com.thelads.core.client.social.ui.SocialToasts.acceptNewest();
        while (NativeKeyBindings.TOAST_DENY.consumeClick()) com.thelads.core.client.social.ui.SocialToasts.denyNewest();
        NativeQualityProbe.tick();
        NativeSharedContentProbe.tick();
        NativeMenuAccessProbe.tick();
        NativeHudProbe.tick();
    }

    private static Boolean rawApplied;
    /** Raw Input (an Input Optimizer option): 1.21.11 has vanilla's own Raw Input switch, so the option sets it (off = Windows' pointer speed and acceleration). */
    private static void rawInput() {
        boolean on = com.thelads.core.modules.ExtraModules.INPUT_OPTIMIZER.rawInput();
        if (rawApplied != null && rawApplied == on) return;
        Minecraft.getInstance().options.rawMouseInput().set(on);
        rawApplied = on;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Module> MODULE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    public static Module module(String name) {
        Module cached = MODULE_CACHE.get(name);
        if (cached != null) return cached;
        Module m = ModuleManager.getInstance().getModule(name);
        if (m != null) MODULE_CACHE.put(name, m);
        return m;
    }

    /** Module.getOption is already a hash lookup by name, so no "module/option" key is built per call (this runs per block entity, nametag and crosshair part each frame). */
    public static com.thelads.core.config.Option option(String modName, String optName) {
        Module m = module(modName);
        return m == null ? null : m.getOption(optName);
    }

    public static boolean enabled(String name) {
        Module module = module(name);
        return module != null && module.isEnabled();
    }
    public static boolean bool(String module, String option, boolean fallback) {
        return option(module, option) instanceof BoolOption setting ? setting.get() : fallback;
    }
    public static int choice(String module, String option, int fallback) {
        return option(module, option) instanceof DropdownOption setting ? setting.getIndex() : fallback;
    }
    public static double number(String module, String option, double fallback) {
        return option(module, option) instanceof SliderOption setting ? setting.getValue() : fallback;
    }
    public static String string(String module, String option, String fallback) {
        return option(module, option) instanceof com.thelads.core.config.StringOption setting ? setting.get() : fallback;
    }
}
