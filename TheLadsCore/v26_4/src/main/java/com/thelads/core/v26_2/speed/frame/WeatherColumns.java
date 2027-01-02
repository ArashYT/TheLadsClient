package com.thelads.core.v26_2.speed.frame;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.feature.NativeVerticalBob;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.WeatherEffectRenderer.ColumnInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. For every frame of rain or snow the game reads ground height, biome and
 * light of up to 441 columns and rolls their random numbers again; all that is read once per game tick here. Only the falling
 * is worked out per frame, and columns outside the picture are left out. The first frames are compared with the game's columns.
 */
public final class WeatherColumns {
    private static final int COMPARED_FRAMES = 40;
    private static final int DIFFERENCES_ALLOWED = 2; // light may be changed by another thread between the two readings
    private static final long LONGEST_NANOS = 50_000_000L; // while the game time stands still

    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static final List<ColumnInstance> RAIN = new ArrayList<>(), SNOW = new ArrayList<>();
    private static int compared, different;

    // What the columns were read for.
    private static WeakReference<ClientLevel> readLevel = new WeakReference<>(null);
    private static long readTime, readNanos;
    private static int readX, readY, readZ, readRadius;

    // The columns, in the order of the game.
    private static int count;
    private static int[] xs = new int[0], zs, bottoms, tops, lights, rainOffsets;
    private static boolean[] snows;
    private static float[] rainSpeeds, snowDriftU, snowDriftV;
    private static double[] snowU, snowV;

    private WeatherColumns() {}

    /** True while the game should make the columns itself: to be compared, or during a replay. */
    public static boolean gameFirst() {
        return compared < COMPARED_FRAMES || PictureMods.replay();
    }

