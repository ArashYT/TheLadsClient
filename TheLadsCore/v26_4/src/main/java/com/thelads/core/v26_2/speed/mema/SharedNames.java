package com.thelads.core.v26_2.speed.mema;

import com.thelads.core.perf.speed.SpeedFeature;
import net.minecraft.server.packs.resources.ReloadInstance;

/**
 * mem.ids. Method by vancevoj (Antimatter), rebuilt for Lads. There are few namespaces, so those are always shared; paths
 * only while loading, because ids made during play are short-lived and looking them up would cost more than it saves.
 */
public final class SharedNames {
    private static final String VANILLA = "minecraft";
    private static final InternTable<String, String> NAMESPACES = new InternTable<>(4096);
    private static final InternTable<String, String> PATHS = new InternTable<>(300_000);
    private static final LoadWindow WINDOW = new LoadWindow(true, PATHS);

    private SharedNames() {}

    public static String namespace(String namespace) {
        if (namespace == VANILLA || namespace == null || !SpeedFeature.MEM_IDS.on()) return namespace;
        if (namespace.equals(VANILLA)) return VANILLA;
        return share(NAMESPACES, namespace);
    }

    public static String path(String path) {
        if (!PATHS.isOpen() || path == null || !SpeedFeature.MEM_IDS.on()) return path;
        return share(PATHS, path);
    }

    private static String share(InternTable<String, String> table, String text) {
        try {
            return table.share(text, text);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_IDS, t);
            return text;
        }
    }

    public static void reloading(ReloadInstance reload) {
        try {
            WINDOW.follow(reload.done());
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_IDS, t);
        }
    }
}
