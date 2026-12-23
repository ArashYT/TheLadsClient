package com.thelads.core.v1_21_11.feature;

import com.google.gson.JsonElement;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.thelads.core.client.ChatHeads;
import com.thelads.core.config.BoolOption;
import com.thelads.core.config.DropdownOption;
import com.thelads.core.config.HudSettings;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.Option;
import com.thelads.core.modules.ToggleNametagsModule;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.GuiMessage;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.world.entity.player.PlayerSkin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * QA only (auto-world run with -Dthelads.verifyChatHeads=true): Chat Heads in the QA world, with the Chat module's timestamps on.
 * A second player, Lads_Tester (Lads nickname "Testy"), joins the client's tab list. Then: own chat sent to the integrated server
 * (signed, back with the sender), the tester's signed chat, server lines with rank prefixes and colour codes for the tester and for
 * the own player (long enough to wrap), a similar unknown name and a plain server line. Each message's head and where it goes
 * (Position Before name, the default: just before the sender's name) are checked, then chatheads-1-closed, -2-open (chat
 * screen), -3-startofline (Position Start of line with Keep text aligned), -4-hudcap (HUD FPS cap 20: replayed HUD frames) and
 * -5-off (Chat Heads off, vanilla chat) are saved, then the Chat module's page with the Chat Heads options (-6-settings-on), with
 * Chat Heads off, which hides them (-7-settings-off), and the module search for "chat heads" (-8-search: no module of that name,
 * only Chat). Everything is put back. With a chat_heads jar loaded it checks that Lads stood down.
 */
final class ChatHeadsCapture {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final long PHASE = 1_500_000_000L;
    private static final String[] SHOTS = {"chatheads-1-closed", "chatheads-2-open", "chatheads-3-startofline", "chatheads-4-hudcap", "chatheads-5-off",
        "chatheads-6-settings-on", "chatheads-7-settings-off", "chatheads-8-search"};
    private static final GameProfile TESTER = new GameProfile(UUID.fromString("6f3b2c1a-0d4e-4f5a-9b8c-7d6e5f4a3b2c"), "Lads_Tester");
    /** The settings page is photographed at GUI scale 1 (roomy layout) and scrolled to the last options once. */
    private static int guiScaleWas;
    private static boolean scrolled;
    private static final List<String> FAILURES = new ArrayList<>();
    private static final Map<Option, JsonElement> OPTIONS = new LinkedHashMap<>();
    private static final Map<Module, Boolean> ENABLED = new LinkedHashMap<>();
    private static int step = -1, saved;
    private static long due;
    private static boolean capturing, hudCap;
    private static int hudLimit;
    private ChatHeadsCapture() {}

    static boolean requested() { return Boolean.getBoolean("thelads.verifyChatHeads"); }
    static boolean busy() { return step >= 0 && step < SHOTS.length; }
    /** Requested and not finished: the world capture waits for it, so the run does not end first. */
    static boolean pending() { return requested() && step < SHOTS.length; }

