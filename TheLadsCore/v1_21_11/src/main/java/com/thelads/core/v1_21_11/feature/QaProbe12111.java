package com.thelads.core.v1_21_11.feature;

import com.thelads.core.v1_21_11.gui.AccountSwitcherScreen12111;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** QA script (-Dthelads.qaScript), the verbs of 26.3's QaProbe26 this version's title and switcher need: wait, world, shot, screen, press, notice, titlelayout, account, session, quit. */
public final class QaProbe12111 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore-26.3");

    private enum Phase { TITLE, SCRIPT, DONE }

    private static boolean registered, active, failed, scriptStarted, scriptDone, holdPause;
    private static Phase phase = Phase.TITLE;
    private static Path gameDir;
    private static List<String[]> steps = new ArrayList<>();
    private static int index, waitTicks, titleTicks, passed, failedSteps;
    private static String pendingShot;
    /** The "hudedit" script step is running (HudEditorQa, driven every tick). */
    private static boolean hudEdit;
    /** The "sweep" script step is running (FeatureSweepQa, driven every tick). */
    private static boolean sweep;
    private static long nextStopCheck;

    private QaProbe12111() {}

    public static void register() {
        String script = System.getProperty("thelads.qaScript");
        if (script == null || script.isBlank()) script = System.getenv("LADS_QA_SCRIPT");
        if (script == null || script.isBlank()) return;
        registered = true;
        ClientLifecycleEvents.CLIENT_STARTED.register(QaProbe12111::begin);
        ClientTickEvents.START_CLIENT_TICK.register(QaProbe12111::tick);
    }

    /** A script's "screen pause": NativeWorldVerification, which closes stray pause menus in the QA world, leaves that one open. */
    static boolean holdsPause() { return holdPause; }

    /** The sweep's button pass: which screen a button opened, closing it, the clipboard (Copy coordinates). */
    private static void sweepHooks() {
        Minecraft mc = Minecraft.getInstance();
        com.thelads.core.client.qa.FeatureSweepQa.screenName = () -> mc.screen == null ? null : mc.screen.getClass().getName();
        com.thelads.core.client.qa.FeatureSweepQa.closeScreen = () -> mc.setScreen(null);
        com.thelads.core.client.qa.FeatureSweepQa.clipboard = () -> mc.keyboardHandler.getClipboard();
    }

    private static void begin(Minecraft mc) {
        try {
            for (String line : Files.readAllLines(Path.of(script))) if (!line.isBlank() && !line.strip().startsWith("#")) steps.add(line.strip());
        } catch (Exception e) {
            LOGGER.error("Lads qa step FAILED: reading {}: {}", script, e.toString());
            failed++;
        }
        ClientTickEvents.START_CLIENT_TICK.register(QaProbe12111::tick);
    }

    private static void tick(Minecraft mc) {
        if (!active || failed) return;
        com.thelads.core.client.qa.QaHeap.sample(mc.getFps());
        long now = System.nanoTime();
        if (now >= nextStopCheck) {
            nextStopCheck = now + 250_000_000L;
            if (Files.isRegularFile(gameDir.resolve(".lads-qa-stop"))) {
                LOGGER.info("Lads 26.3 QA STOP: graceful stop request received");
                active = false;
                mc.stop();
                return;
            }
        }
        try {
            switch (phase) {
                case TITLE -> title(mc);
                case SCRIPT -> script(mc);
                case DONE -> {}
            }
        } catch (Exception e) {
            fail(phase.name().toLowerCase(Locale.ROOT), e);
        }
    }

    private static void title(Minecraft mc) {
        if (mc.level != null && mc.player != null && mc.screen == null && mc.player.tickCount >= 20) {
            LOGGER.info("Lads 26.3 QA READY: joined server/world alive and unpaused");
            phase = Phase.SCRIPT;
            return;
        }
        if (mc.screen instanceof TitleScreen && mc.gui.overlay() == null) {
            if (++titleTicks >= 65) {
                LOGGER.info("Lads 26.3 QA READY: title screen script ready");
                phase = Phase.SCRIPT;
            }
        }
    }

    private static void script(Minecraft mc) {
        if (steps.isEmpty()) {
            if (!scriptDone) {
                scriptDone = true;
                phase = Phase.DONE;
                QaProgress.begin("26.3 QA", 1);
                QaProgress.step("empty script");
                QaProgress.done();
            }
            return;
        }
        if (!scriptStarted) {
            scriptStarted = true;
            LOGGER.info("Lads 26.3 qa script BEGIN: {} steps", steps.size());
            QaProgress.begin("26.3 script", steps.size());
            QaProgress.slowAfter(600_000);
        }
        if (hudEdit) {
            try {
                if (!com.thelads.core.client.hud.HudEditorQa.tick(HudLayoutQa12111.DRIVER)) return;
            } catch (RuntimeException e) {
                LOGGER.error("Lads qa step FAILED: hudedit: {}", e.toString(), e);
                failed++;
            }
            hudEdit = false;
            if (com.thelads.core.client.hud.HudEditorQa.failed() > 0) { failed++; LOGGER.error("Lads qa step FAILED: {} HUD editor checks failed (Lads hud layout FAILED)", com.thelads.core.client.hud.HudEditorQa.failed()); }
            waitTicks = 10;
            return;
        }
        if (sweep) {
            try {
                if (!com.thelads.core.client.qa.FeatureSweepQa.tick()) return;
            } catch (RuntimeException e) {
                stepFailed("sweep", e);
            }
            sweep = false;
            if (com.thelads.core.client.qa.FeatureSweepQa.failed() > 0) stepFailed("sweep", new IllegalStateException(com.thelads.core.client.qa.FeatureSweepQa.failed() + " sweep rows failed (Lads qa sweep FAIL)"));
            waitTicks = 10;
            return;
        }
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }
        if (pendingShot != null) {
            String name = pendingShot;
            pendingShot = null;
            try {
                shot(mc, name);
                LOGGER.info("Lads 26.3 qa shot: {}", name);
                passed++;
            } catch (Exception e) {
                stepFailed("shot " + name, e);
            }
        }
        while (waitTicks == 0 && pendingShot == null && index < steps.size()) {
            if ("world".equalsIgnoreCase(steps.get(index)[0]) && (mc.level == null || mc.player == null || mc.player.tickCount < 20)) {
                return;
            }
            String[] step = steps.get(index++);
            String label = String.join(" ", step);
            LOGGER.info("Lads 26.3 qa step {}/{}: {}", index, steps.size(), label);
            QaProgress.step(label);
            try {
                run(mc, step);
                if (!step[0].equals("wait")) {
                    if (waitTicks == 0) waitTicks = 1;
                }
                passed++;
                if (scriptDone) break;
            } catch (Exception e) {
                stepFailed(label, e);
                waitTicks = 1;
            }
        }
        if (!scriptDone && waitTicks == 0 && pendingShot == null && index >= steps.size()) {
            scriptDone = true;
            phase = Phase.DONE;
            QaProgress.done();
            LOGGER.info("Lads 26.3 qa script END: {} passed, {} failed", passed, failedSteps);
            LOGGER.info("Lads qa script END: {} passed, {} failed", passed, failedSteps);
        }
    }

    private static void friendso(Minecraft mc) {
        var screen = new com.thelads.core.v1_21_11.social.FriendsScreen12111(mc.screen);
        mc.setScreen(screen);
        screen.ui().setTab(com.thelads.core.client.social.ui.FriendsScreenLogic.Tab.ADD);
        screen.ui().setAddFriendInput("");
        long win = mc.getWindow().handle();
        int[] keys = new int[] { com.mojang.blaze3d.platform.InputConstants.KEY_B, com.mojang.blaze3d.platform.InputConstants.KEY_O, com.mojang.blaze3d.platform.InputConstants.KEY_B, com.mojang.blaze3d.platform.InputConstants.KEY_O };
        char[] chars = new char[] { 'B', 'o', 'b', 'o' };
        for (int i = 0; i < keys.length; i++) {
            mc.keyboardHandler.keyPress(win, 1, new net.minecraft.client.input.KeyEvent(keys[i], 0, 0));
            mc.keyboardHandler.charTyped(win, new net.minecraft.client.input.CharacterEvent(chars[i]));
            mc.keyboardHandler.keyPress(win, 0, new net.minecraft.client.input.KeyEvent(keys[i], 0, 0));
        }
        String val = screen.ui().addFriendInput();
        if (mc.screen != screen || !"Bobo".equals(val)) {
            throw new IllegalStateException("friendso failed: screen=" + mc.screen + " input='" + val + "'");
        }
        if (waitTicks == 0) waitTicks = 1;
    }

    private static void end() {
        done = true;
        LOGGER.info("Lads qa script END: {} passed, {} failed", passed, failed);
    }

    private static void run(Minecraft mc, String[] s) throws Exception {
        String verb = s[0];
        switch (verb) {
            case "wait" -> waitTicks = duration(arg(s, 1));
            case "shot" -> { pendingShot = arg(s, 1); waitTicks = 3; }
            case "shotfast" -> { pendingShot = arg(s, 1); waitTicks = 1; } // a shot one tick on: catches an eased hover mid-way
            case "bar" -> com.thelads.core.client.qa.QaProgress.hide("off".equals(arg(s, 1))); // bar on|off: the QA progress bar over the top of the screen
            case "hudedit" -> { hudEdit = true; HudLayoutCapture.scriptShots = true; } // the HUD editor's wheel and drags at several window sizes (HudEditorQa); needs the QA world
            case "heap" -> com.thelads.core.client.qa.QaHeap.histogram(arg(s, 1), gameDir.resolve("lads-qa")); // heap <tag>: live-object class histogram after a full GC (soak)
            case "heapdump" -> com.thelads.core.client.qa.QaHeap.heapDump(arg(s, 1), gameDir.resolve("lads-qa")); // heapdump <tag>: live-object .hprof (GC-root paths)
            case "jfr" -> com.thelads.core.client.qa.QaHeap.jfr(arg(s, 1), arg(s, 2), gameDir.resolve("lads-qa")); // jfr start|stop <tag>
            case "fps" -> com.thelads.core.client.qa.QaHeap.fps(arg(s, 1), s.length > 2 ? s[2] : "fps"); // fps start|stop [tag]: average FPS in between
            case "sweep" -> { sweepHooks(); com.thelads.core.client.qa.FeatureSweepQa.start(rest(s, 1)); sweep = true; } // every module and option toggled and read back, then the Anti-Ban gate; sweep [filter|gate]
            case "ladsapi" -> LadsApiQa.recordProbe(s.length > 1 ? rest(s, 1) : ("step-" + index));
            case "import113" -> com.thelads.core.client.gui.ClientImportQa.step(((LadsSettingsScreen12111) mc.screen).ui(), s);
            case "packs113" -> packs113(mc);
            case "settings" -> {
                var current = mc.screen;
                var screen = new LadsSettingsScreen12111(current);
                mc.setScreen(screen);
                if (s.length > 1) screen.openModule(rest(s, 1));
            }
            case "screen" -> {
                String target = arg(s, 1).toLowerCase(Locale.ROOT);
                if ("none".equals(target) || "close".equals(target)) { holdPause = false; mc.setScreen(null); }
                else if ("title".equals(target)) mc.setScreen(new TitleScreen());
                else if ("pause".equals(target)) { holdPause = true; mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)); }
                else if ("options".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(mc.screen, mc.options));
                else if ("video".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.options.VideoSettingsScreen(mc.screen, mc, mc.options));
                else if ("controls".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.options.controls.ControlsScreen(mc.screen, mc.options));
                else if ("multiplayer".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(mc.screen));
                else if ("friends".equals(target)) mc.setScreen(new com.thelads.core.v1_21_11.social.FriendsScreen12111(mc.screen));
                else if ("worlds".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(mc.screen));
                else if ("screenshots".equals(target)) {
                    var sv = com.thelads.core.v1_21_11.feature.screenshots.ScreenshotViewer.getInstance();
                    if (sv == null) throw new IllegalStateException("ScreenshotViewer unavailable");
                    sv.getThumbnailManager().configUpdated();
                    mc.setScreen(new com.thelads.core.v1_21_11.feature.screenshots.screen.manage_screenshots.ManageScreenshotsScreen(mc.screen));
                }
                else if ("lads".equals(target) || "settings".equals(target)) {
                    var screen = new LadsSettingsScreen12111(mc.screen);
                    mc.setScreen(screen);
                    if (s.length > 2) screen.openModule(rest(s, 2));
                }
                else if ("language".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.options.LanguageSelectScreen(mc.screen, mc.options, mc.getLanguageManager()));
                else if ("sounds".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.options.SoundOptionsScreen(mc.screen, mc.options));
                else if ("skin".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.options.SkinCustomizationScreen(mc.screen, mc.options));
                else if ("packs".equals(target)) mc.setScreen(new net.minecraft.client.gui.screens.packs.PackSelectionScreen(mc.getResourcePackRepository(), mc.options::updateResourcePacks,
                    mc.getResourcePackDirectory(), net.minecraft.network.chat.Component.translatable("resourcePack.title")));
                else if ("createworld".equals(target)) net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc, () -> mc.setScreen(new TitleScreen()));
                else if ("mods".equals(target)) mc.setScreen((net.minecraft.client.gui.screens.Screen) Class.forName("com.terraformersmc.modmenu.gui.ModsScreen")
                    .getConstructor(net.minecraft.client.gui.screens.Screen.class).newInstance(mc.screen));
                else throw new IllegalArgumentException("unknown screen '" + target + "'");
            }
            case "disconnect" -> {
                if (mc.level != null) mc.disconnectFromWorld(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE);
                mc.setScreen(new TitleScreen());
            }
            case "connect" -> {
                String address = arg(s, 1);
                if (mc.level != null) {
                    mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
                }
                ServerData data = new ServerData("QA", address, ServerData.Type.OTHER);
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address), data, false, null);
            }
            case "cmd" -> {
                if (mc.player != null && mc.player.connection != null) {
                    mc.player.connection.sendCommand(rest(s, 1).replaceFirst("^/", ""));
                }
            }
            case "chat" -> {
                if (mc.player != null && mc.player.connection != null) {
                    mc.player.connection.sendChat(rest(s, 1));
                }
            }
            case "hold" -> { // hold tab [off]: the player list, as holding Tab (the QA bar steps aside: both sit at the top)
                if (!"tab".equalsIgnoreCase(arg(s, 1))) { QaTce1Ext12111.step(mc, s); break; }
                boolean down = !"off".equalsIgnoreCase(s.length > 2 ? s[2] : "on");
                mc.options.keyPlayerList.setDown(down);
                com.thelads.core.client.qa.QaProgress.hide(down);
            }
            case "module", "key", "look", "lookat", "bind", "fakeplayer", "fakemove", "mapzero", "safety", "state" -> QaTce1Ext12111.step(mc, s);
            case "modrow", "pseudo", "uidlg", "uirow", "screenrow", "screenverify", "hudrow", "hudcheck", "hudoff", "keyrow", "keyverify", "chatlink" -> QaAreaA12111.step(mc, s); // weekly-maintenance area A rows
            case "srv" -> ServerListQa12111.step(mc, s);
            case "ladsui" -> com.thelads.core.v1_21_11.ladsapi.ui.LadsApiUiQa12111.step(mc, s);
            case "friendso" -> friendso(mc);
            case "seedshots" -> {
                com.thelads.core.client.qa.QaScreenshotFixtures.seed(gameDir);
                var sv = com.thelads.core.v1_21_11.feature.screenshots.ScreenshotViewer.getInstance();
                if (sv != null) {
                    sv.getConfig().put(com.thelads.core.v1_21_11.feature.screenshots.config.ScreenshotViewerOptions.SCREENSHOTS_FOLDER, gameDir.resolve("screenshots").toFile());
                }
            }
            case "restoreshots" -> com.thelads.core.client.qa.QaScreenshotFixtures.restore(gameDir);
            case "assertshots" -> {
                List<String> names = com.thelads.core.client.qa.QaScreenshotFixtures.extractManageScreenNames(mc.screen);
                com.thelads.core.client.qa.QaScreenshotFixtures.assertNewestFirst(names);
                LOGGER.info("Lads 26.3 qa newest-first: {}", names);
            }
            case "log" -> LOGGER.info("Lads 26.3 qa log: {}", rest(s, 1));
            case "vanilla" -> LOGGER.info("Lads 26.3 qa vanilla: {}", NativeServerOptions.qa(rest(s, 1))); // vanilla <options.txt names>: effective values
            case "sodium" -> LOGGER.info("Lads 26.3 qa sodium: savedOption={} rule={} epoch={}", sodiumVisibleOnly(), com.thelads.core.client.ladsapi.ServerSettings.sodiumAnimatesAll(), com.thelads.core.client.ladsapi.SodiumAnimation.epoch);
            case "textui" -> textUi(mc, s);
            case "gui" -> { mc.options.guiScale().set(Integer.parseInt(arg(s, 1))); mc.resizeGui(); } // the GUI scale, 0 = auto
            case "pointer" -> { // where a real mouse would be, in window pixels: hover states and tooltips render for a shot
                pointer("xpos", Double.parseDouble(arg(s, 1)));
                pointer("ypos", Double.parseDouble(arg(s, 2)));
            }
            case "click" -> qaClick(mc, Double.parseDouble(arg(s, 1)), Double.parseDouble(arg(s, 2))); // click x y: GUI pixels, through the open screen's own mouse handlers
            case "titlerow" -> { // titlerow layout|panorama <i>: a click on that row of the open title list
                int[] at = com.thelads.core.client.title.TitleOverlay.qaRow("layout".equals(arg(s, 1)), Integer.parseInt(arg(s, 2)));
                if (at == null) throw new IllegalStateException("titlerow: list closed");
                qaClick(mc, at[0], at[1]);
            }
            case "titlekey" -> com.thelads.core.client.title.TitleOverlay.keyPressed(Integer.parseInt(arg(s, 1))); // titlekey <GLFW code>: a key for the open title list (264 Down, 257 Enter)
            case "keypress" -> { // keypress <InputConstants code, an SDL scancode>: a press and release through the keyboard handler, as a real key (43 Tab, 41 Esc, 77 End)
                var ev = new net.minecraft.client.input.KeyEvent(Integer.parseInt(arg(s, 1)), 0, 0);
                mc.keyboardHandler.keyPress(mc.getWindow().handle(), 1, ev);
                mc.keyboardHandler.keyPress(mc.getWindow().handle(), 0, ev);
            }
            case "focus" -> { // log the open screen's focused element
                var f = mc.screen.getFocused();
                LOGGER.info("Lads qa focus: {}", f == null ? "none" : f.getClass().getSimpleName() + (f instanceof net.minecraft.client.gui.components.AbstractWidget w ? " '" + w.getMessage().getString() + "'" : ""));
            }
            case "widgets" -> { // log every widget of the open screen: class, label, x y w h in GUI pixels
                var scr = mc.screen;
                LOGGER.info("Lads qa widgets: screen={} gui={}x{} scale={} window={}x{}", scr.getClass().getSimpleName(), scr.width, scr.height, mc.getWindow().getGuiScale(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
                for (var c : scr.children()) if (c instanceof net.minecraft.client.gui.components.AbstractWidget w)
                    LOGGER.info("Lads qa widget: {} '{}' x={} y={} w={} h={} active={} hovered={}", w.getClass().getSimpleName(), w.getMessage().getString(), w.getX(), w.getY(), w.getWidth(), w.getHeight(), w.active, w.isHovered());
            }
            case "toast" -> { // toast <title>|<notice>: the policy toast as the rules notice shows it
                String[] parts = rest(s, 1).split("\\|", 2);
                com.thelads.core.client.hud.ServerRulesNotice.showPolicyToast(parts[0].trim(), parts.length > 1 ? parts[1].trim() : "");
            }
            case "updatenotice" -> { // updatenotice on|off: the launcher's lads_update.json, naming this game's own (live) process
                Path notice = com.thelads.core.client.util.ClientPaths.getBaseDir().resolve(com.thelads.core.client.LauncherUpdate.NOTICE_FILE);
                if ("off".equals(arg(s, 1))) Files.deleteIfExists(notice);
                else Files.writeString(notice, "{\"version\":\"9.9.9\",\"launcher\":" + ProcessHandle.current().pid() + "}");
                LOGGER.info("Lads qa updatenotice {}: {}", arg(s, 1), notice);
            }
            case "titlelayout" -> com.thelads.core.modules.TitleScreenModule.toggleLayout(); // what the title's layout toggle does
            case "titlepanorama" -> com.thelads.core.modules.TitleScreenModule.setPanorama(!"off".equals(arg(s, 1))); // the title Panorama setting: titlepanorama on | off
            case "panoramaversion" -> {
                var mod = com.thelads.core.config.ModuleManager.getInstance().getModule("TitleScreen");
                if (mod != null && mod.getOption(com.thelads.core.modules.TitleScreenModule.PANORAMA_VERSION) instanceof com.thelads.core.config.DropdownOption opt) {
                    opt.select(arg);
                    com.thelads.core.config.ConfigManager.save();
                }
            }
            case "settings" -> { // the modules menu, optionally opened on a page or module: settings page:HUD | open:HUD/PvP | search:color | Hit Color
                var screen = new com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111(mc.screen);
                mc.setScreen(screen);
                if (!arg.isEmpty()) screen.openModule(arg);
            }
            case "settingsclick" -> {
                var screen = (com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111) mc.screen;
                String id = arg;
                var rect = screen.ui().controlBounds(id);
                if (rect == null) {
                    for (String cid : screen.ui().controlIds()) if (cid.startsWith(id)) { id = cid; rect = screen.ui().controlBounds(cid); break; }
                }
                if (rect == null) throw new IllegalStateException("settingsclick: no control " + arg + " in " + screen.ui().controlIds());
                var ev = new net.minecraft.client.input.MouseButtonEvent(rect.x() + rect.width() / 2.0, rect.y() + rect.height() / 2.0,
                    new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
                screen.mouseClicked(ev, false);
                screen.mouseReleased(ev);
                LOGGER.info("Lads qa settingsclick: {} at {},{}", id, rect.x() + rect.width() / 2, rect.y() + rect.height() / 2);
            }
            case "settingstype" -> {
                var screen = (com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111) mc.screen;
                arg.codePoints().forEach(c -> screen.charTyped(new net.minecraft.client.input.CharacterEvent(c, 0)));
                LOGGER.info("Lads qa settingstype: '{}' query='{}'", arg, screen.ui().getSearchQuery());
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
            case "gui" -> { mc.options.guiScale().set(Integer.parseInt(arg)); mc.resizeDisplay(); } // the GUI scale, 0 = auto
            case "pointer" -> { // where a real mouse would be, in window pixels: hover states and tooltips render for a shot
                String[] xy = arg.split(" ");
                var mouse = (com.thelads.core.v1_21_11.feature.qa.mixin.MouseHandlerQaInvoker) mc.mouseHandler;
                mouse.ladsQaXpos(Double.parseDouble(xy[0]));
                mouse.ladsQaYpos(Double.parseDouble(xy[1]));
            }
            case "account" -> { // the switcher open and this offline account added and clicked
                if (!(mc.screen instanceof AccountSwitcherScreen12111)) mc.setScreen(new AccountSwitcherScreen12111(mc.screen));
                ((AccountSwitcherScreen12111) mc.screen).ui().addOfflineAccount(arg);
            }
            case "session" -> LOGGER.info("Lads qa session: name={} uuid={} profile={} keys={} screen={} status={}", mc.getUser().getName(), mc.getUser().getProfileId(), mc.getGameProfile().name(),
                mc.getProfileKeyPairManager().getClass().getSimpleName(), mc.screen == null ? "none" : mc.screen.getClass().getSimpleName(),
                mc.screen instanceof AccountSwitcherScreen12111 a ? a.ui().getStatusMessage() : "");
            case "srv" -> ServerListQa12111.step(mc, step.split("\\s+"));
            case "ladsui" -> com.thelads.core.v1_21_11.ladsapi.ui.LadsApiUiQa12111.step(mc, step.split("\\s+"));
            case "seedshots" -> com.thelads.core.client.qa.QaScreenshotFixtures.seed(FabricLoader.getInstance().getGameDir());
            case "restoreshots" -> com.thelads.core.client.qa.QaScreenshotFixtures.restore(FabricLoader.getInstance().getGameDir());
            case "assertshots" -> {
                List<String> names = com.thelads.core.client.qa.QaScreenshotFixtures.extractManageScreenNames(mc.screen);
                com.thelads.core.client.qa.QaScreenshotFixtures.assertNewestFirst(names);
                LOGGER.info("Lads 1.21.11 qa newest-first: {}", names);
            }
            case "spworld" -> {
                String w = "qa_b1_sp_263";
                if (Files.exists(gameDir.resolve("saves").resolve(w).resolve("level.dat"))) {
                    mc.createWorldOpenFlows().openWorld(w, () -> {});
                } else {
                    var settings = new net.minecraft.world.level.LevelSettings(w, net.minecraft.world.level.GameType.CREATIVE, false,
                        net.minecraft.world.Difficulty.PEACEFUL, true,
                        new net.minecraft.world.level.gamerules.GameRules(net.minecraft.world.level.WorldDataConfiguration.DEFAULT.enabledFeatures()),
                        net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
                    mc.createWorldOpenFlows().createFreshLevel(w, settings, new net.minecraft.world.level.levelgen.WorldOptions(135L, false, false),
                        registries -> registries.lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                            .getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                }
            }
            case "rmspworld" -> {
                Path sp = gameDir.resolve("saves").resolve("qa_b1_sp_263");
                if (Files.exists(sp)) {
                    try (var stream = Files.walk(sp)) {
                        for (Path p : stream.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
                    }
                }
            }
            case "quit" -> {
                LOGGER.info("Lads 26.3 qa quit requested");
                scriptDone = true;
                phase = Phase.DONE;
                QaProgress.done();
                LOGGER.info("Lads 26.3 qa script END: {} passed, {} failed", passed + 1, failedSteps);
                LOGGER.info("Lads qa script END: {} passed, {} failed", passed + 1, failedSteps);
                mc.stop();
            }
            default -> throw new IllegalArgumentException("unknown step '" + verb + "'");
        }
    }

    private static void qaClick(Minecraft mc, double x, double y) {
        var ev = new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
        mc.screen.mouseClicked(ev, false);
        mc.screen.mouseReleased(ev);
        LOGGER.info("Lads qa click: {},{} screen={}", x, y, mc.screen.getClass().getSimpleName());
    }

    private static void pointer(String field, double value) throws ReflectiveOperationException {
        var f = net.minecraft.client.MouseHandler.class.getDeclaredField(field);
        f.setAccessible(true);
        f.setDouble(Minecraft.getInstance().mouseHandler, value);
    }

    /**
     * The custom text boxes on SDL: textui open friends|host|quickplay|hud, textui tab add, textui flag <the screen logic's private boolean> true|false,
     * textui type <text> (keyboardHandler.charTyped, which SDL's gate does not stop, so also) textui expect on|off: the game's text input state and SDL's own.
     */
    private static void textUi(Minecraft mc, String[] s) throws ReflectiveOperationException {
        switch (arg(s, 1)) {
            case "open" -> mc.setScreen(switch (arg(s, 2)) {
                case "friends" -> new com.thelads.core.v1_21_11.social.FriendsScreen12111(mc.screen);
                case "host" -> new com.thelads.core.v1_21_11.social.HostScreen12111(mc.screen);
                case "quickplay" -> new com.thelads.core.v1_21_11.gui.QuickplayScreen12111(mc.screen);
                case "hud" -> new com.thelads.core.v1_21_11.gui.DraggableHudScreen12111(mc.screen);
                default -> throw new IllegalArgumentException("textui open: " + s[2]);
            });
            case "tab" -> ((com.thelads.core.v1_21_11.social.FriendsScreen12111) mc.screen).ui().setTab(com.thelads.core.client.social.ui.FriendsScreenLogic.Tab.valueOf(arg(s, 2).toUpperCase(Locale.ROOT)));
            case "flag" -> {
                var screen = mc.screen;
                var uiField = screen.getClass().getDeclaredField("ui");
                uiField.setAccessible(true);
                Object ui = uiField.get(screen);
                var flag = ui.getClass().getDeclaredField(arg(s, 2));
                flag.setAccessible(true);
                flag.setBoolean(ui, Boolean.parseBoolean(arg(s, 3)));
            }
            case "type" -> rest(s, 2).codePoints().forEach(c -> mc.keyboardHandler.charTyped(mc.getWindow().handle(), new net.minecraft.client.input.CharacterEvent(c)));
            case "dm" -> dmStep(mc, s);
            case "sidebar" -> com.thelads.core.client.title.TitleOverlay.qaSidebar("friends".equals(arg(s, 2))); // the title chat sidebar: textui sidebar friends|messages
            case "best" -> com.thelads.core.client.social.BestFriends.toggle(qaUuid(arg(s, 2))); // textui best <uuid>
            case "pin" -> com.thelads.core.client.WorldListOrder.togglePin(rest(s, 2)); // textui pin <world folder>
            case "party" -> { // textui party invite|promote|kick|leave|warp <uuid or address>
                var st = com.thelads.core.client.social.SocialState.get();
                switch (arg(s, 2)) {
                    case "invite" -> st.inviteToParty(qaUuid(arg(s, 3)));
                    case "promote" -> st.promoteInParty(qaUuid(arg(s, 3)));
                    case "kick" -> st.kickFromParty(qaUuid(arg(s, 3)));
                    case "leave" -> st.leaveParty();
                    case "warp" -> st.warp(arg(s, 3));
                    default -> throw new IllegalArgumentException("textui party: " + s[2]);
                }
                LOGGER.info("Lads 26.3 qa party: {} leader={} invites={} warp={}", st.party(), st.isPartyLeader(), st.partyInvites(), st.pendingPartyWarp());
            }
            case "toasts" -> { // textui toasts accept: the newest toast's Join/Accept, as its hotkey; textui toasts log
                if ("accept".equals(arg(s, 2))) com.thelads.core.client.social.ui.SocialToasts.acceptNewest();
                LOGGER.info("Lads 26.3 qa toasts: {}", com.thelads.core.client.social.ui.SocialToasts.activeToasts().stream().map(t -> t.title() + ": " + t.body()).toList());
            }
            case "expect" -> {
                var enabled = com.mojang.blaze3d.platform.TextInputManager.class.getDeclaredField("textInputEnabled");
                enabled.setAccessible(true);
                boolean game = enabled.getBoolean(mc.textInputManager()), sdl = org.lwjgl.sdl.SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle());
                LOGGER.info("Lads 26.3 qa textinput: screen={} textInputEnabled={} SDL_TextInputActive={}", mc.screen.getClass().getSimpleName(), game, sdl);
                boolean want = "on".equals(arg(s, 2));
                if (game != want || sdl != want) throw new IllegalStateException("text input should be " + s[2] + ": game " + game + ", SDL " + sdl);
            }
            default -> throw new IllegalArgumentException("textui: " + s[1]);
        }
    }

    /**
     * DM pictures through the Friends screen's own handlers (no real input, so another chat's game on this PC is never
     * disturbed): textui dm open <friend> | shotbutton | pick <row> | paste <text> (clipboard set, then Ctrl+V) | enter | log.
     */
    private static void dmStep(Minecraft mc, String[] s) {
        var screen = (com.thelads.core.v1_21_11.social.FriendsScreen12111) mc.screen;
        var ui = screen.ui();
        var social = com.thelads.core.client.social.SocialState.get();
        switch (arg(s, 2)) {
            case "open" -> ui.openDm(social.friends().stream().filter(f -> f.name().equalsIgnoreCase(rest(s, 3))).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no friend " + rest(s, 3) + " in " + social.friends())));
            case "shotbutton" -> dmClick(ui, ui.screenshotButton());
            case "pick" -> dmClick(ui, ui.screenshotPicker().row(Integer.parseInt(arg(s, 3))));
            case "paste" -> {
                mc.keyboardHandler.setClipboard(rest(s, 3));
                screen.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_V, 'v', com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL));
                LOGGER.info("Lads 26.3 qa dm input after paste: '{}'", ui.dmInput());
            }
            case "enter" -> screen.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
            case "log" -> {
                var friend = ui.activeDmFriend();
                for (var dm : social.dms(friend.id())) LOGGER.info("Lads 26.3 qa dm: from={} text='{}' img={} gif={}", dm.from().equals(friend.id()) ? friend.name() : "me", dm.text(), dm.img(), dm.gif());
                LOGGER.info("Lads 26.3 qa dm: picker open={}", ui.screenshotPickerOpen());
            }
            default -> throw new IllegalArgumentException("textui dm: " + arg(s, 2));
        }
    }

    private static void dmClick(com.thelads.core.client.social.ui.FriendsScreenLogic ui, com.thelads.core.client.social.ui.FriendsScreenLogic.Box box) {
        if (box == null) throw new IllegalStateException("not on screen");
        ui.mouseClicked(box.x() + box.w() / 2.0, box.y() + box.h() / 2.0, 0);
    }

    static void shot(Minecraft mc, String name) throws IOException {
        Path p = Path.of(name.endsWith(".png") ? name : (name + ".png"));
        Path output = p.isAbsolute() ? p : (name.contains("/") || name.contains("\\") ? gameDir.resolve(p) : gameDir.resolve("screenshots").resolve(name + ".png"));
        Files.createDirectories(output.getParent());
        try {
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
                try {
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
                } catch (Exception e) {
                    LOGGER.error("Failed to write screenshot {}: {}", output, e.toString());
                } finally {
                    image.close();
                }
            });
        } catch (Exception e) {
            LOGGER.error("Failed to take screenshot {}: {}", output, e.toString());
        }
    }

    private static int duration(String v) {
        v = v.toLowerCase(Locale.ROOT);
        if (v.endsWith("ms")) return Math.max(1, Integer.parseInt(v.substring(0, v.length() - 2)) / 50);
        if (v.endsWith("s")) return Math.max(1, (int) Math.round(Double.parseDouble(v.substring(0, v.length() - 1)) * 20));
        return Math.max(1, Integer.parseInt(v));
    }

    private static String arg(String[] s, int i) {
        if (i >= s.length) throw new IllegalArgumentException("'" + s[0] + "' needs argument " + i);
        return s[i];
    }

    /** A UUID with or without dashes (the social relay sends them without). */
    private static java.util.UUID qaUuid(String id) {
        return java.util.UUID.fromString(id.contains("-") ? id : id.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"));
    }

    private static String rest(String[] s, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(s, Math.min(from, s.length), s.length));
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
                else if (Character.isWhitespace(c) && !quoted) {
                    if (cur.length() > 0 || any) { tokens.add(cur.toString()); cur.setLength(0); any = false; }
                } else cur.append(c);
            }
            if (cur.length() > 0 || any) tokens.add(cur.toString());
            tokens.set(0, tokens.get(0).toLowerCase(Locale.ROOT));
            out.add(tokens.toArray(new String[0]));
        }
    }
}
