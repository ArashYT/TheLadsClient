package com.thelads.core.v26_2.speed.join;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.UnboundedMapCodec;
import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.biome.Climate;

/** The join group's parts that run without a game: each is compared with what the game or its library does. */
public final class SpeedJoinChecks {
    private static int passed;

    public static void main(String[] args) throws Throwable {
        mapCodec();
        biomeTree();
        ringPool();
        templateShelf();
        System.out.println("PASS " + passed + " speed join checks");
    }

    // --- advancements ---

    private static void mapCodec() {
        // keys differing only in case become equal: the duplicates a JSON object cannot hold itself
        Codec<String> key = Codec.STRING.comapFlatMap(
                s -> s.startsWith("!") ? DataResult.error(() -> "bad key " + s) : DataResult.success(s.toLowerCase(java.util.Locale.ROOT)), s -> s);
        Codec<Integer> value = Codec.INT.comapFlatMap(
                i -> i < 0 ? DataResult.error(() -> "negative " + i, 0) : DataResult.success(i), i -> i); // with a partial result
        UnboundedMapCodec<String, Integer> library = Codec.unboundedMap(key, value);
        List<Throwable> failures = new ArrayList<>();
        HashedMapCodec<String, Integer> ours = new HashedMapCodec<>(library, () -> true, failures::add);

        for (String json : List.of("{}", "{b:1,a:2,c:3}", "{b:1,B:2,a:3}", "{a:1,b:x,c:3}", "{'!a':1,b:2}", "{a:-1,A:4,b:2}", "{a:x,A:1,'!b':-2,B:-3,b:x}", "[1]", "7")) {
            JsonElement input = JsonParser.parseString(json);
            same(library.decode(JsonOps.INSTANCE, input), ours.decode(JsonOps.INSTANCE, input), json);
        }
        JsonObject many = new JsonObject();
        for (int i = 0; i < 2000; i++) many.addProperty((i < 1500 ? "K" : "k") + i % 1500 + (i % 7 == 0 ? "" : "x"), i % 50 - 1);
        same(library.decode(JsonOps.INSTANCE, many), ours.decode(JsonOps.INSTANCE, many), "many");
        Map<String, Integer> map = Map.of("a", 1);
        check(library.encodeStart(JsonOps.INSTANCE, map).equals(ours.encodeStart(JsonOps.INSTANCE, map)), "encode differs");
        check(failures.isEmpty(), "codec failed: " + failures);
    }

    private static void same(DataResult<Pair<Map<String, Integer>, JsonElement>> expected, DataResult<Pair<Map<String, Integer>, JsonElement>> actual, String what) {
        check(expected.isError() == actual.isError(), what + ": success differs");
        check(expected.lifecycle() == actual.lifecycle(), what + ": lifecycle differs");
        check(expected.error().map(DataResult.Error::message).equals(actual.error().map(DataResult.Error::message)), what + ": message differs");
        check(expected.resultOrPartial().equals(actual.resultOrPartial()), what + ": result differs");
        check(expected.resultOrPartial().map(p -> List.copyOf(p.getFirst().keySet()))
                .equals(actual.resultOrPartial().map(p -> List.copyOf(p.getFirst().keySet()))), what + ": order differs");
    }

    // --- biome tree ---

