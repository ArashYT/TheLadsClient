package com.thelads.core.v26_2.speed.frame;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.frame.CellSteps;
import java.nio.ByteBuffer;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.util.Util;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. The list of cloud faces is made anew whenever the clouds or the camera
 * enter the next cloud cell. The lists of the two cells most likely to come next are made beforehand on another core, by the
 * game's own code, and then only copied. The first ones used are compared with what the game makes at that moment.
 */
public final class CloudLists {
    /** The game's own list maker; it reads only its arguments and the cloud picture. */
    public interface Maker {
        void make(ByteBuffer to, int x, int z);
    }

    /** Everything besides the cell a list depends on. {@code height}: camera above, in or below the clouds. */
    private record Look(CloudRenderer.TextureData picture, Object height, boolean fancy, int radius, int room) {
        boolean same(Look other) {
            return other != null && picture == other.picture && height == other.height && fancy == other.fancy
                && radius == other.radius && room == other.room;
        }
    }

    /** Written by the render thread while idle, by the worker while {@code working}. */
    private static final class Spare {
        Look look;
        int x, z, length;
        ByteBuffer faces;
        boolean good;
        volatile boolean working;

        boolean holds(Look look, int x, int z) {
            return !working && good && this.x == x && this.z == z && look.same(this.look);
        }
    }

    private static final int COMPARED = 8;
    private static final Spare ALONG_X = new Spare(), ALONG_Z = new Spare();
    private static final CellSteps STEPS = new CellSteps();
    private static int compared;

    private CloudLists() {}

    /** Fills {@code to} like the game's own call would. Render thread. */
    public static void fill(ByteBuffer to, Supplier<CloudRenderer.TextureData> picture, Object height, int x, int z, boolean fancy, int radius, Maker game) {
        CloudRenderer.TextureData now = picture.get();
        if (now == null || !SpeedFeature.RENDER_CLOUDS.on()) {
            game.make(to, x, z);
            return;
        }
        int start = to.position();
        Look look = new Look(now, height, fancy, radius, to.remaining());
        boolean filled = false;
        try {
            Spare spare = ALONG_X.holds(look, x, z) ? ALONG_X : ALONG_Z.holds(look, x, z) ? ALONG_Z : null;
            if (spare != null && matches(spare, game)) {
                to.put(start, spare.faces, 0, spare.length);
                to.position(start + spare.length);
                filled = true;
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.RENDER_CLOUDS, t);
        }
        if (!filled) {
            to.position(start);
            game.make(to, x, z);
        }
        if (!SpeedFeature.RENDER_CLOUDS.on()) return;
        try {
            STEPS.at(x, z, now.width(), now.height());
            prepare(ALONG_X, look, STEPS.nextX(), z, picture, game);
            prepare(ALONG_Z, look, x, STEPS.nextZ(), picture, game);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.RENDER_CLOUDS, t);
        }
    }

    private static boolean matches(Spare spare, Maker game) {
        if (compared >= COMPARED) return true;
        compared++;
        ByteBuffer own = ByteBuffer.allocateDirect(spare.look.room());
        game.make(own, spare.x, spare.z);
        if (own.position() == spare.length && own.flip().equals(spare.faces.slice(0, spare.length))) return true;
        SpeedFeature.fail(SpeedFeature.RENDER_CLOUDS, new IllegalStateException("prepared cloud list differs from the game's"));
        return false;
    }

    private static void prepare(Spare spare, Look look, int x, int z, Supplier<CloudRenderer.TextureData> picture, Maker game) {
        if (spare.working || spare.holds(look, x, z)) return;
        spare.good = false;
        if (spare.faces == null || spare.faces.capacity() != look.room()) spare.faces = ByteBuffer.allocateDirect(look.room());
        spare.look = look;
        spare.x = x;
        spare.z = z;
        spare.working = true;
        try {
            Util.backgroundExecutor().execute(() -> {
                try {
                    spare.faces.clear();
                    game.make(spare.faces, x, z);
                    spare.length = spare.faces.position();
                    spare.good = picture.get() == look.picture(); // else a resource reload came in between
                } catch (Throwable t) {
                    // a resource reload swapping the cloud picture under the worker is not a fault
                    if (picture.get() == look.picture()) SpeedFeature.fail(SpeedFeature.RENDER_CLOUDS, t);
                } finally {
                    spare.working = false;
                }
            });
        } catch (RejectedExecutionException closing) {
            spare.working = false;
        }
    }
}
