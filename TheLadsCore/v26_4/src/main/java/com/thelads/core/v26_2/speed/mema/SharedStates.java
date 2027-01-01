package com.thelads.core.v26_2.speed.mema;

import com.thelads.core.perf.speed.SpeedFeature;
import net.minecraft.server.packs.resources.ReloadInstance;

/**
 * mem.states. Method by vancevoj (Antimatter), rebuilt for Lads, sharing only: vanilla already shares the property list and
 * the neighbour columns inside one block, so what repeats is the value array of equal states of different blocks (all
 * stairs, all slabs) and the sturdy-face flags. Nothing writes to either after construction. Neighbour lookup stays vanilla.
 */
public final class SharedStates {
    private static final InternTable<ShareKeys.Elements, Comparable<?>[]> VALUES = new InternTable<>(200_000);
    private static final InternTable<ShareKeys.Flags, boolean[]> STURDY = new InternTable<>(50_000);
    private static final LoadWindow WINDOW = new LoadWindow(false, VALUES, STURDY);

    private SharedStates() {}

    public static Comparable<?>[] values(Comparable<?>[] values) {
        if (!VALUES.isOpen() || values == null || !SpeedFeature.MEM_STATES.on()) return values;
        try {
            return VALUES.share(new ShareKeys.Elements(values), values);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_STATES, t);
            return values;
        }
    }

    public static boolean[] sturdy(boolean[] faces) {
        if (!STURDY.isOpen() || faces == null || !SpeedFeature.MEM_STATES.on()) return faces;
        try {
            return STURDY.share(new ShareKeys.Flags(faces), faces);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_STATES, t);
            return faces;
        }
    }

    public static void reloading(ReloadInstance reload) {
        try {
            WINDOW.follow(reload.done());
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_STATES, t);
        }
    }
}
