package com.thelads.core.v26_2.speed.tick;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.tick.PlaceDraws;
import com.thelads.core.v26_2.speed.tick.mixin.RandomSeedAccessor;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.attribute.AmbientParticle;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.material.FluidState;
import org.slf4j.LoggerFactory;

/**
 * Every tick vanilla picks 1334 places around the player and asks block, fluid and biome air there for an effect. Nearly all
 * have none. The places are drawn here with the same random numbers; one that can show nothing is passed over, and for any
 * other the generator is put back to before the draw and vanilla does the place itself. So the same blocks are asked in the
 * same order, and the level's random numbers end where vanilla's would. Render thread only.
 */
public final class BlockEffects {
    private static final int PLACES = 2 * 667, SPAN = 5;
    /** Not passed over: vanilla does the place. */
    private static final long VANILLA = -1;

    /** Whether blocks of a class have an effect of their own. */
    private static final ClassValue<Boolean> LIVELY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("animateTick", BlockState.class, Level.class, BlockPos.class, RandomSource.class)
                        .getDeclaringClass() != Block.class;
            } catch (ReflectiveOperationException | LinkageError e) {
                return true;
            }
        }
    };

    /** The 5x5x5 sections the places of one tick lie in. Nothing in here outlives the tick. */
    private static final Area[] AREAS = new Area[SPAN * SPAN * SPAN];
    private static final Reference2ObjectOpenHashMap<Holder<Biome>, List<AmbientParticle>> AIR = new Reference2ObjectOpenHashMap<>();
    private static Boolean free;
    private static int runs;

    /**
     * @param vanilla  true where only vanilla knows the answer (no normal chunk)
     * @param blocks   the section to read blocks from, null when it is all air
     * @param biomes   the section to read biomes from, null when no biome in it has particles in its air
     */
    private record Area(boolean vanilla, LevelChunkSection blocks, LevelChunkSection biomes) {}

    private BlockEffects() {}

    /** False: vanilla does the whole tick. */
    public static boolean ready(ClientLevel level) {
        if (!SpeedFeature.TICK_BLOCK_EFFECTS.on()) return false;
        try {
            return level.getRandom().getClass() == LegacyRandomSource.class && free();
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.TICK_BLOCK_EFFECTS, t);
            return false;
        }
    }

    private static boolean free() {
        if (free == null) {
            String hook = OtherHooks.in(ClientLevel.class,
                    Set.of("animateTick", "doAnimateTick", "trySpawnDripParticles", "getMarkerParticleTarget"));
            if (hook == null) hook = OtherHooks.in(Block.class, Set.of("animateTick"));
            if (hook == null) hook = OtherHooks.in(FluidState.class, Set.of("animateTick", "isEmpty", "getDripParticle"));
            if (hook != null) LoggerFactory.getLogger("TheLadsCore").info("Lads speed: tick.blockEffects left to vanilla, hooked by {}", hook);
            free = hook == null;
        }
        return free;
    }

    /** One whole {@code animateTick}. What a block throws goes on to the game, as in vanilla. */
    public static void run(ClientLevel level, int xt, int yt, int zt, Block marker) {
        RandomSource blockRandom = RandomSource.createThreadLocalInstance();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        AtomicLong seed = null;
        try {
            seed = ((RandomSeedAccessor) level.getRandom()).lads$speed$tick$seed();
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.TICK_BLOCK_EFFECTS, t);
        }
        int proved = (runs++ & 0xFFFF) * 31 % PLACES; // from this place on, the next one passed over is checked
        try {
            for (int i = 0; i < PLACES; i++) {
                int bits = 4 + (i & 1);
                if (seed != null) {
                    try {
                        long after = passOver(level, seed.get(), xt, yt, zt, bits, marker, pos, i >= proved);
                        if (after != VANILLA) {
                            seed.set(after);
                            if (i >= proved) proved = PLACES;
                            continue;
                        }
                    } catch (Throwable t) {
                        seed = null; // not moved yet: vanilla goes on from this very place
                        SpeedFeature.fail(SpeedFeature.TICK_BLOCK_EFFECTS, t);
                    }
                }
                level.doAnimateTick(xt, yt, zt, 1 << bits, blockRandom, marker, pos);
            }
        } finally {
            Arrays.fill(AREAS, null);
            AIR.clear();
        }
    }

    /** The random state after a place that shows nothing, or {@link #VANILLA}. */
    private static long passOver(ClientLevel level, long state, int xt, int yt, int zt, int bits, Block marker,
                                 BlockPos.MutableBlockPos pos, boolean prove) {
        long s = PlaceDraws.next(state);
        int x = xt + PlaceDraws.below(s, bits);
        x -= PlaceDraws.below(s = PlaceDraws.next(s), bits);
        int y = yt + PlaceDraws.below(s = PlaceDraws.next(s), bits);
        y -= PlaceDraws.below(s = PlaceDraws.next(s), bits);
        int z = zt + PlaceDraws.below(s = PlaceDraws.next(s), bits);
        z -= PlaceDraws.below(s = PlaceDraws.next(s), bits);
        pos.set(x, y, z);

        int index = (((x >> 4) - (xt - 31 >> 4)) * SPAN + (y >> 4) - (yt - 31 >> 4)) * SPAN + (z >> 4) - (zt - 31 >> 4);
        Area area = AREAS[index];
        if (area == null) AREAS[index] = area = look(level, pos);
        if (area.vanilla) return VANILLA;
        BlockState block = area.blocks == null ? null : area.blocks.getBlockState(x & 15, y & 15, z & 15);
        if (block != null && !dull(block, marker)) return VANILLA;
        List<AmbientParticle> air = List.of();
        if (area.biomes != null && (block == null || !block.isCollisionShapeFullBlock(level, pos))) {
            air = air(level, area.biomes, pos);
            for (int i = 0; i < air.size(); i++) {
                s = PlaceDraws.next(s);
                if (PlaceDraws.fraction(s) <= air.get(i).probability()) return VANILLA;
            }
        }
        if (prove) prove(level, pos, marker, air);
        return s;
    }

    private static Area look(ClientLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk.getClass() != LevelChunk.class) return new Area(true, null, null); // not loaded, or another mod's
        LevelChunkSection[] sections = chunk.getSections();
        int index = chunk.getSectionIndexFromSectionY(pos.getY() >> 4);
        LevelChunkSection blocks = index < 0 || index >= sections.length || sections[index].hasOnlyAir() ? null : sections[index];
        LevelChunkSection biomes = sections[Math.clamp(index, 0, sections.length - 1)]; // above and below, the last biome goes on
        // Without a biome that adds something, the answer is the dimension's, the same in the whole section.
        boolean still = !biomes.getBiomes().maybeHas(b -> b.value().getAttributes().contains(EnvironmentAttributes.AMBIENT_PARTICLES))
                && air(level, biomes, pos).isEmpty();
        return new Area(false, blocks, still ? null : biomes);
    }

    /** The particles in the air of the biome at {@code pos}: one answer per biome and tick. */
    private static List<AmbientParticle> air(ClientLevel level, LevelChunkSection section, BlockPos pos) {
        int y = Math.clamp(pos.getY(), level.getMinY(), level.getMaxY());
        Holder<Biome> biome = section.getBiome(pos.getX() & 15, y & 15, pos.getZ() & 15);
        List<AmbientParticle> air = AIR.get(biome);
        if (air == null) AIR.put(biome, air = level.environmentAttributes().getValue(EnvironmentAttributes.AMBIENT_PARTICLES, pos));
        return air;
    }

    private static boolean dull(BlockState block, Block marker) {
        return block.getBlock() != marker && !LIVELY.get(block.getBlock().getClass()) && block.getFluidState().isEmpty();
    }

    /** Once a tick, a place passed over is looked at the way vanilla does. */
    private static void prove(ClientLevel level, BlockPos pos, Block marker, List<AmbientParticle> air) {
        BlockState block = level.getBlockState(pos);
        if (!dull(block, marker) || !level.getFluidState(pos).isEmpty()) throw new IllegalStateException("passed over " + block + " at " + pos);
        if (!block.isCollisionShapeFullBlock(level, pos)
                && !level.environmentAttributes().getValue(EnvironmentAttributes.AMBIENT_PARTICLES, pos).equals(air)) {
            throw new IllegalStateException("other particles in the air at " + pos);
        }
    }
}
