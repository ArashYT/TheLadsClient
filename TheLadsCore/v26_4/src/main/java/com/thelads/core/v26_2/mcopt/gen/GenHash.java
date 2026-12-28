package com.thelads.core.v26_2.mcopt.gen;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Identity checker behind {@code -Dlads.genHash=<file>}: one line {@code x z hash} per newly generated chunk. Two files:
 * {@code <file>} is the finished chunk, {@code <file>.terrain} the chunk right after the terrain fill, which does not depend on
 * the order neighbouring chunks place their features in. Called from world generation threads and the server thread.
 */
public final class GenHash {
    private static final int FLUSH_EVERY = 64;
    private static final Out FULL = new Out(GenMixinPlugin.HASH_FILE);
    private static final Out TERRAIN = new Out(GenMixinPlugin.HASH_FILE + ".terrain");

    private GenHash() {}

    /** @param dimension empty for the overworld, otherwise the dimension id, added as a fourth column */
    public static void full(ChunkAccess chunk, String dimension) {
        long h = sections(chunk);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                h = mix(h, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
                h = mix(h, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z));
            }
        }
        FULL.line(chunk, h, dimension);
    }

    /** The terrain step does not know its dimension; the height range (minY:sections) is the third column instead. */
    public static void terrain(ChunkAccess chunk) {
        TERRAIN.line(chunk, sections(chunk), chunk.getMinY() + ":" + chunk.getSectionsCount());
    }

    public static void flush() {
        FULL.flush();
        TERRAIN.flush();
    }

    private static long sections(ChunkAccess chunk) {
        long h = 0x9E3779B97F4A7C15L;
        LevelChunkSection[] sections = chunk.getSections();
        Holder<Biome> lastBiome = null;
        long lastBiomeHash = 0L;
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            h = mix(h, i);
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        h = mix(h, Block.getId(section.getBlockState(x, y, z)));
                        Holder<Biome> biome = section.getBiome(x, y, z);
                        if (biome != lastBiome) {
                            lastBiome = biome;
                            lastBiomeHash = fnv(biome.unwrapKey().map(k -> k.identifier().toString()).orElse("?"));
                        }
                        h = mix(h, lastBiomeHash);
                    }
                }
            }
        }
        return h;
    }

    private static long mix(long h, long v) {
        h = (h ^ v) * 0xFF51AFD7ED558CCDL;
        return h ^ (h >>> 32);
    }

    private static long fnv(String s) {
        long h = 0xCBF29CE484222325L;
        for (int i = 0; i < s.length(); i++) h = (h ^ s.charAt(i)) * 0x100000001B3L;
        return h;
    }

    private static final class Out {
        private final String file;
        private BufferedWriter writer;
        private boolean failed;
        private int lines;

        Out(String file) {
            this.file = file;
        }

        synchronized void line(ChunkAccess chunk, long hash, String extra) {
            if (failed) return;
            try {
                if (writer == null) writer = Files.newBufferedWriter(Path.of(file));
                writer.write(chunk.getPos().x() + " " + chunk.getPos().z() + " " + String.format("%016x", hash)
                    + (extra.isEmpty() ? "" : " " + extra) + "\n");
                if (++lines % FLUSH_EVERY == 0) writer.flush();
            } catch (IOException e) {
                fail(e);
            }
        }

        synchronized void flush() {
            if (failed || writer == null) return;
            try {
                writer.flush();
            } catch (IOException e) {
                fail(e);
            }
        }

        private void fail(IOException e) {
            failed = true;
            System.err.println("[LadsGenHash] cannot write " + file + ", this run proves nothing: " + e);
        }
    }
}
