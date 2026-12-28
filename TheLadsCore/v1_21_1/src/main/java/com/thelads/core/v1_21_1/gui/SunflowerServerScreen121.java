package com.thelads.core.v1_21_1.gui;

import com.mojang.blaze3d.platform.NativeImage;
import com.thelads.core.client.gui.LadsPalette;
import com.thelads.core.client.social.FriendEntry;
import com.thelads.core.client.social.SocialState;
import com.thelads.core.v1_21_1.social.FriendsScreen121;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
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
    private static final long PING_EVERY_MS = 5000;
    private static final int ROW_H = 36, MAX_ROWS = 6;

    private final Screen parent;
    private final ServerData server;
    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private final FaviconTexture favicon;
    private boolean friendsTab;
    private boolean iconUploaded;
    private long lastPing;
    private FriendEntry selected;
    private List<FriendEntry> hosting = new ArrayList<>();
    private Button join;

    public SunflowerServerScreen121(Screen parent) {
        super(Component.literal(NAME));
        this.parent = parent;
        this.server = PauseMultiplayer121.ensureServerEntry(Minecraft.getInstance(), NAME, ADDRESS);
        this.favicon = FaviconTexture.forServer(Minecraft.getInstance().getTextureManager(), ADDRESS);
    }

    @Override
    protected void init() {
        int cx = width / 2;
        addRenderableWidget(Button.builder(Component.literal(NAME), b -> showTab(false)).bounds(cx - 152, 24, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Friends' Worlds"), b -> showTab(true)).bounds(cx + 2, 24, 150, 20).build());
        join = addRenderableWidget(Button.builder(Component.literal("Join"), b -> onJoin()).bounds(cx - 130, height - 62, 260, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(cx - 100, height - 36, 200, 20).build());
        refreshFriends();
        updateJoin();
    }

    private void showTab(boolean friends) {
        friendsTab = friends;
        selected = null;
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

    private void updateJoin() {
        if (join == null) return;
        join.active = !friendsTab || (selected != null && SocialState.get().canJoin(selected).ok());
    }

    private void onJoin() {
        if (!friendsTab) {
            ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(server.ip), server, false, null);
        } else if (selected != null) {
            if (SocialState.get().joinQuestion(selected.id()) != null) {
                minecraft.setScreen(new FriendsScreen121(this)); // "Leave X and join Y?" is asked on the Friends screen
            } else {
                SocialState.get().requestJoin(selected.id());
            }
        }
    }

    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        if (now - lastPing >= PING_EVERY_MS) {
            lastPing = now;
            // A plain status ping, the same the vanilla server list sends; off the render thread.
            CompletableFuture.runAsync(() -> {
                try { pinger.pingServer(server, () -> {}, () -> {}); } catch (Exception ignored) {}
            });
        }
        if (friendsTab) refreshFriends();
        updateJoin();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
        int cx = width / 2;
        g.drawCenteredString(font, Component.literal(friendsTab ? "Friends' Worlds" : NAME), cx, 60, LadsPalette.TEXT);
        if (!friendsTab) {
            uploadFavicon();
            g.fill(cx - 33, 80, cx + 33, 146, 0x55000000);
            g.blit(favicon.textureLocation(), cx - 32, 74, 0, 0, 64, 64, 64, 64);
            g.drawCenteredString(font, server.motd != null ? server.motd : Component.empty(), cx, 144, LadsPalette.MUTED);
            String status = server.state() == ServerData.State.SUCCESSFUL
                ? (server.players != null ? server.players.online() + " of " + server.players.max() + " online · " + server.ping + " ms" : "Online · " + server.ping + " ms")
                : server.state() == ServerData.State.UNREACHABLE ? "Server is asleep. Join still tries." : "Checking…";
            g.drawCenteredString(font, status, cx, 156, LadsPalette.TEXT);
        } else if (hosting.isEmpty()) {
            g.drawCenteredString(font, "No friends are hosting right now. This checks again by itself.", cx, 100, LadsPalette.MUTED);
        } else {
            int top = 84;
            for (int i = 0; i < hosting.size() && i < MAX_ROWS; i++) {
                FriendEntry f = hosting.get(i);
                int y = top + i * ROW_H;
                boolean sel = f == selected;
                boolean hover = mouseX >= cx - 150 && mouseX < cx + 150 && mouseY >= y && mouseY < y + ROW_H - 4;
                g.fill(cx - 150, y, cx + 150, y + ROW_H - 4, sel ? LadsPalette.PRIMARY : hover ? LadsPalette.HOVER : LadsPalette.CARD);
                g.drawString(font, f.displayName(), cx - 142, y + 4, LadsPalette.TEXT, false);
                var ad = f.presence().world();
                g.drawString(font, ad.name() + " · " + ad.used() + "/" + (ad.slots() > 0 ? ad.slots() : "?"), cx - 142, y + 16, LadsPalette.MUTED, false);
            }
            if (hosting.size() > MAX_ROWS) g.drawCenteredString(font, "+" + (hosting.size() - MAX_ROWS) + " more on the Friends screen", cx, top + MAX_ROWS * ROW_H, LadsPalette.MUTED);
            if (selected != null && !SocialState.get().canJoin(selected).ok()) {
                g.drawCenteredString(font, SocialState.get().canJoin(selected).reason(), cx, height - 100, LadsPalette.MUTED);
            }
        }
        // Count of friends hosting worlds, yellow, on both tabs
        if (!hosting.isEmpty()) {
            int x = cx + 2 + 150 - 16;
            g.fill(x, 26, x + 12, 40, 0xFFFFD95A);
            g.drawCenteredString(font, String.valueOf(hosting.size()), x + 6, 28, 0xFF2A1D3F);
        }
    }

    private void uploadFavicon() {
        byte[] bytes = server.getIconBytes();
        if (bytes == null || iconUploaded) return;
        try (NativeImage img = NativeImage.read(new ByteArrayInputStream(bytes))) {
            if (img.getWidth() == 64 && img.getHeight() == 64) {
                favicon.upload(img);
                iconUploaded = true;
            }
        } catch (Exception ignored) {}
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (friendsTab && button == 0) {
            int cx = width / 2, top = 84;
            for (int i = 0; i < hosting.size() && i < MAX_ROWS; i++) {
                int ry = top + i * ROW_H;
                if (x >= cx - 150 && x < cx + 150 && y >= ry && y < ry + ROW_H - 4) {
                    selected = hosting.get(i);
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
