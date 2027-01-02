package com.thelads.core.v26_2.speed.join;

import com.thelads.core.perf.speed.SpeedFeature;
import java.lang.ref.WeakReference;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.network.Connection;
import net.minecraft.network.TickablePacketListener;
import net.minecraft.server.MinecraftServer;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads: joining your own world is a short question and answer game between two
 * threads of one process, and the server side normally looks at an answer only at its next tick. While the owner is on the
 * way in and the world is still empty, the waiting server thread looks at once. Same handlers, same order, same thread.
 *
 * <p>Singleplayer only: a visitor is accepted solely on a memory connection, which no other machine can have.
 */
public final class QuickLogin {
    private static final long TICK_GAP = 1_000_000L, LOOK_AGAIN = 200_000L, VANILLA_BUSY_PARK = 100_000L;

    /** One login or configuration listener on its way in. */
    private static final class Visitor {
        final TickablePacketListener listener;
        /** The login listener needs exactly one tick, the configuration listener as many as it gets. */
        final boolean once;
        boolean ticked; // server thread only

        Visitor(TickablePacketListener listener, boolean once) {
            this.listener = listener;
            this.once = once;
        }
    }

    private static volatile Visitor visitor;
    /** Weak: a dead thread object would keep the whole left world alive. */
    private static volatile WeakReference<Thread> waiting = new WeakReference<>(null);
    // server thread only
    private static boolean inside;
    private static long lastTick;

    private QuickLogin() {}

    /** The name was accepted; what is left happens in the login listener's next tick. */
    public static void loginReady(Connection connection, TickablePacketListener listener) {
        arrive(connection, new Visitor(listener, true));
    }

    public static void configuring(Connection connection, TickablePacketListener listener) {
        arrive(connection, new Visitor(listener, false));
    }

    public static void done() {
        visitor = null;
    }

    private static void arrive(Connection connection, Visitor v) {
        if (!connection.isMemoryConnection() || !SpeedFeature.JOIN_QUICK_LOGIN.on()) return;
        visitor = v;
        Thread server = waiting.get();
        if (server != null) LockSupport.unpark(server);
    }

    /** Server thread, between two ticks. True: it looked after the visitor and has parked; false: wait the vanilla way. */
    public static boolean waitWithVisitor(MinecraftServer server) {
        Thread self = Thread.currentThread();
        if (waiting.get() != self) {
            waiting = new WeakReference<>(self);
            inside = false;
        }
        Visitor v = visitor;
        if (v == null) return false;
        if (inside) { // a handler below waits for something itself: as short a nap as vanilla takes within a tick
            LockSupport.parkNanos("waiting for tasks", VANILLA_BUSY_PARK);
            return true;
        }
        if (!SpeedFeature.JOIN_QUICK_LOGIN.on() || !server.isSingleplayer() || server.getPlayerCount() != 0 || !v.listener.isAcceptingMessages()) {
            forget(v);
            return false;
        }
        inside = true;
        try {
            server.packetProcessor().processQueuedPackets();
            v = visitor; // the packets may have moved the visitor one step on
            long now = System.nanoTime();
            if (v != null && !(v.once && v.ticked) && now - lastTick >= TICK_GAP) {
                lastTick = now;
                v.ticked = true;
                v.listener.tick();
            }
        } catch (RuntimeException e) { // the same failure would have ended the tick: not hidden, but not repeated either
            visitor = null;
            SpeedFeature.fail(SpeedFeature.JOIN_QUICK_LOGIN, e);
            throw e;
        } finally {
            inside = false;
        }
        LockSupport.parkNanos("the owner is joining", LOOK_AGAIN);
        return true;
    }

    private static void forget(Visitor v) {
        if (visitor == v) visitor = null;
    }
}
