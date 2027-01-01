package com.thelads.core.v1_21_1.gui;

import com.thelads.core.client.SunflowerWake;
import com.thelads.core.client.gui.LadsPalette;
import com.thelads.core.client.gui.SunflowerDecor;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Waits for the sleeping Sunflower MC server: wakes it, shows how far the start is, and joins by itself. */
public class SunflowerWakeScreen121 extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final long PING_EVERY_MS = 2000, PING_HUNG_MS = 8000, RESEND_MS = 20000, SILENT_MS = 6000, GIVE_UP_MS = 300000;
    private static final int MAX_SENDS = 3, BAR_W = 200;

    private enum Phase {
        CHECKING("Checking the server…"), WAKING("Waking the server up…"), STARTING("Server is starting…"),
        JOINING("Joining…"), FAILED("The server did not start.");

        final String line;

        Phase(String line) { this.line = line; }
    }

    private final Screen parent;
    private final ServerData server;
    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private final List<ServerData> probes = new ArrayList<>(); // pinged copies still without an answer
    private Phase phase = Phase.CHECKING;
    private long started = System.currentTimeMillis(), lastPing, lastSend;
    private int sends, expected = SunflowerWake.DEFAULT_BOOT_SECONDS;
    private Thread pingThread;
    private volatile boolean wakeDelivered, closed;
    private Button cancel, retry, back;

    /** Package-private: only the Sunflower screen opens it, with its own server entry. */
    SunflowerWakeScreen121(Screen parent, ServerData server) {
        super(Component.literal(SunflowerServerScreen121.NAME));
        this.parent = parent;
        this.server = server;
    }

    /** QA: CHECKING, WAKING, STARTING, JOINING or FAILED. */
    public String phase() { return phase.name(); }

    public long elapsedSeconds() { return (System.currentTimeMillis() - started) / 1000; }

    @Override
    protected void init() {
        closed = false;
        int cx = width / 2, y = height - 36;
        cancel = addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(cx - 75, y, 150, 20).build());
        retry = addRenderableWidget(Button.builder(Component.literal("Try again"), b -> retry()).bounds(cx - 130, y, 160, 20).build());
        back = addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(cx + 34, y, 96, 20).build());
        showButtons();
    }

    private void showButtons() {
        if (cancel == null) return;
        boolean failed = phase == Phase.FAILED;
        cancel.visible = !failed;
        retry.visible = back.visible = failed;
    }

    private void setPhase(Phase next) {
        if (phase == next) return;
        phase = next;
        LOGGER.info("Sunflower wake: {} after {} s", next, elapsedSeconds());
        showButtons();
    }

    private void retry() {
        started = System.currentTimeMillis();
        lastPing = lastSend = 0;
        sends = 0;
        wakeDelivered = false;
        setPhase(Phase.CHECKING);
    }

    @Override
    public void tick() {
        if (phase == Phase.JOINING || phase == Phase.FAILED) return;
        long now = System.currentTimeMillis();
        if (now - started >= GIVE_UP_MS) {
            stopPinging();
            setPhase(Phase.FAILED);
            return;
        }
        if (now - lastPing >= PING_EVERY_MS && (pingThread == null || !pingThread.isAlive() || now - lastPing >= PING_HUNG_MS)) {
            lastPing = now;
            ping();
        }
        pinger.tick();
        for (int i = 0; i < probes.size(); i++) {
            ServerData probe = probes.get(i);
            if (probe.players == null) continue; // no answer on this one (yet): normal while the server starts
            probes.clear();
            answered(probe.version.getString(), now);
            if (phase == Phase.JOINING) return;
            break;
        }
        if (phase == Phase.WAKING && wakeDelivered) setPhase(Phase.STARTING);
        // Nothing listening and nobody asked to wake: someone else did, and it is on its way
        if (phase == Phase.CHECKING && now - started >= SILENT_MS) setPhase(Phase.STARTING);
    }

    /** A fresh copy each time, so the list entry is never blanked. Own thread: see the Sunflower screen's pinger. */
    private void ping() {
        ServerData probe = new ServerData(server.name, server.ip, ServerData.Type.OTHER);
        probes.add(probe);
        if (probes.size() > 5) probes.remove(0);
        pingThread = new Thread(() -> {
            try {
                pinger.pingServer(probe, () -> {}, () -> {});
            } catch (Throwable e) {
                LOGGER.debug("Sunflower wake: no answer to the ping: {}", e.toString());
            }
            if (closed) pinger.removeAll();
        }, "Sunflower Wake Pinger");
        pingThread.setDaemon(true);
        pingThread.start();
    }

    private void answered(String version, long now) {
        if (!SunflowerWake.asleep(version)) {
            stopPinging();
            setPhase(Phase.JOINING);
            ConnectScreen.startConnecting(parent, minecraft, ServerAddress.parseString(server.ip), server, false, null);
            return;
        }
        expected = SunflowerWake.bootSeconds(version);
        if (sends < MAX_SENDS && now - lastSend >= RESEND_MS) {
            sends++;
            lastSend = now;
            wakeDelivered = false;
            setPhase(Phase.WAKING);
            sendWake();
        }
    }

    private void sendWake() {
        // Anti-ban: this raw login is only ever sent to our own Sunflower server, the address this screen was opened for.
        String address = server.ip;
        String name = minecraft.getUser().getName();
        UUID id = minecraft.getUser().getProfileId();
        int protocol = SharedConstants.getCurrentVersion().getProtocolVersion();
        Thread wake = new Thread(() -> {
            try (Socket socket = new Socket()) {
                ResolvedServerAddress target = ServerNameResolver.DEFAULT.resolveAddress(ServerAddress.parseString(address))
                    .orElseThrow(() -> new IllegalStateException("unknown host " + address));
                InetSocketAddress to = target.asInetSocketAddress();
                socket.connect(to, 3000);
                OutputStream out = socket.getOutputStream();
                out.write(SunflowerWake.handshake(protocol, target.getHostName(), target.getPort()));
                out.write(SunflowerWake.loginStart(name, id));
                out.flush();
                wakeDelivered = true;
                LOGGER.info("Sunflower wake: sent");
                long until = System.currentTimeMillis() + 3000;
                InputStream in = socket.getInputStream();
                byte[] answer = new byte[512];
                try {
                    for (long left = 3000; left > 0; left = until - System.currentTimeMillis()) {
                        socket.setSoTimeout((int) left);
                        if (in.read(answer) < 0) break;
                    }
                } catch (SocketTimeoutException ignored) {}
            } catch (Throwable e) {
                LOGGER.warn("Sunflower wake: could not send: {}", e.toString());
            }
        }, "Sunflower-Wake");
        wake.setDaemon(true);
        wake.start();
    }

    private void stopPinging() {
        pinger.removeAll();
        probes.clear();
    }

    @Override
    public void removed() {
        closed = true;
        stopPinging();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
        int cx = width / 2, top = height / 2 - 52;
        var decor = new GuiGraphicsLadsAdapter121(g, font);
        g.drawCenteredString(font, title, cx, top, LadsPalette.TEXT);
        SunflowerDecor.corner(decor, cx - font.width(title) / 2 - 16, top - 2, 12);
        SunflowerDecor.corner(decor, cx + font.width(title) / 2 + 4, top - 2, 12);
        g.drawCenteredString(font, phase.line, cx, top + 26, LadsPalette.TEXT);
        if (phase == Phase.FAILED) return;
        // A calm bar: it only moves with time, and is full only once the server has answered
        double elapsed = (System.currentTimeMillis() - started) / 1000.0;
        double done = phase == Phase.JOINING ? 1 : SunflowerWake.progress(elapsed, expected);
        int x = cx - BAR_W / 2, y = top + 44;
        g.fill(x - 1, y - 1, x + BAR_W + 1, y + 7, LadsPalette.BORDER);
        g.fill(x, y, x + BAR_W, y + 6, LadsPalette.CARD);
        g.fill(x, y, x + (int) (BAR_W * done), y + 6, LadsPalette.ACCENT);
        g.drawCenteredString(font, SunflowerWake.clock((long) elapsed), cx, y + 13, LadsPalette.MUTED);
        if (phase != Phase.JOINING && elapsed > expected) g.drawCenteredString(font, "Almost there…", cx, y + 26, LadsPalette.MUTED);
    }

    @Override
    public boolean shouldCloseOnEsc() { return true; }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