    private static void biomeTree() throws Throwable {
        String tree = Climate.class.getName() + "$RTree";
        Class<?> treeClass = Class.forName(tree), nodeClass = Class.forName(tree + "$Node"), leafClass = Class.forName(tree + "$Leaf");
        Field root = open(treeClass, "root"), box = open(nodeClass, "parameterSpace"), value = open(leafClass, "value"),
                children = open(Class.forName(tree + "$SubTree"), "children");
        Constructor<?> leaf = leafClass.getDeclaredConstructor(Climate.ParameterPoint.class, Object.class);
        leaf.setAccessible(true);
        Method create = treeClass.getDeclaredMethod("create", List.class); // the class is not visible from here
        create.setAccessible(true);

        Random random = new Random(26_4);
        for (int count : new int[] {20, 38, 360, 361, 362, 400, 3000}) {
            for (int range : new int[] {3, 40, 20000}) { // few different numbers: many equal middles
                List<Pair<Climate.ParameterPoint, Integer>> points = new ArrayList<>();
                List<Object> leaves = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    Climate.ParameterPoint point = new Climate.ParameterPoint(span(random, range), span(random, range), span(random, range),
                            span(random, range), span(random, range), span(random, range), random.nextInt(4) == 0 ? random.nextInt(range) : 0);
                    points.add(Pair.of(point, i));
                    leaves.add(leaf.newInstance(point, i));
                }
                check(BiomeTree.fits(7, count, 19), "tree of " + count + " not taken");
                Object expected = root.get(create.invoke(null, points));
                Object actual = BiomeTree.build(leaves, node -> {
                    try {
                        return (Climate.Parameter[]) box.get(node);
                    } catch (IllegalAccessException e) {
                        throw new AssertionError(e);
                    }
                });
                check(equalTrees(expected, actual, box, children, value), "tree of " + count + " in range " + range + " differs");
            }
        }
        check(!BiomeTree.fits(7, 19, 19) && !BiomeTree.fits(7, 100, 6) && !BiomeTree.fits(6, 100, 19), "foreign tree taken");
    }

    private static Climate.Parameter span(Random random, int range) {
        long a = random.nextInt(2 * range + 1) - range, b = random.nextInt(3) == 0 ? a : random.nextInt(2 * range + 1) - range;
        return new Climate.Parameter(Math.min(a, b), Math.max(a, b));
    }

    private static boolean equalTrees(Object a, Object b, Field box, Field children, Field value) throws IllegalAccessException {
        if (a.getClass() != b.getClass() || !Arrays.equals((Object[]) box.get(a), (Object[]) box.get(b))) return false;
        if (a.getClass() != children.getDeclaringClass()) return value.get(a).equals(value.get(b));
        Object left = children.get(a), right = children.get(b);
        if (Array.getLength(left) != Array.getLength(right)) return false;
        for (int i = 0; i < Array.getLength(left); i++) {
            if (!equalTrees(Array.get(left, i), Array.get(right, i), box, children, value)) return false;
        }
        return true;
    }

    private static Field open(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    // --- stronghold rings ---

    private static void ringPool() throws Exception {
        RingPool pool = new RingPool(1, 3);
        for (int round = 0; round < 200; round++) {
            List<CompletableFuture<Integer>> searches = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                int n = i;
                searches.add(CompletableFuture.supplyAsync(() -> n * n, pool));
            }
            CompletableFuture<?> all = CompletableFuture.allOf(searches.toArray(CompletableFuture[]::new));
            if (round % 2 == 0) pool.help(all); // the other rounds must finish without help
            all.get(20, TimeUnit.SECONDS);
            for (int i = 0; i < 50; i++) if (searches.get(i).join() != i * i) throw new AssertionError("wrong search result");
        }
        check(true, "");
    }

    // --- structure templates ---

    private static void templateShelf() throws IOException {
        Path folder = Files.createTempDirectory("lads-speed-shelf");
        try {
            CompoundTag input = tag("old"), fresh = tag("new");
            String key = TemplateShelf.key(input, 100);
            check(key.equals(TemplateShelf.key(input.copy(), 100)), "key not stable");
            check(!key.equals(TemplateShelf.key(input, 101)) && !key.equals(TemplateShelf.key(fresh, 100)), "key ignores its input");

            TemplateShelf shelf = new TemplateShelf(folder, Runnable::run);
            check(shelf.find(key) == null, "found in an empty folder");
            shelf.learn(key, null, fresh);
            TemplateShelf.Found kept = shelf.find(key);
            check(kept.state() == TemplateShelf.State.KEPT, "trusted after one update");
            shelf.learn(key, kept, fresh);
            TemplateShelf.Found proved = new TemplateShelf(folder, Runnable::run).find(key);
            check(proved.state() == TemplateShelf.State.PROVED && proved.tag().equals(fresh), "not proved by an equal update");

            String other = TemplateShelf.key(input, 200);
            shelf.learn(other, null, fresh);
            shelf.learn(other, shelf.find(other), tag("different"));
            check(shelf.find(other).state() == TemplateShelf.State.NEVER, "unequal update trusted");

            Path file = folder.resolve(key + ".nbt");
            byte[] bytes = Files.readAllBytes(file);
            for (int at : new int[] {0, 4, 10, bytes.length - 1}) {
                byte[] broken = bytes.clone();
                broken[at] ^= 1;
                Files.write(file, broken);
                check(shelf.find(key) == null, "broken byte " + at + " not noticed");
            }
            Files.write(file, Arrays.copyOf(bytes, 20));
            check(shelf.find(key) == null, "cut file not noticed");
        } finally {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
                for (Path file : files) Files.delete(file);
            }
            Files.delete(folder);
        }
    }

    private static CompoundTag tag(String name) {
        CompoundTag inner = new CompoundTag();
        inner.putString("Name", name);
        inner.putLong("Seed", 42L);
        CompoundTag tag = new CompoundTag();
        tag.put("palette", inner);
        tag.putIntArray("size", new int[] {1, 2, 3});
        return tag;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        passed++;
    }
}