    /** Compares the columns the game just put in {@code state} with ours. */
    public static void compare(ClientLevel level, float partial, Vec3 camera, WeatherRenderState state) {
        if (compared >= COMPARED_FRAMES || state.intensity <= 0.0F || PictureMods.replay()) return;
        if (state.rainColumns.isEmpty() && state.snowColumns.isEmpty()) return; // nothing to compare in a dry biome
        try {
            compared++;
            read(level, camera, state.radius, false);
            if (same(level, partial, state)) return;
            read(level, camera, state.radius, true); // something changed within the tick
            if (!same(level, partial, state) && ++different > DIFFERENCES_ALLOWED) throw new IllegalStateException("weather columns differ from the game's");
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.RENDER_WEATHER_CACHE, t);
        } finally {
            RAIN.clear();
            SNOW.clear();
        }
    }

    /** Fills {@code state} in place of the game; false when the game has to do it. */
    public static boolean fill(ClientLevel level, float partial, Vec3 camera, WeatherRenderState state) {
        try {
            state.intensity = level.getRainLevel(partial);
            if (state.intensity <= 0.0F) return true;
            state.radius = Minecraft.getInstance().options.weatherRadius().get();
            read(level, camera, state.radius, false);
            fall(level.getGameTime(), partial, picture(camera, partial), state.rainColumns, state.snowColumns);
            return true;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.RENDER_WEATHER_CACHE, t);
            state.reset();
            return false;
        }
    }

    private static boolean same(ClientLevel level, float partial, WeatherRenderState state) {
        RAIN.clear();
        SNOW.clear();
        fall(level.getGameTime(), partial, null, RAIN, SNOW);
        return RAIN.equals(state.rainColumns) && SNOW.equals(state.snowColumns);
    }

    private static void read(ClientLevel level, Vec3 camera, int radius, boolean again) {
        int cx = Mth.floor(camera.x), cy = Mth.floor(camera.y), cz = Mth.floor(camera.z);
        long time = level.getGameTime(), now = System.nanoTime();
        if (!again && readLevel.refersTo(level) && readTime == time && readX == cx && readY == cy && readZ == cz && readRadius == radius
            && now - readNanos < LONGEST_NANOS) return;
        readLevel.clear(); // nothing valid until this is through
        int side = radius * 2 + 1;
        if (xs.length < side * side) makeRoom(side * side);
        RandomSource random = RandomSource.createThreadLocalInstance();
        int n = 0;
        for (int z = cz - radius; z <= cz + radius; z++) {
            for (int x = cx - radius; x <= cx + radius; x++) {
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                int bottom = Math.max(cy - radius, ground), top = Math.max(cy + radius, ground);
                if (top == bottom) continue;
                Biome.Precipitation kind = level.getPrecipitationAt(POS.set(x, cy, z));
                if (kind == Biome.Precipitation.NONE) continue;
                int light = LightCoordsUtil.getLightCoords(level, POS.set(x, Math.max(cy, ground), z));
                random.setSeed(x * x * 3121 + x * 45238971 ^ z * z * 418711 + z * 13761);
                boolean snow = kind == Biome.Precipitation.SNOW;
                if (snow) { // the order of the rolls is the game's
                    snowU[n] = random.nextDouble();
                    snowDriftU[n] = (float) random.nextGaussian();
                    snowV[n] = random.nextDouble();
                    snowDriftV[n] = (float) random.nextGaussian();
                    light = LightCoordsUtil.pack((LightCoordsUtil.block(light) * 3 + 15) / 4, (LightCoordsUtil.sky(light) * 3 + 15) / 4);
                } else {
                    rainOffsets[n] = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 & 0xFF;
                    rainSpeeds[n] = 3.0F + random.nextFloat();
                }
                xs[n] = x;
                zs[n] = z;
                bottoms[n] = bottom;
                tops[n] = top;
                lights[n] = light;
                snows[n++] = snow;
            }
        }
        count = n;
        readTime = time;
        readNanos = now;
        readX = cx;
        readY = cy;
        readZ = cz;
        readRadius = radius;
        readLevel = new WeakReference<>(level);
    }

    private static void makeRoom(int size) {
        zs = new int[size];
        bottoms = new int[size];
        tops = new int[size];
        lights = new int[size];
        rainOffsets = new int[size];
        snows = new boolean[size];
        rainSpeeds = new float[size];
        snowDriftU = new float[size];
        snowDriftV = new float[size];
        snowU = new double[size];
        snowV = new double[size];
        xs = new int[size];
    }

    /** Where the drops and flakes are in this frame; float for float the sums of the game. */
    private static void fall(long gameTime, float partial, Frustum picture, List<ColumnInstance> rain, List<ColumnInstance> snow) {
        int ticks = (int) (gameTime & 131071L);
        float time = ticks + partial;
        float sink = -((float) (gameTime & 511L) + partial) / 512.0F;
        for (int i = 0; i < count; i++) {
            int x = xs[i], z = zs[i], bottom = bottoms[i], top = tops[i];
            // Two blocks wider than the column: walking sways the picture a little after this frustum was made.
            if (picture != null && !picture.isVisible(new AABB(x - 2.0, bottom - 2.0, z - 2.0, x + 3.0, top + 2.0, z + 3.0))) continue;
            if (snows[i]) {
                float u = (float) (snowU[i] + time * 0.01F * snowDriftU[i]);
                float v = (float) (snowV[i] + time * snowDriftV[i] * 0.001F);
                snow.add(new ColumnInstance(x, z, bottom, top, u, sink + v, lights[i]));
            } else {
                float v = -(ticks + rainOffsets[i] + partial) / 32.0F * rainSpeeds[i];
                rain.add(new ColumnInstance(x, z, bottom, top, 0.0F, v % 32.0F, lights[i]));
            }
        }
    }

    /** What the camera sees, or null when the picture may be turned or bent away from it: then no column is left out. */
    private static Frustum picture(Vec3 at, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.mainCamera();
        LocalPlayer player = mc.player;
        if (player == null || camera.isPanoramicMode() || camera.getCapturedFrustum() != null || !at.equals(camera.position())) return null;
        if (mc.getCameraEntity() instanceof LivingEntity eyes && (eyes.hurtTime > 0 || eyes.isDeadOrDying())) return null; // tilts
        if (player.portalEffectIntensity > 0.0F || player.oPortalEffectIntensity > 0.0F
            || player.getEffectBlendFactor(MobEffects.NAUSEA, partial) > 0.0F) return null; // spins
        if (Math.abs(NativeVerticalBob.value(partial, true)) > 3.0F) return null; // Lads' Vertical Bobbing in a fall
        return PictureMods.shaderPack() ? null : camera.getCullFrustum();
    }
}
