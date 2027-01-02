package com.thelads.core.v26_2.speed.join;

import com.google.common.collect.ImmutableMap;
import com.mojang.datafixers.util.Pair;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.Lifecycle;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.codecs.UnboundedMapCodec;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads: reads a map the way DataFixerUpper does, but looks for an equal key by
 * hash. The library walks over everything read so far for every new entry, which a file of thousands of advancements feels.
 * Order, first-key-wins, messages, partial results and lifecycle are the library's (compared in HashedMapCodecTest).
 */
public final class HashedMapCodec<K, V> implements Codec<Map<K, V>> {
    private final UnboundedMapCodec<K, V> library;
    private final BooleanSupplier on;
    private final Consumer<Throwable> failed;

    public HashedMapCodec(UnboundedMapCodec<K, V> library, BooleanSupplier on, Consumer<Throwable> failed) {
        this.library = library;
        this.on = on;
        this.failed = failed;
    }

    @Override
    public <T> DataResult<T> encode(Map<K, V> map, DynamicOps<T> ops, T prefix) {
        return library.encode(map, ops, prefix);
    }

    @Override
    public <T> DataResult<Pair<Map<K, V>, T>> decode(DynamicOps<T> ops, T input) {
        if (!on.getAsBoolean()) return library.decode(ops, input);
        try {
            return ops.getMap(input).setLifecycle(Lifecycle.stable()).flatMap(entries -> read(ops, entries)).map(map -> Pair.of(map, input));
        } catch (Throwable t) {
            DataResult<Pair<Map<K, V>, T>> result = library.decode(ops, input); // throws too: then the data is at fault
            failed.accept(t);
            return result;
        }
    }

    private <T> DataResult<Map<K, V>> read(DynamicOps<T> ops, MapLike<T> input) {
        Map<K, V> read = new LinkedHashMap<>();
        Stream.Builder<Pair<T, T>> rejected = Stream.builder();
        DataResult<Unit> state = DataResult.success(Unit.INSTANCE, Lifecycle.stable());
        for (Iterator<Pair<T, T>> it = input.entries().iterator(); it.hasNext(); ) {
            Pair<T, T> raw = it.next();
            DataResult<Pair<K, V>> entry = library.keyCodec().parse(ops, raw.getFirst())
                    .apply2stable(Pair::of, library.elementCodec().parse(ops, raw.getSecond()));
            Pair<K, V> usable = entry.resultOrPartial().orElse(null);
            DataResult<?> verdict = entry;
            if (usable != null && read.putIfAbsent(usable.getFirst(), usable.getSecond()) != null) {
                verdict = DataResult.error(() -> "Duplicate entry for key: '" + usable.getFirst() + "'");
            }
            if (verdict.isError()) rejected.add(raw);
            state = state.apply2stable((unit, ignored) -> unit, verdict);
        }
        Map<K, V> map = ImmutableMap.copyOf(read);
        T missed = ops.createMap(rejected.build());
        return state.map(unit -> map).setPartial(map).mapError(message -> message + " missed input: " + missed);
    }

    @Override
    public String toString() {
        return library.toString();
    }
}
