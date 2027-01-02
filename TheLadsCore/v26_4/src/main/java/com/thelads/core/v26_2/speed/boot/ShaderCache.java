package com.thelads.core.v26_2.speed.boot;

import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.thelads.core.perf.speed.SpeedFeature;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.Version;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.ShadercIncludeResult;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. The compiled form of a shader depends only on its text, the texts it
 * includes, its defines and three facts about the graphics card; it is kept on disk under a hash of all that. The game still
 * validates every module it gets, kept or not. The file counts only for the same game, LWJGL and set of mods.
 */
public final class ShaderCache {
    private static final int CHECKS = 2, SETTLE_SECONDS = 6;
    private static final AtomicInteger CHECKED = new AtomicInteger();

    private static final class Session {
        final Map<String, byte[]> entries;
        final Set<String> used = ConcurrentHashMap.newKeySet();
        volatile boolean changed;

        Session(Map<String, byte[]> loaded) { entries = new ConcurrentHashMap<>(loaded); }
    }

    /** The open file; null when nothing was compiled for a while. */
    private static Session session;
    private static volatile long lastUse;
    private static String stamp;

    private ShaderCache() {}

    /** The name of this compilation, or null when it is not to be kept. */
    public static String key(String name, String source, ShaderType type, ShaderDefines defines, ShaderSource includes, DeviceInfo device) {
        if (!SpeedFeature.BOOT_SHADER_CACHE.on()) return null;
        try {
            MessageDigest hash = sha();
            add(hash, name);
            add(hash, type.name());
            add(hash, device.isZZeroToOne() + " " + device.hintsAndWorkarounds().isExplicitDepthRequired() + " " + device.features().shaderDrawParameters());
            for (Map.Entry<String, String> e : new TreeMap<>(defines.values()).entrySet()) {
                add(hash, e.getKey());
                add(hash, e.getValue());
            }
            add(hash, "flags");
            for (String flag : new TreeSet<>(defines.flags())) add(hash, flag);
            add(hash, "source");
            return addText(hash, source, includes, new HashSet<>()) ? HexFormat.of().formatHex(hash.digest()) : null;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.BOOT_SHADER_CACHE, t);
            return null;
        }
    }

    /** False when an include cannot be followed. */
    private static boolean addText(MessageDigest hash, String text, ShaderSource includes, Set<String> done) {
        add(hash, text);
        List<String> names = ShaderIncludes.of(text);
        if (names == null) return false;
        for (String name : names) {
            if (!done.add(name)) continue;
            Identifier id = Identifier.tryParse(name);
            ShaderSource.CachedIncludeSource found = id == null ? null : includes.getInclude(id);
            if (found == null) return false;
            ShadercIncludeResult result = ShadercIncludeResult.create(found.includeResultPtr());
            if (result.source_name_length() == 0 || result.content_length() == 0) return false; // shaderc's way to say "error"
            add(hash, name);
            add(hash, MemoryUtil.memUTF8(result.source_name()));
            if (!addText(hash, MemoryUtil.memUTF8(result.content()), includes, done)) return false;
        }
        return true;
    }

    private static void add(MessageDigest hash, String part) {
        byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
        hash.update(ByteBuffer.allocate(4).putInt(bytes.length).flip());
        hash.update(bytes);
    }

    private static MessageDigest sha() throws NoSuchAlgorithmException { return MessageDigest.getInstance("SHA-256"); }

    /** The kept module in memory the game frees as its own, or null. */
    public static ByteBuffer get(String key) {
        try {
            Session s = session();
            byte[] data = s.entries.get(key);
            if (data == null) return null;
            s.used.add(key);
            return MemoryUtil.memAlloc(data.length).put(data).flip();
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.BOOT_SHADER_CACHE, t);
            return null;
        }
    }

    /** Copies at once: the game writes into the module later. */
    public static void put(String key, ByteBuffer module) {
        try {
            byte[] data = new byte[module.remaining()];
            module.get(module.position(), data);
            if (data.length == 0) return;
            Session s = session();
            s.entries.put(key, data);
            s.used.add(key);
            s.changed = true;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.BOOT_SHADER_CACHE, t);
        }
    }

    /** With two or more defines their order, which can differ per start, may show in the debug part: those are not compared. */
    public static boolean check(ShaderDefines defines) {
        return defines.values().size() + defines.flags().size() <= 1 && CHECKED.get() < CHECKS && CHECKED.incrementAndGet() <= CHECKS;
    }

    private static synchronized Session session() throws NoSuchAlgorithmException {
        lastUse = System.nanoTime();
        if (session == null) {
            session = new Session(ShaderStore.load(file(), stamp()));
            settleLater();
        }
        return session;
    }

    private static void settleLater() {
        CompletableFuture.delayedExecutor(SETTLE_SECONDS, TimeUnit.SECONDS, Util.ioPool()).execute(ShaderCache::settle);
    }

    /** Nothing compiled for some seconds: writes what is new and lets go of the memory. */
    private static void settle() {
        try {
            Session done;
            synchronized (ShaderCache.class) {
                if (System.nanoTime() - lastUse < TimeUnit.SECONDS.toNanos(SETTLE_SECONDS)) {
                    settleLater();
                    return;
                }
                done = session;
                session = null;
            }
            if (done == null || !done.changed || !SpeedFeature.BOOT_SHADER_CACHE.on()) return;
            Map<String, byte[]> out = new LinkedHashMap<>();
            long room = ShaderStore.MAX_BYTES;
            for (boolean used : new boolean[] {true, false}) { // what this session needed comes first
                for (Map.Entry<String, byte[]> e : done.entries.entrySet()) {
                    if (done.used.contains(e.getKey()) != used || e.getValue().length > room) continue;
                    room -= e.getValue().length;
                    out.put(e.getKey(), e.getValue());
                }
            }
            ShaderStore.save(file(), stamp(), out);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.BOOT_SHADER_CACHE, t);
        }
    }

    private static Path file() {
        String version = SharedConstants.getCurrentVersion().id().replaceAll("[^A-Za-z0-9._-]", "_");
        return FabricLoader.getInstance().getGameDir().resolve(".lads-speed").resolve("shaders-" + version + ".bin");
    }

    private static synchronized String stamp() throws NoSuchAlgorithmException {
        if (stamp == null) {
            MessageDigest hash = sha();
            add(hash, SharedConstants.getCurrentVersion().id());
            add(hash, Version.getVersion());
            Set<String> mods = new TreeSet<>(); // a mod may change how shaders are compiled
            FabricLoader.getInstance().getAllMods().forEach(m -> mods.add(m.getMetadata().getId() + " " + m.getMetadata().getVersion().getFriendlyString()));
            for (String mod : mods) add(hash, mod);
            stamp = HexFormat.of().formatHex(hash.digest());
        }
        return stamp;
    }
}
