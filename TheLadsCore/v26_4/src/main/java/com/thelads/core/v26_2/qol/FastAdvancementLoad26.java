package com.thelads.core.v26_2.qol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads a player's advancement file in pieces. The vanilla map codec collects the entries in an array map, so every entry is compared
 * with all the ones before it: a file with 322,028 finished advancements (Advancement Master) keeps the server thread busy for many
 * minutes when the world opens. Each piece goes through the same vanilla codec (data fixer included); only the size changes.
 */
public final class FastAdvancementLoad26 {
    private static final Logger LOG = LoggerFactory.getLogger("Lads slow grant");
    private static final int THRESHOLD = 2000, PIECE = 256;
    private static final String VERSION = "DataVersion";

    private FastAdvancementLoad26() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static DataResult parse(Codec codec, DynamicOps ops, Object input) {
        if (!(input instanceof JsonObject json) || json.size() <= THRESHOLD) return codec.parse(ops, input);
        try {
            long start = System.nanoTime();
            JsonElement version = json.get(VERSION);
            Map<Object, Object> all = new LinkedHashMap<>(json.size() * 2);
            Object sample = null;
            JsonObject piece = new JsonObject();
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                if (VERSION.equals(entry.getKey())) continue;
                piece.add(entry.getKey(), entry.getValue());
                if (piece.size() >= PIECE) {
                    sample = read(codec, ops, piece, version, all);
                    piece = new JsonObject();
                }
            }
            if (piece.size() > 0 || sample == null) sample = read(codec, ops, piece, version, all);
            Constructor<?> make = sample.getClass().getDeclaredConstructor(Map.class);
            make.setAccessible(true);
            Object data = make.newInstance(all);
            LOG.info("Read {} advancement entries in {} ms", all.size(), (System.nanoTime() - start) / 1_000_000);
            return DataResult.success(data);
        } catch (Throwable t) {
            LOG.warn("Reading the advancement file in pieces failed, vanilla reads it: {}", t.toString());
            return codec.parse(ops, input);
        }
    }

    /** Decodes one piece with the vanilla codec and adds its entries to {@code all}; returns the decoded record. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object read(Codec codec, DynamicOps ops, JsonObject piece, JsonElement version, Map<Object, Object> all) throws Exception {
        if (version != null) piece.add(VERSION, version);
        Object data = codec.parse(ops, piece).getOrThrow();
        Method map = data.getClass().getDeclaredMethod("map");
        map.setAccessible(true);
        all.putAll((Map<Object, Object>) map.invoke(data));
        return data;
    }
}
