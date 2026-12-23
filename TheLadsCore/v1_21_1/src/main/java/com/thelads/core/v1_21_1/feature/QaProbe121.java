package com.thelads.core.v1_21_1.feature;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.config.Option;
import com.thelads.core.v1_21_1.gui.DraggableHudScreen121;
import com.thelads.core.v1_21_1.gui.LadsSettingsScreen121;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * QA-only probe infrastructure for 1.21.1 (plain Fabric and Zero SMP through Connector). Inert unless the harness sets
 * {@code -Dthelads.verifyAutoWorld=true} and/or {@code -Dthelads.qaScript=<file>}, and then only inside a game folder under
 * {@code artifacts/verification}. It
 * <ul>
 * <li>reaches the title screen, photographs it, then opens (creating on first use) the superflat peaceful QA world
 *     {@link #save} and photographs it ("Lads auto-world QA READY", "Lads world capture END: 1 passed, 0 failed");</li>
 * <li>runs a script file, one step per line, and logs "Lads qa script END: N passed, M failed" (see the README beside the
 *     Verification harness for the syntax);</li>
 * <li>stops the game when the harness writes {@code .lads-qa-stop} into the game folder.</li>
 * </ul>
 * Screenshots go to {@code <game folder>/screenshots/<name>.png}, read straight from the main render target.
 */
public final class QaProbe121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    /** The QA world's folder name: -Dthelads.qaWorld (the harness gives each QA game folder its own), else LadsQA-<game folder name>. */
    public static String save = "LadsQA-1_20_1";
    private static final long TITLE_TIMEOUT = 300_000_000_000L, WORLD_TIMEOUT = 150_000_000_000L;
    private static final boolean JOIN = Boolean.getBoolean("thelads.qaJoin");
    /** -Dthelads.qaRejoin (shader toggle QA): the launcher's relaunch put the game straight back into its world (quick play); the script starts there. */
    private static final boolean REJOIN = Boolean.getBoolean("thelads.qaRejoin");
    private static int joinTicks;

    private enum Phase { TITLE, LOADING, SETUP, SCRIPT, DONE }

    private static boolean registered, active, failed, autoWorld, worldOpened, scriptStarted, scriptDone, titleShot;
    private static Phase phase = Phase.TITLE;
    private static Path gameDir;
    private static long phaseSince, nextStopCheck;
    private static int titleTicks, setupTicks, waitTicks, index, passed, failedSteps, confirmTicks, barWaits;
    private static boolean barShotDone;
    /** "hold tab": MouseHandler.grabMouse resets every key to the keyboard (KeyMapping.setAll), so the held list key is set again each tick. */
    private static boolean holdTab;
    private static String pendingShot;
    private static List<String[]> steps = new ArrayList<>();
    private static final List<InputConstants.Key> releaseNext = new ArrayList<>();
    /** Lanes' own long QA routines, run as script steps: "verb args" calls the routine every tick until it returns true. */
    private static final java.util.Map<String, java.util.function.Predicate<String[]>> routines = new java.util.HashMap<>();
    private static java.util.function.Predicate<String[]> routine;
    private static String[] routineStep;
    private static int reloadsLeft;
    private static java.util.concurrent.CompletableFuture<Void> reloadFuture;

    /** "reload N" routine: reloads the resource packs N times, each one started the tick after the last finished. */
    private static boolean reloadStep(String[] step) {
        Minecraft mc = Minecraft.getInstance();
        if (reloadFuture != null) {
            if (!reloadFuture.isDone()) return false;
            reloadFuture = null;
        }
        if (reloadsLeft <= 0) return true;
        reloadsLeft--;
        LOGGER.info("Lads qa reload: {} more after this one", reloadsLeft);
        reloadFuture = mc.reloadResourcePacks();
        return false;
    }

    private QaProbe121() {}

    /** Client init: nothing is registered unless a QA flag is set. */
    public static void register() {
        if (registered) return;
        autoWorld = Boolean.getBoolean("thelads.verifyAutoWorld");
        String script = (System.getProperty("thelads.qaScript") != null ? System.getProperty("thelads.qaScript") : System.getenv("LADS_QA_SCRIPT"));
        if (!autoWorld && (script == null || script.isBlank())) return;
        registered = true;
        Release113Qa121.register();
        ClientLifecycleEvents.CLIENT_STARTED.register(QaProbe121::begin);
        ClientTickEvents.START_CLIENT_TICK.register(QaProbe121::tick);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { if (holdTab) mc.options.keyPlayerList.setDown(true); });
    }

    /** A script verb for a lane's own routine (ticked until it returns true; an exception fails the step). */
    public static void registerStep(String verb, java.util.function.Predicate<String[]> routine) { routines.put(verb.toLowerCase(Locale.ROOT), routine); }

    /** True while the QA probe drives this game. */
    public static boolean active() { return active && !failed; }

    /** Lads input rules need a focused window; QA windows are never activated, so probes count as focused. */
    public static boolean windowActive() { return Minecraft.getInstance().isWindowActive() || active(); }

    private static void begin(Minecraft mc) {
        try {
            gameDir = FabricLoader.getInstance().getGameDir().toRealPath();
            String normalized = gameDir.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
            if (!normalized.contains("/artifacts/verification/"))
                throw new IOException("QA probes run only in a folder under artifacts/verification, not " + gameDir);
            mc.options.pauseOnLostFocus = false;
            save = System.getProperty("thelads.qaWorld", "LadsQA-" + gameDir.getFileName().toString().replace('.', '_').replaceAll("[^A-Za-z0-9_-]", "_"));
            active = true;
            phaseSince = System.nanoTime();
            String script = (System.getProperty("thelads.qaScript") != null ? System.getProperty("thelads.qaScript") : System.getenv("LADS_QA_SCRIPT"));
            if (script != null && !script.isBlank()) steps = parse(Path.of(script));
            LOGGER.info("Lads auto-world QA BEGIN: game folder {}; world {}; script steps {}", gameDir, autoWorld ? save : "(none: title only)", steps.size());
        } catch (Exception e) {
            fail("start", e);
        }
    }

    // ---- state machine ----------------------------------------------------------------------------------------------

    private static void tick(Minecraft mc) {
        if (!active || failed) return;
        com.thelads.core.client.qa.QaHeap.sample(mc.getFps());
        long now = System.nanoTime();
        if (now >= nextStopCheck) {
            nextStopCheck = now + 250_000_000L;
            if (Files.isRegularFile(gameDir.resolve(".lads-qa-stop"))) {
                LOGGER.info("Lads auto-world QA STOP: graceful stop request received");
                active = false;
                mc.stop();
                return;
            }
        }
        mc.options.pauseOnLostFocus = false;
        String barShot = com.thelads.core.client.qa.QaProgress.finalShot(); // QA progress bar: its final state, photographed a moment after the run is done
        if (barShot != null) try { shot(mc, barShot); barShotDone = true; LOGGER.info("Lads QA bar final state: screenshots/{}.png", barShot); } catch (Exception ignored) { }
        try {
            for (InputConstants.Key key : releaseNext) KeyMapping.set(key, false);
            releaseNext.clear();
            switch (phase) {
                case TITLE -> title(mc, now);
                case LOADING -> loading(mc, now);
                case SETUP -> setup(mc);
                case SCRIPT -> script(mc);
                case DONE -> { }
            }
        } catch (Exception e) {
            fail(phase.name().toLowerCase(Locale.ROOT), e);
        }
    }

    private static void title(Minecraft mc, long now) throws Exception {
        if (REJOIN) {
            if (now - phaseSince > TITLE_TIMEOUT) throw new IllegalStateException("not back in the world within 300 s; screen=" + describeScreen(mc));
            if (mc.level == null || mc.player == null || mc.screen != null || mc.getOverlay() != null || mc.player.tickCount < 60 || !mc.levelRenderer.hasRenderedAllSections()) return;
            LOGGER.info("Lads auto-world QA READY: rejoined the world through the launcher's quick play");
            phase = Phase.SCRIPT;
            return;
        }
        // -Dthelads.qaJoin (Zero SMP "Auto-join server" QA, aimed at a closed local port): the game leaves the title for the connect screen at once.
        if (JOIN && (mc.screen instanceof net.minecraft.client.gui.screens.ConnectScreen || mc.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen)) {
            if (++joinTicks == 40) {
                shot(mc, "qa-join");
                LOGGER.info("Lads qa join screen: {} photographed (screenshots/qa-join.png)", mc.screen.getClass().getSimpleName());
            }
            return;
        }
        if (mc.level != null && mc.player != null && mc.screen == null && mc.player.tickCount >= 20) {
            LOGGER.info("Lads auto-world QA READY: joined server/world alive and unpaused");
            phase = Phase.SCRIPT;
            return;
        }
        // Supplementaries opens a welcome screen over the title when part of the pack is missing (QA subsets): leave it so the script can start.
        if (mc.getOverlay() == null && mc.screen != null && mc.screen.getClass().getSimpleName().equals("WelcomeMessageScreen")) mc.setScreen(new TitleScreen());
        if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) {
            titleTicks = 0;
            if (now - phaseSince > TITLE_TIMEOUT) throw new IllegalStateException("no title screen within 300 s; screen=" + describeScreen(mc));
            return;
        }
        titleTicks++;
        if (titleTicks == 60 && !titleShot) {
            titleShot = true;
            shot(mc, "qa-title");
            LOGGER.info("Lads auto-world QA TITLE: title screen reached and photographed (screenshots/qa-title.png)");
        }
        if (titleTicks < 65) return;
        if (!autoWorld) {
            phase = Phase.SCRIPT; // title-only script
            return;
        }
        openOrCreate(mc);
        phase = Phase.LOADING;
        phaseSince = now;
    }

    private static void openOrCreate(Minecraft mc) {
        worldOpened = true;
        // -Dthelads.qaServer=host:port (harness LADS_VERIFY_SERVER_WORLD): the shared LadsQA server; the harness moves the player to its lane world.
        String server = System.getProperty("thelads.qaServer");
        if (server != null) {
            LOGGER.info("Lads auto-world QA JOIN: shared QA server {}", server);
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), mc, net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(server),
                new net.minecraft.client.multiplayer.ServerData("LadsQA", server, net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null);
            return;
        }
        Path world = gameDir.resolve("saves").resolve(save);
        if (!Files.exists(world.resolve("level.dat"))) {
            LOGGER.info("Lads auto-world QA CREATE: {} (new superflat, peaceful, survival, cheats on)", save);
            LevelSettings settings = new LevelSettings(save, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(save, settings, new WorldOptions(135L, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
        } else {
            LOGGER.info("Lads auto-world QA OPEN: {}", save);
            mc.createWorldOpenFlows().openWorld(save, () -> mc.setScreen(new TitleScreen()));
        }
    }

    private static void loading(Minecraft mc, long now) {
        if (now - phaseSince > WORLD_TIMEOUT)
            throw new IllegalStateException("QA world not ready within 150 s; screen=" + describeScreen(mc));
        // A modded world asks before it opens (experimental settings, backup): in this sandboxed QA world the answer is always yes, once, and logged.
        if (mc.screen instanceof ConfirmScreen confirm) {
            if (++confirmTicks == 20) {
                LOGGER.info("Lads auto-world QA CONFIRM: '{}' screen answered yes (first button) in the sandbox QA world", confirm.getTitle().getString());
                try { shot(mc, "qa-confirm"); } catch (Exception ignored) { }
                for (var child : confirm.children()) if (child instanceof Button yes) { yes.onPress(); break; }
            }
            return;
        }
        confirmTicks = 0;
        if (mc.level == null || mc.player == null) return;
        if (mc.screen instanceof PauseScreen) mc.setScreen(null);
        if (mc.screen != null || mc.player.tickCount < 60 || !mc.levelRenderer.hasRenderedAllSections()) return;
        LOGGER.info("Lads auto-world QA READY: world {} loaded, alive, unpaused and screen-free; window focus not needed", save);
        phase = Phase.SETUP;
        setupTicks = 0;
    }

    /** Deterministic scene: day, clear weather, no day or weather cycle, then a baseline photograph. */
    private static void setup(Minecraft mc) throws Exception {
        setupTicks++;
        // On the shared QA server the harness sets these server-side with that server's gamerule names (QaServer.SetUpWorld).
        String[] commands = System.getProperty("thelads.qaServer") != null ? new String[0]
            : new String[] { "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false", "time set day", "weather clear" };
        if (setupTicks <= commands.length) {
            mc.player.connection.sendCommand(commands[setupTicks - 1]);
            return;
        }
        if (setupTicks < commands.length + 40) return;
        shot(mc, "qa-world-ready");
        LOGGER.info("Lads world capture END: 1 passed, 0 failed (screenshots/qa-world-ready.png)");
        phase = Phase.SCRIPT;
    }

    // ---- script -----------------------------------------------------------------------------------------------------

    private static void script(Minecraft mc) {
        if (steps.isEmpty()) {
            if (!scriptDone) { scriptDone = true; phase = Phase.DONE; com.thelads.core.client.qa.QaProgress.begin("1.21.1 QA world", 1); com.thelads.core.client.qa.QaProgress.step("world ready"); com.thelads.core.client.qa.QaProgress.done(); }
            return;
        }
        if (!scriptStarted) {
            scriptStarted = true;
            LOGGER.info("Lads qa script BEGIN: {} steps", steps.size());
            com.thelads.core.client.qa.QaProgress.begin("1.21.1 script", steps.size()); com.thelads.core.client.qa.QaProgress.slowAfter(600_000); // routines (HUD sequences) take minutes by design // QA progress bar: one bar step per script step (routine steps are one each)
        }
        if (waitTicks > 0) { waitTicks--; return; }
        if (routine != null) {
            try { if (!routine.test(routineStep)) return; }
            catch (Exception e) { stepFailed(String.join(" ", routineStep), e); }
            routine = null;
        }
        if (pendingShot != null) {
            String name = pendingShot;
            pendingShot = null;
            try { shot(mc, name); LOGGER.info("Lads qa shot: screenshots/{}.png", name); passed++; }
            catch (Exception e) { stepFailed("shot " + name, e); }
        }
        while (waitTicks == 0 && pendingShot == null && routine == null && index < steps.size()) {
            String[] step = steps.get(index++);
            LOGGER.info("Lads qa step {}/{}: {}", index, steps.size(), String.join(" ", step));
            com.thelads.core.client.qa.QaProgress.step(String.join(" ", step));
            try {
                run(mc, step);
                if (!step[0].equals("wait")) { if (waitTicks == 0) waitTicks = 1; }
                passed++;
                if (scriptDone) break;
            } catch (Exception e) {
                stepFailed(String.join(" ", step), e);
                waitTicks = 1;
            }
        }
        if (!scriptDone && waitTicks == 0 && pendingShot == null && routine == null && index >= steps.size()) {
            // QA progress bar: the run is done a moment before the END marker, so its final state is photographed before the harness stops the game.
            if (com.thelads.core.client.qa.QaProgress.on() && com.thelads.core.client.qa.QaProgress.running()) { com.thelads.core.client.qa.QaProgress.done(); barWaits = 0; return; }
            if (com.thelads.core.client.qa.QaProgress.on() && !barShotDone && ++barWaits < 100) return;
            scriptDone = true;
            phase = Phase.DONE;
            com.thelads.core.client.qa.QaProgress.done();
            LOGGER.info("Lads qa script END: {} passed, {} failed", passed, failedSteps);
            if (failedSteps > 0) LOGGER.error("Lads qa script FAILED: {} step(s) failed", failedSteps);
        }
    }

    private static void friendso(Minecraft mc) {
        var screen = new com.thelads.core.v1_21_1.social.FriendsScreen121(mc.screen);
        mc.setScreen(screen);
        screen.ui().setTab(com.thelads.core.client.social.ui.FriendsScreenLogic.Tab.ADD);
        screen.ui().setAddFriendInput("");
        long win = mc.getWindow().getWindow();
        int[] keys = new int[] { org.lwjgl.glfw.GLFW.GLFW_KEY_B, org.lwjgl.glfw.GLFW.GLFW_KEY_O, org.lwjgl.glfw.GLFW.GLFW_KEY_B, org.lwjgl.glfw.GLFW.GLFW_KEY_O };
        char[] chars = new char[] { 'B', 'o', 'b', 'o' };
        for (int i = 0; i < keys.length; i++) {
            mc.keyboardHandler.keyPress(win, keys[i], 0, org.lwjgl.glfw.GLFW.GLFW_PRESS, 0);
            ((com.thelads.core.v1_21_1.mixin.KeyboardHandlerQaInvoker) mc.keyboardHandler).ladsQaCharTyped(win, chars[i], 0);
            mc.keyboardHandler.keyPress(win, keys[i], 0, org.lwjgl.glfw.GLFW.GLFW_RELEASE, 0);
        }
        String val = screen.ui().addFriendInput();
        if (mc.screen != screen || !"Bobo".equals(val)) {
            throw new IllegalStateException("friendso failed: screen=" + mc.screen + " input='" + val + "'");
        }
        LOGGER.info("Lads 1.21.1 qa friendso: screen={} input='{}' open=true", mc.screen.getClass().getSimpleName(), val);
    }

    private static void stepFailed(String what, Exception e) {
        failedSteps++;
        com.thelads.core.client.qa.QaProgress.result(com.thelads.core.client.qa.QaProgress.Result.FAIL);
        LOGGER.error("Lads qa step FAILED: {}: {}", what, e.toString());
    }

    private static void run(Minecraft mc, String[] s) throws Exception {
        String verb = s[0];
        switch (verb) {
            case "wait" -> waitTicks = duration(arg(s, 1));
            case "cmd" -> { needWorld(mc); mc.player.connection.sendCommand(rest(s, 1).replaceFirst("^/", "")); }
            case "chat" -> { needWorld(mc); mc.player.connection.sendChat(rest(s, 1)); }
            case "shot" -> { pendingShot = arg(s, 1); waitTicks = 3; }
            case "screen" -> openScreen(mc, arg(s, 1).toLowerCase(Locale.ROOT));
            case "pointer" -> { // pointer x y: where a real mouse would be, in window pixels
                var mouse = (com.thelads.core.v1_21_1.game.misc.mixin.MouseAccess121) mc.mouseHandler;
                mouse.lads$xpos(Double.parseDouble(arg(s, 1)));
                mouse.lads$ypos(Double.parseDouble(arg(s, 2)));
            }
            case "keypress" -> mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), Integer.parseInt(arg(s, 1)), 0, 1, 0); // keypress <GLFW code>: 258 Tab
            case "focus" -> { // log the open screen's focused element
                var f = mc.screen.getFocused();
                LOGGER.info("Lads qa focus: {}", f == null ? "none" : f instanceof net.minecraft.client.gui.components.AbstractWidget w ? "'" + w.getMessage().getString() + "'" : f.getClass().getSimpleName());
            }
            case "gui" -> { mc.options.guiScale().set(Integer.parseInt(arg(s, 1))); mc.resizeDisplay(); } // the GUI scale, 0 = auto
            case "widgets" -> { // as on 26.x: every widget of the open screen, and which one is hovered
                var win = mc.getWindow();
                LOGGER.info("Lads qa widgets: screen={} gui={}x{} scale={} window={}x{}", mc.screen.getClass().getSimpleName(), mc.screen.width, mc.screen.height, win.getGuiScale(), win.getWidth(), win.getHeight());
                for (var c : mc.screen.children()) if (c instanceof net.minecraft.client.gui.components.AbstractWidget w)
                    LOGGER.info("Lads qa widget: {} '{}' x={} y={} w={} h={} active={} hovered={}", w.getClass().getSimpleName(), w.getMessage().getString(), w.getX(), w.getY(), w.getWidth(), w.getHeight(), w.active, w.isHovered());
            }
            case "press" -> pressButton(mc, rest(s, 1));
            case "key" -> pressKey(mc, arg(s, 1));
            case "hold" -> hold(mc, arg(s, 1), !"off".equalsIgnoreCase(s.length > 2 ? s[2] : "on"));
            case "click" -> { InputConstants.Key k = InputConstants.Type.MOUSE.getOrCreate(mouse(arg(s, 1))); KeyMapping.click(k); }
            case "hotbar" -> { needWorld(mc); mc.player.getInventory().selected = Math.max(0, Math.min(8, Integer.parseInt(arg(s, 1)) - 1)); }
            case "look" -> { needWorld(mc); mc.player.setYRot(Float.parseFloat(arg(s, 1))); mc.player.setXRot(Float.parseFloat(arg(s, 2))); }
            case "heap" -> com.thelads.core.client.qa.QaHeap.histogram(arg(s, 1), gameDir.resolve("lads-qa")); // heap <tag>: live-object class histogram after a full GC (soak)
            case "heapdump" -> com.thelads.core.client.qa.QaHeap.heapDump(arg(s, 1), gameDir.resolve("lads-qa")); // heapdump <tag>: live-object .hprof (GC-root paths)
            case "jfr" -> com.thelads.core.client.qa.QaHeap.jfr(arg(s, 1), arg(s, 2), gameDir.resolve("lads-qa")); // jfr start|stop <tag>
            case "fps" -> com.thelads.core.client.qa.QaHeap.fps(arg(s, 1), s.length > 2 ? s[2] : "fps"); // fps start|stop [tag]: average FPS in between
            case "sweep" -> { // every module and option toggled and read back, then the Anti-Ban gate; sweep [filter|gate]; later steps wait for it
                Minecraft game = Minecraft.getInstance(); // the button pass: which screen a button opened, closing it, the clipboard
                com.thelads.core.client.qa.FeatureSweepQa.screenName = () -> game.screen == null ? null : game.screen.getClass().getName();
                com.thelads.core.client.qa.FeatureSweepQa.closeScreen = () -> game.setScreen(null);
                com.thelads.core.client.qa.FeatureSweepQa.clipboard = () -> game.keyboardHandler.getClipboard();
                com.thelads.core.client.qa.FeatureSweepQa.start(rest(s, 1));
                routineStep = s;
                routine = stepArgs -> {
                    if (!com.thelads.core.client.qa.FeatureSweepQa.tick()) return false;
                    if (com.thelads.core.client.qa.FeatureSweepQa.failed() > 0) throw new IllegalStateException(com.thelads.core.client.qa.FeatureSweepQa.failed() + " sweep rows failed (Lads qa sweep FAIL)");
                    return true;
                };
            }
            case "module" -> module(arg(s, 1), s.length > 2 ? s[2] : "toggle");
            case "lookat", "bind", "fakeplayer", "fakemove", "mapzero", "safety", "state" -> { needWorld(mc); QaTce1Ext121.step(mc, s); }
            case "option" -> option(arg(s, 1), arg(s, 2), rest(s, 3));
            case "dump" -> dump(mc, s.length > 1 ? s[1].toLowerCase(Locale.ROOT) : "state", s.length > 2 ? s[2] : null);
            case "reload" -> { reloadsLeft = s.length > 1 ? Integer.parseInt(s[1]) : 1; routine = QaProbe121::reloadStep; routineStep = s; } // F3+T, N times back to back
            case "packs" -> { // select exactly these resource pack ids ("vanilla,file/a.zip") without a reload, or just list the selected ones
                var repository = mc.getResourcePackRepository();
                if (s.length > 1) repository.setSelected(java.util.Arrays.asList(arg(s, 1).split(",")));
                LOGGER.info("Lads qa packs: {}", repository.getSelectedIds());
            }
            case "hudcache" -> { // the 1.9.12 HUD cache on/off, to compare shots in one run
                com.thelads.core.v1_21_1.hud.HudCache121.off = "off".equalsIgnoreCase(arg(s, 1));
                LOGGER.info("Lads qa hudcache: {}", com.thelads.core.v1_21_1.hud.HudCache121.off ? "off" : "on");
            }
            case "ladsapi" -> com.thelads.core.client.ladsapi.LadsApiQa.recordProbe(s.length > 1 ? rest(s, 1) : ("step-" + index));
            case "ladsui" -> com.thelads.core.v1_21_1.ladsapi.ui.LadsApiUiQa121.step(mc, s);
            case "settings" -> {
                Screen current = mc.screen;
                LadsSettingsScreen121 screen = new LadsSettingsScreen121(current);
                mc.setScreen(screen);
                if (s.length > 1) screen.openModule(rest(s, 1));
            }
            case "disconnect" -> {
                if (mc.level != null) {
                    mc.level.disconnect();
                    if (mc.isLocalServer()) mc.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.translatable("menu.savingLevel")));
                    else mc.disconnect();
                }
                mc.setScreen(new TitleScreen());
            }
            case "connect" -> {
                String address = arg(s, 1);
                if (mc.level != null) {
                    mc.level.disconnect();
                    mc.disconnect();
                }
                net.minecraft.client.multiplayer.ServerData data = new net.minecraft.client.multiplayer.ServerData("QA", address, net.minecraft.client.multiplayer.ServerData.Type.OTHER);
                net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), mc, net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address), data, false, null);
            }
            case "modrow", "pseudo", "uidlg", "uirow", "screenrow", "screenverify", "hudrow", "hudcheck", "hudoff", "keyrow", "keyverify", "chatlink" -> QaAreaA121.step(mc, s); // weekly-maintenance area A rows
            case "srv" -> ServerListQa121.step(mc, s);
            case "friendso" -> friendso(mc);
            case "textui" -> { if ("tab".equals(arg(s, 1))) ((com.thelads.core.v1_21_1.social.FriendsScreen121) mc.screen).ui().setTab(com.thelads.core.client.social.ui.FriendsScreenLogic.Tab.valueOf(arg(s, 2).toUpperCase(Locale.ROOT))); else if (!com.thelads.core.client.qa.SocialQa.step(s, 1)) throw new IllegalArgumentException("textui: " + arg(s, 1)); } // sidebar, best, pin, party
            case "titlelayout" -> com.thelads.core.modules.TitleScreenModule.toggleLayout();
            case "titlepanorama" -> com.thelads.core.modules.TitleScreenModule.setPanorama(!"off".equals(arg(s, 1)));
            case "panoramaversion" -> {
                var mod = ModuleManager.getInstance().getModule("TitleScreen");
                if (mod != null && mod.getOption(com.thelads.core.modules.TitleScreenModule.PANORAMA_VERSION) instanceof com.thelads.core.config.DropdownOption opt) {
                    opt.select(arg(s, 1));
                    com.thelads.core.config.ConfigManager.save();
                }
            }
            case "wintitle" -> {
                new Thread(() -> {
                    try {
                        Process p = new ProcessBuilder("powershell", "-NoProfile", "-Command",
                            "Get-Process java* | Select MainWindowTitle | ForEach-Object { $_.MainWindowTitle } | Where-Object { $_ }").redirectErrorStream(true).start();
                        String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
                        p.waitFor();
                        LOGGER.info("Lads qa wintitle: {}", out);
                    } catch (Exception e) {
                        LOGGER.error("Lads qa wintitle err: {}", e.toString());
                    }
                }, "LadsQaWinTitle").start();
                waitTicks = 25;
            }
            case "seedshots" -> {
                com.thelads.core.client.qa.QaScreenshotFixtures.seed(gameDir);
                var sv = com.thelads.core.v1_21_1.feature.screenshots.ScreenshotViewer121.getInstance();
                if (sv != null) {
                    sv.getConfig().put(com.thelads.core.v1_21_1.feature.screenshots.config.ScreenshotViewerOptions.SCREENSHOTS_FOLDER, gameDir.resolve("screenshots").toFile());
                }
            }
            case "restoreshots" -> com.thelads.core.client.qa.QaScreenshotFixtures.restore(gameDir);
            case "assertshots" -> {
                List<String> names = com.thelads.core.client.qa.QaScreenshotFixtures.extractManageScreenNames(mc.screen);
                com.thelads.core.client.qa.QaScreenshotFixtures.assertNewestFirst(names);
                LOGGER.info("Lads 1.21.1 qa newest-first: {}", names);
            }
            case "log" -> LOGGER.info("Lads qa log: {}", rest(s, 1));
            case "account" -> { // account <offline name> | account ms <name>: the switcher open and that account clicked
                if (!(mc.screen instanceof com.thelads.core.v1_21_1.gui.AccountSwitcherScreen121)) mc.setScreen(new com.thelads.core.v1_21_1.gui.AccountSwitcherScreen121(mc.screen));
                com.thelads.core.client.auth.AccountSwitcherScreen ui = ((com.thelads.core.v1_21_1.gui.AccountSwitcherScreen121) mc.screen).ui();
                if (arg(s, 1).equals("ms")) { var ms = new com.thelads.core.client.auth.LadsAccount(arg(s, 2), "069a79f444e94726a5befca90e38aaf5", "microsoft", "0"); ui.getAccounts().add(ms); ui.selectAccount(ms); }
                else ui.addOfflineAccount(arg(s, 1));
            }
            case "session" -> LOGGER.info("Lads qa session: name={} uuid={} api={} keys={} screen={} status={}", mc.getUser().getName(), mc.getUser().getProfileId(), mc.getProfileKeyPairManager().getClass().getSimpleName(),
                mc.getReportingContext().getClass().getSimpleName(), mc.screen == null ? "none" : mc.screen.getClass().getSimpleName(),
                mc.screen instanceof com.thelads.core.v1_21_1.gui.AccountSwitcherScreen121 a ? a.ui().getStatusMessage() : "");
            case "static" -> { // a public static field of another mod (Quark's Hotbar Changer only opens in a focused window; QA windows never are)
                var field = Class.forName(arg(s, 1), true, Thread.currentThread().getContextClassLoader()).getField(arg(s, 2));
                Class<?> type = field.getType();
                field.set(null, type == boolean.class ? (Object) Boolean.valueOf(arg(s, 3)) : type == int.class ? (Object) Integer.valueOf(arg(s, 3)) : Float.valueOf(arg(s, 3)));
                LOGGER.info("Lads qa static: {}.{} = {}", arg(s, 1), arg(s, 2), field.get(null));
            }
            case "posetrace" -> com.thelads.core.v1_21_1.hud.ForgeOverlays121.traceFrames = s.length > 1 ? Integer.parseInt(s[1]) : 2; // Zero SMP: log each overlay's pose
            case "keymods" -> { // the key binds screen's helper: Forge's key modifiers on Zero SMP (Shift + key)
                var platform = com.thelads.core.v1_21_1.embedded.controlling.platform.Services.PLATFORM;
                LOGGER.info("Lads qa keymods: {} shiftIsModifier={} kIsModifier={} shiftDown={}", platform.getClass().getSimpleName(),
                    platform.isKeyCodeModifier(InputConstants.getKey("key.keyboard.left.shift")), platform.isKeyCodeModifier(InputConstants.getKey("key.keyboard.k")),
                    net.minecraft.client.gui.screens.Screen.hasShiftDown());
            }
            case "keyselect" -> { // the open Lads key binds screen waits for a new key for this binding, as after a click on its button
                if (!(mc.screen instanceof com.thelads.core.v1_21_1.embedded.controlling.client.NewKeyBindsScreen screen)) throw new IllegalStateException("keyselect: the key binds screen is not open (" + mc.screen + ")");
                screen.selectedKey = java.util.Arrays.stream(mc.options.keyMappings).filter(m -> m.getName().equals(arg(s, 1))).findFirst().orElseThrow();
            }
            case "keylog" -> { // a binding as the game shows it (Forge: "Shift + K")
                KeyMapping mapping = java.util.Arrays.stream(mc.options.keyMappings).filter(m -> m.getName().equals(arg(s, 1))).findFirst().orElseThrow();
                LOGGER.info("Lads qa keylog: {} = {}", mapping.getName(), mapping.getTranslatedKeyMessage().getString());
            }
            case "spworld" -> { // own world per version: the rig shares saves, and 26.3 writes qa_b1_sp in a format 1.21.1 cannot read
                save = "qa_b1_sp_121";
                openOrCreate(mc);
            }
            case "world" -> routine = stepArgs -> mc.level != null && mc.player != null && mc.player.tickCount >= 20;
            case "rmspworld" -> {
                Path sp = gameDir.resolve("saves").resolve("qa_b1_sp_121");
                if (Files.exists(sp)) {
                    try (var stream = Files.walk(sp)) {
                        for (Path p : stream.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
                    }
                }
            }
            case "quit" -> {
                LOGGER.info("Lads qa quit requested");
                scriptDone = true;
                phase = Phase.DONE;
                com.thelads.core.client.qa.QaProgress.done();
                LOGGER.info("Lads qa script END: {} passed, {} failed", passed + 1, failedSteps);
                mc.stop();
            }
            default -> {
                if (!routines.containsKey(verb)) throw new IllegalArgumentException("unknown step '" + verb + "'");
                routine = routines.get(verb);
                routineStep = s;
            }
        }
    }

    private static List<String[]> parse(Path file) throws IOException {
        List<String[]> out = new ArrayList<>();
        for (String raw : Files.readAllLines(file)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            List<String> tokens = new ArrayList<>();
            StringBuilder cur = new StringBuilder();
            boolean quoted = false, any = false;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '"') { quoted = !quoted; any = true; }
                else if (Character.isWhitespace(c) && !quoted) { if (cur.length() > 0 || any) { tokens.add(cur.toString()); cur.setLength(0); any = false; } }
                else cur.append(c);
            }
            if (cur.length() > 0 || any) tokens.add(cur.toString());
            tokens.set(0, tokens.get(0).toLowerCase(Locale.ROOT));
            out.add(tokens.toArray(new String[0]));
        }
        return out;
    }

    private static String arg(String[] s, int i) {
        if (i >= s.length) throw new IllegalArgumentException("'" + s[0] + "' needs argument " + i);
        return s[i];
    }

    private static String rest(String[] s, int from) { return String.join(" ", java.util.Arrays.copyOfRange(s, Math.min(from, s.length), s.length)); }

    /** "40" = 40 ticks (20 per second); "2s" = 2 seconds; "500ms". */
    public static int duration(String v) {
        v = v.toLowerCase(Locale.ROOT);
        if (v.endsWith("ms")) return Math.max(1, Integer.parseInt(v.substring(0, v.length() - 2)) / 50);
        if (v.endsWith("s")) return Math.max(1, (int) Math.round(Double.parseDouble(v.substring(0, v.length() - 1)) * 20));
        return Math.max(1, Integer.parseInt(v));
    }

    private static void needWorld(Minecraft mc) {
        if (mc.player == null || mc.level == null) throw new IllegalStateException("not in a world");
    }

    private static int mouse(String v) {
        return switch (v.toLowerCase(Locale.ROOT)) { case "left" -> 0; case "right" -> 1; case "middle" -> 2; default -> throw new IllegalArgumentException("mouse button " + v); };
    }

    /** "press <label>": the visible button of the open screen with that label (case-insensitive), through its own onPress. */
    /** The visible button labelled exactly {@code label} (any case), else the first active one whose label contains it. */
    private static void pressButton(Minecraft mc, String label) {
        if (mc.screen != null) {
            String wanted = label.toLowerCase(Locale.ROOT);
            Button partial = null;
            for (var child : mc.screen.children())
                if (child instanceof Button button && button.visible) {
                    String text = button.getMessage().getString().toLowerCase(Locale.ROOT);
                    if (text.equals(wanted)) { button.onPress(); return; }
                    if (partial == null && button.active && text.contains(wanted)) partial = button;
                }
            if (partial != null) { partial.onPress(); return; }
            if (com.thelads.core.v1_21_1.gui.ShaderToggleScreen121.pressForQa(mc.screen, label)) return; // drawn by a screen event, not a child
        }
        throw new IllegalStateException("no button '" + label + "' on " + describeScreen(mc));
    }

    private static void openScreen(Minecraft mc, String name) {
        Screen current = mc.screen;
        switch (name) {
            case "none", "close" -> mc.setScreen(null);
            case "title" -> mc.setScreen(new TitleScreen());
            case "pause" -> { needWorld(mc); mc.setScreen(new PauseScreen(true)); }
            case "options" -> mc.setScreen(new OptionsScreen(current, mc.options));
            case "video" -> mc.setScreen(new VideoSettingsScreen(current, mc, mc.options));
            case "controls" -> mc.setScreen(new ControlsScreen(current, mc.options));
            case "lads", "settings" -> mc.setScreen(new LadsSettingsScreen121(current));
            case "friends" -> mc.setScreen(new com.thelads.core.v1_21_1.social.FriendsScreen121(current));
            case "screenshots" -> com.thelads.core.v1_21_1.feature.screenshots.ScreenshotViewer121.openFromMenu(current);
            case "hud", "hudeditor" -> mc.setScreen(new DraggableHudScreen121(current));
            case "inventory" -> { needWorld(mc); mc.setScreen(new InventoryScreen(mc.player)); }
            case "chat" -> mc.setScreen(new ChatScreen(""));
            case "multiplayer" -> { localServersOnly(mc); mc.setScreen(new JoinMultiplayerScreen(current)); }
            case "singleplayer", "worlds" -> mc.setScreen(new SelectWorldScreen(current));
            case "createworld" -> CreateWorldScreen.openFresh(mc, current);
            case "language" -> mc.setScreen(new LanguageSelectScreen(current, mc.options, mc.getLanguageManager()));
            case "packs" -> mc.setScreen(new PackSelectionScreen(mc.getResourcePackRepository(), mc.options::updateResourcePacks,
                mc.getResourcePackDirectory(), Component.translatable("resourcePack.title")));
            case "mods" -> mc.setScreen(modsScreen(current));
            default -> throw new IllegalArgumentException("unknown screen '" + name
                + "' (none title pause options video controls lads hud inventory chat multiplayer singleplayer createworld language packs mods)");
        }
    }

    /** The loader's own mod list: Forge's Mods screen (Zero SMP), else Mod Menu's. */
    private static Screen modsScreen(Screen parent) {
        for (String name : new String[] {"net.minecraftforge.client.gui.ModListScreen", "com.terraformersmc.modmenu.gui.ModsScreen"}) {
            try {
                return (Screen) Class.forName(name).getConstructor(Screen.class).newInstance(parent);
            } catch (ClassNotFoundException absent) {
                // the other loader's
            } catch (ReflectiveOperationException failed) {
                throw new IllegalStateException(name + " could not be opened", failed);
            }
        }
        throw new IllegalStateException("no mod list screen (neither Forge's nor Mod Menu's)");
    }

    /**
     * Rule 5 of the QA brief: the Multiplayer screen pings every listed server, so it only opens on a list of local entries (and our own
     * network, which the game pins on every list load). An
     * empty QA list gets two local ones (nothing listens there) so the list has rows to photograph.
     */
    private static void localServersOnly(Minecraft mc) {
        ServerList list = new ServerList(mc);
        list.load();
        for (int i = 0; i < list.size(); i++) {
            String ip = list.get(i).ip.toLowerCase(Locale.ROOT);
            if (!com.thelads.core.client.HypixelSafetyManager.isOwnOrLocal(ip)) throw new IllegalStateException("refusing to open Multiplayer: the QA server list has a non-local, non-Lads entry '" + ip + "'");
        }
        if (list.size() == 0) {
            list.add(new ServerData("QA Local 1", "127.0.0.1:25599", ServerData.Type.OTHER), false);
            list.add(new ServerData("QA Local 2", "localhost:25598", ServerData.Type.OTHER), false);
            list.save();
        }
    }

    /** Presses the first button of the open screen whose label contains the text (case-insensitive). */
    private static void pressKey(Minecraft mc, String name) {
        String n = name.toLowerCase(Locale.ROOT);
        switch (n) {
            case "f1" -> mc.options.hideGui = !mc.options.hideGui;
            case "f3" -> mc.getDebugOverlay().toggleOverlay();
            // As vanilla's KeyboardHandler does for F11.
            case "f11" -> { mc.getWindow().toggleFullScreen(); mc.options.fullscreen().set(mc.getWindow().isFullscreen()); }
            case "escape", "esc" -> { if (mc.screen != null) mc.screen.onClose(); else mc.pauseGame(false); }
            default -> {
                InputConstants.Key key = InputConstants.getKey("key.keyboard." + n);
                KeyMapping.set(key, true);
                KeyMapping.click(key);
                releaseNext.add(key);
            }
        }
    }

    private static void hold(Minecraft mc, String name, boolean down) {
        KeyMapping mapping = switch (name.toLowerCase(Locale.ROOT)) {
            case "forward" -> mc.options.keyUp; case "back" -> mc.options.keyDown; case "left" -> mc.options.keyLeft; case "right" -> mc.options.keyRight;
            case "jump" -> mc.options.keyJump; case "sneak" -> mc.options.keyShift; case "sprint" -> mc.options.keySprint;
            case "attack" -> mc.options.keyAttack; case "use" -> mc.options.keyUse; case "tab" -> mc.options.keyPlayerList;
            default -> throw new IllegalArgumentException("hold: forward back left right jump sneak sprint attack use tab");
        };
        mapping.setDown(down);
        if (mapping == mc.options.keyPlayerList) {
            holdTab = down;
            com.thelads.core.client.qa.QaProgress.hide(down); // both sit at the top
        }
    }

    private static Module findModule(String name) {
        for (Module m : ModuleManager.getInstance().getModules()) if (m.getName().equalsIgnoreCase(name)) return m;
        throw new IllegalArgumentException("no module '" + name + "'");
    }

    private static void module(String name, String mode) {
        Module m = findModule(name);
        switch (mode.toLowerCase(Locale.ROOT)) {
            case "on" -> m.setEnabled(true);
            case "off" -> m.setEnabled(false);
            case "toggle" -> m.toggle();
            default -> throw new IllegalArgumentException("module mode on|off|toggle");
        }
        LOGGER.info("Lads qa module: {} enabled={}", m.getName(), m.isEnabled());
    }

    private static void option(String module, String option, String json) {
        Module m = findModule(module);
        Option o = m.getOption(option);
        if (o == null) throw new IllegalArgumentException("module " + m.getName() + " has no option '" + option + "'");
        JsonElement value;
        try { value = JsonParser.parseString(json); } catch (Exception e) { value = JsonParser.parseString("\"" + json + "\""); }
        o.load(value);
        LOGGER.info("Lads qa option: {}.{} = {}", m.getName(), option, o.save());
    }

    public static void dump(Minecraft mc, String what, String filter) {
        if (what.equals("modules") || what.equals("all")) {
            for (Module m : ModuleManager.getInstance().getModules()) {
                if (filter != null && !m.getName().toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))) continue;
                StringBuilder options = new StringBuilder();
                for (Option o : m.getOptions()) options.append(o.getName()).append('=').append(o.save()).append("; ");
                LOGGER.info("Lads qa dump module: {} enabled={} support={} options: {}", m.getName(), m.isEnabled(), ModuleSupport.support(m.getName()), options);
            }
        }
        if (what.equals("state") || what.equals("all")) {
            StringBuilder s = new StringBuilder("Lads qa dump state: screen=" + describeScreen(mc) + " fps=" + mc.fpsString
                + " window=" + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + " guiScale=" + mc.getWindow().getGuiScale()
                + " fov=" + mc.options.fov().get() + " hideGui=" + mc.options.hideGui + " debug=" + mc.getDebugOverlay().showDebugScreen()
                // Fullscreen as GLFW has it: owned by a monitor (exclusive) or a desktop window (borderless), and decorated or not.
                + " fullscreen=" + mc.getWindow().isFullscreen() + " ownedByMonitor=" + (org.lwjgl.glfw.GLFW.glfwGetWindowMonitor(mc.getWindow().getWindow()) != 0)
                + " decorated=" + (org.lwjgl.glfw.GLFW.glfwGetWindowAttrib(mc.getWindow().getWindow(), org.lwjgl.glfw.GLFW.GLFW_DECORATED) == org.lwjgl.glfw.GLFW.GLFW_TRUE));
            if (mc.player != null && mc.level != null) {
                s.append(" dimension=").append(mc.level.dimension().location())
                    .append(String.format(Locale.ROOT, " pos=%.2f,%.2f,%.2f yaw=%.1f pitch=%.1f", mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot(), mc.player.getXRot()))
                    .append(" health=").append(mc.player.getHealth()).append(" food=").append(mc.player.getFoodData().getFoodLevel())
                    .append(" gamemode=").append(mc.gameMode == null ? "?" : mc.gameMode.getPlayerMode().getName())
                    .append(" mainhand=").append(mc.player.getMainHandItem()).append(" effects=").append(mc.player.getActiveEffects().size())
                    .append(" dayTime=").append(mc.level.getDayTime()).append(" camera=").append(mc.options.getCameraType());
            }
            LOGGER.info(s.toString());
        }
        if (what.equals("inventory") && mc.player != null) { // the client's open menu and the item in every player inventory slot
            StringBuilder s = new StringBuilder("Lads qa dump inventory: menu=" + mc.player.containerMenu.getClass().getSimpleName() + "#" + mc.player.containerMenu.containerId);
            for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++)
                if (!mc.player.getInventory().getItem(i).isEmpty()) s.append(' ').append(i).append('=').append(mc.player.getInventory().getItem(i));
            LOGGER.info(s.toString());
            return;
        }
        if (!what.equals("modules") && !what.equals("state") && !what.equals("all")) throw new IllegalArgumentException("dump modules [filter] | state | inventory | all");
    }

    private static String describeScreen(Minecraft mc) { return mc.screen == null ? "none" : mc.screen.getClass().getSimpleName(); }

    // ---- screenshots ------------------------------------------------------------------------------------------------

    /** Writes the main render target (the last finished frame, GUI included) to screenshots/name.png or custom path. */
    static void shot(Minecraft mc, String name) throws IOException {
        Path p = Path.of(name.endsWith(".png") ? name : (name + ".png"));
        Path output = p.isAbsolute() ? p : (name.contains("/") || name.contains("\\") ? gameDir.resolve(p) : gameDir.resolve("screenshots").resolve(name + ".png"));
        Files.createDirectories(output.getParent());
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(output);
            if (!p.isAbsolute() && (name.startsWith("artifacts/") || name.startsWith("artifacts\\"))) {
                Path cwdOutput = Path.of("").toAbsolutePath().resolve(p);
                if (!cwdOutput.normalize().equals(output.normalize())) {
                    try {
                        Files.createDirectories(cwdOutput.getParent());
                        image.writeToFile(cwdOutput);
                    } catch (Throwable ignored) {}
                }
            }
        }
    }

    private static void fail(String where, Exception e) {
        failed = true;
        com.thelads.core.client.qa.QaProgress.result(com.thelads.core.client.qa.QaProgress.Result.FAIL);
        com.thelads.core.client.qa.QaProgress.done();
        LOGGER.error("Lads auto-world QA FAILED: {}: {}", where, e.toString(), e);
    }
}
