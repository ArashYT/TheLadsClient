package com.thelads.core.v1_8_9.feature;

import com.thelads.core.client.ladsapi.LadsApiQa;
import com.thelads.core.client.qa.QaProgress;
import com.thelads.core.client.gui.LadsSettingsScreen;
import com.thelads.core.v1_8_9.gui.LadsSettingsScreen189;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.ScreenShotHelper;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Scripted QA runner for Minecraft 1.8.9 driven by -Dthelads.qaScript.
 * Executes verification steps (ladsapi probe, settings, shot, disconnect, connect, cmd, wait, quit)
 * and updates the live QA boss bar. Java 8 compatible.
 */
public final class QaProbe189 {
    private static final Logger LOGGER = LogManager.getLogger("TheLadsCore");

    private enum Phase { TITLE, SCRIPT, DONE }

    private static boolean registered, active, failed, scriptStarted, scriptDone;
    private static Phase phase = Phase.TITLE;
    private static Path gameDir;
    private static List<String[]> steps = new ArrayList<String[]>();
    private static int index, waitTicks, titleTicks, passed, failedSteps;
    private static String pendingShot;
    /** "hold tab": regaining focus reads every key from the keyboard again (KeyBinding.updateKeyBindState), so it is set each tick. */
    private static boolean holdTab;
    /** The "sweep" script step is running (FeatureSweepQa, driven every tick). */
    private static boolean sweep;
    private static net.minecraft.client.entity.EntityOtherPlayerMP qaFake;
    private static long nextStopCheck;

    public QaProbe189() {}

