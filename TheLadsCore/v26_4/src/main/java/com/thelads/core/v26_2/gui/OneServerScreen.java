package com.thelads.core.v26_2.gui;

import com.mojang.blaze3d.platform.NativeImage;
import com.thelads.core.client.gui.LadsPalette;
import com.thelads.core.client.social.FriendEntry;
import com.thelads.core.client.social.SocialState;
import com.thelads.core.v26_2.social.FriendsScreen26;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.EventLoopGroupHolder;

/**
 * The multiplayer screen of an Experience with one server of its own (Advancement Master): that server on one tab, the
 * friends who are hosting worlds on the other. No add, edit, delete or discover. The launcher names the server with
 * -Dlads.oneServerAddress and -Dlads.oneServerName ("_" for spaces). Never written to servers.dat: such an Experience
 * can share the main settings, whose server list stays as it is.
 */
public class OneServerScreen extends Screen {
    private static final long PING_EVERY_MS = 10000;
    private static final long PING_STALE_MS = 25000, PING_GIVE_UP_MS = 8000;
    private static final int ROW_H = 30, ROWS_TOP = 76, MAX_ROWS = 6;

    private final String name = System.getProperty("lads.oneServerName", "Server").replace('_', ' ');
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
    private volatile boolean pingFailed, pongSeen;
    private Object seenAnswer;
    private volatile List<Component> motd = List.of();
    private volatile String players = "";
    private java.util.UUID selected;
    private List<FriendEntry> hosting = new ArrayList<>();
    private Button join;

    public OneServerScreen(Screen parent) {
        super(Component.empty());
        this.parent = parent;
        String address = System.getProperty("lads.oneServerAddress");
        this.server = new ServerData(name, address, ServerData.Type.OTHER);
        this.server.setResourcePackStatus(ServerData.ServerPackStatus.ENABLED);
        this.favicon = FaviconTexture.forServer(net.minecraft.client.Minecraft.getInstance().getTextureManager(), address);
    }

    /** True when the launcher named a server for this game. */
    public static boolean active() {
        return System.getProperty("lads.oneServerAddress") != null;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        addRenderableWidget(Button.builder(Component.literal(name), b -> showTab(false)).bounds(cx - 152, 24, 150, 20).build());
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
    }

    private void onJoin() {
        if (!friendsTab) {
            ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(server.ip), server, false, null);
        } else if (selectedFriend() != null) {
            if (SocialState.get().joinQuestion(selected) != null) {
                minecraft.setScreenAndShow(new FriendsScreen26(this)); // "Leave X and join Y?" is asked on the Friends screen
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
                    }, EventLoopGroupHolder.remote(false));
                } catch (Throwable e) {
                    pingFailed = true;
                }
            }, "Lads Server Pinger");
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
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        int cx = width / 2;
        g.centeredText(font, friendsTab ? "Friends' Worlds" : name, cx, 60, LadsPalette.TEXT);
        if (!friendsTab) {
            uploadFavicon();
            long now = System.currentTimeMillis();
            boolean online = lastPong != 0 && now - lastPong < PING_STALE_MS;
            g.fill(cx - 33, 73, cx + 33, 139, 0x55000000);
            g.blit(GuiPipeline.TEXTURED, favicon.textureLocation(), cx - 32, 74, 0, 0, 64, 64, 64, 64);
            int y = 143;
            if (online) {
                List<Component> lines = motd;
                for (int i = 0; i < lines.size() && i < 2; i++, y += 10) g.centeredText(font, lines.get(i), cx, y, LadsPalette.MUTED);
            }
            if (refreshing && (pingFailed || now - firstPing > PING_GIVE_UP_MS && firstPing != 0)) { refreshing = false; lastPong = 0; }
            String status = refreshing ? "Checking…" : online ? players + (pongSeen ? " · " + server.ping + " ms" : "")
                : pingFailed || lastPong != 0 || (firstPing != 0 && now - firstPing > PING_GIVE_UP_MS) ? "Server is asleep. Join still tries." : "Checking…";
            g.centeredText(font, status, cx, Math.min(y + 2, height - 74), LadsPalette.TEXT);
        } else if (hosting.isEmpty()) {
            g.centeredText(font, "No friends are hosting right now. This checks again by itself.", cx, 100, LadsPalette.MUTED);
        } else {
            int top = ROWS_TOP, rows = rows();
            for (int i = 0; i < hosting.size() && i < rows; i++) {
                FriendEntry f = hosting.get(i);
                int y = top + i * ROW_H;
                boolean sel = f.id().equals(selected);
                boolean hover = mouseX >= cx - 150 && mouseX < cx + 150 && mouseY >= y && mouseY < y + ROW_H - 4;
                g.fill(cx - 150, y, cx + 150, y + ROW_H - 4, sel ? LadsPalette.PRIMARY : hover ? LadsPalette.HOVER : LadsPalette.CARD);
                g.text(font, f.displayName(), cx - 142, y + 3, LadsPalette.TEXT, false);
                var ad = f.presence().world();
                g.text(font, ad.name() + " · " + ad.used() + "/" + (ad.slots() > 0 ? ad.slots() : "?"), cx - 142, y + 14, LadsPalette.MUTED, false);
            }
            FriendEntry chosen = selectedFriend();
            if (chosen != null && !SocialState.get().canJoin(chosen).ok()) {
                g.centeredText(font, SocialState.get().canJoin(chosen).reason(), cx, height - 74, LadsPalette.MUTED);
            } else if (hosting.size() > rows) {
                g.centeredText(font, "+" + (hosting.size() - rows) + " more on the Friends screen", cx, height - 74, LadsPalette.MUTED);
            }
        }
        // The open tab: a yellow bar under it
        int tabX = friendsTab ? cx + 2 : cx - 152;
        g.fill(tabX + 1, 45, tabX + 149, 47, 0xFFFFD95A);
        // Count of friends hosting worlds, yellow, on both tabs
        if (!hosting.isEmpty()) {
            int x = cx + 2 + 150 - 16;
            g.fill(x, 26, x + 12, 40, 0xFFFFD95A);
            g.centeredText(font, String.valueOf(hosting.size()), x + 6, 28, 0xFF2A1D3F);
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
        }, Boolean.TRUE, net.minecraft.network.chat.Style.EMPTY);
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
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x(), y = event.y();
        if (friendsTab && event.button() == 0) {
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
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
            if (join != null && join.active) onJoin();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        minecraft.setScreenAndShow(parent);
    }
}
