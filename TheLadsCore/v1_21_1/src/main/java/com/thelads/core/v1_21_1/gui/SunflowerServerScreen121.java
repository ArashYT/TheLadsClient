package com.thelads.core.v1_21_1.gui;

import com.mojang.blaze3d.platform.NativeImage;
import com.thelads.core.client.SunflowerWake;
import com.thelads.core.client.gui.SunflowerDecor;
import com.thelads.core.client.gui.LadsPalette;
import com.thelads.core.client.social.FriendEntry;
import com.thelads.core.client.social.SocialState;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import com.thelads.core.v1_21_1.social.FriendsScreen121;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Sunflower MC's multiplayer screen: the pack's server on one tab, the friends who are hosting worlds on the other.
 * No add, edit, delete or discover: the pack has one server, saved for the player on first open.
 */
public class SunflowerServerScreen121 extends Screen {
    public static final String NAME = "Sunflower MC";
    public static final String ADDRESS = "mypreciousreighleyissupercuteandlovable.arashyt.ca";
    private static final long PING_EVERY_MS = 10000;
    private static final long PING_STALE_MS = 25000, PING_GIVE_UP_MS = 8000;
    private static final int ROW_H = 30, ROWS_TOP = 76, MAX_ROWS = 6;

    private final Screen parent;
    private final ServerData server;
    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private final FaviconTexture favicon;
    private boolean friendsTab;
    private byte[] uploadedIcon;
    private boolean refreshing; // Refresh was clicked and no answer has come since
    private long lastPing, firstPing;
    // The last answer, kept here: every new ping blanks the entry's own text until the server answers again
    private volatile long lastPong;
    private volatile boolean pingFailed, pongSeen, asleep;
    private Object seenAnswer;
    private volatile List<Component> motd = List.of();
    private volatile String players = "";
    private java.util.UUID selected;
    private List<FriendEntry> hosting = new ArrayList<>();
    private Button join;

    public SunflowerServerScreen121(Screen parent) {
        super(Component.literal(NAME));
        this.parent = parent;
        String address = System.getProperty("lads.sunflowerAddress", ADDRESS); // QA: a local test server
        this.server = PauseMultiplayer121.ensureServerEntry(Minecraft.getInstance(), NAME, address);
        this.favicon = FaviconTexture.forServer(Minecraft.getInstance().getTextureManager(), address);
    }

