package com.thelads.core.v26_2.speed.join;

import com.thelads.core.perf.speed.SpeedFeature;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.util.crypto.SessionKeyExchange;

/**
 * Idea by vancevoj (Antimatter), own design: the key pair a starting server needs is made ahead by the game's own method on a
 * background thread. Every pair is handed out at most once, never stored and never waited for.
 */
public final class ReadyKeyPair {
    private static final AtomicReference<KeyPair> READY = new AtomicReference<>();

    private ReadyKeyPair() {}

    /** The prepared pair, or null: then the caller makes one itself. Either way the next one is made afterwards. */
    public static KeyPair take() {
        KeyPair pair = READY.getAndSet(null);
        prepare();
        return pair;
    }

    public static void prepare() {
        if (!SpeedFeature.JOIN_KEY_PAIR.on() || READY.get() != null) return;
        try {
            Thread maker = new Thread(() -> {
                try {
                    READY.compareAndSet(null, SessionKeyExchange.createKeyPair(new SecureRandom()));
                } catch (Throwable t) {
                    SpeedFeature.fail(SpeedFeature.JOIN_KEY_PAIR, t);
                }
            }, "Lads key pair");
            maker.setDaemon(true);
            maker.setPriority(Thread.MIN_PRIORITY);
            maker.start();
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.JOIN_KEY_PAIR, t);
        }
    }
}
