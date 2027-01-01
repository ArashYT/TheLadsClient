package com.thelads.core.v26_2.speed.boot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Checks of the Minecraft-free parts of the boot group. Run as a main class, like the other checks of this module. */
public final class SpeedBootChecks {
    public static void main(String[] args) throws Exception {
        rowUnion();
        identityAnswers();
        shaderIncludes();
        shaderStore();
        System.out.println("SpeedBootChecks passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    /** Against the cell by cell way, on random grids with indexes outside of the source and rows up to 64 long. */
    private static void rowUnion() {
        Random random = new Random(7);
        for (int round = 0; round < 3000; round++) {
            RowUnion.Grid a = grid(random), b = grid(random);
            int xs = 1 + random.nextInt(6), ys = 1 + random.nextInt(6), zs = round % 5 == 0 ? 64 : 1 + random.nextInt(64);
            int[] ax = indexes(random, xs, a.xSize()), ay = indexes(random, ys, a.ySize()), az = indexes(random, zs, a.zSize());
            int[] bx = indexes(random, xs, b.xSize()), by = indexes(random, ys, b.ySize()), bz = indexes(random, zs, b.zSize());
            BitSet cells = new BitSet();
            int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int x = 0; x < xs; x++) for (int y = 0; y < ys; y++) for (int z = 0; z < zs; z++) {
                if (!full(a, ax[x], ay[y], az[z]) && !full(b, bx[x], by[y], bz[z])) continue;
                cells.set((x * ys + y) * zs + z);
                int[] at = {x, y, z};
                for (int i = 0; i < 3; i++) {
                    low[i] = Math.min(low[i], at[i]);
                    high[i] = Math.max(high[i], at[i]);
                }
            }
            RowUnion union = RowUnion.of(a, ax, ay, az, b, bx, by, bz);
            check(union.cells.equals(cells), "cells of round " + round);
            check(Arrays.equals(low, new int[] {union.xMin, union.yMin, union.zMin}), "lower bounds of round " + round);
            check(Arrays.equals(new int[] {high[0] + 1, high[1] + 1, high[2] + 1}, new int[] {union.xMax, union.yMax, union.zMax}), "upper bounds of round " + round);
        }
    }

    private static RowUnion.Grid grid(Random random) {
        int x = 1 + random.nextInt(4), y = 1 + random.nextInt(4), z = 1 + random.nextInt(random.nextBoolean() ? 4 : 64);
        BitSet cells = new BitSet();
        int fill = random.nextInt(4); // 0: empty
        for (int i = 0; i < x * y * z; i++) if (random.nextInt(4) < fill) cells.set(i);
        return new RowUnion.Grid(cells, x, y, z);
    }

    private static int[] indexes(Random random, int size, int source) {
        int[] out = new int[size];
        for (int i = 0; i < size; i++) out[i] = random.nextInt(source + 2) - 1;
        return out;
    }

    private static boolean full(RowUnion.Grid g, int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < g.xSize() && y < g.ySize() && z < g.zSize() && g.cells().get((x * g.ySize() + y) * g.zSize() + z);
    }

    private static void identityAnswers() {
        IdentityAnswers table = new IdentityAnswers(4);
        String one = new String("same"), two = new String("same");
        table.put(one, "b", "c", true);
        check(Boolean.TRUE.equals(table.get(one, "b", "c")), "kept answer");
        check(table.get(two, "b", "c") == null, "equal is not identical");
        check(table.get("b", one, "c") == null, "order counts");
        Object[] many = new Object[200];
        for (int i = 0; i < many.length; i++) table.put(many[i] = new Object(), "b", "c", i % 2 == 0);
        int kept = 0;
        for (int i = 0; i < many.length; i++) {
            Boolean answer = table.get(many[i], "b", "c");
            if (answer == null) continue;
            kept++;
            check(answer == (i % 2 == 0), "answer " + i);
        }
        check(kept > 0 && kept <= 16, "bounded: " + kept);
    }

    private static void shaderIncludes() {
        check(List.of("minecraft:fog.glsl", "a:b").equals(ShaderIncludes.of("#version 330\n#include <minecraft:fog.glsl>\n  # include \"a:b\"\nvoid main(){}")), "two includes");
        check(List.of().equals(ShaderIncludes.of("#extension GL_GOOGLE_include_directive : require\nvoid main(){}")), "extension name is no include");
        check(ShaderIncludes.of("#include NAME\n") == null, "include by macro refused");
        check(ShaderIncludes.of("/**/#include <a:b>\n") == null, "unusual line refused");
        check(ShaderIncludes.of("#inc\\\nlude <a:b>\n") == null, "split line refused");
    }

    private static void shaderStore() throws Exception {
        Path dir = Files.createTempDirectory("lads-speed-boot");
        Path file = dir.resolve("sub").resolve("shaders.bin");
        try {
            check(ShaderStore.load(file, "s").isEmpty(), "missing file");
            Map<String, byte[]> entries = new LinkedHashMap<>();
            entries.put("one", new byte[] {1, 2, 3, 4});
            entries.put("two", new byte[] {5, 6, 7, 8, 9, 10, 11, 12});
            ShaderStore.save(file, "s", entries);
            ShaderStore.save(file, "s", entries); // over an existing file
            Map<String, byte[]> back = ShaderStore.load(file, "s");
            check(back.size() == 2 && Arrays.equals(back.get("one"), entries.get("one")) && Arrays.equals(back.get("two"), entries.get("two")), "round trip");
            check(ShaderStore.load(file, "other").isEmpty(), "other stamp");
            byte[] whole = Files.readAllBytes(file);
            byte[] bad = whole.clone();
            bad[bad.length - 1] ^= 1;
            Files.write(file, bad);
            back = ShaderStore.load(file, "s");
            check(back.size() == 1 && back.containsKey("one"), "damaged entry left out");
            for (int cut = 0; cut < whole.length; cut++) {
                Files.write(file, Arrays.copyOf(whole, cut));
                for (Map.Entry<String, byte[]> e : ShaderStore.load(file, "s").entrySet()) check(Arrays.equals(e.getValue(), entries.get(e.getKey())), "cut at " + cut);
            }
            try (var left = Files.list(file.getParent())) { check(left.count() == 1, "no second file left"); }
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.getParent());
            Files.deleteIfExists(dir);
        }
    }
}