    public static void register() {
        if (registered) return;
        String script = System.getProperty("thelads.qaScript");
        if (script == null || script.trim().isEmpty()) return;
        registered = true;
        MinecraftForge.EVENT_BUS.register(new QaProbe189());
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        if (!active) {
            try {
                gameDir = mc.mcDataDir.toPath().toRealPath();
                active = true;
                String script = System.getProperty("thelads.qaScript");
                if (script != null && !script.trim().isEmpty()) steps = parse(Paths.get(script));
                LOGGER.info("Lads 1.8.9 QA script BEGIN: {} steps from {}", steps.size(), script);
            } catch (Exception e) {
                fail("init", e);
                return;
            }
        }
        if (failed) return;
        com.thelads.core.client.qa.QaHeap.sample(Minecraft.getDebugFPS());
        if (holdTab) net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindPlayerList.getKeyCode(), true);
        long now = System.nanoTime();
        if (now >= nextStopCheck) {
            nextStopCheck = now + 250_000_000L;
            if (Files.isRegularFile(gameDir.resolve(".lads-qa-stop"))) {
                LOGGER.info("Lads 1.8.9 QA STOP: graceful stop request received");
                active = false;
                mc.shutdown();
                return;
            }
        }
        try {
            switch (phase) {
                case TITLE:
                    title(mc);
                    break;
                case SCRIPT:
                    script(mc);
                    break;
                case DONE:
                    break;
            }
        } catch (Exception e) {
            fail(phase.name().toLowerCase(Locale.ROOT), e);
        }
    }

    private static void title(Minecraft mc) {
        if (Boolean.getBoolean("thelads.verify189Core") && !CoreProbe.scriptOnly() && !CoreProbe.finished()) return; // the core probe drives the same screens; run after it
        if (mc.theWorld != null && mc.thePlayer != null && mc.currentScreen == null && mc.thePlayer.ticksExisted >= 20) {
            LOGGER.info("Lads 1.8.9 QA READY: joined server/world alive and unpaused");
            phase = Phase.SCRIPT;
            return;
        }
        if (mc.currentScreen instanceof GuiMainMenu) {
            if (++titleTicks >= 65) {
                LOGGER.info("Lads 1.8.9 QA READY: title screen script ready");
                phase = Phase.SCRIPT;
            }
        }
    }

    private static void script(Minecraft mc) {
        if (steps.isEmpty()) {
            if (!scriptDone) {
                scriptDone = true;
                phase = Phase.DONE;
                QaProgress.begin("1.8.9 QA", 1);
                QaProgress.step("empty script");
                QaProgress.done();
            }
            return;
        }
        if (!scriptStarted) {
            scriptStarted = true;
            LOGGER.info("Lads 1.8.9 qa script BEGIN: {} steps", steps.size());
            QaProgress.begin("1.8.9 script", steps.size());
            QaProgress.slowAfter(600_000);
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
                LOGGER.info("Lads 1.8.9 qa shot: {}", name);
                passed++;
            } catch (Exception e) {
                stepFailed("shot " + name, e);
            }
        }
        while (waitTicks == 0 && pendingShot == null && index < steps.size()) {
            if ("world".equalsIgnoreCase(steps.get(index)[0]) && (mc.theWorld == null || mc.thePlayer == null || mc.thePlayer.ticksExisted < 20)) {
                return;
            }
            String[] step = steps.get(index++);
            String label = String.join(" ", step);
            LOGGER.info("Lads 1.8.9 qa step {}/{}: {}", index, steps.size(), label);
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
            LOGGER.info("Lads 1.8.9 qa script END: {} passed, {} failed", passed, failedSteps);
            LOGGER.info("Lads qa script END: {} passed, {} failed", passed, failedSteps);
        }
    }

    private static void friendso(Minecraft mc) throws Exception {
        com.thelads.core.v1_8_9.social.FriendsScreen189 screen = new com.thelads.core.v1_8_9.social.FriendsScreen189(mc.currentScreen);
        mc.displayGuiScreen(screen);
        screen.ui().setTab(com.thelads.core.client.social.ui.FriendsScreenLogic.Tab.ADD);
        screen.ui().setAddFriendInput("");
        int[] keys = new int[] { org.lwjgl.input.Keyboard.KEY_B, org.lwjgl.input.Keyboard.KEY_O, org.lwjgl.input.Keyboard.KEY_B, org.lwjgl.input.Keyboard.KEY_O };
        char[] chars = new char[] { 'B', 'o', 'b', 'o' };
        for (int i = 0; i < keys.length; i++) {
            CoreProbe.tap(keys[i], chars[i]);
            mc.currentScreen.handleInput();
        }
        String val = screen.ui().addFriendInput();
        if (mc.currentScreen != screen || !"Bobo".equals(val)) {
            throw new IllegalStateException("friendso failed: currentScreen=" + mc.currentScreen + " input='" + val + "'");
        }
        LOGGER.info("Lads 1.8.9 qa friendso: screen={} input='{}' open=true", mc.currentScreen.getClass().getSimpleName(), val);
    }

    private static void stepFailed(String what, Exception e) {
        failedSteps++;
        QaProgress.result(QaProgress.Result.FAIL);
        LOGGER.error("Lads 1.8.9 qa step FAILED: {}: {}", what, e.toString());
    }

    /** QA: a servers.dat with no stored choice, Disabled and Enabled, read by the game's own list; the title Network button's entry. The file is put back. */
    private static void packs113(Minecraft mc) throws IOException {
        File file = new File(mc.mcDataDir, "servers.dat");
        byte[] before = file.exists() ? Files.readAllBytes(file.toPath()) : null;
        net.minecraft.nbt.NBTTagList servers = new net.minecraft.nbt.NBTTagList();
        for (String kind : new String[] {"none", "false", "true"}) {
            net.minecraft.nbt.NBTTagCompound entry = new net.minecraft.nbt.NBTTagCompound();
            entry.setString("name", "QA " + kind);
            entry.setString("ip", "qa-" + kind + ".invalid");
            if (!kind.equals("none")) entry.setBoolean("acceptTextures", kind.equals("true"));
            servers.appendTag(entry);
        }
        net.minecraft.nbt.NBTTagCompound root = new net.minecraft.nbt.NBTTagCompound();
        root.setTag("servers", servers);
        net.minecraft.nbt.CompressedStreamTools.write(root, file);
        net.minecraft.client.multiplayer.ServerList list = new net.minecraft.client.multiplayer.ServerList(mc);
        for (int i = 0; i < list.countServers(); i++) LOGGER.info("Lads 1.8.9 qa packs113: {} = {}", list.getServerData(i).serverIP, list.getServerData(i).getResourceMode());
        LOGGER.info("Lads 1.8.9 qa packs113: Network button entry = {}", new ServerData(com.thelads.core.client.LadsNetwork.NAME, com.thelads.core.client.LadsNetwork.ADDRESS, false).getResourceMode());
        if (before != null) Files.write(file.toPath(), before); else Files.delete(file.toPath());
    }

    private static void run(Minecraft mc, String[] s) throws Exception {
        String verb = s[0];
        switch (verb) {
            case "wait":
                waitTicks = duration(arg(s, 1));
                break;
            case "shot":
                pendingShot = arg(s, 1);
                waitTicks = 3;
                break;
            case "heap": // heap <tag>: live-object class histogram after a full GC (soak)
                com.thelads.core.client.qa.QaHeap.histogram(arg(s, 1), gameDir.resolve("lads-qa"));
                break;
            case "heapdump": // heapdump <tag>: live-object .hprof (GC-root paths)
                com.thelads.core.client.qa.QaHeap.heapDump(arg(s, 1), gameDir.resolve("lads-qa"));
                break;
            case "jfr": // jfr start|stop <tag>
                com.thelads.core.client.qa.QaHeap.jfr(arg(s, 1), arg(s, 2), gameDir.resolve("lads-qa"));
                break;
            case "safety": // safety <module or option gate> <address>
                LOGGER.info("Lads qa safety: {} on {} -> allowed={}", s[1], s[2], com.thelads.core.client.HypixelSafetyManager.isAllowedOn(s[1], s[2]));
                break;
            case "fps": // fps start|stop [tag]: average FPS in between
                com.thelads.core.client.qa.QaHeap.fps(arg(s, 1), s.length > 2 ? s[2] : "fps");
                break;
            case "sweep": // every module and option toggled and read back, then the Anti-Ban gate; sweep [filter|gate]
                // the button pass: which screen a button opened, closing it, the clipboard
                com.thelads.core.client.qa.FeatureSweepQa.screenName = () -> Minecraft.getMinecraft().currentScreen == null ? null : Minecraft.getMinecraft().currentScreen.getClass().getName();
                com.thelads.core.client.qa.FeatureSweepQa.closeScreen = () -> Minecraft.getMinecraft().displayGuiScreen(null);
                com.thelads.core.client.qa.FeatureSweepQa.clipboard = net.minecraft.client.gui.GuiScreen::getClipboardString;
                com.thelads.core.client.qa.FeatureSweepQa.start(rest(s, 1));
                sweep = true;
                break;
            case "ladsapi":
                LadsApiQa.recordProbe(s.length > 1 ? rest(s, 1) : ("step-" + index));
                break;
            case "import113":
                com.thelads.core.client.gui.ClientImportQa.step(((LadsSettingsScreen189) mc.currentScreen).ui(), s);
                break;
            case "packs113":
                packs113(mc);
                break;
            case "friendso":
                friendso(mc);
                break;
            case "textui": // sidebar friends|messages, best <uuid>, pin <world folder>, party ...
                if ("tab".equals(arg(s, 1))) ((com.thelads.core.v1_8_9.social.FriendsScreen189) mc.currentScreen).ui().setTab(com.thelads.core.client.social.ui.FriendsScreenLogic.Tab.valueOf(arg(s, 2).toUpperCase(Locale.ROOT)));
                else if (!com.thelads.core.client.qa.SocialQa.step(s, 1)) throw new IllegalArgumentException("textui: " + arg(s, 1));
                break;
            case "seedshots":
                com.thelads.core.client.qa.QaScreenshotFixtures.seed(gameDir);
                com.thelads.core.v1_8_9.gui.ScreenshotsScreen189.setQaFolder(gameDir.resolve("screenshots").toFile());
                break;
            case "restoreshots":
                com.thelads.core.v1_8_9.gui.ScreenshotsScreen189.setQaFolder(null);
                com.thelads.core.client.qa.QaScreenshotFixtures.restore(gameDir);
                break;
            case "assertshots": {
                if (!(mc.currentScreen instanceof com.thelads.core.v1_8_9.gui.ScreenshotsScreen189)) {
                    throw new IllegalStateException("assertshots: not on ScreenshotsScreen189: " + mc.currentScreen);
                }
                List<String> names = new ArrayList<String>();
                for (File f : ((com.thelads.core.v1_8_9.gui.ScreenshotsScreen189) mc.currentScreen).files()) {
                    names.add(f.getName());
                }
                com.thelads.core.client.qa.QaScreenshotFixtures.assertNewestFirst(names);
                LOGGER.info("Lads 1.8.9 qa newest-first: {}", names);
                break;
            }
            case "settings": {
                LadsSettingsScreen189 screen = new LadsSettingsScreen189(mc.currentScreen);
                mc.displayGuiScreen(screen);
                if (s.length > 1) screen.openModule(rest(s, 1));
                break;
            }
            case "settingsclick": { // a left click on that control of the open Lads settings screen, as on 26.x (never through the OS mouse)
                LadsSettingsScreen ui = ((LadsSettingsScreen189) mc.currentScreen).ui();
                String id = rest(s, 1);
                LadsSettingsScreen.Rect rect = ui.controlBounds(id);
                if (rect == null) {
                    for (String cid : ui.controlIds()) if (cid.startsWith(id)) { id = cid; rect = ui.controlBounds(cid); break; }
                }
                if (rect == null) throw new IllegalStateException("settingsclick: no control " + id + " in " + ui.controlIds());
                int x = rect.x() + rect.width() / 2, y = rect.y() + rect.height() / 2;
                ui.mouseClicked(x, y, 0);
                ui.mouseReleased(x, y, 0);
                LOGGER.info("Lads qa settingsclick: {} at {},{}", id, x, y);
                break;
            }
            case "modrow":
            case "pseudo":
            case "uidlg":
            case "uirow":
            case "screenrow": case "screenverify": case "hudrow": case "hudcheck": case "hudoff": case "keyrow": case "keyverify": case "chatlink": // weekly-maintenance area A rows
                QaAreaA189.step(mc, s);
                break;
            case "screen": {
                String target = arg(s, 1).toLowerCase(Locale.ROOT);
                if ("none".equals(target) || "close".equals(target)) {
                    mc.displayGuiScreen(null);
                } else if ("title".equals(target)) {
                    mc.displayGuiScreen(new GuiMainMenu());
                } else if ("pause".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiIngameMenu());
                } else if ("multiplayer".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiMultiplayer(mc.currentScreen));
                } else if ("options".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiOptions(mc.currentScreen, mc.gameSettings));
                } else if ("video".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiVideoSettings(mc.currentScreen, mc.gameSettings));
                } else if ("controls".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiControls(mc.currentScreen, mc.gameSettings));
                } else if ("sounds".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiScreenOptionsSounds(mc.currentScreen, mc.gameSettings));
                } else if ("language".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiLanguage(mc.currentScreen, mc.gameSettings, mc.getLanguageManager()));
                } else if ("skin".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiCustomizeSkin(mc.currentScreen));
                } else if ("packs".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiScreenResourcePacks(mc.currentScreen));
                } else if ("worlds".equals(target)) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.GuiSelectWorld(mc.currentScreen));
                } else if ("friends".equals(target)) {
                    mc.displayGuiScreen(new com.thelads.core.v1_8_9.social.FriendsScreen189(mc.currentScreen));
                } else if ("screenshots".equals(target)) {
                    mc.displayGuiScreen(new com.thelads.core.v1_8_9.gui.ScreenshotsScreen189(mc.currentScreen));
                } else if ("lads".equals(target) || "settings".equals(target)) {
                    LadsSettingsScreen189 ladsScreen = new LadsSettingsScreen189(mc.currentScreen);
                    mc.displayGuiScreen(ladsScreen);
                    if (s.length > 2) ladsScreen.openModule(rest(s, 2));
                }
                break;
            }
            case "srv":
                ServerListQa189.step(mc, s);
                break;
            case "titlelayoutlist": // the title's Layout button pressed (its Legacy / New list opens)
                com.thelads.core.v1_8_9.gui.LadsTitleScreen189.INSTANCE.qaOpenLayoutList();
                break;
            case "titlelayout": // what the title's layout toggle does
                com.thelads.core.modules.TitleScreenModule.toggleLayout();
                break;
            case "titlepanorama": // the title Panorama setting: titlepanorama on | off
                com.thelads.core.modules.TitleScreenModule.setPanorama(!"off".equals(arg(s, 1)));
                break;
            case "panoramaversion": {
                com.thelads.core.config.Module mod = com.thelads.core.config.ModuleManager.getInstance().getModule("TitleScreen");
                if (mod != null && mod.getOption(com.thelads.core.modules.TitleScreenModule.PANORAMA_VERSION) instanceof com.thelads.core.config.DropdownOption) {
                    ((com.thelads.core.config.DropdownOption) mod.getOption(com.thelads.core.modules.TitleScreenModule.PANORAMA_VERSION)).select(arg(s, 1));
                    com.thelads.core.config.ConfigManager.save();
                }
                break;
            }
            case "gui": { // the GUI scale, 0 = auto
                mc.gameSettings.guiScale = Integer.parseInt(arg(s, 1));
                net.minecraft.client.gui.ScaledResolution r = new net.minecraft.client.gui.ScaledResolution(mc);
                if (mc.currentScreen != null) mc.currentScreen.onResize(mc, r.getScaledWidth(), r.getScaledHeight());
                break;
            }
            case "wintitle": {
                final String disp = org.lwjgl.opengl.Display.getTitle();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Process p = new ProcessBuilder("powershell", "-NoProfile", "-Command",
                                "Get-Process java* | Select MainWindowTitle | ForEach-Object { $_.MainWindowTitle } | Where-Object { $_ }").redirectErrorStream(true).start();
                            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
                            String line = br.readLine();
                            p.waitFor();
                            LOGGER.info("Lads qa wintitle: {} (Display={})", line == null ? "" : line.trim(), disp);
                        } catch (Exception e) {
                            LOGGER.error("Lads qa wintitle err: {}", e.toString());
                        }
                    }
                }, "LadsQaWinTitle").start();
                waitTicks = 25;
                break;
            }
            case "disconnect":
                if (mc.theWorld != null) {
                    mc.theWorld.sendQuittingDisconnectingPacket();
                    mc.loadWorld((WorldClient) null);
                }
                mc.displayGuiScreen(new GuiMainMenu());
                break;
            case "connect": {
                String address = arg(s, 1);
                if (mc.theWorld != null) {
                    mc.theWorld.sendQuittingDisconnectingPacket();
                    mc.loadWorld((WorldClient) null);
                }
                ServerData data = new ServerData("QA", address, false);
                mc.displayGuiScreen(new GuiConnecting(new GuiMainMenu(), mc, data));
                break;
            }
            case "cmd":
                if (mc.thePlayer != null) {
                    mc.thePlayer.sendChatMessage("/" + rest(s, 1).replaceFirst("^/", ""));
                }
                break;
            case "chat":
                if (mc.thePlayer != null) {
                    mc.thePlayer.sendChatMessage(rest(s, 1));
                }
                break;
            case "srvcmd": { // a command run by the integrated server itself (full permission: QA worlds have cheats off)
                final net.minecraft.server.MinecraftServer server = mc.getIntegratedServer();
                if (server == null) throw new IllegalStateException("srvcmd: no integrated server");
                final String command = rest(s, 1).replaceFirst("^/", "");
                server.addScheduledTask(() -> server.getCommandManager().executeCommand(server, command));
                break;
            }
            case "look": mc.thePlayer.rotationYaw = Float.parseFloat(arg(s, 1)); mc.thePlayer.rotationPitch = Float.parseFloat(arg(s, 2)); break;
            case "bind": { // bind <part of the key binding's name> <one character>, as on the other versions
                net.minecraft.client.settings.KeyBinding found = null;
                for (net.minecraft.client.settings.KeyBinding k : mc.gameSettings.keyBindings)
                    if (k.getKeyDescription().toLowerCase(Locale.ROOT).contains(arg(s, 1).toLowerCase(Locale.ROOT))) { found = k; break; }
                if (found == null) throw new IllegalArgumentException("bind: no key binding named like '" + arg(s, 1) + "'");
                found.setKeyCode(keyCode(arg(s, 2)));
                net.minecraft.client.settings.KeyBinding.resetKeyBindingArrayAndHash();
                LOGGER.info("Lads qa bind: {} -> {}", found.getKeyDescription(), org.lwjgl.input.Keyboard.getKeyName(found.getKeyCode()));
                break;
            }
            case "key": { // key <one character>: what the game does with a real press (LWJGL 2 has no synthetic keyboard events)
                int code = keyCode(arg(s, 1));
                net.minecraft.client.settings.KeyBinding.setKeyBindState(code, true);
                net.minecraft.client.settings.KeyBinding.onTick(code);
                net.minecraft.client.settings.KeyBinding.setKeyBindState(code, false);
                break;
            }
            case "lookat": { // face the fake player
                if (qaFake == null) throw new IllegalStateException("no fake player");
                double dx = qaFake.posX - mc.thePlayer.posX, dz = qaFake.posZ - mc.thePlayer.posZ;
                mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz)); mc.thePlayer.rotationPitch = 0;
                break;
            }
            case "fakemove":
                if (qaFake == null) throw new IllegalStateException("no fake player");
                qaFake.setPositionAndRotation(mc.thePlayer.posX + Double.parseDouble(arg(s, 1)), mc.thePlayer.posY, mc.thePlayer.posZ + Double.parseDouble(arg(s, 2)), qaFake.rotationYaw, 0);
                LOGGER.info("Lads qa fakemove: {} blocks", qaFake.getDistanceToEntity(mc.thePlayer));
                break;
            case "fakeplayer": { // fakeplayer <dx> <dz> | off: a client-side player in a sword and diamond armour
                if (qaFake != null) { mc.theWorld.removeEntityFromWorld(-7001); qaFake = null; }
                if (s.length > 1 && !"off".equalsIgnoreCase(s[1])) {
                    qaFake = new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "QaFar"));
                    float yaw = mc.thePlayer.rotationYaw + 180;
                    qaFake.setPositionAndRotation(mc.thePlayer.posX + Double.parseDouble(arg(s, 1)), mc.thePlayer.posY, mc.thePlayer.posZ + Double.parseDouble(arg(s, 2)), yaw, 0);
                    qaFake.rotationYawHead = yaw; qaFake.renderYawOffset = yaw;
                    qaFake.setCurrentItemOrArmor(0, new net.minecraft.item.ItemStack(net.minecraft.init.Items.diamond_sword));
                    qaFake.setCurrentItemOrArmor(4, new net.minecraft.item.ItemStack(net.minecraft.init.Items.diamond_helmet));
                    qaFake.setCurrentItemOrArmor(3, new net.minecraft.item.ItemStack(net.minecraft.init.Items.diamond_chestplate));
                    mc.theWorld.addEntityToWorld(-7001, qaFake);
                    LOGGER.info("Lads qa fakeplayer: at {} {} {} ({} blocks)", qaFake.posX, qaFake.posY, qaFake.posZ, qaFake.getDistanceToEntity(mc.thePlayer));
                }
                break;
            }
            case "hold": { // hold tab [off]: the player list, as holding Tab (the QA bar steps aside: both sit at the top)
                if (!"tab".equalsIgnoreCase(arg(s, 1))) throw new IllegalArgumentException("hold: tab");
                boolean down = !"off".equalsIgnoreCase(s.length > 2 ? s[2] : "on");
                holdTab = down;
                net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindPlayerList.getKeyCode(), down);
                com.thelads.core.client.qa.QaProgress.hide(down);
                break;
            }
            case "log":
                LOGGER.info("Lads 1.8.9 qa log: {}", rest(s, 1));
                break;
            case "regioncache": { // the chunk builder's block cache read 3 blocks past its section (crash G16): the world's state, no exception
                net.minecraft.util.BlockPos p = new net.minecraft.util.BlockPos(mc.thePlayer);
                net.minecraft.util.BlockPos o = new net.minecraft.util.BlockPos(p.getX() >> 4 << 4, p.getY() >> 4 << 4, p.getZ() >> 4 << 4);
                net.minecraft.client.renderer.RegionRenderCache cache = new net.minecraft.client.renderer.RegionRenderCache(mc.theWorld, o.add(-1, -1, -1), o.add(16, 16, 16), 1);
                for (net.minecraft.util.BlockPos q : new net.minecraft.util.BlockPos[] {o.add(18, 0, 0), o.add(0, 0, 18), o.add(-3, 0, 0), o.add(5, -1, 5), o.add(5, 5, 5)}) {
                    Object got = cache.getBlockState(q), want = mc.theWorld.getBlockState(q);
                    if (got != want) throw new IllegalStateException("regioncache " + q + ": " + got + " != " + want);
                }
                LOGGER.info("Lads 1.8.9 qa regioncache: PASS 5 positions match the world (section {})", o);
                break;
            }
            case "account": { // account <offline name> | account ms <name>: the switcher open and that account clicked
                if (!(mc.currentScreen instanceof com.thelads.core.v1_8_9.gui.AccountSwitcherScreen189)) mc.displayGuiScreen(new com.thelads.core.v1_8_9.gui.AccountSwitcherScreen189(mc.currentScreen));
                com.thelads.core.client.auth.AccountSwitcherScreen ui = ((com.thelads.core.v1_8_9.gui.AccountSwitcherScreen189) mc.currentScreen).ui();
                if (arg(s, 1).equals("ms")) { com.thelads.core.client.auth.LadsAccount ms = new com.thelads.core.client.auth.LadsAccount(arg(s, 2), "069a79f444e94726a5befca90e38aaf5", "microsoft", "0"); ui.getAccounts().add(ms); ui.selectAccount(ms); }
                else ui.addOfflineAccount(arg(s, 1));
                break;
            }
            case "session":
                LOGGER.info("Lads 1.8.9 qa session: name={} uuid={} screen={} status={}", mc.getSession().getUsername(), mc.getSession().getPlayerID(),
                    mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName(),
                    mc.currentScreen instanceof com.thelads.core.v1_8_9.gui.AccountSwitcherScreen189 ? ((com.thelads.core.v1_8_9.gui.AccountSwitcherScreen189) mc.currentScreen).ui().getStatusMessage() : "");
                break;
            case "spworld":
                mc.launchIntegratedServer("qa_b1_sp_189", "QA Singleplayer",
                    new net.minecraft.world.WorldSettings(135L, net.minecraft.world.WorldSettings.GameType.CREATIVE, false, false, net.minecraft.world.WorldType.FLAT));
                break;
            case "world":
                break;
            case "rmspworld": {
                Path sp = gameDir.resolve("saves").resolve("qa_b1_sp_189");
                if (Files.exists(sp)) {
                    java.util.Comparator<Path> rev = java.util.Comparator.reverseOrder();
                    for (Path p : Files.walk(sp).sorted(rev).toArray(Path[]::new)) Files.deleteIfExists(p);
                }
                break;
            }
            case "quit":
                LOGGER.info("Lads 1.8.9 qa quit requested");
                scriptDone = true;
                phase = Phase.DONE;
                QaProgress.done();
                LOGGER.info("Lads 1.8.9 qa script END: {} passed, {} failed", passed + 1, failedSteps);
                LOGGER.info("Lads qa script END: {} passed, {} failed", passed + 1, failedSteps);
                mc.shutdown();
                break;
            default:
                throw new IllegalArgumentException("unknown step '" + verb + "'");
        }
    }

    static void shot(Minecraft mc, String name) {
        Path p = Paths.get(name.endsWith(".png") ? name : (name + ".png"));
        Path output = p.isAbsolute() ? p : (name.contains("/") || name.contains("\\") ? gameDir.resolve(p) : gameDir.resolve("screenshots").resolve(name + ".png"));
        File file = output.toFile();
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        ScreenShotHelper.saveScreenshot(parent, file.getName(), mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        if (!p.isAbsolute() && (name.startsWith("artifacts/") || name.startsWith("artifacts\\"))) {
            Path cwdOutput = Paths.get("").toAbsolutePath().resolve(p);
            if (!cwdOutput.normalize().equals(output.normalize())) {
                try {
                    File cwdFile = cwdOutput.toFile();
                    File cwdParent = cwdFile.getParentFile();
                    if (cwdParent != null) cwdParent.mkdirs();
                    ScreenShotHelper.saveScreenshot(cwdParent, cwdFile.getName(), mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                } catch (Throwable ignored) {}
            }
        }
    }

    private static int duration(String v) {
        v = v.toLowerCase(Locale.ROOT);
        if (v.endsWith("ms")) return Math.max(1, Integer.parseInt(v.substring(0, v.length() - 2)) / 50);
        if (v.endsWith("s")) return Math.max(1, (int) Math.round(Double.parseDouble(v.substring(0, v.length() - 1)) * 20));
        return Math.max(1, Integer.parseInt(v));
    }

    private static int keyCode(String name) {
        int code = org.lwjgl.input.Keyboard.getKeyIndex(name.toUpperCase(Locale.ROOT));
        if (code == org.lwjgl.input.Keyboard.KEY_NONE) throw new IllegalArgumentException("no key named '" + name + "'");
        return code;
    }

    private static String arg(String[] s, int i) {
        if (i >= s.length) throw new IllegalArgumentException("'" + s[0] + "' needs argument " + i);
        return s[i];
    }

    private static String rest(String[] s, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(s, Math.min(from, s.length), s.length));
    }

    private static List<String[]> parse(Path file) throws IOException {
        List<String[]> out = new ArrayList<String[]>();
        for (String raw : Files.readAllLines(file)) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            List<String> tokens = new ArrayList<String>();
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
        return out;
    }

    private static void fail(String where, Exception e) {
        failed = true;
        QaProgress.result(QaProgress.Result.FAIL);
        QaProgress.done();
        LOGGER.error("Lads 1.8.9 QA FAILED: {}: {}", where, e.toString(), e);
    }
}
