package com.thelads.core.v26_2.world;

import com.thelads.core.perf.WorldGenPerfConfig;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * Per-thread {@link DensityBufferPool} scope for {@code MaterialRuleContext} 3D/2D buffers
 * during {@code NoiseBasedChunkGenerator.buildTerrain} (B11 W3a).
 *
 * <p>Only active while a worker thread is inside an integrated-server {@code buildTerrain} call
 * and {@code -Dlads.wg.materialPool} is enabled; otherwise falls back directly to
 * {@link DensityBuffer#createUnpooled(int)}.
 */
public final class MaterialBufferPool26 {
    private static final int POOL_MAX_AGE = 64;
    private static final int GC_EVERY_CHUNKS = 32;

    private static final ThreadLocal<ThreadState> STATE = ThreadLocal.withInitial(ThreadState::new);

    private MaterialBufferPool26() {}

    public static boolean enter() {
        if (!WorldGenPerfConfig.isMaterialPoolEnabled()) {
            return false;
        }
        ThreadState state = STATE.get();
        // Recover cleanly if a previous buildTerrain on this thread exited via an uncaught exception.
        if (state.active) {
            state.releaseAll();
        }
        state.active = true;
        return true;
    }

    public static void exit(boolean entered) {
        if (!entered) return;
        ThreadState state = STATE.get();
        state.releaseAll();
        state.active = false;
        if ((++state.completedChunks & (GC_EVERY_CHUNKS - 1)) == 0) {
            DensityBufferPool pool = state.poolRef != null ? state.poolRef.get() : null;
            if (pool != null) {
                pool.garbageCollect();
            }
        }
    }

    public static DensityBuffer acquireOrUnpooled(int size) {
        if (!WorldGenPerfConfig.isMaterialPoolEnabled()) {
            return DensityBuffer.createUnpooled(size);
        }
        ThreadState state = STATE.get();
        if (!state.active) {
            return DensityBuffer.createUnpooled(size);
        }
        DensityBufferPool pool = state.pool();
        ScopedDensityBuffer buf = pool.acquire(size);
        state.borrowed.add(buf);
        return buf;
    }

    private static final class ThreadState {
        WeakReference<DensityBufferPool> poolRef;
        final ArrayList<ScopedDensityBuffer> borrowed = new ArrayList<>(8);
        boolean active;
        int completedChunks;

        DensityBufferPool pool() {
            DensityBufferPool pool = poolRef != null ? poolRef.get() : null;
            if (pool == null) {
                pool = new DensityBufferPool(POOL_MAX_AGE);
                poolRef = new WeakReference<>(pool);
            }
            return pool;
        }

        void releaseAll() {
            for (int i = borrowed.size() - 1; i >= 0; i--) {
                borrowed.get(i).close();
            }
            borrowed.clear();
        }
    }
}
