package com.thelads.core.v1_8_9;

import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.config.ConfigManager;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.mods.CoreCatalogExporter;
import com.thelads.core.modules.BetterResolutionModule;
import com.thelads.core.modules.OldAnimationsModule;
import com.thelads.core.v1_8_9.adapter.VanillaGameBridge189;
import com.thelads.core.v1_8_9.feature.AutoReconnect189;
import com.thelads.core.v1_8_9.feature.Borderless189;
import com.thelads.core.v1_8_9.feature.Clumps189;
import com.thelads.core.v1_8_9.feature.ConnectionTweaks189;
import com.thelads.core.v1_8_9.feature.CoreProbe;
import com.thelads.core.v1_8_9.feature.Crosshair189;
import com.thelads.core.v1_8_9.feature.Durability189;
import com.thelads.core.v1_8_9.feature.Food189;
import com.thelads.core.v1_8_9.feature.KillBanner189;
import com.thelads.core.v1_8_9.feature.NativeHud;
import com.thelads.core.v1_8_9.feature.NativeMenuKey;
import com.thelads.core.v1_8_9.feature.OldAnimations189;
import com.thelads.core.v1_8_9.feature.RawMouse189;
import com.thelads.core.v1_8_9.feature.RenderScale189;
import com.thelads.core.v1_8_9.feature.Screenshots189;
import com.thelads.core.v1_8_9.feature.SignalLoss189;
import com.thelads.core.v1_8_9.feature.SkinLayers189;
import com.thelads.core.v1_8_9.feature.TabTweaks189;
import com.thelads.core.v1_8_9.feature.Tooltips189;
import com.thelads.core.v1_8_9.feature.Zoom189;
import com.thelads.core.v1_8_9.gui.LadsTitleScreen189;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "theladscore", name = "The Lads Core", clientSideOnly = true, acceptedMinecraftVersions = "[1.8.9]")
public class TheLadsCore189 {
    private static final Logger LOGGER = LogManager.getLogger("TheLadsCore-1.8.9");
    /** Built on third-party mods The Lads Client does not ship for 1.8.9: listed as unavailable with that reason. */
    public static final String[][] MOD_BACKED = {
        {"Lithium", "Lithium"}, {"FerriteCore", "FerriteCore"},
        {"ScalableLux", "ScalableLux"}, {"Exordium", "Exordium"},
        {"NotEnoughAnimations", "Not Enough Animations"}, {"BetterStats", "Better Statistics Screen"},
        {"JEI (Just Enough Items)", "Just Enough Items"}, {"XaeroWorldmap", "Xaero's World Map"},
        {"ModernAdvancements", "Modern Advancements"},
        {"Flashback Settings", "Flashback"}};

    private static final boolean VERIFY_189_CORE = Boolean.getBoolean("thelads.verify189Core");
    private static final boolean VERIFY_ADD_SERVER = Boolean.getBoolean("thelads.verifyAddServer");
    private static final com.thelads.core.client.WindowTitle.Updater WINDOW_TITLE =
        new com.thelads.core.client.WindowTitle.Updater("1.8.9", title -> {
            try {
                org.lwjgl.opengl.Display.setTitle(title);
            } catch (Throwable ignored) {}
        });