    static void tick(boolean ready) {
        if (step >= 0 || !ready || !requested()) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            for (String name : new String[] {"Chat", "Nametags"}) {
                Module module = ModuleManager.getInstance().getModule(name);
                ENABLED.put(module, module.isEnabled());
                for (Option option : module.getOptions()) OPTIONS.put(option, option.save().deepCopy());
            }
            hudCap = HudSettings.getInstance().isHudFpsCapEnabled();
            hudLimit = HudSettings.getInstance().getHudFpsLimit();
            Module heads = ModuleManager.getInstance().getModule(ChatHeads.MODULE);
            LOGGER.info("Lads chat heads capture: Chat Heads as loaded from the config (a migrated old module): {}",
                java.util.stream.Stream.of(ChatHeads.ENABLED, ChatHeads.POSITION, ChatHeads.BY_NAME, ChatHeads.ALIGNED)
                    .map(name -> name + "=" + heads.getOption(name).save()).collect(java.util.stream.Collectors.joining(", ")));
            for (String option : new String[] {ChatHeads.ENABLED, ChatHeads.POSITION, ChatHeads.BY_NAME, ChatHeads.ALIGNED}) heads.getOption(option).reset();
            check(ModuleManager.getInstance().getModule("Chat Heads") == null, "Chat Heads is options of the Chat module, not a module of its own");
            ((BoolOption) ModuleManager.getInstance().getModule("Chat").getOption("Timestamps")).set(true);
            ToggleNametagsModule tags = (ToggleNametagsModule) ModuleManager.getInstance().getModule("Nametags");
            tags.setEnabled(true);
            tags.nicknames.setValue("Lads_Tester=Testy");
            tabList(mc.getConnection(), true);
            ChatComponent chat = mc.gui.getChat();
            chat.clearMessages(false);
            String own = mc.getUser().getName();
            mc.getConnection().sendChat("my own chat, signed and sent back by the server");
            mc.getChatListener().handlePlayerChatMessage(PlayerChatMessage.unsigned(TESTER.id(), "hi, this is a second player's signed chat"),
                TESTER, ChatType.bind(ChatType.CHAT, mc.level.registryAccess(), Component.literal(TESTER.name())));
            mc.getChatListener().handleSystemMessage(Component.literal("§c[Admin] §fLads_Tester§7: §fplugin chat with a rank and colour codes"), true);
            mc.getChatListener().handleSystemMessage(Component.empty().append(Component.literal("[VIP+] ").withStyle(ChatFormatting.GOLD))
                .append(Component.literal(own).withStyle(ChatFormatting.WHITE)).append(Component.literal(" » a long plugin line from me that "
                    + "wraps onto more lines: only its first line has the head, the rest lines up after it")), true);
            mc.getChatListener().handleSystemMessage(Component.literal("Lads_Tester2 joined the game").withStyle(ChatFormatting.YELLOW), true);
            mc.getChatListener().handleSystemMessage(Component.literal("Server restarting in 5 minutes"), true);
            LOGGER.info("Lads chat heads capture BEGIN: {} shots; own player {}, second player {} (Testy)", SHOTS.length, own, TESTER.name());
            step = 0;
            due = System.nanoTime() + PHASE;
        } catch (Exception failure) {
            fail("start: " + failure);
            finish();
        }
    }

    /** Each completed game frame (NativeWorldVerification.renderedFrame). */
    static void frame(RenderTarget target, Path game) {
        if (step < 0 || step >= SHOTS.length || capturing || System.nanoTime() < due) return;
        capturing = true;
        if ((step == 5 || step == 6) && !scrolled && Minecraft.getInstance().screen instanceof com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111 page) {
            scrolled = true;
            page.ui().mouseScrolled(250, 250, -60);
            due = System.nanoTime() + 1_200_000_000L;
            capturing = false;
            return;
        }
        if (step == 0) checkHeads();
        String name = SHOTS[step];
        try {
            Path folder = game.resolve("screenshots");
            Files.createDirectories(folder);
            if (!folder.toRealPath().startsWith(game)) throw new java.io.IOException("QA screenshot folder is outside the isolated game directory");
            Path output = folder.resolve(name + ".png");
            net.minecraft.client.Screenshot.takeScreenshot(target, image -> {
                try { image.writeToFile(output); saved++; LOGGER.info("Lads chat heads frame {}", output); }
                catch (Exception failure) { fail(name + ": " + failure); }
                finally { image.close(); Minecraft.getInstance().execute(ChatHeadsCapture::next); }
            });
        } catch (Exception failure) {
            fail(name + ": " + failure);
            next();
        }
    }

    /** The shot of this step is saved: set up the next one. */
    private static void next() {
        capturing = false;
        Minecraft mc = Minecraft.getInstance();
        Module heads = ModuleManager.getInstance().getModule(ChatHeads.MODULE);
        try {
            switch (step) {
                case 0 -> mc.setScreen(new ChatScreen("", false));
                case 1 -> {
                    ((DropdownOption) heads.getOption(ChatHeads.POSITION)).setIndex(1);
                    ((BoolOption) heads.getOption(ChatHeads.ALIGNED)).set(true);
                }
                case 2 -> {
                    ((DropdownOption) heads.getOption(ChatHeads.POSITION)).setIndex(0);
                    ((BoolOption) heads.getOption(ChatHeads.ALIGNED)).set(false);
                    mc.setScreen(null);
                    HudSettings.getInstance().setHudFpsCapEnabled(true);
                    HudSettings.getInstance().setHudFpsLimit(20);
                }
                case 3 -> {
                    HudSettings.getInstance().setHudFpsCapEnabled(hudCap);
                    HudSettings.getInstance().setHudFpsLimit(hudLimit);
                    ((BoolOption) heads.getOption(ChatHeads.ENABLED)).set(false);
                }
                case 4 -> {
                    ((BoolOption) heads.getOption(ChatHeads.ENABLED)).set(true);
                    guiScaleWas = mc.options.guiScale().get();
                    mc.options.guiScale().set(1);
                    mc.resizeDisplay();
                    scrolled = false;
                    mc.setScreen(new com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111(null));
                    ((com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111) mc.screen).openModule("Chat");
                }
                case 5 -> ((BoolOption) heads.getOption(ChatHeads.ENABLED)).set(false);
                case 6 -> {
                    var settings = new com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111(null);
                    settings.ui().setSearchQuery("chat heads");
                    mc.setScreen(settings);
                }
                default -> { finish(); return; }
            }
        } catch (Exception failure) { fail(SHOTS[step] + " next: " + failure); }
        step++;
        due = System.nanoTime() + PHASE;
    }

    /** Every message has the head it should: by sender for signed chat, by name for the rest, none without a player. */
    private static void checkHeads() {
        Minecraft mc = Minecraft.getInstance();
        try {
            var field = MemberQa12111.field(ChatComponent.class, "field_2061", "Ljava/util/List;");
            field.setAccessible(true);
            @SuppressWarnings("unchecked") List<GuiMessage> messages = (List<GuiMessage>) field.get(mc.gui.getChat());
            if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("chat_heads")) {
                // A Chat Heads jar left in the mods folder: Lads stands down, so the shots show only that jar's heads.
                check(messages.stream().noneMatch(m -> ((NativeChatHeads.Sender) (Object) m).lads$head() != null), "chat_heads jar loaded: no message has a Lads head");
                return;
            }
            String own = texture(mc.getConnection().getPlayerInfo(mc.player.getUUID())::getSkin);
            String tester = texture(mc.getConnection().getPlayerInfo(TESTER.id())::getSkin);
            check(!own.equals(tester), "own and second player have different skins (" + own + ", " + tester + ")");
            check(messages.stream().anyMatch(m -> m.content().getString().contains("Testy§7: ")), "the rank line shows the Lads nickname Testy");
            expect(messages, "my own chat", own);
            expect(messages, "second player's signed chat", tester);
            expect(messages, "plugin chat with a rank", tester); // "Lads_Tester" was renamed "Testy" before its head was found
            expect(messages, "a long plugin line from me", own);
            expect(messages, "Lads_Tester2 joined", null);
            expect(messages, "Server restarting", null);
            check(ChatHeads.beforeName(), "Position defaults to Before name");
            expectAt(messages, "my own chat", mc.getUser().getName());
            expectAt(messages, "second player's signed chat", "Testy", TESTER.name());
            expectAt(messages, "plugin chat with a rank", "Testy");
            expectAt(messages, "a long plugin line from me", mc.getUser().getName());
        } catch (Exception failure) { fail("heads: " + failure); }
    }

    private static void expect(List<GuiMessage> messages, String text, String texture) {
        for (GuiMessage message : messages) {
            if (!message.content().getString().contains(text)) continue;
            Supplier<PlayerSkin> head = ((NativeChatHeads.Sender) (Object) message).lads$head();
            String actual = head == null ? null : texture(head);
            check(java.util.Objects.equals(actual, texture), "\"" + message.content().getString() + "\" has head " + actual + " (expected " + texture + ")");
            return;
        }
        fail("no chat message containing \"" + text + "\"");
    }

    /** Before name: the head goes just before the first of {@code names}, after any timestamp and rank (code points, formatting skipped). */
    private static void expectAt(List<GuiMessage> messages, String text, String... names) {
        for (GuiMessage message : messages) {
            String plain = message.content().getString().replaceAll("(?s)§.", "");
            if (!plain.contains(text)) continue;
            int at = ((NativeChatHeads.Sender) (Object) message).lads$at(), expected = Integer.MAX_VALUE;
            for (String name : names) if (plain.indexOf(name) >= 0) expected = Math.min(expected, plain.indexOf(name));
            String name = names[0];
            check(expected > 0 && expected < plain.length() && at == plain.codePointCount(0, expected), "\"" + plain + "\": head before " + name + " at " + at + " (expected " + expected + ")");
            return;
        }
        fail("no chat message containing \"" + text + "\"");
    }

    private static String texture(Supplier<PlayerSkin> skin) { return skin.get().body().texturePath().toString(); }

    /** Adds (or removes) the second player in the client's own tab list; the server never hears of it. */
    @SuppressWarnings("unchecked")
    private static void tabList(ClientPacketListener connection, boolean add) throws ReflectiveOperationException {
        var map = MemberQa12111.field(ClientPacketListener.class, "field_3693", "Ljava/util/Map;");
        var listed = MemberQa12111.field(ClientPacketListener.class, "field_40489", "Ljava/util/Set;");
        map.setAccessible(true);
        listed.setAccessible(true);
        Map<UUID, PlayerInfo> infos = (Map<UUID, PlayerInfo>) map.get(connection);
        Set<PlayerInfo> shown = (Set<PlayerInfo>) listed.get(connection);
        if (add) {
            PlayerInfo info = new PlayerInfo(TESTER, false);
            infos.put(TESTER.id(), info);
            shown.add(info);
        } else {
            PlayerInfo info = infos.remove(TESTER.id());
            if (info != null) shown.remove(info);
        }
    }

    private static void finish() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ChatScreen || mc.screen instanceof com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111) mc.setScreen(null);
        try { if (mc.getConnection() != null) tabList(mc.getConnection(), false); } catch (Exception failure) { fail("tab list: " + failure); }
        OPTIONS.forEach(Option::load);
        ENABLED.forEach(Module::setEnabled);
        HudSettings.getInstance().setHudFpsCapEnabled(hudCap);
        HudSettings.getInstance().setHudFpsLimit(hudLimit);
        if (guiScaleWas != 0) { mc.options.guiScale().set(guiScaleWas); mc.resizeDisplay(); }
        step = SHOTS.length;
        if (FAILURES.isEmpty()) LOGGER.info("Lads chat heads capture END: {} frames saved, 0 failed", saved);
        else LOGGER.error("Lads chat heads capture FAILED: {}", String.join(" | ", FAILURES));
    }

    private static void check(boolean result, String description) {
        if (result) LOGGER.info("Lads chat heads capture PASS: {}", description);
        else fail(description);
    }
    private static void fail(String failure) {
        FAILURES.add(failure);
        LOGGER.error("Lads chat heads capture check failed: {}", failure);
    }
}