    @Override
    protected void init() {
        int cx = width / 2;
        addRenderableWidget(Button.builder(Component.literal(NAME), b -> showTab(false)).bounds(cx - 152, 24, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Friends' Worlds"), b -> showTab(true)).bounds(cx + 2, 24, 150, 20).build());
        join = addRenderableWidget(Button.builder(Component.literal("Join"), b -> onJoin()).bounds(cx - 130, height - 62, 260, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Refresh"), b -> refresh()).bounds(cx - 130, height - 36, 128, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(cx + 2, height - 36, 128, 20).build());
        refreshFriends();
        updateJoin();
    }

    private void showTab(boolean friends) {
        friendsTab = friends;
        selected = null;
        refreshFriends();
        updateJoin();
    }

    /** Pings on the next tick; the last MOTD and icon stay up until the answer replaces them. */
    private void refresh() {
        pinger.removeAll();
        lastPing = firstPing = 0;
        pingFailed = false;
        refreshing = true;
        refreshFriends();
        updateJoin();
    }

    private void refreshFriends() {
        List<FriendEntry> all = new ArrayList<>();
        for (FriendEntry f : SocialState.get().friends()) {
            if (f.presence() != null && f.presence().online() && f.presence().world() != null) all.add(f);
        }
        hosting = all;
    }

    private FriendEntry selectedFriend() {
        for (FriendEntry f : hosting) if (f.id().equals(selected)) return f;
        return null;
    }

    private int rows() {
        return Math.max(1, Math.min(MAX_ROWS, (height - 62 - ROWS_TOP - 12) / ROW_H));
    }

    private void updateJoin() {
        if (join == null) return;
        FriendEntry f = selectedFriend();
        join.active = !friendsTab || (f != null && SocialState.get().canJoin(f).ok());
        join.setMessage(Component.literal(!friendsTab && asleep && answering() ? "Wake up & Join" : "Join"));
    }

    /** The last answer is recent and no ping has failed since. */
    private boolean answering() {
        return !pingFailed && lastPong != 0 && System.currentTimeMillis() - lastPong < PING_STALE_MS;
    }

    /** QA: which tab is shown, and the row of a hosting friend (-1 when not listed). */
    public boolean friendsTabShown() { return friendsTab; }

    public int hostingRow(String displayName) {
        for (int i = 0; i < hosting.size() && i < rows(); i++) {
            FriendEntry f = hosting.get(i);
            if (displayName.equalsIgnoreCase(f.name()) || displayName.equalsIgnoreCase(f.displayName())) return i;
        }
        return -1;
    }

    public static int rowY(int row) { return ROWS_TOP + row * ROW_H + ROW_H / 2 - 2; }

    private void onJoin() {
        if (!friendsTab) {
            if (answering() && !asleep) ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(server.ip), server, false, null);
            else minecraft.setScreen(new SunflowerWakeScreen121(this, server));
        } else if (selectedFriend() != null) {
            if (SocialState.get().joinQuestion(selected) != null) {
                minecraft.setScreen(new FriendsScreen121(this)); // "Leave X and join Y?" is asked on the Friends screen
            } else {
                SocialState.get().requestJoin(selected);
            }
        }
    }

    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        if (now - lastPing >= PING_EVERY_MS) {
            lastPing = now;
            if (firstPing == 0) firstPing = now;
            // A plain status ping, the same the vanilla server list sends; off the render thread.
            // Own thread, not the common ForkJoin pool: its threads carry the system class loader, where the server
            // address check (a ServiceLoader lookup) fails to initialise and then breaks every later ping and Join.
            Thread ping = new Thread(() -> {
                try {
                    pinger.pingServer(server, () -> {}, () -> {
                        pongSeen = true;
                        answered();
                    });
                } catch (Throwable e) {
                    pingFailed = true;
                }
            }, "Sunflower Server Pinger");
            ping.setDaemon(true);
            ping.start();
        }
        pinger.tick(); // answers and dropped connections are handled here, as on the vanilla list
        // The status answer fills the server entry; the pong after it only adds the ping time. Take the answer
        // itself, so a late or missing pong can't make an answering server look asleep.
        var answer = server.players;
        if (answer != null && answer != seenAnswer) {
            seenAnswer = answer;
            answered();
        }
        refreshFriends(); // both tabs: the count on the Friends' Worlds tab
        updateJoin();
    }

    private void answered() {
        asleep = server.version != null && SunflowerWake.asleep(server.version.getString());
        var count = server.players;
        players = count != null ? count.online() + " of " + count.max() + " online" : "Online";
        pingFailed = false;
        refreshing = false;
        lastPong = System.currentTimeMillis();
        try {
            motd = motdLines(server.motd);
        } catch (RuntimeException e) {
            motd = List.of(); // an odd MOTD must not cost the status line
        }
    }

    @Override
    public void removed() {
        pinger.removeAll();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
        int cx = width / 2;
        String heading = friendsTab ? "Friends' Worlds" : NAME;
        g.drawCenteredString(font, Component.literal(heading), cx, 60, LadsPalette.TEXT);
        var decor = new GuiGraphicsLadsAdapter121(g, font);
        SunflowerDecor.corner(decor, cx - font.width(heading) / 2 - 16, 58, 12);
        SunflowerDecor.corner(decor, cx + font.width(heading) / 2 + 4, 58, 12);
        if (!friendsTab) {
            uploadFavicon();
            long now = System.currentTimeMillis();
            boolean online = lastPong != 0 && now - lastPong < PING_STALE_MS;
            g.fill(cx - 33, 73, cx + 33, 139, 0x55000000);
            g.blit(favicon.textureLocation(), cx - 32, 74, 0, 0, 64, 64, 64, 64);
            int y = 143;
            if (online) {
                List<Component> lines = motd;
                for (int i = 0; i < lines.size() && i < 2; i++, y += 10) g.drawCenteredString(font, lines.get(i), cx, y, LadsPalette.MUTED);
            }
            if (refreshing && (pingFailed || now - firstPing > PING_GIVE_UP_MS && firstPing != 0)) { refreshing = false; lastPong = 0; }
            String status = refreshing ? "Checking…" : online && asleep ? "Asleep" : online ? players + (pongSeen ? " · " + server.ping + " ms" : "")
                : pingFailed || lastPong != 0 || (firstPing != 0 && now - firstPing > PING_GIVE_UP_MS) ? "Server is asleep. Join still tries." : "Checking…";
            g.drawCenteredString(font, status, cx, Math.min(y + 2, height - 74), LadsPalette.TEXT);
        } else if (hosting.isEmpty()) {
            g.drawCenteredString(font, "No friends are hosting right now. This checks again by itself.", cx, 100, LadsPalette.MUTED);
        } else {
            int top = ROWS_TOP, rows = rows();
            for (int i = 0; i < hosting.size() && i < rows; i++) {
                FriendEntry f = hosting.get(i);
                int y = top + i * ROW_H;
                boolean sel = f.id().equals(selected);
                boolean hover = mouseX >= cx - 150 && mouseX < cx + 150 && mouseY >= y && mouseY < y + ROW_H - 4;
                g.fill(cx - 150, y, cx + 150, y + ROW_H - 4, sel ? LadsPalette.PRIMARY : hover ? LadsPalette.HOVER : LadsPalette.CARD);
                g.drawString(font, f.displayName(), cx - 142, y + 3, LadsPalette.TEXT, false);
                var ad = f.presence().world();
                g.drawString(font, ad.name() + " · " + ad.used() + "/" + (ad.slots() > 0 ? ad.slots() : "?"), cx - 142, y + 14, LadsPalette.MUTED, false);
            }
            FriendEntry chosen = selectedFriend();
            if (chosen != null && !SocialState.get().canJoin(chosen).ok()) {
                g.drawCenteredString(font, SocialState.get().canJoin(chosen).reason(), cx, height - 74, LadsPalette.MUTED);
            } else if (hosting.size() > rows) {
                g.drawCenteredString(font, "+" + (hosting.size() - rows) + " more on the Friends screen", cx, height - 74, LadsPalette.MUTED);
            }
        }
        // The open tab: a yellow bar under it
        int tabX = friendsTab ? cx + 2 : cx - 152;
        g.fill(tabX + 1, 45, tabX + 149, 47, 0xFFFFD95A);
        // Count of friends hosting worlds, yellow, on both tabs
        if (!hosting.isEmpty()) {
            int x = cx + 2 + 150 - 16;
            g.fill(x, 26, x + 12, 40, 0xFFFFD95A);
            g.drawCenteredString(font, String.valueOf(hosting.size()), x + 6, 28, 0xFF2A1D3F);
        }
    }

    /** The MOTD's lines without the spaces servers pad them with: the vanilla list is left-aligned, this screen centres them. */
    private static List<Component> motdLines(Component motd) {
        List<net.minecraft.network.chat.MutableComponent> lines = new ArrayList<>();
        if (motd == null) return List.of();
        lines.add(Component.empty());
        motd.visit((style, text) -> {
            String[] parts = text.split("\n", -1);
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) lines.add(Component.empty());
                var line = lines.get(lines.size() - 1);
                String part = line.getString().isEmpty() ? parts[i].stripLeading() : parts[i];
                if (!part.isEmpty()) line.append(Component.literal(part).withStyle(style));
            }
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        List<Component> out = new ArrayList<>();
        for (var line : lines) if (!line.getString().isBlank()) out.add(line);
        return out;
    }

    private void uploadFavicon() {
        byte[] bytes = server.getIconBytes();
        if (bytes == null || bytes == uploadedIcon) return;
        try (NativeImage img = NativeImage.read(new ByteArrayInputStream(bytes))) {
            if (img.getWidth() == 64 && img.getHeight() == 64) {
                favicon.upload(img);
                uploadedIcon = bytes;
            }
        } catch (Exception ignored) {}
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (friendsTab && button == 0) {
            int cx = width / 2, top = ROWS_TOP;
            for (int i = 0; i < hosting.size() && i < rows(); i++) {
                int ry = top + i * ROW_H;
                if (x >= cx - 150 && x < cx + 150 && y >= ry && y < ry + ROW_H - 4) {
                    selected = hosting.get(i).id();
                    updateJoin();
                    return true;
                }
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (join != null && join.active) onJoin();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
