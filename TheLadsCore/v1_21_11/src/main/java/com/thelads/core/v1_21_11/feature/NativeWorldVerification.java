package com.thelads.core.v1_21_11.feature;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.thelads.core.shared.QaWorldGuard;
import com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Opt-in game-API world verification (-Dthelads.verifyAutoWorld), the 26.x runtime on 1.21.11. Runs only in
 * artifacts/verification/1.21.11-title, on its own save, which it creates (superflat, peaceful) on first use: 1.21.x never
 * opens the 26.x QA worlds, a real world, or a save written by a newer game. Same markers and request files as 26.x.
 */
public final class NativeWorldVerification {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final String VERSION = "1.21.11", SAVE = QaWorldGuard.saveName(VERSION);
    private static boolean initialized, verified, failed, opened, readyLogged, closing, originalPause, syntheticInput;
    private static long titleSince, openedAt, nextStopCheck, captureAfter, frames, slimesClearedAt;
    private static Path gameDirectory;
    private static boolean captureStarted;
    private static int chatCaptureStep;
    private static long chatCaptureAt;
    private static Screen menuScreen, previousScreen;
    private static String captureKind = "menu";
    private static NativeHudEditorProbe hudProbe;
    private static long menuOpenedAt, menuFirstFrame;
    private static int menuFrames;
    private static boolean menuCaptureStarted;
    private static volatile boolean menuCaptureFinished;
    private static Throwable menuCaptureFailure;
    private static Path menuOutput;
    /** U4: the Lads title screen is captured once, after the title checks and before the QA world opens. */
    private static int titleChildren = -1;
    private static long titleChildrenFrame;
    private static boolean titleCaptureStarted;
    private static volatile boolean titleCaptured;
    /** U4: the 26.x menu capture chain; the menu request starts at "pause" and ends with the Lads menu and its mods view. */
    private static final java.util.Set<String> CHAIN = java.util.Set.of("pause", "packs", "controls", "menu", "chat");
    private NativeWorldVerification() {}