    public TheLadsCore189() {
        // JInput's jar is sealed: LaunchClassLoader defining its classes logs "has a security seal ... not secure" once per
        // class. It loads from the parent loader instead, as org.lwjgl. does. Set before RawMouse189 (or any JInput class) loads.
        net.minecraft.launchwrapper.Launch.classLoader.addClassLoaderExclusion("net.java.games.input.");
        com.thelads.core.v1_8_9.feature.ebe.BakedBlockEntities189.init(); // before the first texture stitch (preceding FML init)
        // Mods are constructed before any preInit, so this lands before ReplayMod reads its config: no recording unless turned on.
        if (net.minecraftforge.fml.common.Loader.isModLoaded("replaymod")) try {
            if (com.thelads.core.client.ReplayModDefaults.recordingOff189(net.minecraftforge.fml.common.Loader.instance().getConfigDir().toPath()))
                LOGGER.info("ReplayMod has no config yet: automatic recording starts off");
        } catch (java.io.IOException | RuntimeException failure) {
            LOGGER.warn("Could not write ReplayMod's recording defaults", failure);
        }
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        LOGGER.info("Initializing TheLadsCore for Minecraft 1.8.9...");
        try {
            net.minecraftforge.common.ForgeModContainer.disableVersionCheck = true;
            Minecraft mc = Minecraft.getMinecraft();
            refreshWindowTitle(mc, mc == null ? null : mc.currentScreen);
        } catch (Throwable ignored) {}
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.feature.PylonWindow189.OptiFineDesktopMode());
        LadsGameBridge.set(new VanillaGameBridge189());
        com.thelads.core.v1_8_9.social.SocialBridge189 socialBridge189 = new com.thelads.core.v1_8_9.social.SocialBridge189();
        com.thelads.core.client.social.SocialBridge.set(socialBridge189);
        MinecraftForge.EVENT_BUS.register(socialBridge189);
        com.thelads.core.v1_8_9.social.SocialKeybind189.register();
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.social.SocialKeybind189());
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.social.SocialToasts189());
        com.thelads.core.security.AntiInjectDetector.init();
        com.thelads.core.client.hud.ServerHudElement.registerModules(); // minigame API server HUD + run timer modules, before the config loads
        com.thelads.core.modules.ExtraModules.registerAll(com.thelads.core.config.ModuleManager.getInstance()); // 1.14.4 optimizer modules, before the config loads
        com.thelads.core.config.ModuleSupport.registerBuiltIn("Low Latency", "Input Optimizer");
        ConfigManager.load();
        com.thelads.core.client.util.LogPruner.pruneIfEnabled(new java.io.File("logs"));
        com.thelads.core.v1_8_9.feature.LocalSkins189.initialize(); // the Skin changer's saved skin
        com.thelads.core.v1_8_9.render.Render189.init();
        registerStatuses();
        com.thelads.core.v1_8_9.feature.SurvivalTweaks189.register();
        com.thelads.core.v1_8_9.feature.DynamicFPS189.register(); // replaces 1.7.3's Unfocused FPS cap (1.9.11)
        com.thelads.core.v1_8_9.feature.Minimap189.register(); // Xaero's Minimap from the launcher's 1.8.9 pack (1.9.11)
        com.thelads.core.v1_8_9.feature.jade.Jade189.register(); // the Lads Jade panel, as 1.20.1's (1.9.11)
        com.thelads.core.v1_8_9.cosmetics.anim.EmoteAnim189.register(); // emotes: key, wheel, stop rules (poses: emotes mixins) (1.9.11)
        com.thelads.core.modules.StackRefillModule.get().noOffhand(); // 1.8.9 has no offhand
        com.thelads.core.v1_8_9.feature.Nametags189.register();
        OldAnimations189.register();
        com.thelads.core.v1_8_9.feature.PvpVisuals189.register(); // PvP visuals (parity 1.9.19): theladscore.v1_8_9.pvp.mixins.json
        com.thelads.core.v1_8_9.cit.Cit189.register(); // Custom Item Textures without OptiFine: theladscore.v1_8_9.cit.mixins.json
        com.thelads.core.v1_8_9.hudextras.HudExtras189.register(); // HUD widgets and vanilla HUD tweaks (parity 1.9.19)
        com.thelads.core.v1_8_9.feature.ChatTweaks189.register(); // parity-1023 chat lane: chat and inventory tweaks, their keys
        com.thelads.core.v1_8_9.utility.Utility189.register(); // Survival Guards, Breeding Timer, Ender Chest Peek, server drag (parity 1.9.19)
        com.thelads.core.v1_8_9.qol.Qol189.register(); // Scrollable Tooltips, Crash Catcher, Quick Reconnect, Keep Cursor, Sound Volumes, GUI Scale, Chunk Borders
        ClientRegistry.registerKeyBinding(Zoom189.ZOOM);
        ClientRegistry.registerKeyBinding(NativeMenuKey.MODULES);
        com.thelads.core.v1_8_9.feature.Toggles189.register();
        com.thelads.core.v1_8_9.feature.PvpView189.register(); // Freelook, ViewModel, Time/Weather Changer, Fog Customizer
        MinecraftForge.EVENT_BUS.register(new Zoom189());
        MinecraftForge.EVENT_BUS.register(new NativeMenuKey());
        MinecraftForge.EVENT_BUS.register(new NativeHud());
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.feature.Autohide189());
        com.thelads.core.v1_8_9.feature.BetterF3189.register();
        com.thelads.core.v1_8_9.feature.CustomFov189.register();
        Crosshair189.register();
        MinecraftForge.EVENT_BUS.register(new Crosshair189());
        AutoReconnect189.register();
        com.thelads.core.perf.MemoryGuard.registerDefaults();
        MinecraftForge.EVENT_BUS.register(new ConnectionTweaks189());
        MinecraftForge.EVENT_BUS.register(new KillBanner189());
        com.thelads.core.v1_8_9.feature.Hypixel189.register();
        com.thelads.core.v1_8_9.feature.LadsApi189.register();
        com.thelads.core.v1_8_9.ladsapi.minigame.world.MinigameWorld189.register(); // minigame API world half: camera, fx, waypoints, telegraphs, ghosts (theladscore.v1_8_9.minigame.mixins.json)
        com.thelads.core.v1_8_9.ladsapi.ui.LadsApiUi189.register(); // minigame API input/2D half: lock, server keys, dialogs, audio, profile, input (theladscore.v1_8_9.ladsapiui.mixins.json)
        MinecraftForge.EVENT_BUS.register(LadsTitleScreen189.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new Tooltips189());
        MinecraftForge.EVENT_BUS.register(new Clumps189());
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.feature.ItemPhysics189());
        MinecraftForge.EVENT_BUS.register(new SignalLoss189());
        MinecraftForge.EVENT_BUS.register(new Food189());
        MinecraftForge.EVENT_BUS.register(new Durability189());
        MinecraftForge.EVENT_BUS.register(new RenderScale189());
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.feature.Raised189());
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.feature.PaperDoll189());
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.feature.EntityCulling189());
        MinecraftForge.EVENT_BUS.register(new com.thelads.core.v1_8_9.pvp.PvpVisuals189()); // Color Saturation, Motion/Menu Blur, Hide Foliage, Clear Glass
        com.thelads.core.v1_8_9.feature.ParticleCore189.register();
        com.thelads.core.v1_8_9.world.World189.register(); // Wavy Capes, TNT Timer
        Screenshots189.register();
        com.thelads.core.v1_8_9.feature.MouseTweaks189.register();
        com.thelads.core.v1_8_9.feature.SideButtons189.install();
        MinecraftForge.EVENT_BUS.register(this);
        com.thelads.core.v1_8_9.feature.fastquit.FastQuitProbe189.initialize();
        com.thelads.core.v1_8_9.feature.QaProbe189.register();
        LOGGER.info("TheLadsCore 1.8.9 initialized successfully.");
    }

    @Mod.EventHandler
    public void postInit(FMLLoadCompleteEvent event) {
        wipeLaunchClassLoader();
    }

    /** Clears LaunchClassLoader's resource cache to free class byte[] arrays retained after startup (FoamFix-style). */
    public static void wipeLaunchClassLoader() {
        try {
            java.lang.reflect.Field field = net.minecraft.launchwrapper.Launch.classLoader.getClass().getDeclaredField("resourceCache");
            field.setAccessible(true);
            Object cache = field.get(net.minecraft.launchwrapper.Launch.classLoader);
            if (cache instanceof java.util.Map) {
                java.util.Map<?, ?> map = (java.util.Map<?, ?>) cache;
                if (!map.isEmpty()) {
                    int size = map.size();
                    map.clear();
                    LOGGER.info("LaunchClassLoader resource cache wiped ({} classes cleared)", size);
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("Could not wipe LaunchClassLoader resource cache: {}", t.getMessage());
        }
    }

    public static final String[] GAMEPLAY_MODULES = {
        "FarBlockEntities", "EnhancedTooltips", "Clumps", "SignalLoss", "AppleSkin", BetterResolutionModule.NAME, "BetterScreenshots", "EnhancedToolbars",
        "Fullbright", com.thelads.core.modules.ToggleSprintModule.NAME, "Zoom", "LegacySwing",
        "VerticalBobbing", com.thelads.core.client.DamageTilt.MODULE, "ClientTools", "SmoothHotbar", "TitleScreen", "ResourcePacks",
        "RawInput", "BorderlessFullscreen",
        // DynamicFPS189 through MinecraftMixin's frame limit and render skip and SoundHandlerAccessor189 (1.9.11; was UnfocusedFpsCap).
        com.thelads.core.v1_8_9.feature.DynamicFPS189.NAME,
        // Raised189: Forge's overlay events and the GuiIngame, GuiIngameForge and GuiNewChat mixins.
        "Raised",
        // MouseTweaks189 through GuiContainerMouseTweaksMixin and Forge's mouse input event, as 26.x NativeMouseTweaks.
        com.thelads.core.modules.MouseTweaksModule.NAME,
        // ThreadPriorityModule (common) knows 1.8.9's thread names. DiscordRPC through Discord189, as 26.x NativeDiscordPresence.
        "Threads", "DiscordRPC", com.thelads.core.client.social.SocialState.MODULE,
        // ComboSounds (common) through KillBanner189's attack event and NetHandlerPlayClientMixin's hurt status, as 26.x.
        com.thelads.core.modules.ComboSoundsModule.NAME,
        // BetterF3189 (Forge's debug text event) and CustomFov189 (AbstractClientPlayerMixin and Forge's FOV event); each hands its
        // module back to an installed betterf3 or customfov jar.
        "BetterF3", com.thelads.core.modules.CustomFovModule.NAME,
        // EnumValues189 (Jasione); its status says a toggle applies after a restart (registerStatuses).
        "Jasione",
        // TabTweaks189 through GuiPlayerTabOverlayMixin, as 26.x NativeTabTweaks.
        "PingView", "TabList",
        // Nametags189: shadow, nicknames, own display name and backgrounds (also Essential's).
        "Nametags",
        // OldAnimations189 through the ItemRenderer, EntityRenderer, LayerHeldItem, ModelBiped, LayerArmorBase, RenderEntityItem,
        // RenderFish and GuiIngameForge mixins; the menu hides No attack-cooldown dip and Low Shield, which 1.8.9 has nothing for.
        OldAnimationsModule.NAME,
        // ItemPhysics189 through the EntityItem, RenderEntityItem and Minecraft mixins and Forge's item events.
        com.thelads.core.modules.ItemPhysicsModule.NAME,
        // EntityCulling189 through the RenderManager, TileEntityRendererDispatcher and World mixins. (Particle Core is ParticleCore189.)
        com.thelads.core.v1_8_9.feature.EntityCulling189.MODULE,
        // SurvivalTweaks189 (the Survival* mixins and EntityItem, EntityRenderer, GuiNewChat and OldServerPinger mixins; the menu hides
        // its berry bush, elytra and boat options) and StackRefill189 (client tick), as 26.x NativeSurvivalTweaks and NativeStackRefill.
        com.thelads.core.modules.SurvivalTweaksModule.NAME, com.thelads.core.modules.StackRefillModule.NAME,
        // KeepUiOpenScreenMixin and KeepUiOpenCloseMixin (1.9.10).
        com.thelads.core.client.KeepUiOpen.MODULE_NAME,
        com.thelads.core.modules.LogPrunerModule.NAME,
        com.thelads.core.modules.NumericalEnchantmentsModule.NAME,
        com.thelads.core.modules.ConfirmDisconnectModule.NAME,
        com.thelads.core.modules.DropConfirmationModule.NAME,
        com.thelads.core.modules.ScrollTweaksModule.NAME,
        com.thelads.core.modules.AutoPerspectiveModule.NAME,
        com.thelads.core.modules.AutoBackupModule.NAME,
        // Nick Hider: LocalSkinMixin189 (skins) and Nicknames (names). Container QoL: GuiContainerMouseTweaksMixin's click outside.
        com.thelads.core.modules.NickHiderModule.NAME, com.thelads.core.modules.ContainerQoLModule.NAME
    };

    /** Built in, with what Minecraft 1.8.9 itself lacks for some of their options (the launcher shows it). */
    public static final String[][] LIMITED = {
        // Chat189 through GuiNewChatMixin, as 1.21.11 ChatMixin.
        // Its Chat Heads options are ChatHeads189 through GuiNewChatMixin and ChatLineMixin, as 26.x NativeChatHeads.
        {"Chat", "Minecraft 1.8.9 chat is unsigned, so Hide Signing Indicators has nothing to hide, and chat does not name its sender, "
            + "so a Chat Heads head comes from the player names in the tab list: with Detect Heads by Name off no message has one."},
        // MessageDeserializerMixin and NetworkManagerMixin, as 26.x PacketDecodeGuardMixin and PacketErrorGuardMixin.
        {"IgnorePacketErrors", "Minecraft 1.8.9 already keeps playing when a packet fails on the game thread; this covers packets "
            + "that can't be decoded and handlers that fail on the network thread."},
        // Crosshair189 through Forge's crosshair overlay event, as 26.x NativeCrosshair.
        {"Crosshair Tweaks", "Minecraft 1.8.9 has no attack cooldown, item cooldowns, spyglass or elytra, so the attack indicator, Item "
            + "Cooldown, spyglass and Elytra Flight Indicator options have nothing to show; Dynamic Attack Gap follows the arm swing."},
        // AutoReconnect189 through Forge's screen and tick events and GuiDisconnectedAccessor, as 26.x NativeReconnect.
        {"AutoReconnect", "Realms no longer accept Minecraft 1.8.9, so it reconnects to servers and local worlds; 1.8.9 chat is unsigned, "
            + "so Sign Configured Commands has nothing to sign, and it sends at most 100 characters per action message."},
        // KillBanner189 through Forge's attack and chat events and NetHandlerPlayClientMixin, as 26.x NativeKillBanner.
        {"KillBanner", "Minecraft 1.8.9 sends no damage events, so a mob or boss counts when your own blow finishes it; a player you "
            + "shoot or knock off counts through the server's kill message."},
        // DynamicLights189 through OptiFine's GameSettings.ofDynamicLights, as 26.x NativeDynamicLights.
        {"DynamicLights", "On Minecraft 1.8.9 it switches OptiFine's Dynamic Lights (Off, Fast or Fancy), which light up held items, burning "
            + "and glowing entities and dropped items with no radius, entity or underwater settings."}
    };

    private static int glErrorOffs;
    private static boolean glErrorsDisabled;

    /** Vanilla's per-frame glGetError calls (Minecraft.checkGLError) go once the game has started; asserted on startup. */
    private static void glErrorChecks(Minecraft mc) {
        if (glErrorsDisabled) return;
        com.thelads.core.v1_8_9.mixin.MinecraftGlErrorsAccessor errors = (com.thelads.core.v1_8_9.mixin.MinecraftGlErrorsAccessor) mc;
        if (!errors.ladsGlErrors()) {
            glErrorsDisabled = true;
            return;
        }
        errors.ladsSetGlErrors(false);
        glErrorsDisabled = true;
        if (++glErrorOffs <= 3) LOGGER.info("GL error checking switched off (vanilla asks the driver for errors after most render steps), time {}", glErrorOffs);
    }

    static void registerStatuses() {
        ModuleSupport.registerBuiltIn(NativeHud.MODULES);
        ModuleSupport.registerBuiltIn(GAMEPLAY_MODULES);
        ModuleSupport.registerBuiltInRestart("Jasione");
        com.thelads.core.modules.PerformanceManagerModule.register(com.thelads.core.modules.PerformanceManagerModule.PARALLAX_FIX);
        for (String[] module : MOD_BACKED)
            ModuleSupport.registerUnavailable(module[0], "Built on " + module[1] + ", which The Lads Client does not include for Minecraft 1.8.9.");
        ModuleSupport.registerUnavailable("DisableNarrator", "Minecraft 1.8.9 has no narrator.");
        ModuleSupport.registerUnavailable("Async", "Parallel entity ticking is built for the Minecraft 26.x server; 1.8.9 ticks entities on one thread.");
        ModuleSupport.registerUnavailable("ShulkerBoxUtils", "Minecraft 1.8.9 has no shulker boxes; they were added in Minecraft 1.11.");
        ModuleSupport.registerUnavailable("Cooldowns", "Minecraft 1.8.9 has no item cooldowns.");
        for (String voice : new String[] {"Voice Chat", "Voice Chat Group"})
            ModuleSupport.registerUnavailable(voice, "Simple Voice Chat does not exist for Minecraft 1.8.9.");
        for (String[] module : LIMITED) ModuleSupport.registerBuiltInLimited(module[0], module[1]);
        com.thelads.core.client.ChatHeads.external(net.minecraftforge.fml.common.Loader.isModLoaded("chat_heads"));
        com.thelads.core.v1_8_9.feature.DynamicLights189.register(); // unavailable without OptiFine
        // The launcher's 1.8.9 pack includes Resourcify (its own in-game browser, no Lads settings page).
        ModuleSupport.registerExternal("Resourcify", "Resourcify", "resourcify", net.minecraftforge.fml.common.Loader.isModLoaded("resourcify"));
        // ... and 3D Skin Layers, which the SkinLayers module switches (SkinLayers189).
        ModuleSupport.registerExternal("SkinLayers", "3D Skin Layers", "skinlayers3d", SkinLayers189.LOADED);
        if (SkinLayers189.LOADED) ModuleSupport.registerBuiltIn("SkinLayers"); // its 3D Preview option is Skin Customization's 3D layers button
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        NativeMenuKey.tick();
        com.thelads.core.perf.MemoryGuard.tick(Minecraft.getMinecraft().theWorld);
        com.thelads.core.client.bridge.LadsGameBridge.get().tickClient();
        com.thelads.core.client.Nicknames.tick();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) { // window-size HUD buffers go back out of a world
            com.thelads.core.v1_8_9.feature.HudCache189.free();
            com.thelads.core.v1_8_9.feature.Autohide189.free();
        }
        if (!glErrorsDisabled) glErrorChecks(mc);
        OldAnimations189.tick(mc);
        com.thelads.core.v1_8_9.feature.PaperDoll189.tick(mc);
        com.thelads.core.v1_8_9.feature.DynamicLights189.tick(mc);
        com.thelads.core.v1_8_9.feature.EntityCulling189.tick(mc);
        Zoom189.tick(mc);
        com.thelads.core.v1_8_9.feature.PvpView189.tick(mc);
        SkinLayers189.tick(mc);
        com.thelads.core.v1_8_9.feature.Toggles189.tick(mc);
        com.thelads.core.v1_8_9.feature.Fullbright189.tick(mc);
        com.thelads.core.v1_8_9.feature.StackRefill189.tick(mc);
        com.thelads.core.v1_8_9.feature.DynamicFPS189.tick(mc);
        com.thelads.core.v1_8_9.feature.Minimap189.tick();

        refreshWindowTitle(mc, mc.currentScreen);

        RawMouse189.install(mc);
        TabTweaks189.refresh();

        Borderless189.tick(mc);
        com.thelads.core.v1_8_9.feature.Discord189.tick(mc);
        com.thelads.core.client.cosmetics.net.CosmeticsLink.tick();
        com.thelads.core.client.social.SocialState.tick();

        CoreCatalogExporter.exportIfChanged();
        com.thelads.core.v1_8_9.feature.EnumValues189.reportOnce();
        com.thelads.core.shared.LogProbe.tick(true, mc::shutdown);
        if (VERIFY_189_CORE) CoreProbe.tick();
        if (VERIFY_ADD_SERVER) com.thelads.core.v1_8_9.feature.AddServerProbe189.tick();
    }

    @SubscribeEvent
    public void frame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            com.thelads.core.v1_8_9.gui.SmoothScroll189.frame();
        } else Zoom189.frame();
    }

    @SubscribeEvent
    public void open(net.minecraftforge.client.event.GuiOpenEvent event) {
        if (net.minecraft.client.Minecraft.getMinecraft().theWorld == null && (event.gui instanceof net.minecraft.client.gui.GuiDisconnected
                || event.gui instanceof net.minecraft.client.gui.GuiMainMenu
                || event.gui instanceof net.minecraft.client.gui.GuiMultiplayer)) {
            com.thelads.core.client.bridge.LadsGameBridge.get().clearServerResourcePacks();
        }
        event.gui = com.thelads.core.v1_8_9.gui.ControlsScreen189.replace(event.gui);
        event.gui = com.thelads.core.v1_8_9.gui.SkinCustomizationScreen189.replace(event.gui);
        if (!event.isCanceled()) {
            refreshWindowTitle(Minecraft.getMinecraft(), event.gui);
        }
    }

    private static void refreshWindowTitle(Minecraft mc, net.minecraft.client.gui.GuiScreen screen) {
        boolean inWorld = mc != null && mc.theWorld != null;
        boolean localWorld = inWorld && (mc.getIntegratedServer() != null || mc.isSingleplayer());
        net.minecraft.client.multiplayer.ServerData remote = mc == null ? null : mc.getCurrentServerData();
        com.thelads.core.client.WindowTitle.Menu menu;
        if (screen == null) {
            menu = com.thelads.core.client.WindowTitle.Menu.NONE;
        } else if (screen instanceof net.minecraft.client.gui.GuiMainMenu) {
            menu = com.thelads.core.client.WindowTitle.Menu.TITLE;
        } else if (screen instanceof net.minecraft.client.gui.GuiSelectWorld) {
            menu = com.thelads.core.client.WindowTitle.Menu.WORLD_SELECT;
        } else if (screen instanceof net.minecraft.client.gui.GuiMultiplayer) {
            menu = com.thelads.core.client.WindowTitle.Menu.SERVER_LIST;
        } else {
            menu = com.thelads.core.client.WindowTitle.Menu.OTHER;
        }
        WINDOW_TITLE.update(inWorld, localWorld, remote == null ? null : remote.serverIP, menu);
    }
}
