package com.thelads.core.v26_2.speed.wgb;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.wgb.ClaimGate;
import com.thelads.core.perf.speed.wgb.ClaimGate.Claims;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;

/**
 * Places the features of several chunks at once, per dimension. A chunk's features write it and the eight chunks around it,
 * may read further out, and change the structures that reach into it (a piece remembers its chest, its height, its spawner).
 * Chunks that meet in any of that still go one after another, in the order the game started them.
 */
public final class FeatureGate {
    private static final long[] NONE = {};
    private static final Map<ServerLevel, FeatureGate> GATES = new WeakHashMap<>();
    private static volatile Boolean fits;

    private final ClaimGate gate = new ClaimGate(Util.backgroundExecutor(), t -> SpeedFeature.fail(SpeedFeature.WORLDGEN_FEATURES, t));
    /** How many chunks away features may look; grows when one is seen looking further. */
    private volatile int reach;

    private FeatureGate(ServerLevel level) {
        // Two from the start: a look further than the chunks written is only seen once it has happened.
        reach = 2;
    }

    private static FeatureGate of(ServerLevel level) {
        synchronized (GATES) {
            return GATES.computeIfAbsent(level, FeatureGate::new);
        }
    }

    private static boolean on() {
        if (!SpeedFeature.WORLDGEN_FEATURES.on()) return false;
        Boolean known = fits;
        if (known == null) fits = known = !OtherMods.addGenerators() && !OtherMods.change(ChunkStatusTasks.class);
        return known;
    }

    /** A feature of {@code level} looked at a chunk {@code distance} away from the one being made. */
    public static void lookedFar(ServerLevel level, int distance) {
        FeatureGate gate = of(level);
        synchronized (gate) {
            if (distance > gate.reach) gate.reach = Math.min(distance, 8);
        }
    }

    public static CompletableFuture<ChunkAccess> features(ServerLevel level, ChunkAccess chunk, Supplier<CompletableFuture<ChunkAccess>> body) {
        FeatureGate gate = of(level);
        boolean on = on();
        // Switched off with work still under way: keep the order until that is done.
        if (!on && !gate.gate.busy()) return body.get();
        ChunkPos pos = chunk.getPos();
        // Also when switched off: work still under way may hold the same structures.
        long[] starts = NONE;
        try {
            starts = structures(chunk);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.WORLDGEN_FEATURES, t);
            on = false;
        }
        return gate.gate.submit(new Claims(around(pos, 0, 1), around(pos, 2, gate.reach), starts), on, body);
    }

    /** Light setup reads the blocks of its own chunk, which features next door may still be changing. */
    public static CompletableFuture<ChunkAccess> light(ServerLevel level, ChunkAccess chunk, Supplier<CompletableFuture<ChunkAccess>> body) {
        ClaimGate gate = of(level).gate;
        return gate.busy() ? gate.submit(Claims.writing(chunk.getPos().pack()), false, body) : body.get();
    }

    /** The first animals go into their own chunk and look at the blocks around it. */
    public static CompletableFuture<ChunkAccess> animals(ServerLevel level, ChunkAccess chunk, Supplier<CompletableFuture<ChunkAccess>> body) {
        ClaimGate gate = of(level).gate;
        if (!gate.busy()) return body.get();
        ChunkPos pos = chunk.getPos();
        return gate.submit(new Claims(new long[] {pos.pack()}, around(pos, 1, 1), NONE), false, body);
    }

    private static long[] structures(ChunkAccess chunk) {
        LongOpenHashSet all = new LongOpenHashSet();
        for (LongSet starts : chunk.getAllReferences().values()) all.addAll(starts);
        return all.toLongArray();
    }

    /** The chunks from {@code inner} to {@code outer} chunks away. */
    private static long[] around(ChunkPos pos, int inner, int outer) {
        LongOpenHashSet chunks = new LongOpenHashSet();
        for (int dx = -outer; dx <= outer; dx++) {
            for (int dz = -outer; dz <= outer; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) >= inner) chunks.add(ChunkPos.pack(pos.x() + dx, pos.z() + dz));
            }
        }
        return chunks.toLongArray();
    }
}
