package com.thelads.core.v1_21_11.feature;

import net.fabricmc.loader.api.FabricLoader;

/** The bundled Iris renderer invokes GL during startup even when shaders are disabled. */
// 1.21.11: not possible because there is no PreferredGraphicsApi (OpenGL only), so there is no first-launch API to pick.
public final class GraphicsCompatibility {
    private GraphicsCompatibility() {}
    public static boolean requiresOpenGl() { return FabricLoader.getInstance().isModLoaded("iris"); }
}
