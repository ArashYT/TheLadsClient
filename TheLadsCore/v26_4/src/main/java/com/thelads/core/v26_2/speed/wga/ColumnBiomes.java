package com.thelads.core.v26_2.speed.wga;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.wga.LayeredBoxes;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. The biomes of one chunk: temperature, humidity, continents, erosion and
 * weirdness are the same from the bottom of a column to its top, only the depth changes. So the nearest biome is searched once
 * per column and depth range, and each of the hundred points of the column then only picks a depth range.
 *
 * <p>Same answer as the game's search, also among equally near biomes, where the thread's previous find wins. Columns whose
 * numbers do change with height, and other threads than the maker's, get the game's search.
 */
public final class ColumnBiomes implements NoiseBiomeResolver {
    /** One answer in this many is compared with the game's, the first of each chunk included. */
    private static final int CHECK_EVERY = 1024;

    private final MultiNoiseBiomeSource source;
    private final ClimateLayers layers;
    private final LayeredBoxes.Column column;
    private final Thread owner = Thread.currentThread();
    private final int minX, minY, minZ;
    private final DensityVolume volume;
    private final DensityBuffer temperature, humidity, continents, erosion, depth, weirdness;
    private int columnAt = -1;
    private boolean steady;
    private int answers;
    private Object lastLeaf;
    private int lastNumber;

    private ColumnBiomes(
        MultiNoiseBiomeSource source, ClimateLayers layers, Climate.Sampler sampler, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ
    ) {
        this.source = source;
        this.layers = layers;
        this.column = layers.boxes.new Column();
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.volume = new DensityVolume(
            sizeX, sizeY, sizeZ, QuartPos.toBlock(minX), QuartPos.toBlock(minY), QuartPos.toBlock(minZ), 4, 4, 4
        );
        this.temperature = DensityBuffer.createUnpooled(volume.size());
        this.humidity = DensityBuffer.createUnpooled(volume.size());
        this.continents = DensityBuffer.createUnpooled(volume.size());
        this.erosion = DensityBuffer.createUnpooled(volume.size());
        this.depth = DensityBuffer.createUnpooled(volume.size());
        this.weirdness = DensityBuffer.createUnpooled(volume.size());
        sampler.temperature().sampleVolume(temperature, volume);
        sampler.humidity().sampleVolume(humidity, volume);
        sampler.continentalness().sampleVolume(continents, volume);
        sampler.erosion().sampleVolume(erosion, volume);
        sampler.depth().sampleVolume(depth, volume);
        sampler.weirdness().sampleVolume(weirdness, volume);
    }

    /** Null if this biome source is better left to the game. */
    public static NoiseBiomeResolver of(
        MultiNoiseBiomeSource source, ClimateLayers layers, Climate.Sampler sampler, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ
    ) {
        if (layers.boxes == null || sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) return null;
        return new ColumnBiomes(source, layers, sampler, minX, minY, minZ, sizeX, sizeY, sizeZ);
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        int index = volume.indexUnchecked(quartX - minX, quartY - minY, quartZ - minZ);
        if (Thread.currentThread() != owner || !SpeedFeature.WORLDGEN_BIOMES.on()) return search(index);
        try {
            int start = volume.indexUnchecked(quartX - minX, 0, quartZ - minZ);
            if (start != columnAt) enter(start);
            long height = Climate.quantizeCoord(depth.get(index));
            if (steady && LayeredBoxes.usual(height)) return find(index, height);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.WORLDGEN_BIOMES, t);
        }
        return search(index);
    }

    private Holder<Biome> search(int index) {
        return source.getNoiseBiome(
            Climate.target(
                temperature.get(index), humidity.get(index), continents.get(index), erosion.get(index), depth.get(index), weirdness.get(index)
            )
        );
    }

    private void enter(int start) {
        columnAt = -1;
        long t = Climate.quantizeCoord(temperature.get(start));
        long h = Climate.quantizeCoord(humidity.get(start));
        long c = Climate.quantizeCoord(continents.get(start));
        long e = Climate.quantizeCoord(erosion.get(start));
        long w = Climate.quantizeCoord(weirdness.get(start));
        steady = LayeredBoxes.usual(t) && LayeredBoxes.usual(h) && LayeredBoxes.usual(c) && LayeredBoxes.usual(e) && LayeredBoxes.usual(w);
        for (int i = start + 1, end = start + volume.sizeY(); steady && i < end; i++) {
            steady = Climate.quantizeCoord(temperature.get(i)) == t
                && Climate.quantizeCoord(humidity.get(i)) == h
                && Climate.quantizeCoord(continents.get(i)) == c
                && Climate.quantizeCoord(erosion.get(i)) == e
                && Climate.quantizeCoord(weirdness.get(i)) == w;
        }
        if (steady) column.start(t, h, c, e, w);
        columnAt = start;
    }

    @SuppressWarnings("unchecked")
    private Holder<Biome> find(int index, long height) {
        int number = column.pick(height);
        Object before = layers.last.get();
        if (before != layers.leaves[number]) {
            if (before != null) {
                if (before != lastLeaf) {
                    Integer known = layers.numbers.get(before);
                    if (known == null) return search(index);
                    lastLeaf = before;
                    lastNumber = known;
                }
                if (column.distanceTo(lastNumber, height) == column.pickedDistance()) number = lastNumber;
            }
            if (before != layers.leaves[number]) layers.last.set(layers.leaves[number]);
        }
        Holder<Biome> found = (Holder<Biome>) layers.values[number];
        if (answers++ % CHECK_EVERY != 0) return found;

        layers.last.set(before);
        Holder<Biome> wanted = search(index);
        if (wanted != found) {
            SpeedFeature.fail(SpeedFeature.WORLDGEN_BIOMES, new IllegalStateException("found " + found + " instead of " + wanted));
        }
        return wanted;
    }
}
