package com.thelads.core.v1_21_1.embedded;

import java.util.Map;

/** The name-based view of {@link EmbeddedMods} that the code shared in shape with 1.20.1 asks for. */
public final class EmbeddedMods121 {
    private static final Map<String, String> ORIGINALS = Map.of(
        "lazyai", "lazy_ai_pixelindiedev", "quickpack", "quick-pack", "tooltips", "tooltipstxf",
        "playtime", "worldplaytime", "cushions", "optimizedcushionsbackport",
        "etf", "entity_texture_features", "emf", "entity_model_features");

    private EmbeddedMods121() {}

    public static boolean active(String name) { return EmbeddedMods.active(ORIGINALS.getOrDefault(name, name)); }

    public static void clientInit() { EmbeddedMods.clientInit(); }
}