    /** Client init: nothing is registered unless the QA flag is set. */
    public static void register() {
        if (!Boolean.getBoolean("thelads.verifyAutoWorld")) return;
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> initialize());
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> close());
    }

    public static void initialize() {
        if (initialized || !Boolean.getBoolean("thelads.verifyAutoWorld")) return;
        initialized = true;
        try {
            gameDirectory = QaWorldGuard.gameDirectory(FabricLoader.getInstance().getGameDir(), VERSION);
            verified = true;
            originalPause = Minecraft.getInstance().options.pauseOnLostFocus;
            Minecraft.getInstance().options.pauseOnLostFocus = false;
            ClientTickEvents.START_CLIENT_TICK.register(mc -> tick());
            LOGGER.info("Lads auto-world QA BEGIN: isolated save '{}'; game APIs only; no input/focus verification", SAVE);
        } catch (Exception failure) { fail("directory validation", failure); }
    }

    private static void tick() {
        if (!verified || closing) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        // Stop remains available after a world/probe error and before any title screen appears.
        if (now >= nextStopCheck) {
            nextStopCheck = now + 250_000_000L;
            if (Files.isRegularFile(gameDirectory.resolve(".lads-qa-stop"), LinkOption.NOFOLLOW_LINKS)) {
                LOGGER.info("Lads auto-world QA STOP: isolated graceful stop request received");
                close();
                mc.stop();
                return;
            }
        }
        // Screenshot completion is handled on a client tick, never inside the renderer/readback callback.
        if (menuScreen != null) {
            try { updateMenuCapture(mc, now); }
            catch (Exception failure) { finishMenuCapture(mc, failure); }
        }
        if (failed) return;
        mc.options.pauseOnLostFocus = false;
        try {
            if (!opened) {
                if (mc.level != null) throw new IllegalStateException("A world was loaded before the isolated QA request");
                if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null || !mc.isGameLoadFinished()) { titleSince = 0; return; }
                if (titleSince == 0) titleSince = now;
                if (now - titleSince >= 2_000_000_000L) NativeMenuAccessProbe.title();
                if (now - titleSince < 5_000_000_000L) return;
                if (!titleCaptured) {
                    if (now - titleSince > 30_000_000_000L) throw new IllegalStateException("The Lads title screen frame was not captured within 30 seconds");
                    return;
                }
                openOrCreate(mc, now);
            } else if (mc.level != null && mc.player != null) {
                // Remove only Minecraft's ordinary pause screen. Never accept confirmation, error or upgrade dialogs.
                // The menu access probe keeps its own pause menu open across rendered frames (U4 pause layout checks).
                if (mc.screen != null && mc.screen.getClass() == PauseScreen.class && menuScreen == null && !NativeMenuAccessProbe.drives(mc.screen) && !QaProbe12111.holdsPause())
                    mc.setScreen(null);
                if (worldReady() && !readyLogged) {
                    readyLogged = true;
                    captureAfter = now + 15_000_000_000L;
                    LOGGER.info("Lads auto-world QA READY: existing local world loaded, alive, unpaused and screen-free; focus not asserted");
                }
            }
            // The QA world is a Normal superflat (the probes need hostile mobs), where slimes spawn at any light and killed QA players
            // mid-run (owner, 2026-10-10): none is ever kept. No probe uses slimes.
            if (readyLogged && now - slimesClearedAt > 500_000_000L && mc.getSingleplayerServer() instanceof net.minecraft.server.MinecraftServer server) {
                slimesClearedAt = now;
                server.execute(() -> {
                    for (var level : server.getAllLevels())
                        for (var slime : level.getEntities(net.minecraft.world.entity.EntityType.SLIME, entity -> true)) slime.discard();
                });
            }
            boolean captureReady = readyLogged && worldReady() && menuScreen == null && mc.screen == null;
            // In-world captures run one at a time: each may tick while it is the one running or none is.
            KillBannerCapture.tick(gameDirectory, captureReady && (KillBannerCapture.busy() || !captureBusy()));
            KillStreakCapture.tick(gameDirectory, captureReady && (KillStreakCapture.busy() || !captureBusy()));
            KillBanner191Capture.tick(gameDirectory, captureReady && !captureBusy());
            OldAnimationsCapture.tick(gameDirectory, captureReady && (OldAnimationsCapture.busy() || !captureBusy()));
            Anim172Capture.tick(gameDirectory, captureReady && (Anim172Capture.busy() || !captureBusy()));
            ZoomCapture.tick(gameDirectory, captureReady && (ZoomCapture.busy() || !captureBusy()));
            SkinLayersCapture.tick(gameDirectory, captureReady && (SkinLayersCapture.busy() || !captureBusy()));
            SprintCapture.tick(gameDirectory, captureReady && (SprintCapture.busy() || !captureBusy()));
            Hud170Capture.tick(gameDirectory, captureReady && (Hud170Capture.busy() || !captureBusy()));
            UiCapture.tick(gameDirectory, captureReady && (UiCapture.busy() || !captureBusy()));
            ItemPhysicsCapture.tick(gameDirectory, captureReady && (ItemPhysicsCapture.busy() || !captureBusy()));
            InventoryCapture.tick(gameDirectory, captureReady && (InventoryCapture.busy() || !captureBusy()));
            ItemsCapture.tick(gameDirectory, captureReady && (ItemsCapture.busy() || !captureBusy()));
            CheatsProbe.tick(gameDirectory, captureReady);
            KeepUiProbe12111.tick(captureReady && !captureBusy());
            SoundBreakProbe12111.tick(captureReady && !captureBusy());
            HudOverrideCapture12111.tick(captureReady && !captureBusy());
            Anim1910Capture12111.tick(captureReady && !captureBusy());
            com.thelads.core.v1_21_11.cosmetics.anim.EmoteCapture12111.tick(gameDirectory, captureReady && !captureBusy() && chatCaptureStep >= 2 && !NativeRenderScaleProbe.pending() && !com.thelads.core.v1_21_11.feature.screenshots.screen.manage_screenshots.NativeScreenshotsProbe.pending()); // LADS_QA_EMOTE=1: after the world probes, which move the player and open screens
            Anim1911Capture12111.tick(captureReady && !captureBusy());
            ServerFeaturesCapture.tick(gameDirectory, captureReady && (ServerFeaturesCapture.busy() || !captureBusy()));
            // After the Chat module's own capture, so its message does not land among the heads, and after the render scale probe,
            // whose world frames its chat screen would interrupt.
            ChatHeadsCapture.tick(captureReady && chatCaptureStep >= 2 && !NativeRenderScaleProbe.pending() && (ChatHeadsCapture.busy() || !captureBusy()));
            F3FovCapture.tick(gameDirectory, captureReady && (F3FovCapture.busy() || !captureBusy()));
            RaisedDollCapture.tick(gameDirectory, captureReady && (RaisedDollCapture.busy() || !captureBusy()));
            HudLayoutCapture.tick(gameDirectory, captureReady && (HudLayoutCapture.busy() || !captureBusy()));
            MouseTweaksCapture.tick(gameDirectory, captureReady && (MouseTweaksCapture.busy() || !captureBusy()));
            ResolutionCapture.tick(gameDirectory, captureReady && (ResolutionCapture.busy() || !captureBusy()));
            DynamicLightsCapture.tick(gameDirectory, captureReady && (DynamicLightsCapture.busy() || !captureBusy()));
            ParticleCoreCapture.tick(gameDirectory, captureReady && (ParticleCoreCapture.busy() || !captureBusy()));
            SoundsCapture.tick(gameDirectory, captureReady && (SoundsCapture.busy() || !captureBusy()));
            HypixelCapture.tick(gameDirectory, captureReady && (HypixelCapture.busy() || !captureBusy()));
            ActionBarCapture.tick(gameDirectory, captureReady && (ActionBarCapture.busy() || !captureBusy()));
            WorldCapture.tick(gameDirectory, captureReady && (WorldCapture.busy() || !captureBusy()));
            F1914Capture12111.tick(gameDirectory, captureReady && (F1914Capture12111.busy() || !captureBusy()));
            P2PCapture12111.tick(gameDirectory, captureReady && (P2PCapture12111.busy() || !captureBusy())); // QA only: LADS_VERIFY_P2P
            FixesCapture.tick(gameDirectory, captureReady && !captureBusy());
            com.thelads.core.v1_21_11.feature.food.AppleSkinSyncCapture.tick(gameDirectory, captureReady && (com.thelads.core.v1_21_11.feature.food.AppleSkinSyncCapture.busy() || !captureBusy()));
            barRuns();
            if (opened && !readyLogged && now - openedAt > 90_000_000_000L)
                throw new IllegalStateException("QA world did not become ready within 90 seconds; screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getName()));
            Path menuRequest = gameDirectory.resolve(".lads-qa-capture-menu");
            Path hudRequest = gameDirectory.resolve(".lads-qa-capture-hud");
            // A menu or HUD capture opens a screen, which zooms out and stops item use: never while a world capture runs.
            if (menuScreen == null && readyLogged && worldReady() && !captureBusy()
                && !com.thelads.core.v1_21_11.feature.screenshots.screen.manage_screenshots.NativeScreenshotsProbe.running()
                && (Files.isRegularFile(menuRequest, LinkOption.NOFOLLOW_LINKS) || Files.isRegularFile(hudRequest, LinkOption.NOFOLLOW_LINKS))) {
                boolean hud = Files.isRegularFile(hudRequest, LinkOption.NOFOLLOW_LINKS);
                Files.delete(hud ? hudRequest : menuRequest);
                // Superflat spawns slimes; a QA player slain while the screens are photographed stalls the run: peaceful from here on (the probes before need hostile mobs).
                if (mc.getConnection() != null) mc.getConnection().sendCommand("difficulty peaceful");
                previousScreen = mc.screen;
                captureKind = hud ? "HUD" : "pause";
                if (hud) {
                    hudProbe = new NativeHudEditorProbe();
                    menuScreen = hudProbe.open();
                } else menuScreen = new PauseScreen(true);
                menuOpenedAt = now; menuFirstFrame = 0; menuFrames = 0;
                menuCaptureStarted = false; menuCaptureFinished = false; menuCaptureFailure = null; menuOutput = null;
                mc.setScreen(menuScreen);
                LOGGER.info("Lads {} capture BEGIN: explicit isolated request; real screen and completed framebuffer", captureKind);
            }
        } catch (Exception failure) { fail("world startup", failure); }
    }

    static Path checkedGameDirectory(Path candidate) throws IOException { return QaWorldGuard.gameDirectory(candidate, VERSION); }

    private static final java.util.Map<String, java.util.function.BooleanSupplier> BAR_RUNS = new java.util.LinkedHashMap<>();
    static {
        BAR_RUNS.put("HUD info", HudInfoCapture::busy); BAR_RUNS.put("kill banner", KillBannerCapture::busy); BAR_RUNS.put("kill streak", KillStreakCapture::busy);
        BAR_RUNS.put("kill banner 1.9.1", KillBanner191Capture::busy); BAR_RUNS.put("old animations", OldAnimationsCapture::busy);
        BAR_RUNS.put("1.7.2 animations", Anim172Capture::busy); BAR_RUNS.put("zoom", ZoomCapture::busy); BAR_RUNS.put("server features", ServerFeaturesCapture::busy);
        BAR_RUNS.put("chat heads", ChatHeadsCapture::busy); BAR_RUNS.put("F3 FOV", F3FovCapture::busy); BAR_RUNS.put("raised doll", RaisedDollCapture::busy);
        BAR_RUNS.put("HUD layout", HudLayoutCapture::busy); BAR_RUNS.put("mouse tweaks", MouseTweaksCapture::busy);
        BAR_RUNS.put("resolution", ResolutionCapture::busy); BAR_RUNS.put("dynamic lights", DynamicLightsCapture::busy);
        BAR_RUNS.put("AppleSkin sync", com.thelads.core.v1_21_11.feature.food.AppleSkinSyncCapture::busy); BAR_RUNS.put("skin layers", SkinLayersCapture::busy);
        BAR_RUNS.put("sprint", SprintCapture::busy); BAR_RUNS.put("HUD 1.7.0", Hud170Capture::busy); BAR_RUNS.put("UI", UiCapture::busy);
        BAR_RUNS.put("item physics", ItemPhysicsCapture::busy);
        BAR_RUNS.put("inventory", InventoryCapture::busy); BAR_RUNS.put("particle core", ParticleCoreCapture::busy); BAR_RUNS.put("sounds", SoundsCapture::busy);
        BAR_RUNS.put("Hypixel", HypixelCapture::busy); BAR_RUNS.put("action bar", ActionBarCapture::busy); BAR_RUNS.put("world", WorldCapture::busy);
        BAR_RUNS.put("items", ItemsCapture::busy); BAR_RUNS.put("fixes", FixesCapture::busy); BAR_RUNS.put("f1914", F1914Capture12111::busy);
    }
    private static String barPrev;
    /** Once per tick: a capture that became busy and reported no run of its own gets a bar run until it is not busy any more. */
    private static void barRuns() {
        if (!com.thelads.core.client.qa.QaProgress.on()) return;
        String busy = null;
        for (var run : BAR_RUNS.entrySet()) if (run.getValue().getAsBoolean()) { busy = run.getKey(); break; }
        if (busy != null && !busy.equals(barPrev) && !com.thelads.core.client.qa.QaProgress.running()) {
            com.thelads.core.client.qa.QaProgress.begin(busy, 0);
            com.thelads.core.client.qa.QaProgress.step("running");
        } else if (busy == null && barPrev != null && barPrev.equals(com.thelads.core.client.qa.QaProgress.run())) com.thelads.core.client.qa.QaProgress.done();
        barPrev = busy;
    }
    static boolean captureBusy() {
        return HudInfoCapture.busy() || KillBannerCapture.busy() || KillStreakCapture.busy() || KillBanner191Capture.busy() || OldAnimationsCapture.busy() || Anim172Capture.busy() || ZoomCapture.busy() || ServerFeaturesCapture.busy() ||
            ChatHeadsCapture.busy() || F3FovCapture.busy() || RaisedDollCapture.busy() || HudLayoutCapture.busy() || MouseTweaksCapture.busy() ||
            ResolutionCapture.busy() || DynamicLightsCapture.busy() || com.thelads.core.v1_21_11.feature.food.AppleSkinSyncCapture.busy() ||
            SkinLayersCapture.busy() || SprintCapture.busy() || Hud170Capture.busy() || UiCapture.busy() || ItemPhysicsCapture.busy() || InventoryCapture.busy() || ParticleCoreCapture.busy() || SoundsCapture.busy() || HypixelCapture.busy()
            || ActionBarCapture.busy()
            || WorldCapture.busy()
            || ItemsCapture.busy()
            || FixesCapture.busy()
            || F1914Capture12111.busy()
            || P2PCapture12111.busy()
            || com.thelads.core.v1_21_11.cosmetics.anim.EmoteCapture12111.busy();
    }
    /** A client-only QA fixture of this type, even while the level is Peaceful (a reused QA world may still be; hostile types return null). */
    public static <T extends net.minecraft.world.entity.Entity> T fixture(net.minecraft.world.entity.EntityType<T> type) {
        var level = Minecraft.getInstance().level;
        var data = level.getLevelData();
        var was = data.getDifficulty();
        if (was == Difficulty.PEACEFUL) data.setDifficulty(Difficulty.NORMAL);
        try { return type.create(level, net.minecraft.world.entity.EntitySpawnReason.LOAD); }
        finally { data.setDifficulty(was); }
    }
    public static boolean menuCaptureActive() { return menuScreen != null; }

    /** Opens this version's QA save, or creates it in the checked saves folder on the first run. */
    private static void openOrCreate(Minecraft mc, long now) throws IOException {
        Path saves = QaWorldGuard.saves(gameDirectory, gameDirectory.resolve("saves"));
        if (!mc.getLevelSource().getBaseDir().toRealPath().equals(saves)) throw new IOException("Minecraft's world folder is not the checked QA saves folder");
        opened = true; openedAt = now;
        if (!Files.exists(saves.resolve(SAVE), LinkOption.NOFOLLOW_LINKS)) {
            LOGGER.info("Lads auto-world QA CREATE: {} (new isolated superflat save for this version)", SAVE);
            var settings = new LevelSettings(SAVE, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                new GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures()), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(SAVE, settings, new WorldOptions(135L, false, false),
                registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            return;
        }
        Path world = QaWorldGuard.existingSave(saves, SAVE);
        QaWorldGuard.requireOpenable(NbtIo.readCompressed(world.resolve("level.dat"), NbtAccounter.unlimitedHeap())
            .getCompoundOrEmpty("Data").getIntOr("DataVersion", 0), SharedConstants.WORLD_VERSION);
        LOGGER.info("Lads auto-world QA OPEN: {}", SAVE);
        mc.createWorldOpenFlows().openWorld(SAVE, () -> fail("world open cancelled or returned to menu", null));
    }

    public static boolean active() { return verified && !closing; }
    /** Lads input rules act only while the window has focus; synthetic QA events stand in for it, inside the verified sandbox only. */
    public static boolean windowActive() { return Minecraft.getInstance().isWindowActive() || syntheticInput && active(); }
    static void syntheticInput(boolean on) { syntheticInput = on; }
    /** Completed frames so far; probes wait for new ones because Dynamic FPS may render an unfocused window at 1 FPS. */
    static long frames() { return frames; }

    /** Capture a completed game frame, including GUI, through Minecraft's own GPU readback. */
    public static void renderedFrame(RenderTarget target) {
        if (!verified) return;
        frames++;
        renderMenuCapture(target);
        renderTitleCapture(target);
        chatCapture(target);
        KillBannerCapture.frame(target, gameDirectory);
        OldAnimationsCapture.frame(target, gameDirectory);
        ZoomCapture.frame(target, gameDirectory);
        if (P2PCapture12111.busy()) P2PCapture12111.frame(target, gameDirectory);
        if (com.thelads.core.v1_21_11.cosmetics.anim.EmoteCapture12111.busy()) com.thelads.core.v1_21_11.cosmetics.anim.EmoteCapture12111.frame(target, gameDirectory);
        if (!worldReady() || !readyLogged || captureStarted || System.nanoTime() < captureAfter) return;
        captureStarted = true;
        chatCaptureAt = System.nanoTime() + 3_000_000_000L;
        try {
            Path output = screenshot("native-world-");
            Screenshot.takeScreenshot(target, image -> {
                try {
                    image.writeToFile(output);
                    LOGGER.info("Lads world capture END: 1 passed, 0 failed; actual completed game frame at {}", output);
                } catch (Exception failure) { fail("world screenshot", failure); }
                finally { image.close(); }
            });
        } catch (Exception failure) { fail("world screenshot", failure); }
    }
    /** Chat module QA: a gameplay frame, then one about 100 ms into a new message's slide-in; the HUD around chat must not move. */
    private static void chatCapture(RenderTarget target) {
        Minecraft mc = Minecraft.getInstance();
        if (!captureStarted || chatCaptureStep >= 2 || System.nanoTime() < chatCaptureAt || menuScreen != null || mc.screen != null || !worldReady()) return;
        String name = chatCaptureStep++ == 0 ? "chat-before" : "chat-arriving";
        try {
            Path output = screenshot("native-" + name + "-");
            Screenshot.takeScreenshot(target, image -> {
                try { image.writeToFile(output); LOGGER.info("Lads {} capture END: actual completed game frame at {}", name, output); }
                catch (Exception failure) { fail(name + " capture", failure); }
                finally { image.close(); }
            });
        } catch (Exception failure) { fail(name + " capture", failure); }
        if (chatCaptureStep == 1) {
            mc.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal("Lads chat QA: only this new line slides in"));
            chatCaptureAt = System.nanoTime() + 100_000_000L;
        }
    }
    /** The Lads title screen as players see it (26.x native-title), once the title checks ran and before the world opens. */
    private static void renderTitleCapture(RenderTarget target) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || failed || opened || titleCaptureStarted || titleSince == 0 || System.nanoTime() - titleSince < 3_000_000_000L
            || !NativeMenuAccessProbe.titleChecked() || !(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) return;
        // The layout is stable: no widget keeps being re-added (FancyMenu/Drippy re-add missing tools on every frame).
        if (titleChildren < 0) { titleChildren = mc.screen.children().size(); titleChildrenFrame = frames; return; }
        if (frames < titleChildrenFrame + 3) return;
        titleCaptureStarted = true;
        try {
            if (mc.screen.children().size() != titleChildren)
                throw new IllegalStateException("The Lads title keeps changing: " + titleChildren + " -> " + mc.screen.children().size() + " children in 3 frames");
            Path output = screenshot("native-title-");
            Screenshot.takeScreenshot(target, image -> {
                try {
                    image.writeToFile(output);
                    LOGGER.info("Lads title capture END: 3 passed, 0 failed; a stable Lads title; actual completed title frame at {}", output);
                    titleCaptured = true;
                } catch (Exception failure) { fail("title capture", failure); }
                finally { image.close(); }
            });
        } catch (Exception failure) { fail("title capture", failure); }
    }
    private static Path screenshot(String prefix) throws IOException {
        Path folder = gameDirectory.resolve("screenshots");
        Files.createDirectories(folder);
        if (!folder.toRealPath().startsWith(gameDirectory)) throw new IOException("QA screenshot folder is outside the isolated game directory");
        return folder.resolve(prefix + System.currentTimeMillis() + ".png");
    }
    private static void updateMenuCapture(Minecraft mc, long now) {
        if (menuCaptureFinished) { finishMenuCapture(mc, menuCaptureFailure); return; }
        if (hudProbe != null) hudProbe.tick();
        if (mc.level == null || mc.player == null || mc.player.isDeadOrDying() || mc.screen != menuScreen) {
            finishMenuCapture(mc, new IllegalStateException("The requested QA menu was replaced before capture by " + (mc.screen == null ? "no screen" : mc.screen.getClass().getName())));
        } else if (now - menuOpenedAt > 30_000_000_000L) {
            finishMenuCapture(mc, new IllegalStateException("The requested QA menu did not finish rendering/readback within 30 seconds"));
        }
    }
    private static void renderMenuCapture(RenderTarget target) {
        Minecraft mc = Minecraft.getInstance();
        // worldReady intentionally requires screen == null; this path instead requires our exact real menu.
        if (!active() || failed || menuScreen == null || menuCaptureStarted || mc.screen != menuScreen
            || mc.getOverlay() != null || mc.level == null || mc.player == null || mc.player.isDeadOrDying()) return;
        long now = System.nanoTime();
        if (menuFirstFrame == 0) menuFirstFrame = now;
        menuFrames++;
        if (hudProbe != null && !hudProbe.readyForCapture()) return;
        if (menuFrames < 2 || now - menuFirstFrame < 1_500_000_000L) return;
        menuCaptureStarted = true;
        try {
            menuOutput = screenshot("native-" + captureKind.toLowerCase(java.util.Locale.ROOT) + "-");
            Path output = menuOutput;
            Screenshot.takeScreenshot(target, image -> {
                try { image.writeToFile(output); }
                catch (Exception failure) { menuCaptureFailure = failure; }
                finally { image.close(); menuCaptureFinished = true; }
            });
        } catch (Exception failure) { menuCaptureFailure = failure; menuCaptureFinished = true; }
    }
    private static void finishMenuCapture(Minecraft mc, Throwable failure) {
        if (menuScreen == null) return;
        if (failure == null && "mods".equals(captureKind)
            && !(menuScreen instanceof LadsSettingsScreen12111 mods && mods.ui().isModsViewOpen()))
            failure = new IllegalStateException("The Installed mods view was not open when its frame was captured");
        if (failure == null && CHAIN.contains(captureKind)) {
            // The 26.x chain's frames that exist here (U4): pause, Essential & extras and Essential's relocated Settings,
            // packs, controls, then the Lads menu and its Installed mods view.
            if ("menu".equals(captureKind))
                LOGGER.info("Lads menu capture END: 1 passed, 0 failed; {} completed frames; actual framebuffer at {}", menuFrames, menuOutput);
            else LOGGER.info("Lads {} capture END: 1 passed, 0 failed; {} completed frames; actual framebuffer at {}", captureKind, menuFrames, menuOutput);
            try {
                Screen next = switch (captureKind) {
                    case "pause" -> packsScreen(mc);
                    case "packs" -> new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(null, mc.options);
                    case "controls" -> new LadsSettingsScreen12111(null);
                    case "menu" -> { var view = new LadsSettingsScreen12111(null); view.ui().openModule("Chat"); yield view; }
                    default -> { var view = new LadsSettingsScreen12111(null); view.ui().openMods(); yield view; }
                };
                captureKind = switch (captureKind) {
                    case "pause" -> "packs";
                    case "packs" -> "controls";
                    case "controls" -> "menu";
                    case "menu" -> "chat";
                    default -> "mods";
                };
                menuOpenedAt = System.nanoTime(); menuFirstFrame = 0; menuFrames = 0;
                menuCaptureStarted = false; menuCaptureFinished = false; menuCaptureFailure = null; menuOutput = null;
                // Controls is swapped for the native Lads controls screen on the way in: capture what is really shown.
                mc.setScreen(next);
                menuScreen = mc.screen;
                return;
            } catch (Exception chainFailure) { failure = chainFailure; }
        }
        if (mc.screen == menuScreen) mc.setScreen(previousScreen);
        menuScreen = null; previousScreen = null;
        if (hudProbe != null) {
            try { hudProbe.close(); }
            catch (Exception cleanupFailure) { if (failure == null) failure = cleanupFailure; else failure.addSuppressed(cleanupFailure); }
            finally { hudProbe = null; }
        }
        if (failure == null) {
            LOGGER.info("Lads {} capture END: 1 passed, 0 failed; {} completed frames; actual framebuffer at {}",
                "mods".equals(captureKind) ? "mods view" : captureKind, menuFrames, menuOutput);
        } else {
            LOGGER.error("Lads " + captureKind + " capture FAILED", failure);
            fail("menu screenshot", failure);
        }
    }
    private static Screen packsScreen(Minecraft mc) {
        return new net.minecraft.client.gui.screens.packs.PackSelectionScreen(mc.getResourcePackRepository(), repository -> {},
            mc.getResourcePackDirectory(), net.minecraft.network.chat.Component.literal("Resource packs"));
    }
    private static net.minecraft.client.gui.components.Button button(Screen screen, String label) {
        for (var child : screen.children())
            if (child instanceof net.minecraft.client.gui.components.Button button && button.getMessage().getString().equals(label)) return button;
        return null;
    }
    public static boolean worldReady() {
        Minecraft mc = Minecraft.getInstance();
        return active() && opened && !failed && mc != null && mc.level != null && mc.player != null
            && !mc.player.isDeadOrDying() && mc.screen == null && mc.getOverlay() == null && !mc.isPaused();
    }
    /** Used around Options.save so the QA-only pause override cannot reach options.txt. */
    public static boolean originalPauseOnLostFocus() { return originalPause; }
    public static void close() {
        if (!verified || closing) return;
        closing = true;
        syntheticInput = false;
        NativeMenuAccessProbe.restore();
        Minecraft mc = Minecraft.getInstance();
        if (menuScreen != null && mc.screen == menuScreen) mc.setScreen(previousScreen);
        menuScreen = null; previousScreen = null;
        if (hudProbe != null) { try { hudProbe.close(); } finally { hudProbe = null; } }
        mc.options.pauseOnLostFocus = originalPause;
    }
    private static void fail(String stage, Throwable failure) {
        failed = true;
        LOGGER.error("Lads auto-world QA FAILED: " + stage, failure);
    }
}
