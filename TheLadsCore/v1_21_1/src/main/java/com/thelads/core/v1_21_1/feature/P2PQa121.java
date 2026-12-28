package com.thelads.core.v1_21_1.feature;

import com.thelads.core.client.social.P2PQa;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.network.chat.Component;

/** QA only (LADS_VERIFY_P2P=host|guest): the script verb "p2p" runs the common friends + P2P scenario (P2PQa) on 1.21.1. */
public final class P2PQa121 {
    private static final List<String> RECEIVED = new CopyOnWriteArrayList<>();

    private P2PQa121() {}

    public static void register() {
        if (!P2PQa.ACTIVE) return;
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, at) -> RECEIVED.add(message.getString()));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> { if (!overlay) RECEIVED.add(message.getString()); });
        QaProbe121.registerStep("p2p", args -> {
            if (!P2PQa.tick(GAME)) return false;
            if (P2PQa.failedAny()) throw new IllegalStateException("the friends + P2P scenario failed (Lads p2p QA FAILED above)");
            return true;
        });
    }

    private static final P2PQa.Game GAME = new P2PQa.Game() {
        @Override public boolean inWorld() {
            Minecraft mc = Minecraft.getInstance();
            return mc.level != null && mc.player != null && mc.screen == null && mc.player.tickCount > 40;
        }

        @Override public int players() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getSingleplayerServer() != null) return mc.getSingleplayerServer().getPlayerCount();
            return mc.getConnection() == null ? 0 : mc.getConnection().getOnlinePlayers().size();
        }

        @Override public void chat(String text) { Minecraft.getInstance().player.connection.sendChat(text); }

        @Override public boolean received(String text) {
            for (String line : RECEIVED) if (line.contains(text)) return true;
            return false;
        }

        @Override public void screenshot(String name) throws Exception { QaProbe121.shot(Minecraft.getInstance(), name); }

        @Override public void offlineServer() {
            var server = Minecraft.getInstance().getSingleplayerServer();
            if (server != null) server.setUsesAuthentication(false);
        }

        @Override public String disconnected() {
            if (!(Minecraft.getInstance().screen instanceof DisconnectedScreen screen)) return null;
            StringBuilder text = new StringBuilder(screen.getTitle().getString());
            for (var field : DisconnectedScreen.class.getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(screen);
                    if (value instanceof Component c) text.append(" | ").append(c.getString());
                    else if (value != null && value.getClass().isRecord()) text.append(" | ").append(value); // DisconnectionDetails
                } catch (ReflectiveOperationException | RuntimeException ignored) { }
            }
            return text.toString();
        }

        @Override public void closeScreen() { Minecraft.getInstance().setScreen(null); }

        // The real route: the Multiplayer screen (swapped for the pack's own by the mixin), real clicks on the tab, the row and Join.
        private int viaStep, viaWait;

        @Override public boolean joinViaServerList(String peerName) throws Exception {
            Minecraft mc = Minecraft.getInstance();
            if (viaWait > 0) { viaWait--; return false; }
            if (!(mc.screen instanceof com.thelads.core.v1_21_1.gui.SunflowerServerScreen121 screen)) {
                if (viaStep != 0) throw new IllegalStateException("the pack's server list closed before Join: " + mc.screen);
                mc.setScreen(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(mc.screen));
                viaWait = 20;
                return false;
            }
            int cx = screen.width / 2;
            switch (viaStep) {
                case 0 -> { QaProbe121.shot(mc, "serverlist-server-tab"); screen.mouseClicked(cx + 77, 34, 0); viaStep = 1; viaWait = 20; }
                case 1 -> {
                    if (!screen.friendsTabShown()) throw new IllegalStateException("the Friends' Worlds tab did not open");
                    int row = screen.hostingRow(peerName);
                    if (row < 0) return false; // presence not in yet; the step timeout reports it
                    QaProbe121.shot(mc, "serverlist-friends-tab");
                    screen.mouseClicked(cx, com.thelads.core.v1_21_1.gui.SunflowerServerScreen121.rowY(row), 0);
                    viaStep = 2; viaWait = 20;
                }
                case 2 -> { QaProbe121.shot(mc, "serverlist-friend-selected"); viaStep = 3; viaWait = 10; }
                default -> { screen.mouseClicked(cx, screen.height - 52, 0); return true; }
            }
            return false;
        }
    };
}
